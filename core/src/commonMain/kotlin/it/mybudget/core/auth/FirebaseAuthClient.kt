package it.mybudget.core.auth

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Parla con Firebase Authentication via REST.
 *
 * Non esiste un SDK Firebase per JVM desktop, e usare REST anche su Android
 * evita di avere due implementazioni che si comportano diversamente proprio
 * nel punto in cui un bug e' piu' fastidioso da diagnosticare.
 *
 * La chiave API non e' un segreto: identifica il progetto e basta. A
 * difendere i dati sono le regole Firestore.
 */
class FirebaseAuthClient(
    private val apiKey: String,
    private val http: HttpClient,
    private val now: () -> Long,
) {

    /**
     * Scambia il token identita' di Google con una sessione Firebase.
     *
     * @param googleIdToken il JWT che Google restituisce dopo l'accesso,
     *   sia dal Credential Manager di Android sia dal flusso desktop.
     */
    suspend fun signInWithGoogle(googleIdToken: String): AuthResult = runCatchingAuth {
        val response = http.post("$IDENTITY_BASE/accounts:signInWithIdp") {
            parameter("key", apiKey)
            contentType(ContentType.Application.Json)
            setBody(
                JsonObject(
                    mapOf(
                        "postBody" to JsonPrimitive("id_token=$googleIdToken&providerId=google.com"),
                        "requestUri" to JsonPrimitive("http://localhost"),
                        "returnSecureToken" to JsonPrimitive(true),
                        "returnIdpCredential" to JsonPrimitive(true),
                    )
                )
            )
        }
        if (!response.status.isSuccess()) return errorFrom(response)

        val body: SignInWithIdpResponse = response.body()
        if (body.idToken.isBlank()) {
            return AuthResult.Failure("Firebase non ha restituito un token di accesso.")
        }
        AuthResult.Success(
            AuthSession(
                uid = body.localId,
                email = body.email,
                displayName = body.displayName,
                photoUrl = body.photoUrl,
                idToken = body.idToken,
                refreshToken = body.refreshToken,
                expiresAt = now() + body.expiresIn.toLongOrNull().orDefault() * 1000,
            )
        )
    }

    /**
     * Cancella l'account dal progetto Firebase.
     *
     * E' la differenza fra "esci" e "revoca l'accesso": uscire chiude la
     * sessione su questo dispositivo, questo toglie all'applicazione il diritto
     * di sapere chi sei. Dopo, accedere di nuovo crea un account nuovo con un
     * uid diverso - non e' un ripensamento reversibile, e va detto prima.
     *
     * I dati restano dove sono: stanno nel database del dispositivo, non
     * nell'account.
     */
    suspend fun deleteAccount(idToken: String): RevokeResult {
        val esito = runCatchingAuth {
            val response = http.post("$IDENTITY_BASE/accounts:delete") {
                parameter("key", apiKey)
                contentType(ContentType.Application.Json)
                setBody(JsonObject(mapOf("idToken" to JsonPrimitive(idToken))))
            }
            if (!response.status.isSuccess()) return@runCatchingAuth errorFrom(response)
            AuthResult.Cancelled
        }
        return when (esito) {
            is AuthResult.Failure -> RevokeResult.Failure(esito.message, esito.cause)
            else -> RevokeResult.Done
        }
    }

    /** Rinnova un idToken scaduto senza disturbare l'utente. */
    suspend fun refresh(previous: AuthSession): AuthResult = runCatchingAuth {
        val response = http.post(TOKEN_URL) {
            parameter("key", apiKey)
            contentType(ContentType.Application.FormUrlEncoded)
            setBody("grant_type=refresh_token&refresh_token=${previous.refreshToken}")
        }
        if (!response.status.isSuccess()) return errorFrom(response)

        val body: RefreshTokenResponse = response.body()
        if (body.idToken.isBlank()) {
            return AuthResult.Failure("Rinnovo della sessione non riuscito.")
        }
        AuthResult.Success(
            previous.copy(
                idToken = body.idToken,
                refreshToken = body.refreshToken.ifBlank { previous.refreshToken },
                expiresAt = now() + body.expiresIn.toLongOrNull().orDefault() * 1000,
            )
        )
    }

    private suspend fun errorFrom(response: HttpResponse): AuthResult {
        val raw = runCatching { response.bodyAsText() }.getOrDefault("")
        val parsed = runCatching { lenientJson.decodeFromString<FirebaseErrorEnvelope>(raw) }.getOrNull()
        val code = parsed?.error?.message.orEmpty()
        return AuthResult.Failure(traduci(code, response.status))
    }

    /**
     * I codici di Firebase sono sigle in inglese pensate per gli sviluppatori.
     * Qui diventano frasi che dicono all'utente cosa e' andato storto e, dove
     * possibile, quale configurazione controllare.
     */
    private fun traduci(code: String, status: HttpStatusCode): String = when {
        code.startsWith("INVALID_IDP_RESPONSE") ->
            "Google ha risposto con un token che Firebase non accetta. Di solito significa che " +
                "il client ID usato per l'accesso non appartiene a questo progetto Firebase."
        code.startsWith("OPERATION_NOT_ALLOWED") ->
            "L'accesso con Google non e' attivo su questo progetto Firebase. " +
                "Si abilita da Authentication, scheda Sign-in method."
        code.startsWith("USER_DISABLED") ->
            "Questo account e' stato disabilitato nel progetto Firebase."
        code.startsWith("USER_NOT_FOUND") ->
            "Questo account non esiste piu' nel progetto Firebase: era gia' stato revocato."
        code.startsWith("TOKEN_EXPIRED") || code.startsWith("INVALID_REFRESH_TOKEN") ->
            "La sessione e' scaduta. Serve accedere di nuovo."
        code.startsWith("API_KEY_INVALID") || status == HttpStatusCode.Forbidden ->
            "La chiave API di Firebase non e' valida per questo progetto. " +
                "Controlla google-services.json e secrets.properties."
        code.isNotBlank() -> "Firebase ha rifiutato la richiesta: $code"
        else -> "Accesso non riuscito (HTTP ${status.value})."
    }

    private inline fun runCatchingAuth(block: () -> AuthResult): AuthResult =
        try {
            block()
        } catch (e: Throwable) {
            AuthResult.Failure(
                "Non e' stato possibile contattare Firebase. Controlla la connessione.",
                e,
            )
        }

    private fun Long?.orDefault(): Long = this ?: 3600L

    private fun HttpStatusCode.isSuccess(): Boolean = value in 200..299

    companion object {
        private const val IDENTITY_BASE = "https://identitytoolkit.googleapis.com/v1"
        private const val TOKEN_URL = "https://securetoken.googleapis.com/v1/token"

        private val lenientJson = Json { ignoreUnknownKeys = true; isLenient = true }

        /** Il client HTTP condiviso, configurato una volta sola. */
        fun defaultJsonConfig(): Json = Json {
            ignoreUnknownKeys = true
            isLenient = true
            explicitNulls = false
        }
    }
}
