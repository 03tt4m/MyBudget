package it.mybudget.next.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Button
import androidx.compose.material.icons.rounded.AccountBalanceWallet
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
import androidx.compose.ui.unit.sp
import it.mybudget.core.home.oggi
import it.mybudget.core.home.PeriodSelection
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
    /** Dove la finestra manda i tasti: le scorciatoie le decide il guscio. */
    comandi: ComandiTastiera? = null,
) {
    var voce by remember { mutableStateOf(SezioneMenu.HOME) }
    val periodo = remember { PeriodoComune(PeriodSelection.Calendar(preferenze.periodoHome)) }
    val statoHome = remember { StatoHome(periodo) }
    val statoGriglia = remember { StatoGriglia(periodo) }
    val statoElenco = remember { it.mybudget.next.movimenti.StatoElenco(periodo) }
    var editor by remember { mutableStateOf<RichiestaEditor?>(null) }
    /** Home: la panoramica, oppure l'analisi per categoria. */
    var analisi by remember { mutableStateOf(false) }

    val aperto = editor
    if (aperto != null) {
        androidx.compose.runtime.SideEffect { comandi?.gestore = null }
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

    // Le scorciatoie valgono fuori dall'editor, che ha le sue (Invio, Esc).
    androidx.compose.runtime.SideEffect {
        comandi?.gestore = { tasto ->
            when (val c = Scorciatoia.da(tasto)) {
                Scorciatoia.Nuovo -> { apri(null); true }
                Scorciatoia.Cerca -> { voce = SezioneMenu.MOVIMENTI; true }
                Scorciatoia.Sincronizza -> { if (email != null) sync.sincronizza(); true }
                is Scorciatoia.VaiA -> { voce = c.sezione; true }
                null -> false
            }
        }
    }

    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
    // Sotto i 1200 punti la barra si stringe alle sole icone: la home ha tre colonne e le serve lo spazio.
    val compatta = maxWidth < 1200.dp
    Row(Modifier.fillMaxSize()) {
        BarraLaterale(voce, { voce = it }, onNuovo = { apri(null) }, compatta = compatta) {
            PannelloAccount(email, sync, onAccedi, onEsci, compatta)
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outlineVariant))

        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 28.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(voce.titolo, style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.weight(1f))
                if (email != null) it.mybudget.ui.IndicatoreSincronizzazione(sync.indicatore, onSincronizza = { sync.sincronizza() })
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outlineVariant))
            MessaggioSync(sync, onForzaComeBase = { sync.sincronizza(forzaLocaleComeBase = true) })
            Box(Modifier.fillMaxSize()) {
                val apriMovimento = { id: String -> editor = RichiestaEditor(id, oggi(), TxnKind.EXPENSE) }
                @Composable fun gestione(vararg schede: SchedaGestione) = Gestione(
                    titolo = voce.titolo, schede = schede.toList(),
                    contenitore = contenitore, preferenze = preferenze, sistema = sistema,
                    onPreferenzeCambiate = onPreferenzeCambiate,
                    onSincronizzaComeBase = { sync.sincronizzaComeBase() },
                    onIndietro = tornaAllaHome,
                    account = it.mybudget.next.gestione.AccountImpostazioni(email, sync, onAccedi, onEsci),
                )
                when (voce) {
                    SezioneMenu.HOME -> Column(Modifier.fillMaxSize()) {
                        Segmenti(listOf("Panoramica", "Per categoria"), if (analisi) 1 else 0, { analisi = it == 1 }, Modifier.padding(start = 24.dp, top = 16.dp))
                        if (analisi) Home(
                            store = contenitore.store,
                            categorie = contenitore.categorie,
                            transazioni = contenitore.transazioni,
                            stato = statoHome,
                            onApriTransazione = { apri(it) },
                            onNuovo = { apri(null) },
                        ) else Panoramica(
                            store = contenitore.store,
                            riquadri = preferenze.riquadriHome,
                            comune = periodo,
                            piani = contenitore.piani,
                            onApriMovimento = apriMovimento,
                            onVaiAMovimenti = { voce = SezioneMenu.MOVIMENTI },
                            onVaiACategorie = { analisi = true },
                        )
                    }
                    SezioneMenu.MOVIMENTI -> Movimenti(
                        contenitore = contenitore, statoElenco = statoElenco, statoGriglia = statoGriglia,
                        onApriMovimento = apriMovimento, onModificato = onModificato,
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
                        SchedaGestione.ACCOUNT, SchedaGestione.ASPETTO, SchedaGestione.NOTIFICHE, SchedaGestione.SICUREZZA,
                        SchedaGestione.MOVIMENTI, SchedaGestione.BACKUP, SchedaGestione.AVANZATE, SchedaGestione.RIMBORSI, SchedaGestione.INFORMAZIONI,
                    )
                }
            }
        }
    }
    }
}

/**
 * Movimenti: l'elenco da consultare, con filtri e dettaglio, e la griglia
 * per inserirne tanti in fretta (o incollarli da Excel). Su Android c'e' solo
 * l'elenco.
 */
