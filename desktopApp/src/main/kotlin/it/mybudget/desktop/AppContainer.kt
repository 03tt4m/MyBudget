package it.mybudget.desktop

import it.mybudget.core.auth.AuthRepository
import it.mybudget.core.auth.DesktopGoogleSignIn
import it.mybudget.core.auth.FileSessionStore
import it.mybudget.core.auth.createAuthRepository
import it.mybudget.core.config.AppConfig
import it.mybudget.core.db.DriverFactory
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.db.openDatabase
import it.mybudget.core.setup.LedgerService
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

    val ledgerId: String get() = ledgers.currentLedger(System.currentTimeMillis()).id

    companion object {
        fun dataDir(): File {
            val base = System.getenv("LOCALAPPDATA") ?: System.getProperty("user.home")
            return File(base, "MyBudget").apply { mkdirs() }
        }

        fun databasePath(): String = File(dataDir(), "mybudget.db").absolutePath
    }
}
