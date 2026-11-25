package it.mybudget.next.griglia

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Add
import it.mybudget.ui.soldi
import it.mybudget.ui.*

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import it.mybudget.core.account.AccountGroup
import it.mybudget.core.category.CategoryNode
import it.mybudget.core.category.TagNode
import it.mybudget.core.claim.PersonNode
import it.mybudget.core.db.Currency
import it.mybudget.core.model.TxnKind
import it.mybudget.next.ui.SelettoreCategoria
import it.mybudget.next.ui.SelettoreConto
import it.mybudget.next.ui.SelettoreTag
import it.mybudget.next.ui.SelettoreValuta
import it.mybudget.ui.dataDigitata
import it.mybudget.ui.importo

// Colori dal tema: la griglia segue chiaro e scuro come il resto dell'app.
private val BORDO: Color @Composable get() = MaterialTheme.colorScheme.outlineVariant
private val TESTO: Color @Composable get() = MaterialTheme.colorScheme.onSurface
private val GRIGIO: Color @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant

/** Il colore del tipo di movimento: gli stessi dei soldi in tutta l'app. */
@Composable
private fun coloreTipo(tipo: TxnKind?): Color = when (tipo) {
    TxnKind.EXPENSE -> MaterialTheme.soldi.uscita
    TxnKind.INCOME -> MaterialTheme.soldi.entrata
    TxnKind.TRANSFER -> MaterialTheme.soldi.giroconto
    else -> TESTO
}

/**
 * Una riga a riposo: solo testo. Un clic la apre in modifica (o apre
 * l'editor completo, se è un giroconto o un movimento diviso in più voci).
 */
@Composable
fun RigaFissa(
    riga: RigaGriglia,
    numero: Int,
    colonne: List<Colonna>,
    larghezze: Map<Colonna, Dp>,
    dati: DatiGriglia,
    selezionata: Boolean,
    pari: Boolean,
    onSeleziona: (Boolean) -> Unit,
    onApri: () -> Unit,
) {
    val sfondo = when {
        selezionata -> MaterialTheme.colorScheme.secondaryContainer
        riga.soloLettura -> MaterialTheme.colorScheme.surfaceContainerHigh
        pari -> MaterialTheme.colorScheme.surfaceContainerLow
        else -> MaterialTheme.colorScheme.surfaceContainer
    }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 1.dp).clip(RoundedCornerShape(6.dp))
            .background(sfondo).clickable(onClick = onApri).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(36.dp), Alignment.Center) {
            if (!riga.soloLettura) Checkbox(checked = selezionata, onCheckedChange = onSeleziona)
            else Text(numero.toString(), style = MaterialTheme.typography.labelSmall, color = GRIGIO)
        }
        colonne.forEach { c ->
            Box(Modifier.width(larghezze.getValue(c)).padding(end = 8.dp), Alignment.CenterStart) {
                when (c) {
                    Colonna.IMPORTO -> Text(
                        importo(kotlin.math.abs(riga.importo(dati.decimali(riga.valuta)) ?: 0L), riga.valuta, riga.valuta, dati.decimali(riga.valuta)),
                        Modifier.fillMaxWidth(), color = TESTO, 
                        fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.End, maxLines = 1,
                    )
                    Colonna.TIPO -> Text(
                        etichettaTipo(riga.tipo), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold,
                        color = coloreTipo(riga.tipo),
                    )
                    Colonna.CATEGORIA -> {
                        val testo = if (riga.tipo == TxnKind.TRANSFER)
                            dati.conti.firstOrNull { it.id == riga.contoId }?.name.orEmpty() + " → " +
                                dati.conti.firstOrNull { it.id == riga.contoArrivoId }?.name.orEmpty().ifBlank { "…" }
                        else if (riga.voci > 1) "${riga.voci} voci"
                        else trovaCategoria(dati.categorieDi(riga.tipo), riga.categoriaId)?.name.orEmpty()
                        Text(testo, style = MaterialTheme.typography.bodySmall, color = TESTO, maxLines = 1)
                    }
                    else -> Text(
                        testoColonna(riga, c, dati.conti, dati.categorieDi(riga.tipo), dati.tag),
                        style = MaterialTheme.typography.bodySmall, color = TESTO, maxLines = 1,
                    )
                }
            }
        }
    }
}

/** Gli elenchi che una riga in modifica può aprire. */
private enum class Scelta { CONTO, CATEGORIA, VALUTA, TAG, RIMBORSO }

