package it.mybudget.next.editor

import it.mybudget.ui.*

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.foundation.layout.widthIn
import it.mybudget.core.account.AccountView
import it.mybudget.core.category.CategoryNode
import it.mybudget.core.claim.ClaimView
import it.mybudget.core.claim.PersonNode
import it.mybudget.core.txn.LineDraft
import it.mybudget.core.txn.valutaEspressione
import it.mybudget.next.ui.SelettoreCategoria
import it.mybudget.next.ui.SelettoreConto
import it.mybudget.ui.coloreDaHex
import it.mybudget.ui.importo
import it.mybudget.ui.leggiImporto

@Composable
fun SchedaTipo(testo: String, selezionata: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val tinta = if (selezionata) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier.clip(RoundedCornerShape(6.dp)).clickable(onClick = onClick).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(testo, fontWeight = if (selezionata) FontWeight.SemiBold else FontWeight.Normal, color = tinta)
        Spacer(Modifier.height(5.dp))
        Box(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(if (selezionata) tinta else androidx.compose.ui.graphics.Color.Transparent))
    }
}

@Composable
fun CampoScelta(etichetta: String, valore: String?, valoreVuoto: String? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(etichetta, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            valore ?: valoreVuoto ?: "Scegli",
            fontWeight = if (valore != null) FontWeight.Medium else FontWeight.Normal,
            color = when {
                valore != null -> MaterialTheme.colorScheme.onSurface
                valoreVuoto != null -> MaterialTheme.colorScheme.onSurfaceVariant
                else -> MaterialTheme.colorScheme.error
            },
        )
    }
}

/**
 * Una spesa pagata con più conti: il totale sta in cima al modulo, e qui si
 * dice quanto ne paga ognuno. L'ultimo conto prende il residuo, così la
 * somma torna sempre al totale.
 */
