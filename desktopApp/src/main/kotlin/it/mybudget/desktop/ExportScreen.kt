package it.mybudget.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.mybudget.core.export.EsitoExport
import it.mybudget.core.export.SceltaExport
import it.mybudget.core.export.TipoExport
import it.mybudget.core.home.Period
import it.mybudget.core.home.PeriodSelection
import it.mybudget.core.home.oggi
import java.awt.FileDialog
import java.io.File

/**
 * Portarsi via i propri dati (modulo 2.5 / 3.2): il motore e' lo stesso di
 * Android, condiviso in `ExportService`; qui manca solo la schermata, ed e'
 * anche piu' naturale che sul telefono - il file si salva dove si vuole,
 * senza passare dalla condivisione.
 */
@Composable
fun ExportScreen(container: AppContainer, onChiudi: () -> Unit) {
    val oggi = remember { oggi() }
    var tipo by remember { mutableStateOf(TipoExport.EXCEL_COMPATIBILE) }
    var periodo by remember { mutableStateOf<PeriodSelection>(PeriodSelection.Calendar(Period.MONTH)) }
    val intervallo = remember(periodo) { periodo.range(oggi) }
    val debitori = remember { container.export.debitori() }
    var personaId by remember { mutableStateOf<String?>(null) }
    var esito by remember { mutableStateOf<EsitoExport?>(null) }
    var menuTipo by remember { mutableStateOf(false) }
    var menuPersona by remember { mutableStateOf(false) }

    fun esporta() {
        esito = null
        val nomeFile = container.export.nomeFile(
            tipo, oggi,
            dettaglio = if (tipo.scelta == SceltaExport.PERSONE) debitori.firstOrNull { it.first == personaId }?.second else null,
        )
        val dialogo = FileDialog(null as java.awt.Frame?, "Salva come", FileDialog.SAVE)
        dialogo.file = nomeFile
        dialogo.isVisible = true
        val cartella = dialogo.directory ?: return
        val nome = dialogo.file ?: return
        esito = container.export.esporta(
            tipo = tipo, destinazione = File(cartella, nome), periodo = intervallo,
            nomePeriodo = periodo.describe(oggi),
            personId = personaId,
            periodoPrima = periodo.previous(oggi)?.range(oggi),
            nomePeriodoPrima = periodo.previous(oggi)?.describe(oggi),
        )
    }

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onChiudi) { Text("‹  Home") }
                Text("Esporta", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(80.dp))
            }
            HorizontalDivider()

            Column(Modifier.fillMaxSize().padding(28.dp).widthIn(max = 640.dp)) {
                Text("Cosa", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                TipoExport.entries.forEach { t ->
                    Card(
                        Modifier.fillMaxWidth().padding(bottom = 8.dp).clickable { tipo = t; personaId = null },
                        colors = CardDefaults.cardColors(containerColor = if (t == tipo) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant),
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Text(t.etichetta, fontWeight = FontWeight.Medium)
                            Text(t.descrizione, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Text("Periodo", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Box {
                    OutlinedTextField(periodo.describe(oggi), {}, Modifier.fillMaxWidth().clickable { menuTipo = true }, readOnly = true, singleLine = true)
                    DropdownMenu(menuTipo, { menuTipo = false }) {
                        Period.entries.forEach { p -> DropdownMenuItem(text = { Text(p.label) }, onClick = { periodo = PeriodSelection.Calendar(p); menuTipo = false }) }
                    }
                }

                if (tipo.scelta == SceltaExport.PERSONE) {
                    Spacer(Modifier.height(14.dp))
                    Text("Per chi", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(6.dp))
                    Box {
                        OutlinedTextField(
                            debitori.firstOrNull { it.first == personaId }?.second ?: "Tutti",
                            {}, Modifier.fillMaxWidth().clickable { menuPersona = true }, readOnly = true, singleLine = true,
                        )
                        DropdownMenu(menuPersona, { menuPersona = false }) {
                            DropdownMenuItem(text = { Text("Tutti") }, onClick = { personaId = null; menuPersona = false })
                            debitori.forEach { (id, nome) -> DropdownMenuItem(text = { Text(nome) }, onClick = { personaId = id; menuPersona = false }) }
                        }
                    }
                }

                Spacer(Modifier.height(20.dp))
                Button(onClick = ::esporta) { Text("Esporta…") }

                esito?.let { e ->
                    Spacer(Modifier.height(14.dp))
                    val (messaggio, colore) = when (e) {
                        is EsitoExport.Fatto -> "Scritto ${e.file.name}: ${e.righe} righe." to MaterialTheme.colorScheme.primary
                        is EsitoExport.Vuoto -> e.messaggio to MaterialTheme.colorScheme.onSurfaceVariant
                        is EsitoExport.Fallito -> e.messaggio to MaterialTheme.colorScheme.error
                    }
                    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(colore.copy(alpha = 0.12f)).padding(12.dp)) {
                        Text(messaggio, style = MaterialTheme.typography.bodySmall, color = colore)
                    }
                }
            }
        }
    }
}
