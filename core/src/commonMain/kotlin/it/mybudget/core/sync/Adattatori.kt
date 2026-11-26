package it.mybudget.core.sync

import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.db.Account_type
import it.mybudget.core.db.Category
import it.mybudget.core.db.Tag
import it.mybudget.core.db.Person
import it.mybudget.core.db.Account
import it.mybudget.core.db.Claim
import it.mybudget.core.db.Claim_settlement
import it.mybudget.core.db.Recurrence
import it.mybudget.core.db.Budget
import it.mybudget.core.db.Savings_goal
import it.mybudget.core.db.Txn_template
import it.mybudget.core.db.Category_plan
import it.mybudget.core.db.Notification_setting

/**
 * Gli adattatori, uno per tipo di dato.
 *
 * Generato da tools/genera_adattatori.py a partire da docs/schema.sql.
 * Non modificare a mano: correggere lo schema, o il generatore, e rigenerare.
 *
 * Scritti a mano sarebbero nove classi che elencano ognuna tutte le proprie
 * colonne quattro volte, e un campo dimenticato non farebbe fallire niente:
 * smetterebbe soltanto di viaggiare. In una sincronizzazione un campo che non
 * viaggia e' un dato vivo su un dispositivo e perso sull'altro, e lo si scopre
 * mesi dopo guardando due totali che non tornano.
 *
 * Fuori dai campi restano l'identificatore, che e' il nome del documento, il
 * registro, che e' il percorso, e la data di modifica, che sta gia' per conto
 * suo dentro [SyncRecord] perche' e' quella che decide chi vince.
 *
 * Il movimento non e' qui: e' **un solo documento** con dentro le sue righe e
 * i suoi tag - le regole di sicurezza non prevedono una collezione per le
 * righe - e sta scritto a mano in TransactionAdapter.kt.
 */
/** Il tipo di dato `account_type`, come documenti `account type`. */
class AdattatoreTipiConto(
    private val db: MyBudgetDb,
    private val ledgerId: String,
) : SyncAdapter {

    override val entity = SyncEntity.ACCOUNT_TYPE

    override fun cambiate(dopo: Posizione, limite: Int): List<SyncRecord> =
        db.syncQueries.syncChangedAccountType(ledgerId, dopo.quando, dopo.quale, limite.toLong())
            .executeAsList().map { comeRecord(it) }

    override fun quandoLocale(id: String): Long? =
        db.syncQueries.syncAccountTypeById(id).executeAsOneOrNull()?.updated_at

    override fun leggi(id: String): SyncRecord? =
        db.syncQueries.syncAccountTypeById(id).executeAsOneOrNull()?.let { comeRecord(it) }

    override fun scrivi(record: SyncRecord, seManca: SeMancaRiferimento): Boolean {
        val campi = record.fields
        val deletedAt = if (record.deleted) (campi.numero("deleted_at") ?: record.updatedAt) else campi.numero("deleted_at")
        db.syncQueries.syncUpsertAccountType(
            id = record.id,
            ledger_id = ledgerId,
            name = campi.testo("name") ?: "",
            icon = campi.testo("icon"),
            color = campi.testo("color"),
            default_liquid = campi.numero("default_liquid") ?: 0L,
            default_net_worth = campi.numero("default_net_worth") ?: 0L,
            allows_negative = campi.numero("allows_negative") ?: 0L,
            is_system = campi.numero("is_system") ?: 0L,
            sort_order = campi.numero("sort_order") ?: 0L,
            updated_at = record.updatedAt,
            deleted_at = deletedAt,
            modified_by = campi.testo("modified_by"),
        )
        return true
    }

    private fun comeRecord(riga: Account_type) = SyncRecord(
        entity = entity,
        id = riga.id,
        updatedAt = riga.updated_at,
        deleted = riga.deleted_at != null,
        fields = mapOf(
            "name" to SyncValue.Testo(riga.name),
            "icon" to SyncValue.di(riga.icon),
            "color" to SyncValue.di(riga.color),
            "default_liquid" to SyncValue.Numero(riga.default_liquid),
            "default_net_worth" to SyncValue.Numero(riga.default_net_worth),
            "allows_negative" to SyncValue.Numero(riga.allows_negative),
            "is_system" to SyncValue.Numero(riga.is_system),
            "sort_order" to SyncValue.Numero(riga.sort_order),
            "deleted_at" to SyncValue.di(riga.deleted_at),
            "modified_by" to SyncValue.di(riga.modified_by),
        ),
    )
}

