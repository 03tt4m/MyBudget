package it.mybudget.next.schermate

import it.mybudget.ui.*

import it.mybudget.next.Contenitore
import it.mybudget.next.ui.*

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.mybudget.core.home.TxnRow
import it.mybudget.core.home.oggi
import it.mybudget.core.model.TxnKind
import it.mybudget.core.search.SearchFilters
import it.mybudget.core.search.SearchIndex
import it.mybudget.core.search.SearchOutcome
import it.mybudget.core.search.SearchService

@Composable
fun RicercaScreen(
    container: Contenitore,
    onChiudi: () -> Unit,
    onApriTransazione: (String) -> Unit,
) {
    var filtri by remember { mutableStateOf(SearchFilters()) }
    var testoQuery by remember { mutableStateOf("") }
    var daImporto by remember { mutableStateOf("") }
    var aImporto by remember { mutableStateOf("") }
    var pannelloAperto by remember { mutableStateOf(false) }

    val dataOggi = remember { oggi() }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // Cresce a ogni eliminazione: l'indice di ricerca si rilegge e i risultati si aggiornano.
    var revisione by remember { mutableStateOf(0) }
    var scelti by remember { mutableStateOf(emptySet<String>()) }
    var confermaElimina by remember { mutableStateOf(false) }

    // Indice di ricerca e risultati
    val indice by produceState(
        initialValue = SearchIndex(emptyList(), emptyMap()),
        filtri.accountIds, filtri.range, revisione,
    ) {
        withContext(Dispatchers.IO) {
            value = container.ricerca.index(dataOggi, filtri.accountIds, filtri.range)
        }
    }

    val esito: SearchOutcome = remember(indice, filtri) {
        container.ricerca.filtra(indice, filtri)
    }

    val perGiorno: List<Pair<Long, List<TxnRow>>> = remember(esito.rows) {
        esito.rows.groupBy { it.date }.toList().sortedByDescending { it.first }
    }

    if (confermaElimina && scelti.isNotEmpty()) {
        val quanti = scelti.size
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confermaElimina = false },
            title = { Text(if (quanti == 1) "Eliminare il movimento?" else "Eliminare i $quanti movimenti selezionati?") },
            text = { Text("Spariscono dagli elenchi e dai totali. L'operazione non si annulla.") },
            confirmButton = {
                Button(onClick = {
                    val ids = scelti
                    confermaElimina = false
                    scope.launch {
                        withContext(Dispatchers.IO) { ids.forEach { container.transazioni.delete(it) } }
                        scelti = emptySet()
                        revisione++
                        container.store.invalida()
                    }
                }) { Text(if (quanti == 1) "Elimina" else "Elimina tutti") }
            },
            dismissButton = { TextButton(onClick = { confermaElimina = false }) { Text("Annulla") } },
        )
    }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            // Header
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onChiudi) { Text("‹  Home") }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        "Ricerca Movimenti",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { pannelloAperto = !pannelloAperto }) {
                        Text(if (pannelloAperto) "Nascondi Filtri" else "Filtri Avanzati (${filtri.quantiFiltri})")
                    }
                    if (!filtri.vuoti) {
                        TextButton(onClick = {
                            filtri = SearchFilters()
                            testoQuery = ""
                            daImporto = ""
                            aImporto = ""
                        }) {
                            Text("Azzera Filtri")
                        }
                    }
                }
            }

            // Barra di ricerca rapida
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = testoQuery,
                    onValueChange = {
                        testoQuery = it
                        filtri = filtri.copy(text = it)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Cerca per nota, categoria, conto, persona o tag...") },
                    singleLine = true,
                )
            }

            // Pannello Filtri Avanzati (se aperto)
            if (pannelloAperto) {
                Card(
                    Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 8.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            // Filtro Tipo
                            Column(Modifier.weight(1f)) {
                                Text("Tipo Movimento", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.height(4.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    FilterChip(
                                        selected = filtri.kinds.isEmpty(),
                                        onClick = { filtri = filtri.copy(kinds = emptySet()) },
                                        label = { Text("Tutti") },
                                    )
                                    FilterChip(
                                        selected = TxnKind.EXPENSE in filtri.kinds,
                                        onClick = {
                                            filtri = filtri.copy(
                                                kinds = if (TxnKind.EXPENSE in filtri.kinds) filtri.kinds - TxnKind.EXPENSE else filtri.kinds + TxnKind.EXPENSE,
                                            )
                                        },
                                        label = { Text("Uscite") },
                                    )
                                    FilterChip(
                                        selected = TxnKind.INCOME in filtri.kinds,
                                        onClick = {
                                            filtri = filtri.copy(
                                                kinds = if (TxnKind.INCOME in filtri.kinds) filtri.kinds - TxnKind.INCOME else filtri.kinds + TxnKind.INCOME,
                                            )
                                        },
                                        label = { Text("Entrate") },
                                    )
                                    FilterChip(
                                        selected = TxnKind.TRANSFER in filtri.kinds,
                                        onClick = {
                                            filtri = filtri.copy(
                                                kinds = if (TxnKind.TRANSFER in filtri.kinds) filtri.kinds - TxnKind.TRANSFER else filtri.kinds + TxnKind.TRANSFER,
                                            )
                                        },
                                        label = { Text("Giroconti") },
                                    )
                                }
                            }

                            // Filtro Importo Da / A
                            Column(Modifier.weight(1f)) {
                                Text("Importo (€)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.height(4.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = daImporto,
                                        onValueChange = {
                                            daImporto = it
                                            val cents = leggiImporto(it)
                                            filtri = filtri.copy(minAmount = cents)
                                        },
                                        placeholder = { Text("Da") },
                                        modifier = Modifier.weight(1f),
                                        singleLine = true,
                                    )
                                    OutlinedTextField(
                                        value = aImporto,
                                        onValueChange = {
                                            aImporto = it
                                            val cents = leggiImporto(it)
                                            filtri = filtri.copy(maxAmount = cents)
                                        },
                                        placeholder = { Text("A") },
                                        modifier = Modifier.weight(1f),
                                        singleLine = true,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(Modifier.padding(top = 8.dp))

            // Risultati e Riepilogo
            if (filtri.vuoti) {
                Box(Modifier.fillMaxSize(), Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("🔍", fontSize = 36.sp)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Scrivi una parola o attiva un filtro per cercare tra tutti i movimenti",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 28.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // KPI Card Risultati
                    item {
                        Card(
                            Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column {
                                    Text(
                                        "${esito.quanti} movimenti trovati",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        "Entrate: +${importo(esito.entrate)} · Uscite: -${importo(esito.uscite)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                val netto = esito.saldo
                                Column(horizontalAlignment = Alignment.End) {
                                    Text("Risultato Netto", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        importoConSegno(netto),
                                        style = MaterialTheme.typography.titleLarge,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        color = if (netto >= 0) MaterialTheme.soldi.entrata else MaterialTheme.soldi.uscita,
                                    )
                                }
                            }
                        }
                    }

                    // Selezione multipla: spuntare più risultati ed eliminarli in blocco.
                    if (esito.rows.isNotEmpty()) {
                        item(key = "selezione") {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (scelti.isEmpty()) {
                                    Text("Spunta i movimenti per eliminarli insieme.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    TextButton(onClick = { scelti = esito.rows.map { it.txnId }.toSet() }) { Text("Seleziona tutti (${esito.rows.size})") }
                                } else {
                                    Text("${scelti.size} selezionati", fontWeight = FontWeight.Medium)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        TextButton(onClick = { scelti = esito.rows.map { it.txnId }.toSet() }) { Text("Tutti") }
                                        TextButton(onClick = { scelti = emptySet() }) { Text("Nessuno") }
                                        Button(
                                            onClick = { confermaElimina = true },
                                            colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                                        ) { Text("Elimina (${scelti.size})") }
                                    }
                                }
                            }
                        }
                    }
                    if (esito.rows.isEmpty()) {
                        item {
                            Box(Modifier.fillMaxWidth().padding(top = 40.dp), Alignment.Center) {
                                Text("Nessun movimento corrisponde ai criteri di ricerca", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    } else {
                        perGiorno.forEach { (epochDay, righeGiorno) ->
                            val subtotaleGiorno = righeGiorno.sumOf { it.amountBase }
                            item(key = "hdr_${epochDay}") {
                                Row(
                                    Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        etichettaGiornoIntelligente(epochDay, dataOggi),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    if (subtotaleGiorno != 0L) {
                                        Text(
                                            importoConSegno(subtotaleGiorno),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (subtotaleGiorno > 0) MaterialTheme.soldi.entrata else MaterialTheme.soldi.uscita,
                                        )
                                    }
                                }
                            }

                            items(righeGiorno, key = { it.txnId }) { riga ->
                                Card(
                                    Modifier.fillMaxWidth().clickable { onApriTransazione(riga.txnId) },
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
                                ) {
                                    Row(
                                        Modifier.fillMaxWidth().padding(14.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        androidx.compose.material3.Checkbox(
                                            checked = riga.txnId in scelti,
                                            onCheckedChange = { sel -> scelti = if (sel) scelti + riga.txnId else scelti - riga.txnId },
                                        )
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                riga.note?.takeIf { it.isNotBlank() } ?: "(senza nota)",
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                            val vociTesto = "${riga.lineIds.size} voci".takeIf { riga.lineIds.size > 1 }
                                            Text(
                                                listOfNotNull(
                                                    riga.accountName.takeIf { it.isNotBlank() },
                                                    riga.categoryName,
                                                    vociTesto,
                                                ).joinToString(" · "),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            if (riga.tags.isNotEmpty()) {
                                                Spacer(Modifier.height(4.dp))
                                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    riga.tags.forEach { tag ->
                                                        Box(
                                                            Modifier.clip(RoundedCornerShape(4.dp))
                                                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                                                .padding(horizontal = 6.dp, vertical = 2.dp),
                                                        ) {
                                                            Text(tag.name, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                        }
                                                    }
                                                }
                                            }
                                        }

                                        Text(
                                            importoConSegno(riga.amountBase),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                            color = if (riga.amountBase >= 0) MaterialTheme.soldi.entrata else MaterialTheme.soldi.uscita,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}




