package it.mybudget.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Handshake
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.TrackChanges
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import java.awt.Cursor
import it.mybudget.core.account.AccountService
import it.mybudget.core.account.AccountsOverview
import it.mybudget.core.account.PatrimonioPunto
import it.mybudget.core.account.SelectedBalance
import it.mybudget.core.category.CategoryNode
import it.mybudget.core.category.CategoryService
import it.mybudget.core.home.CategorySlice
import it.mybudget.core.home.DateRange
import it.mybudget.core.home.HomeRepository
import it.mybudget.core.home.HomeSummary
import it.mybudget.core.home.Period
import it.mybudget.core.home.PeriodSelection
import it.mybudget.core.home.TransferRow
import it.mybudget.core.home.TxnRow
import it.mybudget.core.home.oggi
import it.mybudget.core.home.variazione
import it.mybudget.core.model.CategoryKind
import it.mybudget.core.model.TxnKind
import it.mybudget.core.sync.ConflictView
import it.mybudget.core.sync.RigaBloccata
import it.mybudget.core.sync.SyncReport
import kotlinx.datetime.LocalDate

/**
 * La home in modalita' normale, per Windows (modulo 2.1).
 *
 * Stessa logica della home Android - `HomeRepository`, `Period` e `DateRange`
 * non cambiano - ma con lo spazio di un monitor: elenco delle categorie e
 * dettaglio dei movimenti stanno affiancati invece che in sequenza, e la
 * scelta del periodo, del conto e della sezione sta in una barra laterale
 * fissa invece che scorrere via con il resto.
 *
 * L'inserimento e la modifica da tastiera sono un modulo a parte (2.3): da
 * qui si legge, non si scrive.
 */

private enum class SezioneHome(val etichetta: String, val tipo: TxnKind) {
    USCITE("Uscite", TxnKind.EXPENSE),
    ENTRATE("Entrate", TxnKind.INCOME),
    GIROCONTI("Giroconti", TxnKind.TRANSFER),
    // Il patrimonio non e' un tipo di movimento: il + da qui apre una spesa,
    // come dalla sezione con cui la home si apre.
    PATRIMONIO("Patrimonio", TxnKind.EXPENSE),
}

private sealed interface FiltroConti {
    val etichetta: String
    val ids: Set<String>

    data object Tutti : FiltroConti {
        override val etichetta get() = "Tutti i conti"
        override val ids get() = emptySet<String>()
    }

    data class Tipo(val nome: String, override val ids: Set<String>) : FiltroConti {
        override val etichetta get() = nome
    }

    data class Uno(val nome: String, val id: String) : FiltroConti {
        override val etichetta get() = nome
        override val ids get() = setOf(id)
    }
}

