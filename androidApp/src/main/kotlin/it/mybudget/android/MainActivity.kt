package it.mybudget.android

import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import it.mybudget.core.auth.AuthResult
import it.mybudget.core.auth.AuthState
import it.mybudget.core.auth.GoogleTokenResult
import it.mybudget.core.home.PeriodSelection
import it.mybudget.core.home.oggi
import it.mybudget.core.model.TxnKind
import it.mybudget.core.setup.QuantoCancellato
import it.mybudget.core.sync.ConflictView
import it.mybudget.core.sync.RigaBloccata
import it.mybudget.core.sync.SyncReport
import it.mybudget.core.sync.SyncStato
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate

/**
 * `FragmentActivity` e non `ComponentActivity`: `BiometricPrompt` mostra la sua
 * finestra come frammento, e con una activity che non li sa ospitare il blocco
 * non si puo' costruire. E' l'unico motivo del cambio - qui dentro di frammenti
 * non ce ne sono altri.
 */
class MainActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as MyBudgetApp
        app.container.auth.restore()

        setContent {
            // Le preferenze si rileggono quando cambiano: il contatore lo alza
            // la schermata delle impostazioni, e da li' il tema si applica
            // subito invece che al prossimo avvio.
            var revisionePreferenze by remember { mutableIntStateOf(0) }
            val preferenze = remember { Preferenze(this) }
            val tema = remember(revisionePreferenze) { preferenze.tema }
            val diSistema = remember(revisionePreferenze) { preferenze.coloreDiSistema }
            val colore = remember(revisionePreferenze) { preferenze.colore }

            MyBudgetTheme(tema = tema, coloreDiSistema = diSistema, colore = colore) {
                Surface(Modifier.fillMaxSize()) {
                    Bloccata(
                        attivita = this,
                        richiesto = remember(revisionePreferenze) {
                            preferenze.bloccoConImpronta
                        },
                        // Letto una volta sola, senza chiave: e' com'era il
                        // blocco quando l'app e' partita, e non deve cambiare
                        // sotto i piedi quando lo si accende dalle impostazioni.
                        attivoAllAvvio = remember { preferenze.bloccoConImpronta },
                    ) {
                        Root(
                            container = app.container,
                            preferenze = preferenze,
                            onPreferenzeCambiate = { revisionePreferenze++ },
                        )
                    }
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        val app = application as? MyBudgetApp
        if (app != null) {
            AutoSnapshotManager.salvaSnapshotAsincrono(app.container, this)
        }
    }
}

@Composable
private fun Root(
    container: AppContainer,
    preferenze: Preferenze,
    onPreferenzeCambiate: () -> Unit,
) {
    val stato by container.auth.state.collectAsState()
    val scope = rememberCoroutineScope()
    val drawer = rememberDrawerState(DrawerValue.Closed)

    var accessoInCorso by remember { mutableStateOf(false) }

    // Le notifiche sono un permesso a parte. Si chiede quando lo si vuole usare
    // e non all'avvio: un permesso chiesto prima di aver acceso niente e' un
    // permesso negato.
    val contesto = LocalContext.current
    var permessoNotifiche by remember { mutableStateOf(puoAvvisare(contesto)) }
    val chiediPermesso = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { concesso -> permessoNotifiche = concesso }
    fun chiediPermessoNotifiche() {
        chiediPermesso.launch(android.Manifest.permission.POST_NOTIFICATIONS)
    }
    var destinazione by remember { mutableStateOf(Destinazione.HOME) }
    var editor by remember { mutableStateOf<Editor?>(null) }
    // Come si stava guardando la home (sezione, conti, categoria aperta,
    // posizione): vive qui perché aprendo l'editor la home esce dalla
    // composizione, e salvando si tornava sempre alle uscite.
    val statoHome = remember { StatoHome() }
    // La ricerca non e' una sezione del menu ma un compito che si apre sopra la
    // home e si chiude: ci si va per una domanda precisa, e finita quella si
    // torna da dove si era. Nullo vuol dire chiusa; quello che si e' chiesto
    // sta qui e non dentro la schermata, perche' aprendo un movimento trovato
    // la schermata esce dalla composizione e tornando indietro la ricerca
    // sarebbe da riscrivere.
    var ricerca by remember { mutableStateOf<StatoRicerca?>(null) }
    // Come la ricerca: un compito che si apre sopra le impostazioni e si
    // chiude, non una sezione del menu. Ci si va per portarsi via un file, e
    // finito quello si torna da dove si era.
    var esportando by remember { mutableStateOf(false) }
    var periodo by remember {
        mutableStateOf<PeriodSelection>(PeriodSelection.Calendar(preferenze.periodo))
    }
    // Cambiando questo numero le schermate rileggono i dati dopo un
    // salvataggio: senza, resterebbero ferme sui totali di prima.
    var revisione by remember { mutableIntStateOf(0) }

    fun accedi() {
        accessoInCorso = true
        scope.launch {
            // Falso e non vero: e' il tocco esplicito su "Accedi con Google", non
            // un rientro silenzioso. Con vero, al primo accesso - quando nessun
            // account e' ancora autorizzato per questa app - il selettore risulta
            // vuoto; la classe lo dice nel suo commento e qui non veniva rispettato.
            when (val token = container.googleSignIn.requestIdToken(filtraAccountGiaUsati = false)) {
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

    // La sincronizzazione: un compito lungo che si lancia da una schermata ma
    // vive qui, come l'accesso. Il risultato resta visibile finche' non se ne
    // fa un altro: "riuscita" che sparisce dopo un secondo non la legge nessuno.
    var syncInCorso by remember { mutableStateOf(false) }
    var esitoSync by remember { mutableStateOf<SyncReport?>(null) }

    fun sincronizza() {
        if (syncInCorso) return
        syncInCorso = true
        scope.launch {
            try {
                esitoSync = container.sync.sincronizza(
                    deviceId = preferenze.idDispositivo,
                    etichetta = android.os.Build.MODEL,
                )
                // Anche il giro chiesto a mano fa da freno a quelli automatici:
                // sincronizzare e chiudere subito l'app non deve valere due giri.
                preferenze.ultimoGiro = System.currentTimeMillis()
            } catch (e: Exception) {
                esitoSync = SyncReport(errore = e.message ?: "Errore sincronizzazione")
            } finally {
                syncInCorso = false
                // Quello che e' arrivato dal server cambia i totali di tutte le
                // schermate: senza, resterebbero ferme su quelli di prima.
                revisione++
            }
        }
    }

    // Il giro all'apertura, quando lo si e' chiesto.
    LaunchedEffect(container.sync.configurata) {
        if (container.sync.configurata && preferenze.syncAllAvvio && !syncInCorso) {
            sincronizza()
        }
    }

    // Svuotare il registro: un compito lungo come la sincronizzazione, e come
    // quella vive qui invece che dentro la schermata da cui si lancia.
    var svuotamentoInCorso by remember { mutableStateOf(false) }

    var erroreSvuotamento by remember { mutableStateOf<String?>(null) }

    /**
     * @param dappertutto vero per cancellare anche la copia sul server e far
     *   svuotare gli altri dispositivi; falso per azzerare solo questo.
     */
    fun svuota(dappertutto: Boolean) {
        if (svuotamentoInCorso) return
        svuotamentoInCorso = true
        erroreSvuotamento = null
        scope.launch {
            val guaio = withContext(Dispatchers.IO) {
                if (dappertutto) {
                    when (val esito = container.sync.svuotaDappertutto()) {
                        is it.mybudget.core.sync.SyncCall.Ok -> null
                        is it.mybudget.core.sync.SyncCall.Errore -> esito.messaggio
                    }
                } else {
                    container.reset.svuotaTutto((stato as? AuthState.SignedIn)?.session)
                    null
                }
            }
            erroreSvuotamento = guaio
            svuotamentoInCorso = false
            // Tutte le schermate stanno guardando dei dati che non esistono
            // piu': senza questo resterebbero a mostrare i saldi di prima, e
            // toccarne uno aprirebbe un movimento cancellato.
            revisione++
        }
    }

    /**
     * Esce dall'account e svuota il registro di questo dispositivo.
     *
     * Le due cose vanno insieme, ed e' quello che si vuole: uscendo, i dati
     * restano dove sono - sul server - e il telefono torna com'era prima di
     * accedere. Rientrando si riscarica tutto.
     *
     * Quello che non e' ancora stato sincronizzato pero' muore qui, ed e' il
     * motivo per cui la schermata guarda la coda prima di chiedere conferma.
     */
    fun esci() {
        if (svuotamentoInCorso) return
        svuotamentoInCorso = true
        scope.launch {
            withContext(Dispatchers.IO) { container.reset.svuotaTutto(sessione = null) }
            container.auth.signOut()
            // Niente giri automatici da qui in avanti: senza account non
            // andrebbero da nessuna parte, e il lavoro periodico resterebbe a
            // svegliarsi ogni ora per non fare niente.
            SyncWorker.spegni(contesto)
            preferenze.esitoSyncAutomatica = null
            svuotamentoInCorso = false
            destinazione = Destinazione.HOME
            revisione++
        }
    }

    var ripulituraInCorso by remember { mutableStateOf(false) }
    var esitoRipulitura by remember { mutableStateOf<String?>(null) }

    fun ripulisciCloud() {
        if (ripulituraInCorso) return
        ripulituraInCorso = true
        esitoRipulitura = null
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                container.sync.ripulisciCloudERiparti(
                    deviceId = preferenze.idDispositivo,
                    etichetta = android.os.Build.MODEL,
                )
            }
            when (res) {
                is it.mybudget.core.sync.SyncCall.Ok -> {
                    esitoRipulitura = "Cloud ripulito: ${res.value.spedite} record sincronizzati."
                }
                is it.mybudget.core.sync.SyncCall.Errore -> {
                    esitoRipulitura = "Errore: ${res.messaggio}"
                }
            }
            ripulituraInCorso = false
            revisione++
        }
    }

    val statoSync by produceState(
        initialValue = SyncStato(0, 0, 0),
        revisione,
    ) {
        withContext(Dispatchers.IO) {
            value = container.sync.stato()
        }
    }
    val righeBloccate by produceState(
        initialValue = emptyList<RigaBloccata>(),
        revisione,
    ) {
        withContext(Dispatchers.IO) {
            value = container.sync.righeBloccate()
        }
    }
    val conflitti by produceState(
        initialValue = emptyList<ConflictView>(),
        revisione,
    ) {
        withContext(Dispatchers.IO) {
            value = container.sync.conflitti()
        }
    }
    val quantoCiSta by produceState(
        initialValue = QuantoCancellato(0, 0, 0, 0),
        revisione,
    ) {
        withContext(Dispatchers.IO) {
            value = container.reset.conta()
        }
    }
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
                    tipoProposto = apertura.tipo,
                    contoPredefinito = preferenze.contoPredefinito,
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

    val cercando = ricerca
    if (cercando != null) {
        SchermataRicerca(
            container = container,
            stato = cercando,
            onStato = { ricerca = it },
            revisione = revisione,
            onIndietro = { ricerca = null },
            onApriTransazione = { editor = Editor(it, oggi()) },
            onEliminaTransazioni = { ids ->
                ids.forEach { container.transactions.delete(it) }
                revisione++
                container.autoSync.segnala()
            },
        )
        return
    }

    var ultimoIndietro by remember { mutableStateOf(0L) }

    // Il tasto indietro: dal menu chiude il menu, da un'altra sezione torna
    // alla home, dalla home esce dall'app.
    BackHandler(enabled = true) {
        if (drawer.isOpen) {
            scope.launch { drawer.close() }
        } else if (destinazione != Destinazione.HOME) {
            destinazione = Destinazione.HOME
        } else {
            val adesso = System.currentTimeMillis()
            if (adesso - ultimoIndietro < 2000) {
                (contesto as? android.app.Activity)?.finish()
            } else {
                ultimoIndietro = adesso
                Toast.makeText(contesto, "Premi di nuovo per uscire", Toast.LENGTH_SHORT).show()
            }
        }
    }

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
                periodo = periodo,
                onPeriodoCambia = { periodo = it },
                syncInCorso = syncInCorso,
                onSincronizza = { sincronizza() },
                onApriMenu = apriMenu,
                onCerca = { ricerca = StatoRicerca() },
                onNuovaTransazione = { data, tipo -> editor = Editor(null, data, tipo) },
                onApriTransazione = { editor = Editor(it, oggi()) },
                onRicategorizzate = { revisione++; container.autoSync.segnala() },
                onEliminaTransazioni = { ids ->
                    ids.forEach { container.transactions.delete(it) }
                    revisione++
                    container.autoSync.segnala()
                },
                exchangeRates = container.exchangeRates,
                stato = statoHome,
            )

            Destinazione.CONTI -> SchermataConti(
                conti = container.accounts,
                onApriMenu = apriMenu,
                onModificato = { revisione++; container.autoSync.segnala() },
            )

            Destinazione.CATEGORIE -> SchermataCategorie(
                categorie = container.categories,
                onApriMenu = apriMenu,
                onModificato = { revisione++; container.autoSync.segnala() },
            )

            Destinazione.TAG -> SchermataTag(
                categorie = container.categories,
                onApriMenu = apriMenu,
                onModificato = { revisione++; container.autoSync.segnala() },
            )

            Destinazione.CREDITI -> SchermataCrediti(
                crediti = container.claims,
                conti = container.accounts,
                onApriMenu = apriMenu,
                onApriTransazione = { editor = Editor(it, oggi()) },
                onModificato = { revisione++; container.autoSync.segnala() },
            )

            Destinazione.RICORRENTI -> SchermataRicorrenti(
                container = container,
                onApriMenu = apriMenu,
                onModificato = { revisione++; container.autoSync.segnala() },
            )

            Destinazione.BUDGET -> SchermataBudget(
                container = container,
                onApriMenu = apriMenu,
                onModificato = { revisione++; container.autoSync.segnala() },
            )

            Destinazione.EXPORT -> SchermataExport(
                container = container,
                onIndietro = { destinazione = Destinazione.HOME },
            )

            Destinazione.GRAFICI -> SchermataStatistiche(
                stats = container.stats,
                onApriMenu = apriMenu,
                onApriTransazione = { id -> editor = Editor(id, oggi()) },
            )

            Destinazione.IMPOSTAZIONI -> SchermataImpostazioni(
                conti = container.accounts,
                avvisi = container.avvisi,
                preferenze = preferenze,
                permesso = permessoNotifiche,
                onChiediPermesso = { chiediPermessoNotifiche() },
                onPreferenzeCambiate = onPreferenzeCambiate,
                emailAccount = (stato as? AuthState.SignedIn)?.session?.email,
                accessoInCorso = accessoInCorso,
                erroreAccesso = (stato as? AuthState.Error)?.message,
                onAccedi = { accedi() },
                onEsci = { esci() },
                statoSync = statoSync,
                syncInCorso = syncInCorso,
                esitoSync = esitoSync,
                onSincronizza = { sincronizza() },
                righeBloccate = righeBloccate,
                onScartaBloccata = { id -> container.sync.scartaBloccata(id); revisione++ },
                onSbloccaTutte = { container.sync.sbloccaTutte(); revisione++ },
                conflitti = conflitti,
                onRisolviConflitto = { id -> container.sync.risolviConflitto(id); revisione++ },
                onApriMenu = apriMenu,
                onApriConti = { destinazione = Destinazione.CONTI },
                backup = container.backup,
                onSvuota = { dappertutto -> svuota(dappertutto) },
                quantoCiSta = quantoCiSta,
                svuotamentoInCorso = svuotamentoInCorso,
                erroreSvuotamento = erroreSvuotamento,
                onRipulisciCloud = { ripulisciCloud() },
                ripulituraInCorso = ripulituraInCorso,
                esitoRipulitura = esitoRipulitura,
            )

            else -> SchermataInCostruzione(destinazione, apriMenu)
        }
    }
}

