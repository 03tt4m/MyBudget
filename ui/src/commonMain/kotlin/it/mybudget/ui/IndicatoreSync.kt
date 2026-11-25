package it.mybudget.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import it.mybudget.core.sync.IndicatoreSync
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/**
 * Lo stato della sincronizzazione in una riga, in alto: sta girando, oppure
 * l'ora dell'ultimo giro riuscito. Al posto della schermata che a fine giro
 * diceva com'era andata: la sincronizzazione lavora in sottofondo, e qui si
 * vede solo se serve guardarla. Un tocco fa partire un giro.
 */
@Composable
fun IndicatoreSincronizzazione(
    stato: IndicatoreSync,
    onSincronizza: () -> Unit,
    modifier: Modifier = Modifier,
    adesso: () -> Long = { kotlin.time.Clock.System.now().toEpochMilliseconds() },
) {
    val colore = when {
        stato.inCorso -> MaterialTheme.colorScheme.primary
        stato.errore != null -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val testo = when {
        stato.inCorso -> "Sincronizzo…"
        stato.errore != null -> "Non sincronizzato"
        else -> stato.ultimaRiuscita?.let { orarioRelativo(it, adesso()) } ?: "Mai sincronizzato"
    }
    Row(
        modifier.clip(RoundedCornerShape(50)).clickable(enabled = !stato.inCorso, onClick = onSincronizza)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (stato.inCorso) {
            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = colore)
        } else {
            Icon(
                when {
                    stato.errore != null -> Icons.Rounded.CloudOff
                    stato.ultimaRiuscita != null -> Icons.Rounded.CloudDone
                    else -> Icons.Rounded.CloudSync
                },
                contentDescription = stato.errore ?: "Sincronizza adesso",
                tint = colore,
                modifier = Modifier.size(16.dp),
            )
        }
        Text(testo, style = MaterialTheme.typography.labelMedium, color = colore, maxLines = 1)
    }
}

/** "alle 14:05" oggi, "ieri alle 14:05", altrimenti "il 12/11 alle 14:05". */
fun orarioRelativo(quando: Long, adesso: Long, fuso: TimeZone = TimeZone.currentSystemDefault()): String {
    val allora = Instant.fromEpochMilliseconds(quando).toLocalDateTime(fuso)
    val oggi = Instant.fromEpochMilliseconds(adesso).toLocalDateTime(fuso).date
    val ora = "${allora.hour.toString().padStart(2, '0')}:${allora.minute.toString().padStart(2, '0')}"
    val giorni = oggi.toEpochDays().toLong() - allora.date.toEpochDays().toLong()
    return when (giorni) {
        0L -> "alle $ora"
        1L -> "ieri alle $ora"
        else -> "il ${allora.date.day}/${allora.date.month.ordinal + 1} alle $ora"
    }
}
