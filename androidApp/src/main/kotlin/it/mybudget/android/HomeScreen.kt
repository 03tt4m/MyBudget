package it.mybudget.android

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import it.mybudget.core.home.CategorySlice
import it.mybudget.core.home.DateRange
import it.mybudget.core.home.HomeRepository
import it.mybudget.core.home.HomeSummary
import it.mybudget.core.home.Period
import it.mybudget.core.home.TxnRow
import it.mybudget.core.model.Money
import it.mybudget.core.home.oggi
import kotlinx.datetime.LocalDate

/**
 * La schermata principale.
 *
 * Tre cose in ordine di importanza: quanto e' entrato e quanto e' uscito nel
 * periodo, tenuti nettamente separati; dove sono finiti i soldi, per categoria;
 * e il pulsante per aggiungerne uno nuovo, che deve stare sotto il pollice.
 */
@Composable
fun HomeScreen(
    home: HomeRepository,
    intestazione: @Composable () -> Unit,
    revisione: Int,
    onNuovaTransazione: () -> Unit,
    onApriTransazione: (String) -> Unit,
) {
    var periodo by remember { mutableStateOf(Period.MONTH) }
    var scostamento by remember { mutableStateOf(0) }
    var contiFiltrati by remember { mutableStateOf(emptySet<String>()) }
    var categoriaAperta by remember { mutableStateOf<CategorySlice?>(null) }
    var mostraEntrate by remember { mutableStateOf(false) }

    val dataOggi = remember { oggi() }
    val intervallo = remember(periodo, scostamento) { periodo.range(dataOggi, scostamento) }
    val conti = remember { home.filterableAccounts() }

    val riepilogo = remember(intervallo, contiFiltrati, revisione) { home.summary(intervallo, contiFiltrati) }

    val aperta = categoriaAperta
    // Dal dettaglio di una categoria il tasto indietro torna al riepilogo.
    // Dalla home invece non si intercetta: li' uscire e' quello che ci si aspetta.
    BackHandler(enabled = aperta != null) { categoriaAperta = null }

    if (aperta != null) {
        val righe = remember(aperta, intervallo, contiFiltrati, revisione) {
            home.transactions(intervallo, aperta.categoryId, contiFiltrati)
                .filter { if (mostraEntrate) it.amountBase > 0 else it.amountBase < 0 }
        }
        DettaglioCategoria(
            categoria = aperta,
            periodo = periodo.describe(intervallo),
            righe = righe,
            onIndietro = { categoriaAperta = null },
            onApri = onApriTransazione,
        )
        return
    }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(onClick = onNuovaTransazione) {
                Text("+", style = MaterialTheme.typography.headlineSmall)
            }
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = 16.dp, bottom = padding.calculateBottomPadding() + 96.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { intestazione() }

            item {
                SelettorePeriodo(
                    periodo = periodo,
                    onPeriodo = { periodo = it; scostamento = 0; categoriaAperta = null },
                )
            }

            item {
                NavigazionePeriodo(
                    titolo = periodo.describe(intervallo),
                    navigabile = periodo.supportsNavigation,
                    onPrecedente = { scostamento-- },
                    onSuccessivo = { scostamento++ },
                    onOggi = { scostamento = 0 },
                    corrente = scostamento == 0,
                )
            }

            item { Riepilogo(riepilogo) }

            if (conti.size > 1) {
                item {
                    FiltroConti(
                        conti = conti.map { it.id to it.name },
                        selezionati = contiFiltrati,
                        onCambia = { contiFiltrati = it },
                    )
                }
            }

            item {
                Spacer(Modifier.height(8.dp))
                SelettoreSezione(
                    mostraEntrate = mostraEntrate,
                    onCambia = { mostraEntrate = it },
                )
                Spacer(Modifier.height(4.dp))
            }

            val fette = if (mostraEntrate) riepilogo.incomeByCategory else riepilogo.expenseByCategory
            val totale = if (mostraEntrate) riepilogo.income else riepilogo.expense

            if (fette.isEmpty()) {
                item {
                    Box(Modifier.fillMaxWidth().padding(vertical = 40.dp), Alignment.Center) {
                        Text(
                            if (mostraEntrate) "Nessuna entrata in questo periodo"
                            else "Nessuna spesa in questo periodo",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            items(fette, key = { it.categoryId ?: "senza" }) { fetta ->
                RigaCategoria(
                    fetta = fetta,
                    totale = totale,
                    entrata = mostraEntrate,
                    onClick = { categoriaAperta = fetta },
                )
            }
        }
    }
}

@Composable
private fun SelettorePeriodo(periodo: Period, onPeriodo: (Period) -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Period.entries.forEach { p ->
            FilterChip(
                selected = p == periodo,
                onClick = { onPeriodo(p) },
                label = { Text(p.label) },
            )
        }
    }
}

@Composable
private fun NavigazionePeriodo(
    titolo: String,
    navigabile: Boolean,
    corrente: Boolean,
    onPrecedente: () -> Unit,
    onSuccessivo: () -> Unit,
    onOggi: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(top = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (navigabile) TextButton(onClick = onPrecedente) { Text("‹") } else Spacer(Modifier.width(1.dp))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(titolo, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            if (navigabile && !corrente) {
                TextButton(onClick = onOggi) { Text("Torna a oggi", style = MaterialTheme.typography.labelSmall) }
            }
        }
        if (navigabile) TextButton(onClick = onSuccessivo) { Text("›") } else Spacer(Modifier.width(1.dp))
    }
}

/**
 * Entrate e uscite affiancate ma nettamente distinte, con il saldo sotto.
 * Un unico numero che le mescola nasconde proprio l'informazione che serve.
 */
@Composable
private fun Riepilogo(s: HomeSummary) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp)) {
            Row(Modifier.fillMaxWidth()) {
                Colonna("Entrate", s.income, positivo = true, modifier = Modifier.weight(1f))
                Box(
                    Modifier.width(1.dp).height(46.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant)
                )
                Colonna("Uscite", s.expense, positivo = false, modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(14.dp))
            HorizontalDivider()
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Differenza", style = MaterialTheme.typography.bodyMedium)
                Text(
                    "${if (s.balance >= 0) "+" else ""}${Money(s.balance, "EUR").format()} €",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = if (s.balance >= 0) verde() else MaterialTheme.colorScheme.error,
                )
            }
            Text(
                "${s.movements} movimenti",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Colonna(etichetta: String, importo: Long, positivo: Boolean, modifier: Modifier = Modifier) {
    Column(modifier.padding(horizontal = 4.dp)) {
        Text(
            etichetta.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "${Money(importo, "EUR").format()} €",
            style = MaterialTheme.typography.titleLarge,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            color = if (positivo) verde() else MaterialTheme.colorScheme.error,
        )
    }
}

@Composable
private fun SelettoreSezione(mostraEntrate: Boolean, onCambia: (Boolean) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = !mostraEntrate,
            onClick = { onCambia(false) },
            label = { Text("Uscite per categoria") },
        )
        FilterChip(
            selected = mostraEntrate,
            onClick = { onCambia(true) },
            label = { Text("Entrate") },
        )
    }
}

