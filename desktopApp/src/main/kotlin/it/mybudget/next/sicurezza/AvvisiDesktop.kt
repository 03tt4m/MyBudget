package it.mybudget.next.sicurezza

import it.mybudget.core.notify.NotificationService
import it.mybudget.core.notify.senzaImporti
import it.mybudget.next.PreferenzeDesktop
import kotlinx.datetime.LocalDateTime

/**
 * Gli avvisi come notifiche di Windows, con le stesse regole di Android:
 * cosa dire e quando lo decide [NotificationService]; qui si sceglie solo se
 * mostrarli su questo computer e come.
 */
class AvvisiDesktop(
    private val servizio: NotificationService,
    private val preferenze: PreferenzeDesktop,
    private val adesso: () -> LocalDateTime,
) {
    /** C'e' almeno un avviso acceso e il computer li mostra: serve l'icona nell'area di notifica. */
    fun accesi(): Boolean = preferenze.avvisiAttivi && servizio.settings().any { it.enabled && it.kind.pronto }

    /**
     * Mostra quelli dovuti adesso. Si segna solo quello che [mostra] dice di
     * aver mostrato davvero, come su Android: altrimenti un avviso perso non
     * tornerebbe piu'.
     */
    fun controlla(mostra: (titolo: String, testo: String) -> Boolean) {
        if (!preferenze.avvisiAttivi) return
        val ora = adesso()
        servizio.due(ora.date, ora.hour * 60 + ora.minute).forEach { avviso ->
            val testo = if (preferenze.nascondiImportiAvvisi) senzaImporti(avviso.text) else avviso.text
            if (mostra(avviso.title, testo)) servizio.markFired(avviso.kind)
        }
    }
}
