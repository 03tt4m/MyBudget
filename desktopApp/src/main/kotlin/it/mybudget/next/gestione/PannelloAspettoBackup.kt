package it.mybudget.next.gestione

import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.graphics.luminance
import it.mybudget.ui.*

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import it.mybudget.ui.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.mybudget.core.setup.Bootstrap
import it.mybudget.next.Contenitore
import it.mybudget.next.PreferenzeDesktop
import it.mybudget.next.TemaDesktop
import it.mybudget.next.ui.AspettoSistema
import it.mybudget.ui.coloreDaHex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import it.mybudget.next.ui.RiquadroPanoramica
import it.mybudget.ui.RegolaComposizione
import java.io.File

/** Tema e colori dell'app. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun PannelloAspetto(preferenze: PreferenzeDesktop, sistema: AspettoSistema, onModificato: () -> Unit) {
    var temaScelto by remember { mutableStateOf(preferenze.tema) }
    var coloreDiSistema by remember { mutableStateOf(preferenze.coloreDiSistema) }
    var coloreScelto by remember { mutableStateOf(preferenze.colore) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(28.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
        item {
            Text("Tema dell'applicazione", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(
                "Scegli se usare il tema chiaro, scuro, o seguire automaticamente l'impostazione di Windows.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth().widthIn(max = 840.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TemaDesktop.entries.forEach { t ->
                    val attivo = t == temaScelto
                    Card(
                        modifier = Modifier.weight(1f).clickable { temaScelto = t; preferenze.tema = t; onModificato() },
                        colors = CardDefaults.cardColors(containerColor = if (attivo) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant),
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Text(
                                t.etichetta, fontWeight = if (attivo) FontWeight.Bold else FontWeight.SemiBold,
                                color = if (attivo) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                t.descrizione, style = MaterialTheme.typography.bodySmall,
                                color = if (attivo) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        item {
            var stile by remember { mutableStateOf(preferenze.stile) }
            Text("Stile", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(
                "Superfici e caratteri dell'interfaccia. Colori e tema restano quelli scelti qui sotto.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth().widthIn(max = 840.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                it.mybudget.ui.StileGrafico.entries.forEach { s ->
                    val attivo = s == stile
                    Card(
                        modifier = Modifier.weight(1f).clickable { stile = s; preferenze.stile = s; onModificato() },
                        colors = CardDefaults.cardColors(containerColor = if (attivo) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant),
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Text(s.etichetta, fontWeight = if (attivo) FontWeight.Bold else FontWeight.SemiBold)
                            Spacer(Modifier.height(2.dp))
                            Text(s.nota, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        item {
            Text("Colore principale", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(
                "Il colore di pulsanti, schede, grafici e accenti dell'interfaccia.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))

            Card(
                modifier = Modifier.fillMaxWidth().widthIn(max = 840.dp).clickable {
                    coloreDiSistema = !coloreDiSistema; preferenze.coloreDiSistema = coloreDiSistema; onModificato()
                },
                colors = CardDefaults.cardColors(containerColor = if (coloreDiSistema) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(36.dp).clip(CircleShape).background(sistema.accento ?: MaterialTheme.colorScheme.primary))
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text("Colore di sistema Windows", fontWeight = FontWeight.SemiBold)
                            Text(
                                if (sistema.accento != null) "Usa il colore d'accento che hai scelto in Windows" else "Windows non lo dice: si usa il blu predefinito",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Checkbox(checked = coloreDiSistema, onCheckedChange = { coloreDiSistema = it; preferenze.coloreDiSistema = it; onModificato() })
                }
            }

            Spacer(Modifier.height(20.dp))
            Text("Oppure scegli una palette:", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth().widthIn(max = 840.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                PreferenzeDesktop.COLORI.forEach { col ->
                    val selezionato = !coloreDiSistema && coloreScelto.equals(col.hex, ignoreCase = true)
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.clickable {
                            coloreDiSistema = false; preferenze.coloreDiSistema = false
                            coloreScelto = col.hex; preferenze.colore = col.hex; onModificato()
                        },
                    ) {
                        Box(
                            Modifier.size(46.dp).clip(CircleShape).background(coloreDaHex(col.hex) ?: Color.Gray)
                                .border(if (selezionato) 3.dp else 1.dp, if (selezionato) MaterialTheme.colorScheme.onSurface else Color.Transparent, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) { if (selezionato) Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp)) }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            col.nome, style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selezionato) FontWeight.Bold else FontWeight.Normal,
                            color = if (selezionato) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        item {
            var palette by remember { mutableStateOf(preferenze.paletteSoldi) }
            val scuroOra = MaterialTheme.colorScheme.background.luminance() < 0.5f
            Text("Colori di entrate e uscite", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(
                "Valgono per importi, grafici e totali. Restano di questo computer, come il tema.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth().widthIn(max = 840.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                it.mybudget.ui.PaletteSoldi.entries.forEach { p ->
                    val attiva = p == palette
                    val colori = p.colori(scuroOra)
                    Card(
                        modifier = Modifier.weight(1f).clickable { palette = p; preferenze.paletteSoldi = p; onModificato() },
                        colors = CardDefaults.cardColors(containerColor = if (attiva) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant),
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("+120,00", color = colori.entrata, fontWeight = FontWeight.SemiBold)
                                Text("−45,50", color = colori.uscita, fontWeight = FontWeight.SemiBold)
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(p.etichetta, fontWeight = if (attiva) FontWeight.Bold else FontWeight.SemiBold)
                            Text(p.nota, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Backup, ripristino e ripartenza da zero. Tutto quello che tocca file o
 * database gira fuori dal thread dell'interfaccia: generare un backup di
 * cinque anni di movimenti bloccava la finestra.
 */
