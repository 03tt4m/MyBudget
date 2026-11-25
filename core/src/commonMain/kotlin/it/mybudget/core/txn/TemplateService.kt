package it.mybudget.core.txn

import it.mybudget.core.Ids
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.db.Txn_template
import it.mybudget.core.model.TxnKind

/** Un modello come si salva: quello che si vuole ritrovare gia' scritto. */
data class TemplateDraft(
    val name: String,
    val kind: TxnKind,
    val note: String? = null,
    val accountId: String? = null,
    val toAccountId: String? = null,
    val categoryId: String? = null,
    /** In centesimi, positivo. Nullo per gli importi che cambiano ogni volta. */
    val amount: Long? = null,
)

data class Modello(
    val id: String,
    val name: String,
    val kind: TxnKind,
    val note: String?,
    val accountId: String?,
    val toAccountId: String?,
    val categoryId: String?,
    val amount: Long?,
)

/**
 * I modelli di movimento: "Affitto", "Abbonamento palestra", compilati una
 * volta e riusati con un tocco (come i "preferiti" di Money Manager).
 *
 * Un modello si sceglie apposta, quindi compila il modulo senza i rischi della
 * categoria precompilata in silenzio. Viaggiano su Firestore nella collezione
 * `templates` (AdattatoreModelli).
 */
class TemplateService(
    private val db: MyBudgetDb,
    private val ledgerId: String,
    private val now: () -> Long = { kotlin.time.Clock.System.now().toEpochMilliseconds() },
) {

    /**
     * I piu' usati per primi. Un modello arrivato dalla sincronizzazione con un
     * tipo sconosciuto (scritto da una versione futura) si salta invece di far
     * cadere l'editor.
     */
    fun modelli(): List<Modello> =
        db.templateQueries.selectTemplates(ledgerId).executeAsList().mapNotNull { it.modello() }

    /** @return l'id del modello, o nullo se manca il nome. */
    fun salva(draft: TemplateDraft): String? {
        if (draft.name.isBlank()) return null
        val id = Ids.new()
        val adesso = now()
        db.templateQueries.insertTemplate(
            Txn_template(
                id = id, ledger_id = ledgerId, name = draft.name.trim(), kind = draft.kind.code,
                note = draft.note?.takeIf { it.isNotBlank() }, account_id = draft.accountId,
                to_account_id = draft.toAccountId.takeIf { draft.kind == TxnKind.TRANSFER },
                category_id = draft.categoryId.takeIf { draft.kind != TxnKind.TRANSFER },
                amount = draft.amount?.takeIf { it > 0 }, use_count = 0,
                created_at = adesso, updated_at = adesso, deleted_at = null,
            )
        )
        return id
    }

    fun usa(id: String) = db.templateQueries.useTemplate(now(), id)

    fun elimina(id: String) = db.templateQueries.softDeleteTemplate(now(), id)

    private fun Txn_template.modello(): Modello? = TxnKind.fromOrNull(kind)?.let { tipo ->
        Modello(
            id = id, name = name, kind = tipo, note = note,
            accountId = account_id, toAccountId = to_account_id, categoryId = category_id, amount = amount,
        )
    }
}
