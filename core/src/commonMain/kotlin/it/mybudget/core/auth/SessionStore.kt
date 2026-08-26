package it.mybudget.core.auth

import it.mybudget.core.net.appJson

/**
 * Dove resta la sessione fra un avvio e l'altro.
 *
 * Cosa protegge davvero, detto senza girarci intorno: su Android i dati
 * dell'applicazione sono isolati dalle altre app dal sistema, e su Windows il
 * file sta nel profilo dell'utente. Nessuna delle due cose difende da chi ha
 * gia' accesso amministrativo alla macchina o al dispositivo sbloccato.
 *
 * Il valore custodito e' il refresh token, che non scade da solo: chi lo
 * ottiene puo' impersonare l'account finche' non viene revocato. Il rimedio
 * a portata di mano e' revocare l'accesso dalle impostazioni dell'account
 * Google, e per questo l'app offre una voce che porta li'.
 */
interface SessionStore {
    fun load(): AuthSession?
    fun save(session: AuthSession)
    fun clear()
}

/** Serializzazione condivisa, cosi' le due piattaforme scrivono lo stesso formato. */
internal object SessionCodec {
    fun encode(session: AuthSession): String = appJson.encodeToString(session)

    fun decode(raw: String?): AuthSession? =
        raw?.takeIf { it.isNotBlank() }
            ?.let { runCatching { appJson.decodeFromString<AuthSession>(it) }.getOrNull() }
}

/** Utile nei test e come riserva quando la conservazione non e' disponibile. */
class InMemorySessionStore(initial: AuthSession? = null) : SessionStore {
    private var current: AuthSession? = initial
    override fun load(): AuthSession? = current
    override fun save(session: AuthSession) { current = session }
    override fun clear() { current = null }
}
