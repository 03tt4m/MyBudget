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
 *
 * Qui c'e' solo cio' che va in rete; leggere e convertire con i tassi gia'
 * scaricati e' compito di [TassiInCache], che non ha bisogno di un client HTTP
 * e si puo' dare a chiunque scriva movimenti.
 */
class ExchangeRateService(
    private val db: MyBudgetDb,
    private val http: HttpClient,
    private val now: () -> Long = ::oraDiSistema,
) {

    /** La cache, che si legge senza rete: e' cio' che usano saldi e movimenti. */
    val cache = TassiInCache(db)

    fun decimalsOf(currency: String): Int = cache.decimalsOf(currency)

    /** Vedi [TassiInCache.cached]. */
    fun cached(date: LocalDate, from: String, to: String): Double? = cache.cached(date, from, to)

    /** Vedi [TassiInCache.valido]. */
    fun valido(date: LocalDate, from: String, to: String): Double? = cache.valido(date, from, to)

    /**
     * Il tasso alla data indicata: dalla cache se e' [valido], scaricato e
     * messo in cache altrimenti. Offline, o per una valuta che la BCE non
     * pubblica, ripiega sull'ultimo tasso visto; nullo se non ce n'e' nessuno.
     */
    suspend fun rate(date: LocalDate, from: String, to: String): Double? {
        valido(date, from, to)?.let { return it }
        runCatching { scarica(date, from, to) }.getOrNull()?.let { return it }
        // Frankfurter non conosce tutte le basi: si prova la direzione opposta.
        runCatching { scarica(date, to, from) }.getOrNull()?.takeIf { it > 0.0 }?.let { return 1.0 / it }
        return cache.ultimoNoto(from, to)
    }

    /** Si assicura che per ogni data e valuta ci sia un tasso valido verso [base]. */
    suspend fun assicura(date: Collection<LocalDate>, valute: Set<String>, base: String) {
        for (d in date) for (v in valute) if (v != base) runCatching { rate(d, v, base) }
    }

    /** I tassi di oggi (o di [data]) per le valute estere verso [base]. */
    suspend fun aggiornaTassiValute(valute: Set<String>, base: String = "EUR", data: LocalDate = it.mybudget.core.home.oggi()) =
        assicura(listOf(data), valute, base)

    fun convert(amountMinor: Long, rate: Double, from: String, to: String): Long =
        cache.convert(amountMinor, rate, from, to)

    private suspend fun scarica(date: LocalDate, from: String, to: String): Double? {
        val response = http.get("$BASE/$date") {
            parameter("from", from)
            parameter("to", to)
        }
        if (response.status.value !in 200..299) return null
        val body: FrankfurterResponse = response.body()
        val tasso = body.rates[to]?.takeIf { it > 0.0 } ?: return null
        // Si salva con la data a cui la BCE l'ha pubblicato, non con quella
        // chiesta: di sabato arriva il tasso del venerdi', e vale da venerdi'.
        val pubblicato = runCatching { LocalDate.parse(body.date) }.getOrNull()?.takeIf { it <= date } ?: date
        db.currencyQueries.upsertRate(
            Exchange_rate(
                rate_date = pubblicato.toEpochDays().toLong(),
                from_currency = from,
                to_currency = to,
                rate = tasso,
                source = "ECB",
                fetched_at = now(),
            )
        )
        return tasso
    }

    private companion object {
        const val BASE = "https://api.frankfurter.app"
    }
}
