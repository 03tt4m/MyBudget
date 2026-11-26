package it.mybudget.next.griglia

import it.mybudget.ui.*

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import it.mybudget.core.category.CategoryDraft
import it.mybudget.core.category.CategoryNode
import it.mybudget.core.category.CategoryResult
import it.mybudget.core.category.TagDraft
import it.mybudget.core.category.TagNode
import it.mybudget.core.claim.ClaimView
import it.mybudget.core.home.Period
import it.mybudget.core.home.PeriodSelection
import it.mybudget.core.home.oggi
import it.mybudget.core.model.CategoryKind
import it.mybudget.core.model.TxnKind
import it.mybudget.next.Contenitore
import it.mybudget.next.ui.DialogoConfermaUscita
import it.mybudget.next.ui.SelettoreCategoria
import it.mybudget.next.ui.SelettoreConto
import it.mybudget.next.ui.SelettoreValuta
import it.mybudget.ui.dataDigitata
import it.mybudget.ui.leggiData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor

/**
 * La griglia: inserire e correggere movimenti di fila, come in un foglio di
 * calcolo. Una riga a riposo è testo; si apre in modifica con un clic, e la
 * riga vuota in fondo è sempre pronta per il prossimo movimento.
 *
 * Giroconti già scritti e movimenti divisi in più voci restano in sola
 * lettura: qui comparirebbe un conto solo o una categoria sola, e salvandoli
 * si perderebbe il resto. Un clic li apre nell'editor completo.
 */
