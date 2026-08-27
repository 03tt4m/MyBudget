package it.mybudget.core

import it.mybudget.core.claim.ClaimResult
import it.mybudget.core.claim.ClaimService
import it.mybudget.core.claim.PersonDraft
import it.mybudget.core.claim.RefundDecision
import it.mybudget.core.claim.RefundMigration
import it.mybudget.core.db.Account
import it.mybudget.core.db.DriverFactory
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.db.openDatabase
import it.mybudget.core.model.ClaimStatus
import it.mybudget.core.model.TxnKind
import it.mybudget.core.setup.LedgerService
import it.mybudget.core.txn.LineDraft
import it.mybudget.core.txn.SaveResult
import it.mybudget.core.txn.TransactionDraft
import it.mybudget.core.txn.TransactionService
import kotlinx.datetime.LocalDate
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * La conversione dei rimborsi dello storico in crediti.
 *
 * Quello che conta qui non e' che scriva, ma che **non proponga cose
 * sbagliate**: su trecento righe un abbinamento sciocco accettato senza
 * guardare e' peggio di trecento rimborsi lasciati come sono.
 */
class RefundMigrationTest {

    private lateinit var db: MyBudgetDb
    private lateinit var ledgerId: String
    private lateinit var crediti: ClaimService
    private lateinit var movimenti: TransactionService
    private lateinit var migrazione: RefundMigration
    private val now = 1_756_000_000_000L
    private val oggi = LocalDate(2026, 8, 26)

    @BeforeTest
    fun setUp() {
        db = openDatabase(DriverFactory())
        ledgerId = LedgerService(db).currentLedger(now).id
        crediti = ClaimService(db, ledgerId) { now }
        movimenti = TransactionService(db, ledgerId) { now }
        migrazione = RefundMigration(db, ledgerId) { now }
        conto()
    }

    private fun slug(s: String) = Ids.scoped(ledgerId, s)

    private fun conto() {
        db.accountQueries.insertAccount(
            Account(
                id = "A_BANCA", ledger_id = ledgerId, name = "Conto",
                type_id = Ids.scoped(ledgerId, "bank"), currency = "EUR",
                opening_balance = 0, opening_date = 0, needs_opening_balance = 1,
                counts_liquidity = 1, counts_net_worth = 1,
                archived = 0, archived_at = null, closed = 0, closed_at = null,
                low_balance_alert = null, color = null, icon = null, notes = null,
                sort_order = 0, cached_balance = 0, cached_at = null,
                updated_at = now, deleted_at = null, modified_by = null,
            )
        )
    }

    /** Una spesa dello storico: restituisce l'id della sua riga. */
    private fun spesa(centesimi: Long, nota: String, quando: LocalDate): String {
        val esito = movimenti.save(
            TransactionDraft(
                kind = TxnKind.EXPENSE, date = quando, note = nota,
                lines = listOf(LineDraft("A_BANCA", slug("alimentari"), amount = -centesimi)),
            )
        )
        assertTrue(esito is SaveResult.Saved, "$esito")
        return db.txnQueries.selectLinesOfTxn(esito.id).executeAsList().single().id
    }

    /** Un'entrata nella categoria Rimborsi, come le ha lasciate l'import. */
    private fun rimborso(centesimi: Long, nota: String, quando: LocalDate): String {
        val esito = movimenti.save(
            TransactionDraft(
                kind = TxnKind.INCOME, date = quando, note = nota,
                lines = listOf(LineDraft("A_BANCA", slug("in-rimborsi"), amount = centesimi)),
            )
        )
        assertTrue(esito is SaveResult.Saved, "$esito")
        return esito.id
    }

    // ---------------------------------------------------------- cosa propone

    @Test
    fun `una spesa dello stesso importo poco prima viene proposta`() {
        val riga = spesa(4_500, "Biglietti treno", LocalDate(2026, 5, 10))
        rimborso(4_500, "Rimborso biglietti Sabrina", LocalDate(2026, 5, 14))

        val proposta = migrazione.candidates().single()

        assertEquals(1, proposta.matches.size)
        val abbinata = proposta.matches.single()
        assertEquals(riga, abbinata.lineId)
        assertTrue(abbinata.reason.contains("stesso importo"), abbinata.reason)
        assertTrue(abbinata.reason.contains("4 giorni prima"), abbinata.reason)
    }

