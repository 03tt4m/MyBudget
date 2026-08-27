package it.mybudget.core

import it.mybudget.core.db.Account
import it.mybudget.core.db.DriverFactory
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.db.openDatabase
import it.mybudget.core.home.DateRange
import it.mybudget.core.home.HomeRepository
import it.mybudget.core.model.TxnKind
import it.mybudget.core.recurrence.Frequenza
import it.mybudget.core.recurrence.RecurrenceDraft
import it.mybudget.core.recurrence.RecurrenceResult
import it.mybudget.core.recurrence.RecurrenceRule
import it.mybudget.core.recurrence.RecurrenceService
import it.mybudget.core.recurrence.RecurrenceTemplate
import it.mybudget.core.setup.LedgerService
import kotlinx.datetime.LocalDate
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * I pagamenti che tornano.
 *
 * Le date che si ripetono sono il posto in cui si sbaglia: il 31 di un mese che
 * ne ha 30, l'ultimo giorno di febbraio, la settimana che scavalca l'anno. Una
 * ricorrenza che sbaglia data non se ne accorge nessuno finche' non manca
 * l'affitto.
 */
class RecurrenceTest {

    private lateinit var db: MyBudgetDb
    private lateinit var ledgerId: String
    private lateinit var ricorrenti: RecurrenceService
    private lateinit var home: HomeRepository
    private val now = 1_756_000_000_000L

