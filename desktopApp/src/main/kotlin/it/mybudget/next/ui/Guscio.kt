package it.mybudget.next.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Handshake
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.TrackChanges
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import it.mybudget.core.home.oggi
import it.mybudget.core.model.TxnKind
import it.mybudget.next.Contenitore
import it.mybudget.next.PreferenzeDesktop
import it.mybudget.next.editor.Editor
import it.mybudget.next.gestione.Gestione
import it.mybudget.next.griglia.Griglia
import it.mybudget.next.griglia.StatoGriglia
import it.mybudget.next.schermate.BudgetScreen
import it.mybudget.next.schermate.CreditiScreen
import it.mybudget.next.schermate.ExportScreen
import it.mybudget.next.schermate.ImportScreen
import it.mybudget.next.schermate.MigrazioneRimborsiScreen
import it.mybudget.next.schermate.RicercaScreen
import it.mybudget.next.schermate.CalendarioScreen
import it.mybudget.next.schermate.RicorrentiScreen
import it.mybudget.next.schermate.StatisticheScreen
import it.mybudget.next.sync.StatoSync
import kotlinx.datetime.LocalDate

/** Le sezioni dell'app. Le ultime due stanno sotto un filo: si usano meno. */
enum class Voce(val etichetta: String, val icona: ImageVector, val secondaria: Boolean = false) {
    HOME("Home", Icons.Rounded.Home),
    GRIGLIA("Griglia", Icons.Rounded.TableChart),
    CERCA("Cerca", Icons.Rounded.Search),
    CALENDARIO("Calendario", Icons.Rounded.CalendarMonth),
    STATISTICHE("Statistiche", Icons.Rounded.Insights),
    BUDGET("Budget", Icons.Rounded.TrackChanges),
    CREDITI("Crediti", Icons.Rounded.Handshake),
    RICORRENTI("Ricorrenti", Icons.Rounded.Autorenew),
    ESPORTA("Esporta", Icons.Rounded.FileDownload),
    IMPORTA("Importa", Icons.Rounded.FileUpload, secondaria = true),
    RIMBORSI("Rimborsi storici", Icons.Rounded.SwapHoriz, secondaria = true),
    GESTIONE("Gestione", Icons.Rounded.Settings, secondaria = true),
}

/** Cosa aprire nell'editor: un movimento esistente, o uno nuovo di questo tipo e questa data. */
private data class RichiestaEditor(val id: String?, val data: LocalDate, val tipo: TxnKind)

/**
 * La cornice dell'app: barra di navigazione a sinistra e la sezione scelta a
 * destra. Lo stato di ogni sezione sta qui e non dentro la sezione, così
 * passando da una all'altra o aprendo l'editor non si perde dove si era.
 */
