package it.mybudget.android

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.mybudget.core.account.AccountView
import it.mybudget.core.cercando
import it.mybudget.core.claim.ClaimResult
import it.mybudget.core.claim.PersonDraft
import it.mybudget.core.db.Category
import it.mybudget.core.model.CategoryKind
import it.mybudget.core.model.TxnKind
import it.mybudget.core.model.Money
import it.mybudget.core.txn.Calcolatrice
import it.mybudget.core.txn.LineDraft
import it.mybudget.core.txn.SaveResult
import it.mybudget.core.txn.TransactionDraft
import kotlinx.datetime.LocalDate

/**
 * Inserimento e modifica di un movimento.
 *
 * Le scelte - conto, categoria, data - stanno in tre righe incolonnate invece
 * che in una fila di pastiglie da scorrere: sono tre cose diverse, e messe in
 * riga sembravano la stessa. Ogni riga dice cosa chiede a sinistra e cosa hai
 * scelto a destra, cosi' si vede a colpo d'occhio cosa manca ancora.
 *
 * Conto e categoria partono vuoti e vanno scelti. Prima arrivavano precompilati
 * con quelli dell'ultima volta, ed e' cosi' che nello storico sono finiti
 * sessanta acquisti nella categoria sbagliata senza che nessuno se ne accorgesse.
 */
