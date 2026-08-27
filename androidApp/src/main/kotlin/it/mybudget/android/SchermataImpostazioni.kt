package it.mybudget.android

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.mybudget.core.account.AccountService

/**
 * Le impostazioni.
 *
 * Quello che si tocca una volta e poi mai piu': l'account Google, che sta qui e
 * non in cima alla home, e i promemoria, che erano una voce del menu a se' pur
 * essendo esattamente questo - un elenco di interruttori.
 *
 * Quali conti entrano nel saldo della home invece non sta piu' qui: la spunta
 * e' dentro il conto, ed era la stessa. Due interruttori per la stessa cosa
 * sono il modo piu' rapido di non sapere piu' quale dei due valga.
 */
@Composable
fun SchermataImpostazioni(
    conti: AccountService,
    emailAccount: String?,
    accessoInCorso: Boolean,
    erroreAccesso: String?,
    onAccedi: () -> Unit,
    onEsci: () -> Unit,
    onApriMenu: () -> Unit,
    onApriConti: () -> Unit,
) {
    val elenco = remember { conti.overview() }
    val saldo = remember { conti.balanceFor() }
    val simboli = remember { conti.currencies().associate { it.code to (it.symbol ?: it.code) } }
    val simbolo = simboli[elenco.baseCurrency] ?: elenco.baseCurrency

    Column(Modifier.fillMaxSize()) {
        BarraSuperiore(titolo = "Impostazioni", onApriMenu = onApriMenu)

        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Sezione("Account")
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            emailAccount ?: "Non hai fatto l'accesso",
                            fontWeight = FontWeight.Medium,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            if (emailAccount != null)
                                "I dati restano su questo dispositivo. L'account servirà a " +
                                    "sincronizzarli con il computer."
                            else
                                "L'app funziona lo stesso: i dati restano su questo dispositivo. " +
                                    "L'account serve solo a ritrovarli anche sul computer.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        erroreAccesso?.let {
                            Spacer(Modifier.height(10.dp))
                            Box(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.errorContainer).padding(12.dp)
                            ) {
                                Text(
                                    it,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        if (accessoInCorso) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(10.dp))
                                Text("Accesso in corso…", style = MaterialTheme.typography.bodySmall)
                            }
                        } else if (emailAccount != null) {
                            OutlinedButton(onClick = onEsci) { Text("Esci dall'account") }
                        } else {
                            OutlinedButton(onClick = onAccedi) { Text("Accedi con Google") }
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(10.dp))
                Sezione("Promemoria")
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("🔔 Non ci sono ancora", fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Le dieci notifiche concordate - promemoria di inserimento, " +
                                "ricorrenti in scadenza, crediti fermi da troppo, conti sotto " +
                                "soglia - arriveranno qui, ognuna attivabile a parte con la sua " +
                                "frequenza.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item {
                Spacer(Modifier.height(10.dp))
                Sezione("Conti")
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            "Quali conti entrano nel saldo della home si decide dentro il " +
                                "conto, con la spunta “Conta nella liquidità disponibile”: " +
                                "stava anche qui, e due interruttori per la stessa cosa sono " +
                                "il modo piu' rapido di non sapere piu' quale vale.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Saldo che vedrai", fontWeight = FontWeight.Medium)
                            Text(
                                importo(saldo.total, saldo.currency, simbolo),
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                                color = if (saldo.total < 0) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        if (saldo.excluded > 0) {
                            Text(
                                "${saldo.accounts} conti dentro, ${saldo.excluded} fuori.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(onClick = onApriConti) { Text("Vai ai conti") }
                    }
                }
            }
        }
    }
}

@Composable
private fun Sezione(titolo: String) {
    Text(
        titolo,
        Modifier.padding(bottom = 6.dp),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
    )
}