/** Come si apre la home: il periodo di partenza e i riquadri, come "Movimenti e home" su Android. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun PannelloMovimentiHome(preferenze: PreferenzeDesktop) {
    var riquadri by remember { mutableStateOf(preferenze.riquadriHome) }
    var periodoHome by remember { mutableStateOf(preferenze.periodoHome) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(28.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
        item {
            Text("Panoramica", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(
                "Il periodo da cui parte la prima pagina, quali riquadri si vedono e in che ordine.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                it.mybudget.core.home.Period.entries.forEach { p ->
                    androidx.compose.material3.FilterChip(
                        selected = p == periodoHome,
                        onClick = { periodoHome = p; preferenze.periodoHome = p },
                        label = { Text(p.label) },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Box(Modifier.widthIn(max = 520.dp)) {
                RegolaComposizione(RiquadroPanoramica.entries, { it.titolo }, riquadri, riordinabile = true) {
                    riquadri = it; preferenze.riquadriHome = it
                }
            }
        }

    }
}

/**
 * Esito di un'operazione lunga, in fondo al pannello che l'ha lanciata.
 */
@Composable
private fun Esito(msg: String?, errore: Boolean) {
    msg ?: return
    Spacer(Modifier.height(14.dp))
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
            .background(if (errore) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer).padding(14.dp),
    ) {
        Text(msg, style = MaterialTheme.typography.bodySmall, color = if (errore) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer)
    }
}

/** Esegue un'operazione lunga fuori dal thread dell'interfaccia, tenendo traccia di occupato ed esito. */
private class Operazione(private val scope: kotlinx.coroutines.CoroutineScope) {
    var occupato by mutableStateOf(false)
    var esito by mutableStateOf<String?>(null)
    var errore by mutableStateOf(false)
    fun esegui(blocco: suspend () -> String?) {
        occupato = true
        scope.launch {
            try { esito = blocco(); errore = false } catch (e: Exception) { esito = "Errore: ${e.message}"; errore = true } finally { occupato = false }
        }
    }
}

