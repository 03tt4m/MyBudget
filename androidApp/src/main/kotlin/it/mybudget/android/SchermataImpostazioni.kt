package it.mybudget.android

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.mybudget.core.account.AccountService
import it.mybudget.core.account.AccountView

/**
 * Le impostazioni.
 *
 * Due cose per adesso: l'account Google, che sta qui e non piu' in cima alla
 * home perche' e' una cosa che si tocca una volta e poi mai piu'; e la scelta
 * di quali conti entrano nel saldo mostrato in home.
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
    onModificato: () -> Unit,
) {
    var revisione by remember { mutableIntStateOf(0) }
    val elenco = remember(revisione) { conti.overview() }
    val saldo = remember(revisione) { conti.balanceFor() }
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
                Sezione("Cosa conta nel saldo della home")
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            "Con “Tutti i conti” selezionato in home, il saldo somma solo i " +
                                "conti accesi qui sotto. Scegliendo un conto preciso invece si " +
                                "vede sempre il suo, acceso o no.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(12.dp))
                        HorizontalDivider()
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
                    }
                }
            }

            elenco.active.forEach { gruppo ->
                item(key = "tipo-${gruppo.typeId}") {
                    Text(
                        gruppo.typeName.uppercase(),
                        Modifier.padding(top = 14.dp, bottom = 2.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                items(gruppo.accounts, key = { it.id }) { conto ->
                    RigaInclusione(
                        conto = conto,
                        simbolo = simboli[conto.currency] ?: conto.currency,
                        onCambia = {
                            conti.setCountsInBalance(conto.id, it)
                            revisione++
                            onModificato()
                        },
                    )
                }
            }

            if (elenco.exhausted.isNotEmpty() || elenco.closed.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "I conti chiusi non entrano mai nel saldo, e quelli archiviati seguono " +
                            "la loro spunta come gli altri.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun RigaInclusione(conto: AccountView, simbolo: String, onCambia: (Boolean) -> Unit) {
    val tinta = coloreDaHex(conto.color) ?: MaterialTheme.colorScheme.primary
    Card(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().clickable { onCambia(!conto.countsLiquidity) }.padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                PallinoConto(conto.icon, tinta)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(conto.name, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        importo(conto.balance, conto.currency, simbolo),
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Switch(checked = conto.countsLiquidity, onCheckedChange = onCambia)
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

/** L'icona del conto nel suo cerchietto, o un pallino del suo colore. */
@Composable
fun PallinoConto(icona: String?, tinta: androidx.compose.ui.graphics.Color, dimensione: Int = 30) {
    val glifo = glifoIcona(icona)
    if (glifo != null) {
        Box(
            Modifier.size(dimensione.dp).clip(CircleShape).background(tinta.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) { Text(glifo) }
    } else {
        Box(Modifier.size(dimensione.dp), Alignment.Center) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(tinta))
        }
    }
}