/**
 * Una riga in modifica: qui, e solo qui, ci sono i campi. Tab passa da una
 * cella all'altra; Invio nell'importo o nella nota scrive la riga.
 */
@Composable
fun RigaInModifica(
    riga: RigaGriglia,
    colonne: List<Colonna>,
    larghezze: Map<Colonna, Dp>,
    dati: DatiGriglia,
    nuova: Boolean,
    chiedeFocus: Boolean,
    onCambia: (RigaGriglia) -> Unit,
    onSalva: () -> Unit,
    onScarta: () -> Unit,
    onCreaCategoria: (TxnKind, String, String?) -> Pair<CategoryNode?, List<String>>,
    onCreaTag: (String) -> Pair<TagNode?, List<String>>,
) {
    val pronta = riga.pronta(dati.decimali(riga.valuta))
    val focusManager = LocalFocusManager.current
    val primoCampo = remember { FocusRequester() }
    LaunchedEffect(chiedeFocus) { if (chiedeFocus) runCatching { primoCampo.requestFocus() } }

    var aperta by remember { mutableStateOf<Scelta?>(null) }

    fun avanti() = focusManager.moveFocus(FocusDirection.Next)

    when (aperta) {
        Scelta.CONTO -> SelettoreConto(
            gruppi = dati.gruppiConti,
            escluso = if (riga.tipo == TxnKind.TRANSFER) riga.contoArrivoId else null,
            titolo = if (riga.tipo == TxnKind.TRANSFER) "Conto di partenza" else "Conto",
            onChiudi = { aperta = null },
            onScegli = {
                onCambia(riga.copy(contoId = it.id, valuta = if (riga.id == null) it.currency else riga.valuta))
                aperta = null; avanti()
            },
        )

        Scelta.CATEGORIA ->
            if (riga.tipo == TxnKind.TRANSFER) SelettoreConto(
                gruppi = dati.gruppiConti, escluso = riga.contoId, titolo = "Conto di arrivo",
                onChiudi = { aperta = null },
                onScegli = { onCambia(riga.copy(contoArrivoId = it.id)); aperta = null; avanti() },
            ) else SelettoreCategoria(
                albero = dati.categorieDi(riga.tipo), quanti = 0,
                onChiudi = { aperta = null },
                onScegli = { onCambia(riga.copy(categoriaId = it.id)); aperta = null; avanti() },
                onCrea = { nome, parentId -> onCreaCategoria(riga.tipo, nome, parentId) },
            )

        Scelta.VALUTA -> SelettoreValuta(
            valute = dati.valute, onChiudi = { aperta = null },
            onScegli = { onCambia(riga.copy(valuta = it)); aperta = null; avanti() },
        )

        Scelta.TAG -> SelettoreTag(
            tutti = dati.tag, scelti = riga.tagIds, onChiudi = { aperta = null },
            onConferma = { onCambia(riga.copy(tagIds = it)); aperta = null; avanti() },
            onCrea = onCreaTag,
        )

        Scelta.RIMBORSO, null -> Unit
    }

    Card(
        Modifier.fillMaxWidth().padding(vertical = 2.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (nuova) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = TESTO,
        ),
    ) {
        Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(36.dp), Alignment.Center) {
                androidx.compose.material3.Icon(
                    if (nuova) androidx.compose.material.icons.Icons.Rounded.Add else androidx.compose.material.icons.Icons.Rounded.Edit,
                    contentDescription = if (nuova) "Nuovo movimento" else "In modifica",
                    Modifier.size(16.dp), tint = GRIGIO,
                )
            }
            colonne.forEach { c ->
                Box(Modifier.width(larghezze.getValue(c)).padding(end = 4.dp)) {
                    when (c) {
                        Colonna.DATA -> CampoTesto(
                            valore = riga.dataTesto, segnaposto = "gg/mm/aaaa",
                            modifier = Modifier.focusRequester(primoCampo),
                            onCambia = { onCambia(riga.copy(dataTesto = it)) },
                        )

                        Colonna.TIPO -> CellaTipo(riga.tipo) { onCambia(riga.copy(tipo = it, categoriaId = null)) }

                        Colonna.CONTO -> CellaScelta(
                            testo = dati.conti.firstOrNull { it.id == riga.contoId }?.name ?: "Scegli conto...",
                            errore = riga.contoId == null, onApri = { aperta = Scelta.CONTO },
                        )

                        Colonna.CATEGORIA -> {
                            val trasf = riga.tipo == TxnKind.TRANSFER
                            val nome = if (trasf) dati.conti.firstOrNull { it.id == riga.contoArrivoId }?.name
                            else trovaCategoria(dati.categorieDi(riga.tipo), riga.categoriaId)?.name
                            CellaScelta(
                                testo = nome ?: if (trasf) "Scegli arrivo..." else "Scegli categoria...",
                                errore = nome == null, onApri = { aperta = Scelta.CATEGORIA },
                            )
                        }

                        Colonna.VALUTA -> CellaScelta(riga.valuta, errore = false, onApri = { aperta = Scelta.VALUTA }, grassetto = true)

                        Colonna.IMPORTO -> CampoTesto(
                            valore = riga.importoTesto, segnaposto = "", allineaADestra = true,
                            onCambia = { onCambia(riga.copy(importoTesto = it)) },
                            onInvio = onSalva,
                        )

                        Colonna.RIMBORSO -> CellaRimborso(riga, dati.persone, onCambia)

                        Colonna.NOTA -> CampoTesto(
                            valore = riga.nota, segnaposto = "",
                            onCambia = { onCambia(riga.copy(nota = it)) },
                            onInvio = onSalva,
                        )

                        Colonna.TAG -> CellaScelta(
                            testo = dati.tag.filter { it.id in riga.tagIds }.joinToString(", ") { it.name }.ifBlank { "Nessuno" },
                            errore = false, onApri = { aperta = Scelta.TAG },
                        )
                    }
                }
            }
            Row(Modifier.width(140.dp).padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton(
                    onClick = onSalva, enabled = pronta,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp), modifier = Modifier.height(36.dp),
                ) { Text("Salva", style = MaterialTheme.typography.labelMedium, maxLines = 1) }
                if (!nuova) TextButton(onClick = onScarta) {
                    androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.Close, contentDescription = "Scarta", Modifier.size(16.dp), tint = GRIGIO)
                }
            }
        }
    }
}

