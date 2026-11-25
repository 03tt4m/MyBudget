package it.mybudget.android

import it.mybudget.ui.*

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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Surface
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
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
import kotlinx.coroutines.flow.debounce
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

    /** Il movimento nuovo chiesto dal widget, finche' Root non apre l'editor. */
    private var richiestaNuovo by mutableStateOf<TxnKind?>(null)

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        WidgetRapido.tipoRichiesto(intent)?.let { richiestaNuovo = it }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Solo al primo avvio: dopo una rotazione l'intent e' ancora quello del
        // widget, e riaprirebbe un modulo gia' chiuso.
        if (savedInstanceState == null) richiestaNuovo = WidgetRapido.tipoRichiesto(intent)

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
            // Niente anteprima nelle app recenti e niente screenshot, se richiesto.
            val protetto = remember(revisionePreferenze) { preferenze.schermoProtetto }
            androidx.compose.runtime.LaunchedEffect(protetto) {
                if (protetto) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
                else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
            }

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
                        graziaSecondi = remember(revisionePreferenze) { preferenze.graziaBlocco },
                    ) {
                        // Le migliaia di scritture di un giro di sincronizzazione
                        // diventano una rilettura sola.
                        val versioneDb by remember {
                            @OptIn(kotlinx.coroutines.FlowPreview::class)
                            app.container.modifiche.versione.debounce(300)
                        }.collectAsState(initial = app.container.modifiche.versione.value)
                        androidx.compose.runtime.CompositionLocalProvider(LocalVersioneDb provides versioneDb.toInt()) {
                            Root(
                                container = app.container,
                                preferenze = preferenze,
                                onPreferenzeCambiate = { revisionePreferenze++ },
                                richiestaNuovo = richiestaNuovo,
                                onRichiestaGestita = { richiestaNuovo = null },
                            )
                        }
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
    richiestaNuovo: TxnKind? = null,
    onRichiestaGestita: () -> Unit = {},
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
    // Dal widget: si apre subito il modulo, oggi, del tipo chiesto. Se un
    // modulo e' gia' aperto resta quello: sostituirlo butterebbe via quello
    // che si stava scrivendo senza chiedere niente.
    LaunchedEffect(richiestaNuovo) {
        val tipo = richiestaNuovo ?: return@LaunchedEffect
        if (editor == null) editor = Editor(null, oggi(), tipo)
        onRichiestaGestita()
    }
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
    // Il calendario del mese: si apre dalla home e ci torna, come la ricerca.
    var calendario by remember { mutableStateOf(false) }
    var periodo by remember {
        mutableStateOf<PeriodSelection>(PeriodSelection.Calendar(preferenze.periodo))
    }
    // Cambiando questo numero le schermate rileggono i dati. Sale da solo a
    // ogni scrittura nel database (LocalVersioneDb), anche quelle della
    // sincronizzazione in sottofondo; `revisioneLocale` resta per i casi che
    // non passano dalle query generate (lo svuotamento, l'uscita).
    var revisioneLocale by remember { mutableIntStateOf(0) }
    val revisione = revisioneLocale + LocalVersioneDb.current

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
                revisioneLocale++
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
            revisioneLocale++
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
            revisioneLocale++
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
            revisioneLocale++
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
                        revisioneLocale++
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
                    onIndietro = { editor = null; revisioneLocale++ },
                    onModifica = { editor = apertura.copy(inModifica = true) },
                    onApriAltro = { editor = Editor(it, apertura.data) },
                )
            }
        }
        return
    }

    if (calendario) {
        SchermataCalendario(
            home = container.home,
            revisione = revisione,
            onIndietro = { calendario = false },
            onApriTransazione = { editor = Editor(it, oggi()) },
        )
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
                revisioneLocale++
                container.autoSync.segnala()
            },
            onAggiungiTag = { txnIds, tagIds ->
                container.transactions.aggiungiTag(txnIds, tagIds).also {
                    revisioneLocale++
                    container.autoSync.segnala()
                }
            },
        )
        return
    }

    var ultimoIndietro by remember { mutableStateOf(0L) }
    // La griglia di "Altro" e' aperta: non e' una Destinazione, e' il menu delle altre.
    var inAltro by remember { mutableStateOf(false) }

    // Il tasto indietro: dal menu chiude il menu, da un'altra sezione torna
    // alla home, dalla home esce dall'app.
    BackHandler(enabled = true) {
        if (drawer.isOpen) {
            scope.launch { drawer.close() }
        } else if (inAltro) {
            inAltro = false; destinazione = Destinazione.HOME
        } else if (destinazione.scheda() == Scheda.ALTRO) {
            // Da una sezione di "Altro" si torna ad "Altro", da dove ci si e' arrivati.
            inAltro = true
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
                    inAltro = false
                    scope.launch { drawer.close() }
                },
            )
        },
    ) {
        val apriMenu: () -> Unit = { scope.launch { drawer.open() } }

        Column(Modifier.fillMaxSize()) {
        // La barra in basso si prende lei lo spazio della barra di sistema: le
        // schermate qui sopra non devono lasciarne un altro.
        Box(Modifier.weight(1f).consumeWindowInsets(WindowInsets.navigationBars)) {
        if (inAltro) SchermataAltro(
            onApriMenu = apriMenu,
            onScegli = { destinazione = it; inAltro = false },
        ) else when (destinazione) {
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
                onCalendario = { calendario = true },
                budget = container.budget,
                onNuovaTransazione = { data, tipo -> editor = Editor(null, data, tipo) },
                onApriTransazione = { editor = Editor(it, oggi()) },
                onRicategorizzate = { revisioneLocale++; container.autoSync.segnala() },
                onAggiungiTag = { txnIds, tagIds ->
                    container.transactions.aggiungiTag(txnIds, tagIds).also {
                        revisioneLocale++
                        container.autoSync.segnala()
                    }
                },
                onEliminaTransazioni = { ids ->
                    ids.forEach { container.transactions.delete(it) }
                    revisioneLocale++
                    container.autoSync.segnala()
                },
                exchangeRates = container.exchangeRates,
                stato = statoHome,
            )

            Destinazione.CONTI -> SchermataConti(
                conti = container.accounts,
                onApriMenu = apriMenu,
                onModificato = { revisioneLocale++; container.autoSync.segnala() },
            )

            Destinazione.CATEGORIE -> SchermataCategorie(
                categorie = container.categories,
                onApriMenu = apriMenu,
                onModificato = { revisioneLocale++; container.autoSync.segnala() },
            )

            Destinazione.TAG -> SchermataTag(
                categorie = container.categories,
                onApriMenu = apriMenu,
                onModificato = { revisioneLocale++; container.autoSync.segnala() },
            )

            Destinazione.CREDITI -> SchermataCrediti(
                crediti = container.claims,
                conti = container.accounts,
                onApriMenu = apriMenu,
                onApriTransazione = { editor = Editor(it, oggi()) },
                onModificato = { revisioneLocale++; container.autoSync.segnala() },
            )

            Destinazione.RICORRENTI -> SchermataRicorrenti(
                container = container,
                onApriMenu = apriMenu,
                onModificato = { revisioneLocale++; container.autoSync.segnala() },
            )

            Destinazione.BUDGET -> SchermataBudget(
                container = container,
                onApriMenu = apriMenu,
                onModificato = { revisioneLocale++; container.autoSync.segnala() },
            )

            Destinazione.EXPORT -> SchermataExport(
                container = container,
                onIndietro = { inAltro = true },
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
                onScartaBloccata = { id -> container.sync.scartaBloccata(id); revisioneLocale++ },
                onSbloccaTutte = { container.sync.sbloccaTutte(); revisioneLocale++ },
                conflitti = conflitti,
                onRisolviConflitto = { id -> container.sync.risolviConflitto(id); revisioneLocale++ },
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
                onVerifica = if (container.sync.configurata) ({ container.sync.verifica() }) else null,
            )

            else -> SchermataInCostruzione(destinazione, apriMenu)
        }
        }
        BarraNavigazione(
            corrente = if (inAltro) Scheda.ALTRO else destinazione.scheda(),
            onScheda = { scheda ->
                when (scheda) {
                    Scheda.ALTRO -> inAltro = true
                    Scheda.HOME -> { inAltro = false; destinazione = Destinazione.HOME }
                    Scheda.GRAFICI -> { inAltro = false; destinazione = Destinazione.GRAFICI }
                    Scheda.CONTI -> { inAltro = false; destinazione = Destinazione.CONTI }
                }
            },
            onNuovo = {
                // Dalla home vale quello che si sta guardando (periodo e sezione);
                // altrove si propone oggi, una spesa.
                editor = if (destinazione == Destinazione.HOME && !inAltro)
                    Editor(null, periodo.suggestedDate(oggi()), statoHome.sezione.tipo)
                else Editor(null, oggi())
            },
        )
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
    val schemaDiSistema = when {
        !coloreDiSistema -> null
        scuro -> dynamicDarkColorScheme(context)
        else -> dynamicLightColorScheme(context)
    }
    TemaBase(
        scuro = scuro,
        seme = coloreDaHex(colore) ?: SEME_PREDEFINITO,
        amoled = tema == Tema.AMOLED,
        schemaDiSistema = schemaDiSistema,
        content = content,
    )
}


