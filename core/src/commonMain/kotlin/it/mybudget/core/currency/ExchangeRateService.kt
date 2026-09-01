package it.mybudget.core.currency

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import it.mybudget.core.db.Exchange_rate
import it.mybudget.core.oraDiSistema
import it.mybudget.core.db.MyBudgetDb
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

@Serializable
private data class FrankfurterResponse(
    val date: String = "",
    val base: String = "",
    val rates: Map<String, Double> = emptyMap(),
)

/**
 * Tassi di cambio per convertire un importo da una valuta all'altra.
 *
 * La fonte e' l'API pubblica di Frankfurter, senza chiave: ripubblica i tassi
 * di riferimento della BCE, che sono esattamente quelli che lo schema si
 * aspetta (`exchange_rate.source` vale "ECB" di default). Ogni tasso scaricato
 * si mette in cache in `exchange_rate`, cosi' l'app funziona anche offline una
 * volta che un tasso e' gia' stato visto.
 *
 * **La BCE non pubblica tutte le valute**: solo una trentina, le principali.
 * Per le altre [rate] torna nullo, e chi chiama deve lasciare che l'importo si
 * scriva a mano nella valuta base - e' il caso che [it.mybudget.core.txn.LineDraft]
 * gia' prevede, perche' `amountBase` e' indipendente da `amount` fin
 * dall'inizio.
 */
class ExchangeRateService(
    private val db: MyBudgetDb,
    private val http: HttpClient,
    private val now: () -> Long = ::oraDiSistema,
) {

    /** Il decimali con cui si scrive una valuta: 0 per lo yen, 2 per quasi tutte le altre. */
    fun decimalsOf(currency: String): Int =
        db.currencyQueries.selectCurrencyByCode(currency).executeAsOneOrNull()?.decimals?.toInt() ?: 2

    /** Il tasso gia' in cache non oltre [date], senza toccare la rete. Supporta tassi inversi e fallback al più recente. */
    fun cached(date: LocalDate, from: String, to: String): Double? {
        if (from == to) return 1.0
        val epochDays = date.toEpochDays().toLong()
        val diretto = db.currencyQueries.rateOn(epochDays, from, to).executeAsOneOrNull()?.rate
        if (diretto != null && diretto > 0.0) return diretto
        val inverso = db.currencyQueries.rateOn(epochDays, to, from).executeAsOneOrNull()?.rate
        if (inverso != null && inverso > 0.0) return 1.0 / inverso

        // Fallback: tasso più recente disponibile nel database
        val ultimoDiretto = db.currencyQueries.rateOn(Long.MAX_VALUE, from, to).executeAsOneOrNull()?.rate
        if (ultimoDiretto != null && ultimoDiretto > 0.0) return ultimoDiretto
        val ultimoInverso = db.currencyQueries.rateOn(Long.MAX_VALUE, to, from).executeAsOneOrNull()?.rate
        if (ultimoInverso != null && ultimoInverso > 0.0) return 1.0 / ultimoInverso

        return null
    }

    /**
     * Il tasso alla data indicata: dalla cache se c'e' gia', scaricato e messo
     * in cache altrimenti. Nullo se manca la cache e non si riesce a
     * scaricarlo - offline, o perche' la BCE non pubblica quella valuta.
     */
    suspend fun rate(date: LocalDate, from: String, to: String): Double? {
        cached(date, from, to)?.let { return it }

        var scaricato = runCatching { scarica(date, from, to) }.getOrNull()
        if (scaricato != null) {
            db.currencyQueries.upsertRate(
                Exchange_rate(
                    rate_date = date.toEpochDays().toLong(),
                    from_currency = from,
                    to_currency = to,
                    rate = scaricato,
                    source = "ECB",
                    fetched_at = now(),
                )
            )
            return scaricato
        }

        // Prova l'inverso via API se Frankfurter supporta la valuta base inversa
        val scaricatoInverso = runCatching { scarica(date, to, from) }.getOrNull()
        if (scaricatoInverso != null && scaricatoInverso > 0.0) {
            db.currencyQueries.upsertRate(
                Exchange_rate(
                    rate_date = date.toEpochDays().toLong(),
                    from_currency = to,
                    to_currency = from,
                    rate = scaricatoInverso,
                    source = "ECB",
                    fetched_at = now(),
                )
            )
            return 1.0 / scaricatoInverso
        }

        return null
    }

    /**
     * Scarica e memorizza in cache i tassi attuali per un insieme di valute estere verso la valuta base.
     */
    suspend fun aggiornaTassiValute(valute: Set<String>, base: String = "EUR", data: LocalDate = it.mybudget.core.home.oggi()) {
        for (v in valute) {
            if (v != base) {
                runCatching { rate(data, v, base) }
            }
        }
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
        val convertito = maggiore * rate
        return kotlin.math.round(convertito * potenzaDieci(decimalsOf(to))).toLong()
    }

    private suspend fun scarica(date: LocalDate, from: String, to: String): Double? {
        val response = http.get("$BASE/$date") {
            parameter("from", from)
            parameter("to", to)
        }
        if (response.status.value !in 200..299) return null
        val body: FrankfurterResponse = response.body()
        return body.rates[to]
    }

    private fun potenzaDieci(decimali: Int): Double {
        var p = 1.0
        repeat(decimali) { p *= 10 }
        return p
    }

    private companion object {
        const val BASE = "https://api.frankfurter.app"
    }
}