/** Il tipo di dato `category`, come documenti `category`. */
class AdattatoreCategorie(
    private val db: MyBudgetDb,
    private val ledgerId: String,
) : SyncAdapter {

    override val entity = SyncEntity.CATEGORY

    override fun cambiate(dopo: Posizione, limite: Int): List<SyncRecord> =
        db.syncQueries.syncChangedCategory(ledgerId, dopo.quando, dopo.quale, limite.toLong())
            .executeAsList().map { comeRecord(it) }

    override fun quandoLocale(id: String): Long? =
        db.syncQueries.syncCategoryById(id).executeAsOneOrNull()?.updated_at

    override fun leggi(id: String): SyncRecord? =
        db.syncQueries.syncCategoryById(id).executeAsOneOrNull()?.let { comeRecord(it) }

    override fun scrivi(record: SyncRecord, seManca: SeMancaRiferimento): Boolean {
        val campi = record.fields
        val aspetta = !record.deleted && seManca == SeMancaRiferimento.ASPETTA
        val rawParent = campi.testo("parent_id")
        val parentValido = rawParent?.takeIf { p ->
            db.categoryQueries.selectCategoryById(p).executeAsOneOrNull() != null
        }
        if (aspetta && rawParent != null && parentValido == null) return false
        val deletedAt = if (record.deleted) (campi.numero("deleted_at") ?: record.updatedAt) else campi.numero("deleted_at")
        db.syncQueries.syncUpsertCategory(
            id = record.id,
            ledger_id = ledgerId,
            parent_id = parentValido,
            name = campi.testo("name") ?: "",
            kind = campi.testo("kind") ?: "",
            icon = campi.testo("icon"),
            color = campi.testo("color"),
            archived = campi.numero("archived") ?: 0L,
            sort_order = campi.numero("sort_order") ?: 0L,
            updated_at = record.updatedAt,
            deleted_at = deletedAt,
            modified_by = campi.testo("modified_by"),
        )
        return true
    }

    private fun comeRecord(riga: Category) = SyncRecord(
        entity = entity,
        id = riga.id,
        updatedAt = riga.updated_at,
        deleted = riga.deleted_at != null,
        fields = mapOf(
            "parent_id" to SyncValue.di(riga.parent_id),
            "name" to SyncValue.Testo(riga.name),
            "kind" to SyncValue.Testo(riga.kind),
            "icon" to SyncValue.di(riga.icon),
            "color" to SyncValue.di(riga.color),
            "archived" to SyncValue.Numero(riga.archived),
            "sort_order" to SyncValue.Numero(riga.sort_order),
            "deleted_at" to SyncValue.di(riga.deleted_at),
            "modified_by" to SyncValue.di(riga.modified_by),
        ),
    )
}

/** Il tipo di dato `tag`, come documenti `tag`. */
class AdattatoreTag(
    private val db: MyBudgetDb,
    private val ledgerId: String,
) : SyncAdapter {

    override val entity = SyncEntity.TAG

    override fun cambiate(dopo: Posizione, limite: Int): List<SyncRecord> =
        db.syncQueries.syncChangedTag(ledgerId, dopo.quando, dopo.quale, limite.toLong())
            .executeAsList().map { comeRecord(it) }

    override fun quandoLocale(id: String): Long? =
        db.syncQueries.syncTagById(id).executeAsOneOrNull()?.updated_at

    override fun leggi(id: String): SyncRecord? =
        db.syncQueries.syncTagById(id).executeAsOneOrNull()?.let { comeRecord(it) }

    override fun scrivi(record: SyncRecord, seManca: SeMancaRiferimento): Boolean {
        val campi = record.fields
        val deletedAt = if (record.deleted) (campi.numero("deleted_at") ?: record.updatedAt) else campi.numero("deleted_at")
        db.syncQueries.syncUpsertTag(
            id = record.id,
            ledger_id = ledgerId,
            name = campi.testo("name") ?: "",
            color = campi.testo("color"),
            archived = campi.numero("archived") ?: 0L,
            updated_at = record.updatedAt,
            deleted_at = deletedAt,
            modified_by = campi.testo("modified_by"),
        )
        return true
    }

    private fun comeRecord(riga: Tag) = SyncRecord(
        entity = entity,
        id = riga.id,
        updatedAt = riga.updated_at,
        deleted = riga.deleted_at != null,
        fields = mapOf(
            "name" to SyncValue.Testo(riga.name),
            "color" to SyncValue.di(riga.color),
            "archived" to SyncValue.Numero(riga.archived),
            "deleted_at" to SyncValue.di(riga.deleted_at),
            "modified_by" to SyncValue.di(riga.modified_by),
        ),
    )
}

/** Il tipo di dato `person`, come documenti `person`. */
class AdattatorePersone(
    private val db: MyBudgetDb,
    private val ledgerId: String,
) : SyncAdapter {

    override val entity = SyncEntity.PERSON

    override fun cambiate(dopo: Posizione, limite: Int): List<SyncRecord> =
        db.syncQueries.syncChangedPerson(ledgerId, dopo.quando, dopo.quale, limite.toLong())
            .executeAsList().map { comeRecord(it) }

    override fun quandoLocale(id: String): Long? =
        db.syncQueries.syncPersonById(id).executeAsOneOrNull()?.updated_at

    override fun leggi(id: String): SyncRecord? =
        db.syncQueries.syncPersonById(id).executeAsOneOrNull()?.let { comeRecord(it) }

    override fun scrivi(record: SyncRecord, seManca: SeMancaRiferimento): Boolean {
        val campi = record.fields
        val deletedAt = if (record.deleted) (campi.numero("deleted_at") ?: record.updatedAt) else campi.numero("deleted_at")
        db.syncQueries.syncUpsertPerson(
            id = record.id,
            ledger_id = ledgerId,
            name = campi.testo("name") ?: "",
            notes = campi.testo("notes"),
            color = campi.testo("color"),
            archived = campi.numero("archived") ?: 0L,
            updated_at = record.updatedAt,
            deleted_at = deletedAt,
            modified_by = campi.testo("modified_by"),
        )
        return true
    }

    private fun comeRecord(riga: Person) = SyncRecord(
        entity = entity,
        id = riga.id,
        updatedAt = riga.updated_at,
        deleted = riga.deleted_at != null,
        fields = mapOf(
            "name" to SyncValue.Testo(riga.name),
            "notes" to SyncValue.di(riga.notes),
            "color" to SyncValue.di(riga.color),
            "archived" to SyncValue.Numero(riga.archived),
            "deleted_at" to SyncValue.di(riga.deleted_at),
            "modified_by" to SyncValue.di(riga.modified_by),
        ),
    )
}

