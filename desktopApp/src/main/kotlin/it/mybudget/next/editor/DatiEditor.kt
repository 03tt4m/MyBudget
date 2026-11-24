package it.mybudget.next.editor

import it.mybudget.core.account.AccountGroup
import it.mybudget.core.category.CategoryNode
import it.mybudget.core.category.TagNode
import it.mybudget.core.claim.ClaimView
import it.mybudget.core.claim.PersonNode
import it.mybudget.core.claim.Reimbursed
import it.mybudget.core.db.Currency
import it.mybudget.core.model.CategoryKind
import it.mybudget.core.txn.TransactionDraft
import it.mybudget.next.Contenitore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate

/**
 * Tutto quello che l'editor deve sapere prima di aprirsi, letto in una volta
 * sola fuori dal thread dell'interfaccia. Dentro l'editor non si tocca più il
 * database per leggere: aprirlo era il momento in cui la vecchia app si
 * bloccava, con una dozzina di letture in fila dentro `remember`.
 */
class DatiEditor(
    /** Il movimento da modificare, nullo se se ne sta creando uno. */
    val esistente: TransactionDraft?,
    val gruppiConti: List<AccountGroup>,
    val categorieSpesa: List<CategoryNode>,
    val categorieEntrata: List<CategoryNode>,
    val tag: List<TagNode>,
    val persone: List<PersonNode>,
    val creditiAperti: List<ClaimView>,
    val valute: List<Currency>,
    val valutaBase: String,
    val decimaliPerValuta: Map<String, Int>,
    val ultimaData: LocalDate?,
    /** Le spese che questo movimento sta rimborsando, se è un'entrata. */
    val rimborsate: List<Reimbursed>,
    /** I crediti già legati alla prima riga, se è una spesa da farsi rimborsare. */
    val creditiEsistenti: List<ClaimView>,
) {
    val conti get() = gruppiConti.flatMap { it.accounts }
    fun decimali(valuta: String): Int = decimaliPerValuta[valuta] ?: 2
}

suspend fun caricaDatiEditor(c: Contenitore, txnId: String?): DatiEditor = withContext(Dispatchers.IO) {
    val esistente = txnId?.let { c.transazioni.load(it) }
    val valute = c.conti.currencies()
    DatiEditor(
        esistente = esistente,
        gruppiConti = c.conti.activeAccountGroups(),
        categorieSpesa = c.categorie.tree(CategoryKind.EXPENSE, includeArchived = false),
        categorieEntrata = c.categorie.tree(CategoryKind.INCOME, includeArchived = false),
        tag = c.categorie.tags(includeArchived = true),
        persone = c.claims.people(includeArchived = false),
        creditiAperti = c.claims.claims().filter { it.isOpen },
        valute = valute,
        valutaBase = c.conti.baseCurrency(),
        // I decimali stanno già nella lista delle valute: chiederli una per una al
        // database erano un centinaio di interrogazioni a ogni apertura.
        decimaliPerValuta = valute.associate { it.code to it.decimals.toInt() },
        ultimaData = c.suggerimenti.lastEnteredDate(),
        rimborsate = esistente?.id?.let { c.claims.reimbursedBy(it) }.orEmpty(),
        creditiEsistenti = esistente?.id?.let { id ->
            c.db.txnQueries.selectLinesOfTxn(id).executeAsList().firstOrNull()
                ?.let { c.claims.claimsOfLine(it.id) }
        }.orEmpty(),
    )
}
