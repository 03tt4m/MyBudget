package it.mybudget.core.currency

import it.mybudget.core.db.MyBudgetDb
import kotlinx.datetime.LocalDate

/**
 * I tassi di cambio gia' scaricati, letti dalla tabella `exchange_rate` senza
 * mai andare in rete.
 *
 * E' l'unico posto in cui si decide quale tasso vale per una data e come si
 * converte un importo: saldi, patrimonio e movimenti nuovi passano tutti da
 * qui, su Android come su Windows. Scaricare i tassi che mancano e' compito di
 * [ExchangeRateService].
 */
class TassiInCache(private val db: MyBudgetDb) {

    /** I decimali con cui si scrive una valuta: 0 per lo yen, 2 per quasi tutte le altre. */
    fun decimalsOf(currency: String): Int =
        db.currencyQueries.selectCurrencyByCode(currency).executeAsOneOrNull()?.decimals?.toInt() ?: 2

    /**
     * Il miglior tasso conosciuto: quello [valido] per [date] se c'e',
     * altrimenti l'ultimo visto. Serve a mostrare un saldo anche offline.
     */
    fun cached(date: LocalDate, from: String, to: String): Double? =
        valido(date, from, to) ?: ultimoNoto(from, to)

    /**
     * Il tasso pubblicato per [date], o nei [VALIDITA_GIORNI] giorni prima: la
     * BCE non pubblica nei fine settimana e nei festivi, e il venerdi' vale
     * per il lunedi' che non ha ancora un tasso. Un tasso piu' vecchio non e'
     * il tasso di quel giorno.
     *
     * Fino alla 1.5 la cache restituiva un tasso qualunque, anche di mesi
     * prima, e non si scaricava piu' niente: ogni dispositivo restava con il
     * primo tasso visto, e Android e Windows davano valori diversi.
     */
    fun valido(date: LocalDate, from: String, to: String): Double? {
        if (from == to) return 1.0
        val giorno = date.toEpochDays().toLong()
        fun entro(da: String, a: String) = db.currencyQueries.rateOn(giorno, da, a).executeAsOneOrNull()
            ?.takeIf { it.rate > 0.0 && giorno - it.rate_date <= VALIDITA_GIORNI }?.rate
        return entro(from, to) ?: entro(to, from)?.let { 1.0 / it }
    }

    /** L'ultimo tasso visto, di qualunque data: il ripiego quando si e' offline. */
    fun ultimoNoto(from: String, to: String): Double? {
        if (from == to) return 1.0
        fun ultimo(da: String, a: String) = db.currencyQueries.rateOn(Long.MAX_VALUE, da, a).executeAsOneOrNull()
            ?.rate?.takeIf { it > 0.0 }
        return ultimo(from, to) ?: ultimo(to, from)?.let { 1.0 / it }
    }

    /**
     * Converte un importo, in unita' minime, da una valuta all'altra.
     *
     * Le due valute possono avere un numero diverso di decimali - lo yen non
     * ne ha, l'euro ne ha due - quindi non basta moltiplicare i minor: si
     * passa dall'unita' intera della valuta di partenza.
     */
    fun convert(amountMinor: Long, rate: Double, from: String, to: String): Long {
        if (from == to) return amountMinor
        val maggiore = amountMinor.toDouble() / potenzaDieci(decimalsOf(from))
        return kotlin.math.round(maggiore * rate * potenzaDieci(decimalsOf(to))).toLong()
    }

    /** [importo] in [verso] al miglior tasso noto per [data]; nullo se non se ne conosce nessuno. */
    fun converti(importo: Long, da: String, verso: String, data: LocalDate): Long? {
        if (da == verso) return importo
        val tasso = cached(data, da, verso) ?: return null
        return convert(importo, tasso, da, verso)
    }

    private fun potenzaDieci(decimali: Int): Double {
        var p = 1.0
        repeat(decimali) { p *= 10 }
        return p
    }

    companion object {
        /** Un fine settimana lungo con un festivo: oltre, il tasso e' vecchio. */
        const val VALIDITA_GIORNI = 5L
    }
}
