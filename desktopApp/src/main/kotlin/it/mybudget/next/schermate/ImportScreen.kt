package it.mybudget.next.schermate

import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxHeight
import it.mybudget.ui.*

import it.mybudget.next.Contenitore
import it.mybudget.next.ui.*

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.mybudget.core.importer.ImportAnalyzer
import it.mybudget.core.importer.ImportOutcome
import it.mybudget.core.importer.ImportPlan
import it.mybudget.core.importer.ImportPreview
import it.mybudget.core.importer.ImportRunner
import it.mybudget.core.importer.ImportWarning
import it.mybudget.core.importer.LegacyXlsxParser
import it.mybudget.core.importer.ParsedWorkbook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.FileDialog
import java.awt.Frame
import java.io.File

/**
 * Import dello storico: si sceglie il file, si guarda cosa succederebbe, si
 * conferma. E finche' non si e' fatto altro, si puo' annullare tutto.
 *
 * L'anteprima non e' una formalita': duemila movimenti importati male non si
 * scoprono guardandoli uno per uno, si scoprono fra sei mesi davanti a un
 * grafico che non torna.
 */
@Composable
fun ImportScreen(container: Contenitore, onChiudi: () -> Unit) {
    val scope = rememberCoroutineScope()
    var csv by remember { mutableStateOf<Pair<String, List<List<String>>>?>(null) }
    var esitoCsv by remember { mutableStateOf<String?>(null) }
    var file by remember { mutableStateOf<File?>(null) }
    var lettura by remember { mutableStateOf<ParsedWorkbook?>(null) }
    var anteprima by remember { mutableStateOf<ImportPreview?>(null) }
    var esito by remember { mutableStateOf<ImportOutcome?>(null) }
    var errore by remember { mutableStateOf<String?>(null) }
    var inCorso by remember { mutableStateOf(false) }

    fun scegliFile() {
        val dialogo = FileDialog(null as Frame?, "Scegli l'export da importare", FileDialog.LOAD)
        dialogo.setFilenameFilter { _, nome -> nome.endsWith(".xlsx", ignoreCase = true) }
        dialogo.isVisible = true
        val scelto = dialogo.file?.let { File(dialogo.directory, it) } ?: return

        file = scelto
        errore = null
        esito = null
        inCorso = true
        scope.launch {
            val risultato = withContext(Dispatchers.IO) {
                runCatching {
                    val parsed = LegacyXlsxParser().parse(scelto)
                    parsed to ImportAnalyzer(container.db, container.ledgerId).analyze(parsed)
                }
            }
            risultato
                .onSuccess { (parsed, prev) -> lettura = parsed; anteprima = prev }
                .onFailure {
                    errore = "Non e' stato possibile leggere il file. " +
                        "Deve essere un .xlsx esportato dall'applicazione precedente."
                }
            inCorso = false
        }
    }

    fun scegliCsv() {
        val dialogo = FileDialog(null as Frame?, "Scegli il CSV della banca", FileDialog.LOAD)
        dialogo.setFilenameFilter { _, nome -> nome.endsWith(".csv", ignoreCase = true) || nome.endsWith(".txt", ignoreCase = true) }
        dialogo.isVisible = true
        val scelto = dialogo.file?.let { File(dialogo.directory, it) } ?: return
        errore = null
        esitoCsv = null
        runCatching { it.mybudget.core.importer.leggiCsv(testoCsv(scelto.readBytes())) }
            .onSuccess { celle ->
                if (celle.isEmpty()) errore = "Il file e' vuoto." else csv = scelto.name to celle
            }
            .onFailure { errore = "Non e' stato possibile leggere il file: ${it.message}" }
    }

    csv?.let { (nome, celle) ->
        val conti = remember { container.conti.overview().all.filterNot { it.closed }.map { ContoImport(it.id, it.name, it.currency) } }
        val uscite = remember { categorieImport(container.categorie.tree(it.mybudget.core.model.CategoryKind.EXPENSE, includeArchived = false)) }
        val entrate = remember { categorieImport(container.categorie.tree(it.mybudget.core.model.CategoryKind.INCOME, includeArchived = false)) }
        val servizio = remember { it.mybudget.core.importer.ImportCsvService(container.db, container.ledgerId, container.transazioni, container.suggerimenti) }
        ImportaCsv(
            nomeFile = nome, celle = celle, conti = conti,
            categorieUscite = uscite, categorieEntrate = entrate, servizio = servizio,
            onImportato = { e ->
                container.store.invalida()
                esitoCsv = "Importati ${e.importati} movimenti da $nome." +
                    if (e.problemi.isEmpty()) "" else " Non importati: " + e.problemi.take(5).joinToString("; ") + if (e.problemi.size > 5) "…" else ""
                csv = null
            },
            onAnnulla = { csv = null },
        )
        return
    }

    fun conferma() {
        val parsed = lettura ?: return
        val prev = anteprima ?: return
        inCorso = true
        scope.launch {
            val risultato = withContext(Dispatchers.IO) {
                runCatching {
                    ImportRunner(container.db, container.ledgerId).run(
                        parsed,
                        ImportPlan(prev.accounts.associate { it.name to it.suggestedType }),
                        file?.name.orEmpty(),
                    )
                }
            }
            risultato
                .onSuccess { esito = it; container.store.invalida() }
                .onFailure { errore = "L'import non e' andato a buon fine: ${it.message}" }
            inCorso = false
        }
    }

    fun annulla() {
        val batch = esito?.batchId ?: return
        inCorso = true
        scope.launch {
            withContext(Dispatchers.IO) {
                runCatching { ImportRunner(container.db, container.ledgerId).revert(batch) }
            }
            container.store.invalida()
            esito = null
            inCorso = false
        }
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            // Due strade, due schede: come i formati di Esporta.
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.height(androidx.compose.foundation.layout.IntrinsicSize.Min)) {
                SchedaSorgente(
                    "CSV della banca",
                    "Il file scaricato dall'home banking. Scegli le colonne, guarda l'anteprima, i movimenti già registrati restano fuori.",
                    enabled = !inCorso, onClick = { scegliCsv() }, modifier = Modifier.weight(1f).fillMaxHeight(),
                )
                SchedaSorgente(
                    "Export dell'app precedente",
                    "Il file .xlsx della vecchia app: tutto lo storico con conti, categorie e rimborsi. Finché non chiudi si può annullare.",
                    enabled = !inCorso, onClick = { scegliFile() }, modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
            if (file != null || anteprima != null || esito != null) {
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    file?.let { Text(it.name, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    if (anteprima != null && esito == null) {
                        Button(onClick = { conferma() }, enabled = !inCorso) {
                            Text("Importa ${anteprima!!.totalRows} movimenti")
                        }
                    }
                    if (esito != null) {
                        OutlinedButton(onClick = { annulla() }, enabled = !inCorso) {
                            Text("Annulla l'import")
                        }
                    }
                }
            }

            if (inCorso) {
                Spacer(Modifier.height(16.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Text("Un attimo...", style = MaterialTheme.typography.bodySmall)
                }
            }

            esitoCsv?.let {
                Spacer(Modifier.height(16.dp))
                Riquadro(it, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
            }

            errore?.let {
                Spacer(Modifier.height(16.dp))
                Riquadro(it, MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
            }

            esito?.let {
                Spacer(Modifier.height(20.dp))
                Riquadro(
                    "Importati ${it.transactions} movimenti su ${it.accountsCreated} conti, " +
                        "${it.lines} righe in tutto. ${it.splitsMerged} acquisti spezzati a mano " +
                        "sono stati uniti in una transazione sola. " +
                        "Finche' non chiudi puoi ancora annullare tutto.",
                    MaterialTheme.colorScheme.primaryContainer,
                    MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }

            anteprima?.takeIf { esito == null }?.let { prev ->
                Spacer(Modifier.height(24.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Numero("Uscite", prev.expenses)
                    Numero("Entrate", prev.incomes)
                    Numero("Giroconti", prev.transfers)
                    Numero("Conti", prev.accounts.size)
                    Numero("Scartate", prev.skipped.size)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Dal ${prev.firstDate} al ${prev.lastDate}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (prev.warnings.isNotEmpty()) {
                    Spacer(Modifier.height(24.dp))
                    Text(
                        "Da guardare prima di confermare",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(8.dp))
                }
            }
        }

        anteprima?.takeIf { esito == null }?.let { prev ->
            items(prev.warnings) { avviso ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(avviso.message, style = MaterialTheme.typography.bodyMedium)
                        if (avviso.details.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            avviso.details.take(6).forEach {
                                Text(
                                    "· $it",
                                    style = MaterialTheme.typography.bodySmall,
                                    
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (avviso.details.size > 6) {
                                Text(
                                    "e altri ${avviso.details.size - 6}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(20.dp))
                Text("Conti trovati", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
            }
            items(prev.accounts) { conto ->
                Card(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.padding(14.dp).fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(conto.name, modifier = Modifier.width(280.dp), fontWeight = FontWeight.Medium)
                        Text(
                            conto.suggestedType,
                            modifier = Modifier.width(140.dp),
                            style = MaterialTheme.typography.bodySmall,
                            
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            "${conto.movements} mov.",
                            style = MaterialTheme.typography.bodySmall,
                            
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SchedaSorgente(titolo: String, testo: String, enabled: Boolean, onClick: () -> Unit, modifier: Modifier) {
    Card(onClick = onClick, enabled = enabled, modifier = modifier.widthIn(max = 460.dp)) {
        Column(Modifier.padding(20.dp)) {
            Text(titolo, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(6.dp))
            Text(testo, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Numero(etichetta: String, valore: Int) {
    Card {
        Column(Modifier.padding(14.dp)) {
            Text(
                etichetta.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                valore.toString(),
                style = MaterialTheme.typography.headlineSmall,
                
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun Riquadro(testo: String, sfondo: androidx.compose.ui.graphics.Color, colore: androidx.compose.ui.graphics.Color) {
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(sfondo).padding(16.dp)
    ) {
        Text(testo, style = MaterialTheme.typography.bodyMedium, color = colore)
    }
}

/** UTF-8 se il file lo e', altrimenti Windows-1252: molte banche esportano cosi'. */
internal fun testoCsv(byte: ByteArray): String = try {
    Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(byte)).toString()
} catch (_: java.nio.charset.CharacterCodingException) {
    String(byte, charset("windows-1252"))
}
