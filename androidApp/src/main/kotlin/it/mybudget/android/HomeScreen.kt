package it.mybudget.android

import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ChevronLeft
import it.mybudget.ui.*

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import kotlinx.coroutines.flow.Flow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import it.mybudget.core.category.TagNode
import it.mybudget.core.account.AccountService
import it.mybudget.core.account.AccountsOverview
import it.mybudget.core.account.PatrimonioPunto
import it.mybudget.core.account.SelectedBalance
import it.mybudget.core.category.CategoryNode
import it.mybudget.core.category.CategoryService
import it.mybudget.core.home.CategorySlice
import it.mybudget.core.model.CategoryKind
import it.mybudget.core.home.DateRange
import it.mybudget.core.home.HomeRepository
import it.mybudget.core.home.HomeSummary
import it.mybudget.core.home.Period
import it.mybudget.core.home.PeriodSelection
import it.mybudget.core.home.TransferRow
import it.mybudget.core.home.TxnRow
import it.mybudget.core.home.variazione
import it.mybudget.core.model.TxnKind
import it.mybudget.core.home.oggi
import kotlinx.datetime.LocalDate
import it.mybudget.core.category.ObiettivoCategoria
import it.mybudget.core.category.PianoCategorieService
import it.mybudget.core.category.TipoSpesa
import it.mybudget.ui.GraficoTipiSpesa
import it.mybudget.ui.RigaObiettivoCategoria

/**
 * I pezzi della home che si possono spegnere, in Impostazioni > Movimenti e
 * home. L'ordine resta quello della pagina: il saldo in cima, gli obiettivi
 * sopra le schede, il resto dentro Uscite ed Entrate.
 */
enum class RiquadroHome(val titolo: String, val predefinito: Boolean = true) {
    SALDO("Saldo e conti"),
    OBIETTIVI("Obiettivi delle categorie", predefinito = false),
    CONFRONTO("Confronto col periodo prima"),
    GRAFICO("Grafico per categoria"),
    TIPI_SPESA("Necessarie, discrezionali, risparmio", predefinito = false);

    companion object {
        val predefiniti: List<RiquadroHome> get() = entries.filter { it.predefinito }
    }
}

/**
 * Quello che la home ricorda di come la si stava guardando.
 *
 * Sta fuori dalla schermata apposta: aprendo l'editor la home esce dalla
 * composizione, e uno stato `remember` dentro di lei si perderebbe. Salvando
 * un'entrata si tornava alle uscite, e da una categoria aperta all'elenco.
 */
class StatoHome {
    var filtro by mutableStateOf<FiltroConti>(FiltroConti.Tutti)
    var categoriaAperta by mutableStateOf<CategorySlice?>(null)
    var sezione by mutableStateOf(Sezione.USCITE)
    var mostraMovimenti by mutableStateOf(false)
    val scorrimento = LazyListState()
}

/**
 * Tutto cio' che la home legge dal database per un periodo e un filtro.
 * I tassi di cambio passano dalla rete: arrivano in un secondo momento.
 */
class DatiHome(
    versione: Flow<Long>,
    private val home: HomeRepository,
    private val conti: AccountService,
    private val budget: it.mybudget.core.budget.BudgetService?,
    private val piani: PianoCategorieService?,
    private val tassi: it.mybudget.core.currency.ExchangeRateService?,
) : DatiSchermata<DatiHome.Richiesta?, DatiHome.Stato>(versione, null, Stato()) {

    /** Una categoria aperta: anche "senza categoria", che ha id nullo. */
    data class Aperta(val categoryId: String?)

    data class Richiesta(
        val oggi: LocalDate,
        val intervallo: DateRange,
        val precedente: DateRange?,
        val conti: Set<String>,
        val sezione: Sezione,
        val conMovimenti: Boolean,
        val categoriaAperta: Aperta?,
        val conTipiSpesa: Boolean,
        val conObiettivi: Boolean,
        // Quella della schermata principale, che sale anche per cio' che il
        // database non vede (svuotamento, uscita dall'account).
        val revisione: Int,
    )

    data class Stato(
        val conti: AccountsOverview = AccountsOverview(emptyList(), emptyList(), emptyList(), "EUR", 0, 0, needingOpeningBalance = emptyList()),
        val simboli: Map<String, String> = emptyMap(),
        val riepilogo: HomeSummary? = null,
        val riepilogoPrima: HomeSummary? = null,
        val budget: List<it.mybudget.core.budget.BudgetView> = emptyList(),
        val tipiSpesa: Map<TipoSpesa?, Long> = emptyMap(),
        val obiettivi: List<ObiettivoCategoria> = emptyList(),
        val saldo: SelectedBalance = SelectedBalance(0, "EUR", 0, 0, emptyList()),
        val giroconti: List<TransferRow> = emptyList(),
        val andamento: List<PatrimonioPunto> = emptyList(),
        val movimentiPerFamiglia: Map<String?, List<TxnRow>> = emptyMap(),
        val righeCategoria: List<TxnRow> = emptyList(),
    )

    override fun carica(p: Richiesta?): Stato {
        if (p == null) return Stato()
        val ids = p.conti
        return Stato(
            conti = conti.overview(),
            simboli = conti.currencies().associate { it.code to (it.symbol ?: it.code) },
            riepilogo = home.summary(p.intervallo, ids),
            riepilogoPrima = p.precedente?.let { home.summary(it, ids) },
            budget = budget?.budgets(p.oggi, includeInactive = false).orEmpty(),
            tipiSpesa = if (p.conTipiSpesa) piani?.ripartizione(p.intervallo).orEmpty() else emptyMap(),
            obiettivi = if (p.conObiettivi) piani?.obiettivi(p.oggi).orEmpty() else emptyList(),
            saldo = conti.balanceFor(ids),
            giroconti = home.transfers(p.intervallo, ids),
            andamento = if (p.sezione == Sezione.PATRIMONIO) conti.andamento(fino(p), mesi = 12) else emptyList(),
            movimentiPerFamiglia = if (p.conMovimenti) home.transactionsByFamily(p.intervallo, ids) else emptyMap(),
            righeCategoria = p.categoriaAperta?.let { c ->
                home.transactions(p.intervallo, c.categoryId, ids)
                    .filter { if (p.sezione == Sezione.ENTRATE) it.amountBase > 0 else it.amountBase < 0 }
            }.orEmpty(),
        )
    }

    // Prima con i tassi che ci sono, poi con quelli scaricati.
    override suspend fun aggiorna(p: Richiesta?, prima: Stato): Stato? {
        if (p == null) return null
        var nuovo = prima
        val rates = tassi
        if (rates != null) {
            val base = prima.conti.baseCurrency
            val esteri = prima.conti.all.filter { it.currency != base }.map { it.currency }.toSet()
            if (esteri.isNotEmpty()) {
                rates.aggiornaTassiValute(esteri, base)
                nuovo = nuovo.copy(conti = conti.overview(), saldo = conti.balanceFor(p.conti))
            }
        }
        if (p.sezione == Sezione.PATRIMONIO) {
            nuovo = nuovo.copy(andamento = conti.andamentoConTassi(fino(p), mesi = 12))
        }
        return nuovo.takeIf { it != prima }
    }

    private fun fino(p: Richiesta) = minOf(p.intervallo.to, p.oggi)
}

