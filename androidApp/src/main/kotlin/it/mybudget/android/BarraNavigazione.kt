package it.mybudget.android

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.ui.draw.clip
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
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.GridView
import it.mybudget.ui.Card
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
import it.mybudget.ui.SezioneMenu

/**
 * Le schede in basso: quello che si apre ogni giorno a un tocco, e il Menu con
 * tutte le sezioni nello stesso ordine della barra laterale di Windows.
 */
enum class Scheda(val titolo: String, val icona: ImageVector, val sezione: SezioneMenu?) {
    HOME(SezioneMenu.HOME.titolo, SezioneMenu.HOME.icona, SezioneMenu.HOME),
    MOVIMENTI(SezioneMenu.MOVIMENTI.titolo, SezioneMenu.MOVIMENTI.icona, SezioneMenu.MOVIMENTI),
    STATISTICHE(SezioneMenu.STATISTICHE.titolo, SezioneMenu.STATISTICHE.icona, SezioneMenu.STATISTICHE),
    /** Non porta a una sezione: apre la pagina con tutte le sezioni. */
    MENU("Menu", Icons.Rounded.GridView, null),
}

/** A quale scheda appartiene una sezione: tutto quello che non ha una scheda sua sta nel Menu. */
fun SezioneMenu.scheda(): Scheda =
    Scheda.entries.firstOrNull { it.sezione == this } ?: Scheda.MENU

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
        voce(Scheda.MOVIMENTI)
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
        voce(Scheda.STATISTICHE)
        voce(Scheda.MENU)
    }
}

/**
 * La pagina Menu: tutte le sezioni, divise negli stessi gruppi e nello stesso
 * ordine della barra laterale di Windows.
 */
@Composable
fun SchermataMenu(
    corrente: SezioneMenu?,
    onScegli: (SezioneMenu) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        BarraSuperiore(titolo = "Menu")
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SezioneMenu.perGruppo.forEach { (gruppo, sezioni) ->
                gruppo.titolo?.let { titolo ->
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            titolo.uppercase(),
                            Modifier.padding(start = 4.dp, top = 12.dp),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                items(sezioni) { s -> RiquadroSezione(s, s == corrente) { onScegli(s) } }
            }
        }
    }
}

@Composable
private fun RiquadroSezione(sezione: SezioneMenu, corrente: Boolean, onClick: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().height(96.dp).clickable(onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = if (corrente) MaterialTheme.colorScheme.secondaryContainer
            else MaterialTheme.colorScheme.surfaceContainerLowest,
        ),
    ) {
        Column(
            Modifier.fillMaxSize().padding(8.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(sezione.icona, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
            Spacer(Modifier.height(8.dp))
            Text(
                sezione.titolo, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center, maxLines = 2,
            )
        }
    }
}

/**
 * Il rail a sinistra, dai 600 punti in su (tablet): come nelle bozze 2.1, il +
 * in alto, le sezioni di tutti i giorni con l'etichetta sotto e il Menu con
 * tutto il resto; Impostazioni in fondo.
 */
@Composable
fun RailNavigazione(
    sezione: SezioneMenu?,
    onSezione: (SezioneMenu) -> Unit,
    onMenu: () -> Unit,
    onNuovo: () -> Unit,
) {
    val voci = listOf(SezioneMenu.HOME, SezioneMenu.MOVIMENTI, SezioneMenu.CALENDARIO, SezioneMenu.STATISTICHE, SezioneMenu.BUDGET)
    androidx.compose.foundation.layout.Row(Modifier.fillMaxHeight()) {
        Column(
            Modifier.width(80.dp).fillMaxHeight().background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.systemBars)
                .padding(vertical = 20.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            FloatingActionButton(
                onClick = onNuovo,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = MaterialTheme.shapes.small,
                elevation = FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp),
                modifier = Modifier.size(48.dp),
            ) { Icon(Icons.Rounded.Add, contentDescription = "Nuovo movimento") }
            Spacer(Modifier.height(24.dp))
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                voci.forEach { s -> VoceRail(s.titolo.substringBefore(" e "), s.icona, s == sezione) { onSezione(s) } }
                val altrove = sezione == null || sezione !in voci
                VoceRail("Menu", Icons.Rounded.GridView, altrove && sezione != SezioneMenu.IMPOSTAZIONI, onMenu)
            }
            Spacer(Modifier.weight(1f))
            VoceRail(null, SezioneMenu.IMPOSTAZIONI.icona, sezione == SezioneMenu.IMPOSTAZIONI) { onSezione(SezioneMenu.IMPOSTAZIONI) }
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outlineVariant))
    }
}

@Composable
private fun VoceRail(titolo: String?, icona: ImageVector, scelta: Boolean, onClick: () -> Unit) {
    val colore = if (scelta) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        Modifier.width(64.dp).clip(MaterialTheme.shapes.medium)
            .background(if (scelta) MaterialTheme.colorScheme.secondaryContainer else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(onClick = onClick).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icona, contentDescription = titolo ?: "Impostazioni", tint = colore, modifier = Modifier.size(22.dp))
        if (titolo != null) Text(titolo, style = MaterialTheme.typography.labelSmall, color = colore, maxLines = 1)
    }
}
