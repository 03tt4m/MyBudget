package it.mybudget.android

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import it.mybudget.core.home.oggi
import it.mybudget.core.model.TxnKind
import it.mybudget.core.search.SearchFilters
import it.mybudget.core.search.SearchIndex
import it.mybudget.core.search.SearchOutcome

/**
 * Quello che si e' chiesto, tenuto **fuori** dalla schermata.
 *
 * Aprendo un movimento trovato, la ricerca esce dalla composizione: se lo stato
 * stesse dentro, tornare indietro riporterebbe a una schermata vuota, con la
 * ricerca da riscrivere da capo. Ed e' il gesto piu' frequente che ci sia qui
 * dentro - si cerca proprio per aprire qualcosa.
 *
 * [da] e [a] restano testo e non numeri: chi sta scrivendo "1," non ha ancora
 * sbagliato, e cancellargli sotto le dita quello che ha scritto e' il modo piu'
 * rapido di far chiudere la ricerca.
 */
data class StatoRicerca(
    val filtri: SearchFilters = SearchFilters(),
    val da: String = "",
    val a: String = "",
    val pannello: Boolean = false,
)

/**
 * Cercare fra i movimenti, su tutto lo storico.
 *
 * La home risponde a "com'e' andato questo mese"; qui si risponde a "quanto ho
 * speso in farmacia da quando esiste questo archivio", che e' una domanda
 * diversa e non si fa scorrendo cinque anni un mese alla volta.
 *
 * I filtri stanno chiusi dietro una riga che dice quanti ne sono accesi. Aperti
 * sempre, occuperebbero mezzo schermo per la ricerca piu' frequente, che e'
 * scrivere due parole e basta.
 *
 * Chi non ha ancora chiesto niente non vede un elenco: duemila movimenti che
 * compaiono da soli non sono un risultato, sono cinque anni di storico da
 * scorrere per sbaglio.
 */
