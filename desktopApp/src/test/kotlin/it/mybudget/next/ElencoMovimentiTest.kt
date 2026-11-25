package it.mybudget.next

import it.mybudget.core.Ids
import it.mybudget.core.account.AccountDraft
import it.mybudget.core.account.AccountService
import it.mybudget.core.db.DriverFactory
import it.mybudget.core.db.openDatabase
import it.mybudget.core.home.TxnRow
import it.mybudget.core.model.TxnKind
import it.mybudget.core.setup.LedgerService
import it.mybudget.core.txn.LineDraft
import it.mybudget.core.txn.SaveResult
import it.mybudget.core.txn.TransactionDraft
import it.mybudget.core.txn.TransactionService
import it.mybudget.next.movimenti.Colonna
import it.mybudget.next.movimenti.OperazioniElenco
import it.mybudget.next.movimenti.Ordinamento
import it.mybudget.next.movimenti.PeriodoElenco
import it.mybudget.next.movimenti.ordina
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals

class ElencoMovimentiTest {

    private fun riga(id: String, giorno: Long, importo: Long, nota: String) = TxnRow(
        lineIds = listOf("L$id"), txnId = id, date = giorno, note = nota, accountId = "A", accountName = "Banca",
        categoryId = null, categoryName = null, amount = importo, currency = "EUR", amountBase = importo, kind = TxnKind.EXPENSE,
    )

    private val righe = listOf(riga("a", 10, -500, "pane"), riga("b", 12, -12_000, "Affitto"), riga("c", 11, -500, "caffe"))

    @Test
    fun `di partenza l'ultimo movimento sta in cima`() {
        assertEquals(listOf("b", "c", "a"), ordina(righe, Ordinamento()).map { it.txnId })
    }

    @Test
    fun `il primo clic sull'importo mette prima la cifra piu' alta, a parita' il piu' recente`() {
        val o = Ordinamento().cliccando(Colonna.IMPORTO)
        assertEquals(listOf("c", "a", "b"), ordina(righe, o).map { it.txnId })
        assertEquals(listOf("b", "c", "a"), ordina(righe, o.cliccando(Colonna.IMPORTO)).map { it.txnId })
    }

    @Test
    fun `il testo si ordina dalla A alla Z senza badare alle maiuscole`() {
        assertEquals(listOf("b", "c", "a"), ordina(righe, Ordinamento().cliccando(Colonna.DESCRIZIONE)).map { it.txnId })
    }

    @Test
    fun `i periodi sono di calendario`() {
        val oggi = LocalDate(2026, 11, 25)
        assertEquals(LocalDate(2026, 10, 1), PeriodoElenco.MESE_SCORSO.range(oggi).from)
        assertEquals(LocalDate(2026, 9, 1), PeriodoElenco.ULTIMI_TRE_MESI.range(oggi).from)
        assertEquals(LocalDate(2026, 11, 30), PeriodoElenco.ULTIMI_TRE_MESI.range(oggi).to)
        assertEquals(LocalDate(2025, 1, 1), PeriodoElenco.ANNO_SCORSO.range(oggi).from)
    }

    @Test
    fun `duplicare crea un movimento nuovo con la data di oggi e lascia l'originale`() {
        val db = openDatabase(DriverFactory())
        val ledger = LedgerService(db).currentLedger(1_756_000_000_000L).id
        val conti = AccountService(db, ledger)
        conti.create(AccountDraft(name = "Banca", typeId = conti.types().first().id, currency = "EUR"))
        val conto = conti.overview().all.single { it.name == "Banca" }.id
        val txn = TransactionService(db, ledger)
        val id = (txn.save(
            TransactionDraft(
                kind = TxnKind.EXPENSE, date = LocalDate(2026, 1, 5), note = "Pieno",
                lines = listOf(LineDraft(conto, Ids.scoped(ledger, "alimentari-spesa-supermercato"), amount = -6_000)),
            )
        ) as SaveResult.Saved).id

        val copia = OperazioniElenco(txn).duplica(id, LocalDate(2026, 11, 25))
        assertIs<SaveResult.Saved>(copia)
        assertNotEquals(id, copia.id)
        assertEquals(LocalDate(2026, 11, 25), txn.load(copia.id)!!.date)
        assertEquals(LocalDate(2026, 1, 5), txn.load(id)!!.date)
        assertEquals(-6_000L, txn.load(copia.id)!!.total)
    }
}
