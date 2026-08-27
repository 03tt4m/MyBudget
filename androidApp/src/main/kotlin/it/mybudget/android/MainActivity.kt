package it.mybudget.android

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import it.mybudget.core.auth.AuthResult
import it.mybudget.core.auth.AuthState
import it.mybudget.core.auth.GoogleTokenResult
import it.mybudget.core.home.oggi
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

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
    val drawer = rememberDrawerState(DrawerValue.Closed)

    var accessoInCorso by remember { mutableStateOf(false) }
    var destinazione by remember { mutableStateOf(Destinazione.HOME) }
    var editor by remember { mutableStateOf<Editor?>(null) }
    // Cambiando questo numero le schermate rileggono i dati dopo un
    // salvataggio: senza, resterebbero ferme sui totali di prima.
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

    // L'editor e' un compito a se': si apre sopra tutto, senza il menu, e si
    // chiude tornando da dove si era arrivati.
    val apertura = editor
    if (apertura != null) {
        // `key` sull'id: passando da un movimento a un altro senza chiudere -
        // dall'entrata di un rimborso alla spesa che rimborsa - il punto di
        // chiamata resta lo stesso, e senza questo la schermata si
        // ricomporrebbe tenendosi tipo, conto, categoria e nota del movimento
        // di prima. Un modulo mezzo di uno e mezzo dell'altro.
        key(apertura.txnId) {
            val daModificare = apertura.txnId
            if (daModificare == null || apertura.inModifica) {
                EditorTransazione(
                    container = container,
                    transazioneDaModificare = daModificare,
                    dataProposta = apertura.data,
                    // Chiudendo l'editor si torna da dove si era arrivati: sul
                    // dettaglio se si stava guardando quel movimento, fuori se
                    // lo si stava creando adesso.
                    onChiudi = {
                        revisione++
                        editor =
                            if (daModificare == null) null
                            else apertura.copy(inModifica = false)
                    },
                    onApriAltro = { editor = Editor(it, apertura.data) },
                )
            } else {
                DettaglioTransazione(
                    container = container,
                    txnId = daModificare,
                    onIndietro = { editor = null; revisione++ },
                    onModifica = { editor = apertura.copy(inModifica = true) },
                    onApriAltro = { editor = Editor(it, apertura.data) },
                )
            }
        }
        return
    }

    if (stato is AuthState.Loading) return

    ModalNavigationDrawer(
        drawerState = drawer,
        drawerContent = {
            MenuLaterale(
                corrente = destinazione,
                onScegli = {
                    destinazione = it
                    scope.launch { drawer.close() }
                },
            )
        },
    ) {
        val apriMenu: () -> Unit = { scope.launch { drawer.open() } }

        when (destinazione) {
            Destinazione.HOME -> HomeScreen(
                home = container.home,
                conti = container.accounts,
                categorie = container.categories,
                revisione = revisione,
                onApriMenu = apriMenu,
                onNuovaTransazione = { data -> editor = Editor(null, data) },
                onApriTransazione = { editor = Editor(it, oggi()) },
                onRicategorizzate = { revisione++ },
            )

            Destinazione.CONTI -> SchermataConti(
                conti = container.accounts,
                onApriMenu = apriMenu,
                onModificato = { revisione++ },
            )

            Destinazione.CATEGORIE -> SchermataCategorie(
                categorie = container.categories,
                onApriMenu = apriMenu,
                onModificato = { revisione++ },
            )

            Destinazione.TAG -> SchermataTag(
                categorie = container.categories,
                onApriMenu = apriMenu,
                onModificato = { revisione++ },
            )

            Destinazione.CREDITI -> SchermataCrediti(
                crediti = container.claims,
                conti = container.accounts,
                onApriMenu = apriMenu,
                onApriTransazione = { editor = Editor(it, oggi()) },
                onModificato = { revisione++ },
            )

            Destinazione.IMPOSTAZIONI -> SchermataImpostazioni(
                conti = container.accounts,
                emailAccount = (stato as? AuthState.SignedIn)?.session?.email,
                accessoInCorso = accessoInCorso,
                erroreAccesso = (stato as? AuthState.Error)?.message,
                onAccedi = { accedi() },
                onEsci = { container.auth.signOut() },
                onApriMenu = apriMenu,
                onApriConti = { destinazione = Destinazione.CONTI },
            )

            else -> SchermataInCostruzione(destinazione, apriMenu)
        }
    }
}

/**
 * Cosa si sta aprendo, e se lo si sta guardando o cambiando.
 *
 * [data] e' quella proposta per un movimento nuovo: guardando agosto a
 * settembre, un movimento che si aggiunge appartiene quasi certamente ad
 * agosto. Su un movimento esistente non serve, perche' la sua data ce l'ha gia'.
 *
 * [inModifica] parte falso su un movimento che esiste gia': aprendolo lo si
 * vuole rileggere, e trovarsi dentro il modulo con i campi pronti a essere
 * toccati e' il modo in cui una spesa di due anni fa cambia per sbaglio. Un
 * movimento nuovo invece nasce direttamente in modifica: non c'e' niente da
 * guardare.
 */
private data class Editor(
    val txnId: String?,
    val data: LocalDate,
    val inModifica: Boolean = txnId == null,
)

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
