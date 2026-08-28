package it.mybudget.core.auth

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Cosa sta facendo l'autenticazione, per l'interfaccia. */
sealed interface AuthState {
    /** Sessione non ancora letta dal disco. */
    data object Loading : AuthState

    data object SignedOut : AuthState

    data class SignedIn(val session: AuthSession) : AuthState

    /** L'accesso e' fallito: il messaggio e' gia' comprensibile a un umano. */
    data class Error(val message: String) : AuthState
}

/**
 * Tiene insieme sessione salvata, rinnovo dei token e stato per l'interfaccia.
 *
 * Il rinnovo passa da un mutex perche' e' facile che due schermate chiedano un
 * token valido nello stesso momento: senza, partirebbero due richieste di
 * rinnovo e la seconda invaliderebbe il token appena ottenuto dalla prima.
 */
class AuthRepository(
    private val client: FirebaseAuthClient,
    private val store: SessionStore,
    private val now: () -> Long,
) {

    private val _state = MutableStateFlow<AuthState>(AuthState.Loading)
    val state: StateFlow<AuthState> = _state.asStateFlow()

    private val refreshLock = Mutex()

    /** Da chiamare all'avvio: ripristina la sessione salvata, se c'e'. */
    fun restore() {
        val saved = store.load()
        _state.value = if (saved == null) AuthState.SignedOut else AuthState.SignedIn(saved)
    }

    /**
     * Completa l'accesso a partire dal token che Google ha restituito.
     * La parte specifica di piattaforma finisce qui: da questo punto in poi
     * Android e Windows seguono lo stesso percorso.
     */
    suspend fun completeSignIn(googleIdToken: String): AuthResult {
        val result = client.signInWithGoogle(googleIdToken)
        when (result) {
            is AuthResult.Success -> {
                // Un disco pieno o un permesso negato non devono far cadere
                // l'app con un errore grezzo: qui e' l'unico punto in cui si sa
                // che l'accesso Google e' andato a buon fine, e chi guarda
                // merita di saperlo anche se il salvataggio locale e' fallito.
                val salvata = runCatching { store.save(result.session) }
                if (salvata.isFailure) {
                    val errore = AuthResult.Failure(
                        "Accesso riuscito, ma non è stato possibile salvare la sessione su questo " +
                            "computer: ${salvata.exceptionOrNull()?.message}",
                        salvata.exceptionOrNull(),
                    )
                    _state.value = AuthState.Error(errore.message)
                    return errore
                }
                _state.value = AuthState.SignedIn(result.session)
            }
            is AuthResult.Failure -> _state.value = AuthState.Error(result.message)
            AuthResult.Cancelled -> _state.value = AuthState.SignedOut
        }
        return result
    }

    /** Segnala che l'utente ha annullato: non e' un errore da mostrare in rosso. */
    fun cancelled() {
        if (_state.value is AuthState.Error || _state.value is AuthState.Loading) {
            _state.value = AuthState.SignedOut
        }
    }

    fun failed(message: String) {
        _state.value = AuthState.Error(message)
    }

    fun signOut() {
        store.clear()
        _state.value = AuthState.SignedOut
    }

    /**
     * Toglie all'applicazione il diritto di sapere chi sei.
     *
     * "Esci" chiude la sessione su questo dispositivo e basta: l'account nel
     * progetto Firebase resta, e rientrando si ritrova lo stesso uid. Questo
     * invece lo cancella.
     *
     * **La sessione locale si chiude comunque**, anche se la parte remota
     * fallisce. Chi ha premuto "revoca" ha chiesto di tagliare il legame, e
     * lasciarlo dentro perche' la rete non c'era vorrebbe dire non aver fatto
     * niente di quello che ha chiesto. Cosa non e' riuscito glielo si dice.
     */
    suspend fun revoke(): RevokeResult {
        val token = validIdToken()
        val esito =
            if (token == null) RevokeResult.Done   // gia' fuori: non c'e' niente da revocare
            else client.deleteAccount(token)

        store.clear()
        _state.value = AuthState.SignedOut
        return esito
    }

    /**
     * Restituisce un idToken valido, rinnovandolo se serve.
     * E' il metodo che ogni chiamata a Firestore usera'.
     */
    suspend fun validIdToken(): String? = refreshLock.withLock {
        val current = (_state.value as? AuthState.SignedIn)?.session ?: return null
        if (!current.isExpired(now())) return current.idToken

        when (val refreshed = client.refresh(current)) {
            is AuthResult.Success -> {
                store.save(refreshed.session)
                _state.value = AuthState.SignedIn(refreshed.session)
                refreshed.session.idToken
            }
            is AuthResult.Failure -> {
                // Un refresh token rifiutato non torna valido da solo: e' stato
                // revocato o e' scaduto, e l'unica via e' un nuovo accesso.
                store.clear()
                _state.value = AuthState.Error(refreshed.message)
                null
            }
            AuthResult.Cancelled -> null
        }
    }

    val currentSession: AuthSession?
        get() = (_state.value as? AuthState.SignedIn)?.session
}