/**
 * Una tavolozza costruita attorno al colore scelto.
 *
 * Impostare il solo `primary` non basta: Material tiene una dozzina di ruoli -
 * i contenitori, i secondari - e quelli rimasti al valore di partenza sarebbero
 * viola accanto a un verde scelto apposta. Qui si ricavano tutti dallo stesso
 * colore schiarendolo o scurendolo, che non e' la tavolozza tonale completa di
 * Material You ma tiene insieme quello che si vede.
 *
 * Sullo scuro il colore va schiarito prima di usarlo: un blu che sul bianco si
 * legge benissimo, sul nero diventa una macchia.
 */
private fun schemaDa(seed: Color, scuro: Boolean) =
    if (scuro) {
        val chiaro = lerp(seed, Color.White, 0.38f)
        darkColorScheme(
            primary = chiaro,
            onPrimary = lerp(seed, Color.Black, 0.72f),
            primaryContainer = lerp(seed, Color.Black, 0.48f),
            onPrimaryContainer = lerp(seed, Color.White, 0.78f),
            secondary = lerp(chiaro, Color.Gray, 0.35f),
            onSecondary = Color(0xFF1B1B1B),
            secondaryContainer = lerp(seed, Color.Black, 0.58f),
            onSecondaryContainer = lerp(seed, Color.White, 0.74f),
            tertiary = chiaro,
            onTertiary = Color(0xFF1B1B1B),
            tertiaryContainer = lerp(seed, Color.Black, 0.58f),
            onTertiaryContainer = lerp(seed, Color.White, 0.74f),
            inversePrimary = seed,
            background = Color(0xFF1C1C1C),
            onBackground = Color(0xFFE6E6E6),
            surface = Color(0xFF1C1C1C),
            onSurface = Color(0xFFE6E6E6),
            surfaceVariant = Color(0xFF2E2E2E),
            onSurfaceVariant = Color(0xFFC4C4C4),
            surfaceTint = chiaro,
            surfaceDim = Color(0xFF161616),
            surfaceBright = Color(0xFF383838),
            surfaceContainerLowest = Color(0xFF141414),
            surfaceContainerLow = Color(0xFF222222),
            surfaceContainer = Color(0xFF262626),
            surfaceContainerHigh = Color(0xFF2C2C2C),
            surfaceContainerHighest = Color(0xFF323232),
            outline = Color(0xFF8C8C8C),
            outlineVariant = Color(0xFF464646),
            inverseSurface = Color(0xFFE6E6E6),
            inverseOnSurface = Color(0xFF2E2E2E),
        )
    } else {
        lightColorScheme(
            primary = seed,
            onPrimary = Color.White,
            primaryContainer = lerp(seed, Color.White, 0.82f),
            onPrimaryContainer = lerp(seed, Color.Black, 0.55f),
            secondary = lerp(seed, Color.Gray, 0.35f),
            onSecondary = Color.White,
            secondaryContainer = lerp(seed, Color.White, 0.86f),
            onSecondaryContainer = lerp(seed, Color.Black, 0.6f),
            tertiary = seed,
            onTertiary = Color.White,
            tertiaryContainer = lerp(seed, Color.White, 0.86f),
            onTertiaryContainer = lerp(seed, Color.Black, 0.6f),
            inversePrimary = lerp(seed, Color.White, 0.5f),
            // Lo sfondo e' un grigio chiaro; le schede, piu' chiare, ci stanno sopra.
            background = Color(0xFFEDEDED),
            onBackground = Color(0xFF1C1C1C),
            surface = Color(0xFFEDEDED),
            onSurface = Color(0xFF1C1C1C),
            surfaceVariant = Color(0xFFE0E0E0),
            onSurfaceVariant = Color(0xFF4A4A4A),
            surfaceTint = seed,
            surfaceDim = Color(0xFFD9D9D9),
            surfaceBright = Color(0xFFF7F7F7),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFF5F5F5),
            surfaceContainer = Color(0xFFF1F1F1),
            surfaceContainerHigh = Color(0xFFEAEAEA),
            surfaceContainerHighest = Color(0xFFF8F8F8),
            outline = Color(0xFF7A7A7A),
            outlineVariant = Color(0xFFC8C8C8),
            inverseSurface = Color(0xFF2E2E2E),
            inverseOnSurface = Color(0xFFF0F0F0),
        )
    }

