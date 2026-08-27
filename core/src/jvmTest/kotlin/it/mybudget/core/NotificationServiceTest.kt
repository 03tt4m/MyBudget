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
import it.mybudget.core.notify.NotificationFrequency
import it.mybudget.core.notify.NotificationKind
import it.mybudget.core.notify.NotificationService
import it.mybudget.core.notify.NotificationSetting
import it.mybudget.core.recurrence.Frequenza
import it.mybudget.core.recurrence.RecurrenceDraft
import it.mybudget.core.recurrence.RecurrenceRule
import it.mybudget.core.recurrence.RecurrenceService
import it.mybudget.core.recurrence.RecurrenceTemplate
import it.mybudget.core.setup.LedgerService
import it.mybudget.core.txn.LineDraft
import it.mybudget.core.txn.SaveResult
import it.mybudget.core.txn.TransactionDraft
import it.mybudget.core.txn.TransactionService
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Quando scatta un avviso e quando no.
 *
 * E' la parte che sta nel core apposta: "il conto e' sotto soglia" e "sono
 * passati cinque giorni" sono domande sui dati, e una notifica che arriva
 * quando non doveva si spegne e non si riaccende piu'.
 */
class NotificationServiceTest {

    private lateinit var db: MyBudgetDb
    private lateinit var ledgerId: String
    private lateinit var avvisi: NotificationService
    private lateinit var conti: AccountService
    private lateinit var crediti: ClaimService
    private lateinit var movimenti: TransactionService

    private val now = 1_756_000_000_000L
    private val oggi = LocalDate(2026, 8, 26)

    /** Il giorno in cui cade [now], calcolato come lo calcola il servizio. */
    private val giornoDiNow = kotlin.time.Instant.fromEpochMilliseconds(now)
        .toLocalDateTime(TimeZone.currentSystemDefault()).date

    @BeforeTest
    fun setUp() {
        db = openDatabase(DriverFactory())
        ledgerId = LedgerService(db).currentLedger(now).id
        avvisi = NotificationService(db, ledgerId) { now }
        conti = AccountService(db, ledgerId, { now }, { oggi })
        crediti = ClaimService(db, ledgerId) { now }
        movimenti = TransactionService(db, ledgerId) { now }
    }

    private fun slug(s: String) = Ids.scoped(ledgerId, s)

    private fun conto(
        nome: String = "Conto",
        tipo: String = "bank",
        saldo: Long = 100_000,
        soglia: Long? = null,
    ): String {
        val esito = conti.create(
            AccountDraft(name = nome, typeId = slug(tipo), lowBalanceAlert = soglia),
            OpeningBalance.Declared(saldo, LocalDate(2020, 1, 1)),
        )
        assertTrue(esito is AccountResult.Saved, "$esito")
        return esito.id
    }

    private fun spesa(contoId: String, centesimi: Long, quando: LocalDate, categoria: String = "alimentari") {
        val esito = movimenti.save(
            TransactionDraft(
                kind = TxnKind.EXPENSE, date = quando, note = "Spesa",
                lines = listOf(LineDraft(contoId, slug(categoria), amount = -centesimi)),
            )
        )
        assertTrue(esito is SaveResult.Saved, "$esito")
    }

    private fun accendi(tipo: NotificationKind, soglia: Long? = null, ora: Int = 0) {
        val impostazione = avvisi.settings().first { it.kind == tipo }
        avvisi.update(
            impostazione.copy(
                enabled = true,
                timeOfDay = ora,
                threshold = soglia ?: impostazione.threshold,
            )
        )
    }

    /** Accende il promemoria e gli mette la cadenza da provare. */
    private fun cadenza(
        frequenza: NotificationFrequency,
        ogniQuantiGiorni: Int = 1,
        giornoDellaSettimana: Int? = null,
        giornoDelMese: Int? = null,
    ) {
        accendi(NotificationKind.DAILY_REMINDER)
        val impostazione = avvisi.settings().first { it.kind == NotificationKind.DAILY_REMINDER }
        avvisi.update(
            impostazione.copy(
                frequency = frequenza,
                intervalDays = ogniQuantiGiorni,
                dayOfWeek = giornoDellaSettimana,
                dayOfMonth = giornoDelMese,
            )
        )
    }

