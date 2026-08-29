package it.mybudget.core.importer

import it.mybudget.core.Ids
import it.mybudget.core.db.Account
import it.mybudget.core.db.Import_batch
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.db.Tag
import it.mybudget.core.db.Txn
import it.mybudget.core.db.Txn_line
import it.mybudget.core.db.Txn_tag
import it.mybudget.core.model.LineDirection
import it.mybudget.core.model.TxnKind

/** Le decisioni prese nell'anteprima, che l'utente puo' aver modificato. */
data class ImportPlan(
    /** Nome del conto nel file → tipo scelto. */
    val accountTypes: Map<String, String>,
    /** Nome del conto nel file → conto esistente a cui unirlo, se scelto. */
    val mergeInto: Map<String, String> = emptyMap(),
    /** Conti da creare gia' archiviati. */
    val archived: Set<String> = emptySet(),
    /** Conti da creare gia' segnati come chiusi. */
    val closed: Set<String> = emptySet(),
    val baseCurrency: String = "EUR",
    /** Riconosce gli acquisti spezzati a mano e li unisce in una transazione sola. */
    val mergeManualSplits: Boolean = true,
)

data class ImportOutcome(
    val batchId: String,
    val accountsCreated: Int,
    val transactions: Int,
    val lines: Int,
    val skipped: Int,
    val splitsMerged: Int,
    val tagsApplied: Int,
)

/**
 * Scrive nel database quello che l'anteprima ha mostrato.
 *
 * Tutto avviene in un lotto tracciato: ogni transazione creata porta il
 * riferimento al lotto, e [revert] le rimuove tutte insieme. Importare due
 * migliaia di righe senza poter tornare indietro sarebbe un'operazione che
 * nessuno ha il coraggio di lanciare.
 */
