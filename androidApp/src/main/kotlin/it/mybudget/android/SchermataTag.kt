package it.mybudget.android

import it.mybudget.ui.*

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import it.mybudget.core.category.CategoryResult
import it.mybudget.core.category.CategoryService
import it.mybudget.core.category.TagDraft
import it.mybudget.core.category.TagNode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * L'elenco dei tag.
 */
@Composable
fun SchermataTag(
    categorie: CategoryService,
    onApriMenu: () -> Unit,
    onModificato: () -> Unit,
) {
    var revisioneLocale by remember { mutableIntStateOf(0) }
    val revisione = revisioneLocale + LocalVersioneDb.current
    var inModifica by remember { mutableStateOf<TagDraft?>(null) }

    val tag by produceState<List<TagNode>>(
        initialValue = emptyList(),
        revisione,
    ) {
        withContext(Dispatchers.IO) {
            value = categorie.tags()
        }
    }
    val vivi = tag.filter { !it.archived }
    val archiviati = tag.filter { it.archived }

    fun aggiornato() {
        revisioneLocale++
        onModificato()
    }

    inModifica?.let { modulo ->
        DialogoTag(
            draft = modulo,
            onAnnulla = { inModifica = null },
            onSalva = { nuovo ->
                val esito = if (nuovo.id == null) categorie.createTag(nuovo)
                else categorie.updateTag(nuovo)
                when (esito) {
                    is CategoryResult.Saved -> { inModifica = null; aggiornato(); emptyList() }
                    is CategoryResult.Invalid -> esito.problems
                }
            },
        )
    }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(
                onClick = { inModifica = TagDraft(name = "") },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Nuovo tag", Modifier.size(28.dp))
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize()) {
            BarraSuperiore(titolo = "Tag", onApriMenu = onApriMenu)

            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp, end = 16.dp,
                    top = 8.dp, bottom = padding.calculateBottomPadding() + 96.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (tag.isEmpty()) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(vertical = 40.dp), Alignment.Center) {
                            Text(
                                "Nessun tag. Il + qui sotto ne crea uno.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                items(vivi, key = { it.id }) { t ->
                    RigaTag(
                        tag = t,
                        onModifica = { inModifica = TagDraft(t.id, t.name, t.color) },
                        onArchivia = { categorie.setTagArchived(t.id, true); aggiornato() },
                    )
                }

                if (archiviati.isNotEmpty()) {
                    item {
                        Spacer(Modifier.height(14.dp))
                        Text(
                            "ARCHIVIATI",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(4.dp))
                    }
                    items(archiviati, key = { it.id }) { t ->
                        RigaTag(
                            tag = t,
                            onModifica = { inModifica = TagDraft(t.id, t.name, t.color) },
                            onArchivia = { categorie.setTagArchived(t.id, false); aggiornato() },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RigaTag(tag: TagNode, onModifica: () -> Unit, onArchivia: () -> Unit) {
    val tinta = coloreDaHex(tag.color) ?: MaterialTheme.colorScheme.primary
    Card(
        Modifier.fillMaxWidth().clickable(onClick = onModifica),
        colors = CardDefaults.cardColors(
            containerColor = if (tag.archived)
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
            else MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(14.dp).clip(CircleShape).background(tinta))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    tag.name,
                    fontWeight = FontWeight.Medium,
                    color = if (tag.archived) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    movimenti(tag.movements),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = onArchivia) {
                Text(if (tag.archived) "Riattiva" else "Archivia")
            }
        }
    }
}

@Composable
private fun DialogoTag(
    draft: TagDraft,
    onAnnulla: () -> Unit,
    onSalva: (TagDraft) -> List<String>,
) {
    var nome by remember(draft) { mutableStateOf(draft.name) }
    var colore by remember(draft) { mutableStateOf(draft.color) }
    var problemi by remember { mutableStateOf<List<String>>(emptyList()) }
    var confermaUscita by remember { mutableStateOf(false) }

    val modificato = nome != draft.name || colore != draft.color
    fun annullaVerificando() { if (modificato) confermaUscita = true else onAnnulla() }

    if (confermaUscita) {
        DialogoConfermaUscita(onScarta = { confermaUscita = false; onAnnulla() }, onAnnulla = { confermaUscita = false })
        return
    }

    AlertDialog(
        onDismissRequest = { annullaVerificando() },
        title = { Text(if (draft.id == null) "Nuovo tag" else "Modifica tag") },
        text = {
            Column {
                OutlinedTextField(
                    value = nome,
                    onValueChange = { nome = it; problemi = emptyList() },
                    label = { Text("Nome") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                )
                Spacer(Modifier.height(14.dp))
                Etichetta("Colore")
                TavolozzaColori(colore) { colore = it }

                if (problemi.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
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
        },
        confirmButton = {
            TextButton(onClick = {
                problemi = onSalva(draft.copy(name = nome, color = colore))
            }) { Text(if (draft.id == null) "Crea" else "Salva") }
        },
        dismissButton = { TextButton(onClick = { annullaVerificando() }) { Text("Annulla") } },
    )
}