/** Il tipo di dato `account`, come documenti `account`. */
class AdattatoreConti(
    private val db: MyBudgetDb,
    private val ledgerId: String,
) : SyncAdapter {

    override val entity = SyncEntity.ACCOUNT

    override fun cambiate(dopo: Posizione, limite: Int): List<SyncRecord> =
        db.syncQueries.syncChangedAccount(ledgerId, dopo.quando, dopo.quale, limite.toLong())
            .executeAsList().map { comeRecord(it) }

    override fun quandoLocale(id: String): Long? =
        db.syncQueries.syncAccountById(id).executeAsOneOrNull()?.updated_at

    override fun leggi(id: String): SyncRecord? =
        db.syncQueries.syncAccountById(id).executeAsOneOrNull()?.let { comeRecord(it) }

    override fun scrivi(record: SyncRecord, seManca: SeMancaRiferimento): Boolean {
        val campi = record.fields
        val rawType = campi.testo("type_id") ?: ""
        val types = db.accountQueries.selectAllAccountTypes(ledgerId).executeAsList()
        val typeValido = if (types.any { it.id == rawType }) rawType else (types.firstOrNull()?.id ?: rawType)
        val rawCurr = campi.testo("currency") ?: "EUR"
        val currValida = if (db.currencyQueries.selectCurrencyByCode(rawCurr).executeAsOneOrNull() != null) rawCurr else "EUR"
        val deletedAt = if (record.deleted) (campi.numero("deleted_at") ?: record.updatedAt) else campi.numero("deleted_at")

        db.syncQueries.syncUpsertAccount(
            id = record.id,
            ledger_id = ledgerId,
            name = campi.testo("name") ?: "",
            type_id = typeValido,
            currency = currValida,
            opening_balance = campi.numero("opening_balance") ?: 0L,
            opening_date = campi.numero("opening_date") ?: 0L,
            needs_opening_balance = campi.numero("needs_opening_balance") ?: 0L,
            counts_liquidity = campi.numero("counts_liquidity") ?: 0L,
            counts_net_worth = campi.numero("counts_net_worth") ?: 0L,
            archived = campi.numero("archived") ?: 0L,
            archived_at = campi.numero("archived_at"),
            closed = campi.numero("closed") ?: 0L,
            closed_at = campi.numero("closed_at"),
            low_balance_alert = campi.numero("low_balance_alert"),
            color = campi.testo("color"),
            icon = campi.testo("icon"),
            notes = campi.testo("notes"),
            sort_order = campi.numero("sort_order") ?: 0L,
            cached_balance = campi.numero("cached_balance") ?: 0L,
            cached_at = campi.numero("cached_at"),
            updated_at = record.updatedAt,
            deleted_at = deletedAt,
            modified_by = campi.testo("modified_by"),
        )
        return true
    }

    private fun comeRecord(riga: Account) = SyncRecord(
        entity = entity,
        id = riga.id,
        updatedAt = riga.updated_at,
        deleted = riga.deleted_at != null,
        fields = mapOf(
            "name" to SyncValue.Testo(riga.name),
            "type_id" to SyncValue.Testo(riga.type_id),
            "currency" to SyncValue.Testo(riga.currency),
            "opening_balance" to SyncValue.Numero(riga.opening_balance),
            "opening_date" to SyncValue.Numero(riga.opening_date),
            "needs_opening_balance" to SyncValue.Numero(riga.needs_opening_balance),
            "counts_liquidity" to SyncValue.Numero(riga.counts_liquidity),
            "counts_net_worth" to SyncValue.Numero(riga.counts_net_worth),
            "archived" to SyncValue.Numero(riga.archived),
            "archived_at" to SyncValue.di(riga.archived_at),
            "closed" to SyncValue.Numero(riga.closed),
            "closed_at" to SyncValue.di(riga.closed_at),
            "low_balance_alert" to SyncValue.di(riga.low_balance_alert),
            "color" to SyncValue.di(riga.color),
            "icon" to SyncValue.di(riga.icon),
            "notes" to SyncValue.di(riga.notes),
            "sort_order" to SyncValue.Numero(riga.sort_order),
            "cached_balance" to SyncValue.Numero(riga.cached_balance),
            "cached_at" to SyncValue.di(riga.cached_at),
            "deleted_at" to SyncValue.di(riga.deleted_at),
            "modified_by" to SyncValue.di(riga.modified_by),
        ),
    )
}

