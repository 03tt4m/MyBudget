package it.mybudget.ui

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.mybudget.core.home.DateRange
import it.mybudget.core.home.GiornoCalendario
import it.mybudget.core.home.TxnRow
import it.mybudget.core.model.TxnKind
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/**
 * Il mese che il calendario mostra e il giorno scelto dentro di esso, con la
 * regola per spostarsi: cambiando mese il giorno scelto lo segue, oggi se ci
 * cade, se no il primo.
 */
data class MeseCalendario(val primo: LocalDate, val scelto: LocalDate) {
    val ultimo: LocalDate get() = ultimoDi(primo)
    val intervallo: DateRange get() = DateRange(primo, ultimo)

    fun scegli(giorno: LocalDate) = copy(scelto = giorno)

    fun sposta(delta: Int, oggi: LocalDate): MeseCalendario {
        val nuovo = primo.plus(DatePeriod(months = delta))
        return MeseCalendario(nuovo, if (oggi in nuovo..ultimoDi(nuovo)) oggi else nuovo)
    }

    companion object {
        /** Il mese che contiene [giorno], con quel giorno scelto. */
        fun di(giorno: LocalDate) = MeseCalendario(LocalDate(giorno.year, giorno.month, 1), giorno)

        private fun ultimoDi(primo: LocalDate) = primo.plus(DatePeriod(months = 1)).minus(DatePeriod(days = 1))

        /** Per rememberSaveable: due giorni epoch, senza Parcelable. */
        val Saver: Saver<MeseCalendario, Any> = Saver(
            save = { listOf(it.primo.toEpochDays(), it.scelto.toEpochDays()) },
            restore = {
                val (primo, scelto) = (it as List<*>).map { g -> LocalDate.fromEpochDays(g as Long) }
                MeseCalendario(primo, scelto)
            },
        )
    }
}

/** I movimenti di un giorno, presi da quelli del mese: toccare un giorno non rilegge il database. */
fun List<TxnRow>.delGiorno(giorno: LocalDate): List<TxnRow> =
    giorno.toEpochDays().let { epoch -> filter { it.date == epoch } }

/** Entrate, uscite e saldo del mese, in una riga. */
@Composable
fun TotaliMese(
    giorni: Map<Long, GiornoCalendario>,
    modifier: Modifier = Modifier,
    disposizione: Arrangement.Horizontal = Arrangement.SpaceBetween,
) {
    val entrate = giorni.values.sumOf { it.entrate }
    val uscite = giorni.values.sumOf { it.uscite }
    Row(modifier.fillMaxWidth(), horizontalArrangement = disposizione) {
        Text("Entrate ${importo(entrate)}", color = MaterialTheme.soldi.entrata, style = MaterialTheme.typography.labelLarge)
        Text("Uscite ${importo(uscite)}", color = MaterialTheme.soldi.uscita, style = MaterialTheme.typography.labelLarge)
        Text("Saldo ${importoConSegno(entrate - uscite)}", style = MaterialTheme.typography.labelLarge)
    }
}

/**
 * La griglia del mese, da lunedi'. [compatta] e' quella del telefono: celle
 * strette e importi in euro tondi. Altrimenti le settimane si dividono
 * l'altezza disponibile e gli importi sono interi.
 */
