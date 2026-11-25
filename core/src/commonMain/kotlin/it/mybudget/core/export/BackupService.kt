package it.mybudget.core.export

import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.db.svuotaDatiDelRegistro
import it.mybudget.core.oraDiSistema
import it.mybudget.core.db.Account
import it.mybudget.core.db.Account_type
import it.mybudget.core.db.Attachment
import it.mybudget.core.db.Budget
import it.mybudget.core.db.Category
import it.mybudget.core.db.Claim
import it.mybudget.core.db.Claim_settlement
import it.mybudget.core.db.Import_batch
import it.mybudget.core.db.Ledger
import it.mybudget.core.db.Notification_setting
import it.mybudget.core.db.Person
import it.mybudget.core.db.Recurrence
import it.mybudget.core.db.Savings_goal
import it.mybudget.core.db.Tag
import it.mybudget.core.db.Txn
import it.mybudget.core.db.Txn_line
import it.mybudget.core.db.Txn_tag
import it.mybudget.core.db.Txn_template
import it.mybudget.core.db.Valuation
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class DatabaseBackup(
    val version: Int = 1,
    val exportedAt: Long,
    val ledgerId: String,
    val ledgers: List<LedgerDto> = emptyList(),
    val accountTypes: List<AccountTypeDto> = emptyList(),
    val accounts: List<AccountDto> = emptyList(),
    val categories: List<CategoryDto> = emptyList(),
    val tags: List<TagDto> = emptyList(),
    val people: List<PersonDto> = emptyList(),
    val transactions: List<TxnDto> = emptyList(),
    val transactionLines: List<TxnLineDto> = emptyList(),
    val transactionTags: List<TxnTagDto> = emptyList(),
    val attachments: List<AttachmentDto> = emptyList(),
    val claims: List<ClaimDto> = emptyList(),
    val claimSettlements: List<ClaimSettlementDto> = emptyList(),
    val recurrences: List<RecurrenceDto> = emptyList(),
    val budgets: List<BudgetDto> = emptyList(),
    val savingsGoals: List<SavingsGoalDto> = emptyList(),
    val notificationSettings: List<NotificationSettingDto> = emptyList(),
    val valuations: List<ValuationDto> = emptyList(),
    val importBatches: List<ImportBatchDto> = emptyList(),
    val templates: List<TxnTemplateDto> = emptyList(),
)

@Serializable
data class LedgerDto(
    val id: String,
    val name: String,
    val base_currency: String,
    val owner_uid: String,
    val created_at: Long,
    val updated_at: Long,
    val wiped_at: Long? = null,
    val deleted_at: Long? = null,
    val modified_by: String? = null,
)

@Serializable
data class AccountTypeDto(
    val id: String,
    val ledger_id: String,
    val name: String,
    val icon: String? = null,
    val color: String? = null,
    val default_liquid: Long = 1,
    val default_net_worth: Long = 1,
    val allows_negative: Long = 0,
    val is_system: Long = 0,
    val sort_order: Long = 0,
    val updated_at: Long,
    val deleted_at: Long? = null,
    val modified_by: String? = null,
)

@Serializable
data class AccountDto(
    val id: String,
    val ledger_id: String,
    val name: String,
    val type_id: String,
    val currency: String = "EUR",
    val opening_balance: Long = 0,
    val opening_date: Long,
    val needs_opening_balance: Long = 1,
    val counts_liquidity: Long = 1,
    val counts_net_worth: Long = 1,
    val archived: Long = 0,
    val archived_at: Long? = null,
    val closed: Long = 0,
    val closed_at: Long? = null,
    val low_balance_alert: Long? = null,
    val color: String? = null,
    val icon: String? = null,
    val notes: String? = null,
    val sort_order: Long = 0,
    val cached_balance: Long = 0,
    val cached_at: Long? = null,
    val updated_at: Long,
    val deleted_at: Long? = null,
    val modified_by: String? = null,
)

