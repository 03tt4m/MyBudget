package it.mybudget.desktop

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import it.mybudget.core.db.DriverFactory
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.db.openDatabase
import it.mybudget.core.model.CategoryKind
import it.mybudget.core.setup.Bootstrap
import java.io.File

private const val LOCAL_LEDGER_ID = "local"

/**
 * Il database sta nella cartella dati dell'utente, non accanto all'eseguibile:
 * un aggiornamento dell'applicazione non deve poter toccare i dati.
 */
private fun databasePath(): String {
    val base = System.getenv("LOCALAPPDATA")
        ?: System.getProperty("user.home")
    val dir = File(base, "MyBudget")
    dir.mkdirs()
    return File(dir, "mybudget.db").absolutePath
}

fun main() = application {
    val db = remember { avviaDatabase() }
    val state = rememberWindowState(width = 1100.dp, height = 760.dp)

    Window(
        onCloseRequest = ::exitApplication,
        state = state,
        title = "MyBudget",
    ) {
        val colors = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()
        MaterialTheme(colorScheme = colors) {
            Surface(Modifier.fillMaxSize()) {
                StatoRegistro(db)
            }
        }
    }
}

private fun avviaDatabase(): MyBudgetDb {
    val db = openDatabase(DriverFactory(), databasePath())
    Bootstrap(db).createLedgerIfMissing(
        ledgerId = LOCAL_LEDGER_ID,
        name = "Personale",
        ownerUid = "local",
        now = System.currentTimeMillis(),
    )
    return db
}

/**
 * Schermata di servizio del modulo 00: prova che il database e' stato creato,
 * popolato e riletto. Lascera' il posto alle due modalita' vere, normale e
 * griglia.
 */
@Composable
private fun StatoRegistro(db: MyBudgetDb) {
    val famiglie = remember {
        db.categoryQueries.selectRootCategories(LOCAL_LEDGER_ID, CategoryKind.EXPENSE.code).executeAsList()
    }
    val entrate = remember {
        db.categoryQueries.selectRootCategories(LOCAL_LEDGER_ID, CategoryKind.INCOME.code).executeAsList()
    }
    val tipiConto = remember { db.accountQueries.selectAllAccountTypes(LOCAL_LEDGER_ID).executeAsList() }
    val tag = remember { db.categoryQueries.selectAllTags(LOCAL_LEDGER_ID).executeAsList() }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(28.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Text("MyBudget", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            Text(
                "Modulo 00 — fondamenta · database in ${databasePath()}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Riquadro("Tipi di conto", tipiConto.size)
                Riquadro("Categorie di spesa", famiglie.size)
                Riquadro("Categorie di entrata", entrate.size)
                Riquadro("Tag", tag.size)
            }
            Spacer(Modifier.height(24.dp))
            Text("Categorie di spesa", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
        }
        items(famiglie) { categoria ->
            val figli = remember(categoria.id) {
                db.categoryQueries.selectChildCategories(LOCAL_LEDGER_ID, categoria.id).executeAsList()
            }
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
                    Text(categoria.name, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(240.dp))
                    Text(
                        if (figli.isEmpty()) "—" else figli.joinToString(" · ") { it.name },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun Riquadro(etichetta: String, valore: Int) {
    Card {
        Column(Modifier.padding(16.dp)) {
            Text(
                etichetta.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                valore.toString(),
                style = MaterialTheme.typography.headlineSmall,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}
