package it.mybudget.core.category

import it.mybudget.core.Ids
import it.mybudget.core.oraDiSistema
import it.mybudget.core.db.Category
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.db.Tag
import it.mybudget.core.model.CategoryKind
import it.mybudget.core.setup.DefaultCategories

/** Una categoria con quello che l'interfaccia deve saperne. */
data class CategoryNode(
    val id: String,
    val name: String,
    val kind: CategoryKind,
    val parentId: String?,
    val icon: String?,
    val color: String?,
    val archived: Boolean,
    val sortOrder: Long,
    /** Quante righe di movimento la usano, comprese quelle delle figlie. */
    val movements: Int,
    val children: List<CategoryNode> = emptyList(),
) {
    val isFamily: Boolean get() = parentId == null

    /** Quante righe usano proprio questa e non le sue figlie. */
    val ownMovements: Int get() = movements - children.sumOf { it.movements }

    fun asDraft() = CategoryDraft(
        id = id, name = name, kind = kind, parentId = parentId, icon = icon, color = color,
    )
}

/** Un tag con quanto viene usato. */
data class TagNode(
    val id: String,
    val name: String,
    val color: String?,
    val archived: Boolean,
    val movements: Int,
)

/** I campi di una categoria che si compilano in un modulo. */
data class CategoryDraft(
    val id: String? = null,
    val name: String,
    val kind: CategoryKind,
    /** Nullo = famiglia di primo livello. */
    val parentId: String? = null,
    val icon: String? = null,
    val color: String? = null,
) {
    fun problems(): List<String> = buildList {
        if (name.isBlank()) add("La categoria deve avere un nome.")
        if (id != null && id == parentId) add("Una categoria non può stare dentro se stessa.")
    }
}

data class TagDraft(
    val id: String? = null,
    val name: String,
    val color: String? = null,
) {
    fun problems(): List<String> = buildList {
        if (name.isBlank()) add("Il tag deve avere un nome.")
    }
}

sealed interface CategoryResult {
    data class Saved(val id: String) : CategoryResult
    data class Invalid(val problems: List<String>) : CategoryResult
}

/**
 * L'albero delle categorie e l'elenco dei tag.
 *
 * Una categoria usata non si cancella, si archivia: i movimenti che la usano
 * restano dove sono, e una spesa del 2021 rimasta senza categoria sarebbe un
 * buco nello storico che nessuno sa piu' ricostruire. Quelle che non ha mai
 * usato nessuno invece si cancellano: non c'e' niente da lasciare orfano.
 *
 * L'albero e' fermo a due livelli per scelta, non per pigrizia: tre livelli
 * rendono ambiguo dove mettere una spesa e trasformano ogni riepilogo in una
 * domanda su quale livello sommare.
 */
