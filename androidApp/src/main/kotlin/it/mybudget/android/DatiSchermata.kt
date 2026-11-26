package it.mybudget.android

import android.content.Context
import android.content.ContextWrapper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.withContext

/**
 * I dati di una schermata, tenuti da un ViewModel.
 *
 * Si rileggono fuori dal thread principale a ogni scrittura nel database
 * ([versione], gia' rallentata: un giro di sincronizzazione e' una rilettura
 * sola) e a ogni cambio dei [parametri] della schermata (il mese, il filtro...).
 * Il ViewModel vive quanto l'attivita': tornando su una schermata i dati ci
 * sono gia' e si aggiornano dietro, senza l'elenco vuoto per un attimo.
 *
 * Gli editor non lo usano apposta: un giro di sincronizzazione non deve
 * azzerare un movimento a meta'.
 */
abstract class DatiSchermata<P, T>(versione: Flow<Long>, parametri: P, iniziale: T) : ViewModel() {
    private val richiesta = MutableStateFlow(parametri)

    // WhileSubscribed e non Eagerly: il flusso parte al primo collect, quando
    // le proprieta' della sottoclasse (i servizi usati da carica) ci sono gia'.
    @OptIn(ExperimentalCoroutinesApi::class)
    val stato: StateFlow<T> = combine(versione, richiesta) { _, p -> p }
        .transformLatest { p ->
            val subito = withContext(Dispatchers.IO) { carica(p) }
            emit(subito)
            withContext(Dispatchers.IO) { aggiorna(p, subito) }?.let { emit(it) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), iniziale)

    /** Uguali a quelli attuali non fanno rileggere niente. */
    fun parametri(p: P) {
        richiesta.value = p
    }

    protected abstract fun carica(p: P): T

    /**
     * Un secondo passo, dopo che [carica] si e' gia' vista: per cio' che passa
     * dalla rete (i tassi di cambio). Offline la schermata c'e' subito, e non
     * aspetta una rete che non risponde. Nullo se non c'e' niente da aggiungere.
     */
    protected open suspend fun aggiorna(p: P, prima: T): T? = null
}

/** Per le schermate che non hanno parametri. */
abstract class DatiSemplici<T>(versione: Flow<Long>, iniziale: T) :
    DatiSchermata<Unit, T>(versione, Unit, iniziale) {
    final override fun carica(p: Unit): T = carica()
    protected abstract fun carica(): T
}

/**
 * Il ViewModel [classe] dell'attivita', creato con [crea] la prima volta.
 * [crea] riceve la versione del database da passare a [DatiSchermata].
 * Fa a mano quello che fa `viewModel()` di lifecycle-viewmodel-compose, che
 * qui non c'e'.
 */
@Composable
fun <VM : ViewModel> datiSchermata(
    classe: Class<VM>,
    chiave: String = classe.name,
    crea: (versione: Flow<Long>) -> VM,
): VM {
    val contesto = LocalContext.current
    return remember(contesto, chiave) {
        val attivita = contesto.attivita()
        val versione = versioneDati(contesto)
        val fabbrica = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = crea(versione) as T
        }
        ViewModelProvider(attivita.viewModelStore, fabbrica)[chiave, classe]
    }
}

/** Lo stato di [DatiSchermata], seguito solo mentre la schermata e' visibile. */
@Composable
fun <P, T> DatiSchermata<P, T>.osserva(parametri: P): State<T> {
    // Scrivere uno StateFlow durante la composizione e' sicuro (non e' stato di
    // Compose) e fa partire la lettura giusta gia' al primo collect.
    parametri(parametri)
    return stato.collectAsStateWithLifecycle()
}

@Composable
fun <T> DatiSemplici<T>.osserva(): State<T> = stato.collectAsStateWithLifecycle()

@OptIn(FlowPreview::class)
private fun versioneDati(contesto: Context): Flow<Long> {
    val versione = (contesto.applicationContext as MyBudgetApp).container.modifiche.versione
    // La prima lettura subito, le successive raccolte in una sola.
    return flow {
        var prima = true
        emitAll(versione.debounce { if (prima) 0L.also { prima = false } else 300L })
    }
}

private tailrec fun Context.attivita(): ComponentActivity = when (this) {
    is ComponentActivity -> this
    is ContextWrapper -> baseContext.attivita()
    else -> error("Le schermate di MyBudget girano dentro una ComponentActivity")
}
