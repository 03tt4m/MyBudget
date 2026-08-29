package it.mybudget.core.bridge

import it.mybudget.core.account.AccountService
import it.mybudget.core.currency.ExchangeRateService
import it.mybudget.core.home.DateRange
import it.mybudget.core.home.HomeRepository
import it.mybudget.core.model.TxnKind
import it.mybudget.core.net.createHttpClient
import it.mybudget.core.txn.LineDraft
import it.mybudget.core.txn.SaveResult
import it.mybudget.core.txn.TransactionDraft
import it.mybudget.core.txn.TransactionService
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlin.experimental.ExperimentalNativeApi

/**
 * I movimenti fra due date (comprese), gia' rimessi insieme per transazione -
 * uno split o un giroconto restano una riga sola, come li mostra gia' la
 * home delle due app esistenti.
 */
@OptIn(ExperimentalForeignApi::class, ExperimentalNativeApi::class)
@CName("mb_transactions_json")
fun mbTransactionsJson(daEpochDay: Long, aEpochDay: Long): CPointer<ByteVar> {
    val intervallo = DateRange(
        LocalDate.fromEpochDays(daEpochDay.toInt()),
        LocalDate.fromEpochDays(aEpochDay.toInt()),
    )
    val righe = HomeRepository(Bridge.db, Bridge.ledgerId).transactions(intervallo, includeTransfers = true)
    val json = righe.joinToString(",", "[", "]") { r ->
        """{"txnId":${jsonStringa(r.txnId)},"date":${r.date},"note":${jsonStringaONull(r.note)},""" +
            """"accountId":${jsonStringa(r.accountId)},"accountName":${jsonStringa(r.accountName)},""" +
            """"categoryId":${jsonStringaONull(r.categoryId)},"categoryName":${jsonStringaONull(r.categoryName)},""" +
            """"amount":${r.amount},"currency":${jsonStringa(r.currency)},"kind":${jsonStringa(r.kind.code)}}"""
    }
    return json.toNativeCString()
}

/**
 * Salva una spesa o un'entrata a riga singola: niente split, niente valuta
 * diversa da quella del conto - la stessa semplificazione con cui e' nata
 * questa prima schermata di modifica. Il JSON in entrata:
 * `{"kind":"expense"|"income","dateEpochDay":N,"accountId":"…","categoryId":"…","amountMinor":N,"note":"…"}`
 *
 * @return l'id della transazione salvata, o una stringa che comincia per
 *   "errore:" seguita dal motivo.
 */
@OptIn(ExperimentalForeignApi::class, ExperimentalNativeApi::class)
@CName("mb_save_expense_income_json")
fun mbSaveExpenseIncomeJson(jsonUtf8: CPointer<ByteVar>): CPointer<ByteVar> {
    val campi = Json.parseToJsonElement(jsonUtf8.leggiStringa()).jsonObject
    val tipo = when (campi.getValue("kind").jsonPrimitive.content) {
        "income" -> TxnKind.INCOME
        else -> TxnKind.EXPENSE
    }
    val data = LocalDate.fromEpochDays(campi.getValue("dateEpochDay").jsonPrimitive.long.toInt())
    val accountId = campi.getValue("accountId").jsonPrimitive.content
    val categoryId = campi.getValue("categoryId").jsonPrimitive.content
    val importo = campi.getValue("amountMinor").jsonPrimitive.long
    val nota = campi["note"]?.jsonPrimitive?.content

    val conto = AccountService(Bridge.db, Bridge.ledgerId).overview().active
        .flatMap { it.accounts }.firstOrNull { it.id == accountId }
        ?: return "errore:conto non trovato".toNativeCString()

    val valutaBase = AccountService(Bridge.db, Bridge.ledgerId).baseCurrency()
    val importoConSegno = if (tipo == TxnKind.INCOME) importo else -importo
    val base = convertitoInBase(data, importoConSegno, conto.currency, valutaBase)

    val draft = TransactionDraft(
        kind = tipo,
        date = data,
        note = nota.orEmpty(),
        lines = listOf(
            LineDraft(
                accountId = accountId,
                categoryId = categoryId,
                amount = importoConSegno,
                currency = conto.currency,
                amountBase = base,
            )
        ),
    )
    return when (val esito = TransactionService(Bridge.db, Bridge.ledgerId).save(draft)) {
        is SaveResult.Saved -> esito.id.toNativeCString()
        is SaveResult.Invalid -> "errore:${esito.problems.joinToString("; ")}".toNativeCString()
    }
}

