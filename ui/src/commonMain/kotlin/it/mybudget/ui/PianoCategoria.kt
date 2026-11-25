package it.mybudget.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.mybudget.core.category.Avanzamento
import it.mybudget.core.category.Obiettivo
import it.mybudget.core.category.PianoCategoria
import it.mybudget.core.category.TipoSpesa
import it.mybudget.core.home.Period
import kotlinx.datetime.LocalDate

/**
 * Il modulo del piano di una categoria mentre lo si compila: tipo di spesa e
 * obiettivo. Tiene il testo come lo si scrive e lo trasforma in un
 * [PianoCategoria] solo al salvataggio, dicendo cosa non va.
 */
class StatoModuloPiano(iniziale: PianoCategoria, oggi: LocalDate) {
    private val categoryId = iniziale.categoryId
    var tipo by mutableStateOf(iniziale.tipo)
    var conObiettivo by mutableStateOf(iniziale.obiettivo != null)
    var importo by mutableStateOf(iniziale.obiettivo?.let { Money(it.importo) } ?: "")
    var inizio by mutableStateOf(dataDigitata(iniziale.obiettivo?.inizio ?: Period.MONTH.range(oggi).from))
    var scadenza by mutableStateOf(dataDigitata(iniziale.obiettivo?.scadenza ?: Period.YEAR.range(oggi).to))

    private val partenza = risultato()

    val modificato: Boolean get() = risultato() != partenza

    /** Il piano compilato, oppure le frasi che dicono cosa manca. */
    fun risultato(): Pair<PianoCategoria?, List<String>> {
        if (!conObiettivo) return PianoCategoria(categoryId, tipo, null) to emptyList()
        val cifra = leggiImporto(importo)
        val da = leggiData(inizio)
        val a = leggiData(scadenza)
        val problemi = buildList {
            if (cifra == null || cifra <= 0) add("Scrivi la cifra dell'obiettivo.")
            if (da == null) add("La data di inizio non è valida.")
            if (a == null) add("La scadenza non è valida.")
            if (da != null && a != null && a < da) add("La scadenza viene prima dell'inizio.")
        }
        if (problemi.isNotEmpty()) return null to problemi
        return PianoCategoria(categoryId, tipo, Obiettivo(cifra!!, da!!, a!!)) to emptyList()
    }

    /** Come lo si riscriverebbe a mano: 1500,00, senza separatore delle migliaia. */
    private fun Money(centesimi: Long) = "${centesimi / 100},${(centesimi % 100).toString().padStart(2, '0')}"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ModuloPianoCategoria(stato: StatoModuloPiano) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("TIPO DI SPESA", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(stato.tipo == null, { stato.tipo = null }, label = { Text("Non classificata") })
            TipoSpesa.entries.forEach { t ->
                FilterChip(stato.tipo == t, { stato.tipo = t }, label = { Text(t.etichetta) })
            }
        }
        stato.tipo?.let { Text(it.descrizione, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }

        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Obiettivo con scadenza", fontWeight = FontWeight.Medium)
                Text(
                    if (stato.tipo == TipoSpesa.RISPARMIO) "Quanto mettere da parte entro la scadenza."
                    else "Quanto spendere al massimo fra inizio e scadenza.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(stato.conObiettivo, { stato.conObiettivo = it })
        }
        if (stato.conObiettivo) {
            OutlinedTextField(stato.importo, { stato.importo = it }, Modifier.fillMaxWidth(), label = { Text("Cifra (€)") }, singleLine = true)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(stato.inizio, { stato.inizio = it }, Modifier.weight(1f), label = { Text("Dal (gg/mm/aaaa)") }, singleLine = true)
                OutlinedTextField(stato.scadenza, { stato.scadenza = it }, Modifier.weight(1f), label = { Text("Entro il") }, singleLine = true)
            }
        }
    }
}

/** I colori dei tre tipi, gli stessi in ogni grafico. */
@Composable
fun coloreTipo(tipo: TipoSpesa?): Color = when (tipo) {
    TipoSpesa.NECESSARIA -> Color(0xFF4F7CC4)
    TipoSpesa.DISCREZIONALE -> Color(0xFFE08A3C)
    TipoSpesa.RISPARMIO -> MaterialTheme.soldi.entrata
    null -> MaterialTheme.colorScheme.outline
}

/**
 * Le uscite divise per tipo: una barra sola, a fette, con la legenda sotto.
 * Risponde a "quanto di quello che spendo potrei non spendere".
 */
@Composable
fun GraficoTipiSpesa(ripartizione: Map<TipoSpesa?, Long>, modifier: Modifier = Modifier) {
    val totale = ripartizione.values.filter { it > 0 }.sum()
    val voci = (TipoSpesa.entries + listOf<TipoSpesa?>(null)).map { it to (ripartizione[it] ?: 0L).coerceAtLeast(0) }.filter { it.second > 0 }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (totale <= 0) {
            Text("Nessuna uscita nel periodo.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@Column
        }
        Row(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp))) {
            voci.forEach { (tipo, valore) ->
                Box(Modifier.weight(valore.toFloat()).fillMaxHeight().background(coloreTipo(tipo)))
            }
        }
        voci.forEach { (tipo, valore) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(coloreTipo(tipo)))
                Spacer(Modifier.width(8.dp))
                Text(tipo?.etichetta ?: "Non classificate", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Text("${valore * 100 / totale}%", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(12.dp))
                Text(importo(valore), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            }
        }
        if (ripartizione[null] != null && (ripartizione[null] ?: 0) > 0) {
            Text(
                "Le categorie si classificano in Categorie, aprendone una.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Un obiettivo e la sua barra: quanto fatto, quanto manca, se si e' in linea. */
@Composable
fun RigaObiettivoCategoria(nome: String, a: Avanzamento, modifier: Modifier = Modifier) {
    val colore = when {
        a.raggiunto -> MaterialTheme.soldi.entrata
        a.superato -> MaterialTheme.soldi.uscita
        a.inLinea -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.soldi.avviso
    }
    val stato = when {
        a.raggiunto -> "Raggiunto"
        a.superato -> "Superato di ${importo(a.fatto - a.obiettivo.importo)}"
        a.scaduto -> "Scaduto"
        a.daRaggiungere && a.inLinea -> "In linea · ${a.giorniRimasti} giorni"
        a.daRaggiungere -> "Indietro · mancano ${importo(a.obiettivo.importo - a.fatto)}"
        a.inLinea -> "Nei limiti · restano ${importo(a.obiettivo.importo - a.fatto)}"
        else -> "Sopra il ritmo · restano ${importo((a.obiettivo.importo - a.fatto).coerceAtLeast(0))}"
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(nome, Modifier.weight(1f), fontWeight = FontWeight.Medium)
            Text("${importo(a.fatto)} / ${importo(a.obiettivo.importo)}", style = MaterialTheme.typography.bodySmall)
        }
        Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
            Box(Modifier.fillMaxWidth(a.frazione.coerceIn(0.01f, 1f)).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(colore))
        }
        Text(
            "$stato · entro il ${dataItaliana(a.obiettivo.scadenza)}",
            style = MaterialTheme.typography.labelSmall, color = colore,
        )
    }
}