@Serializable
data class CategoryDto(
    val id: String,
    val ledger_id: String,
    val parent_id: String? = null,
    val name: String,
    val kind: String = "expense",
    val icon: String? = null,
    val color: String? = null,
    val archived: Long = 0,
    val sort_order: Long = 0,
    val updated_at: Long,
    val deleted_at: Long? = null,
    val modified_by: String? = null,
)

@Serializable
data class TagDto(
    val id: String,
    val ledger_id: String,
    val name: String,
    val color: String? = null,
    val archived: Long = 0,
    val updated_at: Long,
    val deleted_at: Long? = null,
    val modified_by: String? = null,
)

@Serializable
data class PersonDto(
    val id: String,
    val ledger_id: String,
    val name: String,
    val notes: String? = null,
    val color: String? = null,
    val archived: Long = 0,
    val updated_at: Long,
    val deleted_at: Long? = null,
    val modified_by: String? = null,
)

@Serializable
data class TxnDto(
    val id: String,
    val ledger_id: String,
    val kind: String,
    val txn_date: Long,
    val txn_time: Long? = null,
    val note: String? = null,
    val person_id: String? = null,
    val recurrence_id: String? = null,
    val import_batch_id: String? = null,
    val created_at: Long,
    val updated_at: Long,
    val deleted_at: Long? = null,
    val modified_by: String? = null,
)

@Serializable
data class TxnLineDto(
    val id: String,
    val txn_id: String,
    val ledger_id: String,
    val account_id: String,
    val category_id: String? = null,
    val amount: Long,
    val currency: String = "EUR",
    val amount_base: Long,
    val base_currency: String = "EUR",
    val applied_rate: Double? = null,
    val reference_rate: Double? = null,
    val entered_amount: Long? = null,
    val entered_currency: String? = null,
    val direction: String,
    val line_note: String? = null,
    val sort_order: Long = 0,
    val updated_at: Long,
    val deleted_at: Long? = null,
    val modified_by: String? = null,
)

@Serializable
data class TxnTagDto(
    val txn_id: String,
    val tag_id: String,
    val updated_at: Long,
    val deleted_at: Long? = null,
    val modified_by: String? = null,
)

@Serializable
data class AttachmentDto(
    val id: String,
    val txn_id: String,
    val ledger_id: String,
    val drive_file_id: String? = null,
    val file_name: String,
    val mime_type: String? = null,
    val size_bytes: Long? = null,
    val local_path: String? = null,
    val uploaded_at: Long? = null,
    val updated_at: Long,
    val deleted_at: Long? = null,
    val modified_by: String? = null,
)

@Serializable
data class ValuationDto(
    val id: String,
    val ledger_id: String,
    val account_id: String,
    val valuation_date: Long,
    val value: Long,
    val currency: String = "EUR",
    val notes: String? = null,
    val updated_at: Long,
    val deleted_at: Long? = null,
    val modified_by: String? = null,
)

@Serializable
data class TxnTemplateDto(
    val id: String,
    val name: String,
    val kind: String,
    val note: String? = null,
    val account_id: String? = null,
    val to_account_id: String? = null,
    val category_id: String? = null,
    val amount: Long? = null,
    val use_count: Long = 0,
    val created_at: Long,
    val updated_at: Long,
)

@Serializable
data class ImportBatchDto(
    val id: String,
    val ledger_id: String,
    val source: String,
    val file_name: String,
    val file_hash: String? = null,
    val imported_at: Long,
    val row_count: Long = 0,
    val skipped_count: Long = 0,
    val mapping_json: String? = null,
    val report_json: String? = null,
    val reverted_at: Long? = null,
    val updated_at: Long,
    val deleted_at: Long? = null,
    val modified_by: String? = null,
)

@Serializable
data class ClaimDto(
    val id: String,
    val ledger_id: String,
    val txn_line_id: String,
    val person_id: String,
    val expected_amount: Long,
    val currency: String = "EUR",
    val status: String = "open",
    val opened_date: Long,
    val closed_date: Long? = null,
    val notes: String? = null,
    val updated_at: Long,
    val deleted_at: Long? = null,
    val modified_by: String? = null,
)