@Composable
fun SezioneMultiConto(
    stato: EditorStato,
    onScegliConto: (indice: Int) -> Unit,
) {
    val totale = stato.importoCorrente()
    val quote = quoteSuPiuConti(totale, stato.ripartizioneConti)
    val ripartizione = stato.ripartizioneConti

    Column(Modifier.padding(14.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("Spesa su più conti", fontWeight = FontWeight.Medium)
                Text("Totale spesa: ${importo(totale, stato.valuta, stato.valuta)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = {
                stato.contoId = ripartizione.firstOrNull()?.contoId ?: stato.contoId
                stato.ripartizioneConti = emptyList()
            }) { Text("Torna a conto singolo", style = MaterialTheme.typography.labelSmall) }
        }
        Spacer(Modifier.height(8.dp))

        ripartizione.forEachIndexed { index, cq ->
            val conto = stato.conti.firstOrNull { it.id == cq.contoId }
            val ultimo = index == ripartizione.lastIndex
            Card(
                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
            ) {
                Column(Modifier.padding(10.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.clickable { onScegliConto(index) }, verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(10.dp).clip(CircleShape).background(coloreDaHex(conto?.color) ?: MaterialTheme.colorScheme.primary))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                conto?.name ?: "Scegli conto…", fontWeight = FontWeight.SemiBold,
                                color = if (conto == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("▾", style = MaterialTheme.typography.labelSmall)
                        }
                        if (ripartizione.size > 2) {
                            IconButton(
                                onClick = { stato.ripartizioneConti = ripartizione.filterIndexed { i, _ -> i != index } },
                                modifier = Modifier.size(28.dp),
                            ) { Icon(Icons.Rounded.Close, contentDescription = "Rimuovi conto", modifier = Modifier.size(16.dp)) }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    if (ultimo) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Residuo automatico:", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(importo(quote[index], stato.valuta, stato.valuta), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        }
                    } else {
                        var testo by remember(index) { mutableStateOf(cq.importoManuale?.let { importo(it, stato.valuta, stato.valuta) } ?: "") }
                        OutlinedTextField(
                            value = testo,
                            onValueChange = { nuovo ->
                                testo = nuovo
                                val letto = leggiImporto(nuovo, stato.valuta)
                                stato.ripartizioneConti = stato.ripartizioneConti.mapIndexed { i, item -> if (i == index) item.copy(importoManuale = letto) else item }
                            },
                            label = { Text("Importo su questo conto") }, placeholder = { Text("0,00") },
                            singleLine = true, modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(6.dp))
        TextButton(onClick = {
            val gia = ripartizione.mapNotNull { it.contoId }.toSet()
            stato.ripartizioneConti = ripartizione + ContoQuota(stato.conti.firstOrNull { it.id !in gia }?.id, null)
        }) { Text("+ Aggiungi un altro conto") }
    }
}

/** La scheda "da farsi rimborsare": uno o più debitori, divisi per importo, quote o percentuale. */
@Composable
fun SchedaRimborso(
    stato: Rimborso,
    persone: List<PersonNode>,
    importoSpesa: Long,
    onCambia: (Rimborso) -> Unit,
    onNuovaPersona: () -> Unit,
) {
    var menuAggiungi by remember { mutableStateOf(false) }
    val debitori = stato.debitori
    val quote = remember(importoSpesa, debitori, stato.modalita) { calcolaQuoteRimborsi(importoSpesa, debitori, stato.modalita) }
    val somma = quote.values.sum()
    val perId = remember(persone) { persone.associateBy { it.id } }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Row(
                Modifier.fillMaxWidth().clickable { onCambia(stato.copy(attivo = !stato.attivo)) },
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Da farsi rimborsare", fontWeight = FontWeight.Medium)
                    Text("Chi ti deve indietro questa spesa, e quanto.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                androidx.compose.material3.Checkbox(stato.attivo, onCheckedChange = null)
            }

            if (stato.attivo) {
                Spacer(Modifier.height(10.dp)); HorizontalDivider(); Spacer(Modifier.height(8.dp))
                Text("MODALITÀ DI RIPARTIZIONE", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ModalitaRipartizione.entries.forEach { m ->
                        FilterChip(selected = stato.modalita == m, onClick = { onCambia(stato.copy(modalita = m)) }, label = { Text(m.etichetta) })
                    }
                }

                Spacer(Modifier.height(10.dp))
                debitori.forEachIndexed { index, deb ->
                    val p = perId[deb.personaId]
                    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(10.dp).clip(CircleShape).background(coloreDaHex(p?.color) ?: MaterialTheme.colorScheme.primary))
                                Spacer(Modifier.width(8.dp))
                                Text(p?.name ?: "Persona", fontWeight = FontWeight.SemiBold)
                            }
                            IconButton(
                                onClick = { onCambia(stato.copy(debitori = debitori.filterIndexed { i, _ -> i != index })) },
                                modifier = Modifier.size(28.dp),
                            ) { Icon(Icons.Rounded.Close, contentDescription = "Rimuovi debitore", modifier = Modifier.size(16.dp)) }
                        }
                        Spacer(Modifier.height(4.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = deb.valoreTesto,
                                onValueChange = { nuovo ->
                                    onCambia(stato.copy(debitori = debitori.mapIndexed { i, d -> if (i == index) d.copy(valoreTesto = nuovo) else d }))
                                },
                                label = {
                                    Text(when (stato.modalita) {
                                        ModalitaRipartizione.IMPORTO -> "Importo (€)"
                                        ModalitaRipartizione.QUOTE -> "Quote (parti)"
                                        ModalitaRipartizione.PERCENTUALE -> "Percentuale (%)"
                                    })
                                },
                                placeholder = {
                                    Text(when (stato.modalita) {
                                        ModalitaRipartizione.IMPORTO -> importo(importoSpesa)
                                        ModalitaRipartizione.QUOTE -> "1"
                                        ModalitaRipartizione.PERCENTUALE -> "50"
                                    })
                                },
                                singleLine = true, modifier = Modifier.weight(1f),
                            )
                            Text("= ${importo(quote[deb.personaId] ?: 0L)}", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    if (index < debitori.lastIndex) { Spacer(Modifier.height(4.dp)); HorizontalDivider(); Spacer(Modifier.height(4.dp)) }
                }

                Spacer(Modifier.height(6.dp))
                Box {
                    TextButton(onClick = { menuAggiungi = true }) {
                        Text(if (debitori.isEmpty()) "Scegli chi ti deve il rimborso" else "+ Aggiungi un'altra persona")
                    }
                    DropdownMenu(expanded = menuAggiungi, onDismissRequest = { menuAggiungi = false }) {
                        val gia = debitori.map { it.personaId }.toSet()
                        val disponibili = persone.filter { it.id !in gia }
                        disponibili.forEach { p ->
                            DropdownMenuItem(
                                leadingIcon = { Box(Modifier.size(10.dp).clip(CircleShape).background(coloreDaHex(p.color) ?: MaterialTheme.colorScheme.primary)) },
                                text = { Text(p.name) },
                                onClick = { menuAggiungi = false; onCambia(stato.copy(debitori = debitori + DebitoreVoce(p.id))) },
                            )
                        }
                        if (disponibili.isNotEmpty()) HorizontalDivider()
                        DropdownMenuItem(text = { Text("Nuova persona…") }, onClick = { menuAggiungi = false; onNuovaPersona() })
                    }
                }

                if (debitori.size > 1) {
                    Spacer(Modifier.height(8.dp)); HorizontalDivider(); Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Totale da rimborsare:", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            "${importo(somma)} su ${importo(importoSpesa)}",
                            fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold,
                            color = if (somma > importoSpesa) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}

/** Le entrate possono chiudere dei crediti aperti: qui si scelgono, e quanto va a ciascuno. */
@Composable
fun SchedaSaldature(
    aperti: List<ClaimView>,
    scelti: Map<String, Long>,
    importoEntrata: Long,
    onCambia: (Map<String, Long>) -> Unit,
) {
    val residuo = importoEntrata - scelti.values.sum()
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text("Chiude dei crediti", fontWeight = FontWeight.Medium)
            aperti.forEach { credito ->
                val scelto = credito.id in scelti
                Row(
                    Modifier.fillMaxWidth().clickable {
                        onCambia(if (scelto) scelti - credito.id else scelti + (credito.id to minOf(credito.remaining, residuo).coerceAtLeast(0)))
                    }.padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
                ) {
                    androidx.compose.material3.Checkbox(scelto, onCheckedChange = null, modifier = Modifier.padding(end = 10.dp))
                    Text("${credito.personName} · ${credito.note?.takeIf { it.isNotBlank() } ?: "senza nota"}", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    Text(importo(scelti[credito.id] ?: credito.remaining), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

/** Una voce in più di un movimento: importo, conto, categoria, nota. */
@Composable
fun DialogoVoce(
    voce: LineDraft,
    gruppiConti: List<it.mybudget.core.account.AccountGroup>,
    albero: List<CategoryNode>,
    decimali: Int,
    entrata: Boolean,
    onAnnulla: () -> Unit,
    onElimina: (() -> Unit)?,
    onConferma: (LineDraft) -> Unit,
) {
    val conti = remember(gruppiConti) { gruppiConti.flatMap { it.accounts } }
    var contoId by remember { mutableStateOf(voce.accountId.ifBlank { null }) }
    var categoriaId by remember { mutableStateOf(voce.categoryId) }
    var testoImporto by remember {
        mutableStateOf(if (voce.amount != 0L) importo(kotlin.math.abs(voce.amount), voce.currency, voce.currency, decimali) else "")
    }
    var nota by remember { mutableStateOf(voce.note.orEmpty()) }
    var sceglieConto by remember { mutableStateOf(false) }
    var sceglieCategoria by remember { mutableStateOf(false) }

    if (sceglieConto) {
        SelettoreConto(gruppiConti, null, "Scegli conto", { contoId = it.id; sceglieConto = false }, { sceglieConto = false })
    }
    if (sceglieCategoria) {
        SelettoreCategoria(albero, 0, { sceglieCategoria = false }, { categoriaId = it.id; sceglieCategoria = false })
    }

    Dialog(onDismissRequest = onAnnulla) {
        Surface(Modifier.widthIn(min = 360.dp, max = 420.dp), shape = RoundedCornerShape(12.dp)) {
            Column(Modifier.padding(20.dp)) {
                Text("Voce", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(testoImporto, { testoImporto = it }, Modifier.fillMaxWidth(), label = { Text("Importo") }, singleLine = true)
                Spacer(Modifier.height(8.dp))
                CampoDialogo("Conto", conti.firstOrNull { it.id == contoId }?.name) { sceglieConto = true }
                Spacer(Modifier.height(8.dp))
                CampoDialogo("Categoria", EditorStato.trovaCategoria(albero, categoriaId)?.name) { sceglieCategoria = true }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(nota, { nota = it }, Modifier.fillMaxWidth(), label = { Text("Nota") }, singleLine = true)
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    if (onElimina != null) TextButton(onClick = onElimina) { Text("Elimina", color = MaterialTheme.colorScheme.error) }
                    else Spacer(Modifier.width(1.dp))
                    Row {
                        TextButton(onClick = onAnnulla) { Text("Annulla") }
                        Button(onClick = {
                            val imp = valutaEspressione(testoImporto, voce.currency, decimali) ?: 0L
                            onConferma(voce.copy(accountId = contoId.orEmpty(), categoryId = categoriaId, amount = if (entrata) imp else -imp, note = nota.ifBlank { null }))
                        }) { Text("Salva") }
                    }
                }
            }
        }
    }
}

/** Un campo di sola lettura che apre una scelta: al posto delle tendine, che dentro un dialogo non si aprivano. */
@Composable
private fun CampoDialogo(etichetta: String, valore: String?, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(etichetta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(valore ?: "Scegli…", fontWeight = FontWeight.Medium, color = if (valore == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
    }
}
