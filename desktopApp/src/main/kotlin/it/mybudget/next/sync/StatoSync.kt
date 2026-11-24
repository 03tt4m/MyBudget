package it.mybudget.next.sync

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import it.mybudget.core.sync.ConflictView
import it.mybudget.core.sync.RigaBloccata
import it.mybudget.core.sync.SyncReport
import it.mybudget.next.Contenitore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Lo stato della sincronizzazione come lo vede l'interfaccia: se sta girando,
 * come è andata l'ultima volta, e cosa è rimasto indietro (righe che il server
 * rifiuta, modifiche sovrascritte da un altro dispositivo).
 *
 * Tutto il lavoro - rete e database - gira fuori dal thread dell'interfaccia.
 */
class StatoSync(private val c: Contenitore, private val scope: CoroutineScope) {
    var inCorso by mutableStateOf(false)
        private set
    var esito by mutableStateOf<SyncReport?>(null)
    var bloccate by mutableStateOf<List<RigaBloccata>>(emptyList())
        private set
    var conflitti by mutableStateOf<List<ConflictView>>(emptyList())
        private set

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
    fun sincronizza(forzaLocaleComeBase: Boolean = false) {
        if (inCorso) return
        inCorso = true
        scope.launch {
            val report = giro(forzaLocaleComeBase)
            esito = report
            inCorso = false
            // Dal server può essere arrivato qualcosa: il registro si rilegge.
            c.store.invalida(daScrittura = false)
            aggiorna()
        }
    }

    /**
     * Pubblica questo archivio come base sul cloud, e dice com'è andata.
     * Un giro che lancia invece di tornare un esito (una condizione non prevista,
     * non la rete che manca - quella la racconta il report) non deve lasciare
     * il pulsante bloccato per sempre.
     */
    suspend fun sincronizzaComeBase(): String? {
        val report = giro(forzaLocaleComeBase = true)
        esito = report
        c.store.invalida(daScrittura = false)
        aggiorna()
        return if (report.errore != null) "Errore sincronizzazione: ${report.errore}"
        else "Archivio locale impostato come base principale sul cloud: ${report.spedite} elementi inviati."
    }

    private suspend fun giro(forzaLocaleComeBase: Boolean): SyncReport =
        try {
            withContext(Dispatchers.IO) {
                c.sync.sincronizza(
                    deviceId = c.idDispositivo,
                    etichetta = c.etichettaDispositivo,
                    forzaLocaleComeBase = forzaLocaleComeBase,
                )
            }
        } catch (e: Exception) {
            SyncReport(errore = e.message ?: e.toString())
        }

    fun scarta(riga: RigaBloccata) {
        scope.launch { withContext(Dispatchers.IO) { c.sync.scartaBloccata(riga.id) }; aggiorna() }
    }

    fun segnaVisto(conflitto: ConflictView) {
        scope.launch { withContext(Dispatchers.IO) { c.sync.risolviConflitto(conflitto.id) }; aggiorna() }
    }
}