class ImportRunner(
    private val db: MyBudgetDb,
    private val ledgerId: String,
    private val now: () -> Long = System::currentTimeMillis,
) {

    fun run(parsed: ParsedWorkbook, plan: ImportPlan, fileName: String): ImportOutcome {
        val istante = now()
        val batchId = Ids.new()
        var contiCreati = 0
        var transazioni = 0
        var righe = 0
        var unioni = 0
        var tagApplicati = 0

        db.transaction {
            // 1. Il lotto per primo: ogni transazione lo referenzia, e senza
            //    la riga di destinazione la chiave esterna rifiuta l'inserimento.
            //    E' questo il motivo per cui le chiavi esterne servono davvero.
            db.importBatchQueries.insertBatch(
                Import_batch(
                    id = batchId, ledger_id = ledgerId, source = "xlsx_legacy",
                    file_name = fileName, file_hash = null, imported_at = istante,
                    row_count = 0, skipped_count = 0,
                    mapping_json = null, report_json = null, reverted_at = null,
                    updated_at = istante, deleted_at = null, modified_by = null,
                )
            )

            // 2. I conti, con il tipo scelto nell'anteprima e la valuta dedotta
            //    dai movimenti: un conto in dollari deve nascere in dollari,
            //    altrimenti il suo saldo sarebbe una somma di valute diverse.
            val valutePerConto = valuteDeiConti(parsed, plan.baseCurrency)
            val perNome = mutableMapOf<String, String>()
            nomiConto(parsed).forEach { nome ->
                val esistente = plan.mergeInto[nome]
                if (esistente != null) {
                    perNome[nome] = esistente
                    return@forEach
                }
                val id = creaConto(nome, plan, valutePerConto[nome] ?: plan.baseCurrency, istante)
                perNome[nome] = id
                contiCreati++
            }

            // 3. I movimenti, raggruppando gli split scritti a mano.
            val gruppi = raggruppa(parsed.movements, plan.mergeManualSplits)
            gruppi.forEach { gruppo ->
                if (gruppo.size > 1) unioni++
                val capofila = gruppo.first()
                val txnId = Ids.new()
                val destinazioni = gruppo.map {
                    CategoryMapping.target(it.category, it.income, it.note)
                }

                db.txnQueries.insertTxn(
                    Txn(
                        id = txnId,
                        ledger_id = ledgerId,
                        kind = if (capofila.income) TxnKind.INCOME.code else TxnKind.EXPENSE.code,
                        txn_date = giorniEpoch(capofila.date),
                        txn_time = null,
                        note = notaUnificata(gruppo),
                        person_id = null,
                        recurrence_id = null,
                        import_batch_id = batchId,
                        created_at = istante,
                        updated_at = istante,
                        deleted_at = null,
                        modified_by = null,
                    )
                )
                transazioni++

                gruppo.forEachIndexed { indice, movimento ->
                    val segno = if (movimento.income) 1 else -1
                    db.txnQueries.insertTxnLine(
                        Txn_line(
                            id = Ids.new(),
                            txn_id = txnId,
                            ledger_id = ledgerId,
                            account_id = perNome.getValue(movimento.account),
                            category_id = categoriaId(destinazioni[indice].slug),
                            amount = segno * movimento.amountAccount,
                            currency = movimento.accountCurrency,
                            amount_base = segno * movimento.amountBase,
                            base_currency = plan.baseCurrency,
                            applied_rate = tasso(movimento),
                            reference_rate = null,
                            entered_amount = null,
                            entered_currency = null,
                            direction = if (movimento.income) LineDirection.IN.code
                            else LineDirection.OUT.code,
                            line_note = null,
                            sort_order = indice.toLong(),
                            updated_at = istante,
                            deleted_at = null,
                            modified_by = null,
                        )
                    )
                    righe++
                }

                destinazioni.flatMap { it.tags }.distinct().forEach { nomeTag ->
                    applicaTag(txnId, nomeTag, istante)?.let { tagApplicati++ }
                }
            }

            // 4. I giroconti: due righe, una in uscita e una in entrata.
            parsed.transfers.forEach { bonifico ->
                val txnId = Ids.new()
                db.txnQueries.insertTxn(
                    Txn(
                        id = txnId, ledger_id = ledgerId, kind = TxnKind.TRANSFER.code,
                        txn_date = giorniEpoch(bonifico.date), txn_time = null,
                        note = bonifico.note.ifBlank { null },
                        person_id = null, recurrence_id = null, import_batch_id = batchId,
                        created_at = istante, updated_at = istante,
                        deleted_at = null, modified_by = null,
                    )
                )
                transazioni++

                // In valuta base il giroconto deve fare somma zero, altrimenti
                // i totali del periodo direbbero che sono comparsi dei soldi.
                val baseUscita = bonifico.amountOut
                db.txnQueries.insertTxnLine(
                    Txn_line(
                        id = Ids.new(), txn_id = txnId, ledger_id = ledgerId,
                        account_id = perNome.getValue(bonifico.fromAccount),
                        category_id = null,
                        amount = -bonifico.amountOut, currency = bonifico.currencyOut,
                        amount_base = -baseUscita, base_currency = plan.baseCurrency,
                        applied_rate = null, reference_rate = null,
                        entered_amount = null, entered_currency = null,
                        direction = LineDirection.OUT.code, line_note = null, sort_order = 0,
                        updated_at = istante, deleted_at = null, modified_by = null,
                    )
                )
                db.txnQueries.insertTxnLine(
                    Txn_line(
                        id = Ids.new(), txn_id = txnId, ledger_id = ledgerId,
                        account_id = perNome.getValue(bonifico.toAccount),
                        category_id = null,
                        amount = bonifico.amountIn, currency = bonifico.currencyIn,
                        amount_base = baseUscita, base_currency = plan.baseCurrency,
                        applied_rate = if (bonifico.currencyIn != bonifico.currencyOut) {
                            bonifico.amountIn.toDouble() / bonifico.amountOut
                        } else null,
                        reference_rate = null,
                        entered_amount = null, entered_currency = null,
                        direction = LineDirection.IN.code, line_note = null, sort_order = 1,
                        updated_at = istante, deleted_at = null, modified_by = null,
                    )
                )
                righe += 2
            }

            // 5. Il conteggio finale sul lotto.
            db.importBatchQueries.setBatchCounts(
                transazioni.toLong(), parsed.skipped.size.toLong(), istante, batchId,
            )
        }

        return ImportOutcome(
            batchId = batchId,
            accountsCreated = contiCreati,
            transactions = transazioni,
            lines = righe,
            skipped = parsed.skipped.size,
            splitsMerged = unioni,
            tagsApplied = tagApplicati,
        )
    }

    /**
     * Annulla un import per intero, anche a distanza di giorni.
     * Le cancellazioni restano logiche: cosi' la rimozione si propaga anche
     * agli altri dispositivi invece di essere "riparata" alla sincronizzazione
     * successiva.
     */
    fun revert(batchId: String): Int {
        val istante = now()
        var rimosse = 0
        db.transaction {
            db.txnQueries.selectTxnsOfBatch(batchId).executeAsList().forEach { txn ->
                if (txn.deleted_at != null) return@forEach
                db.txnQueries.softDeleteTxn(istante, istante, txn.id)
                db.txnQueries.softDeleteLinesOfTxn(istante, istante, txn.id)
                rimosse++
            }
            db.importBatchQueries.markBatchReverted(istante, istante, batchId)
        }
        return rimosse
    }

    // ----------------------------------------------------------------- pezzi

    private fun nomiConto(parsed: ParsedWorkbook): List<String> {
        val nomi = linkedSetOf<String>()
        parsed.movements.forEach { nomi += it.account }
        parsed.transfers.forEach { nomi += it.fromAccount; nomi += it.toAccount }
        return nomi.toList()
    }

    /**
     * Che valuta ha ogni conto, dedotta dai movimenti che lo toccano.
     * Nel file di origine la valuta non e' una proprieta' del conto ma di ogni
     * riga, quindi si prende quella prevalente.
     */
    private fun valuteDeiConti(parsed: ParsedWorkbook, base: String): Map<String, String> {
        val conteggi = mutableMapOf<String, MutableMap<String, Int>>()
        fun conta(conto: String, valuta: String) {
            conteggi.getOrPut(conto) { mutableMapOf() }.merge(valuta, 1, Int::plus)
        }
        parsed.movements.forEach { conta(it.account, it.accountCurrency) }
        parsed.transfers.forEach {
            conta(it.fromAccount, it.currencyOut)
            conta(it.toAccount, it.currencyIn)
        }
        return conteggi.mapValues { (_, v) -> v.maxByOrNull { it.value }?.key ?: base }
    }

    private fun creaConto(nome: String, plan: ImportPlan, valuta: String, istante: Long): String {
        val id = Ids.new()
        val tipo = plan.accountTypes[nome] ?: "prepaid"
        val tipoId = Ids.scoped(ledgerId, tipo)
        val definizione = db.accountQueries.selectAllAccountTypes(ledgerId).executeAsList()
            .firstOrNull { it.id == tipoId }

        db.accountQueries.insertAccount(
            Account(
                id = id,
                ledger_id = ledgerId,
                name = nome.trim(),
                type_id = definizione?.id ?: Ids.scoped(ledgerId, "prepaid"),
                currency = valuta,
                opening_balance = 0,
                opening_date = 0,
                // Nasce senza saldo iniziale: si sistema dopo, e nel frattempo
                // il conto puo' tranquillamente andare in negativo.
                needs_opening_balance = 1,
                counts_liquidity = definizione?.default_liquid ?: 1,
                counts_net_worth = definizione?.default_net_worth ?: 1,
                archived = if (nome in plan.archived) 1 else 0,
                archived_at = if (nome in plan.archived) istante else null,
                closed = if (nome in plan.closed) 1 else 0,
                closed_at = if (nome in plan.closed) istante else null,
                low_balance_alert = null,
                color = null, icon = definizione?.icon, notes = null,
                sort_order = 0, cached_balance = 0, cached_at = null,
                updated_at = istante, deleted_at = null, modified_by = null,
            )
        )
        return id
    }

    /** La categoria esiste gia' fra quelle predefinite; se non c'e', si lascia vuota. */
    private fun categoriaId(slug: String): String? {
        val id = Ids.scoped(ledgerId, slug)
        return db.categoryQueries.selectAllCategories(ledgerId).executeAsList()
            .firstOrNull { it.id == id }?.id
    }

    private fun applicaTag(txnId: String, nome: String, istante: Long): String? {
        val esistente = db.categoryQueries.selectAllTags(ledgerId).executeAsList()
            .firstOrNull { it.name == nome }
        val tagId = esistente?.id ?: Ids.scoped(ledgerId, "tag-$nome").also {
            db.categoryQueries.insertTag(
                Tag(it, ledgerId, nome, null, 0, istante, null, null)
            )
        }
        db.txnQueries.insertTxnTag(Txn_tag(txnId, tagId, istante, null, null))
        return tagId
    }

    /**
     * Riconosce gli acquisti spezzati a mano — "(1/2)" e "(2/2)" nello stesso
     * giorno con lo stesso testo — e li unisce in una transazione sola con piu'
     * righe, che e' come andavano rappresentati fin dall'inizio.
     */
    private fun raggruppa(
        movimenti: List<ParsedRow.Movement>,
        unisci: Boolean,
    ): List<List<ParsedRow.Movement>> {
        if (!unisci) return movimenti.map { listOf(it) }

        val risultato = mutableListOf<List<ParsedRow.Movement>>()
        val usati = mutableSetOf<Int>()

        movimenti.forEachIndexed { indice, movimento ->
            if (indice in usati) return@forEachIndexed
            val marcatore = SPLIT.find(movimento.note)
            if (marcatore == null) {
                risultato += listOf(movimento)
                return@forEachIndexed
            }
            val radice = chiaveSplit(movimento)
            val compagni = movimenti.withIndex().filter { (i, altro) ->
                i != indice && i !in usati &&
                    // Anche il compagno deve portare un marcatore: senza questa
                    // condizione una spesa normale con lo stesso testo nello
                    // stesso giorno verrebbe risucchiata nel gruppo e sparirebbe
                    // come transazione a se'.
                    SPLIT.containsMatchIn(altro.note) &&
                    altro.income == movimento.income &&
                    altro.date == movimento.date &&
                    chiaveSplit(altro) == radice
            }
            usati += indice
            usati += compagni.map { it.index }
            risultato += listOf(movimento) + compagni.map { it.value }
        }
        return risultato
    }

    private fun chiaveSplit(m: ParsedRow.Movement): String =
        SPLIT.replace(m.note, "").trim().trim('-', '|', ' ').lowercase()

    private fun notaUnificata(gruppo: List<ParsedRow.Movement>): String? {
        val primo = gruppo.first()
        if (gruppo.size == 1) return primo.note.ifBlank { null }
        return SPLIT.replace(primo.note, "").trim().trim('-', '|', ' ').ifBlank { null }
    }

    private fun tasso(m: ParsedRow.Movement): Double? =
        if (m.accountCurrency == m.baseCurrency || m.amountAccount == 0L) null
        else m.amountBase.toDouble() / m.amountAccount

    private fun giorniEpoch(iso: String): Long =
        java.time.LocalDate.parse(iso.substringBefore('T')).toEpochDay()

    private companion object {
        val SPLIT = Regex("\\(\\s*\\d\\s*/\\s*\\d\\s*\\)")
    }
}
