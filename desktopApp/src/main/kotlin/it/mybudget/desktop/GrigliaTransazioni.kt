package it.mybudget.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import it.mybudget.core.account.AccountView
import it.mybudget.core.category.CategoryNode
import it.mybudget.core.home.Period
import it.mybudget.core.home.PeriodSelection
import it.mybudget.core.home.TxnRow
import it.mybudget.core.home.oggi
import it.mybudget.core.model.TxnKind
import it.mybudget.core.txn.LineDraft
import it.mybudget.core.txn.SaveResult
import it.mybudget.core.txn.TransactionDraft
import it.mybudget.core.txn.valutaEspressione
import kotlinx.datetime.LocalDate
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor

/**
 * La modalita' griglia (modulo 2.2): inserire e correggere movimenti di fila
 * senza toccare il mouse, come in un foglio di calcolo.
 *
 * **Cosa si modifica qui dentro, e cosa no.** Una riga nuova, o una gia'
 * esistente ma semplice - un conto, una categoria, un importo - si modifica
 * cella per cella. Un movimento diviso in piu' voci o un giroconto gia'
 * scritto no: qui comparirebbe un conto solo o una categoria sola, e
 * salvandolo si perderebbe il resto. Quelle righe restano sola lettura, e un
 * clic le apre nell'editor completo.
 */