    @BeforeTest
    fun setUp() {
        db = openDatabase(DriverFactory())
        ledgerId = LedgerService(db).currentLedger(now).id
        ricorrenti = RecurrenceService(db, ledgerId) { now }
        home = HomeRepository(db, ledgerId)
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

    private fun modello(importo: Long = 60_000, nota: String = "Affitto") = RecurrenceTemplate(
        kind = TxnKind.EXPENSE.code,
        note = nota,
        accountId = "A_BANCA",
        categoryId = slug("casa"),
        amount = importo,
    )

    private fun crea(
        nome: String = "Affitto",
        regola: RecurrenceRule = RecurrenceRule(Frequenza.MENSILE, giornoDelMese = 5),
        inizio: LocalDate = LocalDate(2026, 1, 1),
        fine: LocalDate? = null,
        automatico: Boolean = false,
        importo: Long = 60_000,
    ): String {
        val esito = ricorrenti.save(
            RecurrenceDraft(
                name = nome, template = modello(importo), rule = regola,
                startDate = inizio, endDate = fine, autoCreate = automatico,
            )
        )
        assertTrue(esito is RecurrenceResult.Saved, "$esito")
        return esito.id
    }

    // ------------------------------------------------------------- le date

    @Test
    fun `il cinque di ogni mese e' il cinque di ogni mese`() {
        val regola = RecurrenceRule(Frequenza.MENSILE, giornoDelMese = 5)

        assertEquals(LocalDate(2026, 3, 5), regola.prossima(LocalDate(2026, 3, 1)))
        assertEquals(LocalDate(2026, 3, 5), regola.prossima(LocalDate(2026, 3, 5)))
        assertEquals(LocalDate(2026, 4, 5), regola.prossima(LocalDate(2026, 3, 6)))
        assertEquals(LocalDate(2026, 4, 5), regola.dopoDi(LocalDate(2026, 3, 5)))
    }

    @Test
    fun `il trentuno diventa l'ultimo giorno nei mesi che non ce l'hanno`() {
        val regola = RecurrenceRule(Frequenza.MENSILE, giornoDelMese = 31)

        assertEquals(LocalDate(2026, 1, 31), regola.prossima(LocalDate(2026, 1, 1)))
        assertEquals(LocalDate(2026, 2, 28), regola.dopoDi(LocalDate(2026, 1, 31)))
        assertEquals(
            LocalDate(2026, 3, 31), regola.dopoDi(LocalDate(2026, 2, 28)),
            "e a marzo torna il trentuno, invece di restare inchiodato al 28",
        )
    }

    @Test
    fun `l'ultimo giorno del mese e' l'ultimo, non il trenta`() {
        val regola = RecurrenceRule(Frequenza.MENSILE, giornoDelMese = RecurrenceRule.ULTIMO)

        assertEquals(LocalDate(2026, 2, 28), regola.prossima(LocalDate(2026, 2, 1)))
        assertEquals(LocalDate(2024, 2, 29), regola.prossima(LocalDate(2024, 2, 1)))
        assertEquals(LocalDate(2026, 4, 30), regola.prossima(LocalDate(2026, 4, 2)))
    }

    @Test
    fun `ogni due mesi salta un mese`() {
        val regola = RecurrenceRule(Frequenza.MENSILE, ogni = 2, giornoDelMese = 15)

        assertEquals(LocalDate(2026, 5, 15), regola.dopoDi(LocalDate(2026, 3, 15)))
    }

    @Test
    fun `la settimanale cade sempre nel giorno scelto`() {
        // 1 = lunedi. Il 2026-03-04 e' un mercoledi.
        val regola = RecurrenceRule(Frequenza.SETTIMANALE, giornoDellaSettimana = 1)

        val prossima = regola.prossima(LocalDate(2026, 3, 4))
        assertEquals(LocalDate(2026, 3, 9), prossima)
        assertEquals(LocalDate(2026, 3, 16), regola.dopoDi(prossima))
    }

    @Test
    fun `l'annuale torna nello stesso giorno dell'anno dopo`() {
        val regola = RecurrenceRule(Frequenza.ANNUALE, giornoDelMese = 15, mese = 3)

        assertEquals(LocalDate(2026, 3, 15), regola.prossima(LocalDate(2026, 1, 1)))
        assertEquals(LocalDate(2027, 3, 15), regola.prossima(LocalDate(2026, 3, 16)))
    }

    @Test
    fun `la regola si scrive e si rilegge uguale`() {
        val regole = listOf(
            RecurrenceRule(Frequenza.MENSILE, giornoDelMese = 5),
            RecurrenceRule(Frequenza.MENSILE, ogni = 3, giornoDelMese = RecurrenceRule.ULTIMO),
            RecurrenceRule(Frequenza.SETTIMANALE, ogni = 2, giornoDellaSettimana = 4),
            RecurrenceRule(Frequenza.ANNUALE, giornoDelMese = 15, mese = 3),
            RecurrenceRule(Frequenza.GIORNALIERA, ogni = 10),
        )

        regole.forEach { regola ->
            assertEquals(regola, RecurrenceRule.parse(regola.toRRule()), regola.toRRule())
        }
    }

    @Test
    fun `una regola che non si sa leggere non fa sparire la ricorrenza`() {
        val letta = RecurrenceRule.parse("FREQ=HOURLY;INTERVAL=abc;BYDAY=XX")

        assertEquals(Frequenza.MENSILE, letta.frequenza, "si ripiega su mensile")
        assertEquals(1, letta.ogni)
    }

    // --------------------------------------------------------- l'anagrafica

    @Test
    fun `una ricorrenza nuova sa gia' quando scade`() {
        crea(inizio = LocalDate(2026, 3, 20))

        val salvata = ricorrenti.list().single()
        assertEquals("Affitto", salvata.name)
        assertEquals(LocalDate(2026, 4, 5), salvata.nextDate, "il 5 di marzo e' passato")
        assertTrue(salvata.active)
        assertFalse(salvata.autoCreate)
    }

    @Test
    fun `senza nome, senza importo o senza conto non si salva`() {
        val esito = ricorrenti.save(
            RecurrenceDraft(
                name = "  ",
                template = RecurrenceTemplate(amount = 0, accountId = ""),
                rule = RecurrenceRule(),
                startDate = LocalDate(2026, 1, 1),
            )
        )

        assertTrue(esito is RecurrenceResult.Invalid)
        assertEquals(4, esito.problems.size, esito.problems.toString())
    }

    // ------------------------------------------------------------- l'evasione

    @Test
    fun `confermare scrive il movimento e passa alla prossima`() {
        val id = crea(inizio = LocalDate(2026, 3, 1))

        val esito = ricorrenti.confirm(id)

        assertTrue(esito is RecurrenceResult.Saved, "$esito")
        val movimento = home.transactions(
            DateRange(LocalDate(2026, 3, 1), LocalDate(2026, 3, 31))
        ).single()
        assertEquals(-60_000, movimento.amountBase)
        assertEquals("Affitto", movimento.note)

        val dopo = ricorrenti.view(id)!!
        assertEquals(LocalDate(2026, 3, 5), dopo.lastRunDate)
        assertEquals(LocalDate(2026, 4, 5), dopo.nextDate)
    }

    @Test
    fun `confermare con un importo diverso scrive quello`() {
        // La bolletta non e' mai uguale: il modello dice il previsto, non un
        // dato di fatto.
        val id = crea(nome = "Luce", inizio = LocalDate(2026, 3, 1), importo = 5_000)

        ricorrenti.confirm(id, importo = 7_350)

        val movimento = home.transactions(
            DateRange(LocalDate(2026, 3, 1), LocalDate(2026, 3, 31))
        ).single()
        assertEquals(-7_350, movimento.amountBase)
        assertEquals(5_000, ricorrenti.view(id)!!.template.amount, "il modello resta com'era")
    }

    @Test
    fun `saltare passa avanti senza scrivere niente`() {
        val id = crea(inizio = LocalDate(2026, 3, 1))

        ricorrenti.skip(id)

        assertTrue(
            home.transactions(DateRange(LocalDate(2026, 1, 1), LocalDate(2026, 12, 31))).isEmpty(),
        )
        assertEquals(LocalDate(2026, 4, 5), ricorrenti.view(id)!!.nextDate)
    }

    @Test
    fun `chi si scrive da solo recupera anche l'arretrato`() {
        // L'app resta chiusa tre mesi: le tre scadenze vanno scritte tutte e
        // tre, ognuna con la sua data, non una sola con quella di oggi.
        val id = crea(inizio = LocalDate(2026, 1, 1), automatico = true)

        val scritti = ricorrenti.runDue(LocalDate(2026, 3, 20))

        assertEquals(3, scritti)
        val date = home.transactions(
            DateRange(LocalDate(2026, 1, 1), LocalDate(2026, 12, 31))
        ).map { LocalDate.fromEpochDays(it.date.toInt()) }.sorted()
        assertEquals(
            listOf(LocalDate(2026, 1, 5), LocalDate(2026, 2, 5), LocalDate(2026, 3, 5)),
            date,
        )
        assertEquals(LocalDate(2026, 4, 5), ricorrenti.view(id)!!.nextDate)
    }

    @Test
    fun `chi ricorda soltanto non scrive niente da solo`() {
        crea(inizio = LocalDate(2026, 1, 1), automatico = false)

        assertEquals(0, ricorrenti.runDue(LocalDate(2026, 3, 20)))
        assertTrue(
            home.transactions(DateRange(LocalDate(2026, 1, 1), LocalDate(2026, 12, 31))).isEmpty(),
        )
    }

    @Test
    fun `una ricorrenza spenta non scrive e non scade`() {
        val id = crea(inizio = LocalDate(2026, 1, 1), automatico = true)
        ricorrenti.setActive(id, false)

        assertEquals(0, ricorrenti.runDue(LocalDate(2026, 3, 20)))
        assertTrue(ricorrenti.upcoming(LocalDate(2026, 3, 20)).isEmpty())
    }

    @Test
    fun `arrivata alla fine si spegne invece di restare in attesa`() {
        val id = crea(
            inizio = LocalDate(2026, 1, 1),
            fine = LocalDate(2026, 2, 28),
            automatico = true,
        )

        ricorrenti.runDue(LocalDate(2026, 6, 1))

        val dopo = ricorrenti.view(id)!!
        assertNull(dopo.nextDate, "non c'e' una prossima volta")
        assertFalse(dopo.active)
        assertEquals(2, home.transactions(
            DateRange(LocalDate(2026, 1, 1), LocalDate(2026, 12, 31))
        ).size, "gennaio e febbraio, non marzo")
    }

    // ------------------------------------------------------------ le scadenze

    @Test
    fun `le scadenze in arrivo comprendono quelle gia' passate`() {
        // Una scadenza non evasa non sparisce al tramonto: resta li' a chiedere.
        crea(nome = "Affitto", inizio = LocalDate(2026, 1, 1))
        crea(
            nome = "Netflix",
            regola = RecurrenceRule(Frequenza.MENSILE, giornoDelMese = 28),
            inizio = LocalDate(2026, 3, 1),
        )

        val scadenze = ricorrenti.upcoming(LocalDate(2026, 3, 10), entro = 30)

        assertEquals(listOf("Affitto", "Netflix"), scadenze.map { it.name })
        assertTrue(scadenze.first().scaduta(LocalDate(2026, 3, 10)), "il 5 gennaio e' passato")
        // Resta ferma al 5 gennaio e non salta a marzo: nessuno ha detto di
        // averla pagata, e spostarla avanti da sola cancellerebbe due mesi di
        // affitto non segnati fingendo che sia tutto a posto.
        assertEquals(
            LocalDate(2026, 1, 5), scadenze.first().nextDate,
            "la piu' vecchia non evasa, non l'ultima",
        )
        assertEquals(-64, scadenze.first().giorniAllaScadenza(LocalDate(2026, 3, 10)))
        assertEquals(18, scadenze.last().giorniAllaScadenza(LocalDate(2026, 3, 10)))
    }

    @Test
    fun `confermando si recupera un arretrato alla volta`() {
        val id = crea(inizio = LocalDate(2026, 1, 1))

        ricorrenti.confirm(id)
        assertEquals(
            LocalDate(2026, 2, 5), ricorrenti.view(id)!!.nextDate,
            "una scadenza per volta, con la sua data vera",
        )

        ricorrenti.confirm(id)
        assertEquals(LocalDate(2026, 3, 5), ricorrenti.view(id)!!.nextDate)

        val date = home.transactions(
            DateRange(LocalDate(2026, 1, 1), LocalDate(2026, 12, 31))
        ).map { LocalDate.fromEpochDays(it.date.toInt()) }.sorted()
        assertEquals(listOf(LocalDate(2026, 1, 5), LocalDate(2026, 2, 5)), date)
    }

    @Test
    fun `quelle troppo lontane restano fuori`() {
        crea(regola = RecurrenceRule(Frequenza.ANNUALE, giornoDelMese = 1, mese = 12),
            inizio = LocalDate(2026, 1, 1))

        assertTrue(ricorrenti.upcoming(LocalDate(2026, 3, 10), entro = 30).isEmpty())
        assertEquals(1, ricorrenti.upcoming(LocalDate(2026, 3, 10), entro = 400).size)
    }
}
