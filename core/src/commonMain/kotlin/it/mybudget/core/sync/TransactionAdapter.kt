package it.mybudget.core.sync

import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.db.Txn
import it.mybudget.core.db.Txn_line
import it.mybudget.core.db.Txn_tag

/**
 * Il movimento: **un solo documento**, con dentro le sue righe e i suoi tag.
 *
 * E' l'unico adattatore scritto a mano, e il motivo e' nelle regole di
 * sicurezza: non prevedono una collezione per le righe, e non e' una
 * dimenticanza. Una spesa divisa in tre voci e' una cosa sola che e' successa
 * una volta: spedita come tre documenti, una connessione che cade a meta'
 * lascerebbe sull'altro dispositivo due voci su tre - un movimento che esiste,
 * sembra a posto, e dice una cifra sbagliata. Cosi' invece arriva tutto o
 * niente.
 *
 * Le righe che spariscono da una modifica non si cancellano davvero ma si
 * marcano: un credito punta a una riga, e toglierla di mezzo lo staccherebbe.
 * E' la stessa regola che vale gia' nel salvataggio locale.
 */
class TransactionAdapter(
    private val db: MyBudgetDb,
    private val ledgerId: String,
) : SyncAdapter {

    override val entity = SyncEntity.TRANSACTION

    override fun cambiate(dopo: Posizione, limite: Int): List<SyncRecord> =
        db.syncQueries.syncChangedTxn(ledgerId, dopo.quando, dopo.quale, limite.toLong())
            .executeAsList()
            .map { comeRecord(it) }

    override fun quandoLocale(id: String): Long? =
        db.syncQueries.syncTxnById(id).executeAsOneOrNull()?.updated_at

    override fun leggi(id: String): SyncRecord? =
        db.syncQueries.syncTxnById(id).executeAsOneOrNull()?.let { comeRecord(it) }

    // ------------------------------------------------------------- in uscita

    private fun comeRecord(riga: Txn): SyncRecord {
        val righe = db.syncQueries.syncLinesOfTxn(riga.id).executeAsList()
            // Solo quelle vive: quelle sparite si propagano non essendoci, e
            // chi riceve marca come cancellate le sue che non sono nell'elenco.
            .filter { it.deleted_at == null }
            .map { linea ->
                mapOf(
                    "id" to SyncValue.Testo(linea.id),
                    "account_id" to SyncValue.Testo(linea.account_id),
                    "category_id" to SyncValue.di(linea.category_id),
                    "amount" to SyncValue.Numero(linea.amount),
                    "currency" to SyncValue.Testo(linea.currency),
                    "amount_base" to SyncValue.Numero(linea.amount_base),
                    "base_currency" to SyncValue.Testo(linea.base_currency),
                    "applied_rate" to (linea.applied_rate?.let { SyncValue.Decimale(it) }
                        ?: SyncValue.Niente),
                    "reference_rate" to (linea.reference_rate?.let { SyncValue.Decimale(it) }
                        ?: SyncValue.Niente),
                    "entered_amount" to (linea.entered_amount?.let { SyncValue.Numero(it) }
                        ?: SyncValue.Niente),
                    "entered_currency" to SyncValue.di(linea.entered_currency),
                    "direction" to SyncValue.Testo(linea.direction),
                    "line_note" to SyncValue.di(linea.line_note),
                    "sort_order" to SyncValue.Numero(linea.sort_order),
                    "updated_at" to SyncValue.Numero(linea.updated_at),
                    "modified_by" to SyncValue.di(linea.modified_by),
                )
            }

        val etichette = db.syncQueries.syncTagsOfTxn(riga.id).executeAsList()
            .map { mapOf("tag_id" to SyncValue.Testo(it)) }

        return SyncRecord(
            entity = entity,
            id = riga.id,
            updatedAt = riga.updated_at,
            deleted = riga.deleted_at != null,
            fields = mapOf(
                "kind" to SyncValue.Testo(riga.kind),
                "txn_date" to SyncValue.Numero(riga.txn_date),
                "txn_time" to SyncValue.di(riga.txn_time),
                "note" to SyncValue.di(riga.note),
                "person_id" to SyncValue.di(riga.person_id),
                "recurrence_id" to SyncValue.di(riga.recurrence_id),
                "import_batch_id" to SyncValue.di(riga.import_batch_id),
                "created_at" to SyncValue.Numero(riga.created_at),
                "deleted_at" to SyncValue.di(riga.deleted_at),
                "modified_by" to SyncValue.di(riga.modified_by),
                "lines" to SyncValue.Elenco(righe),
                "tags" to SyncValue.Elenco(etichette),
            ),
        )
    }

    // ------------------------------------------------------------ in entrata

    override fun scrivi(record: SyncRecord): Boolean {
        val campi = record.fields

        // account_id e' obbligatorio su ogni riga e non ha un ripiego che non
        // ne cambi il significato: riassegnarla a un conto qualunque
        // sposterebbe dei soldi veri su un conto sbagliato senza che niente
        // sembri rotto. Se il conto non e' ancora arrivato in locale, tutto
        // il documento si mette da parte - e' un solo movimento, non si
        // scrive a meta' - e si ritenta quando sara' arrivato.
        if (!record.deleted && campi.elenco("lines").any { linea ->
                val accountId = linea.testo("account_id") ?: ""
                db.accountQueries.selectAccountById(accountId).executeAsOneOrNull() == null
            }
        ) {
            return false
        }

        // Stessa regola per categoria, persona e tag: sono facoltativi, ma se il
        // documento ne porta uno che qui non c'e' ancora, azzerarlo vorrebbe
        // dire perderlo - e alla prima modifica fatta su questo dispositivo il
        // movimento tornerebbe sul server senza. Non si cancellano mai davvero,
        // quindi prima o poi arrivano: si aspetta.
        if (!record.deleted && mancaUnRiferimento(campi)) return false

        // Tutto o niente: un movimento scritto a meta' - la testa senza le
        // righe - sarebbe un saldo sbagliato che sembra a posto.
        db.transaction {
            scriviTesta(record, campi)
            if (record.deleted) {
                db.syncQueries.syncSoftDeleteAllLines(record.updatedAt, record.id)
                db.syncQueries.syncClearTagsOfTxn(record.updatedAt, record.id)
            } else {
                val vive = scriviRighe(record.id, campi.elenco("lines"), record.updatedAt)
                spegniLeRigheSparite(record.id, vive, record.updatedAt)
                scriviTag(record.id, campi.elenco("tags"), record.updatedAt)
            }
        }
        return true
    }

    private fun mancaUnRiferimento(campi: Map<String, SyncValue>): Boolean {
        val categoriaMancante = campi.elenco("lines").any { linea ->
            linea.testo("category_id")?.let { id ->
                db.categoryQueries.selectCategoryById(id).executeAsOneOrNull() == null
            } ?: false
        }
        val personaMancante = campi.testo("person_id")?.let { id ->
            db.personQueries.selectPersonById(id).executeAsOneOrNull() == null
        } ?: false
        val tagRichiesti = campi.elenco("tags").mapNotNull { it.testo("tag_id") }
        val tagMancante = tagRichiesti.isNotEmpty() && run {
            val esistenti = db.categoryQueries.selectAllTags(ledgerId).executeAsList().map { it.id }.toSet()
            tagRichiesti.any { it !in esistenti }
        }
        return categoriaMancante || personaMancante || tagMancante
    }

    private fun scriviTesta(record: SyncRecord, campi: Map<String, SyncValue>) {
        val personId = campi.testo("person_id")?.takeIf { id ->
            db.personQueries.selectPersonById(id).executeAsOneOrNull() != null
        }
        val importBatchId = campi.testo("import_batch_id")?.takeIf { id ->
            db.importBatchQueries.selectBatches(ledgerId).executeAsList().any { it.id == id }
        }
        val deletedAt = if (record.deleted) {
            campi.numero("deleted_at") ?: record.updatedAt
        } else {
            campi.numero("deleted_at")
        }

        db.syncQueries.syncUpsertTxn(
            id = record.id,
            ledger_id = ledgerId,
            kind = campi.testo("kind") ?: "expense",
            txn_date = campi.numero("txn_date") ?: 0L,
            txn_time = campi.numero("txn_time"),
            note = campi.testo("note"),
            person_id = personId,
            recurrence_id = campi.testo("recurrence_id"),
            import_batch_id = importBatchId,
            created_at = campi.numero("created_at") ?: record.updatedAt,
            updated_at = record.updatedAt,
            deleted_at = deletedAt,
            modified_by = campi.testo("modified_by"),
        )
    }

    /** @return gli id delle righe che il documento porta, quelle da tenere vive. */
    private fun scriviRighe(
        txnId: String,
        righe: List<Map<String, SyncValue>>,
        quando: Long,
    ): List<String> = righe.mapIndexed { posto, linea ->
        val id = linea.testo("id") ?: "$txnId-$posto"
        val categoryId = linea.testo("category_id")?.takeIf { catId ->
            db.categoryQueries.selectCategoryById(catId).executeAsOneOrNull() != null
        }
        val rawCurrency = linea.testo("currency") ?: "EUR"
        val currencyValida = if (db.currencyQueries.selectCurrencyByCode(rawCurrency).executeAsOneOrNull() != null) rawCurrency else "EUR"
        val rawEntered = linea.testo("entered_currency")
        val enteredCurrencyValida = rawEntered?.takeIf { code ->
            db.currencyQueries.selectCurrencyByCode(code).executeAsOneOrNull() != null
        }

        // Gia' verificato in scrivi(): se non esistesse, il documento intero
        // sarebbe stato messo da parte prima di arrivare qui.
        val accountId = linea.testo("account_id") ?: ""

        db.syncQueries.syncUpsertTxnLine(
            id = id,
            txn_id = txnId,
            ledger_id = ledgerId,
            account_id = accountId,
            category_id = categoryId,
            amount = linea.numero("amount") ?: 0L,
            currency = currencyValida,
            amount_base = linea.numero("amount_base") ?: 0L,
            base_currency = linea.testo("base_currency") ?: "EUR",
            applied_rate = linea.decimale("applied_rate"),
            reference_rate = linea.decimale("reference_rate"),
            entered_amount = linea.numero("entered_amount"),
            entered_currency = enteredCurrencyValida,
            direction = linea.testo("direction") ?: "out",
            line_note = linea.testo("line_note"),
            sort_order = linea.numero("sort_order") ?: posto.toLong(),
            updated_at = linea.numero("updated_at") ?: quando,
            // Una riga che arriva dentro il documento e' viva: se fosse stata
            // cancellata non ci sarebbe. Rimetterla a nullo e' quello che la fa
            // tornare dopo un ripensamento.
            deleted_at = null,
            modified_by = linea.testo("modified_by"),
        )
        id
    }

    /**
     * Le righe che qui c'erano e nel documento non ci sono piu'.
     *
     * Cancellazione logica: un credito punta a una riga, e togliere la riga di
     * mezzo lo staccherebbe - e con lui il rimborso che quella spesa aspettava.
     */
    private fun spegniLeRigheSparite(txnId: String, vive: List<String>, quando: Long) {
        if (vive.isEmpty()) db.syncQueries.syncSoftDeleteAllLines(quando, txnId)
        else db.syncQueries.syncSoftDeleteLinesNotIn(quando, txnId, vive)
    }

    /**
     * I tag: si spengono tutti e si riaccendono quelli che il documento porta.
     *
     * E' l'unico posto dove si puo' fare cosi': la riga di legame non ha
     * nessuno che le punti, e riscriverla non stacca niente.
     */
    private fun scriviTag(txnId: String, etichette: List<Map<String, SyncValue>>, quando: Long) {
        db.syncQueries.syncClearTagsOfTxn(quando, txnId)
        val tagEsistenti = db.categoryQueries.selectAllTags(ledgerId).executeAsList().map { it.id }.toSet()
        etichette.mapNotNull { it.testo("tag_id") }
            .filter { it in tagEsistenti }
            .forEach { tagId ->
                db.txnQueries.insertTxnTag(Txn_tag(txnId, tagId, quando, null, null))
            }
    }
}

/** Tutti gli adattatori, generati e non, nell'ordine in cui si spediscono. */
fun tuttiGliAdattatori(db: MyBudgetDb, ledgerId: String): List<SyncAdapter> {
    val generati = adattatoriGenerati(db, ledgerId)
    // Il movimento va dopo conti, categorie, tag e persone - a cui punta - e
    // prima dei crediti, che puntano alle sue righe.
    val (prima, dopo) = generati.partition {
        it.entity.ordinal < SyncEntity.TRANSACTION.ordinal
    }
    return prima + TransactionAdapter(db, ledgerId) + dopo
}

/** Serve a non far dimenticare [Txn_line] fra gli import quando si rigenera. */
private typealias RigaDiMovimento = Txn_line