@Composable
fun GrigliaTransazioni(
    container: AppContainer,
    onChiudi: () -> Unit,
    onApriEditor: (String) -> Unit,
    onModificatoCambia: (Boolean) -> Unit = {},
) {
    val oggi = remember { oggi() }
    val valutaLedger = remember { container.accounts.baseCurrency() }
    val gruppiConti = remember { container.accounts.overview().active }
    val conti = remember(gruppiConti) { gruppiConti.flatMap { it.accounts } }
    val categorieSpesa = remember { container.categories.tree(it.mybudget.core.model.CategoryKind.EXPENSE, includeArchived = false) }
    val categorieEntrata = remember { container.categories.tree(it.mybudget.core.model.CategoryKind.INCOME, includeArchived = false) }
    val tutteLeEtichette = remember { container.categories.tags(includeArchived = true) }
    val elencoValute = remember { container.accounts.currencies() }

    fun categorieDi(tipo: TxnKind) = if (tipo == TxnKind.INCOME) categorieEntrata else categorieSpesa

    var periodo by remember { mutableStateOf<PeriodSelection>(PeriodSelection.Calendar(Period.MONTH)) }
    val intervallo = remember(periodo) { periodo.range(oggi) }

    fun caricaRighe(): List<RigaGriglia> =
        container.home.transactions(intervallo, includeTransfers = true).map { it.aRiga(elencoValute.decimaliDi(it.currency)) } +
            rigaVuota(oggi, valutaLedger)

    var righe by remember(intervallo) { mutableStateOf(caricaRighe()) }
    var selezione by remember(intervallo) { mutableStateOf(emptySet<String>()) }
    var ultimoComando by remember { mutableStateOf<ComandoGriglia?>(null) }
    var scegliCategoriaBulk by remember { mutableStateOf(false) }
    var anteprimaIncolla by remember { mutableStateOf<List<RigaGriglia>?>(null) }
    var mostraGiroconto by remember { mutableStateOf(false) }
    // Le righe toccate ma non ancora scritte a database: usciti da qui senza
    // premere Salva le si perde, ed e' proprio per questo che serve saperlo.
    var indiciModificati by remember(intervallo) { mutableStateOf(emptySet<Int>()) }
    var confermaUscita by remember { mutableStateOf(false) }

    var colonneVisibili by remember { mutableStateOf(setOf(Colonna.DATA, Colonna.TIPO, Colonna.CONTO, Colonna.CATEGORIA, Colonna.IMPORTO, Colonna.NOTA)) }
    var menuColonne by remember { mutableStateOf(false) }
    val larghezze = remember { mutableStateMapOf<Colonna, Dp>().apply { Colonna.entries.forEach { put(it, it.larghezzaIniziale) } } }
    var colonnaOrdinamento by remember { mutableStateOf<Colonna?>(null) }
    var ordineDiscendente by remember { mutableStateOf(true) }
    val filtri = remember { mutableStateMapOf<Colonna, String>() }

    fun ricarica() {
        righe = caricaRighe()
        selezione = emptySet()
        indiciModificati = emptySet()
    }

    fun aggiorna(indice: Int, nuova: RigaGriglia) {
        righe = righe.toMutableList().also { it[indice] = nuova }
        indiciModificati = indiciModificati + indice
    }

    /**
     * Aggiunge una riga gia' scritta a database - un giroconto fatto dalla sua
     * schermata a parte - senza ricaricare tutto.
     *
     * Un `ricarica()` qui butterebbe via qualunque correzione a meta' che
     * questo file gia' aveva addosso, ed e' esattamente quello che la
     * schermata a parte promette di non fare. Si inserisce la riga prima di
     * quella vuota finale, e gli indici di [indiciModificati] che cadono da li'
     * in poi si spostano avanti di uno: altrimenti punterebbero alla riga
     * sbagliata dopo l'inserimento.
     */
    fun inserisciRiga(nuova: RigaGriglia) {
        val punto = righe.size - 1
        righe = righe.toMutableList().also { it.add(punto, nuova) }
        indiciModificati = indiciModificati.map { if (it >= punto) it + 1 else it }.toSet()
    }

    fun chiudiVerificando() { if (indiciModificati.isNotEmpty()) confermaUscita = true else onChiudi() }
    LaunchedEffect(indiciModificati) { onModificatoCambia(indiciModificati.isNotEmpty()) }
    DisposableEffect(Unit) { onDispose { onModificatoCambia(false) } }

    // Niente salvataggio da solo: si scrive a database solo premendo Invio
    // sulla riga o il suo tasto Salva. Prima ogni cella confermata scriveva
    // subito, e una correzione a meta' finiva a database prima di essere
    // finita di correggere.
    fun salvaRiga(indice: Int) {
        val riga = righe.getOrNull(indice) ?: return
        if (!riga.pronta(elencoValute)) return
        val vecchio = riga.id?.let { container.transactions.load(it) }
        when (val esito = container.transactions.save(riga.aDraft(valutaLedger, container, conti))) {
            is SaveResult.Saved -> {
                val eraNuova = riga.id == null
                ultimoComando = if (eraNuova) ComandoGriglia.Creato(esito.id) else ComandoGriglia.Modificato(vecchio!!)
                righe = righe.toMutableList().also {
                    it[indice] = riga.copy(id = esito.id, voci = 1)
                    if (eraNuova) it.add(rigaVuota(oggi, valutaLedger))
                }
                indiciModificati = indiciModificati - indice
                container.autoSync.segnala()
            }
            is SaveResult.Invalid -> Unit // resta com'e': manca ancora qualcosa, o non torna
        }
    }

    fun annulla() {
        when (val c = ultimoComando) {
            is ComandoGriglia.Creato -> container.transactions.delete(c.txnId)
            is ComandoGriglia.Modificato -> container.transactions.save(c.precedente)
            is ComandoGriglia.Eliminati -> c.precedenti.forEach { container.transactions.save(it.copy(id = null)) }
            is ComandoGriglia.Incollati -> c.ids.forEach { container.transactions.delete(it) }
            null -> return
        }
        ultimoComando = null
        container.autoSync.segnala()
        ricarica()
    }

    fun eliminaSelezionati() {
        val precedenti = selezione.mapNotNull { container.transactions.load(it) }
        if (precedenti.isEmpty()) return
        selezione.forEach { container.transactions.delete(it) }
        ultimoComando = ComandoGriglia.Eliminati(precedenti)
        container.autoSync.segnala()
        ricarica()
    }

    fun spostaCategoriaSelezionati(nuova: CategoryNode) {
        val lineIds = righe.filter { it.id in selezione }.flatMap { it.lineIds }.toSet()
        if (lineIds.isNotEmpty()) container.categories.recategorise(lineIds, nuova.id)
        scegliCategoriaBulk = false
        ricarica()
    }

    val righeFiltrate = remember(righe, filtri.toMap(), colonnaOrdinamento, ordineDiscendente) {
        var elenco = righe.filter { riga ->
            filtri.all { (colonna, testo) ->
                testo.isBlank() || riga.id == null ||
                    testoColonna(riga, colonna, conti, categorieDi(riga.tipo), tutteLeEtichette)
                        .contains(testo, ignoreCase = true)
            }
        }
        val colonna = colonnaOrdinamento
        if (colonna != null) {
            val comparatore = Comparator<RigaGriglia> { a, b ->
                when (colonna) {
                    Colonna.DATA -> a.data.compareTo(b.data)
                    Colonna.IMPORTO -> (valutaEspressione(a.importoTesto, a.valuta, elencoValute.decimaliDi(a.valuta)) ?: 0L)
                        .compareTo(valutaEspressione(b.importoTesto, b.valuta, elencoValute.decimaliDi(b.valuta)) ?: 0L)
                    else -> testoColonna(a, colonna, conti, categorieDi(a.tipo), emptyList())
                        .compareTo(testoColonna(b, colonna, conti, categorieDi(b.tipo), emptyList()), ignoreCase = true)
                }
            }
            val ordinate = elenco.filter { it.id != null }.sortedWith(comparatore)
                .let { if (ordineDiscendente) it.reversed() else it }
            elenco = ordinate + elenco.filter { it.id == null }
        }
        elenco
    }

    if (confermaUscita) {
        DialogoConfermaUscita(
            onScarta = { confermaUscita = false; onChiudi() },
            onAnnulla = { confermaUscita = false },
        )
    }

    if (scegliCategoriaBulk) {
        val tipoComune = righe.filter { it.id in selezione }.map { it.tipo }.toSet().singleOrNull() ?: TxnKind.EXPENSE
        SelettoreCategoriaDialog(
            albero = categorieDi(tipoComune), quanti = selezione.size,
            onChiudi = { scegliCategoriaBulk = false }, onScegli = { spostaCategoriaSelezionati(it) },
        )
    }

    if (mostraGiroconto) {
        SchermataGiroconto(
            conti = conti, valute = elencoValute, valutaLedger = valutaLedger, oggi = oggi, container = container,
            onChiudi = { mostraGiroconto = false },
            onSalvato = { nuova ->
                inserisciRiga(nuova)
                ultimoComando = ComandoGriglia.Creato(nuova.id!!)
                container.autoSync.segnala()
                mostraGiroconto = false
            },
        )
    }

    anteprimaIncolla?.let { righeIncollate ->
        AnteprimaIncollaDialog(
            righe = righeIncollate,
            conti = conti,
            valute = elencoValute,
            categoriaDi = { id -> id?.let { i -> (categorieSpesa + categorieEntrata).let { trovaCategoria(it, i) } } },
            onAnnulla = { anteprimaIncolla = null },
            onConferma = {
                val creati = mutableListOf<String>()
                righeIncollate.filter { it.prontaPerIncolla(elencoValute) }.forEach { r ->
                    val esito = container.transactions.save(r.aDraft(valutaLedger, container, conti))
                    if (esito is SaveResult.Saved) creati += esito.id
                }
                if (creati.isNotEmpty()) {
                    ultimoComando = ComandoGriglia.Incollati(creati)
                    container.autoSync.segnala()
                }
                anteprimaIncolla = null
                ricarica()
            },
        )
    }

    // Sfondo bianco fisso e non quello del tema: e' la schermata dove si
    // legge di piu' - venti righe di fila senza staccare gli occhi - e un
    // grigio scuro o un colore che cambia con la modalita' del sistema e' un
    // punto di contrasto in meno proprio dove serve di piu'. Il tema chiaro
    // qui e' forzato apposta: senza, i testi dei dialoghi e delle celle
    // (`MaterialTheme.colorScheme.*`) resterebbero quelli scuri, pensati per
    // sfondi scuri, e diventerebbero illeggibili sulle righe chiare qui sotto.
    MaterialTheme(colorScheme = lightColorScheme()) {
    Surface(Modifier.fillMaxSize(), color = Color.White, contentColor = Color(0xFF1A1A1A)) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { chiudiVerificando() }) { Text("‹  Home") }
                    Spacer(Modifier.width(12.dp))
                    Text("Griglia", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    SelettorePeriodoCompatto(periodo, oggi) { periodo = it }
                    TextButton(onClick = { incollaDaExcel(conti, categorieDi(TxnKind.EXPENSE) + categorieDi(TxnKind.INCOME), valutaLedger, oggi) { anteprimaIncolla = it } }) {
                        Text("Incolla da Excel")
                    }
                    TextButton(onClick = { mostraGiroconto = true }) { Text("+ Giroconto") }
                    TextButton(onClick = ::annulla, enabled = ultimoComando != null) { Text("Annulla ultima (Ctrl+Z)") }
                    Box {
                        TextButton(onClick = { menuColonne = true }) { Text("Colonne") }
                        DropdownMenu(menuColonne, { menuColonne = false }) {
                            Colonna.entries.filter { it.opzionale }.forEach { c ->
                                DropdownMenuItem(
                                    text = { Text((if (c in colonneVisibili) "☑ " else "☐ ") + c.etichetta) },
                                    onClick = { colonneVisibili = if (c in colonneVisibili) colonneVisibili - c else colonneVisibili + c },
                                )
                            }
                        }
                    }
                }
            }
            if (selezione.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.secondaryContainer)
                        .padding(horizontal = 28.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${selezione.size} selezionati", color = MaterialTheme.colorScheme.onSecondaryContainer)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { selezione = emptySet() }) { Text("Annulla selezione") }
                        Button(onClick = { scegliCategoriaBulk = true }) { Text("Sposta categoria…") }
                        Button(onClick = ::eliminaSelezionati) { Text("Elimina") }
                    }
                }
            }
            HorizontalDivider()

            val colonne = Colonna.entries.filter { !it.opzionale || it in colonneVisibili }

            Column(
                Modifier.fillMaxSize()
                    .onPreviewKeyEvent { e ->
                        if (e.type == KeyEventType.KeyDown && e.key == Key.Z && e.isCtrlPressed) { annulla(); true }
                        else false
                    },
            ) {
                // Intestazione + filtri
                Row(Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 6.dp)) {
                    Box(Modifier.width(28.dp))
                    colonne.forEach { c -> Intestazione(c, larghezze.getValue(c), colonnaOrdinamento == c, ordineDiscendente, larghezze) {
                        if (colonnaOrdinamento == c) ordineDiscendente = !ordineDiscendente
                        else { colonnaOrdinamento = c; ordineDiscendente = false }
                    } }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 2.dp)) {
                    Box(Modifier.width(28.dp))
                    colonne.forEach { c ->
                        OutlinedTextField(
                            value = filtri[c].orEmpty(), onValueChange = { filtri[c] = it },
                            modifier = Modifier.width(larghezze.getValue(c)).padding(end = 4.dp),
                            placeholder = { Text("Filtro", style = MaterialTheme.typography.labelSmall) },
                            singleLine = true, textStyle = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
                HorizontalDivider()

                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 28.dp, vertical = 4.dp)) {
                    itemsIndexed(righeFiltrate, key = { _, r -> r.id ?: "nuova-${r.hashCode()}" }) { posizione, riga ->
                        val indice = righe.indexOf(riga)
                        RigaGrigliaVista(
                            riga = riga, colonne = colonne, larghezze = larghezze,
                            conti = conti, categorie = categorieDi(riga.tipo), tag = tutteLeEtichette, valute = elencoValute,
                            selezionata = riga.id != null && riga.id in selezione,
                            pari = posizione % 2 == 0,
                            onSelezionaCambia = { sel ->
                                riga.id?.let { id -> selezione = if (sel) selezione + id else selezione - id }
                            },
                            pronta = riga.pronta(elencoValute),
                            onCambia = { nuova -> if (indice >= 0) aggiorna(indice, nuova) },
                            onSalva = { if (indice >= 0) salvaRiga(indice) },
                            onApri = { riga.id?.let(onApriEditor) },
                        )
                    }
                }
            }
        }
    }
    }
}

