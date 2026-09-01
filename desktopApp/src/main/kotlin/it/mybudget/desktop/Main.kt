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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import it.mybudget.core.auth.AuthResult
import it.mybudget.core.auth.AuthState
import it.mybudget.core.auth.GoogleTokenResult
import it.mybudget.core.home.Period
import it.mybudget.core.home.PeriodSelection
import it.mybudget.core.home.oggi
import it.mybudget.core.model.TxnKind
import it.mybudget.core.sync.SyncReport
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

/** Cosa aprire nell'editor: un movimento esistente, o uno nuovo di questo tipo e questa data. */
private data class RichiestaEditor(val id: String?, val data: LocalDate, val tipo: TxnKind)

fun main() = application {
    val container = remember { AppContainer().also { it.auth.restore(); it.ledgers.currentLedger(System.currentTimeMillis()) } }
    val preferenze = remember { PreferenzeDesktop() }
    var revisionePreferenze by remember { mutableStateOf(0) }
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
            try {
                // Snapshot di sicurezza locale su disco prima di uscire
                salvaSnapshotDesktop(container)
            } catch (_: Exception) {}

            if (container.sync.configurata) {
                try {
                    container.sync.sincronizza(
                        deviceId = container.idDispositivo,
                        etichetta = System.getenv("COMPUTERNAME") ?: "Windows",
                    )
                } catch (_: Exception) {}
            }
            exitApplication()
        }
    }

    Window(
        onCloseRequest = { if (contenutoNonSalvato) confermaChiusura = true else chiudiDavvero() },
        state = state, title = "MyBudget",
        icon = painterResource("icon.png"),
    ) {
        window.minimumSize = java.awt.Dimension(960, 600)

        val tema = remember(revisionePreferenze) { preferenze.tema }
        val diSistema = remember(revisionePreferenze) { preferenze.coloreDiSistema }
        val colore = remember(revisionePreferenze) { preferenze.colore }

        MyBudgetDesktopTheme(tema = tema, coloreDiSistema = diSistema, colore = colore) {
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
                        Root(
                            container = container,
                            preferenze = preferenze,
                            onPreferenzeCambiate = { revisionePreferenze++ },
                            onModificatoCambia = { contenutoNonSalvato = it },
                        )
                    }
                    else -> Root(
                        container = container,
                        preferenze = preferenze,
                        onPreferenzeCambiate = { revisionePreferenze++ },
                        onModificatoCambia = { contenutoNonSalvato = it },
                    )
                }
            }
        }
    }
}