@Composable
fun GrigliaMese(
    mese: MeseCalendario,
    giorni: Map<Long, GiornoCalendario>,
    oggi: LocalDate,
    compatta: Boolean,
    onScegli: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val vuoteIniziali = mese.primo.dayOfWeek.ordinal // lunedi' = 0
    val celle = List(vuoteIniziali) { null } +
        (1..mese.ultimo.day).map { LocalDate(mese.primo.year, mese.primo.month, it) }
    val intestazioni = if (compatta) INIZIALI else GIORNI

    Column(modifier) {
        Row(Modifier.fillMaxWidth()) {
            intestazioni.forEachIndexed { i, g ->
                Text(
                    g, Modifier.weight(1f).padding(vertical = 4.dp), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelMedium,
                    // Il fine settimana in rosso, come nei calendari di carta.
                    color = if (i >= 5) MaterialTheme.soldi.uscita else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        celle.chunked(7).forEach { settimana ->
            Row(if (compatta) Modifier.fillMaxWidth() else Modifier.fillMaxWidth().weight(1f)) {
                (0 until 7).forEach { i ->
                    val data = settimana.getOrNull(i)
                    val cella = if (compatta) Modifier.aspectRatio(0.78f) else Modifier.fillMaxHeight()
                    Box(Modifier.weight(1f).then(cella).padding(2.dp)) {
                        if (data != null) {
                            Cella(data, giorni[data.toEpochDays()], data == mese.scelto, data == oggi, compatta) { onScegli(data) }
                        }
                    }
                }
            }
        }
    }
}

/** Un movimento nell'elenco del giorno scelto. */
@Composable
fun RigaMovimentoGiorno(r: TxnRow, onClick: () -> Unit) {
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

private val INIZIALI = listOf("L", "M", "M", "G", "V", "S", "D")
private val GIORNI = listOf("Lun", "Mar", "Mer", "Gio", "Ven", "Sab", "Dom")

@Composable
private fun Cella(
    data: LocalDate,
    giorno: GiornoCalendario?,
    scelta: Boolean,
    eOggi: Boolean,
    compatta: Boolean,
    onClick: () -> Unit,
) {
    val forma = MaterialTheme.shapes.small
    Column(
        Modifier.fillMaxSize()
            .background(if (scelta) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLowest, forma)
            .then(if (eOggi) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, forma) else Modifier)
            .clickable(onClick = onClick)
            .padding(if (compatta) 3.dp else 6.dp),
        horizontalAlignment = if (compatta) Alignment.CenterHorizontally else Alignment.End,
    ) {
        Text(
            "${data.day}",
            style = if (compatta) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
            fontWeight = if (eOggi) FontWeight.Bold else FontWeight.Normal,
            modifier = if (compatta) Modifier else Modifier.align(Alignment.Start),
        )
        Spacer(Modifier.weight(1f))
        if (giorno != null) {
            val testo: (Long) -> String = if (compatta) ::breve else { c -> importo(c) }
            val dimensione = if (compatta) 9.sp else 11.sp
            if (giorno.entrate > 0) Text(testo(giorno.entrate), fontSize = dimensione, color = MaterialTheme.soldi.entrata, maxLines = 1)
            if (giorno.uscite > 0) Text(testo(giorno.uscite), fontSize = dimensione, color = MaterialTheme.soldi.uscita, maxLines = 1)
        }
    }
}

/** In una cella larga un settimo di schermo ci stanno gli euro, non i centesimi: 1.234 invece di 1.234,56 €. */
private fun breve(centesimi: Long): String = importo((centesimi + 50) / 100 * 100, simbolo = "").substringBefore(",")

/**
 * Da quanto si e' trascinato in orizzontale al mese da mostrare: verso
 * sinistra il successivo, verso destra il precedente, come sfogliare pagine.
 * Sotto la [soglia] non succede niente, cosi' un tocco un po' storto su un
 * giorno non cambia mese.
 */
fun direzioneScorrimento(trascinatoPx: Float, sogliaPx: Float): Int = when {
    trascinatoPx <= -sogliaPx -> 1
    trascinatoPx >= sogliaPx -> -1
    else -> 0
}

/** Scorrendo a sinistra o a destra si cambia mese (vedi [direzioneScorrimento]). */
fun Modifier.scorriMese(onSposta: (Int) -> Unit): Modifier = pointerInput(Unit) {
    var totale = 0f
    val soglia = 56.dp.toPx()
    detectHorizontalDragGestures(
        onDragStart = { totale = 0f },
        onDragEnd = { direzioneScorrimento(totale, soglia).takeIf { it != 0 }?.let(onSposta) },
        onDragCancel = { totale = 0f },
    ) { change, delta ->
        change.consume()
        totale += delta
    }
}
