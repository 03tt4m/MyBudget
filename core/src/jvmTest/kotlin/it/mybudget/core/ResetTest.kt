package it.mybudget.core

import it.mybudget.core.account.AccountService
import it.mybudget.core.auth.AuthSession
import it.mybudget.core.budget.BudgetDraft
import it.mybudget.core.budget.BudgetService
import it.mybudget.core.category.CategoryService
import it.mybudget.core.claim.ClaimResult
import it.mybudget.core.claim.ClaimService
import it.mybudget.core.claim.PersonDraft
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import it.mybudget.core.db.DriverFactory
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.export.ExportRepository
import it.mybudget.core.home.DateRange
import it.mybudget.core.importer.ImportAnalyzer
import it.mybudget.core.importer.ImportPlan
import it.mybudget.core.importer.ImportRunner
import it.mybudget.core.importer.LegacyXlsxParser
import it.mybudget.core.model.CategoryKind
import it.mybudget.core.setup.LedgerService
import it.mybudget.core.setup.ResetService
import it.mybudget.core.sync.SyncEntity
import java.io.File
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate

/**
 * Svuotare tutto e ripartire.
 *
 * Le prove non sono "dopo non c'e' niente", che e' la parte facile: sono le
 * due cose che potrebbero restare indietro senza che si veda. Una tabella
 * dimenticata, che dopo un "cancella tutto" continuerebbe a tenersi dei dati
 * veri; e il segnalibro della sincronizzazione, che se sopravvivesse farebbe
 * dire al motore "ho gia' visto tutto fino a ieri" - e il giro successivo,
 * quello per cui si e' svuotato, non riporterebbe indietro niente.
 */
class ResetTest {

    private lateinit var driver: SqlDriver
    private lateinit var db: MyBudgetDb
    private lateinit var ledgerId: String
    private val now = 1_756_000_000_000L

    private val campione = File("src/jvmTest/resources/storico-campione.xlsx")

    @BeforeTest
    fun setUp() {
        driver = DriverFactory().create(null)
        db = MyBudgetDb(driver)
        ledgerId = LedgerService(db).currentLedger(now).id

        val parsed = LegacyXlsxParser().parse(campione)
        val anteprima = ImportAnalyzer(db, ledgerId).analyze(parsed)
        ImportRunner(db, ledgerId) { now }.run(
            parsed,
            ImportPlan(accountTypes = anteprima.accounts.associate { it.name to it.suggestedType }),
            campione.name,
        )

        // E poi un po' di tutto il resto, cosi' che lo svuotamento abbia
        // qualcosa da sbagliare in ognuna delle tabelle.
        val crediti = ClaimService(db, ledgerId) { now }
        val persona = (crediti.createPerson(PersonDraft(name = "Sabrina")) as ClaimResult.Saved).id
        val riga = ExportRepository(db, ledgerId)
            .voci(DateRange(LocalDate(2000, 1, 1), LocalDate(2099, 12, 31)))
            .first { it.esce }
        val credito = crediti.setClaimOnLine(riga.lineId, persona, 1_000, riga.data)
        crediti.settle((credito as ClaimResult.Saved).id, 500, riga.data)

        BudgetService(db, ledgerId) { now }.save(
            BudgetDraft(name = "Alimentari", amount = 30_000, startDate = LocalDate(2026, 1, 1))
        )
        CategoryService(db, ledgerId) { now }.createCategory(
            it.mybudget.core.category.CategoryDraft(name = "Bici", kind = CategoryKind.EXPENSE)
        )
        // Un segnalibro di sincronizzazione, come lo lascerebbe un giro vero.
        db.syncQueries.setSyncState(
            ledgerId = ledgerId,
            entity = SyncEntity.TRANSACTION.code,
            lastPulledAt = now,
            lastPushedAt = now,
            lastPulledCursor = "2026-08-28T00:00:00Z",
            lastPulledId = "un-documento",
            lastPushedId = "un-altro",
        )
    }

    private fun reset() = ResetService(db) { now }

    @Test
    fun `dopo lo svuotamento non resta niente in nessuna tabella`() {
        val quanto = reset().svuotaTutto(sessione = null)

        // Il conteggio si fa prima di cancellare, ed e' l'unica cosa che dice
        // "e' andata" a chi ha premuto un pulsante che non si vede: dopo, una
        // schermata vuota e' identica a un pulsante che non ha fatto niente.
        assertEquals(20, quanto.movimenti, "il campione ha venti movimenti: $quanto")
        assertTrue(quanto.conti > 0)
        assertEquals(1, quanto.crediti)
        assertEquals(1, quanto.budget)

        // Si guarda ogni tabella che contiene dati dell'utente, una per una:
        // contare solo i movimenti lascerebbe passare proprio la tabella
        // dimenticata che questa prova esiste per trovare.
        listOf(
            "txn", "txn_line", "txn_tag", "attachment",
            "claim", "claim_settlement", "valuation",
            "budget", "savings_goal", "recurrence", "notification_setting",
            "import_batch", "account", "person", "exchange_rate",
            "sync_outbox", "sync_state", "sync_conflict", "device",
        ).forEach { tabella ->
            assertEquals(0L, quante(tabella), "$tabella doveva essere vuota")
        }
    }

