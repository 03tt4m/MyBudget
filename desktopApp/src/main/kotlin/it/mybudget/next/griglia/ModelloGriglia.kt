package it.mybudget.next.griglia

import it.mybudget.ui.*

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import it.mybudget.core.account.AccountView
import it.mybudget.core.category.CategoryNode
import it.mybudget.core.category.TagNode
import it.mybudget.core.claim.ClaimView
import it.mybudget.core.currency.ExchangeRateService
import it.mybudget.core.home.TxnRow
import it.mybudget.core.model.ClaimStatus
import it.mybudget.core.model.Money
import it.mybudget.core.model.TxnKind
import it.mybudget.core.txn.LineDraft
import it.mybudget.core.txn.TransactionDraft
import it.mybudget.core.txn.valutaEspressione
import it.mybudget.ui.dataDigitata
import it.mybudget.ui.leggiData
import kotlinx.datetime.LocalDate

/** Le colonne della griglia. Le opzionali si possono nascondere. */
enum class Colonna(val etichetta: String, val larghezzaIniziale: Dp, val opzionale: Boolean = false) {
    DATA("Data", 110.dp),
    TIPO("Tipo", 90.dp),
    CONTO("Conto", 170.dp),
    CATEGORIA("Categoria / Arrivo", 190.dp),
    VALUTA("Valuta", 90.dp, opzionale = true),
    IMPORTO("Importo", 130.dp),
    RIMBORSO("Rimborso", 150.dp, opzionale = true),
    NOTA("Nota", 260.dp),
    TAG("Tag", 160.dp, opzionale = true),
}

/**
 * Una riga della griglia, come testo: quello che si vede e si digita, non
 * quello che sta a database. Il passaggio da una all'altro sta in [aDraft] e
 * [aRiga].
 */