// =============================================================================
//  Il modello di una riga della griglia
// =============================================================================

private enum class Colonna(val etichetta: String, val larghezzaIniziale: Dp, val opzionale: Boolean = false) {
    DATA("Data", 110.dp),
    TIPO("Tipo", 90.dp),
    CONTO("Conto", 170.dp),
    CATEGORIA("Categoria / Arrivo", 190.dp),
    VALUTA("Valuta", 90.dp, opzionale = true),
    IMPORTO("Importo", 130.dp),
    NOTA("Nota", 260.dp),
    TAG("Tag", 160.dp, opzionale = true),
}

private data class RigaGriglia(
    val id: String?,
    val data: LocalDate,
    val tipo: TxnKind,
    val contoId: String?,
    val contoArrivoId: String?,
    val categoriaId: String?,
    val valuta: String,
    val importoTesto: String,
    val nota: String,
    val tagIds: Set<String>,
    /** Quante voci ha a database: piu' di una vuol dire "divisa", sola lettura qui. */
    val voci: Int,
    /** Gli id delle righe a database, per la ricategorizzazione in blocco. */
    val lineIds: List<String> = emptyList(),
) {
    /** Sola lettura: un giroconto gia' scritto, o un movimento diviso in piu' voci. */
    val soloLettura: Boolean get() = id != null && (voci > 1 || tipo == TxnKind.TRANSFER)

    fun pronta(valute: List<it.mybudget.core.db.Currency>): Boolean {
        val imp = valutaEspressione(importoTesto, valuta, valute.decimaliDi(valuta)) ?: return false
        if (imp <= 0 || contoId.isNullOrBlank()) return false
        return when (tipo) {
            TxnKind.TRANSFER -> !contoArrivoId.isNullOrBlank() && contoArrivoId != contoId
            else -> !categoriaId.isNullOrBlank()
        }
    }

    fun prontaPerIncolla(valute: List<it.mybudget.core.db.Currency>): Boolean = tipo != TxnKind.TRANSFER && pronta(valute)

    fun aDraft(valutaLedger: String, container: AppContainer, conti: List<AccountView>): TransactionDraft {
        val imp = valutaEspressione(importoTesto, valuta, container.exchangeRates.decimalsOf(valuta)) ?: 0L
        val base = if (valuta == valutaLedger) imp
        else container.exchangeRates.cached(data, valuta, valutaLedger)
            ?.let { container.exchangeRates.convert(imp, it, valuta, valutaLedger) }

        // Il saldo somma "amount" senza guardare la moneta della riga: deve
        // arrivare gia' scritta nella valuta DEL CONTO scelto, non in quella
        // di [valuta] - che puo' essere diversa quando si sceglie a mano la
        // moneta di uno scontrino pagato con una carta di un altro conto.
        fun rigaPerConto(accountId: String, categoryId: String?, segno: Int): LineDraft {
            val valutaConto = conti.firstOrNull { it.id == accountId }?.currency ?: valuta
            val importoConto = if (valuta == valutaConto) imp
            else container.exchangeRates.cached(data, valuta, valutaConto)
                ?.let { container.exchangeRates.convert(imp, it, valuta, valutaConto) } ?: imp
            return LineDraft(
                accountId, categoryId,
                amount = segno * importoConto, currency = valutaConto, amountBase = base?.let { segno * it },
                enteredAmount = if (valutaConto == valuta) null else segno * imp,
                enteredCurrency = if (valutaConto == valuta) null else valuta,
            )
        }

        val righe = when (tipo) {
            TxnKind.TRANSFER -> listOf(
                rigaPerConto(contoId.orEmpty(), null, -1),
                rigaPerConto(contoArrivoId.orEmpty(), null, 1),
            )
            TxnKind.INCOME -> listOf(rigaPerConto(contoId.orEmpty(), categoriaId, 1))
            else -> listOf(rigaPerConto(contoId.orEmpty(), categoriaId, -1))
        }
        return TransactionDraft(id = id, kind = tipo, date = data, note = nota, lines = righe, tagIds = tagIds)
    }
}

