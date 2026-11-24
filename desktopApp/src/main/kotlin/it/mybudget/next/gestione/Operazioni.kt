package it.mybudget.next.gestione

import it.mybudget.core.account.AccountDefaults
import it.mybudget.core.account.AccountDraft
import it.mybudget.core.account.AccountResult
import it.mybudget.core.account.AccountService
import it.mybudget.core.account.AccountView
import it.mybudget.core.account.AdjustmentResult
import it.mybudget.core.account.OpeningBalance
import it.mybudget.core.category.CategoryDraft
import it.mybudget.core.category.CategoryNode
import it.mybudget.core.category.CategoryResult
import it.mybudget.core.category.CategoryService
import it.mybudget.core.category.TagDraft
import it.mybudget.core.category.TagNode
import it.mybudget.core.claim.ClaimResult
import it.mybudget.core.claim.ClaimService
import it.mybudget.core.claim.PersonDraft
import it.mybudget.core.claim.PersonNode
import it.mybudget.core.db.Account_type
import it.mybudget.core.db.Currency
import it.mybudget.core.model.CategoryKind
import it.mybudget.next.Contenitore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Quello che serve ai pannelli di gestione e che non sta nella fotografia del registro. */
class DatiGestione(
    val tipi: List<Account_type>,
    val valute: List<Currency>,
    /** Cosa conta nella liquidità e nel patrimonio, per ogni tipo di conto. */
    val difettiPerTipo: Map<String, AccountDefaults>,
    val categorieSpesa: List<CategoryNode>,
    val categorieEntrata: List<CategoryNode>,
    val tag: List<TagNode>,
    val persone: List<PersonNode>,
) {
    fun categorie(genere: CategoryKind) = if (genere == CategoryKind.INCOME) categorieEntrata else categorieSpesa
    fun decimali(valuta: String): Int = valute.firstOrNull { it.code == valuta }?.decimals?.toInt() ?: 2

    companion object {
        val Vuoti = DatiGestione(emptyList(), emptyList(), emptyMap(), emptyList(), emptyList(), emptyList(), emptyList())
    }
}

suspend fun caricaDatiGestione(c: Contenitore): DatiGestione = withContext(Dispatchers.IO) {
    val tipi = c.conti.types()
    DatiGestione(
        tipi = tipi,
        valute = c.conti.currencies(),
        difettiPerTipo = tipi.associate { it.id to c.conti.defaultsFor(it.id) },
        categorieSpesa = c.categorie.tree(CategoryKind.EXPENSE, includeArchived = true),
        categorieEntrata = c.categorie.tree(CategoryKind.INCOME, includeArchived = true),
        tag = c.categorie.tags(includeArchived = true),
        persone = c.claims.people(includeArchived = true),
    )
}

/**
 * Le scritture della gestione. Funzioni che bloccano, da chiamare fuori dal
 * thread dell'interfaccia; restituiscono i problemi da mostrare, vuoti se è
 * andato tutto bene. Separate dalla grafica per poterle provare senza finestra.
 */
class OperazioniGestione(
    private val conti: AccountService,
    private val categorie: CategoryService,
    private val claims: ClaimService,
) {
    constructor(c: Contenitore) : this(c.conti, c.categorie, c.claims)

    // ------------------------------------------------------------------ conti

    /** Crea un conto nuovo, o modifica uno esistente; con [apertura] sceglie anche da dove parte. */
    fun salvaConto(draft: AccountDraft, apertura: OpeningBalance, esistente: AccountView?): List<String> {
        if (esistente == null) {
            return when (val esito = conti.create(draft, apertura)) {
                is AccountResult.Saved -> emptyList()
                is AccountResult.Invalid -> esito.problems
            }
        }
        val esito = conti.update(draft)
        if (esito is AccountResult.Invalid) return esito.problems
        if (apertura != OpeningBalance.Undecided) {
            val esitoApertura = conti.setOpening(esistente.id, apertura)
            if (esitoApertura is AccountResult.Invalid) return esitoApertura.problems
        }
        return emptyList()
    }

    fun impostaApertura(id: String, apertura: OpeningBalance): List<String> =
        when (val esito = conti.setOpening(id, apertura)) {
            is AccountResult.Saved -> emptyList()
            is AccountResult.Invalid -> esito.problems
        }

    /** L'ordine dei conti di un gruppo, come lo si vede: il gruppo intero, nell'ordine nuovo. */
    fun riordina(idsNelNuovoOrdine: List<String>) = conti.reorder(idsNelNuovoOrdine)

    fun archivia(conto: AccountView) = conti.setArchived(conto.id, !conto.archived)
    fun chiudi(conto: AccountView) = conti.setClosed(conto.id, !conto.closed)

    /** "Ho contato": scrive la differenza come rettifica. Restituisce di quanto, nullo se il conto tornava già. */
    fun rettifica(id: String, contato: Long): Pair<Long?, List<String>> =
        when (val esito = conti.adjustCash(id, contato)) {
            is AdjustmentResult.Recorded -> esito.difference to emptyList()
            AdjustmentResult.AlreadyMatching -> null to emptyList()
            is AdjustmentResult.Invalid -> null to esito.problems
        }

    // -------------------------------------------------------------- categorie

    fun salvaCategoria(draft: CategoryDraft): List<String> {
        val esito = if (draft.id == null) categorie.createCategory(draft) else categorie.updateCategory(draft)
        return (esito as? CategoryResult.Invalid)?.problems.orEmpty()
    }

    fun archiviaCategoria(nodo: CategoryNode) = categorie.setCategoryArchived(nodo.id, !nodo.archived)

    fun eliminaCategoria(id: String): List<String> =
        (categorie.deleteCategory(id) as? CategoryResult.Invalid)?.problems.orEmpty()

    // -------------------------------------------------------------------- tag

    fun salvaTag(draft: TagDraft): List<String> {
        val esito = if (draft.id == null) categorie.createTag(draft) else categorie.updateTag(draft)
        return (esito as? CategoryResult.Invalid)?.problems.orEmpty()
    }

    fun archiviaTag(nodo: TagNode) = categorie.setTagArchived(nodo.id, !nodo.archived)

    // ---------------------------------------------------------------- persone

    fun salvaPersona(draft: PersonDraft): List<String> {
        val esito = if (draft.id == null) claims.createPerson(draft) else claims.updatePerson(draft)
        return (esito as? ClaimResult.Invalid)?.problems.orEmpty()
    }

    fun archiviaPersona(nodo: PersonNode): List<String> =
        (claims.setPersonArchived(nodo.id, !nodo.archived) as? ClaimResult.Invalid)?.problems.orEmpty()
}
