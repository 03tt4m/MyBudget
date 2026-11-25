package it.mybudget.next.schermate

import it.mybudget.ui.*

import it.mybudget.next.Contenitore
import it.mybudget.next.ui.*

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import it.mybudget.core.category.TipoSpesa
import it.mybudget.ui.GraficoTipiSpesa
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
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import kotlin.math.roundToInt

private enum class TipoPeriodoStats(val etichetta: String) {
    MESE("Mese"),
    ANNO("Anno"),
    ULTIMI_3_MESI("Ultimi 3 mesi"),
    ULTIMI_12_MESI("12 mesi"),
    PERSONALIZZATO("Personalizzato"),
}

private enum class SezioneStats(val etichetta: String) {
    CATEGORIE("Spese per Categoria"),
    CONFRONTO("Confronto MoM"),
    ANDAMENTO("Storico 12 Mesi"),
    TOP_SPESE("Top Movimenti"),
}

@Composable
fun StatisticheScreen(
    container: Contenitore,
    onChiudi: () -> Unit,
    onApriTransazione: (String) -> Unit,
) {
    val stats = container.statistiche
    val dataOggi = remember { oggi() }
    var tipoPeriodo by remember { mutableStateOf(TipoPeriodoStats.MESE) }
    var meseSelezionato by remember { mutableIntStateOf(dataOggi.month.ordinal + 1) }
    var annoSelezionato by remember { mutableIntStateOf(dataOggi.year) }
    var annoInteroSelezionato by remember { mutableIntStateOf(dataOggi.year) }
    var datePersonalizzate by remember { mutableStateOf(dataOggi to dataOggi) }
    var mostraDialogoIntervallo by remember { mutableStateOf(false) }
    var menuMese by remember { mutableStateOf(false) }
    var menuAnno by remember { mutableStateOf(false) }
    var menuAnnoIntero by remember { mutableStateOf(false) }
    var includiGiroconti by remember { mutableStateOf(false) }

    var sezioneScelta by remember { mutableStateOf(SezioneStats.CATEGORIE) }
    var revisione by remember { mutableIntStateOf(0) }
    var messaggioCopia by remember { mutableStateOf<String?>(null) }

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

    val kpis by produceState(
        initialValue = StatsKpis(
            totalIncome = 0, totalExpense = 0, netSavings = 0, savingsRate = 0.0,
            dailyAverageExpense = 0, previousTotalIncome = null, previousTotalExpense = null,
            expenseVariationPercent = null, incomeVariationPercent = null, transactionCount = 0,
            baseCurrency = "EUR",
        ),
        range, previousRange, revisione, includiGiroconti,
    ) {
        withContext(Dispatchers.IO) {
            value = stats.kpis(range = range, previousRange = previousRange, includeTransfers = includiGiroconti)
        }
    }

    val categorie by produceState<List<CategoryStat>>(
        initialValue = emptyList(),
        range, revisione, includiGiroconti,
    ) {
        withContext(Dispatchers.IO) {
            value = stats.categoryBreakdown(range = range, kind = TxnKind.EXPENSE, includeTransfers = includiGiroconti)
        }
    }

    val trends by produceState<List<MonthlyTrendPoint>>(
        initialValue = emptyList(),
        range.to, revisione, includiGiroconti,
    ) {
        withContext(Dispatchers.IO) {
            value = stats.monthlyTrends(months = 12, toDate = range.to, includeTransfers = includiGiroconti)
        }
    }

    val tipiSpesa by produceState<Map<TipoSpesa?, Long>>(emptyMap(), range, revisione) {
        withContext(Dispatchers.IO) { value = container.piani.ripartizione(range) }
    }

    val topSpese by produceState<List<TopTxn>>(
        initialValue = emptyList(),
        range, revisione, includiGiroconti,
    ) {
        withContext(Dispatchers.IO) {
            value = stats.topTransactions(range = range, kind = TxnKind.EXPENSE, limit = 10, includeTransfers = includiGiroconti)
        }
    }

    fun copiaReportNegliAppunti() {
        val testo = generaTestoReport(
            periodo = "$etichettaPeriodo (${dataItaliana(range.from)} – ${dataItaliana(range.to)})",
            kpis = kpis,
            categorie = categorie,
            topSpese = topSpese,
        )
        Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(testo), null)
        messaggioCopia = "Report di $etichettaPeriodo copiato negli appunti!"
    }

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            // Header Superiore Responsivo
            BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 14.dp)) {
                val compatto = maxWidth < 1120.dp
                if (compatto) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = onChiudi) { Text("‹  Home") }
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "Statistiche",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                            Button(onClick = ::copiaReportNegliAppunti) {
                                Text("📋 Copia Report", maxLines = 1, softWrap = false)
                            }
                        }
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TipoPeriodoStats.entries.forEach { p ->
                                FilterChip(
                                    selected = p == tipoPeriodo,
                                    onClick = { tipoPeriodo = p; messaggioCopia = null },
                                    label = { Text(p.etichetta, maxLines = 1, softWrap = false) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    ),
                                )
                            }
                            FilterChip(
                                selected = includiGiroconti,
                                onClick = { includiGiroconti = !includiGiroconti; messaggioCopia = null },
                                label = { Text(if (includiGiroconti) "Giroconti inclusi" else "Giroconti esclusi", maxLines = 1, softWrap = false) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                ),
                            )
                        }
                    }
                } else {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = onChiudi) { Text("‹  Home") }
                            Spacer(Modifier.width(12.dp))
                            Text(
                                "Statistiche e Analisi Finanziaria",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            TipoPeriodoStats.entries.forEach { p ->
                                FilterChip(
                                    selected = p == tipoPeriodo,
                                    onClick = { tipoPeriodo = p; messaggioCopia = null },
                                    label = { Text(p.etichetta, maxLines = 1, softWrap = false) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    ),
                                )
                            }

                            FilterChip(
                                selected = includiGiroconti,
                                onClick = { includiGiroconti = !includiGiroconti; messaggioCopia = null },
                                label = { Text(if (includiGiroconti) "Giroconti inclusi" else "Giroconti esclusi", maxLines = 1, softWrap = false) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                ),
                            )

                            Spacer(Modifier.width(12.dp))
                            Button(onClick = ::copiaReportNegliAppunti) {
                                Text("📋 Copia Report", maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }

            // Sottobarra interattiva per Mese / Anno / Personalizzato
            if (tipoPeriodo == TipoPeriodoStats.MESE || tipoPeriodo == TipoPeriodoStats.ANNO || tipoPeriodo == TipoPeriodoStats.PERSONALIZZATO) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 4.dp).clip(RoundedCornerShape(10.dp)),
                ) {
                    Row(
                        Modifier.padding(horizontal = 14.dp, vertical = 6.dp).fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        when (tipoPeriodo) {
                            TipoPeriodoStats.MESE -> {
                                val nomeMese = Period.mese(meseSelezionato).replaceFirstChar { it.uppercase() }
                                val eMeseCorrente = (meseSelezionato == dataOggi.month.ordinal + 1 && annoSelezionato == dataOggi.year)
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(
                                        onClick = {
                                            if (meseSelezionato == 1) {
                                                if (annoSelezionato > 2015) {
                                                    annoSelezionato--
                                                    meseSelezionato = 12
                                                }
                                            } else {
                                                meseSelezionato--
                                            }
                                        }
                                    ) { Text("‹", style = MaterialTheme.typography.titleLarge) }

                                    SelettoreDropdown(
                                        valore = nomeMese,
                                        etichetta = "Mese",
                                        aperto = menuMese,
                                        onApri = { menuMese = true },
                                        onChiudi = { menuMese = false },
                                        modifier = Modifier.width(180.dp),
                                    ) {
                                        (1..12).forEach { m ->
                                            DropdownMenuItem(
                                                text = { Text(Period.mese(m).replaceFirstChar { it.uppercase() }) },
                                                onClick = {
                                                    meseSelezionato = m
                                                    menuMese = false
                                                },
                                            )
                                        }
                                    }

                                    SelettoreDropdown(
                                        valore = annoSelezionato.toString(),
                                        etichetta = "Anno",
                                        aperto = menuAnno,
                                        onApri = { menuAnno = true },
                                        onChiudi = { menuAnno = false },
                                        modifier = Modifier.width(110.dp),
                                    ) {
                                        (dataOggi.year downTo 2015).forEach { y ->
                                            DropdownMenuItem(
                                                text = { Text(y.toString()) },
                                                onClick = {
                                                    annoSelezionato = y
                                                    menuAnno = false
                                                },
                                            )
                                        }
                                    }

                                    TextButton(
                                        onClick = {
                                            if (meseSelezionato == 12) {
                                                annoSelezionato++
                                                meseSelezionato = 1
                                            } else {
                                                meseSelezionato++
                                            }
                                        }
                                    ) { Text("›", style = MaterialTheme.typography.titleLarge) }

                                    if (!eMeseCorrente) {
                                        TextButton(onClick = {
                                            meseSelezionato = dataOggi.month.ordinal + 1
                                            annoSelezionato = dataOggi.year
                                        }) {
                                            Text("Torna a questo mese")
                                        }
                                    }
                                }

                                Text(
                                    "${dataItaliana(range.from)} – ${dataItaliana(range.to)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TipoPeriodoStats.ANNO -> {
                                val eAnnoCorrente = (annoInteroSelezionato == dataOggi.year)
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(
                                        onClick = { if (annoInteroSelezionato > 2015) annoInteroSelezionato-- }
                                    ) { Text("‹", style = MaterialTheme.typography.titleLarge) }

                                    SelettoreDropdown(
                                        valore = annoInteroSelezionato.toString(),
                                        etichetta = "Anno",
                                        aperto = menuAnnoIntero,
                                        onApri = { menuAnnoIntero = true },
                                        onChiudi = { menuAnnoIntero = false },
                                        modifier = Modifier.width(130.dp),
                                    ) {
                                        (dataOggi.year downTo 2015).forEach { y ->
                                            DropdownMenuItem(
                                                text = { Text(y.toString()) },
                                                onClick = {
                                                    annoInteroSelezionato = y
                                                    menuAnnoIntero = false
                                                },
                                            )
                                        }
                                    }

                                    TextButton(
                                        onClick = { annoInteroSelezionato++ }
                                    ) { Text("›", style = MaterialTheme.typography.titleLarge) }

                                    if (!eAnnoCorrente) {
                                        TextButton(onClick = { annoInteroSelezionato = dataOggi.year }) {
                                            Text("Torna a quest'anno")
                                        }
                                    }
                                }

                                Text(
                                    "${dataItaliana(range.from)} – ${dataItaliana(range.to)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TipoPeriodoStats.PERSONALIZZATO -> {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(onClick = { mostraDialogoIntervallo = true }) {
                                        Text("📅 Scegli date…")
                                    }
                                    Text(
                                        "${dataItaliana(range.from)} – ${dataItaliana(range.to)}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                            }
                            else -> {}
                        }
                    }
                }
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

            messaggioCopia?.let { msg ->
                Box(
                    Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Text(msg, color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.bodySmall)
                }
            }

            HorizontalDivider()

            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 28.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // 1. Griglia KPI
                item {
                    GrigliaKpiDesktop(kpis = kpis)
                }

                // 2. Tab Switcher
                item {
                    TabRow(
                        selectedTabIndex = sezioneScelta.ordinal,
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                        contentColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clip(RoundedCornerShape(10.dp)),
                    ) {
                        SezioneStats.entries.forEach { s ->
                            Tab(
                                selected = s == sezioneScelta,
                                onClick = { sezioneScelta = s },
                                text = {
                                    Text(
                                        s.etichetta,
                                        fontWeight = if (s == sezioneScelta) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                },
                            )
                        }
                    }
                }

                // 3. Contenuto Sezione
                when (sezioneScelta) {
                    SezioneStats.CATEGORIE -> {
                        item {
                            Card(
                                Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                            ) {
                                Column(Modifier.padding(20.dp)) {
                                    Text(
                                        "Ripartizione Uscite per Categoria",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        "${importo(kpis.totalExpense)} totali su ${kpis.transactionCount} movimenti",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Spacer(Modifier.height(20.dp))

                                    if (categorie.isEmpty()) {
                                        Box(Modifier.fillMaxWidth().height(160.dp), Alignment.Center) {
                                            Text("Nessuna spesa nel periodo selezionato", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    } else {
                                        Row(
                                            Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceAround,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            GraficoDonutDesktop(categorie = categorie, totale = kpis.totalExpense)
                                            Column(Modifier.width(360.dp)) {
                                                categorie.take(6).forEachIndexed { i, c ->
                                                    Row(
                                                        Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically,
                                                    ) {
                                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                                            Box(Modifier.size(10.dp).clip(CircleShape).background(COLORI_GRAFICO[i % COLORI_GRAFICO.size]))
                                                            Spacer(Modifier.width(8.dp))
                                                            Text(c.categoryName, style = MaterialTheme.typography.bodyMedium)
                                                        }
                                                        Text(
                                                            "${importo(c.amount)} (${c.percentage.roundToInt()}%)",
                                                            fontFamily = FontFamily.Monospace,
                                                            fontWeight = FontWeight.SemiBold,
                                                        )
                                                    }
                                                }
                                            }
                                        }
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
                                Column(Modifier.padding(20.dp)) {
                                    Text("Necessarie, discrezionali, risparmio", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    Spacer(Modifier.height(12.dp))
                                    GraficoTipiSpesa(tipiSpesa)
                                }
                            }
                        }

                        if (categorie.isNotEmpty()) {
                            item {
                                Text("Tutte le Categorie di Spesa", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            }
                            itemsIndexed(categorie, key = { _, it -> it.categoryId }) { index, cat ->
                                Card(
                                    Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
                                ) {
                                    Row(
                                        Modifier.fillMaxWidth().padding(14.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Box(Modifier.size(12.dp).clip(CircleShape).background(COLORI_GRAFICO[index % COLORI_GRAFICO.size]))
                                            Spacer(Modifier.width(12.dp))
                                            Text(cat.categoryName, fontWeight = FontWeight.Medium)
                                            Spacer(Modifier.width(12.dp))
                                            Text("${cat.txnCount} movimenti", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                importo(cat.amount),
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.Bold,
                                            )
                                            Spacer(Modifier.width(16.dp))
                                            Text(
                                                "${cat.percentage.roundToInt()}%",
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.width(40.dp),
                                                textAlign = TextAlign.End,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    SezioneStats.CONFRONTO -> {
                        item {
                            CardConfrontoMoMDesktop(kpis = kpis, periodo = etichettaPeriodo)
                        }
                    }

                    SezioneStats.ANDAMENTO -> {
                        item {
                            Card(
                                Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                            ) {
                                Column(Modifier.padding(20.dp)) {
                                    Text("Andamento Storico Entrate vs Uscite (12 Mesi)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    Text("Verde: Entrate · Rosso: Uscite", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Spacer(Modifier.height(24.dp))

                                    if (trends.isEmpty()) {
                                        Box(Modifier.fillMaxWidth().height(200.dp), Alignment.Center) {
                                            Text("Nessun dato storico disponibile", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    } else {
                                        GraficoBarreDesktop(trends = trends)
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
                                Column(Modifier.padding(20.dp)) {
                                    Text("Tabella Mensile Storica", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Spacer(Modifier.height(12.dp))
                                    trends.reversed().forEach { t ->
                                        Row(
                                            Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(t.label, fontWeight = FontWeight.Medium, modifier = Modifier.width(120.dp))
                                            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                                                Text("+${importo(t.income)}", color = MaterialTheme.soldi.entrata, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
                                                Text("-${importo(t.expense)}", color = MaterialTheme.soldi.uscita, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
                                                val diff = t.income - t.expense
                                                Text(
                                                    importoConSegno(diff),
                                                    color = if (diff >= 0) MaterialTheme.soldi.entrata else MaterialTheme.soldi.uscita,
                                                    fontFamily = FontFamily.Monospace,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.width(100.dp),
                                                    textAlign = TextAlign.End,
                                                )
                                            }
                                        }
                                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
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
                                Column(Modifier.padding(20.dp)) {
                                    Text("Movimenti di Spesa più Consistenti", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    Text("Clicca su un movimento per aprirlo nell'editor", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Spacer(Modifier.height(16.dp))

                                    if (topSpese.isEmpty()) {
                                        Box(Modifier.fillMaxWidth().height(140.dp), Alignment.Center) {
                                            Text("Nessuna spesa nel periodo", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    } else {
                                        topSpese.forEachIndexed { index, tx ->
                                            Row(
                                                Modifier.fillMaxWidth().clickable { onApriTransazione(tx.id) }.padding(vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Box(
                                                    Modifier.size(32.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Text("#${index + 1}", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                                }
                                                Spacer(Modifier.width(14.dp))
                                                Column(Modifier.weight(1f)) {
                                                    Text(tx.description, fontWeight = FontWeight.SemiBold)
                                                    Text(
                                                        "${tx.date.day.toString().padStart(2, '0')}/${tx.date.month.ordinal + 1} · ${tx.categoryName ?: "Senza categoria"} (${tx.accountName})",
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
}

@Composable
private fun GrigliaKpiDesktop(kpis: StatsKpis) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val dueColonne = maxWidth < 1050.dp
        if (dueColonne) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CardKpiDesktop(
                        titolo = "Entrate Totali",
                        valore = importo(kpis.totalIncome),
                        variazionePercentuale = kpis.incomeVariationPercent,
                        coloreValore = MaterialTheme.soldi.entrata,
                        modifier = Modifier.weight(1f),
                    )
                    CardKpiDesktop(
                        titolo = "Uscite Totali",
                        valore = importo(kpis.totalExpense),
                        variazionePercentuale = kpis.expenseVariationPercent,
                        coloreValore = MaterialTheme.soldi.uscita,
                        inversioneColoreVariazione = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CardKpiDesktop(
                        titolo = "Risparmio Netto",
                        valore = importoConSegno(kpis.netSavings),
                        sottotitolo = "Tasso di risparmio: ${kpis.savingsRate.roundToInt()}%",
                        coloreValore = if (kpis.netSavings >= 0) MaterialTheme.soldi.entrata else MaterialTheme.soldi.uscita,
                        modifier = Modifier.weight(1f),
                    )
                    CardKpiDesktop(
                        titolo = "Spesa Media / Giorno",
                        valore = importo(kpis.dailyAverageExpense),
                        sottotitolo = "${kpis.transactionCount} movimenti registrati",
                        coloreValore = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        } else {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                CardKpiDesktop(
                    titolo = "Entrate Totali",
                    valore = importo(kpis.totalIncome),
                    variazionePercentuale = kpis.incomeVariationPercent,
                    coloreValore = MaterialTheme.soldi.entrata,
                    modifier = Modifier.weight(1f),
                )
                CardKpiDesktop(
                    titolo = "Uscite Totali",
                    valore = importo(kpis.totalExpense),
                    variazionePercentuale = kpis.expenseVariationPercent,
                    coloreValore = MaterialTheme.soldi.uscita,
                    inversioneColoreVariazione = true,
                    modifier = Modifier.weight(1f),
                )
                CardKpiDesktop(
                    titolo = "Risparmio Netto",
                    valore = importoConSegno(kpis.netSavings),
                    sottotitolo = "Tasso di risparmio: ${kpis.savingsRate.roundToInt()}%",
                    coloreValore = if (kpis.netSavings >= 0) MaterialTheme.soldi.entrata else MaterialTheme.soldi.uscita,
                    modifier = Modifier.weight(1f),
                )
                CardKpiDesktop(
                    titolo = "Spesa Media / Giorno",
                    valore = importo(kpis.dailyAverageExpense),
                    sottotitolo = "${kpis.transactionCount} movimenti registrati",
                    coloreValore = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun CardKpiDesktop(
    titolo: String,
    valore: String,
    sottotitolo: String? = null,
    variazionePercentuale: Double? = null,
    coloreValore: Color = MaterialTheme.colorScheme.onSurface,
    inversioneColoreVariazione: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    titolo,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                )
                if (variazionePercentuale != null) {
                    val isPositive = if (inversioneColoreVariazione) variazionePercentuale <= 0 else variazionePercentuale >= 0
                    val color = if (isPositive) MaterialTheme.soldi.entrata else MaterialTheme.soldi.uscita
                    val sign = if (variazionePercentuale > 0) "+" else ""
                    Text(
                        "$sign${variazionePercentuale.roundToInt()}%",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = color,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                valore,
                style = MaterialTheme.typography.titleLarge,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = coloreValore,
                maxLines = 1,
                softWrap = false,
            )
            sottotitolo?.let {
                Spacer(Modifier.height(4.dp))
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
private fun CardConfrontoMoMDesktop(kpis: StatsKpis, periodo: String) {
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(Modifier.padding(20.dp)) {
            Text(
                "Confronto Periodo su Periodo (MoM)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                "Analisi tra $periodo e il periodo precedente",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(20.dp))

            val prevExp = kpis.previousTotalExpense
            val prevInc = kpis.previousTotalIncome

            // Uscite
            RigaConfrontoDesktop(
                titolo = "Uscite Totali",
                valoreAttuale = importo(kpis.totalExpense),
                valorePrecedente = if (prevExp != null) importo(prevExp) else "N/D",
                delta = if (prevExp != null) importoConSegno(kpis.totalExpense - prevExp) else null,
                variazionePercentuale = kpis.expenseVariationPercent,
                inversioneColore = true,
            )

            HorizontalDivider(Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))

            // Entrate
            RigaConfrontoDesktop(
                titolo = "Entrate Totali",
                valoreAttuale = importo(kpis.totalIncome),
                valorePrecedente = if (prevInc != null) importo(prevInc) else "N/D",
                delta = if (prevInc != null) importoConSegno(kpis.totalIncome - prevInc) else null,
                variazionePercentuale = kpis.incomeVariationPercent,
                inversioneColore = false,
            )

            HorizontalDivider(Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))

            // Risparmio Netto
            val netCurrent = kpis.netSavings
            val netPrev = if (prevInc != null && prevExp != null) prevInc - prevExp else null
            RigaConfrontoDesktop(
                titolo = "Risparmio Netto",
                valoreAttuale = importoConSegno(netCurrent),
                valorePrecedente = if (netPrev != null) importoConSegno(netPrev) else "N/D",
                delta = if (netPrev != null) importoConSegno(netCurrent - netPrev) else null,
                variazionePercentuale = null,
                inversioneColore = false,
            )
        }
    }
}

@Composable
private fun RigaConfrontoDesktop(
    titolo: String,
    valoreAttuale: String,
    valorePrecedente: String,
    delta: String?,
    variazionePercentuale: Double?,
    inversioneColore: Boolean,
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f, fill = false)) {
            Text(titolo, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false)
            delta?.let {
                Text("Delta: $it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false)
            }
        }
        Spacer(Modifier.width(16.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(horizontalAlignment = Alignment.End) {
                Text("Periodo Corrente", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false)
                Text(valoreAttuale, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, softWrap = false)
            }

            Column(horizontalAlignment = Alignment.End) {
                Text("Periodo Precedente", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false)
                Text(valorePrecedente, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp, maxLines = 1, softWrap = false)
            }

            if (variazionePercentuale != null) {
                val isPositive = if (inversioneColore) variazionePercentuale <= 0 else variazionePercentuale >= 0
                val color = if (isPositive) MaterialTheme.soldi.entrata else MaterialTheme.soldi.uscita
                val sign = if (variazionePercentuale > 0) "+" else ""
                Box(
                    Modifier.width(80.dp).clip(RoundedCornerShape(6.dp)).background(color.copy(alpha = 0.12f)).padding(vertical = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("$sign${variazionePercentuale.roundToInt()}%", fontWeight = FontWeight.Bold, color = color, fontSize = 12.sp, maxLines = 1, softWrap = false)
                }
            } else {
                Spacer(Modifier.width(80.dp))
            }
        }
    }
}

@Composable
private fun GraficoDonutDesktop(categorie: List<CategoryStat>, totale: Long) {
    var animato by remember { mutableStateOf(false) }
    val progresso by animateFloatAsState(targetValue = if (animato) 1f else 0f, animationSpec = tween(700))
    androidx.compose.runtime.LaunchedEffect(categorie) { animato = true }

    Box(Modifier.size(160.dp), Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val strokeWidth = 26f
            val arcSize = size.width - strokeWidth
            var startAngle = -90f

            if (totale <= 0L) {
                drawCircle(color = Color.LightGray.copy(alpha = 0.3f), radius = arcSize / 2, style = Stroke(strokeWidth))
                return@Canvas
            }

            categorie.forEachIndexed { index, stat ->
                val sweep = ((stat.amount.toFloat() / totale.toFloat()) * 360f) * progresso
                val colore = COLORI_GRAFICO[index % COLORI_GRAFICO.size]
                drawArc(
                    color = colore,
                    startAngle = startAngle,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = Offset(strokeWidth / 2, strokeWidth / 2),
                    size = Size(arcSize, arcSize),
                    style = Stroke(strokeWidth, cap = StrokeCap.Butt),
                )
                startAngle += sweep
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Totale", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(importo(totale), fontWeight = FontWeight.Bold, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
        }
    }
}

@Composable
private fun GraficoBarreDesktop(trends: List<MonthlyTrendPoint>) {
    val maxVal = trends.maxOfOrNull { maxOf(it.income, it.expense) }?.toFloat()?.coerceAtLeast(1f) ?: 1f

    Row(
        Modifier.fillMaxWidth().height(180.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom,
    ) {
        trends.forEach { t ->
            val incH = ((t.income.toFloat() / maxVal) * 130f).coerceAtLeast(2f)
            val expH = ((t.expense.toFloat() / maxVal) * 130f).coerceAtLeast(2f)

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Bottom,
                modifier = Modifier.weight(1f),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
                    Box(Modifier.width(12.dp).height(incH.dp).clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)).background(MaterialTheme.soldi.entrata))
                    Box(Modifier.width(12.dp).height(expH.dp).clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)).background(MaterialTheme.soldi.uscita))
                }
                Spacer(Modifier.height(6.dp))
                Text(t.label.take(3), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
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

private fun LocalDate.lengthOfMonth(): Int {
    val leap = (year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)
    return when (month.ordinal + 1) {
        2 -> if (leap) 29 else 28
        4, 6, 9, 11 -> 30
        else -> 31
    }
}

private fun generaTestoReport(
    periodo: String,
    kpis: StatsKpis,
    categorie: List<CategoryStat>,
    topSpese: List<TopTxn>,
): String {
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
    return sb.toString()
}