private fun rigaVuota(oggi: LocalDate, valutaLedger: String) = RigaGriglia(
    id = null, data = oggi, tipo = TxnKind.EXPENSE, contoId = null, contoArrivoId = null,
    categoriaId = null, valuta = valutaLedger, importoTesto = "", nota = "", tagIds = emptySet(), voci = 0,
)

private fun TxnRow.aRiga(decimali: Int): RigaGriglia = RigaGriglia(
    id = txnId, data = LocalDate.fromEpochDays(date.toInt()), tipo = kind,
    contoId = accountId.ifBlank { null }, contoArrivoId = null, categoriaId = categoryId,
    valuta = currency, importoTesto = importo(kotlin.math.abs(amount), currency, currency, decimali),
    nota = note.orEmpty(), tagIds = tags.map { it.id }.toSet(), voci = voci, lineIds = lineIds,
)

/** Il numero di decimali con cui una valuta si scrive: 0 per lo yen, 2 per quasi tutte le altre. */
private fun List<it.mybudget.core.db.Currency>.decimaliDi(codice: String): Int =
    firstOrNull { it.code == codice }?.decimals?.toInt() ?: 2

private sealed interface ComandoGriglia {
    data class Creato(val txnId: String) : ComandoGriglia
    data class Modificato(val precedente: TransactionDraft) : ComandoGriglia
    data class Eliminati(val precedenti: List<TransactionDraft>) : ComandoGriglia
    data class Incollati(val ids: List<String>) : ComandoGriglia
}

// =============================================================================
//  Intestazione, filtro, ordinamento, ridimensionamento
// =============================================================================

