package it.mybudget.core.account

import it.mybudget.core.Ids
import it.mybudget.core.oraDiSistema
import it.mybudget.core.db.Account
import it.mybudget.core.db.Account_type
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.home.oggi
import it.mybudget.core.model.Money
import it.mybudget.core.model.TxnKind
import it.mybudget.core.setup.DefaultCategories
import it.mybudget.core.txn.LineDraft
import it.mybudget.core.txn.SaveResult
import it.mybudget.core.txn.TransactionDraft
import it.mybudget.core.txn.TransactionService
import it.mybudget.core.home.minusDays
import it.mybudget.core.home.monthNumber
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

/**
 * In quale delle tre sezioni dell'elenco finisce un conto.
 *
 * `archived` e `closed` sono due spunte indipendenti: un conto puo' essere
 * entrambe le cose. Quando succede vince "chiuso", che e' l'informazione piu'
 * forte delle due.
 */
enum class AccountSection(val label: String) {
    ACTIVE("Attivi"),
    CLOSED("Conti chiusi"),
    EXHAUSTED("Buoni e crediti esauriti"),
}

/** Un conto come lo guarda l'interfaccia: la riga di database piu' il suo saldo. */
data class AccountView(
    val id: String,
    val name: String,
    val typeId: String,
    val typeName: String,
    val currency: String,
    /** Saldo iniziale piu' tutte le righe: quello che c'e' adesso. */
    val balance: Long,
    val openingBalance: Long,
    val openingDate: LocalDate,
    val needsOpeningBalance: Boolean,
    val countsLiquidity: Boolean,
    val countsNetWorth: Boolean,
    val archived: Boolean,
    val closed: Boolean,
    val lowBalanceAlert: Long?,
    val color: String?,
    val icon: String?,
    val notes: String?,
    val movements: Int,
    /** Il primo movimento del conto, nullo se non ne ha ancora nessuno. */
    val firstMovement: LocalDate?,
) {
    val section: AccountSection
        get() = when {
            closed -> AccountSection.CLOSED
            archived -> AccountSection.EXHAUSTED
            else -> AccountSection.ACTIVE
        }

    /** Sotto la soglia scelta: e' la condizione che poi accendera' la notifica. */
    val belowThreshold: Boolean
        get() = lowBalanceAlert != null && balance < lowBalanceAlert

    /**
     * L'ultima data buona per un saldo iniziale dichiarato: il giorno del primo
     * movimento. Piu' avanti di cosi' verrebbe rifiutato, quindi e' anche quella
     * da proporre a chi la deve scrivere.
     */
    val latestValidOpeningDate: LocalDate? get() = firstMovement

    fun asDraft() = AccountDraft(
        id = id, name = name, typeId = typeId, currency = currency,
        countsLiquidity = countsLiquidity, countsNetWorth = countsNetWorth,
        lowBalanceAlert = lowBalanceAlert, color = color, icon = icon, notes = notes,
    )
}

/** I conti di uno stesso tipo, con quanto fanno in tutto. */
data class AccountGroup(
    val typeId: String,
    val typeName: String,
    val accounts: List<AccountView>,
) {
    val total: Long get() = accounts.sumOf { it.balance }
}

/**
 * L'elenco dei conti pronto da mostrare.
 *
 * I due totali sommano soltanto i conti nella valuta base: finche' non ci sono
 * i tassi di cambio, mettere insieme euro e franchi darebbe un numero che non
 * vuol dire niente. Quelli lasciati fuori sono elencati a parte invece di
 * sparire in silenzio.
 */
/**
 * Saldo aggregato di una valuta estera, con tasso di cambio e controvalore nella valuta base.
 */
data class ForeignCurrencyHolding(
    val currency: String,
    /** Totale in centesimi della valuta nativa (es. USD cents). */
    val nativeTotal: Long,
    /** Tasso di cambio utilizzato verso la valuta base. */
    val rateToBase: Double?,
    /** Controvalore convertito in centesimi della valuta base (es. EUR cents). */
    val convertedBaseTotal: Long?,
    /** Elenco dei conti che compongono questa valuta. */
    val accounts: List<AccountView> = emptyList(),
)

