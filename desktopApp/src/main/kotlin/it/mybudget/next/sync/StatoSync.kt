package it.mybudget.next.sync

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import it.mybudget.core.sync.ConflictView
import it.mybudget.core.sync.IndicatoreSync
import it.mybudget.core.sync.RigaBloccata
import it.mybudget.core.sync.SyncReport
import it.mybudget.next.Contenitore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Lo stato della sincronizzazione come lo vede l'interfaccia: lo stato del
 * [it.mybudget.core.sync.CoordinatoreSync] (sta girando, quando è andata bene
 * l'ultima volta) e cosa è rimasto indietro (righe che il server rifiuta,
 * modifiche sovrascritte da un altro dispositivo).
 *
 * I giri partono dal coordinatore, che vive nel contenitore e non qui: questa
 * classe si limita a guardarli.
 */
class StatoSync(private val c: Contenitore, private val scope: CoroutineScope) {
    var indicatore by mutableStateOf(c.coordinatoreSync.stato.value)
        private set
    val inCorso: Boolean get() = indicatore.inCorso
    val esito: SyncReport? get() = indicatore.ultimoEsito
    var bloccate by mutableStateOf<List<RigaBloccata>>(emptyList())
        private set
    var conflitti by mutableStateOf<List<ConflictView>>(emptyList())
        private set

    init {
        scope.launch {
            var ultimo: SyncReport? = null
            c.coordinatoreSync.stato.collect { stato ->
                indicatore = stato
                // A ogni giro finito possono essere cambiati i conflitti e le righe ferme.
                if (stato.ultimoEsito !== ultimo) { ultimo = stato.ultimoEsito; aggiorna() }
            }
        }
    }

    /** Rilegge le righe ferme e i conflitti. */
    fun aggiorna() {
        scope.launch {
            val (b, k) = withContext(Dispatchers.IO) {
                runCatching { c.sync.righeBloccate() to c.sync.conflitti() }.getOrDefault(emptyList<RigaBloccata>() to emptyList())
            }
            bloccate = b
            conflitti = k
        }
    }

    /** Un giro a mano, o con [forzaLocaleComeBase] per far diventare questo archivio quello di riferimento. */
    fun sincronizza(forzaLocaleComeBase: Boolean = false) = c.coordinatoreSync.avvia(forzaLocaleComeBase)

    /** Pubblica questo archivio come base sul cloud, e dice com'è andata. */
    suspend fun sincronizzaComeBase(): String? {
        val report = c.coordinatoreSync.sincronizza(forzaLocaleComeBase = true)
        return if (report.errore != null) "Errore sincronizzazione: ${report.errore}"
        else "Archivio locale impostato come base principale sul cloud: ${report.spedite} elementi inviati."
    }

    fun scarta(riga: RigaBloccata) {
        scope.launch { withContext(Dispatchers.IO) { c.sync.scartaBloccata(riga.id) }; aggiorna() }
    }

    fun segnaVisto(conflitto: ConflictView) {
        scope.launch { withContext(Dispatchers.IO) { c.sync.risolviConflitto(conflitto.id) }; aggiorna() }
    }
}