/**
 * La schermata principale.
 *
 * In ordine dall'alto: che periodo si sta guardando, quanto c'e' sui conti che
 * si stanno guardando, quanto e' entrato e quanto e' uscito, e dove sono finiti
 * i soldi. Il pulsante per aggiungerne uno nuovo sta sotto il pollice.
 *
 * I controlli stanno dentro due schede invece che sciolti uno sotto l'altro:
 * la prima risponde a "che periodo", la seconda a "quali conti e quanto".
 * Prima erano cinque blocchi in fila e non si capiva dove finiva una domanda e
 * cominciava l'altra.
 */
@Composable
fun HomeScreen(
    home: HomeRepository,
    conti: AccountService,
    categorie: CategoryService,
    revisione: Int,
    periodo: PeriodSelection,
    onPeriodoCambia: (PeriodSelection) -> Unit,
    sync: it.mybudget.core.sync.IndicatoreSync? = null,
    onSincronizza: (() -> Unit)? = null,
    onCerca: () -> Unit,
    onCalendario: () -> Unit = {},
    /** Per le barre dei budget sulle categorie; nullo per non mostrarle. */
    budget: it.mybudget.core.budget.BudgetService? = null,
    onNuovaTransazione: (LocalDate, TxnKind) -> Unit,
    onApriTransazione: (String) -> Unit,
    onRicategorizzate: () -> Unit,
    onEliminaTransazioni: ((Set<String>) -> Unit)? = null,
    /** Aggiunge i tag ai movimenti scelti; restituisce quanti ne ha toccati. */
    onAggiungiTag: ((Set<String>, Set<String>) -> Int)? = null,
    exchangeRates: it.mybudget.core.currency.ExchangeRateService? = null,
    riquadri: List<RiquadroHome> = RiquadroHome.predefiniti,
    /** Per tipi di spesa e obiettivi; senza, quei riquadri non si vedono. */
    piani: PianoCategorieService? = null,
    stato: StatoHome = remember { StatoHome() },
) {
    var filtro by stato::filtro
    var categoriaAperta by stato::categoriaAperta
    var sezione by stato::sezione
    var mostraMovimenti by stato::mostraMovimenti

    val dataOggi = remember { oggi() }
    val intervallo = remember(periodo) { periodo.range(dataOggi) }
    val precedente = remember(periodo) { periodo.previous(dataOggi) }
    val aperta = categoriaAperta
    val dati = datiSchermata(DatiHome::class.java) {
        DatiHome(it, home, conti, budget, piani, exchangeRates)
    }
    val letti by dati.osserva(
        DatiHome.Richiesta(
            oggi = dataOggi,
            intervallo = intervallo,
            precedente = precedente?.range(dataOggi),
            conti = filtro.ids,
            sezione = sezione,
            conMovimenti = mostraMovimenti,
            categoriaAperta = aperta?.let { DatiHome.Aperta(it.categoryId) },
            conTipiSpesa = RiquadroHome.TIPI_SPESA in riquadri,
            conObiettivi = RiquadroHome.OBIETTIVI in riquadri,
            revisione = revisione,
        ),
    )
    val elencoConti = letti.conti
    val simboli = letti.simboli
    val riepilogo = letti.riepilogo ?: HomeSummary(intervallo, 0, 0, emptyList(), emptyList(), 0)
    val riepilogoPrima = letti.riepilogoPrima
    val budgetAttivi = letti.budget
    // Per famiglia: un budget su una sottocategoria sta sotto la fetta della
    // sua radice, che e' quella che la home mostra.
    val budgetPerFamiglia = remember(budgetAttivi) {
        budgetAttivi.filter { it.familyId != null }.groupBy { it.familyId }
    }
    val tipiSpesa = letti.tipiSpesa
    val obiettivi = letti.obiettivi
    val saldo = letti.saldo
    val giroconti = letti.giroconti
    val andamento = letti.andamento
    val movimentiPerFamiglia = letti.movimentiPerFamiglia

    // I movimenti scelti con la pressione lunga nella vista "sotto ogni categoria".
    var selezioneMovimenti by rememberSelezione(movimentiPerFamiglia) { m -> m.values.flatten().map { it.txnId } }
    var confermaEliminaMovimenti by remember { mutableStateOf(false) }
    var tagSuMovimenti by remember { mutableStateOf(false) }
    if (tagSuMovimenti && onAggiungiTag != null) {
        val etichette = rememberCaricato(iniziale = emptyList<TagNode>()) { categorie.tags(includeArchived = false) }
        SelettoreTagInBlocco(etichette, selezioneMovimenti, onAggiungiTag) { cambiati ->
            if (cambiati) selezioneMovimenti = emptySet()
            tagSuMovimenti = false
        }
        return
    }
    if (confermaEliminaMovimenti && selezioneMovimenti.isNotEmpty()) {
        val quanti = selezioneMovimenti.size
        AlertDialog(
            onDismissRequest = { confermaEliminaMovimenti = false },
            title = { Text(if (quanti == 1) "Eliminare il movimento?" else "Eliminare i $quanti movimenti selezionati?") },
            text = { Text("Spariscono dagli elenchi e dai totali. L'operazione non si annulla.") },
            confirmButton = {
                TextButton(onClick = {
                    (onEliminaTransazioni ?: {})(selezioneMovimenti)
                    selezioneMovimenti = emptySet()
                    confermaEliminaMovimenti = false
                }) { Text("Elimina", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confermaEliminaMovimenti = false }) { Text("Annulla") } },
        )
    }

    // Dal dettaglio di una categoria il tasto indietro torna al riepilogo.
    // Dalla home invece non si intercetta: uscire e' quello che ci si aspetta.
    BackHandler(enabled = aperta != null) { categoriaAperta = null }

    if (aperta != null) {
        val righe = letti.righeCategoria
        DettaglioCategoria(
            categoria = aperta,
            periodo = periodo.describe(dataOggi),
            righe = righe,
            categorie = categorie,
            entrate = sezione == Sezione.ENTRATE,
            onIndietro = { categoriaAperta = null },
            onApri = onApriTransazione,
            onRicategorizzate = onRicategorizzate,
            onEliminaTransazioni = onEliminaTransazioni ?: {},
            onAggiungiTag = onAggiungiTag,
        )
        return
    }

    // Il + sta nella barra in basso (BarraNavigazione), comune a tutte le schede.
    Scaffold { padding ->
        Column(Modifier.fillMaxSize()) {
            BarraSuperiore(
                titolo = "MyBudget",
                sync = sync,
                onSincronizza = onSincronizza,
                azioni = {
                    IconButton(onClick = onCalendario) {
                        Icon(
                            Icons.Rounded.CalendarMonth,
                            contentDescription = "Calendario",
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    IconButton(onClick = onCerca) {
                        Icon(
                            Icons.Rounded.Search,
                            contentDescription = "Cerca movimenti",
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                },
            )

            LazyColumn(
                Modifier.fillMaxSize(),
                state = stato.scorrimento,
                contentPadding = PaddingValues(
                    start = 16.dp, end = 16.dp,
                    top = 8.dp, bottom = padding.calculateBottomPadding() + 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    PannelloPeriodo(
                        periodo = periodo,
                        oggi = dataOggi,
                        onPeriodo = {
                            onPeriodoCambia(it)
                            categoriaAperta = null
                        },
                    )
                }

                if (RiquadroHome.SALDO in riquadri) item {
                    PannelloSaldo(
                        filtro = filtro,
                        elenco = elencoConti,
                        saldo = saldo,
                        riepilogo = riepilogo,
                        simboli = simboli,
                        onFiltro = { filtro = it; categoriaAperta = null },
                    )
                }

                if (RiquadroHome.OBIETTIVI in riquadri && obiettivi.isNotEmpty()) {
                    items(obiettivi, key = { "obiettivo_" + it.categoryId }) { o ->
                        Card(
                            Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        ) { RigaObiettivoCategoria(o.nome, o.avanzamento, Modifier.padding(14.dp)) }
                    }
                }

                item {
                    Spacer(Modifier.height(4.dp))
                    SelettoreSezione(sezione) { sezione = it }
                }

                if (sezione == Sezione.PATRIMONIO) {
                    item {
                        PannelloPatrimonio(
                            elenco = elencoConti,
                            andamento = andamento,
                            simbolo = simboli[elencoConti.baseCurrency]
                                ?: elencoConti.baseCurrency,
                            filtroAttivo = filtro != FiltroConti.Tutti,
                        )
                    }
                } else if (sezione == Sezione.GIROCONTI) {
                    if (giroconti.isEmpty()) {
                        item { NienteQui("Nessun giroconto in questo periodo") }
                    } else {
                        item {
                            Text(
                                "${movimenti(giroconti.size)} · " +
                                    "${importo(giroconti.sumOf { it.amount })} spostati fra i conti, " +
                                    "senza entrare né uscire.",
                                Modifier.padding(bottom = 4.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        items(giroconti, key = { it.txnId }) { g ->
                            RigaGiroconto(g) { onApriTransazione(g.txnId) }
                        }
                    }
                } else {
                    val entrate = sezione == Sezione.ENTRATE
                    val fette = if (entrate) riepilogo.incomeByCategory else riepilogo.expenseByCategory
                    val totale = if (entrate) riepilogo.income else riepilogo.expense
                    val totalePrima = riepilogoPrima?.let {
                        if (entrate) it.income else it.expense
                    }

                    if (precedente != null && RiquadroHome.CONFRONTO in riquadri) {
                        item {
                            ConfrontoPeriodo(
                                adesso = totale,
                                prima = totalePrima,
                                nomePrima = precedente.describe(dataOggi),
                                entrate = entrate,
                            )
                        }
                    }

                    if (fette.isEmpty()) {
                        item {
                            NienteQui(
                                if (entrate) "Nessuna entrata in questo periodo"
                                else "Nessuna spesa in questo periodo"
                            )
                        }
                    } else if (RiquadroHome.GRAFICO in riquadri) {
                        item { GraficoTorta(fette, totale) }
                    }

                    if (!entrate && RiquadroHome.TIPI_SPESA in riquadri && fette.isNotEmpty()) {
                        item(key = "tipi_spesa") {
                            Card(
                                Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            ) { GraficoTipiSpesa(tipiSpesa, Modifier.padding(14.dp)) }
                        }
                    }

                    if (fette.isNotEmpty()) {
                        item(key = "mostra_movimenti") {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "Mostra i movimenti sotto ogni categoria",
                                    Modifier.weight(1f),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Switch(
                                    checked = mostraMovimenti,
                                    onCheckedChange = { mostraMovimenti = it },
                                )
                            }
                        }
                    }

                    if (mostraMovimenti && selezioneMovimenti.isNotEmpty()) {
                        item(key = "barra_selezione") {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("${selezioneMovimenti.size} selezionati", fontWeight = FontWeight.Medium)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    TextButton(onClick = { selezioneMovimenti = emptySet() }) { Text("Annulla") }
                                    if (onAggiungiTag != null) TextButton(onClick = { tagSuMovimenti = true }) { Text("Tag") }
                                    TextButton(onClick = { confermaEliminaMovimenti = true }) {
                                        Text("Elimina", color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }

                    // Il tetto su tutte le uscite, se c'e', sopra le categorie.
                    val complessivo = budgetAttivi.firstOrNull { it.categoryId == null }
                    if (!entrate && complessivo != null) {
                        item(key = "budget_totale") {
                            Card(
                                Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            ) {
                                Column(Modifier.padding(14.dp)) {
                                    Text(complessivo.name, fontWeight = FontWeight.Medium)
                                    Spacer(Modifier.height(8.dp))
                                    BarraBudget(complessivo)
                                }
                            }
                        }
                    }

                    fette.forEachIndexed { posto, fetta ->
                        val chiave = fetta.categoryId ?: "senza"
                        item(key = chiave) {
                            RigaCategoria(
                                fetta = fetta,
                                posizione = posto,
                                totale = totale,
                                budget = if (entrate) emptyList() else budgetPerFamiglia[fetta.categoryId].orEmpty(),
                                onClick = { categoriaAperta = fetta },
                            )
                        }
                        if (mostraMovimenti) {
                            // Stesso filtro del dettaglio: una famiglia che ha
                            // sia uscite sia rimborsi mostra solo il verso della
                            // sezione in cui ci si trova.
                            val righe = movimentiPerFamiglia[fetta.categoryId].orEmpty()
                                .filter { if (entrate) it.amountBase > 0 else it.amountBase < 0 }
                            items(righe, key = { "mov_${chiave}_${it.txnId}" }) { riga ->
                                Box(Modifier.padding(start = 14.dp)) {
                                    RigaMovimento(
                                        riga = riga,
                                        scelta = riga.txnId in selezioneMovimenti,
                                        inSelezione = selezioneMovimenti.isNotEmpty(),
                                        onClick = {
                                            if (selezioneMovimenti.isNotEmpty()) {
                                                selezioneMovimenti =
                                                    if (riga.txnId in selezioneMovimenti) selezioneMovimenti - riga.txnId
                                                    else selezioneMovimenti + riga.txnId
                                            } else onApriTransazione(riga.txnId)
                                        },
                                        onLungo = { selezioneMovimenti = selezioneMovimenti + riga.txnId },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// =============================================================================
//  Che periodo si sta guardando
// =============================================================================

/** I quattro periodi di sempre, gli altri dietro una voce, e le frecce. */
@Composable
internal fun PannelloPeriodo(
    periodo: PeriodSelection,
    oggi: LocalDate,
    onPeriodo: (PeriodSelection) -> Unit,
) {
    var menuAperto by remember { mutableStateOf(false) }
    var scegliIntervallo by remember { mutableStateOf(false) }

    val scelto = periodo as? PeriodSelection.Calendar
    // La voce "Periodo" resta accesa quando si guarda qualcosa che non e' fra i
    // quattro chip: altrimenti nessun chip risulterebbe selezionato e non si
    // capirebbe piu' cosa si sta vedendo.
    val altroAttivo = scelto == null || !scelto.period.primary

    if (scegliIntervallo) {
        val corrente = periodo.range(oggi)
        DialogoIntervallo(
            daIniziale = corrente.from,
            aIniziale = corrente.to,
            onAnnulla = { scegliIntervallo = false },
            onScelto = { da, a ->
                scegliIntervallo = false
                onPeriodo(PeriodSelection.Custom(da, a))
            },
        )
    }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = 6.dp)) {
            // Schede con la sottolineatura invece di pastiglie: cinque voci in
            // pastiglia non ci stavano in riga e l'ultima restava tagliata.
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Period.primary.forEach { p ->
                    SchedaPeriodo(
                        testo = p.label,
                        selezionata = scelto?.period == p,
                        onClick = { onPeriodo(PeriodSelection.Calendar(p)) },
                    )
                }

                Box {
                    // L'etichetta resta "Periodo" anche quando la scelta e'
                    // dentro al menu: "Quadrimestre" non ci sta e verrebbe
                    // tagliato, e quale periodo sia lo dice gia' il titolo qui
                    // sotto. La sottolineatura basta a dire che la scelta e' li'.
                    SchedaPeriodo(
                        testo = "Periodo",
                        selezionata = altroAttivo,
                        onClick = { menuAperto = true },
                    )
                    DropdownMenu(expanded = menuAperto, onDismissRequest = { menuAperto = false }) {
                        Period.secondary.forEach { p ->
                            val attivo = scelto?.period == p
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        p.label,
                                        fontWeight = if (attivo) FontWeight.Bold else FontWeight.Normal,
                                        color = if (attivo) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurface,
                                    )
                                },
                                onClick = {
                                    menuAperto = false
                                    onPeriodo(PeriodSelection.Calendar(p))
                                },
                            )
                        }
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = {
                                val attivo = periodo is PeriodSelection.Custom
                                Text(
                                    "Fra due date…",
                                    fontWeight = if (attivo) FontWeight.Bold else FontWeight.Normal,
                                    color = if (attivo) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurface,
                                )
                            },
                            onClick = { menuAperto = false; scegliIntervallo = true },
                        )
                    }
                }
            }

            Spacer(Modifier.height(2.dp))
            NavigazionePeriodo(
                periodo = periodo,
                oggi = oggi,
                onPeriodo = onPeriodo,
                onApriIntervallo = { scegliIntervallo = true },
            )
        }
    }
}

/**
 * Una scheda del selettore: il nome, e sotto la barretta che dice qual e'
 * quella scelta. La barretta e' larga quanto il testo perche' la Column si
 * dimensiona sul figlio piu' largo, che e' il testo.
 */
@Composable
private fun SchedaPeriodo(testo: String, selezionata: Boolean, onClick: () -> Unit) {
    val tinta = if (selezionata) MaterialTheme.colorScheme.primary
    else MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        // IntrinsicSize.Max e non fillMaxWidth: dentro una Row, fillMaxWidth
        // prende tutta la larghezza disponibile e la prima scheda si mangia la
        // riga. Cosi' invece la colonna e' larga quanto il suo testo, e la
        // barretta sotto lo segue.
        Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClick = onClick)
            .padding(horizontal = 5.dp, vertical = 8.dp)
            .width(IntrinsicSize.Max),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            testo,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (selezionata) FontWeight.SemiBold else FontWeight.Normal,
            color = tinta,
            maxLines = 1,
        )
        Spacer(Modifier.height(5.dp))
        Box(
            Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp))
                .background(if (selezionata) tinta else Color.Transparent)
        )
    }
}

@Composable
private fun NavigazionePeriodo(
    periodo: PeriodSelection,
    oggi: LocalDate,
    onPeriodo: (PeriodSelection) -> Unit,
    onApriIntervallo: () -> Unit,
) {
    val calendario = periodo as? PeriodSelection.Calendar
    val navigabile = periodo.supportsNavigation && calendario != null
    val avanti = periodo.canGoForward(oggi)

    Row(
        Modifier.fillMaxWidth().padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (navigabile) {
            TextButton(onClick = { onPeriodo(calendario.shifted(-1, oggi)) }) { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.ChevronLeft, contentDescription = "Periodo prima") }
        } else {
            Spacer(Modifier.width(12.dp))
        }

        Column(
            Modifier.weight(1f).clickable(enabled = periodo is PeriodSelection.Custom) {
                onApriIntervallo()
            },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                periodo.describe(oggi),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            if (navigabile && !periodo.isCurrent(oggi)) {
                Text(
                    "Torna a oggi",
                    Modifier.clickable { onPeriodo(calendario.copy(offset = 0)) }
                        .padding(top = 2.dp, start = 6.dp, end = 6.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }

        // La freccia in avanti resta al suo posto anche quando non serve, cosi'
        // il titolo non balla da un lato all'altro cambiando periodo.
        if (navigabile) {
            TextButton(onClick = { onPeriodo(calendario.shifted(1, oggi)) }, enabled = avanti) {
                androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.ChevronRight, contentDescription = "Periodo dopo")
            }
        } else {
            Spacer(Modifier.width(12.dp))
        }
    }
}

// =============================================================================
//  Quanto c'e' e quanto si e' mosso
// =============================================================================

/**
 * Quali conti si stanno guardando, il loro saldo, e come si e' mosso nel
 * periodo. Un blocco solo perche' un saldo senza sapere di quali conti e' non
 * vuol dire niente.
 */
@Composable
private fun PannelloSaldo(
    filtro: FiltroConti,
    elenco: AccountsOverview,
    saldo: SelectedBalance,
    riepilogo: HomeSummary,
    simboli: Map<String, String>,
    onFiltro: (FiltroConti) -> Unit,
) {
    val simbolo = simboli[saldo.currency] ?: saldo.currency

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            TendinaConti(filtro = filtro, elenco = elenco, simboli = simboli, onFiltro = onFiltro)

            Spacer(Modifier.height(14.dp))
            Text(
                "SALDO",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                importo(saldo.total, saldo.currency, simbolo),
                style = MaterialTheme.typography.headlineMedium,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                color = if (saldo.total < 0) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurface,
            )
            if (saldo.isFiltered) {
                Text(
                    "${saldo.excluded} conti fuori dal saldo · si decide dentro il conto",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(14.dp))
            HorizontalDivider()
            Spacer(Modifier.height(14.dp))

            Row(Modifier.fillMaxWidth()) {
                Colonna("Entrate", riepilogo.income, positivo = true, modifier = Modifier.weight(1f))
                Box(
                    Modifier.width(1.dp).height(42.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant)
                )
                Colonna("Uscite", riepilogo.expense, positivo = false, modifier = Modifier.weight(1f))
            }

            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    movimenti(riepilogo.movements),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    importoConSegno(riepilogo.balance),
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = if (riepilogo.balance >= 0) verde() else MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

/**
 * Cosa si sta guardando: tutti i conti, quelli di un tipo, o uno solo.
 *
 * Con venti conti la fila di chip era diventata un nastro da scorrere. Una
 * tendina li tiene tutti, li raggruppa per tipo e in piu' fa vedere il saldo
 * di ognuno mentre si sceglie.
 */
@Composable
private fun TendinaConti(
    filtro: FiltroConti,
    elenco: AccountsOverview,
    simboli: Map<String, String>,
    onFiltro: (FiltroConti) -> Unit,
) {
    var aperta by remember { mutableStateOf(false) }

    Box {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                .clickable { aperta = true }
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                filtro.etichetta,
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
            Text("▾", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        DropdownMenu(
            expanded = aperta,
            onDismissRequest = { aperta = false },
            modifier = Modifier.heightIn(max = 420.dp),
        ) {
            DropdownMenuItem(
                text = { Text("Tutti i conti", fontWeight = FontWeight.Medium) },
                onClick = { aperta = false; onFiltro(FiltroConti.Tutti) },
            )
            HorizontalDivider()

            elenco.active.forEach { gruppo ->
                DropdownMenuItem(
                    text = {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                gruppo.typeName,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                "tutti",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    onClick = {
                        aperta = false
                        onFiltro(
                            FiltroConti.Tipo(gruppo.typeName, gruppo.accounts.map { it.id }.toSet())
                        )
                    },
                )
                gruppo.accounts.forEach { conto ->
                    DropdownMenuItem(
                        leadingIcon = {
                            PallinoConto(
                                conto.icon,
                                coloreDaHex(conto.color) ?: MaterialTheme.colorScheme.primary,
                                dimensione = 26,
                            )
                        },
                        text = {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = conto.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f).padding(end = 12.dp),
                                    softWrap = true,
                                )
                                Text(
                                    text = importo(
                                        conto.balance, conto.currency,
                                        simboli[conto.currency] ?: conto.currency,
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 1,
                                    softWrap = false,
                                    color = if (conto.balance < 0) MaterialTheme.colorScheme.error
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                        onClick = { aperta = false; onFiltro(FiltroConti.Uno(conto.name, conto.id)) },
                    )
                }
            }
        }
    }
}

/** Quali conti si stanno guardando in home. */
sealed interface FiltroConti {
    val etichetta: String

    /** Vuoto significa "tutti", ed e' l'unico caso in cui contano le impostazioni. */
    val ids: Set<String>

    data object Tutti : FiltroConti {
        override val etichetta get() = "Tutti i conti"
        override val ids get() = emptySet<String>()
    }

    data class Tipo(val nome: String, override val ids: Set<String>) : FiltroConti {
        override val etichetta get() = nome
    }

    data class Uno(val nome: String, val id: String) : FiltroConti {
        override val etichetta get() = nome
        override val ids get() = setOf(id)
    }
}

@Composable
private fun Colonna(etichetta: String, valore: Long, positivo: Boolean, modifier: Modifier = Modifier) {
    Column(modifier.padding(horizontal = 4.dp)) {
        Text(
            etichetta.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            importo(valore),
            style = MaterialTheme.typography.titleMedium,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            color = if (positivo) verde() else MaterialTheme.colorScheme.error,
        )
    }
}

/** Cosa si sta guardando sotto al riepilogo. */
/**
 * Cosa si sta guardando sotto i totali, e quindi anche che movimento si sta per
 * aggiungere: chi ha appena guardato le entrate del mese e tocca il +, sta per
 * segnare un'entrata. Prima nasceva sempre una spesa, e il tipo andava
 * corretto a mano tutte le volte.
 */
enum class Sezione(val etichetta: String, val tipo: TxnKind) {
    USCITE("Uscite", TxnKind.EXPENSE),
    ENTRATE("Entrate", TxnKind.INCOME),
    GIROCONTI("Giroconti", TxnKind.TRANSFER),

    // Patrimonio non e' un tipo di movimento: e' uno stato, non un flusso, e
    // non c'e' niente che "si aggiunge al patrimonio". Il + da qui apre una
    // spesa, come dalla sezione con cui l'app si apre.
    PATRIMONIO("Patrimonio", TxnKind.EXPENSE),
}

/**
 * Schede sottolineate come il selettore del periodo, e non pastiglie: con
 * quattro voci le pastiglie non ci stavano in riga e la fila scorreva di lato,
 * nascondendo "Patrimonio" a chi non sapeva di dover scorrere.
 */
@Composable
private fun SelettoreSezione(sezione: Sezione, onCambia: (Sezione) -> Unit) {
    Row(Modifier.fillMaxWidth()) {
        Sezione.entries.forEach { s ->
            SchedaSezione(
                testo = s.etichetta,
                selezionata = s == sezione,
                modifier = Modifier.weight(1f),
                onClick = { onCambia(s) },
            )
        }
    }
}

@Composable
private fun SchedaSezione(
    testo: String,
    selezionata: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val tinta = if (selezionata) MaterialTheme.colorScheme.primary
    else MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier.clip(RoundedCornerShape(6.dp)).clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            testo,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (selezionata) FontWeight.SemiBold else FontWeight.Normal,
            color = tinta,
            maxLines = 1,
        )
        Spacer(Modifier.height(5.dp))
        Box(
            Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp))
                .background(if (selezionata) tinta else Color.Transparent)
        )
    }
}

@Composable
private fun NienteQui(testo: String) {
    Box(Modifier.fillMaxWidth().padding(vertical = 40.dp), Alignment.Center) {
        Text(
            testo,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Un giroconto: da dove a dove. L'importo non e' ne' rosso ne' verde, perche'
 * non e' ne' uscito ne' entrato niente.
 */
@Composable
private fun RigaGiroconto(g: TransferRow, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(
            Modifier.padding(14.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(g.fromAccount, fontWeight = FontWeight.Medium)
                    Text(
                        "  →  ",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(g.toAccount, fontWeight = FontWeight.Medium)
                }
                Text(
                    listOfNotNull(
                        dataItaliana(g.date),
                        g.note?.takeIf { it.isNotBlank() },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(12.dp))
            Text(
                importo(g.amount),
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

/**
 * Il colore di una fetta, uno solo per tutta la schermata.
 *
 * Quello della categoria quando ce l'ha; altrimenti uno preso dalla tavolozza
 * in base al posto che occupa. Non un colore unico di ripiego per tutte: nella
 * torta diventerebbero un blocco solo, e la barretta sotto il nome e lo
 * spicchio sopra devono essere lo stesso colore, altrimenti la torta non ha
 * legenda e l'elenco non ha significato.
 */
@Composable
private fun tintaFetta(fetta: CategorySlice, posizione: Int): Color =
    coloreDaHex(fetta.color)
        ?: coloreDaHex(COLORI[posizione % COLORI.size])
        ?: MaterialTheme.colorScheme.primary

/**
 * Com'e' andata rispetto al periodo prima.
 *
 * Il segno da solo non basta a dire se e' una buona notizia: spendere il dodici
 * per cento in meno e incassare il dodici per cento in meno sono due cose
 * opposte, quindi il colore guarda anche di quale delle due si sta parlando.
 */
@Composable
private fun ConfrontoPeriodo(adesso: Long, prima: Long?, nomePrima: String, entrate: Boolean) {
    // Prima non c'era niente: qualunque cifra di adesso sarebbe un aumento
    // infinito, e "+∞%" non lo legge nessuno. Se non c'e' niente nemmeno
    // adesso, non c'e' proprio niente da dire.
    val scarto = prima?.let { variazione(adesso, it) }
    val frase = when {
        prima == null -> return
        scarto == null && adesso == 0L -> return
        scarto == null -> "In $nomePrima non c'era niente"
        scarto == 0 -> "Come $nomePrima"
        scarto > 0 -> "+$scarto% rispetto a $nomePrima"
        else -> "$scarto% rispetto a $nomePrima"
    }

    val aumenta = (scarto ?: 0) > 0
    val tinta = when {
        scarto == null || scarto == 0 -> MaterialTheme.colorScheme.onSurfaceVariant
        aumenta == entrate -> verde()
        else -> MaterialTheme.colorScheme.error
    }

    Row(
        Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(frase, style = MaterialTheme.typography.bodySmall, color = tinta)
        if (prima > 0) {
            Text(
                importo(prima),
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * La torta delle categorie.
 *
 * Senza legenda apposta: gli spicchi sono nello stesso ordine e negli stessi
 * colori delle righe qui sotto, che dicono gia' nome, importo e quanti
 * movimenti. Una legenda ripeterebbe l'elenco a mezzo centimetro di distanza.
 *
 * Nessuno spicchio viene accorpato in un "Altro": una fetta che nella torta
 * non ha corrispondenza nell'elenco e' proprio quello che rende un grafico
 * illeggibile. Le categorie piccole restano schegge, che e' la verita'.
 */
@Composable
private fun GraficoTorta(fette: List<CategorySlice>, totale: Long) {
    if (totale <= 0 || fette.isEmpty()) return

    val tinte = fette.mapIndexed { posto, fetta -> tintaFetta(fetta, posto) }
    val sfondo = MaterialTheme.colorScheme.surface
    // Il disegno entra da fermo: gli spicchi si aprono in senso orario invece
    // di comparire tutti insieme, come fanno gia' le barrette sotto i nomi.
    val apertura by animateFloatAsState(
        targetValue = 1f,
        animationSpec = tween(500),
        label = "torta",
    )

    Card(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) {
            Canvas(Modifier.size(190.dp)) {
                val lato = minOf(size.width, size.height)
                val angolo = Size(lato, lato)
                val origine = Offset((size.width - lato) / 2f, (size.height - lato) / 2f)

                // Si parte dall'alto e si gira in senso orario, come si legge
                // un orologio: -90 gradi perche' per il disegno lo zero e' a
                // destra.
                var inizio = -90f
                fette.forEachIndexed { posto, fetta ->
                    val ampiezza = fetta.share(totale) * 360f * apertura
                    drawArc(
                        color = tinte[posto],
                        startAngle = inizio,
                        sweepAngle = ampiezza,
                        useCenter = true,
                        topLeft = origine,
                        size = angolo,
                    )
                    // Un filo del colore della scheda fra uno spicchio e
                    // l'altro: due categorie di colore vicino, attaccate,
                    // sembrerebbero una sola.
                    drawArc(
                        color = sfondo,
                        startAngle = inizio,
                        sweepAngle = ampiezza,
                        useCenter = true,
                        topLeft = origine,
                        size = angolo,
                        style = Stroke(width = 2f),
                    )
                    inizio += ampiezza
                }
            }
        }
    }
}

@Composable
private fun RigaCategoria(
    fetta: CategorySlice,
    /** Il posto che occupa nell'elenco: da li' esce il colore, quando non ne ha uno. */
    posizione: Int,
    totale: Long,
    /** I budget di questa famiglia (sua o delle sottocategorie): una barra per ciascuno. */
    budget: List<it.mybudget.core.budget.BudgetView> = emptyList(),
    onClick: () -> Unit,
) {
    val quota by animateFloatAsState(fetta.share(totale), label = "quota")
    val tinta = tintaFetta(fetta, posizione)

    Card(
        Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    IconaCategoria(fetta.icon, tinta)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(fetta.name, fontWeight = FontWeight.Medium)
                        Text(
                            "${fetta.movements} mov. · media ${importo(fetta.averagePerMovement)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Text(
                    importo(fetta.amount),
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Box(
                    Modifier.fillMaxWidth(quota).height(4.dp)
                        .clip(RoundedCornerShape(2.dp)).background(tinta)
                )
            }
            budget.forEach { b ->
                Spacer(Modifier.height(10.dp))
                // Il nome solo per le sottocategorie: sulla radice e' gia' il titolo.
                if (b.categoryId != fetta.categoryId) {
                    Text(b.categoryName ?: b.name, style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.height(4.dp))
                }
                BarraBudget(b)
            }
        }
    }
}

/**
 * I movimenti di una categoria, dal piu' recente al piu' vecchio.
 * Le sottocategorie sono comprese: toccando "Alimentari" ci si aspetta di
 * vedere anche la spesa al supermercato.
 */
@Composable
private fun DettaglioCategoria(
    categoria: CategorySlice,
    periodo: String,
    righe: List<TxnRow>,
    categorie: CategoryService,
    entrate: Boolean,
    onIndietro: () -> Unit,
    onApri: (String) -> Unit,
    onRicategorizzate: () -> Unit,
    onEliminaTransazioni: (Set<String>) -> Unit,
    onAggiungiTag: ((Set<String>, Set<String>) -> Int)?,
) {
    // La selezione multipla si accende tenendo premuta una riga, come ci si
    // aspetta da un elenco. Un pulsante fisso "seleziona" starebbe li' a
    // ingombrare tutte le volte che non serve, che sono quasi tutte.
    var selezione by rememberSelezione(righe) { r -> r.map { it.txnId } }
    var scegliCategoria by remember { mutableStateOf(false) }
    var scegliTag by remember { mutableStateOf(false) }
    var confermaEliminaBulk by remember { mutableStateOf(false) }
    var esito by remember { mutableStateOf<String?>(null) }
    val inSelezione = selezione.isNotEmpty()
    val dataOggi = remember { oggi() }
    val perGiorno = remember(righe) {
        righe.groupBy { it.date }.toList().sortedByDescending { it.first }
    }

    BackHandler(enabled = inSelezione) { selezione = emptySet() }

    if (scegliCategoria) {
        SelettoreDoveSpostare(
            albero = categorie.tree(
                if (entrate) CategoryKind.INCOME else CategoryKind.EXPENSE,
                includeArchived = false,
            ),
            quanti = selezione.size,
            onChiudi = { scegliCategoria = false },
            onScegli = { nuova ->
                // Si spostano le voci dei movimenti scelti che stanno dentro
                // questa categoria, non i movimenti interi: di una spesa divisa
                // le voci nelle altre categorie restano dove sono.
                val daSpostare = righe.filter { it.txnId in selezione }
                    .flatMap { it.lineIds }.toSet()
                val quante = categorie.recategorise(daSpostare, nuova.id)
                scegliCategoria = false
                selezione = emptySet()
                esito = "$quante " +
                    (if (quante == 1) "movimento spostato" else "movimenti spostati") +
                    " in " + nuova.name + "."
                onRicategorizzate()
            },
        )
        return
    }

    if (scegliTag && onAggiungiTag != null) {
        SelettoreTag(
            tutti = remember { categorie.tags(includeArchived = false) },
            scelti = emptySet(),
            onConferma = { tagIds ->
                val quanti = onAggiungiTag(selezione, tagIds)
                scegliTag = false
                if (quanti > 0) {
                    selezione = emptySet()
                    esito = if (quanti == 1) "Tag aggiunti al movimento." else "Tag aggiunti a $quanti movimenti."
                }
            },
            onChiudi = { scegliTag = false },
        )
        return
    }

    if (confermaEliminaBulk && selezione.isNotEmpty()) {
        val quanti = selezione.size
        AlertDialog(
            onDismissRequest = { confermaEliminaBulk = false },
            title = {
                Text(if (quanti == 1) "Eliminare il movimento?" else "Eliminare i movimenti selezionati?")
            },
            text = {
                Text(
                    if (quanti == 1) "Il movimento selezionato verrà eliminato definitivamente. L'operazione non si annulla."
                    else "Verranno eliminati $quanti movimenti selezionati. L'operazione non si annulla."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onEliminaTransazioni(selezione)
                    selezione = emptySet()
                    confermaEliminaBulk = false
                    esito = if (quanti == 1) "Movimento eliminato." else "$quanti movimenti eliminati."
                }) {
                    Text(if (quanti == 1) "Elimina" else "Elimina tutti", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confermaEliminaBulk = false }) {
                    Text("Annulla")
                }
            },
        )
    }

    Scaffold(
        bottomBar = {
            if (inSelezione) {
                // Su due righe: su una sola, con tre pulsanti, "Elimina" finiva
                // schiacciato a una lettera per riga.
                Surface(tonalElevation = 3.dp) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${selezione.size} selezionati",
                                Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            TextButton(onClick = { selezione = righe.map { it.txnId }.toSet() }) { Text("Tutti") }
                            TextButton(onClick = { selezione = emptySet() }) { Text("Annulla") }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { scegliCategoria = true }, Modifier.weight(1f)) { Text("Categoria", maxLines = 1) }
                            if (onAggiungiTag != null) {
                                OutlinedButton(onClick = { scegliTag = true }, Modifier.weight(1f)) { Text("Tag", maxLines = 1) }
                            }
                            Button(
                                onClick = { confermaEliminaBulk = true },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            ) {
                                Text("Elimina", maxLines = 1)
                            }
                        }
                    }
                }
            }
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp, top = 16.dp,
                bottom = padding.calculateBottomPadding() + 16.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item {
                Spacer(Modifier.height(16.dp))
                TextButton(onClick = onIndietro) { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.ChevronLeft, contentDescription = null); Text("Indietro") }
                Spacer(Modifier.height(4.dp))
                Text(
                    categoria.name,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "$periodo · ${movimenti(righe.size)} · ${importo(categoria.amount)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                esito?.let {
                    Spacer(Modifier.height(10.dp))
                    Box(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.secondaryContainer).padding(12.dp)
                    ) {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
                if (!inSelezione && righe.isNotEmpty()) {
                    Text(
                        "Tieni premuto un movimento per sceglierne più di uno.",
                        Modifier.padding(top = 8.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(8.dp))
            }

            perGiorno.forEach { (giorno, righeGiorno) ->
                val subtotaleGiorno = righeGiorno.sumOf { it.amountBase }
                item(key = "hdr_${giorno}") {
                    IntestazioneGiorno(
                        epochDay = giorno,
                        oggi = dataOggi,
                        subtotale = subtotaleGiorno,
                    )
                }
                items(righeGiorno, key = { it.txnId }) { riga ->
                    RigaMovimento(
                        riga = riga,
                        scelta = riga.txnId in selezione,
                        inSelezione = inSelezione,
                        onClick = {
                            if (inSelezione) {
                                selezione = if (riga.txnId in selezione) selezione - riga.txnId
                                else selezione + riga.txnId
                            } else onApri(riga.txnId)
                        },
                        onLungo = { selezione = selezione + riga.txnId },
                    )
                }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun RigaMovimento(
    riga: TxnRow,
    scelta: Boolean,
    inSelezione: Boolean,
    onClick: () -> Unit,
    onLungo: () -> Unit,
) {
    Card(
        Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLungo),
        colors = CardDefaults.cardColors(
            containerColor = if (scelta) MaterialTheme.colorScheme.secondaryContainer
            else MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Row(
            Modifier.padding(14.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (inSelezione) {
                Text(if (scelta) "☑" else "☐", Modifier.padding(end = 12.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    riga.titolo(),
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    listOfNotNull(
                        dataItaliana(riga.date),
                        riga.accountName.takeIf { it.isNotBlank() },
                        riga.categoryName,
                        // Un rimborso da centosessanta e' un movimento solo, ma
                        // dentro ha tre voci: dirlo qui evita di chiedersi
                        // perche' l'importo non torna con nessuna di loro.
                        "${riga.voci} voci".takeIf { riga.voci > 1 },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // I tag non entrano nella riga puntata sopra: quella dice dove
                // e quando, i tag dicono a cosa apparteneva, e mescolarli
                // renderebbe entrambe le cose piu' difficili da leggere.
                if (riga.tags.isNotEmpty()) {
                    Spacer(Modifier.height(5.dp))
                    FilaTag(riga.tags, piccola = true)
                }
            }
            Text(
                importo(kotlin.math.abs(riga.amountBase)),
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

/** L'albero delle categorie, per dire dove vanno quelle selezionate. */
@Composable
private fun SelettoreDoveSpostare(
    albero: List<CategoryNode>,
    quanti: Int,
    onChiudi: () -> Unit,
    onScegli: (CategoryNode) -> Unit,
) {
    // La stessa casella che c'e' nell'inserimento: e' lo stesso elenco di
    // settanta categorie, e chi sta spostando sa gia' come si chiama quella
    // dove vuole andare.
    var cerca by remember { mutableStateOf("") }
    val trovate = remember(albero, cerca) { cercaNellAlbero(albero, cerca) }

    Surface(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            item {
                IntestazioneSelettore("Sposta in", onChiudi)
                Text(
                    "$quanti " + (if (quanti == 1) "movimento" else "movimenti") +
                        " da spostare.",
                    Modifier.padding(bottom = 8.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                CasellaRicerca(cerca) { cerca = it }
                Spacer(Modifier.height(6.dp))
            }

            if (cerca.isNotBlank()) {
                if (trovate.isEmpty()) {
                    item { NessunRisultato("Nessuna categoria si chiama così.") }
                }
                items(trovate, key = { it.categoria.id }) { trovata ->
                    RigaCategoriaTrovata(trovata) { onScegli(trovata.categoria) }
                }
                return@LazyColumn
            }

            items(albero, key = { it.id }) { famiglia ->
                val tinta = coloreDaHex(famiglia.color) ?: MaterialTheme.colorScheme.primary
                Column(Modifier.padding(vertical = 4.dp)) {
                    Card(Modifier.fillMaxWidth().clickable { onScegli(famiglia) }) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            IconaCategoria(famiglia.icon, tinta)
                            Spacer(Modifier.width(12.dp))
                            Text(famiglia.name, fontWeight = FontWeight.Medium)
                        }
                    }
                    famiglia.children.forEach { figlia ->
                        Row(
                            Modifier.fillMaxWidth().clickable { onScegli(figlia) }
                                .padding(start = 26.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconaCategoria(figlia.icon ?: famiglia.icon, tinta, dimensione = 24)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                figlia.name,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