/**
 * Salva un giroconto fra due conti. JSON in entrata:
 * `{"dateEpochDay":N,"fromAccountId":"…","toAccountId":"…","amountMinor":N,"note":"…"}`
 *
 * L'importo e' quello che esce dal primo conto; se il conto di arrivo ha una
 * valuta diversa, viene convertito con l'ultimo tasso gia' visto (nessuna
 * richiesta di rete da qui) - se manca anche quello, arriva uguale, come fa
 * gia' la griglia di Windows nello stesso caso.
 */
@OptIn(ExperimentalForeignApi::class, ExperimentalNativeApi::class)
@CName("mb_save_transfer_json")
fun mbSaveTransferJson(jsonUtf8: CPointer<ByteVar>): CPointer<ByteVar> {
    val campi = Json.parseToJsonElement(jsonUtf8.leggiStringa()).jsonObject
    val data = LocalDate.fromEpochDays(campi.getValue("dateEpochDay").jsonPrimitive.long.toInt())
    val origineId = campi.getValue("fromAccountId").jsonPrimitive.content
    val destinazioneId = campi.getValue("toAccountId").jsonPrimitive.content
    val importo = campi.getValue("amountMinor").jsonPrimitive.long
    val nota = campi["note"]?.jsonPrimitive?.content

    if (origineId == destinazioneId) return "errore:i due conti devono essere diversi".toNativeCString()

    val conti = AccountService(Bridge.db, Bridge.ledgerId).overview().active.flatMap { it.accounts }
    val origine = conti.firstOrNull { it.id == origineId } ?: return "errore:conto di partenza non trovato".toNativeCString()
    val destinazione = conti.firstOrNull { it.id == destinazioneId } ?: return "errore:conto di arrivo non trovato".toNativeCString()

    val valutaBase = AccountService(Bridge.db, Bridge.ledgerId).baseCurrency()
    val baseOrigine = convertitoInBase(data, importo, origine.currency, valutaBase)
    val importoArrivo = if (destinazione.currency == origine.currency) importo
    else ExchangeRateService(Bridge.db, createHttpClient()).cached(data, origine.currency, destinazione.currency)
        ?.let { ExchangeRateService(Bridge.db, createHttpClient()).convert(importo, it, origine.currency, destinazione.currency) }
        ?: importo

    val draft = TransactionDraft(
        kind = TxnKind.TRANSFER,
        date = data,
        note = nota.orEmpty(),
        lines = listOf(
            LineDraft(origineId, null, amount = -importo, currency = origine.currency, amountBase = -baseOrigine),
            LineDraft(destinazioneId, null, amount = importoArrivo, currency = destinazione.currency, amountBase = baseOrigine),
        ),
    )
    return when (val esito = TransactionService(Bridge.db, Bridge.ledgerId).save(draft)) {
        is SaveResult.Saved -> esito.id.toNativeCString()
        is SaveResult.Invalid -> "errore:${esito.problems.joinToString("; ")}".toNativeCString()
    }
}

/** Cancella una transazione (cancellazione logica, come su Android e Windows). */
@OptIn(ExperimentalForeignApi::class, ExperimentalNativeApi::class)
@CName("mb_delete_transaction")
fun mbDeleteTransaction(idUtf8: CPointer<ByteVar>) {
    TransactionService(Bridge.db, Bridge.ledgerId).delete(idUtf8.leggiStringa())
}

/**
 * L'importo, in valuta base, senza chiedere niente alla rete: usa un tasso
 * gia' visto se c'e', altrimenti lo lascia cosi' com'e'. Va bene per una
 * spesa in valuta locale scritta al momento - se il tasso di oggi non e'
 * ancora in cache, la correzione si fa piu' tardi riaprendo il movimento
 * nell'editor completo, che quello un tasso lo scarica.
 */
@OptIn(ExperimentalForeignApi::class)
private fun convertitoInBase(data: LocalDate, importo: Long, valuta: String, valutaBase: String): Long {
    if (valuta == valutaBase) return importo
    val tassi = ExchangeRateService(Bridge.db, createHttpClient())
    val tasso = tassi.cached(data, valuta, valutaBase) ?: return importo
    return tassi.convert(importo, tasso, valuta, valutaBase)
}