/**
 * Sfondi, schede e bordi grigi neutri sopra uno schema che arriva da fuori.
 *
 * Il colore di sistema (Material You) li ricava dallo sfondo del telefono, e con
 * uno sfondo viola tutta l'app diventava lilla. Qui del colore di sistema resta
 * solo l'accento; i grigi sono quelli dell'app.
 */
private fun conSfondiGrigi(colori: androidx.compose.material3.ColorScheme, scuro: Boolean): androidx.compose.material3.ColorScheme {
    val g = schemaDa(Color(0xFF3F5BA9), scuro)
    return colori.copy(
        background = g.background, onBackground = g.onBackground,
        surface = g.surface, onSurface = g.onSurface,
        surfaceVariant = g.surfaceVariant, onSurfaceVariant = g.onSurfaceVariant,
        surfaceDim = g.surfaceDim, surfaceBright = g.surfaceBright,
        surfaceContainerLowest = g.surfaceContainerLowest, surfaceContainerLow = g.surfaceContainerLow,
        surfaceContainer = g.surfaceContainer, surfaceContainerHigh = g.surfaceContainerHigh,
        surfaceContainerHighest = g.surfaceContainerHighest,
        outline = g.outline, outlineVariant = g.outlineVariant,
        inverseSurface = g.inverseSurface, inverseOnSurface = g.inverseOnSurface,
    )
}

