package it.mybudget.android

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput

/**
 * Trascinare per riordinare dentro una `LazyColumn`.
 *
 * Lavora sulle **chiavi** degli elementi e non sui loro indici: la lista dei
 * conti ha in mezzo intestazioni, avvisi e totali, e un indice non dice se sotto
 * il dito c'e' un conto o il titolo di una sezione. La chiave si': e' l'id del
 * conto, e chi non ne ha uno non e' trascinabile.
 *
 * Chi la usa decide anche se una mossa e' lecita - [onSposta] restituisce false
 * per rifiutarla - cosi' un conto non puo' scavalcare l'intestazione e finire
 * in un'altra sezione, dove l'ordine non vorrebbe dire piu' niente.
 */
class StatoRiordino(
    private val lista: LazyListState,
    private val chiaveValida: (Any?) -> Boolean,
    private val onSposta: (Any, Any) -> Boolean,
    private val onFinito: (Any) -> Unit,
) {
    /** La chiave dell'elemento che si sta trascinando, nulla se fermo. */
    var inMovimento by mutableStateOf<Any?>(null)
        private set

    private var distanza by mutableFloatStateOf(0f)
    private var partenza by mutableStateOf<LazyListItemInfo?>(null)

    private val corrente: LazyListItemInfo?
        get() = inMovimento?.let { chiave ->
            lista.layoutInfo.visibleItemsInfo.firstOrNull { it.key == chiave }
        }

    /**
     * Di quanto disegnare spostato l'elemento sotto il dito.
     *
     * Non e' solo la distanza percorsa: quando l'elenco si riordina sotto le
     * dita, l'elemento salta alla sua nuova posizione, e senza togliere quel
     * salto seguirebbe il dito a scatti.
     */
    fun scostamento(chiave: Any): Float {
        if (chiave != inMovimento) return 0f
        val iniziale = partenza ?: return 0f
        val adesso = corrente ?: return distanza
        return distanza + (iniziale.offset - adesso.offset)
    }

    fun inizia(y: Float) {
        val sotto = lista.layoutInfo.visibleItemsInfo
            .firstOrNull { y.toInt() in it.offset..(it.offset + it.size) }
            ?: return
        if (!chiaveValida(sotto.key)) return
        inMovimento = sotto.key
        partenza = sotto
        distanza = 0f
    }

    fun muovi(dy: Float) {
        val chiave = inMovimento ?: return
        val iniziale = partenza ?: return
        distanza += dy

        val alto = iniziale.offset + distanza
        val basso = alto + iniziale.size
        val adesso = corrente ?: return

        val bersaglio = lista.layoutInfo.visibleItemsInfo
            .asSequence()
            .filter { chiaveValida(it.key) && it.key != chiave }
            .filterNot { it.offset + it.size < alto || it.offset > basso }
            .firstOrNull {
                // Si scavalca solo quando si e' andati oltre il suo bordo
                // opposto: piu' avanti di cosi' l'elenco tremolerebbe a ogni
                // pixel, con le righe che si scambiano avanti e indietro.
                if (alto - adesso.offset > 0) basso > it.offset + it.size else alto < it.offset
            }
            ?: return

        // Non serve aggiornare altro: l'elemento si segue per chiave, e la
        // chiave e' la stessa anche dopo che ha cambiato posto. Del salto si
        // occupa gia' [scostamento], che confronta dov'era con dov'e' adesso.
        onSposta(chiave, bersaglio.key)
    }

    fun ferma() {
        inMovimento?.let(onFinito)
        inMovimento = null
        partenza = null
        distanza = 0f
    }
}

/**
 * @param chiaveValida quali elementi si possono prendere e scavalcare.
 * @param onSposta scambia due elementi; false se la mossa non e' lecita.
 * @param onFinito si e' lasciato: e' il momento di scrivere l'ordine nuovo.
 */
@Composable
fun rememberRiordino(
    lista: LazyListState,
    chiaveValida: (Any?) -> Boolean,
    onSposta: (Any, Any) -> Boolean,
    onFinito: (Any) -> Unit,
): StatoRiordino {
    // Le lambde cambiano a ogni ricomposizione, lo stato del trascinamento no:
    // ricrearlo in mezzo a un movimento lo interromperebbe.
    val valida by rememberUpdatedState(chiaveValida)
    val sposta by rememberUpdatedState(onSposta)
    val finito by rememberUpdatedState(onFinito)
    return remember(lista) {
        StatoRiordino(
            lista = lista,
            chiaveValida = { valida(it) },
            onSposta = { da, a -> sposta(da, a) },
            onFinito = { finito(it) },
        )
    }
}

/**
 * Da mettere sulla `LazyColumn`: tenere premuto prende l'elemento, il dito lo
 * porta dove serve.
 *
 * Dopo la pressione lunga e non subito, perche' lo stesso dito serve anche a
 * scorrere l'elenco, e un elenco che si scompone al primo sfioramento e' peggio
 * di uno che non si riordina.
 */
fun Modifier.trascinaPerRiordinare(stato: StatoRiordino): Modifier = pointerInput(stato) {
    detectDragGesturesAfterLongPress(
        onDragStart = { stato.inizia(it.y) },
        onDrag = { cambio, spostamento ->
            cambio.consume()
            stato.muovi(spostamento.y)
        },
        onDragEnd = { stato.ferma() },
        onDragCancel = { stato.ferma() },
    )
}
