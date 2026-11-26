package it.mybudget.android

import it.mybudget.core.category.PianoCategorieService
import it.mybudget.core.category.TipoSpesa
import it.mybudget.ui.GraficoTipiSpesa
import it.mybudget.ui.*

import android.content.Intent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TrendingDown
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.mybudget.core.home.DateRange
import it.mybudget.core.home.Period
import it.mybudget.core.home.oggi
import it.mybudget.core.model.TxnKind
import it.mybudget.core.stats.CategoryStat
import it.mybudget.core.stats.MonthlyTrendPoint
import it.mybudget.core.stats.StatsKpis
import it.mybudget.core.stats.StatsService
import it.mybudget.core.stats.TopTxn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlin.math.roundToInt

private enum class TipoPeriodoStats(val etichetta: String) {
    MESE("Mese"),
    ANNO("Anno"),
    ULTIMI_3_MESI("Ultimi 3 mesi"),
    ULTIMI_12_MESI("12 mesi"),
    PERSONALIZZATO("Personalizzato"),
}

private enum class SezioneStats(val etichetta: String) {
    CATEGORIE("Categorie"),
    CONFRONTO("Confronto MoM"),
    ANDAMENTO("Storico 12M"),
    TOP_SPESE("Top Movimenti"),
}

/** Tutti i numeri della schermata statistiche per un periodo. */
class DatiStatistiche(
    versione: Flow<Long>,
    private val stats: StatsService,
    private val piani: PianoCategorieService,
) : DatiSchermata<DatiStatistiche.Filtro?, DatiStatistiche.Stato>(versione, null, VUOTO) {
    data class Filtro(val periodo: DateRange, val precedente: DateRange?, val conGiroconti: Boolean)
    data class Stato(
        val kpis: StatsKpis,
        val categorie: List<CategoryStat>,
        val andamento: List<MonthlyTrendPoint>,
        val tipiSpesa: Map<TipoSpesa?, Long>,
        val topSpese: List<TopTxn>,
    )

    override fun carica(p: Filtro?): Stato {
        if (p == null) return VUOTO
        val g = p.conGiroconti
        return Stato(
            kpis = stats.kpis(range = p.periodo, previousRange = p.precedente, includeTransfers = g),
            categorie = stats.categoryBreakdown(range = p.periodo, kind = TxnKind.EXPENSE, includeTransfers = g),
            andamento = stats.monthlyTrends(months = 12, toDate = p.periodo.to, includeTransfers = g),
            tipiSpesa = piani.ripartizione(p.periodo),
            topSpese = stats.topTransactions(range = p.periodo, kind = TxnKind.EXPENSE, limit = 5, includeTransfers = g),
        )
    }

    private companion object {
        val VUOTO = Stato(
            StatsKpis(
                totalIncome = 0, totalExpense = 0, netSavings = 0, savingsRate = 0.0,
                dailyAverageExpense = 0, previousTotalIncome = null, previousTotalExpense = null,
                expenseVariationPercent = null, incomeVariationPercent = null, transactionCount = 0,
                baseCurrency = "EUR",
            ),
            emptyList(), emptyList(), emptyMap(), emptyList(),
        )
    }
}