/** Il tipo di dato `claim`, come documenti `claim`. */
class AdattatoreCrediti(
    private val db: MyBudgetDb,
    private val ledgerId: String,
) : SyncAdapter {

    override val entity = SyncEntity.CLAIM

    override fun cambiate(dopo: Posizione, limite: Int): List<SyncRecord> =
        db.syncQueries.syncChangedClaim(ledgerId, dopo.quando, dopo.quale, limite.toLong())
            .executeAsList().map { comeRecord(it) }

    override fun quandoLocale(id: String): Long? =
        db.syncQueries.syncClaimById(id).executeAsOneOrNull()?.updated_at

    override fun leggi(id: String): SyncRecord? =
        db.syncQueries.syncClaimById(id).executeAsOneOrNull()?.let { comeRecord(it) }

    override fun scrivi(record: SyncRecord, seManca: SeMancaRiferimento): Boolean {
        val campi = record.fields
        val lineId = campi.testo("txn_line_id") ?: ""
        val personId = campi.testo("person_id") ?: ""
        val lineOk = db.syncQueries.syncTxnLineById(lineId).executeAsOneOrNull() != null
        val personOk = db.personQueries.selectPersonById(personId).executeAsOneOrNull() != null
        // txn_line_id e person_id sono chiavi esterne obbligatorie: un credito
        // non ha senso senza la riga da cui nasce o la persona a cui e' dovuto,
        // e non c'e' un valore di ripiego che non ne cambi il significato. Se
        // non sono ancora arrivati in locale, il chiamante mette da parte
        // questo record e lo ritenta piu' avanti invece di scartarlo.
        if (!lineOk || !personOk) return false

        val rawCurr = campi.testo("currency") ?: "EUR"
        val currValida = if (db.currencyQueries.selectCurrencyByCode(rawCurr).executeAsOneOrNull() != null) rawCurr else "EUR"
        val deletedAt = if (record.deleted) (campi.numero("deleted_at") ?: record.updatedAt) else campi.numero("deleted_at")

        db.syncQueries.syncUpsertClaim(
            id = record.id,
            ledger_id = ledgerId,
            txn_line_id = lineId,
            person_id = personId,
            expected_amount = campi.numero("expected_amount") ?: 0L,
            currency = currValida,
            status = campi.testo("status") ?: "",
            opened_date = campi.numero("opened_date") ?: 0L,
            closed_date = campi.numero("closed_date"),
            notes = campi.testo("notes"),
            updated_at = record.updatedAt,
            deleted_at = deletedAt,
            modified_by = campi.testo("modified_by"),
        )
        return true
    }

    private fun comeRecord(riga: Claim) = SyncRecord(
        entity = entity,
        id = riga.id,
        updatedAt = riga.updated_at,
        deleted = riga.deleted_at != null,
        fields = mapOf(
            "txn_line_id" to SyncValue.Testo(riga.txn_line_id),
            "person_id" to SyncValue.Testo(riga.person_id),
            "expected_amount" to SyncValue.Numero(riga.expected_amount),
            "currency" to SyncValue.Testo(riga.currency),
            "status" to SyncValue.Testo(riga.status),
            "opened_date" to SyncValue.Numero(riga.opened_date),
            "closed_date" to SyncValue.di(riga.closed_date),
            "notes" to SyncValue.di(riga.notes),
            "deleted_at" to SyncValue.di(riga.deleted_at),
            "modified_by" to SyncValue.di(riga.modified_by),
        ),
    )
}

