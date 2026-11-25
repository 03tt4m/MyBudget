package it.mybudget.android

import android.app.Activity
import android.app.Application
import android.os.Bundle
import it.mybudget.core.home.oggi
import it.mybudget.core.notify.NotificationService
import it.mybudget.core.recurrence.RecurrenceService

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
        // I pagamenti che si scrivono da soli: si recuperano all'avvio, con
        // l'arretrato. Un affitto saltato perche' l'app era chiusa il 5 non e'
        // un affitto che non si paga.
        RecurrenceService(container.db, container.ledgerId).runDue(oggi())

        preparaCanale(this)
        if (Preferenze(this).notificheAttive &&
            NotificationService(container.db, container.ledgerId).settings().any { it.enabled }
        ) {
            AvvisiWorker.accendi(this)
            programmaSveglia(this)
        }

        // Il giro periodico si riprogramma a ogni avvio invece di fidarsi che
        // sia rimasto: WorkManager tiene i suoi lavori in un database suo, e un
        // aggiornamento dell'app o una pulizia del sistema possono averlo
        // svuotato. Riprogrammare un lavoro identico non fa partire niente,
        // scoprirlo mancante tre settimane dopo si'.
        SyncWorker.programma(this, Preferenze(this))

        registerActivityLifecycleCallbacks(QuandoVaInSecondoPiano(this))
    }
}

/**
 * Si accorge di quando l'app **intera** va in secondo piano.
 *
 * Si conta a mano invece di usare `ProcessLifecycleOwner` per non tirarsi
 * dietro `lifecycle-process`: su questo progetto ogni dipendenza nuova e' una
 * prima compilazione che su una macchina senza rete non parte, e la cosa da
 * sapere qui e' una sola - quante schermate sono in piedi.
 *
 * **La rotazione non e' una chiusura**, ed e' la trappola di questo conteggio:
 * girando il telefono l'activity viene distrutta e ricreata, il contatore passa
 * da uno a zero e risale, e senza accorgersene si sincronizzerebbe a ogni
 * rotazione dello schermo. `isChangingConfigurations` e' quello che distingue
 * "sta per tornare" da "se n'e' andato".
 */
private class QuandoVaInSecondoPiano(
    private val app: MyBudgetApp,
) : Application.ActivityLifecycleCallbacks {

    private var inPiedi = 0

    override fun onActivityStarted(activity: Activity) {
        inPiedi++
    }

    override fun onActivityStopped(activity: Activity) {
        inPiedi--
        if (inPiedi <= 0 && !activity.isChangingConfigurations) {
            SyncWorker.allaChiusura(app, Preferenze(app))
        }
    }

    override fun onActivityCreated(activity: Activity, stato: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, stato: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
