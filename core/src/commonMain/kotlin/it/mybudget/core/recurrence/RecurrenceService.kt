package it.mybudget.core.recurrence

import it.mybudget.core.Ids
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.db.Recurrence
import it.mybudget.core.model.TxnKind
import it.mybudget.core.txn.LineDraft
import it.mybudget.core.txn.SaveResult
import it.mybudget.core.txn.TransactionDraft
import it.mybudget.core.txn.TransactionService
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Il movimento da scrivere a ogni scadenza.
 *
 * E' un pezzo di transazione e non una transazione: la data la mette la
 * scadenza, e l'importo puo' cambiare - la bolletta non e' mai uguale - quindi
 * quello memorizzato e' l'ultimo o il previsto, non un dato di fatto.
 */
@Serializable
data class RecurrenceTemplate(
    val kind: String = TxnKind.EXPENSE.code,
    val note: String = "",
    val accountId: String = "",
    val categoryId: String? = null,
    /** In centesimi, sempre positivo: il verso lo decide [kind]. */
    val amount: Long = 0,
    val currency: String = "EUR",
) {
    fun toDraft(date: LocalDate): TransactionDraft {
        val tipo = TxnKind.from(kind)
        val segno = if (tipo == TxnKind.INCOME) 1 else -1
        return TransactionDraft(
            kind = tipo,
            date = date,
            note = note,
            lines = listOf(
                LineDraft(
                    accountId = accountId,
                    categoryId = categoryId,
                    amount = segno * amount,
                    currency = currency,
                )
            ),
        )
    }
}

/** Una ricorrenza come si compila in un modulo. */
data class RecurrenceDraft(
    val id: String? = null,
    val name: String,
    val template: RecurrenceTemplate,
    val rule: RecurrenceRule,
    /** Da quando comincia: la prima scadenza si cerca da qui. */
    val startDate: LocalDate,
    val endDate: LocalDate? = null,
    /** Vero: la scrive da sola. Falso: si limita a ricordarlo. */
    val autoCreate: Boolean = false,
    val remindDays: Int = 3,
) {
    fun problems(): List<String> = buildList {
        if (name.isBlank()) add("Il pagamento deve avere un nome.")
        if (template.amount <= 0) add("L'importo deve essere positivo.")
        if (template.accountId.isBlank()) add("Manca il conto da cui esce.")
        if (template.categoryId.isNullOrBlank()) add("Manca la categoria.")
        if (endDate != null && endDate < startDate) {
            add("La fine non può venire prima dell'inizio.")
        }
    }
}

/** Una ricorrenza come la guarda l'interfaccia. */
data class RecurrenceView(
    val id: String,
    val name: String,
    val template: RecurrenceTemplate,
    val rule: RecurrenceRule,
    val nextDate: LocalDate?,
    val lastRunDate: LocalDate?,
    val endDate: LocalDate?,
    val autoCreate: Boolean,
    val remindDays: Int,
    val active: Boolean,
) {
    /** Quanti giorni mancano, negativo se e' gia' passata. */
    fun giorniAllaScadenza(oggi: LocalDate): Long? =
        nextDate?.let { it.toEpochDays() - oggi.toEpochDays() }

    fun scaduta(oggi: LocalDate): Boolean = nextDate != null && nextDate <= oggi
}

sealed interface RecurrenceResult {
    data class Saved(val id: String) : RecurrenceResult
    data class Invalid(val problems: List<String>) : RecurrenceResult
}

/**
 * I pagamenti che tornano: affitto, SIM, abbonamenti.
 *
 * Sono la parte di bilancio che si dimentica piu' facilmente proprio perche' e'
 * sempre uguale: nessuno si ricorda di segnare l'affitto, e a fine mese il
 * conto non torna di seicento euro.
 *
 * Ognuno sceglie fra due comportamenti, e la differenza conta. **Scrivilo da
 * solo** va bene per quello che esce comunque e per l'importo esatto: l'affitto,
 * l'abbonamento. **Ricordamelo** e' per quello che cambia ogni volta - la
 * bolletta - dove un movimento scritto in automatico sarebbe un numero
 * inventato che poi va corretto a mano, e nel frattempo ha gia' sporcato i
 * totali.
 */
