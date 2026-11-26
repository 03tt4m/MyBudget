package it.mybudget.core.sync

import it.mybudget.core.oraDiSistema
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Quello che l'indicatore in alto racconta: sta girando, e quando e' andata bene l'ultima volta. */
data class IndicatoreSync(
    val inCorso: Boolean = false,
    /** Fine dell'ultimo giro riuscito, in millisecondi. Nullo se non ce n'e' mai stato uno. */
    val ultimaRiuscita: Long? = null,
    /** L'esito dell'ultimo giro, riuscito o no. */
    val ultimoEsito: SyncReport? = null,
) {
    val errore: String? get() = ultimoEsito?.errore
}

/**
 * L'unico punto da cui parte una sincronizzazione, su Android come su Windows.
 *
 * Prima ne partivano da tre posti - il pulsante, il giro dopo ogni scrittura,
 * il lavoro periodico - e niente impediva che due girassero insieme sullo
 * stesso database, spedendo due volte le stesse righe e facendo avanzare i
 * segnalibri in ordine sparso. Qui un giro alla volta: chi chiede mentre uno
 * e' in corso aspetta quello, invece di farne partire un secondo.
 *
 * Il giro vive in [scope], non in chi lo chiede: chiudere la schermata che
 * l'ha fatto partire non lo interrompe. E se si interrompe lo stesso - l'app
 * chiusa dal sistema, la rete che cade - il giro dopo riprende da dove era
 * arrivato: la coda in uscita e i segnalibri di lettura sono nel database e
 * avanzano un lotto alla volta.
 */
class CoordinatoreSync(
    private val scope: CoroutineScope,
    ultimaRiuscita: Long? = null,
    private val orologio: () -> Long = ::oraDiSistema,
    /** Per ricordare l'ora dell'ultimo giro riuscito fra un avvio e l'altro. */
    private val ricordaRiuscita: (Long) -> Unit = {},
    /** Chiamato alla fine di ogni giro, nel suo thread: per rileggere il registro. */
    private val dopoOgniGiro: (SyncReport) -> Unit = {},
    private val giro: suspend (forzaLocaleComeBase: Boolean) -> SyncReport,
) {
    private val _stato = MutableStateFlow(IndicatoreSync(ultimaRiuscita = ultimaRiuscita))
    val stato: StateFlow<IndicatoreSync> = _stato.asStateFlow()

    private val lucchetto = Mutex()
    private var corrente: Deferred<SyncReport>? = null
    private var inAttesa: Job? = null
    /**
     * Una scrittura e' arrivata mentre un giro era gia' in corso: quel giro
     * potrebbe aver gia' spedito e non vederla, quindi a fine giro se ne fa
     * un altro. Prima restava in coda fino alla scrittura successiva.
     */
    @kotlin.concurrent.Volatile
    private var ancoraUnGiro = false

    /**
     * Un giro, aspettandone la fine. Se ce n'e' gia' uno in corso si aspetta
     * quello; [forzaLocaleComeBase] invece ne vuole uno suo, e parte dopo.
     */
    suspend fun sincronizza(forzaLocaleComeBase: Boolean = false): SyncReport {
        val giroDaAspettare = lucchetto.withLock {
            val precedente = corrente
            if (precedente != null && precedente.isActive && !forzaLocaleComeBase) precedente
            else scope.async {
                precedente?.join()
                esegui(forzaLocaleComeBase)
            }.also { corrente = it }
        }
        return giroDaAspettare.await()
    }

    /** Un giro senza aspettarlo: per il pulsante e per l'avvio. */
    fun avvia(forzaLocaleComeBase: Boolean = false) {
        scope.launch { sincronizza(forzaLocaleComeBase) }
    }

    /**
     * C'e' stata una scrittura: fra [ritardoMs] di quiete, un giro. Segnare
     * otto spese di fila resta un giro solo, quello dopo l'ultima. Una nuova
     * scrittura annulla solo l'attesa, mai un giro gia' partito.
     */
    fun segnala(ritardoMs: Long = RITARDO_DOPO_SCRITTURA) {
        inAttesa?.cancel()
        inAttesa = scope.launch {
            delay(ritardoMs)
            val giaInCorso = lucchetto.withLock { corrente?.isActive == true }
            if (giaInCorso) ancoraUnGiro = true else sincronizza()
        }
    }

    private suspend fun esegui(forzaLocaleComeBase: Boolean): SyncReport {
        _stato.update { it.copy(inCorso = true) }
        val esito = try {
            giro(forzaLocaleComeBase)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // Un giro che lancia invece di tornare un esito non deve sparire
            // in silenzio, ne' lasciare l'indicatore a girare per sempre.
            SyncReport(errore = e.message ?: e.toString())
        } finally {
            _stato.update { it.copy(inCorso = false) }
        }
        val fine = orologio()
        if (esito.riuscita) ricordaRiuscita(fine)
        _stato.update {
            it.copy(ultimoEsito = esito, ultimaRiuscita = if (esito.riuscita) fine else it.ultimaRiuscita)
        }
        runCatching { dopoOgniGiro(esito) }
        if (ancoraUnGiro) {
            ancoraUnGiro = false
            // Lanciato e non aspettato: chi ha chiesto questo giro ha la sua risposta.
            scope.launch { sincronizza() }
        }
        return esito
    }

    companion object {
        const val RITARDO_DOPO_SCRITTURA = 3_000L
    }
}
