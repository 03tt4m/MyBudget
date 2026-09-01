package it.mybudget.desktop

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

/**
 * "Uscire senza salvare?" - la stessa domanda ovunque in Windows si stia
 * modificando qualcosa e si prema Annulla o si chiuda la finestra.
 */
@Composable
fun DialogoConfermaUscita(onScarta: () -> Unit, onAnnulla: () -> Unit) {
    AlertDialog(
        onDismissRequest = onAnnulla,
        title = { Text("Uscire senza salvare?") },
        text = { Text("Le modifiche fatte finora andranno perse.") },
        confirmButton = { TextButton(onClick = onScarta) { Text("Esci senza salvare") } },
        dismissButton = { TextButton(onClick = onAnnulla) { Text("Continua a modificare") } },
    )
}

/**
 * Selettore a tendina comune per campi di testo in sola lettura.
 *
 * Su Compose Desktop, OutlinedTextField consuma i puntatori del mouse
 * internamente; l'overlay trasparente assicura che il clic apra
 * affidabilmente il DropdownMenu.
 */
@Composable
fun SelettoreDropdown(
    valore: String,
    etichetta: String,
    aperto: Boolean,
    onApri: () -> Unit,
    onChiudi: () -> Unit,
    modifier: Modifier = Modifier,
    trailingIconText: String = "▾",
    contenutoMenu: @Composable ColumnScope.() -> Unit,
) {
    Box(modifier) {
        OutlinedTextField(
            value = valore,
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text(etichetta) },
            trailingIcon = { Text(trailingIconText, modifier = Modifier.padding(end = 4.dp)) },
            modifier = Modifier.fillMaxWidth(),
        )
        Box(
            Modifier
                .matchParentSize()
                .clip(RoundedCornerShape(4.dp))
                .clickable(onClick = onApri)
        )
        DropdownMenu(
            expanded = aperto,
            onDismissRequest = onChiudi,
            modifier = Modifier.heightIn(max = 300.dp),
            content = contenutoMenu,
        )
    }
}
