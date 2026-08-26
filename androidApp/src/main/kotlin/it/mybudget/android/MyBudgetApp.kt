package it.mybudget.android

import android.app.Application

class MyBudgetApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Crea il registro al primo avvio, cosi' l'app e' utilizzabile subito
        // anche prima di accedere con Google.
        container.ledgers.currentLedger(System.currentTimeMillis())
    }
}
