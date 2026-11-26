package it.mybudget.android

import it.mybudget.ui.*

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import kotlinx.coroutines.flow.Flow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import it.mybudget.core.home.oggi
import it.mybudget.core.home.Period
import it.mybudget.core.home.PeriodSelection
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import it.mybudget.core.model.TxnKind
import it.mybudget.core.search.SearchFilters
import it.mybudget.core.search.SearchIndex
import it.mybudget.core.search.SearchService
import it.mybudget.core.home.DateRange
import kotlinx.datetime.LocalDate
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
    /** Falso: l'elenco del periodo. Vero: la ricerca con i filtri, aperta dalla lente. */
    val cercando: Boolean = false,
    /** Il periodo scelto fra i filtri della ricerca: nullo vuol dire tutto lo storico. */
    val periodoFiltro: PeriodSelection? = null,
)

/**
 * Lo storico su cui si cerca. Si rilegge solo quando cambia cosa leggere (i
 * conti, il periodo) e non a ogni lettera scritta: il filtro sul testo si fa
 * dopo, in memoria.
 */
class DatiRicerca(versione: Flow<Long>, private val ricerca: SearchService) :
    DatiSchermata<DatiRicerca.Richiesta?, SearchIndex>(versione, null, SearchIndex(emptyList(), emptyMap())) {
    data class Richiesta(val oggi: LocalDate, val conti: Set<String>, val periodo: DateRange?, val revisione: Int)

    override fun carica(p: Richiesta?): SearchIndex =
        if (p == null) SearchIndex(emptyList(), emptyMap()) else ricerca.index(p.oggi, p.conti, p.periodo)
}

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
    /** Elimina in blocco i movimenti scelti: chi la compone scrive e aggiorna le schermate. */
    onEliminaTransazioni: (Set<String>) -> Unit,
    /** Aggiunge i tag ai movimenti scelti; restituisce quanti ne ha toccati. */
    onAggiungiTag: ((Set<String>, Set<String>) -> Int)? = null,
    /** Lo stesso periodo della home: cambiandolo qui cambia anche lì. */
    periodo: PeriodSelection = PeriodSelection.Calendar(Period.MONTH),
    onPeriodo: (PeriodSelection) -> Unit = {},
) {
    fun cambia(nuovi: SearchFilters) = onStato(stato.copy(filtri = nuovi))

    val dataOggi = remember { oggi() }
    // Senza la lente si guarda il periodo, come un estratto: spese ed entrate,
    // senza giroconti, che spostano soldi ma non dicono dove sono andati.
    val filtri = if (stato.cercando) stato.filtri.copy(range = stato.periodoFiltro?.range(dataOggi))
    else SearchFilters(kinds = setOf(TxnKind.EXPENSE, TxnKind.INCOME), range = periodo.range(dataOggi))
    var scegliIntervallo by remember { mutableStateOf(false) }
    val conti = remember { container.accounts.activeAccountViews() }
    val etichette = remember { container.categories.tags(includeArchived = true) }
    val persone = remember { container.claims.people(includeArchived = true) }

    // Lo storico si rilegge in background solo quando cambia cosa leggere - il conto, periodo - e non
    // a ogni lettera scritta
    val dati = datiSchermata(DatiRicerca::class.java) { DatiRicerca(it, container.search) }
    val indice by dati.osserva(DatiRicerca.Richiesta(dataOggi, filtri.accountIds, filtri.range, revisione))
    val esito = remember(indice, filtri) { container.search.filtra(indice, filtri) }

    // I movimenti scelti con la pressione lunga, per eliminarli insieme.
    var selezione by rememberSelezione(esito.rows) { r -> r.map { it.txnId } }
    var confermaElimina by remember { mutableStateOf(false) }
    var scegliTag by remember { mutableStateOf(false) }

    if (scegliTag && onAggiungiTag != null) {
        SelettoreTagInBlocco(etichette, selezione, onAggiungiTag) { cambiati ->
            if (cambiati) selezione = emptySet()
            scegliTag = false
        }
        return
    }

    fun indietro() = when {
        selezione.isNotEmpty() -> selezione = emptySet()
        stato.cercando -> onStato(stato.copy(cercando = false))
        else -> onIndietro()
    }
    BackHandler(enabled = true) { indietro() }

    if (scegliIntervallo) {
        val corrente = (stato.periodoFiltro ?: periodo).range(dataOggi)
        DialogoIntervallo(
            daIniziale = corrente.from,
            aIniziale = corrente.to,
            onAnnulla = { scegliIntervallo = false },
            onScelto = { da, a ->
                scegliIntervallo = false
                onStato(stato.copy(periodoFiltro = PeriodSelection.Custom(da, a)))
            },
        )
    }

    if (confermaElimina && selezione.isNotEmpty()) {
        val quanti = selezione.size
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confermaElimina = false },
            title = { Text(if (quanti == 1) "Eliminare il movimento?" else "Eliminare i $quanti movimenti selezionati?") },
            text = { Text("Spariscono dagli elenchi e dai totali. L'operazione non si annulla.") },
            confirmButton = {
                TextButton(onClick = { onEliminaTransazioni(selezione); selezione = emptySet(); confermaElimina = false }) {
                    Text("Elimina", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confermaElimina = false }) { Text("Annulla") } },
        )
    }

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            IntestazioneSelettore(
                if (stato.cercando) "Cerca nei movimenti" else SezioneMenu.MOVIMENTI.titolo,
                onChiudi = { indietro() },
                conIndietro = false,
            ) {
                if (stato.cercando) {
                    IconButton(onClick = { onStato(stato.copy(cercando = false)) }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Chiudi la ricerca")
                    }
                } else {
                    IconButton(onClick = { onStato(stato.copy(cercando = true)) }) {
                        Icon(Icons.Rounded.Search, contentDescription = "Cerca")
                    }
                }
            }
            if (!stato.cercando) {
                PannelloPeriodo(periodo, dataOggi, onPeriodo)
            } else {
            CasellaRicerca(stato.filtri.text, etichetta = "Nota, categoria, conto o tag") {
                cambia(stato.filtri.copy(text = it))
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
                                stato.copy(
                                    filtri = SearchFilters(text = filtri.text),
                                    da = "", a = "", periodoFiltro = null,
                                )
                            )
                        }) { Text("Azzera") }
                    }
                    Icon(
                        if (stato.pannello) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            AnimatedVisibility(visible = stato.pannello) {
                // Con tanti tag e conti la scheda superava lo schermo e, dentro
                // una colonna fissa, non scorreva: ora ha un tetto e scorre da sé.
                val altezzaMassima = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.55f).dp
                Card(Modifier.fillMaxWidth().heightIn(max = altezzaMassima)) {
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(14.dp)) {
                        GruppoFiltro("Periodo") {
                            Spunta("Tutto lo storico", stato.periodoFiltro == null) {
                                onStato(stato.copy(periodoFiltro = null))
                            }
                            periodiFiltro.forEach { (nome, periodo) ->
                                Spunta(nome, stato.periodoFiltro == periodo) {
                                    onStato(stato.copy(periodoFiltro = if (stato.periodoFiltro == periodo) null else periodo))
                                }
                            }
                            val manuale = stato.periodoFiltro as? PeriodSelection.Custom
                            Spunta(manuale?.describe(dataOggi) ?: "Fra due date…", manuale != null) {
                                scegliIntervallo = true
                            }
                        }

                        HorizontalDivider(Modifier.padding(vertical = 10.dp))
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
                            val gruppi = remember(conti) {
                                conti.groupBy { it.typeId }.map { (id, lista) -> it.mybudget.core.account.AccountGroup(id, lista.first().typeName, lista) }
                            }
                            gruppi.forEach { gruppo ->
                                Text(
                                    gruppo.typeName.uppercase(),
                                    Modifier.padding(top = 8.dp, bottom = 4.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                gruppo.accounts.forEach { conto ->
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
                    if (esito.rows.isNotEmpty()) {
                        item(key = "selezione") {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (selezione.isEmpty()) {
                                    Text(
                                        "Tieni premuto un movimento per sceglierne più di uno.",
                                        Modifier.weight(1f),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    TextButton(onClick = { selezione = esito.rows.map { it.txnId }.toSet() }) { Text("Tutti") }
                                } else {
                                    Text("${selezione.size} selezionati", fontWeight = FontWeight.Medium)
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        TextButton(onClick = { selezione = esito.rows.map { it.txnId }.toSet() }) { Text("Tutti") }
                                        TextButton(onClick = { selezione = emptySet() }) { Text("Annulla") }
                                        if (onAggiungiTag != null) TextButton(onClick = { scegliTag = true }) { Text("Tag") }
                                        TextButton(onClick = { confermaElimina = true }) {
                                            Text("Elimina", color = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (esito.rows.isEmpty()) {
                        item { NessunRisultato(if (stato.cercando) "Nessun movimento risponde a questa ricerca." else "Nessuna spesa o entrata in questo periodo.") }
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
                                RigaTrovata(
                                    riga = riga,
                                    scelta = riga.txnId in selezione,
                                    inSelezione = selezione.isNotEmpty(),
                                    onLungo = { selezione = selezione + riga.txnId },
                                ) {
                                    if (selezione.isNotEmpty()) {
                                        selezione = if (riga.txnId in selezione) selezione - riga.txnId else selezione + riga.txnId
                                    } else onApriTransazione(riga.txnId)
                                }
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
    scelta: Boolean,
    inSelezione: Boolean,
    onLungo: () -> Unit,
    onClick: () -> Unit,
) {
    Card(
        Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLungo),
        colors = androidx.compose.material3.CardDefaults.cardColors(
            containerColor = if (scelta) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
        ),
    ) {
        Row(
            Modifier.padding(14.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (inSelezione) {
                androidx.compose.material3.Checkbox(checked = scelta, onCheckedChange = null, modifier = Modifier.padding(end = 12.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    riga.titolo(),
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
private val periodiFiltro: List<Pair<String, PeriodSelection>> = listOf(
    "Questo mese" to PeriodSelection.Calendar(Period.MONTH),
    "Mese scorso" to PeriodSelection.Calendar(Period.MONTH, -1),
    "Questo trimestre" to PeriodSelection.Calendar(Period.QUARTER),
    "Quest'anno" to PeriodSelection.Calendar(Period.YEAR),
    "Anno scorso" to PeriodSelection.Calendar(Period.YEAR, -1),
)

private fun <T> Set<T>.giraDentro(voce: T): Set<T> =
    if (voce in this) this - voce else this + voce


