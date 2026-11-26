package it.mybudget.next

import it.mybudget.core.account.AccountService
import it.mybudget.core.auth.AuthRepository
import it.mybudget.core.auth.DesktopGoogleSignIn
import it.mybudget.core.auth.FileSessionStore
import it.mybudget.core.auth.SessionStore
import it.mybudget.core.auth.createAuthRepository
import it.mybudget.core.budget.BudgetService
import it.mybudget.core.category.CategoryService
import it.mybudget.core.claim.ClaimService
import it.mybudget.core.config.AppConfig
import it.mybudget.core.currency.ExchangeRateService
import it.mybudget.core.db.DriverFactory
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.db.openDatabase
import it.mybudget.core.export.BackupService
import it.mybudget.core.export.ExportService
import it.mybudget.core.home.HomeRepository
import it.mybudget.core.net.createHttpClient
import it.mybudget.core.recurrence.RecurrenceService
import it.mybudget.core.search.SearchService
import it.mybudget.core.setup.LedgerService
import it.mybudget.core.stats.StatsService
import it.mybudget.core.sync.CoordinatoreSync
import it.mybudget.core.sync.SyncFactory
import it.mybudget.core.sync.SyncReport
import it.mybudget.core.txn.SuggestionService
import it.mybudget.core.txn.TransactionService
import it.mybudget.next.dati.LedgerStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

/**
 * Le dipendenze della nuova app.
 *
 * Il database è lo stesso della vecchia (`%LOCALAPPDATA%\MyBudget`): finché le
 * due convivono si apre lo stesso registro. Per provare su una copia basta
 * `MYBUDGET_DB` col percorso del file.
 *
 * @param sessione dove resta l'accesso con Google. Nei test è in memoria: la
 *   prova non deve mai toccare la sessione vera di chi la lancia.
 * @param cartellaDati dove stanno preferenze, snapshot e identificativo del
 *   dispositivo.
 */
