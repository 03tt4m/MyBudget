package it.mybudget.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import it.mybudget.core.auth.AuthResult
import it.mybudget.core.auth.AuthState
import it.mybudget.core.auth.GoogleTokenResult
import it.mybudget.core.home.oggi
import it.mybudget.core.model.TxnKind
import it.mybudget.core.sync.SyncReport
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

/** Cosa aprire nell'editor: un movimento esistente, o uno nuovo di questo tipo e questa data. */
private data class RichiestaEditor(val id: String?, val data: LocalDate, val tipo: TxnKind)

fun main() = application {
    val container = remember { AppContainer().also { it.auth.restore(); it.ledgers.currentLedger(System.currentTimeMillis()) } }
    val state = rememberWindowState(width = 1360.dp, height = 860.dp)
    // Vero quando l'editor o la griglia hanno qualcosa non ancora salvato:
    // la X della finestra deve chiederlo, non chiudere e basta.
    var contenutoNonSalvato by remember { mutableStateOf(false) }
    var confermaChiusura by remember { mutableStateOf(false) }
    // Vero mentre si sincronizza prima di uscire davvero: il computer resta
    // acceso finche' non si chiude la finestra, al contrario del telefono, ed
    // e' il momento buono per non lasciare niente indietro in coda.
    var chiudendo by remember { mutableStateOf(false) }
    val scopeChiusura = rememberCoroutineScope()

    fun chiudiDavvero() {
        if (chiudendo) return
        chiudendo = true
        scopeChiusura.launch {
            if (container.sync.configurata) {
                container.sync.sincronizza(
                    deviceId = container.idDispositivo,
                    etichetta = System.getenv("COMPUTERNAME") ?: "Windows",
                )
            }
            exitApplication()
        }
    }

    Window(
        onCloseRequest = { if (contenutoNonSalvato) confermaChiusura = true else chiudiDavvero() },
        state = state, title = "MyBudget",
    ) {
        val colors = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()
        MaterialTheme(colorScheme = colors) {
            Surface(Modifier.fillMaxSize()) {
                when {
                    chiudendo -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator()
                            Spacer(Modifier.height(12.dp))
                            Text("Sincronizzazione prima di uscire...")
                        }
                    }
                    confermaChiusura -> {
                        DialogoConfermaUscita(onScarta = ::chiudiDavvero, onAnnulla = { confermaChiusura = false })
                        Root(container, onModificatoCambia = { contenutoNonSalvato = it })
                    }
                    else -> Root(container, onModificatoCambia = { contenutoNonSalvato = it })
                }
            }
        }
    }
}

