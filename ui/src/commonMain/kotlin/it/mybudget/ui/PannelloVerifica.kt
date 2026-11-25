package it.mybudget.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * "Ho perso qualcosa?": confronta documento per documento la copia del telefono
 * con quella su Firestore e dice quanti mancano o sono diversi. Non scrive
 * niente, ne' qui ne' sul server.
 */
@Composable
fun PannelloVerifica(
    onVerifica: suspend () -> it.mybudget.core.sync.SyncCall<it.mybudget.core.sync.RapportoVerifica>,
) {
    val scope = rememberCoroutineScope()
    var inCorso by remember { mutableStateOf(false) }
    var esito by remember { mutableStateOf<it.mybudget.core.sync.SyncCall<it.mybudget.core.sync.RapportoVerifica>?>(null) }

    Text("Verifica con il cloud", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
    Spacer(Modifier.height(2.dp))
    Text(
        "Confronta ogni documento del telefono con quello su Firestore. Solo lettura: " +
            "non cambia niente, costa una lettura per documento.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(8.dp))
    if (inCorso) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(10.dp))
            Text("Confronto in corso…", style = MaterialTheme.typography.bodySmall)
        }
    } else {
        OutlinedButton(onClick = {
            inCorso = true
            scope.launch {
                esito = withContext(kotlinx.coroutines.Dispatchers.IO) { onVerifica() }
                inCorso = false
            }
        }) { Text("Verifica allineamento") }
    }
    when (val e = esito) {
        null -> Unit
        is it.mybudget.core.sync.SyncCall.Errore -> Text(
            "Errore: ${e.messaggio}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
        )
        is it.mybudget.core.sync.SyncCall.Ok -> {
            val r = e.value
            Spacer(Modifier.height(6.dp))
            if (r.allineato) {
                Text(
                    "Tutto allineato: ${r.documentiSulServer} documenti identici.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.soldi.entrata,
                )
            } else {
                r.collezioni.filterNot { it.allineata }.forEach { c ->
                    Text(
                        "${c.collezione}: " + listOfNotNull(
                            c.mancantiInLocale.size.takeIf { it > 0 }?.let { "$it solo sul cloud" },
                            c.mancantiSulServer.size.takeIf { it > 0 }?.let { "$it solo qui" },
                            c.diversi.size.takeIf { it > 0 }?.let { "$it diversi" },
                        ).joinToString(", "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.soldi.avviso,
                    )
                }
                Text(
                    "Una sincronizzazione di solito sistema quelli \"solo sul cloud\" e \"solo qui\".",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
