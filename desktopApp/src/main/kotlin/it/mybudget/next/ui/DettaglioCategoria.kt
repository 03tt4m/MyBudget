package it.mybudget.next.ui

import it.mybudget.ui.*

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.mybudget.core.category.CategoryNode
import it.mybudget.core.home.CategorySlice
import it.mybudget.core.home.TxnRow
import it.mybudget.core.home.oggi

/**
 * I movimenti di una categoria, dal più recente al più vecchio, con la
 * selezione multipla per spostarli o eliminarli. Le sottocategorie sono
 * comprese.
 *
 * Non sa niente del database: le righe arrivano già pronte, e spostare o
 * eliminare sono due eventi che chi la compone esegue fuori dal thread
 * dell'interfaccia.
 */
@Composable
fun DettaglioCategoria(
    categoria: CategorySlice,
    righe: List<TxnRow>,
    entrate: Boolean,
    periodoTesto: String,
    esito: String?,
    alberoCategorie: () -> List<CategoryNode>,
    onChiudi: () -> Unit,
    onRicategorizza: (lineIds: Set<String>, nuova: CategoryNode) -> Unit,
    onElimina: (txnIds: Set<String>) -> Unit,
    onApri: (String) -> Unit,
) {
    // La selezione si azzera quando le righe cambiano (dopo uno spostamento
    // o un'eliminazione): conservarla indicherebbe movimenti che non ci sono.
    var selezione by remember(righe) { mutableStateOf(emptySet<String>()) }
    var scegliCategoria by remember(categoria) { mutableStateOf(false) }
    var daEliminare by remember(categoria) { mutableStateOf<Set<String>?>(null) }
    val inSelezione = selezione.isNotEmpty()

    if (scegliCategoria) {
        // L'albero si legge solo quando il dialogo si apre, non a ogni
        // ricomposizione della schermata.
        val albero = remember { alberoCategorie() }
        SelettoreCategoria(
            albero = albero,
            quanti = selezione.size,
            onChiudi = { scegliCategoria = false },
            onScegli = { nuova ->
                val lineIds = righe.filter { it.txnId in selezione }.flatMap { it.lineIds }.toSet()
                scegliCategoria = false
                onRicategorizza(lineIds, nuova)
            },
        )
    }

    daEliminare?.let { ids ->
        AlertDialog(
            onDismissRequest = { daEliminare = null },
            title = { Text(if (ids.size == 1) "Eliminare il movimento?" else "Eliminare i movimenti selezionati?") },
            text = {
                Text(
                    if (ids.size == 1) "Il movimento verrà eliminato definitivamente."
                    else "Verranno eliminati ${ids.size} movimenti. L'operazione non si annulla."
                )
            },
            confirmButton = {
                TextButton(onClick = { daEliminare = null; onElimina(ids) }) {
                    Text("Elimina", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { daEliminare = null }) { Text("Annulla") } },
        )
    }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text(categoria.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        "$periodoTesto · ${movimenti(righe.size)} · ${importo(categoria.amount)}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = onChiudi) { Text("Chiudi") }
            }
            esito?.let {
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer).padding(12.dp)
                ) {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                if (inSelezione) {
                    Text("${selezione.size} selezionati", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { selezione = emptySet() }) { Text("Deseleziona") }
                        Button(onClick = { scegliCategoria = true }) { Text("Sposta in…") }
                        Button(
                            onClick = { daEliminare = selezione },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        ) { Text("Elimina (${selezione.size})") }
                    }
                } else if (righe.isNotEmpty()) {
                    Text(
                        "Spunta i movimenti per spostarli o eliminarli.",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = { selezione = righe.map { it.txnId }.toSet() }) { Text("Seleziona tutti") }
                }
            }
        }

        val dataOggi = remember { oggi() }
        val perGiorno = remember(righe) { righe.groupBy { it.date }.toList().sortedByDescending { it.first } }

        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (righe.isEmpty()) {
                item { NienteQui("Nessun movimento") }
            } else {
                perGiorno.forEach { (giorno, righeGiorno) ->
                    val subtotale = righeGiorno.sumOf { it.amountBase }
                    item(key = "hdr_$giorno") {
                        Row(
                            Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                etichettaGiornoIntelligente(giorno, dataOggi),
                                style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            if (subtotale != 0L) {
                                Text(
                                    importoConSegno(subtotale),
                                    style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (subtotale > 0) MaterialTheme.soldi.entrata else MaterialTheme.soldi.uscita,
                                )
                            }
                        }
                    }
                    items(righeGiorno, key = { it.txnId }) { riga ->
                        RigaMovimento(
                            riga = riga,
                            scelta = riga.txnId in selezione,
                            inSelezione = true,
                            onToggleScelta = {
                                selezione = if (riga.txnId in selezione) selezione - riga.txnId else selezione + riga.txnId
                            },
                            onApri = { onApri(riga.txnId) },
                            onElimina = { daEliminare = setOf(riga.txnId) },
                        )
                    }
                }
            }
        }
    }
}