    // ---------------------------------------------------------- le regolazioni

    @Test
    fun `ci sono tutti e dieci, spenti, prima che si tocchi niente`() {
        val elenco = avvisi.settings()

        assertEquals(NotificationKind.entries.size, elenco.size)
        assertTrue(elenco.none { it.enabled })
        assertEquals(
            30, elenco.first { it.kind == NotificationKind.STALE_CLAIM }.threshold,
            "e con la soglia di partenza del loro tipo",
        )
    }

    @Test
    fun `quello che si regola si ritrova`() {
        accendi(NotificationKind.INACTIVITY, soglia = 9, ora = 8 * 60)

        val salvato = avvisi.settings().first { it.kind == NotificationKind.INACTIVITY }
        assertTrue(salvato.enabled)
        assertEquals(9, salvato.threshold)
        assertEquals(8 * 60, salvato.timeOfDay)
    }

    @Test
    fun `spento non dice niente`() {
        conto(saldo = 100, soglia = 50_000)

        assertTrue(avvisi.due(oggi, minuteOfDay = 23 * 60).isEmpty())
    }

    // ------------------------------------------------------------- l'orario

    @Test
    fun `prima dell'ora scelta non scatta`() {
        accendi(NotificationKind.DAILY_REMINDER, ora = 20 * 60 + 30)

        assertTrue(avvisi.due(oggi, minuteOfDay = 9 * 60).isEmpty())
        assertEquals(1, avvisi.due(oggi, minuteOfDay = 21 * 60).size)
    }

    @Test
    fun `una volta detto non si ripete lo stesso giorno`() {
        // Il controllo gira ogni ora: senza questo freno sarebbero ventiquattro
        // notifiche identiche, e il modo piu' rapido per farsele spegnere.
        accendi(NotificationKind.DAILY_REMINDER)
        assertEquals(1, avvisi.due(giornoDiNow, minuteOfDay = 12 * 60).size)

        avvisi.markFired(NotificationKind.DAILY_REMINDER)

        assertTrue(avvisi.due(giornoDiNow, minuteOfDay = 13 * 60).isEmpty())
    }

    @Test
    fun `un avviso che aspetta il suo modulo non scatta nemmeno se acceso`() {
        accendi(NotificationKind.VALUATION_DUE)

        assertTrue(avvisi.due(oggi, minuteOfDay = 23 * 60).isEmpty())
    }

    @Test
    fun `il pagamento in scadenza avvisa prima, e prima ancora quello scaduto`() {
        val c = conto()
        val ricorrenti = RecurrenceService(db, ledgerId) { now }
        ricorrenti.save(
            RecurrenceDraft(
                name = "Affitto",
                template = RecurrenceTemplate(
                    accountId = c, categoryId = slug("casa"), amount = 60_000,
                ),
                rule = RecurrenceRule(Frequenza.MENSILE, giornoDelMese = 5),
                startDate = LocalDate(2026, 8, 1),
            )
        )
        accendi(NotificationKind.RECURRENCE_DUE, soglia = 3)

        assertTrue(
            avvisi.due(LocalDate(2026, 8, 1), 12 * 60).isEmpty(),
            "a quattro giorni non ancora",
        )

        val scattato = avvisi.due(LocalDate(2026, 8, 3), 12 * 60).single()
        assertEquals(NotificationKind.RECURRENCE_DUE, scattato.kind)
        assertTrue(scattato.title.contains("fra 2 giorni"), scattato.title)
        assertTrue(scattato.text.contains("600,00"), scattato.text)
    }

    // ------------------------------------------------------------- la cadenza

    @Test
    fun `ogni tre giorni vuol dire zitti per due`() {
        cadenza(NotificationFrequency.DAILY, ogniQuantiGiorni = 3)

        assertEquals(1, avvisi.due(giornoDiNow, 12 * 60).size, "la prima volta parla")
        avvisi.markFired(NotificationKind.DAILY_REMINDER)

        assertTrue(
            avvisi.due(giornoDiNow.plus(DatePeriod(days = 1)), 12 * 60).isEmpty(),
            "il giorno dopo no",
        )
        assertTrue(
            avvisi.due(giornoDiNow.plus(DatePeriod(days = 2)), 12 * 60).isEmpty(),
            "nemmeno quello dopo ancora",
        )
        assertEquals(
            1, avvisi.due(giornoDiNow.plus(DatePeriod(days = 3)), 12 * 60).size,
            "al terzo ritorna",
        )
    }

