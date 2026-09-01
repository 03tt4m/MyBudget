package it.mybudget.core.home

import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.toLocalDateTime

/** Un intervallo di date, estremi inclusi. */
data class DateRange(val from: LocalDate, val to: LocalDate) {
    val fromEpochDay: Long get() = from.toEpochDays().toLong()
    val toEpochDay: Long get() = to.toEpochDays().toLong()

    operator fun contains(date: LocalDate): Boolean = date >= from && date <= to
}

/**
 * I periodi fra cui si sceglie nella schermata principale.
 *
 * Non sono finestre mobili all'indietro ma periodi di calendario: "mese"
 * significa il mese corrente dal primo all'ultimo giorno, non gli ultimi
 * trenta giorni. E' cosi' che si ragiona guardando le proprie spese, ed e'
 * l'unico modo perche' il confronto col periodo precedente abbia senso.
 */
enum class Period(val label: String, val primary: Boolean = false) {
    DAY("Giorno", primary = true),
    WEEK("Settimana", primary = true),
    MONTH("Mese", primary = true),
    QUARTER("Trimestre"),
    FOUR_MONTHS("Quadrimestre"),
    HALF_YEAR("Semestre"),
    YEAR("Anno", primary = true),
    ALL("Tutti i tempi");

    /**
     * @param offset 0 e' il periodo che contiene [today], -1 quello prima.
     */
    fun range(today: LocalDate, offset: Int = 0): DateRange = when (this) {
        DAY -> today.plus(DatePeriod(days = offset)).let { DateRange(it, it) }

        WEEK -> {
            val lunedi = today.minusDays((today.dayOfWeek.isoDayNumber() - 1).toLong())
                .plus(DatePeriod(days = offset * 7))
            DateRange(lunedi, lunedi.plus(DatePeriod(days = 6)))
        }

        MONTH -> mesi(today, offset, larghezza = 1)
        QUARTER -> mesi(today, offset, larghezza = 3)
        FOUR_MONTHS -> mesi(today, offset, larghezza = 4)
        HALF_YEAR -> mesi(today, offset, larghezza = 6)
        YEAR -> mesi(today, offset, larghezza = 12)

        // Un intervallo abbastanza largo da contenere qualunque storico,
        // senza dover interrogare il database per sapere dove comincia.
        ALL -> DateRange(LocalDate(1970, 1, 1), LocalDate(2999, 12, 31))
    }

    /**
     * Blocchi di calendario allineati all'inizio dell'anno: il primo trimestre
     * comincia a gennaio, non tre mesi fa. Con [larghezza] 1 sono i mesi.
     */
    private fun mesi(today: LocalDate, offset: Int, larghezza: Int): DateRange {
        val indiceAssoluto = (today.year * 12 + (today.monthNumber() - 1)) / larghezza + offset
        val primoMese = indiceAssoluto * larghezza
        val inizio = LocalDate(primoMese / 12, primoMese % 12 + 1, 1)
        val fine = inizio.plus(DatePeriod(months = larghezza)).minusDays(1)
        return DateRange(inizio, fine)
    }

    /** Come si chiama il periodo, per l'intestazione. */
    fun describe(range: DateRange): String = when (this) {
        DAY -> "${range.from.dayOfMonth()} ${mese(range.from.monthNumber())} ${range.from.year}"
        WEEK -> "${range.from.dayOfMonth()} - ${range.to.dayOfMonth()} " +
            "${mese(range.to.monthNumber())} ${range.to.year}"
        MONTH -> "${mese(range.from.monthNumber()).replaceFirstChar { it.uppercase() }} ${range.from.year}"
        QUARTER -> "${(range.from.monthNumber() - 1) / 3 + 1}° trimestre ${range.from.year}"
        FOUR_MONTHS -> "${(range.from.monthNumber() - 1) / 4 + 1}° quadrimestre ${range.from.year}"
        HALF_YEAR -> "${(range.from.monthNumber() - 1) / 6 + 1}° semestre ${range.from.year}"
        YEAR -> range.from.year.toString()
        ALL -> "Tutti i tempi"
    }

    val supportsNavigation: Boolean get() = this != ALL

    companion object {
        /** Quelli sempre in vista: sono i quattro che si usano ogni giorno. */
        val primary: List<Period> get() = entries.filter { it.primary }

        /** Gli altri, che stanno dietro alla voce "Periodo". */
        val secondary: List<Period> get() = entries.filterNot { it.primary }

        val nomiMesi: List<String> = listOf(
            "gennaio", "febbraio", "marzo", "aprile", "maggio", "giugno",
            "luglio", "agosto", "settembre", "ottobre", "novembre", "dicembre",
        )

        fun mese(numero: Int): String = nomiMesi[numero - 1]
    }
}

/**
 * Cosa si sta guardando nella home: un periodo di calendario con il suo
 * scostamento, oppure un intervallo scelto a mano fra due date.
 *
 * Sono due cose diverse e non una sola con un caso speciale: un periodo di
 * calendario si puo' scorrere avanti e indietro e sa dire "il mese prima",
 * mentre due date scelte a mano non hanno un precedente.
 */
sealed interface PeriodSelection {

    fun range(today: LocalDate): DateRange

    /** Come si chiama, per l'intestazione. */
    fun describe(today: LocalDate): String

