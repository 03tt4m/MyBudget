package it.mybudget.core.sync

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Sincronizza da sola poco dopo ogni operazione, invece che solo a mano.
 *
 * Non parte subito: aspetta [ritardoMs] di silenzio prima di partire, e ogni
 * chiamata nuova annulla e riavvia l'attesa. Segnare otto spese una via
 * l'altra - come si fa la sera recuperando la giornata - resta un giro di
 * rete solo, quello dopo l'ultima; partire a ogni scrittura ne farebbe otto,
 * uno dietro l'altro, per portare via quello che l'ultimo avrebbe portato
 * tutto insieme.
 */
class AutoSyncTrigger(
    private val scope: CoroutineScope,
    private val ritardoMs: Long = 3_000L,
    private val onCompletato: ((SyncReport) -> Unit)? = null,
    private val sincronizza: suspend () -> SyncReport,
) {
    private var lavoro: Job? = null

    /** C'e' stata una scrittura: fra [ritardoMs] millisecondi di quiete, sincronizza. */
    fun segnala() {
        lavoro?.cancel()
        lavoro = scope.launch {
            delay(ritardoMs)
            // Un giro che lancia invece di tornare un esito non deve
            // sparire in silenzio: senza questo catch [onCompletato] non
            // veniva mai chiamato, e ogni sincronizzazione automatica
            // successiva sembrava "non fare niente" senza che ci fosse
            // modo di scoprire perche'.
            val report = try {
                sincronizza()
            } catch (e: Exception) {
                SyncReport(errore = e.message ?: e.toString())
            }
            onCompletato?.invoke(report)
        }
    }
}
