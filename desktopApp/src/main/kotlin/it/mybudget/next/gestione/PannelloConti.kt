package it.mybudget.next.gestione

import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.mybudget.core.account.AccountDraft
import it.mybudget.core.account.AccountView
import it.mybudget.core.account.OpeningBalance
import it.mybudget.core.home.oggi
import it.mybudget.core.txn.valutaEspressione
import it.mybudget.next.Contenitore
import it.mybudget.next.ui.DialogoConfermaUscita
import it.mybudget.ui.ICONE_CONTO
import it.mybudget.next.ui.SelettoreValuta
import it.mybudget.ui.coloreDaHex
import it.mybudget.ui.dataDigitata
import it.mybudget.ui.dataEstesa
import it.mybudget.ui.glifoIcona
import it.mybudget.ui.importo
import it.mybudget.ui.importoConSegno
import it.mybudget.ui.leggiData
import it.mybudget.ui.leggiImporto
import it.mybudget.ui.verde
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Un dialogo di conto aperto: uno nuovo, o uno esistente. */
private sealed interface ContoAperto {
    data object Nuovo : ContoAperto
    data class Esistente(val conto: AccountView) : ContoAperto
}

@Composable
fun PannelloConti(c: Contenitore, dati: DatiGestione, operazioni: OperazioniGestione) {
    // I conti vengono dalla fotografia del registro: nessuna lettura qui, e
    // dopo ogni scrittura si aggiornano da soli.
    val snapshot by c.store.snapshot.collectAsState()
    val panoramica = snapshot.panoramica
    val scope = rememberCoroutineScope()
    var aperto by remember { mutableStateOf<ContoAperto?>(null) }

    suspend fun <T> scrivi(blocco: () -> T): T = withContext(Dispatchers.IO) { blocco() }.also { c.store.invalida() }

    val base = panoramica?.baseCurrency ?: "EUR"

    aperto?.let { qual ->
        val esistente = (qual as? ContoAperto.Esistente)?.conto
        DialogoConto(
            conto = esistente, dati = dati, valutaIniziale = base,
            onChiudi = { aperto = null },
            onSalva = { draft, apertura ->
                val problemi = scrivi { operazioni.salvaConto(draft, apertura, esistente) }
                if (problemi.isEmpty()) aperto = null
                problemi
            },
            onImpostaApertura = esistente?.let { e -> { scelta: OpeningBalance -> scrivi { operazioni.impostaApertura(e.id, scelta) } } },
            onArchivia = esistente?.let { e -> { scope.launch { scrivi { operazioni.archivia(e) }; aperto = null } } },
            onChiudiConto = esistente?.let { e -> { scope.launch { scrivi { operazioni.chiudi(e) }; aperto = null } } },
            onRettifica = esistente?.let { e ->
                { contato: Long -> scope.launch { scrivi { operazioni.rettifica(e.id, contato) }; aperto = null } }
            },
        )
    }

    var selezionato by remember { mutableStateOf<String?>(null) }
    var chiusiAperti by remember { mutableStateOf(false) }
    var archiviatiAperti by remember { mutableStateOf(false) }

    // L'ordine dei conti dentro un gruppo: come su Android, ma con due frecce
    // invece del trascinamento. Il core vuole il gruppo intero rinumerato.
    fun sposta(idsDelGruppo: List<String>, indice: Int, verso: Int) {
        val arrivo = indice + verso
        if (arrivo !in idsDelGruppo.indices) return
        val nuovoOrdine = idsDelGruppo.toMutableList().also { it.add(arrivo, it.removeAt(indice)) }
        scope.launch { scrivi { operazioni.riordina(nuovoOrdine) } }
    }

    ElencoConDettaglio(elenco = { largo ->
    // Con il dettaglio accanto un clic sceglie il conto; senza, apre il dialogo.
    fun apri(conto: AccountView) { if (largo) selezionato = conto.id else aperto = ContoAperto.Esistente(conto) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
            Row(Modifier.fillMaxWidth().widthIn(max = 720.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (panoramica == null) "Carico i conti…"
                    else "Liquidità ${importo(panoramica.liquidity, base, base)} · Patrimonio ${importo(panoramica.netWorth, base, base)}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(onClick = { aperto = ContoAperto.Nuovo }) { Text("+ Nuovo conto") }
            }
            Spacer(Modifier.height(12.dp))
        }

        // I conti di cui non si sa da dove partono: il saldo non torna finché non lo si dice.
        if (panoramica != null && panoramica.needingOpeningBalance.isNotEmpty()) {
            val daFissare = panoramica.needingOpeningBalance
            item(key = "avviso_saldi") {
                Card(Modifier.fillMaxWidth().widthIn(max = 720.dp).clickable { aperto = ContoAperto.Esistente(daFissare.first()) }) {
                    Column(Modifier.padding(14.dp)) {
                        Text(
                            if (daFissare.size == 1) "1 conto ha il saldo iniziale da fissare" else "${daFissare.size} conti hanno il saldo iniziale da fissare",
                            fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.error,
                        )
                        Text(
                            daFissare.joinToString(", ") { it.name } + ". Finché non si dice da dove parte, il saldo è solo la somma dei movimenti. Tocca per sistemare il primo.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        if (panoramica != null && panoramica.isEmpty) {
            item(key = "vuoto") {
                Box(Modifier.fillMaxWidth().widthIn(max = 720.dp).padding(vertical = 40.dp), Alignment.Center) {
                    Text("Nessun conto. Il pulsante in alto ne crea uno.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        panoramica?.active?.forEach { gruppo ->
            val ids = gruppo.accounts.map { it.id }
            item(key = "g_${gruppo.typeId}") {
                Row(
                    Modifier.fillMaxWidth().widthIn(max = 720.dp).padding(top = 8.dp, bottom = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(gruppo.typeName.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    // Il totale del gruppo solo quando tutti i conti sono nella stessa valuta: sommare euro e dollari non vuol dire niente.
                    if (gruppo.accounts.all { it.currency == base }) {
                        Text(importo(gruppo.total, base, base), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            itemsIndexed(gruppo.accounts, key = { _, conto -> conto.id }) { i, conto ->
                RigaConto(
                    conto, dati,
                    onSu = if (i > 0) ({ sposta(ids, i, -1) }) else null,
                    onGiu = if (i < ids.lastIndex) ({ sposta(ids, i, 1) }) else null,
                    selezionato = largo && conto.id == (selezionato ?: panoramica.active.firstOrNull()?.accounts?.firstOrNull()?.id),
                ) { apri(conto) }
            }
        }

        if (panoramica != null && panoramica.closed.isNotEmpty()) {
            item(key = "chiusi") { IntestazioneRichiudibile("Conti chiusi", panoramica.closed.size, chiusiAperti) { chiusiAperti = !chiusiAperti } }
            if (chiusiAperti) items(panoramica.closed, key = { it.id }) { RigaConto(it, dati, selezionato = largo && it.id == selezionato) { apri(it) } }
        }
        if (panoramica != null && panoramica.exhausted.isNotEmpty()) {
            item(key = "archiviati") { IntestazioneRichiudibile("Archiviati e conti esauriti", panoramica.exhausted.size, archiviatiAperti) { archiviatiAperti = !archiviatiAperti } }
            if (archiviatiAperti) items(panoramica.exhausted, key = { it.id }) { RigaConto(it, dati, selezionato = largo && it.id == selezionato) { apri(it) } }
        }
    }
    }, dettaglio = {
        val tutti = panoramica?.all.orEmpty()
        val conto = tutti.firstOrNull { it.id == selezionato } ?: panoramica?.active?.firstOrNull()?.accounts?.firstOrNull()
        if (conto == null) DettaglioVuoto("Scegli un conto a sinistra.")
        else {
            val righe = remember(snapshot, conto.id) { snapshot.righe.filter { it.accountId == conto.id } }
            val decimali = dati.decimali(conto.currency)
            val (entrato, uscito) = remember(righe) {
                val o = oggi(); val mese = kotlinx.datetime.LocalDate(o.year, o.month, 1).toEpochDays().toLong()
                val nelMese = righe.filter { it.date >= mese }
                nelMese.filter { it.amount > 0 }.sumOf { it.amount } to nelMese.filter { it.amount < 0 }.sumOf { it.amount }
            }
            SchedaDettaglio(
                titolo = conto.name,
                colore = coloreDaHex(conto.color) ?: MaterialTheme.colorScheme.primary,
                sottotitolo = listOfNotNull(
                    conto.typeName, conto.currency,
                    "aperto il ${dataEstesa(conto.openingDate)}",
                    if (conto.closed) "chiuso" else null,
                ).joinToString(" · "),
                cifre = listOf(
                    Cifra("Saldo", importo(conto.balance, conto.currency, conto.currency, decimali), if (conto.balance < 0) MaterialTheme.colorScheme.error else null),
                    Cifra("Entrato questo mese", importo(entrato, conto.currency, conto.currency, decimali), MaterialTheme.soldi.entrata),
                    Cifra("Uscito questo mese", importo(-uscito, conto.currency, conto.currency, decimali), MaterialTheme.soldi.uscita),
                ),
                righe = righe,
                snapshot = snapshot,
                onModifica = { aperto = ContoAperto.Esistente(conto) },
            )
        }
    })
}

/** Le due sezioni in fondo esistono ma non devono ingombrare: sono conti che non si toccano più. */
@Composable
private fun IntestazioneRichiudibile(titolo: String, quanti: Int, aperta: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().widthIn(max = 720.dp).clickable(onClick = onToggle).padding(top = 14.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text("${titolo.uppercase()} ($quanti)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(if (aperta) "▾" else "▸", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun RigaConto(
    conto: AccountView,
    dati: DatiGestione,
    onSu: (() -> Unit)? = null,
    onGiu: (() -> Unit)? = null,
    selezionato: Boolean = false,
    onApri: () -> Unit,
) {
    Card(
        Modifier.fillMaxWidth().widthIn(max = 720.dp).clickable(onClick = onApri),
        colors = if (selezionato) androidx.compose.material3.CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
        else androidx.compose.material3.CardDefaults.cardColors(),
    ) {
        Row(Modifier.padding(start = 14.dp, top = 6.dp, bottom = 6.dp, end = 6.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(coloreDaHex(conto.color) ?: MaterialTheme.colorScheme.primary))
                Spacer(Modifier.width(10.dp))
                glifoIcona(conto.icon)?.let { Text(it); Spacer(Modifier.width(6.dp)) }
                Text(conto.name, fontWeight = FontWeight.Medium)
                if (conto.needsOpeningBalance) {
                    Spacer(Modifier.width(8.dp))
                    Text("saldo da fissare", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                }
            }
            Text(
                importo(conto.balance, conto.currency, conto.currency, dati.decimali(conto.currency)),
                
                color = if (conto.balance < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
            if (onSu != null || onGiu != null) {
                Row {
                    TextButton(onClick = { onSu?.invoke() }, enabled = onSu != null) { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.KeyboardArrowUp, contentDescription = "Sposta su") }
                    TextButton(onClick = { onGiu?.invoke() }, enabled = onGiu != null) { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.KeyboardArrowDown, contentDescription = "Sposta giù") }
                }
            }
        }
    }
}

/**
 * Nuovo conto o modifica. Salva sta nel piede della finestra, sempre visibile.
 *
 * Liquidità e patrimonio non si fissano finché non li si tocca: lasciandoli
 * com'erano, vale quello che dice il tipo di conto (un buono negoziante non è
 * denaro spendibile). Prima si mandavano sempre "sì", e il tipo non contava.
 */
@Composable
private fun DialogoConto(
    conto: AccountView?,
    dati: DatiGestione,
    valutaIniziale: String,
    onChiudi: () -> Unit,
    onSalva: suspend (AccountDraft, OpeningBalance) -> List<String>,
    onImpostaApertura: (suspend (OpeningBalance) -> List<String>)? = null,
    onArchivia: (() -> Unit)? = null,
    onChiudiConto: (() -> Unit)? = null,
    onRettifica: ((Long) -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    var nome by remember { mutableStateOf(conto?.name.orEmpty()) }
    var tipoId by remember { mutableStateOf(conto?.typeId ?: dati.tipi.firstOrNull()?.id.orEmpty()) }
    var valuta by remember { mutableStateOf(conto?.currency ?: valutaIniziale) }
    var colore by remember { mutableStateOf(conto?.color) }
    var icona by remember { mutableStateOf(conto?.icon) }
    var note by remember { mutableStateOf(conto?.notes.orEmpty()) }
    var soglia by remember {
        mutableStateOf(conto?.lowBalanceAlert?.let { importo(it, conto.currency, conto.currency) }.orEmpty())
    }
    // Nullo = "come dice il tipo di conto".
    var liquidita by remember { mutableStateOf<Boolean?>(conto?.countsLiquidity) }
    var patrimonio by remember { mutableStateOf<Boolean?>(conto?.countsNetWorth) }
    var apertura by remember { mutableStateOf<OpeningBalance>(OpeningBalance.Undecided) }
    var problemi by remember { mutableStateOf<List<String>>(emptyList()) }
    var sceglieValuta by remember { mutableStateOf(false) }
    var dialogoRettifica by remember { mutableStateOf(false) }
    var dialogoApertura by remember { mutableStateOf(false) }
    var confermaUscita by remember { mutableStateOf(false) }

    val difetti = dati.difettiPerTipo[tipoId]
    val liquiditaMostrata = liquidita ?: difetti?.liquidity ?: true
    val patrimonioMostrato = patrimonio ?: difetti?.netWorth ?: true

    val modificato = nome != conto?.name.orEmpty() || tipoId != (conto?.typeId ?: dati.tipi.firstOrNull()?.id.orEmpty()) ||
        valuta != (conto?.currency ?: valutaIniziale) || colore != conto?.color || icona != conto?.icon ||
        note != conto?.notes.orEmpty() || liquidita != conto?.countsLiquidity || patrimonio != conto?.countsNetWorth ||
        apertura != OpeningBalance.Undecided || (conto == null && soglia.isNotBlank())

    fun chiudiVerificando() { if (modificato) confermaUscita = true else onChiudi() }

    fun salva() {
        val draft = AccountDraft(
            id = conto?.id, name = nome, typeId = tipoId, currency = valuta,
            countsLiquidity = liquidita, countsNetWorth = patrimonio,
            lowBalanceAlert = soglia.trim().takeIf { it.isNotBlank() }?.let { valutaEspressione(it, valuta, dati.decimali(valuta)) },
            color = colore, icon = icona, notes = note.ifBlank { null },
        )
        scope.launch { problemi = onSalva(draft, apertura) }
    }

    if (confermaUscita) DialogoConfermaUscita(onScarta = { confermaUscita = false; onChiudi() }, onAnnulla = { confermaUscita = false })

    if (sceglieValuta) {
        SelettoreValuta(dati.valute, onScegli = { valuta = it; sceglieValuta = false }, onChiudi = { sceglieValuta = false })
    }

    if (dialogoApertura) {
        DialogoSaldoIniziale(
            conto = conto, valuta = valuta, dati = dati,
            onAnnulla = { dialogoApertura = false },
            onScelto = { scelta ->
                dialogoApertura = false
                apertura = scelta
                // Su un conto già esistente il saldo iniziale si applica subito.
                if (conto != null && onImpostaApertura != null) scope.launch { problemi = onImpostaApertura(scelta) }
            },
        )
    }

    if (dialogoRettifica && conto != null && onRettifica != null) {
        DialogoRettifica(conto, dati, onAnnulla = { dialogoRettifica = false }, onConferma = { dialogoRettifica = false; onRettifica(it) })
    }

    FinestraModulo(
        titolo = if (conto == null) "Nuovo conto" else "Modifica conto",
        onChiudi = { chiudiVerificando() }, onSalva = ::salva, problemi = problemi,
        azioniASinistra = {
            if (conto != null && onArchivia != null) TextButton(onClick = onArchivia) { Text(if (conto.archived) "Riattiva" else "Archivia") }
            if (conto != null && onChiudiConto != null) TextButton(onClick = onChiudiConto) { Text(if (conto.closed) "Riapri" else "Chiudi conto") }
        },
    ) {
        if (conto != null) {
            Card(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Saldo attuale", fontWeight = FontWeight.Medium)
                    Text(
                        importo(conto.balance, conto.currency, conto.currency, dati.decimali(conto.currency)), fontWeight = FontWeight.Bold,
                        color = if (conto.balance < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        OutlinedTextField(nome, { nome = it }, Modifier.fillMaxWidth(), label = { Text("Nome") }, singleLine = true)
        Spacer(Modifier.height(10.dp))

        Etichetta("TIPOLOGIA DI CONTO")
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            dati.tipi.forEach { t ->
                FilterChip(
                    selected = t.id == tipoId, onClick = { tipoId = t.id },
                    label = { Row(verticalAlignment = Alignment.CenterVertically) { glifoIcona(t.icon)?.let { Text(it); Spacer(Modifier.width(6.dp)) }; Text(t.name) } },
                )
            }
        }
        Spacer(Modifier.height(10.dp))

        Etichetta("VALUTA")
        Spacer(Modifier.height(4.dp))
        Box(Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = valuta, onValueChange = {}, label = { Text("Valuta") },
                trailingIcon = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.ArrowDropDown, contentDescription = null) }, readOnly = true, singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            Box(Modifier.matchParentSize().clip(androidx.compose.foundation.shape.RoundedCornerShape(4.dp)).clickable { sceglieValuta = true })
        }

        Spacer(Modifier.height(10.dp)); Etichetta("COLORE"); Spacer(Modifier.height(4.dp))
        TavolozzaColori(colore) { colore = it }
        Spacer(Modifier.height(10.dp)); Etichetta("ICONA"); Spacer(Modifier.height(4.dp))
        SelettoreIcone(ICONE_CONTO, icona) { icona = it }

        Spacer(Modifier.height(10.dp))
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Text("Saldo iniziale", fontWeight = FontWeight.Medium)
                Text(descriviApertura(conto, apertura, valuta), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Button(onClick = { dialogoApertura = true }) { Text(if (conto == null) "Scegli da dove parte" else "Imposta / modifica saldo iniziale") }
            }
        }

        Spacer(Modifier.height(10.dp))
        OutlinedTextField(soglia, { soglia = it }, Modifier.fillMaxWidth(), label = { Text("Avviso sotto (opzionale)") }, singleLine = true)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), label = { Text("Note") }, singleLine = true)
        Spacer(Modifier.height(10.dp))

        Row(Modifier.fillMaxWidth().clickable { liquidita = !liquiditaMostrata }, verticalAlignment = Alignment.CenterVertically) {
            Checkbox(liquiditaMostrata, { liquidita = it })
            Spacer(Modifier.width(6.dp))
            Column {
                Text("Conta nella liquidità", fontWeight = FontWeight.Medium)
                Text("I soldi che puoi spendere adesso.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth().clickable { patrimonio = !patrimonioMostrato }, verticalAlignment = Alignment.CenterVertically) {
            Checkbox(patrimonioMostrato, { patrimonio = it })
            Spacer(Modifier.width(6.dp))
            Column {
                Text("Conta nel patrimonio", fontWeight = FontWeight.Medium)
                Text("Quello che è tuo, anche se non spendibile subito.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        if (conto != null && onRettifica != null) {
            Spacer(Modifier.height(10.dp))
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Ho contato (rettifica)", fontWeight = FontWeight.Medium)
                        Text("Allinea il saldo a quanto hai contato davvero.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = { dialogoRettifica = true }) { Text("Riconteggio") }
                }
            }
        }
    }
}

private fun descriviApertura(conto: AccountView?, scelta: OpeningBalance, valuta: String): String = when {
    scelta is OpeningBalance.Declared -> "${importo(scelta.amount, valuta, valuta)} dal ${dataEstesa(scelta.date)}"
    scelta is OpeningBalance.FromCurrent -> "Calcolato da ${importo(scelta.balanceToday, valuta, valuta)} di oggi"
    conto == null -> "Non ancora deciso: il conto parte da zero."
    conto.needsOpeningBalance -> "Non ancora deciso: il conto parte da zero, quindi il saldo è solo la somma dei movimenti."
    else -> "${importo(conto.openingBalance, valuta, valuta)} dal ${dataEstesa(conto.openingDate)}"
}

/** Da dove parte il conto: i tre modi concordati. */
@Composable
private fun DialogoSaldoIniziale(
    conto: AccountView?,
    valuta: String,
    dati: DatiGestione,
    onAnnulla: () -> Unit,
    onScelto: (OpeningBalance) -> Unit,
) {
    var modo by remember { mutableStateOf(0) }
    var testoImporto by remember { mutableStateOf("") }
    var testoData by remember {
        val proposta = when {
            conto == null -> oggi()
            conto.needsOpeningBalance -> conto.latestValidOpeningDate ?: oggi()
            else -> conto.openingDate
        }
        mutableStateOf(dataDigitata(proposta))
    }
    var errore by remember { mutableStateOf<String?>(null) }
    val decimali = dati.decimali(valuta)

    fun conferma() {
        when (modo) {
            0 -> {
                val valore = valutaEspressione(testoImporto, valuta, decimali)
                val data = leggiData(testoData)
                when {
                    valore == null -> errore = "Scrivi quanto c'era, per esempio 1.250,00"
                    data == null -> errore = "La data va scritta come 01/01/2021"
                    else -> onScelto(OpeningBalance.Declared(valore, data))
                }
            }
            1 -> {
                val valore = valutaEspressione(testoImporto, valuta, decimali)
                if (valore == null) errore = "Scrivi quanto c'è adesso, per esempio 84,25" else onScelto(OpeningBalance.FromCurrent(valore))
            }
            else -> onScelto(OpeningBalance.Undecided)
        }
    }

    AlertDialog(
        onDismissRequest = onAnnulla,
        title = { Text("Da dove parte il conto") },
        text = {
            Column(Modifier.widthIn(min = 380.dp, max = 460.dp)) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("So quanto c'era", "So quanto c'è adesso", "Non adesso").forEachIndexed { i, etichetta ->
                        FilterChip(selected = modo == i, onClick = { modo = i; errore = null }, label = { Text(etichetta) })
                    }
                }
                Spacer(Modifier.height(12.dp))
                when (modo) {
                    0 -> {
                        Text(
                            buildString {
                                append("Il saldo del conto alla sua data di partenza, prima di ogni movimento.")
                                conto?.latestValidOpeningDate?.let { append(" Il primo movimento è del ${dataEstesa(it)}, quindi la data non può essere più avanti.") }
                            },
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(testoImporto, { testoImporto = it; errore = null }, Modifier.fillMaxWidth(), label = { Text("Saldo iniziale ($valuta)") }, singleLine = true)
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(testoData, { testoData = it; errore = null }, Modifier.fillMaxWidth(), label = { Text("A partire dal (GG/MM/AAAA)") }, singleLine = true)
                    }
                    1 -> {
                        Text(
                            "Dimmi quanto c'è sul conto oggi: il saldo iniziale lo calcolo io percorrendo lo storico all'indietro.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(testoImporto, { testoImporto = it; errore = null }, Modifier.fillMaxWidth(), label = { Text("Saldo di oggi ($valuta)") }, singleLine = true)
                        if (conto != null) {
                            val previsto = valutaEspressione(testoImporto, valuta, decimali)?.minus(conto.balance - conto.openingBalance)
                            if (previsto != null) {
                                Spacer(Modifier.height(8.dp))
                                Text("Saldo iniziale che ne viene: ${importo(previsto, valuta, valuta)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    else -> Text(
                        "Il conto resta a zero e lo ritrovi nell'elenco di quelli da sistemare. I movimenti sono giusti lo stesso, è solo il totale che non torna.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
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

@Composable
private fun DialogoRettifica(conto: AccountView, dati: DatiGestione, onAnnulla: () -> Unit, onConferma: (Long) -> Unit) {
    var testo by remember { mutableStateOf("") }
    var errore by remember { mutableStateOf<String?>(null) }
    val contato = valutaEspressione(testo, conto.currency, dati.decimali(conto.currency))

    AlertDialog(
        onDismissRequest = onAnnulla,
        title = { Text("Rettifica saldo") },
        text = {
            Column {
                Text("Saldo attuale a registro per ${conto.name}: ${importo(conto.balance, conto.currency, conto.currency)}.", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(testo, { testo = it; errore = null }, Modifier.fillMaxWidth(), label = { Text("Saldo contato (${conto.currency})") }, placeholder = { Text("es. 150,00") }, singleLine = true)
                if (contato != null) {
                    val differenza = contato - conto.balance
                    Spacer(Modifier.height(10.dp))
                    Text(
                        if (differenza == 0L) "Il saldo coincide già: nessuna rettifica necessaria."
                        else "Verrà registrata una rettifica di " + importoConSegno(differenza, conto.currency, conto.currency) + ".",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (differenza < 0) MaterialTheme.colorScheme.error else verde(),
                    )
                }
                errore?.let { Spacer(Modifier.height(8.dp)); Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            Button(onClick = { if (contato == null) errore = "Scrivi un importo valido (es. 150,00)" else onConferma(contato) }) { Text("Conferma rettifica") }
        },
        dismissButton = { TextButton(onClick = onAnnulla) { Text("Annulla") } },
    )
}