    @Test
    fun `una spesa successiva al rimborso non viene proposta`() {
        // Si viene rimborsati dopo aver speso, non prima.
        spesa(4_500, "Biglietti treno", LocalDate(2026, 5, 20))
        rimborso(4_500, "Rimborso biglietti", LocalDate(2026, 5, 14))

        assertTrue(migrazione.candidates().single().matches.isEmpty())
    }

    @Test
    fun `una spesa di un anno prima non viene proposta, anche con lo stesso importo`() {
        // Stesso importo a un anno di distanza e' una coincidenza.
        spesa(4_500, "Biglietti treno", LocalDate(2025, 5, 10))
        rimborso(4_500, "Rimborso biglietti", LocalDate(2026, 5, 14))

        assertTrue(migrazione.candidates().single().matches.isEmpty())
    }

    @Test
    fun `senza lo stesso importo servono le parole in comune`() {
        spesa(9_900, "Cena di gruppo al ristorante", LocalDate(2026, 5, 10))
        spesa(9_900, "Benzina", LocalDate(2026, 5, 11))
        rimborso(3_000, "Rimborso cena gruppo", LocalDate(2026, 5, 14))

        val abbinate = migrazione.candidates().single().matches

        assertEquals(1, abbinate.size, "la benzina non c'entra niente")
        assertTrue(abbinate.single().note!!.startsWith("Cena"))
    }

    @Test
    fun `la spesa piu' probabile sta per prima`() {
        val stessoImporto = spesa(4_500, "Roba varia", LocalDate(2026, 5, 1))
        spesa(9_900, "Cena gruppo ristorante", LocalDate(2026, 5, 13))
        rimborso(4_500, "Rimborso cena gruppo", LocalDate(2026, 5, 14))

        val abbinate = migrazione.candidates().single().matches

        assertEquals(2, abbinate.size, "tutte e due sono possibili")
        assertEquals(
            stessoImporto, abbinate.first().lineId,
            "l'importo uguale conta piu' di due parole in comune",
        )
    }

    @Test
    fun `una riga gia' marcata come credito non viene riproposta`() {
        val riga = spesa(4_500, "Biglietti treno", LocalDate(2026, 5, 10))
        val persona = (crediti.createPerson(PersonDraft(name = "Sabrina")) as ClaimResult.Saved).id
        crediti.setClaimOnLine(riga, persona, 4_500, LocalDate(2026, 5, 10))
        rimborso(4_500, "Rimborso biglietti", LocalDate(2026, 5, 14))

        assertTrue(migrazione.candidates().single().matches.isEmpty())
    }

    @Test
    fun `un'entrata che non e' un rimborso non viene toccata`() {
        movimenti.save(
            TransactionDraft(
                kind = TxnKind.INCOME, date = LocalDate(2026, 5, 14), note = "Stipendio",
                lines = listOf(LineDraft("A_BANCA", slug("in-redditi"), amount = 150_000)),
            )
        )

        assertTrue(migrazione.candidates().isEmpty())
    }

    @Test
    fun `un rimborso che salda gia' qualcosa non si riconverte`() {
        // Nato con la nuova app, oppure convertito in un passaggio precedente:
        // rifarlo creerebbe un secondo credito per gli stessi soldi.
        val riga = spesa(4_500, "Biglietti", LocalDate(2026, 5, 10))
        val persona = (crediti.createPerson(PersonDraft(name = "Sabrina")) as ClaimResult.Saved).id
        val credito = (crediti.setClaimOnLine(riga, persona, 4_500, LocalDate(2026, 5, 10))
            as ClaimResult.Saved).id
        crediti.settleMany(listOf(credito), 4_500, LocalDate(2026, 5, 14), accountId = "A_BANCA")

        assertTrue(migrazione.candidates().isEmpty())
    }

    // ---------------------------------------------------------- chi ha reso

    @Test
    fun `la persona si deduce dalla parola che ricorre nei rimborsi`() {
        spesa(1_000, "Spesa", LocalDate(2026, 1, 1))
        rimborso(1_000, "Rimborso CRI trasferta", LocalDate(2026, 2, 1))
        rimborso(2_000, "Rimborso CRI materiale", LocalDate(2026, 3, 1))
        rimborso(3_000, "CRI corso", LocalDate(2026, 4, 1))

        val proposte = migrazione.candidates()

        assertTrue(proposte.all { it.suggestedPerson == "Cri" }, proposte.map { it.suggestedPerson }.toString())
    }

    @Test
    fun `una parola che compare una volta sola non e' un nome`() {
        spesa(1_000, "Spesa", LocalDate(2026, 1, 1))
        rimborso(1_000, "Rimborso occhiali", LocalDate(2026, 2, 1))

        assertNull(migrazione.candidates().single().suggestedPerson)
    }

