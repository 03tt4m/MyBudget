package it.mybudget.next.movimenti

import it.mybudget.ui.titolo
import androidx.compose.foundation.ContextMenuArea
import androidx.compose.foundation.ContextMenuItem
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.mybudget.core.home.TxnRow
import it.mybudget.core.home.oggi
import it.mybudget.core.model.TxnKind
import it.mybudget.core.search.SearchFilters
import it.mybudget.core.search.SearchIndex
import it.mybudget.core.txn.SaveResult
import it.mybudget.next.Contenitore
import it.mybudget.next.dati.Snapshot
import it.mybudget.ui.dataEstesa
import it.mybudget.ui.dataItaliana
import it.mybudget.ui.importo
import it.mybudget.ui.importoConSegno
import it.mybudget.ui.leggiImporto
import it.mybudget.ui.movimenti
import it.mybudget.ui.rememberCaricato
import it.mybudget.ui.soldi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate

/**
 * Lo stato dell'elenco, tenuto dal guscio: tornando su Movimenti si ritrovano
 * filtri, ordine e riga scelta come li si era lasciati.
 */
class StatoElenco(val comune: it.mybudget.next.ui.PeriodoComune = it.mybudget.next.ui.PeriodoComune()) {
    var filtri by mutableStateOf(SearchFilters())
    var periodo: it.mybudget.core.home.PeriodSelection
        get() = comune.selezione
        set(v) { comune.selezione = v }
    var ordinamento by mutableStateOf(Ordinamento())
    /** La riga di cui si vede il dettaglio a destra. */
    var selezionato by mutableStateOf<String?>(null)
    /** Le righe spuntate per un'azione in blocco. */
    var spuntati by mutableStateOf(emptySet<String>())
    var importoDa by mutableStateOf("")
    var importoA by mutableStateOf("")

    fun azzera() {
        filtri = SearchFilters()
        importoDa = ""
        importoA = ""
        spuntati = emptySet()
    }
}