@Serializable
data class ClaimSettlementDto(
    val id: String,
    val ledger_id: String,
    val claim_id: String,
    val txn_id: String? = null,
    val amount: Long,
    val settled_date: Long,
    val notes: String? = null,
    val updated_at: Long,
    val deleted_at: Long? = null,
    val modified_by: String? = null,
)

@Serializable
data class RecurrenceDto(
    val id: String,
    val ledger_id: String,
    val name: String,
    val template_json: String,
    val rule: String,
    val next_date: Long? = null,
    val last_run_date: Long? = null,
    val end_date: Long? = null,
    val auto_create: Long = 0,
    val remind_days: Long = 1,
    val active: Long = 1,
    val max_occurrences: Long? = null,
    val occurrences_done: Long = 0,
    val updated_at: Long,
    val deleted_at: Long? = null,
    val modified_by: String? = null,
)

@Serializable
data class BudgetDto(
    val id: String,
    val ledger_id: String,
    val name: String,
    val category_id: String? = null,
    val amount: Long,
    val currency: String = "EUR",
    val period: String = "month",
    val start_date: Long,
    val end_date: Long? = null,
    val rollover: Long = 0,
    val active: Long = 1,
    val updated_at: Long,
    val deleted_at: Long? = null,
    val modified_by: String? = null,
)

@Serializable
data class SavingsGoalDto(
    val id: String,
    val ledger_id: String,
    val name: String,
    val target_amount: Long,
    val currency: String = "EUR",
    val account_id: String? = null,
    val target_date: Long? = null,
    val achieved_at: Long? = null,
    val updated_at: Long,
    val deleted_at: Long? = null,
    val modified_by: String? = null,
)

@Serializable
data class NotificationSettingDto(
    val id: String,
    val ledger_id: String,
    val kind: String,
    val enabled: Long = 0,
    val frequency: String = "daily",
    val time_of_day: Long? = null,
    val day_of_week: Long? = null,
    val day_of_month: Long? = null,
    val threshold: Long? = null,
    val scope_id: String? = null,
    val last_fired_at: Long? = null,
    val updated_at: Long,
    val deleted_at: Long? = null,
    val modified_by: String? = null,
    val interval_days: Long? = null,
)

data class BackupOutcome(
    val movimenti: Int,
    val conti: Int,
    val categorie: Int,
)

