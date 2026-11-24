package it.mybudget.next.ui

import it.mybudget.ui.*

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import it.mybudget.core.category.CategoryNode
import java.text.Normalizer

/** Una categoria trovata cercando, con la famiglia a cui appartiene. */
private class Trovata(val categoria: CategoryNode, val famiglia: CategoryNode?)

private fun normalizza(testo: String): String =
    Normalizer.normalize(testo, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase()

/**
 * Sceglie dove spostare dei movimenti: l'albero delle categorie, con una
 * casella per cercare. La ricerca non guarda accenti né maiuscole, e mette
 * prima i nomi che cominciano così.
 */
@Composable
fun SelettoreCategoria(
    albero: List<CategoryNode>,
    quanti: Int,
    onChiudi: () -> Unit,
    onScegli: (CategoryNode) -> Unit,
    /** Se presente, si può creare una categoria nuova senza uscire: restituisce quella creata e gli eventuali problemi. */
    onCrea: ((nome: String, parentId: String?) -> Pair<CategoryNode?, List<String>>)? = null,
) {
    var cerca by remember { mutableStateOf("") }
    var creando by remember { mutableStateOf(false) }

    if (creando && onCrea != null) {
        DialogoNuovaCategoria(
            nomeIniziale = cerca.trim(),
            famiglie = albero,
            onAnnulla = { creando = false },
            onCrea = { nome, parentId ->
                val (nodo, problemi) = onCrea(nome, parentId)
                if (nodo != null) { creando = false; onScegli(nodo) }
                problemi
            },
        )
    }
    val trovate = remember(albero, cerca) {
        val chiave = normalizza(cerca.trim())
        if (chiave.isEmpty()) emptyList()
        else albero.flatMap { f -> listOf(Trovata(f, null)) + f.children.map { Trovata(it, f) } }
            .filter { normalizza(it.categoria.name).contains(chiave) }
            .sortedBy { if (normalizza(it.categoria.name).startsWith(chiave)) 0 else 1 }
    }

    AlertDialog(
        onDismissRequest = onChiudi,
        title = { Text(if (quanti > 0) "Sposta $quanti ${if (quanti == 1) "movimento" else "movimenti"} in" else "Scegli categoria") },
        text = {
            Column(Modifier.heightIn(max = 460.dp)) {
                OutlinedTextField(
                    value = cerca,
                    onValueChange = { cerca = it },
                    label = { Text("Cerca una categoria") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (onCrea != null) {
                    TextButton(onClick = { creando = true }) {
                        Text(if (cerca.isBlank()) "+ Nuova categoria…" else "+ Crea «${cerca.trim()}»…")
                    }
                } else Spacer(Modifier.padding(top = 8.dp))
                LazyColumn(Modifier.fillMaxWidth()) {
                    if (cerca.isNotBlank()) {
                        if (trovate.isEmpty()) {
                            item {
                                Text(
                                    "Nessuna categoria si chiama così.",
                                    Modifier.padding(16.dp),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        items(trovate, key = { it.categoria.id }) { t ->
                            Riga(t.categoria, famiglia = t.famiglia, rientro = 0, onClick = { onScegli(t.categoria) })
                        }
                    } else {
                        items(albero, key = { it.id }) { famiglia ->
                            Column {
                                Riga(famiglia, famiglia = null, rientro = 0, onClick = { onScegli(famiglia) })
                                famiglia.children.forEach { figlia ->
                                    Riga(figlia, famiglia = famiglia, rientro = 30, onClick = { onScegli(figlia) })
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onChiudi) { Text("Annulla") } },
    )
}

@Composable
private fun Riga(categoria: CategoryNode, famiglia: CategoryNode?, rientro: Int, onClick: () -> Unit) {
    val tinta = coloreDaHex((famiglia ?: categoria).color) ?: MaterialTheme.colorScheme.primary
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick)
            .padding(start = rientro.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconaTonda(categoria.icon ?: famiglia?.icon, tinta, dimensione = if (rientro > 0) 24 else 30)
        Spacer(Modifier.width(10.dp))
        Column {
            Text(
                categoria.name,
                fontWeight = if (rientro == 0) FontWeight.Medium else FontWeight.Normal,
                style = if (rientro == 0) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium,
            )
            if (famiglia != null && rientro == 0) {
                Text("in ${famiglia.name}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
