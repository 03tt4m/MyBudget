package it.mybudget.core

import it.mybudget.core.db.Account
import it.mybudget.core.db.Account_type
import it.mybudget.core.db.Claim
import it.mybudget.core.db.Claim_settlement
import it.mybudget.core.db.Currency
import it.mybudget.core.db.DriverFactory
import it.mybudget.core.db.Ledger
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.db.Person
import it.mybudget.core.db.Txn
import it.mybudget.core.db.Txn_line
import it.mybudget.core.db.openDatabase
import it.mybudget.core.model.LineDirection
import it.mybudget.core.model.TxnKind
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * I casi che il modello a righe deve reggere, presi dallo storico vero:
 * lo split su due conti, il giroconto con cambio, il credito saldato a meta',
 * la rettifica di cassa e un conto senza saldo iniziale.
 */
class DatabaseTest {

    private lateinit var db: MyBudgetDb

    private val ledgerId = "L"
    private val now = 1_756_000_000_000L
    private val today = 20_692L   // giorni epoch, agosto 2026

    @BeforeTest
    fun setUp() {
        db = openDatabase(DriverFactory())
        seed()
    }

    @AfterTest
    fun tearDown() = db.ledgerQueries.transaction { }

    private fun seed() {
        db.currencyQueries.upsertCurrency(Currency("EUR", "Euro", "€", 2, 1))
        db.currencyQueries.upsertCurrency(Currency("USD", "Dollaro USA", "$", 2, 1))
        db.ledgerQueries.insertLedger(
            Ledger(ledgerId, "Personale", "EUR", "uid-matteo", now, now, null, null, null)
        )
        accountType("T_EW", "Prepagata", liquid = 1)
        accountType("T_ST", "Credito negoziante", liquid = 0)
        account("A_REV", "Revolut", "T_EW", "EUR", opening = 10_000)
        account("A_AMZ", "Saldo Amazon", "T_ST", "EUR", opening = 3_000, liquid = 0)
        account("A_USD", "Revolut - USD", "T_EW", "USD", opening = 0)
        db.personQueries.insertPerson(Person("P_CRI", ledgerId, "CRI", null, null, 0, now, null, null))
    }

    private fun accountType(id: String, name: String, liquid: Long) =
        db.accountQueries.insertAccountType(
            Account_type(id, ledgerId, name, null, null, liquid, 1, 0, 1, 0, now, null, null)
        )

    private fun account(
        id: String,
        name: String,
        typeId: String,
        currency: String,
        opening: Long,
        liquid: Long = 1,
        needsOpening: Long = 0,
    ) = db.accountQueries.insertAccount(
        Account(
            id = id, ledger_id = ledgerId, name = name, type_id = typeId, currency = currency,
            opening_balance = opening, opening_date = 18_854L, needs_opening_balance = needsOpening,
            counts_liquidity = liquid, counts_net_worth = 1,
            archived = 0, archived_at = null, closed = 0, closed_at = null,
            low_balance_alert = null, color = null, icon = null, notes = null,
            sort_order = 0, cached_balance = 0, cached_at = null,
            updated_at = now, deleted_at = null, modified_by = null,
        )
    )

    private fun txn(id: String, kind: TxnKind, note: String, personId: String? = null) =
        db.txnQueries.insertTxn(
            Txn(id, ledgerId, kind.code, today, null, note, personId, null, null, now, now, null, null)
        )

    private fun line(
        id: String,
        txnId: String,
        accountId: String,
        amount: Long,
        currency: String = "EUR",
        amountBase: Long = amount,
        direction: LineDirection = if (amount < 0) LineDirection.OUT else LineDirection.IN,
        categoryId: String? = null,
        appliedRate: Double? = null,
        referenceRate: Double? = null,
        order: Long = 0,
    ) = db.txnQueries.insertTxnLine(
        Txn_line(
            id = id, txn_id = txnId, ledger_id = ledgerId, account_id = accountId,
            category_id = categoryId, amount = amount, currency = currency,
            amount_base = amountBase, base_currency = "EUR",
            applied_rate = appliedRate, reference_rate = referenceRate,
            entered_amount = null, entered_currency = null,
            direction = direction.code, line_note = null, sort_order = order,
            updated_at = now, deleted_at = null, modified_by = null,
        )
    )

    private fun balanceOf(accountId: String): Long =
        db.viewsQueries.accountBalance(ledgerId).executeAsList()
            .first { it.account_id == accountId }.balance

    @Test
    fun `una spesa pagata da due conti resta una sola transazione`() {
        // Il caso "Acquisto Amazon - Router": 29,94 dal credito Amazon, 55,05 da Revolut.
        txn("T1", TxnKind.EXPENSE, "Acquisto Amazon - Router")
        line("T1L1", "T1", "A_AMZ", -2_994, order = 0)
        line("T1L2", "T1", "A_REV", -5_505, order = 1)

        val lines = db.txnQueries.selectLinesOfTxn("T1").executeAsList()
        assertEquals(2, lines.size, "una transazione, due righe")
        assertEquals(-8_499, lines.sumOf { it.amount_base }, "totale 84,99 EUR")

        assertEquals(6, balanceOf("A_AMZ"))
        assertEquals(4_495, balanceOf("A_REV"))
    }

