package it.mybudget.next.ui

import it.mybudget.ui.titolo
import androidx.compose.foundation.Canvas
import it.mybudget.core.category.ObiettivoCategoria
import it.mybudget.core.category.PianoCategorieService
import it.mybudget.core.category.TipoSpesa
import it.mybudget.ui.GraficoTipiSpesa
import it.mybudget.ui.RigaObiettivoCategoria
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.mybudget.core.account.PatrimonioPunto
import it.mybudget.core.home.CategorySlice
import it.mybudget.core.home.DateRange
import it.mybudget.core.home.HomeSummary
import it.mybudget.core.home.Period
import it.mybudget.core.home.TxnRow
import it.mybudget.core.home.oggi
import it.mybudget.core.home.variazione
import it.mybudget.core.model.TxnKind
import it.mybudget.next.dati.LedgerStore
import it.mybudget.next.dati.Snapshot
import it.mybudget.ui.dataItaliana
import it.mybudget.ui.importo
import it.mybudget.ui.importoConSegno
import it.mybudget.ui.meseBreve
import it.mybudget.ui.soldi
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/**
 * I riquadri della panoramica. Quali si vedono e in che ordine si sceglie in
 * Impostazioni > Aspetto; gli indicatori stanno su tutta la larghezza, gli
 * altri due per riga. Quelli non [predefinito] si accendono a mano.
 */
enum class RiquadroPanoramica(val titolo: String, val predefinito: Boolean = true) {
    INDICATORI("Indicatori del mese"),
    ENTRATE_USCITE("Entrate e uscite"),
    CATEGORIE("Dove vanno i soldi"),
    ANDAMENTO("Liquidità e patrimonio"),
    ULTIMI_MOVIMENTI("Ultimi movimenti"),
    TIPI_SPESA("Necessarie, discrezionali, risparmio", predefinito = false),
    OBIETTIVI("Obiettivi delle categorie", predefinito = false);

    companion object {
        val predefiniti: List<RiquadroPanoramica> get() = entries.filter { it.predefinito }
    }
}

/** Un mese del grafico entrate e uscite. */
data class MeseGrafico(val primo: LocalDate, val entrate: Long, val uscite: Long)

/**
 * I numeri della panoramica, calcolati sulla fotografia in memoria.
 *
 * Il confronto col mese scorso si fa allo stesso punto del mese: a meta'
 * novembre, "meta' ottobre" e non "ottobre intero", altrimenti ogni mese
 * sembrerebbe migliore del precedente fino all'ultima settimana.
 */
data class DatiPanoramica(
    val mese: HomeSummary,
    val mesePrimaStessoPunto: HomeSummary,
    val nomeMesePrima: String,
    val mesi: List<MeseGrafico>,
    val ultimi: List<TxnRow>,
) {
    val variazioneUscite: Int? get() = variazione(mese.expense, mesePrimaStessoPunto.expense)
    val variazioneEntrate: Int? get() = variazione(mese.income, mesePrimaStessoPunto.income)

    /** Quanto delle entrate del mese resta, in percentuale; nullo senza entrate. */
    val tassoRisparmio: Int? get() = if (mese.income <= 0) null else ((mese.income - mese.expense) * 100 / mese.income).toInt()

    companion object {
        fun da(snapshot: Snapshot, oggi: LocalDate, mesiGrafico: Int = 6, quantiUltimi: Int = 8): DatiPanoramica {
            val questo = Period.MONTH.range(oggi)
            val prima = Period.MONTH.range(oggi, -1)
            val giorniTrascorsi = oggi.day - 1
            val primaStessoPunto = DateRange(prima.from, minOf(prima.to, prima.from.plus(DatePeriod(days = giorniTrascorsi))))
            val mesi = (mesiGrafico - 1 downTo 0).map { indietro ->
                val r = Period.MONTH.range(oggi, -indietro)
                val s = snapshot.riepilogo(r)
                MeseGrafico(r.from, s.income, s.expense)
            }
            // Fino a oggi: un movimento programmato per la settimana prossima non e' "ultimo".
            val ultimi = snapshot.movimenti(DateRange(oggi.minus(DatePeriod(months = 3)), oggi), includeTransfers = true)
                .sortedByDescending { it.date }.take(quantiUltimi)
            return DatiPanoramica(
                mese = snapshot.riepilogo(DateRange(questo.from, oggi)),
                mesePrimaStessoPunto = snapshot.riepilogo(primaStessoPunto),
                nomeMesePrima = Period.mese(prima.from.month.ordinal + 1),
                mesi = mesi,
                ultimi = ultimi,
            )
        }
    }
}

