package it.mybudget.next.gestione

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.mybudget.core.home.oggi
import it.mybudget.core.model.TxnKind
import it.mybudget.next.dati.Riga
import it.mybudget.next.dati.Snapshot
import it.mybudget.ui.dataItaliana
import it.mybudget.ui.importo
import it.mybudget.ui.soldi
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus

/**
 * Elenco a sinistra e scheda della voce scelta a destra, quando la finestra è
 * larga abbastanza; sotto quella soglia resta solo l'elenco, e una voce si apre
 * nel suo dialogo come prima. [elenco] riceve se c'è il dettaglio accanto.
 */
@Composable
fun ElencoConDettaglio(elenco: @Composable (largo: Boolean) -> Unit, dettaglio: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth < 980.dp) {
            elenco(false)
        } else {
            val sinistra = minOf(maxWidth * 0.46f, 580.dp)
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.width(sinistra).fillMaxHeight()) { elenco(true) }
                Box(Modifier.width(1.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outlineVariant))
                Box(Modifier.weight(1f).fillMaxHeight()) { dettaglio() }
            }
        }
    }
}

/** Una cifra della scheda: etichetta piccola sopra, valore sotto. */
data class Cifra(val etichetta: String, val valore: String, val colore: Color? = null)

/** Primo giorno del mese corrente e di dodici mesi fa, in giorni dall'epoca. */
private fun inizi(): Pair<Long, Long> {
    val o = oggi()
    val mese = LocalDate(o.year, o.month, 1)
    return mese.toEpochDays().toLong() to mese.minus(DatePeriod(months = 11)).toEpochDays().toLong()
}

/** Totali in valuta di base di un gruppo di righe: questo mese e ultimi dodici mesi. */
fun cifreDiPeriodo(righe: List<Riga>, base: String): List<Cifra> {
    val (mese, anno) = inizi()
    val nelMese = righe.filter { it.date >= mese }.sumOf { it.amountBase }
    val nellAnno = righe.filter { it.date >= anno }.sumOf { it.amountBase }
    return listOf(
        Cifra("Questo mese", importo(nelMese, base, base)),
        Cifra("Ultimi 12 mesi", importo(nellAnno, base, base)),
        Cifra("Movimenti", righe.distinctBy { it.txnId }.size.toString()),
    )
}

/**
 * La scheda di destra: nome, cifre, pulsante per modificare e gli ultimi
 * movimenti. Le righe arrivano già filtrate dalla fotografia del registro.
 */
@Composable
fun SchedaDettaglio(
    titolo: String,
    colore: Color?,
    sottotitolo: String?,
    cifre: List<Cifra>,
    righe: List<Riga>,
    snapshot: Snapshot,
    onModifica: () -> Unit,
    extra: @Composable () -> Unit = {},
) {
    val recenti = righe.distinctBy { it.txnId }.take(60)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(28.dp)) {
        item {
            Row(Modifier.widthIn(max = 760.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (colore != null) {
                    Box(Modifier.size(14.dp).clip(CircleShape).background(colore))
                    Spacer(Modifier.width(12.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(titolo, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                    if (sottotitolo != null) Text(sottotitolo, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedButton(onClick = onModifica) { Text("Modifica") }
            }
            Spacer(Modifier.height(20.dp))
            Row(Modifier.widthIn(max = 760.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                cifre.forEach { c ->
                    Card(
                        Modifier.weight(1f),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    ) {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                            Text(c.etichetta, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(4.dp))
                            Text(c.valore, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = c.colore ?: MaterialTheme.colorScheme.onSurface, maxLines = 1)
                        }
                    }
                }
            }
            extra()
            Spacer(Modifier.height(24.dp))
            Text(if (recenti.isEmpty()) "Nessun movimento." else "Ultimi movimenti", fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(8.dp))
        }
        items(recenti, key = { it.lineId }) { r ->
            Column(Modifier.widthIn(max = 760.dp).fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(dataItaliana(r.date), Modifier.width(110.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Column(Modifier.weight(1f)) {
                        Text(r.note?.ifBlank { null } ?: "(senza nota)", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val dove = listOfNotNull(
                            snapshot.conti.firstOrNull { it.id == r.accountId }?.name,
                            if (r.kind == TxnKind.TRANSFER) "Giroconto" else snapshot.categoria(r.categoryId)?.name,
                        ).joinToString(" · ")
                        Text(dove, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                    Text(
                        importo(r.amount, r.currency, r.currency), fontWeight = FontWeight.Medium,
                        color = when {
                            r.kind == TxnKind.TRANSFER -> MaterialTheme.colorScheme.onSurface
                            r.amount < 0 -> MaterialTheme.soldi.uscita
                            else -> MaterialTheme.soldi.entrata
                        },
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            }
        }
    }
}

/** Il posto del dettaglio quando non c'è niente di scelto. */
@Composable
fun DettaglioVuoto(testo: String) {
    Box(Modifier.fillMaxSize(), Alignment.Center) {
        Text(testo, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
