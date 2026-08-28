package it.mybudget.android

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/**
 * Il blocco all'apertura.
 *
 * Protegge da chi ha il telefono in mano, non da chi ha il telefono in mano e
 * sa cosa fare: i dati stanno in un file SQLite in chiaro, e cifrarli e' una
 * decisione a parte (sezione 4). Questo tiene fuori il collega curioso e il
 * figlio di sei anni, che sono i casi veri.
 *
 * Vale **anche il codice del telefono** e non solo l'impronta. Con la sola
 * impronta, un sensore che smette di funzionare o un dito che si taglia
 * chiuderebbero fuori dai propri soldi senza nessuna via di rientro se non
 * reinstallare l'app - cioe' perdere tutto. Il codice del dispositivo e' la
 * stessa serratura che protegge gia' il resto del telefono.
 */
enum class StatoBlocco {
    /** C'e' una serratura utilizzabile: impronta, volto o codice. */
    DISPONIBILE,

    /** Il telefono la supporta ma non e' stata configurata nessuna serratura. */
    DA_CONFIGURARE,

    /** Niente sensore e niente codice: qui il blocco non si puo' offrire. */
    ASSENTE,
}

/**
 * Cosa puo' fare questo telefono.
 *
 * Si prova prima la combinazione con il codice del dispositivo, e solo se il
 * sistema la rifiuta si ripiega sulla sola biometria: su Android 9 e 10 quella
 * combinazione non e' supportata, e chiederla e basta vorrebbe dire dire "non
 * si puo' bloccare" a telefoni che invece possono.
 */
fun statoBlocco(context: Context): StatoBlocco {
    val gestore = BiometricManager.from(context)
    val esito = gestore.canAuthenticate(autenticatori(context))
    return when (esito) {
        BiometricManager.BIOMETRIC_SUCCESS -> StatoBlocco.DISPONIBILE
        BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> StatoBlocco.DA_CONFIGURARE
        else -> StatoBlocco.ASSENTE
    }
}

/** Quali serrature accettare: con il codice del telefono se il sistema lo permette. */
private fun autenticatori(context: Context): Int {
    val conCodice = BIOMETRIC_WEAK or DEVICE_CREDENTIAL
    val gestore = BiometricManager.from(context)
    return if (gestore.canAuthenticate(conCodice) != BiometricManager.BIOMETRIC_ERROR_UNSUPPORTED)
        conCodice
    else BIOMETRIC_WEAK
}

/**
 * Chiede di sbloccare.
 *
 * @param onFallito riceve un messaggio solo quando c'e' qualcosa da dire: un
 *   annullamento non e' un errore, e mostrarlo in rosso insegnerebbe a ignorare
 *   i messaggi rossi.
 */
fun chiediSblocco(
    activity: FragmentActivity,
    onSbloccato: () -> Unit,
    onFallito: (String?) -> Unit,
) {
    val autenticatori = autenticatori(activity)
    val prompt = BiometricPrompt(
        activity,
        ContextCompat.getMainExecutor(activity),
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                onSbloccato()
            }

            override fun onAuthenticationError(codice: Int, messaggio: CharSequence) {
                // Annullato di proposito: si resta sulla schermata di blocco,
                // che ha gia' il suo pulsante per riprovare.
                val volontario = codice == BiometricPrompt.ERROR_USER_CANCELED ||
                    codice == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                    codice == BiometricPrompt.ERROR_CANCELED
                onFallito(if (volontario) null else messaggio.toString())
            }
            // onAuthenticationFailed - un dito non riconosciuto - non si
            // intercetta: il sistema lo dice gia' dentro la sua finestra, e
            // ripeterlo qui sotto sarebbe la stessa cosa detta due volte.
        },
    )

    val info = BiometricPrompt.PromptInfo.Builder()
        .setTitle("MyBudget è bloccata")
        .setSubtitle("Sblocca per vedere i tuoi conti")
        .setAllowedAuthenticators(autenticatori)
        .apply {
            // Con il codice del dispositivo fra le scelte, il pulsante di
            // rifiuto lo mette il sistema e metterne un altro fa fallire la
            // costruzione della finestra.
            if (autenticatori == BIOMETRIC_WEAK) setNegativeButtonText("Annulla")
        }
        .build()

    prompt.authenticate(info)
}

