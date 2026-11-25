package it.mybudget.android

import it.mybudget.ui.*

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.mybudget.core.account.AccountsOverview
import it.mybudget.core.account.PatrimonioPunto

/**
 * Quanto si ha, e come e' cambiato.
 *
 * Le altre tre sezioni della home raccontano cosa e' successo nel periodo -
 * quanto e' uscito, quanto e' entrato, cosa si e' spostato. Questa risponde a
 * una domanda diversa: non un flusso ma uno stato, e per questo non ha ne'
 * categorie ne' movimenti da elencare.
 *
 * Due linee e non una: la liquidita' e' quello che si puo' spendere domani, il
 * patrimonio anche quello che sta fermo da qualche parte. Viste insieme dicono
 * la cosa che nessuna delle due dice da sola - il patrimonio che sale mentre la
 * liquidita' scende vuol dire che si sta mettendo via, non che si sta finendo.
 */
@Composable
fun PannelloPatrimonio(
    elenco: AccountsOverview,
    andamento: List<PatrimonioPunto>,
    simbolo: String,
    /** Se in cima si sta guardando un conto solo: questi numeri non lo seguono. */
    filtroAttivo: Boolean = false,
) {
    val tintaPatrimonio = MaterialTheme.colorScheme.primary
    val tintaLiquidita = verde()

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            NumeroGrande(
                "Patrimonio netto", elenco.netWorth, elenco.baseCurrency, simbolo,
                tintaPatrimonio,
            )
            Spacer(Modifier.height(10.dp))
            NumeroGrande(
                "Liquidità disponibile", elenco.liquidity, elenco.baseCurrency, simbolo,
                tintaLiquidita,
            )

            // Il filtro dei conti in cima vale per le altre tre sezioni, dove
            // la domanda e' "quanto ho speso con questa carta". Qui no: il
            // patrimonio di un conto solo non e' un patrimonio, e' il saldo di
            // quel conto - che sta gia' scritto nel riquadro sopra. Detto,
            // invece di lasciar credere che i numeri seguano la scelta.
            if (filtroAttivo) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "Questi due contano tutti i conti: il filtro qui sopra vale per " +
                        "le spese e le entrate, non per quanto si ha.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (elenco.foreignHoldings.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                Text(
                    "VALUTE ESTERE (CONVERTITE CON TASSI BCE)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(4.dp))
                elenco.foreignHoldings.forEach { holding ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 3.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(
                                holding.currency,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            val rate = holding.rateToBase
                            if (rate != null) {
                                val roundedRate = kotlin.math.round(rate * 10000.0) / 10000.0
                                Text(
                                    "1 ${holding.currency} ≈ $roundedRate ${elenco.baseCurrency}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                importo(holding.nativeTotal, holding.currency, holding.currency),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = FontFamily.Monospace,
                            )
                            val converted = holding.convertedBaseTotal
                            if (converted != null) {
                                Text(
                                    "≈ " + importo(converted, elenco.baseCurrency, simbolo),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tintaLiquidita,
                                    fontFamily = FontFamily.Monospace,
                                )
                            }
                        }
                    }
                }
            }

            if (elenco.outsideBaseCurrency.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "${elenco.outsideBaseCurrency.size} conti in valuta estera non hanno un tasso di cambio " +
                        "disponibile e restano esclusi dai totali in ${elenco.baseCurrency}.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (andamento.size >= 2) {
                Spacer(Modifier.height(18.dp))
                GraficoAndamento(andamento, tintaPatrimonio, tintaLiquidita, simbolo)
            }
        }
    }
}

@Composable
private fun NumeroGrande(
    etichetta: String,
    valore: Long,
    valuta: String,
    simbolo: String,
    tinta: Color,
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(9.dp).clip(CircleShape).background(tinta))
            Spacer(Modifier.width(8.dp))
            Text(etichetta, style = MaterialTheme.typography.bodyMedium)
        }
        Text(
            importo(valore, valuta, simbolo),
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.titleMedium,
            color = if (valore < 0) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.onSurface,
        )
    }
}

/**
 * Le due linee degli ultimi dodici mesi.
 *
 * La scala non parte da zero ma dal minimo dei dati, **e i due estremi sono
 * scritti accanto**. Partire da zero appiattirebbe in una riga dritta la
 * differenza fra quarantottomila e cinquantaduemila, che e' proprio quello che
 * si sta guardando; partire dal minimo senza dire quale sia farebbe sembrare un
 * razzo la stessa differenza. Scriverli e' l'unico modo di avere tutte e due le
 * cose.
 */
@Composable
private fun GraficoAndamento(
    punti: List<PatrimonioPunto>,
    tintaPatrimonio: Color,
    tintaLiquidita: Color,
    simbolo: String,
) {
    val valori = punti.map { it.netWorth } + punti.map { it.liquidity }
    val massimo = valori.max()
    val minimo = valori.min()
    // Tutto piatto - un registro appena nato, o un mese solo di storia - non ha
    // una scala: si allarga di un euro per non dividere per zero e la linea
    // esce dritta in mezzo, che e' la verita'.
    val ampiezza = (massimo - minimo).coerceAtLeast(1)

    val griglia = MaterialTheme.colorScheme.outlineVariant

    Text(
        importo(massimo, simbolo = simbolo),
        style = MaterialTheme.typography.labelSmall,
        fontFamily = FontFamily.Monospace,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Canvas(Modifier.fillMaxWidth().height(130.dp).padding(vertical = 4.dp)) {
        fun y(valore: Long): Float =
            size.height - ((valore - minimo).toFloat() / ampiezza) * size.height
        fun x(indice: Int): Float =
            if (punti.size == 1) size.width / 2f
            else indice.toFloat() / (punti.size - 1) * size.width

        // Lo zero, quando cade dentro il grafico: sopra e sotto quella riga ci
        // sono due situazioni molto diverse, e va vista.
        if (minimo < 0 && massimo > 0) {
            val zero = y(0)
            drawLine(griglia, Offset(0f, zero), Offset(size.width, zero), strokeWidth = 1f)
        }

        fun linea(prendi: (PatrimonioPunto) -> Long, tinta: Color, spessore: Float) {
            val strada = Path()
            punti.forEachIndexed { i, punto ->
                val px = x(i)
                val py = y(prendi(punto))
                if (i == 0) strada.moveTo(px, py) else strada.lineTo(px, py)
            }
            drawPath(strada, tinta, style = Stroke(width = spessore))
            // Un pallino sull'ultimo: dice dove si e' arrivati, che e' il punto
            // che si guarda per primo.
            drawCircle(
                tinta,
                radius = spessore * 1.8f,
                center = Offset(x(punti.lastIndex), y(prendi(punti.last()))),
            )
        }

        linea({ it.liquidity }, tintaLiquidita, 3f)
        linea({ it.netWorth }, tintaPatrimonio, 5f)
    }

    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            importo(minimo, simbolo = simbolo),
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            "${meseBreve(punti.first().fine)} → ${meseBreve(punti.last().fine)}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
