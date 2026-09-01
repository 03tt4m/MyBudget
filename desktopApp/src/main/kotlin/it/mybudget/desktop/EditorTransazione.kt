package it.mybudget.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import it.mybudget.core.account.AccountGroup
import it.mybudget.core.account.AccountView
import it.mybudget.core.category.CategoryNode
import it.mybudget.core.category.TagNode
import it.mybudget.core.claim.ClaimResult
import it.mybudget.core.claim.ClaimView
import it.mybudget.core.claim.PersonDraft
import it.mybudget.core.claim.PersonNode
import it.mybudget.core.db.Currency
import it.mybudget.core.model.CategoryKind
import it.mybudget.core.model.TxnKind
import it.mybudget.core.txn.LineDraft
import it.mybudget.core.txn.SaveResult
import it.mybudget.core.txn.TransactionDraft
import it.mybudget.core.txn.valutaEspressione
import kotlinx.datetime.LocalDate

/**
 * Inserimento e modifica di un movimento, per Windows (modulo 2.3).
 *
 * Stessa logica dell'editor Android - stesso `TransactionService`, stesso
 * `ClaimService`, la stessa `valutaEspressione` che sta nel core apposta per
 * essere condivisa - ma pensato per la tastiera: campi in sequenza
 * raggiungibili con Tab, l'importo accetta un'espressione digitata tutta
 * insieme ("12,50+8"), e Invio salva. Niente tastierino a schermo, che su
 * desktop non serve.
 */
