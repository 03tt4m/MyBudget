package it.mybudget.android

import it.mybudget.ui.*

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import it.mybudget.core.budget.BudgetView
import it.mybudget.core.budget.StatoBudget

/** Da qui in su un budget si colora d'ambra: la stessa soglia della schermata Budget. */
internal const val SOGLIA_BUDGET = 80

@Composable
fun coloreBudget(b: BudgetView): Color = when (b.stato(SOGLIA_BUDGET)) {
    StatoBudget.TRANQUILLO -> MaterialTheme.soldi.entrata
    StatoBudget.VICINO -> MaterialTheme.soldi.avviso
    StatoBudget.ESAURITO, StatoBudget.SFORATO -> MaterialTheme.soldi.uscita
}

/**
 * Quanto di un budget e' gia' andato, come barra: verde finche' si e' larghi,
 * ambra oltre l'80%, rossa quando e' finito. E' la barra che Beyond Budget e
 * Money Manager mettono accanto a ogni categoria; qui compare solo dove un
 * budget c'e', altrimenti la riga resta com'era.
 *
 * Il periodo e' quello del budget (questo mese, questa settimana), non quello
 * che si sta guardando nella home: un tetto mensile ha senso solo sul mese.
 */
@Composable
fun BarraBudget(b: BudgetView, modifier: Modifier = Modifier) {
    val colore = coloreBudget(b)
    val quota by animateFloatAsState(b.quota.coerceIn(0f, 1f), label = "budget")
    Column(modifier) {
        Box(
            Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Box(Modifier.fillMaxWidth(quota).height(6.dp).clip(RoundedCornerShape(3.dp)).background(colore))
        }
        Spacer(Modifier.height(4.dp))
        Row {
            Text(
                "${importo(b.speso)} di ${importo(b.disponibile)} · ${b.period.etichetta.lowercase()}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text(
                if (b.residuo >= 0) "restano ${importo(b.residuo)}" else "oltre di ${importo(-b.residuo)}",
                style = MaterialTheme.typography.labelSmall,
                color = colore,
            )
        }
    }
}
