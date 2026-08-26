package it.mybudget.core.net

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp

actual fun createHttpEngineClient(configure: HttpClientConfigBlock): HttpClient =
    HttpClient(OkHttp) { configure() }
