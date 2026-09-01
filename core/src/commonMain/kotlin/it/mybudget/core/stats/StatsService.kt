package it.mybudget.core.stats

import it.mybudget.core.currency.ExchangeRateService
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.home.DateRange
import it.mybudget.core.home.oggi
import it.mybudget.core.model.TxnKind
import kotlinx.datetime.LocalDate

data class StatsKpis(
    val totalIncome: Long,
    val totalExpense: Long,
    val netSavings: Long,
    val savingsRate: Double,
    val dailyAverageExpense: Long,
    val previousTotalIncome: Long?,
    val previousTotalExpense: Long?,
    val expenseVariationPercent: Double?,
    val incomeVariationPercent: Double?,
    val transactionCount: Int,
    val baseCurrency: String,
)

data class MonthlyTrendPoint(
    val year: Int,
    val month: Int,
    val label: String,
    val income: Long,
    val expense: Long,
    val net: Long,
)

data class CategoryStat(
    val categoryId: String,
    val categoryName: String,
    val icon: String?,
    val color: String?,
    val amount: Long,
    val percentage: Double,
    val txnCount: Int,
)

data class TopTxn(
    val id: String,
    val date: LocalDate,
    val description: String,
    val categoryName: String?,
    val accountName: String,
    val amount: Long,
    val currency: String,
)

private val MesiBreviNomi = listOf(
    "", "Gen", "Feb", "Mar", "Apr", "Mag", "Giu",
    "Lug", "Ago", "Set", "Ott", "Nov", "Dic"
)

