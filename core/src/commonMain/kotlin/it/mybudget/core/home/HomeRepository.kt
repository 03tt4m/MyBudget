package it.mybudget.core.home

import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.model.TxnKind

/** Un tag come lo mostra un elenco: il nome e il suo colore, niente altro. */
data class TagLabel(val id: String, val name: String, val color: String?)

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

/**
 * Un movimento da mostrare in un elenco.
 *
 * E' **una transazione**, non una riga: un rimborso da 160 diviso in tre voci
 * e' una cosa sola che e' successa una volta, e vederla tre volte di fila nella
 * categoria Rimborsi costringe ogni volta a capire che sono la stessa.
 *
 * Le righe restano pero' quello su cui si lavora, ed e' il motivo di
 * [lineIds]: la ricategorizzazione in blocco sposta righe, perche' una spesa
 * divisa ne ha in categorie diverse e spostarle tutte insieme rovinerebbe
 * proprio i casi per cui lo split esiste. Qui dentro ci sono solo quelle che
 * rientrano in cio' che si sta guardando: aprendo Rimborsi e spostando, si
 * muovono le voci di rimborso e non le altre.
 */
/** Un giorno del calendario: quanto e' entrato, quanto e' uscito, in quanti movimenti. */
data class GiornoCalendario(val epochDay: Long, val entrate: Long, val uscite: Long, val movimenti: Int)

data class TxnRow(
    val lineIds: List<String>,
    val txnId: String,
    val date: Long,
    val note: String?,
    val accountId: String,
    val accountName: String,
    /** Nullo quando le voci stanno in categorie diverse. */
    val categoryId: String?,
    val categoryName: String?,
    val amount: Long,
    val currency: String,
    val amountBase: Long,
    val kind: TxnKind,
    /**
     * I tag del movimento. Vuoto finche' non li si chiede: li attacca
     * [HomeRepository.transactions] dopo aver rimesso insieme le voci, perche'
     * il tag sta sulla transazione e non sulla riga.
     */
    val tags: List<TagLabel> = emptyList(),
) {
    /** Di quante voci e' fatto, dentro cio' che si sta guardando. */
    val voci: Int get() = lineIds.size
}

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

/**
 * Di quanto e' cambiato un totale rispetto al periodo prima, in percentuale.
 *
 * Nullo quando la domanda non ha risposta: se prima era zero, qualunque cifra
 * di adesso e' un aumento infinito, e "+∞%" non dice niente a nessuno - la
 * frase giusta in quel caso e' "prima non c'era niente", e la compone chi
 * mostra il numero.
 *
 * Arrotonda all'intero: la seconda cifra decimale di un confronto fra due mesi
 * di spesa e' rumore che sembra precisione.
 */
