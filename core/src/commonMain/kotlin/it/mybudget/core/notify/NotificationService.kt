package it.mybudget.core.notify

import it.mybudget.core.Ids
import it.mybudget.core.oraDiSistema
import it.mybudget.core.account.AccountService
import it.mybudget.core.budget.BudgetService
import it.mybudget.core.budget.StatoBudget
import it.mybudget.core.claim.ClaimService
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.db.Notification_setting
import it.mybudget.core.home.DateRange
import it.mybudget.core.home.HomeRepository
import it.mybudget.core.home.Period
import it.mybudget.core.home.dayOfMonth
import it.mybudget.core.home.isoDayNumber
import it.mybudget.core.home.minusDays
import it.mybudget.core.home.monthNumber
import it.mybudget.core.model.Money
import it.mybudget.core.recurrence.RecurrenceService
import it.mybudget.core.setup.DefaultAccountTypes
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

/**
 * Ogni quanto si ripete un avviso.
 *
 * La cadenza e' un freno, non un motore: dice ogni quanto al massimo si e'
 * disposti a sentire una cosa. Se poi ci sia qualcosa da dire lo decide
 * l'avviso - un conto sotto soglia parla solo se e' davvero sotto - e le due
 * domande restano separate apposta.
 *
 * `event` non c'e' piu' fra le scelte: era "al massimo una volta al giorno,
 * quando la condizione c'e'", cioe' esattamente [DAILY] ogni un giorno. Le
 * righe gia' scritte con quel codice ricadono li' e si comportano come prima.
 */
enum class NotificationFrequency(val code: String, val etichetta: String) {
    DAILY("daily", "Ogni tot giorni"),
    WEEKLY("weekly", "Un giorno alla settimana"),
    MONTHLY("monthly", "Un giorno al mese");

    companion object {
        fun from(code: String) = entries.firstOrNull { it.code == code } ?: DAILY
    }
}

/** Gli importi ("1.234,56 €") diventano "••• €", per chi guarda lo schermo da sopra la spalla. */
fun senzaImporti(testo: String): String =
    testo.replace(Regex("-?[0-9][0-9.]*(,[0-9]+)? ?€"), "••• €")

/** I giorni della settimana come li numera lo schema: 1 lunedi', 7 domenica. */
val GIORNI_DELLA_SETTIMANA: List<String> = listOf(
    "lunedì", "martedì", "mercoledì", "giovedì", "venerdì", "sabato", "domenica",
)

/**
 * Gli avvisi concordati, piu' quello dei budget arrivato con loro.
 *
 * [pronto] falso dice che l'avviso esiste ma non ha ancora i dati su cui
 * lavorare: le valutazioni degli investimenti sono un modulo non ancora
 * costruito. Resta elencato invece di sparire, perche' una voce che compare
 * dal nulla fra sei mesi e' peggio di una voce che dice cosa aspetta.
 *
 * L'ordine e' quello in cui compaiono nelle impostazioni, e non e' un
 * identificatore: quello e' [code], che sta a database e non cambia mai.
 * Infilarne uno in mezzo sposta i vicini nell'elenco e basta.
 */