/**
 * Backup e ripristino. Tutto quello che tocca file o database gira fuori dal
 * thread dell'interfaccia: generare un backup di cinque anni di movimenti
 * bloccava la finestra.
 */
@Composable
fun PannelloBackup(c: Contenitore) {
    val scope = rememberCoroutineScope()
    val op = remember { Operazione(scope) }
    LazyColumn(Modifier.fillMaxSize().padding(28.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item {
            Text("Backup e ripristino", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                "Un file JSON compatibile con l'app Android: conti, movimenti, categorie, budget, persone e impostazioni.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(enabled = !op.occupato, onClick = {
                    val chooser = javax.swing.JFileChooser().apply {
                        dialogTitle = "Salva backup JSON"
                        fileFilter = javax.swing.filechooser.FileNameExtensionFilter("File JSON (*.json)", "json")
                        val sdf = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.getDefault())
                        selectedFile = File("mybudget_backup_${sdf.format(java.util.Date())}.json")
                    }
                    if (chooser.showSaveDialog(null) == javax.swing.JFileChooser.APPROVE_OPTION) {
                        var f = chooser.selectedFile
                        if (!f.name.endsWith(".json", ignoreCase = true)) f = File(f.parentFile, "${f.name}.json")
                        val destinazione = f
                        op.esegui {
                            withContext(Dispatchers.IO) { destinazione.writeText(c.backup.generaBackup()) }
                            "Backup salvato in ${destinazione.name} (${destinazione.length() / 1024} KB)."
                        }
                    }
                }) { Text("Esporta backup…") }
                OutlinedButton(enabled = !op.occupato, onClick = {
                    val chooser = javax.swing.JFileChooser().apply {
                        dialogTitle = "Scegli il file di backup"
                        fileFilter = javax.swing.filechooser.FileNameExtensionFilter("File JSON (*.json)", "json")
                    }
                    if (chooser.showOpenDialog(null) == javax.swing.JFileChooser.APPROVE_OPTION) {
                        val file = chooser.selectedFile
                        op.esegui {
                            val r = withContext(Dispatchers.IO) { c.backup.ripristinaDaJson(file.readText()) }
                            c.store.invalida()
                            "Ripristino completato: ${r.movimenti} movimenti, ${r.conti} conti e ${r.categorie} categorie caricati."
                        }
                    }
                }) { Text("Ripristina da file…") }
            }
            Esito(op.esito, op.errore)
        }
    }
}

/**
 * Le operazioni da maneggiare con cura, come "Avanzate" su Android: verifica
 * con il cloud, ripubblicare questo computer come base, svuotare.
 *
 * Svuotare passa dallo stesso servizio di Android ([it.mybudget.core.setup.ResetService]):
 * prima qui si cancellavano a mano solo alcune tabelle, e restavano modelli,
 * piani delle categorie, persone e tag dei movimenti.
 */
