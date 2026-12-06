package it.mybudget.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CardElevation
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/**
 * Il bordo delle schede: nel 2.1 (Stitch) le schede sono bianche su una pagina
 * appena fredda, piatte e con un filo sottile `outlineVariant` intorno; negli
 * stili 2.0 restano senza bordo, staccate solo dal tono.
 */
@Composable
fun bordoScheda(): BorderStroke? =
    if (LocalStileGrafico.current == StileGrafico.NORDICO) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null

/**
 * La scheda di tutta l'app: la `Card` di Material 3 con il bordo dello stile.
 * Si importa al posto di `androidx.compose.material3.Card`, con la stessa firma.
 */
@Composable
fun Card(
    modifier: Modifier = Modifier,
    shape: Shape = CardDefaults.shape,
    colors: CardColors = CardDefaults.cardColors(),
    elevation: CardElevation = CardDefaults.cardElevation(),
    border: BorderStroke? = bordoScheda(),
    content: @Composable ColumnScope.() -> Unit,
) = androidx.compose.material3.Card(modifier = modifier, shape = shape, colors = colors, elevation = elevation, border = border, content = content)

/** Come sopra, toccabile. */
@Composable
fun Card(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = CardDefaults.shape,
    colors: CardColors = CardDefaults.cardColors(),
    elevation: CardElevation = CardDefaults.cardElevation(),
    border: BorderStroke? = bordoScheda(),
    content: @Composable ColumnScope.() -> Unit,
) = androidx.compose.material3.Card(
    onClick = onClick, modifier = modifier, enabled = enabled, shape = shape, colors = colors,
    elevation = elevation, border = border, content = content,
)
