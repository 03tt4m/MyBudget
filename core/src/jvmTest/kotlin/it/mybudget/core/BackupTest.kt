package it.mybudget.core

import it.mybudget.core.account.AccountDraft
import it.mybudget.core.account.AccountResult
import it.mybudget.core.account.AccountService
import it.mybudget.core.account.OpeningBalance
import it.mybudget.core.db.Attachment
import it.mybudget.core.db.DriverFactory
import it.mybudget.core.db.Import_batch
import it.mybudget.core.db.Txn
import it.mybudget.core.db.Txn_line
import it.mybudget.core.db.Valuation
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

    @Test
    fun `il backup JSON esporta e ripristina anche allegati, valutazioni e lotti di import`() {
        val db1 = openDatabase(DriverFactory())
        val ledgerId = LedgerService(db1).currentLedger(now).id
        val accountService = AccountService(db1, ledgerId, { now }, { oggi })
        val txnService = TransactionService(db1, ledgerId) { now }

        val resConto = accountService.create(
            AccountDraft(name = "Conto Investimenti", typeId = Ids.scoped(ledgerId, "bank")),
            OpeningBalance.Declared(500_000, oggi),
        )
        assertTrue(resConto is AccountResult.Saved)
        val contoId = resConto.id

        // Un lotto di import: la transazione che ne nasce punta a questo id
        // con una chiave esterna, quindi il ripristino deve ricrearlo prima
        // di riscrivere le transazioni, non dopo.
        val batchId = "batch-test-1"
        db1.importBatchQueries.insertBatch(
            Import_batch(
                id = batchId,
                ledger_id = ledgerId,
                source = "xlsx_generic",
                file_name = "storico.xlsx",
                file_hash = null,
                imported_at = now,
                row_count = 1,
                skipped_count = 0,
                mapping_json = null,
                report_json = null,
                reverted_at = null,
                updated_at = now,
                deleted_at = null,
                modified_by = null,
            )
        )

        // Inserita a basso livello e non tramite TransactionService: e' l'unico
        // modo di collegare import_batch_id, che il servizio non espone (lo
        // valorizza solo l'importatore storico). E' proprio questa la riga la
        // cui chiave esterna verso import_batch fa fallire il ripristino se i
        // lotti non vengono riscritti per primi.
        val txnId = "txn-test-1"
        db1.txnQueries.insertTxn(
            Txn(
                id = txnId,
                ledger_id = ledgerId,
                kind = "expense",
                txn_date = oggi.toEpochDays().toLong(),
                txn_time = null,
                note = "Spesa da import",
                person_id = null,
                recurrence_id = null,
                import_batch_id = batchId,
                created_at = now,
                updated_at = now,
                deleted_at = null,
                modified_by = null,
            )
        )
        db1.txnQueries.insertTxnLine(
            Txn_line(
                id = "line-test-1",
                txn_id = txnId,
                ledger_id = ledgerId,
                account_id = contoId,
                category_id = null,
                amount = -1000,
                currency = "EUR",
                amount_base = -1000,
                base_currency = "EUR",
                applied_rate = null,
                reference_rate = null,
                entered_amount = null,
                entered_currency = null,
                direction = "out",
                line_note = null,
                sort_order = 0,
                updated_at = now,
                deleted_at = null,
                modified_by = null,
            )
        )

        db1.txnQueries.insertAttachment(
            Attachment(
                id = "att-test-1",
                txn_id = txnId,
                ledger_id = ledgerId,
                drive_file_id = "drive-abc",
                file_name = "scontrino.jpg",
                mime_type = "image/jpeg",
                size_bytes = 12345,
                local_path = null,
                uploaded_at = now,
                updated_at = now,
                deleted_at = null,
                modified_by = null,
            )
        )

        db1.valuationQueries.insertValuation(
            Valuation(
                id = "val-test-1",
                ledger_id = ledgerId,
                account_id = contoId,
                valuation_date = oggi.toEpochDays().toLong(),
                value_ = 520_000,
                currency = "EUR",
                notes = "Rivalutazione trimestrale",
                updated_at = now,
                deleted_at = null,
                modified_by = null,
            )
        )

        val backupService1 = BackupService(db1, ledgerId) { now }
        val json = backupService1.generaBackup()
        assertTrue(json.contains("scontrino.jpg"))
        assertTrue(json.contains("Rivalutazione trimestrale"))
        assertTrue(json.contains("storico.xlsx"))

        val db2 = openDatabase(DriverFactory())
        val ledgerId2 = LedgerService(db2).currentLedger(now).id
        val backupService2 = BackupService(db2, ledgerId2) { now }
        // Non deve fallire: se l'ordine di ripristino fosse sbagliato, l'inserimento
        // della transazione con import_batch_id violerebbe la chiave esterna verso
        // import_batch, che a quel punto sarebbe ancora vuota.
        backupService2.ripristinaDaJson(json)

        val attachments = db2.txnQueries.selectAllAttachments(ledgerId2).executeAsList()
        assertEquals(1, attachments.size)
        assertEquals("scontrino.jpg", attachments.first().file_name)

        val valuations = db2.valuationQueries.selectAllValuations(ledgerId2).executeAsList()
        assertEquals(1, valuations.size)
        assertEquals(520_000, valuations.first().value_)

        val batches = db2.importBatchQueries.selectAllBatches(ledgerId2).executeAsList()
        assertEquals(1, batches.size)
        assertEquals("storico.xlsx", batches.first().file_name)
    }

    @Test
    fun `il ripristino riporta la valuta base del registro di origine`() {
        val db1 = openDatabase(DriverFactory())
        val ledgerId1 = LedgerService(db1).currentLedger(now).id
        // Il registro di origine ha una valuta base diversa da quella predefinita:
        // gli importi nel backup sono gia' convertiti secondo questa.
        db1.ledgerQueries.restoreLedgerMeta(
            name = "Registro USD",
            baseCurrency = "USD",
            updatedAt = now,
            id = ledgerId1,
        )

        val backupService1 = BackupService(db1, ledgerId1) { now }
        val json = backupService1.generaBackup()
        assertTrue(json.contains("\"base_currency\": \"USD\""))

        val db2 = openDatabase(DriverFactory())
        val ledgerId2 = LedgerService(db2).currentLedger(now).id
        val primaDelRipristino = db2.ledgerQueries.selectLedgers().executeAsList().first().base_currency
        assertEquals("EUR", primaDelRipristino)

        val backupService2 = BackupService(db2, ledgerId2) { now }
        backupService2.ripristinaDaJson(json)

        val dopoIlRipristino = db2.ledgerQueries.selectLedgers().executeAsList()
            .first { it.id == ledgerId2 }.base_currency
        assertEquals("USD", dopoIlRipristino)
    }
}
