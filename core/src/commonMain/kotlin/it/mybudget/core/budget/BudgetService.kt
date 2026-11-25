package it.mybudget.core.budget

import it.mybudget.core.Ids
import it.mybudget.core.oraDiSistema
import it.mybudget.core.account.AccountService
import it.mybudget.core.db.Budget
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.db.Savings_goal
import it.mybudget.core.home.DateRange
import it.mybudget.core.home.Period
import it.mybudget.core.model.TxnKind
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

/**
 * Su quale finestra si misura un budget.
 *
 * Sono periodi di **calendario** e non finestre mobili, come nella home e per
 * la stessa ragione: "trecento euro al mese di alimentari" vuol dire dal primo
 * all'ultimo, non negli ultimi trenta giorni. Con una finestra mobile il
 * residuo cambierebbe ogni notte da solo, e un budget che si muove mentre non
 * si spende niente non lo capisce nessuno.
 *
 * [CUSTOM] e' l'eccezione voluta: le vacanze, un trasloco, il regalo di
 * Natale. Ha una data di inizio e una di fine, non si ripete, e il rollover
 * non lo riguarda perche' non c'e' un periodo dopo.
 */
enum class BudgetPeriod(val code: String, val etichetta: String, val calendario: Period?) {
    WEEK("week", "Ogni settimana", Period.WEEK),
    MONTH("month", "Ogni mese", Period.MONTH),
    QUARTER("quarter", "Ogni trimestre", Period.QUARTER),
    YEAR("year", "Ogni anno", Period.YEAR),
    CUSTOM("custom", "Una volta sola, fra due date", null);

    val siRipete: Boolean get() = calendario != null

    companion object {
        fun from(code: String) = entries.firstOrNull { it.code == code } ?: MONTH
    }
}

/** Come sta andando un budget, in una parola. */
enum class StatoBudget {
    /** Sotto la soglia di attenzione: non c'e' niente da dire. */
    TRANQUILLO,

    /** Oltre la soglia ma non ancora finito. */
    VICINO,

    /** Speso esattamente quanto c'era, o quasi. */
    ESAURITO,

    /** Speso piu' di quanto c'era. */
    SFORATO,
}

/** Un budget come si compila in un modulo. */
data class BudgetDraft(
    val id: String? = null,
    val name: String,
    /** Nullo vuol dire tutte le uscite: un tetto complessivo, non per categoria. */
    val categoryId: String? = null,
    /** In centesimi, positivo: e' un tetto, e un tetto negativo non vuol dire niente. */
    val amount: Long,
    val currency: String = "EUR",
    val period: BudgetPeriod = BudgetPeriod.MONTH,
    val startDate: LocalDate,
    val endDate: LocalDate? = null,
    val rollover: Boolean = false,
) {
    fun problems(): List<String> = buildList {
        if (name.isBlank()) add("Il budget deve avere un nome.")
        if (amount <= 0) add("Il tetto deve essere positivo.")
        if (period == BudgetPeriod.CUSTOM && endDate == null) {
            add("Un budget fra due date ha bisogno anche della data di fine.")
        }
        if (endDate != null && endDate < startDate) {
            add("La fine non può venire prima dell'inizio.")
        }
    }
}

/**
 * Un budget e come sta andando adesso.
 *
 * [disponibile] non e' [amount]: con il rollover ci sta dentro anche quello che
 * era avanzato dai periodi prima, ed e' quella la cifra su cui si misura tutto
 * il resto. Tenerle separate serve a poter dire "trecento al mese, e questo
 * mese ne hai trecentoquaranta perche' a luglio ne erano avanzati quaranta":
 * un numero solo lascerebbe chiedersi da dove sono usciti.
 */
