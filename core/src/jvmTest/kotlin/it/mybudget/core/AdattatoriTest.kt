package it.mybudget.core

import it.mybudget.core.account.AccountDraft
import it.mybudget.core.account.AccountResult
import it.mybudget.core.account.AccountService
import it.mybudget.core.account.OpeningBalance
import it.mybudget.core.claim.ClaimResult
import it.mybudget.core.claim.ClaimService
import it.mybudget.core.claim.PersonDraft
import it.mybudget.core.db.DriverFactory
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.db.openDatabase
import it.mybudget.core.model.TxnKind
import it.mybudget.core.setup.LedgerService
import it.mybudget.core.sync.AdattatoreCrediti
import it.mybudget.core.sync.AdattatoreSaldature
import it.mybudget.core.sync.SyncEntity
import it.mybudget.core.sync.SyncRecord
import it.mybudget.core.sync.SyncValue
import it.mybudget.core.txn.LineDraft
import it.mybudget.core.txn.SaveResult
import it.mybudget.core.txn.TransactionDraft
import it.mybudget.core.txn.TransactionService
import kotlinx.datetime.LocalDate
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * I due adattatori con un prerequisito obbligatorio: un credito senza la riga
 * o la persona a cui punta, e una saldatura senza il credito che salda.
 *
 * E' la prova diretta del difetto segnalato: prima di questa correzione
 * `scrivi()` non scriveva niente e non lo diceva a nessuno - il chiamante
 * credeva che fosse andata, e il credito spariva per sempre dal dispositivo
 * che lo riceveva prima della riga. Qui si controlla che `scrivi()` dica di
 * no quando manca il prerequisito, e di si' - scrivendo davvero - quando c'e'.
 */
class AdattatoriTest {

    private lateinit var db: MyBudgetDb
    private lateinit var ledgerId: String
    private val now = 1_756_000_000_000L
    private val oggi = LocalDate(2026, 8, 31)

    @BeforeTest
    fun setUp() {
        db = openDatabase(DriverFactory())
        ledgerId = LedgerService(db).currentLedger(now).id
    }

    private fun creditoRecord(id: String, lineId: String, personId: String) = SyncRecord(
        entity = SyncEntity.CLAIM,
        id = id,
        updatedAt = now,
        deleted = false,
        fields = mapOf(
            "txn_line_id" to SyncValue.Testo(lineId),
            "person_id" to SyncValue.Testo(personId),
            "expected_amount" to SyncValue.Numero(1_000),
            "currency" to SyncValue.Testo("EUR"),
            "status" to SyncValue.Testo("open"),
            "opened_date" to SyncValue.Numero(oggi.toEpochDays().toLong()),
        ),
    )

    @Test
    fun `un credito senza la riga o la persona in locale non si scrive, e lo dice`() {
        val adattatore = AdattatoreCrediti(db, ledgerId)
        val record = creditoRecord("credito-1", lineId = "riga-inesistente", personId = "persona-inesistente")

        val scritto = adattatore.scrivi(record)

        assertFalse(scritto, "manca sia la riga che la persona: non deve scrivere")
        assertEquals(null, db.claimQueries.selectClaimById("credito-1").executeAsOneOrNull())
    }

    @Test
    fun `un credito con riga e persona gia' in locale si scrive`() {
        val conti = AccountService(db, ledgerId, { now }, { oggi })
        val movimenti = TransactionService(db, ledgerId) { now }
        val crediti = ClaimService(db, ledgerId) { now }

        val esitoConto = conti.create(
            AccountDraft(name = "Conto", typeId = Ids.scoped(ledgerId, "bank")),
            OpeningBalance.Declared(100_000, oggi),
        )
        assertTrue(esitoConto is AccountResult.Saved, "$esitoConto")
        val contoId = esitoConto.id

        val esitoTxn = movimenti.save(
            TransactionDraft(
                date = oggi, kind = TxnKind.EXPENSE, note = "Cena",
                lines = listOf(
                    LineDraft(
                        accountId = contoId,
                        categoryId = Ids.scoped(ledgerId, "bar-e-ristoranti-ristorante"),
                        amount = -6_000,
                    )
                ),
            )
        )
        assertTrue(esitoTxn is SaveResult.Saved, "$esitoTxn")
        val txnId = esitoTxn.id
        val lineId = db.txnQueries.selectLinesOfTxn(txnId).executeAsList().single().id

        val personId = (crediti.createPerson(PersonDraft(name = "Sabrina")) as ClaimResult.Saved).id

        val adattatore = AdattatoreCrediti(db, ledgerId)
        val scritto = adattatore.scrivi(creditoRecord("credito-2", lineId, personId))

        assertTrue(scritto)
        val salvato = db.claimQueries.selectClaimById("credito-2").executeAsOneOrNull()
        assertEquals(lineId, salvato?.txn_line_id)
        assertEquals(personId, salvato?.person_id)
    }

    @Test
    fun `una saldatura senza il credito in locale non si scrive, e lo dice`() {
        val adattatore = AdattatoreSaldature(db, ledgerId)
        val record = SyncRecord(
            entity = SyncEntity.CLAIM_SETTLEMENT,
            id = "saldatura-1",
            updatedAt = now,
            deleted = false,
            fields = mapOf(
                "claim_id" to SyncValue.Testo("credito-inesistente"),
                "amount" to SyncValue.Numero(1_000),
                "settled_date" to SyncValue.Numero(oggi.toEpochDays().toLong()),
            ),
        )

        val scritto = adattatore.scrivi(record)

        assertFalse(scritto, "manca il credito che dovrebbe saldare: non deve scrivere")
        assertEquals(null, db.syncQueries.syncClaimSettlementById("saldatura-1").executeAsOneOrNull())
    }
}
