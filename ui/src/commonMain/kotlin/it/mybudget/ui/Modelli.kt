package it.mybudget.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import it.mybudget.core.txn.Modello

/**
 * I modelli di movimento sopra il modulo: un tocco lo riempie, la × chiede di
 * eliminarlo. Uguale su telefono e computer.
 */
@Composable
fun FilaModelli(
    modelli: List<Modello>,
    onApplica: (Modello) -> Unit,
    onElimina: (Modello) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (modelli.isEmpty()) return
    FlowRow(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        modelli.forEach { m ->
            InputChip(
                selected = false,
                onClick = { onApplica(m) },
                label = { Text(m.name, maxLines = 1) },
                trailingIcon = {
                    Text(
                        "×",
                        Modifier.clickable { onElimina(m) }.padding(horizontal = 2.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
            )
        }
    }
}

@Composable
fun DialogoEliminaModello(modello: Modello, onConferma: () -> Unit, onAnnulla: () -> Unit) {
    AlertDialog(
        onDismissRequest = onAnnulla,
        title = { Text("Eliminare il modello \"${modello.name}\"?") },
        text = { Text("I movimenti già fatti con questo modello restano.") },
        confirmButton = { Button(onClick = onConferma) { Text("Elimina") } },
        dismissButton = { TextButton(onClick = onAnnulla) { Text("Annulla") } },
    )
}