/** Il tipo di dato `claim_settlement`, come documenti `claim settlement`. */
class AdattatoreSaldature(
    private val db: MyBudgetDb,
    private val ledgerId: String,
) : SyncAdapter {

    override val entity = SyncEntity.CLAIM_SETTLEMENT

    override fun cambiate(dopo: Posizione, limite: Int): List<SyncRecord> =
        db.syncQueries.syncChangedClaimSettlement(ledgerId, dopo.quando, dopo.quale, limite.toLong())
            .executeAsList().map { comeRecord(it) }

    override fun quandoLocale(id: String): Long? =
        db.syncQueries.syncClaimSettlementById(id).executeAsOneOrNull()?.updated_at

    override fun leggi(id: String): SyncRecord? =
        db.syncQueries.syncClaimSettlementById(id).executeAsOneOrNull()?.let { comeRecord(it) }

    override fun scrivi(record: SyncRecord, seManca: SeMancaRiferimento): Boolean {
        val campi = record.fields
        val claimId = campi.testo("claim_id") ?: ""
        val claimOk = db.claimQueries.selectClaimById(claimId).executeAsOneOrNull() != null
        // claim_id e' una chiave esterna obbligatoria: una saldatura senza il
        // credito che salda non ha senso. Se il credito non e' ancora arrivato
        // in locale, si mette da parte e si ritenta - non si scarta.
        if (!claimOk) return false

        val aspetta = !record.deleted && seManca == SeMancaRiferimento.ASPETTA
        val rawTxn = campi.testo("txn_id")
        val txnValido = rawTxn?.takeIf { t -> db.txnQueries.selectTxnById(t).executeAsOneOrNull() != null }
        if (aspetta && rawTxn != null && txnValido == null) return false
        val deletedAt = if (record.deleted) (campi.numero("deleted_at") ?: record.updatedAt) else campi.numero("deleted_at")

        db.syncQueries.syncUpsertClaimSettlement(
            id = record.id,
            ledger_id = ledgerId,
            claim_id = claimId,
            txn_id = txnValido,
            amount = campi.numero("amount") ?: 0L,
            settled_date = campi.numero("settled_date") ?: 0L,
            notes = campi.testo("notes"),
            updated_at = record.updatedAt,
            deleted_at = deletedAt,
            modified_by = campi.testo("modified_by"),
        )
        return true
    }

    private fun comeRecord(riga: Claim_settlement) = SyncRecord(
        entity = entity,
        id = riga.id,
        updatedAt = riga.updated_at,
        deleted = riga.deleted_at != null,
        fields = mapOf(
            "claim_id" to SyncValue.Testo(riga.claim_id),
            "txn_id" to SyncValue.di(riga.txn_id),
            "amount" to SyncValue.Numero(riga.amount),
            "settled_date" to SyncValue.Numero(riga.settled_date),
            "notes" to SyncValue.di(riga.notes),
            "deleted_at" to SyncValue.di(riga.deleted_at),
            "modified_by" to SyncValue.di(riga.modified_by),
        ),
    )
}

/** Il tipo di dato `recurrence`, come documenti `recurrence`. */
class AdattatoreRicorrenti(
    private val db: MyBudgetDb,
    private val ledgerId: String,
) : SyncAdapter {

    override val entity = SyncEntity.RECURRENCE

    override fun cambiate(dopo: Posizione, limite: Int): List<SyncRecord> =
        db.syncQueries.syncChangedRecurrence(ledgerId, dopo.quando, dopo.quale, limite.toLong())
            .executeAsList().map { comeRecord(it) }

    override fun quandoLocale(id: String): Long? =
        db.syncQueries.syncRecurrenceById(id).executeAsOneOrNull()?.updated_at

    override fun leggi(id: String): SyncRecord? =
        db.syncQueries.syncRecurrenceById(id).executeAsOneOrNull()?.let { comeRecord(it) }

    override fun scrivi(record: SyncRecord, seManca: SeMancaRiferimento): Boolean {
        val campi = record.fields
        val deletedAt = if (record.deleted) (campi.numero("deleted_at") ?: record.updatedAt) else campi.numero("deleted_at")
        db.syncQueries.syncUpsertRecurrence(
            id = record.id,
            ledger_id = ledgerId,
            name = campi.testo("name") ?: "",
            template_json = campi.testo("template_json") ?: "",
            rule = campi.testo("rule") ?: "",
            next_date = campi.numero("next_date"),
            last_run_date = campi.numero("last_run_date"),
            end_date = campi.numero("end_date"),
            auto_create = campi.numero("auto_create") ?: 0L,
            remind_days = campi.numero("remind_days") ?: 0L,
            active = campi.numero("active") ?: 0L,
            max_occurrences = campi.numero("max_occurrences"),
            occurrences_done = campi.numero("occurrences_done") ?: 0L,
            updated_at = record.updatedAt,
            deleted_at = deletedAt,
            modified_by = campi.testo("modified_by"),
        )
        return true
    }

    private fun comeRecord(riga: Recurrence) = SyncRecord(
        entity = entity,
        id = riga.id,
        updatedAt = riga.updated_at,
        deleted = riga.deleted_at != null,
        fields = mapOf(
            "name" to SyncValue.Testo(riga.name),
            "template_json" to SyncValue.Testo(riga.template_json),
            "rule" to SyncValue.Testo(riga.rule),
            "next_date" to SyncValue.di(riga.next_date),
            "last_run_date" to SyncValue.di(riga.last_run_date),
            "end_date" to SyncValue.di(riga.end_date),
            "auto_create" to SyncValue.Numero(riga.auto_create),
            "remind_days" to SyncValue.Numero(riga.remind_days),
            "active" to SyncValue.Numero(riga.active),
            "max_occurrences" to SyncValue.di(riga.max_occurrences),
            "occurrences_done" to SyncValue.Numero(riga.occurrences_done),
            "deleted_at" to SyncValue.di(riga.deleted_at),
            "modified_by" to SyncValue.di(riga.modified_by),
        ),
    )
}

