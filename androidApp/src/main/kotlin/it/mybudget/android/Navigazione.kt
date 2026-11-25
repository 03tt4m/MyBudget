package it.mybudget.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Handshake
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.TrackChanges
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * Le sezioni dell'app, nell'ordine in cui compaiono nel menu.
 */
enum class Destinazione(
    val titolo: String,
    val icona: ImageVector,
    val pronta: Boolean = false,
    /** Cosa manca, per la schermata segnaposto. */
    val descrizione: String = "",
) {
    HOME("Home", Icons.Rounded.Home, pronta = true),
    CONTI("Conti", Icons.Rounded.AccountBalance, pronta = true),
    CATEGORIE("Categorie", Icons.Rounded.Category, pronta = true),
    TAG("Tag", Icons.Rounded.LocalOffer, pronta = true),
    CREDITI("Crediti", Icons.Rounded.Handshake, pronta = true),
    RICORRENTI("Pagamenti regolari", Icons.Rounded.Autorenew, pronta = true),
    BUDGET("Budget e obiettivi", Icons.Rounded.TrackChanges, pronta = true),
    EXPORT("Documenti ed Export", Icons.Rounded.Description, pronta = true),
    GRAFICI(
        "Grafici e statistiche", Icons.Rounded.Insights,
        pronta = true,
        descrizione = "Andamento nel tempo, confronto col periodo precedente, " +
            "ripartizione per categoria e patrimonio netto.",
    ),
    IMPOSTAZIONI("Impostazioni", Icons.Rounded.Settings, pronta = true),
}

/**
 * Dove si e' nell'app: la sezione aperta e, sopra, la griglia di "Altro" se e'
 * aperta. Uno stato solo, cosi' le due cose non possono contraddirsi e ogni
 * passaggio (menu, schede, indietro) sta qui invece che sparso fra i clic.
 */
data class Posizione(
    val destinazione: Destinazione = Destinazione.HOME,
    val inAltro: Boolean = false,
) {
    /** La scheda da evidenziare in basso. */
    val scheda: Scheda get() = if (inAltro) Scheda.ALTRO else destinazione.scheda()

    /** Sulla home, a guardare i movimenti: e' da qui che il + propone il periodo aperto. */
    val suHome: Boolean get() = destinazione == Destinazione.HOME && !inAltro

    fun vai(d: Destinazione) = Posizione(d)

    fun apri(s: Scheda) = s.destinazione?.let(::vai) ?: copy(inAltro = true)

    /**
     * Il tasto indietro: dalla griglia di "Altro" alla home, da una sezione di
     * "Altro" alla griglia da cui ci si e' arrivati, dalle altre alla home.
     * Nullo sulla home: tocca a chi chiama decidere se uscire.
     */
    fun indietro(): Posizione? = when {
        inAltro -> Posizione()
        destinazione.scheda() == Scheda.ALTRO -> copy(inAltro = true)
        destinazione != Destinazione.HOME -> Posizione()
        else -> null
    }
}

/** Il contenuto del menu che esce da sinistra. */
@Composable
fun MenuLaterale(
    corrente: Destinazione,
    onScegli: (Destinazione) -> Unit,
) {
    ModalDrawerSheet {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Spacer(Modifier.height(28.dp))
            Column(Modifier.padding(horizontal = 28.dp, vertical = 8.dp)) {
                Text(
                    "MyBudget",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    "Le tue spese, dove le tieni tu",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(12.dp))
            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            Spacer(Modifier.height(12.dp))

            Destinazione.entries.forEach { destinazione ->
                NavigationDrawerItem(
                    icon = {
                        Icon(
                            destinazione.icona,
                            contentDescription = destinazione.titolo,
                            modifier = Modifier.size(24.dp),
                        )
                    },
                    label = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(destinazione.titolo, fontWeight = FontWeight.Medium)
                            if (!destinazione.pronta) {
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "in arrivo",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    },
                    selected = destinazione == corrente,
                    onClick = { onScegli(destinazione) },
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
                )
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

/**
 * La schermata di una sezione non ancora costruita.
 */
@Composable
fun SchermataInCostruzione(
    destinazione: Destinazione,
    onApriMenu: () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        BarraSuperiore(titolo = destinazione.titolo, onApriMenu = onApriMenu)
        Box(Modifier.fillMaxSize().padding(32.dp), Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    destinazione.icona,
                    contentDescription = null,
                    modifier = Modifier.size(64.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    "${destinazione.titolo} non c'è ancora",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    destinazione.descrizione,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }
    }
}

/**
 * L'intestazione comune: il pulsante del menu a sinistra e il titolo accanto.
 */
@Composable
fun BarraSuperiore(
    titolo: String,
    onApriMenu: () -> Unit,
    syncInCorso: Boolean = false,
    onSincronizza: (() -> Unit)? = null,
    azioni: @Composable () -> Unit = {},
) {
    Row(
        Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 24.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onApriMenu, modifier = Modifier.size(44.dp)) {
            Icon(
                Icons.Rounded.Menu,
                contentDescription = "Apri menu",
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
        Text(
            titolo,
            Modifier.weight(1f).padding(start = 6.dp),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
        )
        Row(horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            if (onSincronizza != null) {
                if (syncInCorso) {
                    Box(Modifier.padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.5.dp)
                    }
                } else {
                    IconButton(onClick = onSincronizza, modifier = Modifier.size(40.dp)) {
                        Icon(
                            Icons.Rounded.Sync,
                            contentDescription = "Sincronizza adesso",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
            azioni()
        }
    }
}
