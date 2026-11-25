package it.mybudget.next.schermate

import it.mybudget.ui.*

import it.mybudget.next.Contenitore
import it.mybudget.next.ui.rememberCaricato

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.mybudget.core.home.DateRange
import it.mybudget.core.home.GiornoCalendario
import it.mybudget.core.home.TxnRow
import it.mybudget.core.home.oggi
import it.mybudget.core.model.TxnKind
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus

private val GIORNI = listOf("Lun", "Mar", "Mer", "Gio", "Ven", "Sab", "Dom")

/**
 * Il mese a calendario, come su Android: entrate e uscite di ogni giorno, e a
 * destra i movimenti del giorno scelto. Si rilegge quando cambia lo snapshot,
 * cioè dopo un salvataggio o una sincronizzazione.
 */
@Composable
fun CalendarioScreen(
    container: Contenitore,
    onChiudi: () -> Unit,
    onApriTransazione: (String) -> Unit,
) {
    val dataOggi = remember { oggi() }
    var primoDelMese by remember { mutableStateOf(LocalDate(dataOggi.year, dataOggi.month, 1)) }
    var scelto by remember { mutableStateOf(dataOggi) }
    val snapshot by container.store.snapshot.collectAsState()
    val mese = DateRange(primoDelMese, primoDelMese.plus(DatePeriod(months = 1)).minus(DatePeriod(days = 1)))
    // Cambiando mese il giorno scelto lo segue: oggi se ci cade, se no il primo.
    fun vaiAlMese(delta: Int) {
        val nuovo = primoDelMese.plus(DatePeriod(months = delta))
        primoDelMese = nuovo
        val fine = nuovo.plus(DatePeriod(months = 1)).minus(DatePeriod(days = 1))
        scelto = if (dataOggi in nuovo..fine) dataOggi else nuovo
    }

    val giorni = rememberCaricato(primoDelMese, snapshot, iniziale = emptyMap<Long, GiornoCalendario>()) {
        container.home.calendario(mese)
    }
    val delGiorno = rememberCaricato(scelto, snapshot, iniziale = emptyList<TxnRow>()) {
        container.home.transactions(DateRange(scelto, scelto), includeTransfers = true)
    }

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onChiudi) { Text("‹  Home") }
                Spacer(Modifier.width(12.dp))
                Text("Calendario", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { vaiAlMese(-1) }) { Text("‹", fontSize = 20.sp) }
                Text(
                    meseBreve(primoDelMese).replaceFirstChar { it.uppercase() },
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                )
                TextButton(onClick = { vaiAlMese(1) }) { Text("›", fontSize = 20.sp) }
                TextButton(onClick = {
                    primoDelMese = LocalDate(dataOggi.year, dataOggi.month, 1)
                    scelto = dataOggi
                }) { Text("Oggi") }
            }
            val entrate = giorni.values.sumOf { it.entrate }
            val uscite = giorni.values.sumOf { it.uscite }
            Row(Modifier.fillMaxWidth().padding(horizontal = 36.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                Text("Entrate ${importo(entrate)}", color = MaterialTheme.soldi.entrata, style = MaterialTheme.typography.labelLarge)
                Text("Uscite ${importo(uscite)}", color = MaterialTheme.soldi.uscita, style = MaterialTheme.typography.labelLarge)
                Text("Saldo ${importoConSegno(entrate - uscite)}", style = MaterialTheme.typography.labelLarge)
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxSize().padding(start = 28.dp, end = 28.dp, bottom = 20.dp)) {
                GrigliaMese(primoDelMese, giorni, scelto, dataOggi, Modifier.weight(1.6f).fillMaxHeight()) { scelto = it }
                Spacer(Modifier.width(20.dp))
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    Text(
                        etichettaGiornoIntelligente(scelto, dataOggi),
                        style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                    if (delGiorno.isEmpty()) {
                        Text("Nessun movimento.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    }
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(delGiorno, key = { it.txnId }) { r -> RigaGiorno(r) { onApriTransazione(r.txnId) } }
                    }
                }
            }
        }
    }
}

@Composable
private fun RigaGiorno(r: TxnRow, onClick: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().padding(vertical = 3.dp).clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(r.note?.takeIf { it.isNotBlank() } ?: "(senza nota)", fontWeight = FontWeight.Medium)
                Text(
                    listOfNotNull(r.accountName.takeIf { it.isNotBlank() }, r.categoryName).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                importo(kotlin.math.abs(r.amountBase)),
                fontWeight = FontWeight.SemiBold,
                color = when {
                    r.kind == TxnKind.TRANSFER -> MaterialTheme.soldi.giroconto
                    r.amountBase >= 0 -> MaterialTheme.soldi.entrata
                    else -> MaterialTheme.soldi.uscita
                },
            )
        }
    }
}

@Composable
private fun GrigliaMese(
    primoDelMese: LocalDate,
    giorni: Map<Long, GiornoCalendario>,
    scelto: LocalDate,
    dataOggi: LocalDate,
    modifier: Modifier,
    onScegli: (LocalDate) -> Unit,
) {
    val vuoteIniziali = primoDelMese.dayOfWeek.ordinal // lunedì = 0
    val quanti = primoDelMese.plus(DatePeriod(months = 1)).minus(DatePeriod(days = 1)).day
    val celle = List(vuoteIniziali) { null } + (1..quanti).map { LocalDate(primoDelMese.year, primoDelMese.month, it) }
    val settimane = celle.chunked(7)

    Column(modifier) {
        Row(Modifier.fillMaxWidth()) {
            GIORNI.forEachIndexed { i, g ->
                Text(
                    g, Modifier.weight(1f).padding(vertical = 4.dp), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (i >= 5) MaterialTheme.soldi.uscita else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        // Le righe si dividono l'altezza: il mese sta tutto nella finestra senza scorrere.
        settimane.forEach { settimana ->
            Row(Modifier.fillMaxWidth().weight(1f)) {
                (0 until 7).forEach { i ->
                    val data = settimana.getOrNull(i)
                    Box(Modifier.weight(1f).fillMaxHeight().padding(2.dp)) {
                        if (data != null) Cella(data, giorni[data.toEpochDays().toLong()], data == scelto, data == dataOggi) { onScegli(data) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Cella(data: LocalDate, giorno: GiornoCalendario?, scelta: Boolean, eOggi: Boolean, onClick: () -> Unit) {
    val forma = MaterialTheme.shapes.small
    Column(
        Modifier.fillMaxSize()
            .background(if (scelta) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLowest, forma)
            .then(if (eOggi) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, forma) else Modifier)
            .clickable(onClick = onClick)
            .padding(6.dp),
    ) {
        Text("${data.day}", style = MaterialTheme.typography.labelLarge, fontWeight = if (eOggi) FontWeight.Bold else FontWeight.Normal)
        Spacer(Modifier.weight(1f))
        if (giorno != null) {
            if (giorno.entrate > 0) Text(importo(giorno.entrate), fontSize = 11.sp, color = MaterialTheme.soldi.entrata, maxLines = 1, modifier = Modifier.align(Alignment.End))
            if (giorno.uscite > 0) Text(importo(giorno.uscite), fontSize = 11.sp, color = MaterialTheme.soldi.uscita, maxLines = 1, modifier = Modifier.align(Alignment.End))
        }
    }
}