    @Test
    fun `tutte le domeniche vuol dire la domenica e basta`() {
        cadenza(NotificationFrequency.WEEKLY, giornoDellaSettimana = 7)

        assertTrue(avvisi.due(LocalDate(2026, 8, 29), 12 * 60).isEmpty(), "il sabato no")
        assertEquals(1, avvisi.due(LocalDate(2026, 8, 30), 12 * 60).size, "la domenica si'")
    }

    @Test
    fun `senza un giorno scelto la settimana parte dalla prima occasione`() {
        // E' il comportamento di prima, ed e' anche quello che non fa saltare
        // una settimana intera se il telefono era spento proprio quel giorno.
        cadenza(NotificationFrequency.WEEKLY)

        assertEquals(1, avvisi.due(LocalDate(2026, 8, 26), 12 * 60).size)
    }

    @Test
    fun `l'ultimo del mese si trova anche a febbraio`() {
        cadenza(
            NotificationFrequency.MONTHLY,
            giornoDelMese = NotificationSetting.ULTIMO_DEL_MESE,
        )

        assertTrue(avvisi.due(LocalDate(2027, 2, 27), 12 * 60).isEmpty(), "il 27 non e' l'ultimo")
        assertEquals(1, avvisi.due(LocalDate(2027, 2, 28), 12 * 60).size)
        assertEquals(
            1, avvisi.due(LocalDate(2028, 2, 29), 12 * 60).size,
            "e negli anni bisestili e' il 29",
        )
    }

    @Test
    fun `il trentuno in un mese che non ce l'ha diventa l'ultimo giorno`() {
        // Preso alla lettera vorrebbe dire un avviso che a febbraio, aprile,
        // giugno, settembre e novembre non arriva mai.
        cadenza(NotificationFrequency.MONTHLY, giornoDelMese = 31)

        assertEquals(1, avvisi.due(LocalDate(2027, 4, 30), 12 * 60).size)
        assertTrue(avvisi.due(LocalDate(2027, 4, 29), 12 * 60).isEmpty())
    }

    @Test
    fun `la cadenza si ritrova come la si e' lasciata`() {
        cadenza(NotificationFrequency.WEEKLY, giornoDellaSettimana = 3)

        val salvata = avvisi.settings().first { it.kind == NotificationKind.DAILY_REMINDER }
        assertEquals(NotificationFrequency.WEEKLY, salvata.frequency)
        assertEquals(3, salvata.dayOfWeek)
        assertTrue(salvata.riassunto().contains("mercoledì"), salvata.riassunto())
    }

    // ------------------------------------------------------- i singoli avvisi

    @Test
    fun `il silenzio prolungato scatta dopo i giorni scelti`() {
        val c = conto()
        spesa(c, 2_000, LocalDate(2026, 8, 20))
        accendi(NotificationKind.INACTIVITY, soglia = 5)

        assertTrue(
            avvisi.due(LocalDate(2026, 8, 24), 12 * 60).isEmpty(),
            "a quattro giorni non ancora",
        )
        val scattato = avvisi.due(LocalDate(2026, 8, 25), 12 * 60)
        assertEquals(NotificationKind.INACTIVITY, scattato.single().kind)
        assertTrue(scattato.single().title.contains("5 giorni"), scattato.single().title)
    }

    @Test
    fun `il credito fermo parla del piu' vecchio`() {
        val c = conto()
        val sabrina = (crediti.createPerson(PersonDraft(name = "Sabrina")) as ClaimResult.Saved).id
        spesa(c, 6_000, LocalDate(2026, 6, 1))
        val riga = db.txnQueries.allLines(ledgerId).executeAsList().first().lineId
        crediti.setClaimOnLine(riga, sabrina, 2_000, LocalDate(2026, 6, 1))
        accendi(NotificationKind.STALE_CLAIM, soglia = 30)

        val scattato = avvisi.due(oggi, 12 * 60).single()

        assertEquals(NotificationKind.STALE_CLAIM, scattato.kind)
        assertTrue(scattato.text.contains("Sabrina"), scattato.text)
        assertTrue(scattato.text.contains("20,00"), scattato.text)
    }

