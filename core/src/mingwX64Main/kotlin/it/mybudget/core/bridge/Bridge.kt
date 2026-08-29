package it.mybudget.core.bridge

import it.mybudget.core.account.AccountService
import it.mybudget.core.db.DriverFactory
import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.db.openDatabase
import it.mybudget.core.oraDiSistema
import it.mybudget.core.setup.LedgerService
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.nativeHeap
import kotlinx.cinterop.rawValue
import kotlin.experimental.ExperimentalNativeApi

/**
 * Il confine fra il core Kotlin e la UI in C#: funzioni piatte, in stile C,
 * che e' l'unica cosa che P/Invoke sa chiamare senza fatica.
 *
 * **Perche' JSON e non gli oggetti Kotlin direttamente.** L'esportazione
 * automatica di Kotlin/Native (`binaries.sharedLib`) genera si' un header con
 * dentro tutto il grafo di classi, ma con un ABI a puntatori opachi pensato
 * per essere consumato da altro codice Kotlin/Native - scomodo da un
 * `[LibraryImport]` C#. Ogni funzione qui sotto e' annotata `@CName`: firma
 * piatta, tipi primitivi o stringhe, e chi la chiama non deve sapere niente
 * della forma interna del core.
 *
 * **Uno stato solo, globale.** L'app Windows e' un processo singolo con un
 * database locale solo: non serve un handle per istanza, e complicarlo con un
 * contesto passato avanti e indietro attraverso il confine C non
 * guadagnerebbe niente. Gli altri file `Bridge*.kt` condividono questo stesso
 * [Bridge] oggetto.
 */
@OptIn(ExperimentalForeignApi::class)
internal object Bridge {
    lateinit var db: MyBudgetDb
    lateinit var ledgerId: String
}

/**
 * Apre il database al percorso indicato e prepara il registro. Va chiamata
 * una volta sola, prima di ogni altra funzione di questo file.
 *
 * @return 0 se e' andata bene, altrimenti un codice diverso da zero.
 */
@OptIn(ExperimentalForeignApi::class, ExperimentalNativeApi::class)
@CName("mb_init")
fun mbInit(percorsoUtf8: CPointer<ByteVar>): Int = try {
    val percorso = percorsoUtf8.leggiStringa()
    val db = openDatabase(DriverFactory(), percorso)
    Bridge.db = db
    Bridge.ledgerId = LedgerService(db).currentLedger(oraDiSistema()).id
    0
} catch (e: Exception) {
    1
}

/**
 * Libera una stringa restituita da una delle funzioni qui sotto.
 *
 * Ogni stringa che attraversa il confine e' allocata sull'heap nativo di
 * Kotlin: chi la riceve deve restituirla con questa funzione, e non con
 * `free()` del runtime C - potrebbero non essere lo stesso allocatore.
 */
@OptIn(ExperimentalForeignApi::class, ExperimentalNativeApi::class)
@CName("mb_free_string")
fun mbFreeString(puntatore: CPointer<ByteVar>?) {
    val nonNullo: CPointer<ByteVar> = puntatore ?: return
    nativeHeap.free(nonNullo.rawValue)
}

/**
 * I conti attivi, in un JSON piatto: un elenco di oggetti con id, nome,
 * valuta, saldo (in centesimi) e nome del tipo.
 */
@OptIn(ExperimentalForeignApi::class, ExperimentalNativeApi::class)
@CName("mb_accounts_json")
fun mbAccountsJson(): CPointer<ByteVar> {
    val conti = AccountService(Bridge.db, Bridge.ledgerId).overview().active
        .flatMap { it.accounts }
    val json = conti.joinToString(",", "[", "]") { c ->
        """{"id":${jsonStringa(c.id)},"name":${jsonStringa(c.name)},"typeName":${jsonStringa(c.typeName)},""" +
            """"currency":${jsonStringa(c.currency)},"balance":${c.balance}}"""
    }
    return json.toNativeCString()
}

/** Le valute attive: codice, nome, simbolo, decimali - quello che serve al selettore. */
@OptIn(ExperimentalForeignApi::class, ExperimentalNativeApi::class)
@CName("mb_currencies_json")
fun mbCurrenciesJson(): CPointer<ByteVar> {
    val valute = AccountService(Bridge.db, Bridge.ledgerId).currencies()
    val json = valute.joinToString(",", "[", "]") { v ->
        """{"code":${jsonStringa(v.code)},"name":${jsonStringa(v.name)},""" +
            """"symbol":${jsonStringaONull(v.symbol)},"decimals":${v.decimals}}"""
    }
    return json.toNativeCString()
}

/** La valuta base del registro: quella su cui si sommano i totali del periodo. */
@OptIn(ExperimentalForeignApi::class, ExperimentalNativeApi::class)
@CName("mb_base_currency")
fun mbBaseCurrency(): CPointer<ByteVar> =
    AccountService(Bridge.db, Bridge.ledgerId).baseCurrency().toNativeCString()
