package it.mybudget.core.txn

import it.mybudget.core.Ids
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
    private val now: () -> Long = System::currentTimeMillis,
) {

    fun save(draft: TransactionDraft): SaveResult {
        val problemi = draft.problems()
        if (problemi.isNotEmpty()) return SaveResult.Invalid(problemi)

        val istante = now()
        val id = draft.id ?: Ids.new()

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
                // Le righe si riscrivono da capo invece di cercare quali sono
                // cambiate: sono due o tre, e riconciliarle costerebbe piu'
                // codice di quanto ne valga la pena.
                db.txnQueries.hardDeleteLinesOfTxn(id)
                db.txnQueries.hardDeleteTagsOfTxn(id)
            }

            draft.lines.forEachIndexed { indice, riga ->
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
                        base_currency = "EUR",
                        applied_rate = riga.appliedRate,
                        reference_rate = riga.referenceRate,
                        direction = if (riga.amount < 0) LineDirection.OUT.code else LineDirection.IN.code,
                        line_note = riga.note,
                        sort_order = indice.toLong(),
                        updated_at = istante,
                        deleted_at = null,
                        modified_by = null,
                    )
                )
            }

            draft.tagIds.forEach { tagId ->
                db.txnQueries.insertTxnTag(Txn_tag(id, tagId, istante, null, null))
            }
        }
        return SaveResult.Saved(id)
    }

    /**
     * Cancellazione logica: il record resta con la data di cancellazione, ed e'
     * l'unico modo perche' la rimozione fatta sul telefono arrivi anche al
     * computer invece di essere "riparata" alla sincronizzazione successiva.
     */
    fun delete(id: String) {
        val istante = now()
        db.transaction {
            db.txnQueries.softDeleteTxn(istante, istante, id)
            db.txnQueries.softDeleteLinesOfTxn(istante, istante, id)
        }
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
