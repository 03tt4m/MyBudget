package it.mybudget.android

import it.mybudget.ui.*

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.mybudget.core.home.DateRange
import it.mybudget.core.home.GiornoCalendario
import it.mybudget.core.home.HomeRepository
import it.mybudget.core.home.TxnRow
import it.mybudget.core.home.oggi
import it.mybudget.core.model.TxnKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlinx.datetime.minus

private val INIZIALI = listOf("L", "M", "M", "G", "V", "S", "D")

/**
 * Il mese a calendario, come in Money Manager: per ogni giorno quanto e' entrato
 * e quanto e' uscito. Toccando un giorno si vedono i suoi movimenti sotto.
 *
 * Risponde a una domanda che l'elenco della home lascia difficile: "in quali
 * giorni ho speso", a colpo d'occhio, senza scorrere.
 */
@Composable
fun SchermataCalendario(
    home: HomeRepository,
    revisione: Int,
    onIndietro: () -> Unit,
    onApriTransazione: (String) -> Unit,
) {
    val dataOggi = remember { oggi() }
    // Salvati come giorni epoch: sopravvivono alla rotazione senza un Saver apposta.
    var primoGiorno by rememberSaveable { mutableStateOf(LocalDate(dataOggi.year, dataOggi.month, 1).toEpochDays()) }
    var sceltoGiorno by rememberSaveable { mutableStateOf(dataOggi.toEpochDays()) }
    val primoDelMese = LocalDate.fromEpochDays(primoGiorno)
    val scelto = LocalDate.fromEpochDays(sceltoGiorno)
    val mese = DateRange(primoDelMese, primoDelMese.plus(DatePeriod(months = 1)).minus(DatePeriod(days = 1)))
    // Cambiando mese il giorno scelto lo segue: oggi se ci cade, se no il primo.
    fun vaiAlMese(delta: Int) {
        val nuovo = primoDelMese.plus(DatePeriod(months = delta))
        primoGiorno = nuovo.toEpochDays()
        val fine = nuovo.plus(DatePeriod(months = 1)).minus(DatePeriod(days = 1))
        sceltoGiorno = (if (dataOggi in nuovo..fine) dataOggi else nuovo).toEpochDays()
    }

    BackHandler(onBack = onIndietro)

    val giorni by produceState(emptyMap<Long, GiornoCalendario>(), primoDelMese, revisione) {
        value = withContext(Dispatchers.IO) { home.calendario(mese) }
    }
    val delGiorno by produceState(emptyList<TxnRow>(), scelto, revisione) {
        value = withContext(Dispatchers.IO) { home.transactions(DateRange(scelto, scelto), includeTransfers = true) }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 16.dp)) {
        item {
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onIndietro) { Text("‹  Indietro") }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { vaiAlMese(-1) }) { Text("‹", fontSize = 20.sp) }
                Text(
                    meseBreve(primoDelMese).replaceFirstChar { it.uppercase() },
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                )
                TextButton(onClick = { vaiAlMese(1) }) { Text("›", fontSize = 20.sp) }
            }
            val entrate = giorni.values.sumOf { it.entrate }
            val uscite = giorni.values.sumOf { it.uscite }
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Entrate ${importo(entrate)}", color = MaterialTheme.soldi.entrata, style = MaterialTheme.typography.labelLarge)
                Text("Uscite ${importo(uscite)}", color = MaterialTheme.soldi.uscita, style = MaterialTheme.typography.labelLarge)
                Text("Saldo ${importoConSegno(entrate - uscite)}", style = MaterialTheme.typography.labelLarge)
            }
        }
        item { Griglia(primoDelMese, giorni, scelto, dataOggi) { sceltoGiorno = it.toEpochDays() } }
        item {
            Spacer(Modifier.height(14.dp))
            Text(
                etichettaGiornoIntelligente(scelto, dataOggi),
                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
            )
            if (delGiorno.isEmpty()) {
                Text(
                    "Nessun movimento.", color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(4.dp),
                )
            }
        }
        items(delGiorno, key = { it.txnId }) { r ->
            Card(
                Modifier.fillMaxWidth().padding(vertical = 3.dp).clickable { onApriTransazione(r.txnId) },
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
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
    }
}

@Composable
private fun Griglia(
    primoDelMese: LocalDate,
    giorni: Map<Long, GiornoCalendario>,
    scelto: LocalDate,
    dataOggi: LocalDate,
    onScegli: (LocalDate) -> Unit,
) {
    val vuoteIniziali = primoDelMese.dayOfWeek.ordinal // lunedi' = 0
    val quanti = primoDelMese.plus(DatePeriod(months = 1)).minus(DatePeriod(days = 1)).day
    val celle = List(vuoteIniziali) { null } + (1..quanti).map { LocalDate(primoDelMese.year, primoDelMese.month, it) }

    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth()) {
            INIZIALI.forEachIndexed { i, g ->
                Text(
                    g, Modifier.weight(1f).padding(vertical = 4.dp), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelMedium,
                    // Il fine settimana in rosso, come nei calendari di carta.
                    color = if (i >= 5) MaterialTheme.soldi.uscita else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        celle.chunked(7).forEach { settimana ->
            Row(Modifier.fillMaxWidth()) {
                (0 until 7).forEach { i ->
                    val data = settimana.getOrNull(i)
                    Box(Modifier.weight(1f).aspectRatio(0.78f).padding(2.dp)) {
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
            .background(
                if (scelta) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLowest,
                forma,
            )
            .then(if (eOggi) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, forma) else Modifier)
            .clickable(onClick = onClick)
            .padding(3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("${data.day}", style = MaterialTheme.typography.labelMedium, fontWeight = if (eOggi) FontWeight.Bold else FontWeight.Normal)
        Spacer(Modifier.weight(1f))
        if (giorno != null) {
            if (giorno.entrate > 0) Text(breve(giorno.entrate), fontSize = 9.sp, color = MaterialTheme.soldi.entrata, maxLines = 1)
            if (giorno.uscite > 0) Text(breve(giorno.uscite), fontSize = 9.sp, color = MaterialTheme.soldi.uscita, maxLines = 1)
        }
    }
}

/** In una cella larga un settimo di schermo ci stanno gli euro, non i centesimi: 1.234 invece di 1.234,56 €. */
private fun breve(centesimi: Long): String = importo((centesimi + 50) / 100 * 100, simbolo = "").substringBefore(",")
