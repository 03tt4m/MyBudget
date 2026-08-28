package it.mybudget.core

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import it.mybudget.core.auth.AuthRepository
import it.mybudget.core.auth.AuthResult
import it.mybudget.core.auth.AuthSession
import it.mybudget.core.auth.AuthState
import it.mybudget.core.auth.FirebaseAuthClient
import it.mybudget.core.auth.InMemorySessionStore
import it.mybudget.core.auth.RevokeResult
import it.mybudget.core.net.appJson
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AuthTest {

    private val adesso = 1_756_000_000_000L

    private fun clientCheRisponde(
        vararg risposte: Pair<HttpStatusCode, String>,
        richiesteViste: MutableList<String> = mutableListOf(),
    ): FirebaseAuthClient {
        var indice = 0
        val engine = MockEngine { request ->
            richiesteViste += request.url.encodedPath
            val (status, body) = risposte[minOf(indice, risposte.lastIndex)]
            indice++
            respond(
                content = body,
                status = status,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }
        val http = HttpClient(engine) { install(ContentNegotiation) { json(appJson) } }
        return FirebaseAuthClient(apiKey = "chiave-di-prova", http = http) { adesso }
    }

    private val rispostaOk = HttpStatusCode.OK to """
        {
          "localId": "uid-matteo",
          "email": "matteo.pinna.02@gmail.com",
          "displayName": "Matteo",
          "idToken": "token-nuovo",
          "refreshToken": "refresh-1",
          "expiresIn": "3600"
        }
    """.trimIndent()

    @Test
    fun `l'accesso riuscito produce una sessione completa`() = runTest {
        val result = clientCheRisponde(rispostaOk).signInWithGoogle("token-di-google")

        assertTrue(result is AuthResult.Success)
        val s = result.session
        assertEquals("uid-matteo", s.uid)
        assertEquals("matteo.pinna.02@gmail.com", s.email)
        assertEquals("token-nuovo", s.idToken)
        assertEquals("refresh-1", s.refreshToken)
        assertEquals(adesso + 3_600_000, s.expiresAt)
    }

    @Test
    fun `un token che scade fra meno di un minuto e gia' considerato scaduto`() {
        val s = AuthSession("u", "e", idToken = "t", refreshToken = "r", expiresAt = adesso + 30_000)
        assertTrue(s.isExpired(adesso), "un token con 30 secondi di vita non vale la pena usarlo")

        val buono = s.copy(expiresAt = adesso + 300_000)
        assertTrue(!buono.isExpired(adesso))
    }

    @Test
    fun `gli errori di Firebase diventano frasi comprensibili`() = runTest {
        val casi = mapOf(
            "OPERATION_NOT_ALLOWED" to "Sign-in method",
            "INVALID_IDP_RESPONSE" to "non appartiene a questo progetto",
            "API_KEY_INVALID" to "chiave API",
        )
        casi.forEach { (codice, atteso) ->
            val body = """{"error": {"code": 400, "message": "$codice"}}"""
            val result = clientCheRisponde(HttpStatusCode.BadRequest to body)
                .signInWithGoogle("token")

            assertTrue(result is AuthResult.Failure, "$codice doveva fallire")
            assertTrue(
                result.message.contains(atteso),
                "il messaggio per $codice non spiega il problema: ${result.message}",
            )
            // Nessun codice inglese lasciato in faccia all'utente.
            assertTrue(!result.message.contains(codice) || codice == "API_KEY_INVALID")
        }
    }

    @Test
    fun `una rete assente non lancia eccezioni ma restituisce un errore`() = runTest {
        val engine = MockEngine { throw RuntimeException("host irraggiungibile") }
        val http = HttpClient(engine) { install(ContentNegotiation) { json(appJson) } }
        val result = FirebaseAuthClient("k", http) { adesso }.signInWithGoogle("t")

        assertTrue(result is AuthResult.Failure)
        assertTrue(result.message.contains("connessione"))
    }

    @Test
    fun `il repository conserva la sessione e la ritrova al riavvio`() = runTest {
        val store = InMemorySessionStore()
        val repo = AuthRepository(clientCheRisponde(rispostaOk), store) { adesso }

        repo.restore()
        assertEquals(AuthState.SignedOut, repo.state.value)

        repo.completeSignIn("token-di-google")
        assertTrue(repo.state.value is AuthState.SignedIn)

        // Un secondo avvio dell'applicazione, con lo stesso archivio.
        val dopoRiavvio = AuthRepository(clientCheRisponde(rispostaOk), store) { adesso }
        dopoRiavvio.restore()
        assertEquals("uid-matteo", (dopoRiavvio.state.value as AuthState.SignedIn).session.uid)
    }

    @Test
    fun `un token scaduto viene rinnovato senza disturbare l'utente`() = runTest {
        val scaduta = AuthSession(
            uid = "uid-matteo", email = "m@e.it",
            idToken = "vecchio", refreshToken = "refresh-1",
            expiresAt = adesso - 1_000,
        )
        val store = InMemorySessionStore(scaduta)
        val rispostaRefresh = HttpStatusCode.OK to """
            {"user_id":"uid-matteo","id_token":"token-rinnovato","refresh_token":"refresh-2","expires_in":"3600"}
        """.trimIndent()

        val repo = AuthRepository(clientCheRisponde(rispostaRefresh), store) { adesso }
        repo.restore()

        assertEquals("token-rinnovato", repo.validIdToken())
        assertEquals("refresh-2", store.load()?.refreshToken, "anche il refresh token va aggiornato")
        assertTrue(repo.state.value is AuthState.SignedIn, "l'utente resta dentro")
    }

    @Test
    fun `un token ancora valido non provoca chiamate di rete`() = runTest {
        val valida = AuthSession(
            uid = "u", email = "e", idToken = "buono", refreshToken = "r",
            expiresAt = adesso + 3_600_000,
        )
        val viste = mutableListOf<String>()
        val repo = AuthRepository(
            clientCheRisponde(rispostaOk, richiesteViste = viste),
            InMemorySessionStore(valida),
        ) { adesso }
        repo.restore()

        assertEquals("buono", repo.validIdToken())
        assertEquals(0, viste.size, "nessuna richiesta doveva partire")
    }

    @Test
    fun `un refresh token revocato riporta all'accesso invece di insistere`() = runTest {
        val scaduta = AuthSession(
            uid = "u", email = "e", idToken = "vecchio", refreshToken = "revocato",
            expiresAt = adesso - 1_000,
        )
        val store = InMemorySessionStore(scaduta)
        val errore = HttpStatusCode.BadRequest to """{"error":{"code":400,"message":"INVALID_REFRESH_TOKEN"}}"""

        val repo = AuthRepository(clientCheRisponde(errore), store) { adesso }
        repo.restore()

        assertNull(repo.validIdToken())
        assertNull(store.load(), "la sessione inutilizzabile va buttata, non tenuta")
        assertTrue(repo.state.value is AuthState.Error)
    }

    @Test
    fun `uscire cancella davvero la sessione dal disco`() = runTest {
        val store = InMemorySessionStore()
        val repo = AuthRepository(clientCheRisponde(rispostaOk), store) { adesso }
        repo.completeSignIn("token")
        assertTrue(store.load() != null)

        repo.signOut()
        assertNull(store.load())
        assertEquals(AuthState.SignedOut, repo.state.value)
    }

    // --------------------------------------------------------- la revoca

    @Test
    fun `revocare cancella l'account e chiude la sessione`() = runTest {
        val viste = mutableListOf<String>()
        val repo = AuthRepository(
            client = clientCheRisponde(rispostaOk, HttpStatusCode.OK to "{}", richiesteViste = viste),
            store = InMemorySessionStore(),
            now = { adesso },
        )
        repo.completeSignIn("token-di-google")

        val esito = repo.revoke()

        assertTrue(esito is RevokeResult.Done, "$esito")
        assertTrue(viste.any { it.endsWith("accounts:delete") }, "viste: $viste")
        assertTrue(repo.state.value is AuthState.SignedOut)
        assertNull(repo.currentSession)
    }

    @Test
    fun `se la revoca remota fallisce la sessione locale si chiude lo stesso`() = runTest {
        // Chi ha premuto "revoca" ha chiesto di tagliare il legame: lasciarlo
        // dentro perche' la rete non c'era vorrebbe dire non aver fatto niente
        // di quello che ha chiesto. Cosa non e' riuscito glielo si dice.
        val repo = AuthRepository(
            client = clientCheRisponde(
                rispostaOk,
                HttpStatusCode.BadRequest to """{"error":{"message":"USER_NOT_FOUND"}}""",
            ),
            store = InMemorySessionStore(),
            now = { adesso },
        )
        repo.completeSignIn("token-di-google")

        val esito = repo.revoke()

        assertTrue(esito is RevokeResult.Failure, "$esito")
        assertTrue(esito.message.contains("gia' stato revocato"), esito.message)
        assertTrue(repo.state.value is AuthState.SignedOut, "fuori comunque")
    }

    @Test
    fun `revocare senza essere entrati non chiama nessuno`() = runTest {
        val viste = mutableListOf<String>()
        val repo = AuthRepository(
            client = clientCheRisponde(rispostaOk, richiesteViste = viste),
            store = InMemorySessionStore(),
            now = { adesso },
        )
        repo.restore()

        assertTrue(repo.revoke() is RevokeResult.Done)
        assertTrue(viste.isEmpty(), "non c'era niente da revocare: viste $viste")
    }
}
