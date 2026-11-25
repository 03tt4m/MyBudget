package it.mybudget.core.category

import it.mybudget.core.db.Category_plan
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.home.DateRange
import it.mybudget.core.model.CategoryKind
import it.mybudget.core.model.TxnKind
import it.mybudget.core.oraDiSistema
import kotlinx.datetime.LocalDate

/**
 * Che tipo di spesa e' una categoria: la domanda dietro "bisogni e desideri".
 * Il codice e' quello che sta a database e su Firestore, e non cambia mai.
 */
enum class TipoSpesa(val code: String, val etichetta: String, val descrizione: String) {
    NECESSARIA("essential", "Necessaria", "Casa, bollette, spesa, salute: quello che non si può tagliare."),
    DISCREZIONALE("discretionary", "Discrezionale", "Ristoranti, svago, acquisti: quello che si sceglie."),
    RISPARMIO("savings", "Risparmio", "Soldi messi da parte o investiti.");

    companion object {
        fun da(code: String?): TipoSpesa? = entries.firstOrNull { it.code == code }
    }
}

/**
 * Un obiettivo con scadenza. Per una categoria di risparmio e' la cifra da
 * raggiungere; per le altre e' il tetto da non superare nell'intervallo.
 */
data class Obiettivo(val importo: Long, val inizio: LocalDate, val scadenza: LocalDate) {
    val intervallo: DateRange get() = DateRange(inizio, scadenza)
}

/** Il piano di una categoria: il tipo e l'obiettivo, entrambi facoltativi. */
data class PianoCategoria(
    val categoryId: String,
    val tipo: TipoSpesa? = null,
    val obiettivo: Obiettivo? = null,
) {
    val vuoto: Boolean get() = tipo == null && obiettivo == null
}

/** A che punto e' un obiettivo, [oggi]. */
data class Avanzamento(
    val obiettivo: Obiettivo,
    /** Quanto e' stato speso (o messo da parte) nell'intervallo, sempre positivo. */
    val fatto: Long,
    val daRaggiungere: Boolean,
    val oggi: LocalDate,
) {
    val frazione: Float get() = if (obiettivo.importo <= 0) 0f else fatto.toFloat() / obiettivo.importo
    val giorniRimasti: Int get() = (obiettivo.scadenza.toEpochDays() - oggi.toEpochDays()).toInt().coerceAtLeast(0)
    val scaduto: Boolean get() = oggi > obiettivo.scadenza

    /** Quanto ci si aspetterebbe a quest'ora andando a ritmo costante. */
    private val atteso: Float get() {
        val totale = (obiettivo.scadenza.toEpochDays() - obiettivo.inizio.toEpochDays() + 1).toFloat()
        val passati = (minOf(oggi, obiettivo.scadenza).toEpochDays() - obiettivo.inizio.toEpochDays() + 1).toFloat()
        return (passati / totale).coerceIn(0f, 1f)
    }

    /** Risparmio: almeno il passo atteso. Tetto: non oltre il passo atteso. */
    val inLinea: Boolean get() = if (daRaggiungere) frazione >= atteso else frazione <= atteso
    val raggiunto: Boolean get() = daRaggiungere && fatto >= obiettivo.importo
    val superato: Boolean get() = !daRaggiungere && fatto > obiettivo.importo
}

/** L'obiettivo di una categoria, con il nome per mostrarlo. */
data class ObiettivoCategoria(val categoryId: String, val nome: String, val avanzamento: Avanzamento)

/**
 * Tipo di spesa e obiettivi delle categorie.
 *
 * Una sottocategoria senza un tipo proprio prende quello della famiglia:
 * classificare "Casa" basta per tutte le sue voci, e chi vuole puo' fare
 * un'eccezione per una sola figlia.
 */