/** Il tipo di dato `budget`, come documenti `budget`. */
class AdattatoreBudget(
    private val db: MyBudgetDb,
    private val ledgerId: String,
) : SyncAdapter {

    override val entity = SyncEntity.BUDGET

    override fun cambiate(dopo: Posizione, limite: Int): List<SyncRecord> =
        db.syncQueries.syncChangedBudget(ledgerId, dopo.quando, dopo.quale, limite.toLong())
            .executeAsList().map { comeRecord(it) }

    override fun quandoLocale(id: String): Long? =
        db.syncQueries.syncBudgetById(id).executeAsOneOrNull()?.updated_at

    override fun leggi(id: String): SyncRecord? =
        db.syncQueries.syncBudgetById(id).executeAsOneOrNull()?.let { comeRecord(it) }

    override fun scrivi(record: SyncRecord, seManca: SeMancaRiferimento): Boolean {
        val campi = record.fields
        val aspetta = !record.deleted && seManca == SeMancaRiferimento.ASPETTA
        val rawCat = campi.testo("category_id")
        val catId = rawCat?.takeIf { c -> db.categoryQueries.selectCategoryById(c).executeAsOneOrNull() != null }
        if (aspetta && rawCat != null && catId == null) return false
        val rawCurr = campi.testo("currency") ?: "EUR"
        val currValida = if (db.currencyQueries.selectCurrencyByCode(rawCurr).executeAsOneOrNull() != null) rawCurr else "EUR"
        val deletedAt = if (record.deleted) (campi.numero("deleted_at") ?: record.updatedAt) else campi.numero("deleted_at")

        db.syncQueries.syncUpsertBudget(
            id = record.id,
            ledger_id = ledgerId,
            name = campi.testo("name") ?: "",
            category_id = catId,
            amount = campi.numero("amount") ?: 0L,
            currency = currValida,
            period = campi.testo("period") ?: "",
            start_date = campi.numero("start_date") ?: 0L,
            end_date = campi.numero("end_date"),
            rollover = campi.numero("rollover") ?: 0L,
            active = campi.numero("active") ?: 0L,
            updated_at = record.updatedAt,
            deleted_at = deletedAt,
            modified_by = campi.testo("modified_by"),
        )
        return true
    }

    private fun comeRecord(riga: Budget) = SyncRecord(
        entity = entity,
        id = riga.id,
        updatedAt = riga.updated_at,
        deleted = riga.deleted_at != null,
        fields = mapOf(
            "name" to SyncValue.Testo(riga.name),
            "category_id" to SyncValue.di(riga.category_id),
            "amount" to SyncValue.Numero(riga.amount),
            "currency" to SyncValue.Testo(riga.currency),
            "period" to SyncValue.Testo(riga.period),
            "start_date" to SyncValue.Numero(riga.start_date),
            "end_date" to SyncValue.di(riga.end_date),
            "rollover" to SyncValue.Numero(riga.rollover),
            "active" to SyncValue.Numero(riga.active),
            "deleted_at" to SyncValue.di(riga.deleted_at),
            "modified_by" to SyncValue.di(riga.modified_by),
        ),
    )
}

/** Il tipo di dato `savings_goal`, come documenti `savings goal`. */
class AdattatoreObiettivi(
    private val db: MyBudgetDb,
    private val ledgerId: String,
) : SyncAdapter {

    override val entity = SyncEntity.SAVINGS_GOAL

    override fun cambiate(dopo: Posizione, limite: Int): List<SyncRecord> =
        db.syncQueries.syncChangedSavingsGoal(ledgerId, dopo.quando, dopo.quale, limite.toLong())
            .executeAsList().map { comeRecord(it) }

    override fun quandoLocale(id: String): Long? =
        db.syncQueries.syncSavingsGoalById(id).executeAsOneOrNull()?.updated_at

    override fun leggi(id: String): SyncRecord? =
        db.syncQueries.syncSavingsGoalById(id).executeAsOneOrNull()?.let { comeRecord(it) }

    override fun scrivi(record: SyncRecord, seManca: SeMancaRiferimento): Boolean {
        val campi = record.fields
        val aspetta = !record.deleted && seManca == SeMancaRiferimento.ASPETTA
        val rawAcc = campi.testo("account_id")
        val accId = rawAcc?.takeIf { a -> db.accountQueries.selectAccountById(a).executeAsOneOrNull() != null }
        if (aspetta && rawAcc != null && accId == null) return false
        val rawCurr = campi.testo("currency") ?: "EUR"
        val currValida = if (db.currencyQueries.selectCurrencyByCode(rawCurr).executeAsOneOrNull() != null) rawCurr else "EUR"
        val deletedAt = if (record.deleted) (campi.numero("deleted_at") ?: record.updatedAt) else campi.numero("deleted_at")

        db.syncQueries.syncUpsertSavingsGoal(
            id = record.id,
            ledger_id = ledgerId,
            name = campi.testo("name") ?: "",
            target_amount = campi.numero("target_amount") ?: 0L,
            currency = currValida,
            account_id = accId,
            target_date = campi.numero("target_date"),
            achieved_at = campi.numero("achieved_at"),
            updated_at = record.updatedAt,
            deleted_at = deletedAt,
            modified_by = campi.testo("modified_by"),
        )
        return true
    }

    private fun comeRecord(riga: Savings_goal) = SyncRecord(
        entity = entity,
        id = riga.id,
        updatedAt = riga.updated_at,
        deleted = riga.deleted_at != null,
        fields = mapOf(
            "name" to SyncValue.Testo(riga.name),
            "target_amount" to SyncValue.Numero(riga.target_amount),
            "currency" to SyncValue.Testo(riga.currency),
            "account_id" to SyncValue.di(riga.account_id),
            "target_date" to SyncValue.di(riga.target_date),
            "achieved_at" to SyncValue.di(riga.achieved_at),
            "deleted_at" to SyncValue.di(riga.deleted_at),
            "modified_by" to SyncValue.di(riga.modified_by),
        ),
    )
}