data class BudgetView(
    val id: String,
    val name: String,
    val categoryId: String?,
    val categoryName: String?,
    /**
     * La famiglia (categoria radice) a cui appartiene [categoryId]: e' quella
     * che la home mostra come fetta, anche per un budget su una sottocategoria.
     */
    val familyId: String? = categoryId,
    val amount: Long,
    val currency: String,
    val period: BudgetPeriod,
    val startDate: LocalDate,
    val endDate: LocalDate?,
    val rollover: Boolean,
    val active: Boolean,
    /** Il periodo su cui si sta guardando adesso. */
    val periodo: DateRange,
    /** Quanto si e' portato dietro dai periodi precedenti, anche negativo. */
    val riportato: Long,
    val speso: Long,
    val movimenti: Int,
    /** Quanti giorni del periodo sono passati, e quanti sono in tutto. */
    val giorniTrascorsi: Int,
    val giorniTotali: Int,
) {
    val disponibile: Long get() = amount + riportato

    val residuo: Long get() = disponibile - speso

    /** Da 0 in su: oltre 1 vuol dire sforato, e il numero dice di quanto. */
    val quota: Float
        get() = if (disponibile <= 0) (if (speso > 0) 2f else 0f)
        else speso.toFloat() / disponibile

    fun stato(soglia: Int): StatoBudget = when {
        residuo < 0 -> StatoBudget.SFORATO
        speso >= disponibile -> StatoBudget.ESAURITO
        quota * 100 >= soglia -> StatoBudget.VICINO
        else -> StatoBudget.TRANQUILLO
    }

    /**
     * Quanto si sara' speso a fine periodo, andando avanti cosi'.
     *
     * E' una proporzione sui giorni passati, non una previsione furba: nessuno
     * sa che l'affitto esce il 5 e il resto del mese e' piano. Serve a dare la
     * risposta a "sto correndo troppo?" a meta' mese, quando il residuo da solo
     * dice ancora di si' e la settimana dopo non piu'.
     *
     * Nulla nel primo giorno del periodo: con un giorno passato su trenta,
     * moltiplicare per trenta una spesa qualunque produce un numero che
     * spaventa e non vuol dire niente.
     */
    val previsione: Long?
        get() = if (giorniTrascorsi < 2 || giorniTrascorsi >= giorniTotali) null
        else speso * giorniTotali / giorniTrascorsi

    /** Quanto si potrebbe spendere ogni giorno da qui alla fine restando dentro. */
    val alGiorno: Long?
        get() {
            val restanti = giorniTotali - giorniTrascorsi
            return if (restanti <= 0 || residuo <= 0) null else residuo / restanti
        }
}

/** Un obiettivo di risparmio come si compila in un modulo. */
data class GoalDraft(
    val id: String? = null,
    val name: String,
    val targetAmount: Long,
    val currency: String = "EUR",
    /** Il conto che lo alimenta, o nullo per seguire tutta la liquidita'. */
    val accountId: String? = null,
    val targetDate: LocalDate? = null,
) {
    fun problems(): List<String> = buildList {
        if (name.isBlank()) add("L'obiettivo deve avere un nome.")
        if (targetAmount <= 0) add("La cifra da raggiungere deve essere positiva.")
    }
}

/**
 * Un obiettivo e quanto manca.
 *
 * [accumulato] arriva da un saldo vero e non da un contatore a parte: un
 * obiettivo con un suo salvadanaio da aggiornare a mano e' un obiettivo che
 * dopo tre mesi dice una cifra diversa da quella del conto, e a quel punto non
 * ci si fida piu' di nessuno dei due.
 */
data class GoalView(
    val id: String,
    val name: String,
    val targetAmount: Long,
    val currency: String,
    val accountId: String?,
    val accountName: String?,
    val targetDate: LocalDate?,
    val achievedAt: LocalDate?,
    val accumulato: Long,
) {
    val mancante: Long get() = (targetAmount - accumulato).coerceAtLeast(0)

    val quota: Float
        get() = if (targetAmount <= 0) 0f
        else (accumulato.toFloat() / targetAmount).coerceIn(0f, 1f)

    val raggiunto: Boolean get() = accumulato >= targetAmount

    /** Quanto bisognerebbe mettere via ogni mese per arrivarci in tempo. */
    fun alMese(oggi: LocalDate): Long? {
        val scadenza = targetDate ?: return null
        if (raggiunto || scadenza <= oggi) return null
        val mesi = ((scadenza.toEpochDays() - oggi.toEpochDays()) / 30.0).coerceAtLeast(1.0)
        return (mancante / mesi).toLong()
    }
}

