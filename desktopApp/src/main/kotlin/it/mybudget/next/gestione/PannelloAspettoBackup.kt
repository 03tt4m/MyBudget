package it.mybudget.next.gestione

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
import androidx.compose.material3.Card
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

/** Tema e colore dell'app, e come si apre la Panoramica. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun PannelloAspetto(preferenze: PreferenzeDesktop, sistema: AspettoSistema, onModificato: () -> Unit) {
    var temaScelto by remember { mutableStateOf(preferenze.tema) }
    var coloreDiSistema by remember { mutableStateOf(preferenze.coloreDiSistema) }
    var coloreScelto by remember { mutableStateOf(preferenze.colore) }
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
@Composable
fun PannelloBackup(c: Contenitore, onSincronizzaComeBase: suspend () -> String?) {
    val scope = rememberCoroutineScope()
    var occupato by remember { mutableStateOf(false) }
    var svuota by remember { mutableStateOf(false) }
    var esito by remember { mutableStateOf<String?>(null) }
    var isErrore by remember { mutableStateOf(false) }

    fun eseguiOp(blocco: suspend () -> String?) {
        occupato = true
        scope.launch {
            try {
                esito = blocco()
                isErrore = false
            } catch (e: Exception) {
                esito = "Errore: ${e.message}"
                isErrore = true
            } finally {
                occupato = false
            }
        }
    }

    if (svuota) {
        AlertDialog(
            onDismissRequest = { svuota = false },
            title = { Text("Svuotare tutto il registro?") },
            text = {
                Text(
                    "Tutti i movimenti, conti, categorie e tag verranno cancellati e il registro tornerà com'era al primo avvio. " +
                        "Questa operazione non si può annullare.",
                )
            },
            confirmButton = {
                Button(onClick = {
                    svuota = false
                    eseguiOp {
                        withContext(Dispatchers.IO) {
                            c.db.transaction {
                                c.db.ledgerQueries.hardDeleteLedgerLines(c.ledgerId)
                                c.db.ledgerQueries.hardDeleteLedgerTxns(c.ledgerId)
                                c.db.ledgerQueries.hardDeleteLedgerAccounts(c.ledgerId)
                                c.db.ledgerQueries.hardDeleteLedgerSettlements(c.ledgerId)
                                c.db.ledgerQueries.hardDeleteLedgerClaims(c.ledgerId)
                                c.db.ledgerQueries.hardDeleteLedgerBudgets(c.ledgerId)
                                c.db.ledgerQueries.hardDeleteLedgerGoals(c.ledgerId)
                                c.db.ledgerQueries.hardDeleteLedgerRecurrences(c.ledgerId)
                                c.db.ledgerQueries.hardDeleteLedgerContents(c.ledgerId)
                                c.db.ledgerQueries.hardDeleteLedgerTags(c.ledgerId)
                                c.db.ledgerQueries.hardDeleteLedgerTypes(c.ledgerId)
                            }
                            Bootstrap(c.db).ensureDefaults(c.ledgerId, System.currentTimeMillis())
                        }
                        c.store.invalida()
                        "Registro svuotato."
                    }
                }) { Text("Svuota tutto") }
            },
            dismissButton = { TextButton(onClick = { svuota = false }) { Text("Annulla") } },
        )
    }

    LazyColumn(Modifier.fillMaxSize().padding(28.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item {
            Text("Backup e ripristino", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                "Un file JSON compatibile con l'app Android: conti, movimenti, categorie, budget, persone e impostazioni.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(enabled = !occupato, onClick = {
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
                        eseguiOp {
                            withContext(Dispatchers.IO) { destinazione.writeText(c.backup.generaBackup()) }
                            "Backup salvato in ${destinazione.name} (${destinazione.length() / 1024} KB)"
                        }
                    }
                }) { Text("Esporta backup…") }

                Button(enabled = !occupato, onClick = {
                    val chooser = javax.swing.JFileChooser().apply {
                        dialogTitle = "Scegli il file di backup"
                        fileFilter = javax.swing.filechooser.FileNameExtensionFilter("File JSON (*.json)", "json")
                    }
                    if (chooser.showOpenDialog(null) == javax.swing.JFileChooser.APPROVE_OPTION) {
                        val file = chooser.selectedFile
                        eseguiOp {
                            val r = withContext(Dispatchers.IO) { c.backup.ripristinaDaJson(file.readText()) }
                            c.store.invalida()
                            "Ripristino completato: ${r.movimenti} movimenti, ${r.conti} conti e ${r.categorie} categorie caricati."
                        }
                    }
                }) { Text("Ripristina da file…") }

                Button(enabled = !occupato, onClick = { eseguiOp { onSincronizzaComeBase() } }) { Text("Pubblica come base sul cloud") }
            }

            esito?.let { msg ->
                Spacer(Modifier.height(14.dp))
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                        .background(if (isErrore) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer).padding(14.dp),
                ) {
                    Text(msg, style = MaterialTheme.typography.bodySmall, color = if (isErrore) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }

            if (c.sync.configurata) {
                Spacer(Modifier.height(24.dp)); HorizontalDivider(); Spacer(Modifier.height(16.dp))
                PannelloVerifica { c.sync.verifica() }
            }

            Spacer(Modifier.height(24.dp)); HorizontalDivider(); Spacer(Modifier.height(16.dp))
            Text("Ricominciare da capo", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                "Svuota il registro locale e lo riporta allo stato iniziale. Utile per ripartire da un nuovo import o da un ripristino pulito.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            Button(onClick = { svuota = true }, enabled = !occupato) { Text("Svuota registro…") }
        }
    }
}