@Composable
fun Griglia(
    contenitore: Contenitore,
    stato: StatoGriglia,
    onApriEditor: (String) -> Unit,
    onModificato: (Boolean) -> Unit,
) {
    val c = contenitore
    val datiCaricati by produceState<DatiGriglia?>(null) { value = caricaDatiGriglia(c) }
    val d = datiCaricati
    if (d == null) {
        Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
        return
    }
    val snapshot by c.store.snapshot.collectAsState()
    val crediti by produceState(emptyList<ClaimView>(), snapshot) { value = withContext(Dispatchers.IO) { c.claims.claims() } }
    val operazioni = remember { OperazioniGriglia(c) }
    val scope = rememberCoroutineScope()
    val dataOggi = remember { oggi() }
    val intervallo = remember(stato.periodo) { stato.periodo.range(dataOggi) }

    // Le righe del periodo, dalla fotografia: nessuna lettura dal database.
    val base = remember(snapshot, intervallo, crediti, d) {
        val perTxn = crediti.associateBy { it.txnId }
        val saldati = HashMap<String, MutableList<ClaimView>>()
        for (cr in crediti) for (s in cr.settlements) s.txnId?.let { saldati.getOrPut(it) { mutableListOf() } += cr }
        snapshot.movimenti(intervallo, includeTransfers = true).map {
            it.aRiga(d.decimali(it.currency), perTxn[it.txnId], saldati[it.txnId].orEmpty())
        }
    }
    val baseMappa = remember(base) { base.associateBy { it.chiave } }

    // Quando la fotografia si aggiorna, le righe appena scritte tornano a venire da lei.
    LaunchedEffect(snapshot) { stato.appenaSalvate.clear() }

    val modificato = stato.modificate(baseMappa)
    LaunchedEffect(modificato) { onModificato(modificato) }

    val filtri = stato.filtri.toMap()
    val visibili = remember(base, filtri, stato.ordinamento, stato.discendente, d) {
        var elenco = base.filter { riga ->
            filtri.all { (colonna, testo) ->
                testo.isBlank() || testoColonna(riga, colonna, d.conti, d.categorieDi(riga.tipo), d.tag).contains(testo, ignoreCase = true)
            }
        }
        val colonna = stato.ordinamento
        if (colonna != null) {
            val confronto = Comparator<RigaGriglia> { a, b ->
                when (colonna) {
                    Colonna.DATA -> a.dataEffettiva.compareTo(b.dataEffettiva)
                    Colonna.IMPORTO -> (a.importo(d.decimali(a.valuta)) ?: 0L).compareTo(b.importo(d.decimali(b.valuta)) ?: 0L)
                    else -> testoColonna(a, colonna, d.conti, d.categorieDi(a.tipo), d.tag)
                        .compareTo(testoColonna(b, colonna, d.conti, d.categorieDi(b.tipo), d.tag), ignoreCase = true)
                }
            }
            elenco = elenco.sortedWith(confronto).let { if (stato.discendente) it.reversed() else it }
        }
        elenco
    }

    var confermaEliminazione by remember { mutableStateOf(false) }
    var scegliCategoriaBlocco by remember { mutableStateOf(false) }
    var mostraGiroconto by remember { mutableStateOf(false) }
    var anteprimaIncolla by remember { mutableStateOf<List<RigaGriglia>?>(null) }

    fun creaCategoria(tipo: TxnKind, nome: String, parentId: String?): Pair<CategoryNode?, List<String>> {
        val genere = if (tipo == TxnKind.INCOME) CategoryKind.INCOME else CategoryKind.EXPENSE
        return when (val esito = c.categorie.createCategory(CategoryDraft(name = nome, kind = genere, parentId = parentId))) {
            is CategoryResult.Saved -> {
                c.store.invalida()
                CategoryNode(esito.id, nome, genere, parentId, null, null, false, 0, 0) to emptyList()
            }
            is CategoryResult.Invalid -> null to esito.problems
        }
    }

    fun creaTag(nome: String): Pair<TagNode?, List<String>> =
        when (val esito = c.categorie.createTag(TagDraft(name = nome))) {
            is CategoryResult.Saved -> TagNode(esito.id, nome, null, false, 0) to emptyList()
            is CategoryResult.Invalid -> null to esito.problems
        }

    fun salva(chiave: String) {
        val riga = stato.modifiche[chiave] ?: return
        if (!riga.pronta(d.decimali(riga.valuta))) {
            stato.messaggio = "Completa la riga: servono una data valida, il conto, la categoria (o il conto di arrivo) e un importo maggiore di zero."
            return
        }
        scope.launch {
            val (comando, problemi) = withContext(Dispatchers.IO) { operazioni.salva(riga, d) }
            if (problemi.isNotEmpty()) { stato.messaggio = problemi.joinToString(" "); return@launch }
            stato.messaggio = null
            comando?.let { stato.ultimoComando = it }
            if (chiave != RigaGriglia.CHIAVE_NUOVA) stato.appenaSalvate[chiave] = riga.copy(voci = 1)
            stato.modifiche.remove(chiave)
            if (chiave == RigaGriglia.CHIAVE_NUOVA) stato.generazioneNuova++
            c.store.invalida()
        }
    }

    fun annulla() {
        val comando = stato.ultimoComando ?: return
        scope.launch {
            withContext(Dispatchers.IO) { operazioni.annulla(comando) }
            stato.ultimoComando = null
            stato.selezione = emptySet()
            c.store.invalida()
        }
    }

    fun eliminaSelezionati() {
        val ids = stato.selezione
        scope.launch {
            val comando = withContext(Dispatchers.IO) { operazioni.elimina(ids) }
            if (comando != null) stato.ultimoComando = comando
            stato.selezione = emptySet()
            c.store.invalida()
        }
    }

    fun incollaDaAppunti() {
        val testo = runCatching { Toolkit.getDefaultToolkit().systemClipboard.getData(DataFlavor.stringFlavor) as String }.getOrNull().orEmpty()
        val righe = analizzaIncollato(testo, d.conti, d.categorieSpesa + d.categorieEntrata, d.valutaBase, dataOggi)
        if (righe.isEmpty()) stato.messaggio = "Negli appunti non c'è niente da incollare: copia da Excel Data, Tipo, Conto, Categoria, Importo, Nota."
        else anteprimaIncolla = righe
    }

    if (confermaEliminazione && stato.selezione.isNotEmpty()) {
        val quanti = stato.selezione.size
        AlertDialog(
            onDismissRequest = { confermaEliminazione = false },
            title = { Text(if (quanti == 1) "Eliminare il movimento?" else "Eliminare i $quanti movimenti selezionati?") },
            text = { Text("L'operazione si può annullare con Ctrl+Z subito dopo, ma non più tardi.") },
            confirmButton = {
                Button(
                    onClick = { confermaEliminazione = false; eliminaSelezionati() },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) { Text(if (quanti == 1) "Elimina" else "Elimina tutti") }
            },
            dismissButton = { TextButton(onClick = { confermaEliminazione = false }) { Text("Annulla") } },
        )
    }

    if (scegliCategoriaBlocco) {
        val tipoComune = base.filter { it.chiave in stato.selezione }.map { it.tipo }.toSet().singleOrNull() ?: TxnKind.EXPENSE
        SelettoreCategoria(
            albero = d.categorieDi(tipoComune), quanti = stato.selezione.size,
            onChiudi = { scegliCategoriaBlocco = false },
            onScegli = { nuova ->
                val lineIds = base.filter { it.chiave in stato.selezione }.flatMap { it.lineIds }.toSet()
                scegliCategoriaBlocco = false
                scope.launch {
                    withContext(Dispatchers.IO) { operazioni.ricategorizza(lineIds, nuova.id) }
                    stato.selezione = emptySet()
                    c.store.invalida()
                }
            },
        )
    }

    if (mostraGiroconto) {
        DialogoGiroconto(
            dati = d, oggi = dataOggi,
            onChiudi = { mostraGiroconto = false },
            onSalva = { riga ->
                val (comando, problemi) = withContext(Dispatchers.IO) { operazioni.salva(riga, d) }
                if (problemi.isEmpty()) {
                    comando?.let { stato.ultimoComando = it }
                    c.store.invalida()
                    mostraGiroconto = false
                }
                problemi
            },
        )
    }

    anteprimaIncolla?.let { righe ->
        AnteprimaIncolla(
            righe = righe, dati = d,
            onAnnulla = { anteprimaIncolla = null },
            onConferma = {
                anteprimaIncolla = null
                scope.launch {
                    val comando = withContext(Dispatchers.IO) { operazioni.incolla(righe, d) }
                    if (comando != null) { stato.ultimoComando = comando; c.store.invalida() }
                }
            },
        )
    }

    // Segue il tema dell'app come le altre schermate: prima era bianca fissa e stonava col Cruscotto.
    run {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
            Column(Modifier.fillMaxSize()) {
                BarraGriglia(
                    stato = stato, oggi = dataOggi,
                    onIncolla = ::incollaDaAppunti,
                    onGiroconto = { mostraGiroconto = true },
                    onAnnulla = ::annulla,
                )
                if (stato.selezione.isNotEmpty()) {
                    Row(
                        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.secondaryContainer).padding(horizontal = 28.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("${stato.selezione.size} selezionati", color = MaterialTheme.colorScheme.onSecondaryContainer)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { stato.selezione = emptySet() }) { Text("Annulla selezione") }
                            Button(onClick = { scegliCategoriaBlocco = true }) { Text("Sposta categoria…") }
                            Button(onClick = { confermaEliminazione = true }, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) {
                                Text(if (stato.selezione.size == 1) "Elimina" else "Elimina (${stato.selezione.size})")
                            }
                        }
                    }
                }
                stato.messaggio?.let {
                    Row(
                        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.errorContainer).padding(horizontal = 28.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.weight(1f))
                        TextButton(onClick = { stato.messaggio = null }) { Text("Ok") }
                    }
                }
                HorizontalDivider()
                Tabella(
                    stato = stato, dati = d, righe = visibili,
                    onApriEditor = onApriEditor, onSalva = ::salva,
                    onCreaCategoria = ::creaCategoria, onCreaTag = ::creaTag,
                    onAnnulla = ::annulla, onElimina = { confermaEliminazione = true },
                    dataOggi = dataOggi,
                )
            }
        }
    }
}

