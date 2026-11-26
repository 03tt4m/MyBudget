package it.mybudget.android

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import it.mybudget.core.importer.ImportCsvService
import it.mybudget.core.importer.leggiCsv
import it.mybudget.core.model.CategoryKind
import it.mybudget.ui.ContoImport
import it.mybudget.ui.ImportaCsv
import it.mybudget.ui.SezioneMenu
import it.mybudget.ui.categorieImport

/**
 * Import di un CSV della banca: si sceglie il file con il selettore di sistema,
 * poi colonne, anteprima e conferma sono le stesse di Windows ([ImportaCsv]).
 */
@Composable
fun SchermataImporta(container: AppContainer, onIndietro: () -> Unit) {
    val contesto = LocalContext.current
    var csv by remember { mutableStateOf<Pair<String, List<List<String>>>?>(null) }
    var messaggio by remember { mutableStateOf<String?>(null) }

    val selettore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val byte = contesto.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0)
            val nome = uri.lastPathSegment?.substringAfterLast('/') ?: "CSV"
            nome to leggiCsv(testoCsv(byte))
        }.onSuccess { (nome, celle) ->
            if (celle.isEmpty()) messaggio = "Il file e' vuoto." else { messaggio = null; csv = nome to celle }
        }.onFailure { messaggio = "Non e' stato possibile leggere il file: ${it.message}" }
    }

    Column(Modifier.fillMaxSize()) {
        BarraSuperiore(titolo = SezioneMenu.IMPORTA.titolo, onIndietro = { if (csv != null) csv = null else onIndietro() })
        val scelto = csv
        if (scelto == null) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Scegli il file CSV scaricato dalla banca. Prima di importare vedi le colonne, " +
                        "i movimenti uno per uno e quelli che sembrano gia' registrati.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(onClick = { selettore.launch(arrayOf("text/*", "application/csv", "application/vnd.ms-excel", "application/octet-stream")) }) {
                    Text("Scegli il CSV")
                }
                messaggio?.let { Text(it) }
            }
        } else {
            val conti = remember { container.accounts.overview().all.filterNot { it.closed }.map { ContoImport(it.id, it.name, it.currency) } }
            val uscite = remember { categorieImport(container.categories.tree(CategoryKind.EXPENSE, includeArchived = false)) }
            val entrate = remember { categorieImport(container.categories.tree(CategoryKind.INCOME, includeArchived = false)) }
            val servizio = remember { ImportCsvService(container.db, container.ledgerId, container.transactions, container.suggestions) }
            ImportaCsv(
                nomeFile = scelto.first, celle = scelto.second, conti = conti,
                categorieUscite = uscite, categorieEntrate = entrate, servizio = servizio,
                onImportato = { e ->
                    container.dopoScrittura()
                    messaggio = "Importati ${e.importati} movimenti." +
                        if (e.problemi.isEmpty()) "" else " Non importati: " + e.problemi.take(5).joinToString("; ")
                    csv = null
                },
                onAnnulla = { csv = null },
            )
        }
    }
}

/** UTF-8 se il file lo e', altrimenti Windows-1252: molte banche esportano cosi'. */
private fun testoCsv(byte: ByteArray): String = try {
    Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(byte)).toString()
} catch (_: java.nio.charset.CharacterCodingException) {
    String(byte, charset("windows-1252"))
}
