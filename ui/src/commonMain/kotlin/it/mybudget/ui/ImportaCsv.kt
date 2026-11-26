package it.mybudget.ui

import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.mybudget.core.importer.EsitoImportCsv
import it.mybudget.core.importer.FormatoData
import it.mybudget.core.importer.ImportCsvService
import it.mybudget.core.importer.VoceImport
import it.mybudget.core.importer.indovinaMappatura
import it.mybudget.core.importer.righeDa
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Un conto fra cui scegliere dove importare. */
data class ContoImport(val id: String, val nome: String, val valuta: String)

/** Una categoria fra cui scegliere il ripiego. */
data class CategoriaImport(val id: String, val nome: String)

/**
 * L'import di un CSV, uguale su Android e Windows: chi chiama legge il file
 * (ognuno a modo suo) e passa le celle.
 *
 * In alto le colonne, proposte dai nomi e correggibili; sotto l'anteprima, con
 * i doppioni gia' tolti dalla spunta. Ogni cambio di colonne o di conto rifa'
 * l'anteprima, cosi' quello che si vede e' sempre quello che si importera'.
 */
@Composable
fun ImportaCsv(
    nomeFile: String,
    celle: List<List<String>>,
    conti: List<ContoImport>,
    categorieUscite: List<CategoriaImport>,
    categorieEntrate: List<CategoriaImport>,
    servizio: ImportCsvService,
    onImportato: (EsitoImportCsv) -> Unit,
    onAnnulla: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    var mappatura by remember(celle) { mutableStateOf(indovinaMappatura(celle)) }
    var unaColonna by remember(celle) { mutableStateOf(mappatura.importo != null) }
    var conto by remember { mutableStateOf(conti.firstOrNull()) }
    var ripiegoUscite by remember { mutableStateOf<CategoriaImport?>(null) }
    var ripiegoEntrate by remember { mutableStateOf<CategoriaImport?>(null) }
    var voci by remember { mutableStateOf<List<VoceImport>>(emptyList()) }
    var spuntate by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var inCorso by remember { mutableStateOf(false) }
    val lettura = remember(celle, mappatura) { righeDa(celle, mappatura) }

    LaunchedEffect(lettura, conto) {
        val c = conto ?: return@LaunchedEffect
        voci = withContext(Dispatchers.IO) { servizio.anteprima(lettura.righe, c.id) }
        spuntate = voci.filterNot { it.doppione }.map { it.riga.numero }.toSet()
    }

    val colonne: List<Int?> = listOf<Int?>(null) + celle.firstOrNull().orEmpty().indices
    fun nomeColonna(i: Int?): String = when {
        i == null -> "Nessuna"
        mappatura.intestazione -> celle.first().getOrNull(i)?.ifBlank { null } ?: "Colonna ${i + 1}"
        else -> "Colonna ${i + 1} (" + celle.first().getOrNull(i).orEmpty().take(18) + ")"
    }
    val nomi = (categorieUscite + categorieEntrate).associate { it.id to it.nome }
    val scelte = voci.filter { it.riga.numero in spuntate }
    val senzaCategoria = scelte.count { v -> v.categoryId == null && (if (v.riga.importo < 0) ripiegoUscite else ripiegoEntrate) == null }

    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text(nomeFile, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                "${lettura.righe.size} righe lette" + if (lettura.scartate.isNotEmpty()) ", ${lettura.scartate.size} non capite" else "",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item {
            Card(Modifier.widthIn(max = 720.dp).fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                Column(Modifier.padding(vertical = 6.dp)) {
                    RigaTendina("Conto", conto, conti, { it?.nome ?: "Scegli" }, { conto = it })
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("La prima riga sono i nomi delle colonne", Modifier.weight(1f))
                        Switch(mappatura.intestazione, { mappatura = mappatura.copy(intestazione = it) })
                    }
                    RigaTendina("Data", mappatura.data, colonne.filterNotNull(), ::nomeColonna, { mappatura = mappatura.copy(data = it) })
                    RigaTendina("Come sono scritte le date", mappatura.formato, FormatoData.entries, { it.etichetta }, { mappatura = mappatura.copy(formato = it) })
                    RigaTendina("Descrizione", mappatura.descrizione, colonne, ::nomeColonna, { mappatura = mappatura.copy(descrizione = it) })
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Importo con il segno in una colonna sola", Modifier.weight(1f))
                        Switch(unaColonna, {
                            unaColonna = it
                            mappatura = if (it) mappatura.copy(importo = mappatura.importo ?: mappatura.uscite ?: mappatura.entrate, entrate = null, uscite = null)
                            else mappatura.copy(uscite = mappatura.importo, importo = null)
                        })
                    }
                    if (unaColonna) {
                        RigaTendina("Importo", mappatura.importo, colonne, ::nomeColonna, { mappatura = mappatura.copy(importo = it) })
                    } else {
                        RigaTendina("Uscite (addebiti)", mappatura.uscite, colonne, ::nomeColonna, { mappatura = mappatura.copy(uscite = it) })
                        RigaTendina("Entrate (accrediti)", mappatura.entrate, colonne, ::nomeColonna, { mappatura = mappatura.copy(entrate = it) })
                    }
                    RigaTendina(
                        "Categoria delle uscite non riconosciute", ripiegoUscite, listOf<CategoriaImport?>(null) + categorieUscite,
                        { it?.nome ?: "Nessuna: restano fuori" }, { ripiegoUscite = it },
                    )
                    RigaTendina(
                        "Categoria delle entrate non riconosciute", ripiegoEntrate, listOf<CategoriaImport?>(null) + categorieEntrate,
                        { it?.nome ?: "Nessuna: restano fuori" }, { ripiegoEntrate = it },
                    )
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().widthIn(max = 720.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${scelte.size} da importare", fontWeight = FontWeight.SemiBold)
                    val doppioni = voci.count { it.doppione }
                    if (doppioni > 0) Text("$doppioni sembrano già registrati e sono senza spunta.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (senzaCategoria > 0) Text("$senzaCategoria senza categoria: scegline una di ripiego o restano fuori.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.soldi.avviso)
                }
                OutlinedButton(onClick = onAnnulla) { Text("Annulla") }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = {
                        val c = conto ?: return@Button
                        inCorso = true
                        scope.launch {
                            val esito = withContext(Dispatchers.IO) { servizio.importa(scelte, c.id, c.valuta, ripiegoUscite?.id, ripiegoEntrate?.id) }
                            inCorso = false
                            onImportato(esito)
                        }
                    },
                    enabled = !inCorso && conto != null && scelte.isNotEmpty() && mappatura.completa,
                ) { Text(if (inCorso) "Importo…" else "Importa") }
            }
        }
        items(voci, key = { it.riga.numero }) { v ->
            val r = v.riga
            Row(
                Modifier.fillMaxWidth().widthIn(max = 720.dp).horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(r.numero in spuntate, { spuntate = if (it) spuntate + r.numero else spuntate - r.numero })
                Text(dataItaliana(r.data), Modifier.width(96.dp), style = MaterialTheme.typography.bodySmall)
                Column(Modifier.widthIn(min = 200.dp, max = 400.dp)) {
                    Text(r.descrizione.ifBlank { "(senza descrizione)" }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        when {
                            v.doppione -> "Già registrato"
                            v.categoryId != null -> nomi[v.categoryId] ?: "Categoria riconosciuta"
                            else -> "Categoria da scegliere"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (v.doppione || v.categoryId == null) MaterialTheme.soldi.avviso else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    importoConSegno(r.importo), fontWeight = FontWeight.SemiBold,
                    color = if (r.importo < 0) MaterialTheme.soldi.uscita else MaterialTheme.soldi.entrata,
                )
            }
        }
        if (lettura.scartate.isNotEmpty()) item {
            Spacer(Modifier.height(8.dp))
            Text(
                "Righe non capite: " + lettura.scartate.take(12).joinToString { "${it.first} (${it.second})" } +
                    if (lettura.scartate.size > 12) "…" else "",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Le categorie su cui si possono registrare righe: le foglie dell'albero, archiviate escluse. */
fun categorieImport(albero: List<it.mybudget.core.category.CategoryNode>): List<CategoriaImport> =
    albero.filterNot { it.archived }.flatMap { famiglia ->
        val figlie = famiglia.children.filterNot { it.archived }
        if (figlie.isEmpty()) listOf(CategoriaImport(famiglia.id, famiglia.name))
        else figlie.map { CategoriaImport(it.id, "${famiglia.name} · ${it.name}") }
    }

