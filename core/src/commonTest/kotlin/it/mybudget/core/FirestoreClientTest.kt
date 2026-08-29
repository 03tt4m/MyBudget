package it.mybudget.core

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import it.mybudget.core.net.appJson
import it.mybudget.core.sync.FirestoreClient
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Ogni `PATCH` parziale su un documento gia' esistente **deve** portare
 * `updateMask.fieldPaths` per ogni campo che scrive, o Firestore sostituisce
 * l'intero documento con solo quelli - vedi il commento su
 * `FirestoreClient.preparaRegistro`. E' successo davvero: mancava sul
 * documento del registro, e la prima volta che un dispositivo qualunque si
 * riavviava, un `wiped_at` scritto un minuto prima da uno svuotamento
 * spariva, e nessun altro dispositivo aveva piu' niente da onorare.
 */
class FirestoreClientTest {

    private val adesso = 1_756_000_000_000L

    private fun clientCheRegistra(): Pair<FirestoreClient, MutableList<HttpRequestData>> {
        val richieste = mutableListOf<HttpRequestData>()
        val engine = MockEngine { request ->
            richieste += request
            respond(
                content = """{"fields":{}}""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }
        val http = HttpClient(engine) { install(ContentNegotiation) { json(appJson) } }
        val client = FirestoreClient(projectId = "prova", http = http) { "token" }
        return client to richieste
    }

    @Test
    fun `preparaRegistro non riscrive il documento intero`() = runTest {
        val (client, richieste) = clientCheRegistra()

        client.preparaRegistro(
            ledgerId = "reg-1", nome = "Casa", uid = "uid-1",
            email = "matteo@esempio.it", adesso = adesso,
        )

        assertEquals(2, richieste.size, "una per il registro, una per l'iscrizione")

        val registro = richieste[0]
        val maschereRegistro = registro.url.parameters.getAll("updateMask.fieldPaths").orEmpty()
        assertEquals(
            setOf("name", "owner_uid", "updated_at"), maschereRegistro.toSet(),
            "senza la maschera, questo PATCH cancellerebbe wiped_at scritto da un altro giro",
        )

        val membro = richieste[1]
        val maschereMembro = membro.url.parameters.getAll("updateMask.fieldPaths").orEmpty()
        assertEquals(setOf("role", "email", "updated_at"), maschereMembro.toSet())
    }

    @Test
    fun `registraIlRegistro porta anche lei la maschera`() = runTest {
        val (client, richieste) = clientCheRegistra()

        client.registraIlRegistro(uid = "uid-1", ledgerId = "reg-1", adesso = adesso)

        val maschere = richieste.single().url.parameters.getAll("updateMask.fieldPaths").orEmpty()
        assertEquals(setOf("ledger_id", "updated_at"), maschere.toSet())
    }

    @Test
    fun `segnaSvuotato porta gia' la maschera - non deve regredire`() = runTest {
        val (client, richieste) = clientCheRegistra()

        client.segnaSvuotato(ledgerId = "reg-1", quando = adesso)

        val maschere = richieste.single().url.parameters.getAll("updateMask.fieldPaths").orEmpty()
        assertTrue(maschere.containsAll(listOf("wiped_at", "updated_at")))
    }
}