class PianoCategorieService(
    private val db: MyBudgetDb,
    private val ledgerId: String,
    private val now: () -> Long = ::oraDiSistema,
) {

    fun piani(): Map<String, PianoCategoria> =
        db.budgetQueries.selectCategoryPlans(ledgerId).executeAsList().associate { it.id to it.comePiano() }

    fun piano(categoryId: String): PianoCategoria =
        db.budgetQueries.selectCategoryPlan(categoryId).executeAsOneOrNull()
            ?.takeIf { it.deleted_at == null }?.comePiano() ?: PianoCategoria(categoryId)

    /** Problemi che impediscono di salvare, gia' in italiano; vuoto se salvato. */
    fun salva(piano: PianoCategoria): List<String> {
        val o = piano.obiettivo
        if (o != null) {
            if (o.importo <= 0) return listOf("L'obiettivo deve essere maggiore di zero.")
            if (o.scadenza < o.inizio) return listOf("La scadenza viene prima dell'inizio.")
        }
        val categoria = db.categoryQueries.selectCategoryById(piano.categoryId).executeAsOneOrNull()
            ?: return listOf("La categoria non esiste più.")
        val istante = now()
        val esistente = db.budgetQueries.selectCategoryPlan(piano.categoryId).executeAsOneOrNull()
        if (piano.vuoto && esistente == null) return emptyList()
        db.budgetQueries.upsertCategoryPlan(
            Category_plan(
                id = categoria.id,
                ledger_id = ledgerId,
                category_id = categoria.id,
                spend_type = piano.tipo?.code,
                goal_amount = o?.importo,
                goal_start = o?.inizio?.toEpochDays()?.toLong(),
                goal_date = o?.scadenza?.toEpochDays()?.toLong(),
                updated_at = istante,
                // Un piano svuotato si cancella come ogni altra riga: con un tombstone che viaggia.
                deleted_at = if (piano.vuoto) istante else null,
                modified_by = null,
            )
        )
        return emptyList()
    }

    /** Il tipo di ogni categoria, ereditato dalla famiglia quando la figlia non ne ha uno. */
    fun tipiEffettivi(): Map<String, TipoSpesa> {
        val piani = piani()
        val categorie = db.categoryQueries.selectAllCategories(ledgerId).executeAsList()
        return categorie.mapNotNull { c ->
            val tipo = piani[c.id]?.tipo ?: c.parent_id?.let { piani[it]?.tipo }
            tipo?.let { c.id to it }
        }.toMap()
    }

    /**
     * Le uscite dell'intervallo divise per tipo, nella valuta del registro.
     * La chiave nulla raccoglie le categorie non ancora classificate.
     */
    fun ripartizione(range: DateRange): Map<TipoSpesa?, Long> {
        val tipi = tipiEffettivi()
        val diSpesa = db.categoryQueries.selectAllCategories(ledgerId).executeAsList()
            .filter { it.kind == CategoryKind.EXPENSE.code }.map { it.id }.toSet()
        return uscite(range).filter { it.first in diSpesa }
            .groupBy { tipi[it.first] }.mapValues { (_, v) -> v.sumOf { it.second } }
    }

    /** A che punto e' l'obiettivo della categoria; nullo se non ne ha. */
    fun avanzamento(categoryId: String, oggi: LocalDate): Avanzamento? {
        val piano = piano(categoryId)
        val o = piano.obiettivo ?: return null
        val famiglia = setOf(categoryId) + db.categoryQueries.selectAllCategories(ledgerId).executeAsList()
            .filter { it.parent_id == categoryId }.map { it.id }
        val fino = minOf(oggi, o.scadenza)
        val fatto = if (fino < o.inizio) 0L
        else uscite(DateRange(o.inizio, fino)).filter { it.first in famiglia }.sumOf { it.second }
        val tipo = piano.tipo ?: tipiEffettivi()[categoryId]
        return Avanzamento(o, fatto.coerceAtLeast(0), daRaggiungere = tipo == TipoSpesa.RISPARMIO, oggi = oggi)
    }

    /** Gli obiettivi di tutte le categorie che ne hanno uno, in ordine di scadenza. */
    fun obiettivi(oggi: LocalDate): List<ObiettivoCategoria> {
        val nomi = db.categoryQueries.selectAllCategories(ledgerId).executeAsList()
            .associate { it.id to it.name }
        return piani().values.filter { it.obiettivo != null && it.categoryId in nomi }
            .mapNotNull { p -> avanzamento(p.categoryId, oggi)?.let { ObiettivoCategoria(p.categoryId, nomi.getValue(p.categoryId), it) } }
            .sortedBy { it.avanzamento.obiettivo.scadenza }
    }

    /** Le righe in uscita dell'intervallo, giroconti esclusi: (categoria, importo positivo). */
    private fun uscite(range: DateRange): List<Pair<String?, Long>> =
        db.txnQueries.selectTxnsBetween(ledgerId, range.from.toEpochDays().toLong(), range.to.toEpochDays().toLong())
            .executeAsList()
            .filter { it.deleted_at == null && it.kind != TxnKind.TRANSFER.code }
            .flatMap { t -> db.txnQueries.selectLinesOfTxn(t.id).executeAsList() }
            .filter { it.deleted_at == null }
            // Un rimborso nella stessa categoria la riduce: conta il netto, positivo se si e' speso.
            .map { it.category_id to -it.amount_base }

    private fun Category_plan.comePiano() = PianoCategoria(
        categoryId = category_id,
        tipo = TipoSpesa.da(spend_type),
        obiettivo = if (goal_amount != null && goal_start != null && goal_date != null)
            Obiettivo(goal_amount, LocalDate.fromEpochDays(goal_start.toInt()), LocalDate.fromEpochDays(goal_date.toInt()))
        else null,
    )
}