@Composable
private fun Root(
    container: AppContainer,
    preferenze: PreferenzeDesktop,
    onPreferenzeCambiate: () -> Unit,
    onModificatoCambia: (Boolean) -> Unit,
) {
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
    var periodo by remember { mutableStateOf<PeriodSelection>(PeriodSelection.Calendar(Period.MONTH)) }
    var griglia by remember { mutableStateOf(false) }
    var gestione by remember { mutableStateOf(false) }
    var esportando by remember { mutableStateOf(false) }
    var budgetSchermata by remember { mutableStateOf(false) }
    var statistiche by remember { mutableStateOf(false) }
    var ricerca by remember { mutableStateOf(false) }
    var ricorrenti by remember { mutableStateOf(false) }
    var crediti by remember { mutableStateOf(false) }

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
    var revisioneDati by remember { mutableStateOf(0) }
    val autoSyncReport by container.reportSyncFlow.collectAsState()

    LaunchedEffect(autoSyncReport) {
        if (autoSyncReport != null) {
            esitoSync = autoSyncReport
            revisioneDati++
        }
    }

    // Un giro che lancia invece di tornare un esito - una condizione che non
    // si era prevista, non la rete che manca, quella la racconta gia' il
    // SyncReport - non deve lasciare la ruota a girare per sempre: senza
    // questo catch, syncInCorso non tornava mai a false e il pulsante
    // restava bloccato senza dire perche'.
    suspend fun sincronizzaSenzaMorire(forzaLocaleComeBase: Boolean = false): SyncReport =
        try {
            container.sync.sincronizza(
                deviceId = container.idDispositivo,
                etichetta = System.getenv("COMPUTERNAME") ?: "Windows",
                forzaLocaleComeBase = forzaLocaleComeBase,
            )
        } catch (e: Exception) {
            SyncReport(errore = e.message ?: e.toString())
        }

    LaunchedEffect(stato) {
        if (stato is AuthState.SignedIn && !syncInCorso) {
            syncInCorso = true
            scope.launch {
                val report = sincronizzaSenzaMorire()
                esitoSync = report
                syncInCorso = false
                revisioneDati++
            }
        }
    }

    fun sincronizza(forzaLocaleComeBase: Boolean = false) {
        if (syncInCorso) return
        syncInCorso = true
        scope.launch {
            val report = sincronizzaSenzaMorire(forzaLocaleComeBase)
            esitoSync = report
            syncInCorso = false
            revisioneDati++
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
            onChiudi = { editor = null; revisioneDati++ },
            onModificatoCambia = onModificatoCambia,
        )

        griglia -> GrigliaTransazioni(
            container = container,
            periodoIniziale = periodo,
            onPeriodoCambia = { periodo = it },
            onChiudi = { griglia = false; revisioneDati++ },
            onApriEditor = { id -> griglia = false; editor = RichiestaEditor(id, oggi(), TxnKind.EXPENSE) },
            onModificatoCambia = onModificatoCambia,
        )

        gestione -> GestioneScreen(
            container = container,
            preferenze = preferenze,
            onPreferenzeCambiate = onPreferenzeCambiate,
            onChiudi = { gestione = false; revisioneDati++; container.autoSync.segnala() },
        )

        esportando -> ExportScreen(container = container, onChiudi = { esportando = false })

        budgetSchermata -> BudgetScreen(container = container, onChiudi = { budgetSchermata = false; revisioneDati++ })

        statistiche -> StatisticheScreen(
            container = container,
            onChiudi = { statistiche = false },
            onApriTransazione = { id -> statistiche = false; editor = RichiestaEditor(id, oggi(), TxnKind.EXPENSE) },
        )

        ricerca -> RicercaScreen(
            container = container,
            onChiudi = { ricerca = false },
            onApriTransazione = { id -> ricerca = false; editor = RichiestaEditor(id, oggi(), TxnKind.EXPENSE) },
        )

        ricorrenti -> RicorrentiScreen(
            container = container,
            onChiudi = { ricorrenti = false; revisioneDati++ },
        )

        crediti -> CreditiScreen(
            container = container,
            onChiudi = { crediti = false; revisioneDati++ },
            onApriTransazione = { id -> crediti = false; editor = RichiestaEditor(id, oggi(), TxnKind.EXPENSE) },
        )

        stato is AuthState.SignedIn || saltato -> HomeScreen(
            container = container,
            periodo = periodo,
            onPeriodoCambia = { periodo = it },
            emailAccount = (stato as? AuthState.SignedIn)?.session?.email,
            revisioneDati = revisioneDati,
            onEsci = { container.auth.signOut(); saltato = false },
            onAccedi = { accedi() },
            onImporta = { schermataImport = true },
            onRimborsi = { schermataRimborsi = true },
            syncInCorso = syncInCorso,
            esitoSync = esitoSync,
            onSincronizza = { sincronizza() },
            onForzaSincronizzaComeBase = { sincronizza(forzaLocaleComeBase = true) },
            onNuovaTransazione = { data, tipo -> editor = RichiestaEditor(null, data, tipo) },
            // Data e tipo qui non contano: aprendo un movimento esistente
            // l'editor li ricava da quello che carica, e li usa solo quando
            // non c'e' niente da caricare.
            onApriTransazione = { id -> editor = RichiestaEditor(id, oggi(), TxnKind.EXPENSE) },
            onGriglia = { griglia = true },
            onGestione = { gestione = true },
            onEsporta = { esportando = true },
            onBudget = { budgetSchermata = true },
            onStatistiche = { statistiche = true },
            onCerca = { ricerca = true },
            onRicorrenti = { ricorrenti = true },
            onCrediti = { crediti = true },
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

private fun salvaSnapshotDesktop(container: AppContainer) {
    try {
        val snapshotDir = java.io.File(AppContainer.dataDir(), "snapshots").apply { mkdirs() }
        val json = container.backup.generaBackup()
        val timestamp = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.getDefault()).format(java.util.Date())
        val snapshotFile = java.io.File(snapshotDir, "snapshot_$timestamp.json")
        snapshotFile.writeText(json)

        val vecchi = snapshotDir.listFiles { _, name -> name.startsWith("snapshot_") && name.endsWith(".json") }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()
        if (vecchi.size > 5) {
            vecchi.drop(5).forEach { it.delete() }
        }
    } catch (_: Exception) {}
}

