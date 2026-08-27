package it.mybudget.core.home

import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.model.TxnKind

/** Una voce del riepilogo per categoria. */
data class CategorySlice(
    val categoryId: String?,
    val name: String,
    val icon: String?,
    val color: String?,
    /** Sempre positivo: il segno lo porta gia' la sezione in cui sta. */
    val amount: Long,
    val movements: Int,
) {
    /** Quanto pesa sul totale della sua sezione, da 0 a 1. */
    fun share(total: Long): Float = if (total == 0L) 0f else amount.toFloat() / total

    val averagePerMovement: Long get() = if (movements == 0) 0 else amount / movements
}

/** Una riga da mostrare nell'elenco dei movimenti. */
data class TxnRow(
    /**
     * La riga, non la transazione. La ricategorizzazione in blocco lavora su
     * questa: una spesa divisa ha righe in categorie diverse, e spostarle tutte
     * insieme rovinerebbe proprio i casi per cui lo split esiste.
     */
    val lineId: String,
    val txnId: String,
    val date: Long,
    val note: String?,
    val accountId: String,
    val accountName: String,
    val categoryId: String?,
    val categoryName: String?,
    val amount: Long,
    val currency: String,
    val amountBase: Long,
    val kind: TxnKind,
)

/**
 * Un giroconto come lo si legge: da un conto a un altro.
 *
 * A database sono due righe, una negativa e una positiva. Mostrarle separate
 * farebbe sembrare che siano successe due cose, mentre ne e' successa una sola.
 */
data class TransferRow(
    val txnId: String,
    val date: Long,
    val note: String?,
    val fromAccount: String,
    val toAccount: String,
    /** Sempre positivo: la direzione la raccontano i due conti. */
    val amount: Long,
    val currency: String,
)

/**
 * Quanto e' entrato e quanto e' uscito nel periodo, e da dove.
 *
 * I giroconti non compaiono: spostare denaro fra due conti propri non e' ne'
 * una spesa ne' un'entrata, e contarli gonfierebbe entrambi i totali. Le
 * rettifiche di cassa invece contano, perche' quei soldi sono spariti davvero.
 */
data class HomeSummary(
    val range: DateRange,
    val income: Long,
    val expense: Long,
    val incomeByCategory: List<CategorySlice>,
    val expenseByCategory: List<CategorySlice>,
    val movements: Int,
) {
    val balance: Long get() = income - expense
}