@Composable
private fun CampoTesto(
    valore: String,
    segnaposto: String,
    modifier: Modifier = Modifier,
    allineaADestra: Boolean = false,
    onCambia: (String) -> Unit,
    onInvio: (() -> Unit)? = null,
) {
    val focusManager = LocalFocusManager.current
    OutlinedTextField(
        value = valore, onValueChange = onCambia, singleLine = true,
        placeholder = if (segnaposto.isNotEmpty()) {
            { Text(segnaposto, style = MaterialTheme.typography.bodySmall, color = GRIGIO) }
        } else null,
        textStyle = MaterialTheme.typography.bodySmall.copy(
            
            textAlign = if (allineaADestra) TextAlign.End else TextAlign.Start,
            fontWeight = if (allineaADestra) FontWeight.SemiBold else FontWeight.Normal,
        ),
        modifier = modifier.fillMaxWidth().height(48.dp).onPreviewKeyEvent { e ->
            if (e.type != KeyEventType.KeyDown) false
            else when (e.key) {
                Key.Enter -> { if (onInvio != null) onInvio() else focusManager.moveFocus(FocusDirection.Next); true }
                Key.Tab -> { focusManager.moveFocus(if (e.isShiftPressed) FocusDirection.Previous else FocusDirection.Next); true }
                else -> false
            }
        },
    )
}

/** Una cella che apre una scelta: una scatola con il focus visibile e gli stessi tasti di un campo. */
@Composable
private fun CellaScelta(testo: String, errore: Boolean, onApri: () -> Unit, grassetto: Boolean = false) {
    var haFocus by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    Box(
        Modifier.fillMaxWidth().height(42.dp).clip(RoundedCornerShape(4.dp))
            .border(if (haFocus) 2.dp else 1.dp, if (haFocus) MaterialTheme.colorScheme.primary else BORDO, RoundedCornerShape(4.dp))
            .background(if (haFocus) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f) else Color.Transparent)
            .focusable().onFocusChanged { haFocus = it.isFocused }.clickable(onClick = onApri)
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) false
                else when (e.key) {
                    Key.Spacebar, Key.Enter -> { onApri(); true }
                    Key.Tab -> { focusManager.moveFocus(if (e.isShiftPressed) FocusDirection.Previous else FocusDirection.Next); true }
                    else -> false
                }
            }.padding(horizontal = 8.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(
                testo, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, maxLines = 1,
                fontWeight = if (grassetto) FontWeight.SemiBold else FontWeight.Normal,
                color = if (errore) MaterialTheme.colorScheme.error else TESTO,
            )
            androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.ArrowDropDown, contentDescription = null, Modifier.size(16.dp), tint = GRIGIO)
        }
    }
}