fun variazione(adesso: Long, prima: Long): Int? {
    if (prima == 0L) return null
    val scarto = (adesso - prima).toDouble() / prima * 100
    // Arrotondamento verso lo zero a parita' di distanza, e non verso l'alto:
    // -0,5 deve dare 0 come +0,5, altrimenti una differenza inesistente si
    // legge in un verso solo.
    return (if (scarto < 0) -kotlin.math.round(-scarto) else kotlin.math.round(scarto)).toInt()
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

        // Per ogni categoria: da quale transazione arriva ogni importo. Serve
        // il "da quale" perche' i movimenti si contano una volta sola: un
        // rimborso da centosessanta diviso in tre voci e' successo una volta,
        // e contarlo tre volte fa dire "3 mov." dove ce n'e' uno.
        val uscite = mutableMapOf<String?, MutableList<Pair<String, Long>>>()
        val entrate = mutableMapOf<String?, MutableList<Pair<String, Long>>>()
        var totaleUscite = 0L
        var totaleEntrate = 0L

        righe.forEach { riga ->
            if (riga.kind == TxnKind.TRANSFER) return@forEach

            val famiglia = categorie.radiceDi(riga.categoryId)
            if (riga.amountBase < 0) {
                val importo = -riga.amountBase
                uscite.getOrPut(famiglia) { mutableListOf() } += riga.txnId to importo
                totaleUscite += importo
            } else {
                entrate.getOrPut(famiglia) { mutableListOf() } += riga.txnId to riga.amountBase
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
     * Entrate e uscite giorno per giorno, per la vista a calendario.
     *
     * Stesse regole di [summary]: i giroconti non sono ne' entrate ne' uscite, e
     * un movimento diviso in piu' voci si conta una volta. Sommando i giorni
     * escono gli stessi totali della home. Ci sono solo i giorni con qualcosa.
     */
    fun calendario(range: DateRange, accountIds: Set<String> = emptySet()): Map<Long, GiornoCalendario> =
        righeNelPeriodo(range, accountIds)
            .filter { it.kind != TxnKind.TRANSFER }
            .groupBy { it.date }
            .mapValues { (giorno, righe) ->
                GiornoCalendario(
                    epochDay = giorno,
                    entrate = righe.filter { it.amountBase > 0 }.sumOf { it.amountBase },
                    uscite = righe.filter { it.amountBase < 0 }.sumOf { -it.amountBase },
                    movimenti = righe.map { it.txnId }.toSet().size,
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
        val tagPerMovimento = tagsNelPeriodo(range)
        return righeNelPeriodo(range, accountIds)
            .filter { includeTransfers || it.kind != TxnKind.TRANSFER }
            .filter { categoryId == null || categorie.radiceDi(it.categoryId) == categoryId ||
                it.categoryId == categoryId }
            // Le voci della stessa transazione tornano insieme: quello che e'
            // successo una volta si vede una volta.
            .groupBy { it.txnId }
            .map { (_, voci) -> unisci(voci) }
            .map { it.copy(tags = tagPerMovimento[it.txnId].orEmpty()) }
            .sortedByDescending { it.date }
    }

    /**
     * Tutti i movimenti del periodo, già divisi per famiglia di categoria.
     *
     * Serve alla home quando sotto ogni famiglia si vogliono vedere i movimenti
     * e non solo il totale: chiedere `transactions` una famiglia alla volta
     * rileggerebbe il periodo tante volte quante sono le famiglie. La chiave è
     * l'id della famiglia, nullo per i movimenti senza categoria.
     *
     * Una spesa divisa fra due famiglie compare in tutte e due, con dentro solo
     * le voci che le appartengono: è la stessa regola di `transactions` con una
     * categoria indicata.
     */
    fun transactionsByFamily(
        range: DateRange,
        accountIds: Set<String> = emptySet(),
    ): Map<String?, List<TxnRow>> {
        val categorie = alberoCategorie()
        val tagPerMovimento = tagsNelPeriodo(range)
        return righeNelPeriodo(range, accountIds)
            .filter { it.kind != TxnKind.TRANSFER }
            .groupBy { categorie.radiceDi(it.categoryId) }
            .mapValues { (_, righe) ->
                righe.groupBy { it.txnId }
                    .map { (_, voci) -> unisci(voci) }
                    .map { it.copy(tags = tagPerMovimento[it.txnId].orEmpty()) }
                    .sortedByDescending { it.date }
            }
    }

    /**
     * I tag di tutti i movimenti del periodo, chiesti in una volta sola.
     *
     * Un elenco di duecento righe che chiedesse i propri tag una alla volta
     * farebbe duecento interrogazioni, e si sentirebbe scorrendo.
     */
    private fun tagsNelPeriodo(range: DateRange): Map<String, List<TagLabel>> =
        db.txnQueries.tagsOfTxnsBetween(ledgerId, range.fromEpochDay, range.toEpochDay)
            .executeAsList()
            .groupBy({ it.txnId }, { TagLabel(it.tagId, it.name, it.color) })

    /**
     * Le voci di una transazione rimesse in una riga sola.
     *
     * Conto e categoria si scrivono solo quando sono gli stessi per tutte: due
     * voci in due categorie non hanno "una" categoria, e sceglierne una a caso
     * direbbe una cosa falsa proprio nella schermata in cui si va a controllare.
     */
    private fun unisci(voci: List<TxnRow>): TxnRow {
        val prima = voci.first()
        if (voci.size == 1) return prima

        // In un giroconto le due righe si annullano - e' proprio la sua regola -
        // e sommarle darebbe zero. Quello che si e' spostato e' una delle due,
        // quella uscita: con zero, un giroconto non rientrerebbe mai in una
        // ricerca per importo, e nell'elenco direbbe di non aver mosso niente.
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
                    lineIds = listOf(r.lineId),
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
        raccolta: Map<String?, List<Pair<String, Long>>>,
        albero: AlberoCategorie,
    ): List<CategorySlice> = raccolta.map { (id, voci) ->
        val categoria = id?.let { albero.byId[it] }
        CategorySlice(
            categoryId = id,
            name = categoria?.name ?: "Senza categoria",
            icon = categoria?.icon,
            color = categoria?.color,
            amount = voci.sumOf { it.second },
            // Movimenti, non voci: due righe della stessa transazione sono una
            // cosa sola, ed e' anche quello che rende onesta la media.
            movements = voci.map { it.first }.distinct().size,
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