enum class NotificationKind(
    val code: String,
    val etichetta: String,
    val descrizione: String,
    /** Da dove parte la cadenza, prima che venga regolata a mano. */
    val cadenzaPredefinita: NotificationFrequency,
    /** Cosa vuol dire il numero regolabile, o nullo se non ne ha uno. */
    val soglia: String? = null,
    val sogliaPredefinita: Long = 0,
    /**
     * Entro quali estremi ha senso regolarlo.
     *
     * Stanno qui e non nella schermata perche' sono una proprieta' dell'avviso,
     * non del pulsante: "per cento del tetto" fra uno e trecentosessantacinque
     * lascia arrivare a un budget che avvisa quando si e' speso tre volte
     * tanto, che non e' un avviso, e' un epitaffio.
     */
    val sogliaMinima: Long = 1,
    val sogliaMassima: Long = 365,
    val pronto: Boolean = true,
) {
    DAILY_REMINDER(
        "daily_reminder", "Promemoria di inserimento",
        "Un colpetto all'ora che scegli, per segnare le spese del giorno.",
        NotificationFrequency.DAILY,
    ),
    RECURRENCE_DUE(
        "recurrence_due", "Pagamento in scadenza",
        "Affitto, SIM, abbonamenti: qualche giorno prima.",
        NotificationFrequency.DAILY, "giorni di anticipo", 3,
    ),
    INACTIVITY(
        "inactivity", "Silenzio prolungato",
        "Quando non segni niente da un po', e di solito vuol dire che ti sei dimenticato.",
        NotificationFrequency.DAILY, "giorni senza movimenti", 5,
    ),
    STALE_CLAIM(
        "stale_claim", "Credito fermo",
        "Un rimborso che aspetti da troppo tempo.",
        NotificationFrequency.DAILY, "giorni di attesa", 30,
    ),
    PERIOD_SUMMARY(
        "period_summary", "Riepilogo",
        "Quanto è entrato e quanto è uscito nel periodo appena chiuso.",
        NotificationFrequency.MONTHLY,
    ),
    BUDGET_ALERT(
        "budget_alert", "Budget in esaurimento",
        "Quando un budget si avvicina al tetto che gli hai messo, o lo supera.",
        NotificationFrequency.DAILY, "per cento del tetto", 80,
        sogliaMinima = 50, sogliaMassima = 150,
    ),
    LOW_BALANCE(
        "low_balance", "Conto sotto soglia",
        "Quando un conto scende sotto la soglia che gli hai messo.",
        NotificationFrequency.DAILY,
    ),
    OUTLIER_AMOUNT(
        "outlier_amount", "Spesa fuori scala",
        "Una spesa molto più alta della media di quella categoria.",
        NotificationFrequency.DAILY, "volte la media", 4,
    ),
    DORMANT_GIFT_CARD(
        "dormant_gift_card", "Buono dimenticato",
        "Un credito da negoziante con dentro dei soldi e fermo da mesi.",
        NotificationFrequency.MONTHLY, "giorni di immobilità", 120,
    ),
    VALUATION_DUE(
        "valuation_due", "Valutazione investimenti",
        "Ricordarti di aggiornare quanto valgono.",
        NotificationFrequency.MONTHLY, "giorni", 90, pronto = false,
    ),
    CASH_COUNT(
        "cash_count", "Riconteggio contanti",
        "Contare quelli che hai in tasca e correggere il saldo.",
        NotificationFrequency.MONTHLY,
    );

    companion object {
        fun from(code: String) = entries.firstOrNull { it.code == code }
    }
}

/**
 * Un avviso come lo si regola nelle impostazioni.
 *
 * [dayOfWeek] e [dayOfMonth] nulli valgono "il primo giorno utile": l'avviso
 * esce alla prima occasione della settimana o del mese, che e' come si
 * comportava prima che il giorno si potesse scegliere. Sono nulli e non zero
 * perche' "non l'ho deciso" e "l'ho deciso, ed e' questo" sono due cose
 * diverse, e un giorno inventato al posto del primo si porterebbe dietro
 * settimane intere di silenzio senza che si capisca il perche'.
 */
