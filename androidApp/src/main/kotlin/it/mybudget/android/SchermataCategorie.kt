package it.mybudget.android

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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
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

/**
 * L'albero delle categorie.
 *
 * Le famiglie sono schede, le figlie righe rientrate sotto la loro: e' lo
 * stesso disegno del selettore che si vede inserendo un movimento, cosi' chi
 * riordina qui ritrova le cose dove le ha messe.
 *
 * Non c'e' un pulsante per cancellare. Le categorie si archiviano: i movimenti
 * che le usano restano, e una spesa del 2021 rimasta senza categoria sarebbe un
 * buco nello storico che nessuno sa piu' ricostruire.
 */
@Composable
fun SchermataCategorie(
    categorie: CategoryService,
    onApriMenu: () -> Unit,
    onModificato: () -> Unit,
) {
    var revisione by remember { mutableIntStateOf(0) }
    var genere by remember { mutableStateOf(CategoryKind.EXPENSE) }
    var mostraArchiviate by remember { mutableStateOf(false) }
    var inModifica by remember { mutableStateOf<CategoryDraft?>(null) }

    val albero = remember(genere, revisione, mostraArchiviate) {
        categorie.tree(genere, includeArchived = mostraArchiviate)
    }
    val archiviate = remember(genere, revisione) {
        categorie.tree(genere).count { it.archived } +
            categorie.tree(genere).sumOf { f -> f.children.count { it.archived } }
    }

    fun aggiornato() {
        revisione++
        onModificato()
    }

    BackHandler(enabled = inModifica != null) { inModifica = null }

    val modulo = inModifica
    if (modulo != null) {
        SchedaCategoria(
            draft = modulo,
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
            androidx.compose.material3.FloatingActionButton(
                onClick = { inModifica = CategoryDraft(name = "", kind = genere) },
            ) { Text("+", style = MaterialTheme.typography.headlineSmall) }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize()) {
            BarraSuperiore(titolo = "Categorie", onApriMenu = onApriMenu)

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
                            onClick = { genere = CategoryKind.EXPENSE },
                            label = { Text("Uscite") },
                        )
                        FilterChip(
                            selected = genere == CategoryKind.INCOME,
                            onClick = { genere = CategoryKind.INCOME },
                            label = { Text("Entrate") },
                        )
                    }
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

                items(albero, key = { it.id }) { famiglia ->
                    Famiglia(
                        famiglia = famiglia,
                        primaDellaLista = famiglia.id == albero.firstOrNull()?.id,
                        ultimaDellaLista = famiglia.id == albero.lastOrNull()?.id,
                        onModifica = { inModifica = it.asDraft() },
                        onArchivia = { nodo, archivia ->
                            categorie.setCategoryArchived(nodo.id, archivia)
                            aggiornato()
                        },
                        onSposta = { nodo, su ->
                            categorie.moveCategory(nodo.id, su)
                            aggiornato()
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
    primaDellaLista: Boolean,
    ultimaDellaLista: Boolean,
    onModifica: (CategoryNode) -> Unit,
    onArchivia: (CategoryNode, Boolean) -> Unit,
    onSposta: (CategoryNode, Boolean) -> Unit,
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
                FrecceRiordino(
                    puoSalire = !primaDellaLista,
                    puoScendere = !ultimaDellaLista,
                    onSu = { onSposta(famiglia, true) },
                    onGiu = { onSposta(famiglia, false) },
                )
                MenuCategoria(
                    nodo = famiglia,
                    onModifica = onModifica,
                    onArchivia = onArchivia,
                    onNuovaFiglia = onNuovaFiglia,
                )
            }
        }

        if (aperta) {
            famiglia.children.forEachIndexed { indice, figlia ->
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
                    FrecceRiordino(
                        puoSalire = indice > 0,
                        puoScendere = indice < famiglia.children.lastIndex,
                        onSu = { onSposta(figlia, true) },
                        onGiu = { onSposta(figlia, false) },
                    )
                    MenuCategoria(
                        nodo = figlia,
                        onModifica = onModifica,
                        onArchivia = onArchivia,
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
private fun FrecceRiordino(
    puoSalire: Boolean,
    puoScendere: Boolean,
    onSu: () -> Unit,
    onGiu: () -> Unit,
) {
    Row {
        TextButton(onClick = onSu, enabled = puoSalire, contentPadding = PaddingValues(6.dp)) {
            Text("▲", style = MaterialTheme.typography.labelMedium)
        }
        TextButton(onClick = onGiu, enabled = puoScendere, contentPadding = PaddingValues(6.dp)) {
            Text("▼", style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun MenuCategoria(
    nodo: CategoryNode,
    onModifica: (CategoryNode) -> Unit,
    onArchivia: (CategoryNode, Boolean) -> Unit,
    onNuovaFiglia: ((CategoryNode) -> Unit)?,
) {
    var aperto by remember { mutableStateOf(false) }
    var confermaArchiviazione by remember { mutableStateOf(false) }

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
                    onChiudi,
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
                        problemi = onSalva(
                            draft.copy(name = nome, parentId = padre, icon = icona, color = colore)
                        )
                    },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) {
                    Text(if (draft.id == null) "Crea" else "Salva modifiche")
                }
            }
        }
    }
}