/** Il tipo si cambia al volo: Spazio o Invio lo fanno girare, U/E/G lo scelgono. */
@Composable
private fun CellaTipo(tipo: TxnKind, onCambia: (TxnKind) -> Unit) {
    var haFocus by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    fun cicla() = onCambia(when (tipo) { TxnKind.EXPENSE -> TxnKind.INCOME; TxnKind.INCOME -> TxnKind.TRANSFER; else -> TxnKind.EXPENSE })
    Box(
        Modifier.fillMaxWidth().height(42.dp).clip(RoundedCornerShape(4.dp))
            .border(if (haFocus) 2.dp else 1.dp, if (haFocus) MaterialTheme.colorScheme.primary else BORDO, RoundedCornerShape(4.dp))
            .background(if (haFocus) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f) else Color.Transparent)
            .focusable().onFocusChanged { haFocus = it.isFocused }.clickable { cicla() }
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) false
                else when (e.key) {
                    Key.Spacebar, Key.Enter -> { cicla(); true }
                    Key.U -> { onCambia(TxnKind.EXPENSE); true }
                    Key.E -> { onCambia(TxnKind.INCOME); true }
                    Key.G -> { onCambia(TxnKind.TRANSFER); true }
                    Key.Tab -> { focusManager.moveFocus(if (e.isShiftPressed) FocusDirection.Previous else FocusDirection.Next); true }
                    else -> false
                }
            }.padding(horizontal = 8.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            etichettaTipo(tipo), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold,
            color = coloreTipo(tipo),
        )
    }
}

/** Il rimborso di una spesa dalla griglia: una persona sola, per l'intero importo. Per dividerlo si apre l'editor. */
@Composable
private fun CellaRimborso(riga: RigaGriglia, persone: List<PersonNode>, onCambia: (RigaGriglia) -> Unit) {
    val modificabile = riga.tipo == TxnKind.EXPENSE
    var menu by remember { mutableStateOf(false) }
    val testo = when {
        riga.tipo == TxnKind.TRANSFER -> "—"
        riga.rimborsoTesto.isNotBlank() -> riga.rimborsoTesto
        modificabile -> "Nessuno"
        else -> "—"
    }
    Box {
        Box(
            Modifier.fillMaxWidth().height(42.dp).clip(RoundedCornerShape(4.dp))
                .border(1.dp, BORDO, RoundedCornerShape(4.dp))
                .clickable(enabled = modificabile) { menu = true }.padding(horizontal = 8.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                testo, style = MaterialTheme.typography.bodySmall, maxLines = 1,
                color = if (riga.rimborsoTesto.isNotBlank()) MaterialTheme.colorScheme.primary else Color.Gray,
            )
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text("Nessun rimborso", style = MaterialTheme.typography.bodySmall) },
                onClick = { onCambia(riga.copy(rimborsoPersonaId = null, rimborsoTesto = "")); menu = false },
            )
            if (persone.isNotEmpty()) HorizontalDivider()
            persone.forEach { p ->
                DropdownMenuItem(
                    text = { Text(p.name, style = MaterialTheme.typography.bodySmall) },
                    onClick = { onCambia(riga.copy(rimborsoPersonaId = p.id, rimborsoTesto = "${p.name} (atteso)")); menu = false },
                )
            }
        }
    }
}

/** Intestazione di una colonna: clic per ordinare, bordo destro da trascinare per allargare. */
@Composable
fun Intestazione(
    colonna: Colonna, larghezza: Dp, ordinata: Boolean, discendente: Boolean,
    onClick: () -> Unit, onTrascina: (Dp) -> Unit,
) {
    val density = LocalDensity.current
    Row(Modifier.width(larghezza), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
            Text(
                colonna.etichetta, style = MaterialTheme.typography.labelMedium,
                fontWeight = if (ordinata) FontWeight.Bold else FontWeight.Medium,
                color = if (ordinata) MaterialTheme.colorScheme.primary else Color.Gray, maxLines = 1,
            )
            if (ordinata) Text(if (discendente) " ▾" else " ▴", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
        Box(
            Modifier.width(8.dp).height(20.dp)
                .pointerInput(colonna) {
                    detectDragGestures { change, drag ->
                        change.consume()
                        onTrascina(with(density) { drag.x.toDp() })
                    }
                }
                .background(MaterialTheme.colorScheme.outlineVariant),
        )
    }
}