@Composable
private fun Tabella(
    stato: StatoGriglia,
    dati: DatiGriglia,
    righe: List<RigaGriglia>,
    dataOggi: LocalDate,
    onApriEditor: (String) -> Unit,
    onSalva: (String) -> Unit,
    onCreaCategoria: (TxnKind, String, String?) -> Pair<CategoryNode?, List<String>>,
    onCreaTag: (String) -> Pair<TagNode?, List<String>>,
    onAnnulla: () -> Unit,
    onElimina: () -> Unit,
) {
    val colonne = Colonna.entries.filter { !it.opzionale || it in stato.colonneVisibili }
    val larghezzaAzioni = 140.dp
    val margine = 28.dp
    val larghezzaTabella = margine * 2 + 36.dp + colonne.fold(0.dp) { acc, c -> acc + stato.larghezze.getValue(c) } + larghezzaAzioni + 32.dp

    Column(
        Modifier.fillMaxSize()
            .onPreviewKeyEvent { e ->
                when {
                    e.type != KeyEventType.KeyDown -> false
                    e.key == Key.Delete && stato.selezione.isNotEmpty() -> { onElimina(); true }
                    e.key == Key.Z && e.isCtrlPressed -> { onAnnulla(); true }
                    else -> false
                }
            }
            .horizontalScroll(rememberScrollState()),
    ) {
        Column(Modifier.width(larghezzaTabella).fillMaxHeight()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = margine, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(36.dp), Alignment.Center) { Text("#", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                colonne.forEach { c ->
                    Intestazione(
                        colonna = c, larghezza = stato.larghezze.getValue(c),
                        ordinata = stato.ordinamento == c, discendente = stato.discendente,
                        onClick = {
                            if (stato.ordinamento == c) stato.discendente = !stato.discendente
                            else { stato.ordinamento = c; stato.discendente = false }
                        },
                        onTrascina = { delta -> stato.larghezze[c] = (stato.larghezze.getValue(c) + delta).coerceAtLeast(60.dp) },
                    )
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = margine, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(36.dp))
                colonne.forEach { c ->
                    OutlinedTextField(
                        value = stato.filtri[c].orEmpty(), onValueChange = { stato.filtri[c] = it },
                        modifier = Modifier.width(stato.larghezze.getValue(c)).padding(end = 4.dp),
                        placeholder = { Text("Filtro", style = MaterialTheme.typography.labelSmall) },
                        singleLine = true, textStyle = MaterialTheme.typography.labelSmall,
                    )
                }
            }
            HorizontalDivider()

            // All'apertura si va in fondo, alla riga vuota: è lì che si lavora.
            val lista = androidx.compose.foundation.lazy.rememberLazyListState()
            var inFondo by remember { mutableStateOf(false) }
            LaunchedEffect(righe.size) {
                if (!inFondo && righe.isNotEmpty()) { lista.scrollToItem(righe.size); inFondo = true }
            }
            LazyColumn(Modifier.fillMaxSize(), state = lista, contentPadding = PaddingValues(horizontal = margine, vertical = 4.dp)) {
                itemsIndexed(righe, key = { _, r -> r.chiave }) { posizione, riga ->
                    val inModifica = stato.modifiche[riga.chiave]
                    if (inModifica != null) {
                        RigaInModifica(
                            riga = inModifica, colonne = colonne, larghezze = stato.larghezze, dati = dati,
                            nuova = false, chiedeFocus = false,
                            onCambia = { stato.modifiche[riga.chiave] = it },
                            onSalva = { onSalva(riga.chiave) },
                            onScarta = { stato.modifiche.remove(riga.chiave) },
                            onCreaCategoria = onCreaCategoria, onCreaTag = onCreaTag,
                        )
                    } else {
                        val mostrata = stato.appenaSalvate[riga.chiave] ?: riga
                        RigaFissa(
                            riga = mostrata, numero = posizione + 1, colonne = colonne, larghezze = stato.larghezze, dati = dati,
                            selezionata = riga.chiave in stato.selezione, pari = posizione % 2 == 0,
                            onSeleziona = { sel -> stato.selezione = if (sel) stato.selezione + riga.chiave else stato.selezione - riga.chiave },
                            onApri = { if (riga.soloLettura) onApriEditor(riga.id!!) else stato.modifiche[riga.chiave] = riga },
                        )
                    }
                }
                // La riga vuota in fondo: sempre pronta per il prossimo movimento.
                item(key = "nuova_${stato.generazioneNuova}") {
                    val nuova = stato.modifiche[RigaGriglia.CHIAVE_NUOVA] ?: RigaGriglia.vuota(dataOggi, dati.valutaBase)
                    RigaInModifica(
                        riga = nuova, colonne = colonne, larghezze = stato.larghezze, dati = dati,
                        nuova = true, chiedeFocus = stato.generazioneNuova > 0,
                        onCambia = { stato.modifiche[RigaGriglia.CHIAVE_NUOVA] = it },
                        onSalva = { if (stato.modifiche[RigaGriglia.CHIAVE_NUOVA] == null) stato.modifiche[RigaGriglia.CHIAVE_NUOVA] = nuova; onSalva(RigaGriglia.CHIAVE_NUOVA) },
                        onScarta = {},
                        onCreaCategoria = onCreaCategoria, onCreaTag = onCreaTag,
                    )
                }
            }
        }
    }
}

