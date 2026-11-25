package it.mybudget.next.editor

import it.mybudget.ui.*

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import it.mybudget.core.account.AccountView
import it.mybudget.core.category.CategoryNode
import it.mybudget.core.category.TagNode
import it.mybudget.core.claim.ClaimResult
import it.mybudget.core.claim.ClaimService
import it.mybudget.core.claim.DebitoreQuota
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.txn.TransactionService
import it.mybudget.core.claim.PersonNode
import it.mybudget.core.currency.ExchangeRateService
import it.mybudget.core.model.TxnKind
import it.mybudget.core.txn.LineDraft
import it.mybudget.core.txn.SaveResult
import it.mybudget.core.txn.TransactionDraft
import it.mybudget.core.txn.valutaEspressione
import it.mybudget.next.Contenitore
import kotlinx.datetime.LocalDate

/**
 * Lo stato dell'editor di un movimento, con tutte le regole per trasformarlo
 * in una [TransactionDraft]. Non disegna niente e non legge dal database: i
 * dati arrivano da [DatiEditor], i tassi da [aggiornaTassi], e salvare è
 * un'operazione a parte ([scrivi]) che sta fuori dal thread dell'interfaccia.
 * Così le regole - valuta, split, spesa su più conti, rimborsi - si provano
 * senza aprire una finestra.
 */