data class NotificationSetting(
    val kind: NotificationKind,
    val enabled: Boolean,
    /** Ogni quanto si ripete. */
    val frequency: NotificationFrequency,
    /** Minuti dalla mezzanotte: non prima di quest'ora. */
    val timeOfDay: Int,
    /** Ogni quanti giorni, quando la cadenza e' a giorni. Uno vuol dire tutti. */
    val intervalDays: Int,
    /** 1 lunedi' .. 7 domenica, oppure nullo per il primo giorno utile. */
    val dayOfWeek: Int?,
    /** 1..31, [ULTIMO_DEL_MESE], oppure nullo per il primo giorno utile. */
    val dayOfMonth: Int?,
    val threshold: Long,
    val lastFiredAt: Long?,
) {

    /**
     * Come si legge la regolazione in una riga sola.
     *
     * Sta qui e non nella schermata perche' e' la stessa frase su telefono e
     * computer, ed e' l'unica riga che si legge quando l'avviso e' chiuso: se
     * dice una cosa diversa da quella che poi succede, non se ne accorge
     * nessuno finche' la notifica non arriva all'ora sbagliata.
     */
    fun riassunto(): String {
        val quando = when (frequency) {
            NotificationFrequency.DAILY ->
                if (intervalDays <= 1) "Ogni giorno" else "Ogni $intervalDays giorni"

            NotificationFrequency.WEEKLY ->
                dayOfWeek?.let { "Ogni ${GIORNI_DELLA_SETTIMANA[it - 1]}" }
                    ?: "Una volta alla settimana"

            NotificationFrequency.MONTHLY -> when (dayOfMonth) {
                null -> "Una volta al mese"
                ULTIMO_DEL_MESE -> "L'ultimo del mese"
                else -> "Il $dayOfMonth del mese"
            }
        }
        return "$quando, dalle ${ora(timeOfDay)}"
    }

    companion object {
        /** Il segnaposto per "l'ultimo giorno del mese", qualunque sia. */
        const val ULTIMO_DEL_MESE = -1

        /** Minuti dalla mezzanotte come si scrivono su un orologio. */
        fun ora(minuti: Int): String {
            val ore = (minuti / 60).coerceIn(0, 23)
            val resto = (minuti % 60).coerceIn(0, 59)
            return "$ore:${resto.toString().padStart(2, '0')}"
        }
    }
}

/** Un avviso pronto da mostrare, gia' scritto. */
data class PendingNotification(
    val kind: NotificationKind,
    val title: String,
    val text: String,
)

/**
 * Gli avvisi: quali sono accesi, come sono regolati, e quali vanno mostrati
 * adesso.
 *
 * Decidere **qui** e non nel codice Android e' quello che rende la cosa
 * verificabile: "il conto e' sotto soglia" e "sono passati cinque giorni senza
 * movimenti" sono domande sui dati, e le domande sui dati stanno nel core dove
 * si possono mettere sotto test. Il telefono si limita a chiedere "c'e'
 * qualcosa da dire?" e a disegnarlo.
 *
 * Nessun avviso scatta due volte nello stesso periodo: `last_fired_at` e' il
 * freno, e senza di lui un controllo ogni ora vorrebbe dire ventiquattro
 * notifiche identiche al giorno.
 */
