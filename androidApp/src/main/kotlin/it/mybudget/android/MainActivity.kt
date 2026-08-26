package it.mybudget.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.isSystemInDarkTheme
import android.os.Build
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.model.CategoryKind

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val db = (application as MyBudgetApp).db
        setContent {
            MyBudgetTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { padding ->
                    StatoRegistro(db, padding)
                }
            }
        }
    }
}

/**
 * Tema chiaro/scuro automatico. Su Android 12 e successivi prende il colore
 * dal sistema; l'impostazione manuale del colore principale arriva col
 * modulo dedicato alle preferenze.
 */
@Composable
private fun MyBudgetTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val colors = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = colors, content = content)
}

/**
 * Schermata di servizio del modulo 00: mostra che il database esiste, e' stato
 * popolato e si legge. Verra' sostituita dalla home vera con il riepilogo per
 * periodo e il pulsante di inserimento rapido.
 */
@Composable
private fun StatoRegistro(db: MyBudgetDb, padding: PaddingValues) {
    val ledgerId = MyBudgetApp.LOCAL_LEDGER_ID
    val famiglie = remember {
        db.categoryQueries.selectRootCategories(ledgerId, CategoryKind.EXPENSE.code).executeAsList()
    }
    val tipiConto = remember { db.accountQueries.selectAllAccountTypes(ledgerId).executeAsList() }
    val tag = remember { db.categoryQueries.selectAllTags(ledgerId).executeAsList() }
    val conti = remember { db.accountQueries.selectAllAccounts(ledgerId).executeAsList() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 20.dp, end = 20.dp,
            top = padding.calculateTopPadding() + 20.dp,
            bottom = padding.calculateBottomPadding() + 20.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text("MyBudget", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            Text(
                "Modulo 00 — fondamenta",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
        }
        item {
            Riga("Tipi di conto", tipiConto.size.toString())
            Riga("Categorie di spesa", famiglie.size.toString())
            Riga("Tag", tag.size.toString())
            Riga("Conti", conti.size.toString())
            Spacer(Modifier.height(16.dp))
            Text(
                "Categorie di spesa",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(8.dp))
        }
        items(famiglie) { categoria ->
            val figli = remember(categoria.id) {
                db.categoryQueries.selectChildCategories(ledgerId, categoria.id).executeAsList()
            }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Text(categoria.name, fontWeight = FontWeight.SemiBold)
                    if (figli.isNotEmpty()) {
                        Text(
                            figli.joinToString(" · ") { it.name },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Riga(etichetta: String, valore: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(etichetta, style = MaterialTheme.typography.bodyMedium)
        Text(valore, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium)
    }
}
