package it.mybudget.core

import it.mybudget.core.account.AccountDraft
import it.mybudget.core.account.AccountResult
import it.mybudget.core.account.AccountService
import it.mybudget.core.account.OpeningBalance
import it.mybudget.core.db.DriverFactory
import it.mybudget.core.db.openDatabase
import it.mybudget.core.export.BackupService
import it.mybudget.core.model.TxnKind
import it.mybudget.core.setup.LedgerService
import it.mybudget.core.txn.LineDraft
import it.mybudget.core.txn.SaveResult
import it.mybudget.core.txn.TransactionDraft
import it.mybudget.core.txn.TransactionService
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BackupTest {

    private var now = 1_756_000_000_000L
    private val oggi = LocalDate(2026, 8, 31)

    @Test
    fun `il backup JSON esporta e ripristina conti e movimenti`() {
        val db1 = openDatabase(DriverFactory())
        val ledgerId = LedgerService(db1).currentLedger(now).id
        val accountService = AccountService(db1, ledgerId, { now }, { oggi })
        val txnService = TransactionService(db1, ledgerId) { now }

        val resConto = accountService.create(
            AccountDraft(
                name = "Conto Corrente",
                typeId = Ids.scoped(ledgerId, "bank"),
            ),
            OpeningBalance.Declared(100_000, oggi),
        )
        assertTrue(resConto is AccountResult.Saved)
        val contoId = resConto.id

        val resTxn = txnService.save(
            TransactionDraft(
                date = oggi,
                kind = TxnKind.EXPENSE,
                note = "Ristorante Cena",
                lines = listOf(
                    LineDraft(
                        accountId = contoId,
                        categoryId = Ids.scoped(ledgerId, "bar-e-ristoranti-ristorante"),
                        amount = -3500,
                    )
                )
            )
        )
        assertTrue(resTxn is SaveResult.Saved)

        val backupService1 = BackupService(db1, ledgerId) { now }
        val json = backupService1.generaBackup()
        assertTrue(json.contains("Ristorante Cena"))
        assertTrue(json.contains("Conto Corrente"))

        // Ripristino su un database nuovo
        val db2 = openDatabase(DriverFactory())
        val ledgerId2 = LedgerService(db2).currentLedger(now).id
        val backupService2 = BackupService(db2, ledgerId2) { now }
        val esito = backupService2.ripristinaDaJson(json)

        assertEquals(1, esito.movimenti)
        val overview2 = AccountService(db2, ledgerId2, { now }, { oggi }).overview()
        assertEquals(96_500, overview2.netWorth)
    }
}