/**
 * I movimenti come tabella: filtri in alto, colonne ordinabili, dettaglio
 * della riga scelta a destra.
 *
 * Mouse: clic sceglie, doppio clic apre, tasto destro per il menu.
 * Tastiera: frecce per spostarsi, Invio apre, Canc elimina.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ElencoMovimenti(
    contenitore: Contenitore,
    stato: StatoElenco,
    onApri: (String) -> Unit,
) {
    val oggi = remember { oggi() }
    val snapshot by contenitore.store.snapshot.collectAsState()
    val scope = rememberCoroutineScope()
    val operazioni = remember(contenitore) { OperazioniElenco(contenitore.transazioni) }
    val filtri = filtriDiRicerca(stato.filtri, stato.periodo, oggi)

    // L'indice si rilegge quando cambia cosa si legge, o il registro: il resto si filtra in memoria.
    val indice = rememberCaricato(filtri.accountIds, filtri.range, snapshot, iniziale = SearchIndex(emptyList(), emptyMap())) {
        contenitore.ricerca.index(oggi, filtri.accountIds, filtri.range)
    }
    val esito = remember(indice, filtri) { contenitore.ricerca.filtra(indice, filtri, limite = Int.MAX_VALUE) }
    val righe = remember(esito, stato.ordinamento) { ordina(esito.rows, stato.ordinamento) }
    val scelta = righe.firstOrNull { it.txnId == stato.selezionato }

    var daEliminare by remember { mutableStateOf<Set<String>>(emptySet()) }
    var avviso by remember { mutableStateOf<String?>(null) }

    fun duplica(id: String) {
        scope.launch {
            val r = withContext(Dispatchers.IO) { operazioni.duplica(id, oggi) }
            when (r) {
                is SaveResult.Saved -> { stato.selezionato = r.id; contenitore.store.invalida(); avviso = "Copia creata con la data di oggi." }
                is SaveResult.Invalid -> avviso = r.problems.joinToString(" ")
                null -> avviso = "Il movimento non esiste più."
            }
        }
    }

    if (daEliminare.isNotEmpty()) {
        val quanti = daEliminare.size
        AlertDialog(
            onDismissRequest = { daEliminare = emptySet() },
            title = { Text(if (quanti == 1) "Eliminare il movimento?" else "Eliminare $quanti movimenti?") },
            text = { Text("Spariscono dagli elenchi e dai totali. L'operazione non si annulla.") },
            confirmButton = {
                Button(
                    onClick = {
                        val ids = daEliminare
                        daEliminare = emptySet()
                        scope.launch {
                            withContext(Dispatchers.IO) { operazioni.elimina(ids) }
                            stato.spuntati -= ids
                            if (stato.selezionato in ids) stato.selezionato = null
                            contenitore.store.invalida()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) { Text(if (quanti == 1) "Elimina" else "Elimina tutti") }
            },
            dismissButton = { TextButton(onClick = { daEliminare = emptySet() }) { Text("Annulla") } },
        )
    }

    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxHeight()) {
            BarraFiltri(contenitore, stato)
            Riepilogo(esito.quanti, esito.entrate, esito.uscite, stato, onElimina = { daEliminare = stato.spuntati }, avviso = avviso, onChiudiAvviso = { avviso = null })
            HorizontalDivider()
            Tabella(
                righe = righe,
                snapshot = snapshot,
                stato = stato,
                onApri = onApri,
                onDuplica = ::duplica,
                onElimina = { daEliminare = it },
            )
        }
        if (scelta != null) {
            Box(Modifier.width(1.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outlineVariant))
            PannelloDettaglio(
                riga = scelta,
                contenitore = contenitore,
                snapshot = snapshot,
                onApri = { onApri(scelta.txnId) },
                onDuplica = { duplica(scelta.txnId) },
                onElimina = { daEliminare = setOf(scelta.txnId) },
                onChiudi = { stato.selezionato = null },
            )
        }
    }
}

// ---------------------------------------------------------------- filtri

@Composable
private fun BarraFiltri(contenitore: Contenitore, stato: StatoElenco) {
    val f = stato.filtri
    val snapshot by contenitore.store.snapshot.collectAsState()
    val tag = rememberCaricato(snapshot, iniziale = emptyList<Pair<String, String>>()) {
        contenitore.categorie.tags(includeArchived = false).map { it.id to it.name }
    }
    val persone = rememberCaricato(snapshot, iniziale = emptyList<Pair<String, String>>()) {
        contenitore.claims.people(includeArchived = false).map { it.id to it.name }
    }
    val conti = snapshot.conti.filter { it.archived == 0L }.map { it.id to it.name }

    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CampoRicerca(f.text, { stato.filtri = f.copy(text = it) }, Modifier.weight(1f))
            it.mybudget.next.griglia.SelettorePeriodoCompatto(stato.periodo, remember { oggi() }) { stato.periodo = it }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(TxnKind.EXPENSE to "Uscite", TxnKind.INCOME to "Entrate", TxnKind.TRANSFER to "Giroconti").forEach { (tipo, nome) ->
                FilterChip(
                    selected = tipo in f.kinds,
                    onClick = { stato.filtri = f.copy(kinds = if (tipo in f.kinds) f.kinds - tipo else f.kinds + tipo) },
                    label = { Text(nome) },
                )
            }
            Spacer(Modifier.width(6.dp))
            MenuMultiplo("Conto", conti, f.accountIds) { stato.filtri = f.copy(accountIds = it) }
            MenuMultiplo("Tag", tag, f.tagIds) { stato.filtri = f.copy(tagIds = it) }
            MenuMultiplo("Persona", persone, f.personIds) { stato.filtri = f.copy(personIds = it) }
            Spacer(Modifier.width(6.dp))
            CampoCompatto(stato.importoDa, "Importo da", Modifier.width(110.dp)) {
                stato.importoDa = it
                stato.filtri = stato.filtri.copy(minAmount = leggiImporto(it))
            }
            CampoCompatto(stato.importoA, "a", Modifier.width(90.dp)) {
                stato.importoA = it
                stato.filtri = stato.filtri.copy(maxAmount = leggiImporto(it))
            }
            Spacer(Modifier.weight(1f))
            if (!f.vuoti) TextButton(onClick = { stato.azzera() }) { Text("Azzera filtri") }
        }
    }
}

@Composable
private fun CampoRicerca(testo: String, onCambia: (String) -> Unit, modifier: Modifier) {
    Row(
        modifier.height(38.dp).clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Search, contentDescription = null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f)) {
            if (testo.isEmpty()) Text("Cerca per nota, categoria, conto o tag", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            BasicTextField(
                testo, onCambia, singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (testo.isNotEmpty()) {
            IconButton(onClick = { onCambia("") }, Modifier.size(24.dp)) {
                Icon(Icons.Rounded.Close, contentDescription = "Cancella la ricerca", Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun CampoCompatto(testo: String, segnaposto: String, modifier: Modifier, onCambia: (String) -> Unit) {
    Box(
        modifier.height(32.dp).clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(horizontal = 10.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (testo.isEmpty()) Text(segnaposto, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        BasicTextField(
            testo, onCambia, singleLine = true,
            textStyle = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurface),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun <T> MenuSingolo(titolo: String, corrente: String, voci: List<Pair<T, String>>, onScegli: (T) -> Unit) {
    var aperto by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { aperto = true }, shape = RoundedCornerShape(8.dp)) {
            Text("$titolo: $corrente")
            Icon(Icons.Rounded.ExpandMore, contentDescription = null, Modifier.size(18.dp))
        }
        DropdownMenu(aperto, { aperto = false }) {
            voci.forEach { (valore, nome) ->
                DropdownMenuItem(text = { Text(nome) }, onClick = { onScegli(valore); aperto = false })
            }
        }
    }
}

/** Un filtro a scelta multipla: il pulsante dice quanti sono scelti, il menu resta aperto mentre si spunta. */
@Composable
private fun MenuMultiplo(titolo: String, voci: List<Pair<String, String>>, scelti: Set<String>, onCambia: (Set<String>) -> Unit) {
    if (voci.isEmpty()) return
    var aperto by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = scelti.isNotEmpty(),
            onClick = { aperto = true },
            label = { Text(if (scelti.isEmpty()) titolo else "$titolo (${scelti.size})") },
            trailingIcon = { Icon(Icons.Rounded.ExpandMore, contentDescription = null, Modifier.size(16.dp)) },
        )
        DropdownMenu(aperto, { aperto = false }) {
            if (scelti.isNotEmpty()) DropdownMenuItem(text = { Text("Nessun filtro") }, onClick = { onCambia(emptySet()) })
            voci.forEach { (id, nome) ->
                DropdownMenuItem(
                    text = { Text(nome) },
                    leadingIcon = { Checkbox(checked = id in scelti, onCheckedChange = null) },
                    onClick = { onCambia(if (id in scelti) scelti - id else scelti + id) },
                )
            }
        }
    }
}

