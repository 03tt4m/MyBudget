package it.mybudget.core

import it.mybudget.core.account.AccountDraft
import it.mybudget.core.account.AccountResult
import it.mybudget.core.account.AccountService
import it.mybudget.core.account.OpeningBalance
import it.mybudget.core.db.DriverFactory
import it.mybudget.core.db.openDatabase
import it.mybudget.core.home.DateRange
import it.mybudget.core.home.HomeRepository
import it.mybudget.core.model.TxnKind
import it.mybudget.core.setup.LedgerService
import it.mybudget.core.txn.LineDraft
import it.mybudget.core.txn.TransactionDraft
import it.mybudget.core.txn.TransactionService
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CalendarioTest {

    @Test
    fun `i giorni sommati fanno i totali della home, i giroconti non contano`() {
        val now = 1_756_000_000_000L
        val oggi = LocalDate(2026, 8, 31)
        val db = openDatabase(DriverFactory())
        val ledgerId = LedgerService(db).currentLedger(now).id
        val conti = AccountService(db, ledgerId, { now }, { oggi })
        fun conto(nome: String) = (conti.create(
            AccountDraft(name = nome, typeId = Ids.scoped(ledgerId, "bank")), OpeningBalance.Declared(0, LocalDate(2026, 1, 1)),
        ) as AccountResult.Saved).id
        val a = conto("A"); val b = conto("B")
        val movimenti = TransactionService(db, ledgerId) { now }
        val spesa = Ids.scoped(ledgerId, "bar-e-ristoranti-ristorante")
        fun salva(giorno: Int, kind: TxnKind, vararg righe: LineDraft) =
            movimenti.save(TransactionDraft(date = LocalDate(2026, 8, giorno), kind = kind, note = "", lines = righe.toList()))

        // Una spesa divisa in due voci lo stesso giorno: un movimento, due importi.
        salva(3, TxnKind.EXPENSE, LineDraft(a, spesa, -1_000), LineDraft(a, spesa, -500))
        salva(3, TxnKind.EXPENSE, LineDraft(b, spesa, -200))
        salva(10, TxnKind.TRANSFER, LineDraft(a, null, -5_000), LineDraft(b, null, 5_000))

        val home = HomeRepository(db, ledgerId)
        val agosto = DateRange(LocalDate(2026, 8, 1), LocalDate(2026, 8, 31))
        val giorni = home.calendario(agosto)

        val tre = giorni.getValue(LocalDate(2026, 8, 3).toEpochDays().toLong())
        assertEquals(1_700L, tre.uscite)
        assertEquals(0L, tre.entrate)
        assertEquals(2, tre.movimenti)
        assertNull(giorni[LocalDate(2026, 8, 10).toEpochDays().toLong()], "un giroconto non e' ne' entrata ne' uscita")

        val riepilogo = home.summary(agosto)
        assertEquals(riepilogo.expense, giorni.values.sumOf { it.uscite })
        assertEquals(riepilogo.income, giorni.values.sumOf { it.entrate })
    }
}
