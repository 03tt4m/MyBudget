package it.mybudget.core

import it.mybudget.core.account.AccountDraft
import it.mybudget.core.account.AccountResult
import it.mybudget.core.account.AccountService
import it.mybudget.core.account.OpeningBalance
import it.mybudget.core.currency.TassiInCache
import it.mybudget.core.db.DriverFactory
import it.mybudget.core.db.Exchange_rate
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.db.openDatabase
import it.mybudget.core.model.TxnKind
import it.mybudget.core.setup.LedgerService
import it.mybudget.core.txn.LineDraft
import it.mybudget.core.txn.SaveResult
import it.mybudget.core.txn.TransactionDraft
import it.mybudget.core.txn.TransactionService
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Una sola regola di cambio, uguale su Android e Windows: i movimenti tengono
 * il controvalore fissato quando sono stati scritti, i saldi si convertono al
 * tasso del giorno, e un tasso di un'altra settimana non vale per oggi.
 */
class CambioTest {

    private val now = 1_756_000_000_000L
    private val oggi = LocalDate(2026, 8, 31)

    private fun tasso(db: MyBudgetDb, giorno: LocalDate, da: String, a: String, valore: Double) =
        db.currencyQueries.upsertRate(
            Exchange_rate(giorno.toEpochDays().toLong(), da, a, valore, "ECB", now)
        )

    @Test
    fun `un tasso vale per i giorni senza pubblicazione, non per i mesi dopo`() {
        val db = openDatabase(DriverFactory())
        val tassi = TassiInCache(db)
        tasso(db, LocalDate(2026, 8, 28), "USD", "EUR", 0.9) // venerdi'

        assertEquals(0.9, tassi.valido(LocalDate(2026, 8, 31), "USD", "EUR")) // lunedi'
        assertNull(tassi.valido(LocalDate(2026, 10, 1), "USD", "EUR"))
        // Offline resta il ripiego, ma solo per mostrare.
        assertEquals(0.9, tassi.cached(LocalDate(2026, 10, 1), "USD", "EUR"))
        // L'inverso si ricava.
        assertEquals(1 / 0.9, tassi.valido(LocalDate(2026, 8, 31), "EUR", "USD")!!, 1e-12)
    }

    @Test
    fun `una riga in dollari senza controvalore lo prende dal tasso del giorno`() {
        val db = openDatabase(DriverFactory())
        val ledgerId = LedgerService(db).currentLedger(now).id
        val conto = contoInDollari(db, ledgerId)
        tasso(db, oggi, "USD", "EUR", 0.9)

        val esito = TransactionService(db, ledgerId) { now }.save(spesa(db, ledgerId, conto, -10_000))

        assertTrue(esito is SaveResult.Saved)
        val riga = db.txnQueries.selectLinesOfTxn(esito.id).executeAsList().single()
        assertEquals(-9_000L, riga.amount_base)
        assertEquals("EUR", riga.base_currency)
    }

    @Test
    fun `senza nessun tasso noto il movimento non si salva invece di sommare dollari come euro`() {
        val db = openDatabase(DriverFactory())
        val ledgerId = LedgerService(db).currentLedger(now).id
        val conto = contoInDollari(db, ledgerId)

        val esito = TransactionService(db, ledgerId) { now }.save(spesa(db, ledgerId, conto, -10_000))

        assertTrue(esito is SaveResult.Invalid)
        assertTrue(esito.problems.any { "USD/EUR" in it })
    }

    @Test
    fun `il controvalore indicato a mano resta quello`() {
        val db = openDatabase(DriverFactory())
        val ledgerId = LedgerService(db).currentLedger(now).id
        val conto = contoInDollari(db, ledgerId)
        tasso(db, oggi, "USD", "EUR", 0.9)

        val draft = spesa(db, ledgerId, conto, -10_000).let { d ->
            d.copy(lines = d.lines.map { it.copy(amountBase = -8_700, appliedRate = 0.87) })
        }
        val esito = TransactionService(db, ledgerId) { now }.save(draft)

        assertTrue(esito is SaveResult.Saved)
        assertEquals(-8_700L, db.txnQueries.selectLinesOfTxn(esito.id).executeAsList().single().amount_base)
    }

    @Test
    fun `i saldi esteri si convertono anche senza il servizio che scarica`() {
        val db = openDatabase(DriverFactory())
        val ledgerId = LedgerService(db).currentLedger(now).id
        contoInDollari(db, ledgerId)
        tasso(db, oggi, "USD", "EUR", 0.9)

        // Export, avvisi e budget costruiscono AccountService cosi'.
        val panoramica = AccountService(db, ledgerId, { now }, { oggi }).overview()

        assertTrue(panoramica.outsideBaseCurrency.isEmpty())
        assertEquals(90_000L, panoramica.netWorth)
    }

    private fun contoInDollari(db: MyBudgetDb, ledgerId: String): String {
        val esito = AccountService(db, ledgerId, { now }, { oggi }).create(
            AccountDraft(name = "Conto USA", typeId = Ids.scoped(ledgerId, "bank"), currency = "USD"),
            OpeningBalance.Declared(100_000, LocalDate(2026, 8, 1)),
        )
        return (esito as AccountResult.Saved).id
    }

    private fun spesa(db: MyBudgetDb, ledgerId: String, conto: String, importo: Long): TransactionDraft {
        val categoria = db.categoryQueries.selectAllCategories(ledgerId).executeAsList().first { it.kind == "expense" }.id
        return TransactionDraft(
            kind = TxnKind.EXPENSE,
            date = oggi,
            lines = listOf(LineDraft(accountId = conto, categoryId = categoria, amount = importo, currency = "USD")),
        )
    }
}