class StatsService(
    private val db: MyBudgetDb,
    private val ledgerId: String,
    private val exchangeRates: ExchangeRateService? = null,
) {

    private fun valutaBase(): String =
        db.ledgerQueries.selectLedgers().executeAsList().firstOrNull { it.id == ledgerId }?.base_currency ?: "EUR"

    /**
     * Calcola i principali KPI finanziari per l'intervallo specificato
     * con confronto opzionale rispetto al periodo precedente.
     * I giroconti sono esclusi per impostazione predefinita per non falsare entrate e uscite.
     */
    fun kpis(
        range: DateRange,
        previousRange: DateRange? = null,
        accountIds: Set<String>? = null,
        includeTransfers: Boolean = false,
    ): StatsKpis {
        val base = valutaBase()
        val righe = righeNelPeriodo(range, accountIds, includeTransfers)

        var entrate = 0L
        var uscite = 0L
        var conteggio = 0

        for (r in righe) {
            val amountBase = convertiInBase(r.amount, r.accountCurrency, r.txnDate, base)
            if (amountBase > 0) {
                entrate += amountBase
                conteggio++
            } else if (amountBase < 0) {
                uscite += -amountBase
                conteggio++
            }
        }

        val risparmioNetto = entrate - uscite
        val tassoRisparmio = if (entrate > 0) (risparmioNetto.toDouble() / entrate.toDouble()) * 100.0 else 0.0

        val giorni = maxOf(1, (range.to.toEpochDays() - range.from.toEpochDays() + 1))
        val mediaGiornaliera = uscite / giorni

        var prevEntrate: Long? = null
        var prevUscite: Long? = null
        var varSpese: Double? = null
        var varEntrate: Double? = null

        if (previousRange != null) {
            val prevRighe = righeNelPeriodo(previousRange, accountIds, includeTransfers)
            var pE = 0L
            var pU = 0L
            for (r in prevRighe) {
                val amountBase = convertiInBase(r.amount, r.accountCurrency, r.txnDate, base)
                if (amountBase > 0) pE += amountBase
                else if (amountBase < 0) pU += -amountBase
            }
            prevEntrate = pE
            prevUscite = pU

            if (pU > 0) {
                varSpese = ((uscite.toDouble() - pU.toDouble()) / pU.toDouble()) * 100.0
            }
            if (pE > 0) {
                varEntrate = ((entrate.toDouble() - pE.toDouble()) / pE.toDouble()) * 100.0
            }
        }

        return StatsKpis(
            totalIncome = entrate,
            totalExpense = uscite,
            netSavings = risparmioNetto,
            savingsRate = tassoRisparmio,
            dailyAverageExpense = mediaGiornaliera,
            previousTotalIncome = prevEntrate,
            previousTotalExpense = prevUscite,
            expenseVariationPercent = varSpese,
            incomeVariationPercent = varEntrate,
            transactionCount = conteggio,
            baseCurrency = base,
        )
    }

    /**
     * Andamento mensile storico per i grafici temporali a barre o curve.
     */
    fun monthlyTrends(
        months: Int = 12,
        accountIds: Set<String>? = null,
        toDate: LocalDate = oggi(),
        includeTransfers: Boolean = false,
    ): List<MonthlyTrendPoint> {
        val base = valutaBase()
        val punti = mutableListOf<MonthlyTrendPoint>()

        var y = toDate.year
        var m = toDate.monthNumber

        val mesiDaCalcolare = mutableListOf<Pair<Int, Int>>()
        repeat(months) {
            mesiDaCalcolare.add(y to m)
            m--
            if (m < 1) {
                m = 12
                y--
            }
        }
        mesiDaCalcolare.reverse()

        for ((anno, mese) in mesiDaCalcolare) {
            val from = LocalDate(anno, mese, 1)
            val to = LocalDate(anno, mese, from.lengthOfMonth())
            val range = DateRange(from, to)

            val righe = righeNelPeriodo(range, accountIds, includeTransfers)
            var entrate = 0L
            var uscite = 0L

            for (r in righe) {
                val amountBase = convertiInBase(r.amount, r.accountCurrency, r.txnDate, base)
                if (amountBase > 0) entrate += amountBase
                else if (amountBase < 0) uscite += -amountBase
            }

            val nomeMese = MesiBreviNomi.getOrElse(mese) { "" }
            punti.add(
                MonthlyTrendPoint(
                    year = anno,
                    month = mese,
                    label = "$nomeMese '${(anno % 100).toString().padStart(2, '0')}",
                    income = entrate,
                    expense = uscite,
                    net = entrate - uscite,
                )
            )
        }

        return punti
    }

    /**
     * Ripartizione delle uscite o entrate per categoria, ordinata per importo decrescente.
     */
    fun categoryBreakdown(
        range: DateRange,
        kind: TxnKind = TxnKind.EXPENSE,
        accountIds: Set<String>? = null,
        includeTransfers: Boolean = false,
    ): List<CategoryStat> {
        val base = valutaBase()
        val righe = righeNelPeriodo(range, accountIds, includeTransfers)
        val categorie = db.categoryQueries.selectAllCategories(ledgerId).executeAsList().associateBy { it.id }

        val perCategoria = mutableMapOf<String, Long>()
        val conteggi = mutableMapOf<String, Int>()
        var totale = 0L

        for (r in righe) {
            val amountBase = convertiInBase(r.amount, r.accountCurrency, r.txnDate, base)
            val corrisponde = when (kind) {
                TxnKind.EXPENSE -> amountBase < 0
                TxnKind.INCOME -> amountBase > 0
                TxnKind.TRANSFER -> false
                TxnKind.ADJUSTMENT -> false
            }
            if (!corrisponde) continue

            val absAmount = kotlin.math.abs(amountBase)
            val catId = r.categoryId ?: "senza_categoria"
            perCategoria[catId] = (perCategoria[catId] ?: 0L) + absAmount
            conteggi[catId] = (conteggi[catId] ?: 0) + 1
            totale += absAmount
        }

        if (totale == 0L) return emptyList()

        return perCategoria.entries
            .map { (catId, importo) ->
                val cat = categorie[catId]
                val nome = cat?.name ?: if (catId == "senza_categoria") "Senza categoria" else "Altro"
                val perc = (importo.toDouble() / totale.toDouble()) * 100.0
                CategoryStat(
                    categoryId = catId,
                    categoryName = nome,
                    icon = cat?.icon,
                    color = cat?.color,
                    amount = importo,
                    percentage = perc,
                    txnCount = conteggi[catId] ?: 0,
                )
            }
            .sortedByDescending { it.amount }
    }

    /**
     * Le transazioni più consistenti del periodo.
     */
    fun topTransactions(
        range: DateRange,
        kind: TxnKind = TxnKind.EXPENSE,
        limit: Int = 5,
        accountIds: Set<String>? = null,
        includeTransfers: Boolean = false,
    ): List<TopTxn> {
        val base = valutaBase()
        val righe = righeNelPeriodo(range, accountIds, includeTransfers)
        val categorie = db.categoryQueries.selectAllCategories(ledgerId).executeAsList().associateBy { it.id }
        val conti = db.accountQueries.selectAllAccounts(ledgerId).executeAsList().associateBy { it.id }

        val candidati = mutableListOf<TopTxn>()
        for (r in righe) {
            val amountBase = convertiInBase(r.amount, r.accountCurrency, r.txnDate, base)
            val corrisponde = when (kind) {
                TxnKind.EXPENSE -> amountBase < 0
                TxnKind.INCOME -> amountBase > 0
                TxnKind.TRANSFER -> false
                TxnKind.ADJUSTMENT -> false
            }
            if (!corrisponde) continue

            val absAmount = kotlin.math.abs(amountBase)
            val catName = r.categoryId?.let { categorie[it]?.name }
            val accName = conti[r.accountId]?.name ?: "Conto"

            candidati.add(
                TopTxn(
                    id = r.txnId,
                    date = r.txnDate,
                    description = r.note ?: catName ?: "Movimento",
                    categoryName = catName,
                    accountName = accName,
                    amount = absAmount,
                    currency = base,
                )
            )
        }

        return candidati.sortedByDescending { it.amount }.take(limit)
    }

    private data class RigaStats(
        val txnId: String,
        val txnDate: LocalDate,
        val accountId: String,
        val accountCurrency: String,
        val categoryId: String?,
        val amount: Long,
        val note: String?,
    )

    private fun righeNelPeriodo(
        range: DateRange,
        accountIds: Set<String>?,
        includeTransfers: Boolean = false,
    ): List<RigaStats> {
        val txns = db.txnQueries.selectTxnsBetween(
            ledgerId = ledgerId,
            fromDate = range.from.toEpochDays().toLong(),
            toDate = range.to.toEpochDays().toLong(),
        ).executeAsList()

        val conti = db.accountQueries.selectAllAccounts(ledgerId).executeAsList().associateBy { it.id }
        val risultati = mutableListOf<RigaStats>()

        for (t in txns) {
            if (t.deleted_at != null) continue
            // I giroconti non costituiscono entrate o uscite effettive:
            // sono spostamenti tra conti propri e per impostazione predefinita
            // sono esclusi dalle statistiche per non falsare i totali.
            if (!includeTransfers && t.kind.equals(TxnKind.TRANSFER.code, ignoreCase = true)) continue

            val lines = db.txnQueries.selectLinesOfTxn(t.id).executeAsList()
            for (l in lines) {
                if (l.deleted_at != null) continue
                if (accountIds != null && l.account_id !in accountIds) continue
                val conto = conti[l.account_id] ?: continue
                risultati.add(
                    RigaStats(
                        txnId = t.id,
                        txnDate = LocalDate.fromEpochDays(t.txn_date.toInt()),
                        accountId = l.account_id,
                        accountCurrency = conto.currency,
                        categoryId = l.category_id,
                        amount = l.amount,
                        note = l.line_note ?: t.note,
                    )
                )
            }
        }
        return risultati
    }

    private fun convertiInBase(importo: Long, valutaConto: String, data: LocalDate, valutaBase: String): Long {
        if (valutaConto.equals(valutaBase, ignoreCase = true)) return importo
        val rates = exchangeRates ?: return importo
        val rate = rates.cached(data, valutaConto, valutaBase) ?: return importo
        // Non un semplice importo * rate: le valute non hanno tutte due
        // decimali (lo yen non ne ha nessuno), e moltiplicare l'intero in
        // centesimi per il tasso senza normalizzare prima sbaglierebbe di un
        // fattore cento ogni volta che le due valute non si equivalgono.
        return rates.convert(importo, rate, valutaConto, valutaBase)
    }

    private fun LocalDate.lengthOfMonth(): Int {
        val leap = (year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)
        return when (monthNumber) {
            2 -> if (leap) 29 else 28
            4, 6, 9, 11 -> 30
            else -> 31
        }
    }
}
