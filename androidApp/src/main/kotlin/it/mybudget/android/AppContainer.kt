package it.mybudget.android

import it.mybudget.core.category.PianoCategorieService
import android.content.Context
import it.mybudget.core.account.AccountService
import it.mybudget.core.budget.BudgetService
import it.mybudget.core.category.CategoryService
import it.mybudget.core.claim.ClaimService
import it.mybudget.core.auth.AndroidGoogleSignIn
import it.mybudget.core.auth.AuthRepository
import it.mybudget.core.auth.PrefsSessionStore
import it.mybudget.core.auth.createAuthRepository
import it.mybudget.core.config.AppConfig
import it.mybudget.core.currency.ExchangeRateService
import it.mybudget.core.db.DriverFactory
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.home.HomeRepository
import it.mybudget.core.net.createHttpClient
import it.mybudget.core.notify.NotificationService
import it.mybudget.core.recurrence.RecurrenceService
import it.mybudget.core.search.SearchService
import it.mybudget.core.sync.CoordinatoreSync
import it.mybudget.core.sync.SyncFactory
import it.mybudget.core.sync.SyncReport
import it.mybudget.core.txn.SuggestionService
import it.mybudget.core.txn.TransactionService
import it.mybudget.core.setup.LedgerService
import it.mybudget.core.setup.ResetService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Le dipendenze dell'applicazione, costruite una volta sola.
 *
 * Niente libreria di iniezione: gli oggetti da tenere insieme sono cinque, e
 * un contenitore scritto a mano si legge in trenta secondi.
 */
class AppContainer(private val context: Context) {

    // Lo stesso file di sempre (`mybudget.db`): openDatabase non si usa solo
    // perche' qui serve anche il driver, per ascoltarne le scritture.
    private val driver = DriverFactory(context).create(null)
    val db: MyBudgetDb = MyBudgetDb(driver)

    /** Sale a ogni scrittura, anche quelle della sincronizzazione in sottofondo. */
    val modifiche = it.mybudget.core.db.Modifiche(driver)

    val ledgers = LedgerService(db)

    val auth: AuthRepository = createAuthRepository(
        store = PrefsSessionStore(context),
        now = System::currentTimeMillis,
    )

    val googleSignIn = AndroidGoogleSignIn(
        context = context,
        serverClientId = AppConfig.GOOGLE_WEB_CLIENT_ID,
    )

    /** Il registro su cui si sta lavorando, creato al primo avvio. */
    val ledgerId: String by lazy { db.ledgerQueries.selectLedgers().executeAsList().firstOrNull()?.id ?: ledgers.currentLedger(System.currentTimeMillis()).id }

    val exchangeRates: ExchangeRateService by lazy { ExchangeRateService(db, createHttpClient()) }
    val accounts: AccountService by lazy { AccountService(db, ledgerId, exchangeRates = exchangeRates) }
    val budget: BudgetService by lazy { BudgetService(db, ledgerId) }
    val categories: CategoryService by lazy { CategoryService(db, ledgerId) }
    val piani: PianoCategorieService by lazy { PianoCategorieService(db, ledgerId) }
    val claims: ClaimService by lazy { ClaimService(db, ledgerId) }
    val home: HomeRepository by lazy { HomeRepository(db, ledgerId) }
    val transactions: TransactionService by lazy { TransactionService(db, ledgerId) }
    val suggestions: SuggestionService by lazy { SuggestionService(db, ledgerId) }
    val modelli: it.mybudget.core.txn.TemplateService by lazy { it.mybudget.core.txn.TemplateService(db, ledgerId) }
    val avvisi: NotificationService by lazy { NotificationService(db, ledgerId) }
    val recurrences: RecurrenceService by lazy { RecurrenceService(db, ledgerId) }
    val search: SearchService by lazy { SearchService(db, ledgerId) }
    val sync: SyncFactory by lazy { SyncFactory(db, auth, piattaforma = "android") }
    val backup: it.mybudget.core.export.BackupService by lazy { it.mybudget.core.export.BackupService(db, ledgerId) }
    val stats: it.mybudget.core.stats.StatsService by lazy { it.mybudget.core.stats.StatsService(db, ledgerId) }

    private val scopeSync = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * L'unico punto da cui parte una sincronizzazione: pulsante, scritture,
     * lavoro periodico e chiusura passano tutti da qui, un giro alla volta.
     * Vive nello scope dell'app, non in quello di una schermata.
     */
    val coordinatoreSync: CoordinatoreSync by lazy {
        val preferenze = Preferenze(context)
        CoordinatoreSync(
            scope = scopeSync,
            ultimaRiuscita = preferenze.ultimaSyncRiuscita,
            ricordaRiuscita = { preferenze.ultimaSyncRiuscita = it },
        ) { forza ->
            if (!sync.configurata) SyncReport(errore = "Accedi con Google per sincronizzare.")
            else sync.sincronizza(
                deviceId = preferenze.idDispositivo,
                etichetta = android.os.Build.MODEL,
                forzaLocaleComeBase = forza,
            ).also { preferenze.ultimoGiro = System.currentTimeMillis() }
        }
    }

    /**
     * Chiamato dopo ogni salvataggio che conta - un movimento, un conto, una
     * categoria - per far partire da sola la sincronizzazione poco dopo,
     * invece di aspettare il pulsante o il lavoro periodico.
     */
    fun dopoScrittura() {
        if (Preferenze(context).syncDopoOgniOperazione && sync.configurata) coordinatoreSync.segnala()
    }

    /**
     * Svuotare tutto e ripartire.
     *
     * Non e' `by lazy` come gli altri: gli altri si tengono l'identificatore
     * del registro dal momento in cui nascono, e va bene perche' quello non
     * cambia. Questo invece lo rilegge ogni volta, ed e' l'unico che deve
     * poterlo fare - e' il servizio che il registro lo ricrea.
     */
    val reset: ResetService get() = ResetService(db)
}
