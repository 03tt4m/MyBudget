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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * Le sezioni dell'app, nell'ordine in cui compaiono nel menu.
 *
 * Quelle non ancora costruite ci sono lo stesso: il menu deve raccontare dove
 * si sta andando, e una voce che apre una schermata che dice "non c'e' ancora"
 * e' piu' onesta di una voce che compare dal nulla fra sei mesi.
 */
enum class Destinazione(
    val titolo: String,
    val icona: String,
    val pronta: Boolean = false,
    /** Cosa manca, per la schermata segnaposto. */
    val descrizione: String = "",
) {
    HOME("Home", "🏠", pronta = true),
    CONTI("Conti", "🏦", pronta = true),
    CATEGORIE(
        "Categorie", "🏷",
        descrizione = "L'albero a due livelli, con colori e icone, il riordino a mano " +
            "e la ricategorizzazione in blocco dei movimenti.",
    ),
    TAG(
        "Tag", "🔖",
        descrizione = "Creare, rinominare e archiviare i tag, e dare a ognuno un colore.",
    ),
    RICORRENTI(
        "Pagamenti regolari", "🔁",
        descrizione = "Affitto, SIM e abbonamenti: un modello di transazione più una " +
            "regola di ripetizione, con l'elenco delle prossime scadenze.",
    ),
    PROMEMORIA(
        "Promemoria", "🔔",
        descrizione = "Le dieci notifiche concordate, ognuna attivabile a parte con la " +
            "sua frequenza.",
    ),
    GRAFICI(
        "Grafici e statistiche", "📊",
        descrizione = "Andamento nel tempo, confronto col periodo precedente, " +
            "ripartizione per categoria e patrimonio netto.",
    ),
    IMPOSTAZIONI("Impostazioni", "⚙", pronta = true),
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
                    fontWeight = FontWeight.SemiBold,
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
                    icon = { Text(destinazione.icona) },
                    label = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(destinazione.titolo)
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
 *
 * Dice cosa ci sara' invece di lasciare una pagina vuota: chi ci arriva ha
 * toccato quella voce apposta, e merita di sapere se sta aspettando qualcosa
 * o se ha sbagliato strada.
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
                Text(destinazione.icona, style = MaterialTheme.typography.displaySmall)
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
 *
 * Non e' `TopAppBar` di Material perche' le schermate qui dentro scorrono da
 * sole e una barra che si comporta a modo suo complicherebbe piu' di quanto
 * risolva. Serve che il pulsante del menu stia sempre nello stesso punto.
 */
@Composable
fun BarraSuperiore(
    titolo: String,
    onApriMenu: () -> Unit,
    azioni: @Composable () -> Unit = {},
) {
    Row(
        Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp, top = 24.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = onApriMenu, modifier = Modifier.size(width = 52.dp, height = 44.dp)) {
            Text("☰", style = MaterialTheme.typography.titleLarge)
        }
        Text(
            titolo,
            Modifier.weight(1f).padding(start = 4.dp),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
        )
        Row(horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            azioni()
        }
    }
}
