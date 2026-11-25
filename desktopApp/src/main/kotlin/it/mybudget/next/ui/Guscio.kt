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
import it.mybudget.next.gestione.SchedaGestione
import it.mybudget.ui.SezioneMenu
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
    var voce by remember { mutableStateOf(SezioneMenu.HOME) }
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

    val tornaAllaHome = { voce = SezioneMenu.HOME }

    Row(Modifier.fillMaxSize()) {
        Barra(voce, { voce = it }, onNuovo = { apri(null) }) {
            PannelloAccount(email, sync, onAccedi, onEsci)
        }

        Column(Modifier.fillMaxSize()) {
            if (email != null) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End) {
                it.mybudget.ui.IndicatoreSincronizzazione(sync.indicatore, onSincronizza = { sync.sincronizza() })
            }
            MessaggioSync(sync, onForzaComeBase = { sync.sincronizza(forzaLocaleComeBase = true) })
            Box(Modifier.fillMaxSize()) {
                val apriMovimento = { id: String -> editor = RichiestaEditor(id, oggi(), TxnKind.EXPENSE) }
                @Composable fun gestione(vararg schede: SchedaGestione) = Gestione(
                    titolo = voce.titolo, schede = schede.toList(),
                    contenitore = contenitore, preferenze = preferenze, sistema = sistema,
                    onPreferenzeCambiate = onPreferenzeCambiate,
                    onSincronizzaComeBase = { sync.sincronizzaComeBase() },
                    onIndietro = tornaAllaHome,
                )
                when (voce) {
                    SezioneMenu.HOME -> Home(
                        store = contenitore.store,
                        categorie = contenitore.categorie,
                        transazioni = contenitore.transazioni,
                        stato = statoHome,
                        onApriTransazione = { apri(it) },
                        onNuovo = { apri(null) },
                    )
                    SezioneMenu.MOVIMENTI -> Movimenti(
                        contenitore = contenitore, statoGriglia = statoGriglia,
                        onApriMovimento = apriMovimento, onModificato = onModificato, onIndietro = tornaAllaHome,
                    )
                    SezioneMenu.CALENDARIO -> CalendarioScreen(contenitore, tornaAllaHome, apriMovimento)
                    SezioneMenu.STATISTICHE -> StatisticheScreen(contenitore, tornaAllaHome, apriMovimento)
                    SezioneMenu.BUDGET -> BudgetScreen(contenitore, tornaAllaHome)
                    SezioneMenu.RICORRENTI -> RicorrentiScreen(contenitore, tornaAllaHome)
                    SezioneMenu.CREDITI -> CreditiScreen(contenitore, tornaAllaHome, apriMovimento)
                    SezioneMenu.CONTI -> gestione(SchedaGestione.CONTI)
                    SezioneMenu.CATEGORIE -> gestione(SchedaGestione.CATEGORIE)
                    SezioneMenu.TAG -> gestione(SchedaGestione.TAG, SchedaGestione.PERSONE)
                    SezioneMenu.IMPORTA -> ImportScreen(contenitore, tornaAllaHome)
                    SezioneMenu.ESPORTA -> ExportScreen(contenitore, tornaAllaHome)
                    SezioneMenu.IMPOSTAZIONI -> gestione(
                        SchedaGestione.ASPETTO, SchedaGestione.BACKUP, SchedaGestione.RIMBORSI, SchedaGestione.INFORMAZIONI,
                    )
                }
            }
        }
    }
}

/**
 * Movimenti: la tabella da compilare in fretta e la ricerca con i filtri,
 * le due viste dello stesso elenco (su Android e' la ricerca).
 */
@Composable
private fun Movimenti(
    contenitore: Contenitore,
    statoGriglia: StatoGriglia,
    onApriMovimento: (String) -> Unit,
    onModificato: (Boolean) -> Unit,
    onIndietro: () -> Unit,
) {
    var cerca by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        androidx.compose.material3.SecondaryTabRow(selectedTabIndex = if (cerca) 1 else 0) {
            androidx.compose.material3.Tab(!cerca, { cerca = false }, text = { Text("Tabella") })
            androidx.compose.material3.Tab(cerca, { cerca = true }, text = { Text("Cerca") })
        }
        Box(Modifier.weight(1f)) {
            if (cerca) RicercaScreen(contenitore, onIndietro, onApriMovimento)
            else Griglia(contenitore = contenitore, stato = statoGriglia, onApriEditor = onApriMovimento, onModificato = onModificato)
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
    corrente: SezioneMenu,
    onScegli: (SezioneMenu) -> Unit,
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
            // Stessi gruppi e stesso ordine della pagina Menu su Android.
            SezioneMenu.perGruppo.values.forEachIndexed { i, sezioni ->
                if (i > 0) {
                    Spacer(Modifier.height(6.dp))
                    Box(Modifier.width(48.dp).height(1.dp).background(MaterialTheme.colorScheme.outlineVariant))
                    Spacer(Modifier.height(6.dp))
                }
                sezioni.forEach { VoceBarra(it, it == corrente) { onScegli(it) } }
            }
            Spacer(Modifier.height(10.dp))
            account()
        }
    }
}

@Composable
private fun VoceBarra(voce: SezioneMenu, selezionata: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.width(84.dp).padding(vertical = 2.dp).clip(RoundedCornerShape(12.dp))
            .background(if (selezionata) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .clickable(onClick = onClick).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            voce.icona, contentDescription = voce.titolo,
            tint = if (selezionata) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            voce.titolo, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, maxLines = 2,
            color = if (selezionata) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