@Composable
private fun Riepilogo(
    quanti: Int,
    entrate: Long,
    uscite: Long,
    stato: StatoElenco,
    onElimina: () -> Unit,
    avviso: String?,
    onChiudiAvviso: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().height(40.dp).padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        if (stato.spuntati.isNotEmpty()) {
            Text("${stato.spuntati.size} selezionati", fontWeight = FontWeight.SemiBold)
            TextButton(onClick = { stato.spuntati = emptySet() }) { Text("Deseleziona") }
            Button(
                onClick = onElimina,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
            ) { Text("Elimina (${stato.spuntati.size})") }
        } else {
            Text(movimenti(quanti), fontWeight = FontWeight.SemiBold)
            Cifra("Entrate", entrate, MaterialTheme.soldi.entrata)
            Cifra("Uscite", -uscite, MaterialTheme.soldi.uscita)
            Cifra("Saldo", entrate - uscite, if (entrate >= uscite) MaterialTheme.soldi.entrata else MaterialTheme.soldi.uscita)
        }
        Spacer(Modifier.weight(1f))
        if (avviso != null) {
            Text(avviso, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            IconButton(onClick = onChiudiAvviso, Modifier.size(24.dp)) { Icon(Icons.Rounded.Close, contentDescription = "Chiudi", Modifier.size(16.dp)) }
        }
    }
}

