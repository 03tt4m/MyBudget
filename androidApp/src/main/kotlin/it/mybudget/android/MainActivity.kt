package it.mybudget.android

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.mybudget.core.auth.AuthState
import it.mybudget.core.auth.GoogleTokenResult
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.model.CategoryKind
import it.mybudget.core.setup.LedgerService
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as MyBudgetApp
        app.container.auth.restore()

        setContent {
            MyBudgetTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { padding ->
                    Root(app.container, padding)
                }
            }
        }
    }
}

@Composable
private fun Root(container: AppContainer, padding: PaddingValues) {
    val stato by container.auth.state.collectAsState()
    val scope = rememberCoroutineScope()
    var accessoInCorso by remember { mutableStateOf(false) }
    var saltato by remember { mutableStateOf(false) }

    fun accedi() {
        accessoInCorso = true
        scope.launch {
            when (val token = container.googleSignIn.requestIdToken(filtraAccountGiaUsati = true)) {
                is GoogleTokenResult.Success -> {
                    val esito = container.auth.completeSignIn(token.idToken)
                    if (esito is it.mybudget.core.auth.AuthResult.Success) {
                        container.ledgers.claim(esito.session, System.currentTimeMillis())
                    }
                }
                GoogleTokenResult.Cancelled -> container.auth.cancelled()
                is GoogleTokenResult.Failure -> container.auth.failed(token.message)
            }
            accessoInCorso = false
        }
    }

    when {
        stato is AuthState.Loading -> Unit

        stato is AuthState.SignedIn || saltato ->
            Home(
                container = container,
                padding = padding,
                emailAccount = (stato as? AuthState.SignedIn)?.session?.email,
                onEsci = {
                    container.auth.signOut()
                    saltato = false
                },
                onAccedi = { accedi() },
            )

        else -> SignInScreen(
            inCorso = accessoInCorso,
            errore = (stato as? AuthState.Error)?.message,
            onAccedi = { accedi() },
            onContinuaSenzaAccount = { saltato = true },
        )
    }
}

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
 * Schermata di servizio: mostra chi e' collegato e cosa c'e' nel registro.
 * Prendera' il posto della home vera con il riepilogo per periodo.
 */
@Composable
private fun Home(
    container: AppContainer,
    padding: PaddingValues,
    emailAccount: String?,
    onEsci: () -> Unit,
    onAccedi: () -> Unit,
) {
    val db: MyBudgetDb = container.db
    val ledgerId = remember { container.ledgerId }
    val famiglie = remember(ledgerId) {
        db.categoryQueries.selectRootCategories(ledgerId, CategoryKind.EXPENSE.code).executeAsList()
    }
    val tipiConto = remember(ledgerId) { db.accountQueries.selectAllAccountTypes(ledgerId).executeAsList() }
    val tag = remember(ledgerId) { db.categoryQueries.selectAllTags(ledgerId).executeAsList() }
    val conti = remember(ledgerId) { db.accountQueries.selectAllAccounts(ledgerId).executeAsList() }
    val registro = remember(ledgerId) { db.ledgerQueries.selectLedgers().executeAsList().first() }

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
            Spacer(Modifier.height(10.dp))

            Card(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.padding(14.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            emailAccount ?: "Nessun account collegato",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            if (emailAccount != null) "Registro intestato a questo account"
                            else "I dati restano solo su questo dispositivo",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (emailAccount != null) {
                        TextButton(onClick = onEsci) { Text("Esci") }
                    } else {
                        TextButton(onClick = onAccedi) { Text("Accedi") }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            Riga("Tipi di conto", tipiConto.size.toString())
            Riga("Categorie di spesa", famiglie.size.toString())
            Riga("Tag", tag.size.toString())
            Riga("Conti", conti.size.toString())
            Riga(
                "Proprietario registro",
                if (registro.owner_uid == LedgerService.UNCLAIMED) "nessuno" else "collegato",
            )
            Spacer(Modifier.height(16.dp))
            Text("Categorie di spesa", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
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
