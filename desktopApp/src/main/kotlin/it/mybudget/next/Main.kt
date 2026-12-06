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
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import androidx.compose.ui.window.rememberTrayState
import androidx.compose.ui.window.Notification
import it.mybudget.core.notify.NotificationService
import it.mybudget.next.sicurezza.AvvisiDesktop
import it.mybudget.next.sicurezza.SchermataBlocco
import it.mybudget.next.sicurezza.StatoBlocco
import it.mybudget.next.sicurezza.WindowsHello
import kotlinx.coroutines.delay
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
import kotlinx.coroutines.withTimeoutOrNull

private const val TITOLO_FINESTRA = "MyBudget"

/** Quanto si aspetta, a finestra chiusa, che la sincronizzazione finisca. */
private const val MASSIMA_ATTESA_CHIUSURA = 3 * 60 * 1000L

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
    // Vero dopo la X: la finestra sparisce subito e, se c'è da sincronizzare,
    // il processo resta vivo nell'area di notifica finché il giro non finisce.
    // Prima si restava davanti a una schermata "Sincronizzazione prima di
    // uscire…" ad aspettare.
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
                        // Se un giro è già in corso si aspetta quello. Un limite
                        // comunque: la rete appesa non deve tenere il processo
                        // vivo per sempre, e quello che resta riparte al prossimo avvio.
                        withTimeoutOrNull(MASSIMA_ATTESA_CHIUSURA) { runCatching { c.coordinatoreSync.sincronizza() } }
                    }
                }
            }
            exitApplication()
        }
    }

    // Gli avvisi come notifiche di Windows: escono dall'icona nell'area di
    // notifica, che c'è solo quando serve (avvisi accesi, o chiusura in corso).
    val statoTray = rememberTrayState()
    var avvisiAccesi by remember { mutableStateOf(false) }
    LaunchedEffect(contenitore, revisionePreferenze) {
        val c = contenitore ?: return@LaunchedEffect
        val avvisi = AvvisiDesktop(NotificationService(c.db, c.ledgerId), preferenze) {
            java.time.LocalDateTime.now().let { kotlinx.datetime.LocalDateTime(it.year, it.monthValue, it.dayOfMonth, it.hour, it.minute) }
        }
        while (true) {
            avvisiAccesi = withContext(Dispatchers.IO) { runCatching { avvisi.accesi() }.getOrDefault(false) }
            // L'icona deve esserci prima della notifica: si aspetta un attimo che compaia.
            delay(5_000)
            if (avvisiAccesi) withContext(Dispatchers.IO) {
                runCatching { avvisi.controlla { titolo, testo -> statoTray.sendNotification(Notification(titolo, testo, Notification.Type.Info)); true } }
            }
            delay(55_000)
        }
    }

    val statoFinestra = rememberWindowState(width = 1360.dp, height = 860.dp)
    val blocco = remember { StatoBlocco(WindowsHello(), { preferenze.bloccoWindowsHello }) }
    LaunchedEffect(statoFinestra.isMinimized) { if (statoFinestra.isMinimized) blocco.ridotta() else blocco.ripristinata() }

    if (chiudendo || avvisiAccesi) {
        Tray(
            icon = painterResource("icon.png"),
            state = statoTray,
            tooltip = if (chiudendo) "MyBudget: sincronizzazione in corso…" else "MyBudget",
            onAction = { statoFinestra.isMinimized = false },
            menu = {
                if (!chiudendo) {
                    Item("Apri MyBudget", onClick = { statoFinestra.isMinimized = false })
                    Item("Esci", onClick = { if (contenutoNonSalvato) { statoFinestra.isMinimized = false; confermaChiusura = true } else chiudiDavvero() })
                }
            },
        )
    }

    val comandi = remember { it.mybudget.next.ui.ComandiTastiera() }

    Window(
        visible = !chiudendo,
        // Da bloccato i tasti non arrivano ai campi rimasti aperti sotto.
        onPreviewKeyEvent = { if (blocco.bloccato) true else comandi.gestisci(it) },
        onCloseRequest = { if (contenutoNonSalvato) confermaChiusura = true else chiudiDavvero() },
        state = statoFinestra,
        title = TITOLO_FINESTRA,
        icon = painterResource("icon.png"),
    ) {
        window.minimumSize = java.awt.Dimension(960, 600)
        val tema = remember(revisionePreferenze) { preferenze.tema }
        val coloreDiSistema = remember(revisionePreferenze) { preferenze.coloreDiSistema }
        val colore = remember(revisionePreferenze) { preferenze.colore }
        val palette = remember(revisionePreferenze) { preferenze.paletteSoldi }
        val stile = remember(revisionePreferenze) { preferenze.stile }

        TemaMyBudget(tema, coloreDiSistema, colore, sistema, palette, stile) {
            Surface(Modifier.fillMaxSize()) {
                val pronto = contenitore
                when {
                    pronto == null -> Attesa(null)
                    else -> Radice(
                        c = pronto, preferenze = preferenze, sistema = sistema,
                        onPreferenzeCambiate = { revisionePreferenze++ },
                        onModificato = { contenutoNonSalvato = it },
                        comandi = comandi,
                    )
                }
                // Il blocco copre l'app senza toglierla: un movimento a metà resta com'era.
                if (blocco.bloccato) Surface(Modifier.fillMaxSize()) { SchermataBlocco(blocco) }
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
    comandi: it.mybudget.next.ui.ComandiTastiera,
) {
    val statoAuth by c.auth.state.collectAsState()
    val scope = rememberCoroutineScope()
    val sync = remember { StatoSync(c, scope) }
    var accessoInCorso by remember { mutableStateOf(false) }
    var saltato by remember { mutableStateOf(false) }

    val sessione = (statoAuth as? AuthState.SignedIn)?.session

    // Un giro all'accesso: lo storico importato da qui deve arrivare sul telefono.
    LaunchedEffect(sessione != null) { if (sessione != null) sync.sincronizza() }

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
            comandi = comandi,
        )
        else -> SchermataAccesso(
            inCorso = accessoInCorso,
            errore = (statoAuth as? AuthState.Error)?.message,
            onAccedi = { accedi() },
            onContinuaSenzaAccount = { saltato = true },
        )
    }
}