@Composable
fun SchermataRicerca(
    container: AppContainer,
    stato: StatoRicerca,
    onStato: (StatoRicerca) -> Unit,
    /** Cambia dopo un salvataggio: lo storico va riletto, non e' piu' quello. */
    revisione: Int,
    onIndietro: () -> Unit,
    onApriTransazione: (String) -> Unit,
) {
    val filtri = stato.filtri
    fun cambia(nuovi: SearchFilters) = onStato(stato.copy(filtri = nuovi))

    val dataOggi = remember { oggi() }
    val conti = remember { container.accounts.activeAccountViews() }
    val etichette = remember { container.categories.tags(includeArchived = true) }
    val persone = remember { container.claims.people(includeArchived = true) }

    // Lo storico si rilegge in background solo quando cambia cosa leggere - il conto, periodo - e non
    // a ogni lettera scritta
    val indice by produceState(
        initialValue = SearchIndex(emptyList(), emptyMap()),
        filtri.accountIds, filtri.range, revisione,
    ) {
        withContext(Dispatchers.IO) {
            value = container.search.index(dataOggi, filtri.accountIds, filtri.range)
        }
    }
    val esito = remember(indice, filtri) { container.search.filtra(indice, filtri) }

    BackHandler(enabled = true) { onIndietro() }

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            IntestazioneSelettore("Cerca", onIndietro)
            CasellaRicerca(filtri.text, etichetta = "Nota, categoria, conto o tag") {
                cambia(filtri.copy(text = it))
            }

            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth().clickable { onStato(stato.copy(pannello = !stato.pannello)) }
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    when (filtri.quantiFiltri) {
                        0 -> "Filtri"
                        1 -> "Filtri · 1 acceso"
                        else -> "Filtri · ${filtri.quantiFiltri} accesi"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = if (filtri.quantiFiltri > 0) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (filtri.quantiFiltri > 0) {
                        TextButton(onClick = {
                            onStato(
                                StatoRicerca(
                                    filtri = SearchFilters(text = filtri.text),
                                    pannello = stato.pannello,
                                )
                            )
                        }) { Text("Azzera") }
                    }
                    Text(
                        if (stato.pannello) "▴" else "▾",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            AnimatedVisibility(visible = stato.pannello) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp)) {
                        GruppoFiltro("Tipo") {
                            listOf(
                                TxnKind.EXPENSE to "Spese",
                                TxnKind.INCOME to "Entrate",
                                TxnKind.TRANSFER to "Giroconti",
                            ).forEach { (tipo, nome) ->
                                Spunta(nome, tipo in filtri.kinds) {
                                    cambia(filtri.copy(kinds = filtri.kinds.giraDentro(tipo)))
                                }
                            }
                        }

                        HorizontalDivider(Modifier.padding(vertical = 10.dp))
                        Text(
                            "Importo",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CampoImporto("da", stato.da, Modifier.weight(1f)) {
                                onStato(
                                    stato.copy(
                                        da = it,
                                        filtri = filtri.copy(minAmount = leggiImporto(it)),
                                    )
                                )
                            }
                            CampoImporto("a", stato.a, Modifier.weight(1f)) {
                                onStato(
                                    stato.copy(
                                        a = it,
                                        filtri = filtri.copy(maxAmount = leggiImporto(it)),
                                    )
                                )
                            }
                        }
                        Text(
                            "Guarda la cifra e non il segno: “da 50 a 100” trova sia una " +
                                "spesa sia un'entrata di quell'ordine.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        if (etichette.isNotEmpty()) {
                            HorizontalDivider(Modifier.padding(vertical = 10.dp))
                            GruppoFiltro("Tag") {
                                etichette.forEach { tag ->
                                    Spunta(tag.name, tag.id in filtri.tagIds) {
                                        cambia(
                                            filtri.copy(tagIds = filtri.tagIds.giraDentro(tag.id))
                                        )
                                    }
                                }
                            }
                        }

                        if (persone.isNotEmpty()) {
                            HorizontalDivider(Modifier.padding(vertical = 10.dp))
                            GruppoFiltro("Persona") {
                                persone.forEach { persona ->
                                    Spunta(persona.name, persona.id in filtri.personIds) {
                                        cambia(
                                            filtri.copy(
                                                personIds =
                                                    filtri.personIds.giraDentro(persona.id)
                                            )
                                        )
                                    }
                                }
                            }
                        }

                        HorizontalDivider(Modifier.padding(vertical = 10.dp))
                        GruppoFiltro("Conto") {
                            conti.forEach { conto ->
                                Spunta(conto.name, conto.id in filtri.accountIds) {
                                    cambia(
                                        filtri.copy(
                                            accountIds = filtri.accountIds.giraDentro(conto.id)
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            if (filtri.vuoti) {
                Box(Modifier.fillMaxSize().padding(bottom = 80.dp), Alignment.Center) {
                    Text(
                        "Scrivi qualcosa, o accendi un filtro.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                Totali(esito)
                Spacer(Modifier.height(6.dp))
                val perGiorno = remember(esito.rows) {
                    esito.rows.groupBy { it.date }.toList().sortedByDescending { it.first }
                }
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (esito.rows.isEmpty()) {
                        item { NessunRisultato("Nessun movimento risponde a questa ricerca.") }
                    } else {
                        perGiorno.forEach { (giorno, righeGiorno) ->
                            val subtotaleGiorno = righeGiorno.sumOf { it.amountBase }
                            item(key = "hdr_${giorno}") {
                                IntestazioneGiorno(
                                    epochDay = giorno,
                                    oggi = dataOggi,
                                    subtotale = subtotaleGiorno,
                                )
                            }
                            items(righeGiorno, key = { it.txnId }) { riga ->
                                RigaTrovata(riga) { onApriTransazione(riga.txnId) }
                            }
                        }
                    }
                    if (esito.troncato) {
                        item {
                            Text(
                                "Sono disegnati i primi ${esito.rows.size} dei " +
                                    "${esito.quanti} trovati. I totali qui sopra li " +
                                    "contano tutti.",
                                Modifier.padding(vertical = 12.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Quanto pesa quello che si e' trovato.
 *
 * E' meta' del motivo per cui si cerca: "quanto ho speso in farmacia in cinque
 * anni" non si risponde con un elenco, si risponde con un numero.
 */
@Composable
private fun Totali(esito: SearchOutcome) {
    Card(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                movimenti(esito.quanti),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (esito.uscite > 0) {
                    Text(
                        "−${importo(esito.uscite)}",
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (esito.uscite > 0 && esito.entrate > 0) Spacer(Modifier.width(12.dp))
                if (esito.entrate > 0) {
                    Text(
                        "+${importo(esito.entrate)}",
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodyMedium,
                        color = verde(),
                    )
                }
            }
        }
    }
}

/** Un movimento trovato: cosa era, quando, e quanto. */
@Composable
private fun RigaTrovata(
    riga: it.mybudget.core.home.TxnRow,
    onClick: () -> Unit,
) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(
            Modifier.padding(14.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    riga.note?.takeIf { it.isNotBlank() } ?: "(senza nota)",
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    listOfNotNull(
                        dataItaliana(riga.date),
                        riga.accountName.takeIf { it.isNotBlank() },
                        riga.categoryName,
                        "giroconto".takeIf { riga.kind == TxnKind.TRANSFER },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (riga.tags.isNotEmpty()) {
                    Spacer(Modifier.height(5.dp))
                    FilaTag(riga.tags, piccola = true)
                }
            }
            Spacer(Modifier.width(10.dp))
            Text(
                importo(kotlin.math.abs(riga.amountBase)),
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                color = when {
                    riga.kind == TxnKind.TRANSFER -> MaterialTheme.colorScheme.onSurfaceVariant
                    riga.amountBase > 0 -> verde()
                    else -> MaterialTheme.colorScheme.onSurface
                },
            )
        }
    }
}

/** Un gruppo di spunte con la sua etichetta, che va a capo quando non ci sta. */
@Composable
private fun GruppoFiltro(titolo: String, contenuto: @Composable () -> Unit) {
    Text(titolo, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
    Spacer(Modifier.height(6.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { contenuto() }
}

@Composable
private fun Spunta(nome: String, presa: Boolean, onCambia: () -> Unit) {
    FilterChip(selected = presa, onClick = onCambia, label = { Text(nome) })
}

@Composable
private fun CampoImporto(
    etichetta: String,
    valore: String,
    modifier: Modifier = Modifier,
    onCambia: (String) -> Unit,
) {
    OutlinedTextField(
        value = valore,
        onValueChange = onCambia,
        label = { Text(etichetta) },
        singleLine = true,
        modifier = modifier,
        suffix = { Text("€") },
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Decimal,
            imeAction = ImeAction.Done,
        ),
    )
}

/**
 * Aggiunge o toglie una voce da un insieme di filtri.
 *
 * Toccare una spunta gia' presa la toglie: e' l'unico modo di disfare una
 * scelta senza un secondo comando accanto a ognuna.
 */
private fun <T> Set<T>.giraDentro(voce: T): Set<T> =
    if (voce in this) this - voce else this + voce
