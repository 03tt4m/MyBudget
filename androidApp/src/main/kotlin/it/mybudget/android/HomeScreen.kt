package it.mybudget.android

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.mybudget.core.account.AccountService
import it.mybudget.core.category.CategoryNode
import it.mybudget.core.category.CategoryService
import it.mybudget.core.account.AccountsOverview
import it.mybudget.core.account.SelectedBalance
import it.mybudget.core.home.CategorySlice
import it.mybudget.core.model.CategoryKind
import it.mybudget.core.home.HomeRepository
import it.mybudget.core.home.HomeSummary
import it.mybudget.core.home.Period
import it.mybudget.core.home.PeriodSelection
import it.mybudget.core.home.TransferRow
import it.mybudget.core.home.TxnRow
import it.mybudget.core.home.oggi
import kotlinx.datetime.LocalDate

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
    /** Su cosa si apre: la scelta fatta nelle impostazioni. */
    periodoIniziale: Period,
    onApriMenu: () -> Unit,
    onNuovaTransazione: (LocalDate) -> Unit,
    onApriTransazione: (String) -> Unit,
    onRicategorizzate: () -> Unit,
) {
    var periodo by remember {
        mutableStateOf<PeriodSelection>(PeriodSelection.Calendar(periodoIniziale))
    }
    var filtro by remember { mutableStateOf<FiltroConti>(FiltroConti.Tutti) }
    var categoriaAperta by remember { mutableStateOf<CategorySlice?>(null) }
    var sezione by remember { mutableStateOf(Sezione.USCITE) }

    val dataOggi = remember { oggi() }
    val intervallo = remember(periodo) { periodo.range(dataOggi) }
    val elencoConti = remember(revisione) { conti.overview() }
    val simboli = remember { conti.currencies().associate { it.code to (it.symbol ?: it.code) } }

    val riepilogo = remember(intervallo, filtro, revisione) { home.summary(intervallo, filtro.ids) }
    val saldo = remember(filtro, revisione) { conti.balanceFor(filtro.ids) }
    val giroconti = remember(intervallo, filtro, revisione) { home.transfers(intervallo, filtro.ids) }

    val aperta = categoriaAperta
    // Dal dettaglio di una categoria il tasto indietro torna al riepilogo.
    // Dalla home invece non si intercetta: uscire e' quello che ci si aspetta.
    BackHandler(enabled = aperta != null) { categoriaAperta = null }

    if (aperta != null) {
        val righe = remember(aperta, intervallo, filtro, revisione, sezione) {
            home.transactions(intervallo, aperta.categoryId, filtro.ids)
                .filter { if (sezione == Sezione.ENTRATE) it.amountBase > 0 else it.amountBase < 0 }
        }
        DettaglioCategoria(
            categoria = aperta,
            periodo = periodo.describe(dataOggi),
            righe = righe,
            categorie = categorie,
            entrate = sezione == Sezione.ENTRATE,
            onIndietro = { categoriaAperta = null },
            onApri = onApriTransazione,
            onRicategorizzate = onRicategorizzate,
        )
        return
    }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(onClick = { onNuovaTransazione(periodo.suggestedDate(dataOggi)) }) {
                Text("+", style = MaterialTheme.typography.headlineSmall)
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize()) {
            BarraSuperiore(titolo = "MyBudget", onApriMenu = onApriMenu)

            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp, end = 16.dp,
                    top = 8.dp, bottom = padding.calculateBottomPadding() + 96.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    PannelloPeriodo(
                        periodo = periodo,
                        oggi = dataOggi,
                        onPeriodo = { periodo = it; categoriaAperta = null },
                    )
                }

                item {
                    PannelloSaldo(
                        filtro = filtro,
                        elenco = elencoConti,
                        saldo = saldo,
                        riepilogo = riepilogo,
                        simboli = simboli,
                        onFiltro = { filtro = it; categoriaAperta = null },
                    )
                }

                item {
                    Spacer(Modifier.height(4.dp))
                    SelettoreSezione(sezione) { sezione = it }
                }

                if (sezione == Sezione.GIROCONTI) {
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

                    if (fette.isEmpty()) {
                        item {
                            NienteQui(
                                if (entrate) "Nessuna entrata in questo periodo"
                                else "Nessuna spesa in questo periodo"
                            )
                        }
                    }

                    items(fette, key = { it.categoryId ?: "senza" }) { fetta ->
                        RigaCategoria(
                            fetta = fetta,
                            totale = totale,
                            entrata = entrate,
                            onClick = { categoriaAperta = fetta },
                        )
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
private fun PannelloPeriodo(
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
            TextButton(onClick = { onPeriodo(calendario.shifted(-1, oggi)) }) { Text("‹") }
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
                Text("›")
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
                                Text(conto.name, style = MaterialTheme.typography.bodyMedium)
                                Spacer(Modifier.width(16.dp))
                                Text(
                                    importo(
                                        conto.balance, conto.currency,
                                        simboli[conto.currency] ?: conto.currency,
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace,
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
enum class Sezione(val etichetta: String) {
    USCITE("Uscite"),
    ENTRATE("Entrate"),
    GIROCONTI("Giroconti"),
}

@Composable
private fun SelettoreSezione(sezione: Sezione, onCambia: (Sezione) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Sezione.entries.forEach { s ->
            FilterChip(
                selected = s == sezione,
                onClick = { onCambia(s) },
                label = { Text(s.etichetta) },
            )
        }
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

@Composable
private fun RigaCategoria(
    fetta: CategorySlice,
    totale: Long,
    entrata: Boolean,
    onClick: () -> Unit,
) {
    val quota by animateFloatAsState(fetta.share(totale), label = "quota")
    val tinta = coloreDaHex(fetta.color)
        ?: if (entrata) verde() else MaterialTheme.colorScheme.primary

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
) {
    // La selezione multipla si accende tenendo premuta una riga, come ci si
    // aspetta da un elenco. Un pulsante fisso "seleziona" starebbe li' a
    // ingombrare tutte le volte che non serve, che sono quasi tutte.
    var selezione by remember(righe) { mutableStateOf(emptySet<String>()) }
    var scegliCategoria by remember { mutableStateOf(false) }
    var esito by remember { mutableStateOf<String?>(null) }
    val inSelezione = selezione.isNotEmpty()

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

    Scaffold(
        bottomBar = {
            if (inSelezione) {
                Surface(tonalElevation = 3.dp) {
                    Row(
                        Modifier.fillMaxWidth().padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "${selezione.size} selezionati",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { selezione = emptySet() }) { Text("Annulla") }
                            Spacer(Modifier.width(4.dp))
                            Button(onClick = { scegliCategoria = true }) { Text("Sposta in…") }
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
                TextButton(onClick = onIndietro) { Text("‹  Indietro") }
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

            items(righe, key = { it.txnId }) { riga ->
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
                    riga.note?.takeIf { it.isNotBlank() } ?: "(senza nota)",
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
