package it.mybudget.next.sicurezza

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * Il blocco all'apertura, su Windows.
 *
 * Come su Android protegge da chi si siede al computer, non da chi sa leggere
 * un file SQLite. Per lo stesso motivo non chiude mai fuori il proprietario:
 * se Windows Hello smette di esserci (PIN tolto, criteri cambiati) si entra e
 * lo si dice, invece di lasciare i propri soldi dietro una porta senza chiave.
 */
class StatoBlocco(
    private val verifica: VerificaIdentita,
    private val attivo: () -> Boolean,
    private val orologio: () -> Long = System::currentTimeMillis,
) {
    var bloccato by mutableStateOf(attivo())
        private set
    var inCorso by mutableStateOf(false)
        private set
    var messaggio by mutableStateOf<String?>(null)
        private set

    private var ridottaDa: Long? = null

    suspend fun sblocca() {
        if (inCorso || !bloccato) return
        inCorso = true
        messaggio = null
        when (verifica.verifica("Sblocca MyBudget")) {
            EsitoVerifica.RIUSCITA -> bloccato = false
            EsitoVerifica.NON_DISPONIBILE -> {
                bloccato = false
                messaggio = "Windows Hello non è disponibile: MyBudget si è aperto senza verifica."
            }
            EsitoVerifica.ANNULLATA -> messaggio = "Verifica non riuscita. Riprova."
        }
        inCorso = false
    }

    /** La finestra e' stata ridotta a icona o nascosta. */
    fun ridotta() {
        ridottaDa = orologio()
    }

    /** La finestra e' tornata: oltre [DOPO_MS] di assenza si richiede la verifica. */
    fun ripristinata() {
        val da = ridottaDa ?: return
        ridottaDa = null
        if (attivo() && orologio() - da >= DOPO_MS) bloccato = true
    }

    companion object {
        const val DOPO_MS = 5 * 60 * 1000L
    }
}

@Composable
fun SchermataBlocco(stato: StatoBlocco) {
    val scope = rememberCoroutineScope()
    // Si chiede subito: aprire l'app e dover anche cliccare "sblocca" e' un passo in piu'.
    LaunchedEffect(Unit) { stato.sblocca() }
    Box(Modifier.fillMaxSize(), Alignment.Center) {
        Column(Modifier.widthIn(max = 360.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Icon(Icons.Rounded.Lock, contentDescription = null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
            Text("MyBudget è bloccato", style = MaterialTheme.typography.headlineSmall)
            Text(
                stato.messaggio ?: "Conferma che sei tu con Windows Hello: volto, impronta o PIN.",
                style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (stato.inCorso) CircularProgressIndicator()
            else Button(onClick = { scope.launch { stato.sblocca() } }) { Text("Sblocca con Windows Hello") }
        }
    }
}
