package it.mybudget.next

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import it.mybudget.core.auth.AuthResult
import it.mybudget.core.auth.AuthState
import it.mybudget.core.auth.GoogleTokenResult
import it.mybudget.next.sync.StatoSync
import it.mybudget.next.ui.AspettoSistema
import it.mybudget.next.ui.DialogoConfermaUscita
import it.mybudget.next.ui.Guscio
import it.mybudget.next.ui.SchermataAccesso
import it.mybudget.next.ui.TemaMyBudget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TITOLO_FINESTRA = "MyBudget"

fun main() = application {
    // La finestra si apre subito; il database e lo store si preparano fuori
    // dal thread dell'interfaccia, e nel frattempo si vede un indicatore.
    var contenitore by remember { mutableStateOf<Contenitore?>(null) }
    LaunchedEffect(Unit) { contenitore = withContext(Dispatchers.IO) { Contenitore() } }

    val preferenze = remember { PreferenzeDesktop() }
    var revisionePreferenze by remember { mutableStateOf(0) }
    // Cosa dice Windows di tema e colore: si chiede una volta, fuori dal thread
    // dell'interfaccia (lancia reg.exe).
    val sistema by produceState(AspettoSistema()) { value = withContext(Dispatchers.IO) { AspettoSistema.rileva() } }

    // Vero quando l'editor o la griglia hanno qualcosa non ancora salvato:
    // la X della finestra deve chiederlo, non chiudere e basta.
    var contenutoNonSalvato by remember { mutableStateOf(false) }
    var confermaChiusura by remember { mutableStateOf(false) }
    // Vero mentre si sincronizza prima di uscire: il computer resta acceso
    // finché non si chiude la finestra, ed è il momento buono per non
    // lasciare niente indietro in coda.
    var chiudendo by remember { mutableStateOf(false) }
    val scopeChiusura = rememberCoroutineScope()

    fun chiudiDavvero() {
        if (chiudendo) return
        chiudendo = true
        val c = contenitore
        scopeChiusura.launch {
            if (c != null) {
                withContext(Dispatchers.IO) {
                    c.salvaSnapshot()
                    if (c.sync.configurata) {
                        runCatching { c.sync.sincronizza(deviceId = c.idDispositivo, etichetta = c.etichettaDispositivo) }
                    }
                }
            }
            exitApplication()
        }
    }

    Window(
        onCloseRequest = { if (contenutoNonSalvato) confermaChiusura = true else chiudiDavvero() },
        state = rememberWindowState(width = 1360.dp, height = 860.dp),
        title = TITOLO_FINESTRA,
        icon = painterResource("icon.png"),
    ) {
        window.minimumSize = java.awt.Dimension(960, 600)
        val tema = remember(revisionePreferenze) { preferenze.tema }
        val coloreDiSistema = remember(revisionePreferenze) { preferenze.coloreDiSistema }
        val colore = remember(revisionePreferenze) { preferenze.colore }

        TemaMyBudget(tema, coloreDiSistema, colore, sistema) {
            Surface(Modifier.fillMaxSize()) {
                val pronto = contenitore
                when {
                    chiudendo -> Attesa("Sincronizzazione prima di uscire…")
                    pronto == null -> Attesa(null)
                    else -> Radice(
                        c = pronto, preferenze = preferenze, sistema = sistema,
                        onPreferenzeCambiate = { revisionePreferenze++ },
                        onModificato = { contenutoNonSalvato = it },
                    )
                }
                if (confermaChiusura) {
                    DialogoConfermaUscita(onScarta = { confermaChiusura = false; chiudiDavvero() }, onAnnulla = { confermaChiusura = false })
                }
            }
        }
    }
}

@Composable
private fun Attesa(testo: String?) {
    Box(Modifier.fillMaxSize(), Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator()
            if (testo != null) {
                Spacer(Modifier.height(12.dp))
                Text(testo)
            }
        }
    }
}

/**
 * Accesso e sincronizzazione attorno alla cornice dell'app: finché non si è
 * dentro (o non si è scelto di andare avanti senza account) si vede la
 * schermata d'accesso; una volta dentro, un giro di sincronizzazione parte da
 * solo.
 */
@Composable
private fun Radice(
    c: Contenitore,
    preferenze: PreferenzeDesktop,
    sistema: AspettoSistema,
    onPreferenzeCambiate: () -> Unit,
    onModificato: (Boolean) -> Unit,
) {
    val statoAuth by c.auth.state.collectAsState()
    val scope = rememberCoroutineScope()
    val sync = remember { StatoSync(c, scope) }
    var accessoInCorso by remember { mutableStateOf(false) }
    var saltato by remember { mutableStateOf(false) }

    val sessione = (statoAuth as? AuthState.SignedIn)?.session

    // Un giro all'accesso: lo storico importato da qui deve arrivare sul telefono.
    LaunchedEffect(sessione != null) { if (sessione != null) sync.sincronizza() }
    // I giri automatici dopo ogni scrittura riferiscono il loro esito qui.
    LaunchedEffect(Unit) {
        c.reportSyncFlow.collect { report ->
            if (report != null) { sync.esito = report; sync.aggiorna() }
        }
    }

    fun accedi() {
        accessoInCorso = true
        scope.launch {
            when (val token = c.googleSignIn.requestIdToken()) {
                is GoogleTokenResult.Success -> {
                    val esito = c.auth.completeSignIn(token.idToken)
                    if (esito is AuthResult.Success) c.ledgers.claim(esito.session, System.currentTimeMillis())
                }
                GoogleTokenResult.Cancelled -> c.auth.cancelled()
                is GoogleTokenResult.Failure -> c.auth.failed(token.message)
            }
            accessoInCorso = false
        }
    }

    when {
        statoAuth is AuthState.Loading -> Attesa(null)
        sessione != null || saltato -> Guscio(
            contenitore = c, sync = sync, email = sessione?.email,
            preferenze = preferenze, sistema = sistema, onPreferenzeCambiate = onPreferenzeCambiate,
            onAccedi = { accedi() },
            onEsci = { c.auth.signOut(); saltato = false },
            onModificato = onModificato,
        )
        else -> SchermataAccesso(
            inCorso = accessoInCorso,
            errore = (statoAuth as? AuthState.Error)?.message,
            onAccedi = { accedi() },
            onContinuaSenzaAccount = { saltato = true },
        )
    }
}