class RecurrenceService(
    private val db: MyBudgetDb,
    private val ledgerId: String,
    private val now: () -> Long = System::currentTimeMillis,
) {

    private val transazioni by lazy { TransactionService(db, ledgerId, now) }
    private val json = Json { ignoreUnknownKeys = true }

    fun list(includeInactive: Boolean = true): List<RecurrenceView> =
        db.recurrenceQueries.selectRecurrences(ledgerId).executeAsList()
            .filter { includeInactive || it.active == 1L }
            .map { it.toView() }
            .sortedWith(compareBy({ it.nextDate == null }, { it.nextDate }))

    fun view(id: String): RecurrenceView? =
        db.recurrenceQueries.selectRecurrenceById(id).executeAsOneOrNull()
            ?.takeIf { it.deleted_at == null }
            ?.toView()

    fun save(draft: RecurrenceDraft): RecurrenceResult {
        val problemi = draft.problems()
        if (problemi.isNotEmpty()) return RecurrenceResult.Invalid(problemi)

        val istante = now()
        val prossima = draft.rule.prossima(draft.startDate)
            .takeIf { draft.endDate == null || it <= draft.endDate }

        if (draft.id != null) {
            val esistente = db.recurrenceQueries.selectRecurrenceById(draft.id).executeAsOneOrNull()
                ?: return RecurrenceResult.Invalid(listOf("Il pagamento non esiste più."))
            db.recurrenceQueries.updateRecurrence(
                name = draft.name.trim(),
                templateJson = json.encodeToString(draft.template),
                rule = draft.rule.toRRule(),
                // Cambiando la regola la prossima scadenza si ricalcola, ma da
                // dopo l'ultima volta che e' stata evasa: altrimenti tornerebbe
                // indietro a chiedere di nuovo un pagamento gia' fatto.
                nextDate = prossimaDopoUltimaEvasione(draft, esistente.last_run_date),
                endDate = draft.endDate?.toEpochDays()?.toLong(),
                autoCreate = if (draft.autoCreate) 1L else 0L,
                remindDays = draft.remindDays.toLong(),
                active = esistente.active,
                updatedAt = istante,
                id = draft.id,
            )
            return RecurrenceResult.Saved(draft.id)
        }

        val id = Ids.new()
        db.recurrenceQueries.insertRecurrence(
            Recurrence(
                id = id,
                ledger_id = ledgerId,
                name = draft.name.trim(),
                template_json = json.encodeToString(draft.template),
                rule = draft.rule.toRRule(),
                next_date = prossima?.toEpochDays()?.toLong(),
                last_run_date = null,
                end_date = draft.endDate?.toEpochDays()?.toLong(),
                auto_create = if (draft.autoCreate) 1L else 0L,
                remind_days = draft.remindDays.toLong(),
                active = 1,
                updated_at = istante,
                deleted_at = null,
                modified_by = null,
            )
        )
        return RecurrenceResult.Saved(id)
    }

    fun setActive(id: String, active: Boolean) {
        db.recurrenceQueries.setRecurrenceActive(if (active) 1L else 0L, now(), id)
    }

    /**
     * Cancella la ricorrenza. I movimenti che ha gia' scritto restano dove
     * sono: sono spese avvenute, e toglierle vorrebbe dire cambiare il passato
     * per una decisione sul futuro.
     */
    fun delete(id: String) {
        db.recurrenceQueries.softDeleteRecurrence(now(), id)
    }

    /**
     * Le scadenze da qui a [entro] giorni, comprese quelle gia' passate.
     *
     * Le passate ci sono apposta: una scadenza che non e' stata evasa non
     * sparisce al tramonto, resta li' a chiedere.
     */
    fun upcoming(oggi: LocalDate, entro: Int = 30): List<RecurrenceView> =
        list(includeInactive = false)
            .filter { it.nextDate != null }
            .filter { it.nextDate!!.toEpochDays() - oggi.toEpochDays() <= entro }

    /**
     * Scrive i movimenti delle ricorrenze scadute che li scrivono da sole, e
     * sposta avanti tutte quelle evase.
     *
     * Recupera anche l'arretrato: se l'app resta chiusa tre settimane, una
     * ricorrenza settimanale ha tre scadenze da evadere e vanno scritte tutte
     * e tre, ognuna con la sua data. Saltarle vorrebbe dire un affitto mancante
     * nel mese in cui si era in ferie.
     *
     * @return quanti movimenti sono stati scritti.
     */
    fun runDue(oggi: LocalDate): Int {
        var scritti = 0
        list(includeInactive = false)
            .filter { it.autoCreate && it.nextDate != null }
            .forEach { ricorrenza ->
                var scadenza = ricorrenza.nextDate!!
                var evase = 0
                while (scadenza <= oggi && evase < MASSIMO_ARRETRATO) {
                    if (ricorrenza.endDate != null && scadenza > ricorrenza.endDate) break
                    val esito = transazioni.save(ricorrenza.template.toDraft(scadenza))
                    if (esito is SaveResult.Invalid) break
                    scritti++
                    evase++
                    val successiva = ricorrenza.rule.dopoDi(scadenza)
                    segna(ricorrenza, scadenza, successiva)
                    scadenza = successiva
                }
            }
        return scritti
    }

    /**
     * "L'ho pagato": scrive il movimento di questa scadenza e passa alla
     * prossima. E' la strada di quelle che ricordano soltanto.
     */
    fun confirm(id: String, quando: LocalDate? = null, importo: Long? = null): RecurrenceResult {
        val ricorrenza = view(id)
            ?: return RecurrenceResult.Invalid(listOf("Il pagamento non esiste più."))
        val scadenza = quando ?: ricorrenza.nextDate
            ?: return RecurrenceResult.Invalid(listOf("Questo pagamento non ha una scadenza."))

        val modello =
            if (importo != null && importo > 0) ricorrenza.template.copy(amount = importo)
            else ricorrenza.template

        return when (val esito = transazioni.save(modello.toDraft(scadenza))) {
            is SaveResult.Invalid -> RecurrenceResult.Invalid(esito.problems)
            is SaveResult.Saved -> {
                segna(ricorrenza, scadenza, ricorrenza.rule.dopoDi(scadenza))
                RecurrenceResult.Saved(esito.id)
            }
        }
    }

    /** "Questa volta salta": si passa avanti senza scrivere niente. */
    fun skip(id: String): RecurrenceResult {
        val ricorrenza = view(id)
            ?: return RecurrenceResult.Invalid(listOf("Il pagamento non esiste più."))
        val scadenza = ricorrenza.nextDate
            ?: return RecurrenceResult.Invalid(listOf("Questo pagamento non ha una scadenza."))

        segna(ricorrenza, scadenza, ricorrenza.rule.dopoDi(scadenza))
        return RecurrenceResult.Saved(id)
    }

    // ------------------------------------------------------------------ pezzi

    private fun segna(ricorrenza: RecurrenceView, evasa: LocalDate, successiva: LocalDate) {
        // Finita: si spegne invece di restare a proporre una scadenza che non
        // arrivera' mai.
        val oltreLaFine = ricorrenza.endDate != null && successiva > ricorrenza.endDate
        db.recurrenceQueries.markRecurrenceRun(
            lastRunDate = evasa.toEpochDays().toLong(),
            nextDate = if (oltreLaFine) null else successiva.toEpochDays().toLong(),
            updatedAt = now(),
            id = ricorrenza.id,
        )
        if (oltreLaFine) setActive(ricorrenza.id, false)
    }

    private fun prossimaDopoUltimaEvasione(draft: RecurrenceDraft, ultima: Long?): Long? {
        val da =
            if (ultima == null) draft.startDate
            else LocalDate.fromEpochDays(ultima.toInt()).plus(DatePeriod(days = 1))
        val prossima = draft.rule.prossima(maxOf(da, draft.startDate))
        return prossima.takeIf { draft.endDate == null || it <= draft.endDate }
            ?.toEpochDays()?.toLong()
    }

    private fun Recurrence.toView() = RecurrenceView(
        id = id,
        name = name,
        template = runCatching { json.decodeFromString<RecurrenceTemplate>(template_json) }
            .getOrElse { RecurrenceTemplate() },
        rule = RecurrenceRule.parse(rule),
        nextDate = next_date?.let { LocalDate.fromEpochDays(it.toInt()) },
        lastRunDate = last_run_date?.let { LocalDate.fromEpochDays(it.toInt()) },
        endDate = end_date?.let { LocalDate.fromEpochDays(it.toInt()) },
        autoCreate = auto_create == 1L,
        remindDays = remind_days.toInt(),
        active = active == 1L,
    )

    private companion object {
        /**
         * Quante scadenze arretrate si recuperano in un colpo.
         *
         * Un tetto serve: una ricorrenza giornaliera creata con una data di
         * partenza del 2019 scriverebbe duemila movimenti al primo avvio, e
         * nessuno li vorrebbe.
         */
        const val MASSIMO_ARRETRATO = 60
    }
}