@Composable
private fun Movimenti(
    contenitore: Contenitore,
    statoElenco: it.mybudget.next.movimenti.StatoElenco,
    statoGriglia: StatoGriglia,
    onApriMovimento: (String) -> Unit,
    onModificato: (Boolean) -> Unit,
) {
    var griglia by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Segmenti(listOf("Elenco", "Inserimento rapido"), if (griglia) 1 else 0, { griglia = it == 1 }, Modifier.padding(start = 24.dp, top = 16.dp, bottom = 4.dp))
        Box(Modifier.weight(1f)) {
            if (griglia) Griglia(contenitore = contenitore, stato = statoGriglia, onApriEditor = onApriMovimento, onModificato = onModificato)
            else it.mybudget.next.movimenti.ElencoMovimenti(contenitore, statoElenco, onApriMovimento)
        }
    }
}

/**
 * La barra laterale, fissa: il pulsante per un movimento nuovo e le sezioni
 * del menu comune, a gruppi con il loro titolo, come la pagina Menu su
 * Android. Scorre se la finestra è bassa; l'account resta in fondo.
 * [compatta] la riduce alle icone, col nome in un suggerimento.
 */
@Composable
private fun BarraLaterale(
    corrente: SezioneMenu,
    onScegli: (SezioneMenu) -> Unit,
    onNuovo: () -> Unit,
    compatta: Boolean,
    account: @Composable () -> Unit,
) {
    Surface(color = if (it.mybudget.ui.LocalStileGrafico.current == it.mybudget.ui.StileGrafico.NORDICO) MaterialTheme.colorScheme.surfaceContainerLowest else MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(
            Modifier.width(if (compatta) LARGHEZZA_COMPATTA else LARGHEZZA_BARRA).fillMaxHeight(),
            horizontalAlignment = if (compatta) Alignment.CenterHorizontally else Alignment.Start,
        ) {
            Row(Modifier.padding(start = if (compatta) 0.dp else 20.dp, top = 18.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.AccountBalanceWallet, contentDescription = "MyBudget", tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(18.dp))
                }
                if (!compatta) {
                    Spacer(Modifier.width(10.dp))
                    Text("MyBudget", style = MaterialTheme.typography.headlineSmall.copy(fontSize = 18.sp, lineHeight = 24.sp))
                }
            }
            if (compatta) {
                Suggerimento("Nuovo movimento (Ctrl+N)") {
                    FloatingActionButton(onClick = onNuovo, containerColor = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.Add, contentDescription = "Nuovo movimento")
                    }
                }
            } else {
                Suggerimento("Ctrl+N") {
                    Button(
                        onClick = onNuovo,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Nuovo movimento", maxLines = 1)
                    }
                }
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
                SezioneMenu.perGruppo.forEach { (gruppo, sezioni) ->
                    if (compatta) {
                        if (gruppo.titolo != null) Box(Modifier.padding(horizontal = 20.dp, vertical = 8.dp).width(32.dp).height(1.dp).background(MaterialTheme.colorScheme.outlineVariant))
                    } else gruppo.titolo?.let {
                        Text(
                            it.uppercase(),
                            Modifier.padding(start = 24.dp, top = 16.dp, bottom = 4.dp),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    sezioni.forEach { VoceBarra(it, it == corrente, compatta) { onScegli(it) } }
                }
            }
            account()
        }
    }
}

/** Un suggerimento che compare passando sopra col mouse. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun Suggerimento(testo: String, contenuto: @Composable () -> Unit) {
    androidx.compose.foundation.TooltipArea(
        tooltip = {
            Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.inverseSurface, shadowElevation = 4.dp) {
                Text(testo, Modifier.padding(horizontal = 10.dp, vertical = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.inverseOnSurface)
            }
        },
        delayMillis = 400,
    ) { contenuto() }
}

@Composable
private fun VoceBarra(voce: SezioneMenu, selezionata: Boolean, compatta: Boolean, onClick: () -> Unit) {
    val colore = if (selezionata) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    val sfondo = if (selezionata) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent
    if (compatta) {
        Suggerimento(voce.titolo) {
            Box(
                Modifier.padding(vertical = 2.dp).size(44.dp, 36.dp).clip(RoundedCornerShape(8.dp)).background(sfondo).clickable(onClick = onClick),
                contentAlignment = Alignment.Center,
            ) { Icon(voce.icona, contentDescription = voce.titolo, tint = colore, modifier = Modifier.size(20.dp)) }
        }
        return
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 1.dp).height(36.dp).clip(RoundedCornerShape(8.dp))
            .background(sfondo)
            .clickable(onClick = onClick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(voce.icona, contentDescription = null, tint = colore, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(12.dp))
        Text(
            voce.titolo, style = if (selezionata) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodyMedium, color = colore,
            fontWeight = if (selezionata) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1,
        )
    }
}

private val LARGHEZZA_COMPATTA = 76.dp
private val LARGHEZZA_BARRA = 232.dp