@Composable
private fun Cifra(etichetta: String, valore: Long, colore: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("$etichetta ", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(importoConSegno(valore), style = MaterialTheme.typography.bodyMedium.merge(NUMERI), color = colore, fontWeight = FontWeight.Medium)
    }
}

// ---------------------------------------------------------------- tabella

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Tabella(
    righe: List<TxnRow>,
    snapshot: Snapshot,
    stato: StatoElenco,
    onApri: (String) -> Unit,
    onDuplica: (String) -> Unit,
    onElimina: (Set<String>) -> Unit,
) {
    val fuoco = remember { FocusRequester() }
    val lista = rememberLazyListState()
    val indiceScelto = righe.indexOfFirst { it.txnId == stato.selezionato }

    LaunchedEffect(indiceScelto) {
        if (indiceScelto >= 0) {
            val visibili = lista.layoutInfo.visibleItemsInfo
            if (visibili.none { it.index == indiceScelto && it.offset >= 0 }) lista.animateScrollToItem(maxOf(0, indiceScelto - 3))
        }
    }

    Column(
        Modifier.fillMaxSize().focusRequester(fuoco).focusable().onKeyEvent { e ->
            if (e.type != KeyEventType.KeyDown || righe.isEmpty()) return@onKeyEvent false
            when (e.key) {
                Key.DirectionDown -> { stato.selezionato = righe[(indiceScelto + 1).coerceAtMost(righe.lastIndex)].txnId; true }
                Key.DirectionUp -> { stato.selezionato = righe[(indiceScelto - 1).coerceAtLeast(0)].txnId; true }
                Key.Enter, Key.NumPadEnter -> { stato.selezionato?.let(onApri); stato.selezionato != null }
                Key.Delete -> {
                    val ids = stato.spuntati.ifEmpty { setOfNotNull(stato.selezionato) }
                    if (ids.isNotEmpty()) onElimina(ids)
                    ids.isNotEmpty()
                }
                Key.Spacebar -> {
                    stato.selezionato?.let { id -> stato.spuntati = if (id in stato.spuntati) stato.spuntati - id else stato.spuntati + id }
                    stato.selezionato != null
                }
                else -> false
            }
        },
    ) {
        Intestazione(stato, tuttiSpuntati = righe.isNotEmpty() && righe.all { it.txnId in stato.spuntati }) { tutti ->
            stato.spuntati = if (tutti) righe.map { it.txnId }.toSet() else emptySet()
        }
        HorizontalDivider()
        if (righe.isEmpty()) {
            Box(Modifier.fillMaxSize(), Alignment.Center) {
                Text("Nessun movimento con questi filtri.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Column
        }
        LazyColumn(Modifier.fillMaxSize(), state = lista) {
            items(righe, key = { it.txnId }) { riga ->
                val id = riga.txnId
                ContextMenuArea(items = {
                    listOf(
                        ContextMenuItem("Apri") { onApri(id) },
                        ContextMenuItem("Duplica con la data di oggi") { onDuplica(id) },
                        ContextMenuItem(if (id in stato.spuntati) "Togli dalla selezione" else "Aggiungi alla selezione") {
                            stato.spuntati = if (id in stato.spuntati) stato.spuntati - id else stato.spuntati + id
                        },
                        ContextMenuItem(if (stato.spuntati.size > 1 && id in stato.spuntati) "Elimina i ${stato.spuntati.size} selezionati" else "Elimina") {
                            onElimina(if (id in stato.spuntati) stato.spuntati else setOf(id))
                        },
                    )
                }) {
                    RigaTabella(
                        riga = riga,
                        simbolo = snapshot.simboli[riga.currency] ?: riga.currency,
                        scelta = id == stato.selezionato,
                        spuntata = id in stato.spuntati,
                        onSpunta = { stato.spuntati = if (it) stato.spuntati + id else stato.spuntati - id },
                        modifier = Modifier.combinedClickable(
                            onClick = { stato.selezionato = id; fuoco.requestFocus() },
                            onDoubleClick = { onApri(id) },
                        ),
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            }
        }
    }
}

@Composable
private fun Intestazione(stato: StatoElenco, tuttiSpuntati: Boolean, onSpuntaTutti: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(36.dp).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(LARGHEZZA_SPUNTA), Alignment.Center) { Checkbox(tuttiSpuntati, onSpuntaTutti) }
        Colonna.entries.forEach { c ->
            val attiva = stato.ordinamento.colonna == c
            Row(
                c.modificatore(this).fillMaxHeight().clip(RoundedCornerShape(4.dp))
                    .combinedClickableSemplice { stato.ordinamento = stato.ordinamento.cliccando(c) }.padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (c == Colonna.IMPORTO) Arrangement.End else Arrangement.Start,
            ) {
                Text(
                    c.titolo, style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (attiva) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (attiva) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (attiva) {
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        if (stato.ordinamento.crescente) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward,
                        contentDescription = if (stato.ordinamento.crescente) "Crescente" else "Decrescente",
                        Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun RigaTabella(
    riga: TxnRow,
    simbolo: String,
    scelta: Boolean,
    spuntata: Boolean,
    onSpunta: (Boolean) -> Unit,
    modifier: Modifier,
) {
    val sfondo = when {
        scelta -> MaterialTheme.colorScheme.secondaryContainer
        spuntata -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
        else -> Color.Transparent
    }
    Row(
        modifier.fillMaxWidth().height(ALTEZZA_RIGA).background(sfondo).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(LARGHEZZA_SPUNTA), Alignment.Center) { Checkbox(spuntata, onSpunta) }
        Cella(Colonna.DATA, dataItaliana(riga.date), colore = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Colonna.DESCRIZIONE.modificatore(this).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                riga.titolo(ripiego = riga.categoryName),
                style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            riga.tags.take(2).forEach { Etichetta(it.name) }
            if (riga.voci > 1) Etichetta("${riga.voci} voci")
        }
        Cella(Colonna.CATEGORIA, riga.categoryName ?: if (riga.kind == TxnKind.TRANSFER) "Giroconto" else "Più categorie")
        Cella(Colonna.CONTO, riga.accountName)
        val colore = when {
            riga.kind == TxnKind.TRANSFER -> MaterialTheme.soldi.giroconto
            riga.amountBase >= 0 -> MaterialTheme.soldi.entrata
            else -> MaterialTheme.soldi.uscita
        }
        // Un giroconto sposta soldi, non li toglie: si legge la cifra spostata, senza segno.
        val testo = when {
            riga.kind == TxnKind.TRANSFER -> importo(kotlin.math.abs(riga.amountBase))
            riga.currency == "EUR" -> importoConSegno(riga.amountBase)
            else -> importoConSegno(riga.amount, riga.currency, simbolo)
        }
        Cella(Colonna.IMPORTO, testo, colore = colore, stile = MaterialTheme.typography.bodyMedium.merge(NUMERI).copy(fontWeight = FontWeight.Medium))
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Cella(
    colonna: Colonna,
    testo: String,
    colore: Color = MaterialTheme.colorScheme.onSurface,
    stile: TextStyle = MaterialTheme.typography.bodyMedium,
) {
    Text(
        testo, colonna.modificatore(this).padding(horizontal = 8.dp),
        style = stile, color = colore, maxLines = 1, overflow = TextOverflow.Ellipsis,
        textAlign = if (colonna == Colonna.IMPORTO) TextAlign.End else TextAlign.Start,
    )
}

@Composable
private fun Etichetta(testo: String) {
    Spacer(Modifier.width(6.dp))
    Text(
        testo,
        Modifier.clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(horizontal = 6.dp, vertical = 1.dp),
        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
    )
}

/** Larghezze delle colonne: fisse per data e importo, in proporzione le altre. */
private fun Colonna.modificatore(scope: androidx.compose.foundation.layout.RowScope): Modifier = with(scope) {
    when (this@modificatore) {
        Colonna.DATA -> Modifier.width(110.dp)
        Colonna.DESCRIZIONE -> Modifier.weight(2.2f)
        Colonna.CATEGORIA -> Modifier.weight(1.3f)
        Colonna.CONTO -> Modifier.weight(1f)
        Colonna.IMPORTO -> Modifier.width(130.dp)
    }
}

@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.combinedClickableSemplice(onClick: () -> Unit): Modifier = combinedClickable(onClick = onClick)

// ---------------------------------------------------------------- dettaglio

@Composable
private fun PannelloDettaglio(
    riga: TxnRow,
    contenitore: Contenitore,
    snapshot: Snapshot,
    onApri: () -> Unit,
    onDuplica: () -> Unit,
    onElimina: () -> Unit,
    onChiudi: () -> Unit,
) {
    val bozza = rememberCaricato(riga.txnId, snapshot, iniziale = null) { contenitore.transazioni.load(riga.txnId) }
    val conti = snapshot.conti.associateBy { it.id }
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.width(340.dp).fillMaxHeight()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when (riga.kind) { TxnKind.EXPENSE -> "Uscita"; TxnKind.INCOME -> "Entrata"; TxnKind.TRANSFER -> "Giroconto"; else -> "Rettifica" },
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onChiudi, Modifier.size(28.dp)) { Icon(Icons.Rounded.Close, contentDescription = "Chiudi il dettaglio", Modifier.size(18.dp)) }
            }
            Text(riga.titolo(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(
                if (riga.kind == TxnKind.TRANSFER) importo(kotlin.math.abs(riga.amountBase)) else importoConSegno(riga.amountBase),
                style = MaterialTheme.typography.headlineMedium.merge(NUMERI), fontWeight = FontWeight.Bold,
                color = when {
                    riga.kind == TxnKind.TRANSFER -> MaterialTheme.soldi.giroconto
                    riga.amountBase >= 0 -> MaterialTheme.soldi.entrata
                    else -> MaterialTheme.soldi.uscita
                },
            )
            Campo("Data", dataEstesa(LocalDate.fromEpochDays(riga.date.toInt())))
            if (riga.kind != TxnKind.TRANSFER) {
                Campo("Conto", riga.accountName)
                Campo("Categoria", riga.categoryName ?: "Più categorie")
            }
            if (riga.tags.isNotEmpty()) Campo("Tag", riga.tags.joinToString(", ") { it.name })

            val voci = bozza?.lines.orEmpty()
            if (voci.size > 1 || riga.kind == TxnKind.TRANSFER) {
                Text("VOCI", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                voci.forEach { v ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(snapshot.categoria(v.categoryId)?.name ?: conti[v.accountId]?.name ?: "", style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(conti[v.accountId]?.name.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(importoConSegno(v.amount, v.currency, snapshot.simboli[v.currency] ?: v.currency), style = MaterialTheme.typography.bodyMedium.merge(NUMERI))
                    }
                }
            }
            if (riga.currency != "EUR" && riga.kind != TxnKind.TRANSFER) {
                Campo("In valuta", importo(riga.amount, riga.currency, snapshot.simboli[riga.currency] ?: riga.currency))
            }

            Spacer(Modifier.height(4.dp))
            Button(onClick = onApri, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp)) { Text("Modifica (Invio)") }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onDuplica, modifier = Modifier.weight(1f), shape = RoundedCornerShape(8.dp)) { Text("Duplica") }
                OutlinedButton(
                    onClick = onElimina, modifier = Modifier.weight(1f), shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text("Elimina") }
            }
        }
    }
}

@Composable
private fun Campo(etichetta: String, valore: String) {
    Column {
        Text(etichetta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(valore, style = MaterialTheme.typography.bodyLarge)
    }
}

/** Cifre a larghezza fissa: in colonna gli importi si allineano. */
private val NUMERI = TextStyle(fontFeatureSettings = "tnum")
private val ALTEZZA_RIGA = 38.dp
private val LARGHEZZA_SPUNTA = 36.dp
