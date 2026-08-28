package it.mybudget.desktop

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable

/**
 * "Uscire senza salvare?" - la stessa domanda ovunque in Windows si stia
 * modificando qualcosa e si prema Annulla o si chiuda la finestra.
 *
 * Una sola volta invece che scritta a mano in ogni schermata, come su
 * Android: la frase deve restare la stessa dappertutto.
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
