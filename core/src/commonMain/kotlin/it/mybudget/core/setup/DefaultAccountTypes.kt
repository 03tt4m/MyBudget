package it.mybudget.core.setup

/**
 * I tipi di conto con cui il registro nasce.
 *
 * Sono dati e non un `enum`: l'utente puo' aggiungerne di nuovi dalle
 * impostazioni senza che nessuno tocchi il codice. `isSystem` marca soltanto
 * quelli su cui l'app fa affidamento e che quindi non si cancellano.
 *
 * `liquid` risponde a "posso spenderli adesso", `netWorth` a "sono miei".
 * Sono due domande diverse: il credito Amazon vale nel patrimonio ma non e'
 * denaro spendibile, e i due valori restano modificabili conto per conto.
 */
data class DefaultAccountType(
    val id: String,
    val name: String,
    val icon: String,
    val liquid: Boolean,
    val netWorth: Boolean,
    val allowsNegative: Boolean = false,
)

object DefaultAccountTypes {

    val all: List<DefaultAccountType> = listOf(
        DefaultAccountType("cash", "Contante", "banknote", liquid = true, netWorth = true),
        DefaultAccountType("bank", "Conto bancario", "bank", liquid = true, netWorth = true),
        DefaultAccountType("prepaid", "Prepagata o e-wallet", "card", liquid = true, netWorth = true),
        DefaultAccountType("savings", "Risparmio", "piggy", liquid = false, netWorth = true),
        DefaultAccountType("foreign", "Valuta estera", "globe", liquid = true, netWorth = true),
        DefaultAccountType("store", "Credito negoziante", "shop", liquid = false, netWorth = true),
        DefaultAccountType("investment", "Investimento", "chart", liquid = false, netWorth = true),
        DefaultAccountType(
            "credit_card", "Carta di credito", "card-clock",
            liquid = false, netWorth = true, allowsNegative = true,
        ),
        DefaultAccountType(
            "receivable", "Credito verso persone", "handshake",
            liquid = false, netWorth = true, allowsNegative = true,
        ),
    )

    fun byId(id: String): DefaultAccountType? = all.firstOrNull { it.id == id }
}
