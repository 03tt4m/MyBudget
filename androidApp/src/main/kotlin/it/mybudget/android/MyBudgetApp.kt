package it.mybudget.android

import android.app.Application
import it.mybudget.core.notify.NotificationService

class MyBudgetApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Crea il registro al primo avvio, cosi' l'app e' utilizzabile subito
        // anche prima di accedere con Google.
        container.ledgers.currentLedger(System.currentTimeMillis())

        // Il canale va creato comunque, anche senza avvisi accesi: senza, la
        // prima notifica non comparirebbe e non lo direbbe nessuno. Il
        // controllo periodico invece parte solo se serve davvero.
        preparaCanale(this)
        if (NotificationService(container.db, container.ledgerId).settings().any { it.enabled }) {
            AvvisiWorker.accendi(this)
        }
    }
}
