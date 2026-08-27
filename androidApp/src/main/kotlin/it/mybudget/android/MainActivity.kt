package it.mybudget.android

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.mybudget.core.auth.AuthResult
import it.mybudget.core.auth.AuthState
import it.mybudget.core.auth.GoogleTokenResult
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as MyBudgetApp
        app.container.auth.restore()

        setContent {
            MyBudgetTheme {
                Surface(Modifier.fillMaxSize()) {
                    Root(app.container)
                }
            }
        }
    }
}

@Composable
private fun Root(container: AppContainer) {
    val stato by container.auth.state.collectAsState()
    val scope = rememberCoroutineScope()
    var accessoInCorso by remember { mutableStateOf(false) }
    var saltato by remember { mutableStateOf(false) }
    var editor by remember { mutableStateOf<Editor?>(null) }
    var conti by remember { mutableStateOf(false) }
    // Cambiando questo numero si forza la home a rileggere i dati dopo un
    // salvataggio: senza, resterebbe ferma sui totali di prima.
    var revisione by remember { mutableIntStateOf(0) }

    fun accedi() {
        accessoInCorso = true
        scope.launch {
            when (val token = container.googleSignIn.requestIdToken(filtraAccountGiaUsati = true)) {
                is GoogleTokenResult.Success -> {
                    val esito = container.auth.completeSignIn(token.idToken)
                    if (esito is AuthResult.Success) {
                        container.ledgers.claim(esito.session, System.currentTimeMillis())
                    }
                }
                GoogleTokenResult.Cancelled -> container.auth.cancelled()
                is GoogleTokenResult.Failure -> container.auth.failed(token.message)
            }
            accessoInCorso = false
        }
    }

    val apertura = editor
    if (apertura != null) {
        EditorTransazione(
            container = container,
            transazioneDaModificare = apertura.txnId,
            onChiudi = { editor = null; revisione++ },
        )
        return
    }

    if (conti) {
        SchermataConti(
            conti = container.accounts,
            onChiudi = { conti = false },
            // Cambiando un saldo iniziale cambiano i totali della home: senza
            // questo resterebbe ferma sui numeri di prima.
            onModificato = { revisione++ },
        )
        return
    }

    when {
        stato is AuthState.Loading -> Unit

        stato is AuthState.SignedIn || saltato -> HomeScreen(
            home = container.home,
            intestazione = {
                Intestazione(
                    emailAccount = (stato as? AuthState.SignedIn)?.session?.email,
                    onEsci = { container.auth.signOut(); saltato = false },
                    onAccedi = { accedi() },
                    onConti = { conti = true },
                )
            },
            revisione = revisione,
            onNuovaTransazione = { editor = Editor(null) },
            onApriTransazione = { editor = Editor(it) },
        )

        else -> SignInScreen(
            inCorso = accessoInCorso,
            errore = (stato as? AuthState.Error)?.message,
            onAccedi = { accedi() },
            onContinuaSenzaAccount = { saltato = true },
        )
    }
}

/** Quale movimento si sta aprendo nell'editor: nullo significa nuovo. */
private data class Editor(val txnId: String?)

/** Titolo e stato dell'account, in cima alla schermata principale. */
@Composable
private fun Intestazione(
    emailAccount: String?,
    onEsci: () -> Unit,
    onAccedi: () -> Unit,
    onConti: () -> Unit,
) {
    Column {
        Spacer(Modifier.height(28.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.padding(end = 8.dp)) {
                Text(
                    "MyBudget",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    emailAccount ?: "I dati restano su questo dispositivo",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onConti) { Text("Conti") }
                if (emailAccount != null) {
                    TextButton(onClick = onEsci) { Text("Esci") }
                } else {
                    TextButton(onClick = onAccedi) { Text("Accedi") }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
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