/** Il tipo di dato `txn_template`, come documenti `template`. */
class AdattatoreModelli(
    private val db: MyBudgetDb,
    private val ledgerId: String,
) : SyncAdapter {

    override val entity = SyncEntity.TEMPLATE

    override fun cambiate(dopo: Posizione, limite: Int): List<SyncRecord> =
        db.syncQueries.syncChangedTxnTemplate(ledgerId, dopo.quando, dopo.quale, limite.toLong())
            .executeAsList().map { comeRecord(it) }

    override fun quandoLocale(id: String): Long? =
        db.syncQueries.syncTxnTemplateById(id).executeAsOneOrNull()?.updated_at

    override fun leggi(id: String): SyncRecord? =
        db.syncQueries.syncTxnTemplateById(id).executeAsOneOrNull()?.let { comeRecord(it) }

    override fun scrivi(record: SyncRecord, seManca: SeMancaRiferimento): Boolean {
        val campi = record.fields
        val aspetta = !record.deleted && seManca == SeMancaRiferimento.ASPETTA
        val rawConto = campi.testo("account_id")
        val contoId = rawConto?.takeIf { a -> db.accountQueries.selectAccountById(a).executeAsOneOrNull() != null }
        if (aspetta && rawConto != null && contoId == null) return false
        val rawArrivo = campi.testo("to_account_id")
        val arrivoId = rawArrivo?.takeIf { a -> db.accountQueries.selectAccountById(a).executeAsOneOrNull() != null }
        if (aspetta && rawArrivo != null && arrivoId == null) return false
        val rawCat = campi.testo("category_id")
        val catId = rawCat?.takeIf { c -> db.categoryQueries.selectCategoryById(c).executeAsOneOrNull() != null }
        if (aspetta && rawCat != null && catId == null) return false
        val deletedAt = if (record.deleted) (campi.numero("deleted_at") ?: record.updatedAt) else campi.numero("deleted_at")
        db.syncQueries.syncUpsertTxnTemplate(
            id = record.id,
            ledger_id = ledgerId,
            name = campi.testo("name") ?: "",
            kind = campi.testo("kind") ?: "",
            note = campi.testo("note"),
            account_id = contoId,
            to_account_id = arrivoId,
            category_id = catId,
            amount = campi.numero("amount"),
            use_count = campi.numero("use_count") ?: 0L,
            created_at = campi.numero("created_at") ?: 0L,
            updated_at = record.updatedAt,
            deleted_at = deletedAt,
        )
        return true
    }

    private fun comeRecord(riga: Txn_template) = SyncRecord(
        entity = entity,
        id = riga.id,
        updatedAt = riga.updated_at,
        deleted = riga.deleted_at != null,
        fields = mapOf(
            "name" to SyncValue.Testo(riga.name),
            "kind" to SyncValue.Testo(riga.kind),
            "note" to SyncValue.di(riga.note),
            "account_id" to SyncValue.di(riga.account_id),
            "to_account_id" to SyncValue.di(riga.to_account_id),
            "category_id" to SyncValue.di(riga.category_id),
            "amount" to SyncValue.di(riga.amount),
            "use_count" to SyncValue.Numero(riga.use_count),
            "created_at" to SyncValue.Numero(riga.created_at),
            "deleted_at" to SyncValue.di(riga.deleted_at),
        ),
    )
}

/** Il tipo di dato `category_plan`, come documenti `category plan`. */
class AdattatorePianiCategoria(
    private val db: MyBudgetDb,
    private val ledgerId: String,
) : SyncAdapter {

    override val entity = SyncEntity.CATEGORY_PLAN

    override fun cambiate(dopo: Posizione, limite: Int): List<SyncRecord> =
        db.syncQueries.syncChangedCategoryPlan(ledgerId, dopo.quando, dopo.quale, limite.toLong())
            .executeAsList().map { comeRecord(it) }

    override fun quandoLocale(id: String): Long? =
        db.syncQueries.syncCategoryPlanById(id).executeAsOneOrNull()?.updated_at

    override fun leggi(id: String): SyncRecord? =
        db.syncQueries.syncCategoryPlanById(id).executeAsOneOrNull()?.let { comeRecord(it) }

    override fun scrivi(record: SyncRecord, seManca: SeMancaRiferimento): Boolean {
        val campi = record.fields
        val catId = campi.testo("category_id") ?: ""
        val catOk = db.categoryQueries.selectCategoryById(catId).executeAsOneOrNull() != null
        if (!catOk) return false

        val deletedAt = if (record.deleted) (campi.numero("deleted_at") ?: record.updatedAt) else campi.numero("deleted_at")

        db.syncQueries.syncUpsertCategoryPlan(
            id = record.id,
            ledger_id = ledgerId,
            category_id = catId,
            spend_type = campi.testo("spend_type"),
            goal_amount = campi.numero("goal_amount"),
            goal_start = campi.numero("goal_start"),
            goal_date = campi.numero("goal_date"),
            updated_at = record.updatedAt,
            deleted_at = deletedAt,
            modified_by = campi.testo("modified_by"),
        )
        return true
    }

    private fun comeRecord(riga: Category_plan) = SyncRecord(
        entity = entity,
        id = riga.id,
        updatedAt = riga.updated_at,
        deleted = riga.deleted_at != null,
        fields = mapOf(
            "category_id" to SyncValue.Testo(riga.category_id),
            "spend_type" to SyncValue.di(riga.spend_type),
            "goal_amount" to SyncValue.di(riga.goal_amount),
            "goal_start" to SyncValue.di(riga.goal_start),
            "goal_date" to SyncValue.di(riga.goal_date),
            "deleted_at" to SyncValue.di(riga.deleted_at),
            "modified_by" to SyncValue.di(riga.modified_by),
        ),
    )
}

