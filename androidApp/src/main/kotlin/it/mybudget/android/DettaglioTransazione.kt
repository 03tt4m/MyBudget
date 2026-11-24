package it.mybudget.android

import it.mybudget.ui.*

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.mybudget.core.home.TagLabel
import it.mybudget.core.model.TxnKind
import kotlin.math.abs

/**
 * Un movimento come si guarda, prima di poterlo cambiare.
 *
 * Aprendo un movimento per rileggerlo ci si trovava dentro il modulo di
 * modifica, con i campi gia' pronti a essere toccati: un dito appoggiato male
 * cambiava una spesa di due anni fa, e non c'era modo di dire "volevo solo
 * vedere". Qui si vede e basta; per cambiare c'e' un pulsante che lo dice.
 *
 * E' anche il posto giusto per quello che il modulo non puo' mostrare: le voci
 * di un movimento diviso, e le spese che un'entrata sta rimborsando.
 */
@Composable
fun DettaglioTransazione(
    container: AppContainer,
    txnId: String,
    onIndietro: () -> Unit,
    onModifica: () -> Unit,
    /** Porta su un altro movimento: le spese che questa entrata ha rimborsato. */
    onApriAltro: (String) -> Unit,
) {
    val movimento = remember(txnId) { container.transactions.load(txnId) }
    val conti = remember {
        container.db.accountQueries.selectAllAccounts(container.ledgerId).executeAsList().associate { it.id to it.name }
    }
    val categorie = remember {
        container.db.categoryQueries.selectAllCategories(container.ledgerId).executeAsList()
            .associate { it.id to it.name }
    }
    // Anche gli archiviati: un movimento del 2022 taggato "viaggio USA 2022"
    // deve continuare a dirlo dopo che quel tag e' stato messo via.
    val etichette = remember(txnId) {
        container.categories.tags(includeArchived = true)
            .filter { it.id in movimento?.tagIds.orEmpty() }
            .map { TagLabel(it.id, it.name, it.color) }
    }
    val rimborsate = remember(txnId) { container.claims.reimbursedBy(txnId) }
    val credito = remember(txnId) {
        container.db.txnQueries.selectLinesOfTxn(txnId).executeAsList().firstOrNull()
            ?.let { container.claims.claimOfLine(it.id) }
    }
    var confermaCancellazione by remember { mutableStateOf(false) }

    BackHandler(enabled = true) {
        if (confermaCancellazione) confermaCancellazione = false else onIndietro()
    }

    // Cancellato da un'altra parte, oppure appena cancellato da qui: non c'e'
    // piu' niente da guardare, e restare su una schermata vuota non aiuta.
    // Fuori dalla composizione, che non e' il posto da cui cambiare stato.
    if (movimento == null) {
        LaunchedEffect(txnId) { onIndietro() }
        return
    }

    if (confermaCancellazione) {
        AlertDialog(
            onDismissRequest = { confermaCancellazione = false },
            title = { Text("Eliminare il movimento?") },
            text = { Text("Sparisce dagli elenchi e dai totali. L'operazione non si annulla.") },
            confirmButton = {
                TextButton(onClick = {
                    container.transactions.delete(txnId)
                    container.autoSync.segnala()
                    confermaCancellazione = false
                    onIndietro()
                }) { Text("Elimina", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confermaCancellazione = false }) { Text("Annulla") }
            },
        )
    }

    // In un giroconto le due righe si annullano - e' proprio la sua regola - e
    // sommarle darebbe zero. Quello che si e' spostato e' una delle due.
    val totale =
        if (movimento.kind == TxnKind.TRANSFER)
            movimento.lines.firstOrNull { it.amount < 0 }?.effectiveBase ?: 0
        else movimento.lines.sumOf { it.effectiveBase }
    val entrata = movimento.kind == TxnKind.INCOME
    val prima = movimento.lines.firstOrNull()

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(top = 24.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onIndietro) { Text("Chiudi") }
                Text(
                    when (movimento.kind) {
                        TxnKind.INCOME -> "Entrata"
                        TxnKind.TRANSFER -> "Giroconto"
                        TxnKind.ADJUSTMENT -> "Rettifica"
                        else -> "Spesa"
                    },
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.size(72.dp))
            }

            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Spacer(Modifier.height(18.dp))
                Box(Modifier.fillMaxWidth(), Alignment.Center) {
                    Text(
                        importo(abs(totale)),
                        fontSize = 44.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        color = when (movimento.kind) {
                            TxnKind.INCOME -> verde()
                            TxnKind.TRANSFER -> MaterialTheme.colorScheme.onSurface
                            else -> MaterialTheme.colorScheme.error
                        },
                    )
                }
                Text(
                    if (movimento.lines.size > 1) "in ${movimento.lines.size} voci" else " ",
                    Modifier.fillMaxWidth(),
                    style = MaterialTheme.typography.labelSmall,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Spacer(Modifier.height(10.dp))
                Card(Modifier.fillMaxWidth()) {
                    Column {
                        if (movimento.kind == TxnKind.TRANSFER) {
                            VoceLetta("Da", conti[prima?.accountId].orEmpty())
                            HorizontalDivider(Modifier.padding(horizontal = 14.dp))
                            VoceLetta("A", conti[movimento.lines.getOrNull(1)?.accountId].orEmpty())
                        } else {
                            VoceLetta(
                                "Conto",
                                movimento.lines.map { conti[it.accountId].orEmpty() }
                                    .distinct().joinToString(", "),
                            )
                            HorizontalDivider(Modifier.padding(horizontal = 14.dp))
                            VoceLetta(
                                "Categoria",
                                movimento.lines.mapNotNull { categorie[it.categoryId] }
                                    .distinct().joinToString(", ").ifBlank { "—" },
                            )
                        }
                        HorizontalDivider(Modifier.padding(horizontal = 14.dp))
                        VoceLetta("Data", dataEstesa(movimento.date))
                        if (movimento.note.isNotBlank()) {
                            HorizontalDivider(Modifier.padding(horizontal = 14.dp))
                            VoceLetta("Nota", movimento.note)
                        }
                        // I tag non sono una riga di testo come le altre: sono
                        // pastiglie colorate, e messi in fila con una virgola
                        // in mezzo si leggerebbero come una nota lunga.
                        if (etichette.isNotEmpty()) {
                            HorizontalDivider(Modifier.padding(horizontal = 14.dp))
                            Row(
                                Modifier.fillMaxWidth().padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    "Tag",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(Modifier.width(12.dp))
                                FilaTag(etichette, modifier = Modifier.weight(1f, fill = false))
                            }
                        }
                    }
                }

                // Le voci di un movimento diviso. Non quando e' un rimborso:
                // li' le stesse cifre le racconta gia' la scheda sotto, e con
                // dentro a cosa servivano. Due elenchi identici uno sull'altro
                // fanno solo chiedere quale dei due si stia guardando.
                if (movimento.lines.size > 1 && movimento.kind != TxnKind.TRANSFER &&
                    rimborsate.isEmpty()
                ) {
                    Spacer(Modifier.height(12.dp))
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(vertical = 6.dp)) {
                            Text(
                                "Le voci",
                                Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            HorizontalDivider(Modifier.padding(horizontal = 14.dp))
                            movimento.lines.forEach { riga ->
                                RigaLetta(
                                    titolo = riga.note?.takeIf { it.isNotBlank() }
                                        ?: categorie[riga.categoryId]
                                        ?: "(senza descrizione)",
                                    sotto = listOfNotNull(
                                        categorie[riga.categoryId]
                                            ?.takeIf { !riga.note.isNullOrBlank() },
                                        conti[riga.accountId],
                                    ).joinToString(" · "),
                                    valore = abs(riga.amount),
                                    entrata = entrata,
                                )
                            }
                        }
                    }
                }

                if (rimborsate.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    SchedaSpeseRimborsate(
                        rimborsate = rimborsate,
                        totale = abs(totale),
                        onApriSpesa = onApriAltro,
                    )
                }

                credito?.let { c ->
                    Spacer(Modifier.height(12.dp))
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp)) {
                            Text("Da farsi rimborsare", fontWeight = FontWeight.Medium)
                            Text(
                                buildString {
                                    append("${c.personName} ti deve ${importo(c.expected)}")
                                    if (c.settled > 0) {
                                        append(", rientrati ${importo(c.settled)}")
                                    }
                                    append(if (c.isOpen) "." else " · chiuso.")
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
            }

            Button(
                onClick = onModifica,
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text("Modifica") }
            TextButton(
                onClick = { confermaCancellazione = true },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Elimina", color = MaterialTheme.colorScheme.error) }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun VoceLetta(etichetta: String, valore: String) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            etichetta,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            valore.ifBlank { "—" },
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun RigaLetta(titolo: String, sotto: String, valore: Long, entrata: Boolean) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(titolo, style = MaterialTheme.typography.bodyMedium)
            if (sotto.isNotBlank()) {
                Text(
                    sotto,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Text(
            importo(valore),
            fontFamily = FontFamily.Monospace,
            style = MaterialTheme.typography.bodyMedium,
            color = if (entrata) verde() else MaterialTheme.colorScheme.onSurface,
        )
    }
}