    @Test
    fun `un giroconto con cambio ha somma zero nella valuta base`() {
        txn("T2", TxnKind.TRANSFER, "Ricarica USD")
        line("T2L1", "T2", "A_REV", -5_037, "EUR", -5_037, appliedRate = 1.0, referenceRate = 1.0, order = 0)
        line("T2L2", "T2", "A_USD", 5_000, "USD", 5_037, appliedRate = 0.9926, referenceRate = 0.9950, order = 1)

        val lines = db.txnQueries.selectLinesOfTxn("T2").executeAsList()
        assertEquals(0, lines.sumOf { it.amount_base }, "il giroconto non crea ne' distrugge denaro")
        assertEquals(5_000, balanceOf("A_USD"), "il conto USD tiene i suoi dollari")

        // Il tasso subito e' peggiore di quello di riferimento: e' il costo del cambio.
        val incoming = lines.first { it.direction == LineDirection.IN.code }
        assertTrue(incoming.applied_rate!! < incoming.reference_rate!!)
    }

    @Test
    fun `un credito saldato a meta lascia scoperta la differenza`() {
        txn("T3", TxnKind.EXPENSE, "Spesa pranzo servizio", personId = "P_CRI")
        line("T3L1", "T3", "A_REV", -5_000)
        db.claimQueries.insertClaim(
            Claim("CL1", ledgerId, "T3L1", "P_CRI", 5_000, "EUR", "partial", today, null, null, now, null, null)
        )

        txn("T4", TxnKind.INCOME, "Rimborso CRI parziale", personId = "P_CRI")
        line("T4L1", "T4", "A_REV", 2_000)
        db.claimQueries.insertSettlement(
            Claim_settlement("S1", ledgerId, "CL1", "T4", 2_000, today, null, now, null, null)
        )

        val outstanding = db.viewsQueries.personBalance(ledgerId).executeAsList()
            .first { it.person_id == "P_CRI" }.outstanding
        assertEquals(3_000, outstanding, "la CRI deve ancora 30 EUR")
    }

    @Test
    fun `una rettifica di cassa e una transazione come le altre`() {
        txn("T5", TxnKind.ADJUSTMENT, "Riconteggio contanti")
        line("T5L1", "T5", "A_REV", -350)

        assertEquals(9_650, balanceOf("A_REV"))
        assertEquals(TxnKind.ADJUSTMENT, TxnKind.from(db.txnQueries.selectTxnById("T5").executeAsOne().kind))
    }

    @Test
    fun `un conto senza saldo iniziale puo andare in negativo`() {
        // Intesa Sanpaolo all'import: 2.970 EUR di storico e nessun saldo di partenza.
        account("A_ISP", "Intesa Sanpaolo", "T_EW", "EUR", opening = 0, needsOpening = 1)
        txn("T6", TxnKind.EXPENSE, "Storico importato senza saldo iniziale")
        line("T6L1", "T6", "A_ISP", -297_000)

        assertEquals(-297_000, balanceOf("A_ISP"), "nessun vincolo blocca il negativo")

        val daSistemare = db.accountQueries.selectAccountsNeedingOpeningBalance(ledgerId).executeAsList()
        assertEquals(listOf("Intesa Sanpaolo"), daSistemare.map { it.name })
    }

    @Test
    fun `il saldo iniziale si puo definire dopo, e il conto esce dalla lista`() {
        account("A_ISP", "Intesa Sanpaolo", "T_EW", "EUR", opening = 0, needsOpening = 1)
        db.accountQueries.setOpeningBalance(300_000, 18_854L, now, "A_ISP")

        assertEquals(300_000, balanceOf("A_ISP"))
        assertTrue(db.accountQueries.selectAccountsNeedingOpeningBalance(ledgerId).executeAsList().isEmpty())
    }

    @Test
    fun `archiviato e chiuso sono due spunte indipendenti`() {
        db.accountQueries.setAccountArchived(1, now, now, "A_AMZ")
        assertEquals(1, db.accountQueries.selectAccountById("A_AMZ").executeAsOne().archived)
        assertEquals(0, db.accountQueries.selectAccountById("A_AMZ").executeAsOne().closed)

        db.accountQueries.setAccountClosed(1, now, now, "A_REV")
        assertEquals(0, db.accountQueries.selectAccountById("A_REV").executeAsOne().archived)
        assertEquals(1, db.accountQueries.selectAccountById("A_REV").executeAsOne().closed)

        val attivi = db.accountQueries.selectActiveAccounts(ledgerId).executeAsList().map { it.name }
        assertEquals(listOf("Revolut - USD"), attivi, "entrambi spariscono dalle liste di inserimento")

        // ...ma l'operazione e' reversibile e lo storico resta.
        db.accountQueries.setAccountArchived(0, null, now, "A_AMZ")
        assertEquals(2, db.accountQueries.selectActiveAccounts(ledgerId).executeAsList().size)
    }

    @Test
    fun `le cancellazioni sono logiche, mai fisiche`() {
        txn("T7", TxnKind.EXPENSE, "Da cancellare")
        line("T7L1", "T7", "A_REV", -1_000)
        assertEquals(9_000, balanceOf("A_REV"))

        db.txnQueries.softDeleteTxn(now, now, "T7")
        db.txnQueries.softDeleteLinesOfTxn(now, now, "T7")

        assertEquals(10_000, balanceOf("A_REV"), "la riga cancellata non pesa piu' sul saldo")
        assertTrue(
            db.txnQueries.selectTxnById("T7").executeAsOne().deleted_at != null,
            "ma il record c'e' ancora, altrimenti la sync non saprebbe propagare la cancellazione",
        )
    }
}