    @Test
    fun `un credito gia' rientrato non e' fermo`() {
        val c = conto()
        val sabrina = (crediti.createPerson(PersonDraft(name = "Sabrina")) as ClaimResult.Saved).id
        spesa(c, 6_000, LocalDate(2026, 6, 1))
        val riga = db.txnQueries.allLines(ledgerId).executeAsList().first().lineId
        val credito = (crediti.setClaimOnLine(riga, sabrina, 2_000, LocalDate(2026, 6, 1))
            as ClaimResult.Saved).id
        crediti.settleMany(listOf(credito), 2_000, LocalDate(2026, 6, 5), accountId = c)
        accendi(NotificationKind.STALE_CLAIM, soglia = 30)

        assertTrue(avvisi.due(oggi, 12 * 60).isEmpty())
    }

    @Test
    fun `il conto sotto soglia si fa sentire, e solo se ci sta sotto`() {
        val c = conto(nome = "Contanti", saldo = 100_000, soglia = 20_000)
        accendi(NotificationKind.LOW_BALANCE)

        assertTrue(avvisi.due(oggi, 12 * 60).isEmpty(), "sopra la soglia non dice niente")

        spesa(c, 90_000, LocalDate(2026, 8, 20))

        val scattato = avvisi.due(oggi, 12 * 60).single()
        assertEquals(NotificationKind.LOW_BALANCE, scattato.kind)
        assertTrue(scattato.title.contains("Contanti"), scattato.title)
    }

    @Test
    fun `il riepilogo parla del mese chiuso, non di quello in corso`() {
        val c = conto()
        spesa(c, 5_000, LocalDate(2026, 7, 10))
        spesa(c, 3_000, LocalDate(2026, 8, 10))
        accendi(NotificationKind.PERIOD_SUMMARY)

        val scattato = avvisi.due(LocalDate(2026, 8, 26), 12 * 60).single()

        assertTrue(scattato.title.contains("Luglio"), scattato.title)
        assertTrue(scattato.text.contains("50,00"), scattato.text)
        assertFalse(scattato.text.contains("30,00"), "agosto non c'entra: ${scattato.text}")
    }

    @Test
    fun `un mese senza movimenti non produce un riepilogo vuoto`() {
        conto()
        accendi(NotificationKind.PERIOD_SUMMARY)

        assertTrue(avvisi.due(oggi, 12 * 60).isEmpty())
    }

    @Test
    fun `la spesa fuori scala serve la media di almeno cinque simili`() {
        val c = conto()
        // Quattro sole: non bastano a dire quale sia la media.
        repeat(4) { spesa(c, 1_000, LocalDate(2026, 7, 1 + it)) }
        spesa(c, 50_000, oggi)
        accendi(NotificationKind.OUTLIER_AMOUNT, soglia = 4)

        assertTrue(avvisi.due(oggi, 12 * 60).isEmpty(), "con quattro precedenti si sta zitti")

        spesa(c, 1_000, LocalDate(2026, 7, 20))

        val scattato = avvisi.due(oggi, 12 * 60).single()
        assertEquals(NotificationKind.OUTLIER_AMOUNT, scattato.kind)
        assertTrue(scattato.text.contains("500,00"), scattato.text)
    }

    @Test
    fun `una spesa normale non e' fuori scala`() {
        val c = conto()
        repeat(6) { spesa(c, 10_000, LocalDate(2026, 7, 1 + it)) }
        spesa(c, 12_000, oggi)
        accendi(NotificationKind.OUTLIER_AMOUNT, soglia = 4)

        assertTrue(avvisi.due(oggi, 12 * 60).isEmpty())
    }

    @Test
    fun `il riconteggio dei contanti si propone solo se hai un conto in contanti`() {
        conto(nome = "Intesa", tipo = "bank")
        accendi(NotificationKind.CASH_COUNT)

        assertTrue(avvisi.due(oggi, 12 * 60).isEmpty())

        conto(nome = "Contanti", tipo = "cash")

        assertEquals(NotificationKind.CASH_COUNT, avvisi.due(oggi, 12 * 60).single().kind)
    }
}