@Composable
fun EditorTransazione(
    container: AppContainer,
    transazioneDaModificare: String?,
    dataProposta: LocalDate,
    tipoProposto: TxnKind = TxnKind.EXPENSE,
    onChiudi: () -> Unit,
    /** Avvisa la finestra se c'e' qualcosa da perdere chiudendola dalla X. */
    onModificatoCambia: (Boolean) -> Unit = {},
) {
    val esistente = remember(transazioneDaModificare) {
        transazioneDaModificare?.let { container.transactions.load(it) }
    }

    var tipo by remember { mutableStateOf(esistente?.kind ?: tipoProposto) }

    val gruppiConti = remember(transazioneDaModificare) { container.accounts.activeAccountGroups() }
    val conti = remember(gruppiConti) { gruppiConti.flatMap { it.accounts } }
    val categorie = remember(tipo) {
        val genere = if (tipo == TxnKind.INCOME) CategoryKind.INCOME else CategoryKind.EXPENSE
        container.categories.tree(genere, includeArchived = false)
    }
    val ultimaData = remember { container.suggestions.lastEnteredDate() }

    var importoTesto by remember(esistente) {
        mutableStateOf(
            esistente?.lines?.firstOrNull()?.let { prima ->
                kotlin.math.abs(prima.amount).takeIf { it != 0L }?.let {
                    importo(it, prima.currency, prima.currency, container.exchangeRates.decimalsOf(prima.currency))
                }
            } ?: ""
        )
    }
    var data by remember { mutableStateOf(esistente?.date ?: dataProposta) }
    var nota by remember { mutableStateOf(esistente?.note.orEmpty()) }
    var contoId by remember { mutableStateOf(esistente?.lines?.firstOrNull()?.accountId) }
    var contoDestinazione by remember { mutableStateOf(esistente?.lines?.getOrNull(1)?.accountId) }
    var categoriaId by remember { mutableStateOf(esistente?.lines?.firstOrNull()?.categoryId) }

    val contoScelto = conti.firstOrNull { it.id == contoId }
    val arrivoScelto = conti.firstOrNull { it.id == contoDestinazione }
    val categoriaScelta = remember(categorie, categoriaId) { trovaCategoria(categorie, categoriaId) }

    val valutaLedger = remember { container.accounts.baseCurrency() }
    val elencoValute = remember { container.accounts.currencies() }
    var valuta by remember(esistente) {
        mutableStateOf(esistente?.lines?.firstOrNull()?.currency ?: contoScelto?.currency ?: valutaLedger)
    }
    var valutaManuale by remember(esistente) { mutableStateOf(false) }

    var tassoRiferimento by remember { mutableStateOf<Double?>(null) }
    LaunchedEffect(valuta, data, valutaLedger) {
        tassoRiferimento = if (valuta == valutaLedger) null
        else container.exchangeRates.rate(data, valuta, valutaLedger)
    }
    var tassoArrivo by remember { mutableStateOf<Double?>(null) }
    LaunchedEffect(valuta, arrivoScelto?.currency, data, tipo) {
        val destinazione = arrivoScelto?.currency
        tassoArrivo = if (tipo != TxnKind.TRANSFER || destinazione == null || destinazione == valuta) null
        else container.exchangeRates.rate(data, valuta, destinazione)
    }
    var baseManuale by remember(esistente) { mutableStateOf<String?>(null) }
    var arrivoManuale by remember(esistente) { mutableStateOf<String?>(null) }

    // I tag.
    val tutteLeEtichette = remember { container.categories.tags(includeArchived = true) }
    var tagScelti by remember(esistente) { mutableStateOf(esistente?.tagIds.orEmpty()) }

    // Le voci oltre la prima: split, o le righe di un rimborso ricostruito.
    var voci by remember(esistente) {
        mutableStateOf(
            if (esistente?.kind == TxnKind.TRANSFER) emptyList()
            else esistente?.lines.orEmpty().drop(1)
        )
    }
    var voceInModifica by remember { mutableStateOf<Pair<Int?, LineDraft>?>(null) }

    // I tassi dalla valuta scelta verso ognuna delle monete dei conti
    // coinvolti: il saldo somma "amount" senza guardare la moneta, quindi
    // ogni riga deve arrivare gia' scritta nella valuta DEL SUO conto, non in
    // quella scelta per il movimento - che puo' essere diversa quando si
    // paga uno scontrino in una moneta con una carta in un'altra.
    var tassiConto by remember { mutableStateOf<Map<String, Double>>(emptyMap()) }
    LaunchedEffect(valuta, data, contoScelto?.currency, arrivoScelto?.currency, voci) {
        val serve = buildSet {
            contoScelto?.currency?.let { add(it) }
            if (tipo == TxnKind.TRANSFER) arrivoScelto?.currency?.let { add(it) }
            voci.forEach { v -> conti.firstOrNull { it.id == v.accountId }?.currency?.let { add(it) } }
        } - valuta
        tassiConto = serve.mapNotNull { destinazione ->
            container.exchangeRates.rate(data, valuta, destinazione)?.let { destinazione to it }
        }.toMap()
    }

    fun importoNelConto(importoValuta: Long, valutaConto: String): Long =
        if (valuta == valutaConto) importoValuta
        else tassiConto[valutaConto]?.let {
            container.exchangeRates.convert(importoValuta, it, valuta, valutaConto)
        } ?: importoValuta

    /**
     * Una riga pronta per il database: importo e valuta sempre in quelli del
     * conto scelto, con l'eventuale importo digitato tenuto da parte solo per
     * mostrarlo - mai per farci la somma.
     */
    fun rigaPerConto(
        accountId: String,
        categoryId: String?,
        segno: Int,
        importoValuta: Long,
        base: Long,
        appliedRate: Double? = null,
        referenceRate: Double? = null,
    ): LineDraft {
        val valutaConto = conti.firstOrNull { it.id == accountId }?.currency ?: valuta
        val importoConto = importoNelConto(importoValuta, valutaConto)
        return LineDraft(
            accountId, categoryId,
            amount = segno * importoConto, currency = valutaConto,
            amountBase = segno * base, appliedRate = appliedRate, referenceRate = referenceRate,
            enteredAmount = if (valutaConto == valuta) null else segno * importoValuta,
            enteredCurrency = if (valutaConto == valuta) null else valuta,
        )
    }

    var revisioneCrediti by remember { mutableStateOf(0) }
    val rimborsate = remember(esistente, revisioneCrediti) {
        esistente?.id?.let { container.claims.reimbursedBy(it) }.orEmpty()
    }
    val persone = remember(revisioneCrediti) { container.claims.people(includeArchived = false) }
    val creditiAperti = remember(revisioneCrediti) { container.claims.claims().filter { it.isOpen } }
    val creditoEsistente = remember(esistente) {
        esistente?.id?.let { txn ->
            container.db.txnQueries.selectLinesOfTxn(txn).executeAsList().firstOrNull()
                ?.let { container.claims.claimOfLine(it.id) }
        }
    }
    var rimborsoAttivo by remember(esistente) { mutableStateOf(creditoEsistente != null) }
    var rimborsoPersonaId by remember(esistente) { mutableStateOf(creditoEsistente?.personId) }
    var rimborsoAtteso by remember(esistente) {
        mutableStateOf(creditoEsistente?.let { importo(it.expected) } ?: "")
    }
    var saldature by remember(esistente) { mutableStateOf(emptyMap<String, Long>()) }
    var nuovaPersona by remember { mutableStateOf(false) }

    var selettoreConti by remember { mutableStateOf<Int?>(null) }
    var selettoreCategorie by remember { mutableStateOf(false) }
    var selettoreValuta by remember { mutableStateOf(false) }
    var selettoreData by remember { mutableStateOf(false) }
    var selettoreTag by remember { mutableStateOf(false) }
    var correzioneBase by remember { mutableStateOf(false) }
    var correzioneArrivo by remember { mutableStateOf(false) }
    var confermaCancellazione by remember { mutableStateOf(false) }
    var problemi by remember { mutableStateOf<List<String>>(emptyList()) }

    // Qualcosa e' cambiato rispetto a quando l'editor si e' aperto: su un
    // movimento nuovo basta che ci sia scritto qualcosa, su uno esistente si
    // confronta con quello che c'era. Decide se Annulla o la chiusura della
    // finestra devono chiedere conferma.
    var confermaUscita by remember { mutableStateOf(false) }
    val modificato = if (esistente == null) {
        importoTesto.isNotBlank() || nota.isNotBlank() || contoId != null || categoriaId != null ||
            contoDestinazione != null || voci.isNotEmpty() || tagScelti.isNotEmpty() ||
            rimborsoAttivo || saldature.isNotEmpty() || valutaManuale
    } else {
        val importoIniziale = esistente.lines.firstOrNull()?.amount?.let { kotlin.math.abs(it) } ?: 0L
        val importoAttuale = valutaEspressione(importoTesto, valuta, container.exchangeRates.decimalsOf(valuta))
        tipo != esistente.kind || data != esistente.date || nota != esistente.note ||
            contoId != esistente.lines.firstOrNull()?.accountId ||
            contoDestinazione != esistente.lines.getOrNull(1)?.accountId ||
            categoriaId != esistente.lines.firstOrNull()?.categoryId ||
            importoAttuale != importoIniziale ||
            voci != esistente.lines.drop(1) ||
            tagScelti != esistente.tagIds ||
            rimborsoAttivo != (creditoEsistente != null) ||
            saldature.isNotEmpty()
    }
    fun chiudiVerificando() { if (modificato) confermaUscita = true else onChiudi() }
    LaunchedEffect(modificato) { onModificatoCambia(modificato) }
    DisposableEffect(Unit) { onDispose { onModificatoCambia(false) } }

    val suggerimenti = remember(nota, tipo) {
        if (nota.length < 2) emptyList() else container.suggestions.notes(nota, tipo, limite = 5)
    }

    fun baseAutomatica(importoValuta: Long): Long? =
        if (valuta == valutaLedger) importoValuta
        else tassoRiferimento?.let { container.exchangeRates.convert(importoValuta, it, valuta, valutaLedger) }

    fun baseEffettiva(importoValuta: Long): Long =
        baseManuale?.let { leggiImportoTesto(it, valutaLedger, container.exchangeRates.decimalsOf(valutaLedger)) }
            ?: baseAutomatica(importoValuta) ?: importoValuta

    fun tassoApplicato(importoValuta: Long, base: Long): Double? {
        if (valuta == valutaLedger || importoValuta == 0L) return null
        val decValuta = container.exchangeRates.decimalsOf(valuta)
        val decBase = container.exchangeRates.decimalsOf(valutaLedger)
        return (base.toDouble() / potenzaDieci(decBase)) / (importoValuta.toDouble() / potenzaDieci(decValuta))
    }

    fun vociInValuta(): List<LineDraft> = voci.map { v ->
        val valutaConto = conti.firstOrNull { it.id == v.accountId }?.currency ?: valuta
        val importoConto = importoNelConto(v.amount, valutaConto)
        v.copy(
            amount = importoConto, currency = valutaConto,
            amountBase = baseAutomatica(v.amount) ?: v.amount,
            enteredAmount = if (valutaConto == valuta) null else v.amount,
            enteredCurrency = if (valutaConto == valuta) null else valuta,
        )
    }

    fun importoCorrente(): Long = valutaEspressione(importoTesto, valuta, container.exchangeRates.decimalsOf(valuta)) ?: 0L

    fun costruisci(): TransactionDraft {
        val imp = importoCorrente()
        val righe = when (tipo) {
            TxnKind.TRANSFER -> {
                val valutaArrivo = arrivoScelto?.currency ?: valuta
                val baseOrigine = baseEffettiva(imp)
                val importoArrivo = when {
                    valutaArrivo == valuta -> imp
                    arrivoManuale != null -> leggiImportoTesto(arrivoManuale!!, valutaArrivo, container.exchangeRates.decimalsOf(valutaArrivo)) ?: imp
                    else -> tassoArrivo?.let { container.exchangeRates.convert(imp, it, valuta, valutaArrivo) } ?: imp
                }
                listOf(
                    rigaPerConto(contoId.orEmpty(), null, -1, imp, baseOrigine),
                    LineDraft(
                        contoDestinazione.orEmpty(), null, amount = importoArrivo,
                        currency = valutaArrivo, amountBase = baseOrigine,
                    ),
                )
            }
            TxnKind.INCOME -> {
                val base = baseEffettiva(imp)
                listOf(
                    rigaPerConto(
                        contoId.orEmpty(), categoriaId, 1, imp, base,
                        tassoApplicato(imp, base), tassoRiferimento,
                    )
                ) + vociInValuta()
            }
            else -> {
                val base = baseEffettiva(imp)
                listOf(
                    rigaPerConto(
                        contoId.orEmpty(), categoriaId, -1, imp, base,
                        tassoApplicato(imp, base), tassoRiferimento,
                    )
                ) + vociInValuta()
            }
        }
        return TransactionDraft(id = esistente?.id, kind = tipo, date = data, note = nota, lines = righe, tagIds = tagScelti)
    }

    fun salvaCreditiEsalvature(txnId: String): List<String> {
        val righe = container.db.txnQueries.selectLinesOfTxn(txnId).executeAsList()
        val prima = righe.firstOrNull() ?: return emptyList()
        val guai = mutableListOf<String>()
        if (tipo == TxnKind.EXPENSE) {
            if (rimborsoAttivo) {
                val persona = rimborsoPersonaId
                if (persona == null) guai += "Hai segnato la spesa da farsi rimborsare ma non hai detto da chi."
                else {
                    // Il credito e' in quello che si aspetta indietro: quanto e'
                    // stato scritto sul conto, non quanto costava lo scontrino -
                    // i due possono differire pagando in un'altra valuta, ed e'
                    // il conto quello da cui i soldi rientrano davvero.
                    val atteso = leggiImportoTesto(rimborsoAtteso, prima.currency) ?: kotlin.math.abs(prima.amount)
                    val esito = container.claims.setClaimOnLine(prima.id, persona, atteso, data, prima.currency)
                    if (esito is ClaimResult.Invalid) guai += esito.problems
                }
            } else container.claims.removeClaimFromLine(prima.id)
        }
        if (tipo == TxnKind.INCOME) {
            saldature.forEach { (creditoId, quanto) ->
                if (quanto > 0) {
                    val esito = container.claims.settle(creditoId, quanto, data, txnId = txnId)
                    if (esito is ClaimResult.Invalid) guai += esito.problems
                }
            }
        }
        return guai
    }

    fun salva() {
        when (val esito = container.transactions.save(costruisci())) {
            is SaveResult.Saved -> {
                val guai = salvaCreditiEsalvature(esito.id)
                if (guai.isEmpty()) {
                    container.autoSync.segnala()
                    onChiudi()
                } else problemi = guai
            }
            is SaveResult.Invalid -> problemi = esito.problems
        }
    }

    if (nuovaPersona) {
        DialogoPersonaVeloce(
            onAnnulla = { nuovaPersona = false },
            onCrea = { nome ->
                when (val esito = container.claims.createPerson(PersonDraft(name = nome))) {
                    is ClaimResult.Saved -> {
                        rimborsoPersonaId = esito.id
                        nuovaPersona = false
                        revisioneCrediti++
                        emptyList()
                    }
                    is ClaimResult.Invalid -> esito.problems
                }
            },
        )
    }

    if (selettoreCategorie) {
        SelettoreCategoriaDialog(
            albero = categorie,
            quanti = 0,
            onChiudi = { selettoreCategorie = false },
            onScegli = { categoriaId = it.id; selettoreCategorie = false },
        )
    }

    val qualeConto = selettoreConti
    if (qualeConto != null) {
        SelettoreContoDialog(
            gruppi = gruppiConti,
            escluso = if (tipo != TxnKind.TRANSFER) null else if (qualeConto == 0) contoDestinazione else contoId,
            titolo = if (tipo != TxnKind.TRANSFER) "Conto" else if (qualeConto == 0) "Conto di partenza" else "Conto di arrivo",
            onChiudi = { selettoreConti = null },
            onScegli = { scelta ->
                if (qualeConto == 0) {
                    contoId = scelta.id
                    if (!valutaManuale) valuta = scelta.currency
                } else contoDestinazione = scelta.id
                selettoreConti = null
            },
        )
    }

    if (selettoreValuta) {
        SelettoreValutaDialog(
            valute = elencoValute,
            onChiudi = { selettoreValuta = false },
            onScegli = { valuta = it; valutaManuale = true; baseManuale = null; arrivoManuale = null; selettoreValuta = false },
        )
    }

    if (selettoreTag) {
        SelettoreTagDialog(
            tutti = tutteLeEtichette.filter { !it.archived },
            scelti = tagScelti,
            onChiudi = { selettoreTag = false },
            onConferma = { tagScelti = it; selettoreTag = false },
        )
    }

    if (selettoreData) {
        DialogoCalendario(
            iniziale = data,
            onAnnulla = { selettoreData = false },
            onScelta = { data = it; selettoreData = false },
        )
    }

    if (correzioneBase) {
        DialogoImportoDesktop(
            titolo = "Importo in $valutaLedger",
            iniziale = baseManuale ?: baseAutomatica(importoCorrente())
                ?.let { importo(it, valutaLedger, valutaLedger, container.exchangeRates.decimalsOf(valutaLedger)) }.orEmpty(),
            onAnnulla = { correzioneBase = false },
            onConferma = { t -> baseManuale = t.ifBlank { null }; correzioneBase = false },
        )
    }
    if (correzioneArrivo) {
        val valutaArrivo = arrivoScelto?.currency ?: valuta
        DialogoImportoDesktop(
            titolo = "Arrivato in $valutaArrivo",
            iniziale = arrivoManuale
                ?: tassoArrivo?.let { container.exchangeRates.convert(importoCorrente(), it, valuta, valutaArrivo) }
                    ?.let { importo(it, valutaArrivo, valutaArrivo, container.exchangeRates.decimalsOf(valutaArrivo)) }.orEmpty(),
            onAnnulla = { correzioneArrivo = false },
            onConferma = { t -> arrivoManuale = t.ifBlank { null }; correzioneArrivo = false },
        )
    }

    voceInModifica?.let { (indice, voce) ->
        DialogoVoceDesktop(
            voce = voce,
            conti = conti,
            categorie = categorie,
            decimali = container.exchangeRates.decimalsOf(voce.currency),
            entrata = tipo == TxnKind.INCOME,
            onAnnulla = { voceInModifica = null },
            onElimina = if (indice != null) {
                { voci = voci.filterIndexed { i, _ -> i != indice }; voceInModifica = null }
            } else null,
            onConferma = { nuova ->
                voci = if (indice == null) voci + nuova
                else voci.mapIndexed { i, v -> if (i == indice) nuova else v }
                voceInModifica = null
            },
        )
    }

    if (confermaCancellazione) {
        AlertDialog(
            onDismissRequest = { confermaCancellazione = false },
            title = { Text("Eliminare il movimento?") },
            text = { Text("Sparisce dagli elenchi e dai totali. L'operazione non si annulla.") },
            confirmButton = {
                TextButton(onClick = {
                    esistente?.id?.let { container.transactions.delete(it) }
                    container.autoSync.segnala()
                    confermaCancellazione = false
                    onChiudi()
                }) { Text("Elimina") }
            },
            dismissButton = { TextButton(onClick = { confermaCancellazione = false }) { Text("Annulla") } },
        )
    }

    if (confermaUscita) {
        DialogoConfermaUscita(
            onScarta = { confermaUscita = false; onChiudi() },
            onAnnulla = { confermaUscita = false },
        )
    }

    val nienteAperto = qualeConto == null && !selettoreCategorie && !selettoreValuta && !selettoreTag &&
        !selettoreData && !correzioneBase && !correzioneArrivo && voceInModifica == null &&
        !confermaCancellazione && !nuovaPersona && !confermaUscita

    Surface(
        Modifier.fillMaxSize().onPreviewKeyEvent { evento ->
            when {
                !nienteAperto || evento.type != KeyEventType.KeyDown -> false
                evento.key == Key.Enter -> { salva(); true }
                evento.key == Key.Escape -> { chiudiVerificando(); true }
                else -> false
            }
        },
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 18.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = { chiudiVerificando() }) { Text("Annulla") }
                Text(
                    if (esistente == null) "Nuovo movimento" else "Modifica movimento",
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                )
                if (esistente != null) TextButton(onClick = { confermaCancellazione = true }) { Text("Elimina", color = MaterialTheme.colorScheme.error) }
                else Spacer(Modifier.width(72.dp))
            }
            HorizontalDivider()

            Row(Modifier.fillMaxWidth().weight(1f)) {
                Column(
                    Modifier.widthIn(max = 620.dp).fillMaxHeight().verticalScroll(rememberScrollState())
                        .padding(28.dp),
                ) {
                    // --- tipo ---
                    Row(Modifier.fillMaxWidth()) {
                        listOf(TxnKind.EXPENSE to "Spesa", TxnKind.INCOME to "Entrata", TxnKind.TRANSFER to "Giroconto")
                            .forEach { (k, etichetta) ->
                                SchedaTipo(
                                    testo = etichetta, selezionata = tipo == k, modifier = Modifier.weight(1f),
                                    onClick = {
                                        tipo = k
                                        categoriaId = null
                                        if (k == TxnKind.TRANSFER && contoDestinazione == contoId) contoDestinazione = null
                                    },
                                )
                            }
                    }

                    Spacer(Modifier.height(20.dp))
                    OutlinedTextField(
                        value = importoTesto,
                        onValueChange = { importoTesto = it },
                        label = { Text("Importo") },
                        placeholder = { Text("12,50 oppure 12,50+8") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = MaterialTheme.typography.headlineSmall,
                    )
                    if (valutaEspressione(importoTesto, valuta, container.exchangeRates.decimalsOf(valuta)) == null && importoTesto.isNotBlank()) {
                        Text(
                            "Espressione non riconosciuta.", style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }

                    // Quanto muove davvero il conto, quando si digita in un'altra
                    // valuta: e' questo l'importo che conta per il saldo, non
                    // quello scritto sopra, che resta quello dello scontrino.
                    val valutaConto = contoScelto?.currency
                    if (valutaConto != null && valuta != valutaConto) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "= ${importo(importoNelConto(importoCorrente(), valutaConto), valutaConto, valutaConto, container.exchangeRates.decimalsOf(valutaConto))} sul conto",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }

                    if (valuta != valutaLedger) {
                        Spacer(Modifier.height(6.dp))
                        val base = baseEffettiva(importoCorrente())
                        Row(
                            Modifier.fillMaxWidth().clickable { correzioneBase = true },
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                if (tassoRiferimento == null && baseManuale == null) "Nessun tasso: corretto a mano"
                                else "≈ ${importo(base, valutaLedger, valutaLedger, container.exchangeRates.decimalsOf(valutaLedger))}" +
                                    if (baseManuale != null) " · corretto a mano" else "",
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary,
                            )
                            Text("Correggi", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    if (tipo == TxnKind.TRANSFER && arrivoScelto != null && arrivoScelto.currency != valuta) {
                        Spacer(Modifier.height(6.dp))
                        val importoArrivo = arrivoManuale?.let {
                            leggiImportoTesto(it, arrivoScelto.currency, container.exchangeRates.decimalsOf(arrivoScelto.currency))
                        } ?: tassoArrivo?.let { container.exchangeRates.convert(importoCorrente(), it, valuta, arrivoScelto.currency) }
                        Row(
                            Modifier.fillMaxWidth().clickable { correzioneArrivo = true },
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                if (importoArrivo == null) "Nessun tasso per ${arrivoScelto.currency}: scrivi tu quanto arriva"
                                else "Arrivano ${importo(importoArrivo, arrivoScelto.currency, arrivoScelto.currency, container.exchangeRates.decimalsOf(arrivoScelto.currency))}" +
                                    if (arrivoManuale != null) " · corretto a mano" else "",
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary,
                            )
                            Text("Correggi", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                    Card(Modifier.fillMaxWidth()) {
                        Column {
                            CampoScelta(
                                if (tipo == TxnKind.TRANSFER) "Da" else "Conto",
                                contoScelto?.name, onClick = { selettoreConti = 0 },
                            )
                            HorizontalDivider(Modifier.padding(horizontal = 14.dp))
                            CampoScelta("Valuta", valuta, onClick = { selettoreValuta = true })
                            HorizontalDivider(Modifier.padding(horizontal = 14.dp))
                            if (tipo == TxnKind.TRANSFER) {
                                CampoScelta("A", arrivoScelto?.name, onClick = { selettoreConti = 1 })
                            } else {
                                CampoScelta("Categoria", categoriaScelta?.name, onClick = { selettoreCategorie = true })
                            }
                            HorizontalDivider(Modifier.padding(horizontal = 14.dp))
                            CampoScelta("Data", dataEstesa(data), onClick = { selettoreData = true })
                            HorizontalDivider(Modifier.padding(horizontal = 14.dp))
                            CampoScelta(
                                "Tag",
                                if (tagScelti.isEmpty()) null
                                else tutteLeEtichette.filter { it.id in tagScelti }.joinToString(", ") { it.name },
                                valoreVuoto = "Nessuno", onClick = { selettoreTag = true },
                            )
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    OutlinedTextField(
                        value = nota, onValueChange = { nota = it }, label = { Text("Nota") },
                        singleLine = true, modifier = Modifier.fillMaxWidth(),
                    )
                    suggerimenti.forEach { s ->
                        Row(
                            Modifier.fillMaxWidth().padding(top = 6.dp).clickable {
                                nota = s.note
                                s.categoryId?.let { categoriaId = it }
                                s.accountId?.let {
                                    contoId = it
                                    if (tipo == TxnKind.TRANSFER && contoDestinazione == it) contoDestinazione = null
                                }
                            },
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(s.note, style = MaterialTheme.typography.bodySmall)
                            Text(
                                "usata ${s.uses} volte", style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    if (tipo != TxnKind.TRANSFER) {
                        Spacer(Modifier.height(16.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Voci in più", fontWeight = FontWeight.Medium)
                            TextButton(onClick = {
                                voceInModifica = null to LineDraft(contoId.orEmpty(), null, amount = 0, currency = valuta)
                            }) { Text("Aggiungi voce") }
                        }
                        voci.forEachIndexed { i, v ->
                            Row(
                                Modifier.fillMaxWidth().clickable { voceInModifica = i to v }.padding(vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    listOfNotNull(
                                        conti.firstOrNull { it.id == v.accountId }?.name,
                                        trovaCategoria(categorie, v.categoryId)?.name,
                                        v.note?.takeIf { it.isNotBlank() },
                                    ).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                Text(importo(kotlin.math.abs(v.amount)), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }

                    if (rimborsate.isNotEmpty()) {
                        Spacer(Modifier.height(16.dp))
                        Text("Rimborsa", fontWeight = FontWeight.Medium)
                        rimborsate.forEach { r ->
                            Text(
                                "${r.claim.personName} · ${importo(r.amount)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    if (tipo == TxnKind.EXPENSE) {
                        Spacer(Modifier.height(16.dp))
                        SchedaRimborsoDesktop(
                            attivo = rimborsoAttivo, persone = persone, personaId = rimborsoPersonaId,
                            atteso = rimborsoAtteso, importoSpesa = importoCorrente(),
                            onAttivoCambia = { rimborsoAttivo = it },
                            onPersonaCambia = { rimborsoPersonaId = it },
                            onAttesoCambia = { rimborsoAtteso = it },
                            onNuovaPersona = { nuovaPersona = true },
                        )
                    }

                    val daScegliere = remember(creditiAperti, rimborsate) {
                        val gia = rimborsate.map { it.claim.id }.toSet()
                        creditiAperti.filterNot { it.id in gia }
                    }
                    if (tipo == TxnKind.INCOME && daScegliere.isNotEmpty()) {
                        Spacer(Modifier.height(16.dp))
                        SchedaSaldatureDesktop(
                            aperti = daScegliere, scelti = saldature,
                            importoEntrata = importoCorrente() + voci.sumOf { kotlin.math.abs(it.amount) },
                            onCambia = { saldature = it },
                        )
                    }

                    if (problemi.isNotEmpty()) {
                        Spacer(Modifier.height(16.dp))
                        Box(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.errorContainer).padding(12.dp),
                        ) {
                            Text(
                                problemi.joinToString("\n"), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }

                    Spacer(Modifier.height(20.dp))
                    Button(onClick = { salva() }, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                        Text(if (esistente == null) "Salva (Invio)" else "Salva modifiche (Invio)")
                    }
                    if (esistente != null) {
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = { confermaCancellazione = true },
                            modifier = Modifier.fillMaxWidth().height(44.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        ) {
                            Text("Elimina questo movimento", color = MaterialTheme.colorScheme.error)
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                }
            }
        }
    }
}

@Composable
private fun CampoScelta(etichetta: String, valore: String?, valoreVuoto: String? = null, onClick: () -> Unit) {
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

private fun trovaCategoria(albero: List<CategoryNode>, id: String?): CategoryNode? {
    if (id == null) return null
    albero.forEach { f -> if (f.id == id) return f; f.children.forEach { if (it.id == id) return it } }
    return null
}

private fun leggiImportoTesto(testo: String, valuta: String, decimali: Int = 2): Long? =
    valutaEspressione(testo, valuta, decimali)

private fun potenzaDieci(decimali: Int): Double {
    var p = 1.0
    repeat(decimali) { p *= 10 }
    return p
}

@Composable
internal fun SelettoreContoDialog(
    gruppi: List<AccountGroup>,
    escluso: String?,
    titolo: String,
    onScegli: (AccountView) -> Unit,
    onChiudi: () -> Unit,
) {
    var cerca by remember { mutableStateOf("") }
    val visibili = remember(gruppi, escluso, cerca) {
        val base = if (escluso == null) gruppi
        else gruppi.map { it.copy(accounts = it.accounts.filterNot { c -> c.id == escluso }) }
        if (cerca.isBlank()) base.filter { it.accounts.isNotEmpty() }
        else base.map { it.copy(accounts = it.accounts.filter { c -> c.name.contains(cerca, ignoreCase = true) }) }.filter { it.accounts.isNotEmpty() }
    }
    Dialog(onDismissRequest = onChiudi) {
        Surface(Modifier.widthIn(min = 380.dp, max = 460.dp).heightIn(max = 580.dp), shape = RoundedCornerShape(12.dp)) {
            Column(Modifier.padding(20.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(titolo, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    TextButton(onClick = onChiudi) { Text("Chiudi") }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = cerca,
                    onValueChange = { cerca = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Cerca conto...", style = MaterialTheme.typography.bodyMedium) },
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
                LazyColumn(Modifier.fillMaxWidth()) {
                    visibili.forEach { gruppo ->
                        item { Text(gruppo.typeName.uppercase(), Modifier.padding(top = 12.dp, bottom = 4.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        items(gruppo.accounts, key = { it.id }) { conto ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).clickable { onScegli(conto) }.padding(horizontal = 6.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    conto.name,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f).padding(end = 12.dp),
                                    softWrap = true,
                                )
                                Text(
                                    importo(conto.balance, conto.currency, conto.currency),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                    if (visibili.isEmpty()) {
                        item {
                            Text(
                                "Nessun conto trovato",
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

@Composable
internal fun SelettoreValutaDialog(valute: List<Currency>, onScegli: (String) -> Unit, onChiudi: () -> Unit) {
    var cerca by remember { mutableStateOf("") }
    val trovate = remember(cerca, valute) {
        if (cerca.isBlank()) valute
        else valute.filter { it.code.contains(cerca, true) || it.name.contains(cerca, true) }
    }
    Dialog(onDismissRequest = onChiudi) {
        Surface(Modifier.widthIn(min = 380.dp, max = 460.dp).heightIn(max = 560.dp), shape = RoundedCornerShape(12.dp)) {
            Column(Modifier.padding(20.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Valuta", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    TextButton(onClick = onChiudi) { Text("Chiudi") }
                }
                OutlinedTextField(cerca, { cerca = it }, Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 6.dp), singleLine = true, placeholder = { Text("Cerca…") })
                LazyColumn(Modifier.fillMaxWidth()) {
                    items(trovate, key = { it.code }) { v ->
                        Row(
                            Modifier.fillMaxWidth().clickable { onScegli(v.code) }.padding(vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column { Text(v.code, fontWeight = FontWeight.Medium); Text(v.name, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            v.symbol?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SelettoreTagDialog(tutti: List<TagNode>, scelti: Set<String>, onConferma: (Set<String>) -> Unit, onChiudi: () -> Unit) {
    var selezione by remember { mutableStateOf(scelti) }
    Dialog(onDismissRequest = onChiudi) {
        Surface(Modifier.widthIn(min = 340.dp, max = 420.dp).heightIn(max = 500.dp), shape = RoundedCornerShape(12.dp)) {
            Column(Modifier.padding(20.dp)) {
                Text("Tag", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false)) {
                    items(tutti, key = { it.id }) { t ->
                        val scelto = t.id in selezione
                        Row(
                            Modifier.fillMaxWidth().clickable { selezione = if (scelto) selezione - t.id else selezione + t.id }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(if (scelto) "☑" else "☐", Modifier.padding(end = 10.dp))
                            Text(t.name)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onChiudi) { Text("Annulla") }
                    Button(onClick = { onConferma(selezione) }) { Text("Conferma") }
                }
            }
        }
    }
}

@Composable
private fun DialogoImportoDesktop(titolo: String, iniziale: String, onAnnulla: () -> Unit, onConferma: (String) -> Unit) {
    var testo by remember { mutableStateOf(iniziale) }
    AlertDialog(
        onDismissRequest = onAnnulla,
        title = { Text(titolo) },
        text = { OutlinedTextField(testo, { testo = it }, Modifier.fillMaxWidth(), singleLine = true) },
        confirmButton = { TextButton(onClick = { onConferma(testo) }) { Text("Correggi") } },
        dismissButton = { TextButton(onClick = onAnnulla) { Text("Annulla") } },
    )
}

@Composable
private fun DialogoPersonaVeloce(onAnnulla: () -> Unit, onCrea: (String) -> List<String>) {
    var nome by remember { mutableStateOf("") }
    var problemi by remember { mutableStateOf<List<String>>(emptyList()) }
    AlertDialog(
        onDismissRequest = onAnnulla,
        title = { Text("Chi ti deve indietro") },
        text = {
            Column {
                OutlinedTextField(nome, { nome = it; problemi = emptyList() }, Modifier.fillMaxWidth(), label = { Text("Nome") }, singleLine = true)
                if (problemi.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(problemi.joinToString("\n"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = { TextButton(onClick = { problemi = onCrea(nome) }) { Text("Aggiungi") } },
        dismissButton = { TextButton(onClick = onAnnulla) { Text("Annulla") } },
    )
}

@Composable
private fun SchedaRimborsoDesktop(
    attivo: Boolean,
    persone: List<PersonNode>,
    personaId: String?,
    atteso: String,
    importoSpesa: Long,
    onAttivoCambia: (Boolean) -> Unit,
    onPersonaCambia: (String) -> Unit,
    onAttesoCambia: (String) -> Unit,
    onNuovaPersona: () -> Unit,
) {
    var menuPersone by remember { mutableStateOf(false) }
    val persona = persone.firstOrNull { it.id == personaId }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Row(
                Modifier.fillMaxWidth().clickable { onAttivoCambia(!attivo) },
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Da farsi rimborsare", fontWeight = FontWeight.Medium)
                    Text("Chi ti deve indietro questa spesa, e quanto.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(if (attivo) "☑" else "☐")
            }
            if (attivo) {
                Spacer(Modifier.height(10.dp))
                Box {
                    Row(
                        Modifier.fillMaxWidth().clickable { menuPersone = true }.padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Chi", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(persona?.name ?: "Scegli", color = if (persona != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error)
                    }
                    DropdownMenu(expanded = menuPersone, onDismissRequest = { menuPersone = false }) {
                        persone.forEach { p -> DropdownMenuItem(text = { Text(p.name) }, onClick = { menuPersone = false; onPersonaCambia(p.id) }) }
                        if (persone.isNotEmpty()) HorizontalDivider()
                        DropdownMenuItem(text = { Text("Aggiungi una persona…") }, onClick = { menuPersone = false; onNuovaPersona() })
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = atteso, onValueChange = onAttesoCambia,
                    label = { Text("Quanto ti torna") }, placeholder = { Text(importo(importoSpesa)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun SchedaSaldatureDesktop(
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
                    Text(if (scelto) "☑" else "☐", Modifier.padding(end = 10.dp))
                    Text("${credito.personName} · ${credito.note?.takeIf { it.isNotBlank() } ?: "senza nota"}", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    Text(importo(scelti[credito.id] ?: credito.remaining), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun DialogoVoceDesktop(
    voce: LineDraft,
    conti: List<AccountView>,
    categorie: List<CategoryNode>,
    decimali: Int,
    entrata: Boolean,
    onAnnulla: () -> Unit,
    onElimina: (() -> Unit)?,
    onConferma: (LineDraft) -> Unit,
) {
    var contoId by remember { mutableStateOf(voce.accountId.ifBlank { null }) }
    var categoriaId by remember { mutableStateOf(voce.categoryId) }
    var testoImporto by remember {
        mutableStateOf(
            if (voce.amount != 0L) importo(kotlin.math.abs(voce.amount), voce.currency, voce.currency, decimali) else ""
        )
    }
    var nota by remember { mutableStateOf(voce.note.orEmpty()) }
    var menuConti by remember { mutableStateOf(false) }
    var menuCategorie by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onAnnulla) {
        Surface(Modifier.widthIn(min = 360.dp, max = 420.dp), shape = RoundedCornerShape(12.dp)) {
            Column(Modifier.padding(20.dp)) {
                Text("Voce", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(testoImporto, { testoImporto = it }, Modifier.fillMaxWidth(), label = { Text("Importo") }, singleLine = true)
                Spacer(Modifier.height(8.dp))
                Box {
                    OutlinedTextField(
                        conti.firstOrNull { it.id == contoId }?.name ?: "", {}, Modifier.fillMaxWidth().clickable { menuConti = true },
                        label = { Text("Conto") }, readOnly = true, singleLine = true,
                    )
                    DropdownMenu(menuConti, { menuConti = false }) {
                        conti.forEach { c -> DropdownMenuItem(text = { Text(c.name) }, onClick = { contoId = c.id; menuConti = false }) }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Box {
                    OutlinedTextField(
                        trovaCategoria(categorie, categoriaId)?.name ?: "", {}, Modifier.fillMaxWidth().clickable { menuCategorie = true },
                        label = { Text("Categoria") }, readOnly = true, singleLine = true,
                    )
                    DropdownMenu(menuCategorie, { menuCategorie = false }) {
                        categorie.forEach { f ->
                            DropdownMenuItem(text = { Text(f.name, fontWeight = FontWeight.SemiBold) }, onClick = { categoriaId = f.id; menuCategorie = false })
                            f.children.forEach { c -> DropdownMenuItem(text = { Text("  ${c.name}") }, onClick = { categoriaId = c.id; menuCategorie = false }) }
                        }
                    }
                }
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
                            onConferma(
                                voce.copy(
                                    accountId = contoId.orEmpty(), categoryId = categoriaId,
                                    amount = if (entrata) imp else -imp, note = nota.ifBlank { null },
                                )
                            )
                        }) { Text("Salva") }
                    }
                }
            }
        }
    }
}
