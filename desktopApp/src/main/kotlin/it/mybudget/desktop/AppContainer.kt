package it.mybudget.desktop

import it.mybudget.core.account.AccountService
import it.mybudget.core.auth.AuthRepository
import it.mybudget.core.auth.DesktopGoogleSignIn
import it.mybudget.core.auth.FileSessionStore
import it.mybudget.core.auth.createAuthRepository
import it.mybudget.core.budget.BudgetService
import it.mybudget.core.category.CategoryService
import it.mybudget.core.claim.ClaimService
import it.mybudget.core.config.AppConfig
import it.mybudget.core.currency.ExchangeRateService
import it.mybudget.core.db.DriverFactory
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.db.openDatabase
import it.mybudget.core.export.ExportService
import it.mybudget.core.home.HomeRepository
import it.mybudget.core.net.createHttpClient
import it.mybudget.core.setup.LedgerService
import it.mybudget.core.sync.AutoSyncTrigger
import it.mybudget.core.sync.SyncFactory
import it.mybudget.core.sync.SyncReport
import it.mybudget.core.txn.SuggestionService
import it.mybudget.core.txn.TransactionService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File

/**
 * Le dipendenze dell'applicazione Windows.
 *
 * Database e sessione stanno nella cartella dati dell'utente e non accanto
 * all'eseguibile: un aggiornamento dell'applicazione non deve poter toccare
 * cinque anni di movimenti.
 */
class AppContainer {

    val db: MyBudgetDb = openDatabase(DriverFactory(), databasePath())

    val ledgers = LedgerService(db)

    val auth: AuthRepository = createAuthRepository(
        store = FileSessionStore.default(),
        now = System::currentTimeMillis,
    )

    val googleSignIn = DesktopGoogleSignIn(
        clientId = AppConfig.GOOGLE_DESKTOP_CLIENT_ID,
        clientSecret = AppConfig.GOOGLE_DESKTOP_CLIENT_SECRET,
    )

    val ledgerId: String by lazy { db.ledgerQueries.selectLedgers().executeAsList().firstOrNull()?.id ?: ledgers.currentLedger(System.currentTimeMillis()).id }

    val sync: SyncFactory by lazy { SyncFactory(db, auth, piattaforma = "windows") }

    val exchangeRates: ExchangeRateService by lazy { ExchangeRateService(db, createHttpClient()) }

    val accounts: AccountService by lazy { AccountService(db, ledgerId, exchangeRates = exchangeRates) }
    val categories: CategoryService by lazy { CategoryService(db, ledgerId) }
    val claims: ClaimService by lazy { ClaimService(db, ledgerId) }
    val transactions: TransactionService by lazy { TransactionService(db, ledgerId) }
    val suggestions: SuggestionService by lazy { SuggestionService(db, ledgerId) }
    val home: HomeRepository by lazy { HomeRepository(db, ledgerId) }
    val export: ExportService by lazy { ExportService(db, ledgerId) }
    val backup: it.mybudget.core.export.BackupService by lazy { it.mybudget.core.export.BackupService(db, ledgerId) }
    val stats: it.mybudget.core.stats.StatsService by lazy { it.mybudget.core.stats.StatsService(db, ledgerId, exchangeRates) }
    val budget: BudgetService by lazy { BudgetService(db, ledgerId) }
    val search: it.mybudget.core.search.SearchService by lazy { it.mybudget.core.search.SearchService(db, ledgerId) }
    val recurrences: it.mybudget.core.recurrence.RecurrenceService by lazy { it.mybudget.core.recurrence.RecurrenceService(db, ledgerId) }

    /**
     * Come si chiama questo computer per la sincronizzazione.
     *
     * In un file accanto al database e non generato a ogni avvio: serve a
     * distinguere il computer dal telefono quando due totali non tornano, e un
     * identificatore nuovo a ogni apertura riempirebbe l'elenco dei dispositivi
     * di fantasmi tutti uguali.
     */
    val idDispositivo: String by lazy {
        val file = File(dataDir(), "dispositivo.txt")
        val salvato = if (file.isFile) file.readText().trim() else ""
        if (salvato.isNotBlank()) salvato
        else it.mybudget.core.Ids.new().also { file.writeText(it) }
    }

    private val scopeSync = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val reportSyncFlow = kotlinx.coroutines.flow.MutableStateFlow<SyncReport?>(null)

    /**
     * Chiamato dopo ogni salvataggio che conta, per far partire da sola la
     * sincronizzazione poco dopo invece di aspettare il pulsante - lo stesso
     * meccanismo di Android, vedi `AutoSyncTrigger` nel core.
     */
    val autoSync: AutoSyncTrigger by lazy {
        AutoSyncTrigger(
            scope = scopeSync,
            onCompletato = { report -> reportSyncFlow.value = report },
        ) {
            if (sync.configurata) {
                sync.sincronizza(deviceId = idDispositivo, etichetta = System.getenv("COMPUTERNAME") ?: "Windows")
            } else SyncReport()
        }
    }

    companion object {
        fun dataDir(): File {
            val base = System.getenv("LOCALAPPDATA") ?: System.getProperty("user.home")
            return File(base, "MyBudget").apply { mkdirs() }
        }

        fun databasePath(): String = File(dataDir(), "mybudget.db").absolutePath
    }
}
