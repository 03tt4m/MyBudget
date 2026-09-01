package it.mybudget.core.setup

import it.mybudget.core.db.Account_type
import it.mybudget.core.db.Category
import it.mybudget.core.db.Ledger
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.Ids
import it.mybudget.core.db.Tag
import it.mybudget.core.model.CategoryKind

/**
 * Prepara un registro nuovo: valute, tipi di conto, albero delle categorie
 * e tag di partenza.
 *
 * E' idempotente. Puo' capitare che due dispositivi lo eseguano prima di
 * essersi mai sincronizzati, e siccome gli identificatori dei dati
 * predefiniti sono slug stabili, la seconda esecuzione non duplica nulla.
 */
class Bootstrap(private val db: MyBudgetDb) {

    fun createLedgerIfMissing(
        ledgerId: String,
        name: String,
        ownerUid: String,
        baseCurrency: String = "EUR",
        now: Long,
        seedDefaults: Boolean = true,
    ): Boolean {
        val existing = db.ledgerQueries.selectLedgers().executeAsList()
        if (existing.any { it.id == ledgerId }) return false

        db.transaction {
            ensureCurrencies()
            db.ledgerQueries.insertLedger(
                Ledger(
                    id = ledgerId,
                    name = name,
                    base_currency = baseCurrency,
                    owner_uid = ownerUid,
                    created_at = now,
                    updated_at = now,
                    // Nessuno l'ha ancora svuotato dappertutto: il campo si
                    // riempie solo quando qualcuno lo fa, da qui o da un altro
                    // dispositivo.
                    wiped_at = null,
                    deleted_at = null,
                    modified_by = null,
                )
            )
            if (seedDefaults) {
                seedAccountTypes(ledgerId, now)
                seedCategories(ledgerId, now)
                seedTags(ledgerId, now)
            }
        }
        return true
    }

    /**
     * Mette a posto l'elenco delle valute conosciute. Non e' legato a un
     * registro - la tabella `currency` non ha `ledger_id` - quindi va
     * richiamato a ogni avvio e non solo alla creazione: chi ha gia' un
     * registro non lo crea mai piu', ma deve comunque ricevere le valute
     * aggiunte dopo la prima installazione.
     */
    fun ensureCurrencies() {
        val existing = db.currencyQueries.selectAllCurrencies().executeAsList()
        if (existing.isEmpty()) {
            db.transaction {
                DefaultCurrencies.all.forEach(db.currencyQueries::upsertCurrency)
            }
        }
    }

    /**
     * Garantisce la presenza dei tipi di conto predefiniti per il registro specificato.
     */
    fun ensureAccountTypes(ledgerId: String, now: Long) {
        val existing = db.accountQueries.selectAllAccountTypes(ledgerId).executeAsList()
        if (existing.isEmpty()) {
            seedAccountTypes(ledgerId, now)
        }
    }

    /**
     * Garantisce la presenza dell'albero delle categorie predefinite.
     */
    fun ensureCategories(ledgerId: String, now: Long) {
        val existing = db.categoryQueries.selectAllCategories(ledgerId).executeAsList()
        if (existing.isEmpty()) {
            seedCategories(ledgerId, now)
        }
    }

    /**
     * Garantisce la presenza dei tag predefiniti.
     */
    fun ensureTags(ledgerId: String, now: Long) {
        val existing = db.categoryQueries.selectEveryTag(ledgerId).executeAsList()
        if (existing.isEmpty()) {
            seedTags(ledgerId, now)
        }
    }

    /**
     * Assicura che tutte le tabelle fondamentali del registro abbiano i dati di bootstrap.
     */
    fun ensureDefaults(ledgerId: String, now: Long) {
        ensureCurrencies()
        ensureAccountTypes(ledgerId, now)
        ensureCategories(ledgerId, now)
        ensureTags(ledgerId, now)
    }

    private fun seedAccountTypes(ledgerId: String, now: Long) {
        DefaultAccountTypes.all.forEachIndexed { index, type ->
            db.accountQueries.insertAccountType(
                Account_type(
                    id = Ids.scoped(ledgerId, type.id),
                    ledger_id = ledgerId,
                    name = type.name,
                    icon = type.icon,
                    color = null,
                    default_liquid = type.liquid.toDb(),
                    default_net_worth = type.netWorth.toDb(),
                    allows_negative = type.allowsNegative.toDb(),
                    is_system = 1,
                    sort_order = index.toLong(),
                    updated_at = now,
                    deleted_at = null,
                    modified_by = null,
                )
            )
        }
    }

    private fun seedCategories(ledgerId: String, now: Long) {
        // I genitori vanno inseriti prima dei figli: parent_id e' una chiave
        // esterna verso la stessa tabella e SQLite la controlla subito.
        insertCategories(DefaultCategories.expense, CategoryKind.EXPENSE, ledgerId, now)
        insertCategories(DefaultCategories.income, CategoryKind.INCOME, ledgerId, now)
    }

    private fun insertCategories(
        source: List<DefaultCategory>,
        kind: CategoryKind,
        ledgerId: String,
        now: Long,
    ) {
        val ordered = source.filter { it.parentId == null } + source.filter { it.parentId != null }
        ordered.forEachIndexed { index, category ->
            db.categoryQueries.insertCategory(
                Category(
                    id = Ids.scoped(ledgerId, category.id),
                    ledger_id = ledgerId,
                    parent_id = category.parentId?.let { Ids.scoped(ledgerId, it) },
                    name = category.name,
                    kind = kind.code,
                    icon = category.icon,
                    color = category.color,
                    archived = 0,
                    sort_order = index.toLong(),
                    updated_at = now,
                    deleted_at = null,
                    modified_by = null,
                )
            )
        }
    }

    private fun seedTags(ledgerId: String, now: Long) {
        DefaultCategories.tags.forEach { tag ->
            db.categoryQueries.insertTag(
                Tag(
                    id = Ids.scoped(ledgerId, tag.id),
                    ledger_id = ledgerId,
                    name = tag.name,
                    color = tag.color,
                    archived = 0,
                    updated_at = now,
                    deleted_at = null,
                    modified_by = null,
                )
            )
        }
    }

    private fun Boolean.toDb(): Long = if (this) 1L else 0L
}
