package it.mybudget.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Quali riquadri si vedono e in che ordine, scritto come testo nelle
 * preferenze: i nomi separati da virgole. Un nome che non si conosce piu'
 * (un riquadro tolto in una versione nuova) si salta; nessun testo vuol dire
 * [predefiniti]. Il testo vuoto invece e' una scelta: nessun riquadro.
 */
fun <E : Enum<E>> leggiComposizione(testo: String?, tutti: List<E>, predefiniti: List<E> = tutti): List<E> =
    if (testo == null) predefiniti
    else testo.split(',').mapNotNull { n -> tutti.firstOrNull { it.name == n.trim() } }.distinct()

fun <E : Enum<E>> scriviComposizione(scelti: List<E>): String = scelti.joinToString(",") { it.name }

/** [scelti] con [voce] spostata di [passo] posizioni, se si puo'. */
fun <E> sposta(scelti: List<E>, voce: E, passo: Int): List<E> {
    val da = scelti.indexOf(voce)
    val a = da + passo
    if (da < 0 || a !in scelti.indices) return scelti
    return scelti.toMutableList().apply { add(a, removeAt(da)) }
}

/**
 * L'elenco dei riquadri con un interruttore ciascuno e, se [riordinabile],
 * le frecce per spostarli. Quelli accesi stanno in cima, nell'ordine scelto.
 */
@Composable
fun <E> RegolaComposizione(
    tutti: List<E>,
    nome: (E) -> String,
    scelti: List<E>,
    riordinabile: Boolean,
    onCambia: (List<E>) -> Unit,
) {
    val spenti = tutti.filter { it !in scelti }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        (scelti + spenti).forEach { voce ->
            val acceso = voce in scelti
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    nome(voce), Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (acceso) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (riordinabile && acceso) {
                    val i = scelti.indexOf(voce)
                    IconButton(onClick = { onCambia(sposta(scelti, voce, -1)) }, enabled = i > 0) {
                        Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Sposta su")
                    }
                    IconButton(onClick = { onCambia(sposta(scelti, voce, 1)) }, enabled = i < scelti.lastIndex) {
                        Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Sposta giù")
                    }
                }
                Switch(acceso, { onCambia(if (it) scelti + voce else scelti - voce) })
            }
        }
    }
}
