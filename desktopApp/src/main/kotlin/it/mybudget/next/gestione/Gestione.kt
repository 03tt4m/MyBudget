package it.mybudget.next.gestione

import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Sync
import it.mybudget.ui.SchedaInformazioni
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Handshake
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.mybudget.next.Contenitore

enum class SchedaGestione(val etichetta: String, val icona: ImageVector) {
    CONTI("Conti", Icons.Rounded.AccountBalance),
    CATEGORIE("Categorie", Icons.Rounded.Category),
    TAG("Tag", Icons.Rounded.LocalOffer),
    PERSONE("Persone", Icons.Rounded.Handshake),
    // Le pagine delle impostazioni: stessi nomi e stesso ordine di Android.
    ACCOUNT("Account e sincronizzazione", Icons.Rounded.Sync),
    ASPETTO("Aspetto", Icons.Rounded.Palette),
    NOTIFICHE("Notifiche", Icons.Rounded.Notifications),
    SICUREZZA("Sicurezza", Icons.Rounded.Lock),
    MOVIMENTI("Movimenti e home", Icons.Rounded.Home),
    BACKUP("Dati e backup", Icons.Rounded.Storage),
    AVANZATE("Avanzate", Icons.Rounded.Build),
    RIMBORSI("Rimborsi storici", Icons.Rounded.SwapHoriz),
    INFORMAZIONI("Informazioni", Icons.Rounded.Info),
}

/**
 * Una sezione fatta di pannelli: Conti, Categorie, "Tag e persone" e
 * Impostazioni sono ciascuna una voce del menu comune ([it.mybudget.ui.SezioneMenu]),
 * e qui si mostrano le [schede] di quella voce, con l'elenco a sinistra solo
 * se sono piu' d'una. Conti e saldi vengono dalla fotografia del registro;
 * il resto (tipi di conto, valute, alberi, tag, persone) si rilegge fuori dal
 * thread dell'interfaccia dopo ogni scrittura, perché le scritture ricaricano
 * lo store e la fotografia cambia.
 */
@Composable
fun Gestione(
    titolo: String,
    schede: List<SchedaGestione>,
    contenitore: Contenitore,
    preferenze: it.mybudget.next.PreferenzeDesktop,
    sistema: it.mybudget.next.ui.AspettoSistema,
    onPreferenzeCambiate: () -> Unit,
    onSincronizzaComeBase: suspend () -> String?,
    onIndietro: () -> Unit,
    account: AccountImpostazioni? = null,
) {
    var scheda by remember(schede) { mutableStateOf(schede.first()) }
    val snapshot by contenitore.store.snapshot.collectAsState()
    val dati by produceState(DatiGestione.Vuoti, snapshot) { value = caricaDatiGestione(contenitore) }
    val operazioni = remember { OperazioniGestione(contenitore) }

    Row(Modifier.fillMaxSize()) {
        if (schede.size > 1) Column(Modifier.width(270.dp).fillMaxHeight().padding(16.dp)) {
            Text(titolo, Modifier.padding(start = 14.dp, bottom = 12.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            schede.forEach { s ->
                val selezionata = s == scheda
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                        .background(if (selezionata) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                        .clickable { scheda = s }.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(s.icona, contentDescription = null, Modifier.size(20.dp), tint = if (selezionata) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        s.etichetta, fontWeight = if (selezionata) FontWeight.SemiBold else FontWeight.Normal,
                        style = MaterialTheme.typography.bodyMedium, maxLines = 1, softWrap = false,
                        color = if (selezionata) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                    )
                }
                Spacer(Modifier.height(2.dp))
            }
        }
        if (schede.size > 1) Box(Modifier.width(1.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outlineVariant))
        Box(Modifier.weight(1f).fillMaxHeight()) {
            when (scheda) {
                SchedaGestione.CONTI -> PannelloConti(contenitore, dati, operazioni)
                SchedaGestione.CATEGORIE -> PannelloCategorie(contenitore, dati, operazioni)
                SchedaGestione.TAG -> PannelloTag(contenitore, dati, operazioni)
                SchedaGestione.PERSONE -> PannelloPersone(contenitore, dati, operazioni)
                SchedaGestione.ACCOUNT -> if (account != null) PannelloAccountImpostazioni(account)
                SchedaGestione.ASPETTO -> PannelloAspetto(preferenze, sistema, onPreferenzeCambiate)
                SchedaGestione.MOVIMENTI -> PannelloMovimentiHome(preferenze)
                SchedaGestione.AVANZATE -> PannelloAvanzate(contenitore, onSincronizzaComeBase, account?.email != null)
                SchedaGestione.NOTIFICHE -> PannelloNotifiche(contenitore, preferenze, onPreferenzeCambiate)
                SchedaGestione.SICUREZZA -> PannelloSicurezza(preferenze, contenitore.verificaIdentita)
                SchedaGestione.BACKUP -> PannelloBackup(contenitore)
                SchedaGestione.RIMBORSI -> it.mybudget.next.schermate.MigrazioneRimborsiScreen(contenitore, onIndietro)
                SchedaGestione.INFORMAZIONI -> SchedaInformazioni("Windows", Modifier.padding(24.dp).widthIn(max = 480.dp))
            }
        }
    }
}

