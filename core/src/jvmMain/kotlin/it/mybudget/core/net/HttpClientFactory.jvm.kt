package it.mybudget.core.net

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO

actual fun createHttpEngineClient(configure: HttpClientConfigBlock): HttpClient =
    HttpClient(CIO) { configure() }
