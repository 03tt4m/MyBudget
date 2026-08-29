package it.mybudget.core.bridge

import it.mybudget.core.account.AccountDraft
import it.mybudget.core.account.AccountResult
import it.mybudget.core.account.AccountService
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.experimental.ExperimentalNativeApi

/** I tipi di conto del registro (Contanti, Conto corrente, …): id e nome, per il selettore. */
@OptIn(ExperimentalForeignApi::class, ExperimentalNativeApi::class)
@CName("mb_account_types_json")
fun mbAccountTypesJson(): CPointer<ByteVar> {
    val tipi = AccountService(Bridge.db, Bridge.ledgerId).types()
    val json = tipi.joinToString(",", "[", "]") { t ->
        """{"id":${jsonStringa(t.id)},"name":${jsonStringa(t.name)}}"""
    }
    return json.toNativeCString()
}

/**
 * Crea un conto nuovo. JSON in entrata:
 * `{"name":"…","typeId":"…","currency":"…"}`. Il saldo iniziale resta da
 * decidere - `needsOpeningBalance` restera' vero, esattamente come un conto
 * creato dall'app Compose senza compilare quel passaggio - e si puo'
 * impostare da li' finche' questa schermata non lo copre anche lei.
 *
 * @return l'id del conto creato, o una stringa che comincia per "errore:".
 */
@OptIn(ExperimentalForeignApi::class, ExperimentalNativeApi::class)
@CName("mb_save_account_json")
fun mbSaveAccountJson(jsonUtf8: CPointer<ByteVar>): CPointer<ByteVar> {
    val campi = Json.parseToJsonElement(jsonUtf8.leggiStringa()).jsonObject
    val draft = AccountDraft(
        name = campi.getValue("name").jsonPrimitive.content,
        typeId = campi.getValue("typeId").jsonPrimitive.content,
        currency = campi.getValue("currency").jsonPrimitive.content,
    )
    return when (val esito = AccountService(Bridge.db, Bridge.ledgerId).create(draft)) {
        is AccountResult.Saved -> esito.id.toNativeCString()
        is AccountResult.Invalid -> "errore:${esito.problems.joinToString("; ")}".toNativeCString()
    }
}