data class RigaGriglia(
    /** Chiave per la lista: l'id del movimento, o quella della riga nuova. */
    val chiave: String,
    val id: String?,
    val data: LocalDate,
    val dataTesto: String = dataDigitata(data),
    val tipo: TxnKind,
    val contoId: String?,
    val contoArrivoId: String?,
    val categoriaId: String?,
    val valuta: String,
    val importoTesto: String,
    val nota: String,
    val tagIds: Set<String>,
    /** Quante voci ha a database: più di una vuol dire "divisa", sola lettura qui. */
    val voci: Int,
    /** Gli id delle righe a database, per la ricategorizzazione in blocco. */
    val lineIds: List<String> = emptyList(),
    val rimborsoPersonaId: String? = null,
    val rimborsoTesto: String = "",
) {
    /** Sola lettura: un giroconto già scritto, o un movimento diviso in più voci. */
    val soloLettura: Boolean get() = id != null && (voci > 1 || tipo == TxnKind.TRANSFER)

    val dataEffettiva: LocalDate get() = if (dataTesto.isNotBlank()) leggiData(dataTesto) ?: data else data

    fun importo(decimali: Int): Long? = valutaEspressione(importoTesto, valuta, decimali)

    /** Completa abbastanza da poter essere scritta. */
    fun pronta(decimali: Int): Boolean {
        val imp = importo(decimali) ?: return false
        if (imp <= 0 || contoId.isNullOrBlank()) return false
        if (dataTesto.isNotBlank() && leggiData(dataTesto) == null) return false
        return when (tipo) {
            TxnKind.TRANSFER -> !contoArrivoId.isNullOrBlank() && contoArrivoId != contoId
            else -> !categoriaId.isNullOrBlank()
        }
    }

    fun prontaPerIncolla(decimali: Int): Boolean = tipo != TxnKind.TRANSFER && pronta(decimali)

    /**
     * Le conversioni che servirebbero e per cui non c'è un tasso: con un
     * problema qui la riga non si salva. Prima l'importo finiva nel conto
     * estero com'era stato scritto, cento euro diventati cento dollari.
     */
    fun tassiMancanti(tassi: ExchangeRateService?, conti: List<AccountView>): List<String> {
        val d = dataEffettiva
        return listOfNotNull(contoId, contoArrivoId.takeIf { tipo == TxnKind.TRANSFER })
            .mapNotNull { id -> conti.firstOrNull { it.id == id }?.currency }
            .filter { it != valuta && tassi?.cached(d, valuta, it) == null }
            .distinct()
            .map { "Manca il tasso di cambio $valuta/$it: collegati a internet una volta, o usa l'editor completo." }
    }

    /**
     * Il movimento pronto per il database. I tassi sono quelli già in cache:
     * la griglia non va in rete a ogni riga, e se manca un tasso l'importo
     * base resta quello della valuta.
     */
    fun aDraft(valutaBase: String, tassi: ExchangeRateService?, decimali: (String) -> Int, conti: List<AccountView>): TransactionDraft {
        val d = dataEffettiva
        val imp = importo(decimali(valuta)) ?: 0L
        val base = if (valuta == valutaBase) imp
        else tassi?.cached(d, valuta, valutaBase)?.let { tassi.convert(imp, it, valuta, valutaBase) }

        fun rigaPerConto(accountId: String, categoryId: String?, segno: Int): LineDraft {
            val valutaConto = conti.firstOrNull { it.id == accountId }?.currency ?: valuta
            val importoConto = if (valuta == valutaConto) imp
            else tassi?.cached(d, valuta, valutaConto)?.let { tassi.convert(imp, it, valuta, valutaConto) } ?: imp
            return LineDraft(
                accountId, categoryId,
                amount = segno * importoConto, currency = valutaConto, amountBase = base?.let { segno * it },
                enteredAmount = if (valutaConto == valuta) null else segno * imp,
                enteredCurrency = if (valutaConto == valuta) null else valuta,
            )
        }

        val righe = when (tipo) {
            TxnKind.TRANSFER -> listOf(rigaPerConto(contoId.orEmpty(), null, -1), rigaPerConto(contoArrivoId.orEmpty(), null, 1))
            TxnKind.INCOME -> listOf(rigaPerConto(contoId.orEmpty(), categoriaId, 1))
            else -> listOf(rigaPerConto(contoId.orEmpty(), categoriaId, -1))
        }
        return TransactionDraft(id = id, kind = tipo, date = d, note = nota, lines = righe, tagIds = tagIds)
    }

    companion object {
        const val CHIAVE_NUOVA = "nuova"

        fun vuota(oggi: LocalDate, valutaBase: String) = RigaGriglia(
            chiave = CHIAVE_NUOVA, id = null, data = oggi, dataTesto = "", tipo = TxnKind.EXPENSE,
            contoId = null, contoArrivoId = null, categoriaId = null, valuta = valutaBase,
            importoTesto = "", nota = "", tagIds = emptySet(), voci = 0,
        )
    }
}

/** Un movimento letto dalla fotografia, come riga della griglia. */
fun TxnRow.aRiga(decimali: Int, credito: ClaimView?, saldati: List<ClaimView>): RigaGriglia {
    val d = LocalDate.fromEpochDays(date.toInt())
    val (personaId, infoTesto) = when {
        credito != null -> credito.personId to when (credito.status) {
            ClaimStatus.SETTLED -> "✓ ${credito.personName} (saldato)"
            ClaimStatus.PARTIAL -> "⏳ ${credito.personName} (parziale)"
            ClaimStatus.WAIVED -> "✕ ${credito.personName} (rinunciato)"
            else -> "${credito.personName} (atteso)"
        }
        saldati.isNotEmpty() -> null to "Rimborso da ${saldati.joinToString(", ") { it.personName }}"
        else -> null to ""
    }
    return RigaGriglia(
        chiave = txnId, id = txnId, data = d, dataTesto = dataDigitata(d), tipo = kind,
        contoId = accountId.ifBlank { null }, contoArrivoId = null, categoriaId = categoryId,
        valuta = currency, importoTesto = Money(kotlin.math.abs(amount), currency).format(decimali),
        nota = note.orEmpty(), tagIds = tags.map { it.id }.toSet(), voci = voci, lineIds = lineIds,
        rimborsoPersonaId = personaId, rimborsoTesto = infoTesto,
    )
}

