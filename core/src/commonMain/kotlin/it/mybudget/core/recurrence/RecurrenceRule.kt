package it.mybudget.core.recurrence

import it.mybudget.core.home.minusDays
import it.mybudget.core.home.monthNumber
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

/** Ogni quanto si ripete. */
enum class Frequenza(val codice: String, val etichetta: String) {
    GIORNALIERA("DAILY", "giorni"),
    SETTIMANALE("WEEKLY", "settimane"),
    MENSILE("MONTHLY", "mesi"),
    ANNUALE("YEARLY", "anni");

    companion object {
        fun da(codice: String?) = entries.firstOrNull { it.codice == codice } ?: MENSILE
    }
}

/**
 * La regola con cui una spesa si ripete.
 *
 * A database sta come stringa `RRULE` dello standard dei calendari, ma qui se
 * ne usa e se ne scrive solo un pezzo: frequenza, ogni quanto, e il giorno del
 * mese o della settimana. Basta per affitto, SIM e abbonamenti, che sono tutto
 * quello che ricorre davvero in un bilancio personale.
 *
 * Il formato standard non e' un vezzo: e' quello che permette un domani di
 * esportare le scadenze in un calendario senza rifare il modello. Quello che
 * non si sa leggere si tratta come mensile invece di rifiutarlo, perche' una
 * regola non riconosciuta non e' un buon motivo per perdere una ricorrenza.
 */
