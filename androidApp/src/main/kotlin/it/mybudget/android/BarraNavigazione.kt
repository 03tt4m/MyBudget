package it.mybudget.android

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * Le quattro schede in basso, come nelle app di riferimento (Realbyte:
 * movimenti, statistiche, conti, altro). Quello che si apre ogni giorno sta a un
 * tocco; il resto vive in "Altro".
 */
enum class Scheda(val titolo: String, val icona: ImageVector, val destinazione: Destinazione?) {
    HOME("Home", Destinazione.HOME.icona, Destinazione.HOME),
    GRAFICI("Grafici", Destinazione.GRAFICI.icona, Destinazione.GRAFICI),
    CONTI("Conti", Destinazione.CONTI.icona, Destinazione.CONTI),
    /** Non porta a una sezione: apre la griglia delle altre. */
    ALTRO("Altro", Icons.Rounded.GridView, null),
}

/** A quale scheda appartiene una sezione: tutto quello che non ha una scheda sua sta in "Altro". */
fun Destinazione.scheda(): Scheda =
    Scheda.entries.firstOrNull { it.destinazione == this } ?: Scheda.ALTRO

/** Le sezioni che "Altro" mostra, nell'ordine del menu. */
val SEZIONI_ALTRO: List<Destinazione> =
    Destinazione.entries.filter { it.scheda() == Scheda.ALTRO }

/**
 * La barra in basso, con il + al centro: un movimento nuovo si aggiunge da
 * qualunque scheda, senza tornare alla home.
 */
@Composable
fun BarraNavigazione(
    corrente: Scheda,
    onScheda: (Scheda) -> Unit,
    onNuovo: () -> Unit,
) {
    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest, tonalElevation = 0.dp) {
        @Composable
        fun androidx.compose.foundation.layout.RowScope.voce(s: Scheda) = NavigationBarItem(
            selected = s == corrente,
            onClick = { onScheda(s) },
            icon = { Icon(s.icona, contentDescription = null) },
            label = { Text(s.titolo) },
        )
        voce(Scheda.HOME)
        voce(Scheda.GRAFICI)
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            FloatingActionButton(
                onClick = onNuovo,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                elevation = FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp),
                modifier = Modifier.size(52.dp),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Nuovo movimento", Modifier.size(28.dp))
            }
        }
        voce(Scheda.CONTI)
        voce(Scheda.ALTRO)
    }
}

/** La scheda "Altro": le sezioni che non stanno in basso, a riquadri. */
@Composable
fun SchermataAltro(
    onApriMenu: () -> Unit,
    onScegli: (Destinazione) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        BarraSuperiore(titolo = "Altro", onApriMenu = onApriMenu)
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(SEZIONI_ALTRO) { d ->
                Card(
                    Modifier.fillMaxWidth().height(96.dp).clickable { onScegli(d) },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                ) {
                    Column(
                        Modifier.fillMaxSize().padding(8.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(d.icona, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                        Spacer(Modifier.height(8.dp))
                        Text(
                            d.titolo, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center, maxLines = 2,
                        )
                    }
                }
            }
        }
    }
}
