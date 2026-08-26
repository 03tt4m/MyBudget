package it.mybudget.android

import android.app.Application
import it.mybudget.core.db.DriverFactory
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.db.openDatabase
import it.mybudget.core.setup.Bootstrap

class MyBudgetApp : Application() {

    lateinit var db: MyBudgetDb
        private set

    override fun onCreate() {
        super.onCreate()
        db = openDatabase(DriverFactory(this))

        // Registro locale provvisorio. Alla prima autenticazione con Google
        // prendera' il posto di questo un registro legato all'account, e i
        // dati inseriti nel frattempo ci verranno spostati sopra.
        Bootstrap(db).createLedgerIfMissing(
            ledgerId = LOCAL_LEDGER_ID,
            name = "Personale",
            ownerUid = "local",
            now = System.currentTimeMillis(),
        )
    }

    companion object {
        const val LOCAL_LEDGER_ID = "local"
    }
}
