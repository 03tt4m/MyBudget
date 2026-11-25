package it.mybudget.android

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import it.mybudget.core.home.oggi
import it.mybudget.core.notify.NotificationService
import java.util.Calendar
import java.util.concurrent.TimeUnit

/**
 * Gli avvisi sul telefono.
 *
 * Il lavoro vero - "c'e' qualcosa da dire adesso?" - sta nel core, dove si puo'
 * mettere sotto test. Qui resta il mestiere di Android: svegliarsi ogni tanto,
 * chiedere, e disegnare quello che esce.
 *
 * Il controllo gira **ogni ora** e non a orari fissi. Gli avvisi hanno ore
 * diverse e cadenze diverse, e un risveglio per ognuno vorrebbe dire dieci
 * lavori periodici da tenere allineati alle impostazioni; uno solo che chiede
 * "cosa c'e'?" fa la stessa cosa con un decimo delle parti mobili. A non
 * ripetersi ci pensa il core, che si ricorda quando ha gia' parlato.
 */
class AvvisiWorker(
    context: Context,
    parametri: WorkerParameters,
) : Worker(context, parametri) {

    override fun doWork(): Result {
        controllaAvvisi(applicationContext)
        return Result.success()
    }

    companion object {
        private const val LAVORO = "avvisi"

        /**
         * Accende il controllo periodico, o lo lascia dov'e' se gia' c'era.
         *
         * `KEEP` e non `UPDATE`: riprogrammarlo a ogni avvio farebbe ripartire
         * il conto dell'ora da capo tutte le volte, e su un telefono che si
         * apre dieci volte al giorno il controllo non girerebbe mai.
         */
        fun accendi(context: Context) {
            val richiesta = PeriodicWorkRequestBuilder<AvvisiWorker>(1, TimeUnit.HOURS)
                .setConstraints(
                    // Niente rete e niente batteria carica: sono domande al
                    // database di questo telefono, e devono poter arrivare
                    // anche in aereo con il venti per cento.
                    Constraints.Builder().build()
                )
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                LAVORO, ExistingPeriodicWorkPolicy.KEEP, richiesta,
            )
        }

        fun spegni(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(LAVORO)
            annullaSveglia(context)
        }
    }
}

private const val CANALE = "mybudget.avvisi"

/**
 * Il canale delle notifiche.
 *
 * Uno solo e non dieci: su Android il canale e' quello che l'utente puo'
 * silenziare dalle impostazioni di sistema, e dieci canali vorrebbero dire
 * dieci posti in cui la stessa scelta si puo' contraddire con quella fatta
 * dentro l'app.
 */
fun preparaCanale(context: Context) {
    val canale = NotificationChannel(
        CANALE,
        "Promemoria",
        NotificationManager.IMPORTANCE_DEFAULT,
    ).apply {
        description = "Gli avvisi che hai acceso nelle impostazioni di MyBudget."
    }
    context.getSystemService(NotificationManager::class.java)
        ?.createNotificationChannel(canale)
}

