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

    override fun cambiate(dopo: Long, limite: Int): List<SyncRecord> =
        db.syncQueries.syncChangedAccountType(ledgerId, dopo, limite.toLong())
            .executeAsList().map { comeRecord(it) }

    override fun quandoLocale(id: String): Long? =
        db.syncQueries.syncAccountTypeById(id).executeAsOneOrNull()?.updated_at

    override fun leggi(id: String): SyncRecord? =
        db.syncQueries.syncAccountTypeById(id).executeAsOneOrNull()?.let { comeRecord(it) }

    override fun scrivi(record: SyncRecord) {
        val campi = record.fields
        val esiste = db.syncQueries.syncAccountTypeById(record.id)
            .executeAsOneOrNull() != null
        if (esiste) {
            db.syncQueries.syncUpdateAccountType(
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
                deleted_at = campi.numero("deleted_at"),
                modified_by = campi.testo("modified_by"),
                id = record.id,
            )
        } else {
            db.syncQueries.syncInsertAccountType(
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
                deleted_at = campi.numero("deleted_at"),
                modified_by = campi.testo("modified_by"),
            )
        }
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

    override fun cambiate(dopo: Long, limite: Int): List<SyncRecord> =
        db.syncQueries.syncChangedCategory(ledgerId, dopo, limite.toLong())
            .executeAsList().map { comeRecord(it) }

    override fun quandoLocale(id: String): Long? =
        db.syncQueries.syncCategoryById(id).executeAsOneOrNull()?.updated_at

    override fun leggi(id: String): SyncRecord? =
        db.syncQueries.syncCategoryById(id).executeAsOneOrNull()?.let { comeRecord(it) }

    override fun scrivi(record: SyncRecord) {
        val campi = record.fields
        val esiste = db.syncQueries.syncCategoryById(record.id)
            .executeAsOneOrNull() != null
        if (esiste) {
            db.syncQueries.syncUpdateCategory(
                ledger_id = ledgerId,
                parent_id = campi.testo("parent_id"),
                name = campi.testo("name") ?: "",
                kind = campi.testo("kind") ?: "",
                icon = campi.testo("icon"),
                color = campi.testo("color"),
                archived = campi.numero("archived") ?: 0L,
                sort_order = campi.numero("sort_order") ?: 0L,
                updated_at = record.updatedAt,
                deleted_at = campi.numero("deleted_at"),
                modified_by = campi.testo("modified_by"),
                id = record.id,
            )
        } else {
            db.syncQueries.syncInsertCategory(
                id = record.id,
                ledger_id = ledgerId,
                parent_id = campi.testo("parent_id"),
                name = campi.testo("name") ?: "",
                kind = campi.testo("kind") ?: "",
                icon = campi.testo("icon"),
                color = campi.testo("color"),
                archived = campi.numero("archived") ?: 0L,
                sort_order = campi.numero("sort_order") ?: 0L,
                updated_at = record.updatedAt,
                deleted_at = campi.numero("deleted_at"),
                modified_by = campi.testo("modified_by"),
            )
        }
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

    override fun cambiate(dopo: Long, limite: Int): List<SyncRecord> =
        db.syncQueries.syncChangedTag(ledgerId, dopo, limite.toLong())
            .executeAsList().map { comeRecord(it) }

    override fun quandoLocale(id: String): Long? =
        db.syncQueries.syncTagById(id).executeAsOneOrNull()?.updated_at

    override fun leggi(id: String): SyncRecord? =
        db.syncQueries.syncTagById(id).executeAsOneOrNull()?.let { comeRecord(it) }

    override fun scrivi(record: SyncRecord) {
        val campi = record.fields
        val esiste = db.syncQueries.syncTagById(record.id)
            .executeAsOneOrNull() != null
        if (esiste) {
            db.syncQueries.syncUpdateTag(
                ledger_id = ledgerId,
                name = campi.testo("name") ?: "",
                color = campi.testo("color"),
                archived = campi.numero("archived") ?: 0L,
                updated_at = record.updatedAt,
                deleted_at = campi.numero("deleted_at"),
                modified_by = campi.testo("modified_by"),
                id = record.id,
            )
        } else {
            db.syncQueries.syncInsertTag(
                id = record.id,
                ledger_id = ledgerId,
                name = campi.testo("name") ?: "",
                color = campi.testo("color"),
                archived = campi.numero("archived") ?: 0L,
                updated_at = record.updatedAt,
                deleted_at = campi.numero("deleted_at"),
                modified_by = campi.testo("modified_by"),
            )
        }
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

    override fun cambiate(dopo: Long, limite: Int): List<SyncRecord> =
        db.syncQueries.syncChangedPerson(ledgerId, dopo, limite.toLong())
            .executeAsList().map { comeRecord(it) }

    override fun quandoLocale(id: String): Long? =
        db.syncQueries.syncPersonById(id).executeAsOneOrNull()?.updated_at

    override fun leggi(id: String): SyncRecord? =
        db.syncQueries.syncPersonById(id).executeAsOneOrNull()?.let { comeRecord(it) }

    override fun scrivi(record: SyncRecord) {
        val campi = record.fields
        val esiste = db.syncQueries.syncPersonById(record.id)
            .executeAsOneOrNull() != null
        if (esiste) {
            db.syncQueries.syncUpdatePerson(
                ledger_id = ledgerId,
                name = campi.testo("name") ?: "",
                notes = campi.testo("notes"),
                color = campi.testo("color"),
                archived = campi.numero("archived") ?: 0L,
                updated_at = record.updatedAt,
                deleted_at = campi.numero("deleted_at"),
                modified_by = campi.testo("modified_by"),
                id = record.id,
            )
        } else {
            db.syncQueries.syncInsertPerson(
                id = record.id,
                ledger_id = ledgerId,
                name = campi.testo("name") ?: "",
                notes = campi.testo("notes"),
                color = campi.testo("color"),
                archived = campi.numero("archived") ?: 0L,
                updated_at = record.updatedAt,
                deleted_at = campi.numero("deleted_at"),
                modified_by = campi.testo("modified_by"),
            )
        }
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

    override fun cambiate(dopo: Long, limite: Int): List<SyncRecord> =
        db.syncQueries.syncChangedAccount(ledgerId, dopo, limite.toLong())
            .executeAsList().map { comeRecord(it) }

    override fun quandoLocale(id: String): Long? =
        db.syncQueries.syncAccountById(id).executeAsOneOrNull()?.updated_at

    override fun leggi(id: String): SyncRecord? =
        db.syncQueries.syncAccountById(id).executeAsOneOrNull()?.let { comeRecord(it) }

    override fun scrivi(record: SyncRecord) {
        val campi = record.fields
        val esiste = db.syncQueries.syncAccountById(record.id)
            .executeAsOneOrNull() != null
        if (esiste) {
            db.syncQueries.syncUpdateAccount(
                ledger_id = ledgerId,
                name = campi.testo("name") ?: "",
                type_id = campi.testo("type_id") ?: "",
                currency = campi.testo("currency") ?: "",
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
                deleted_at = campi.numero("deleted_at"),
                modified_by = campi.testo("modified_by"),
                id = record.id,
            )
        } else {
            db.syncQueries.syncInsertAccount(
                id = record.id,
                ledger_id = ledgerId,
                name = campi.testo("name") ?: "",
                type_id = campi.testo("type_id") ?: "",
                currency = campi.testo("currency") ?: "",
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
                deleted_at = campi.numero("deleted_at"),
                modified_by = campi.testo("modified_by"),
            )
        }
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

    override fun cambiate(dopo: Long, limite: Int): List<SyncRecord> =
        db.syncQueries.syncChangedClaim(ledgerId, dopo, limite.toLong())
            .executeAsList().map { comeRecord(it) }

    override fun quandoLocale(id: String): Long? =
        db.syncQueries.syncClaimById(id).executeAsOneOrNull()?.updated_at

    override fun leggi(id: String): SyncRecord? =
        db.syncQueries.syncClaimById(id).executeAsOneOrNull()?.let { comeRecord(it) }

    override fun scrivi(record: SyncRecord) {
        val campi = record.fields
        val esiste = db.syncQueries.syncClaimById(record.id)
            .executeAsOneOrNull() != null
        if (esiste) {
            db.syncQueries.syncUpdateClaim(
                ledger_id = ledgerId,
                txn_line_id = campi.testo("txn_line_id") ?: "",
                person_id = campi.testo("person_id") ?: "",
                expected_amount = campi.numero("expected_amount") ?: 0L,
                currency = campi.testo("currency") ?: "",
                status = campi.testo("status") ?: "",
                opened_date = campi.numero("opened_date") ?: 0L,
                closed_date = campi.numero("closed_date"),
                notes = campi.testo("notes"),
                updated_at = record.updatedAt,
                deleted_at = campi.numero("deleted_at"),
                modified_by = campi.testo("modified_by"),
                id = record.id,
            )
        } else {
            db.syncQueries.syncInsertClaim(
                id = record.id,
                ledger_id = ledgerId,
                txn_line_id = campi.testo("txn_line_id") ?: "",
                person_id = campi.testo("person_id") ?: "",
                expected_amount = campi.numero("expected_amount") ?: 0L,
                currency = campi.testo("currency") ?: "",
                status = campi.testo("status") ?: "",
                opened_date = campi.numero("opened_date") ?: 0L,
                closed_date = campi.numero("closed_date"),
                notes = campi.testo("notes"),
                updated_at = record.updatedAt,
                deleted_at = campi.numero("deleted_at"),
                modified_by = campi.testo("modified_by"),
            )
        }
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

    override fun cambiate(dopo: Long, limite: Int): List<SyncRecord> =
        db.syncQueries.syncChangedClaimSettlement(ledgerId, dopo, limite.toLong())
            .executeAsList().map { comeRecord(it) }

    override fun quandoLocale(id: String): Long? =
        db.syncQueries.syncClaimSettlementById(id).executeAsOneOrNull()?.updated_at

    override fun leggi(id: String): SyncRecord? =
        db.syncQueries.syncClaimSettlementById(id).executeAsOneOrNull()?.let { comeRecord(it) }

    override fun scrivi(record: SyncRecord) {
        val campi = record.fields
        val esiste = db.syncQueries.syncClaimSettlementById(record.id)
            .executeAsOneOrNull() != null
        if (esiste) {
            db.syncQueries.syncUpdateClaimSettlement(
                ledger_id = ledgerId,
                claim_id = campi.testo("claim_id") ?: "",
                txn_id = campi.testo("txn_id"),
                amount = campi.numero("amount") ?: 0L,
                settled_date = campi.numero("settled_date") ?: 0L,
                notes = campi.testo("notes"),
                updated_at = record.updatedAt,
                deleted_at = campi.numero("deleted_at"),
                modified_by = campi.testo("modified_by"),
                id = record.id,
            )
        } else {
            db.syncQueries.syncInsertClaimSettlement(
                id = record.id,
                ledger_id = ledgerId,
                claim_id = campi.testo("claim_id") ?: "",
                txn_id = campi.testo("txn_id"),
                amount = campi.numero("amount") ?: 0L,
                settled_date = campi.numero("settled_date") ?: 0L,
                notes = campi.testo("notes"),
                updated_at = record.updatedAt,
                deleted_at = campi.numero("deleted_at"),
                modified_by = campi.testo("modified_by"),
            )
        }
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

    override fun cambiate(dopo: Long, limite: Int): List<SyncRecord> =
        db.syncQueries.syncChangedRecurrence(ledgerId, dopo, limite.toLong())
            .executeAsList().map { comeRecord(it) }

    override fun quandoLocale(id: String): Long? =
        db.syncQueries.syncRecurrenceById(id).executeAsOneOrNull()?.updated_at

    override fun leggi(id: String): SyncRecord? =
        db.syncQueries.syncRecurrenceById(id).executeAsOneOrNull()?.let { comeRecord(it) }

    override fun scrivi(record: SyncRecord) {
        val campi = record.fields
        val esiste = db.syncQueries.syncRecurrenceById(record.id)
            .executeAsOneOrNull() != null
        if (esiste) {
            db.syncQueries.syncUpdateRecurrence(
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
                updated_at = record.updatedAt,
                deleted_at = campi.numero("deleted_at"),
                modified_by = campi.testo("modified_by"),
                id = record.id,
            )
        } else {
            db.syncQueries.syncInsertRecurrence(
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
                updated_at = record.updatedAt,
                deleted_at = campi.numero("deleted_at"),
                modified_by = campi.testo("modified_by"),
            )
        }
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

    override fun cambiate(dopo: Long, limite: Int): List<SyncRecord> =
        db.syncQueries.syncChangedNotificationSetting(ledgerId, dopo, limite.toLong())
            .executeAsList().map { comeRecord(it) }

    override fun quandoLocale(id: String): Long? =
        db.syncQueries.syncNotificationSettingById(id).executeAsOneOrNull()?.updated_at

    override fun leggi(id: String): SyncRecord? =
        db.syncQueries.syncNotificationSettingById(id).executeAsOneOrNull()?.let { comeRecord(it) }

    override fun scrivi(record: SyncRecord) {
        val campi = record.fields
        val esiste = db.syncQueries.syncNotificationSettingById(record.id)
            .executeAsOneOrNull() != null
        if (esiste) {
            db.syncQueries.syncUpdateNotificationSetting(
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
                deleted_at = campi.numero("deleted_at"),
                modified_by = campi.testo("modified_by"),
                interval_days = campi.numero("interval_days"),
                id = record.id,
            )
        } else {
            db.syncQueries.syncInsertNotificationSetting(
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
                deleted_at = campi.numero("deleted_at"),
                modified_by = campi.testo("modified_by"),
                interval_days = campi.numero("interval_days"),
            )
        }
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
    AdattatoreAvvisi(db, ledgerId),
)