@Composable
fun PannelloAvanzate(c: Contenitore, onSincronizzaComeBase: suspend () -> String?, conAccount: Boolean) {
    val scope = rememberCoroutineScope()
    val op = remember { Operazione(scope) }
    var svuota by remember { mutableStateOf<Boolean?>(null) } // vero = anche sul cloud

    svuota?.let { dappertutto ->
        AlertDialog(
            onDismissRequest = { svuota = null },
            title = { Text(if (dappertutto) "Svuotare dappertutto?" else "Svuotare questo computer?") },
            text = {
                Text(
                    if (dappertutto) "Movimenti, conti, categorie e tutto il resto vengono cancellati qui, sul cloud e sugli altri dispositivi al loro prossimo giro. Non si può annullare."
                    else "Il registro di questo computer torna com'era al primo avvio. Con l'account collegato, al prossimo giro i dati tornano dal cloud.",
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        svuota = null
                        op.esegui {
                            val messaggio = withContext(Dispatchers.IO) {
                                if (dappertutto) when (val r = c.sync.svuotaDappertutto()) {
                                    is it.mybudget.core.sync.SyncCall.Ok -> "Svuotato qui e sul cloud."
                                    is it.mybudget.core.sync.SyncCall.Errore -> throw IllegalStateException(r.messaggio)
                                } else {
                                    val sessione = (c.auth.state.value as? it.mybudget.core.auth.AuthState.SignedIn)?.session
                                    it.mybudget.core.setup.ResetService(c.db).svuotaTutto(sessione)
                                    "Registro di questo computer svuotato."
                                }
                            }
                            c.store.invalida()
                            messaggio
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) { Text("Svuota") }
            },
            dismissButton = { TextButton(onClick = { svuota = null }) { Text("Annulla") } },
        )
    }

    LazyColumn(Modifier.fillMaxSize().padding(28.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (conAccount && c.sync.configurata) {
            item {
                PannelloVerifica { c.sync.verifica() }
            }
            item {
                HorizontalDivider(); Spacer(Modifier.height(8.dp))
                Text("Questo computer come base", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "Ripubblica sul cloud tutto quello che c'è qui, sopra la copia che c'è là. Serve solo se il cloud si è rovinato.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedButton(enabled = !op.occupato, onClick = { op.esegui { onSincronizzaComeBase() } }) { Text("Pubblica come base sul cloud") }
            }
        }
        item {
            HorizontalDivider(); Spacer(Modifier.height(8.dp))
            Text("Ricominciare da capo", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                "Svuota il registro e lo riporta allo stato iniziale.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = { svuota = false }, enabled = !op.occupato) { Text("Svuota questo computer…") }
                if (conAccount && c.sync.configurata) OutlinedButton(onClick = { svuota = true }, enabled = !op.occupato) {
                    Text("Svuota dappertutto…", color = MaterialTheme.colorScheme.error)
                }
            }
            Esito(op.esito, op.errore)
        }
    }
}

/** Cosa serve alla pagina "Account e sincronizzazione". */
class AccountImpostazioni(
    val email: String?,
    val sync: it.mybudget.next.sync.StatoSync,
    val onAccedi: () -> Unit,
    val onEsci: () -> Unit,
)

/** Account e sincronizzazione, come la prima pagina delle impostazioni Android. */
@Composable
fun PannelloAccountImpostazioni(a: AccountImpostazioni) {
    val ind = a.sync.indicatore
    LazyColumn(Modifier.fillMaxSize().padding(28.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item {
            Text("Account", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(
                a.email?.let { "Collegato come $it. I dati si sincronizzano con il telefono attraverso il cloud." }
                    ?: "Nessun account: i dati restano solo su questo computer.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            if (a.email != null) OutlinedButton(onClick = a.onEsci) { Text("Esci dall'account") }
            else Button(onClick = a.onAccedi) { Text("Accedi con Google") }
        }
        if (a.email != null) item {
            HorizontalDivider(); Spacer(Modifier.height(8.dp))
            Text("Sincronizzazione", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(
                when {
                    ind.inCorso -> "In corso…"
                    ind.errore != null -> "L'ultimo giro non è riuscito: ${ind.errore}"
                    ind.ultimaRiuscita != null -> "Ultimo giro riuscito: " + java.text.SimpleDateFormat("d MMMM yyyy, HH:mm", java.util.Locale.ITALIAN).format(java.util.Date(ind.ultimaRiuscita!!))
                    else -> "Mai sincronizzato."
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (ind.errore != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "Parte da sola qualche secondo dopo ogni modifica e all'avvio. Le righe ferme e quelle sovrascritte si vedono dal riquadro dell'account, in fondo alla barra a sinistra.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            Button(onClick = { a.sync.sincronizza() }, enabled = !ind.inCorso) { Text("Sincronizza ora") }
        }
    }
}