@Composable
fun Guscio(
    contenitore: Contenitore,
    sync: StatoSync,
    email: String?,
    preferenze: PreferenzeDesktop,
    sistema: AspettoSistema,
    onPreferenzeCambiate: () -> Unit,
    onAccedi: () -> Unit,
    onEsci: () -> Unit,
    /** Avvisa la finestra se l'editor o la griglia hanno qualcosa non salvato. */
    onModificato: (Boolean) -> Unit = {},
) {
    var voce by remember { mutableStateOf(Voce.HOME) }
    val statoHome = remember { StatoHome() }
    val statoGriglia = remember { StatoGriglia() }
    var editor by remember { mutableStateOf<RichiestaEditor?>(null) }

    val aperto = editor
    if (aperto != null) {
        // `key` sulla richiesta: passando da un movimento a un altro senza
        // chiudere, l'editor riparte da zero invece di tenersi i campi di prima.
        androidx.compose.runtime.key(aperto) {
            Editor(
                contenitore = contenitore,
                txnId = aperto.id,
                tipoProposto = aperto.tipo,
                dataProposta = aperto.data,
                onChiudi = { editor = null },
                onModificato = onModificato,
            )
        }
        return
    }

    fun apri(id: String?) {
        val dataNuova = statoHome.periodo.suggestedDate(oggi())
        // Il tipo conta solo per un movimento nuovo: uno esistente porta il suo.
        editor = RichiestaEditor(id, dataNuova, statoHome.sezione.tipo)
    }

    val tornaAllaHome = { voce = Voce.HOME }

    Row(Modifier.fillMaxSize()) {
        Barra(voce, { voce = it }, onNuovo = { apri(null) }) {
            PannelloAccount(email, sync, onAccedi, onEsci)
        }

        Column(Modifier.fillMaxSize()) {
            MessaggioSync(sync, onForzaComeBase = { sync.sincronizza(forzaLocaleComeBase = true) })
            Box(Modifier.fillMaxSize()) {
                when (voce) {
                    Voce.HOME -> Home(
                        store = contenitore.store,
                        categorie = contenitore.categorie,
                        transazioni = contenitore.transazioni,
                        stato = statoHome,
                        onApriTransazione = { apri(it) },
                        onNuovo = { apri(null) },
                    )
                    Voce.GRIGLIA -> Griglia(
                        contenitore = contenitore, stato = statoGriglia,
                        onApriEditor = { editor = RichiestaEditor(it, oggi(), TxnKind.EXPENSE) },
                        onModificato = onModificato,
                    )
                    Voce.CERCA -> RicercaScreen(contenitore, tornaAllaHome) { editor = RichiestaEditor(it, oggi(), TxnKind.EXPENSE) }
                    Voce.CALENDARIO -> CalendarioScreen(contenitore, tornaAllaHome) { editor = RichiestaEditor(it, oggi(), TxnKind.EXPENSE) }
                    Voce.STATISTICHE -> StatisticheScreen(contenitore, tornaAllaHome) { editor = RichiestaEditor(it, oggi(), TxnKind.EXPENSE) }
                    Voce.BUDGET -> BudgetScreen(contenitore, tornaAllaHome)
                    Voce.CREDITI -> CreditiScreen(contenitore, tornaAllaHome) { editor = RichiestaEditor(it, oggi(), TxnKind.EXPENSE) }
                    Voce.RICORRENTI -> RicorrentiScreen(contenitore, tornaAllaHome)
                    Voce.ESPORTA -> ExportScreen(contenitore, tornaAllaHome)
                    Voce.IMPORTA -> ImportScreen(contenitore, tornaAllaHome)
                    Voce.RIMBORSI -> MigrazioneRimborsiScreen(contenitore, tornaAllaHome)
                    Voce.GESTIONE -> Gestione(
                        contenitore = contenitore, preferenze = preferenze, sistema = sistema,
                        onPreferenzeCambiate = onPreferenzeCambiate,
                        onSincronizzaComeBase = { sync.sincronizzaComeBase() },
                    )
                }
            }
        }
    }
}

/**
 * La barra laterale. Fatta a mano e non con `NavigationRail`: undici voci
 * più il blocco dell'account non ci stanno in una finestra bassa, e questa
 * scorre.
 */
@Composable
private fun Barra(
    corrente: Voce,
    onScegli: (Voce) -> Unit,
    onNuovo: () -> Unit,
    account: @Composable () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)) {
        Column(
            Modifier.width(96.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            FloatingActionButton(onClick = onNuovo, containerColor = MaterialTheme.colorScheme.primary) {
                Icon(Icons.Rounded.Add, contentDescription = "Nuovo movimento")
            }
            Spacer(Modifier.height(10.dp))
            Voce.entries.filter { !it.secondaria }.forEach { VoceBarra(it, it == corrente) { onScegli(it) } }
            Spacer(Modifier.height(6.dp))
            Box(Modifier.width(48.dp).height(1.dp).background(MaterialTheme.colorScheme.outlineVariant))
            Spacer(Modifier.height(6.dp))
            Voce.entries.filter { it.secondaria }.forEach { VoceBarra(it, it == corrente) { onScegli(it) } }
            Spacer(Modifier.height(10.dp))
            account()
        }
    }
}

@Composable
private fun VoceBarra(voce: Voce, selezionata: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.width(84.dp).padding(vertical = 2.dp).clip(RoundedCornerShape(12.dp))
            .background(if (selezionata) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .clickable(onClick = onClick).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            voce.icona, contentDescription = voce.etichetta,
            tint = if (selezionata) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            voce.etichetta, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, maxLines = 2,
            color = if (selezionata) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
