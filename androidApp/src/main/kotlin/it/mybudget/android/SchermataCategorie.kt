package it.mybudget.android

import it.mybudget.core.category.PianoCategoria
import it.mybudget.core.category.PianoCategorieService
import it.mybudget.core.home.oggi
import it.mybudget.ui.ModuloPianoCategoria
import it.mybudget.ui.StatoModuloPiano
import it.mybudget.ui.*

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import it.mybudget.core.category.CategoryDraft
import it.mybudget.core.category.CategoryNode
import it.mybudget.core.category.CategoryResult
import it.mybudget.core.category.CategoryService
import it.mybudget.core.model.CategoryKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/** L'albero delle categorie di un genere, e quante ce ne sono archiviate. */
class DatiCategorie(versione: Flow<Long>, private val categorie: CategoryService) :
    DatiSchermata<DatiCategorie.Filtro, DatiCategorie.Stato>(
        versione, Filtro(CategoryKind.EXPENSE, false), Stato(emptyList(), 0),
    ) {
    data class Filtro(val genere: CategoryKind, val conArchiviate: Boolean)
    data class Stato(val albero: List<CategoryNode>, val archiviate: Int)

    override fun carica(p: Filtro): Stato {
        val tutte = categorie.tree(p.genere)
        val archiviate = tutte.count { it.archived } +
            tutte.sumOf { f -> f.children.count { it.archived } }
        val albero = if (p.conArchiviate) tutte else categorie.tree(p.genere, includeArchived = false)
        return Stato(albero, archiviate)
    }
}

/**
 * L'albero delle categorie.
 */
