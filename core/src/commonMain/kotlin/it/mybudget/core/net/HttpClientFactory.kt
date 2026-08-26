package it.mybudget.core.net

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

/**
 * Ogni piattaforma ha il proprio motore HTTP: OkHttp su Android, CIO sul
 * desktop. La configurazione invece e' una sola, definita qui.
 */
expect fun createHttpEngineClient(configure: HttpClientConfigBlock): HttpClient

typealias HttpClientConfigBlock = io.ktor.client.HttpClientConfig<*>.() -> Unit

val appJson: Json = Json {
    ignoreUnknownKeys = true
    isLenient = true
    explicitNulls = false
}

/** Il client che tutta l'applicazione condivide. */
fun createHttpClient(): HttpClient = createHttpEngineClient {
    install(ContentNegotiation) {
        json(appJson)
    }
    install(HttpTimeout) {
        // Se la rete non risponde entro venti secondi non risponde: meglio un
        // errore leggibile che una rotellina che gira per sempre.
        requestTimeoutMillis = 20_000
        connectTimeoutMillis = 10_000
        socketTimeoutMillis = 20_000
    }
}
