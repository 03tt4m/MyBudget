package it.mybudget.next.ui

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