class EditorStato(
    val dati: DatiEditor,
    private val tassi: ExchangeRateService?,
    tipoProposto: TxnKind,
    dataProposta: LocalDate,
) {
    val esistente = dati.esistente
    val conti: List<AccountView> = dati.conti
    val valutaBase: String = dati.valutaBase

    var tipo by mutableStateOf(esistente?.kind ?: tipoProposto)
    var data by mutableStateOf(esistente?.date ?: dataProposta)
    var nota by mutableStateOf(esistente?.note.orEmpty())

    /** L'ultimo modello usato per riempire il modulo: conta come uso solo se si salva. */
    var modelloApplicato: String? = null
        private set
    var contoId by mutableStateOf(esistente?.lines?.firstOrNull()?.accountId)
    var contoDestinazione by mutableStateOf(esistente?.lines?.getOrNull(1)?.accountId)
    var categoriaId by mutableStateOf(esistente?.lines?.firstOrNull()?.categoryId)
    var tagScelti by mutableStateOf(esistente?.tagIds.orEmpty())

    /** Spesa pagata con più conti: vuoto = un conto solo. */
    var ripartizioneConti by mutableStateOf<List<ContoQuota>>(emptyList())

    /** Le voci oltre la prima: split, o le righe di un rimborso ricostruito. */
    var voci by mutableStateOf<List<LineDraft>>(emptyList())

    var rimborso by mutableStateOf(Rimborso())
    var saldature by mutableStateOf(emptyMap<String, Long>())

    // Liste che possono crescere mentre l'editor è aperto (nuova categoria, tag, persona).
    var alberoSpesa by mutableStateOf(dati.categorieSpesa)
    var alberoEntrata by mutableStateOf(dati.categorieEntrata)
    var tutteLeEtichette by mutableStateOf(dati.tag)
    var persone by mutableStateOf(dati.persone)

    // ----------------------------------------------------- spese e rimborsi
    // già esistenti: come si ricostruisce il modulo.

    val isRimborsoCumulativo: Boolean = esistente?.kind == TxnKind.INCOME &&
        (dati.rimborsate.size > 1 || (dati.rimborsate.isNotEmpty() && esistente.lines.size > 1))

    private val contiDistinti = esistente?.lines?.map { it.accountId }?.distinct().orEmpty()
    val isSpesaMultiContoEsistente: Boolean = esistente?.kind == TxnKind.EXPENSE && contiDistinti.size > 1

    val totaleIniziale: Long =
        if (isRimborsoCumulativo || isSpesaMultiContoEsistente) esistente?.lines.orEmpty().sumOf { kotlin.math.abs(it.amount) }
        else esistente?.lines?.firstOrNull()?.amount?.let { kotlin.math.abs(it) } ?: 0L

    // ------------------------------------------------------------- valuta

    var valuta by mutableStateOf(
        esistente?.lines?.firstOrNull()?.currency
            ?: conti.firstOrNull { it.id == contoId }?.currency
            ?: dati.valutaBase
    )
    var valutaManuale by mutableStateOf(false)
    var tassoRiferimento by mutableStateOf<Double?>(null)
    var tassoArrivo by mutableStateOf<Double?>(null)
    var tassiConto by mutableStateOf<Map<String, Double>>(emptyMap())
    var baseManuale by mutableStateOf<String?>(null)
    var arrivoManuale by mutableStateOf<String?>(null)

    var importoTesto by mutableStateOf(
        if (totaleIniziale > 0L) {
            val curr = esistente?.lines?.firstOrNull()?.currency ?: "EUR"
            importoDa(totaleIniziale, curr, dati.decimali(curr))
        } else ""
    )

    init {
        val esistenti = dati.creditiEsistenti
        if (esistenti.isNotEmpty()) {
            rimborso = Rimborso(
                attivo = true,
                debitori = esistenti.map { DebitoreVoce(it.personId, importoDa(it.expected, it.currency, dati.decimali(it.currency))) },
                modalita = ModalitaRipartizione.IMPORTO,
            )
        }
        if (isSpesaMultiContoEsistente && esistente != null) {
            ripartizioneConti = esistente.lines.mapIndexed { index, riga ->
                ContoQuota(riga.accountId, if (index == esistente.lines.lastIndex) null else kotlin.math.abs(riga.amount))
            }
        }
        if (esistente != null && esistente.kind != TxnKind.TRANSFER && !isRimborsoCumulativo && !isSpesaMultiContoEsistente) {
            voci = esistente.lines.drop(1)
        }
    }

    val contoScelto: AccountView? get() = conti.firstOrNull { it.id == contoId }
    val arrivoScelto: AccountView? get() = conti.firstOrNull { it.id == contoDestinazione }

    val albero: List<CategoryNode> get() = if (tipo == TxnKind.INCOME) alberoEntrata else alberoSpesa
    fun categoria(id: String?): CategoryNode? = trovaCategoria(albero, id)

    private fun decimali(valuta: String) = dati.decimali(valuta)

    // ------------------------------------------------------------ importi

    /** L'importo digitato, in centesimi della valuta scelta; nullo se l'espressione non si legge. */
    fun importoLetto(): Long? = valutaEspressione(importoTesto, valuta, decimali(valuta))

    fun importoCorrente(): Long = importoLetto() ?: 0L

    private fun importoNelConto(importoValuta: Long, valutaConto: String): Long =
        if (valuta == valutaConto) importoValuta
        else tassiConto[valutaConto]?.let { tassi?.convert(importoValuta, it, valuta, valutaConto) } ?: importoValuta

    /** Quanto muove davvero il conto scelto, quando si digita in un'altra valuta. */
    fun importoSulConto(): Pair<Long, String>? {
        val conto = contoScelto ?: return null
        if (conto.currency == valuta) return null
        return importoNelConto(importoCorrente(), conto.currency) to conto.currency
    }

    fun baseAutomatica(importoValuta: Long): Long? =
        if (valuta == valutaBase) importoValuta
        else tassoRiferimento?.let { tassi?.convert(importoValuta, it, valuta, valutaBase) }

    fun baseEffettiva(importoValuta: Long): Long =
        baseManuale?.let { valutaEspressione(it, valutaBase, decimali(valutaBase)) }
            ?: baseAutomatica(importoValuta) ?: importoValuta

    private fun tassoApplicato(importoValuta: Long, base: Long): Double? {
        if (valuta == valutaBase || importoValuta == 0L) return null
        return (base.toDouble() / potenzaDieci(decimali(valutaBase))) / (importoValuta.toDouble() / potenzaDieci(decimali(valuta)))
    }

    /** Quanto arriva sul conto di destinazione di un giroconto, se la valuta è diversa. */
    fun importoArrivo(): Long? {
        val destinazione = arrivoScelto?.currency ?: return null
        if (destinazione == valuta) return importoCorrente()
        return arrivoManuale?.let { valutaEspressione(it, destinazione, decimali(destinazione)) }
            ?: tassoArrivo?.let { tassi?.convert(importoCorrente(), it, valuta, destinazione) }
    }

    /**
     * Rilegge i tassi che servono alle scelte correnti. Si chiama quando
     * cambiano valuta, data, conti o voci: è l'unico punto che usa la rete.
     */
    suspend fun aggiornaTassi() {
        val servizio = tassi ?: return
        tassoRiferimento = if (valuta == valutaBase) null else servizio.rate(data, valuta, valutaBase)
        val destinazione = arrivoScelto?.currency
        tassoArrivo = if (tipo != TxnKind.TRANSFER || destinazione == null || destinazione == valuta) null
        else servizio.rate(data, valuta, destinazione)
        val serve = buildSet {
            contoScelto?.currency?.let { add(it) }
            if (tipo == TxnKind.TRANSFER) arrivoScelto?.currency?.let { add(it) }
            voci.forEach { v -> conti.firstOrNull { it.id == v.accountId }?.currency?.let { add(it) } }
            ripartizioneConti.forEach { rq -> conti.firstOrNull { it.id == rq.contoId }?.currency?.let { add(it) } }
        } - valuta
        tassiConto = serve.mapNotNull { d -> servizio.rate(data, valuta, d)?.let { d to it } }.toMap()
    }

    // ------------------------------------------------------- costruzione

    private fun rigaPerConto(
        accountId: String, categoryId: String?, segno: Int, importoValuta: Long, base: Long,
        appliedRate: Double? = null, referenceRate: Double? = null,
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

    private fun vociInValuta(): List<LineDraft> = voci.map { v ->
        val valutaConto = conti.firstOrNull { it.id == v.accountId }?.currency ?: valuta
        v.copy(
            amount = importoNelConto(v.amount, valutaConto), currency = valutaConto,
            amountBase = baseAutomatica(v.amount) ?: v.amount,
            enteredAmount = if (valutaConto == valuta) null else v.amount,
            enteredCurrency = if (valutaConto == valuta) null else valuta,
        )
    }

    /** Il movimento pronto per il database, con le regole di segno, valuta e ripartizione. */
    fun costruisci(): TransactionDraft {
        val imp = importoCorrente()
        val righe = when (tipo) {
            TxnKind.TRANSFER -> {
                val valutaArrivo = arrivoScelto?.currency ?: valuta
                val baseOrigine = baseEffettiva(imp)
                listOf(
                    rigaPerConto(contoId.orEmpty(), null, -1, imp, baseOrigine),
                    LineDraft(
                        contoDestinazione.orEmpty(), null, amount = importoArrivo() ?: imp,
                        currency = valutaArrivo, amountBase = baseOrigine,
                    ),
                )
            }

            TxnKind.INCOME ->
                if (isRimborsoCumulativo && esistente != null) {
                    esistente.lines.map { r ->
                        LineDraft(
                            accountId = contoId.orEmpty(),
                            categoryId = categoriaId ?: r.categoryId,
                            amount = r.amount,
                            currency = contoScelto?.currency ?: r.currency,
                            note = r.note,
                        )
                    }
                } else {
                    val base = baseEffettiva(imp)
                    listOf(rigaPerConto(contoId.orEmpty(), categoriaId, 1, imp, base, tassoApplicato(imp, base), tassoRiferimento)) +
                        vociInValuta()
                }

            else ->
                if (ripartizioneConti.size > 1) {
                    val quote = quoteSuPiuConti(imp, ripartizioneConti)
                    ripartizioneConti.mapIndexed { index, cq ->
                        val base = baseEffettiva(quote[index])
                        rigaPerConto(cq.contoId.orEmpty(), categoriaId, -1, quote[index], base, tassoApplicato(quote[index], base), tassoRiferimento)
                    }
                } else {
                    val base = baseEffettiva(imp)
                    listOf(rigaPerConto(contoId.orEmpty(), categoriaId, -1, imp, base, tassoApplicato(imp, base), tassoRiferimento)) +
                        vociInValuta()
                }
        }
        return TransactionDraft(id = esistente?.id, kind = tipo, date = data, note = nota, lines = righe, tagIds = tagScelti)
    }

    /** Cosa c'è da perdere chiudendo: vero se qualcosa è stato toccato rispetto all'inizio. */
    val modificato: Boolean
        get() {
            if (esistente == null) {
                return importoTesto.isNotBlank() || nota.isNotBlank() || contoId != null || categoriaId != null ||
                    contoDestinazione != null || voci.isNotEmpty() || tagScelti.isNotEmpty() ||
                    rimborso.attivo || saldature.isNotEmpty() || valutaManuale || ripartizioneConti.isNotEmpty()
            }
            return tipo != esistente.kind || data != esistente.date || nota != esistente.note ||
                contoId != esistente.lines.firstOrNull()?.accountId ||
                contoDestinazione != esistente.lines.getOrNull(1)?.accountId ||
                categoriaId != esistente.lines.firstOrNull()?.categoryId ||
                importoLetto() != totaleIniziale ||
                voci != esistente.lines.drop(1).takeIf { !isRimborsoCumulativo && !isSpesaMultiContoEsistente && esistente.kind != TxnKind.TRANSFER }.orEmpty() ||
                tagScelti != esistente.tagIds ||
                rimborso.attivo != dati.creditiEsistenti.isNotEmpty() ||
                saldature.isNotEmpty() ||
                (ripartizioneConti.isNotEmpty() && !isSpesaMultiContoEsistente)
        }

    // ------------------------------------------------------------ scrittura

    /** Tutto quello che serve per scrivere, congelato sul thread dell'interfaccia e poi eseguito altrove. */
    class Richiesta(
        val draft: TransactionDraft,
        val tipo: TxnKind,
        val data: LocalDate,
        val rimborso: Rimborso,
        val saldature: Map<String, Long>,
    )

    fun richiesta() = Richiesta(costruisci(), tipo, data, rimborso, saldature)

    // ---- i dialoghi che modificano le liste

    fun contoCambiato(scelta: AccountView) {
        contoId = scelta.id
        if (!valutaManuale) valuta = scelta.currency
        voci = voci.map { it.copy(accountId = scelta.id, currency = scelta.currency) }
        if (tipo == TxnKind.TRANSFER && contoDestinazione == scelta.id) contoDestinazione = null
    }

    fun tipoCambiato(nuovo: TxnKind) {
        tipo = nuovo
        categoriaId = null
        if (nuovo == TxnKind.TRANSFER && contoDestinazione == contoId) contoDestinazione = null
    }

    fun aggiungiPersona(p: PersonNode) {
        persone = (persone + p).sortedBy { it.name.lowercase() }
        rimborso = rimborso.copy(attivo = true, debitori = rimborso.debitori + DebitoreVoce(p.id))
    }

    /**
     * Riempie il modulo da un modello. La categoria si rimette dopo il tipo,
     * perche' cambiare tipo la azzera; il conto passa da [contoCambiato] per
     * portarsi dietro la valuta.
     */
    fun applicaModello(m: it.mybudget.core.txn.Modello) {
        modelloApplicato = m.id
        tipoCambiato(m.kind)
        nota = m.note.orEmpty()
        m.accountId?.let { id -> conti.firstOrNull { it.id == id }?.let { contoCambiato(it) } }
        contoDestinazione = m.toAccountId
        categoriaId = m.categoryId
        m.amount?.let { importoTesto = importoDa(it, valuta, decimali(valuta)) }
    }

    fun aggiungiTag(nodo: TagNode) {
        tutteLeEtichette = tutteLeEtichette + nodo
    }

    companion object {
        fun importoDa(minor: Long, valuta: String, decimali: Int): String =
            it.mybudget.core.model.Money(minor, valuta).format(decimali)

        fun trovaCategoria(albero: List<CategoryNode>, id: String?): CategoryNode? {
            if (id == null) return null
            albero.forEach { f -> if (f.id == id) return f; f.children.forEach { if (it.id == id) return it } }
            return null
        }

        private fun potenzaDieci(decimali: Int): Double {
            var p = 1.0
            repeat(decimali) { p *= 10 }
            return p
        }
    }
}

/**
 * Scrive il movimento e i crediti collegati. Blocca: va chiamata fuori dal
 * thread dell'interfaccia. Restituisce i problemi da mostrare, vuoto se è
 * andato tutto bene.
 */
fun scrivi(c: Contenitore, r: EditorStato.Richiesta): List<String> = scrivi(c.transazioni, c.claims, c.db, r)

fun scrivi(
    transazioni: TransactionService,
    claims: ClaimService,
    db: MyBudgetDb,
    r: EditorStato.Richiesta,
): List<String> =
    when (val esito = transazioni.save(r.draft)) {
        is SaveResult.Invalid -> esito.problems
        is SaveResult.Saved -> scriviCrediti(claims, db, esito.id, r)
    }

private fun scriviCrediti(c: ClaimService, db: MyBudgetDb, txnId: String, r: EditorStato.Richiesta): List<String> {
    val righe = db.txnQueries.selectLinesOfTxn(txnId).executeAsList()
    val prima = righe.firstOrNull() ?: return emptyList()
    val guai = mutableListOf<String>()

    if (r.tipo == TxnKind.EXPENSE) {
        if (r.rimborso.attivo) {
            val debitori = r.rimborso.debitori
            if (debitori.isEmpty()) {
                guai += "Hai segnato la spesa da farsi rimborsare ma non hai specificato chi."
            } else {
                val importoSpesa = kotlin.math.abs(prima.amount)
                val quote = calcolaQuoteRimborsi(importoSpesa, debitori, r.rimborso.modalita)
                val quoteDebitori = debitori.mapNotNull { d ->
                    val atteso = quote[d.personaId] ?: 0L
                    if (atteso > 0) DebitoreQuota(d.personaId, atteso) else null
                }
                if (quoteDebitori.isEmpty()) guai += "Le quote da farsi rimborsare devono essere maggiori di zero."
                else guai += c.setClaimsOnLine(prima.id, quoteDebitori, r.data, prima.currency)
            }
        } else {
            c.removeClaimFromLine(prima.id)
        }
    }

    if (r.tipo == TxnKind.INCOME) {
        r.saldature.forEach { (creditoId, quanto) ->
            if (quanto > 0) {
                val esito = c.settle(creditoId, quanto, r.data, txnId = txnId)
                if (esito is ClaimResult.Invalid) guai += esito.problems
            }
        }
    }
    return guai
}