class HomeRepository(
    private val db: MyBudgetDb,
    private val ledgerId: String,
) {

    /**
     * @param accountIds quando non vuoto, tiene solo i movimenti su quei conti.
     *   Serve alla domanda "quanto ho speso con questa carta".
     */
    fun summary(range: DateRange, accountIds: Set<String> = emptySet()): HomeSummary {
        val categorie = alberoCategorie()
        val righe = righeNelPeriodo(range, accountIds)

        val uscite = mutableMapOf<String?, MutableList<Long>>()
        val entrate = mutableMapOf<String?, MutableList<Long>>()
        var totaleUscite = 0L
        var totaleEntrate = 0L

        righe.forEach { riga ->
            if (riga.kind == TxnKind.TRANSFER) return@forEach

            val famiglia = categorie.radiceDi(riga.categoryId)
            if (riga.amountBase < 0) {
                val importo = -riga.amountBase
                uscite.getOrPut(famiglia) { mutableListOf() } += importo
                totaleUscite += importo
            } else {
                entrate.getOrPut(famiglia) { mutableListOf() } += riga.amountBase
                totaleEntrate += riga.amountBase
            }
        }

        return HomeSummary(
            range = range,
            income = totaleEntrate,
            expense = totaleUscite,
            incomeByCategory = fette(entrate, categorie),
            expenseByCategory = fette(uscite, categorie),
            movements = righe.map { it.txnId }.toSet().size,
        )
    }

    /**
     * I movimenti del periodo, dal piu' recente al piu' vecchio.
     *
     * @param categoryId quando valorizzato, tiene la categoria indicata e tutte
     *   le sue sottocategorie: toccando "Alimentari" ci si aspetta di vedere
     *   anche la spesa al supermercato.
     */
    fun transactions(
        range: DateRange,
        categoryId: String? = null,
        accountIds: Set<String> = emptySet(),
        includeTransfers: Boolean = false,
    ): List<TxnRow> {
        val categorie = alberoCategorie()
        return righeNelPeriodo(range, accountIds)
            .filter { includeTransfers || it.kind != TxnKind.TRANSFER }
            .filter { categoryId == null || categorie.radiceDi(it.categoryId) == categoryId ||
                it.categoryId == categoryId }
    }

    /**
     * I giroconti del periodo, dal piu' recente al piu' vecchio.
     *
     * Stanno a parte dalle spese e dalle entrate perche' non sono ne' l'una ne'
     * l'altra: spostare denaro fra due conti propri non cambia quanto se ne ha.
     * Ma restano movimenti che si vogliono rileggere, e prima non c'era nessun
     * posto in cui vederli.
     *
     * @param accountIds quando non vuoto, tiene i giroconti che toccano uno di
     *   quei conti, da qualunque dei due lati.
     */
    fun transfers(range: DateRange, accountIds: Set<String> = emptySet()): List<TransferRow> {
        val conti = db.accountQueries.selectAllAccounts(ledgerId).executeAsList().associateBy { it.id }

        return righeNelPeriodo(range, emptySet())
            .filter { it.kind == TxnKind.TRANSFER }
            .groupBy { it.txnId }
            .values
            .filter { righe ->
                accountIds.isEmpty() || righe.any { it.accountId in accountIds }
            }
            .mapNotNull { righe ->
                // Un giroconto ha una riga che esce e una che entra. Se ne trova
                // uno malformato lo si salta invece di inventarsi un verso.
                val uscita = righe.firstOrNull { it.amount < 0 } ?: return@mapNotNull null
                val entrata = righe.firstOrNull { it.amount > 0 } ?: return@mapNotNull null
                TransferRow(
                    txnId = uscita.txnId,
                    date = uscita.date,
                    note = uscita.note,
                    fromAccount = conti[uscita.accountId]?.name.orEmpty(),
                    toAccount = conti[entrata.accountId]?.name.orEmpty(),
                    amount = -uscita.amount,
                    currency = uscita.currency,
                )
            }
            .sortedByDescending { it.date }
    }

    /** Conti che si possono usare come filtro, quelli attivi per primi. */
    fun filterableAccounts() = db.accountQueries.selectAllAccounts(ledgerId).executeAsList()

    // ------------------------------------------------------------------ pezzi

    private fun righeNelPeriodo(range: DateRange, accountIds: Set<String>): List<TxnRow> {
        val conti = db.accountQueries.selectAllAccounts(ledgerId).executeAsList().associateBy { it.id }
        val categorie = db.categoryQueries.selectAllCategories(ledgerId).executeAsList().associateBy { it.id }

        return db.txnQueries.linesBetween(ledgerId, range.fromEpochDay, range.toEpochDay)
            .executeAsList()
            .filter { accountIds.isEmpty() || it.accountId in accountIds }
            .map { r ->
                TxnRow(
                    lineId = r.lineId,
                    txnId = r.txnId,
                    date = r.txnDate,
                    note = r.note,
                    accountId = r.accountId,
                    accountName = conti[r.accountId]?.name.orEmpty(),
                    categoryId = r.categoryId,
                    categoryName = r.categoryId?.let { categorie[it]?.name },
                    amount = r.amount,
                    currency = r.currency,
                    amountBase = r.amountBase,
                    kind = TxnKind.from(r.kind),
                )
            }
    }

    private fun fette(
        raccolta: Map<String?, List<Long>>,
        albero: AlberoCategorie,
    ): List<CategorySlice> = raccolta.map { (id, importi) ->
        val categoria = id?.let { albero.byId[it] }
        CategorySlice(
            categoryId = id,
            name = categoria?.name ?: "Senza categoria",
            icon = categoria?.icon,
            color = categoria?.color,
            amount = importi.sum(),
            movements = importi.size,
        )
    }.sortedByDescending { it.amount }

    private fun alberoCategorie(): AlberoCategorie {
        val tutte = db.categoryQueries.selectAllCategories(ledgerId).executeAsList()
        return AlberoCategorie(tutte.associateBy { it.id })
    }

    /**
     * Serve a far risalire una sottocategoria alla sua famiglia: il riepilogo
     * mostra le famiglie, e "Spesa supermercato" deve contribuire ad
     * "Alimentari" invece di comparire come voce a se'.
     */
    private class AlberoCategorie(val byId: Map<String, it.mybudget.core.db.Category>) {
        fun radiceDi(categoryId: String?): String? {
            var corrente = categoryId ?: return null
            var passi = 0
            while (passi < 8) {
                val padre = byId[corrente]?.parent_id ?: return corrente
                corrente = padre
                passi++
            }
            return corrente
        }
    }
}
