package it.mybudget.core.bridge

import it.mybudget.core.category.CategoryNode
import it.mybudget.core.category.CategoryService
import it.mybudget.core.model.CategoryKind
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlin.experimental.ExperimentalNativeApi

/**
 * Le categorie di un tipo (uscita o entrata), appiattite: ogni figlia porta
 * con se' l'id della famiglia in `parentId`, cosi' la UI puo' scegliere se
 * mostrarle in due livelli o in uno solo senza che il core debba saperlo.
 */
@OptIn(ExperimentalForeignApi::class, ExperimentalNativeApi::class)
@CName("mb_categories_json")
fun mbCategoriesJson(kindUtf8: CPointer<ByteVar>): CPointer<ByteVar> {
    val kind = CategoryKind.from(kindUtf8.leggiStringa())
    val albero = CategoryService(Bridge.db, Bridge.ledgerId).tree(kind, includeArchived = false)

    fun CategoryNode.appiattita(): List<CategoryNode> = listOf(this) + children
    val piatte = albero.flatMap { it.appiattita() }

    val json = piatte.joinToString(",", "[", "]") { c ->
        """{"id":${jsonStringa(c.id)},"name":${jsonStringa(c.name)},""" +
            """"parentId":${jsonStringaONull(c.parentId)},"icon":${jsonStringaONull(c.icon)},""" +
            """"color":${jsonStringaONull(c.color)}}"""
    }
    return json.toNativeCString()
}
