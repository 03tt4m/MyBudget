package it.mybudget.next.gestione

import it.mybudget.ui.*

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import it.mybudget.ui.COLORI
import it.mybudget.ui.coloreDaHex
import it.mybudget.ui.glifoIcona

/**
 * La cornice di tutti i moduli di gestione: intestazione e piede **sempre
 * visibili**, con Salva nel piede, e il contenuto che scorre in mezzo.
 *
 * L'altezza segue la finestra. Un dialogo alto un numero fisso, con la finestra
 * al minimo, spingeva il piede fuori dallo schermo - ed era il motivo per cui,
 * aggiungendo un conto, il pulsante Salva "non si trovava".
 * Invio salva, Esc chiude.
 */
@Composable
fun FinestraModulo(
    titolo: String,
    onChiudi: () -> Unit,
    onSalva: () -> Unit,
    problemi: List<String>,
    larghezzaMax: Int = 540,
    azioniASinistra: @Composable RowScope.() -> Unit = {},
    contenuto: @Composable ColumnScope.() -> Unit,
) {
    val altezzaFinestra = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    val altezzaMax = (altezzaFinestra * 0.9f).coerceAtLeast(320.dp)

    Dialog(onDismissRequest = onChiudi) {
        Surface(
            Modifier.widthIn(min = 380.dp, max = larghezzaMax.dp).heightIn(max = altezzaMax)
                .onPreviewKeyEvent { e ->
                    when {
                        e.type != KeyEventType.KeyDown -> false
                        // Invio salva sempre, anche dentro un campo di testo: sono
                        // moduli corti, e salvare con la tastiera è il loro scopo.
                        e.key == Key.Enter -> { onSalva(); true }
                        e.key == Key.Escape -> { onChiudi(); true }
                        else -> false
                    }
                },
            shape = RoundedCornerShape(12.dp),
            tonalElevation = 6.dp,
        ) {
            Column(Modifier.fillMaxWidth()) {
                Text(
                    titolo, Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                )
                HorizontalDivider()
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 14.dp)) {
                    contenuto()
                    if (problemi.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.errorContainer).padding(10.dp)) {
                            Text(problemi.joinToString("\n"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                        }
                    }
                }
                HorizontalDivider()
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), content = azioniASinistra)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = onChiudi) { Text("Annulla") }
                        Button(onClick = onSalva) { Text("Salva") }
                    }
                }
            }
        }
    }
}

@Composable
fun Etichetta(testo: String) {
    Text(testo, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** I colori fra cui si sceglie, più "nessuno". Una fila di cerchi: la scelta si vede subito. */
@Composable
fun TavolozzaColori(scelto: String?, onScegli: (String?) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        FilterChip(selected = scelto == null, onClick = { onScegli(null) }, label = { Text("Nessuno") })
        COLORI.forEach { hex ->
            val attivo = scelto.equals(hex, ignoreCase = true)
            Box(
                Modifier.size(28.dp).clip(CircleShape).background(coloreDaHex(hex) ?: MaterialTheme.colorScheme.primary)
                    .border(if (attivo) 3.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                    .clickable { onScegli(hex) },
            )
        }
    }
}

@Composable
fun SelettoreIcone(nomi: List<String>, scelta: String?, onScegli: (String?) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = scelta == null, onClick = { onScegli(null) }, label = { Text("Nessuna") })
        nomi.forEach { nome ->
            FilterChip(selected = scelta == nome, onClick = { onScegli(nome) }, label = { Text(glifoIcona(nome).orEmpty()) })
        }
    }
}
