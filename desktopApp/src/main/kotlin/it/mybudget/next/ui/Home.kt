package it.mybudget.next.ui

import it.mybudget.ui.*

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.mybudget.core.account.PatrimonioPunto
import it.mybudget.core.category.CategoryNode
import it.mybudget.core.category.CategoryService
import it.mybudget.core.home.CategorySlice
import it.mybudget.core.home.oggi
import it.mybudget.core.model.CategoryKind
import it.mybudget.core.txn.TransactionService
import it.mybudget.next.dati.LedgerStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * La home: periodo, conti e sezione a sinistra; a destra l'elenco delle
 * categorie con la torta e, affiancati, i movimenti.
 *
 * Tutto quello che si vede è un calcolo sulla fotografia del registro
 * ([LedgerStore.snapshot]): cambiare periodo, conto o sezione non tocca il
 * database. Si legge dal database solo per le due cose che non stanno nella
 * fotografia (l'andamento del patrimonio) e si scrive solo per
 * ricategorizzare ed eliminare, fuori dal thread dell'interfaccia.
 */
@Composable
fun Home(
    store: LedgerStore,
    categorie: CategoryService,
    transazioni: TransactionService,
    stato: StatoHome,
    onApriTransazione: (String) -> Unit,
    onNuovo: (SezioneHome) -> Unit,
) {
    val caricato by store.caricato.collectAsState()
    if (!caricato) {
        Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
        return
    }
    val snapshot by store.snapshot.collectAsState()
    val scope = rememberCoroutineScope()

    val dataOggi = remember { oggi() }
    val periodo = stato.periodo
    val filtro = stato.filtro
    val sezione = stato.sezione

    val intervallo = remember(periodo) { periodo.range(dataOggi) }
    val riepilogo = remember(snapshot, intervallo, filtro) { snapshot.riepilogo(intervallo, filtro.ids) }
    val precedente = remember(periodo) { periodo.previous(dataOggi) }
    val riepilogoPrima = remember(snapshot, precedente, filtro) {
        precedente?.let { snapshot.riepilogo(it.range(dataOggi), filtro.ids) }
    }
    val saldo = remember(snapshot, filtro) { snapshot.saldo(filtro.ids) }

    fun ricategorizza(lineIds: Set<String>, nuova: CategoryNode) {
        scope.launch {
            val quante = withContext(Dispatchers.IO) { categorie.recategorise(lineIds, nuova.id) }
            stato.esito = "$quante " + (if (quante == 1) "movimento spostato" else "movimenti spostati") +
                " in " + nuova.name + "."
            store.invalida()
        }
    }

    fun elimina(txnIds: Set<String>) {
        scope.launch {
            withContext(Dispatchers.IO) { txnIds.forEach { transazioni.delete(it) } }
            stato.esito = if (txnIds.size == 1) "Movimento eliminato." else "${txnIds.size} movimenti eliminati."
            store.invalida()
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        var colonnaSinistra by remember { mutableStateOf(if (maxWidth < 1050.dp) 290.dp else 320.dp) }
        var colonnaCategorie by remember { mutableStateOf(if (maxWidth < 1150.dp) 330.dp else 380.dp) }

        Row(Modifier.fillMaxSize()) {
            Column(
                Modifier.width(colonnaSinistra).fillMaxHeight().verticalScroll(rememberScrollState()).padding(16.dp),
            ) {
                PannelloPeriodo(periodo, dataOggi, stato::scegliPeriodo)
                Spacer(Modifier.height(18.dp))
                PannelloSaldo(
                    filtro = filtro,
                    elenco = snapshot.panoramica,
                    saldo = saldo,
                    riepilogo = riepilogo,
                    simboli = snapshot.simboli,
                    onFiltro = stato::scegliFiltro,
                )
                Spacer(Modifier.height(18.dp))
                SelettoreSezione(sezione, stato::scegliSezione)
            }

            DivisoreRidimensionabile { delta -> colonnaSinistra = (colonnaSinistra + delta).coerceIn(260.dp, 450.dp) }

            Box(Modifier.weight(1f).fillMaxHeight()) {
                when (sezione) {
                    SezioneHome.GIROCONTI -> {
                        val giroconti = remember(snapshot, intervallo, filtro) { snapshot.giroconti(intervallo, filtro.ids) }
                        ListaGiroconti(giroconti, onApriTransazione)
                    }

                    SezioneHome.PATRIMONIO -> {
                        val fino = minOf(intervallo.to, dataOggi)
                        val andamento by produceState(emptyList<PatrimonioPunto>(), snapshot, fino) {
                            value = store.andamento(fino, mesi = 12)
                        }
                        Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                            Column(Modifier.padding(24.dp).widthIn(max = 720.dp)) {
                                val base = snapshot.panoramica?.baseCurrency ?: "EUR"
                                PannelloPatrimonio(
                                    elenco = snapshot.panoramica,
                                    andamento = andamento,
                                    simbolo = snapshot.simboli[base] ?: base,
                                    filtroAttivo = filtro != FiltroConti.Tutti,
                                )
                            }
                        }
                    }

                    SezioneHome.USCITE, SezioneHome.ENTRATE -> {
                        val entrate = sezione == SezioneHome.ENTRATE
                        val fette = if (entrate) riepilogo.incomeByCategory else riepilogo.expenseByCategory
                        val totale = if (entrate) riepilogo.income else riepilogo.expense
                        val totalePrima = riepilogoPrima?.let { if (entrate) it.income else it.expense }

                        Row(Modifier.fillMaxSize()) {
                            Column(Modifier.width(colonnaCategorie).fillMaxHeight()) {
                                ElencoCategorie(
                                    fette = fette,
                                    totale = totale,
                                    precedenteNome = precedente?.describe(dataOggi),
                                    totalePrima = totalePrima,
                                    entrate = entrate,
                                    selezionata = stato.categoriaAperta,
                                    onSeleziona = { stato.categoriaAperta = it; stato.esito = null },
                                )
                            }
                            DivisoreRidimensionabile { delta ->
                                colonnaCategorie = (colonnaCategorie + delta).coerceIn(280.dp, 550.dp)
                            }
                            Box(Modifier.weight(1f).fillMaxHeight()) {
                                val aperta = stato.categoriaAperta
                                if (aperta == null) {
                                    // Nessuna categoria scelta: si vedono tutti i
                                    // movimenti, raggruppati per macrocategoria.
                                    val perFamiglia = remember(snapshot, intervallo, filtro) {
                                        snapshot.movimentiPerFamiglia(intervallo, filtro.ids)
                                    }
                                    TuttiIMovimenti(
                                        fette = fette,
                                        perFamiglia = perFamiglia,
                                        entrate = entrate,
                                        periodoTesto = periodo.describe(dataOggi),
                                        onSeleziona = { stato.categoriaAperta = it; stato.esito = null },
                                        onElimina = ::elimina,
                                        onApri = onApriTransazione,
                                    )
                                } else {
                                    val righe = remember(snapshot, intervallo, filtro, aperta.categoryId, entrate) {
                                        snapshot.movimenti(intervallo, aperta.categoryId, filtro.ids)
                                            .filter { if (entrate) it.amountBase > 0 else it.amountBase < 0 }
                                    }
                                    DettaglioCategoria(
                                        categoria = aperta,
                                        righe = righe,
                                        entrate = entrate,
                                        periodoTesto = periodo.describe(dataOggi),
                                        esito = stato.esito,
                                        alberoCategorie = {
                                            categorie.tree(if (entrate) CategoryKind.INCOME else CategoryKind.EXPENSE, includeArchived = false)
                                        },
                                        onChiudi = { stato.categoriaAperta = null; stato.esito = null },
                                        onRicategorizza = ::ricategorizza,
                                        onElimina = ::elimina,
                                        onApri = onApriTransazione,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ElencoCategorie(
    fette: List<CategorySlice>,
    totale: Long,
    precedenteNome: String?,
    totalePrima: Long?,
    entrate: Boolean,
    selezionata: CategorySlice?,
    onSeleziona: (CategorySlice) -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (precedenteNome != null) {
            item(key = "confronto") { ConfrontoPeriodo(totale, totalePrima, precedenteNome, entrate) }
        }
        if (fette.isEmpty()) {
            item(key = "vuoto") { NienteQui(if (entrate) "Nessuna entrata in questo periodo" else "Nessuna spesa in questo periodo") }
        } else {
            item(key = "torta") { GraficoTorta(fette, totale) }
        }
        itemsIndexed(fette, key = { _, f -> f.categoryId ?: "senza" }) { posto, fetta ->
            RigaCategoria(
                fetta = fetta, posizione = posto, totale = totale,
                selezionata = selezionata?.categoryId == fetta.categoryId,
                onClick = { onSeleziona(fetta) },
            )
        }
    }
}

@Composable
private fun ListaGiroconti(giroconti: List<it.mybudget.core.home.TransferRow>, onApri: (String) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (giroconti.isEmpty()) {
            item { NienteQui("Nessun giroconto in questo periodo") }
        } else {
            item {
                Text(
                    "${movimenti(giroconti.size)} · ${importo(giroconti.sumOf { it.amount })} spostati fra i conti, senza entrare né uscire.",
                    Modifier.padding(bottom = 4.dp).widthIn(max = 720.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(giroconti, key = { it.txnId }) { g -> RigaGiroconto(g) { onApri(g.txnId) } }
        }
    }
}

/**
 * Tutti i movimenti del periodo, una sezione per macrocategoria. Il titolo di
 * una sezione la apre nel dettaglio, che è dove si selezionano ed eliminano.
 */
@Composable
private fun TuttiIMovimenti(
    fette: List<CategorySlice>,
    perFamiglia: Map<String?, List<it.mybudget.core.home.TxnRow>>,
    entrate: Boolean,
    periodoTesto: String,
    onSeleziona: (CategorySlice) -> Unit,
    onApri: (String) -> Unit,
    onElimina: (Set<String>) -> Unit,
) {
    // I movimenti spuntati, per transazione. Una spesa divisa fra due famiglie
    // compare sotto tutte e due: spuntarla in una la spunta anche nell'altra,
    // perché è la stessa spesa.
    var selezione by remember(perFamiglia) { mutableStateOf(emptySet<String>()) }
    var confermaElimina by remember { mutableStateOf(false) }
    val tutti = remember(perFamiglia, entrate) {
        perFamiglia.values.flatten().filter { if (entrate) it.amountBase > 0 else it.amountBase < 0 }.map { it.txnId }.toSet()
    }

    if (confermaElimina && selezione.isNotEmpty()) {
        val quanti = selezione.size
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confermaElimina = false },
            title = { Text(if (quanti == 1) "Eliminare il movimento?" else "Eliminare i $quanti movimenti selezionati?") },
            text = { Text("Spariscono dagli elenchi e dai totali. L'operazione non si annulla.") },
            confirmButton = {
                androidx.compose.material3.Button(onClick = { confermaElimina = false; onElimina(selezione) }) {
                    Text(if (quanti == 1) "Elimina" else "Elimina tutti")
                }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { confermaElimina = false }) { Text("Annulla") } },
        )
    }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 10.dp)) {
            Text(
                if (entrate) "Tutte le entrate" else "Tutte le spese",
                style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold,
            )
            Text(
                "$periodoTesto · scegli una categoria a sinistra per lavorarci sopra",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (tutti.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                // FlowRow: la colonna di destra puo' essere stretta e i pulsanti finirebbero schiacciati a zero.
                @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                androidx.compose.foundation.layout.FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    if (selezione.isEmpty()) {
                        Text("Spunta i movimenti per eliminarli insieme.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        androidx.compose.material3.TextButton(onClick = { selezione = tutti }) { Text("Seleziona tutti (${tutti.size})") }
                    } else {
                        Text("${selezione.size} selezionati", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.material3.TextButton(onClick = { selezione = tutti }) { Text("Tutti") }
                            androidx.compose.material3.TextButton(onClick = { selezione = emptySet() }) { Text("Nessuno") }
                            androidx.compose.material3.Button(
                                onClick = { confermaElimina = true },
                                colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            ) { Text("Elimina (${selezione.size})") }
                        }
                    }
                }
            }
        }

        if (fette.isEmpty()) {
            NienteQui(if (entrate) "Nessuna entrata in questo periodo" else "Nessuna spesa in questo periodo")
            return@Column
        }

        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            fette.forEachIndexed { posto, fetta ->
                val chiave = fetta.categoryId ?: "senza"
                val righe = perFamiglia[fetta.categoryId].orEmpty().filter { if (entrate) it.amountBase > 0 else it.amountBase < 0 }
                item(key = "cat_$chiave") {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 2.dp)
                            .clickable { onSeleziona(fetta) },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconaTonda(fetta.icon, tintaFetta(fetta, posto), dimensione = 24)
                            Spacer(Modifier.width(8.dp))
                            Text(fetta.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        }
                        Text(importo(fetta.amount), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
                    }
                }
                items(righe, key = { "mov_${chiave}_${it.txnId}" }) { riga ->
                    RigaMovimento(
                        riga = riga, scelta = riga.txnId in selezione, inSelezione = true,
                        onToggleScelta = { selezione = if (riga.txnId in selezione) selezione - riga.txnId else selezione + riga.txnId },
                        onApri = { onApri(riga.txnId) }, onElimina = null,
                    )
                }
            }
        }
    }
}
