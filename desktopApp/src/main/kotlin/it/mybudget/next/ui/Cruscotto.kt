package it.mybudget.next.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Il periodo guardato, grande, fra le due frecce: lo stesso in Panoramica e
 * Calendario. Una freccia nulla resta visibile ma spenta, cosi' il titolo non
 * si sposta quando si arriva al mese in corso.
 */
@Composable
fun NavigazionePeriodo(
    nome: String,
    indietro: (() -> Unit)?,
    avanti: (() -> Unit)?,
    oggi: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedIconButton(onClick = { indietro?.invoke() }, enabled = indietro != null) {
            Icon(Icons.Rounded.ChevronLeft, contentDescription = "Periodo precedente")
        }
        Text(nome, style = MaterialTheme.typography.headlineLarge, maxLines = 1)
        OutlinedIconButton(onClick = { avanti?.invoke() }, enabled = avanti != null) {
            Icon(Icons.Rounded.ChevronRight, contentDescription = "Periodo successivo")
        }
        if (oggi != null) TextButton(onClick = oggi) { Text("Torna a oggi") }
    }
}

/**
 * Scelta fra poche viste o tipi, a pillole dentro una barra: la stessa del
 * periodo in Panoramica. Sostituisce le vecchie schede sottolineate.
 */
@Composable
fun Segmenti(voci: List<String>, scelto: Int, onScegli: (Int) -> Unit, modifier: Modifier = Modifier, riempi: Boolean = false) {
    androidx.compose.material3.Surface(modifier, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow, border = it.mybudget.ui.bordoScheda()) {
        Row(Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            voci.forEachIndexed { i, voce ->
                val attivo = i == scelto
                androidx.compose.material3.Surface(
                    onClick = { onScegli(i) },
                    modifier = if (riempi) Modifier.weight(1f) else Modifier,
                    shape = MaterialTheme.shapes.small,
                    color = if (attivo) MaterialTheme.colorScheme.secondaryContainer else androidx.compose.ui.graphics.Color.Transparent,
                ) {
                    Text(
                        voce, Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (attivo) androidx.compose.ui.text.font.FontWeight.SemiBold else androidx.compose.ui.text.font.FontWeight.Normal,
                        color = if (attivo) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1,
                    )
                }
            }
        }
    }
}