class Contenitore(
    percorso: String = percorsoDatabase(),
    sessione: SessionStore = FileSessionStore.default(),
    val cartellaDati: File = dataDir(),
) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val db: MyBudgetDb = openDatabase(DriverFactory(), percorso)

    val ledgers = LedgerService(db)

    val ledgerId: String = db.ledgerQueries.selectLedgers().executeAsList().firstOrNull()?.id
        ?: ledgers.currentLedger(System.currentTimeMillis()).id

    // ------------------------------------------------------------- servizi

    val tassi = ExchangeRateService(db, createHttpClient())
    val conti = AccountService(db, ledgerId, exchangeRates = tassi)
    val categorie = CategoryService(db, ledgerId)
    val transazioni = TransactionService(db, ledgerId)
    val claims = ClaimService(db, ledgerId)
    val piani = it.mybudget.core.category.PianoCategorieService(db, ledgerId)
    val suggerimenti = SuggestionService(db, ledgerId)

    val home: HomeRepository by lazy { HomeRepository(db, ledgerId) }
    val esportazione: ExportService by lazy { ExportService(db, ledgerId) }
    val backup: BackupService by lazy { BackupService(db, ledgerId) }
    val statistiche: StatsService by lazy { StatsService(db, ledgerId) }
    val budget: BudgetService by lazy { BudgetService(db, ledgerId) }
    val ricerca: SearchService by lazy { SearchService(db, ledgerId) }

    /** Windows Hello, per il blocco all'apertura. */
    val verificaIdentita: it.mybudget.next.sicurezza.VerificaIdentita by lazy { it.mybudget.next.sicurezza.WindowsHello() }
    val ricorrenze: RecurrenceService by lazy { RecurrenceService(db, ledgerId) }
    val modelli: it.mybudget.core.txn.TemplateService by lazy { it.mybudget.core.txn.TemplateService(db, ledgerId) }

    // ---------------------------------------------------- accesso e sincronizzazione

    val auth: AuthRepository = createAuthRepository(store = sessione, now = System::currentTimeMillis).also { it.restore() }

    val googleSignIn = DesktopGoogleSignIn(
        clientId = AppConfig.GOOGLE_DESKTOP_CLIENT_ID,
        clientSecret = AppConfig.GOOGLE_DESKTOP_CLIENT_SECRET,
    )

    val sync: SyncFactory by lazy { SyncFactory(db, auth, piattaforma = "windows") }

    /**
     * Come si chiama questo computer per la sincronizzazione: in un file accanto
     * al database e non generato a ogni avvio, altrimenti ogni apertura
     * riempirebbe l'elenco dei dispositivi di fantasmi tutti uguali.
     */
    val idDispositivo: String by lazy {
        val file = File(cartellaDati, "dispositivo.txt")
        val salvato = if (file.isFile) file.readText().trim() else ""
        if (salvato.isNotBlank()) salvato
        else it.mybudget.core.Ids.new().also { nuovo -> file.writeText(nuovo) }
    }

    val etichettaDispositivo: String get() = System.getenv("COMPUTERNAME") ?: "Windows"

    private val scopeSync = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Dove si ricorda l'ora dell'ultimo giro riuscito, per l'indicatore. */
    private val fileUltimaSync get() = File(cartellaDati, "ultima-sincronizzazione.txt")

    /**
     * L'unico punto da cui parte una sincronizzazione: pulsante, scritture,
     * accesso e chiusura passano tutti da qui, un giro alla volta. Finito il
     * giro il registro si rilegge, perché qualcosa può essere arrivato dal server.
     */
    val coordinatoreSync: CoordinatoreSync by lazy {
        CoordinatoreSync(
            scope = scopeSync,
            ultimaRiuscita = runCatching { fileUltimaSync.readText().trim().toLong() }.getOrNull(),
            ricordaRiuscita = { runCatching { fileUltimaSync.writeText(it.toString()) } },
            dopoOgniGiro = { store.invalida(daScrittura = false) },
        ) { forza ->
            if (!sync.configurata) SyncReport(errore = "Accedi con Google per sincronizzare.")
            else sync.sincronizza(deviceId = idDispositivo, etichetta = etichettaDispositivo, forzaLocaleComeBase = forza)
        }
    }

    // --------------------------------------------------------------- store

    val store: LedgerStore = LedgerStore(db, ledgerId, scope, conti = conti, tassi = tassi).also { store ->
        // Ogni scrittura dell'utente avvisa la sincronizzazione automatica.
        store.dopoScrittura = { if (sync.configurata) coordinatoreSync.segnala() }
        // I tassi si scaricano una volta, dopo che la prima schermata è già su.
        scope.launch { runCatching { store.aggiornaTassi() } }
    }

    /**
     * Una copia di sicurezza su disco (le ultime cinque), da fare prima di
     * uscire: se qualcosa va storto alla prossima apertura c'è da dove ripartire.
     */
    fun salvaSnapshot() {
        try {
            val cartella = File(cartellaDati, "snapshots").apply { mkdirs() }
            val sdf = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.getDefault())
            File(cartella, "snapshot_${sdf.format(java.util.Date())}.json").writeText(backup.generaBackup())
            cartella.listFiles { _, nome -> nome.startsWith("snapshot_") && nome.endsWith(".json") }
                ?.sortedByDescending { it.lastModified() }
                ?.drop(5)
                ?.forEach { it.delete() }
        } catch (_: Exception) {
            // Una copia di sicurezza che fallisce non deve impedire di uscire.
        }
    }

    companion object {
        fun dataDir(): File {
            val base = System.getenv("LOCALAPPDATA") ?: System.getProperty("user.home")
            return File(base, "MyBudget").apply { mkdirs() }
        }

        fun percorsoDatabase(): String =
            System.getenv("MYBUDGET_DB")?.takeIf { it.isNotBlank() }
                ?: File(dataDir(), "mybudget.db").absolutePath
    }
}
