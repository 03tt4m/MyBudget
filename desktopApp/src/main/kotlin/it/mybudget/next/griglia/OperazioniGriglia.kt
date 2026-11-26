package it.mybudget.next.griglia

import it.mybudget.core.account.AccountGroup
import it.mybudget.core.account.AccountView
import it.mybudget.core.category.CategoryNode
import it.mybudget.core.category.TagNode
import it.mybudget.core.claim.ClaimService
import it.mybudget.core.claim.PersonNode
import it.mybudget.core.currency.ExchangeRateService
import it.mybudget.core.db.Currency
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.model.CategoryKind
import it.mybudget.core.model.TxnKind
import it.mybudget.core.category.CategoryService
import it.mybudget.core.txn.SaveResult
import it.mybudget.core.txn.TransactionService
import it.mybudget.next.Contenitore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Quello che la griglia deve sapere per disegnarsi e per validare, letto una volta all'apertura. */
class DatiGriglia(
    val gruppiConti: List<AccountGroup>,
    val categorieSpesa: List<CategoryNode>,
    val categorieEntrata: List<CategoryNode>,
    val tag: List<TagNode>,
    val persone: List<PersonNode>,
    val valute: List<Currency>,
    val valutaBase: String,
) {
    val conti: List<AccountView> = gruppiConti.flatMap { it.accounts }
    private val decimaliPerValuta = valute.associate { it.code to it.decimals.toInt() }
    fun decimali(valuta: String): Int = decimaliPerValuta[valuta] ?: 2
    fun categorieDi(tipo: TxnKind) = if (tipo == TxnKind.INCOME) categorieEntrata else categorieSpesa
}

suspend fun caricaDatiGriglia(c: Contenitore): DatiGriglia = withContext(Dispatchers.IO) {
    DatiGriglia(
        gruppiConti = c.conti.activeAccountGroups(),
        categorieSpesa = c.categorie.tree(CategoryKind.EXPENSE, includeArchived = false),
        categorieEntrata = c.categorie.tree(CategoryKind.INCOME, includeArchived = false),
        tag = c.categorie.tags(includeArchived = true),
        persone = c.claims.people(includeArchived = false),
        valute = c.conti.currencies(),
        valutaBase = c.conti.baseCurrency(),
    )
}

/**
 * Le scritture della griglia. Funzioni che bloccano: si chiamano fuori dal
 * thread dell'interfaccia. Restano separate dalla grafica per poterle provare
 * senza aprire una finestra.
 */
class OperazioniGriglia(
    private val transazioni: TransactionService,
    private val claims: ClaimService,
    private val categorie: CategoryService,
    private val db: MyBudgetDb,
    private val tassi: ExchangeRateService?,
) {
    constructor(c: Contenitore) : this(c.transazioni, c.claims, c.categorie, c.db, c.tassi)

    /** Scrive una riga e il suo eventuale rimborso. Restituisce cosa annullare, o i problemi. */
    fun salva(riga: RigaGriglia, dati: DatiGriglia): Pair<ComandoGriglia?, List<String>> {
        riga.tassiMancanti(tassi, dati.conti).takeIf { it.isNotEmpty() }?.let { return null to it }
        val vecchio = riga.id?.let { transazioni.load(it) }
        val draft = riga.aDraft(dati.valutaBase, tassi, dati::decimali, dati.conti)
        return when (val esito = transazioni.save(draft)) {
            is SaveResult.Invalid -> null to esito.problems
            is SaveResult.Saved -> {
                if (riga.tipo == TxnKind.EXPENSE) aggiornaRimborso(esito.id, riga, dati)
                val comando = if (riga.id == null) ComandoGriglia.Creato(esito.id)
                else vecchio?.let { ComandoGriglia.Modificato(it) }
                comando to emptyList()
            }
        }
    }

    private fun aggiornaRimborso(txnId: String, riga: RigaGriglia, dati: DatiGriglia) {
        val lineId = riga.lineIds.firstOrNull()
            ?: db.txnQueries.selectLinesOfTxn(txnId).executeAsList().firstOrNull()?.id
            ?: return
        val persona = riga.rimborsoPersonaId
        if (persona != null) {
            claims.setClaimOnLine(
                lineId = lineId, personId = persona,
                expected = riga.importo(dati.decimali(riga.valuta)) ?: 0L,
                date = riga.dataEffettiva, currency = riga.valuta,
            )
        } else {
            claims.removeClaimFromLine(lineId)
        }
    }

    fun annulla(comando: ComandoGriglia) {
        when (comando) {
            is ComandoGriglia.Creato -> transazioni.delete(comando.txnId)
            is ComandoGriglia.Modificato -> transazioni.save(comando.precedente)
            is ComandoGriglia.Eliminati -> comando.precedenti.forEach { transazioni.save(it.copy(id = null)) }
            is ComandoGriglia.Incollati -> comando.ids.forEach { transazioni.delete(it) }
        }
    }

    fun elimina(ids: Set<String>): ComandoGriglia.Eliminati? {
        val precedenti = ids.mapNotNull { transazioni.load(it) }
        if (precedenti.isEmpty()) return null
        ids.forEach { transazioni.delete(it) }
        return ComandoGriglia.Eliminati(precedenti)
    }

    fun ricategorizza(lineIds: Set<String>, nuova: String): Int =
        if (lineIds.isEmpty()) 0 else categorie.recategorise(lineIds, nuova)

    /** Scrive le righe incollate che sono pronte; le altre restano fuori. */
    fun incolla(righe: List<RigaGriglia>, dati: DatiGriglia): ComandoGriglia.Incollati? {
        val creati = righe.filter { it.prontaPerIncolla(dati.decimali(it.valuta)) && it.tassiMancanti(tassi, dati.conti).isEmpty() }.mapNotNull { r ->
            val esito = transazioni.save(r.aDraft(dati.valutaBase, tassi, dati::decimali, dati.conti))
            (esito as? SaveResult.Saved)?.id
        }
        return creati.takeIf { it.isNotEmpty() }?.let { ComandoGriglia.Incollati(it) }
    }
}