@Composable
private fun Intestazione(
    colonna: Colonna, larghezza: Dp, ordinata: Boolean, discendente: Boolean,
    larghezze: androidx.compose.runtime.snapshots.SnapshotStateMap<Colonna, Dp>, onClick: () -> Unit,
) {
    val density = LocalDensity.current
    Row(Modifier.width(larghezza), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                colonna.etichetta, style = MaterialTheme.typography.labelMedium,
                fontWeight = if (ordinata) FontWeight.Bold else FontWeight.Medium,
                color = if (ordinata) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            if (ordinata) Text(if (discendente) " ▾" else " ▴", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
        Box(
            Modifier.size(width = 8.dp, height = 20.dp)
                .pointerInput(colonna) {
                    detectDragGestures { change, drag ->
                        change.consume()
                        val nuova = (larghezze.getValue(colonna) + with(density) { drag.x.toDp() }).coerceAtLeast(60.dp)
                        larghezze[colonna] = nuova
                    }
                }
                .background(MaterialTheme.colorScheme.outlineVariant),
        )
    }
}

private fun testoColonna(riga: RigaGriglia, colonna: Colonna, conti: List<AccountView>, categorie: List<CategoryNode>, tag: List<it.mybudget.core.category.TagNode>): String =
    when (colonna) {
        Colonna.DATA -> dataDigitata(riga.data)
        Colonna.TIPO -> etichettaTipo(riga.tipo)
        Colonna.CONTO -> conti.firstOrNull { it.id == riga.contoId }?.name.orEmpty()
        Colonna.CATEGORIA -> if (riga.tipo == TxnKind.TRANSFER) conti.firstOrNull { it.id == riga.contoArrivoId }?.name.orEmpty()
        else trovaCategoria(categorie, riga.categoriaId)?.name.orEmpty()
        Colonna.VALUTA -> riga.valuta
        Colonna.IMPORTO -> riga.importoTesto
        Colonna.NOTA -> riga.nota
        Colonna.TAG -> tag.filter { it.id in riga.tagIds }.joinToString(", ") { it.name }
    }

private fun etichettaTipo(tipo: TxnKind): String = when (tipo) {
    TxnKind.EXPENSE -> "Uscita"; TxnKind.INCOME -> "Entrata"; TxnKind.TRANSFER -> "Giroconto"; else -> "Rettifica"
}

private fun trovaCategoria(albero: List<CategoryNode>, id: String?): CategoryNode? {
    if (id == null) return null
    albero.forEach { f -> if (f.id == id) return f; f.children.forEach { if (it.id == id) return it } }
    return null
}

// =============================================================================
//  Una riga: sola lettura, o cella per cella
// =============================================================================

@Composable
private fun RigaGrigliaVista(
    riga: RigaGriglia,
    colonne: List<Colonna>,
    larghezze: Map<Colonna, Dp>,
    conti: List<AccountView>,
    categorie: List<CategoryNode>,
    tag: List<it.mybudget.core.category.TagNode>,
    valute: List<it.mybudget.core.db.Currency>,
    selezionata: Boolean,
    pari: Boolean,
    pronta: Boolean,
    onSelezionaCambia: (Boolean) -> Unit,
    onCambia: (RigaGriglia) -> Unit,
    onSalva: () -> Unit,
    onApri: () -> Unit,
) {
    // Colori fissi e non quelli del tema: righe alternate a bande chiarissime
    // per seguire l'occhio lungo la tabella, un azzurro tenue per quella
    // selezionata, e il grigio solo su quello che qui non si tocca - un
    // giroconto o uno split gia' scritti, da riaprire nell'editor.
    val sfondo = when {
        selezionata -> Color(0xFFDCEEFB)
        riga.soloLettura -> Color(0xFFF0F0F0)
        riga.id == null -> Color(0xFFF2FBF4)
        pari -> Color(0xFFFAFAFA)
        else -> Color.White
    }
    Card(
        Modifier.fillMaxWidth().padding(vertical = 2.dp)
            .let { if (riga.soloLettura) it.clickable(onClick = onApri) else it },
        colors = CardDefaults.cardColors(containerColor = sfondo, contentColor = Color(0xFF1A1A1A)),
    ) {
        Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(28.dp), Alignment.Center) {
                if (riga.id != null && !riga.soloLettura) {
                    Checkbox(checked = selezionata, onCheckedChange = onSelezionaCambia)
                }
            }
            if (riga.soloLettura) {
                Text(
                    listOfNotNull(
                        dataDigitata(riga.data), etichettaTipo(riga.tipo),
                        conti.firstOrNull { it.id == riga.contoId }?.name,
                        if (riga.voci > 1) "${riga.voci} voci" else null,
                        riga.nota.takeIf { it.isNotBlank() },
                    ).joinToString(" · "),
                    Modifier.weight(1f).padding(horizontal = 6.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    importo(
                        kotlin.math.abs(valutaEspressione(riga.importoTesto, riga.valuta, valute.decimaliDi(riga.valuta)) ?: 0L),
                        riga.valuta, riga.valuta, valute.decimaliDi(riga.valuta),
                    ),
                    Modifier.padding(end = 12.dp), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall,
                )
            } else {
                colonne.forEach { c ->
                    Box(Modifier.width(larghezze.getValue(c)).padding(end = 4.dp)) {
                        CellaGriglia(riga, c, conti, categorie, tag, valute, onCambia, onSalva)
                    }
                }
                TextButton(onClick = onSalva, enabled = pronta) { Text("Salva") }
            }
        }
    }
}

