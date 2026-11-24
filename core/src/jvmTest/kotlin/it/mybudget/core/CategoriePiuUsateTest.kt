package it.mybudget.core

import it.mybudget.core.account.AccountDraft
import it.mybudget.core.account.AccountResult
import it.mybudget.core.account.AccountService
import it.mybudget.core.account.OpeningBalance
import it.mybudget.core.db.DriverFactory
import it.mybudget.core.db.openDatabase
import it.mybudget.core.model.TxnKind
import it.mybudget.core.setup.LedgerService
import it.mybudget.core.txn.LineDraft
import it.mybudget.core.txn.SuggestionService
import it.mybudget.core.txn.TransactionDraft
import it.mybudget.core.txn.TransactionService
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.DatePeriod
import kotlin.test.Test
import kotlin.test.assertEquals

class CategoriePiuUsateTest {

    @Test
    fun `le piu' usate di recente vengono prima, le vecchie non contano`() {
        val now = 1_756_000_000_000L
        val oggi = LocalDate(2026, 8, 31)
        val db = openDatabase(DriverFactory())
        val ledgerId = LedgerService(db).currentLedger(now).id
        val conto = (AccountService(db, ledgerId, { now }, { oggi })
            .create(AccountDraft(name = "Conto", typeId = Ids.scoped(ledgerId, "bank")), OpeningBalance.Declared(0, oggi))
            as AccountResult.Saved).id
        val movimenti = TransactionService(db, ledgerId) { now }
        fun spesa(categoria: String, data: LocalDate) = movimenti.save(
            TransactionDraft(
                date = data, kind = TxnKind.EXPENSE, note = "",
                lines = listOf(LineDraft(accountId = conto, categoryId = Ids.scoped(ledgerId, categoria), amount = -100)),
            )
        )
        repeat(3) { spesa("bar-e-ristoranti-ristorante", oggi) }
        spesa("alimentari-spesa-supermercato", oggi)
        // Tante, ma di un anno fa: fuori dalla finestra.
        repeat(5) { spesa("alimentari-spesa-supermercato", oggi.minus(DatePeriod(years = 1))) }

        val usate = SuggestionService(db, ledgerId).categoriePiuUsate(TxnKind.EXPENSE, oggi)

        assertEquals(
            listOf(Ids.scoped(ledgerId, "bar-e-ristoranti-ristorante"), Ids.scoped(ledgerId, "alimentari-spesa-supermercato")),
            usate,
        )
        assertEquals(emptyList(), SuggestionService(db, ledgerId).categoriePiuUsate(TxnKind.INCOME, oggi))
    }
}