    @Test
    fun `il registro riparte con i valori di fabbrica`() {
        reset().svuotaTutto(sessione = null)

        val registro = LedgerService(db).currentLedger(now)
        assertEquals(ledgerId, registro.id, "l'identificatore del registro non cambia")

        // Categorie, tipi di conto, tag e valute tornano come al primo avvio:
        // un registro svuotato e senza niente dentro non sarebbe "come appena
        // installato", sarebbe un'app da riconfigurare a mano.
        val categorie = CategoryService(db, ledgerId) { now }
        assertTrue(categorie.tree(CategoryKind.EXPENSE).isNotEmpty())
        assertTrue(categorie.tree(CategoryKind.INCOME).isNotEmpty())
        assertTrue(AccountService(db, ledgerId).types().isNotEmpty())
        assertTrue(AccountService(db, ledgerId).currencies().isNotEmpty())

        // E quella creata a mano non c'e' piu': si riparte dall'albero
        // predefinito, non da quello che c'era.
        assertTrue(categorie.tree(CategoryKind.EXPENSE).none { it.name == "Bici" })
    }

    @Test
    fun `il segnalibro della sincronizzazione riparte da zero`() {
        reset().svuotaTutto(sessione = null)

        // E' la parte che si romperebbe in silenzio: con il segnalibro ancora
        // a ieri, il motore chiederebbe al server "cosa e' cambiato dopo ieri"
        // e si sentirebbe rispondere "niente" - e il telefono resterebbe vuoto
        // per sempre, dopo lo svuotamento fatto apposta per riempirlo.
        assertEquals(0L, quante("sync_state"))
        val stato = db.syncQueries.syncState(ledgerId, SyncEntity.TRANSACTION.code)
            .executeAsOneOrNull()
        assertTrue(
            stato == null || (stato.last_pulled_at == 0L && stato.last_pushed_at == 0L),
            "il segnalibro doveva ripartire da zero, invece dice $stato",
        )
    }

    @Test
    fun `svuotare un registro gia' vuoto non fallisce`() {
        reset().svuotaTutto(sessione = null)
        val secondo = reset().svuotaTutto(sessione = null)

        // Non e' un caso di scuola: e' il pulsante premuto due volte perche'
        // la prima non sembrava aver fatto niente.
        assertEquals(0, secondo.movimenti)
        assertNotNull(LedgerService(db).currentLedger(now))
    }

    @Test
    fun `dopo lo svuotamento si puo' importare di nuovo`() {
        reset().svuotaTutto(sessione = null)

        // La prova che conta: e' esattamente il motivo per cui lo svuotamento
        // esiste - si azzera il telefono e si ricomincia da un import.
        val parsed = LegacyXlsxParser().parse(campione)
        val anteprima = ImportAnalyzer(db, ledgerId).analyze(parsed)
        val esito = ImportRunner(db, ledgerId) { now }.run(
            parsed,
            ImportPlan(accountTypes = anteprima.accounts.associate { it.name to it.suggestedType }),
            campione.name,
        )

        assertTrue(esito.transactions > 0, "l'import doveva riscrivere i movimenti: $esito")
        assertEquals(esito.transactions.toLong(), quante("txn"))
    }

    @Test
    fun `uscendo dall'account il registro torna di nessuno`() {
        // Uscire svuota il locale e lascia il registro senza proprietario,
        // com'era al primo avvio: e' quello che permette, rientrando anche con
        // un altro account, di adottare senza discussioni il registro trovato
        // sul server.
        reset().svuotaTutto(sessione = null)

        assertEquals("", LedgerService(db).currentLedger(now).owner_uid)
        assertEquals(0L, quante("ledger_member"))
    }

    @Test
    fun `svuotare restando dentro tiene il registro intestato`() {
        val sessione = AuthSession(
            uid = "uid-matteo",
            email = "matteo@example.com",
            idToken = "t",
            refreshToken = "r",
            expiresAt = now + 3_600_000,
        )
        reset().svuotaTutto(sessione)

        // Chi svuota per ripartire da un import non sta uscendo dall'account:
        // il registro resta suo, e la riga di appartenenza pure - senza, le
        // regole rifiuterebbero proprio il giro per cui si e' svuotato.
        assertEquals("uid-matteo", LedgerService(db).currentLedger(now).owner_uid)
        assertEquals(1L, quante("ledger_member"))
    }

    @Test
    fun `onorare uno svuotamento deciso altrove si segna, e non si ripete`() {
        val quando = now + 5_000

        reset().svuotaTutto(sessione = null, svuotatoIl = quando)

        // Segnato: e' quello che evita di risvuotarsi a ogni giro trovando
        // sempre lo stesso istante sul documento del registro.
        assertEquals(quando, reset().svuotatoFinoA())
        assertEquals(0, reset().conta().movimenti)
    }

    @Test
    fun `le ricevute di quello che il server ha gia' se ne vanno con il resto`() {
        db.syncQueries.setAck(ledgerId, SyncEntity.TRANSACTION.code, "un-movimento", now)
        assertEquals(1L, quante("sync_ack"))

        reset().svuotaTutto(sessione = null)

        // Se restassero, il motore crederebbe che il server conosca gia' righe
        // che qui non esistono piu', e non le rispedirebbe mai.
        assertEquals(0L, quante("sync_ack"))
    }

    /**
     * Quante righe ci sono in una tabella, chiesto al driver.
     *
     * Passa dal driver e non da una query di SQLDelight apposta: cosi' l'elenco
     * delle tabelle da controllare e' un elenco di **nomi**, e aggiungerne una
     * costa una riga invece di una query generata. E' una prova, non codice
     * dell'applicazione: qui una stringa SQL scritta a mano va bene.
     */
    private fun quante(tabella: String): Long = driver.executeQuery(
        identifier = null,
        sql = "SELECT COUNT(*) FROM $tabella",
        mapper = { cursore ->
            QueryResult.Value(if (cursore.next().value) cursore.getLong(0) ?: 0L else 0L)
        },
        parameters = 0,
    ).value
}