/** Cosa si può annullare con Ctrl+Z: l'ultima operazione, una sola. */
sealed interface ComandoGriglia {
    data class Creato(val txnId: String) : ComandoGriglia
    data class Modificato(val precedente: TransactionDraft) : ComandoGriglia
    data class Eliminati(val precedenti: List<TransactionDraft>) : ComandoGriglia
    data class Incollati(val ids: List<String>) : ComandoGriglia
}

fun etichettaTipo(tipo: TxnKind): String = when (tipo) {
    TxnKind.EXPENSE -> "Uscita"
    TxnKind.INCOME -> "Entrata"
    TxnKind.TRANSFER -> "Giroconto"
    else -> "Rettifica"
}

fun trovaCategoria(albero: List<CategoryNode>, id: String?): CategoryNode? {
    if (id == null) return null
    albero.forEach { f -> if (f.id == id) return f; f.children.forEach { if (it.id == id) return it } }
    return null
}

/** Il testo di una cella: serve a filtrare e a ordinare, oltre che a mostrare. */
fun testoColonna(
    riga: RigaGriglia, colonna: Colonna, conti: List<AccountView>,
    categorie: List<CategoryNode>, tag: List<TagNode>,
): String = when (colonna) {
    Colonna.DATA -> riga.dataTesto.ifBlank { dataDigitata(riga.data) }
    Colonna.TIPO -> etichettaTipo(riga.tipo)
    Colonna.CONTO -> conti.firstOrNull { it.id == riga.contoId }?.name.orEmpty()
    Colonna.CATEGORIA ->
        if (riga.tipo == TxnKind.TRANSFER) conti.firstOrNull { it.id == riga.contoArrivoId }?.name.orEmpty()
        else trovaCategoria(categorie, riga.categoriaId)?.name.orEmpty()
    Colonna.VALUTA -> riga.valuta
    Colonna.IMPORTO -> riga.importoTesto
    Colonna.RIMBORSO -> riga.rimborsoTesto
    Colonna.NOTA -> riga.nota
    Colonna.TAG -> tag.filter { it.id in riga.tagIds }.joinToString(", ") { it.name }
}

/**
 * Legge del testo copiato da Excel (colonne separate da tabulazione):
 * Data, Tipo (U/E), Conto, Categoria, Importo, Nota. I nomi di conto e
 * categoria si cercano senza badare alle maiuscole; quello che non si trova
 * resta vuoto e la riga non risulta pronta. I giroconti non si incollano: servono
 * due conti e la colonna è una sola.
 */
fun analizzaIncollato(
    testo: String,
    conti: List<AccountView>,
    categorie: List<CategoryNode>,
    valutaBase: String,
    oggi: LocalDate,
): List<RigaGriglia> {
    if (testo.isBlank()) return emptyList()
    val tutteLeCategorie = categorie.flatMap { listOf(it) + it.children }
    return testo.split("\r\n", "\n").map { it.split("\t") }
        .filter { it.isNotEmpty() && it.any { c -> c.isNotBlank() } }
        .filterNot { it.firstOrNull()?.let { primo -> leggiData(primo) == null && primo.equals("data", true) } == true }
        .mapIndexed { i, celle ->
            val data = celle.getOrNull(0)?.let { leggiData(it) } ?: oggi
            val tipo = when (celle.getOrNull(1)?.trim()?.uppercase()?.firstOrNull()) {
                'E' -> TxnKind.INCOME
                'G' -> TxnKind.TRANSFER
                else -> TxnKind.EXPENSE
            }
            val conto = conti.firstOrNull { it.name.equals(celle.getOrNull(2)?.trim().orEmpty(), ignoreCase = true) }
            val categoria = tutteLeCategorie.firstOrNull { it.name.equals(celle.getOrNull(3)?.trim().orEmpty(), ignoreCase = true) }
            RigaGriglia(
                chiave = "incolla_$i", id = null, data = data, tipo = tipo, contoId = conto?.id, contoArrivoId = null,
                categoriaId = categoria?.id, valuta = conto?.currency ?: valutaBase,
                importoTesto = celle.getOrNull(4)?.trim().orEmpty(), nota = celle.getOrNull(5)?.trim().orEmpty(),
                tagIds = emptySet(), voci = 0,
            )
        }
}