@Composable
fun SchermataStatistiche(
    stats: StatsService,
    piani: PianoCategorieService,
    onApriTransazione: (String) -> Unit,
) {
    val dataOggi = remember { oggi() }
    var tipoPeriodo by remember { mutableStateOf(TipoPeriodoStats.MESE) }
    var meseSelezionato by remember { mutableIntStateOf(dataOggi.month.ordinal + 1) }
    var annoSelezionato by remember { mutableIntStateOf(dataOggi.year) }
    var annoInteroSelezionato by remember { mutableIntStateOf(dataOggi.year) }
    var datePersonalizzate by remember { mutableStateOf(dataOggi to dataOggi) }
    var mostraDialogoMeseAnno by remember { mutableStateOf(false) }
    var mostraDialogoAnno by remember { mutableStateOf(false) }
    var mostraDialogoIntervallo by remember { mutableStateOf(false) }
    var includiGiroconti by remember { mutableStateOf(false) }

    var sezioneScelta by remember { mutableStateOf(SezioneStats.CATEGORIE) }

    val intervalli = remember(tipoPeriodo, meseSelezionato, annoSelezionato, annoInteroSelezionato, datePersonalizzate, dataOggi) {
        calcolaIntervallo(tipoPeriodo, meseSelezionato, annoSelezionato, annoInteroSelezionato, datePersonalizzate, dataOggi)
    }
    val range = intervalli.first
    val previousRange = intervalli.second

    val etichettaPeriodo = remember(tipoPeriodo, meseSelezionato, annoSelezionato, annoInteroSelezionato, datePersonalizzate, range) {
        when (tipoPeriodo) {
            TipoPeriodoStats.MESE -> {
                val nomeMese = Period.mese(meseSelezionato).replaceFirstChar { it.uppercase() }
                "$nomeMese $annoSelezionato"
            }
            TipoPeriodoStats.ANNO -> "Anno $annoInteroSelezionato"
            TipoPeriodoStats.ULTIMI_3_MESI -> "Ultimi 3 mesi"
            TipoPeriodoStats.ULTIMI_12_MESI -> "Ultimi 12 mesi"
            TipoPeriodoStats.PERSONALIZZATO -> "${dataItaliana(range.from)} – ${dataItaliana(range.to)}"
        }
    }

    val dati = datiSchermata(DatiStatistiche::class.java) { DatiStatistiche(it, stats, piani) }
    val stato by dati.osserva(DatiStatistiche.Filtro(range, previousRange, includiGiroconti))
    val kpis = stato.kpis
    val categorie = stato.categorie
    val trends = stato.andamento
    val tipiSpesa = stato.tipiSpesa
    val topSpese = stato.topSpese

    val context = LocalContext.current

    Column(Modifier.fillMaxSize()) {
        BarraSuperiore(
            titolo = SezioneMenu.STATISTICHE.titolo,
            azioni = {
                IconButton(
                    onClick = {
                        condividiReport(
                            context = context,
                            periodo = "$etichettaPeriodo (${dataItaliana(range.from)} – ${dataItaliana(range.to)})",
                            kpis = kpis,
                            categorie = categorie,
                            topSpese = topSpese,
                        )
                    }
                ) {
                    Icon(
                        Icons.Rounded.Share,
                        contentDescription = "Condividi report",
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        )

        // Selettore Periodo orizzontale
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TipoPeriodoStats.entries.forEach { p ->
                FilterChip(
                    selected = p == tipoPeriodo,
                    onClick = { tipoPeriodo = p },
                    label = { Text(p.etichetta) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                )
            }

            FilterChip(
                selected = includiGiroconti,
                onClick = { includiGiroconti = !includiGiroconti },
                label = { Text(if (includiGiroconti) "Giroconti inclusi" else "Giroconti esclusi") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onTertiaryContainer,
                ),
            )
        }

        // Barra interattiva per Mese / Anno / Personalizzato
        if (tipoPeriodo == TipoPeriodoStats.MESE || tipoPeriodo == TipoPeriodoStats.ANNO || tipoPeriodo == TipoPeriodoStats.PERSONALIZZATO) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(10.dp)),
            ) {
                Column(Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                    when (tipoPeriodo) {
                        TipoPeriodoStats.MESE -> {
                            val nomeMese = Period.mese(meseSelezionato).replaceFirstChar { it.uppercase() }
                            val eMeseCorrente = (meseSelezionato == dataOggi.month.ordinal + 1 && annoSelezionato == dataOggi.year)

                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TextButton(onClick = {
                                    if (meseSelezionato == 1) {
                                        if (annoSelezionato > 2015) {
                                            annoSelezionato--
                                            meseSelezionato = 12
                                        }
                                    } else {
                                        meseSelezionato--
                                    }
                                }) {
                                    Text("‹", style = MaterialTheme.typography.titleLarge)
                                }

                                Column(
                                    Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { mostraDialogoMeseAnno = true }
                                        .padding(vertical = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            "$nomeMese $annoSelezionato",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text("▾", style = MaterialTheme.typography.labelMedium)
                                    }
                                    Text(
                                        "${dataItaliana(range.from)} – ${dataItaliana(range.to)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }

                                TextButton(onClick = {
                                    if (meseSelezionato == 12) {
                                        annoSelezionato++
                                        meseSelezionato = 1
                                    } else {
                                        meseSelezionato++
                                    }
                                }) {
                                    Text("›", style = MaterialTheme.typography.titleLarge)
                                }
                            }

                            if (!eMeseCorrente) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    "Torna a questo mese",
                                    modifier = Modifier
                                        .align(Alignment.CenterHorizontally)
                                        .clickable {
                                            meseSelezionato = dataOggi.month.ordinal + 1
                                            annoSelezionato = dataOggi.year
                                        }
                                        .padding(vertical = 2.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }

                        TipoPeriodoStats.ANNO -> {
                            val eAnnoCorrente = (annoInteroSelezionato == dataOggi.year)

                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TextButton(onClick = {
                                    if (annoInteroSelezionato > 2015) annoInteroSelezionato--
                                }) {
                                    Text("‹", style = MaterialTheme.typography.titleLarge)
                                }

                                Column(
                                    Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { mostraDialogoAnno = true }
                                        .padding(vertical = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            "Anno $annoInteroSelezionato",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text("▾", style = MaterialTheme.typography.labelMedium)
                                    }
                                    Text(
                                        "${dataItaliana(range.from)} – ${dataItaliana(range.to)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }

                                TextButton(onClick = { annoInteroSelezionato++ }) {
                                    Text("›", style = MaterialTheme.typography.titleLarge)
                                }
                            }

                            if (!eAnnoCorrente) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    "Torna a quest'anno",
                                    modifier = Modifier
                                        .align(Alignment.CenterHorizontally)
                                        .clickable { annoInteroSelezionato = dataOggi.year }
                                        .padding(vertical = 2.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }

                        TipoPeriodoStats.PERSONALIZZATO -> {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    etichettaPeriodo,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                )
                                Button(onClick = { mostraDialogoIntervallo = true }) {
                                    Text("Scegli date…")
                                }
                            }
                        }
                        else -> {}
                    }
                }
            }
        }

        if (mostraDialogoMeseAnno) {
            DialogoScegliMeseAnno(
                annoIniziale = annoSelezionato,
                meseIniziale = meseSelezionato,
                annoMassimo = dataOggi.year + 1,
                meseMassimo = 12,
                onAnnulla = { mostraDialogoMeseAnno = false },
                onScelta = { a, m ->
                    annoSelezionato = a
                    meseSelezionato = m
                    mostraDialogoMeseAnno = false
                },
            )
        }

        if (mostraDialogoAnno) {
            DialogoScegliAnno(
                annoIniziale = annoInteroSelezionato,
                annoMassimo = dataOggi.year + 1,
                onAnnulla = { mostraDialogoAnno = false },
                onScelta = { a ->
                    annoInteroSelezionato = a
                    mostraDialogoAnno = false
                },
            )
        }

        if (mostraDialogoIntervallo) {
            DialogoIntervallo(
                daIniziale = datePersonalizzate.first,
                aIniziale = datePersonalizzate.second,
                onAnnulla = { mostraDialogoIntervallo = false },
                onScelto = { da, a ->
                    datePersonalizzate = da to a
                    mostraDialogoIntervallo = false
                },
            )
        }

        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 1. Griglia KPI
            item {
                GrigliaKpi(kpis = kpis, simboloValuta = "€")
            }

            // 2. Tab switcher per sezioni grafiche
            item {
                TabRow(
                    selectedTabIndex = sezioneScelta.ordinal,
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    contentColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)),
                ) {
                    SezioneStats.entries.forEach { s ->
                        Tab(
                            selected = s == sezioneScelta,
                            onClick = { sezioneScelta = s },
                            text = {
                                Text(
                                    s.etichetta,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontSize = 11.sp,
                                    fontWeight = if (s == sezioneScelta) FontWeight.Bold else FontWeight.Normal,
                                )
                            },
                        )
                    }
                }
            }

            // 3. Contenuto della sezione scelta
            when (sezioneScelta) {
                SezioneStats.CONFRONTO -> {
                    item {
                        CardConfrontoMoM(
                            kpis = kpis,
                            periodo = etichettaPeriodo,
                        )
                    }
                }

                SezioneStats.CATEGORIE -> {
                    item {
                        Card(
                            Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                        ) {
                            Column(Modifier.padding(16.dp)) {
                                Text(
                                    "Ripartizione Uscite",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    "${importo(kpis.totalExpense)} totali su ${kpis.transactionCount} movimenti",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(Modifier.height(16.dp))

                                if (categorie.isEmpty()) {
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .height(160.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            "Nessuna spesa nel periodo selezionato",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                } else {
                                    GraficoDonut(categorie = categorie, totale = kpis.totalExpense)
                                }
                            }
                        }
                    }

                    item {
                        Card(
                            Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                        ) {
                            Column(Modifier.padding(16.dp)) {
                                Text("Necessarie, discrezionali, risparmio", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(12.dp))
                                GraficoTipiSpesa(tipiSpesa)
                            }
                        }
                    }

                    if (categorie.isNotEmpty()) {
                        item {
                            Text(
                                "Dettaglio per Categoria",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
                            )
                        }

                        itemsIndexed(categorie, key = { _, it -> it.categoryId }) { index, cat ->
                            RigaCategoriaStat(
                                stat = cat,
                                colore = COLORI_GRAFICO[index % COLORI_GRAFICO.size],
                            )
                        }
                    }
                }

                SezioneStats.ANDAMENTO -> {
                    item {
                        Card(
                            Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                        ) {
                            Column(Modifier.padding(16.dp)) {
                                Text(
                                    "Entrate vs Uscite (Ultimi 12 mesi)",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    "Confronto mensile entrate (verde) e uscite (rosso)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(Modifier.height(20.dp))

                                if (trends.isEmpty()) {
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .height(180.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text("Nessun dato storico disponibile", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                } else {
                                    GraficoBarreMensile(trends = trends)
                                }
                            }
                        }
                    }

                    item {
                        Card(
                            Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                        ) {
                            Column(Modifier.padding(16.dp)) {
                                Text(
                                    "Riepilogo Storico Mese per Mese",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Spacer(Modifier.height(10.dp))
                                trends.reversed().forEach { t ->
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 6.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(t.label, fontWeight = FontWeight.Medium, modifier = Modifier.width(80.dp))
                                        Column(horizontalAlignment = Alignment.End) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                                Text(
                                                    "+${importo(t.income)}",
                                                    color = MaterialTheme.soldi.entrata,
                                                    fontFamily = FontFamily.Monospace,
                                                    fontSize = 13.sp,
                                                )
                                                Text(
                                                    "-${importo(t.expense)}",
                                                    color = MaterialTheme.soldi.uscita,
                                                    fontFamily = FontFamily.Monospace,
                                                    fontSize = 13.sp,
                                                )
                                            }
                                        }
                                    }
                                    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                }
                            }
                        }
                    }
                }

                SezioneStats.TOP_SPESE -> {
                    item {
                        Card(
                            Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                        ) {
                            Column(Modifier.padding(16.dp)) {
                                Text(
                                    "Maggiori Uscite del Periodo",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    "I 5 movimenti di spesa più consistenti",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(Modifier.height(12.dp))

                                if (topSpese.isEmpty()) {
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .height(120.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text("Nessuna spesa nel periodo", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                } else {
                                    topSpese.forEachIndexed { index, tx ->
                                        Row(
                                            Modifier
                                                .fillMaxWidth()
                                                .clickable { onApriTransazione(tx.id) }
                                                .padding(vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Box(
                                                Modifier
                                                    .size(32.dp)
                                                    .clip(CircleShape)
                                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Text(
                                                    "#${index + 1}",
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 12.sp,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                )
                                            }
                                            Spacer(Modifier.width(12.dp))
                                            Column(Modifier.weight(1f)) {
                                                Text(
                                                    tx.description,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(
                                                    "${tx.date.day.toString().padStart(2, '0')}/${tx.date.monthNumber.toString().padStart(2, '0')} · ${tx.categoryName ?: "Senza categoria"} (${tx.accountName})",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            Text(
                                                importo(tx.amount),
                                                style = MaterialTheme.typography.titleMedium,
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.error,
                                            )
                                        }
                                        if (index < topSpese.size - 1) {
                                            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GrigliaKpi(kpis: StatsKpis, simboloValuta: String) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CardKpi(
                titolo = "USCITE",
                valore = "-${importo(kpis.totalExpense)}",
                variazione = kpis.expenseVariationPercent,
                invertiVariazione = true, // Meno spese = verde
                icona = Icons.Rounded.ArrowUpward,
                colore = MaterialTheme.soldi.uscita,
                modifier = Modifier.weight(1f),
            )
            CardKpi(
                titolo = "ENTRATE",
                valore = "+${importo(kpis.totalIncome)}",
                variazione = kpis.incomeVariationPercent,
                invertiVariazione = false,
                icona = Icons.Rounded.ArrowDownward,
                colore = MaterialTheme.soldi.entrata,
                modifier = Modifier.weight(1f),
            )
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CardKpi(
                titolo = "RISPARMIO NETTO",
                valore = "${if (kpis.netSavings >= 0) "+" else ""}${importo(kpis.netSavings)}",
                sottotitolo = "${kpis.savingsRate.toInt()}% risparmiato",
                icona = Icons.Rounded.Savings,
                colore = if (kpis.netSavings >= 0) Color(0xFF059669) else Color(0xFFDC2626),
                modifier = Modifier.weight(1f),
            )
            CardKpi(
                titolo = "MEDIA GIORNALIERA",
                valore = "${importo(kpis.dailyAverageExpense)} / gg",
                sottotitolo = "${kpis.transactionCount} movimenti totali",
                icona = Icons.Rounded.CalendarToday,
                colore = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun CardKpi(
    titolo: String,
    valore: String,
    sottotitolo: String? = null,
    variazione: Double? = null,
    invertiVariazione: Boolean = false,
    icona: androidx.compose.ui.graphics.vector.ImageVector,
    colore: Color,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    titolo,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                )
                Box(
                    Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(colore.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icona, contentDescription = null, tint = colore, modifier = Modifier.size(14.dp))
                }
            }

            Spacer(Modifier.height(6.dp))
            Text(
                valore,
                style = MaterialTheme.typography.titleMedium,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = colore,
            )

            Spacer(Modifier.height(4.dp))
            if (variazione != null) {
                val positiva = if (invertiVariazione) variazione <= 0 else variazione >= 0
                val coloreVar = if (positiva) MaterialTheme.soldi.entrata else MaterialTheme.soldi.uscita
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        if (variazione >= 0) Icons.Rounded.TrendingUp else Icons.Rounded.TrendingDown,
                        contentDescription = null,
                        tint = coloreVar,
                        modifier = Modifier.size(12.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "${if (variazione >= 0) "+" else ""}${variazione.toInt()}% vs periodo prec.",
                        style = MaterialTheme.typography.labelSmall,
                        color = coloreVar,
                        fontSize = 11.sp,
                    )
                }
            } else if (sottotitolo != null) {
                Text(
                    sottotitolo,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 11.sp,
                )
            }
        }
    }
}

@Composable
private fun GraficoDonut(categorie: List<CategoryStat>, totale: Long) {
    val progress = animateFloatAsState(targetValue = 1f, animationSpec = tween(800)).value

    Box(
        Modifier
            .fillMaxWidth()
            .height(200.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(180.dp)) {
            var startAngle = -90f
            val strokeWidth = 26.dp.toPx()
            val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
            val topLeft = Offset(strokeWidth / 2f, strokeWidth / 2f)

            categorie.forEachIndexed { index, cat ->
                val sweep = ((cat.amount.toFloat() / totale.toFloat()) * 360f) * progress
                val col = COLORI_GRAFICO[index % COLORI_GRAFICO.size]
                drawArc(
                    color = col,
                    startAngle = startAngle,
                    sweepAngle = maxOf(sweep - 2f, 1f),
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                )
                startAngle += sweep
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "Totale",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                importo(totale),
                style = MaterialTheme.typography.titleMedium,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun RigaCategoriaStat(stat: CategoryStat, colore: Color) {
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.5.dp),
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Box(
                        Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(colore),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        stat.categoryName,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${stat.percentage.toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        importo(stat.amount),
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            // Barra di avanzamento colorata
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(fraction = (stat.percentage.toFloat() / 100f).coerceIn(0.01f, 1f))
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(colore),
                )
            }
        }
    }
}

@Composable
private fun GraficoBarreMensile(trends: List<MonthlyTrendPoint>) {
    val maxValore = maxOf(1L, trends.maxOf { maxOf(it.income, it.expense) })

    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(150.dp)
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            trends.takeLast(6).forEach { t ->
                val altEntrata = (t.income.toFloat() / maxValore.toFloat()).coerceIn(0.02f, 1f)
                val altUscita = (t.expense.toFloat() / maxValore.toFloat()).coerceIn(0.02f, 1f)

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        verticalAlignment = Alignment.Bottom,
                        modifier = Modifier.height(120.dp),
                    ) {
                        // Barra Entrata (Verde)
                        Box(
                            Modifier
                                .width(10.dp)
                                .height((120 * altEntrata).dp)
                                .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                                .background(MaterialTheme.soldi.entrata),
                        )
                        // Barra Uscita (Rossa)
                        Box(
                            Modifier
                                .width(10.dp)
                                .height((120 * altUscita).dp)
                                .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                                .background(MaterialTheme.soldi.uscita),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        t.label.take(3),
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(MaterialTheme.soldi.entrata))
            Spacer(Modifier.width(4.dp))
            Text("Entrate", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(16.dp))
            Box(Modifier.size(8.dp).clip(CircleShape).background(MaterialTheme.soldi.uscita))
            Spacer(Modifier.width(4.dp))
            Text("Uscite", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun calcolaIntervallo(
    tipo: TipoPeriodoStats,
    mese: Int,
    annoMese: Int,
    annoIntero: Int,
    datePersonalizzate: Pair<LocalDate, LocalDate>,
    oggi: LocalDate,
): Pair<DateRange, DateRange?> {
    return when (tipo) {
        TipoPeriodoStats.MESE -> {
            val from = LocalDate(annoMese, mese, 1)
            val to = LocalDate(annoMese, mese, from.lengthOfMonth())
            val prevMonth = if (mese == 1) 12 else mese - 1
            val prevYear = if (mese == 1) annoMese - 1 else annoMese
            val prevFrom = LocalDate(prevYear, prevMonth, 1)
            val prevTo = LocalDate(prevYear, prevMonth, prevFrom.lengthOfMonth())
            DateRange(from, to) to DateRange(prevFrom, prevTo)
        }
        TipoPeriodoStats.ANNO -> {
            val from = LocalDate(annoIntero, 1, 1)
            val to = LocalDate(annoIntero, 12, 31)
            val prevFrom = LocalDate(annoIntero - 1, 1, 1)
            val prevTo = LocalDate(annoIntero - 1, 12, 31)
            DateRange(from, to) to DateRange(prevFrom, prevTo)
        }
        TipoPeriodoStats.ULTIMI_3_MESI -> {
            val to = oggi
            val from = LocalDate.fromEpochDays(oggi.toEpochDays() - 90)
            val prevTo = LocalDate.fromEpochDays(from.toEpochDays() - 1)
            val prevFrom = LocalDate.fromEpochDays(prevTo.toEpochDays() - 90)
            DateRange(from, to) to DateRange(prevFrom, prevTo)
        }
        TipoPeriodoStats.ULTIMI_12_MESI -> {
            val to = oggi
            val from = LocalDate.fromEpochDays(oggi.toEpochDays() - 365)
            val prevTo = LocalDate.fromEpochDays(from.toEpochDays() - 1)
            val prevFrom = LocalDate.fromEpochDays(prevTo.toEpochDays() - 365)
            DateRange(from, to) to DateRange(prevFrom, prevTo)
        }
        TipoPeriodoStats.PERSONALIZZATO -> {
            val (d1, d2) = datePersonalizzate
            val from = minOf(d1, d2)
            val to = maxOf(d1, d2)
            val span = (to.toEpochDays() - from.toEpochDays()).coerceAtLeast(1)
            val prevTo = LocalDate.fromEpochDays(from.toEpochDays() - 1)
            val prevFrom = LocalDate.fromEpochDays(prevTo.toEpochDays() - span)
            DateRange(from, to) to DateRange(prevFrom, prevTo)
        }
    }
}

@Composable
private fun DialogoScegliMeseAnno(
    annoIniziale: Int,
    meseIniziale: Int,
    annoMassimo: Int,
    meseMassimo: Int,
    onAnnulla: () -> Unit,
    onScelta: (anno: Int, mese: Int) -> Unit,
) {
    var anno by remember(annoIniziale) { mutableIntStateOf(annoIniziale) }
    var mese by remember(meseIniziale) { mutableIntStateOf(meseIniziale) }

    AlertDialog(
        onDismissRequest = onAnnulla,
        title = { Text("Scegli mese e anno") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = { if (anno > 2015) anno-- }) {
                        Text("‹", style = MaterialTheme.typography.titleLarge)
                    }
                    Text(
                        "$anno",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    TextButton(
                        onClick = { if (anno < annoMassimo) anno++ },
                        enabled = anno < annoMassimo,
                    ) {
                        Text("›", style = MaterialTheme.typography.titleLarge)
                    }
                }

                Spacer(Modifier.height(12.dp))

                val mesiNomi = listOf(
                    "Gen", "Feb", "Mar", "Apr", "Mag", "Giu",
                    "Lug", "Ago", "Set", "Ott", "Nov", "Dic",
                )

                (1..12).chunked(3).forEach { terna ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        terna.forEach { m ->
                            val selezionato = (m == mese)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (selezionato) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.surfaceVariant
                                    )
                                    .clickable { mese = m }
                                    .padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    mesiNomi[m - 1],
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (selezionato) FontWeight.Bold else FontWeight.Normal,
                                    color = if (selezionato) MaterialTheme.colorScheme.onPrimary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onScelta(anno, mese) }) { Text("Conferma") }
        },
        dismissButton = {
            TextButton(onClick = onAnnulla) { Text("Annulla") }
        },
    )
}

@Composable
private fun DialogoScegliAnno(
    annoIniziale: Int,
    annoMassimo: Int,
    onAnnulla: () -> Unit,
    onScelta: (anno: Int) -> Unit,
) {
    val anni = (annoMassimo downTo 2015).toList()
    AlertDialog(
        onDismissRequest = onAnnulla,
        title = { Text("Scegli l'anno") },
        text = {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 280.dp)) {
                items(anni.size) { i ->
                    val a = anni[i]
                    val scelto = a == annoIniziale
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (scelto) MaterialTheme.colorScheme.primaryContainer
                                else Color.Transparent
                            )
                            .clickable { onScelta(a) }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            "$a",
                            fontWeight = if (scelto) FontWeight.Bold else FontWeight.Normal,
                            color = if (scelto) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurface,
                        )
                        if (scelto) Text("✓", color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onAnnulla) { Text("Annulla") }
        },
    )
}

private fun LocalDate.lengthOfMonth(): Int {
    val leap = (year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)
    return when (monthNumber) {
        2 -> if (leap) 29 else 28
        4, 6, 9, 11 -> 30
        else -> 31
    }
}

@Composable
private fun CardConfrontoMoM(
    kpis: StatsKpis,
    periodo: String,
) {
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        "Confronto Periodo su Periodo",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "Confronto tra $periodo e il periodo precedente",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    Icons.Rounded.CompareArrows,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp),
                )
            }

            Spacer(Modifier.height(16.dp))

            // 1. Spese
            val expCurrent = kpis.totalExpense
            val expPrev = kpis.previousTotalExpense ?: 0L
            val expDiff = expCurrent - expPrev
            val expVar = kpis.expenseVariationPercent

            RigaConfrontoMetriche(
                titolo = "Uscite Totali",
                valoreAttuale = importo(expCurrent),
                valorePrecedente = if (kpis.previousTotalExpense != null) importo(expPrev) else "N/D",
                variazionePercentuale = expVar,
                differenzaAssoluta = if (kpis.previousTotalExpense != null) importoConSegno(expDiff) else null,
                inversioneColore = true,
            )

            HorizontalDivider(Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))

            // 2. Entrate
            val incCurrent = kpis.totalIncome
            val incPrev = kpis.previousTotalIncome ?: 0L
            val incDiff = incCurrent - incPrev
            val incVar = kpis.incomeVariationPercent

            RigaConfrontoMetriche(
                titolo = "Entrate Totali",
                valoreAttuale = importo(incCurrent),
                valorePrecedente = if (kpis.previousTotalIncome != null) importo(incPrev) else "N/D",
                variazionePercentuale = incVar,
                differenzaAssoluta = if (kpis.previousTotalIncome != null) importoConSegno(incDiff) else null,
                inversioneColore = false,
            )

            HorizontalDivider(Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))

            // 3. Risparmio Netto
            val netCurrent = kpis.netSavings
            val netPrev = (kpis.previousTotalIncome ?: 0L) - (kpis.previousTotalExpense ?: 0L)
            val netDiff = netCurrent - netPrev

            RigaConfrontoMetriche(
                titolo = "Risparmio Netto",
                valoreAttuale = importoConSegno(netCurrent),
                valorePrecedente = if (kpis.previousTotalExpense != null || kpis.previousTotalIncome != null) importoConSegno(netPrev) else "N/D",
                variazionePercentuale = null,
                differenzaAssoluta = if (kpis.previousTotalExpense != null || kpis.previousTotalIncome != null) importoConSegno(netDiff) else null,
                inversioneColore = false,
            )

            HorizontalDivider(Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))

            // 4. Tasso di Risparmio & Spesa media
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text("Tasso di Risparmio", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        "${kpis.savingsRate.roundToInt()}%",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (kpis.savingsRate >= 20.0) MaterialTheme.soldi.entrata else MaterialTheme.colorScheme.onSurface,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("Spesa Media / Giorno", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        importo(kpis.dailyAverageExpense),
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
private fun RigaConfrontoMetriche(
    titolo: String,
    valoreAttuale: String,
    valorePrecedente: String,
    variazionePercentuale: Double?,
    differenzaAssoluta: String?,
    inversioneColore: Boolean,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(titolo, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)

            if (variazionePercentuale != null) {
                val isPositive = if (inversioneColore) variazionePercentuale <= 0 else variazionePercentuale >= 0
                val color = if (isPositive) MaterialTheme.soldi.entrata else MaterialTheme.soldi.uscita
                val icon = if (variazionePercentuale >= 0) Icons.Rounded.TrendingUp else Icons.Rounded.TrendingDown
                val sign = if (variazionePercentuale > 0) "+" else ""

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(color.copy(alpha = 0.12f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(3.dp))
                    Text(
                        "$sign${variazionePercentuale.roundToInt()}%",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = color,
                    )
                }
            }
        }

        Spacer(Modifier.height(4.dp))

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            Column {
                Text(
                    valoreAttuale,
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                )
                differenzaAssoluta?.let {
                    Text(
                        "Delta: $it",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("Periodo prec.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    valorePrecedente,
                    style = MaterialTheme.typography.bodyMedium,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun condividiReport(
    context: android.content.Context,
    periodo: String,
    kpis: StatsKpis,
    categorie: List<CategoryStat>,
    topSpese: List<TopTxn>,
) {
    val sb = StringBuilder()
    sb.appendLine("📊 REPORT FINANZIARIO MYBUDGET")
    sb.appendLine("Periodo: $periodo")
    sb.appendLine("────────────────────────────────")
    sb.appendLine("💰 Totale Entrate: ${importoConSegno(kpis.totalIncome)}")
    sb.appendLine("🛒 Totale Uscite: -${importo(kpis.totalExpense)}")
    sb.appendLine("📈 Risparmio Netto: ${importoConSegno(kpis.netSavings)} (${kpis.savingsRate.roundToInt()}%)")
    sb.appendLine("📅 Media Giornaliera: ${importo(kpis.dailyAverageExpense)}/giorno")
    sb.appendLine("📝 N. Movimenti: ${kpis.transactionCount}")

    val prevExp = kpis.previousTotalExpense
    val prevInc = kpis.previousTotalIncome
    if (prevExp != null) {
        sb.appendLine("────────────────────────────────")
        sb.appendLine("🔄 CONFRONTO PERIODO PRECEDENTE:")
        val expVarStr = kpis.expenseVariationPercent?.let { (if (it > 0) "+" else "") + it.roundToInt() + "%" } ?: "N/D"
        sb.appendLine("• Spese: ${importo(prevExp)} ➔ ${importo(kpis.totalExpense)} ($expVarStr)")
        if (prevInc != null) {
            val incVarStr = kpis.incomeVariationPercent?.let { (if (it > 0) "+" else "") + it.roundToInt() + "%" } ?: "N/D"
            sb.appendLine("• Entrate: ${importo(prevInc)} ➔ ${importo(kpis.totalIncome)} ($incVarStr)")
        }
    }

    if (categorie.isNotEmpty()) {
        sb.appendLine("────────────────────────────────")
        sb.appendLine("🏷️ SPESE PER CATEGORIA:")
        categorie.take(5).forEach { cat ->
            sb.appendLine("• ${cat.categoryName}: ${importo(cat.amount)} (${cat.percentage.roundToInt()}%)")
        }
    }

    if (topSpese.isNotEmpty()) {
        sb.appendLine("────────────────────────────────")
        sb.appendLine("🏆 TOP SPESE:")
        topSpese.forEachIndexed { i, tx ->
            sb.appendLine("${i + 1}. ${tx.description} (${tx.categoryName ?: "Varie"}): ${importo(tx.amount)}")
        }
    }

    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "Report Finanziario MyBudget - $periodo")
        putExtra(Intent.EXTRA_TEXT, sb.toString())
    }
    context.startActivity(Intent.createChooser(intent, "Condividi Report MyBudget"))
}