@Composable
fun HomeScreen(
    container: AppContainer,
    periodo: PeriodSelection,
    onPeriodoCambia: (PeriodSelection) -> Unit,
    emailAccount: String?,
    revisioneDati: Int = 0,
    onEsci: () -> Unit,
    onAccedi: () -> Unit,
    onImporta: () -> Unit,
    onRimborsi: () -> Unit,
    syncInCorso: Boolean,
    esitoSync: SyncReport?,
    onSincronizza: () -> Unit,
    onNuovaTransazione: (LocalDate, TxnKind) -> Unit,
    onApriTransazione: (String) -> Unit,
    onGriglia: () -> Unit,
    onGestione: () -> Unit,
    onEsporta: () -> Unit,
    onBudget: () -> Unit,
    onStatistiche: () -> Unit,
    onCerca: () -> Unit,
    onRicorrenti: () -> Unit,
    onCrediti: () -> Unit,
    onForzaSincronizzaComeBase: () -> Unit = {},
) {
    val home = container.home
    val conti = container.accounts
    val categorie = container.categories

    var filtro by remember { mutableStateOf<FiltroConti>(FiltroConti.Tutti) }
    var sezione by remember { mutableStateOf(SezioneHome.USCITE) }
    var categoriaAperta by remember { mutableStateOf<CategorySlice?>(null) }
    // Cresce a ogni ricategorizzazione o sync: forza a rileggere saldi e riepiloghi
    var revisione by remember { mutableStateOf(0) }
    val revTotale = revisione + revisioneDati

    var mostraBloccate by remember { mutableStateOf(false) }
    val righeBloccate by produceState(
        initialValue = emptyList<RigaBloccata>(),
        revTotale, esitoSync,
    ) {
        withContext(Dispatchers.IO) {
            value = container.sync.righeBloccate()
        }
    }
    var mostraConflitti by remember { mutableStateOf(false) }
    var conflittoAperto by remember { mutableStateOf<ConflictView?>(null) }
    val conflitti by produceState(
        initialValue = emptyList<ConflictView>(),
        revTotale, esitoSync,
    ) {
        withContext(Dispatchers.IO) {
            value = container.sync.conflitti()
        }
    }

    val dataOggi = remember { oggi() }
    val intervallo = remember(periodo) { periodo.range(dataOggi) }
    val elencoConti by produceState(
        initialValue = AccountsOverview(emptyList(), emptyList(), emptyList(), "EUR", 0, 0, needingOpeningBalance = emptyList()),
        revTotale,
    ) {
        withContext(Dispatchers.IO) {
            val baseOverview = conti.overview()
            value = baseOverview
            val esteri = baseOverview.all.filter { it.currency != baseOverview.baseCurrency }.map { it.currency }.toSet()
            if (esteri.isNotEmpty()) {
                container.exchangeRates.aggiornaTassiValute(esteri, baseOverview.baseCurrency)
                value = conti.overview()
            }
        }
    }
    val simboli by produceState(
        initialValue = emptyMap<String, String>(),
        revTotale,
    ) {
        withContext(Dispatchers.IO) {
            value = conti.currencies().associate { it.code to (it.symbol ?: it.code) }
        }
    }

    val riepilogo by produceState(
        initialValue = HomeSummary(intervallo, 0, 0, emptyList(), emptyList(), 0),
        intervallo, filtro, revTotale,
    ) {
        withContext(Dispatchers.IO) {
            value = home.summary(intervallo, filtro.ids)
        }
    }
    val precedente = remember(periodo) { periodo.previous(dataOggi) }
    val riepilogoPrima by produceState<HomeSummary?>(
        initialValue = null,
        precedente, filtro, revTotale,
    ) {
        withContext(Dispatchers.IO) {
            value = precedente?.let { home.summary(it.range(dataOggi), filtro.ids) }
        }
    }
    val saldo by produceState(
        initialValue = SelectedBalance(0, "EUR", 0, 0, emptyList()),
        filtro, revTotale,
    ) {
        withContext(Dispatchers.IO) {
            value = conti.balanceFor(filtro.ids)
        }
    }
    val giroconti by produceState(
        initialValue = emptyList<TransferRow>(),
        intervallo, filtro, revTotale,
    ) {
        withContext(Dispatchers.IO) {
            value = home.transfers(intervallo, filtro.ids)
        }
    }
    val andamento by produceState(
        initialValue = emptyList<PatrimonioPunto>(),
        intervallo, revTotale, sezione,
    ) {
        withContext(Dispatchers.IO) {
            value = if (sezione == SezioneHome.PATRIMONIO) conti.andamento(minOf(intervallo.to, dataOggi), mesi = 12)
            else emptyList()
        }
    }

    fun cambiaPeriodo(nuovo: PeriodSelection) {
        onPeriodoCambia(nuovo)
        categoriaAperta = null
    }

    fun cambiaFiltro(nuovo: FiltroConti) {
        filtro = nuovo
        categoriaAperta = null
    }

    fun cambiaSezione(nuova: SezioneHome) {
        sezione = nuova
        categoriaAperta = null
    }

    var menuStrumenti by remember { mutableStateOf(false) }
    var menuAccount by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // BRAND E STATO ACCOUNT
            Column(Modifier.padding(end = 16.dp)) {
                Text("MyBudget", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    emailAccount ?: "Locale (questo computer)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }

            // NAVIGAZIONE PRINCIPALE (con scroll orizzontale di sicurezza)
            Row(
                Modifier.weight(1f, fill = false).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onGriglia) {
                    Icon(Icons.Rounded.TableChart, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Griglia", maxLines = 1, softWrap = false)
                }
                TextButton(onClick = onStatistiche) {
                    Icon(Icons.Rounded.Insights, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Statistiche", maxLines = 1, softWrap = false)
                }
                TextButton(onClick = onBudget) {
                    Icon(Icons.Rounded.TrackChanges, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Budget", maxLines = 1, softWrap = false)
                }
                TextButton(onClick = onEsporta) {
                    Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Esporta", maxLines = 1, softWrap = false)
                }
                Box {
                    TextButton(onClick = { menuStrumenti = true }) {
                        Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Strumenti ▾", maxLines = 1, softWrap = false)
                    }
                    DropdownMenu(expanded = menuStrumenti, onDismissRequest = { menuStrumenti = false }) {
                        DropdownMenuItem(
                            text = { Text("🔍 Cerca e filtri...") },
                            onClick = { menuStrumenti = false; onCerca() },
                        )
                        DropdownMenuItem(
                            text = { Text("🔄 Movimenti ricorrenti...") },
                            onClick = { menuStrumenti = false; onRicorrenti() },
                        )
                        DropdownMenuItem(
                            text = { Text("🤝 Crediti e rimborsi...") },
                            onClick = { menuStrumenti = false; onCrediti() },
                        )
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text("📥 Importa da file Excel / CSV...") },
                            onClick = { menuStrumenti = false; onImporta() },
                        )
                    }
                }
            }

            // AZIONI RAPIDE & GESTIONE
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = { onNuovaTransazione(dataOggi, sezione.tipo) },
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Nuovo", maxLines = 1, softWrap = false)
                }

                TextButton(onClick = onGestione) {
                    Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Gestione", maxLines = 1, softWrap = false)
                }

                if (emailAccount != null) {
                    TextButton(onClick = onSincronizza, enabled = !syncInCorso) {
                        Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (syncInCorso) "Sync…" else "Sincronizza", maxLines = 1, softWrap = false)
                    }
                    Box {
                        IconButton(onClick = { menuAccount = true }) {
                            Icon(Icons.Rounded.AccountCircle, contentDescription = "Account", modifier = Modifier.size(24.dp))
                        }
                        DropdownMenu(expanded = menuAccount, onDismissRequest = { menuAccount = false }) {
                            DropdownMenuItem(
                                text = { Text(emailAccount, fontWeight = FontWeight.SemiBold) },
                                enabled = false,
                                onClick = {},
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Esci dall'account") },
                                onClick = { menuAccount = false; onEsci() },
                            )
                        }
                    }
                } else {
                    TextButton(onClick = onAccedi) {
                        Icon(Icons.Rounded.AccountCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Accedi", maxLines = 1, softWrap = false)
                    }
                }
            }
        }
        esitoSync?.let { esito ->
            val err = esito.errore
            if (err != null) {
                val eConflittoArchivio = err.contains("Questo account usa già un altro archivio")
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f))
                        .padding(12.dp),
                ) {
                    Text(
                        err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    if (eConflittoArchivio) {
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = onForzaSincronizzaComeBase, enabled = !syncInCorso) {
                            Text("⭐ Imposta questo computer come archivio principale Cloud (sovrascrivi)")
                        }
                    }
                }
            } else {
                Text(
                    when {
                        !esito.qualcosaEFatto -> "Sincronizzato: era già tutto allineato."
                        else -> "Sincronizzato: ${esito.spedite} mandati, ${esito.ricevute} ricevuti." +
                            (if (esito.inCoda > 0) " ${esito.inCoda} ancora in coda." else "")
                    },
                    Modifier.padding(horizontal = 28.dp, vertical = 4.dp).fillMaxWidth(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (righeBloccate.isNotEmpty()) {
            Text(
                // La spiegazione di "in coda non scende mai": il server
                // rifiuta queste sempre allo stesso modo.
                "${righeBloccate.size} ferme in coda: il server le rifiuta sempre — " +
                    "guarda cosa è fermo",
                Modifier.padding(horizontal = 28.dp, vertical = 4.dp).fillMaxWidth()
                    .clickable { mostraBloccate = true },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        if (conflitti.isNotEmpty()) {
            Text(
                "${conflitti.size} sovrascritte da un altro dispositivo — guarda cosa è cambiato",
                Modifier.padding(horizontal = 28.dp, vertical = 4.dp).fillMaxWidth()
                    .clickable { mostraConflitti = true },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        HorizontalDivider()

        if (mostraBloccate) {
            AlertDialog(
                onDismissRequest = { mostraBloccate = false },
                title = { Text("Fermo in coda") },
                text = {
                    Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                        Text(
                            "Il server rifiuta sempre queste righe, con lo stesso errore. " +
                                "Scartarle non tocca il dato qui sul computer: smette solo " +
                                "di tentare di mandarle.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(12.dp))
                        righeBloccate.forEach { riga ->
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        riga.entita?.name ?: riga.entityId,
                                        fontWeight = FontWeight.Medium,
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                    Text(
                                        "${riga.tentativi} tentativi" +
                                            (riga.ultimoErrore?.let { " · $it" } ?: ""),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                    )
                                }
                                TextButton(onClick = {
                                    container.sync.scartaBloccata(riga.id)
                                    revisione++
                                }) { Text("Scarta") }
                            }
                            HorizontalDivider()
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { mostraBloccate = false }) { Text("Chiudi") }
                },
            )
        }

        if (mostraConflitti) {
            AlertDialog(
                onDismissRequest = { mostraConflitti = false },
                title = { Text("Sovrascritte da un altro dispositivo") },
                text = {
                    Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                        Text(
                            "Su ognuna hanno scritto sia questo computer sia un altro dispositivo: " +
                                "ha vinto la modifica più recente, e quella scartata resta qui sotto.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(12.dp))
                        conflitti.forEach { c ->
                            Row(
                                Modifier.fillMaxWidth().clickable { conflittoAperto = c }.padding(vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(c.entita?.name ?: c.entityId, fontWeight = FontWeight.Medium)
                                Text("Apri", color = MaterialTheme.colorScheme.primary)
                            }
                            HorizontalDivider()
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { mostraConflitti = false }) { Text("Chiudi") }
                },
            )
        }

        conflittoAperto?.let { c ->
            AlertDialog(
                onDismissRequest = { conflittoAperto = null },
                title = { Text(c.entita?.name ?: c.entityId) },
                text = {
                    Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                        Text("Versione vincente (rimasta)", fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary)
                        Text(c.vincenteJson, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                        Spacer(Modifier.height(12.dp))
                        Text("Versione scartata (persa)", fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.error)
                        Text(c.perdenteJson, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        container.sync.risolviConflitto(c.id)
                        revisione++
                        conflittoAperto = null
                        if (conflitti.size <= 1) mostraConflitti = false
                    }) { Text("Segna vista") }
                },
                dismissButton = {
                    TextButton(onClick = { conflittoAperto = null }) { Text("Chiudi") }
                },
            )
        }

        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val larghezzaFinestra = maxWidth
            var colonnaSinistra by remember { mutableStateOf(if (larghezzaFinestra < 1050.dp) 290.dp else 320.dp) }
            var colonnaCategorie by remember { mutableStateOf(if (larghezzaFinestra < 1150.dp) 330.dp else 380.dp) }

            Row(Modifier.fillMaxSize()) {
                Column(
                    Modifier.width(colonnaSinistra).fillMaxHeight().verticalScroll(rememberScrollState())
                        .padding(16.dp),
                ) {
                    PannelloPeriodo(periodo = periodo, oggi = dataOggi, onPeriodo = ::cambiaPeriodo)
                    Spacer(Modifier.height(18.dp))
                    PannelloSaldo(
                        filtro = filtro, elenco = elencoConti, saldo = saldo, riepilogo = riepilogo,
                        simboli = simboli, onFiltro = ::cambiaFiltro,
                    )
                    Spacer(Modifier.height(18.dp))
                    SelettoreSezione(sezione, ::cambiaSezione)
                }

                DivisoreRidimensionabile { delta ->
                    colonnaSinistra = (colonnaSinistra + delta).coerceIn(260.dp, 450.dp)
                }

                Box(Modifier.weight(1f).fillMaxHeight()) {
                    when (sezione) {
                        SezioneHome.GIROCONTI -> ListaGiroconti(giroconti, onApriTransazione)

                        SezioneHome.PATRIMONIO -> Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                            Column(Modifier.padding(24.dp).widthIn(max = 720.dp)) {
                                PannelloPatrimonio(
                                    elenco = elencoConti,
                                    andamento = andamento,
                                    simbolo = simboli[elencoConti.baseCurrency] ?: elencoConti.baseCurrency,
                                    filtroAttivo = filtro != FiltroConti.Tutti,
                                )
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
                                        selezionata = categoriaAperta,
                                        onSeleziona = { categoriaAperta = it },
                                    )
                                }
                                DivisoreRidimensionabile { delta ->
                                    colonnaCategorie = (colonnaCategorie + delta).coerceIn(280.dp, 550.dp)
                                }
                                Box(Modifier.weight(1f).fillMaxHeight()) {
                                val aperta = categoriaAperta
                                if (aperta == null) {
                                    Box(Modifier.fillMaxSize(), Alignment.Center) {
                                        Text(
                                            "Scegli una categoria per vederne i movimenti.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                } else {
                                    DettaglioCategoriaPane(
                                        container = container,
                                        home = home,
                                        categorie = categorie,
                                        categoria = aperta,
                                        intervallo = intervallo,
                                        filtro = filtro,
                                        revisione = revTotale,
                                        entrate = entrate,
                                        periodoTesto = periodo.describe(dataOggi),
                                        onChiudi = { categoriaAperta = null },
                                        onRicategorizzate = { revisione++ },
                                        onApriTransazione = onApriTransazione,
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
}

// =============================================================================
//  Barra laterale: periodo, saldo, sezione
// =============================================================================

@Composable
private fun PannelloPeriodo(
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

    Text(
        "PERIODO", style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1, softWrap = false,
    )
    Spacer(Modifier.height(6.dp))
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = 6.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Period.primary.forEach { p ->
                    SchedaPeriodo(
                        testo = p.label,
                        selezionata = scelto?.period == p,
                        onClick = { onPeriodo(PeriodSelection.Calendar(p)) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                Box(Modifier.fillMaxWidth()) {
                    SchedaPeriodo(
                        testo = "Altro periodo ▾",
                        selezionata = altroAttivo,
                        onClick = { menuAperto = true },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    DropdownMenu(expanded = menuAperto, onDismissRequest = { menuAperto = false }) {
                        Period.secondary.forEach { p ->
                            val attivo = scelto?.period == p
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        p.label,
                                        fontWeight = if (attivo) FontWeight.Bold else FontWeight.Normal,
                                        color = if (attivo) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                },
                                onClick = { menuAperto = false; onPeriodo(PeriodSelection.Calendar(p)) },
                            )
                        }
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = {
                                val attivo = periodo is PeriodSelection.Custom
                                Text(
                                    "Fra due date…",
                                    fontWeight = if (attivo) FontWeight.Bold else FontWeight.Normal,
                                    color = if (attivo) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            },
                            onClick = { menuAperto = false; scegliIntervallo = true },
                        )
                    }
                }
            }

            Spacer(Modifier.height(2.dp))
            NavigazionePeriodo(
                periodo = periodo, oggi = oggi, onPeriodo = onPeriodo,
                onApriIntervallo = { scegliIntervallo = true },
            )
        }
    }
}

@Composable
private fun SchedaPeriodo(
    testo: String,
    selezionata: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tinta = if (selezionata) MaterialTheme.colorScheme.primary
    else MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            testo,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (selezionata) FontWeight.SemiBold else FontWeight.Normal,
            color = tinta,
            maxLines = 1,
            softWrap = false,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        Box(
            Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp))
                .background(if (selezionata) tinta else Color.Transparent)
        )
    }
}

@Composable
private fun DivisoreRidimensionabile(
    onTrascina: (Dp) -> Unit,
) {
    val density = LocalDensity.current

    Box(
        Modifier
            .width(9.dp)
            .fillMaxHeight()
            .pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(Cursor.E_RESIZE_CURSOR)))
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, dragAmount ->
                    change.consume()
                    val deltaDp = with(density) { dragAmount.toDp() }
                    onTrascina(deltaDp)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .width(1.dp)
                .fillMaxHeight()
                .background(MaterialTheme.colorScheme.outlineVariant)
        )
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

    Row(
        Modifier.fillMaxWidth().padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (navigabile) TextButton(onClick = { onPeriodo(calendario.shifted(-1, oggi)) }) { Text("‹") }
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

        if (navigabile) TextButton(onClick = { onPeriodo(calendario.shifted(1, oggi)) }, enabled = avanti) { Text("›") }
        else Spacer(Modifier.width(12.dp))
    }
}

private fun PeriodSelection.Calendar.shifted(by: Int, oggi: LocalDate): PeriodSelection.Calendar =
    if (by > 0 && !canGoForward(oggi)) this else copy(offset = offset + by)

@Composable
private fun PannelloSaldo(
    filtro: FiltroConti,
    elenco: AccountsOverview,
    saldo: SelectedBalance,
    riepilogo: HomeSummary,
    simboli: Map<String, String>,
    onFiltro: (FiltroConti) -> Unit,
) {
    val simbolo = simboli[saldo.currency] ?: saldo.currency

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            TendinaConti(filtro = filtro, elenco = elenco, simboli = simboli, onFiltro = onFiltro)

            Spacer(Modifier.height(14.dp))
            Text("SALDO", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                importo(saldo.total, saldo.currency, simbolo),
                style = MaterialTheme.typography.headlineSmall,
                fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold,
                color = if (saldo.total < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
            if (saldo.isFiltered) {
                Text(
                    "${saldo.excluded} conti fuori dal saldo",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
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
    elenco: AccountsOverview,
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

            elenco.active.forEach { gruppo ->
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
private fun SelettoreSezione(sezione: SezioneHome, onCambia: (SezioneHome) -> Unit) {
    Text("VEDI", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                    maxLines = 1,
                    softWrap = false,
                )
            }
            Spacer(Modifier.height(2.dp))
        }
    }
}

// =============================================================================
//  Contenuto: elenco categorie con la torta
// =============================================================================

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
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (precedenteNome != null) {
            item { ConfrontoPeriodo(adesso = totale, prima = totalePrima, nomePrima = precedenteNome, entrate = entrate) }
        }

        if (fette.isEmpty()) {
            item { NienteQui(if (entrate) "Nessuna entrata in questo periodo" else "Nessuna spesa in questo periodo") }
        } else {
            item { GraficoTorta(fette, totale) }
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
private fun tintaFetta(fetta: CategorySlice, posizione: Int): Color =
    coloreDaHex(fetta.color) ?: coloreDaHex(COLORI[posizione % COLORI.size]) ?: MaterialTheme.colorScheme.primary

@Composable
private fun ConfrontoPeriodo(adesso: Long, prima: Long?, nomePrima: String, entrate: Boolean) {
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
private fun GraficoTorta(fette: List<CategorySlice>, totale: Long) {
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
private fun RigaCategoria(fetta: CategorySlice, posizione: Int, totale: Long, selezionata: Boolean, onClick: () -> Unit) {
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
private fun IconaTonda(icona: String?, tinta: Color, dimensione: Int = 30) {
    val glifo = glifoIcona(icona)
    Box(
        Modifier.size(dimensione.dp).clip(CircleShape).background(tinta.copy(alpha = if (glifo != null) 0.16f else 1f)),
        contentAlignment = Alignment.Center,
    ) {
        if (glifo != null) Text(glifo, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun NienteQui(testo: String) {
    Box(Modifier.fillMaxWidth().padding(vertical = 40.dp), Alignment.Center) {
        Text(testo, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// =============================================================================
//  Contenuto: dettaglio di una categoria, affiancato
// =============================================================================

@Composable
private fun DettaglioCategoriaPane(
    container: AppContainer,
    home: HomeRepository,
    categorie: CategoryService,
    categoria: CategorySlice,
    intervallo: DateRange,
    filtro: FiltroConti,
    revisione: Int,
    entrate: Boolean,
    periodoTesto: String,
    onChiudi: () -> Unit,
    onRicategorizzate: () -> Unit,
    onApriTransazione: (String) -> Unit,
) {
    val righe by produceState(
        initialValue = emptyList<TxnRow>(),
        categoria, intervallo, filtro, revisione,
    ) {
        withContext(Dispatchers.IO) {
            value = home.transactions(intervallo, categoria.categoryId, filtro.ids)
                .filter { if (entrate) it.amountBase > 0 else it.amountBase < 0 }
        }
    }
    var selezione by remember(categoria) { mutableStateOf(emptySet<String>()) }
    var scegliCategoria by remember(categoria) { mutableStateOf(false) }
    var transazioneDaEliminare by remember(categoria) { mutableStateOf<TxnRow?>(null) }
    var confermaEliminaBulk by remember(categoria) { mutableStateOf(false) }
    var esito by remember(categoria) { mutableStateOf<String?>(null) }

    if (scegliCategoria) {
        SelettoreCategoriaDialog(
            albero = categorie.tree(if (entrate) CategoryKind.INCOME else CategoryKind.EXPENSE, includeArchived = false),
            quanti = selezione.size,
            onChiudi = { scegliCategoria = false },
            onScegli = { nuova ->
                val daSpostare = righe.filter { it.txnId in selezione }.flatMap { it.lineIds }.toSet()
                val quante = categorie.recategorise(daSpostare, nuova.id)
                scegliCategoria = false
                selezione = emptySet()
                esito = "$quante " + (if (quante == 1) "movimento spostato" else "movimenti spostati") + " in " + nuova.name + "."
                onRicategorizzate()
            },
        )
    }

    transazioneDaEliminare?.let { t ->
        AlertDialog(
            onDismissRequest = { transazioneDaEliminare = null },
            title = { Text("Eliminare il movimento?") },
            text = { Text("Il movimento '${t.note?.takeIf { it.isNotBlank() } ?: "senza nota"}' verrà eliminato definitivamente.") },
            confirmButton = {
                TextButton(onClick = {
                    container.transactions.delete(t.txnId)
                    container.autoSync.segnala()
                    transazioneDaEliminare = null
                    onRicategorizzate()
                }) { Text("Elimina", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { transazioneDaEliminare = null }) { Text("Annulla") }
            },
        )
    }

    if (confermaEliminaBulk) {
        AlertDialog(
            onDismissRequest = { confermaEliminaBulk = false },
            title = { Text("Eliminare i movimenti selezionati?") },
            text = { Text("Verranno eliminati ${selezione.size} movimenti selezionati. L'operazione non si annulla.") },
            confirmButton = {
                TextButton(onClick = {
                    selezione.forEach { id -> container.transactions.delete(id) }
                    container.autoSync.segnala()
                    val quanti = selezione.size
                    selezione = emptySet()
                    confermaEliminaBulk = false
                    esito = "$quanti movimenti eliminati."
                    onRicategorizzate()
                }) { Text("Elimina tutti", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confermaEliminaBulk = false }) { Text("Annulla") }
            },
        )
    }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text(categoria.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        "$periodoTesto · ${movimenti(righe.size)} · ${importo(categoria.amount)}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = onChiudi) { Text("Chiudi") }
            }
            esito?.let {
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer).padding(12.dp)
                ) {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                }
            }
            if (selezione.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${selezione.size} selezionati", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { selezione = emptySet() }) { Text("Deseleziona") }
                        Button(onClick = { scegliCategoria = true }) { Text("Sposta in…") }
                        Button(
                            onClick = { confermaEliminaBulk = true },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        ) { Text("Elimina (${selezione.size})") }
                    }
                }
            }
        }

        val dataOggi = remember { oggi() }
        val perGiorno = remember(righe) {
            righe.groupBy { it.date }.toList().sortedByDescending { it.first }
        }

        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (righe.isEmpty()) {
                item { NienteQui("Nessun movimento") }
            } else {
                perGiorno.forEach { (giorno, righeGiorno) ->
                    val subtotaleGiorno = righeGiorno.sumOf { it.amountBase }
                    item(key = "hdr_${giorno}") {
                        Row(
                            Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                etichettaGiornoIntelligente(giorno, dataOggi),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            if (subtotaleGiorno != 0L) {
                                Text(
                                    importoConSegno(subtotaleGiorno),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (subtotaleGiorno > 0) Color(0xFF10B981) else Color(0xFFEF4444),
                                )
                            }
                        }
                    }
                    items(righeGiorno, key = { it.txnId }) { riga ->
                        RigaMovimento(
                            riga = riga,
                            scelta = riga.txnId in selezione,
                            onToggleScelta = {
                                selezione = if (riga.txnId in selezione) selezione - riga.txnId else selezione + riga.txnId
                            },
                            onApri = { onApriTransazione(riga.txnId) },
                            onElimina = { transazioneDaEliminare = riga },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RigaMovimento(
    riga: TxnRow,
    scelta: Boolean,
    onToggleScelta: () -> Unit,
    onApri: () -> Unit,
    onElimina: () -> Unit,
) {
    Card(
        Modifier.fillMaxWidth().clickable { onApri() },
        colors = CardDefaults.cardColors(
            containerColor = if (scelta) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        ),
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 10.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(
                checked = scelta,
                onCheckedChange = { onToggleScelta() },
            )
            Spacer(Modifier.width(8.dp))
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
                            ) {
                                Text(tag.name, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(importo(kotlin.math.abs(riga.amountBase)), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
                TextButton(onClick = onApri) { Text("Modifica") }
                TextButton(onClick = onElimina) { Text("Elimina", color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}

@Composable
internal fun SelettoreCategoriaDialog(
    albero: List<CategoryNode>,
    quanti: Int,
    titolo: String = if (quanti > 0) "Sposta in" else "Scegli categoria",
    onChiudi: () -> Unit,
    onScegli: (CategoryNode) -> Unit,
) {
    var cerca by remember { mutableStateOf("") }
    val alberoFiltrato = remember(albero, cerca) {
        if (cerca.isBlank()) albero
        else albero.mapNotNull { famiglia ->
            val figliaCorrispondenti = famiglia.children.filter { it.name.contains(cerca, ignoreCase = true) }
            val famigliaCorrisponde = famiglia.name.contains(cerca, ignoreCase = true)
            if (famigliaCorrisponde) {
                famiglia
            } else if (figliaCorrispondenti.isNotEmpty()) {
                famiglia.copy(children = figliaCorrispondenti)
            } else null
        }
    }

    Dialog(onDismissRequest = onChiudi) {
        Surface(Modifier.widthIn(min = 380.dp, max = 460.dp).heightIn(max = 580.dp), shape = RoundedCornerShape(12.dp)) {
            Column(Modifier.padding(20.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(titolo, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    TextButton(onClick = onChiudi) { Text("Chiudi") }
                }
                if (quanti > 0) {
                    Text(
                        "$quanti " + (if (quanti == 1) "movimento" else "movimenti") + " da spostare.",
                        Modifier.padding(bottom = 6.dp),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(4.dp))
                OutlinedTextField(
                    value = cerca,
                    onValueChange = { cerca = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Cerca categoria...", style = MaterialTheme.typography.bodyMedium) },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    trailingIcon = if (cerca.isNotEmpty()) {
                        {
                            IconButton(onClick = { cerca = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Cancella", modifier = Modifier.size(18.dp))
                            }
                        }
                    } else null,
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(alberoFiltrato, key = { it.id }) { famiglia ->
                        val tinta = coloreDaHex(famiglia.color) ?: MaterialTheme.colorScheme.primary
                        Column {
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { onScegli(famiglia) }
                                    .padding(vertical = 10.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                IconaTonda(famiglia.icon, tinta)
                                Spacer(Modifier.width(12.dp))
                                Text(famiglia.name, fontWeight = FontWeight.Medium)
                            }
                            famiglia.children.forEach { figlia ->
                                Row(
                                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { onScegli(figlia) }
                                        .padding(start = 30.dp, top = 8.dp, bottom = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    IconaTonda(figlia.icon ?: famiglia.icon, tinta, dimensione = 24)
                                    Spacer(Modifier.width(10.dp))
                                    Text(figlia.name, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    if (alberoFiltrato.isEmpty()) {
                        item {
                            Text(
                                "Nessuna categoria trovata",
                                Modifier.padding(24.dp).fillMaxWidth(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

// =============================================================================
//  Contenuto: giroconti
// =============================================================================

@Composable
private fun ListaGiroconti(giroconti: List<TransferRow>, onApriTransazione: (String) -> Unit) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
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
            items(giroconti, key = { it.txnId }) { g -> RigaGiroconto(g, onApri = { onApriTransazione(g.txnId) }) }
        }
    }
}

@Composable
private fun RigaGiroconto(g: TransferRow, onApri: () -> Unit) {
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

// =============================================================================
//  Contenuto: patrimonio
// =============================================================================

@Composable
private fun PannelloPatrimonio(
    elenco: AccountsOverview,
    andamento: List<PatrimonioPunto>,
    simbolo: String,
    filtroAttivo: Boolean,
) {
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
                    "Questi due contano tutti i conti: il filtro qui sopra vale per le spese e le entrate, non per quanto si ha.",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (elenco.foreignHoldings.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Text(
                    "VALUTE ESTERE (CONVERTITE CON TASSI BCE)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                )
                Spacer(Modifier.height(6.dp))
                elenco.foreignHoldings.forEach { holding ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(
                                holding.currency,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                            )
                            val rate = holding.rateToBase
                            if (rate != null) {
                                val roundedRate = kotlin.math.round(rate * 10000.0) / 10000.0
                                Text(
                                    "1 ${holding.currency} ≈ $roundedRate ${elenco.baseCurrency}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                importo(holding.nativeTotal, holding.currency, holding.currency),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                softWrap = false,
                            )
                            val converted = holding.convertedBaseTotal
                            if (converted != null) {
                                Text(
                                    "≈ " + importo(converted, elenco.baseCurrency, simbolo),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tintaLiquidita,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 1,
                                    softWrap = false,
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
                    maxLines = 1, softWrap = false,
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
private fun GraficoAndamento(punti: List<PatrimonioPunto>, tintaPatrimonio: Color, tintaLiquidita: Color, simbolo: String) {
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
            val strada = androidx.compose.ui.graphics.Path()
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