@Composable
private fun FiltroConti(
    conti: List<Pair<String, String>>,
    selezionati: Set<String>,
    onCambia: (Set<String>) -> Unit,
) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterChip(
            selected = selezionati.isEmpty(),
            onClick = { onCambia(emptySet()) },
            label = { Text("Tutti i conti") },
        )
        conti.forEach { (id, nome) ->
            FilterChip(
                selected = id in selezionati,
                onClick = {
                    onCambia(if (id in selezionati) selezionati - id else selezionati + id)
                },
                label = { Text(nome) },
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
    val tinta = fetta.color?.let { runCatching { Color(it.removePrefix("#").toLong(16) or 0xFF000000) }.getOrNull() }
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(tinta))
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(fetta.name, fontWeight = FontWeight.Medium)
                        Text(
                            "${fetta.movements} mov. · media ${Money(fetta.averagePerMovement, "EUR").format()} €",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Text(
                    "${Money(fetta.amount, "EUR").format()} €",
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
    onIndietro: () -> Unit,
    onApri: (String) -> Unit,
) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item {
            TextButton(onClick = onIndietro) { Text("‹  Indietro") }
            Spacer(Modifier.height(4.dp))
            Text(categoria.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Text(
                "$periodo · ${righe.size} movimenti · ${Money(categoria.amount, "EUR").format()} €",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
        }
        items(righe, key = { it.txnId + it.accountId }) { riga ->
            Card(Modifier.fillMaxWidth().clickable { onApri(riga.txnId) }) {
                Row(
                    Modifier.padding(14.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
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
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        "${Money(kotlin.math.abs(riga.amountBase), "EUR").format()} €",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

private fun dataItaliana(epochDay: Long): String {
    val d = LocalDate.fromEpochDays(epochDay.toInt())
    val mesi = listOf(
        "gen", "feb", "mar", "apr", "mag", "giu",
        "lug", "ago", "set", "ott", "nov", "dic",
    )
    return "${d.day} ${mesi[d.month.ordinal]} ${d.year}"
}

@Composable
private fun verde(): Color =
    if (androidx.compose.foundation.isSystemInDarkTheme()) Color(0xFF5CBF8E) else Color(0xFF1E6B49)
