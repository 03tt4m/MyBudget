@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
package it.mybudget.android

import it.mybudget.ui.*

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import it.mybudget.core.claim.DebitoreQuota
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
import it.mybudget.core.category.CategoryDraft
import it.mybudget.core.category.CategoryResult
import it.mybudget.core.category.TagDraft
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
import it.mybudget.core.home.oggi

/** Quota di spesa attribuita a un conto. */
data class ContoQuota(
    val contoId: String,
    val importoManuale: Long? = null,
)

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
    var revisioneCategorie by remember { mutableIntStateOf(0) }
    val categorie = remember(tipo, revisioneCategorie) {
        val genere = if (tipo == TxnKind.INCOME) CategoryKind.INCOME else CategoryKind.EXPENSE
        container.db.categoryQueries.selectAllCategories(container.ledgerId).executeAsList()
            .filter { it.kind == genere.code }
    }
    val ultimaData = remember { container.suggestions.lastEnteredDate() }

    val rimborsateInizio = remember(esistente) {
        esistente?.id?.let { container.claims.reimbursedBy(it) }.orEmpty()
    }
    val isRimborsoCumulativo = remember(esistente, rimborsateInizio) {
        esistente?.kind == TxnKind.INCOME && (rimborsateInizio.size > 1 || (rimborsateInizio.isNotEmpty() && (esistente.lines.size > 1)))
    }
    val contiDistinti = remember(esistente) {
        esistente?.lines?.map { it.accountId }?.distinct().orEmpty()
    }
    val isSpesaMultiContoEsistente = remember(esistente, contiDistinti) {
        esistente?.kind == TxnKind.EXPENSE && contiDistinti.size > 1
    }
    val totaleIniziale = remember(esistente, isRimborsoCumulativo, isSpesaMultiContoEsistente) {
        if (isRimborsoCumulativo || isSpesaMultiContoEsistente) {
            esistente?.lines.orEmpty().sumOf { kotlin.math.abs(it.amount) }
        } else {
            esistente?.lines?.firstOrNull()?.amount?.let { kotlin.math.abs(it) } ?: 0L
        }
    }

    val calc = remember(esistente) {
        Calcolatrice(totaleIniziale)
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
    var revisioneTag by remember { mutableIntStateOf(0) }
    val tutteLeEtichette = remember(revisioneTag) { container.categories.tags(includeArchived = true) }
    val etichetteVive = remember(tutteLeEtichette) { tutteLeEtichette.filter { !it.archived } }
    var tagScelti by remember(esistente) { mutableStateOf(esistente?.tagIds.orEmpty()) }
    var selettoreTag by remember { mutableStateOf(false) }

    var ripartizioneConti by remember(esistente) {
        mutableStateOf(
            if (isSpesaMultiContoEsistente && esistente != null) {
                esistente.lines.mapIndexed { index, riga ->
                    ContoQuota(
                        contoId = riga.accountId,
                        importoManuale = if (index == esistente.lines.lastIndex) null else kotlin.math.abs(riga.amount),
                    )
                }
            } else {
                emptyList<ContoQuota>()
            }
        )
    }
    var quotaInModifica by remember { mutableStateOf<Pair<Int, String>?>(null) }

    // Le voci oltre la prima. Quasi sempre vuota - un movimento ha una riga
    // sola - ma non sempre: gli split ricostruiti dall'import ne hanno diverse,
    // e l'entrata di un rimborso nasce con una riga per spesa rimborsata piu'
    // una per l'eventuale extra.
    var voci by remember(esistente) {
        mutableStateOf(
            if (esistente?.kind == TxnKind.TRANSFER || isRimborsoCumulativo || isSpesaMultiContoEsistente) emptyList()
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
    LaunchedEffect(valuta, data, contoScelto?.currency, arrivoScelto?.currency, voci, ripartizioneConti) {
        val serve = buildSet {
            contoScelto?.currency?.let { add(it) }
            if (tipo == TxnKind.TRANSFER) arrivoScelto?.currency?.let { add(it) }
            voci.forEach { v -> conti.firstOrNull { it.id == v.accountId }?.currency?.let { add(it) } }
            ripartizioneConti.forEach { rq -> conti.firstOrNull { it.id == rq.contoId }?.currency?.let { add(it) } }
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
    val creditiEsistenti = remember(esistente) {
        esistente?.id?.let { txn ->
            container.db.txnQueries.selectLinesOfTxn(txn).executeAsList().firstOrNull()
                ?.let { container.claims.claimsOfLine(it.id) }
        }.orEmpty()
    }
    var rimborso by remember(esistente) {
        mutableStateOf(
            if (creditiEsistenti.isEmpty()) Rimborso()
            else Rimborso(
                attivo = true,
                debitori = creditiEsistenti.map { c ->
                    DebitoreVoce(
                        personaId = c.personId,
                        valoreTesto = Money(c.expected, "EUR").format(),
                    )
                },
                modalita = ModalitaRipartizione.IMPORTO,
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
    // I modelli: solo su un movimento nuovo, dove servono a non riscrivere
    // "Affitto" tutti i mesi.
    var revisioneModelli by remember { mutableIntStateOf(0) }
    val modelli = remember(revisioneModelli) {
        if (esistente == null) container.modelli.modelli() else emptyList()
    }
    var dialogoModello by remember { mutableStateOf(false) }
    var modelloDaEliminare by remember { mutableStateOf<it.mybudget.core.txn.Modello?>(null) }
    // Conta come uso solo se poi si salva: un tocco annullato non e' un uso.
    var modelloApplicato by remember { mutableStateOf<String?>(null) }

    // Cambiare il conto di partenza si porta dietro la valuta (se non e'
    // stata scelta a mano) e le voci; un giroconto verso lo stesso conto non
    // ha senso, quindi l'arrivo uguale si toglie. Un posto solo, perche' ci
    // passano sia il selettore sia i modelli.
    fun cambiaConto(scelta: String) {
        contoId = scelta
        val valutaConto = conti.firstOrNull { it.id == scelta }?.currency ?: valuta
        if (!valutaManuale) valuta = valutaConto
        voci = voci.map { v -> v.copy(accountId = scelta, currency = valutaConto) }
        if (tipo == TxnKind.TRANSFER && contoDestinazione == scelta) contoDestinazione = null
    }

    // Riempie il modulo da un modello, come [cambiaConto] per il conto. Il tipo
    // prima di tutto, perche' la categoria dipende dal tipo.
    fun applicaModello(m: it.mybudget.core.txn.Modello) {
        modelloApplicato = m.id
        tipo = m.kind
        nota = m.note.orEmpty()
        contoDestinazione = m.toAccountId
        m.accountId?.let(::cambiaConto)
        categoriaId = m.categoryId
        m.amount?.let { centesimi ->
            calc.imposta(centesimi)
            versioneCalc++
        }
    }
    val modificato = remember(
        tipo, data, nota, contoId, contoDestinazione, categoriaId, voci, tagScelti,
        rimborso, saldature, versioneCalc, valuta, valutaManuale, baseManuale, arrivoManuale,
    ) {
        if (esistente == null) {
            nota.isNotBlank() || contoId != contoPredefinito || categoriaId != null ||
                calc.value != 0L || voci.isNotEmpty() || tagScelti.isNotEmpty() ||
                rimborso.attivo || saldature.isNotEmpty() || valutaManuale
        } else {
            val importoIniziale = totaleIniziale
            tipo != esistente.kind || data != esistente.date || nota != esistente.note ||
                contoId != esistente.lines.firstOrNull()?.accountId ||
                contoDestinazione != esistente.lines.getOrNull(1)?.accountId ||
                categoriaId != esistente.lines.firstOrNull()?.categoryId ||
                calc.value != importoIniziale ||
                voci != (if (esistente.kind == TxnKind.TRANSFER || isRimborsoCumulativo || isSpesaMultiContoEsistente) emptyList() else esistente.lines.drop(1)) ||
                tagScelti != esistente.tagIds ||
                rimborso.attivo != creditiEsistenti.isNotEmpty() ||
                saldature.isNotEmpty() ||
                ripartizioneConti.isNotEmpty() != isSpesaMultiContoEsistente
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
                if (isRimborsoCumulativo && esistente != null) {
                    esistente.lines.map { r ->
                        LineDraft(
                            accountId = contoId.orEmpty(),
                            categoryId = categoriaId ?: r.categoryId,
                            amount = r.amount,
                            currency = conti.firstOrNull { it.id == contoId }?.currency ?: r.currency,
                            note = r.note,
                        )
                    }
                } else {
                    val base = baseEffettiva(importo)
                    listOf(
                        rigaPerConto(
                            contoId.orEmpty(), categoriaId, 1, importo, base,
                            tassoApplicato(importo, base), tassoRiferimento,
                        )
                    ) + vociInValuta()
                }
            }

            else -> {
                if (ripartizioneConti.size > 1) {
                    val tot = calc.value
                    val sommaManuali = ripartizioneConti.dropLast(1).sumOf { it.importoManuale ?: 0L }
                    val residuo = (tot - sommaManuali).coerceAtLeast(0L)
                    ripartizioneConti.mapIndexed { index, cq ->
                        val quota = if (index == ripartizioneConti.lastIndex) residuo else (cq.importoManuale ?: 0L)
                        val base = baseEffettiva(quota)
                        rigaPerConto(
                            cq.contoId, categoriaId, -1, quota, base,
                            tassoApplicato(quota, base), tassoRiferimento,
                        )
                    }
                } else {
                    val base = baseEffettiva(importo)
                    listOf(
                        rigaPerConto(
                            contoId.orEmpty(), categoriaId, -1, importo, base,
                            tassoApplicato(importo, base), tassoRiferimento,
                        )
                    ) + vociInValuta()
                }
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
            quotaInModifica != null -> quotaInModifica = null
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
            piuUsate = remember(tipo) { container.suggestions.categoriePiuUsate(tipo, oggi()) },
            selezionata = voceAperta?.categoriaId ?: categoriaId,
            onScegli = { scelta ->
                val aperta = voceAperta
                if (aperta != null) voceAperta = aperta.copy(categoriaId = scelta)
                else categoriaId = scelta
                selettoreCategorie = false
            },
            onChiudi = { selettoreCategorie = false },
            onCrea = { nome, parentId ->
                val genere = if (tipo == TxnKind.INCOME) CategoryKind.INCOME else CategoryKind.EXPENSE
                val draft = CategoryDraft(name = nome, kind = genere, parentId = parentId)
                when (val esito = container.categories.createCategory(draft)) {
                    is CategoryResult.Saved -> {
                        revisioneCategorie++
                        val aperta = voceAperta
                        if (aperta != null) voceAperta = aperta.copy(categoriaId = esito.id)
                        else categoriaId = esito.id
                        selettoreCategorie = false
                        esito.id to emptyList()
                    }
                    is CategoryResult.Invalid -> null to esito.problems
                }
            },
        )
        return
    }

    val qualeConto = selettoreConti
    if (qualeConto != null) {
        val indiceRipartizione = if (qualeConto >= 10) qualeConto - 10 else null
        SelettoreConti(
            gruppi = gruppiConti,
            escluso = when {
                voceAperta != null -> null
                tipo != TxnKind.TRANSFER -> null
                qualeConto == 0 -> contoDestinazione
                else -> contoId
            },
            selezionato = when {
                voceAperta != null -> voceAperta?.contoId
                indiceRipartizione != null -> ripartizioneConti.getOrNull(indiceRipartizione)?.contoId
                qualeConto == 0 -> contoId
                else -> contoDestinazione
            },
            titolo = when {
                indiceRipartizione != null -> "Conto per la spesa"
                tipo != TxnKind.TRANSFER -> "Conto"
                qualeConto == 0 -> "Conto di partenza"
                else -> "Conto di arrivo"
            },
            onScegli = { scelta ->
                val aperta = voceAperta
                when {
                    aperta != null -> voceAperta = aperta.copy(contoId = scelta)
                    indiceRipartizione != null -> {
                        ripartizioneConti = ripartizioneConti.mapIndexed { idx, cq ->
                            if (idx == indiceRipartizione) cq.copy(contoId = scelta) else cq
                        }
                    }
                    qualeConto == 0 -> cambiaConto(scelta)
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
            onCrea = { nome ->
                val draft = TagDraft(name = nome)
                when (val esito = container.categories.createTag(draft)) {
                    is CategoryResult.Saved -> {
                        revisioneTag++
                        esito.id to emptyList()
                    }
                    is CategoryResult.Invalid -> null to esito.problems
                }
            },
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
                        rimborso = rimborso.copy(
                            debitori = rimborso.debitoriEffettivi + DebitoreVoce(esito.id),
                            personaId = null,
                        )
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

    if (dialogoModello) {
        var nome by remember { mutableStateOf(nota) }
        AlertDialog(
            onDismissRequest = { dialogoModello = false },
            title = { Text("Salva come modello") },
            text = {
                Column {
                    Text(
                        "Tipo, conto, categoria, nota e importo di adesso. Lascia l'importo a zero " +
                            "se cambia ogni volta.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(value = nome, onValueChange = { nome = it }, label = { Text("Nome") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(enabled = nome.isNotBlank(), onClick = {
                    container.modelli.salva(
                        it.mybudget.core.txn.TemplateDraft(
                            name = nome, kind = tipo, note = nota, accountId = contoId,
                            toAccountId = contoDestinazione, categoryId = categoriaId,
                            amount = calc.value.takeIf { it > 0 },
                        )
                    )
                    container.autoSync.segnala()
                    revisioneModelli++
                    dialogoModello = false
                }) { Text("Salva") }
            },
            dismissButton = { TextButton(onClick = { dialogoModello = false }) { Text("Annulla") } },
        )
    }
    modelloDaEliminare?.let { m ->
        AlertDialog(
            onDismissRequest = { modelloDaEliminare = null },
            title = { Text("Eliminare il modello \"${m.name}\"?") },
            text = { Text("I movimenti già fatti con questo modello restano.") },
            confirmButton = {
                Button(onClick = {
                    container.modelli.elimina(m.id)
                    container.autoSync.segnala()
                    revisioneModelli++
                    modelloDaEliminare = null
                }) { Text("Elimina") }
            },
            dismissButton = { TextButton(onClick = { modelloDaEliminare = null }) { Text("Annulla") } },
        )
    }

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
                    TextButton(onClick = { dialogoModello = true }) { Text("Salva modello") }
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

                if (modelli.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        modelli.forEach { m ->
                            Box(
                                Modifier.combinedClickable(
                                    onClick = { applicaModello(m) },
                                    onLongClick = { modelloDaEliminare = m },
                                )
                            ) {
                                androidx.compose.material3.AssistChip(
                                    onClick = {},
                                    enabled = false,
                                    label = { Text(m.name, maxLines = 1) },
                                    colors = androidx.compose.material3.AssistChipDefaults.assistChipColors(
                                        disabledLabelColor = MaterialTheme.colorScheme.onSurface,
                                    ),
                                )
                            }
                        }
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
                        isRimborsoCumulativo -> "rimborso cumulativo · in tutto ${importo(totaleIniziale)}"
                        ripartizioneConti.size > 1 -> "spesa su ${ripartizioneConti.size} conti · totale ${importo(calc.value)}"
                        voci.isNotEmpty() -> "voce principale · in tutto ${importo(totaleVoci)}"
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
                        if (tipo == TxnKind.EXPENSE && ripartizioneConti.size > 1) {
                            Row(
                                Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Spesa su più conti (${ripartizioneConti.size})", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    "Torna a conto singolo",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.clickable {
                                        contoId = ripartizioneConti.firstOrNull()?.contoId ?: contoId
                                        ripartizioneConti = emptyList()
                                    },
                                )
                            }
                            ripartizioneConti.forEachIndexed { idx, item ->
                                val c = conti.firstOrNull { it.id == item.contoId }
                                val isResiduo = (idx == ripartizioneConti.lastIndex)
                                val tot = calc.value
                                val sommaAltri = ripartizioneConti.filterIndexed { i, _ -> i != idx }
                                    .sumOf { it.importoManuale ?: 0L }
                                val quotaCalcolata = if (isResiduo) {
                                    (tot - sommaAltri).coerceAtLeast(0L)
                                } else {
                                    item.importoManuale ?: 0L
                                }
                                Row(
                                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(
                                        Modifier.weight(1f).clickable { selettoreConti = 10 + idx },
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        PallinoConto(c?.icon, coloreDaHex(c?.color) ?: MaterialTheme.colorScheme.primary)
                                        Spacer(Modifier.width(8.dp))
                                        Column {
                                            Text(c?.name ?: "Scegli conto", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                            Text(if (isResiduo) "Restante (calcolato)" else "Importo specifico", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            importo(quotaCalcolata),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.clip(RoundedCornerShape(4.dp)).clickable {
                                                quotaInModifica = idx to importo(quotaCalcolata)
                                            }.padding(horizontal = 6.dp, vertical = 4.dp),
                                        )
                                        IconButton(onClick = {
                                            val nuova = ripartizioneConti.filterIndexed { i, _ -> i != idx }
                                            if (nuova.size < 2) {
                                                contoId = nuova.firstOrNull()?.contoId ?: contoId
                                                ripartizioneConti = emptyList()
                                            } else {
                                                ripartizioneConti = nuova
                                            }
                                        }, modifier = Modifier.size(28.dp)) {
                                            Icon(Icons.Rounded.Delete, contentDescription = "Rimuovi", tint = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                                HorizontalDivider(Modifier.padding(horizontal = 14.dp))
                            }
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.Start,
                            ) {
                                TextButton(onClick = {
                                    val usato = ripartizioneConti.map { it.contoId }.toSet()
                                    val nuovo = conti.firstOrNull { it.id !in usato }?.id ?: conti.firstOrNull()?.id.orEmpty()
                                    ripartizioneConti = ripartizioneConti + ContoQuota(nuovo, null)
                                }) {
                                    Text("+ Aggiungi un altro conto", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        } else {
                            RigaScelta(
                                etichetta = if (tipo == TxnKind.TRANSFER) "Da" else "Conto",
                                valore = contoScelto?.name,
                                icona = contoScelto?.icon,
                                tinta = coloreDaHex(contoScelto?.color),
                                onClick = { selettoreConti = 0 },
                            )
                            if (tipo == TxnKind.EXPENSE) {
                                Row(
                                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 2.dp),
                                    horizontalArrangement = Arrangement.End,
                                ) {
                                    Text(
                                        "+ Spesa su più conti",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.clickable {
                                            val c1 = contoId ?: conti.firstOrNull()?.id.orEmpty()
                                            val c2 = conti.firstOrNull { it.id != c1 }?.id ?: c1
                                            val tot = calc.value
                                            val quota1 = if (tot > 0) (tot * 7) / 10 else null
                                            ripartizioneConti = listOf(
                                                ContoQuota(c1, quota1),
                                                ContoQuota(c2, null),
                                            )
                                        }.padding(bottom = 6.dp),
                                    )
                                }
                            }
                        }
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
                                val valutaConto = conti.firstOrNull { c -> c.id == it }?.currency ?: valuta
                                voci = voci.map { v -> v.copy(accountId = it, currency = valutaConto) }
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
                        titoloPrimaVoce = esistente?.lines?.firstOrNull()?.note?.takeIf { it.isNotBlank() }
                            ?: categorie.firstOrNull { it.id == categoriaId }?.name
                            ?: "Voce principale",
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
                    // la parte degli altri.
                    if (voci.isNotEmpty()) {
                        Text(
                            "Vale per la voce principale, ${importo(calc.value.also { versioneCalc })}.",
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
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.errorContainer)
                            .padding(14.dp),
                    ) {
                        Text(
                            problemi.joinToString("\n"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))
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
                                modelloApplicato?.let(container.modelli::usa)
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

        quotaInModifica?.let { (idx, importoIniziale) ->
            DialogoImporto(
                titolo = "Importo per ${conti.firstOrNull { it.id == ripartizioneConti.getOrNull(idx)?.contoId }?.name ?: "conto"}",
                iniziale = importoIniziale,
                onAnnulla = { quotaInModifica = null },
                onConferma = { nuovoTesto ->
                    val nuovo = leggiImporto(nuovoTesto) ?: 0L
                    ripartizioneConti = ripartizioneConti.mapIndexed { i, cq ->
                        if (i == idx) cq.copy(importoManuale = nuovo)
                        else cq
                    }
                    quotaInModifica = null
                },
            )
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
    /** Le categorie da proporre in cima, gia' in ordine: le piu' usate di recente. */
    piuUsate: List<String> = emptyList(),
    onScegli: (String) -> Unit,
    onChiudi: () -> Unit,
    onCrea: ((nome: String, parentId: String?) -> Pair<String?, List<String>>)? = null,
) {
    var cerca by remember { mutableStateOf("") }
    var dialogoNuovo by remember { mutableStateOf(false) }
    val famiglie = categorie.filter { it.parent_id == null }
    val perId = remember(categorie) { categorie.associateBy { it.id } }

    val trovate = remember(cerca, categorie) { cercando(categorie, cerca) { it.name } }

    if (dialogoNuovo && onCrea != null) {
        DialogoNuovaCategoriaVeloce(
            nomeIniziale = cerca,
            famiglie = famiglie,
            onAnnulla = { dialogoNuovo = false },
            onCrea = { nome, parentId ->
                val (nuovoId, errs) = onCrea(nome, parentId)
                if (nuovoId != null) {
                    dialogoNuovo = false
                }
                errs
            },
        )
    }

    Surface(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            item {
                IntestazioneSelettore("Categoria", onChiudi)
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.weight(1f)) {
                        CasellaRicerca(cerca) { cerca = it }
                    }
                    if (onCrea != null) {
                        Spacer(Modifier.width(8.dp))
                        TextButton(onClick = { dialogoNuovo = true }) {
                            Text("+ Nuova")
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
            }

            // Le piu' usate: un tocco, senza cercare ne' scorrere. Si sceglie
            // comunque a mano, non si preseleziona niente.
            val usate = piuUsate.mapNotNull { perId[it] }
            if (cerca.isBlank() && usate.isNotEmpty()) {
                item {
                    Text(
                        "Più usate",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp, bottom = 6.dp),
                    )
                    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                    androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(bottom = 10.dp),
                    ) {
                        usate.forEach { c ->
                            val famiglia = c.parent_id?.let { perId[it] }
                            val tinta = coloreDaHex(c.color ?: famiglia?.color) ?: MaterialTheme.colorScheme.primary
                            androidx.compose.material3.FilterChip(
                                selected = c.id == selezionata,
                                onClick = { onScegli(c.id) },
                                label = { Text(c.name, maxLines = 1) },
                                leadingIcon = { IconaCategoria(c.icon ?: famiglia?.icon, tinta, dimensione = 22) },
                            )
                        }
                    }
                }
            }

            if (cerca.isNotBlank()) {
                if (trovate.isEmpty()) {
                    item {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                            NessunRisultato("Nessuna categoria si chiama così.")
                            if (onCrea != null) {
                                Spacer(Modifier.height(6.dp))
                                Button(onClick = { dialogoNuovo = true }) {
                                    Text("+ Crea \"$cerca\"")
                                }
                            }
                        }
                    }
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
            val debitori = rimborso.debitoriEffettivi
            if (debitori.isEmpty()) {
                guai += "Hai segnato la spesa da farsi rimborsare ma non hai specificato chi."
            } else {
                val importoSpesa = kotlin.math.abs(prima.amount)
                val quoteMappa = calcolaQuoteRimborsi(importoSpesa, debitori, rimborso.modalita)
                val quoteDebitori = debitori.mapNotNull { d ->
                    val atteso = quoteMappa[d.personaId] ?: 0L
                    if (atteso > 0) DebitoreQuota(d.personaId, atteso) else null
                }
                if (quoteDebitori.isEmpty()) {
                    guai += "Le quote da farsi rimborsare devono essere maggiori di zero."
                } else {
                    val errs = container.claims.setClaimsOnLine(prima.id, quoteDebitori, data, prima.currency)
                    guai += errs
                }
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

/** Aggiungere una categoria senza uscire dall'editor. */
@Composable
private fun DialogoNuovaCategoriaVeloce(
    nomeIniziale: String,
    famiglie: List<Category>,
    onAnnulla: () -> Unit,
    onCrea: (nome: String, parentId: String?) -> List<String>,
) {
    var nome by remember { mutableStateOf(nomeIniziale) }
    var parentId by remember { mutableStateOf<String?>(null) }
    var menuFamiglie by remember { mutableStateOf(false) }
    var problemi by remember { mutableStateOf<List<String>>(emptyList()) }

    AlertDialog(
        onDismissRequest = onAnnulla,
        title = { Text("Nuova categoria") },
        text = {
            Column {
                OutlinedTextField(
                    value = nome,
                    onValueChange = { nome = it; problemi = emptyList() },
                    label = { Text("Nome categoria") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "Famiglia di appartenenza",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                Box {
                    val nomeFamiglia = famiglie.firstOrNull { it.id == parentId }?.name ?: "Nessuna (Famiglia principale)"
                    OutlinedTextField(
                        value = nomeFamiglia,
                        onValueChange = {},
                        readOnly = true,
                        trailingIcon = {
                            IconButton(onClick = { menuFamiglie = !menuFamiglie }) {
                                Icon(Icons.Default.ArrowDropDown, contentDescription = "Scegli famiglia")
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Box(
                        Modifier
                            .matchParentSize()
                            .clickable { menuFamiglie = true }
                    )
                    DropdownMenu(expanded = menuFamiglie, onDismissRequest = { menuFamiglie = false }) {
                        DropdownMenuItem(
                            text = { Text("Nessuna (Famiglia principale)") },
                            onClick = { parentId = null; menuFamiglie = false },
                        )
                        famiglie.forEach { f ->
                            DropdownMenuItem(
                                text = { Text(f.name) },
                                onClick = { parentId = f.id; menuFamiglie = false },
                            )
                        }
                    }
                }
                if (problemi.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        problemi.joinToString("\n"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val errs = onCrea(nome, parentId)
                problemi = errs
            }) { Text("Crea") }
        },
        dismissButton = { TextButton(onClick = onAnnulla) { Text("Annulla") } },
    )
}