/**
 * La prima pagina su Windows: i numeri del mese, tre grafici e gli ultimi
 * movimenti. Ogni riquadro porta alla sezione dove approfondire.
 */
@Composable
fun Panoramica(
    store: LedgerStore,
    riquadri: List<RiquadroPanoramica> = RiquadroPanoramica.predefiniti,
    /** Per tipi di spesa e obiettivi; senza, quei riquadri restano vuoti. */
    piani: PianoCategorieService? = null,
    onApriMovimento: (String) -> Unit,
    onVaiAMovimenti: () -> Unit,
    onVaiACategorie: () -> Unit,
) {
    val snapshot by store.snapshot.collectAsState()
    val dataOggi = remember { oggi() }
    val dati = remember(snapshot) { DatiPanoramica.da(snapshot, dataOggi) }
    val andamento by produceState(emptyList<PatrimonioPunto>(), snapshot) { value = store.andamento(dataOggi, mesi = 12) }
    val tipi by produceState(emptyMap<TipoSpesa?, Long>(), snapshot, piani) {
        if (piani != null && RiquadroPanoramica.TIPI_SPESA in riquadri)
            value = withContext(Dispatchers.IO) { piani.ripartizione(Period.MONTH.range(dataOggi)) }
    }
    val obiettivi by produceState(emptyList<ObiettivoCategoria>(), snapshot, piani) {
        if (piani != null && RiquadroPanoramica.OBIETTIVI in riquadri)
            value = withContext(Dispatchers.IO) { piani.obiettivi(dataOggi) }
    }
    val base = snapshot.panoramica?.baseCurrency ?: "EUR"
    val simbolo = snapshot.simboli[base] ?: base

    @Composable
    fun riquadro(r: RiquadroPanoramica, modifier: Modifier) = when (r) {
        RiquadroPanoramica.INDICATORI -> Indicatori(dati, snapshot, simbolo, modifier)
        RiquadroPanoramica.ENTRATE_USCITE -> Scheda(r.titolo, modifier) { GraficoMesi(dati.mesi, simbolo) }
        RiquadroPanoramica.CATEGORIE -> Scheda(r.titolo, modifier, azione = "Dettaglio" to onVaiACategorie) {
            BarreCategorie(dati.mese.expenseByCategory, dati.mese.expense, simbolo)
        }
        RiquadroPanoramica.ANDAMENTO -> Scheda(r.titolo, modifier) {
            if (andamento.size >= 2) {
                Legenda(listOf("Patrimonio" to MaterialTheme.colorScheme.primary, "Liquidità" to MaterialTheme.soldi.entrata))
                Spacer(Modifier.height(8.dp))
                GraficoAndamento(andamento, MaterialTheme.colorScheme.primary, MaterialTheme.soldi.entrata, simbolo)
            } else Vuoto("Serve almeno un mese di storico.")
        }
        RiquadroPanoramica.ULTIMI_MOVIMENTI -> Scheda(r.titolo, modifier, azione = "Tutti" to onVaiAMovimenti) {
            UltimiMovimenti(dati.ultimi, simbolo, onApriMovimento)
        }
        RiquadroPanoramica.TIPI_SPESA -> Scheda(r.titolo, modifier) { GraficoTipiSpesa(tipi) }
        RiquadroPanoramica.OBIETTIVI -> Scheda(r.titolo, modifier) {
            if (obiettivi.isEmpty()) Vuoto("Nessun obiettivo: si danno in Categorie, aprendone una.")
            else Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                obiettivi.forEach { RigaObiettivoCategoria(it.nome, it.avanzamento) }
            }
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        val (pieni, affiancati) = riquadri.partition { it == RiquadroPanoramica.INDICATORI }
        pieni.forEach { riquadro(it, Modifier.fillMaxWidth()) }
        affiancati.chunked(2).forEach { coppia ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                coppia.forEach { riquadro(it, Modifier.weight(1f).fillMaxHeight()) }
                if (coppia.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

// --------------------------------------------------------------- riquadri

@Composable
private fun Indicatori(dati: DatiPanoramica, snapshot: Snapshot, simbolo: String, modifier: Modifier) {
    val mese = dati.mese
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Indicatore(
            "Liquidità", importo(snapshot.panoramica?.liquidity ?: 0, simbolo = simbolo),
            nota = snapshot.panoramica?.let { "Patrimonio " + importo(it.netWorth, simbolo = simbolo) },
            Modifier.weight(1f),
        )
        Indicatore(
            "Entrate del mese", importo(mese.income, simbolo = simbolo),
            nota = confronto(dati.variazioneEntrate, dati.nomeMesePrima, piuEBene = true),
            Modifier.weight(1f), colore = MaterialTheme.soldi.entrata,
        )
        Indicatore(
            "Uscite del mese", importo(mese.expense, simbolo = simbolo),
            nota = confronto(dati.variazioneUscite, dati.nomeMesePrima, piuEBene = false),
            Modifier.weight(1f), colore = MaterialTheme.soldi.uscita,
        )
        Indicatore(
            "Risparmio", importoConSegno(mese.balance, simbolo = simbolo),
            nota = dati.tassoRisparmio?.let { "$it% delle entrate" } ?: "Nessuna entrata nel mese",
            Modifier.weight(1f), colore = if (mese.balance >= 0) MaterialTheme.soldi.entrata else MaterialTheme.soldi.uscita,
        )
    }
}

private fun confronto(percento: Int?, mesePrima: String, piuEBene: Boolean): String = when {
    percento == null -> "Niente allo stesso punto di $mesePrima"
    percento == 0 -> "Come a $mesePrima"
    else -> (if (percento > 0) "+" else "") + "$percento% rispetto a $mesePrima"
}

@Composable
private fun Indicatore(etichetta: String, valore: String, nota: String?, modifier: Modifier, colore: Color = MaterialTheme.colorScheme.onSurface) {
    Surface(modifier, shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
            Text(etichetta, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            Text(valore, style = MaterialTheme.typography.headlineSmall.merge(NUMERI), fontWeight = FontWeight.SemiBold, color = colore, maxLines = 1)
            if (nota != null) {
                Spacer(Modifier.height(4.dp))
                Text(nota, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun Scheda(titolo: String, modifier: Modifier, azione: Pair<String, () -> Unit>? = null, contenuto: @Composable () -> Unit) {
    Surface(modifier, shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(18.dp)) {
            Row(Modifier.fillMaxWidth().height(36.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(titolo, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                azione?.let { (testo, fai) ->
                    TextButton(onClick = fai, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp)) { Text(testo) }
                }
            }
            Spacer(Modifier.height(8.dp))
            contenuto()
        }
    }
}

@Composable
private fun Legenda(voci: List<Pair<String, Color>>) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        voci.forEach { (nome, colore) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(colore))
                Spacer(Modifier.width(6.dp))
                Text(nome, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun Vuoto(testo: String) {
    Box(Modifier.fillMaxWidth().height(120.dp), Alignment.Center) {
        Text(testo, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Barre affiancate entrate/uscite per mese, con la cifra massima come riferimento. */
@Composable
private fun GraficoMesi(mesi: List<MeseGrafico>, simbolo: String) {
    val entrata = MaterialTheme.soldi.entrata
    val uscita = MaterialTheme.soldi.uscita
    val griglia = MaterialTheme.colorScheme.outlineVariant
    val massimo = mesi.maxOfOrNull { maxOf(it.entrate, it.uscite) }?.coerceAtLeast(1) ?: 1
    Legenda(listOf("Entrate" to entrata, "Uscite" to uscita))
    Spacer(Modifier.height(8.dp))
    Text(importo(massimo, simbolo = simbolo), style = MaterialTheme.typography.labelSmall.merge(NUMERI), color = MaterialTheme.colorScheme.onSurfaceVariant)
    Canvas(Modifier.fillMaxWidth().height(170.dp).padding(vertical = 4.dp)) {
        drawLine(griglia, Offset(0f, 0f), Offset(size.width, 0f), strokeWidth = 1f)
        drawLine(griglia, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = 1f)
        if (mesi.isEmpty()) return@Canvas
        val slot = size.width / mesi.size
        val barra = (slot * 0.28f).coerceAtMost(28.dp.toPx())
        mesi.forEachIndexed { i, m ->
            val centro = slot * i + slot / 2
            listOf(m.entrate to entrata, m.uscite to uscita).forEachIndexed { j, (valore, colore) ->
                val h = valore.toFloat() / massimo * size.height
                val x = if (j == 0) centro - barra - 2f else centro + 2f
                drawRoundRect(colore, Offset(x, size.height - h), Size(barra, h), CornerRadius(3.dp.toPx()))
            }
        }
    }
    Row(Modifier.fillMaxWidth()) {
        mesi.forEach { m ->
            Text(
                meseBreve(m.primo).substringBefore(' '), Modifier.weight(1f),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}

/** Le prime categorie di spesa del mese, come barre orizzontali. */
@Composable
private fun BarreCategorie(fette: List<CategorySlice>, totale: Long, simbolo: String) {
    if (fette.isEmpty() || totale <= 0) { Vuoto("Nessuna spesa questo mese."); return }
    val colori = coloriGrafico()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        fette.sortedByDescending { it.amount }.take(6).forEachIndexed { i, f ->
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(f.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${(f.share(totale) * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(10.dp))
                    Text(importo(f.amount, simbolo = simbolo), style = MaterialTheme.typography.bodyMedium.merge(NUMERI), fontWeight = FontWeight.Medium)
                }
                Spacer(Modifier.height(4.dp))
                Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
                    Box(Modifier.fillMaxWidth(f.share(totale).coerceIn(0.01f, 1f)).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(colori[i % colori.size]))
                }
            }
        }
    }
}

@Composable
private fun UltimiMovimenti(righe: List<TxnRow>, simbolo: String, onApri: (String) -> Unit) {
    if (righe.isEmpty()) { Vuoto("Ancora nessun movimento."); return }
    Column {
        righe.forEach { r ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).clickable { onApri(r.txnId) }.padding(horizontal = 4.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(r.titolo(ripiego = r.categoryName), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        dataItaliana(r.date) + " · " + (r.categoryName ?: if (r.kind == TxnKind.TRANSFER) "Giroconto" else r.accountName),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    importoConSegno(r.amountBase, simbolo = simbolo),
                    style = MaterialTheme.typography.bodyMedium.merge(NUMERI), fontWeight = FontWeight.Medium,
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

/** Una tavolozza che si distingue sia su fondo chiaro sia su fondo scuro. */
@Composable
private fun coloriGrafico(): List<Color> = listOf(
    MaterialTheme.colorScheme.primary,
    Color(0xFFE08A3C), Color(0xFF8E6BBF), Color(0xFF3FA796), Color(0xFFD45D79), Color(0xFF6C8EBF),
)

private val NUMERI = TextStyle(fontFeatureSettings = "tnum")
