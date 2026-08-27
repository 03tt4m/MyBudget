package it.mybudget.core.notify

import it.mybudget.core.Ids
import it.mybudget.core.account.AccountService
import it.mybudget.core.claim.ClaimService
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.db.Notification_setting
import it.mybudget.core.home.DateRange
import it.mybudget.core.home.HomeRepository
import it.mybudget.core.home.Period
import it.mybudget.core.home.dayOfMonth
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
 * `EVENT` non ha una cadenza: si guarda a ogni controllo e scatta quando la
 * condizione c'e', al massimo una volta al giorno. E' il caso del conto sotto
 * soglia, che non ha senso ricordare a data fissa.
 */
enum class NotificationFrequency(val code: String, val etichetta: String) {
    DAILY("daily", "Ogni giorno"),
    WEEKLY("weekly", "Ogni settimana"),
    MONTHLY("monthly", "Ogni mese"),
    EVENT("event", "Quando succede");

    companion object {
        fun from(code: String) = entries.firstOrNull { it.code == code } ?: DAILY
    }
}

/**
 * I dieci avvisi concordati.
 *
 * [pronto] falso dice che l'avviso esiste ma non ha ancora i dati su cui
 * lavorare: i ricorrenti e le valutazioni degli investimenti sono moduli non
 * ancora costruiti. Restano elencati invece di sparire, perche' una voce che
 * compare dal nulla fra sei mesi e' peggio di una voce che dice cosa aspetta.
 */
enum class NotificationKind(
    val code: String,
    val etichetta: String,
    val descrizione: String,
    val frequenza: NotificationFrequency,
    /** Cosa vuol dire il numero regolabile, o nullo se non ne ha uno. */
    val soglia: String? = null,
    val sogliaPredefinita: Long = 0,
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
        NotificationFrequency.EVENT, "giorni di anticipo", 3,
    ),
    INACTIVITY(
        "inactivity", "Silenzio prolungato",
        "Quando non segni niente da un po', e di solito vuol dire che ti sei dimenticato.",
        NotificationFrequency.EVENT, "giorni senza movimenti", 5,
    ),
    STALE_CLAIM(
        "stale_claim", "Credito fermo",
        "Un rimborso che aspetti da troppo tempo.",
        NotificationFrequency.EVENT, "giorni di attesa", 30,
    ),
    PERIOD_SUMMARY(
        "period_summary", "Riepilogo",
        "Quanto è entrato e quanto è uscito nel periodo appena chiuso.",
        NotificationFrequency.MONTHLY,
    ),
    LOW_BALANCE(
        "low_balance", "Conto sotto soglia",
        "Quando un conto scende sotto la soglia che gli hai messo.",
        NotificationFrequency.EVENT,
    ),
    OUTLIER_AMOUNT(
        "outlier_amount", "Spesa fuori scala",
        "Una spesa molto più alta della media di quella categoria.",
        NotificationFrequency.EVENT, "volte la media", 4,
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

/** Un avviso come lo si regola nelle impostazioni. */
data class NotificationSetting(
    val kind: NotificationKind,
    val enabled: Boolean,
    /** Minuti dalla mezzanotte, per quelli che hanno un'ora. */
    val timeOfDay: Int,
    val threshold: Long,
    val lastFiredAt: Long?,
)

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
    private val now: () -> Long = System::currentTimeMillis,
) {

    private val conti by lazy { AccountService(db, ledgerId) }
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
                timeOfDay = riga?.time_of_day?.toInt() ?: ORA_PREDEFINITA,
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
                frequency = setting.kind.frequenza.code,
                time_of_day = setting.timeOfDay.toLong(),
                day_of_week = null,
                day_of_month = null,
                threshold = setting.threshold,
                scope_id = null,
                last_fired_at = setting.lastFiredAt,
                updated_at = istante,
                deleted_at = null,
                modified_by = null,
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
            .filter { it.enabled && it.kind.pronto && !giaDetto(it, today) }
            .mapNotNull { impostazione ->
                if (minuteOfDay < impostazione.timeOfDay) return@mapNotNull null
                when (impostazione.kind) {
                    NotificationKind.DAILY_REMINDER -> promemoria()
                    NotificationKind.RECURRENCE_DUE -> inScadenza(impostazione, today)
                    NotificationKind.INACTIVITY -> silenzio(impostazione, today)
                    NotificationKind.STALE_CLAIM -> creditoFermo(impostazione, today)
                    NotificationKind.PERIOD_SUMMARY -> riepilogo(today)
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
     * Se l'avviso e' gia' stato dato in questo periodo.
     *
     * Senza, un controllo ogni ora vorrebbe dire ventiquattro notifiche
     * identiche al giorno, che e' il modo piu' rapido per farsele spegnere
     * tutte.
     */
    private fun giaDetto(impostazione: NotificationSetting, today: LocalDate): Boolean {
        val ultimo = impostazione.lastFiredAt?.let { data(it) } ?: return false
        return when (impostazione.kind.frequenza) {
            NotificationFrequency.WEEKLY -> today.toEpochDays() - ultimo.toEpochDays() < 7
            NotificationFrequency.MONTHLY ->
                ultimo.year == today.year && ultimo.month == today.month
            // Gli altri al massimo una volta al giorno: anche quelli "quando
            // succede", perche' un conto sotto soglia lo resta finche' non ci
            // metti dei soldi, e non serve dirlo ogni ora.
            else -> ultimo == today
        }
    }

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