/**
 * L'elenco completo dei conti divisi per sezione, con i totali di oggi.
 *
 * I due totali sommano tutti i conti convertiti nella valuta base tramite tassi di cambio.
 * Le valute estere sono elencate in dettaglio in [foreignHoldings].
 */
data class AccountsOverview(
    val active: List<AccountGroup>,
    val closed: List<AccountView>,
    val exhausted: List<AccountView>,
    val baseCurrency: String,
    val liquidity: Long,
    val netWorth: Long,
    /** Conti in valuta diversa da quella base non convertibili per mancanza di tasso. */
    val outsideBaseCurrency: List<AccountView> = emptyList(),
    /** Quelli che partono ancora da zero perche' il saldo iniziale non e' deciso. */
    val needingOpeningBalance: List<AccountView> = emptyList(),
    /** Saldi aggregati per ciascuna valuta estera posseduta con controvalore in valuta base. */
    val foreignHoldings: List<ForeignCurrencyHolding> = emptyList(),
) {
    val all: List<AccountView> get() = active.flatMap { it.accounts } + closed + exhausted
    val isEmpty: Boolean get() = all.isEmpty()
}

/**
 * Quanto si aveva alla fine di un certo mese.
 *
 * Due numeri e non uno perche' rispondono a due domande diverse: la liquidita'
 * e' quello che si poteva spendere quel giorno, il patrimonio anche quello che
 * era fermo da qualche parte. Vedere le due linee insieme dice, per esempio,
 * che il patrimonio cresce mentre la liquidita' scende - cioe' che si sta
 * mettendo via, non che si sta finendo i soldi.
 */
data class PatrimonioPunto(
    val fine: LocalDate,
    val liquidity: Long,
    val netWorth: Long,
)

/**
 * Il saldo da mostrare in home per i conti che si stanno guardando.
 *
 * Con nessun conto scelto - cioe' "tutti" - contano solo quelli marcati come
 * parte della liquidita': e' la scelta fatta nelle impostazioni, dove si decide
 * che i contanti e le prepagate entrano nel totale e gli investimenti no.
 * Scegliendo esplicitamente un conto invece si vuole il suo saldo, quella
 * spunta o no: l'hai chiesto tu, e nasconderlo sarebbe solo confondente.
 */
data class SelectedBalance(
    val total: Long,
    val currency: String,
    /** Quanti conti stanno dentro al totale. */
    val accounts: Int,
    /** Quanti sono stati lasciati fuori perche' non contano nel saldo. */
    val excluded: Int,
    /** Conti scelti in una valuta che non e' quella base, quindi non sommati. */
    val notConverted: List<AccountView>,
) {
    val isFiltered: Boolean get() = excluded > 0
}

/** I campi di un conto che si compilano in un modulo. */
data class AccountDraft(
    val id: String? = null,
    val name: String,
    val typeId: String,
    val currency: String = "EUR",
    /**
     * Nullo significa "come dice il tipo di conto". Non e' un dettaglio: un
     * buono negoziante non e' denaro spendibile, e un `true` messo li' per
     * comodita' lo farebbe entrare nella liquidita' senza che nessuno lo abbia
     * mai chiesto.
     */
    val countsLiquidity: Boolean? = null,
    val countsNetWorth: Boolean? = null,
    /** Soglia di avviso saldo basso, in centesimi. Nullo = avviso spento. */
    val lowBalanceAlert: Long? = null,
    val color: String? = null,
    val icon: String? = null,
    val notes: String? = null,
) {
    fun problems(): List<String> = buildList {
        if (name.isBlank()) add("Il conto deve avere un nome.")
        if (typeId.isBlank()) add("Manca il tipo di conto.")
        if (currency.length != 3) add("Codice valuta non valido: $currency")
        if (lowBalanceAlert != null && lowBalanceAlert < 0) {
            add("La soglia di avviso non può essere negativa.")
        }
    }
}

/**
 * I tre modi concordati per dichiarare da dove parte un conto.
 *
 * Esistono perche' rispondono a tre situazioni diverse e tutte reali: il conto
 * nuovo di cui si sa il saldo di apertura, quello vecchio di cui si sa solo
 * quanto c'e' adesso, e quello che al momento non si ha voglia di sistemare.
 */