class BackupService(
    private val db: MyBudgetDb,
    private val ledgerId: String,
    private val now: () -> Long = ::oraDiSistema,
) {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun generaBackup(): String {
        val istante = now()
        val backup = DatabaseBackup(
            version = 1,
            exportedAt = istante,
            ledgerId = ledgerId,
            ledgers = db.ledgerQueries.selectLedgers().executeAsList().map {
                LedgerDto(
                    id = it.id,
                    name = it.name,
                    base_currency = it.base_currency,
                    owner_uid = it.owner_uid,
                    created_at = it.created_at,
                    updated_at = it.updated_at,
                    wiped_at = it.wiped_at,
                    deleted_at = it.deleted_at,
                    modified_by = it.modified_by,
                )
            },
            accountTypes = db.accountQueries.selectAllAccountTypes(ledgerId).executeAsList().map {
                AccountTypeDto(
                    id = it.id,
                    ledger_id = it.ledger_id,
                    name = it.name,
                    icon = it.icon,
                    color = it.color,
                    default_liquid = it.default_liquid,
                    default_net_worth = it.default_net_worth,
                    allows_negative = it.allows_negative,
                    is_system = it.is_system,
                    sort_order = it.sort_order,
                    updated_at = it.updated_at,
                    deleted_at = it.deleted_at,
                    modified_by = it.modified_by,
                )
            },
            accounts = db.accountQueries.selectAllAccounts(ledgerId).executeAsList().map {
                AccountDto(
                    id = it.id,
                    ledger_id = it.ledger_id,
                    name = it.name,
                    type_id = it.type_id,
                    currency = it.currency,
                    opening_balance = it.opening_balance,
                    opening_date = it.opening_date,
                    needs_opening_balance = it.needs_opening_balance,
                    counts_liquidity = it.counts_liquidity,
                    counts_net_worth = it.counts_net_worth,
                    archived = it.archived,
                    archived_at = it.archived_at,
                    closed = it.closed,
                    closed_at = it.closed_at,
                    low_balance_alert = it.low_balance_alert,
                    color = it.color,
                    icon = it.icon,
                    notes = it.notes,
                    sort_order = it.sort_order,
                    cached_balance = it.cached_balance,
                    cached_at = it.cached_at,
                    updated_at = it.updated_at,
                    deleted_at = it.deleted_at,
                    modified_by = it.modified_by,
                )
            },
            categories = db.categoryQueries.selectAllCategories(ledgerId).executeAsList().map {
                CategoryDto(
                    id = it.id,
                    ledger_id = it.ledger_id,
                    parent_id = it.parent_id,
                    name = it.name,
                    kind = it.kind,
                    icon = it.icon,
                    color = it.color,
                    archived = it.archived,
                    sort_order = it.sort_order,
                    updated_at = it.updated_at,
                    deleted_at = it.deleted_at,
                    modified_by = it.modified_by,
                )
            },
            tags = db.categoryQueries.selectAllTags(ledgerId).executeAsList().map {
                TagDto(
                    id = it.id,
                    ledger_id = it.ledger_id,
                    name = it.name,
                    color = it.color,
                    archived = it.archived,
                    updated_at = it.updated_at,
                    deleted_at = it.deleted_at,
                    modified_by = it.modified_by,
                )
            },
            people = db.personQueries.selectAllPeople(ledgerId).executeAsList().map {
                PersonDto(
                    id = it.id,
                    ledger_id = it.ledger_id,
                    name = it.name,
                    notes = it.notes,
                    color = it.color,
                    archived = it.archived,
                    updated_at = it.updated_at,
                    deleted_at = it.deleted_at,
                    modified_by = it.modified_by,
                )
            },
            transactions = db.txnQueries.selectAllTxns(ledgerId).executeAsList().map {
                TxnDto(
                    id = it.id,
                    ledger_id = it.ledger_id,
                    kind = it.kind,
                    txn_date = it.txn_date,
                    txn_time = it.txn_time,
                    note = it.note,
                    person_id = it.person_id,
                    recurrence_id = it.recurrence_id,
                    import_batch_id = it.import_batch_id,
                    created_at = it.created_at,
                    updated_at = it.updated_at,
                    deleted_at = it.deleted_at,
                    modified_by = it.modified_by,
                )
            },
            transactionLines = db.txnQueries.selectAllTxnLines(ledgerId).executeAsList().map {
                TxnLineDto(
                    id = it.id,
                    txn_id = it.txn_id,
                    ledger_id = it.ledger_id,
                    account_id = it.account_id,
                    category_id = it.category_id,
                    amount = it.amount,
                    currency = it.currency,
                    amount_base = it.amount_base,
                    base_currency = it.base_currency,
                    applied_rate = it.applied_rate,
                    reference_rate = it.reference_rate,
                    entered_amount = it.entered_amount,
                    entered_currency = it.entered_currency,
                    direction = it.direction,
                    line_note = it.line_note,
                    sort_order = it.sort_order,
                    updated_at = it.updated_at,
                    deleted_at = it.deleted_at,
                    modified_by = it.modified_by,
                )
            },
            transactionTags = db.txnQueries.selectAllTxnTags(ledgerId).executeAsList().map {
                TxnTagDto(
                    txn_id = it.txn_id,
                    tag_id = it.tag_id,
                    updated_at = it.updated_at,
                    deleted_at = it.deleted_at,
                    modified_by = it.modified_by,
                )
            },
            attachments = db.txnQueries.selectAllAttachments(ledgerId).executeAsList().map {
                AttachmentDto(
                    id = it.id,
                    txn_id = it.txn_id,
                    ledger_id = it.ledger_id,
                    drive_file_id = it.drive_file_id,
                    file_name = it.file_name,
                    mime_type = it.mime_type,
                    size_bytes = it.size_bytes,
                    local_path = it.local_path,
                    uploaded_at = it.uploaded_at,
                    updated_at = it.updated_at,
                    deleted_at = it.deleted_at,
                    modified_by = it.modified_by,
                )
            },
            claims = db.claimQueries.selectAllClaims(ledgerId).executeAsList().map {
                ClaimDto(
                    id = it.id,
                    ledger_id = it.ledger_id,
                    txn_line_id = it.txn_line_id,
                    person_id = it.person_id,
                    expected_amount = it.expected_amount,
                    currency = it.currency,
                    status = it.status,
                    opened_date = it.opened_date,
                    closed_date = it.closed_date,
                    notes = it.notes,
                    updated_at = it.updated_at,
                    deleted_at = it.deleted_at,
                    modified_by = it.modified_by,
                )
            },
            claimSettlements = db.claimQueries.selectAllSettlements(ledgerId).executeAsList().map {
                ClaimSettlementDto(
                    id = it.id,
                    ledger_id = it.ledger_id,
                    claim_id = it.claim_id,
                    txn_id = it.txn_id,
                    amount = it.amount,
                    settled_date = it.settled_date,
                    notes = it.notes,
                    updated_at = it.updated_at,
                    deleted_at = it.deleted_at,
                    modified_by = it.modified_by,
                )
            },
            recurrences = db.recurrenceQueries.selectRecurrences(ledgerId).executeAsList().map {
                RecurrenceDto(
                    id = it.id,
                    ledger_id = it.ledger_id,
                    name = it.name,
                    template_json = it.template_json,
                    rule = it.rule,
                    next_date = it.next_date,
                    last_run_date = it.last_run_date,
                    end_date = it.end_date,
                    auto_create = it.auto_create,
                    remind_days = it.remind_days,
                    active = it.active,
                    max_occurrences = it.max_occurrences,
                    occurrences_done = it.occurrences_done,
                    updated_at = it.updated_at,
                    deleted_at = it.deleted_at,
                    modified_by = it.modified_by,
                )
            },
            budgets = db.budgetQueries.selectBudgets(ledgerId).executeAsList().map {
                BudgetDto(
                    id = it.id,
                    ledger_id = it.ledger_id,
                    name = it.name,
                    category_id = it.category_id,
                    amount = it.amount,
                    currency = it.currency,
                    period = it.period,
                    start_date = it.start_date,
                    end_date = it.end_date,
                    rollover = it.rollover,
                    active = it.active,
                    updated_at = it.updated_at,
                    deleted_at = it.deleted_at,
                    modified_by = it.modified_by,
                )
            },
            savingsGoals = db.budgetQueries.selectGoals(ledgerId).executeAsList().map {
                SavingsGoalDto(
                    id = it.id,
                    ledger_id = it.ledger_id,
                    name = it.name,
                    target_amount = it.target_amount,
                    currency = it.currency,
                    account_id = it.account_id,
                    target_date = it.target_date,
                    achieved_at = it.achieved_at,
                    updated_at = it.updated_at,
                    deleted_at = it.deleted_at,
                    modified_by = it.modified_by,
                )
            },
            notificationSettings = db.notificationQueries.selectAllSettings(ledgerId).executeAsList().map {
                NotificationSettingDto(
                    id = it.id,
                    ledger_id = it.ledger_id,
                    kind = it.kind,
                    enabled = it.enabled,
                    frequency = it.frequency,
                    time_of_day = it.time_of_day,
                    day_of_week = it.day_of_week,
                    day_of_month = it.day_of_month,
                    threshold = it.threshold,
                    scope_id = it.scope_id,
                    last_fired_at = it.last_fired_at,
                    updated_at = it.updated_at,
                    deleted_at = it.deleted_at,
                    modified_by = it.modified_by,
                    interval_days = it.interval_days,
                )
            },
            valuations = db.valuationQueries.selectAllValuations(ledgerId).executeAsList().map {
                ValuationDto(
                    id = it.id,
                    ledger_id = it.ledger_id,
                    account_id = it.account_id,
                    valuation_date = it.valuation_date,
                    value = it.value_,
                    currency = it.currency,
                    notes = it.notes,
                    updated_at = it.updated_at,
                    deleted_at = it.deleted_at,
                    modified_by = it.modified_by,
                )
            },
            templates = db.templateQueries.selectTemplates(ledgerId).executeAsList().map {
                TxnTemplateDto(
                    id = it.id,
                    name = it.name,
                    kind = it.kind,
                    note = it.note,
                    account_id = it.account_id,
                    to_account_id = it.to_account_id,
                    category_id = it.category_id,
                    amount = it.amount,
                    use_count = it.use_count,
                    created_at = it.created_at,
                    updated_at = it.updated_at,
                )
            },
            importBatches = db.importBatchQueries.selectAllBatches(ledgerId).executeAsList().map {
                ImportBatchDto(
                    id = it.id,
                    ledger_id = it.ledger_id,
                    source = it.source,
                    file_name = it.file_name,
                    file_hash = it.file_hash,
                    imported_at = it.imported_at,
                    row_count = it.row_count,
                    skipped_count = it.skipped_count,
                    mapping_json = it.mapping_json,
                    report_json = it.report_json,
                    reverted_at = it.reverted_at,
                    updated_at = it.updated_at,
                    deleted_at = it.deleted_at,
                    modified_by = it.modified_by,
                )
            },
        )
        return json.encodeToString(backup)
    }

    fun ripristinaDaJson(jsonContenuto: String): BackupOutcome {
        val backup = json.decodeFromString<DatabaseBackup>(jsonContenuto)

        db.transaction {
            db.svuotaDatiDelRegistro()

            // Nome e valuta base del registro di origine: gli importi che sto
            // per riscrivere sono gia' convertiti secondo quella valuta, quindi
            // il registro locale deve allinearsi prima che qualcosa li legga.
            backup.ledgers.find { it.id == backup.ledgerId }?.let {
                db.ledgerQueries.restoreLedgerMeta(
                    name = it.name,
                    baseCurrency = it.base_currency,
                    updatedAt = now(),
                    id = ledgerId,
                )
            }

            backup.accountTypes.forEach {
                db.accountQueries.insertAccountType(
                    Account_type(
                        id = it.id,
                        ledger_id = ledgerId,
                        name = it.name,
                        icon = it.icon,
                        color = it.color,
                        default_liquid = it.default_liquid,
                        default_net_worth = it.default_net_worth,
                        allows_negative = it.allows_negative,
                        is_system = it.is_system,
                        sort_order = it.sort_order,
                        updated_at = it.updated_at,
                        deleted_at = it.deleted_at,
                        modified_by = it.modified_by,
                    )
                )
            }

            val (madri, figlie) = backup.categories.partition { it.parent_id == null }
            (madri + figlie).forEach {
                db.categoryQueries.insertCategory(
                    Category(
                        id = it.id,
                        ledger_id = ledgerId,
                        parent_id = it.parent_id,
                        name = it.name,
                        kind = it.kind,
                        icon = it.icon,
                        color = it.color,
                        archived = it.archived,
                        sort_order = it.sort_order,
                        updated_at = it.updated_at,
                        deleted_at = it.deleted_at,
                        modified_by = it.modified_by,
                    )
                )
            }

            backup.tags.forEach {
                db.categoryQueries.insertTag(
                    Tag(
                        id = it.id,
                        ledger_id = ledgerId,
                        name = it.name,
                        color = it.color,
                        archived = it.archived,
                        updated_at = it.updated_at,
                        deleted_at = it.deleted_at,
                        modified_by = it.modified_by,
                    )
                )
            }

            backup.people.forEach {
                db.personQueries.insertPerson(
                    Person(
                        id = it.id,
                        ledger_id = ledgerId,
                        name = it.name,
                        notes = it.notes,
                        color = it.color,
                        archived = it.archived,
                        updated_at = it.updated_at,
                        deleted_at = it.deleted_at,
                        modified_by = it.modified_by,
                    )
                )
            }

            backup.accounts.forEach {
                db.accountQueries.insertAccount(
                    Account(
                        id = it.id,
                        ledger_id = ledgerId,
                        name = it.name,
                        type_id = it.type_id,
                        currency = it.currency,
                        opening_balance = it.opening_balance,
                        opening_date = it.opening_date,
                        needs_opening_balance = it.needs_opening_balance,
                        counts_liquidity = it.counts_liquidity,
                        counts_net_worth = it.counts_net_worth,
                        archived = it.archived,
                        archived_at = it.archived_at,
                        closed = it.closed,
                        closed_at = it.closed_at,
                        low_balance_alert = it.low_balance_alert,
                        color = it.color,
                        icon = it.icon,
                        notes = it.notes,
                        sort_order = it.sort_order,
                        cached_balance = it.cached_balance,
                        cached_at = it.cached_at,
                        updated_at = it.updated_at,
                        deleted_at = it.deleted_at,
                        modified_by = it.modified_by,
                    )
                )
            }

            backup.valuations.forEach {
                db.valuationQueries.insertValuation(
                    Valuation(
                        id = it.id,
                        ledger_id = ledgerId,
                        account_id = it.account_id,
                        valuation_date = it.valuation_date,
                        value_ = it.value,
                        currency = it.currency,
                        notes = it.notes,
                        updated_at = it.updated_at,
                        deleted_at = it.deleted_at,
                        modified_by = it.modified_by,
                    )
                )
            }

            backup.importBatches.forEach {
                db.importBatchQueries.insertBatch(
                    Import_batch(
                        id = it.id,
                        ledger_id = ledgerId,
                        source = it.source,
                        file_name = it.file_name,
                        file_hash = it.file_hash,
                        imported_at = it.imported_at,
                        row_count = it.row_count,
                        skipped_count = it.skipped_count,
                        mapping_json = it.mapping_json,
                        report_json = it.report_json,
                        reverted_at = it.reverted_at,
                        updated_at = it.updated_at,
                        deleted_at = it.deleted_at,
                        modified_by = it.modified_by,
                    )
                )
            }

            backup.transactions.forEach {
                db.txnQueries.insertTxn(
                    Txn(
                        id = it.id,
                        ledger_id = ledgerId,
                        kind = it.kind,
                        txn_date = it.txn_date,
                        txn_time = it.txn_time,
                        note = it.note,
                        person_id = it.person_id,
                        recurrence_id = it.recurrence_id,
                        import_batch_id = it.import_batch_id,
                        created_at = it.created_at,
                        updated_at = it.updated_at,
                        deleted_at = it.deleted_at,
                        modified_by = it.modified_by,
                    )
                )
            }

            backup.transactionLines.forEach {
                db.txnQueries.insertTxnLine(
                    Txn_line(
                        id = it.id,
                        txn_id = it.txn_id,
                        ledger_id = ledgerId,
                        account_id = it.account_id,
                        category_id = it.category_id,
                        amount = it.amount,
                        currency = it.currency,
                        amount_base = it.amount_base,
                        base_currency = it.base_currency,
                        applied_rate = it.applied_rate,
                        reference_rate = it.reference_rate,
                        entered_amount = it.entered_amount,
                        entered_currency = it.entered_currency,
                        direction = it.direction,
                        line_note = it.line_note,
                        sort_order = it.sort_order,
                        updated_at = it.updated_at,
                        deleted_at = it.deleted_at,
                        modified_by = it.modified_by,
                    )
                )
            }

            backup.transactionTags.forEach {
                db.txnQueries.insertTxnTag(
                    Txn_tag(
                        txn_id = it.txn_id,
                        tag_id = it.tag_id,
                        updated_at = it.updated_at,
                        deleted_at = it.deleted_at,
                        modified_by = it.modified_by,
                    )
                )
            }

            backup.attachments.forEach {
                db.txnQueries.insertAttachment(
                    Attachment(
                        id = it.id,
                        txn_id = it.txn_id,
                        ledger_id = ledgerId,
                        drive_file_id = it.drive_file_id,
                        file_name = it.file_name,
                        mime_type = it.mime_type,
                        size_bytes = it.size_bytes,
                        local_path = it.local_path,
                        uploaded_at = it.uploaded_at,
                        updated_at = it.updated_at,
                        deleted_at = it.deleted_at,
                        modified_by = it.modified_by,
                    )
                )
            }

            backup.claims.forEach {
                db.claimQueries.insertClaim(
                    Claim(
                        id = it.id,
                        ledger_id = ledgerId,
                        txn_line_id = it.txn_line_id,
                        person_id = it.person_id,
                        expected_amount = it.expected_amount,
                        currency = it.currency,
                        status = it.status,
                        opened_date = it.opened_date,
                        closed_date = it.closed_date,
                        notes = it.notes,
                        updated_at = it.updated_at,
                        deleted_at = it.deleted_at,
                        modified_by = it.modified_by,
                    )
                )
            }

            backup.claimSettlements.forEach {
                db.claimQueries.insertSettlement(
                    Claim_settlement(
                        id = it.id,
                        ledger_id = ledgerId,
                        claim_id = it.claim_id,
                        txn_id = it.txn_id,
                        amount = it.amount,
                        settled_date = it.settled_date,
                        notes = it.notes,
                        updated_at = it.updated_at,
                        deleted_at = it.deleted_at,
                        modified_by = it.modified_by,
                    )
                )
            }

            backup.recurrences.forEach {
                db.recurrenceQueries.insertRecurrence(
                    Recurrence(
                        id = it.id,
                        ledger_id = ledgerId,
                        name = it.name,
                        template_json = it.template_json,
                        rule = it.rule,
                        next_date = it.next_date,
                        last_run_date = it.last_run_date,
                        end_date = it.end_date,
                        auto_create = it.auto_create,
                        remind_days = it.remind_days,
                        active = it.active,
                        max_occurrences = it.max_occurrences,
                        occurrences_done = it.occurrences_done,
                        updated_at = it.updated_at,
                        deleted_at = it.deleted_at,
                        modified_by = it.modified_by,
                    )
                )
            }

            backup.budgets.forEach {
                db.budgetQueries.insertBudget(
                    Budget(
                        id = it.id,
                        ledger_id = ledgerId,
                        name = it.name,
                        category_id = it.category_id,
                        amount = it.amount,
                        currency = it.currency,
                        period = it.period,
                        start_date = it.start_date,
                        end_date = it.end_date,
                        rollover = it.rollover,
                        active = it.active,
                        updated_at = it.updated_at,
                        deleted_at = it.deleted_at,
                        modified_by = it.modified_by,
                    )
                )
            }

            backup.templates.forEach {
                db.templateQueries.insertTemplate(
                    Txn_template(
                        id = it.id,
                        ledger_id = ledgerId,
                        name = it.name,
                        kind = it.kind,
                        note = it.note,
                        account_id = it.account_id,
                        to_account_id = it.to_account_id,
                        category_id = it.category_id,
                        amount = it.amount,
                        use_count = it.use_count,
                        created_at = it.created_at,
                        updated_at = it.updated_at,
                        deleted_at = null,
                    )
                )
            }

            backup.savingsGoals.forEach {
                db.budgetQueries.insertGoal(
                    Savings_goal(
                        id = it.id,
                        ledger_id = ledgerId,
                        name = it.name,
                        target_amount = it.target_amount,
                        currency = it.currency,
                        account_id = it.account_id,
                        target_date = it.target_date,
                        achieved_at = it.achieved_at,
                        updated_at = it.updated_at,
                        deleted_at = it.deleted_at,
                        modified_by = it.modified_by,
                    )
                )
            }

            backup.notificationSettings.forEach {
                db.notificationQueries.upsertSetting(
                    Notification_setting(
                        id = it.id,
                        ledger_id = ledgerId,
                        kind = it.kind,
                        enabled = it.enabled,
                        frequency = it.frequency,
                        time_of_day = it.time_of_day,
                        day_of_week = it.day_of_week,
                        day_of_month = it.day_of_month,
                        threshold = it.threshold,
                        scope_id = it.scope_id,
                        last_fired_at = it.last_fired_at,
                        updated_at = it.updated_at,
                        deleted_at = it.deleted_at,
                        modified_by = it.modified_by,
                        interval_days = it.interval_days,
                    )
                )
            }
        }

        return BackupOutcome(
            movimenti = backup.transactions.size,
            conti = backup.accounts.size,
            categorie = backup.categories.size,
        )
    }
}