    /**
     * Quello prima, per il confronto: "-12% rispetto a luglio".
     *
     * Torna una selezione e non un intervallo perche' il confronto ha bisogno
     * anche del nome - "rispetto a" cosa - e chi sa comporre il nome di un
     * periodo e' il periodo stesso.
     *
     * Nullo quando un prima non esiste: "tutti i tempi" contiene gia' tutto.
     */
    fun previous(today: LocalDate): PeriodSelection?

    val supportsNavigation: Boolean

    /** Sta guardando il periodo che contiene oggi. */
    fun isCurrent(today: LocalDate): Boolean

    /**
     * Se ha senso andare avanti.
     *
     * Ad agosto, settembre non e' ancora successo: mostrarlo vorrebbe dire far
     * scorrere l'utente dentro una fila di periodi vuoti. Indietro invece si va
     * sempre, perche' li' i movimenti ci sono davvero.
     */
    fun canGoForward(today: LocalDate): Boolean

    /**
     * La data da proporre quando si aggiunge un movimento mentre si guarda
     * questo periodo.
     *
     * Guardando agosto a settembre, un movimento nuovo quasi certamente
     * appartiene ad agosto, e la data giusta e' l'ultimo giorno di quel mese.
     * Ma se il periodo contiene oggi, allora oggi e' la risposta migliore.
     */
    fun suggestedDate(today: LocalDate): LocalDate {
        val intervallo = range(today)
        return if (today in intervallo) today else intervallo.to
    }

    data class Calendar(val period: Period, val offset: Int = 0) : PeriodSelection {
        override fun range(today: LocalDate) = period.range(today, offset)
        override fun describe(today: LocalDate) = period.describe(range(today))
        override val supportsNavigation get() = period.supportsNavigation
        override fun isCurrent(today: LocalDate) = offset == 0

        // Il periodo dopo va bene solo se e' gia' cominciato. Guardando luglio
        // ad agosto si puo' avanzare; guardando agosto no, perche' settembre
        // comincia dopo oggi.
        override fun canGoForward(today: LocalDate) =
            supportsNavigation && period.range(today, offset + 1).from <= today

        override fun previous(today: LocalDate) =
            if (period == Period.ALL) null else copy(offset = offset - 1)

        /** Ferma da sola quando andrebbe oltre oggi, invece di fidarsi di chi chiama. */
        fun shifted(by: Int, today: LocalDate): PeriodSelection.Calendar =
            if (by > 0 && !canGoForward(today)) this else copy(offset = offset + by)
    }

    data class Custom(val from: LocalDate, val to: LocalDate) : PeriodSelection {
        // Gli estremi si riordinano invece di rifiutarli: chi sceglie prima la
        // data di fine non ha sbagliato niente.
        override fun range(today: LocalDate) =
            DateRange(minOf(from, to), maxOf(from, to))

        override fun describe(today: LocalDate): String {
            val r = range(today)
            val stessoAnno = r.from.year == r.to.year
            val inizio = "${r.from.dayOfMonth()} ${Period.mese(r.from.monthNumber()).take(3)}" +
                if (stessoAnno) "" else " ${r.from.year}"
            return "$inizio - ${r.to.dayOfMonth()} ${Period.mese(r.to.monthNumber()).take(3)} ${r.to.year}"
        }

        override val supportsNavigation get() = false
        override fun isCurrent(today: LocalDate) = today in range(today)
        override fun canGoForward(today: LocalDate) = false

        // Lo stesso numero di giorni, subito prima: due date scelte a mano non
        // hanno un precedente di calendario, ma "i quindici giorni prima di
        // questi quindici" e' un confronto che ha senso comunque.
        override fun previous(today: LocalDate): PeriodSelection {
            val corrente = range(today)
            val giorni = corrente.to.toEpochDays() - corrente.from.toEpochDays() + 1
            return Custom(
                corrente.from.minusDays(giorni.toLong()),
                corrente.from.minusDays(1),
            )
        }
    }

    companion object {
        /**
         * Crea un periodo di calendario puntato a un mese e anno specifici.
         */
        fun ofMonth(year: Int, monthNumber: Int, today: LocalDate): PeriodSelection.Calendar {
            val currentMonthIndex = today.year * 12 + (today.monthNumber() - 1)
            val targetMonthIndex = year * 12 + (monthNumber - 1)
            return PeriodSelection.Calendar(Period.MONTH, offset = targetMonthIndex - currentMonthIndex)
        }

        /**
         * Crea un periodo di calendario puntato a un anno specifico.
         */
        fun ofYear(year: Int, today: LocalDate): PeriodSelection.Calendar {
            return PeriodSelection.Calendar(Period.YEAR, offset = year - today.year)
        }
    }
}

/** Oggi nel fuso del dispositivo. Sta qui perche' le due interfacce non
 *  devono sapere quale orologio usare, ne' come si chiama in questa versione
 *  della libreria. */
fun oggi(): LocalDate = kotlin.time.Clock.System.now()
    .toLocalDateTime(kotlinx.datetime.TimeZone.currentSystemDefault()).date

// --- piccole comodita' per non dipendere dai dettagli di kotlinx-datetime ---

internal fun LocalDate.minusDays(giorni: Long): LocalDate = plus(DatePeriod(days = -giorni.toInt()))

internal fun LocalDate.monthNumber(): Int = month.ordinal + 1

internal fun LocalDate.dayOfMonth(): Int = day

internal fun kotlinx.datetime.DayOfWeek.isoDayNumber(): Int = ordinal + 1
