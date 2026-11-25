package it.mybudget.android

import it.mybudget.ui.*

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import it.mybudget.core.sync.SyncReport
import java.util.concurrent.TimeUnit

/**
 * La sincronizzazione che parte da sola.
 *
 * Tre momenti: **alla chiusura** dell'app, che e' quello che conta - si e'
 * appena finito di segnare, quindi c'e' davvero qualcosa da mandare -
 * all'apertura, e a intervalli regolari.
 *
 * "Dopo ogni salvataggio" resta fuori, ed e' la stessa idea fatta male:
 * segnando otto spese di seguito, come si fa la sera recuperando la giornata,
 * sarebbero otto giri di rete uno dietro l'altro per portare via quello che il
 * nono avrebbe portato tutto insieme. La chiusura e' lo stesso momento, ma una
 * volta sola.
 *
 * **Un giro automatico non fa domande.** Se il registro di questo telefono non
 * e' quello dell'account - due archivi che andrebbero uniti - il motore si
 * ferma e lo dice, ma qui non c'e' nessuno che legga: l'esito si scrive nelle
 * preferenze e lo si racconta nelle impostazioni la prossima volta che ci si
 * entra. E' anche la ragione per cui la cadenza parte da "Mai": la
 * sincronizzazione si accende dopo averla vista funzionare almeno una volta a
 * mano.
 */
class SyncWorker(
    context: Context,
    parametri: WorkerParameters,
) : CoroutineWorker(context, parametri) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? MyBudgetApp ?: return Result.success()
        val preferenze = Preferenze(applicationContext)
        val allaChiusura = inputData.getBoolean(PERCHE_CHIUSURA, false)
        val chiestoAMano = inputData.getBoolean(PERCHE_A_MANO, false)

        // La ragione puo' essere stata spenta mentre il lavoro era in coda:
        // spegnere annulla quello periodico, ma uno gia' partito arriva fin
        // qui lo stesso, e un giro di rete non chiesto e' esattamente cio' che
        // si e' appena chiesto di non fare.
        val chiesto = when {
            chiestoAMano -> true
            allaChiusura -> preferenze.syncAllaChiusura
            else -> preferenze.cadenzaSync.attiva
        }
        if (!chiesto) return Result.success()
        if (!app.container.sync.configurata) return Result.success()

        // Il freno. Chi apre e chiude l'app dieci volte in un quarto d'ora ha
        // fatto una cosa sola: dieci giri per portarla via sono nove sprecati,
        // e nove volte due scritture di servizio che non portano niente.
        // Chi preme il pulsante invece lo vuole adesso.
        val adesso = System.currentTimeMillis()
        if (!chiestoAMano && adesso - preferenze.ultimoGiro < MINIMO_FRA_I_GIRI) return Result.success()

        // Dal coordinatore: se un giro e' gia' in corso nell'app si aspetta
        // quello, invece di farne partire un secondo sullo stesso database.
        val esito = app.container.coordinatoreSync.sincronizza()
        preferenze.esitoSyncAutomatica = EsitoSyncAutomatica(
            quando = System.currentTimeMillis(),
            riuscita = esito.riuscita,
            racconto = racconta(esito),
        )

        // Ritorna success per evitare loop di retry rapidi in background;
        // il prossimo controllo avverrà alla cadenza programmata o alla chiusura/apertura.
        return Result.success()
    }

    companion object {
        private const val LAVORO = "sincronizzazione"
        private const val LAVORO_CHIUSURA = "sincronizzazione-chiusura"
        private const val PERCHE_CHIUSURA = "alla_chiusura"
        private const val PERCHE_A_MANO = "a_mano"
        private const val LAVORO_ORA = "sincronizzazione-ora"

        /** Cinque minuti: sotto, due giri di seguito non hanno niente di nuovo da dirsi. */
        private const val MINIMO_FRA_I_GIRI = 5 * 60 * 1000L

        /**
         * Programma il giro periodico, o lo spegne se la cadenza dice mai.
         *
         * `UPDATE` e non `KEEP`, al contrario degli avvisi: qui la cadenza la
         * sceglie l'utente, e con `KEEP` passare da un giorno a un'ora non
         * cambierebbe niente finche' il lavoro vecchio resta in coda - cioe'
         * fino al giorno dopo, che e' esattamente la cosa che si voleva
         * cambiare.
         */
        fun programma(context: Context, preferenze: Preferenze) {
            val cadenza = preferenze.cadenzaSync
            if (!cadenza.attiva) {
                spegni(context)
                return
            }

            val richiesta = PeriodicWorkRequestBuilder<SyncWorker>(
                cadenza.ore.toLong(), TimeUnit.HOURS,
            ).setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(
                        if (preferenze.syncSoloWifi) NetworkType.UNMETERED
                        else NetworkType.CONNECTED
                    )
                    .build()
            ).build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                LAVORO, ExistingPeriodicWorkPolicy.UPDATE, richiesta,
            )
        }

        fun spegni(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(LAVORO)
        }

        /**
         * Un giro solo, adesso che l'app e' andata in secondo piano.
         *
         * Un lavoro di sistema e non una coroutine lanciata mentre l'app si
         * chiude: da quel momento il processo puo' essere terminato in
         * qualunque istante, e una sincronizzazione interrotta a meta' avrebbe
         * spedito una parte dei movimenti e non l'altra senza dirlo a nessuno.
         * Cosi' invece il giro parte quando c'e' rete e finisce anche con
         * l'app chiusa da un pezzo.
         *
         * `REPLACE` e non `KEEP`: se ce n'e' gia' uno in coda dalla chiusura di
         * cinque minuti fa vale quello nuovo, che vedra' anche le spese
         * segnate nel frattempo. Il freno vero sono i cinque minuti dentro il
         * lavoro, non la coda.
         */
        fun allaChiusura(context: Context, preferenze: Preferenze) {
            if (!preferenze.syncAllaChiusura) return

            val richiesta = OneTimeWorkRequestBuilder<SyncWorker>()
                .setInputData(workDataOf(PERCHE_CHIUSURA to true))
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(
                            if (preferenze.syncSoloWifi) NetworkType.UNMETERED
                            else NetworkType.CONNECTED
                        )
                        .build()
                )
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                LAVORO_CHIUSURA, ExistingWorkPolicy.REPLACE, richiesta,
            )
        }

        /**
         * Un giro adesso, chiesto con il pulsante o all'apertura.
         *
         * Un lavoro di sistema e non una coroutine della schermata: se l'app
         * si chiude a meta' giro, il giro continua finche' non ha finito.
         * Accelerato, cosi' parte subito; `KEEP` perche' due tocchi di fila
         * sono una richiesta sola.
         */
        fun adesso(context: Context) {
            val richiesta = OneTimeWorkRequestBuilder<SyncWorker>()
                .setInputData(workDataOf(PERCHE_A_MANO to true))
                .setExpedited(androidx.work.OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(LAVORO_ORA, ExistingWorkPolicy.KEEP, richiesta)
        }

        /**
         * Com'e' andata, in una riga da leggere giorni dopo.
         *
         * Si scrive qui e non nella schermata perche' il momento in cui lo si
         * sa e' questo: l'app era chiusa, e quando la si riapre del report non
         * resta niente.
         */
        fun racconta(esito: SyncReport): String {
            val guaio = esito.errore
            return when {
                guaio != null -> guaio
                !esito.qualcosaEFatto -> "Era già tutto allineato."
                else -> "Mandati ${esito.spedite}, ricevuti ${esito.ricevute}."
            }
        }
    }
}
