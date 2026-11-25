package it.mybudget.next.ui

import it.mybudget.ui.*

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import it.mybudget.core.account.AccountsOverview
import it.mybudget.core.account.PatrimonioPunto
import it.mybudget.core.account.SelectedBalance
import it.mybudget.core.home.CategorySlice
import it.mybudget.core.home.HomeSummary
import it.mybudget.core.home.Period
import it.mybudget.core.home.PeriodSelection
import it.mybudget.core.home.TransferRow
import it.mybudget.core.home.TxnRow
import it.mybudget.core.home.variazione
import kotlinx.datetime.LocalDate
import java.awt.Cursor

/*
 * I pezzi della home: composable piccoli, senza accesso al database. Ricevono
 * dati già pronti e restituiscono eventi; chi li compone decide cosa farne.
 * Un cambio dentro uno solo di loro ricompone solo quello.
 */

// ===================================================================== periodo

@Composable
fun PannelloPeriodo(
    periodo: PeriodSelection,
    oggi: LocalDate,
    onPeriodo: (PeriodSelection) -> Unit,
) {
    var menuAperto by remember { mutableStateOf(false) }
    var scegliIntervallo by remember { mutableStateOf(false) }

    val scelto = periodo as? PeriodSelection.Calendar
    val altroAttivo = scelto == null || !scelto.period.primary

    if (scegliIntervallo) {
        val corrente = periodo.range(oggi)
        DialogoIntervallo(
            daIniziale = corrente.from,
            aIniziale = corrente.to,
            onAnnulla = { scegliIntervallo = false },
            onScelto = { da, a ->
                scegliIntervallo = false
                onPeriodo(PeriodSelection.Custom(da, a))
            },
        )
    }

    Etichetta("PERIODO")
    Spacer(Modifier.height(6.dp))
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = 6.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                Period.primary.forEach { p ->
                    SchedaPeriodo(p.label, scelto?.period == p, { onPeriodo(PeriodSelection.Calendar(p)) }, Modifier.weight(1f))
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                Box(Modifier.fillMaxWidth()) {
                    SchedaPeriodo("Altro periodo ▾", altroAttivo, { menuAperto = true }, Modifier.fillMaxWidth())
                    DropdownMenu(expanded = menuAperto, onDismissRequest = { menuAperto = false }) {
                        Period.secondary.forEach { p ->
                            val attivo = scelto?.period == p
                            DropdownMenuItem(
                                text = { VoceMenu(p.label, attivo) },
                                onClick = { menuAperto = false; onPeriodo(PeriodSelection.Calendar(p)) },
                            )
                        }
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { VoceMenu("Fra due date…", periodo is PeriodSelection.Custom) },
                            onClick = { menuAperto = false; scegliIntervallo = true },
                        )
                    }
                }
            }
            Spacer(Modifier.height(2.dp))
            NavigazionePeriodo(periodo, oggi, onPeriodo) { scegliIntervallo = true }
        }
    }
}

@Composable
private fun VoceMenu(testo: String, attiva: Boolean) {
    Text(
        testo,
        fontWeight = if (attiva) FontWeight.Bold else FontWeight.Normal,
        color = if (attiva) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        softWrap = false,
    )
}

@Composable
private fun SchedaPeriodo(testo: String, selezionata: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val tinta = if (selezionata) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier.clip(RoundedCornerShape(6.dp)).clickable(onClick = onClick).padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            testo,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (selezionata) FontWeight.SemiBold else FontWeight.Normal,
            color = tinta, maxLines = 1, softWrap = false, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        Box(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(if (selezionata) tinta else Color.Transparent))
    }
}