/**
 * Cosa si sta aprendo, e se lo si sta guardando o cambiando.
 *
 * [data] e' quella proposta per un movimento nuovo: guardando agosto a
 * settembre, un movimento che si aggiunge appartiene quasi certamente ad
 * agosto. Su un movimento esistente non serve, perche' la sua data ce l'ha gia'.
 *
 * [tipo] arriva da cosa si stava guardando nella home: dalle entrate nasce
 * un'entrata, dai giroconti un giroconto. Su un movimento che esiste gia' non
 * conta, perche' il tipo ce l'ha gia' scritto.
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
    val tipo: TxnKind = TxnKind.EXPENSE,
    val inModifica: Boolean = txnId == null,
)

/**
 * I colori dell'applicazione.
 *
 * Tre decisioni indipendenti: se e' chiaro o scuro, se il nero e' pieno, e da
 * dove arriva il colore principale. Tenerle separate evita la combinazione
 * assurda - "AMOLED chiaro" - senza doverla vietare a mano.
 *
 * Il colore di sistema (Material You) c'e' sempre: esiste da Android 12 e il
 * pavimento dell'app e' Android 15, quindi nessun telefono che possa
 * installarla ne e' senza.
 */
@Composable
private fun MyBudgetTheme(
    tema: Tema,
    coloreDiSistema: Boolean,
    colore: String,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val scuro = when (tema) {
        Tema.AUTOMATICO -> isSystemInDarkTheme()
        Tema.CHIARO -> false
        else -> true
    }
    var colors = when {
        coloreDiSistema && scuro -> dynamicDarkColorScheme(context)
        coloreDiSistema -> dynamicLightColorScheme(context)
        scuro -> schemaDa(coloreDaHex(colore) ?: Color(0xFF3F5BA9), scuro = true)
        else -> schemaDa(coloreDaHex(colore) ?: Color(0xFF3F5BA9), scuro = false)
    }

    // AMOLED: solo lo sfondo va a nero pieno. Le schede restano il grigio
    // scuro che erano, altrimenti sparirebbero dentro la pagina e non si
    // capirebbe piu' dove finisce una e comincia l'altra.
    if (tema == Tema.AMOLED) {
        colors = colors.copy(background = Color.Black, surface = Color.Black)
    }

    MaterialTheme(colorScheme = colors, content = content)
}