sealed interface OpeningBalance {

    /** Il saldo iniziale e la sua data, dichiarati cosi' come sono. */
    data class Declared(val amount: Long, val date: LocalDate) : OpeningBalance

    /**
     * Si dichiara quanto c'e' oggi e il saldo iniziale lo ricava l'app
     * percorrendo lo storico all'indietro: iniziale = dichiarato meno la somma
     * dei movimenti.
     */
    data class FromCurrent(val balanceToday: Long) : OpeningBalance

    /** Non si decide adesso: il conto resta a zero e segnato da sistemare. */
    data object Undecided : OpeningBalance
}

/** Come rispondono "posso spenderli adesso" e "sono miei" per un tipo di conto. */
data class AccountDefaults(val liquidity: Boolean, val netWorth: Boolean)

/** Le spunte del modulo, con quelle non decise riempite dal tipo. */
private fun AccountDraft.resolve(fromType: AccountDefaults) = AccountDefaults(
    liquidity = countsLiquidity ?: fromType.liquidity,
    netWorth = countsNetWorth ?: fromType.netWorth,
)

sealed interface AccountResult {
    data class Saved(val id: String) : AccountResult

    /** Il modulo non e' completo: le frasi sono gia' pronte da mostrare. */
    data class Invalid(val problems: List<String>) : AccountResult
}

/** Cosa e' successo al riconteggio. */
sealed interface AdjustmentResult {
    data class Recorded(val txnId: String, val difference: Long) : AdjustmentResult

    /** Il conto tornava gia': non si scrive un movimento da zero euro. */
    data object AlreadyMatching : AdjustmentResult

    data class Invalid(val problems: List<String>) : AdjustmentResult
}

/**
 * I conti: elenco, saldi, saldo iniziale, archiviazione, chiusura e rettifiche.
 *
 * Il saldo di un conto non e' un campo ma il risultato di `v_account_balance`:
 * saldo iniziale piu' tutte le righe vive, senza guardare le date. E' per
 * questo che il saldo iniziale va datato prima del primo movimento, e che
 * dichiarare quanto c'e' oggi basta a ricavarlo con una sottrazione.
 */