sealed interface BudgetResult {
    data class Saved(val id: String) : BudgetResult
    data class Invalid(val problems: List<String>) : BudgetResult
}

/**
 * I budget e gli obiettivi di risparmio.
 *
 * **Un budget non e' un limite, e' un metro.** Non impedisce niente e non
 * rifiuta nessuna spesa: dice quanto e' rimasto, e a che ritmo si sta andando.
 * Un'app che bloccasse un inserimento perche' "hai sfondato il budget" sarebbe
 * un'app in cui, il mese in cui si sfora, si smette di segnare - e a quel punto
 * il registro mente proprio nel mese in cui servirebbe.
 *
 * **Le sottocategorie contano dentro la loro famiglia.** Un budget su
 * "Alimentari" comprende la spesa al supermercato: e' quello che ci si aspetta
 * mettendo un tetto a una famiglia, ed e' anche l'unica lettura che non
 * cambierebbe da sola il giorno in cui si aggiunge una sottocategoria nuova.
 *
 * **I giroconti non contano mai.** Spostare denaro fra due conti propri non e'
 * una spesa, e un budget che li contasse direbbe di aver speso tremila euro
 * nel mese in cui si e' messo da parte lo stipendio.
 */
class BudgetService(
    private val db: MyBudgetDb,
    private val ledgerId: String,
    private val now: () -> Long = ::oraDiSistema,
) {

    private val conti by lazy { AccountService(db, ledgerId) }

    // -------------------------------------------------------------- i budget

    /**
     * Tutti i budget, con quanto si e' speso nel periodo che contiene [oggi].
     *
     * Ogni budget porta con se' il proprio periodo: uno mensile e uno annuale
     * non si guardano sulla stessa finestra, e chiedere a chi disegna di
     * calcolarsela vorrebbe dire riscrivere qui la stessa regola due volte.
     */
    fun budgets(oggi: LocalDate, includeInactive: Boolean = true): List<BudgetView> {
        val righe = db.budgetQueries.selectBudgets(ledgerId).executeAsList()
            .filter { includeInactive || it.active == 1L }
        if (righe.isEmpty()) return emptyList()

        val categorie = db.categoryQueries.selectAllCategories(ledgerId).executeAsList()
        val nomi = categorie.associate { it.id to it.name }
        val figli = categorie.groupBy({ it.parent_id }, { it.id })
        val madri = categorie.associate { it.id to it.parent_id }

        return righe.map { riga -> vista(riga, oggi, nomi, figli, madri) }
    }

    fun budget(id: String, oggi: LocalDate): BudgetView? {
        val riga = db.budgetQueries.selectBudgetById(id).executeAsOneOrNull()
            ?.takeIf { it.deleted_at == null } ?: return null
        val categorie = db.categoryQueries.selectAllCategories(ledgerId).executeAsList()
        return vista(
            riga, oggi,
            categorie.associate { it.id to it.name },
            categorie.groupBy({ it.parent_id }, { it.id }),
            categorie.associate { it.id to it.parent_id },
        )
    }

    fun save(draft: BudgetDraft): BudgetResult {
        val problemi = draft.problems()
        if (problemi.isNotEmpty()) return BudgetResult.Invalid(problemi)

        val istante = now()
        val nome = draft.name.trim()

        if (draft.id != null) {
            db.budgetQueries.selectBudgetById(draft.id).executeAsOneOrNull()
                ?: return BudgetResult.Invalid(listOf("Il budget non esiste più."))
            db.budgetQueries.updateBudget(
                name = nome,
                categoryId = draft.categoryId,
                amount = draft.amount,
                currency = draft.currency,
                period = draft.period.code,
                startDate = draft.startDate.toEpochDays().toLong(),
                endDate = draft.endDate?.toEpochDays()?.toLong(),
                rollover = if (draft.rollover) 1L else 0L,
                updatedAt = istante,
                id = draft.id,
            )
            return BudgetResult.Saved(draft.id)
        }

        val id = Ids.new()
        db.budgetQueries.insertBudget(
            Budget(
                id = id,
                ledger_id = ledgerId,
                name = nome,
                category_id = draft.categoryId,
                amount = draft.amount,
                currency = draft.currency,
                period = draft.period.code,
                start_date = draft.startDate.toEpochDays().toLong(),
                end_date = draft.endDate?.toEpochDays()?.toLong(),
                rollover = if (draft.rollover) 1L else 0L,
                active = 1,
                updated_at = istante,
                deleted_at = null,
                modified_by = null,
            )
        )
        return BudgetResult.Saved(id)
    }

    fun setActive(id: String, active: Boolean) {
        db.budgetQueries.setBudgetActive(if (active) 1L else 0L, now(), id)
    }

    /**
     * Cancella il budget. I movimenti restano dove sono: un budget e' un modo
     * di guardare le spese, non le spese.
     */
    fun delete(id: String) {
        db.budgetQueries.softDeleteBudget(now(), id)
    }

    // ----------------------------------------------------------- gli obiettivi

    fun goals(includeAchieved: Boolean = true): List<GoalView> {
        val righe = db.budgetQueries.selectGoals(ledgerId).executeAsList()
            .filter { includeAchieved || it.achieved_at == null }
        if (righe.isEmpty()) return emptyList()

        val saldi = conti.overview()
        val perConto = saldi.all.associateBy { it.id }

        return righe.map { riga ->
            val conto = riga.account_id?.let { perConto[it] }
            GoalView(
                id = riga.id,
                name = riga.name,
                targetAmount = riga.target_amount,
                currency = riga.currency,
                accountId = riga.account_id,
                accountName = conto?.name,
                targetDate = riga.target_date?.let { LocalDate.fromEpochDays(it.toInt()) },
                achievedAt = riga.achieved_at?.let { LocalDate.fromEpochDays(it.toInt()) },
                // Senza un conto l'obiettivo segue la liquidita' complessiva:
                // "arrivare a diecimila da parte" e' una domanda su quanto si
                // ha, non su dove sta. Con un conto segue quel conto, che e' la
                // lettura giusta per un salvadanaio dedicato.
                accumulato = conto?.balance ?: saldi.liquidity,
            )
        }
    }

    fun save(draft: GoalDraft): BudgetResult {
        val problemi = draft.problems()
        if (problemi.isNotEmpty()) return BudgetResult.Invalid(problemi)

        val istante = now()
        if (draft.id != null) {
            db.budgetQueries.selectGoalById(draft.id).executeAsOneOrNull()
                ?: return BudgetResult.Invalid(listOf("L'obiettivo non esiste più."))
            db.budgetQueries.updateGoal(
                name = draft.name.trim(),
                targetAmount = draft.targetAmount,
                currency = draft.currency,
                accountId = draft.accountId,
                targetDate = draft.targetDate?.toEpochDays()?.toLong(),
                updatedAt = istante,
                id = draft.id,
            )
            return BudgetResult.Saved(draft.id)
        }

        val id = Ids.new()
        db.budgetQueries.insertGoal(
            Savings_goal(
                id = id,
                ledger_id = ledgerId,
                name = draft.name.trim(),
                target_amount = draft.targetAmount,
                currency = draft.currency,
                account_id = draft.accountId,
                target_date = draft.targetDate?.toEpochDays()?.toLong(),
                achieved_at = null,
                updated_at = istante,
                deleted_at = null,
                modified_by = null,
            )
        )
        return BudgetResult.Saved(id)
    }

    fun deleteGoal(id: String) {
        db.budgetQueries.softDeleteGoal(now(), id)
    }

    /**
     * Segna gli obiettivi centrati, e solo quelli mai segnati prima.
     *
     * La data si scrive una volta e non si toglie piu': un obiettivo raggiunto
     * a marzo resta raggiunto a marzo anche se ad aprile si spendono quei
     * soldi - che e' esattamente il motivo per cui li si metteva da parte.
     * Senza questo, un obiettivo si accenderebbe e spegnerebbe seguendo il
     * saldo, e "ce l'hai fatta" perderebbe qualunque significato.
     *
     * @return quanti sono stati segnati adesso.
     */
    fun segnaRaggiunti(oggi: LocalDate): Int {
        var quanti = 0
        goals().filter { it.raggiunto && it.achievedAt == null }.forEach { obiettivo ->
            db.budgetQueries.setGoalAchieved(oggi.toEpochDays().toLong(), now(), obiettivo.id)
            quanti++
        }
        return quanti
    }

    // ------------------------------------------------------------------ pezzi

    /** Risale fino alla categoria senza madre; si ferma su un ciclo invece di girare per sempre. */
    private fun radice(id: String, madri: Map<String, String?>): String {
        var corrente = id
        val visti = mutableSetOf(id)
        while (true) {
            val madre = madri[corrente] ?: return corrente
            if (!visti.add(madre)) return corrente
            corrente = madre
        }
    }

    private fun vista(
        riga: Budget,
        oggi: LocalDate,
        nomi: Map<String, String>,
        figli: Map<String?, List<String>>,
        madri: Map<String, String?>,
    ): BudgetView {
        val tipo = BudgetPeriod.from(riga.period)
        val inizio = LocalDate.fromEpochDays(riga.start_date.toInt())
        val fine = riga.end_date?.let { LocalDate.fromEpochDays(it.toInt()) }
        val periodo = finestra(tipo, inizio, fine, oggi)
        val categorie = riga.category_id?.let { sottoalbero(it, figli) }

        val (speso, movimenti) = spesa(periodo, categorie)
        val riportato =
            if (riga.rollover == 1L && tipo.siRipete) riporto(riga, tipo, inizio, periodo, figli)
            else 0L

        val trascorsi = (minOf(oggi, periodo.to).toEpochDays() - periodo.from.toEpochDays() + 1)
            .toInt().coerceAtLeast(0)
        val totali = (periodo.to.toEpochDays() - periodo.from.toEpochDays() + 1).toInt()

        return BudgetView(
            id = riga.id,
            name = riga.name,
            categoryId = riga.category_id,
            categoryName = riga.category_id?.let { nomi[it] },
            familyId = riga.category_id?.let { radice(it, madri) },
            amount = riga.amount,
            currency = riga.currency,
            period = tipo,
            startDate = inizio,
            endDate = fine,
            rollover = riga.rollover == 1L,
            active = riga.active == 1L,
            periodo = periodo,
            riportato = riportato,
            speso = speso,
            movimenti = movimenti,
            giorniTrascorsi = trascorsi.coerceAtMost(totali),
            giorniTotali = totali,
        )
    }

    /**
     * Il periodo su cui si misura adesso.
     *
     * Un budget che comincia il 10 di agosto misura comunque agosto intero:
     * il calendario decide la finestra, la data di inizio decide da quando il
     * budget esiste. Il periodo si ferma anche prima dell'inizio - guardando
     * un budget nato a settembre non si vede agosto - perche' altrimenti
     * mostrerebbe uno sforamento fatto quando la regola non c'era.
     */
    private fun finestra(
        tipo: BudgetPeriod,
        inizio: LocalDate,
        fine: LocalDate?,
        oggi: LocalDate,
    ): DateRange {
        val calendario = tipo.calendario ?: return DateRange(inizio, fine ?: oggi)
        val naturale = calendario.range(oggi)
        return DateRange(
            maxOf(naturale.from, inizio),
            fine?.let { minOf(naturale.to, it) } ?: naturale.to,
        )
    }

    /**
     * Quanto si sono portati dietro i periodi precedenti.
     *
     * Si riporta anche il rosso, non solo l'avanzo: un budget che dimenticasse
     * lo sforamento del mese scorso direbbe che va tutto bene ogni primo del
     * mese, e non sarebbe piu' un metro di niente - sarebbe un modo di
     * ricominciare da capo dopo ogni errore.
     *
     * Si guarda indietro fino all'inizio del budget e non oltre, e comunque per
     * non piu' di [MASSIMO_RIPORTI] periodi: un budget settimanale acceso da tre
     * anni sono centocinquanta finestre da calcolare per disegnare una riga.
     */
    private fun riporto(
        riga: Budget,
        tipo: BudgetPeriod,
        inizio: LocalDate,
        corrente: DateRange,
        figli: Map<String?, List<String>>,
    ): Long {
        val calendario = tipo.calendario ?: return 0L
        val categorie = riga.category_id?.let { sottoalbero(it, figli) }

        // Da quanti periodi indietro partire: quello che contiene l'inizio, o
        // il piu' vecchio ancora ragionevole da calcolare.
        var quanti = 0
        while (quanti < MASSIMO_RIPORTI) {
            val precedente = calendario.range(corrente.from, offset = -(quanti + 1))
            if (precedente.to < inizio) break
            quanti++
        }

        var avanzo = 0L
        for (indietro in quanti downTo 1) {
            val finestra = calendario.range(corrente.from, offset = -indietro)
            val ritagliata = DateRange(
                maxOf(finestra.from, inizio),
                riga.end_date?.let { minOf(finestra.to, LocalDate.fromEpochDays(it.toInt())) }
                    ?: finestra.to,
            )
            if (ritagliata.to < ritagliata.from) continue
            avanzo += riga.amount - spesa(ritagliata, categorie).first
        }
        return avanzo
    }

    /**
     * Quanto si e' speso in un periodo, e in quanti movimenti.
     *
     * Solo le uscite, e i giroconti mai: sono le stesse due regole della home,
     * perche' un budget che contasse diversamente direbbe una cifra che nella
     * home non si ritrova. Le rettifiche di cassa invece contano, come li':
     * quei soldi sono spariti davvero.
     *
     * @param categorie nullo vuol dire "tutte": un tetto complessivo.
     */
    private fun spesa(periodo: DateRange, categorie: Set<String>?): Pair<Long, Int> {
        val righe = db.txnQueries
            .linesBetween(ledgerId, periodo.fromEpochDay, periodo.toEpochDay)
            .executeAsList()
            .filter { TxnKind.from(it.kind) != TxnKind.TRANSFER }
            .filter { it.amountBase < 0 }
            .filter { categorie == null || it.categoryId in categorie }

        return -righe.sumOf { it.amountBase } to righe.map { it.txnId }.distinct().size
    }

    /** Una categoria e tutte quelle che le stanno sotto, a qualunque profondita'. */
    private fun sottoalbero(radice: String, figli: Map<String?, List<String>>): Set<String> {
        val dentro = mutableSetOf(radice)
        val daVisitare = ArrayDeque(listOf(radice))
        // Un limite ai passi, non alla profondita': con un albero che per
        // sbaglio si richiudesse su se' stesso, questo ciclo non finirebbe mai.
        var passi = 0
        while (daVisitare.isNotEmpty() && passi < MASSIMO_CATEGORIE) {
            val corrente = daVisitare.removeFirst()
            figli[corrente].orEmpty().forEach { if (dentro.add(it)) daVisitare += it }
            passi++
        }
        return dentro
    }

    private companion object {
        const val MASSIMO_RIPORTI = 24
        const val MASSIMO_CATEGORIE = 500
    }
}

/** Il primo giorno del mese di [data]: comodita' per chi apre un budget nuovo. */
fun primoDelMese(data: LocalDate): LocalDate = LocalDate(data.year, data.month, 1)

/** L'ultimo giorno del mese di [data]. */
fun ultimoDelMese(data: LocalDate): LocalDate =
    primoDelMese(data).plus(DatePeriod(months = 1)).plus(DatePeriod(days = -1))
