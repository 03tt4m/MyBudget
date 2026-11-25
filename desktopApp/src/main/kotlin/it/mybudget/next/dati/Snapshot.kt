package it.mybudget.next.dati

import it.mybudget.ui.*

import it.mybudget.core.account.AccountsOverview
import it.mybudget.core.account.SelectedBalance
import it.mybudget.core.db.Account
import it.mybudget.core.db.Category
import it.mybudget.core.home.CategorySlice
import it.mybudget.core.home.DateRange
import it.mybudget.core.home.HomeSummary
import it.mybudget.core.home.TagLabel
import it.mybudget.core.home.TransferRow
import it.mybudget.core.home.TxnRow
import it.mybudget.core.model.TxnKind

/** Una riga di movimento come la vedono le viste: niente di più di quello che serve a disegnare. */
class Riga(
    val lineId: String,
    val txnId: String,
    val accountId: String,
    val categoryId: String?,
    val amount: Long,
    val currency: String,
    val amountBase: Long,
    val kind: TxnKind,
    /** Giorni dall'epoca, come in `txn.txn_date`. */
    val date: Long,
    val note: String?,
)

/**
 * Il registro intero, fotografato in memoria.
 *
 * Immutabile: chi lo tiene in mano vede sempre una versione coerente, anche
 * mentre lo store ne sta già caricando una nuova. Tutte le viste della home
 * sono calcoli su questa fotografia, e non interrogazioni al database: con
 * poche migliaia di righe un filtro in memoria costa microsecondi, dove la
 * stessa domanda al database ne costava ventimila.
 *
 * Le righe arrivano già dal più recente al più vecchio, e l'ordine si tiene.
 */