class AccountService(
    private val db: MyBudgetDb,
    private val ledgerId: String,
    private val now: () -> Long = ::oraDiSistema,
    private val today: () -> LocalDate = ::oggi,
    private val exchangeRates: it.mybudget.core.currency.ExchangeRateService? = null,
) {

    private val transactions by lazy { TransactionService(db, ledgerId, now) }

    // Anche senza il servizio che scarica, i saldi si convertono con i tassi
    // gia' in cache: prima export, avvisi e budget sommavano i dollari come euro.
    private val tassi = exchangeRates?.cache ?: it.mybudget.core.currency.TassiInCache(db)

    // ------------------------------------------------------------------ letture

    fun types(): List<Account_type> {
        val list = db.accountQueries.selectAllAccountTypes(ledgerId).executeAsList()
        if (list.isEmpty()) {
            val owner = db.ledgerQueries.selectLedgers().executeAsList().firstOrNull { it.id == ledgerId }?.owner_uid
            if (owner == it.mybudget.core.setup.LedgerService.UNCLAIMED) {
                it.mybudget.core.setup.Bootstrap(db).ensureAccountTypes(ledgerId, now())
                return db.accountQueries.selectAllAccountTypes(ledgerId).executeAsList()
            }
        }
        return list
    }

    fun currencies() = db.currencyQueries.selectActiveCurrencies().executeAsList()

    fun baseCurrency(): String =
        db.ledgerQueries.selectLedgers().executeAsList()
            .firstOrNull { it.id == ledgerId }?.base_currency ?: "EUR"

    fun view(id: String): AccountView? {
        val conto = db.accountQueries.selectAccountById(id).executeAsOneOrNull() ?: return null
        if (conto.deleted_at != null) return null
        val tipi = types().associateBy { it.id }
        val righe = db.accountQueries.sumLinesOfAccount(id).executeAsOne()
        return conto.toView(
            typeName = tipi[conto.type_id]?.name.orEmpty(),
            balance = conto.opening_balance + righe.total,
            movements = righe.movements.toInt(),
            firstMovement = righe.firstDate?.let { LocalDate.fromEpochDays(it.toInt()) },
        )
    }

    /**
     * Conti attivi con saldi attualizzati in tempo reale per i form
     * di inserimento/modifica e per la selezione del conto.
     */
    fun activeAccountViews(): List<AccountView> {
        val tipi = types().associate { it.id to it.name }
        val saldi = db.viewsQueries.accountBalance(ledgerId).executeAsList()
            .associate { it.account_id to it.balance }
        return db.accountQueries.selectActiveAccounts(ledgerId).executeAsList().map { conto ->
            conto.toView(
                typeName = tipi[conto.type_id].orEmpty(),
                balance = saldi[conto.id] ?: conto.opening_balance,
                movements = 0,
                firstMovement = null,
            )
        }
    }

    fun activeAccountGroups(): List<AccountGroup> {
        val tipi = types()
        val nomiTipo = tipi.associate { it.id to it.name }
        val ordineTipi = tipi.map { it.id }
        val conti = activeAccountViews()
        return conti
            .groupBy { it.typeId }
            .map { (typeId, dentro) -> AccountGroup(typeId, nomiTipo[typeId].orEmpty(), dentro) }
            .sortedBy { ordineTipi.indexOf(it.typeId).takeIf { i -> i >= 0 } ?: Int.MAX_VALUE }
    }

    /**
     * Tutti i conti divisi nelle tre sezioni, con gli attivi raggruppati per
     * tipo. Bastano quattro query per l'intero elenco: chiederne una per conto
     * si sentirebbe gia' con i venti conti veri.
     */
    fun overview(): AccountsOverview {
        val base = baseCurrency()
        val dataOggi = today()
        val tipi = types()
        val nomiTipo = tipi.associate { it.id to it.name }
        val saldi = db.viewsQueries.accountBalance(ledgerId).executeAsList()
            .associate { it.account_id to it.balance }
        val righe = db.accountQueries.linesByAccount(ledgerId).executeAsList()
            .associateBy { it.accountId }

        val conti = db.accountQueries.selectAllAccounts(ledgerId).executeAsList().map { conto ->
            conto.toView(
                typeName = nomiTipo[conto.type_id].orEmpty(),
                balance = saldi[conto.id] ?: conto.opening_balance,
                movements = righe[conto.id]?.movements?.toInt() ?: 0,
                firstMovement = righe[conto.id]?.firstDate?.let { LocalDate.fromEpochDays(it.toInt()) },
            )
        }

        val attivi = conti.filter { it.section == AccountSection.ACTIVE }
        val ordineTipi = tipi.map { it.id }

        fun saldoInBase(conto: AccountView): Long? = inBase(conto.balance, conto.currency, base, dataOggi)

        val nonChiusi = conti.filter { !it.closed }
        val convertiti = nonChiusi.mapNotNull { conto ->
            val conv = saldoInBase(conto)
            if (conv != null) conto to conv else null
        }
        val nonConvertiti = nonChiusi.filter { it.currency != base && saldoInBase(it) == null }

        val esteri = nonChiusi.filter { it.currency != base }
        val foreignHoldings = esteri.groupBy { it.currency }.map { (curr, contiValuta) ->
            val totaleNativo = contiValuta.sumOf { it.balance }
            val tasso = tassi.cached(dataOggi, curr, base)
            val convertito = inBase(totaleNativo, curr, base, dataOggi)
            ForeignCurrencyHolding(
                currency = curr,
                nativeTotal = totaleNativo,
                rateToBase = tasso,
                convertedBaseTotal = convertito,
                accounts = contiValuta,
            )
        }

        return AccountsOverview(
            active = attivi
                .groupBy { it.typeId }
                .map { (typeId, dentro) ->
                    AccountGroup(typeId, nomiTipo[typeId].orEmpty(), dentro)
                }
                .sortedBy { ordineTipi.indexOf(it.typeId).takeIf { i -> i >= 0 } ?: Int.MAX_VALUE },
            closed = conti.filter { it.section == AccountSection.CLOSED },
            exhausted = conti.filter { it.section == AccountSection.EXHAUSTED },
            baseCurrency = base,
            liquidity = convertiti.filter { it.first.countsLiquidity }.sumOf { it.second },
            netWorth = convertiti.filter { it.first.countsNetWorth }.sumOf { it.second },
            outsideBaseCurrency = nonConvertiti,
            foreignHoldings = foreignHoldings,
            needingOpeningBalance = conti.filter { it.needsOpeningBalance && !it.closed },
        )
    }

    /**
     * Liquidita' e patrimonio netto alla fine di ognuno degli ultimi [mesi]
     * mesi, il piu' vecchio per primo.
     *
     * Il saldo di un conto a una certa data e' il suo saldo iniziale piu' le
     * righe fino a quel giorno - e zero prima che il conto esistesse, cioe'
     * prima della data del saldo iniziale: un conto aperto nel 2024 non deve
     * comparire nel 2022 con dentro i soldi di oggi.
     *
     * **I conti chiusi ci sono**, mentre nei due totali di oggi non ci sono.
     * Non e' una svista: chiudendo un conto i soldi si spostano altrove con un
     * giroconto, e lasciando fuori il conto chiuso resterebbe fuori anche la
     * sua riga negativa - il grafico direbbe che quei soldi non esistevano
     * prima e sono comparsi dal nulla il giorno del trasferimento. L'unico
     * caso in cui l'ultimo punto non coincide con il numero grande e' un conto
     * chiuso con ancora dentro un residuo, che e' esattamente il residuo che i
     * totali di oggi scelgono di ignorare.
     *
     * Una query sola e il conto si fa qui: chiedere dodici volte "quanto avevo
     * a fine mese" vorrebbe dire dodici scansioni dello stesso storico.
     */
    fun andamento(fino: LocalDate, mesi: Int = 12): List<PatrimonioPunto> {
        if (mesi <= 0) return emptyList()
        val base = baseCurrency()

        val conti = db.accountQueries.selectAllAccounts(ledgerId).executeAsList()
        if (conti.isEmpty()) return emptyList()

        val righe = db.txnQueries.allLines(ledgerId).executeAsList()
            .groupBy({ it.accountId }, { it.txnDate to it.amount })

        val tappe = fineMesi(fino, mesi)

        return tappe.map { fine ->
            val giorno = fine.toEpochDays()
            var liquidi = 0L
            var patrimonio = 0L

            conti.forEach { conto ->
                if (conto.opening_date > giorno) return@forEach
                val saldo = conto.opening_balance +
                    righe[conto.id].orEmpty().filter { it.first <= giorno }.sumOf { it.second }
                val saldoConvertito = inBase(saldo, conto.currency, base, fine)
                if (saldoConvertito != null) {
                    if (conto.counts_liquidity == 1L) liquidi += saldoConvertito
                    if (conto.counts_net_worth == 1L) patrimonio += saldoConvertito
                }
            }

            PatrimonioPunto(fine, liquidi, patrimonio)
        }
    }

    /**
     * Come [andamento], ma prima scarica i tassi di fine mese che mancano: un
     * dispositivo che non li ha mai visti userebbe un tasso di un'altra data e
     * disegnerebbe un grafico diverso da quello dell'altro.
     */
    suspend fun andamentoConTassi(fino: LocalDate, mesi: Int = 12): List<PatrimonioPunto> {
        val base = baseCurrency()
        val esteri = db.accountQueries.selectAllAccounts(ledgerId).executeAsList()
            .map { it.currency }.filter { it != base }.toSet()
        if (esteri.isNotEmpty()) exchangeRates?.assicura(fineMesi(fino, mesi), esteri, base)
        return andamento(fino, mesi)
    }

    /** Le fini di mese da guardare, dalla piu' vecchia alla piu' recente: l'ultima e' quella del mese di [fino]. */
    private fun fineMesi(fino: LocalDate, mesi: Int): List<LocalDate> = (mesi - 1 downTo 0).map { indietro ->
        val primo = LocalDate(fino.year, fino.monthNumber(), 1).plus(DatePeriod(months = -indietro))
        primo.plus(DatePeriod(months = 1)).minusDays(1)
    }

    /**
     * Un saldo nella valuta del registro al tasso di [data]. Nullo se il
     * tasso non e' noto: meglio un conto fuori dal totale, e segnalato, che
     * sommato come se fosse in euro.
     */
    private fun inBase(importo: Long, valuta: String, base: String, data: LocalDate): Long? =
        tassi.converti(importo, valuta, base, data)

    /**
     * Il saldo dei conti che si stanno guardando in home.
     *
     * @param selection vuoto significa "tutti", ed e' l'unico caso in cui la
     *   spunta della liquidita' decide chi entra nel totale.
     */
    fun balanceFor(selection: Set<String> = emptySet()): SelectedBalance {
        val elenco = overview()
        val vivi = elenco.all.filter { !it.closed }
        val scelti = if (selection.isEmpty()) vivi else vivi.filter { it.id in selection }

        val dentro = if (selection.isEmpty()) scelti.filter { it.countsLiquidity } else scelti
        val base = elenco.baseCurrency
        val dataOggi = today()

        fun saldoInBase(conto: AccountView): Long? = inBase(conto.balance, conto.currency, base, dataOggi)

        val convertiti = dentro.mapNotNull { conto ->
            val conv = saldoInBase(conto)
            if (conv != null) conto to conv else null
        }
        val nonConvertiti = dentro.filter { it.currency != base && saldoInBase(it) == null }

        return SelectedBalance(
            total = convertiti.sumOf { it.second },
            currency = base,
            accounts = convertiti.size,
            excluded = scelti.size - dentro.size,
            notConverted = nonConvertiti,
        )
    }

    /** Chi entra e chi no nel saldo della home, per la schermata impostazioni. */
    fun setCountsInBalance(id: String, counts: Boolean) {
        val conto = db.accountQueries.selectAccountById(id).executeAsOneOrNull() ?: return
        db.accountQueries.updateAccount(
            name = conto.name,
            typeId = conto.type_id,
            currency = conto.currency,
            countsLiquidity = if (counts) 1L else 0L,
            countsNetWorth = conto.counts_net_worth,
            lowBalanceAlert = conto.low_balance_alert,
            color = conto.color,
            icon = conto.icon,
            notes = conto.notes,
            updatedAt = now(),
            id = id,
        )
    }

    /**
     * Le due spunte precompilate dal tipo scelto. Restano modificabili conto per
     * conto: "posso spenderli adesso" e "sono miei" sono due domande diverse, e
     * il tipo sa solo rispondere per il caso normale.
     */
    fun defaultsFor(typeId: String): AccountDefaults {
        val tipo = types().firstOrNull { it.id == typeId }
            ?: return AccountDefaults(liquidity = true, netWorth = true)
        return AccountDefaults(
            liquidity = tipo.default_liquid == 1L,
            netWorth = tipo.default_net_worth == 1L,
        )
    }

    // ------------------------------------------------------------------ scritture

    /** Crea un conto nuovo con il punto di partenza scelto. */
    fun create(draft: AccountDraft, opening: OpeningBalance = OpeningBalance.Undecided): AccountResult {
        val problemi = draft.problems().toMutableList()
        if (types().none { it.id == draft.typeId }) problemi += "Il tipo di conto non esiste."
        if (problemi.isNotEmpty()) return AccountResult.Invalid(problemi)

        val istante = now()
        val id = Ids.new()
        val spunte = draft.resolve(defaultsFor(draft.typeId))
        val inCoda = db.accountQueries.selectAllAccounts(ledgerId).executeAsList()
            .maxOfOrNull { it.sort_order }?.plus(1) ?: 0L

        db.accountQueries.insertAccount(
            Account(
                id = id,
                ledger_id = ledgerId,
                name = draft.name.trim(),
                type_id = draft.typeId,
                currency = draft.currency,
                opening_balance = 0,
                opening_date = today().toEpochDays().toLong(),
                needs_opening_balance = 1,
                counts_liquidity = spunte.liquidity.toDb(),
                counts_net_worth = spunte.netWorth.toDb(),
                archived = 0,
                archived_at = null,
                closed = 0,
                closed_at = null,
                low_balance_alert = draft.lowBalanceAlert,
                color = draft.color,
                icon = draft.icon,
                notes = draft.notes?.ifBlank { null },
                sort_order = inCoda,
                cached_balance = 0,
                cached_at = null,
                updated_at = istante,
                deleted_at = null,
                modified_by = null,
            )
        )

        // Il conto esiste comunque anche se il saldo iniziale viene rifiutato:
        // e' un dato in piu' da sistemare, non un motivo per buttare via il resto.
        return when (val esito = setOpening(id, opening)) {
            is AccountResult.Invalid -> esito
            else -> AccountResult.Saved(id)
        }
    }

    /** Salva i campi del modulo. Il saldo iniziale ha una strada sua. */
    fun update(draft: AccountDraft): AccountResult {
        val id = draft.id ?: return AccountResult.Invalid(listOf("Manca il conto da modificare."))
        val problemi = draft.problems().toMutableList()
        if (db.accountQueries.selectAccountById(id).executeAsOneOrNull() == null) {
            problemi += "Il conto non esiste piu'."
        }
        if (types().none { it.id == draft.typeId }) problemi += "Il tipo di conto non esiste."
        if (problemi.isNotEmpty()) return AccountResult.Invalid(problemi)

        val spunte = draft.resolve(defaultsFor(draft.typeId))
        db.accountQueries.updateAccount(
            name = draft.name.trim(),
            typeId = draft.typeId,
            currency = draft.currency,
            countsLiquidity = spunte.liquidity.toDb(),
            countsNetWorth = spunte.netWorth.toDb(),
            lowBalanceAlert = draft.lowBalanceAlert,
            color = draft.color,
            icon = draft.icon,
            notes = draft.notes?.ifBlank { null },
            updatedAt = now(),
            id = id,
        )
        return AccountResult.Saved(id)
    }

    /**
     * Dichiara da dove parte il conto, in uno dei tre modi.
     *
     * Una data successiva a un movimento gia' registrato viene rifiutata invece
     * che accettata e corretta a mano: il saldo mostrato conterebbe due volte
     * tutto quello che sta in mezzo, e nessuno se ne accorgerebbe.
     */
    fun setOpening(id: String, opening: OpeningBalance): AccountResult {
        if (opening is OpeningBalance.Undecided) return AccountResult.Saved(id)

        db.accountQueries.selectAccountById(id).executeAsOneOrNull()
            ?: return AccountResult.Invalid(listOf("Il conto non esiste più."))

        val righe = db.accountQueries.sumLinesOfAccount(id).executeAsOne()
        val primoMovimento = righe.firstDate

        val importo: Long
        val data: LocalDate
        when (opening) {
            is OpeningBalance.Declared -> {
                if (primoMovimento != null && opening.date.toEpochDays() > primoMovimento) {
                    val primo = LocalDate.fromEpochDays(primoMovimento.toInt())
                    return AccountResult.Invalid(
                        listOf(
                            "Il primo movimento del conto e' del ${primo.italiana()}: " +
                                "il saldo iniziale deve essere datato prima."
                        )
                    )
                }
                importo = opening.amount
                data = opening.date
            }

            is OpeningBalance.FromCurrent -> {
                importo = opening.balanceToday - righe.total
                // Il giorno prima del primo movimento: cosi' la data racconta
                // qualcosa di vero invece di essere un segnaposto.
                data = primoMovimento
                    ?.let { LocalDate.fromEpochDays(it.toInt() - 1) }
                    ?: today()
            }

            OpeningBalance.Undecided -> return AccountResult.Saved(id)
        }

        db.accountQueries.setOpeningBalance(
            openingBalance = importo,
            openingDate = data.toEpochDays().toLong(),
            updatedAt = now(),
            id = id,
        )
        return AccountResult.Saved(id)
    }

    /** Fuori dalle liste di inserimento, ma il saldo continua a contare. */
    fun setArchived(id: String, archived: Boolean) {
        val istante = now()
        db.accountQueries.setAccountArchived(
            archived = archived.toDb(),
            archivedAt = if (archived) istante else null,
            updatedAt = istante,
            id = id,
        )
    }

    /**
     * L'ordine dei conti dentro una sezione, come li ha disposti chi trascina.
     *
     * Riceve la sezione intera e non "questo va li'": rinumerarla tutta e'
     * l'unico modo perche' il risultato sia esattamente quello che si vede a
     * schermo, senza dipendere da come erano numerati prima. Sono cinque o sei
     * righe per sezione, e succede solo quando qualcuno trascina.
     *
     * I conti di sezioni diverse non si mescolano: l'ordine conta solo fra pari,
     * e i numeri si ripetono da una sezione all'altra senza dare fastidio.
     */
    fun reorder(orderedIds: List<String>) {
        if (orderedIds.size < 2) return
        val istante = now()
        db.transaction {
            orderedIds.forEachIndexed { posizione, id ->
                db.accountQueries.setAccountSortOrder(posizione.toLong(), istante, id)
            }
        }
    }

    /** Conto chiuso: esce anche dalla liquidita' e dal patrimonio. Reversibile. */
    fun setClosed(id: String, closed: Boolean) {
        val istante = now()
        db.accountQueries.setAccountClosed(
            closed = closed.toDb(),
            closedAt = if (closed) istante else null,
            updatedAt = istante,
            id = id,
        )
    }

    /**
     * "Ho contato, ci sono X euro."
     *
     * Scrive la differenza come movimento di rettifica sulla categoria di
     * sistema, invece di correggere il saldo iniziale: i soldi non erano
     * sbagliati all'inizio, sono spariti per strada, e lo storico deve dirlo.
     */
    fun adjustCash(accountId: String, counted: Long, date: LocalDate = today()): AdjustmentResult {
        val conto = db.accountQueries.selectAccountById(accountId).executeAsOneOrNull()
            ?: return AdjustmentResult.Invalid(listOf("Il conto non esiste più."))

        val righe = db.accountQueries.sumLinesOfAccount(accountId).executeAsOne()
        val differenza = counted - (conto.opening_balance + righe.total)
        if (differenza == 0L) return AdjustmentResult.AlreadyMatching

        val esito = transactions.save(
            TransactionDraft(
                kind = TxnKind.ADJUSTMENT,
                date = date,
                note = "Rettifica di cassa",
                lines = listOf(
                    LineDraft(
                        accountId = accountId,
                        categoryId = DefaultCategories.cashAdjustmentId(ledgerId),
                        amount = differenza,
                        currency = conto.currency,
                    )
                ),
            )
        )
        return when (esito) {
            is SaveResult.Saved -> AdjustmentResult.Recorded(esito.id, differenza)
            is SaveResult.Invalid -> AdjustmentResult.Invalid(esito.problems)
        }
    }

    // ------------------------------------------------------------------ pezzi

    private fun Account.toView(
        typeName: String,
        balance: Long,
        movements: Int,
        firstMovement: LocalDate?,
    ) = AccountView(
        id = id,
        name = name,
        typeId = type_id,
        typeName = typeName,
        currency = currency,
        balance = balance,
        openingBalance = opening_balance,
        openingDate = LocalDate.fromEpochDays(opening_date.toInt()),
        needsOpeningBalance = needs_opening_balance == 1L,
        countsLiquidity = counts_liquidity == 1L,
        countsNetWorth = counts_net_worth == 1L,
        archived = archived == 1L,
        closed = closed == 1L,
        lowBalanceAlert = low_balance_alert,
        color = color,
        icon = icon,
        notes = notes,
        movements = movements,
        firstMovement = firstMovement,
    )

    private fun Boolean.toDb(): Long = if (this) 1L else 0L
}

/** Un importo di questo conto, scritto come lo si legge. */
fun AccountView.formatted(amount: Long): String = "${Money(amount, currency).format()} $currency"

private fun LocalDate.italiana(): String {
    val mesi = listOf(
        "gennaio", "febbraio", "marzo", "aprile", "maggio", "giugno",
        "luglio", "agosto", "settembre", "ottobre", "novembre", "dicembre",
    )
    return "$day ${mesi[month.ordinal]} $year"
}