    // ------------------------------------------------------------- scrittura

    @Test
    fun `applicando si crea la persona, il credito e la saldatura`() {
        val riga = spesa(4_500, "Biglietti treno", LocalDate(2026, 5, 10))
        val entrata = rimborso(4_500, "Rimborso biglietti", LocalDate(2026, 5, 14))

        val esito = migrazione.apply(listOf(RefundDecision(entrata, "Sabrina", riga)))

        assertTrue(esito.problems.isEmpty(), esito.problems.toString())
        assertEquals(1, esito.claims)
        assertEquals(1, esito.people)

        val credito = crediti.claimOfLine(riga)!!
        assertEquals("Sabrina", credito.personName)
        assertEquals(4_500, credito.expected)
        assertEquals(4_500, credito.settled, "quei soldi erano gia' rientrati")
        assertEquals(ClaimStatus.SETTLED, credito.status)
        assertEquals(entrata, credito.settledByTxnId, "e si risale all'entrata di allora")
        assertEquals(0, crediti.totalOutstanding(), "non si riapre niente")
    }

    @Test
    fun `una persona che esiste gia' non si duplica`() {
        crediti.createPerson(PersonDraft(name = "Sabrina"))
        val riga = spesa(4_500, "Biglietti", LocalDate(2026, 5, 10))
        val entrata = rimborso(4_500, "Rimborso biglietti", LocalDate(2026, 5, 14))

        val esito = migrazione.apply(listOf(RefundDecision(entrata, "sabrina", riga)))

        assertEquals(0, esito.people, "e nemmeno scrivendola in minuscolo")
        assertEquals(1, crediti.people().size)
    }

    @Test
    fun `se il rimborso e' minore della spesa si aspetta indietro solo quello`() {
        // Una cena da sessanta pagata tutta tu, di cui ne tornano venti.
        val riga = spesa(6_000, "Cena", LocalDate(2026, 5, 10))
        val entrata = rimborso(2_000, "Rimborso cena", LocalDate(2026, 5, 14))

        migrazione.apply(listOf(RefundDecision(entrata, "Sabrina", riga)))

        val credito = crediti.claimOfLine(riga)!!
        assertEquals(2_000, credito.expected, "non i sessanta della spesa")
        assertEquals(ClaimStatus.SETTLED, credito.status)
    }

    @Test
    fun `due rimborsi non possono prendersi la stessa spesa`() {
        val riga = spesa(4_500, "Biglietti", LocalDate(2026, 5, 10))
        val primo = rimborso(4_500, "Rimborso biglietti", LocalDate(2026, 5, 14))
        val secondo = rimborso(4_500, "Rimborso biglietti ancora", LocalDate(2026, 5, 15))

        val esito = migrazione.apply(
            listOf(
                RefundDecision(primo, "Sabrina", riga),
                RefundDecision(secondo, "Marco", riga),
            )
        )

        assertEquals(1, esito.claims, "il secondo avrebbe riscritto il credito del primo")
        assertEquals(1, esito.problems.size)
        assertEquals("Sabrina", crediti.claimOfLine(riga)!!.personName)
    }

    // ------------------------------------------------------------- si disfa

    @Test
    fun `la migrazione si annulla e i rimborsi tornano da convertire`() {
        val riga = spesa(4_500, "Biglietti", LocalDate(2026, 5, 10))
        val entrata = rimborso(4_500, "Rimborso biglietti", LocalDate(2026, 5, 14))
        val lotto = migrazione.apply(listOf(RefundDecision(entrata, "Sabrina", riga))).batchId

        assertEquals(1, migrazione.revert(lotto))

        assertNull(crediti.claimOfLine(riga), "il credito non c'e' piu'")
        assertEquals(0, crediti.claims().size)
        assertEquals(1, migrazione.candidates().size, "e il rimborso e' di nuovo da convertire")
        assertEquals(1, crediti.people().size, "la persona resta: puo' avere altri crediti")
    }

    @Test
    fun `annullare due volte non fa danni`() {
        val riga = spesa(4_500, "Biglietti", LocalDate(2026, 5, 10))
        val entrata = rimborso(4_500, "Rimborso biglietti", LocalDate(2026, 5, 14))
        val lotto = migrazione.apply(listOf(RefundDecision(entrata, "Sabrina", riga))).batchId

        migrazione.revert(lotto)

        assertEquals(0, migrazione.revert(lotto))
    }
}