class CategoryService(
    private val db: MyBudgetDb,
    private val ledgerId: String,
    private val now: () -> Long = ::oraDiSistema,
) {

    // ------------------------------------------------------------------ letture

    /**
     * L'albero di un genere, in ordine alfabetico: famiglie e figlie dentro.
     *
     * L'ordine non si sceglie piu'. Con settanta categorie ricordarsi dove si
     * era messa "Farmacia" e' piu' faticoso che leggere la F, e un ordine
     * disposto a mano invecchia male perche' ogni categoria nuova finisce in
     * fondo. `sort_order` resta a database - non si buttano via dati - ma non
     * decide piu' niente.
     *
     * @param includeArchived quando falso restano fuori le archiviate, che e'
     *   cio' che serve ai selettori: si archivia proprio per non vederle piu'
     *   mentre si inserisce.
     */
    fun tree(kind: CategoryKind, includeArchived: Boolean = true): List<CategoryNode> {
        val tutte = db.categoryQueries.selectAllCategories(ledgerId).executeAsList()
            .filter { it.kind == kind.code }
        val usi = db.categoryQueries.usageByCategory(ledgerId).executeAsList()
            .associate { it.categoryId to it.movements.toInt() }

        val figliePerPadre = tutte.filter { it.parent_id != null }.groupBy { it.parent_id!! }

        return tutte.filter { it.parent_id == null }
            .filter { includeArchived || it.archived == 0L }
            .sortedBy { it.name.lowercase() }
            .map { famiglia ->
                val figlie = figliePerPadre[famiglia.id].orEmpty()
                    .filter { includeArchived || it.archived == 0L }
                    .sortedBy { it.name.lowercase() }
                    .map { it.toNode(usi[it.id] ?: 0) }
                famiglia.toNode(
                    // Il numero di una famiglia comprende le sue figlie: e' come
                    // lo si legge nel riepilogo della home.
                    movements = (usi[famiglia.id] ?: 0) + figlie.sumOf { it.movements },
                    children = figlie,
                )
            }
    }

    fun node(id: String): CategoryNode? {
        val riga = db.categoryQueries.selectCategoryById(id).executeAsOneOrNull() ?: return null
        if (riga.deleted_at != null) return null
        val usi = db.categoryQueries.usageByCategory(ledgerId).executeAsList()
            .associate { it.categoryId to it.movements.toInt() }
        return riga.toNode(usi[id] ?: 0)
    }

    fun tags(includeArchived: Boolean = true): List<TagNode> {
        val usi = db.categoryQueries.usageByTag(ledgerId).executeAsList()
            .associate { it.tagId to it.movements.toInt() }
        return db.categoryQueries.selectEveryTag(ledgerId).executeAsList()
            .filter { includeArchived || it.archived == 0L }
            // Alfabetico senza guardare le maiuscole: "Amazon" e "amazon" sono
            // la stessa lettera, e separarli metterebbe meta' elenco in cima.
            .sortedWith(compareBy({ it.archived }, { it.name.lowercase() }))
            .map {
                TagNode(
                    id = it.id, name = it.name, color = it.color,
                    archived = it.archived == 1L, movements = usi[it.id] ?: 0,
                )
            }
    }

    // ------------------------------------------------------------ categorie

    fun createCategory(draft: CategoryDraft): CategoryResult {
        val problemi = draft.problems().toMutableList()
        problemi += problemiDiParentela(draft, figlieDi = emptyList())
        if (problemi.isNotEmpty()) return CategoryResult.Invalid(problemi)

        val id = Ids.new()
        val istante = now()
        val fratelli = db.categoryQueries.selectAllCategories(ledgerId).executeAsList()
            .filter { it.parent_id == draft.parentId && it.kind == draft.kind.code }

        db.categoryQueries.insertCategory(
            Category(
                id = id,
                ledger_id = ledgerId,
                parent_id = draft.parentId,
                name = draft.name.trim(),
                kind = draft.kind.code,
                icon = draft.icon,
                color = draft.color,
                archived = 0,
                sort_order = (fratelli.maxOfOrNull { it.sort_order } ?: -1L) + 1,
                updated_at = istante,
                deleted_at = null,
                modified_by = null,
            )
        )
        return CategoryResult.Saved(id)
    }

    /** Rinomina, cambia colore e icona, e sposta fra le famiglie. */
    fun updateCategory(draft: CategoryDraft): CategoryResult {
        val id = draft.id ?: return CategoryResult.Invalid(listOf("Manca la categoria da modificare."))
        val esistente = db.categoryQueries.selectCategoryById(id).executeAsOneOrNull()
            ?: return CategoryResult.Invalid(listOf("La categoria non esiste più."))

        val figlie = db.categoryQueries.selectChildCategories(ledgerId, id).executeAsList()
        val problemi = draft.problems().toMutableList()
        problemi += problemiDiParentela(draft, figlie)
        if (problemi.isNotEmpty()) return CategoryResult.Invalid(problemi)

        // Cambiando famiglia si finisce in coda alla nuova, non in mezzo agli
        // altri in una posizione che non significa niente.
        val cambiaFamiglia = esistente.parent_id != draft.parentId
        db.transaction {
            db.categoryQueries.updateCategory(
                name = draft.name.trim(),
                parentId = draft.parentId,
                icon = draft.icon,
                color = draft.color,
                updatedAt = now(),
                id = id,
            )
            if (cambiaFamiglia) {
                val fratelli = db.categoryQueries.selectAllCategories(ledgerId).executeAsList()
                    .filter { it.parent_id == draft.parentId && it.id != id }
                db.categoryQueries.setCategorySortOrder(
                    sortOrder = (fratelli.maxOfOrNull { it.sort_order } ?: -1L) + 1,
                    updatedAt = now(),
                    id = id,
                )
            }
        }
        return CategoryResult.Saved(id)
    }

    /**
     * Archivia o riattiva. Archiviando una famiglia se ne archiviano anche le
     * figlie: lasciarle in giro senza il loro contenitore le renderebbe
     * irraggiungibili nel selettore, che le mostra solo sotto la famiglia.
     */
    fun setCategoryArchived(id: String, archived: Boolean) {
        val istante = now()
        db.transaction {
            db.categoryQueries.setCategoryArchived(if (archived) 1L else 0L, istante, id)
            db.categoryQueries.selectChildCategories(ledgerId, id).executeAsList().forEach {
                db.categoryQueries.setCategoryArchived(if (archived) 1L else 0L, istante, it.id)
            }
        }
    }

    /**
     * Cancella una categoria che non ha mai usato nessuno.
     *
     * L'archiviazione resta la regola per quelle usate: i movimenti che le
     * usano restano dove sono, e una spesa del 2021 rimasta senza categoria
     * sarebbe un buco nello storico. Ma una categoria con zero movimenti non ha
     * niente da lasciare orfano, e tenerla archiviata sporca l'elenco e basta.
     *
     * Una famiglia se ne va con le sue figlie, ma solo se sono vuote anche
     * loro: cancellare la madre lasciando in giro delle figlie usate le
     * renderebbe irraggiungibili senza cancellarle davvero. Il conteggio si
     * rifa' qui invece di chiederlo a [node], che di una famiglia riporta i
     * soli movimenti suoi e direbbe zero anche quando le figlie sono piene.
     *
     * Cancellazione **logica**: la riga resta con la data. E' l'unico modo
     * perche' la sparizione arrivi anche all'altro dispositivo, invece di
     * vedersi rimandare indietro la categoria alla prima sincronizzazione.
     */
    fun deleteCategory(id: String): CategoryResult {
        val riga = db.categoryQueries.selectCategoryById(id).executeAsOneOrNull()
            ?.takeIf { it.deleted_at == null }
            ?: return CategoryResult.Invalid(listOf("La categoria non esiste più."))

        val figlie = db.categoryQueries.selectChildCategories(ledgerId, id).executeAsList()

        // Le categorie di sistema stanno dentro "Altro", quindi non basta
        // guardare quella che si sta cancellando: portandosi via la famiglia si
        // porterebbe via anche la rettifica di cassa.
        val sistema = DefaultCategories.systemIds(ledgerId)
        val intoccabile = (figlie.map { it.id } + id).firstOrNull { it in sistema }
        if (intoccabile != null) {
            val nome =
                if (intoccabile == id) riga.name
                else figlie.first { it.id == intoccabile }.name
            return CategoryResult.Invalid(
                listOf("“$nome” serve all'app: si può archiviare, non cancellare.")
            )
        }

        val usi = db.categoryQueries.usageByCategory(ledgerId).executeAsList()
            .associate { it.categoryId to it.movements.toInt() }
        val proprie = usi[id] ?: 0
        val delleFiglie = figlie.sumOf { usi[it.id] ?: 0 }

        if (proprie + delleFiglie > 0) {
            return CategoryResult.Invalid(
                listOf(
                    if (proprie == 0)
                        "Le sottocategorie di “${riga.name}” sono usate da $delleFiglie " +
                            "movimenti: si può archiviare, non cancellare."
                    else
                        "“${riga.name}” è usata da ${proprie + delleFiglie} movimenti: " +
                            "si può archiviare, non cancellare."
                )
            )
        }

        val istante = now()
        db.transaction {
            figlie.forEach { db.categoryQueries.softDeleteCategory(istante, it.id) }
            db.categoryQueries.softDeleteCategory(istante, id)
        }
        return CategoryResult.Saved(id)
    }

    /**
     * Sposta delle righe di movimento su un'altra categoria.
     *
     * Lavora sulle righe e non sulle transazioni: una spesa divisa ha righe in
     * categorie diverse, e trascinarle tutte insieme rovinerebbe proprio i casi
     * per cui lo split esiste.
     *
     * @return quante righe sono state spostate.
     */
    fun recategorise(lineIds: Set<String>, categoryId: String): Int {
        if (lineIds.isEmpty()) return 0
        val istante = now()
        // Il movimento si alza da solo (trigger su txn_line): e' quello che la
        // sincronizzazione guarda per sapere che va rispedito.
        db.categoryQueries.recategoriseLines(categoryId, istante, lineIds.toList())
        return lineIds.size
    }

    // ------------------------------------------------------------------ tag

    fun createTag(draft: TagDraft): CategoryResult {
        val problemi = draft.problems().toMutableList()
        if (tags().any { it.name.equalsIgnoringCase(draft.name) }) {
            problemi += "C'è già un tag che si chiama così."
        }
        if (problemi.isNotEmpty()) return CategoryResult.Invalid(problemi)

        val id = Ids.new()
        val istante = now()
        db.categoryQueries.insertTag(
            Tag(
                id = id, ledger_id = ledgerId, name = draft.name.trim(), color = draft.color,
                archived = 0, updated_at = istante, deleted_at = null, modified_by = null,
            )
        )
        return CategoryResult.Saved(id)
    }

    fun updateTag(draft: TagDraft): CategoryResult {
        val id = draft.id ?: return CategoryResult.Invalid(listOf("Manca il tag da modificare."))
        val problemi = draft.problems().toMutableList()
        if (db.categoryQueries.selectTagById(id).executeAsOneOrNull() == null) {
            problemi += "Il tag non esiste più."
        }
        if (tags().any { it.id != id && it.name.equalsIgnoringCase(draft.name) }) {
            problemi += "C'è già un tag che si chiama così."
        }
        if (problemi.isNotEmpty()) return CategoryResult.Invalid(problemi)

        db.categoryQueries.updateTag(draft.name.trim(), draft.color, now(), id)
        return CategoryResult.Saved(id)
    }

    fun setTagArchived(id: String, archived: Boolean) {
        db.categoryQueries.setTagArchived(if (archived) 1L else 0L, now(), id)
    }

    // ------------------------------------------------------------------ pezzi

    /**
     * Cosa impedisce a una categoria di stare dove si vorrebbe metterla.
     *
     * Le regole sono tre e servono tutte a tenere l'albero a due livelli e i due
     * generi separati: "Rimborsi" fra le uscite e "Rimborso" fra le entrate sono
     * e restano due cose diverse.
     */
    private fun problemiDiParentela(
        draft: CategoryDraft,
        figlieDi: List<Category>,
    ): List<String> = buildList {
        val padreId = draft.parentId ?: return@buildList
        val padre = db.categoryQueries.selectCategoryById(padreId).executeAsOneOrNull()

        when {
            padre == null -> add("La famiglia scelta non esiste più.")

            padre.parent_id != null ->
                add("Le categorie stanno su due livelli: “${padre.name}” è già dentro un'altra.")

            padre.kind != draft.kind.code ->
                add("Una categoria di uscita non può stare fra le entrate, né viceversa.")

            figlieDi.isNotEmpty() ->
                add(
                    "“${draft.name}” contiene ${figlieDi.size} " +
                        (if (figlieDi.size == 1) "categoria" else "categorie") +
                        ": spostarla dentro un'altra farebbe tre livelli."
                )
        }
    }

    private fun Category.toNode(movements: Int, children: List<CategoryNode> = emptyList()) =
        CategoryNode(
            id = id,
            name = name,
            kind = CategoryKind.from(kind),
            parentId = parent_id,
            icon = icon,
            color = color,
            archived = archived == 1L,
            sortOrder = sort_order,
            movements = movements,
            children = children,
        )

    private fun String.equalsIgnoringCase(other: String) =
        trim().lowercase() == other.trim().lowercase()
}
