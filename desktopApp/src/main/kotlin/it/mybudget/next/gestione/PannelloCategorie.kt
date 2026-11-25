package it.mybudget.next.gestione

import androidx.compose.runtime.collectAsState
import androidx.compose.material3.CardDefaults
import it.mybudget.ui.*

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import it.mybudget.core.category.CategoryDraft
import it.mybudget.core.category.CategoryNode
import it.mybudget.core.model.CategoryKind
import it.mybudget.core.category.PianoCategoria
import it.mybudget.core.home.oggi
import it.mybudget.ui.StatoModuloPiano
import it.mybudget.ui.ModuloPianoCategoria
import it.mybudget.next.Contenitore
import it.mybudget.next.editor.SchedaTipo
import it.mybudget.next.ui.DialogoConfermaUscita
import it.mybudget.ui.ICONE_CATEGORIA
import it.mybudget.ui.coloreDaHex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Quale dialogo di categoria è aperto: una famiglia nuova, una figlia nuova, o una esistente. */
private sealed interface CategoriaAperta {
    data object NuovaFamiglia : CategoriaAperta
    data class NuovaFiglia(val famigliaId: String) : CategoriaAperta
    data class Esistente(val nodo: CategoryNode) : CategoriaAperta
}

@Composable
fun PannelloCategorie(c: Contenitore, dati: DatiGestione, operazioni: OperazioniGestione) {
    val scope = rememberCoroutineScope()
    var genere by remember { mutableStateOf(CategoryKind.EXPENSE) }
    var aperta by remember { mutableStateOf<CategoriaAperta?>(null) }
    var messaggio by remember { mutableStateOf<String?>(null) }
    val albero = dati.categorie(genere)

    suspend fun <T> scrivi(blocco: () -> T): T = withContext(Dispatchers.IO) { blocco() }.also { c.store.invalida() }

    aperta?.let { qual ->
        val esistente = (qual as? CategoriaAperta.Esistente)?.nodo
        val draft = esistente?.asDraft() ?: CategoryDraft(
            name = "", kind = genere, parentId = (qual as? CategoriaAperta.NuovaFiglia)?.famigliaId,
        )
        // Il piano (tipo e obiettivo) c'e' solo per le uscite gia' create.
        val conPiano = esistente != null && esistente.kind == CategoryKind.EXPENSE
        val piano by androidx.compose.runtime.produceState<PianoCategoria?>(null, esistente?.id) {
            value = if (conPiano) withContext(Dispatchers.IO) { c.piani.piano(esistente!!.id) } else null
        }
        if (conPiano && piano == null) return@let
        DialogoCategoria(
            draft = draft,
            piano = piano,
            onSalvaPiano = { p -> scrivi { c.piani.salva(p) } },
            famiglie = albero.filter { !it.archived && it.id != esistente?.id },
            conMovimenti = (esistente?.movements ?: 0) > 0,
            archiviata = esistente?.archived == true,
            onChiudi = { aperta = null },
            onSalva = { d ->
                val problemi = scrivi { operazioni.salvaCategoria(d) }
                if (problemi.isEmpty()) aperta = null
                problemi
            },
            onArchivia = esistente?.let { e -> { scope.launch { scrivi { operazioni.archiviaCategoria(e) }; aperta = null } } },
            onElimina = esistente?.takeIf { it.movements == 0 }?.let { e ->
                { scope.launch { val p = scrivi { operazioni.eliminaCategoria(e.id) }; aperta = null; messaggio = p.firstOrNull() } }
            },
        )
    }

    messaggio?.let { testo ->
        AlertDialog(
            onDismissRequest = { messaggio = null },
            title = { Text("Non si può") },
            text = { Text(testo) },
            confirmButton = { Button(onClick = { messaggio = null }) { Text("Ho capito") } },
        )
    }

    var selezionata by remember(genere) { mutableStateOf<String?>(null) }
    val snapshot by c.store.snapshot.collectAsState()
    ElencoConDettaglio(elenco = { largo ->
    fun apri(nodo: CategoryNode) { if (largo) selezionata = nodo.id else aperta = CategoriaAperta.Esistente(nodo) }
    val scelta = if (largo) selezionata ?: albero.firstOrNull()?.id else null
    Column(Modifier.fillMaxSize().padding(24.dp)) {
        Row(Modifier.widthIn(max = 720.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row {
                SchedaTipo("Uscite", genere == CategoryKind.EXPENSE, Modifier.width(120.dp)) { genere = CategoryKind.EXPENSE }
                SchedaTipo("Entrate", genere == CategoryKind.INCOME, Modifier.width(120.dp)) { genere = CategoryKind.INCOME }
            }
            Button(onClick = { aperta = CategoriaAperta.NuovaFamiglia }) { Text("+ Nuova famiglia") }
        }
        Spacer(Modifier.height(14.dp))
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(albero, key = { it.id }) { famiglia ->
                Column(Modifier.widthIn(max = 720.dp)) {
                    Card(
                        Modifier.fillMaxWidth().clickable { apri(famiglia) },
                        colors = if (famiglia.id == scelta) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer) else CardDefaults.cardColors(),
                    ) {
                        Row(Modifier.padding(12.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(10.dp).clip(CircleShape).background(coloreDaHex(famiglia.color) ?: MaterialTheme.colorScheme.primary))
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    famiglia.name + if (famiglia.archived) " (archiviata)" else "", fontWeight = FontWeight.Medium,
                                    color = if (famiglia.archived) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("${famiglia.movements} mov.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.width(10.dp))
                                TextButton(onClick = { aperta = CategoriaAperta.NuovaFiglia(famiglia.id) }) { Text("+ figlia") }
                            }
                        }
                    }
                    famiglia.children.forEach { figlia ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                                .background(if (figlia.id == scelta) MaterialTheme.colorScheme.secondaryContainer else androidx.compose.ui.graphics.Color.Transparent)
                                .clickable { apri(figlia) }.padding(start = 28.dp, top = 8.dp, bottom = 8.dp, end = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                figlia.name + if (figlia.archived) " (archiviata)" else "", style = MaterialTheme.typography.bodyMedium,
                                color = if (figlia.archived) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                            )
                            Text("${figlia.movements} mov.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
    }, dettaglio = {
        val tutte = albero.flatMap { listOf(it) + it.children }
        val nodo = tutte.firstOrNull { it.id == selezionata } ?: albero.firstOrNull()
        if (nodo == null) DettaglioVuoto("Nessuna categoria.")
        else {
            val righe = remember(snapshot, nodo.id) {
                snapshot.righe.filter { it.categoryId == nodo.id || snapshot.famigliaDi(it.categoryId) == nodo.id }
            }
            val base = snapshot.panoramica?.baseCurrency ?: "EUR"
            val famiglia = albero.firstOrNull { f -> f.children.any { it.id == nodo.id } }
            SchedaDettaglio(
                titolo = nodo.name,
                colore = coloreDaHex(nodo.color ?: famiglia?.color) ?: MaterialTheme.colorScheme.primary,
                sottotitolo = listOfNotNull(
                    famiglia?.let { "In ${it.name}" } ?: if (nodo.children.isNotEmpty()) "Famiglia con ${nodo.children.size} sottocategorie" else "Famiglia",
                    if (nodo.archived) "archiviata" else null,
                ).joinToString(" · "),
                cifre = cifreDiPeriodo(righe, base),
                righe = righe,
                snapshot = snapshot,
                onModifica = { aperta = CategoriaAperta.Esistente(nodo) },
            )
        }
    })
}

/**
 * Una categoria nuova o da modificare. «Dove sta» è un elenco dentro il
 * dialogo e non una tendina: una tendina aperta sopra un dialogo non si
 * vedeva, e senza non si riusciva a scegliere la famiglia.
 */
@Composable
private fun DialogoCategoria(
    draft: CategoryDraft,
    piano: PianoCategoria?,
    onSalvaPiano: suspend (PianoCategoria) -> List<String>,
    famiglie: List<CategoryNode>,
    conMovimenti: Boolean,
    archiviata: Boolean,
    onChiudi: () -> Unit,
    onSalva: suspend (CategoryDraft) -> List<String>,
    onArchivia: (() -> Unit)?,
    onElimina: (() -> Unit)?,
) {
    val scope = rememberCoroutineScope()
    var nome by remember { mutableStateOf(draft.name) }
    var padre by remember { mutableStateOf(draft.parentId) }
    var colore by remember { mutableStateOf(draft.color) }
    var icona by remember { mutableStateOf(draft.icon) }
    var problemi by remember { mutableStateOf<List<String>>(emptyList()) }
    var confermaElimina by remember { mutableStateOf(false) }
    var confermaUscita by remember { mutableStateOf(false) }
    val statoPiano = remember(piano) { piano?.let { p -> StatoModuloPiano(p, oggi()) } }

    val modificato = nome != draft.name || padre != draft.parentId || colore != draft.color || icona != draft.icon ||
        statoPiano?.modificato == true
    fun chiudiVerificando() { if (modificato) confermaUscita = true else onChiudi() }

    if (confermaUscita) DialogoConfermaUscita(onScarta = { confermaUscita = false; onChiudi() }, onAnnulla = { confermaUscita = false })

    if (confermaElimina) {
        AlertDialog(
            onDismissRequest = { confermaElimina = false },
            title = { Text("Eliminare \"${draft.name}\"?") },
            text = { Text("Non ha mai avuto movimenti: si può cancellare invece di archiviare.") },
            confirmButton = { Button(onClick = { confermaElimina = false; onElimina?.invoke() }) { Text("Elimina") } },
            dismissButton = { TextButton(onClick = { confermaElimina = false }) { Text("Annulla") } },
        )
    }

    FinestraModulo(
        titolo = if (draft.id == null) "Nuova categoria" else "Modifica categoria",
        onChiudi = { chiudiVerificando() },
        onSalva = {
            scope.launch {
                val (nuovoPiano, problemiPiano) = statoPiano?.risultato() ?: (null to emptyList())
                problemi = problemiPiano.ifEmpty {
                    // Prima il piano: se la categoria si salva e chiude il dialogo, il piano deve essere gia' scritto.
                    nuovoPiano?.takeIf { statoPiano?.modificato == true }?.let { onSalvaPiano(it) }.orEmpty()
                        .ifEmpty { onSalva(draft.copy(name = nome, parentId = padre, color = colore, icon = icona)) }
                }
            }
        },
        problemi = problemi, larghezzaMax = 460,
        azioniASinistra = {
            if (onArchivia != null) TextButton(onClick = onArchivia) { Text(if (archiviata) "Riattiva" else "Archivia") }
            if (onElimina != null && !conMovimenti) TextButton(onClick = { confermaElimina = true }) { Text("Elimina", color = MaterialTheme.colorScheme.error) }
        },
    ) {
        OutlinedTextField(nome, { nome = it }, Modifier.fillMaxWidth(), label = { Text("Nome") }, singleLine = true)
        Spacer(Modifier.height(12.dp))
        Etichetta("DOVE STA")
        Spacer(Modifier.height(4.dp))
        Column(Modifier.fillMaxWidth()) {
            RigaScelta("Primo livello: è una famiglia a sé", padre == null) { padre = null }
            famiglie.filter { it.parentId == null }.forEach { f ->
                RigaScelta(f.name, padre == f.id) { padre = f.id }
            }
        }
        Spacer(Modifier.height(12.dp)); Etichetta("COLORE"); Spacer(Modifier.height(4.dp))
        TavolozzaColori(colore) { colore = it }
        Spacer(Modifier.height(12.dp)); Etichetta("ICONA"); Spacer(Modifier.height(4.dp))
        SelettoreIcone(ICONE_CATEGORIA, icona) { icona = it }
        statoPiano?.let { sp ->
            Spacer(Modifier.height(16.dp))
            ModuloPianoCategoria(sp)
        }
    }
}

@Composable
private fun RigaScelta(testo: String, scelta: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp))
            .background(if (scelta) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(if (scelta) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant))
        Spacer(Modifier.width(10.dp))
        Text(testo, fontWeight = if (scelta) FontWeight.SemiBold else FontWeight.Normal)
    }
}