/** Il tipo di dato `notification_setting`, come documenti `notification setting`. */
class AdattatoreAvvisi(
    private val db: MyBudgetDb,
    private val ledgerId: String,
) : SyncAdapter {

    override val entity = SyncEntity.NOTIFICATION_SETTING

    override fun cambiate(dopo: Posizione, limite: Int): List<SyncRecord> =
        db.syncQueries.syncChangedNotificationSetting(ledgerId, dopo.quando, dopo.quale, limite.toLong())
            .executeAsList().map { comeRecord(it) }

    override fun quandoLocale(id: String): Long? =
        db.syncQueries.syncNotificationSettingById(id).executeAsOneOrNull()?.updated_at

    override fun leggi(id: String): SyncRecord? =
        db.syncQueries.syncNotificationSettingById(id).executeAsOneOrNull()?.let { comeRecord(it) }

    override fun scrivi(record: SyncRecord, seManca: SeMancaRiferimento): Boolean {
        val campi = record.fields
        val deletedAt = if (record.deleted) (campi.numero("deleted_at") ?: record.updatedAt) else campi.numero("deleted_at")
        db.syncQueries.syncUpsertNotificationSetting(
            id = record.id,
            ledger_id = ledgerId,
            kind = campi.testo("kind") ?: "",
            enabled = campi.numero("enabled") ?: 0L,
            frequency = campi.testo("frequency") ?: "",
            time_of_day = campi.numero("time_of_day"),
            day_of_week = campi.numero("day_of_week"),
            day_of_month = campi.numero("day_of_month"),
            threshold = campi.numero("threshold"),
            scope_id = campi.testo("scope_id"),
            last_fired_at = campi.numero("last_fired_at"),
            updated_at = record.updatedAt,
            deleted_at = deletedAt,
            modified_by = campi.testo("modified_by"),
            interval_days = campi.numero("interval_days"),
        )
        return true
    }

    private fun comeRecord(riga: Notification_setting) = SyncRecord(
        entity = entity,
        id = riga.id,
        updatedAt = riga.updated_at,
        deleted = riga.deleted_at != null,
        fields = mapOf(
            "kind" to SyncValue.Testo(riga.kind),
            "enabled" to SyncValue.Numero(riga.enabled),
            "frequency" to SyncValue.Testo(riga.frequency),
            "time_of_day" to SyncValue.di(riga.time_of_day),
            "day_of_week" to SyncValue.di(riga.day_of_week),
            "day_of_month" to SyncValue.di(riga.day_of_month),
            "threshold" to SyncValue.di(riga.threshold),
            "scope_id" to SyncValue.di(riga.scope_id),
            "last_fired_at" to SyncValue.di(riga.last_fired_at),
            "deleted_at" to SyncValue.di(riga.deleted_at),
            "modified_by" to SyncValue.di(riga.modified_by),
            "interval_days" to SyncValue.di(riga.interval_days),
        ),
    )
}

/**
 * Tutti quelli generati, nell'ordine in cui si spediscono.
 *
 * L'ordine conta: un movimento che arriva prima del conto su cui sta e' un
 * movimento che l'altro dispositivo non sa dove mettere. Il movimento si
 * aggiunge da fuori, perche' non e' generato.
 */
fun adattatoriGenerati(db: MyBudgetDb, ledgerId: String): List<SyncAdapter> = listOf(
    AdattatoreTipiConto(db, ledgerId),
    AdattatoreCategorie(db, ledgerId),
    AdattatoreTag(db, ledgerId),
    AdattatorePersone(db, ledgerId),
    AdattatoreConti(db, ledgerId),
    AdattatoreCrediti(db, ledgerId),
    AdattatoreSaldature(db, ledgerId),
    AdattatoreRicorrenti(db, ledgerId),
    AdattatoreBudget(db, ledgerId),
    AdattatoreObiettivi(db, ledgerId),
    AdattatoreModelli(db, ledgerId),
    AdattatorePianiCategoria(db, ledgerId),
    AdattatoreAvvisi(db, ledgerId),
)
