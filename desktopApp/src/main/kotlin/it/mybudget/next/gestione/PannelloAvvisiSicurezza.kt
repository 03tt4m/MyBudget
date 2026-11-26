package it.mybudget.next.gestione

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.mybudget.core.notify.NotificationService
import it.mybudget.core.notify.NotificationSetting
import it.mybudget.next.Contenitore
import it.mybudget.next.PreferenzeDesktop
import it.mybudget.next.sicurezza.Disponibilita
import it.mybudget.next.sicurezza.EsitoVerifica
import it.mybudget.next.sicurezza.VerificaIdentita
import it.mybudget.ui.RigaAvviso
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Gli avvisi, uno per uno, con le stesse regolazioni di Android (la scheda e'
 * in comune, `RigaAvviso`). Le regolazioni stanno nel registro, quindi valgono
 * su tutti i dispositivi; se e quando mostrarle su questo computer no.
 */
@Composable
fun PannelloNotifiche(contenitore: Contenitore, preferenze: PreferenzeDesktop, onModificato: () -> Unit) {
    val servizio = remember(contenitore) { NotificationService(contenitore.db, contenitore.ledgerId) }
    val scope = rememberCoroutineScope()
    var revisione by remember { mutableStateOf(0) }
    val impostazioni by produceState(emptyList<NotificationSetting>(), revisione) {
        value = withContext(Dispatchers.IO) { servizio.settings() }
    }
    var attivi by remember { mutableStateOf(preferenze.avvisiAttivi) }
    var senzaImporti by remember { mutableStateOf(preferenze.nascondiImportiAvvisi) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(28.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Column(Modifier.widthIn(max = 720.dp)) {
                Interruttore(
                    "Notifiche su questo computer",
                    "Gli avvisi accesi qui sotto compaiono come notifiche di Windows mentre MyBudget è aperto.",
                    attivi,
                ) { attivi = it; preferenze.avvisiAttivi = it; onModificato() }
                Interruttore(
                    "Nascondi gli importi nelle notifiche",
                    "Al posto delle cifre compare \"••• €\".",
                    senzaImporti,
                ) { senzaImporti = it; preferenze.nascondiImportiAvvisi = it }
                Spacer(Modifier.height(16.dp))
                Text("Avvisi", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "Valgono anche sul telefono: le regolazioni si sincronizzano.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(impostazioni, key = { it.kind.code }) { impostazione ->
            Column(Modifier.widthIn(max = 720.dp)) {
                RigaAvviso(impostazione) { nuova ->
                    scope.launch {
                        withContext(Dispatchers.IO) { servizio.update(nuova) }
                        revisione++
                        contenitore.store.invalida()
                        onModificato()
                    }
                }
            }
        }
    }
}

/** Il blocco con Windows Hello: si accende solo dopo una verifica riuscita, cosi' non ci si chiude fuori. */
@Composable
fun PannelloSicurezza(preferenze: PreferenzeDesktop, verifica: VerificaIdentita) {
    val scope = rememberCoroutineScope()
    var acceso by remember { mutableStateOf(preferenze.bloccoWindowsHello) }
    var nota by remember { mutableStateOf<String?>(null) }
    val disponibilita by produceState<Disponibilita?>(null) { value = verifica.disponibilita() }

    Column(Modifier.fillMaxSize().padding(28.dp).widthIn(max = 720.dp)) {
        Interruttore(
            "Blocca con Windows Hello",
            when (disponibilita) {
                null -> "Controllo di Windows Hello…"
                Disponibilita.PRONTA -> "All'apertura, e dopo 5 minuti di finestra ridotta a icona, MyBudget chiede volto, impronta o PIN."
                Disponibilita.DA_CONFIGURARE -> "Windows Hello non è configurato: impostalo in Impostazioni di Windows > Account > Opzioni di accesso."
                Disponibilita.ASSENTE -> "Windows Hello non è disponibile su questo computer." +
                    (verifica.ultimaRisposta?.let { " (Risposta di Windows: $it.)" } ?: "")
            },
            acceso,
            abilitato = acceso || disponibilita == Disponibilita.PRONTA,
        ) { voglio ->
            if (!voglio) {
                acceso = false; preferenze.bloccoWindowsHello = false; nota = null
            } else scope.launch {
                when (verifica.verifica("Attiva il blocco di MyBudget")) {
                    EsitoVerifica.RIUSCITA -> { acceso = true; preferenze.bloccoWindowsHello = true; nota = null }
                    else -> nota = "Verifica non riuscita: il blocco resta spento."
                }
            }
        }
        nota?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        Spacer(Modifier.height(8.dp))
        Text(
            "Il blocco tiene lontano chi si siede al computer; i dati restano nel file del database sul disco.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Interruttore(titolo: String, descrizione: String, acceso: Boolean, abilitato: Boolean = true, onCambia: (Boolean) -> Unit) {
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(titolo, fontWeight = FontWeight.Medium)
                Text(descrizione, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(12.dp))
            Switch(checked = acceso, onCheckedChange = onCambia, enabled = abilitato)
        }
    }
}