@Composable
fun SchermataCategorie(
    categorie: CategoryService,
    piani: PianoCategorieService,
    onModificato: () -> Unit,
) {
    // Sale da sola a ogni scrittura nel database (vedi Modifiche).
    val revisione = LocalVersioneDb.current
    var genere by remember { mutableStateOf(CategoryKind.EXPENSE) }
    var mostraArchiviate by remember { mutableStateOf(false) }
    var inModifica by remember { mutableStateOf<CategoryDraft?>(null) }
    var problema by remember { mutableStateOf<String?>(null) }
    var cerca by remember { mutableStateOf("") }

    val dati = datiSchermata(DatiCategorie::class.java) { DatiCategorie(it, categorie) }
    val stato by dati.osserva(DatiCategorie.Filtro(genere, mostraArchiviate))
    val albero = stato.albero
    val archiviate = stato.archiviate
    val trovate = remember(albero, cerca) { cercaNellAlbero(albero, cerca) }

    fun aggiornato() {
        onModificato()
    }

    val modulo = inModifica
    if (modulo != null) {
        // Il piano (tipo e obiettivo) c'e' solo per le uscite gia' create.
        val conPiano = modulo.id != null && modulo.kind == CategoryKind.EXPENSE
        val piano by produceState<PianoCategoria?>(null, modulo.id) {
            value = if (conPiano) withContext(Dispatchers.IO) { piani.piano(modulo.id!!) } else null
        }
        if (conPiano && piano == null) return
        SchedaCategoria(
            draft = modulo,
            piano = piano,
            onSalvaPiano = { p -> piani.salva(p) },
            famiglie = remember(genere, revisione) {
                categorie.tree(genere).filter { !it.archived }
            },
            onChiudi = { inModifica = null },
            onSalva = { nuovo ->
                val esito = if (nuovo.id == null) categorie.createCategory(nuovo)
                else categorie.updateCategory(nuovo)
                when (esito) {
                    is CategoryResult.Saved -> { inModifica = null; aggiornato(); emptyList() }
                    is CategoryResult.Invalid -> esito.problems
                }
            },
        )
        return
    }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(
                onClick = { inModifica = CategoryDraft(name = "", kind = genere) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Nuova categoria", Modifier.size(28.dp))
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize()) {
            BarraSuperiore(titolo = SezioneMenu.CATEGORIE.titolo)

            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp, end = 16.dp,
                    top = 8.dp, bottom = padding.calculateBottomPadding() + 96.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = genere == CategoryKind.EXPENSE,
                            onClick = { genere = CategoryKind.EXPENSE; problema = null },
                            label = { Text("Uscite") },
                        )
                        FilterChip(
                            selected = genere == CategoryKind.INCOME,
                            onClick = { genere = CategoryKind.INCOME; problema = null },
                            label = { Text("Entrate") },
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    CasellaRicerca(cerca, etichetta = "Cerca una categoria") { cerca = it }
                    if (archiviate > 0) {
                        Row(
                            Modifier.fillMaxWidth().clickable { mostraArchiviate = !mostraArchiviate }
                                .padding(vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "$archiviate archiviate",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                if (mostraArchiviate) "Nascondi" else "Mostra",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    } else {
                        Spacer(Modifier.height(6.dp))
                    }
                }

                problema?.let { testo ->
                    item {
                        Box(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.errorContainer)
                                .clickable { problema = null }
                                .padding(12.dp)
                        ) {
                            Text(
                                testo,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                }

                // Cercando si mostra un elenco piatto e non l'albero potato:
                // tolte le figlie che non c'entrano, il conteggio dei movimenti
                // di una famiglia direbbe una cifra che non e' la sua. Toccando
                // un risultato si apre la scheda, che e' quello per cui la si
                // stava cercando; per archiviare o eliminare si torna
                // all'albero, dove ogni voce ha il suo menu.
                if (cerca.isNotBlank()) {
                    if (trovate.isEmpty()) {
                        item { NessunRisultato("Nessuna categoria si chiama così.") }
                    }
                    items(trovate, key = { it.categoria.id }) { trovata ->
                        RigaCategoriaTrovata(trovata) { inModifica = trovata.categoria.asDraft() }
                    }
                    return@LazyColumn
                }

                items(albero, key = { it.id }) { famiglia ->
                    Famiglia(
                        famiglia = famiglia,
                        onModifica = { inModifica = it.asDraft() },
                        onArchivia = { nodo, archivia ->
                            categorie.setCategoryArchived(nodo.id, archivia)
                            aggiornato()
                        },
                        onElimina = { nodo ->
                            when (val esito = categorie.deleteCategory(nodo.id)) {
                                is CategoryResult.Saved -> { problema = null; aggiornato() }
                                // Il controllo vero sta nel core, e puo' dire di
                                // no anche quando il menu aveva detto di si':
                                // la spesa potrebbe essere arrivata nel
                                // frattempo dall'altro dispositivo.
                                is CategoryResult.Invalid ->
                                    problema = esito.problems.joinToString("\n")
                            }
                        },
                        onNuovaFiglia = {
                            inModifica = CategoryDraft(name = "", kind = genere, parentId = it.id)
                        },
                    )
                }

                if (albero.isEmpty()) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(vertical = 40.dp), Alignment.Center) {
                            Text(
                                "Nessuna categoria. Il + qui sotto ne crea una.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Famiglia(
    famiglia: CategoryNode,
    onModifica: (CategoryNode) -> Unit,
    onArchivia: (CategoryNode, Boolean) -> Unit,
    onElimina: (CategoryNode) -> Unit,
    onNuovaFiglia: (CategoryNode) -> Unit,
) {
    var aperta by remember { mutableStateOf(false) }
    val tinta = coloreDaHex(famiglia.color) ?: MaterialTheme.colorScheme.primary

    Column(Modifier.padding(vertical = 2.dp)) {
        Card(
            Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = if (famiglia.archived)
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                else MaterialTheme.colorScheme.surfaceVariant,
            ),
        ) {
            Row(
                Modifier.fillMaxWidth().clickable { aperta = !aperta }.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconaCategoria(famiglia.icon, tinta)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        famiglia.name,
                        fontWeight = FontWeight.Medium,
                        color = if (famiglia.archived) MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        buildList {
                            add("${famiglia.movements} mov.")
                            if (famiglia.children.isNotEmpty()) {
                                add("${famiglia.children.size} sotto")
                            }
                            if (famiglia.archived) add("archiviata")
                        }.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                MenuCategoria(
                    nodo = famiglia,
                    onModifica = onModifica,
                    onArchivia = onArchivia,
                    onElimina = onElimina,
                    onNuovaFiglia = onNuovaFiglia,
                )
            }
        }

        if (aperta) {
            famiglia.children.forEach { figlia ->
                Row(
                    Modifier.fillMaxWidth().padding(start = 24.dp, top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconaCategoria(figlia.icon ?: famiglia.icon, tinta, dimensione = 24)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            figlia.name,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (figlia.archived) MaterialTheme.colorScheme.onSurfaceVariant
                            else MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            "${figlia.movements} mov." + if (figlia.archived) " · archiviata" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    MenuCategoria(
                        nodo = figlia,
                        onModifica = onModifica,
                        onArchivia = onArchivia,
                        onElimina = onElimina,
                        onNuovaFiglia = null,
                    )
                }
            }
            TextButton(
                onClick = { onNuovaFiglia(famiglia) },
                modifier = Modifier.padding(start = 20.dp),
            ) { Text("+ Sottocategoria") }
        }
    }
}

@Composable
private fun MenuCategoria(
    nodo: CategoryNode,
    onModifica: (CategoryNode) -> Unit,
    onArchivia: (CategoryNode, Boolean) -> Unit,
    onElimina: (CategoryNode) -> Unit,
    onNuovaFiglia: ((CategoryNode) -> Unit)?,
) {
    var aperto by remember { mutableStateOf(false) }
    var confermaArchiviazione by remember { mutableStateOf(false) }
    var confermaCancellazione by remember { mutableStateOf(false) }

    // Il conteggio di una famiglia comprende gia' quello delle figlie, quindi
    // basta guardare quello: se e' zero non c'e' niente da lasciare orfano.
    val vuota = nodo.movements == 0

    if (confermaCancellazione) {
        val figlie = nodo.children.size
        AlertDialog(
            onDismissRequest = { confermaCancellazione = false },
            title = { Text("Eliminare “${nodo.name}”?") },
            text = {
                Text(
                    buildString {
                        append("Non la usa nessun movimento, quindi non lascia buchi. ")
                        append("L'operazione non si annulla.")
                        if (figlie > 0) {
                            append("\n\nSe ne vanno anche le sue $figlie sottocategorie, ")
                            append("vuote anche loro.")
                        }
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confermaCancellazione = false
                    onElimina(nodo)
                }) { Text("Elimina") }
            },
            dismissButton = {
                TextButton(onClick = { confermaCancellazione = false }) { Text("Annulla") }
            },
        )
    }

    if (confermaArchiviazione) {
        val figlie = nodo.children.size
        AlertDialog(
            onDismissRequest = { confermaArchiviazione = false },
            title = { Text("Archiviare “${nodo.name}”?") },
            text = {
                Text(
                    buildString {
                        append("Sparisce dai selettori, ma ${movimenti(nodo.movements)} che la ")
                        append("usano restano dove sono. Si può riattivare quando vuoi.")
                        if (figlie > 0) {
                            append("\n\nAnche le sue $figlie sottocategorie vengono archiviate: ")
                            append("da sole non sarebbero più raggiungibili.")
                        }
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confermaArchiviazione = false
                    onArchivia(nodo, true)
                }) { Text("Archivia") }
            },
            dismissButton = {
                TextButton(onClick = { confermaArchiviazione = false }) { Text("Annulla") }
            },
        )
    }

    Box {
        TextButton(onClick = { aperto = true }, contentPadding = PaddingValues(8.dp)) {
            Text("⋮", style = MaterialTheme.typography.titleMedium)
        }
        DropdownMenu(expanded = aperto, onDismissRequest = { aperto = false }) {
            DropdownMenuItem(
                text = { Text("Modifica") },
                onClick = { aperto = false; onModifica(nodo) },
            )
            if (onNuovaFiglia != null) {
                DropdownMenuItem(
                    text = { Text("Aggiungi sottocategoria") },
                    onClick = { aperto = false; onNuovaFiglia(nodo) },
                )
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(if (nodo.archived) "Riattiva" else "Archivia") },
                onClick = {
                    aperto = false
                    if (nodo.archived) onArchivia(nodo, false) else confermaArchiviazione = true
                },
            )
            // Elimina c'e' sempre, spento quando non si puo': sparendo del
            // tutto lascerebbe a chiedersi se esiste da qualche altra parte.
            DropdownMenuItem(
                enabled = vuota,
                text = {
                    Column {
                        Text("Elimina")
                        if (!vuota) {
                            Text(
                                "la usano ${movimenti(nodo.movements)}",
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                },
                onClick = { aperto = false; confermaCancellazione = true },
            )
        }
    }
}

/**
 * Il modulo di una categoria: nome, dove sta, icona e colore.
 *
 * @param onSalva restituisce i problemi da mostrare, oppure una lista vuota se
 *   e' andata: cosi' la scheda non deve sapere niente di come si salva.
 */
@Composable
private fun SchedaCategoria(
    draft: CategoryDraft,
    piano: PianoCategoria?,
    onSalvaPiano: (PianoCategoria) -> List<String>,
    famiglie: List<CategoryNode>,
    onChiudi: () -> Unit,
    onSalva: (CategoryDraft) -> List<String>,
) {
    var nome by remember(draft) { mutableStateOf(draft.name) }
    var padre by remember(draft) { mutableStateOf(draft.parentId) }
    var icona by remember(draft) { mutableStateOf(draft.icon) }
    var colore by remember(draft) { mutableStateOf(draft.color) }
    var problemi by remember { mutableStateOf<List<String>>(emptyList()) }
    var menuFamiglie by remember { mutableStateOf(false) }
    var confermaUscita by remember { mutableStateOf(false) }

    val statoPiano = remember(piano) { piano?.let { p -> StatoModuloPiano(p, oggi()) } }

    val modificato = nome != draft.name || padre != draft.parentId ||
        icona != draft.icon || colore != draft.color || statoPiano?.modificato == true
    fun chiudiVerificando() { if (modificato) confermaUscita = true else onChiudi() }

    BackHandler(enabled = true) { chiudiVerificando() }
    if (confermaUscita) {
        DialogoConfermaUscita(onScarta = { confermaUscita = false; onChiudi() }, onAnnulla = { confermaUscita = false })
    }

    // Una famiglia non puo' diventare figlia di se stessa: fuori dall'elenco.
    val scegliibili = famiglie.filter { it.id != draft.id }
    val nomePadre = famiglie.firstOrNull { it.id == padre }?.name

    Surface(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                IntestazioneSelettore(
                    if (draft.id == null) "Nuova categoria" else "Modifica categoria",
                    ::chiudiVerificando,
                    etichettaChiudi = "Annulla",
                )
            }

            item {
                OutlinedTextField(
                    value = nome,
                    onValueChange = { nome = it },
                    label = { Text("Nome") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                )
            }

            item {
                Etichetta("Dove sta")
                Box {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                            .clickable { menuFamiglie = true }
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            nomePadre ?: "Categoria di primo livello",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        Text("▾", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    DropdownMenu(
                        expanded = menuFamiglie,
                        onDismissRequest = { menuFamiglie = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text("Categoria di primo livello") },
                            onClick = { menuFamiglie = false; padre = null },
                        )
                        HorizontalDivider()
                        scegliibili.forEach { f ->
                            DropdownMenuItem(
                                leadingIcon = {
                                    IconaCategoria(
                                        f.icon,
                                        coloreDaHex(f.color) ?: MaterialTheme.colorScheme.primary,
                                        dimensione = 24,
                                    )
                                },
                                text = { Text(f.name) },
                                onClick = { menuFamiglie = false; padre = f.id },
                            )
                        }
                    }
                }
            }

            item {
                Etichetta("Colore")
                TavolozzaColori(colore) { colore = it }
            }

            item {
                Etichetta("Icona")
                SelettoreIcone(ICONE_CATEGORIA, icona) { icona = it }
            }

            statoPiano?.let { sp -> item { ModuloPianoCategoria(sp) } }

            if (problemi.isNotEmpty()) {
                item {
                    Box(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.errorContainer).padding(12.dp)
                    ) {
                        Text(
                            problemi.joinToString("\n"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
            }

            item {
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        val (nuovoPiano, problemiPiano) = statoPiano?.risultato() ?: (null to emptyList())
                        problemi = problemiPiano.ifEmpty {
                            // Prima il piano: se la categoria si salva, la scheda si chiude.
                            nuovoPiano?.takeIf { statoPiano?.modificato == true }?.let(onSalvaPiano).orEmpty()
                                .ifEmpty { onSalva(draft.copy(name = nome, parentId = padre, icon = icona, color = colore)) }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) {
                    Text(if (draft.id == null) "Crea" else "Salva modifiche")
                }
            }
        }
    }
}