@Composable
fun EditorTransazione(
    container: AppContainer,
    transazioneDaModificare: String?,
    dataProposta: LocalDate,
    /**
     * Che movimento nasce toccando il +: quello della sezione che si stava
     * guardando nella home. Prima era sempre una spesa, e chi stava sulle
     * entrate doveva correggere il tipo tutte le volte.
     */
    tipoProposto: TxnKind = TxnKind.EXPENSE,
    /**
     * Il conto su cui nasce un movimento nuovo, scelto nelle impostazioni.
     * Nullo per non proporne nessuno, che e' come si comportava prima.
     */
    contoPredefinito: String? = null,
    onChiudi: () -> Unit,
    /** Porta su un altro movimento: le spese che questa entrata ha rimborsato. */
    onApriAltro: (String) -> Unit = {},
) {
    val esistente = remember(transazioneDaModificare) {
        transazioneDaModificare?.let { container.transactions.load(it) }
    }

    var tipo by remember { mutableStateOf(esistente?.kind ?: tipoProposto) }

    val gruppiConti = remember { container.accounts.activeAccountGroups() }
    val conti = remember(gruppiConti) { gruppiConti.flatMap { it.accounts } }
    val categorie = remember(tipo) {
        val genere = if (tipo == TxnKind.INCOME) CategoryKind.INCOME else CategoryKind.EXPENSE
        container.db.categoryQueries.selectAllCategories(container.ledgerId).executeAsList()
            .filter { it.kind == genere.code }
    }
    val ultimaData = remember { container.suggestions.lastEnteredDate() }

    val calc = remember(esistente) {
        Calcolatrice(esistente?.lines?.firstOrNull()?.amount?.let { kotlin.math.abs(it) } ?: 0)
    }
    var versioneCalc by remember { mutableIntStateOf(0) }
    var revisioneCrediti by remember { mutableIntStateOf(0) }

    var data by remember { mutableStateOf(esistente?.date ?: dataProposta) }
    var nota by remember { mutableStateOf(esistente?.note.orEmpty()) }
    // Su un movimento che esiste gia' vince il suo conto; su uno nuovo, quello
    // predefinito. Non e' l'ultimo usato precompilato in silenzio - quello ha
    // riempito lo storico di movimenti sul conto sbagliato - ma un conto scelto
    // una volta apposta, sapendo che verra' proposto sempre.
    var contoId by remember {
        mutableStateOf(esistente?.lines?.firstOrNull()?.accountId ?: contoPredefinito)
    }
    var contoDestinazione by remember { mutableStateOf(esistente?.lines?.getOrNull(1)?.accountId) }
    var categoriaId by remember { mutableStateOf(esistente?.lines?.firstOrNull()?.categoryId) }

    val contoScelto = conti.firstOrNull { it.id == contoId }
    val arrivoScelto = conti.firstOrNull { it.id == contoDestinazione }

    // La valuta: parte da quella del conto scelto e lo segue finche' non si
    // sceglie a mano quella di una ricevuta pagata in un'altra moneta. Una
    // volta toccata smette di seguire: cambiando conto dopo, chi ha gia'
    // scelto "USD" a mano non se la vede rimettere a "EUR" in silenzio.
    val valutaLedger = remember { container.accounts.baseCurrency() }
    val elencoValute = remember { container.accounts.currencies() }
    var valuta by remember(esistente) {
        mutableStateOf(esistente?.lines?.firstOrNull()?.currency ?: contoScelto?.currency ?: valutaLedger)
    }
    var valutaManuale by remember(esistente) { mutableStateOf(false) }
    var selettoreValuta by remember { mutableStateOf(false) }

    // Il tasso di riferimento, dalla valuta scelta a quella del registro: serve
    // a proporre la conversione, non a deciderla - resta sempre possibile
    // correggerla a mano, ed e' l'unica strada quando la BCE non pubblica
    // quella valuta.
    var tassoRiferimento by remember { mutableStateOf<Double?>(null) }
    LaunchedEffect(valuta, data, valutaLedger) {
        tassoRiferimento = if (valuta == valutaLedger) null
        else container.exchangeRates.rate(data, valuta, valutaLedger)
    }

    // Lo stesso, ma verso la valuta del conto di arrivo: serve solo ai
    // giroconti fra conti in due monete diverse.
    var tassoArrivo by remember { mutableStateOf<Double?>(null) }
    LaunchedEffect(valuta, arrivoScelto?.currency, data, tipo) {
        val destinazione = arrivoScelto?.currency
        tassoArrivo = if (tipo != TxnKind.TRANSFER || destinazione == null || destinazione == valuta) null
        else container.exchangeRates.rate(data, valuta, destinazione)
    }

    // Le correzioni a mano, quando il tasso proposto non va bene o manca.
    var baseManuale by remember(esistente) { mutableStateOf<String?>(null) }
    var arrivoManuale by remember(esistente) { mutableStateOf<String?>(null) }
    var correzioneBase by remember { mutableStateOf(false) }
    var correzioneArrivo by remember { mutableStateOf(false) }

    // I tag. Archiviati esclusi da quelli che si possono mettere, ma non da
    // quelli gia' messi: un movimento del 2022 taggato "viaggio USA 2022" deve
    // continuare a mostrarlo - e a portarselo dietro al salvataggio - anche
    // dopo che quel tag e' stato messo via.
    val tutteLeEtichette = remember { container.categories.tags(includeArchived = true) }
    val etichetteVive = remember(tutteLeEtichette) { tutteLeEtichette.filter { !it.archived } }
    var tagScelti by remember(esistente) { mutableStateOf(esistente?.tagIds.orEmpty()) }
    var selettoreTag by remember { mutableStateOf(false) }

    // Le voci oltre la prima. Quasi sempre vuota - un movimento ha una riga
    // sola - ma non sempre: gli split ricostruiti dall'import ne hanno diverse,
    // e l'entrata di un rimborso nasce con una riga per spesa rimborsata piu'
    // una per l'eventuale extra. Prima di questa lista l'editor leggeva solo la
    // prima riga e al salvataggio riscriveva quella: aprire una di quelle
    // transazioni e premere Salva faceva sparire il resto, e con lui dei soldi.
    var voci by remember(esistente) {
        mutableStateOf(
            if (esistente?.kind == TxnKind.TRANSFER) emptyList()
            else esistente?.lines.orEmpty().drop(1)
        )
    }
    var voceAperta by remember { mutableStateOf<VoceInModifica?>(null) }

    // I tassi dalla valuta scelta verso ognuna delle monete dei conti
    // coinvolti: il saldo somma "amount" cosi' com'e', senza guardare la
    // moneta, quindi ogni riga deve arrivare gia' scritta nella valuta DEL
    // SUO conto - non in quella scelta per il movimento, che puo' essere
    // diversa quando si paga uno scontrino in una moneta con una carta in
    // un'altra. Una mappa e non un valore solo perche' uno split puo'
    // toccare conti in monete diverse fra loro.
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

    /** L'importo, digitato in [valuta], riscritto nella moneta di un conto. */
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

    // Le spese che questa entrata sta rimborsando. Si legge dalle saldature e
    // non dalle righe: le righe portano un testo, le saldature sanno quale
    // credito hanno chiuso.
    val rimborsate = remember(esistente, revisioneCrediti) {
        esistente?.id?.let { container.claims.reimbursedBy(it) }.orEmpty()
    }

    // I crediti: la marcatura su una spesa, le saldature su un'entrata.
    val persone = remember(revisioneCrediti) { container.claims.people(includeArchived = false) }
    val creditiAperti = remember(revisioneCrediti) { container.claims.claims().filter { it.isOpen } }
    val creditoEsistente = remember(esistente) {
        esistente?.id?.let { txn ->
            container.db.txnQueries.selectLinesOfTxn(txn).executeAsList().firstOrNull()
                ?.let { container.claims.claimOfLine(it.id) }
        }
    }
    var rimborso by remember(esistente) {
        mutableStateOf(
            if (creditoEsistente == null) Rimborso()
            else Rimborso(
                attivo = true,
                personaId = creditoEsistente.personId,
                atteso = Money(creditoEsistente.expected, "EUR").format(),
            )
        )
    }
    var saldature by remember(esistente) { mutableStateOf(emptyMap<String, Long>()) }
    var nuovaPersona by remember { mutableStateOf(false) }

    var selettoreCategorie by remember { mutableStateOf(false) }
    var selettoreConti by remember { mutableStateOf<Int?>(null) }
    var selettoreData by remember { mutableStateOf(false) }
    var confermaCancellazione by remember { mutableStateOf(false) }
    var problemi by remember { mutableStateOf<List<String>>(emptyList()) }

    // Qualcosa e' cambiato rispetto a quando l'editor si e' aperto: su un
    // movimento nuovo basta che ci sia scritto qualcosa, su uno esistente si
    // confronta con quello che c'era. Serve a decidere se indietro deve
    // chiedere conferma o puo' chiudere senza fare domande.
    var confermaUscita by remember { mutableStateOf(false) }
    val modificato = remember(
        tipo, data, nota, contoId, contoDestinazione, categoriaId, voci, tagScelti,
        rimborso, saldature, versioneCalc, valuta, valutaManuale, baseManuale, arrivoManuale,
    ) {
        if (esistente == null) {
            nota.isNotBlank() || contoId != contoPredefinito || categoriaId != null ||
                calc.value != 0L || voci.isNotEmpty() || tagScelti.isNotEmpty() ||
                rimborso.attivo || saldature.isNotEmpty() || valutaManuale
        } else {
            val importoIniziale = esistente.lines.firstOrNull()?.amount?.let { kotlin.math.abs(it) } ?: 0L
            tipo != esistente.kind || data != esistente.date || nota != esistente.note ||
                contoId != esistente.lines.firstOrNull()?.accountId ||
                contoDestinazione != esistente.lines.getOrNull(1)?.accountId ||
                categoriaId != esistente.lines.firstOrNull()?.categoryId ||
                calc.value != importoIniziale ||
                voci != esistente.lines.drop(1) ||
                tagScelti != esistente.tagIds ||
                rimborso.attivo != (creditoEsistente != null) ||
                saldature.isNotEmpty()
        }
    }

    val suggerimenti = remember(nota, tipo) {
        if (nota.length < 2) emptyList() else container.suggestions.notes(nota, tipo, limite = 3)
    }

    // Quanto vale in valuta base l'importo scritto in [valuta]: la correzione a
    // mano vince sempre, poi il tasso scaricato, e se manca anche quello -
    // valuta che la BCE non pubblica - resta l'importo cosi' com'e', invariato.
    fun baseAutomatica(importoValuta: Long): Long? =
        if (valuta == valutaLedger) importoValuta
        else tassoRiferimento?.let { container.exchangeRates.convert(importoValuta, it, valuta, valutaLedger) }

    fun baseEffettiva(importoValuta: Long): Long =
        baseManuale?.let { leggiImporto(it, valutaLedger, container.exchangeRates.decimalsOf(valutaLedger)) }
            ?: baseAutomatica(importoValuta) ?: importoValuta

    fun tassoApplicato(importoValuta: Long, base: Long): Double? {
        if (valuta == valutaLedger || importoValuta == 0L) return null
        val decValuta = container.exchangeRates.decimalsOf(valuta)
        val decBase = container.exchangeRates.decimalsOf(valutaLedger)
        val maggioreValuta = importoValuta.toDouble() / potenzaDieci(decValuta)
        val maggioreBase = base.toDouble() / potenzaDieci(decBase)
        return maggioreBase / maggioreValuta
    }

    /**
     * Le voci oltre la prima: stessa valuta base della prima - uno scontrino
     * diviso e' pagato in un posto solo - ma ognuna riscritta nella moneta del
     * SUO conto, che puo' avere la sua carta e quindi la sua valuta.
     */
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

    fun costruisci(): TransactionDraft {
        val importo = calc.value
        val righe = when (tipo) {
            // Un giroconto ha esattamente due righe, una per conto: non si
            // divide, e le voci in piu' non lo riguardano. In valuta base le
            // due righe restano sempre esattamente opposte, qualunque sia
            // l'importo arrivato dall'altra parte: e' quello - non il cambio -
            // a dover tornare per forza. Ogni riga resta pero' nella moneta
            // del SUO conto: la destinazione la segue gia' per conto suo
            // (e' cosi' che [tassoArrivo] e [importoArrivo] nascono), l'origine
            // la insegue qui allo stesso modo di una spesa qualunque.
            TxnKind.TRANSFER -> {
                val valutaArrivo = arrivoScelto?.currency ?: valuta
                val baseOrigine = baseEffettiva(importo)
                val importoArrivo = when {
                    valutaArrivo == valuta -> importo
                    arrivoManuale != null -> leggiImporto(arrivoManuale!!, valutaArrivo, container.exchangeRates.decimalsOf(valutaArrivo)) ?: importo
                    else -> tassoArrivo?.let { container.exchangeRates.convert(importo, it, valuta, valutaArrivo) }
                        ?: importo
                }
                listOf(
                    rigaPerConto(contoId.orEmpty(), null, -1, importo, baseOrigine),
                    LineDraft(
                        contoDestinazione.orEmpty(), null, amount = importoArrivo,
                        currency = valutaArrivo, amountBase = baseOrigine,
                    ),
                )
            }

            TxnKind.INCOME -> {
                val base = baseEffettiva(importo)
                listOf(
                    rigaPerConto(
                        contoId.orEmpty(), categoriaId, 1, importo, base,
                        tassoApplicato(importo, base), tassoRiferimento,
                    )
                ) + vociInValuta()
            }

            else -> {
                val base = baseEffettiva(importo)
                listOf(
                    rigaPerConto(
                        contoId.orEmpty(), categoriaId, -1, importo, base,
                        tassoApplicato(importo, base), tassoRiferimento,
                    )
                ) + vociInValuta()
            }
        }
        return TransactionDraft(
            id = esistente?.id, kind = tipo, date = data, note = nota, lines = righe,
            tagIds = tagScelti,
        )
    }

    // Il tasto indietro deve riportare da dove si e' arrivati, non chiudere
    // l'applicazione: senza, un movimento a meta' si perde e si finisce fuori.
    // Se pero' c'e' qualcosa di scritto che non e' ancora salvato, prima si
    // chiede: uscire da qui senza salvare butta via quello che si e' fatto.
    BackHandler(enabled = true) {
        when {
            selettoreCategorie -> selettoreCategorie = false
            selettoreConti != null -> selettoreConti = null
            selettoreTag -> selettoreTag = false
            selettoreData -> selettoreData = false
            confermaCancellazione -> confermaCancellazione = false
            voceAperta != null -> voceAperta = null
            modificato -> confermaUscita = true
            else -> onChiudi()
        }
    }

    // I due selettori a tutto schermo servono sia la riga principale sia la
    // voce che si sta modificando. Chiudendosi, la finestra della voce torna da
    // sola: sta in [voceAperta], che nel frattempo non e' stata toccata.
    if (selettoreCategorie) {
        SelettoreCategorie(
            categorie = categorie,
            selezionata = voceAperta?.categoriaId ?: categoriaId,
            onScegli = { scelta ->
                val aperta = voceAperta
                if (aperta != null) voceAperta = aperta.copy(categoriaId = scelta)
                else categoriaId = scelta
                selettoreCategorie = false
            },
            onChiudi = { selettoreCategorie = false },
        )
        return
    }

    val qualeConto = selettoreConti
    if (qualeConto != null) {
        SelettoreConti(
            gruppi = gruppiConti,
            // Un giroconto sposta dei soldi da un conto a un altro: sullo
            // stesso non sposta niente, e' una riga che non cambia nessun
            // saldo. Il conto gia' usato dall'altra parte sparisce dall'elenco
            // invece di essere rifiutato al salvataggio: un errore che non si
            // puo' commettere non ha bisogno di un messaggio che lo spieghi.
            // Le voci di uno split non c'entrano: quelle stanno su un conto
            // qualunque, anche lo stesso della prima riga.
            escluso = when {
                voceAperta != null -> null
                tipo != TxnKind.TRANSFER -> null
                qualeConto == 0 -> contoDestinazione
                else -> contoId
            },
            selezionato = when {
                voceAperta != null -> voceAperta?.contoId
                qualeConto == 0 -> contoId
                else -> contoDestinazione
            },
            titolo = when {
                tipo != TxnKind.TRANSFER -> "Conto"
                qualeConto == 0 -> "Conto di partenza"
                else -> "Conto di arrivo"
            },
            onScegli = { scelta ->
                val aperta = voceAperta
                when {
                    aperta != null -> voceAperta = aperta.copy(contoId = scelta)
                    qualeConto == 0 -> {
                        contoId = scelta
                        if (!valutaManuale) {
                            valuta = conti.firstOrNull { it.id == scelta }?.currency ?: valuta
                        }
                    }
                    else -> contoDestinazione = scelta
                }
                selettoreConti = null
            },
            onChiudi = { selettoreConti = null },
        )
        return
    }

    if (selettoreTag) {
        SelettoreTag(
            tutti = etichetteVive,
            scelti = tagScelti,
            onConferma = { tagScelti = it; selettoreTag = false },
            onChiudi = { selettoreTag = false },
        )
        return
    }

    if (selettoreValuta) {
        SelettoreValuta(
            valute = elencoValute,
            selezionata = valuta,
            onScegli = {
                valuta = it
                valutaManuale = true
                baseManuale = null
                arrivoManuale = null
                selettoreValuta = false
            },
            onChiudi = { selettoreValuta = false },
        )
        return
    }

    if (correzioneBase) {
        DialogoImporto(
            titolo = "Importo in $valutaLedger",
            iniziale = baseManuale ?: baseAutomatica(calc.value.also { versioneCalc })
                ?.let { Money(it, valutaLedger).format(container.exchangeRates.decimalsOf(valutaLedger)) }.orEmpty(),
            onAnnulla = { correzioneBase = false },
            onConferma = { testo -> baseManuale = testo.ifBlank { null }; correzioneBase = false },
        )
    }

    if (correzioneArrivo) {
        val valutaArrivo = arrivoScelto?.currency ?: valuta
        DialogoImporto(
            titolo = "Arrivato in $valutaArrivo",
            iniziale = arrivoManuale
                ?: tassoArrivo?.let {
                    container.exchangeRates.convert(calc.value.also { versioneCalc }, it, valuta, valutaArrivo)
                }?.let { Money(it, valutaArrivo).format(container.exchangeRates.decimalsOf(valutaArrivo)) }.orEmpty(),
            onAnnulla = { correzioneArrivo = false },
            onConferma = { testo -> arrivoManuale = testo.ifBlank { null }; correzioneArrivo = false },
        )
    }

    if (selettoreData) {
        DialogoScegliData(
            corrente = data,
            ultimaInserita = ultimaData,
            onAnnulla = { selettoreData = false },
            onScelta = { data = it; selettoreData = false },
        )
    }

    if (nuovaPersona) {
        DialogoPersonaVeloce(
            onAnnulla = { nuovaPersona = false },
            onCrea = { nome ->
                when (val esito = container.claims.createPerson(PersonDraft(name = nome))) {
                    is ClaimResult.Saved -> {
                        rimborso = rimborso.copy(personaId = esito.id)
                        nuovaPersona = false
                        revisioneCrediti++
                        emptyList()
                    }
                    is ClaimResult.Invalid -> esito.problems
                }
            },
        )
    }

    voceAperta?.let { voce ->
        DialogoVoce(
            voce = voce,
            entrata = tipo == TxnKind.INCOME,
            nomeConto = conti.firstOrNull { it.id == voce.contoId }?.name,
            nomeCategoria = categorie.firstOrNull { it.id == voce.categoriaId }?.name,
            onCambia = { voceAperta = it },
            onScegliConto = { selettoreConti = 0 },
            onScegliCategoria = { selettoreCategorie = true },
            onAnnulla = { voceAperta = null },
            onElimina = voce.indice?.let { i ->
                { voci = voci.filterIndexed { j, _ -> j != i }; voceAperta = null }
            },
            onConferma = { riga ->
                voci = if (voce.indice == null) voci + riga
                else voci.mapIndexed { j, vecchia -> if (j == voce.indice) riga else vecchia }
                voceAperta = null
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
                }) { Text("Elimina", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confermaCancellazione = false }) { Text("Annulla") }
            },
        )
    }

    if (confermaUscita) {
        DialogoConfermaUscita(
            onScarta = { confermaUscita = false; onChiudi() },
            onAnnulla = { confermaUscita = false },
        )
    }

    // Quando si scrive la nota si apre la tastiera di sistema, che coprirebbe
    // sia il tastierino sia il pulsante Salva. In quel momento il tastierino
    // non serve - si sta scrivendo testo, non cifre - quindi sparisce e lascia
    // il posto al pulsante, che deve restare raggiungibile.
    val tastieraAperta = WindowInsets.ime.getBottom(LocalDensity.current) > 0

    val categoriaScelta = categorie.firstOrNull { it.id == categoriaId }

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().imePadding().padding(horizontal = 16.dp)) {

            Row(
                Modifier.fillMaxWidth().padding(top = 24.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = { if (modificato) confermaUscita = true else onChiudi() }) { Text("Annulla") }
                Text(
                    if (esistente == null) "Nuovo movimento" else "Modifica",
                    fontWeight = FontWeight.SemiBold,
                )
                if (esistente != null) {
                    TextButton(onClick = { confermaCancellazione = true }) { Text("Elimina") }
                } else {
                    Spacer(Modifier.size(72.dp))
                }
            }

            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Spacer(Modifier.height(4.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        TxnKind.EXPENSE to "Spesa",
                        TxnKind.INCOME to "Entrata",
                        TxnKind.TRANSFER to "Giroconto",
                    ).forEach { (k, etichetta) ->
                        FilterChip(
                            selected = tipo == k,
                            onClick = {
                                tipo = k
                                categoriaId = null
                                // Diventando giroconto, un conto di arrivo
                                // uguale a quello di partenza va tolto: era
                                // legittimo come conto di una spesa, qui no.
                                if (k == TxnKind.TRANSFER && contoDestinazione == contoId) {
                                    contoDestinazione = null
                                }
                            },
                            label = { Text(etichetta) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                // --- l'importo, la cosa piu' grande dello schermo ---
                Spacer(Modifier.height(18.dp))
                val simboloValuta = elencoValute.firstOrNull { it.code == valuta }?.symbol ?: valuta
                Box(Modifier.fillMaxWidth(), Alignment.Center) {
                    Text(
                        "${calc.display} $simboloValuta".also { versioneCalc },
                        fontSize = 44.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        color = when (tipo) {
                            TxnKind.INCOME -> verde()
                            TxnKind.TRANSFER -> MaterialTheme.colorScheme.onSurface
                            else -> MaterialTheme.colorScheme.error
                        },
                    )
                }
                // Con un movimento diviso il numero grande e' solo la prima
                // voce: senza dirlo si legge come l'importo di tutto.
                val importoAttuale = calc.value.also { versioneCalc }
                val totaleVoci = importoAttuale + voci.sumOf { kotlin.math.abs(it.amount) }
                Text(
                    when {
                        calc.hasPendingOperation -> "operazione in corso"
                        voci.isNotEmpty() -> "prima voce · in tutto ${importo(totaleVoci)}"
                        else -> " "
                    },
                    Modifier.fillMaxWidth(),
                    style = MaterialTheme.typography.labelSmall,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                // --- quanto muove davvero il conto, quando si digita in un'altra
                // valuta: e' questo l'importo che conta per il saldo, non quello
                // grande sopra, che resta quello dello scontrino.
                val valutaConto = contoScelto?.currency
                if (valutaConto != null && valuta != valutaConto) {
                    Text(
                        "= ${importo(importoNelConto(importoAttuale, valutaConto), valutaConto, valutaConto, container.exchangeRates.decimalsOf(valutaConto))} sul conto",
                        Modifier.fillMaxWidth(),
                        style = MaterialTheme.typography.labelMedium,
                        textAlign = TextAlign.Center,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                // --- il cambio, solo quando si sta scrivendo in un'altra valuta ---
                if (valuta != valutaLedger) {
                    val base = baseEffettiva(importoAttuale)
                    Row(
                        Modifier.fillMaxWidth().clickable { correzioneBase = true }.padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (tassoRiferimento == null && baseManuale == null)
                                "≈ ${importo(base, valutaLedger, valutaLedger, container.exchangeRates.decimalsOf(valutaLedger))} · nessun tasso, corretto a mano"
                            else "≈ ${importo(base, valutaLedger, valutaLedger, container.exchangeRates.decimalsOf(valutaLedger))}" +
                                if (baseManuale != null) " · corretto a mano" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("✎", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                }

                if (tipo == TxnKind.TRANSFER && arrivoScelto != null && arrivoScelto.currency != valuta) {
                    val importoArrivo = arrivoManuale?.let {
                        leggiImporto(it, arrivoScelto.currency, container.exchangeRates.decimalsOf(arrivoScelto.currency))
                    } ?: tassoArrivo?.let {
                        container.exchangeRates.convert(importoAttuale, it, valuta, arrivoScelto.currency)
                    }
                    Row(
                        Modifier.fillMaxWidth().clickable { correzioneArrivo = true }.padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (importoArrivo == null) "Nessun tasso per ${arrivoScelto.currency}: scrivi tu quanto arriva"
                            else "Arrivano ${importo(importoArrivo, arrivoScelto.currency, arrivoScelto.currency, container.exchangeRates.decimalsOf(arrivoScelto.currency))}" +
                                if (arrivoManuale != null) " · corretto a mano" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("✎", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                }

                // --- le scelte, una per riga ---
                Spacer(Modifier.height(10.dp))
                Card(Modifier.fillMaxWidth()) {
                    Column {
                        RigaScelta(
                            etichetta = if (tipo == TxnKind.TRANSFER) "Da" else "Conto",
                            valore = contoScelto?.name,
                            icona = contoScelto?.icon,
                            tinta = coloreDaHex(contoScelto?.color),
                            onClick = { selettoreConti = 0 },
                        )
                        HorizontalDivider(Modifier.padding(horizontal = 14.dp))
                        // La valuta segue il conto da sola finche' non la si
                        // tocca: sta qui perche' e' quello con cui si sta
                        // scrivendo il numero, non un dettaglio del conto.
                        RigaScelta(
                            etichetta = "Valuta",
                            valore = valuta,
                            icona = null,
                            tinta = null,
                            onClick = { selettoreValuta = true },
                        )
                        HorizontalDivider(Modifier.padding(horizontal = 14.dp))
                        if (tipo == TxnKind.TRANSFER) {
                            RigaScelta(
                                etichetta = "A",
                                valore = arrivoScelto?.name,
                                icona = arrivoScelto?.icon,
                                tinta = coloreDaHex(arrivoScelto?.color),
                                onClick = { selettoreConti = 1 },
                            )
                        } else {
                            RigaScelta(
                                etichetta = "Categoria",
                                valore = categoriaScelta?.name,
                                icona = categoriaScelta?.icon
                                    ?: iconaDellaFamiglia(categoriaScelta, categorie),
                                tinta = coloreDaHex(
                                    categoriaScelta?.color
                                        ?: coloreDellaFamiglia(categoriaScelta, categorie)
                                ),
                                onClick = { selettoreCategorie = true },
                            )
                        }
                        HorizontalDivider(Modifier.padding(horizontal = 14.dp))
                        RigaScelta(
                            etichetta = "Data",
                            valore = dataEstesa(data),
                            icona = null,
                            tinta = null,
                            onClick = { selettoreData = true },
                        )
                        // Il tag e' l'unica scelta che puo' restare vuota
                        // apposta, e per questo non e' in rosso quando manca:
                        // la maggior parte dei movimenti non ne ha nessuno.
                        HorizontalDivider(Modifier.padding(horizontal = 14.dp))
                        RigaScelta(
                            etichetta = "Tag",
                            valore = riassuntoTag(tagScelti, tutteLeEtichette),
                            valoreVuoto = "Nessuno",
                            icona = null,
                            tinta = null,
                            onClick = { selettoreTag = true },
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = nota,
                    onValueChange = { nota = it },
                    label = { Text("Nota") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                )

                // Con cinque anni di storico dentro, quasi sempre la nota che si
                // sta scrivendo esiste gia': accettandola arrivano anche categoria
                // e conto di quella volta.
                suggerimenti.forEach { s ->
                    Row(
                        Modifier.fillMaxWidth().padding(top = 8.dp).clickable {
                            nota = s.note
                            s.categoryId?.let { categoriaId = it }
                            s.accountId?.let {
                                contoId = it
                                // Su un giroconto il conto della volta scorsa
                                // puo' essere quello che qui e' gia' l'arrivo:
                                // resterebbero i due estremi uguali, che non e'
                                // uno spostamento.
                                if (tipo == TxnKind.TRANSFER && contoDestinazione == it) {
                                    contoDestinazione = null
                                }
                            }
                        },
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(s.note, style = MaterialTheme.typography.bodySmall)
                        Text(
                            "usata ${s.uses} volte",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                // --- le voci in piu', quando ce ne sono ---
                if (tipo != TxnKind.TRANSFER) {
                    Spacer(Modifier.height(12.dp))
                    SchedaVoci(
                        voci = voci,
                        entrata = tipo == TxnKind.INCOME,
                        primaVoce = calc.value.also { versioneCalc },
                        titoloPrimaVoce = categorie.firstOrNull { it.id == categoriaId }?.name,
                        nomeConto = { id -> conti.firstOrNull { it.id == id }?.name },
                        nomeCategoria = { id -> categorie.firstOrNull { it.id == id }?.name },
                        onApri = { indice ->
                            voceAperta = VoceInModifica.da(voci[indice], indice)
                        },
                        onAggiungi = {
                            voceAperta = VoceInModifica(
                                indice = null,
                                importo = "",
                                contoId = contoId,
                                categoriaId = null,
                                nota = "",
                            )
                        },
                    )
                }

                // --- che cosa sta rimborsando, quando rimborsa qualcosa ---
                if (rimborsate.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    SchedaSpeseRimborsate(
                        rimborsate = rimborsate,
                        totale = calc.value.also { versioneCalc } +
                            voci.sumOf { kotlin.math.abs(it.amount) },
                        onApriSpesa = onApriAltro,
                    )
                }

                if (tipo == TxnKind.EXPENSE) {
                    Spacer(Modifier.height(12.dp))
                    // Il credito nasce da una riga, non dalla transazione, ed e'
                    // il motivo per cui esiste: di una cena divisa si marca solo
                    // la parte degli altri. Qui pero' si puo' marcare solo la
                    // prima voce, quindi va detto invece di lasciarlo intuire.
                    if (voci.isNotEmpty()) {
                        Text(
                            "Vale per la prima voce, ${importo(calc.value.also { versioneCalc })}.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(4.dp))
                    }
                    SchedaRimborso(
                        stato = rimborso,
                        persone = persone,
                        importoSpesa = calc.value.also { versioneCalc },
                        onCambia = { rimborso = it },
                        onNuovaPersona = { nuovaPersona = true },
                    )
                }

                // I crediti che questa entrata gia' rimborsa restano fuori
                // dall'elenco: li segue [onTransactionChanged] quando cambia
                // l'importo, e riproporli qui vorrebbe dire assegnarli due volte.
                val daScegliere = remember(creditiAperti, rimborsate) {
                    val gia = rimborsate.map { it.claim.id }.toSet()
                    creditiAperti.filterNot { it.id in gia }
                }
                if (tipo == TxnKind.INCOME && daScegliere.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    SchedaSaldature(
                        aperti = daScegliere,
                        scelti = saldature,
                        importoEntrata = calc.value.also { versioneCalc } +
                            voci.sumOf { kotlin.math.abs(it.amount) },
                        giaImpegnato = rimborsate.sumOf { it.amount },
                        onCambia = { saldature = it },
                    )
                }

                if (problemi.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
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

                Spacer(Modifier.height(12.dp))
            }

            if (!tastieraAperta) {
                Tastierino(
                    onCifra = { calc.digit(it); versioneCalc++ },
                    onOperazione = { calc.operation(it); versioneCalc++ },
                    onUguale = { calc.equals(); versioneCalc++ },
                    onCancella = { calc.backspace(); versioneCalc++ },
                )
                Spacer(Modifier.height(10.dp))
            }
            Button(
                onClick = {
                    if (calc.hasPendingOperation) calc.equals()
                    when (val esito = container.transactions.save(costruisci())) {
                        is SaveResult.Saved -> {
                            val guai = salvaCrediti(
                                container = container,
                                txnId = esito.id,
                                tipo = tipo,
                                data = data,
                                rimborso = rimborso,
                                saldature = saldature,
                            )
                            if (guai.isEmpty()) {
                                container.autoSync.segnala()
                                onChiudi()
                            } else problemi = guai
                        }
                        is SaveResult.Invalid -> problemi = esito.problems
                    }
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) {
                Text(if (esistente == null) "Salva" else "Salva modifiche")
            }
            Spacer(Modifier.height(if (tastieraAperta) 8.dp else 20.dp))
        }
    }
}

/**
 * Una riga del blocco delle scelte: a sinistra cosa si chiede, a destra cosa si
 * e' scelto. Quando manca, il posto della risposta lo dice invece di restare
 * vuoto - una riga vuota si scambia per una riga gia' a posto.
 */
@Composable
private fun RigaScelta(
    etichetta: String,
    valore: String?,
    icona: String?,
    tinta: androidx.compose.ui.graphics.Color?,
    onClick: () -> Unit,
    /**
     * Cosa scrivere quando non e' stato scelto niente. Il rosso di "Scegli" e'
     * un avviso, e va bene per conto e categoria che servono per forza; per il
     * tag, che quasi sempre non c'e', sarebbe un allarme per una cosa normale.
     */
    valoreVuoto: String? = null,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            etichetta,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 12.dp),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End,
            modifier = Modifier.weight(1f, fill = false),
        ) {
            if (valore != null && icona != null) {
                IconaCategoria(icona, tinta ?: MaterialTheme.colorScheme.primary, dimensione = 26)
                Spacer(Modifier.width(8.dp))
            }
            Text(
                valore ?: valoreVuoto ?: "Scegli",
                fontWeight = if (valore != null) FontWeight.Medium else FontWeight.Normal,
                maxLines = 2,
                softWrap = true,
                color = when {
                    valore != null -> MaterialTheme.colorScheme.onSurface
                    valoreVuoto != null -> MaterialTheme.colorScheme.onSurfaceVariant
                    else -> MaterialTheme.colorScheme.error
                },
            )
            Spacer(Modifier.width(6.dp))
            Text("›", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Una sottocategoria non ha icona sua: prende quella della sua famiglia. */
private fun iconaDellaFamiglia(categoria: Category?, tutte: List<Category>): String? =
    categoria?.parent_id?.let { padre -> tutte.firstOrNull { it.id == padre }?.icon }

private fun coloreDellaFamiglia(categoria: Category?, tutte: List<Category>): String? =
    categoria?.parent_id?.let { padre -> tutte.firstOrNull { it.id == padre }?.color }

private fun potenzaDieci(decimali: Int): Double {
    var p = 1.0
    repeat(decimali) { p *= 10 }
    return p
}

/**
 * Tastierino numerico con le quattro operazioni.
 *
 * La spesa reale arriva spesso gia' in pezzi: "12,50 + 8" quando si divide un
 * conto. Senza calcolatrice, tocca farlo a mente prima di aprire l'app.
 */
@Composable
private fun Tastierino(
    onCifra: (Int) -> Unit,
    onOperazione: (Char) -> Unit,
    onUguale: () -> Unit,
    onCancella: () -> Unit,
) {
    val righe = listOf(
        listOf("7", "8", "9", "÷"),
        listOf("4", "5", "6", "×"),
        listOf("1", "2", "3", "−"),
        listOf("C", "0", "=", "+"),
    )
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        righe.forEach { riga ->
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                riga.forEach { tasto ->
                    val operatore = tasto in listOf("÷", "×", "−", "+", "=")
                    Card(
                        Modifier.weight(1f).height(54.dp).clickable {
                            when (tasto) {
                                "C" -> onCancella()
                                "=" -> onUguale()
                                "÷" -> onOperazione('/')
                                "×" -> onOperazione('*')
                                "−" -> onOperazione('-')
                                "+" -> onOperazione('+')
                                else -> onCifra(tasto.toInt())
                            }
                        },
                        colors = CardDefaults.cardColors(
                            containerColor = if (operatore)
                                MaterialTheme.colorScheme.secondaryContainer
                            else MaterialTheme.colorScheme.surfaceVariant,
                        ),
                    ) {
                        Box(Modifier.fillMaxSize(), Alignment.Center) {
                            Text(
                                tasto,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = if (operatore) FontWeight.Normal else FontWeight.Medium,
                                color = if (operatore) MaterialTheme.colorScheme.onSecondaryContainer
                                else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Le categorie con le loro icone, famiglia per famiglia.
 * Le sottocategorie ereditano icona e colore di chi le contiene.
 */
/**
 * La categoria, cercandola o scorrendola.
 *
 * Settanta categorie sono una lista lunga, e chi sta inserendo una spesa sa
 * gia' come si chiama quella che vuole: la casella in cima ci arriva in tre
 * lettere. Senza scriverci niente resta l'albero di prima, che e' il modo giusto
 * quando la categoria non la si ricorda ma la si riconosce.
 *
 * La ricerca non guarda accenti ne' maiuscole, e dice a quale famiglia
 * appartiene ogni risultato: "farmacia" da solo non direbbe se e' quella di
 * Salute o di un'altra parte.
 */
@Composable
fun SelettoreCategorie(
    categorie: List<Category>,
    selezionata: String?,
    onScegli: (String) -> Unit,
    onChiudi: () -> Unit,
) {
    var cerca by remember { mutableStateOf("") }
    val famiglie = categorie.filter { it.parent_id == null }
    val perId = remember(categorie) { categorie.associateBy { it.id } }

    // L'ordine - prima quelle che cominciano cosi' - e la tolleranza agli
    // accenti stanno nel core: qui era scritto a mano, ed era la stessa regola
    // che serve allo spostamento in blocco e alla schermata delle categorie.
    val trovate = remember(cerca, categorie) { cercando(categorie, cerca) { it.name } }

    Surface(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            item {
                IntestazioneSelettore("Categoria", onChiudi)
                CasellaRicerca(cerca) { cerca = it }
                Spacer(Modifier.height(6.dp))
            }

            if (cerca.isNotBlank()) {
                if (trovate.isEmpty()) {
                    item { NessunRisultato("Nessuna categoria si chiama così.") }
                }
                items(trovate, key = { it.id }) { trovata ->
                    val famiglia = trovata.parent_id?.let { perId[it] }
                    val tinta = coloreDaHex(trovata.color ?: famiglia?.color)
                        ?: MaterialTheme.colorScheme.primary
                    Card(
                        Modifier.fillMaxWidth().padding(vertical = 3.dp)
                            .clickable { onScegli(trovata.id) }
                    ) {
                        Row(
                            Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconaCategoria(trovata.icon ?: famiglia?.icon, tinta)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(
                                    trovata.name,
                                    fontWeight = if (trovata.id == selezionata) FontWeight.Bold
                                    else FontWeight.Medium,
                                )
                                famiglia?.let {
                                    Text(
                                        "in ${it.name}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
                return@LazyColumn
            }

            items(famiglie, key = { it.id }) { famiglia ->
                val figli = categorie.filter { it.parent_id == famiglia.id }
                val tinta = coloreDaHex(famiglia.color) ?: MaterialTheme.colorScheme.primary
                Column(Modifier.padding(vertical = 4.dp)) {
                    Card(Modifier.fillMaxWidth().clickable { onScegli(famiglia.id) }) {
                        Row(
                            Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconaCategoria(famiglia.icon, tinta)
                            Spacer(Modifier.width(12.dp))
                            Text(
                                famiglia.name,
                                fontWeight = if (famiglia.id == selezionata) FontWeight.Bold
                                else FontWeight.Medium,
                            )
                        }
                    }
                    figli.forEach { figlio ->
                        Row(
                            Modifier.fillMaxWidth().clickable { onScegli(figlio.id) }
                                .padding(start = 26.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconaCategoria(figlio.icon ?: famiglia.icon, tinta, dimensione = 24)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                figlio.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (figlio.id == selezionata) FontWeight.Bold
                                else FontWeight.Normal,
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
fun SelettoreConti(
    gruppi: List<it.mybudget.core.account.AccountGroup>,
    selezionato: String?,
    titolo: String,
    onScegli: (String) -> Unit,
    onChiudi: () -> Unit,
    /** Un conto da non offrire: l'altra meta' di un giroconto. */
    escluso: String? = null,
) {
    // I gruppi rimasti senza conti spariscono: un tipo con l'intestazione e
    // niente sotto sembra un elenco che non ha finito di caricare.
    val visibili = remember(gruppi, escluso) {
        if (escluso == null) gruppi
        else gruppi.map { g -> g.copy(accounts = g.accounts.filterNot { it.id == escluso }) }
            .filter { it.accounts.isNotEmpty() }
    }

    Surface(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            item { IntestazioneSelettore(titolo, onChiudi) }
            visibili.forEach { gruppo ->
                item(key = "tipo-${gruppo.typeId}") {
                    Text(
                        gruppo.typeName.uppercase(),
                        Modifier.padding(top = 14.dp, bottom = 4.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                items(gruppo.accounts, key = { it.id }) { conto ->
                    RigaContoScelta(conto, conto.id == selezionato) { onScegli(conto.id) }
                }
            }
        }
    }
}

@Composable
private fun RigaContoScelta(conto: AccountView, selezionato: Boolean, onClick: () -> Unit) {
    val tinta = coloreDaHex(conto.color) ?: MaterialTheme.colorScheme.primary
    Card(Modifier.fillMaxWidth().padding(vertical = 3.dp).clickable(onClick = onClick)) {
        Row(
            Modifier.padding(14.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.weight(1f).padding(end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PallinoConto(conto.icon, tinta)
                Spacer(Modifier.width(12.dp))
                Text(
                    conto.name,
                    fontWeight = if (selezionato) FontWeight.Bold else FontWeight.Normal,
                    modifier = Modifier.weight(1f),
                    softWrap = true,
                )
            }
            Text(
                importo(conto.balance, conto.currency, if (conto.currency == "EUR") "€" else conto.currency),
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                softWrap = false,
                color = if (conto.balance < 0) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Corregge a mano un importo convertito, quando il tasso proposto non va bene. */
@Composable
private fun DialogoImporto(
    titolo: String,
    iniziale: String,
    onAnnulla: () -> Unit,
    onConferma: (String) -> Unit,
) {
    var testo by remember { mutableStateOf(iniziale) }
    AlertDialog(
        onDismissRequest = onAnnulla,
        title = { Text(titolo) },
        text = {
            OutlinedTextField(
                value = testo,
                onValueChange = { testo = it },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
            )
        },
        confirmButton = { TextButton(onClick = { onConferma(testo) }) { Text("Correggi") } },
        dismissButton = { TextButton(onClick = onAnnulla) { Text("Annulla") } },
    )
}

/**
 * Scrive i crediti dopo che la transazione e' stata salvata.
 *
 * Viene dopo e non insieme perche' un credito ha bisogno dell'id della riga,
 * che esiste solo quando la transazione e' a database.
 *
 * @return i problemi da mostrare, vuoto se e' andata. La transazione resta
 *   salvata comunque: un credito che non si e' potuto scrivere e' un dato in
 *   piu' da sistemare, non un motivo per buttare via la spesa.
 */
private fun salvaCrediti(
    container: AppContainer,
    txnId: String,
    tipo: TxnKind,
    data: LocalDate,
    rimborso: Rimborso,
    saldature: Map<String, Long>,
): List<String> {
    val righe = container.db.txnQueries.selectLinesOfTxn(txnId).executeAsList()
    val prima = righe.firstOrNull() ?: return emptyList()
    val guai = mutableListOf<String>()

    if (tipo == TxnKind.EXPENSE) {
        if (rimborso.attivo) {
            val persona = rimborso.personaId
            if (persona == null) {
                guai += "Hai segnato la spesa da farsi rimborsare ma non hai detto da chi."
            } else {
                // Il credito e' in quello che si aspetta indietro: quanto e'
                // stato scritto sul conto, non quanto costava lo scontrino - i
                // due possono differire quando si paga in un'altra valuta, ed
                // e' il conto quello da cui i soldi rientrano davvero.
                val atteso = leggiImporto(rimborso.atteso) ?: kotlin.math.abs(prima.amount)
                val esito = container.claims.setClaimOnLine(prima.id, persona, atteso, data, prima.currency)
                if (esito is ClaimResult.Invalid) guai += esito.problems
            }
        } else {
            container.claims.removeClaimFromLine(prima.id)
        }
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

/** Aggiungere una persona senza uscire dall'editor. */
@Composable
private fun DialogoPersonaVeloce(onAnnulla: () -> Unit, onCrea: (String) -> List<String>) {
    var nome by remember { mutableStateOf("") }
    var problemi by remember { mutableStateOf<List<String>>(emptyList()) }

    AlertDialog(
        onDismissRequest = onAnnulla,
        title = { Text("Chi ti deve indietro") },
        text = {
            Column {
                OutlinedTextField(
                    value = nome,
                    onValueChange = { nome = it; problemi = emptyList() },
                    label = { Text("Nome") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (problemi.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        problemi.joinToString("\n"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = { problemi = onCrea(nome) }) { Text("Aggiungi") } },
        dismissButton = { TextButton(onClick = onAnnulla) { Text("Annulla") } },
    )
}
