package it.mybudget.android

import it.mybudget.ui.*

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import it.mybudget.core.account.AccountDraft
import it.mybudget.core.account.AccountGroup
import it.mybudget.core.account.AccountResult
import it.mybudget.core.account.AccountService
import it.mybudget.core.account.AccountView
import it.mybudget.core.account.AccountsOverview
import it.mybudget.core.account.AdjustmentResult
import it.mybudget.core.account.OpeningBalance
import it.mybudget.core.home.oggi
import it.mybudget.core.model.Money
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate

/** I conti con i saldi, e il simbolo di ogni valuta. */
class DatiConti(versione: Flow<Long>, private val conti: AccountService) :
    DatiSemplici<DatiConti.Stato>(
        versione,
        Stato(AccountsOverview(emptyList(), emptyList(), emptyList(), "EUR", 0, 0, emptyList(), emptyList()), emptyMap()),
    ) {
    data class Stato(val elenco: AccountsOverview, val simboli: Map<String, String>)

    override fun carica() = Stato(
        conti.overview(),
        conti.currencies().associate { it.code to (it.symbol ?: it.code) },
    )
}

/**
 * I conti: elenco, saldi e la schermata del singolo conto.
 */
@Composable
fun SchermataConti(
    conti: AccountService,
    onModificato: () -> Unit,
) {
    // Sale da sola a ogni scrittura nel database (vedi Modifiche).
    val revisione = LocalVersioneDb.current
    var apertoId by remember { mutableStateOf<String?>(null) }
    var nuovoConto by remember { mutableStateOf(false) }

    val dati = datiSchermata(DatiConti::class.java) { DatiConti(it, conti) }
    val stato by dati.osserva()
    val elenco = stato.elenco
    val simboli = stato.simboli

    var ordine by remember(elenco) {
        mutableStateOf(elenco.active.associate { it.typeId to it.accounts.map { c -> c.id } })
    }
    val gruppoDi = remember(ordine) {
        ordine.flatMap { (tipo, ids) -> ids.map { it to tipo } }.toMap()
    }
    val lista = rememberLazyListState()
    val riordino = rememberRiordino(
        lista = lista,
        chiaveValida = { it is String && it in gruppoDi },
        onSposta = { da, a ->
            val tipo = gruppoDi[da]
            if (tipo == null || tipo != gruppoDi[a]) false
            else {
                val dentro = ordine[tipo].orEmpty().toMutableList()
                val partenza = dentro.indexOf(da)
                val arrivo = dentro.indexOf(a)
                if (partenza < 0 || arrivo < 0) false
                else {
                    dentro.add(arrivo, dentro.removeAt(partenza))
                    ordine = ordine + (tipo to dentro)
                    true
                }
            }
        },
        onFinito = { chiave ->
            gruppoDi[chiave]?.let { tipo -> conti.reorder(ordine[tipo].orEmpty()) }
        },
    )

    fun aggiornato() {
        onModificato()
    }

    if (nuovoConto) {
        SchedaConto(
            conto = null,
            conti = conti,
            simboli = simboli,
            onSalvato = { nuovoConto = false; aggiornato() },
            onIndietro = { nuovoConto = false },
        )
        return
    }

    val idAperto = apertoId
    if (idAperto != null) {
        val aperto = remember(idAperto, revisione) { conti.view(idAperto) }
        if (aperto != null) {
            SchedaConto(
                conto = aperto,
                conti = conti,
                simboli = simboli,
                onSalvato = { aggiornato() },
                onIndietro = { apertoId = null },
            )
            return
        }
    }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(
                onClick = { nuovoConto = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Nuovo conto", Modifier.size(28.dp))
            }
        },
    ) { padding ->
      Column(Modifier.fillMaxSize()) {
        BarraSuperiore(titolo = SezioneMenu.CONTI.titolo)
        LazyColumn(
            Modifier.fillMaxSize().trascinaPerRiordinare(riordino),
            state = lista,
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = 8.dp, bottom = padding.calculateBottomPadding() + 96.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { Patrimonio(elenco, simboli) }

            if (elenco.active.any { it.accounts.size > 1 }) {
                item {
                    Text(
                        "Tieni premuto un conto per spostarlo dentro il suo gruppo.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (elenco.needingOpeningBalance.isNotEmpty()) {
                item { AvvisoSaldiIniziali(elenco.needingOpeningBalance, onApri = { apertoId = it }) }
            }

            if (elenco.isEmpty) {
                item {
                    Box(Modifier.fillMaxWidth().padding(vertical = 40.dp), Alignment.Center) {
                        Text(
                            "Nessun conto. Il + qui sotto ne crea uno.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            elenco.active.forEach { gruppo ->
                item(key = "tipo-${gruppo.typeId}") {
                    IntestazioneGruppo(gruppo, simboli, elenco.baseCurrency)
                }
                val disposti = ordine[gruppo.typeId].orEmpty()
                    .mapNotNull { id -> gruppo.accounts.firstOrNull { it.id == id } }
                items(disposti, key = { it.id }) { conto ->
                    RigaConto(
                        conto = conto,
                        simboli = simboli,
                        scostamento = riordino.scostamento(conto.id),
                        inMovimento = riordino.inMovimento == conto.id,
                        onClick = { apertoId = conto.id },
                    )
                }
            }

            sezioneRichiudibile(
                titolo = "Conti chiusi",
                conti = elenco.closed,
                simboli = simboli,
                onApri = { apertoId = it },
            )
            sezioneRichiudibile(
                titolo = "Buoni e crediti esauriti",
                conti = elenco.exhausted,
                simboli = simboli,
                onApri = { apertoId = it },
            )
        }
      }
    }
}

/**
 * Le due sezioni in fondo esistono ma non devono ingombrare: sono conti che
 * non si toccano piu', e a schermo aperto ruberebbero il posto a quelli veri.
 */
private fun LazyListScope.sezioneRichiudibile(
    titolo: String,
    conti: List<AccountView>,
    simboli: Map<String, String>,
    onApri: (String) -> Unit,
) {
    if (conti.isEmpty()) return
    item(key = "sezione-$titolo") {
        var aperta by remember { mutableStateOf(false) }
        Column {
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth().clickable { aperta = !aperta }.padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "$titolo (${conti.size})",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(if (aperta) "▾" else "▸", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (aperta) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    conti.forEach { conto ->
                        RigaConto(conto, simboli, onClick = { onApri(conto.id) })
                    }
                }
            }
        }
    }
}

/** Liquidita' e patrimonio netto: due domande diverse, due numeri diversi. */
@Composable
private fun Patrimonio(elenco: AccountsOverview, simboli: Map<String, String>) {
    val simbolo = simboli[elenco.baseCurrency] ?: elenco.baseCurrency
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp)) {
            Row(Modifier.fillMaxWidth()) {
                VoceTotale(
                    "Liquidità disponibile", elenco.liquidity, elenco.baseCurrency, simbolo,
                    Modifier.weight(1f),
                )
                Box(
                    Modifier.width(1.dp).height(46.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant)
                )
                VoceTotale(
                    "Patrimonio netto", elenco.netWorth, elenco.baseCurrency, simbolo,
                    Modifier.weight(1f),
                )
            }
            if (elenco.foreignHoldings.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    "Valute estere incluse: " +
                        elenco.foreignHoldings.joinToString(" · ") { h ->
                            val cvt = h.convertedBaseTotal
                            "${importo(h.nativeTotal, h.currency, h.currency)} (${h.currency})" +
                                if (cvt != null) " ≈ ${importo(cvt, elenco.baseCurrency, simbolo)}" else ""
                        },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (elenco.outsideBaseCurrency.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "Esclusi dai totali (manca tasso): " +
                        elenco.outsideBaseCurrency.joinToString(", ") { "${it.name} (${it.currency})" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun VoceTotale(
    etichetta: String,
    valore: Long,
    valuta: String,
    simbolo: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier.padding(horizontal = 4.dp)) {
        Text(
            etichetta.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            importo(valore, valuta, simbolo),
            style = MaterialTheme.typography.titleLarge,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            color = if (valore < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        )
    }
}

/**
 * Quali conti partono ancora da zero. E' l'avviso che porta a sistemare i venti
 * conti importati, che senza saldo iniziale mostrano numeri sbagliati.
 */
@Composable
private fun AvvisoSaldiIniziali(conti: List<AccountView>, onApri: (String) -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
        ),
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(
                if (conti.size == 1) "Un conto non ha ancora un saldo iniziale"
                else "${conti.size} conti non hanno ancora un saldo iniziale",
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
            )
            Text(
                "Partono da zero, quindi il saldo che vedi è solo la somma dei movimenti.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
            )
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                conti.forEach { conto ->
                    AssistChip(onClick = { onApri(conto.id) }, label = { Text(conto.name) })
                }
            }
        }
    }
}

@Composable
private fun IntestazioneGruppo(
    gruppo: AccountGroup,
    simboli: Map<String, String>,
    valutaBase: String,
) {
    // I conti di un gruppo possono essere in valute diverse: il totale del
    // gruppo si scrive solo quando parlano tutti la stessa lingua.
    val valute = gruppo.accounts.map { it.currency }.distinct()
    Row(
        Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            gruppo.typeName.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (valute.size == 1) {
            Text(
                importo(gruppo.total, valute.single(), simboli[valute.single()] ?: valute.single()),
                style = MaterialTheme.typography.labelMedium,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * @param scostamento di quanto seguire il dito mentre la si trascina.
 * @param inMovimento sollevata dalle altre: senza un'ombra, trascinare sembra
 *   che la schermata si sia rotta invece che rispondere.
 */
@Composable
private fun RigaConto(
    conto: AccountView,
    simboli: Map<String, String>,
    scostamento: Float = 0f,
    inMovimento: Boolean = false,
    onClick: () -> Unit,
) {
    val tinta = coloreDaHex(conto.color) ?: MaterialTheme.colorScheme.primary
    Card(
        Modifier.fillMaxWidth()
            .zIndex(if (inMovimento) 1f else 0f)
            .graphicsLayer { translationY = scostamento }
            .clickable(onClick = onClick),
        elevation = CardDefaults.cardElevation(
            defaultElevation = if (inMovimento) 8.dp else 0.dp,
        ),
    ) {
        Row(
            Modifier.padding(14.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                PallinoConto(conto.icon, tinta)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(conto.name, fontWeight = FontWeight.Medium)
                    Text(
                        buildList {
                            add("${conto.movements} mov.")
                            if (!conto.countsLiquidity) add("non spendibile")
                            if (conto.needsOpeningBalance) add("saldo iniziale da decidere")
                            if (conto.belowThreshold) add("sotto soglia")
                        }.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (conto.needsOpeningBalance || conto.belowThreshold)
                            MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                importo(conto.balance, conto.currency, simboli[conto.currency] ?: conto.currency),
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                color = if (conto.balance < 0) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

// =============================================================================
//  La scheda di un conto
// =============================================================================


/**
 * Il singolo conto: i campi del modulo in alto, le decisioni con una data in
 * fondo. Il saldo iniziale, l'archiviazione e la chiusura stanno separate dal
 * resto perche' non sono campi da compilare ma cose che si fanno.
 */
@Composable
private fun SchedaConto(
    conto: AccountView?,
    conti: AccountService,
    simboli: Map<String, String>,
    onSalvato: () -> Unit,
    onIndietro: () -> Unit,
) {
    val tipi = remember(conto) { conti.types() }
    val valute = remember(conto) { conti.currencies() }

    var nome by remember(conto) { mutableStateOf(conto?.name.orEmpty()) }
    var tipoId by remember(conto, tipi) {
        val initialId = conto?.typeId ?: tipi.firstOrNull()?.id.orEmpty()
        mutableStateOf(initialId)
    }
    if (tipoId.isBlank() && tipi.isNotEmpty()) {
        tipoId = tipi.first().id
    }
    var valuta by remember(conto) { mutableStateOf(conto?.currency ?: "EUR") }
    var colore by remember(conto) { mutableStateOf(conto?.color) }
    var icona by remember(conto) { mutableStateOf(conto?.icon) }
    var note by remember(conto) { mutableStateOf(conto?.notes.orEmpty()) }
    var soglia by remember(conto) {
        val gia = if (conto?.lowBalanceAlert != null) {
            Money(conto.lowBalanceAlert!!, conto.currency).format()
        } else ""
        mutableStateOf(gia)
    }

    // Le due spunte: nulle finche' nessuno le tocca, cosi' seguono il tipo.
    var liquidita by remember(conto) { mutableStateOf(conto?.countsLiquidity) }
    var patrimonio by remember(conto) { mutableStateOf(conto?.countsNetWorth) }
    val proposte = remember(tipoId) { conti.defaultsFor(tipoId) }

    var apertura by remember(conto) { mutableStateOf<OpeningBalance>(OpeningBalance.Undecided) }
    var problemi by remember { mutableStateOf<List<String>>(emptyList()) }
    var messaggio by remember { mutableStateOf<String?>(null) }
    var dialogoApertura by remember { mutableStateOf(false) }
    var dialogoRettifica by remember { mutableStateOf(false) }
    var confermaUscita by remember { mutableStateOf(false) }
    var selettoreValuta by remember { mutableStateOf(false) }

    val simbolo = simboli[valuta] ?: valuta

    val sogliaIniziale = conto?.lowBalanceAlert?.let { Money(it, conto.currency).format() }.orEmpty()
    val modificato = nome != conto?.name.orEmpty() || tipoId != (conto?.typeId ?: tipi.firstOrNull()?.id.orEmpty()) ||
        valuta != (conto?.currency ?: "EUR") || colore != conto?.color || icona != conto?.icon ||
        note != conto?.notes.orEmpty() || liquidita != conto?.countsLiquidity || patrimonio != conto?.countsNetWorth ||
        apertura != OpeningBalance.Undecided || soglia != sogliaIniziale
    fun indietroVerificando() { if (modificato) confermaUscita = true else onIndietro() }

    BackHandler(enabled = true) {
        when {
            dialogoApertura -> dialogoApertura = false
            dialogoRettifica -> dialogoRettifica = false
            selettoreValuta -> selettoreValuta = false
            else -> indietroVerificando()
        }
    }
    if (confermaUscita) {
        DialogoConfermaUscita(onScarta = { confermaUscita = false; onIndietro() }, onAnnulla = { confermaUscita = false })
    }

    if (selettoreValuta) {
        SelettoreValuta(
            valute = valute,
            selezionata = valuta,
            onScegli = { valuta = it; selettoreValuta = false },
            onChiudi = { selettoreValuta = false },
        )
        return
    }

    fun modulo() = AccountDraft(
        id = conto?.id,
        name = nome,
        typeId = tipoId,
        currency = valuta,
        countsLiquidity = liquidita,
        countsNetWorth = patrimonio,
        lowBalanceAlert = if (soglia.isBlank()) null else leggiImporto(soglia, valuta),
        color = colore,
        icon = icona,
        notes = note.ifBlank { null },
    )

    fun salva() {
        if (soglia.isNotBlank() && leggiImporto(soglia, valuta) == null) {
            problemi = listOf("La soglia di avviso non è un importo: $soglia")
            return
        }
        val esito = if (conto == null) conti.create(modulo(), apertura) else conti.update(modulo())
        when (esito) {
            is AccountResult.Saved -> { onSalvato(); onIndietro() }
            is AccountResult.Invalid -> problemi = esito.problems
        }
    }

    if (dialogoApertura) {
        DialogoSaldoIniziale(
            conto = conto,
            valuta = valuta,
            simbolo = simbolo,
            onAnnulla = { dialogoApertura = false },
            onScelto = { scelta ->
                dialogoApertura = false
                if (conto == null) {
                    // Il conto non esiste ancora: la scelta viaggia col modulo.
                    apertura = scelta
                } else when (val esito = conti.setOpening(conto.id, scelta)) {
                    is AccountResult.Saved -> { problemi = emptyList(); onSalvato() }
                    is AccountResult.Invalid -> problemi = esito.problems
                }
            },
        )
    }

    if (dialogoRettifica && conto != null) {
        DialogoRettifica(
            conto = conto,
            simbolo = simbolo,
            onAnnulla = { dialogoRettifica = false },
            onContato = { contato ->
                dialogoRettifica = false
                when (val esito = conti.adjustCash(conto.id, contato)) {
                    is AdjustmentResult.Recorded -> {
                        messaggio = "Registrata una rettifica di " +
                            importoConSegno(esito.difference, conto.currency, simbolo) + "."
                        onSalvato()
                    }
                    AdjustmentResult.AlreadyMatching ->
                        messaggio = "Il conto tornava già: non c'era niente da correggere."
                    is AdjustmentResult.Invalid -> problemi = esito.problems
                }
            },
        )
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Spacer(Modifier.height(16.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = { indietroVerificando() }) { Text("Annulla") }
                Text(
                    if (conto == null) "Nuovo conto" else "Conto",
                    fontWeight = FontWeight.SemiBold,
                )
                TextButton(onClick = { salva() }) { Text("Salva") }
            }
        }

        // --- il saldo, la cosa che si viene a guardare ---
        if (conto != null) {
            item { SaldoDelConto(conto, simbolo) }
        }

        item {
            OutlinedTextField(
                value = nome,
                onValueChange = { nome = it },
                label = { Text("Nome") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            )
        }

        item {
            Etichetta("Tipologia di conto")
            if (tipi.isEmpty()) {
                Text(
                    "Caricamento tipologie...",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    tipi.forEach { tipo ->
                        val glifo = glifoIcona(tipo.icon)
                        FilterChip(
                            selected = tipo.id == tipoId,
                            onClick = {
                                tipoId = tipo.id
                                // Cambiando tipo le spunte tornano a seguirlo, a
                                // meno che non siano gia' state decise a mano.
                                if (conto == null) { liquidita = null; patrimonio = null }
                            },
                            label = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (glifo != null) {
                                        Text(glifo)
                                        Spacer(Modifier.width(6.dp))
                                    }
                                    Text(tipo.name)
                                }
                            },
                        )
                    }
                }
            }
        }

        item {
            Etichetta("Valuta")
            val scelta = valute.firstOrNull { it.code == valuta }
            Card(Modifier.fillMaxWidth().clickable { selettoreValuta = true }) {
                Row(
                    Modifier.padding(14.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${valuta}${scelta?.symbol?.let { " $it" }.orEmpty()}", fontWeight = FontWeight.Medium)
                    Text("Cambia", color = MaterialTheme.colorScheme.primary)
                }
            }
        }

        item {
            Etichetta("Colore")
            TavolozzaColori(colore) { colore = it }
        }

        item {
            Etichetta("Icona")
            SelettoreIcone(ICONE_CONTO, icona) { icona = it }
        }

        item {
            SpuntaConNota(
                titolo = "Conta nella liquidità disponibile",
                nota = "I soldi che puoi spendere adesso.",
                valore = liquidita ?: proposte.liquidity,
                onCambia = { liquidita = it },
            )
            SpuntaConNota(
                titolo = "Conta nel patrimonio netto",
                nota = "Quello che è tuo, anche se non è spendibile subito.",
                valore = patrimonio ?: proposte.netWorth,
                onCambia = { patrimonio = it },
            )
        }

        item {
            OutlinedTextField(
                value = soglia,
                onValueChange = { soglia = it },
                label = { Text("Avvisami sotto ($simbolo)") },
                supportingText = { Text("Vuoto: nessun avviso.") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Decimal,
                    imeAction = ImeAction.Next,
                ),
            )
        }

        item {
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("Note") },
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            )
        }

        // --- saldo iniziale ---
        item {
            Spacer(Modifier.height(6.dp))
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Text("Saldo iniziale", fontWeight = FontWeight.Medium)
                    Text(
                        descriviApertura(conto, apertura, valuta, simbolo),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    TextButton(onClick = { dialogoApertura = true }) {
                        Text(if (conto == null) "Scegli da dove parte" else "Cambia")
                    }
                }
            }
        }

        // --- azioni che hanno senso solo su un conto che esiste ---
        if (conto != null) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp)) {
                        Text("Ho contato", fontWeight = FontWeight.Medium)
                        Text(
                            "Scrive la differenza come rettifica di cassa, senza toccare lo storico.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(6.dp))
                        TextButton(onClick = { dialogoRettifica = true }) { Text("Conta il conto") }
                    }
                }
            }

            item {
                var archiviato by remember(conto) { mutableStateOf(conto.archived) }
                var chiuso by remember(conto) { mutableStateOf(conto.closed) }
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(4.dp)) {
                        SpuntaConNota(
                            titolo = "Archiviato",
                            nota = "Fuori dalle liste di inserimento. Il saldo continua a contare.",
                            valore = archiviato,
                            onCambia = { archiviato = it; conti.setArchived(conto.id, it); onSalvato() },
                        )
                        HorizontalDivider(Modifier.padding(horizontal = 12.dp))
                        SpuntaConNota(
                            titolo = "Chiuso",
                            nota = "Conto chiuso: esce dalla liquidità e dal patrimonio. Si può riaprire.",
                            valore = chiuso,
                            onCambia = { chiuso = it; conti.setClosed(conto.id, it); onSalvato() },
                        )
                    }
                }
            }
        }

        messaggio?.let { testo ->
            item {
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer).padding(12.dp)
                ) {
                    Text(
                        testo,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
        }

        if (problemi.isNotEmpty()) {
            item {
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.errorContainer).padding(12.dp)
                ) {
                    Text(
                        problemi.joinToString("\n"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
        }

        item {
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { salva() },
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) {
                Text(if (conto == null) "Crea il conto" else "Salva modifiche")
            }
        }
    }
}

@Composable
private fun SaldoDelConto(conto: AccountView, simbolo: String) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp)) {
            Text(
                "SALDO ATTUALE",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                importo(conto.balance, conto.currency, simbolo),
                style = MaterialTheme.typography.headlineMedium,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                color = if (conto.balance < 0) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "${movimenti(conto.movements)} · ${conto.typeName}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DialogoSaldoIniziale(
    conto: AccountView?,
    valuta: String,
    simbolo: String,
    onAnnulla: () -> Unit,
    onScelto: (OpeningBalance) -> Unit,
) {
    var modo by remember { mutableStateOf(0) }
    var testoImporto by remember { mutableStateOf("") }
    var testoData by remember {
        val proposta = when {
            // Sui conti importati opening_date non e' mai stata scelta e vale
            // zero: proporre il primo gennaio 1970 sarebbe solo un intralcio.
            conto == null -> oggi()
            conto.needsOpeningBalance -> conto.latestValidOpeningDate ?: oggi()
            else -> conto.openingDate
        }
        mutableStateOf(dataDigitata(proposta))
    }
    var errore by remember { mutableStateOf<String?>(null) }

    fun conferma() {
        when (modo) {
            0 -> {
                val valore = leggiImporto(testoImporto, valuta)
                val data = leggiData(testoData)
                when {
                    valore == null -> errore = "Scrivi quanto c'era, per esempio 1.250,00"
                    data == null -> errore = "La data va scritta come 01/01/2021"
                    else -> onScelto(OpeningBalance.Declared(valore, data))
                }
            }
            1 -> {
                val valore = leggiImporto(testoImporto, valuta)
                if (valore == null) errore = "Scrivi quanto c'è adesso, per esempio 84,25"
                else onScelto(OpeningBalance.FromCurrent(valore))
            }
            else -> onScelto(OpeningBalance.Undecided)
        }
    }

    AlertDialog(
        onDismissRequest = onAnnulla,
        title = { Text("Da dove parte il conto") },
        text = {
            Column {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf("So quanto c'era", "So quanto c'è adesso", "Non adesso")
                        .forEachIndexed { indice, etichetta ->
                            FilterChip(
                                selected = modo == indice,
                                onClick = { modo = indice; errore = null },
                                label = { Text(etichetta) },
                            )
                        }
                }
                Spacer(Modifier.height(12.dp))

                when (modo) {
                    0 -> {
                        Text(
                            buildString {
                                append("Il saldo del conto alla sua data di partenza, prima di ogni movimento.")
                                conto?.latestValidOpeningDate?.let {
                                    append(" Il primo movimento è del ${dataEstesa(it)}, ")
                                    append("quindi la data non può essere più avanti.")
                                }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = testoImporto,
                            onValueChange = { testoImporto = it; errore = null },
                            label = { Text("Saldo iniziale ($simbolo)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = testoData,
                            onValueChange = { testoData = it; errore = null },
                            label = { Text("A partire dal") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        )
                    }

                    1 -> {
                        Text(
                            "Dimmi quanto c'è sul conto oggi: il saldo iniziale lo calcolo io " +
                                "percorrendo lo storico all'indietro.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = testoImporto,
                            onValueChange = { testoImporto = it; errore = null },
                            label = { Text("Saldo di oggi ($simbolo)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        )
                        if (conto != null) {
                            val previsto = leggiImporto(testoImporto, valuta)
                                ?.minus(conto.balance - conto.openingBalance)
                            if (previsto != null) {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    "Saldo iniziale che ne viene: ${importo(previsto, valuta, simbolo)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    else -> Text(
                        "Il conto resta a zero e lo ritrovi nell'elenco di quelli da sistemare. " +
                            "I movimenti sono giusti lo stesso, è solo il totale che non torna.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                errore?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = { TextButton(onClick = { conferma() }) { Text("Conferma") } },
        dismissButton = { TextButton(onClick = onAnnulla) { Text("Annulla") } },
    )
}

/**
 * Il riconteggio dei contanti. Nello storico compare sette volte scritto a mano
 * in tre modi diversi: qui diventa un'azione sola.
 */
@Composable
private fun DialogoRettifica(
    conto: AccountView,
    simbolo: String,
    onAnnulla: () -> Unit,
    onContato: (Long) -> Unit,
) {
    var testo by remember { mutableStateOf("") }
    var errore by remember { mutableStateOf<String?>(null) }
    val contato = leggiImporto(testo, conto.currency)

    AlertDialog(
        onDismissRequest = onAnnulla,
        title = { Text("Ho contato") },
        text = {
            Column {
                Text(
                    "Il conto dice ${importo(conto.balance, conto.currency, simbolo)}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = testo,
                    onValueChange = { testo = it; errore = null },
                    label = { Text("Quanto c'è davvero ($simbolo)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                if (contato != null) {
                    val differenza = contato - conto.balance
                    Spacer(Modifier.height(10.dp))
                    Text(
                        if (differenza == 0L) "Torna: non verrà scritto niente."
                        else "Verrà registrata una rettifica di " +
                            importoConSegno(differenza, conto.currency, simbolo) + ".",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (differenza < 0) MaterialTheme.colorScheme.error else verde(),
                    )
                }
                errore?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (contato == null) errore = "Scrivi quanto hai contato, per esempio 70,00"
                else onContato(contato)
            }) { Text("Registra") }
        },
        dismissButton = { TextButton(onClick = onAnnulla) { Text("Annulla") } },
    )
}

private fun descriviApertura(
    conto: AccountView?,
    scelta: OpeningBalance,
    valuta: String,
    simbolo: String,
): String = when {
    conto == null -> when (scelta) {
        is OpeningBalance.Declared ->
            "${importo(scelta.amount, valuta, simbolo)} dal ${dataEstesa(scelta.date)}"
        is OpeningBalance.FromCurrent ->
            "Calcolato da ${importo(scelta.balanceToday, valuta, simbolo)} di oggi"
        OpeningBalance.Undecided -> "Non ancora deciso: il conto parte da zero."
    }

    conto.needsOpeningBalance ->
        "Non ancora deciso: il conto parte da zero, quindi il saldo è solo la somma dei movimenti."

    else -> "${importo(conto.openingBalance, valuta, simbolo)} dal ${dataEstesa(conto.openingDate)}"
}