@Composable
private fun Root(container: AppContainer, onModificatoCambia: (Boolean) -> Unit) {
    val stato by container.auth.state.collectAsState()
    val scope = rememberCoroutineScope()
    var accessoInCorso by remember { mutableStateOf(false) }
    var saltato by remember { mutableStateOf(false) }
    var schermataImport by remember { mutableStateOf(false) }
    var schermataRimborsi by remember { mutableStateOf(false) }
    // Un ramo a parte di `when`, come import e rimborsi: chiudendosi la home
    // si ricompone da zero e rilegge da sola saldi e riepiloghi, senza
    // bisogno di un contatore di revisione passato da qui.
    var editor by remember { mutableStateOf<RichiestaEditor?>(null) }
    var griglia by remember { mutableStateOf(false) }
    var gestione by remember { mutableStateOf(false) }
    var esportando by remember { mutableStateOf(false) }
    var budgetSchermata by remember { mutableStateOf(false) }

    fun accedi() {
        accessoInCorso = true
        scope.launch {
            when (val token = container.googleSignIn.requestIdToken()) {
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

    // La sincronizzazione: da qui parte lo storico verso il telefono, ed e' il
    // verso che conta - l'import si fa su questo computer, e il telefono non
    // deve fare altro che ricevere.
    var syncInCorso by remember { mutableStateOf(false) }
    var esitoSync by remember { mutableStateOf<SyncReport?>(null) }

    fun sincronizza() {
        if (syncInCorso) return
        syncInCorso = true
        scope.launch {
            esitoSync = container.sync.sincronizza(
                deviceId = container.idDispositivo,
                etichetta = System.getenv("COMPUTERNAME") ?: "Windows",
            )
            syncInCorso = false
        }
    }

    when {
        stato is AuthState.Loading -> Unit

        schermataImport -> ImportScreen(container) { schermataImport = false }

        schermataRimborsi ->
            MigrazioneRimborsiScreen(container) { schermataRimborsi = false }

        editor != null -> EditorTransazione(
            container = container,
            transazioneDaModificare = editor!!.id,
            dataProposta = editor!!.data,
            tipoProposto = editor!!.tipo,
            onChiudi = { editor = null },
            onModificatoCambia = onModificatoCambia,
        )

        griglia -> GrigliaTransazioni(
            container = container,
            onChiudi = { griglia = false },
            onApriEditor = { id -> griglia = false; editor = RichiestaEditor(id, oggi(), TxnKind.EXPENSE) },
            onModificatoCambia = onModificatoCambia,
        )

        gestione -> GestioneScreen(container = container, onChiudi = { gestione = false })

        esportando -> ExportScreen(container = container, onChiudi = { esportando = false })

        budgetSchermata -> BudgetScreen(container = container, onChiudi = { budgetSchermata = false })

        stato is AuthState.SignedIn || saltato -> HomeScreen(
            container = container,
            emailAccount = (stato as? AuthState.SignedIn)?.session?.email,
            onEsci = { container.auth.signOut(); saltato = false },
            onAccedi = { accedi() },
            onImporta = { schermataImport = true },
            onRimborsi = { schermataRimborsi = true },
            syncInCorso = syncInCorso,
            esitoSync = esitoSync,
            onSincronizza = { sincronizza() },
            onNuovaTransazione = { data, tipo -> editor = RichiestaEditor(null, data, tipo) },
            // Data e tipo qui non contano: aprendo un movimento esistente
            // l'editor li ricava da quello che carica, e li usa solo quando
            // non c'e' niente da caricare.
            onApriTransazione = { id -> editor = RichiestaEditor(id, oggi(), TxnKind.EXPENSE) },
            onGriglia = { griglia = true },
            onGestione = { gestione = true },
            onEsporta = { esportando = true },
            onBudget = { budgetSchermata = true },
        )

        else -> SchermataAccesso(
            inCorso = accessoInCorso,
            errore = (stato as? AuthState.Error)?.message,
            onAccedi = { accedi() },
            onContinuaSenzaAccount = { saltato = true },
        )
    }
}

@Composable
private fun SchermataAccesso(
    inCorso: Boolean,
    errore: String?,
    onAccedi: () -> Unit,
    onContinuaSenzaAccount: () -> Unit,
) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.width(400.dp),
        ) {
            Box(
                Modifier.size(56.dp).clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.primary)
            )
            Spacer(Modifier.height(28.dp))
            Text("MyBudget", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            Text(
                "Accedi con Google per ritrovare i tuoi conti anche sul telefono.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(32.dp))

            Button(onClick = onAccedi, enabled = !inCorso, modifier = Modifier.fillMaxWidth()) {
                if (inCorso) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CircularProgressIndicator(
                            Modifier.size(16.dp), strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Text("In attesa del browser")
                    }
                } else {
                    Text("Accedi con Google")
                }
            }
            Spacer(Modifier.height(6.dp))
            TextButton(onClick = onContinuaSenzaAccount, enabled = !inCorso) {
                Text("Continua senza account")
            }

            if (inCorso) {
                Spacer(Modifier.height(16.dp))
                Text(
                    "Si e' aperta una scheda nel browser: completa li' l'accesso.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }

            if (errore != null) {
                Spacer(Modifier.height(20.dp))
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.errorContainer).padding(16.dp)
                ) {
                    Text(
                        errore,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
        }
    }
}

