package it.mybudget.core.auth

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * L'utente autenticato e i token per parlare con Firestore.
 *
 * `idToken` dura un'ora; `refreshToken` non scade da solo e serve a
 * riottenerne uno nuovo senza chiedere di nuovo l'accesso. E' il refresh
 * token la cosa da custodire: chi lo possiede puo' impersonare l'utente
 * finche' non viene revocato.
 */
@Serializable
data class AuthSession(
    val uid: String,
    val email: String,
    val displayName: String = "",
    val photoUrl: String = "",
    val idToken: String,
    val refreshToken: String,
    /** Istante di scadenza dell'idToken, in millisecondi epoch. */
    val expiresAt: Long,
) {
    /**
     * Considera scaduto un token che ha meno di un minuto di vita: una
     * richiesta partita all'ultimo secondo arriverebbe gia' rifiutata.
     */
    fun isExpired(now: Long): Boolean = now >= expiresAt - 60_000

    val hasName: Boolean get() = displayName.isNotBlank()
}

/** Esito di un tentativo di accesso, senza eccezioni da dimenticarsi di catturare. */
sealed interface AuthResult {
    data class Success(val session: AuthSession) : AuthResult

    /** L'utente ha chiuso la finestra o annullato: non e' un errore da segnalare. */
    data object Cancelled : AuthResult

    data class Failure(val message: String, val cause: Throwable? = null) : AuthResult
}

/**
 * Esito di una revoca.
 *
 * Non riusa [AuthResult] perche' una revoca riuscita non produce nessuna
 * sessione: il successo qui e' proprio il contrario: non c'e' piu' niente.
 */
sealed interface RevokeResult {
    data object Done : RevokeResult
    data class Failure(val message: String, val cause: Throwable? = null) : RevokeResult
}

/**
 * Esito della sola parte specifica di piattaforma: ottenere da Google un
 * token identita'. Da qui in poi Android e Windows seguono lo stesso
 * percorso, e per questo non riusa [AuthResult]: qui una sessione Firebase
 * non esiste ancora.
 */
sealed interface GoogleTokenResult {
    data class Success(val idToken: String) : GoogleTokenResult
    data object Cancelled : GoogleTokenResult
    data class Failure(val message: String, val cause: Throwable? = null) : GoogleTokenResult
}

// --- corrispondenze con le risposte REST di Firebase Authentication ---

@Serializable
internal data class SignInWithIdpResponse(
    @SerialName("localId") val localId: String = "",
    @SerialName("email") val email: String = "",
    @SerialName("displayName") val displayName: String = "",
    @SerialName("photoUrl") val photoUrl: String = "",
    @SerialName("idToken") val idToken: String = "",
    @SerialName("refreshToken") val refreshToken: String = "",
    @SerialName("expiresIn") val expiresIn: String = "3600",
)

@Serializable
internal data class RefreshTokenResponse(
    @SerialName("user_id") val userId: String = "",
    @SerialName("id_token") val idToken: String = "",
    @SerialName("refresh_token") val refreshToken: String = "",
    @SerialName("expires_in") val expiresIn: String = "3600",
)

@Serializable
internal data class FirebaseErrorEnvelope(val error: FirebaseError? = null)

@Serializable
internal data class FirebaseError(val code: Int = 0, val message: String = "")
