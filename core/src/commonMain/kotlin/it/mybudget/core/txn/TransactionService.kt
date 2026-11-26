package it.mybudget.core.txn

import it.mybudget.core.Ids
import it.mybudget.core.currency.TassiInCache
import it.mybudget.core.oraDiSistema
import it.mybudget.core.claim.ClaimService
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.db.Txn
import it.mybudget.core.db.Txn_line
import it.mybudget.core.db.Txn_tag
import it.mybudget.core.model.LineDirection
import it.mybudget.core.model.TxnKind
import kotlinx.datetime.LocalDate

/** Cosa e' successo al salvataggio. */
sealed interface SaveResult {
    data class Saved(val id: String) : SaveResult

    /** Il modulo non e' completo: i messaggi sono gia' pronti da mostrare. */
    data class Invalid(val problems: List<String>) : SaveResult
}

/**
 * Crea, modifica e cancella transazioni.
 *
 * Ogni operazione sta in una transazione di database: una transazione a due
 * righe deve entrare tutta o niente, altrimenti resterebbe meta' movimento a
 * sballare i saldi.
 */
class TransactionService(
    private val db: MyBudgetDb,
    private val ledgerId: String,
    private val now: () -> Long = ::oraDiSistema,
) {

    // I crediti nascono dalle righe di questa transazione, quindi vanno tenuti
    // in ordine quando le righe cambiano. Non c'e' ciclo: ClaimService ha
    // bisogno solo del database, non di questo servizio.
    private val claims by lazy { ClaimService(db, ledgerId, now) }

    private val tassi by lazy { TassiInCache(db) }

    /**
     * Le righe in valuta estera senza controvalore lo prendono dal tasso del
     * giorno del movimento. Prima restava nullo e si scriveva l'importo estero
     * come se fosse in euro: cento dollari diventavano cento euro nei totali,
     * su un dispositivo e - dopo la sincronizzazione - anche sull'altro.
     */
    private fun conValoreInBase(draft: TransactionDraft, base: String): TransactionDraft =
        draft.copy(lines = draft.lines.map { riga ->
            if (riga.amountBase != null || riga.currency == base) riga
            else riga.copy(amountBase = tassi.converti(riga.amount, riga.currency, base, draft.date))
        })

    /** Meglio non salvare che salvare un controvalore inventato. */
    private fun senzaValoreInBase(draft: TransactionDraft, base: String): List<String> =
        draft.lines.filter { it.amountBase == null && it.currency != base }.map { it.currency }.distinct().map {
            "Manca il tasso di cambio $it/$base: collegati a internet una volta, o indica il controvalore in $base."
        }

    fun save(daCompletare: TransactionDraft): SaveResult {
        // Non "EUR" scritto qui: e' la valuta del registro, che uno con base in
        // dollari avrebbe visto scritta sbagliata su ogni riga fin dall'inizio.
        val valutaBase = db.ledgerQueries.selectLedgers().executeAsList()
            .firstOrNull { it.id == ledgerId }?.base_currency ?: "EUR"

        val draft = conValoreInBase(daCompletare, valutaBase)
        val problemi = draft.problems() + senzaValoreInBase(draft, valutaBase)
        if (problemi.isNotEmpty()) return SaveResult.Invalid(problemi)

        val istante = now()
        val id = draft.id ?: Ids.new()

        // Gli id delle righe esistenti si riusano posizione per posizione invece
        // di generarne di nuovi. Il contenuto si riscrive comunque da capo, ma
        // l'identita' resta: un credito - o domani un allegato - e' attaccato a
        // una riga, e rigenerare l'id lo staccherebbe in silenzio.
        val righeVecchie =
            if (draft.id == null) emptyList()
            else db.txnQueries.selectLinesOfTxn(id).executeAsList().map { it.id }

        db.transaction {
            if (draft.id == null) {
                db.txnQueries.insertTxn(
                    Txn(
                        id = id,
                        ledger_id = ledgerId,
                        kind = draft.kind.code,
                        txn_date = draft.date.toEpochDays().toLong(),
                        txn_time = draft.time?.toLong(),
                        note = draft.note.ifBlank { null },
                        person_id = draft.personId,
                        recurrence_id = null,
                        import_batch_id = null,
                        created_at = istante,
                        updated_at = istante,
                        deleted_at = null,
                        modified_by = null,
                    )
                )
            } else {
                db.txnQueries.updateTxn(
                    draft.kind.code,
                    draft.date.toEpochDays().toLong(),
                    draft.time?.toLong(),
                    draft.note.ifBlank { null },
                    draft.personId,
                    istante,
                    id,
                )
                db.txnQueries.hardDeleteTagsOfTxn(id)
            }

            draft.lines.forEachIndexed { indice, riga ->
                val verso =
                    if (riga.amount < 0) LineDirection.OUT.code else LineDirection.IN.code
                val esistente = righeVecchie.getOrNull(indice)

                if (esistente == null) {
                    db.txnQueries.insertTxnLine(
                        Txn_line(
                            id = Ids.new(),
                            txn_id = id,
                            ledger_id = ledgerId,
                            account_id = riga.accountId,
                            category_id = riga.categoryId,
                            amount = riga.amount,
                            currency = riga.currency,
                            amount_base = riga.effectiveBase,
                            base_currency = valutaBase,
                            applied_rate = riga.appliedRate,
                            reference_rate = riga.referenceRate,
                            entered_amount = riga.enteredAmount,
                            entered_currency = riga.enteredCurrency,
                            direction = verso,
                            line_note = riga.note,
                            sort_order = indice.toLong(),
                            updated_at = istante,
                            deleted_at = null,
                            modified_by = null,
                        )
                    )
                } else {
                    db.txnQueries.updateTxnLine(
                        accountId = riga.accountId,
                        categoryId = riga.categoryId,
                        amount = riga.amount,
                        currency = riga.currency,
                        amountBase = riga.effectiveBase,
                        baseCurrency = valutaBase,
                        appliedRate = riga.appliedRate,
                        referenceRate = riga.referenceRate,
                        enteredAmount = riga.enteredAmount,
                        enteredCurrency = riga.enteredCurrency,
                        direction = verso,
                        lineNote = riga.note,
                        sortOrder = indice.toLong(),
                        updatedAt = istante,
                        id = esistente,
                    )
                }
            }

            // Le righe rimaste indietro - una spesa divisa in due tornata a una
            // sola - si cancellano in modo logico: qualcosa potrebbe ancora
            // puntarci, e sparire di colpo dal database non e' un'opzione.
            righeVecchie.drop(draft.lines.size).forEach {
                db.txnQueries.softDeleteLine(istante, it)
            }

            // I tag: prima si toglievano quelli che non ci sono piu', e non lo
            // faceva nessuno - si scrivevano solo quelli spuntati. Togliere un
            // tag e salvare lo lasciava attaccato, e riaprendo il movimento
            // tornava spuntato: sembrava che il salvataggio non funzionasse.
            //
            // Cancellazione logica come tutto il resto, e l'inserimento con
            // REPLACE rimette a nullo la data di cancellazione, cosi' un tag
            // tolto e rimesso torna vivo invece di restare sepolto.
            val tagPrima =
                if (draft.id == null) emptySet()
                else db.txnQueries.tagsOfTxn(id).executeAsList().map { it.id }.toSet()

            (tagPrima - draft.tagIds).forEach { tagId ->
                db.txnQueries.softDeleteTxnTag(istante, id, tagId)
            }
            draft.tagIds.forEach { tagId ->
                db.txnQueries.insertTxnTag(Txn_tag(id, tagId, istante, null, null))
            }
        }

        // ...e portano con se' i crediti che ci stavano attaccati.
        claims.onLinesRemoved(righeVecchie.drop(draft.lines.size))

        // Se questa era l'entrata di un rimborso e l'importo e' cambiato, i
        // crediti che aveva saldato devono dire lo stesso numero: un credito
        // saldato per 50 sotto un movimento che dice 40 sono due verita'
        // diverse per la stessa cosa.
        if (draft.id != null) claims.onTransactionChanged(id)
        return SaveResult.Saved(id)
    }

    /**
     * Cancellazione logica: il record resta con la data di cancellazione, ed e'
     * l'unico modo perche' la rimozione fatta sul telefono arrivi anche al
     * computer invece di essere "riparata" alla sincronizzazione successiva.
     */
    fun delete(id: String) {
        val istante = now()
        // Prima i crediti, che hanno bisogno delle righe ancora vive per
        // trovarle; poi la transazione. Cancellando un'entrata che aveva
        // saldato dei crediti, quei crediti si riaprono: quei soldi non sono
        // piu' rientrati.
        claims.onTransactionDeleted(id)
        db.transaction {
            db.txnQueries.softDeleteTxn(istante, istante, id)
            db.txnQueries.softDeleteLinesOfTxn(istante, istante, id)
        }
    }

    /**
     * Aggiunge dei tag a piu' movimenti in una volta. Solo aggiunge: i tag che
     * i movimenti avevano gia' restano. Restituisce quanti movimenti ha toccato.
     */
    fun aggiungiTag(txnIds: Set<String>, tagIds: Set<String>): Int {
        if (txnIds.isEmpty() || tagIds.isEmpty()) return 0
        val istante = now()
        db.transaction {
            // Il movimento si alza da solo (trigger su txn_tag).
            txnIds.forEach { txnId ->
                tagIds.forEach { tagId -> db.txnQueries.insertTxnTag(Txn_tag(txnId, tagId, istante, null, null)) }
            }
        }
        return txnIds.size
    }

    /** Ricarica una transazione per la modifica. */
    fun load(id: String): TransactionDraft? {
        val txn = db.txnQueries.selectTxnById(id).executeAsOneOrNull() ?: return null
        if (txn.deleted_at != null) return null

        val righe = db.txnQueries.selectLinesOfTxn(id).executeAsList().map { r ->
            LineDraft(
                accountId = r.account_id,
                categoryId = r.category_id,
                amount = r.amount,
                currency = r.currency,
                amountBase = r.amount_base,
                appliedRate = r.applied_rate,
                referenceRate = r.reference_rate,
                enteredAmount = r.entered_amount,
                enteredCurrency = r.entered_currency,
                note = r.line_note,
            )
        }
        return TransactionDraft(
            id = txn.id,
            kind = TxnKind.from(txn.kind),
            date = LocalDate.fromEpochDays(txn.txn_date.toInt()),
            time = txn.txn_time?.toInt(),
            note = txn.note.orEmpty(),
            personId = txn.person_id,
            lines = righe,
            tagIds = db.txnQueries.tagsOfTxn(id).executeAsList().map { it.id }.toSet(),
        )
    }
}