/**
 * Il cancello: [contenuto] si vede solo da sbloccati.
 *
 * Si richiude ogni volta che l'app va in secondo piano. Sbloccare una volta e
 * restare aperti finche' il sistema non uccide il processo vorrebbe dire, in
 * pratica, non essere quasi mai bloccati: un'app di spese si apre e si chiude
 * dieci volte al giorno, e il momento in cui il telefono passa di mano e'
 * proprio quello in cui e' rimasta aperta in fondo alla lista.
 *
 * La finestra si chiede da sola all'apertura, senza aspettare un tocco: chi ha
 * acceso il blocco vuole entrare, non vuole prima premere un pulsante che dice
 * "entra". Il pulsante resta per quando si e' annullato.
 *
 * @param richiesto il valore di adesso: spegnendo il blocco si apre subito.
 * @param attivoAllAvvio com'era quando l'app e' partita, e serve a non
 *   chiudere fuori chi ha appena acceso l'interruttore. Accendendolo dalle
 *   impostazioni si e' gia' dentro e si e' gia' dimostrato di poterci essere:
 *   sbattere la porta in faccia in quel momento sarebbe assurdo, e il blocco
 *   comincia a valere dalla prossima apertura.
 */
@Composable
fun Bloccata(
    attivita: FragmentActivity,
    richiesto: Boolean,
    attivoAllAvvio: Boolean,
    contenuto: @Composable () -> Unit,
) {
    // Fuori dal ramo, e non dentro: tenendolo dentro, il primo passaggio da
    // spento ad acceso lo ricostruirebbe da capo a "bloccato".
    var sbloccato by remember { mutableStateOf(!attivoAllAvvio) }
    var errore by remember { mutableStateOf<String?>(null) }
    // Falso finche' la finestra di sistema e' in piedi: senza, tornando in
    // primo piano *sopra* la finestra stessa se ne aprirebbe una seconda.
    var inAttesa by remember { mutableStateOf(false) }

    fun apri() {
        if (inAttesa) return
        inAttesa = true
        errore = null
        chiediSblocco(
            activity = attivita,
            onSbloccato = { inAttesa = false; sbloccato = true },
            onFallito = { messaggio -> inAttesa = false; errore = messaggio },
        )
    }

    val proprietario = LocalLifecycleOwner.current
    DisposableEffect(proprietario, richiesto) {
        val osservatore = LifecycleEventObserver { _, evento ->
            when (evento) {
                // Si richiude andando in secondo piano, ma solo se il blocco e'
                // acceso: spegnendolo, richiudere vorrebbe dire riaprire la
                // schermata di sblocco a chi l'ha appena tolta.
                Lifecycle.Event.ON_STOP -> if (richiesto) {
                    sbloccato = false
                    inAttesa = false
                }
                Lifecycle.Event.ON_START -> if (richiesto && !sbloccato) apri()
                else -> Unit
            }
        }
        proprietario.lifecycle.addObserver(osservatore)
        onDispose { proprietario.lifecycle.removeObserver(osservatore) }
    }

    if (!richiesto || sbloccato) {
        contenuto()
    } else {
        SchermataBlocco(
            errore = errore,
            onRiprova = { apri() },
            onEsci = { attivita.finish() },
        )
    }
}

/**
 * La schermata che si vede finche' non si e' sbloccato.
 *
 * Non ha una via d'uscita che porti ai dati: un blocco con accanto un "salta"
 * non e' un blocco. L'unica uscita e' chiudere l'app, ed e' scritta.
 */
@Composable
fun SchermataBlocco(
    errore: String?,
    onRiprova: () -> Unit,
    onEsci: () -> Unit,
) {
    Surface(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().padding(32.dp), Alignment.Center) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text("🔒", style = MaterialTheme.typography.displaySmall)
                Spacer(Modifier.height(16.dp))
                Text(
                    "MyBudget è bloccata",
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    errore ?: "Sblocca con l'impronta o con il codice del telefono.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (errore != null) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(24.dp))
                Button(onClick = onRiprova) { Text("Sblocca") }
                Spacer(Modifier.height(8.dp))
                androidx.compose.material3.TextButton(onClick = onEsci) { Text("Chiudi l'app") }
            }
        }
    }
}