@Composable
private fun NavigazionePeriodo(
    periodo: PeriodSelection,
    oggi: LocalDate,
    onPeriodo: (PeriodSelection) -> Unit,
    onApriIntervallo: () -> Unit,
) {
    val calendario = periodo as? PeriodSelection.Calendar
    val navigabile = periodo.supportsNavigation && calendario != null
    val avanti = periodo.canGoForward(oggi)

    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        if (navigabile) TextButton(onClick = { onPeriodo(calendario.copy(offset = calendario.offset - 1)) }) { Text("‹") }
        else Spacer(Modifier.width(12.dp))

        Column(
            Modifier.weight(1f).clickable(enabled = periodo is PeriodSelection.Custom) { onApriIntervallo() },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(periodo.describe(oggi), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
            if (navigabile && !periodo.isCurrent(oggi)) {
                Text(
                    "Torna a oggi",
                    Modifier.clickable { onPeriodo(calendario.copy(offset = 0)) }.padding(top = 2.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }

        if (navigabile) TextButton(onClick = { onPeriodo(calendario.copy(offset = calendario.offset + 1)) }, enabled = avanti) { Text("›") }
        else Spacer(Modifier.width(12.dp))
    }
}

// ===================================================================== conti

@Composable
fun PannelloSaldo(
    filtro: FiltroConti,
    elenco: AccountsOverview?,
    saldo: SelectedBalance,
    riepilogo: HomeSummary,
    simboli: Map<String, String>,
    onFiltro: (FiltroConti) -> Unit,
) {
    val simbolo = simboli[saldo.currency] ?: saldo.currency

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            TendinaConti(filtro, elenco, simboli, onFiltro)

            Spacer(Modifier.height(14.dp))
            Etichetta("SALDO")
            Text(
                importo(saldo.total, saldo.currency, simbolo),
                style = MaterialTheme.typography.headlineSmall,
                fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold,
                color = if (saldo.total < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
            if (saldo.isFiltered) {
                Text("${saldo.excluded} conti fuori dal saldo", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            Spacer(Modifier.height(14.dp))
            HorizontalDivider()
            Spacer(Modifier.height(14.dp))

            Row(Modifier.fillMaxWidth()) {
                Colonna("Entrate", riepilogo.income, positivo = true, modifier = Modifier.weight(1f))
                Box(Modifier.width(1.dp).height(38.dp).background(MaterialTheme.colorScheme.outlineVariant))
                Colonna("Uscite", riepilogo.expense, positivo = false, modifier = Modifier.weight(1f))
            }

            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(movimenti(riepilogo.movements), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    importoConSegno(riepilogo.balance),
                    fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold,
                    color = if (riepilogo.balance >= 0) verde() else MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun TendinaConti(
    filtro: FiltroConti,
    elenco: AccountsOverview?,
    simboli: Map<String, String>,
    onFiltro: (FiltroConti) -> Unit,
) {
    var aperta by remember { mutableStateOf(false) }

    Box {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { aperta = true }
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(filtro.etichetta, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false)
            Text("▾", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        DropdownMenu(expanded = aperta, onDismissRequest = { aperta = false }, modifier = Modifier.heightIn(max = 420.dp).widthIn(min = 260.dp)) {
            DropdownMenuItem(text = { Text("Tutti i conti", fontWeight = FontWeight.Medium) }, onClick = { aperta = false; onFiltro(FiltroConti.Tutti) })
            HorizontalDivider()

            elenco?.active?.forEach { gruppo ->
                DropdownMenuItem(
                    text = {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(gruppo.typeName, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                            Text("tutti", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    },
                    onClick = { aperta = false; onFiltro(FiltroConti.Tipo(gruppo.typeName, gruppo.accounts.map { it.id }.toSet())) },
                )
                gruppo.accounts.forEach { conto ->
                    DropdownMenuItem(
                        text = {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(conto.name, style = MaterialTheme.typography.bodyMedium)
                                Spacer(Modifier.width(16.dp))
                                Text(
                                    importo(conto.balance, conto.currency, simboli[conto.currency] ?: conto.currency),
                                    style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace,
                                    color = if (conto.balance < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                        onClick = { aperta = false; onFiltro(FiltroConti.Uno(conto.name, conto.id)) },
                    )
                }
            }
        }
    }
}

@Composable
private fun Colonna(etichetta: String, valore: Long, positivo: Boolean, modifier: Modifier = Modifier) {
    Column(modifier.padding(horizontal = 4.dp)) {
        Text(etichetta.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false)
        Spacer(Modifier.height(4.dp))
        Text(
            importo(valore), style = MaterialTheme.typography.titleMedium,
            fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold,
            color = if (positivo) verde() else MaterialTheme.colorScheme.error,
            maxLines = 1, softWrap = false,
        )
    }
}

@Composable
fun SelettoreSezione(sezione: SezioneHome, onCambia: (SezioneHome) -> Unit) {
    Etichetta("VEDI")
    Spacer(Modifier.height(6.dp))
    Column(Modifier.fillMaxWidth()) {
        SezioneHome.entries.forEach { s ->
            val selezionata = s == sezione
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                    .background(if (selezionata) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                    .clickable { onCambia(s) }
                    .padding(horizontal = 14.dp, vertical = 11.dp),
            ) {
                Text(
                    s.etichetta,
                    fontWeight = if (selezionata) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selezionata) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1, softWrap = false,
                )
            }
            Spacer(Modifier.height(2.dp))
        }
    }
}

@Composable
internal fun Etichetta(testo: String) {
    Text(testo, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false)
}

// ================================================================== categorie

@Composable
internal fun tintaFetta(fetta: CategorySlice, posizione: Int): Color =
    coloreDaHex(fetta.color) ?: coloreDaHex(COLORI[posizione % COLORI.size]) ?: MaterialTheme.colorScheme.primary

@Composable
fun ConfrontoPeriodo(adesso: Long, prima: Long?, nomePrima: String, entrate: Boolean) {
    val scarto = prima?.let { variazione(adesso, it) }
    val frase = when {
        prima == null -> return
        scarto == null && adesso == 0L -> return
        scarto == null -> "In $nomePrima non c'era niente"
        scarto == 0 -> "Come $nomePrima"
        scarto > 0 -> "+$scarto% rispetto a $nomePrima"
        else -> "$scarto% rispetto a $nomePrima"
    }
    val aumenta = (scarto ?: 0) > 0
    val tinta = when {
        scarto == null || scarto == 0 -> MaterialTheme.colorScheme.onSurfaceVariant
        aumenta == entrate -> verde()
        else -> MaterialTheme.colorScheme.error
    }

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(frase, style = MaterialTheme.typography.bodySmall, color = tinta)
        if (prima > 0) {
            Text(importo(prima), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun GraficoTorta(fette: List<CategorySlice>, totale: Long) {
    if (totale <= 0 || fette.isEmpty()) return

    val tinte = fette.mapIndexed { posto, fetta -> tintaFetta(fetta, posto) }
    val sfondo = MaterialTheme.colorScheme.surface

    Card(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) {
            Canvas(Modifier.size(170.dp)) {
                val lato = minOf(size.width, size.height)
                val angolo = Size(lato, lato)
                val origine = Offset((size.width - lato) / 2f, (size.height - lato) / 2f)

                var inizio = -90f
                fette.forEachIndexed { posto, fetta ->
                    val ampiezza = fetta.share(totale) * 360f
                    drawArc(color = tinte[posto], startAngle = inizio, sweepAngle = ampiezza, useCenter = true, topLeft = origine, size = angolo)
                    drawArc(color = sfondo, startAngle = inizio, sweepAngle = ampiezza, useCenter = true, topLeft = origine, size = angolo, style = Stroke(width = 2f))
                    inizio += ampiezza
                }
            }
        }
    }
}

@Composable
fun RigaCategoria(fetta: CategorySlice, posizione: Int, totale: Long, selezionata: Boolean, onClick: () -> Unit) {
    val quota = fetta.share(totale)
    val tinta = tintaFetta(fetta, posizione)

    Card(
        Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = if (selezionata) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
        ),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    IconaTonda(fetta.icon, tinta)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(fetta.name, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false)
                        Text(
                            "${fetta.movements} mov. · media ${importo(fetta.averagePerMovement)}",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, softWrap = false,
                        )
                    }
                }
                Text(importo(fetta.amount), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
            }
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                Box(Modifier.fillMaxWidth(quota).height(4.dp).clip(RoundedCornerShape(2.dp)).background(tinta))
            }
        }
    }
}

@Composable
fun IconaTonda(icona: String?, tinta: Color, dimensione: Int = 30) {
    val glifo = glifoIcona(icona)
    Box(
        Modifier.size(dimensione.dp).clip(CircleShape).background(tinta.copy(alpha = if (glifo != null) 0.16f else 1f)),
        contentAlignment = Alignment.Center,
    ) {
        if (glifo != null) Text(glifo, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun NienteQui(testo: String) {
    Box(Modifier.fillMaxWidth().padding(vertical = 40.dp), Alignment.Center) {
        Text(testo, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// =================================================================== movimenti

@Composable
fun RigaMovimento(
    riga: TxnRow,
    scelta: Boolean,
    inSelezione: Boolean,
    onToggleScelta: () -> Unit,
    onApri: () -> Unit,
    onElimina: (() -> Unit)?,
) {
    Card(
        Modifier.fillMaxWidth().clickable { onApri() },
        colors = CardDefaults.cardColors(
            containerColor = if (scelta) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        ),
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 8.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (inSelezione) {
                Checkbox(checked = scelta, onCheckedChange = { onToggleScelta() })
                Spacer(Modifier.width(8.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(riga.note?.takeIf { it.isNotBlank() } ?: "(senza nota)", fontWeight = FontWeight.SemiBold)
                Text(
                    listOfNotNull(
                        dataItaliana(riga.date),
                        riga.accountName.takeIf { it.isNotBlank() },
                        riga.categoryName,
                        "${riga.voci} voci".takeIf { riga.voci > 1 },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (riga.tags.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        riga.tags.forEach { tag ->
                            Box(
                                Modifier.clip(RoundedCornerShape(6.dp))
                                    .background((coloreDaHex(tag.color) ?: MaterialTheme.colorScheme.secondaryContainer).copy(alpha = 0.22f))
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            ) { Text(tag.name, style = MaterialTheme.typography.labelSmall) }
                        }
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(importo(kotlin.math.abs(riga.amountBase)), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
                if (onElimina != null) {
                    TextButton(onClick = onApri) { Text("Modifica") }
                    TextButton(onClick = onElimina) { Text("Elimina", color = MaterialTheme.colorScheme.error) }
                }
            }
        }
    }
}

@Composable
fun RigaGiroconto(g: TransferRow, onApri: () -> Unit) {
    Card(Modifier.fillMaxWidth().widthIn(max = 720.dp).clickable { onApri() }) {
        Row(Modifier.padding(14.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(g.fromAccount, fontWeight = FontWeight.Medium)
                    Text("  →  ", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(g.toAccount, fontWeight = FontWeight.Medium)
                }
                Text(
                    listOfNotNull(dataItaliana(g.date), g.note?.takeIf { it.isNotBlank() }).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(importo(g.amount), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
                TextButton(onClick = onApri) { Text("Modifica") }
            }
        }
    }
}

// =================================================================== patrimonio

@Composable
fun PannelloPatrimonio(
    elenco: AccountsOverview?,
    andamento: List<PatrimonioPunto>,
    simbolo: String,
    filtroAttivo: Boolean,
) {
    if (elenco == null) return
    val tintaPatrimonio = MaterialTheme.colorScheme.primary
    val tintaLiquidita = verde()

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp)) {
            NumeroGrande("Patrimonio netto", elenco.netWorth, elenco.baseCurrency, simbolo, tintaPatrimonio)
            Spacer(Modifier.height(10.dp))
            NumeroGrande("Liquidità disponibile", elenco.liquidity, elenco.baseCurrency, simbolo, tintaLiquidita)

            if (filtroAttivo) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "Questi due contano tutti i conti: il filtro qui accanto vale per le spese e le entrate, non per quanto si ha.",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (elenco.foreignHoldings.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Text(
                    "VALUTE ESTERE (CONVERTITE CON TASSI BCE)",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
                )
                Spacer(Modifier.height(6.dp))
                elenco.foreignHoldings.forEach { holding ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text(holding.currency, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                            holding.rateToBase?.let { rate ->
                                val arrotondato = kotlin.math.round(rate * 10000.0) / 10000.0
                                Text(
                                    "1 ${holding.currency} ≈ $arrotondato ${elenco.baseCurrency}",
                                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1, softWrap = false,
                                )
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                importo(holding.nativeTotal, holding.currency, holding.currency),
                                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                                fontFamily = FontFamily.Monospace, maxLines = 1, softWrap = false,
                            )
                            holding.convertedBaseTotal?.let { convertito ->
                                Text(
                                    "≈ " + importo(convertito, elenco.baseCurrency, simbolo),
                                    style = MaterialTheme.typography.labelSmall, color = tintaLiquidita,
                                    fontFamily = FontFamily.Monospace, maxLines = 1, softWrap = false,
                                )
                            }
                        }
                    }
                }
            }

            if (elenco.outsideBaseCurrency.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "${elenco.outsideBaseCurrency.size} conti in valuta estera non hanno un tasso disponibile e restano fuori dai totali.",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (andamento.size >= 2) {
                Spacer(Modifier.height(20.dp))
                GraficoAndamento(andamento, tintaPatrimonio, tintaLiquidita, simbolo)
            }
        }
    }
}

@Composable
private fun NumeroGrande(etichetta: String, valore: Long, valuta: String, simbolo: String, tinta: Color) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f, fill = false), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(9.dp).clip(CircleShape).background(tinta))
            Spacer(Modifier.width(8.dp))
            Text(etichetta, style = MaterialTheme.typography.bodyMedium, maxLines = 1, softWrap = false)
        }
        Spacer(Modifier.width(12.dp))
        Text(
            importo(valore, valuta, simbolo), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.titleMedium,
            color = if (valore < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            maxLines = 1, softWrap = false,
        )
    }
}

@Composable
internal fun GraficoAndamento(punti: List<PatrimonioPunto>, tintaPatrimonio: Color, tintaLiquidita: Color, simbolo: String) {
    val valori = punti.map { it.netWorth } + punti.map { it.liquidity }
    val massimo = valori.max()
    val minimo = valori.min()
    val ampiezza = (massimo - minimo).coerceAtLeast(1)
    val griglia = MaterialTheme.colorScheme.outlineVariant

    Text(importo(massimo, simbolo = simbolo), style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)

    Canvas(Modifier.fillMaxWidth().height(180.dp).padding(vertical = 4.dp)) {
        fun y(valore: Long): Float = size.height - ((valore - minimo).toFloat() / ampiezza) * size.height
        fun x(indice: Int): Float = if (punti.size == 1) size.width / 2f else indice.toFloat() / (punti.size - 1) * size.width

        if (minimo < 0 && massimo > 0) {
            val zero = y(0)
            drawLine(griglia, Offset(0f, zero), Offset(size.width, zero), strokeWidth = 1f)
        }

        fun linea(prendi: (PatrimonioPunto) -> Long, tinta: Color, spessore: Float) {
            val strada = Path()
            punti.forEachIndexed { i, punto ->
                val px = x(i); val py = y(prendi(punto))
                if (i == 0) strada.moveTo(px, py) else strada.lineTo(px, py)
            }
            drawPath(strada, tinta, style = Stroke(width = spessore))
            drawCircle(tinta, radius = spessore * 1.8f, center = Offset(x(punti.lastIndex), y(prendi(punti.last()))))
        }

        linea({ it.liquidity }, tintaLiquidita, 3f)
        linea({ it.netWorth }, tintaPatrimonio, 5f)
    }

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(importo(minimo, simbolo = simbolo), style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            "${meseBreve(punti.first().fine)} → ${meseBreve(punti.last().fine)}",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ================================================================== divisore

/**
 * Il bordo che si trascina per ridimensionare una colonna. Il delta arriva a
 * ogni movimento; chi lo usa lo tiene in uno stato letto solo dal layout.
 */
@Composable
fun DivisoreRidimensionabile(onTrascina: (Dp) -> Unit) {
    val density = LocalDensity.current
    Box(
        Modifier.width(9.dp).fillMaxHeight()
            .pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(Cursor.E_RESIZE_CURSOR)))
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, dragAmount ->
                    change.consume()
                    onTrascina(with(density) { dragAmount.toDp() })
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.width(1.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outlineVariant))
    }
}
