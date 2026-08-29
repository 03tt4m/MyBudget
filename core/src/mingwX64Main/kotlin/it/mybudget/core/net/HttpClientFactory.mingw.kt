package it.mybudget.core.net

import io.ktor.client.HttpClient
import io.ktor.client.engine.winhttp.WinHttp

/** WinHTTP: quello che usa anche il client HTTP di .NET, quindi niente da installare a parte. */
actual fun createHttpEngineClient(configure: HttpClientConfigBlock): HttpClient =
    HttpClient(WinHttp) { configure() }
