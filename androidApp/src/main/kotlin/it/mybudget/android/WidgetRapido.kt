package it.mybudget.android

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import it.mybudget.R
import it.mybudget.core.model.TxnKind

/**
 * Il widget per la schermata del telefono: due pulsanti, spesa ed entrata, che
 * aprono l'app direttamente sul modulo del movimento nuovo.
 *
 * Senza Glance: due pulsanti fissi non hanno niente da aggiornare, e RemoteViews
 * scritte a mano non portano dipendenze nuove. Non mostra importi: il saldo sulla
 * schermata bloccata del telefono lo vedrebbe chiunque.
 */
class WidgetRapido : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val viste = RemoteViews(context.packageName, R.layout.widget_rapido).apply {
            setOnClickPendingIntent(R.id.widget_spesa, apri(context, TxnKind.EXPENSE))
            setOnClickPendingIntent(R.id.widget_entrata, apri(context, TxnKind.INCOME))
        }
        manager.updateAppWidget(ids, viste)
    }

    private fun apri(context: Context, tipo: TxnKind): PendingIntent =
        PendingIntent.getActivity(
            context,
            tipo.ordinal,
            Intent(context, MainActivity::class.java)
                .setAction(AZIONE_NUOVO)
                .putExtra(EXTRA_TIPO, tipo.name)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    companion object {
        const val AZIONE_NUOVO = "it.mybudget.NUOVO_MOVIMENTO"
        const val EXTRA_TIPO = "tipo"

        /** Il tipo di movimento chiesto dal widget, o nullo se l'app e' stata aperta in altro modo. */
        fun tipoRichiesto(intent: Intent?): TxnKind? =
            intent?.takeIf { it.action == AZIONE_NUOVO }
                ?.getStringExtra(EXTRA_TIPO)
                ?.let { nome -> TxnKind.entries.firstOrNull { it.name == nome } }
    }
}