@Composable
private fun CellaGriglia(
    riga: RigaGriglia,
    colonna: Colonna,
    conti: List<AccountView>,
    categorie: List<CategoryNode>,
    tag: List<it.mybudget.core.category.TagNode>,
    valute: List<it.mybudget.core.db.Currency>,
    onCambia: (RigaGriglia) -> Unit,
    onSalva: () -> Unit,
) {
    val focusManager = LocalFocusManager.current

    // Invio e' il tasto di salvataggio: scrive la riga se e' pronta, e in ogni
    // caso passa al campo dopo. Tab da solo muove senza scrivere niente - solo
    // Invio, o il pulsante Salva, mandano qualcosa a database.
    fun salvaEAvanti() {
        onSalva()
        focusManager.moveFocus(androidx.compose.ui.focus.FocusDirection.Next)
    }

    when (colonna) {
        Colonna.TIPO -> {
            Text(
                etichettaTipo(riga.tipo),
                Modifier.clickable {
                    val successivo = when (riga.tipo) {
                        TxnKind.EXPENSE -> TxnKind.INCOME
                        TxnKind.INCOME -> TxnKind.TRANSFER
                        else -> TxnKind.EXPENSE
                    }
                    onCambia(riga.copy(tipo = successivo, categoriaId = null))
                }.padding(vertical = 10.dp),
                style = MaterialTheme.typography.bodySmall,
            )
        }

        Colonna.CONTO -> {
            var apri by remember { mutableStateOf(false) }
            Text(
                conti.firstOrNull { it.id == riga.contoId }?.name ?: "Scegli",
                Modifier.clickable { apri = true }.padding(vertical = 10.dp),
                style = MaterialTheme.typography.bodySmall,
                color = if (riga.contoId == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
            if (apri) {
                SelettoreContoDialog(
                    gruppi = conti.groupBy { it.typeId }.map { (id, lista) -> it.mybudget.core.account.AccountGroup(id, lista.first().typeName, lista) },
                    escluso = if (riga.tipo == TxnKind.TRANSFER) riga.contoArrivoId else null,
                    titolo = if (riga.tipo == TxnKind.TRANSFER) "Conto di partenza" else "Conto",
                    onChiudi = { apri = false },
                    onScegli = { onCambia(riga.copy(contoId = it.id, valuta = if (riga.id == null) it.currency else riga.valuta)); apri = false },
                )
            }
        }

        Colonna.CATEGORIA -> {
            var apri by remember { mutableStateOf(false) }
            if (riga.tipo == TxnKind.TRANSFER) {
                Text(
                    conti.firstOrNull { it.id == riga.contoArrivoId }?.name ?: "Scegli arrivo",
                    Modifier.clickable { apri = true }.padding(vertical = 10.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (riga.contoArrivoId == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
                if (apri) {
                    SelettoreContoDialog(
                        gruppi = conti.groupBy { it.typeId }.map { (id, lista) -> it.mybudget.core.account.AccountGroup(id, lista.first().typeName, lista) },
                        escluso = riga.contoId, titolo = "Conto di arrivo",
                        onChiudi = { apri = false },
                        onScegli = { onCambia(riga.copy(contoArrivoId = it.id)); apri = false },
                    )
                }
            } else {
                Text(
                    trovaCategoria(categorie, riga.categoriaId)?.name ?: "Scegli",
                    Modifier.clickable { apri = true }.padding(vertical = 10.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (riga.categoriaId == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
                if (apri) {
                    SelettoreCategoriaDialog(
                        albero = categorie, quanti = 0, onChiudi = { apri = false },
                        onScegli = { onCambia(riga.copy(categoriaId = it.id)); apri = false },
                    )
                }
            }
        }

        Colonna.VALUTA -> {
            var apri by remember { mutableStateOf(false) }
            Text(riga.valuta, Modifier.clickable { apri = true }.padding(vertical = 10.dp), style = MaterialTheme.typography.bodySmall)
            if (apri) {
                SelettoreValutaDialog(
                    valute = valute, onChiudi = { apri = false },
                    onScegli = { onCambia(riga.copy(valuta = it)); apri = false },
                )
            }
        }

        Colonna.DATA -> {
            var testo by remember(riga.id, riga.data) { mutableStateOf(dataDigitata(riga.data)) }
            OutlinedTextField(
                value = testo,
                onValueChange = { testo = it; leggiData(it)?.let { d -> onCambia(riga.copy(data = d)) } },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall,
                modifier = Modifier.fillMaxWidth()
                    .onPreviewKeyEvent { e -> if (e.type == KeyEventType.KeyDown && e.key == Key.Enter) { salvaEAvanti(); true } else false },
            )
        }

        Colonna.IMPORTO -> {
            var testo by remember(riga.id) { mutableStateOf(riga.importoTesto) }
            OutlinedTextField(
                value = testo, onValueChange = { testo = it; onCambia(riga.copy(importoTesto = it)) }, singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall,
                modifier = Modifier.fillMaxWidth()
                    .onPreviewKeyEvent { e -> if (e.type == KeyEventType.KeyDown && e.key == Key.Enter) { salvaEAvanti(); true } else false },
            )
        }

        Colonna.NOTA -> {
            var testo by remember(riga.id) { mutableStateOf(riga.nota) }
            OutlinedTextField(
                value = testo, onValueChange = { testo = it; onCambia(riga.copy(nota = it)) }, singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall,
                modifier = Modifier.fillMaxWidth()
                    .onPreviewKeyEvent { e -> if (e.type == KeyEventType.KeyDown && e.key == Key.Enter) { salvaEAvanti(); true } else false },
            )
        }

        Colonna.TAG -> {
            var apri by remember { mutableStateOf(false) }
            Text(
                tag.filter { it.id in riga.tagIds }.joinToString(", ") { it.name }.ifBlank { "Nessuno" },
                Modifier.clickable { apri = true }.padding(vertical = 10.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
            )
            if (apri) {
                SelettoreTagDialog(
                    tutti = tag.filter { !it.archived }, scelti = riga.tagIds,
                    onChiudi = { apri = false },
                    onConferma = { onCambia(riga.copy(tagIds = it)); apri = false },
                )
            }
        }
    }
}

// =============================================================================
//  Periodo, compatto
// =============================================================================

@Composable
private fun SelettorePeriodoCompatto(periodo: PeriodSelection, oggi: LocalDate, onPeriodo: (PeriodSelection) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val calendario = periodo as? PeriodSelection.Calendar
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (calendario != null) {
            TextButton(onClick = { onPeriodo(calendario.copy(offset = calendario.offset - 1)) }) { Text("‹") }
        }
        Box {
            TextButton(onClick = { menu = true }) { Text(periodo.describe(oggi)) }
            DropdownMenu(menu, { menu = false }) {
                Period.entries.forEach { p ->
                    DropdownMenuItem(text = { Text(p.label) }, onClick = { menu = false; onPeriodo(PeriodSelection.Calendar(p)) })
                }
            }
        }
        if (calendario != null && calendario.canGoForward(oggi)) {
            TextButton(onClick = { onPeriodo(calendario.copy(offset = calendario.offset + 1)) }) { Text("›") }
        }
    }
}

// =============================================================================
//  Il giroconto, in una schermata a parte
// =============================================================================

/**
 * Il giroconto in una finestra a parte, invece che cella per cella nella
 * griglia.
 *
 * Un giroconto tocca due conti insieme, e la griglia lavora una cella alla
 * volta: prima si trascinava dentro lo stesso meccanismo con un tasto per
 * cambiare tipo e un dialogo per il conto di arrivo, ma restava scomodo da
 * rileggere. Qui e' un modulo a se', e chiudendolo - salvato o annullato -
 * si torna alla griglia esattamente com'era: le correzioni a meta' sulle
 * altre righe non si toccano, perche' la griglia resta viva sotto e non si
 * ricarica.
 */
@Composable
private fun SchermataGiroconto(
    conti: List<AccountView>,
    valute: List<it.mybudget.core.db.Currency>,
    valutaLedger: String,
    oggi: LocalDate,
    container: AppContainer,
    onChiudi: () -> Unit,
    onSalvato: (RigaGriglia) -> Unit,
) {
    var data by remember { mutableStateOf(oggi) }
    var dataTesto by remember { mutableStateOf(dataDigitata(oggi)) }
    var contoOrigine by remember { mutableStateOf<String?>(null) }
    var contoDestinazione by remember { mutableStateOf<String?>(null) }
    var valuta by remember { mutableStateOf(valutaLedger) }
    var valutaManuale by remember { mutableStateOf(false) }
    var importoTesto by remember { mutableStateOf("") }
    var nota by remember { mutableStateOf("") }
    var selettoreOrigine by remember { mutableStateOf(false) }
    var selettoreDestinazione by remember { mutableStateOf(false) }
    var selettoreValuta by remember { mutableStateOf(false) }
    var problemi by remember { mutableStateOf<List<String>>(emptyList()) }
    var confermaUscita by remember { mutableStateOf(false) }

    val modificato = contoOrigine != null || contoDestinazione != null || importoTesto.isNotBlank() || nota.isNotBlank()
    fun chiudiVerificando() { if (modificato) confermaUscita = true else onChiudi() }

    fun salva() {
        val imp = valutaEspressione(importoTesto, valuta, container.exchangeRates.decimalsOf(valuta))
        val origine = contoOrigine
        val destinazione = contoDestinazione
        if (origine == null || destinazione == null || origine == destinazione || imp == null || imp <= 0) {
            problemi = listOf("Servono due conti diversi e un importo maggiore di zero.")
            return
        }
        val base = if (valuta == valutaLedger) imp
        else container.exchangeRates.cached(data, valuta, valutaLedger)
            ?.let { container.exchangeRates.convert(imp, it, valuta, valutaLedger) }

        fun rigaPerConto(accountId: String, segno: Int): LineDraft {
            val valutaConto = conti.firstOrNull { it.id == accountId }?.currency ?: valuta
            val importoConto = if (valuta == valutaConto) imp
            else container.exchangeRates.cached(data, valuta, valutaConto)
                ?.let { container.exchangeRates.convert(imp, it, valuta, valutaConto) } ?: imp
            return LineDraft(
                accountId, null, amount = segno * importoConto, currency = valutaConto,
                amountBase = base?.let { segno * it },
                enteredAmount = if (valutaConto == valuta) null else segno * imp,
                enteredCurrency = if (valutaConto == valuta) null else valuta,
            )
        }

        val draft = TransactionDraft(
            kind = TxnKind.TRANSFER, date = data, note = nota,
            lines = listOf(rigaPerConto(origine, -1), rigaPerConto(destinazione, 1)),
        )
        when (val esito = container.transactions.save(draft)) {
            is SaveResult.Saved -> {
                val valutaConto = conti.firstOrNull { it.id == origine }?.currency ?: valuta
                onSalvato(
                    RigaGriglia(
                        id = esito.id, data = data, tipo = TxnKind.TRANSFER,
                        contoId = origine, contoArrivoId = destinazione, categoriaId = null,
                        valuta = valutaConto, importoTesto = importo(imp, valutaConto, valutaConto, container.exchangeRates.decimalsOf(valutaConto)),
                        nota = nota, tagIds = emptySet(), voci = 2,
                    )
                )
            }
            is SaveResult.Invalid -> problemi = esito.problems
        }
    }

    if (confermaUscita) {
        DialogoConfermaUscita(onScarta = { confermaUscita = false; onChiudi() }, onAnnulla = { confermaUscita = false })
        return
    }

    Dialog(onDismissRequest = { chiudiVerificando() }) {
        Surface(Modifier.widthIn(min = 420.dp, max = 480.dp), shape = RoundedCornerShape(12.dp)) {
            Column(Modifier.padding(20.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Giroconto", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    TextButton(onClick = { chiudiVerificando() }) { Text("Chiudi") }
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = dataTesto,
                    onValueChange = { dataTesto = it; leggiData(it)?.let { d -> data = d } },
                    label = { Text("Data") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = conti.firstOrNull { it.id == contoOrigine }?.name ?: "",
                    onValueChange = {}, readOnly = true, singleLine = true,
                    label = { Text("Da") },
                    modifier = Modifier.fillMaxWidth().clickable { selettoreOrigine = true },
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = conti.firstOrNull { it.id == contoDestinazione }?.name ?: "",
                    onValueChange = {}, readOnly = true, singleLine = true,
                    label = { Text("A") },
                    modifier = Modifier.fillMaxWidth().clickable { selettoreDestinazione = true },
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = importoTesto, onValueChange = { importoTesto = it },
                        label = { Text("Importo") }, singleLine = true, modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    OutlinedTextField(
                        value = valuta, onValueChange = {}, readOnly = true, singleLine = true,
                        label = { Text("Valuta") },
                        modifier = Modifier.width(100.dp).clickable { selettoreValuta = true },
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = nota, onValueChange = { nota = it },
                    label = { Text("Nota") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                if (problemi.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        problemi.joinToString("\n"),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                    )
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

    if (selettoreOrigine) {
        SelettoreContoDialog(
            gruppi = conti.groupBy { it.typeId }.map { (id, lista) -> it.mybudget.core.account.AccountGroup(id, lista.first().typeName, lista) },
            escluso = contoDestinazione, titolo = "Conto di partenza",
            onChiudi = { selettoreOrigine = false },
            onScegli = {
                contoOrigine = it.id
                if (!valutaManuale) valuta = it.currency
                selettoreOrigine = false
            },
        )
    }
    if (selettoreDestinazione) {
        SelettoreContoDialog(
            gruppi = conti.groupBy { it.typeId }.map { (id, lista) -> it.mybudget.core.account.AccountGroup(id, lista.first().typeName, lista) },
            escluso = contoOrigine, titolo = "Conto di arrivo",
            onChiudi = { selettoreDestinazione = false },
            onScegli = { contoDestinazione = it.id; selettoreDestinazione = false },
        )
    }
    if (selettoreValuta) {
        SelettoreValutaDialog(
            valute = valute, onChiudi = { selettoreValuta = false },
            onScegli = { valuta = it; valutaManuale = true; selettoreValuta = false },
        )
    }
}

// =============================================================================
//  Incolla da Excel
// =============================================================================

private fun incollaDaExcel(
    conti: List<AccountView>,
    categorie: List<CategoryNode>,
    valutaLedger: String,
    oggi: LocalDate,
    onAnalizzato: (List<RigaGriglia>) -> Unit,
) {
    val testo = runCatching {
        Toolkit.getDefaultToolkit().systemClipboard.getData(DataFlavor.stringFlavor) as String
    }.getOrNull() ?: return
    if (testo.isBlank()) return

    val righeCategorie = categorie.flatMap { listOf(it) + it.children }
    val righe = testo.split("\r\n", "\n").map { it.split("\t") }.filter { it.isNotEmpty() && it.any { c -> c.isNotBlank() } }
        .filterNot { it.firstOrNull()?.let { primo -> leggiData(primo) == null && primo.equals("data", true) } == true }
        .mapNotNull { celle ->
            if (celle.isEmpty()) return@mapNotNull null
            val data = celle.getOrNull(0)?.let { leggiData(it) } ?: oggi
            val tipo = when (celle.getOrNull(1)?.trim()?.uppercase()?.firstOrNull()) {
                'E' -> TxnKind.INCOME
                'G' -> TxnKind.TRANSFER
                else -> TxnKind.EXPENSE
            }
            val nomeConto = celle.getOrNull(2)?.trim().orEmpty()
            val nomeCategoria = celle.getOrNull(3)?.trim().orEmpty()
            val conto = conti.firstOrNull { it.name.equals(nomeConto, ignoreCase = true) }
            val categoria = righeCategorie.firstOrNull { it.name.equals(nomeCategoria, ignoreCase = true) }
            val importoTesto = celle.getOrNull(4)?.trim().orEmpty()
            val nota = celle.getOrNull(5)?.trim().orEmpty()
            RigaGriglia(
                id = null, data = data, tipo = tipo, contoId = conto?.id, contoArrivoId = null,
                categoriaId = categoria?.id, valuta = conto?.currency ?: valutaLedger,
                importoTesto = importoTesto, nota = nota, tagIds = emptySet(), voci = 0,
            )
        }
    if (righe.isNotEmpty()) onAnalizzato(righe)
}

@Composable
private fun AnteprimaIncollaDialog(
    righe: List<RigaGriglia>,
    conti: List<AccountView>,
    valute: List<it.mybudget.core.db.Currency>,
    categoriaDi: (String?) -> CategoryNode?,
    onAnnulla: () -> Unit,
    onConferma: () -> Unit,
) {
    val valide = righe.count { it.prontaPerIncolla(valute) }
    Dialog(onDismissRequest = onAnnulla) {
        Surface(Modifier.widthIn(min = 480.dp, max = 640.dp).heightIn(max = 600.dp), shape = RoundedCornerShape(12.dp)) {
            Column(Modifier.padding(20.dp)) {
                Text("Incolla da Excel", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "$valide di ${righe.size} righe pronte da scrivere. Le altre hanno conto, categoria o importo " +
                        "non riconosciuti - i giroconti non si incollano, si aggiungono a mano.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                LazyColumn(Modifier.weight(1f, fill = false)) {
                    items(righe) { r ->
                        val ok = r.prontaPerIncolla(valute)
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                "${dataDigitata(r.data)} · ${etichettaTipo(r.tipo)} · " +
                                    (conti.firstOrNull { it.id == r.contoId }?.name ?: "conto non trovato") + " · " +
                                    (categoriaDi(r.categoriaId)?.name ?: "categoria non trovata") + " · " +
                                    r.importoTesto.ifBlank { "importo non riconosciuto" },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (ok) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
                            )
                        }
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