@Composable
private fun BarraGriglia(
    stato: StatoGriglia,
    oggi: LocalDate,
    onIncolla: () -> Unit,
    onGiroconto: () -> Unit,
    onAnnulla: () -> Unit,
) {
    var menuColonne by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
    ) {
        SelettorePeriodoCompatto(stato.periodo, oggi, stato::scegliPeriodo)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onAnnulla, enabled = stato.ultimoComando != null) { Text("Annulla ultima (Ctrl+Z)") }
            androidx.compose.material3.OutlinedButton(onClick = onIncolla) { Text("Incolla da Excel") }
            androidx.compose.material3.OutlinedButton(onClick = onGiroconto) { Text("Giroconto") }
            Box {
                androidx.compose.material3.OutlinedButton(onClick = { menuColonne = true }) { Text("Colonne") }
                DropdownMenu(menuColonne, { menuColonne = false }) {
                    Colonna.entries.filter { it.opzionale }.forEach { c ->
                        DropdownMenuItem(
                            text = { Text(c.etichetta) },
                            leadingIcon = { androidx.compose.material3.Checkbox(c in stato.colonneVisibili, onCheckedChange = null) },
                            onClick = { stato.colonneVisibili = if (c in stato.colonneVisibili) stato.colonneVisibili - c else stato.colonneVisibili + c },
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun SelettorePeriodoCompatto(periodo: PeriodSelection, oggi: LocalDate, onPeriodo: (PeriodSelection) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val calendario = periodo as? PeriodSelection.Calendar
    // Come in Panoramica e Calendario: frecce rotonde ai lati del periodo; un clic sul nome cambia il tipo di periodo.
    Box {
        it.mybudget.next.ui.NavigazionePeriodo(
            periodo.describe(oggi),
            indietro = calendario?.let { c -> { onPeriodo(c.copy(offset = c.offset - 1)) } },
            avanti = calendario?.takeIf { it.canGoForward(oggi) }?.let { c -> { onPeriodo(c.copy(offset = c.offset + 1)) } },
            oggi = null,
            modifier = Modifier.clickable { menu = true },
        )
        DropdownMenu(menu, { menu = false }) {
            Period.entries.forEach { p ->
                DropdownMenuItem(text = { Text(p.label) }, onClick = { menu = false; onPeriodo(PeriodSelection.Calendar(p)) })
            }
        }
    }
}

/**
 * Il giroconto in una finestra a parte: tocca due conti insieme, e la griglia
 * lavora una cella alla volta. Salvarlo o chiuderlo non tocca le righe aperte.
 */
@Composable
private fun DialogoGiroconto(
    dati: DatiGriglia,
    oggi: LocalDate,
    onChiudi: () -> Unit,
    onSalva: suspend (RigaGriglia) -> List<String>,
) {
    val scope = rememberCoroutineScope()
    var dataTesto by remember { mutableStateOf(dataDigitata(oggi)) }
    var origine by remember { mutableStateOf<String?>(null) }
    var destinazione by remember { mutableStateOf<String?>(null) }
    var valuta by remember { mutableStateOf(dati.valutaBase) }
    var valutaManuale by remember { mutableStateOf(false) }
    var importoTesto by remember { mutableStateOf("") }
    var nota by remember { mutableStateOf("") }
    var scelta by remember { mutableStateOf<Int?>(null) } // 0 origine, 1 destinazione, 2 valuta
    var problemi by remember { mutableStateOf<List<String>>(emptyList()) }
    var confermaUscita by remember { mutableStateOf(false) }

    val modificato = origine != null || destinazione != null || importoTesto.isNotBlank() || nota.isNotBlank()
    fun chiudiVerificando() { if (modificato) confermaUscita = true else onChiudi() }

    if (confermaUscita) {
        DialogoConfermaUscita(onScarta = { confermaUscita = false; onChiudi() }, onAnnulla = { confermaUscita = false })
        return
    }

    fun salva() {
        val data = leggiData(dataTesto)
        val imp = it.mybudget.core.txn.valutaEspressione(importoTesto, valuta, dati.decimali(valuta))
        if (data == null || origine == null || destinazione == null || origine == destinazione || imp == null || imp <= 0) {
            problemi = listOf("Servono una data valida, due conti diversi e un importo maggiore di zero.")
            return
        }
        val riga = RigaGriglia(
            chiave = "giroconto", id = null, data = data, dataTesto = dataTesto, tipo = TxnKind.TRANSFER,
            contoId = origine, contoArrivoId = destinazione, categoriaId = null, valuta = valuta,
            importoTesto = importoTesto, nota = nota, tagIds = emptySet(), voci = 2,
        )
        scope.launch { problemi = onSalva(riga) }
    }

    Dialog(onDismissRequest = { chiudiVerificando() }) {
        Surface(Modifier.widthIn(min = 420.dp, max = 480.dp), shape = RoundedCornerShape(12.dp)) {
            Column(Modifier.padding(20.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Giroconto", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    TextButton(onClick = { chiudiVerificando() }) { Text("Chiudi") }
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(dataTesto, { dataTesto = it }, Modifier.fillMaxWidth(), label = { Text("Data") }, singleLine = true)
                Spacer(Modifier.height(8.dp))
                CampoSolaLettura("Da", dati.conti.firstOrNull { it.id == origine }?.name) { scelta = 0 }
                Spacer(Modifier.height(8.dp))
                CampoSolaLettura("A", dati.conti.firstOrNull { it.id == destinazione }?.name) { scelta = 1 }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(importoTesto, { importoTesto = it }, Modifier.weight(1f), label = { Text("Importo") }, singleLine = true)
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.width(100.dp)) { CampoSolaLettura("Valuta", valuta) { scelta = 2 } }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(nota, { nota = it }, Modifier.fillMaxWidth(), label = { Text("Nota") }, singleLine = true)
                if (problemi.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text(problemi.joinToString("\n"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { chiudiVerificando() }) { Text("Annulla") }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = ::salva) { Text("Salva") }
                }
            }
        }
    }

    when (scelta) {
        0 -> SelettoreConto(dati.gruppiConti, destinazione, "Conto di partenza", { origine = it.id; if (!valutaManuale) valuta = it.currency; scelta = null }, { scelta = null })
        1 -> SelettoreConto(dati.gruppiConti, origine, "Conto di arrivo", { destinazione = it.id; scelta = null }, { scelta = null })
        2 -> SelettoreValuta(dati.valute, { valuta = it; valutaManuale = true; scelta = null }, { scelta = null })
    }
}

@Composable
private fun CampoSolaLettura(etichetta: String, valore: String?, onClick: () -> Unit) {
    OutlinedTextField(
        value = valore.orEmpty(), onValueChange = {}, readOnly = true, singleLine = true,
        label = { Text(etichetta) },
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
    )
}

@Composable
private fun AnteprimaIncolla(
    righe: List<RigaGriglia>,
    dati: DatiGriglia,
    onAnnulla: () -> Unit,
    onConferma: () -> Unit,
) {
    val valide = righe.count { it.prontaPerIncolla(dati.decimali(it.valuta)) }
    Dialog(onDismissRequest = onAnnulla) {
        Surface(Modifier.widthIn(min = 480.dp, max = 640.dp).heightIn(max = 600.dp), shape = RoundedCornerShape(12.dp)) {
            Column(Modifier.padding(20.dp)) {
                Text("Incolla da Excel", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "$valide di ${righe.size} righe pronte da scrivere. Le altre hanno conto, categoria o importo non riconosciuti " +
                        "- i giroconti non si incollano, si aggiungono a mano.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                LazyColumn(Modifier.weight(1f, fill = false)) {
                    items(righe, key = { it.chiave }) { r ->
                        val ok = r.prontaPerIncolla(dati.decimali(r.valuta))
                        Text(
                            "${dataDigitata(r.data)} · ${etichettaTipo(r.tipo)} · " +
                                (dati.conti.firstOrNull { it.id == r.contoId }?.name ?: "conto non trovato") + " · " +
                                (trovaCategoria(dati.categorieSpesa + dati.categorieEntrata, r.categoriaId)?.name ?: "categoria non trovata") + " · " +
                                r.importoTesto.ifBlank { "importo non riconosciuto" },
                            Modifier.padding(vertical = 6.dp), style = MaterialTheme.typography.bodySmall,
                            color = if (ok) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onAnnulla) { Text("Annulla") }
                    Button(onClick = onConferma, enabled = valide > 0) { Text("Scrivi $valide righe") }
                }
            }
        }
    }
}