class Snapshot(
    val righe: List<Riga>,
    val conti: List<Account>,
    val categorie: List<Category>,
    /** Conti con saldo, raggruppati e totali, come li calcola `AccountService`. */
    val panoramica: AccountsOverview? = null,
    /** Il saldo di ogni conto convertito nella valuta base; nullo se manca il tasso. */
    val saldoInBase: Map<String, Long?> = emptyMap(),
    /** Simbolo di ogni valuta ("EUR" -> "€"). */
    val simboli: Map<String, String> = emptyMap(),
    /** I tag di ogni transazione. */
    val tagPerTxn: Map<String, List<TagLabel>> = emptyMap(),
    /** Quando è stata letta, in millisecondi dall'epoca. */
    val letta: Long = 0,
    /** Quanto è costato leggerla, in millisecondi. */
    val costoLettura: Long = 0,
) {
    private val categoriaPerId: Map<String, Category> = categorie.associateBy { it.id }
    private val contoPerId: Map<String, Account> = conti.associateBy { it.id }

    /**
     * Da una categoria alla sua famiglia, calcolato una volta sola.
     * Stessa regola di `HomeRepository`: si risale fino a otto passi, e una
     * categoria senza padre è la propria famiglia.
     */
    private val famiglia: Map<String, String> = categorie.associate { it.id to radice(it.id) }

    private fun radice(id: String): String {
        var corrente = id
        var passi = 0
        while (passi < 8) {
            val padre = categoriaPerId[corrente]?.parent_id ?: return corrente
            corrente = padre
            passi++
        }
        return corrente
    }

    /** La famiglia di una categoria; nulla per un movimento senza categoria. */
    fun famigliaDi(categoryId: String?): String? =
        if (categoryId == null) null else famiglia[categoryId] ?: categoryId

    fun categoria(id: String?): Category? = id?.let { categoriaPerId[it] }

    /**
     * Quanto è entrato e quanto è uscito nel periodo, e da dove.
     *
     * Gli stessi numeri di `HomeRepository.summary`: i giroconti non
     * contano, le rettifiche sì, e un movimento è un movimento anche quando
     * ha tre voci.
     *
     * @param accountIds quando non vuoto, tiene solo le righe di quei conti.
     */
    fun riepilogo(range: DateRange, accountIds: Set<String> = emptySet()): HomeSummary {
        val da = range.fromEpochDay
        val a = range.toEpochDay
        val uscite = HashMap<String?, MutableList<Riga>>()
        val entrate = HashMap<String?, MutableList<Riga>>()
        var totaleUscite = 0L
        var totaleEntrate = 0L
        val movimenti = HashSet<String>()

        for (r in righe) {
            if (r.date < da || r.date > a) continue
            if (accountIds.isNotEmpty() && r.accountId !in accountIds) continue
            movimenti += r.txnId
            if (r.kind == TxnKind.TRANSFER) continue

            val fam = famigliaDi(r.categoryId)
            if (r.amountBase < 0) {
                uscite.getOrPut(fam) { ArrayList() } += r
                totaleUscite += -r.amountBase
            } else {
                entrate.getOrPut(fam) { ArrayList() } += r
                totaleEntrate += r.amountBase
            }
        }

        return HomeSummary(
            range = range,
            income = totaleEntrate,
            expense = totaleUscite,
            incomeByCategory = fette(entrate),
            expenseByCategory = fette(uscite),
            movements = movimenti.size,
        )
    }

    /**
     * Il saldo dei conti che si stanno guardando.
     *
     * @param selection vuoto significa "tutti", ed è l'unico caso in cui la
     *   spunta della liquidità decide chi entra nel totale (come `balanceFor`).
     */
    fun saldo(selection: Set<String> = emptySet()): SelectedBalance {
        val elenco = panoramica ?: return SelectedBalance(0, "EUR", 0, 0, emptyList())
        val vivi = elenco.all.filter { !it.closed }
        val scelti = if (selection.isEmpty()) vivi else vivi.filter { it.id in selection }
        val dentro = if (selection.isEmpty()) scelti.filter { it.countsLiquidity } else scelti

        val convertiti = dentro.mapNotNull { conto -> saldoInBase[conto.id]?.let { conto to it } }
        val nonConvertiti = dentro.filter { it.currency != elenco.baseCurrency && saldoInBase[it.id] == null }

        return SelectedBalance(
            total = convertiti.sumOf { it.second },
            currency = elenco.baseCurrency,
            accounts = convertiti.size,
            excluded = scelti.size - dentro.size,
            notConverted = nonConvertiti,
        )
    }

    /**
     * I movimenti del periodo, dal più recente al più vecchio.
     *
     * @param categoryId quando valorizzato, tiene la famiglia indicata con
     *   tutte le sue sottocategorie.
     * @param accountIds quando non vuoto, tiene solo le righe di quei conti.
     */
    fun movimenti(
        range: DateRange,
        categoryId: String? = null,
        accountIds: Set<String> = emptySet(),
        includeTransfers: Boolean = false,
    ): List<TxnRow> =
        righeNelPeriodo(range, accountIds)
            .filter { includeTransfers || it.kind != TxnKind.TRANSFER }
            .filter { categoryId == null || famigliaDi(it.categoryId) == categoryId || it.categoryId == categoryId }
            .let(::raggruppa)

    /**
     * Tutti i movimenti del periodo già divisi per famiglia: una lettura sola
     * invece di una per famiglia. Una spesa divisa fra due famiglie compare in
     * tutte e due, con dentro solo le voci che le appartengono.
     */
    fun movimentiPerFamiglia(
        range: DateRange,
        accountIds: Set<String> = emptySet(),
    ): Map<String?, List<TxnRow>> =
        righeNelPeriodo(range, accountIds)
            .filter { it.kind != TxnKind.TRANSFER }
            .groupBy { famigliaDi(it.categoryId) }
            .mapValues { (_, righe) -> raggruppa(righe) }

    /** Le voci della stessa transazione tornano insieme: quello che è successo una volta si vede una volta. */
    private fun raggruppa(righe: List<Riga>): List<TxnRow> =
        righe.groupBy { it.txnId }
            .map { (_, voci) -> unisci(voci.map(::comeTxnRow)) }
            .map { it.copy(tags = tagPerTxn[it.txnId].orEmpty()) }
            .sortedByDescending { it.date }

    private fun comeTxnRow(r: Riga) = TxnRow(
        lineIds = listOf(r.lineId),
        txnId = r.txnId,
        date = r.date,
        note = r.note,
        accountId = r.accountId,
        accountName = contoPerId[r.accountId]?.name.orEmpty(),
        categoryId = r.categoryId,
        categoryName = r.categoryId?.let { categoriaPerId[it]?.name },
        amount = r.amount,
        currency = r.currency,
        amountBase = r.amountBase,
        kind = r.kind,
    )

    /**
     * Le voci di una transazione rimesse in una riga sola. Conto e categoria
     * si scrivono solo quando sono gli stessi per tutte: due voci in due
     * categorie non hanno "una" categoria.
     */
    private fun unisci(voci: List<TxnRow>): TxnRow {
        val prima = voci.first()
        if (voci.size == 1) return prima

        // In un giroconto le due righe si annullano: quello che si è spostato
        // è quella uscita.
        if (prima.kind == TxnKind.TRANSFER) {
            val uscita = voci.firstOrNull { it.amountBase < 0 } ?: prima
            return prima.copy(
                lineIds = voci.flatMap { it.lineIds },
                amount = uscita.amount,
                amountBase = uscita.amountBase,
                accountId = uscita.accountId,
                accountName = uscita.accountName,
            )
        }

        val unaCategoria = voci.map { it.categoryId }.distinct().singleOrNull()
        val unConto = voci.map { it.accountId }.distinct().singleOrNull()
        return prima.copy(
            lineIds = voci.flatMap { it.lineIds },
            amount = voci.sumOf { it.amount },
            amountBase = voci.sumOf { it.amountBase },
            categoryId = unaCategoria,
            categoryName = if (unaCategoria != null) prima.categoryName else "più categorie",
            accountId = unConto ?: "",
            accountName = if (unConto != null) prima.accountName else "più conti",
        )
    }

    /**
     * I giroconti del periodo, uno per movimento e non due righe.
     *
     * @param accountIds quando non vuoto, tiene quelli che toccano uno di quei
     *   conti, da qualunque dei due lati.
     */
    fun giroconti(range: DateRange, accountIds: Set<String> = emptySet()): List<TransferRow> =
        righeNelPeriodo(range, emptySet())
            .filter { it.kind == TxnKind.TRANSFER }
            .groupBy { it.txnId }
            .values
            .filter { righe -> accountIds.isEmpty() || righe.any { it.accountId in accountIds } }
            .mapNotNull { righe ->
                // Un giroconto malformato si salta invece di inventarsi un verso.
                val uscita = righe.firstOrNull { it.amount < 0 } ?: return@mapNotNull null
                val entrata = righe.firstOrNull { it.amount > 0 } ?: return@mapNotNull null
                TransferRow(
                    txnId = uscita.txnId,
                    date = uscita.date,
                    note = uscita.note,
                    fromAccount = contoPerId[uscita.accountId]?.name.orEmpty(),
                    toAccount = contoPerId[entrata.accountId]?.name.orEmpty(),
                    amount = -uscita.amount,
                    currency = uscita.currency,
                )
            }
            .sortedByDescending { it.date }

    private fun righeNelPeriodo(range: DateRange, accountIds: Set<String>): List<Riga> {
        val da = range.fromEpochDay
        val a = range.toEpochDay
        return righe.filter {
            it.date in da..a && (accountIds.isEmpty() || it.accountId in accountIds)
        }
    }

    private fun fette(raccolta: Map<String?, List<Riga>>): List<CategorySlice> =
        raccolta.map { (id, voci) ->
            val categoria = categoria(id)
            CategorySlice(
                categoryId = id,
                name = categoria?.name ?: "Senza categoria",
                icon = categoria?.icon,
                color = categoria?.color,
                amount = voci.sumOf { kotlin.math.abs(it.amountBase) },
                // Movimenti e non voci: due righe della stessa transazione
                // sono una cosa sola.
                movements = voci.map { it.txnId }.toSet().size,
            )
        }.sortedByDescending { it.amount }

    companion object {
        val Vuoto = Snapshot(emptyList(), emptyList(), emptyList())
    }
}