data class RecurrenceRule(
    val frequenza: Frequenza = Frequenza.MENSILE,
    /** Ogni quanti [frequenza]: 2 mensile vuol dire ogni due mesi. */
    val ogni: Int = 1,
    /**
     * Il giorno del mese, per le mensili e le annuali. -1 e' l'ultimo giorno,
     * che serve davvero: chi paga "l'ultimo del mese" non paga il 30 a febbraio.
     */
    val giornoDelMese: Int? = null,
    /** 1 = lunedi, per le settimanali. */
    val giornoDellaSettimana: Int? = null,
    /** 1..12, per le annuali. */
    val mese: Int? = null,
) {

    /**
     * La prima scadenza da [dopo] compreso.
     *
     * Si parte dalla data data e si va avanti finche' la regola non e'
     * soddisfatta, invece di calcolarla in chiuso: con "l'ultimo del mese" e
     * gli anni bisestili la formula chiusa e' piu' facile da sbagliare che da
     * scrivere, e qui si tratta di scorrere al massimo qualche decina di
     * giorni.
     */
    fun prossima(dopo: LocalDate): LocalDate = when (frequenza) {
        Frequenza.GIORNALIERA -> dopo

        Frequenza.SETTIMANALE -> {
            val voluto = giornoDellaSettimana ?: (dopo.dayOfWeek.ordinal + 1)
            var giorno = dopo
            while (giorno.dayOfWeek.ordinal + 1 != voluto) giorno = giorno.plus(DatePeriod(days = 1))
            giorno
        }

        Frequenza.MENSILE -> {
            val voluto = giornoDelMese ?: dopo.dayOfMonthSicuro()
            var mese = LocalDate(dopo.year, dopo.monthNumber(), 1)
            var candidata = giornoDi(mese, voluto)
            if (candidata < dopo) {
                mese = mese.plus(DatePeriod(months = 1))
                candidata = giornoDi(mese, voluto)
            }
            candidata
        }

        Frequenza.ANNUALE -> {
            val meseVoluto = mese ?: dopo.monthNumber()
            val voluto = giornoDelMese ?: dopo.dayOfMonthSicuro()
            var candidata = giornoDi(LocalDate(dopo.year, meseVoluto, 1), voluto)
            if (candidata < dopo) {
                candidata = giornoDi(LocalDate(dopo.year + 1, meseVoluto, 1), voluto)
            }
            candidata
        }
    }

    /** La scadenza dopo [scadenza], saltando avanti di [ogni]. */
    fun dopoDi(scadenza: LocalDate): LocalDate {
        val passo = ogni.coerceAtLeast(1)
        val salto = when (frequenza) {
            Frequenza.GIORNALIERA -> DatePeriod(days = passo)
            Frequenza.SETTIMANALE -> DatePeriod(days = 7 * passo)
            Frequenza.MENSILE -> DatePeriod(months = passo)
            Frequenza.ANNUALE -> DatePeriod(years = passo)
        }
        // Si riparte dal primo del mese di arrivo e si riapplica la regola:
        // sommando i mesi a un 31 si finirebbe sul 28 e li' si resterebbe per
        // sempre, perche' il mese dopo si sommerebbe a quello.
        val avanti = scadenza.plus(salto)
        return when (frequenza) {
            Frequenza.MENSILE, Frequenza.ANNUALE ->
                prossima(LocalDate(avanti.year, avanti.monthNumber(), 1))
            else -> avanti
        }
    }

    /** Come si legge: "ogni mese il 5", "ogni due settimane il lunedì". */
    fun descrizione(): String {
        val passo = ogni.coerceAtLeast(1)
        val quanto = when {
            passo == 1 && frequenza == Frequenza.GIORNALIERA -> "ogni giorno"
            passo == 1 && frequenza == Frequenza.SETTIMANALE -> "ogni settimana"
            passo == 1 && frequenza == Frequenza.MENSILE -> "ogni mese"
            passo == 1 && frequenza == Frequenza.ANNUALE -> "ogni anno"
            else -> "ogni $passo ${frequenza.etichetta}"
        }
        val quando = when (frequenza) {
            Frequenza.SETTIMANALE -> giornoDellaSettimana?.let { " il ${GIORNI[it - 1]}" }
            Frequenza.MENSILE -> giornoDelMese?.let {
                if (it == ULTIMO) " l'ultimo giorno" else " il $it"
            }
            Frequenza.ANNUALE -> giornoDelMese?.let { giorno ->
                " il $giorno ${MESI[(mese ?: 1) - 1]}"
            }
            else -> null
        }
        return quanto + quando.orEmpty()
    }

    /** La forma da mettere a database. */
    fun toRRule(): String = buildString {
        append("FREQ=").append(frequenza.codice)
        append(";INTERVAL=").append(ogni.coerceAtLeast(1))
        giornoDelMese?.let { append(";BYMONTHDAY=").append(it) }
        giornoDellaSettimana?.let { append(";BYDAY=").append(GIORNI_RRULE[it - 1]) }
        mese?.let { append(";BYMONTH=").append(it) }
    }

    private fun giornoDi(primoDelMese: LocalDate, giorno: Int): LocalDate {
        val ultimo = primoDelMese.plus(DatePeriod(months = 1)).minusDays(1)
        if (giorno == ULTIMO) return ultimo
        return LocalDate(primoDelMese.year, primoDelMese.monthNumber(), minOf(giorno, ultimo.day))
    }

    private fun LocalDate.dayOfMonthSicuro() = day

    companion object {
        /** Il valore che vuol dire "l'ultimo giorno del mese". */
        const val ULTIMO = -1

        private val GIORNI = listOf(
            "lunedì", "martedì", "mercoledì", "giovedì", "venerdì", "sabato", "domenica",
        )
        private val GIORNI_RRULE = listOf("MO", "TU", "WE", "TH", "FR", "SA", "SU")
        private val MESI = listOf(
            "gennaio", "febbraio", "marzo", "aprile", "maggio", "giugno",
            "luglio", "agosto", "settembre", "ottobre", "novembre", "dicembre",
        )

        /**
         * Rilegge una regola scritta a database.
         *
         * Quello che non si riconosce diventa una mensile: una ricorrenza con
         * una regola strana e' meglio che compaia con la cadenza sbagliata -
         * e si corregge - che sparisca senza dire niente.
         */
        fun parse(rrule: String): RecurrenceRule {
            val pezzi = rrule.split(';')
                .mapNotNull { pezzo ->
                    val (chiave, valore) = pezzo.split('=', limit = 2).let {
                        if (it.size == 2) it[0] to it[1] else return@mapNotNull null
                    }
                    chiave.uppercase() to valore.uppercase()
                }
                .toMap()

            return RecurrenceRule(
                frequenza = Frequenza.da(pezzi["FREQ"]),
                ogni = pezzi["INTERVAL"]?.toIntOrNull()?.coerceAtLeast(1) ?: 1,
                giornoDelMese = pezzi["BYMONTHDAY"]?.toIntOrNull(),
                giornoDellaSettimana = pezzi["BYDAY"]
                    ?.let { GIORNI_RRULE.indexOf(it) }
                    ?.takeIf { it >= 0 }
                    ?.plus(1),
                mese = pezzi["BYMONTH"]?.toIntOrNull(),
            )
        }
    }
}