class NotificationService(
    private val db: MyBudgetDb,
    private val ledgerId: String,
    private val now: () -> Long = ::oraDiSistema,
) {

    private val conti by lazy { AccountService(db, ledgerId) }
    private val budget by lazy { BudgetService(db, ledgerId, now) }
    private val crediti by lazy { ClaimService(db, ledgerId, now) }
    private val home by lazy { HomeRepository(db, ledgerId) }
    private val ricorrenti by lazy { RecurrenceService(db, ledgerId, now) }

    /**
     * Tutti e dieci, anche quelli mai toccati.
     *
     * Chi non ha ancora una riga esce spento e con i valori di partenza: la
     * schermata deve poterli elencare tutti prima che ne sia stato acceso uno.
     */
    fun settings(): List<NotificationSetting> {
        val righe = db.notificationQueries.selectSettings(ledgerId).executeAsList()
            .mapNotNull { riga -> NotificationKind.from(riga.kind)?.let { it to riga } }
            .toMap()

        return NotificationKind.entries.map { tipo ->
            val riga = righe[tipo]
            NotificationSetting(
                kind = tipo,
                enabled = riga?.enabled == 1L,
                frequency = riga?.frequency?.let { NotificationFrequency.from(it) }
                    ?: tipo.cadenzaPredefinita,
                timeOfDay = riga?.time_of_day?.toInt() ?: ORA_PREDEFINITA,
                // Nullo vuol dire uno: e' la colonna arrivata con la
                // migrazione, e le righe scritte prima non ce l'hanno.
                intervalDays = riga?.interval_days?.toInt() ?: 1,
                dayOfWeek = riga?.day_of_week?.toInt(),
                dayOfMonth = riga?.day_of_month?.toInt(),
                threshold = riga?.threshold ?: tipo.sogliaPredefinita,
                lastFiredAt = riga?.last_fired_at,
            )
        }
    }

    fun update(setting: NotificationSetting) {
        val istante = now()
        db.notificationQueries.upsertSetting(
            Notification_setting(
                id = Ids.scoped(ledgerId, setting.kind.code),
                ledger_id = ledgerId,
                kind = setting.kind.code,
                enabled = if (setting.enabled) 1L else 0L,
                frequency = setting.frequency.code,
                time_of_day = setting.timeOfDay.toLong(),
                // Il giorno si scrive solo per la cadenza che lo usa: lasciato
                // dietro da una scelta precedente, tornerebbe fuori da solo
                // rimettendo quella cadenza mesi dopo.
                day_of_week =
                    if (setting.frequency == NotificationFrequency.WEEKLY)
                        setting.dayOfWeek?.toLong()
                    else null,
                day_of_month =
                    if (setting.frequency == NotificationFrequency.MONTHLY)
                        setting.dayOfMonth?.toLong()
                    else null,
                threshold = setting.threshold,
                scope_id = null,
                last_fired_at = setting.lastFiredAt,
                updated_at = istante,
                deleted_at = null,
                modified_by = null,
                interval_days = setting.intervalDays.coerceAtLeast(1).toLong(),
            )
        )
    }

    /**
     * Cosa c'e' da dire adesso.
     *
     * @param minuteOfDay minuti dalla mezzanotte: serve agli avvisi che hanno
     *   un'ora, e a non svegliare nessuno alle quattro di notte.
     */
    fun due(today: LocalDate, minuteOfDay: Int): List<PendingNotification> =
        settings()
            .filter { it.enabled && it.kind.pronto && tocca(it, today, minuteOfDay) }
            .mapNotNull { impostazione ->
                when (impostazione.kind) {
                    NotificationKind.DAILY_REMINDER -> promemoria()
                    NotificationKind.RECURRENCE_DUE -> inScadenza(impostazione, today)
                    NotificationKind.INACTIVITY -> silenzio(impostazione, today)
                    NotificationKind.STALE_CLAIM -> creditoFermo(impostazione, today)
                    NotificationKind.PERIOD_SUMMARY -> riepilogo(today)
                    NotificationKind.BUDGET_ALERT -> budgetInTensione(impostazione, today)
                    NotificationKind.LOW_BALANCE -> sottoSoglia()
                    NotificationKind.OUTLIER_AMOUNT -> fuoriScala(impostazione, today)
                    NotificationKind.DORMANT_GIFT_CARD -> buonoFermo(impostazione, today)
                    NotificationKind.CASH_COUNT -> contanti(today)
                    else -> null
                }
            }

    /** Segna che l'avviso e' stato mostrato, cosi' non si ripete. */
    fun markFired(kind: NotificationKind) {
        val impostazione = settings().first { it.kind == kind }
        update(impostazione.copy(lastFiredAt = now()))
    }

    // ------------------------------------------------------- i singoli avvisi

    private fun promemoria() = PendingNotification(
        NotificationKind.DAILY_REMINDER,
        "Spese di oggi",
        "Hai segnato tutto? Ci vuole meno di quanto ci metti a ricordartelo domani.",
    )

    /**
     * I pagamenti che scadono a giorni, e quelli gia' scaduti.
     *
     * Gli scaduti per primi: un affitto non segnato di venti giorni fa e' piu'
     * urgente di un abbonamento che scade domani.
     */
    private fun inScadenza(impostazione: NotificationSetting, today: LocalDate): PendingNotification? {
        val vicine = ricorrenti.upcoming(today, entro = impostazione.threshold.toInt())
        if (vicine.isEmpty()) return null

        val scadute = vicine.filter { it.scaduta(today) }
        val prima = scadute.firstOrNull() ?: vicine.first()
        val giorni = prima.giorniAllaScadenza(today) ?: 0

        return PendingNotification(
            NotificationKind.RECURRENCE_DUE,
            when {
                scadute.size > 1 -> "${scadute.size} pagamenti da segnare"
                giorni < 0 -> "${prima.name}: era il ${prima.nextDate?.let { giornoEMese(it) }}"
                giorni == 0L -> "${prima.name} scade oggi"
                giorni == 1L -> "${prima.name} scade domani"
                else -> "${prima.name} scade fra $giorni giorni"
            },
            "${euro(prima.template.amount)}" +
                if (vicine.size > 1) ", e non e' l'unico in arrivo." else ".",
        )
    }

    private fun silenzio(impostazione: NotificationSetting, today: LocalDate): PendingNotification? {
        // La data dell'ultimo movimento inserito, non la piu' recente in
        // archivio: l'avviso serve a dire "non stai segnando", e chi inserisce
        // oggi una spesa di ieri sta segnando eccome.
        val ultimo = db.txnQueries.lastEnteredDate(ledgerId).executeAsOneOrNull() ?: return null
        val giorni = today.toEpochDays() - ultimo
        if (giorni < impostazione.threshold) return null
        return PendingNotification(
            NotificationKind.INACTIVITY,
            "Non segni niente da $giorni giorni",
            "Di solito vuol dire che qualcosa e' rimasto indietro, non che non hai speso.",
        )
    }

    private fun creditoFermo(impostazione: NotificationSetting, today: LocalDate): PendingNotification? {
        val vecchi = crediti.claims()
            .filter { it.isOpen && today.toEpochDays() - it.date.toEpochDays() >= impostazione.threshold }
        if (vecchi.isEmpty()) return null

        val piuVecchio = vecchi.minBy { it.date }
        val giorni = today.toEpochDays() - piuVecchio.date.toEpochDays()
        return PendingNotification(
            NotificationKind.STALE_CLAIM,
            if (vecchi.size == 1) "Un rimborso che non arriva"
            else "${vecchi.size} rimborsi che non arrivano",
            "${piuVecchio.personName} ti deve ${euro(piuVecchio.remaining)} da $giorni giorni" +
                if (vecchi.size > 1) ", e non e' l'unico." else ".",
        )
    }

    private fun riepilogo(today: LocalDate): PendingNotification? {
        // Il mese appena chiuso, non quello in corso: un riepilogo del primo
        // del mese parla di trenta giorni fa, non di ieri.
        val mesePrima = Period.MONTH.range(today, offset = -1)
        val dati = home.summary(mesePrima)
        if (dati.movements == 0) return null

        return PendingNotification(
            NotificationKind.PERIOD_SUMMARY,
            "Il mese scorso: ${Period.MONTH.describe(mesePrima)}",
            "Entrate ${euro(dati.income)}, uscite ${euro(dati.expense)}, " +
                "in tutto ${euro(dati.balance)} su ${dati.movements} movimenti.",
        )
    }

    /**
     * I budget arrivati alla soglia, o oltre.
     *
     * Uno solo per volta, il piu' messo male: tre notifiche insieme che dicono
     * la stessa cosa in tre categorie diverse sono tre notifiche che si
     * spengono tutte. La soglia e' la percentuale del tetto oltre la quale si
     * comincia a parlare, e ottanta e' il valore di partenza perche' e' il
     * punto in cui si puo' ancora fare qualcosa.
     *
     * Il numero non e' l'unica notizia: sforato e "quasi finito" sono due
     * situazioni diverse, e la frase lo dice.
     */
    private fun budgetInTensione(
        impostazione: NotificationSetting,
        today: LocalDate,
    ): PendingNotification? {
        val soglia = impostazione.threshold.toInt().coerceIn(1, 200)
        val tesi = budget.budgets(today, includeInactive = false)
            .filter { it.stato(soglia) != StatoBudget.TRANQUILLO }
            .sortedByDescending { it.quota }
        if (tesi.isEmpty()) return null

        val primo = tesi.first()
        val altri = tesi.size - 1
        return PendingNotification(
            NotificationKind.BUDGET_ALERT,
            when (primo.stato(soglia)) {
                StatoBudget.SFORATO -> "${primo.name}: hai sforato di ${euro(-primo.residuo)}"
                StatoBudget.ESAURITO -> "${primo.name}: il budget è finito"
                else -> "${primo.name}: ne restano ${euro(primo.residuo)}"
            },
            buildString {
                append("Speso ${euro(primo.speso)} su ${euro(primo.disponibile)}")
                primo.previsione?.takeIf { it > primo.disponibile }?.let {
                    append(", e di questo passo si arriva a ${euro(it)}")
                }
                append(".")
                if (altri > 0) {
                    append(if (altri == 1) " Ce n'è un altro nella stessa situazione."
                    else " Ce ne sono altri $altri nella stessa situazione.")
                }
            },
        )
    }

    private fun sottoSoglia(): PendingNotification? {
        val sotto = conti.overview().all.filter { it.belowThreshold && !it.closed }
        if (sotto.isEmpty()) return null

        val primo = sotto.first()
        return PendingNotification(
            NotificationKind.LOW_BALANCE,
            if (sotto.size == 1) "${primo.name} sta finendo"
            else "${sotto.size} conti sotto soglia",
            "${primo.name}: ${euro(primo.balance)}, sotto i ${euro(primo.lowBalanceAlert ?: 0)} " +
                "che gli hai messo.",
        )
    }

    /**
     * Una spesa molto sopra la media della sua categoria.
     *
     * Guarda solo gli ultimi giorni: dire "il 3 marzo hai speso tanto" a
     * giugno non serve a niente, e la media si calcola sull'anno perche' su un
     * mese solo due spese qualunque bastano a spostarla.
     */
    private fun fuoriScala(impostazione: NotificationSetting, today: LocalDate): PendingNotification? {
        val quante = impostazione.threshold.coerceAtLeast(2)
        val recenti = home.transactions(DateRange(today.plus(DatePeriod(days = -2)), today))
            .filter { it.amountBase < 0 }
        if (recenti.isEmpty()) return null

        val anno = home.transactions(
            DateRange(today.plus(DatePeriod(days = -365)), today)
        ).filter { it.amountBase < 0 }

        return recenti.firstNotNullOfOrNull { spesa ->
            val simili = anno.filter { it.categoryId == spesa.categoryId && it.txnId != spesa.txnId }
            if (simili.size < 5) return@firstNotNullOfOrNull null

            val media = simili.sumOf { -it.amountBase } / simili.size
            val importo = -spesa.amountBase
            if (media <= 0 || importo < media * quante) return@firstNotNullOfOrNull null

            PendingNotification(
                NotificationKind.OUTLIER_AMOUNT,
                "Spesa fuori scala",
                "${euro(importo)} in ${spesa.categoryName ?: "una categoria"}, " +
                    "dove di solito spendi ${euro(media)}.",
            )
        }
    }

    private fun buonoFermo(impostazione: NotificationSetting, today: LocalDate): PendingNotification? {
        val tipiBuono = conti.types()
            .filter { DefaultAccountTypes.byId(it.id.substringAfterLast('/'))?.id == "store" }
            .map { it.id }
            .toSet()

        val fermi = conti.overview().all.filter { conto ->
            conto.typeId in tipiBuono && conto.balance > 0 && !conto.closed &&
                (conto.movements == 0 ||
                    today.toEpochDays() - ultimoMovimento(conto.id) >= impostazione.threshold)
        }
        if (fermi.isEmpty()) return null

        val primo = fermi.first()
        return PendingNotification(
            NotificationKind.DORMANT_GIFT_CARD,
            "Hai un buono da usare",
            "Su ${primo.name} ci sono ancora ${euro(primo.balance)}, fermi da mesi.",
        )
    }

    private fun contanti(today: LocalDate): PendingNotification? {
        val cassa = conti.overview().all.filter {
            it.typeId.substringAfterLast('/') == "cash" && !it.closed
        }
        if (cassa.isEmpty()) return null

        return PendingNotification(
            NotificationKind.CASH_COUNT,
            "Conta i contanti",
            "Guarda quanti ne hai davvero e correggi il saldo: e' l'unico conto " +
                "che si sfalsa da solo.",
        )
    }

    // ------------------------------------------------------------------ pezzi

    /**
     * Se e' il momento di guardare se questo avviso ha qualcosa da dire.
     *
     * Due domande in una: l'ora e' passata, e non lo si e' gia' detto in questo
     * giro. Il freno serve perche' il controllo gira ogni ora, e senza sarebbero
     * ventiquattro notifiche identiche al giorno - il modo piu' rapido per
     * farsele spegnere tutte.
     *
     * Con il giorno scelto - "tutte le domeniche", "l'ultimo del mese" - fuori
     * da quel giorno non si guarda nemmeno. Senza, si guarda alla prima
     * occasione utile della settimana o del mese: e' il comportamento di prima,
     * ed e' anche quello che non fa saltare un mese intero se il telefono era
     * spento proprio quel giorno.
     */
    private fun tocca(
        impostazione: NotificationSetting,
        today: LocalDate,
        minuteOfDay: Int,
    ): Boolean {
        if (minuteOfDay < impostazione.timeOfDay) return false
        val ultimo = impostazione.lastFiredAt?.let { data(it) }

        return when (impostazione.frequency) {
            NotificationFrequency.DAILY ->
                ultimo == null ||
                    today.toEpochDays() - ultimo.toEpochDays() >=
                    impostazione.intervalDays.coerceAtLeast(1)

            NotificationFrequency.WEEKLY -> {
                val giorno = impostazione.dayOfWeek
                if (giorno != null && today.dayOfWeek.isoDayNumber() != giorno) false
                else ultimo == null || lunediDi(ultimo) != lunediDi(today)
            }

            NotificationFrequency.MONTHLY -> {
                val giorno = impostazione.dayOfMonth?.let { giornoDelMese(it, today) }
                if (giorno != null && today.dayOfMonth() != giorno) false
                else ultimo == null || ultimo.year != today.year || ultimo.month != today.month
            }
        }
    }

    /**
     * Il giorno del mese davvero raggiungibile in questo mese.
     *
     * "Il 31" a febbraio non esiste, e preso alla lettera vorrebbe dire un
     * avviso che a febbraio non arriva mai: diventa l'ultimo giorno, che e'
     * quello che si intendeva.
     */
    private fun giornoDelMese(scelto: Int, mese: LocalDate): Int {
        val ultimo = LocalDate(mese.year, mese.monthNumber(), 1)
            .plus(DatePeriod(months = 1)).minusDays(1).dayOfMonth()
        return if (scelto == NotificationSetting.ULTIMO_DEL_MESE) ultimo
        else scelto.coerceIn(1, ultimo)
    }

    /** Il lunedi' della settimana di [data]: due date lo condividono se sono nella stessa. */
    private fun lunediDi(data: LocalDate) =
        data.toEpochDays() - (data.dayOfWeek.isoDayNumber() - 1)

    private fun ultimoMovimento(accountId: String): Long =
        db.accountQueries.sumLinesOfAccount(accountId).executeAsOne().firstDate ?: 0L

    private fun data(millis: Long): LocalDate =
        kotlin.time.Instant.fromEpochMilliseconds(millis)
            .toLocalDateTime(TimeZone.currentSystemDefault()).date

    private fun euro(minor: Long) = "${Money(minor, "EUR").format()} €"

    private fun giornoEMese(data: LocalDate) =
        "${data.dayOfMonth()} ${Period.mese(data.monthNumber())}"

    private companion object {
        /** Le venti e trenta: dopo cena, prima che sia troppo tardi per segnare. */
        const val ORA_PREDEFINITA = 20 * 60 + 30
    }
}