/** Se il sistema ci lascia parlare: le notifiche sono un permesso da chiedere. */
fun puoAvvisare(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED

/**
 * Il controllo vero e proprio: chiede al database cosa c'e' da dire adesso, lo
 * mostra, e programma la sveglia per il prossimo orario. Lo chiamano il
 * lavoro orario e la sveglia.
 */
fun controllaAvvisi(context: Context) {
    val app = context.applicationContext as? MyBudgetApp ?: return
    val preferenze = Preferenze(context)
    if (!preferenze.notificheAttive) return
    val container = app.container
    val avvisi = NotificationService(container.db, container.ledgerId)

    val adesso = Calendar.getInstance()
    val minuti = adesso.get(Calendar.HOUR_OF_DAY) * 60 + adesso.get(Calendar.MINUTE)

    avvisi.due(oggi(), minuti).forEach { avviso ->
        // L'identificatore si ricava dal codice e non dalla posizione
        // nell'elenco: aggiungendo un avviso in mezzo, con la posizione
        // tutti quelli sotto cambierebbero numero, e una notifica gia' in
        // barra verrebbe sostituita da un avviso che parla d'altro.
        val id = avviso.kind.code.hashCode()
        val testo = if (preferenze.nascondiImporti) senzaImporti(avviso.text) else avviso.text

        // Si segna solo quello che e' uscito davvero. Senza il permesso la
        // notifica non compare, e segnarla lo stesso vorrebbe dire non
        // vederla mai piu' nemmeno dopo aver dato il permesso.
        if (mostra(context, id, avviso.title, testo)) {
            avvisi.markFired(avviso.kind)
        }
    }
    programmaSveglia(context)
}

/**
 * Mette lavoro periodico e sveglia d'accordo con preferenze e impostazioni:
 * accesi se c'e' almeno un avviso acceso, spenti altrimenti. L'unico punto da
 * chiamare dopo un cambio, cosi' avvio e impostazioni non decidono ognuno a
 * modo suo.
 */
fun riprogrammaAvvisi(context: Context) {
    val app = context.applicationContext as? MyBudgetApp ?: return
    val accesi = Preferenze(context).notificheAttive &&
        NotificationService(app.container.db, app.container.ledgerId).settings().any { it.enabled }
    if (accesi) {
        AvvisiWorker.accendi(context)
        programmaSveglia(context)
    } else {
        AvvisiWorker.spegni(context)
    }
}

/** Gli importi ("1.234,56 €") diventano "••• €", per chi guarda il telefono da sopra la spalla. */
internal fun senzaImporti(testo: String): String =
    testo.replace(Regex("-?[0-9][0-9.]*(,[0-9]+)? ?€"), "••• €")

/**
 * Il lavoro orario da solo fa slittare un avviso delle 21:00 fino alle 21:59.
 * La sveglia scatta al minuto del prossimo avviso acceso: esatta se il sistema
 * lo permette, altrimenti "appena possibile" anche col telefono a riposo, che
 * vuol dire pochi minuti.
 */
fun programmaSveglia(context: Context) {
    val app = context.applicationContext as? MyBudgetApp ?: return
    val gestore = context.getSystemService(AlarmManager::class.java) ?: return
    if (!Preferenze(context).notificheAttive) { annullaSveglia(context); return }
    val orari = NotificationService(app.container.db, app.container.ledgerId).settings()
        .filter { it.enabled && it.kind.pronto }
        .map { it.timeOfDay }
        .distinct()
    if (orari.isEmpty()) { annullaSveglia(context); return }

    val adesso = Calendar.getInstance()
    val prossimo = orari.minOf { minuti ->
        (adesso.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, minuti / 60)
            set(Calendar.MINUTE, minuti % 60)
            set(Calendar.SECOND, 5)
            set(Calendar.MILLISECOND, 0)
            if (!after(adesso)) add(Calendar.DAY_OF_YEAR, 1)
        }.timeInMillis
    }

    val intento = intentoSveglia(context)
    if (gestore.canScheduleExactAlarms()) {
        gestore.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, prossimo, intento)
    } else {
        gestore.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, prossimo, intento)
    }
}

fun annullaSveglia(context: Context) {
    context.getSystemService(AlarmManager::class.java)?.cancel(intentoSveglia(context))
}

/** Se il sistema concede la sveglia al minuto esatto. */
fun svegliaEsatta(context: Context): Boolean =
    context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() == true

private fun intentoSveglia(context: Context): PendingIntent = PendingIntent.getBroadcast(
    context, 0, Intent(context, SvegliaAvvisi::class.java),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
)

/** Riceve la sveglia e fa il controllo fuori dal thread principale. */
class SvegliaAvvisi : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val inAttesa = goAsync()
        Thread {
            try { controllaAvvisi(context) } finally { inAttesa.finish() }
        }.start()
    }
}

/** La notifica di prova: dice se permesso e canale sono a posto. */
fun notificaDiProva(context: Context): Boolean =
    mostra(context, 4242, "Notifica di prova", "Se leggi questo, gli avvisi di MyBudget arrivano.")

/** @return se la notifica e' uscita davvero. */
private fun mostra(context: Context, id: Int, titolo: String, testo: String): Boolean {
    if (!puoAvvisare(context)) return false

    val apri = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE,
    )

    val notifica = NotificationCompat.Builder(context, CANALE)
        .setSmallIcon(android.R.drawable.ic_dialog_info)
        .setContentTitle(titolo)
        .setContentText(testo)
        // Il testo lungo va aperto per intero: un avviso troncato a meta' fa
        // aprire l'app per scoprire cosa diceva, che e' il contrario di quello
        // per cui esiste.
        .setStyle(NotificationCompat.BigTextStyle().bigText(testo))
        .setContentIntent(apri)
        .setAutoCancel(true)
        .build()

    NotificationManagerCompat.from(context).notify(id, notifica)
    return true
}
