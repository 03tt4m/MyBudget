package it.mybudget.core.model

/**
 * Il tipo di transazione. Quattro casi che condividono lo stesso meccanismo:
 * una transazione ha delle righe, e sono le righe a portare gli importi.
 */
enum class TxnKind(val code: String) {
    /** Uscita: una o piu' righe negative. */
    EXPENSE("expense"),

    /** Entrata: una o piu' righe positive. */
    INCOME("income"),

    /** Giroconto: due righe, una in uscita e una in entrata, anche in valute diverse. */
    TRANSFER("transfer"),

    /** Rettifica: allinea il saldo a quanto contato davvero, tipicamente i contanti. */
    ADJUSTMENT("adjustment");

    companion object {
        fun from(code: String) = entries.first { it.code == code }

        /** Per i dati che arrivano da fuori (sync, backup): nullo se il codice non e' noto. */
        fun fromOrNull(code: String?) = entries.firstOrNull { it.code == code }
    }
}

enum class CategoryKind(val code: String) {
    EXPENSE("expense"),
    INCOME("income");

    companion object {
        fun from(code: String) = entries.first { it.code == code }
    }
}

enum class LineDirection(val code: String) {
    OUT("out"),
    IN("in");

    companion object {
        fun from(code: String) = entries.first { it.code == code }
    }
}

/** Stato di un credito verso una persona. */
enum class ClaimStatus(val code: String) {
    OPEN("open"),
    PARTIAL("partial"),
    SETTLED("settled"),
    WAIVED("waived");

    companion object {
        fun from(code: String) = entries.first { it.code == code }
    }
}

enum class MemberRole(val code: String) {
    OWNER("owner"),
    EDITOR("editor"),
    VIEWER("viewer");

    companion object {
        fun from(code: String) = entries.first { it.code == code }
    }
}
