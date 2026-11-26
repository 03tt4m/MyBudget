package it.mybudget.android

import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.ExpandMore
import it.mybudget.ui.*

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import it.mybudget.core.account.AccountService
import it.mybudget.core.account.AccountView
import it.mybudget.core.claim.ClaimResult
import it.mybudget.core.claim.ClaimService
import it.mybudget.core.claim.ClaimView
import it.mybudget.core.claim.PersonClaims
import it.mybudget.core.claim.PersonDraft
import it.mybudget.core.claim.SettlementGroup
import it.mybudget.core.home.oggi
import kotlinx.datetime.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/** I crediti aperti per persona, il totale da avere e i conti dove possono arrivare i soldi. */
class DatiCrediti(
    versione: Flow<Long>,
    private val crediti: ClaimService,
    private val conti: AccountService,
) : DatiSemplici<DatiCrediti.Stato>(versione, Stato(emptyList(), 0L, emptyList())) {
    data class Stato(val elenco: List<PersonClaims>, val totale: Long, val conti: List<AccountView>)

    override fun carica() = Stato(crediti.overview(), crediti.totalOutstanding(), conti.activeAccountViews())
}

/**
 * I crediti verso persone: chi ti deve dei soldi e per cosa.
 *
 * E' la funzione che manca di piu' rispetto a come l'app viene usata davvero:
 * 316 delle 596 entrate storiche sono rimborsi. In cima il totale, poi una
 * persona per volta con sotto le voci che lo compongono, perche' "Sabrina ti
 * deve 47 euro" e' inutile finche' non si sa di cosa.
 */
@Composable
fun SchermataCrediti(
    crediti: ClaimService,
    conti: AccountService,
    onApriTransazione: (String) -> Unit,
    onModificato: () -> Unit,
) {
    var personaInModifica by remember { mutableStateOf<PersonDraft?>(null) }
    var daSaldare by remember { mutableStateOf<ClaimView?>(null) }
    var problemi by remember { mutableStateOf<List<String>>(emptyList()) }
    // Tenendo premuto un credito si comincia a sceglierne piu' di uno, come
    // negli elenchi: chi ti restituisce tutto in una volta non deve registrare
    // cinque rimborsi separati.
    var selezione by remember { mutableStateOf(emptySet<String>()) }
    var saldaSelezione by remember { mutableStateOf(false) }

    // I conti si rileggono con i crediti perche' il rimborso appena registrato
    // ne cambia il saldo, e proporre il numero vecchio farebbe dubitare di
    // aver salvato.
    val dati = datiSchermata(DatiCrediti::class.java) { DatiCrediti(it, crediti, conti) }
    val stato by dati.osserva()
    val elenco = stato.elenco
    val totale = stato.totale
    val contiUtili = stato.conti

    fun aggiornato() {
        problemi = emptyList()
        onModificato()
    }

    // `personaInModifica` non serve qui: e' un AlertDialog, e la sua finestra
    // intercetta gia' da sola il tasto indietro tramite onDismissRequest, che
    // ora controlla anche se c'e' qualcosa da perdere prima di chiudere.
    BackHandler(enabled = daSaldare != null || selezione.isNotEmpty()) {
        when {
            daSaldare != null -> daSaldare = null
            else -> selezione = emptySet()
        }
    }

    val scelti = remember(selezione, elenco) {
        elenco.flatMap { it.open }.filter { it.id in selezione }
    }

    personaInModifica?.let { modulo ->
        DialogoPersona(
            draft = modulo,
            onAnnulla = { personaInModifica = null },
            onSalva = { nuova ->
                val esito = if (nuova.id == null) crediti.createPerson(nuova)
                else crediti.updatePerson(nuova)
                when (esito) {
                    is ClaimResult.Saved -> { personaInModifica = null; aggiornato(); emptyList() }
                    is ClaimResult.Invalid -> esito.problems
                }
            },
        )
    }

    val inSaldatura = daSaldare?.let { listOf(it) } ?: scelti.takeIf { saldaSelezione }
    if (inSaldatura != null && inSaldatura.isNotEmpty()) {
        DialogoSaldatura(
            crediti = inSaldatura,
            conti = contiUtili,
            onAnnulla = { daSaldare = null; saldaSelezione = false },
            onSalda = { quanto, contoId, data ->
                val esito = crediti.settleMany(inSaldatura.map { it.id }, quanto, data, contoId)
                when (esito) {
                    is ClaimResult.Saved -> {
                        daSaldare = null
                        saldaSelezione = false
                        selezione = emptySet()
                        aggiornato()
                        emptyList()
                    }
                    is ClaimResult.Invalid -> { problemi = esito.problems; esito.problems }
                }
            },
        )
    }

    Scaffold(
        floatingActionButton = {
            if (selezione.isEmpty()) {
                FloatingActionButton(
                    onClick = { personaInModifica = PersonDraft(name = "") },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Nuova persona", Modifier.size(28.dp))
                }
            }
        },
        bottomBar = {
            if (scelti.isNotEmpty()) {
                Surface(tonalElevation = 3.dp) {
                    Row(
                        Modifier.fillMaxWidth().padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(
                                "${scelti.size} scelti",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                importo(scelti.sumOf { it.remaining }),
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { selezione = emptySet() }) { Text("Annulla") }
                            Spacer(Modifier.width(4.dp))
                            Button(onClick = { saldaSelezione = true }) { Text("Ho ricevuto") }
                        }
                    }
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize()) {
            BarraSuperiore(titolo = SezioneMenu.CREDITI.titolo)

            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp, end = 16.dp,
                    top = 8.dp, bottom = padding.calculateBottomPadding() + 96.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(18.dp)) {
                            Text(
                                "TI DEVONO IN TUTTO",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                importo(totale),
                                style = MaterialTheme.typography.headlineMedium,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                                color = if (totale > 0) verde() else MaterialTheme.colorScheme.onSurface,
                            )
                            val aperti = elenco.sumOf { it.open.size }
                            if (aperti > 0) {
                                val quante = elenco.count { it.person.outstanding > 0 }
                                Text(
                                    "$aperti " + (if (aperti == 1) "credito aperto" else "crediti aperti") +
                                        " · $quante " + (if (quante == 1) "persona" else "persone"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                if (problemi.isNotEmpty()) {
                    item {
                        Box(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.errorContainer).padding(12.dp)
                        ) {
                            Text(
                                problemi.joinToString("\n"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                }

                if (elenco.isEmpty()) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(vertical = 40.dp), Alignment.Center) {
                            Text(
                                "Nessuna persona. Il + qui sotto ne aggiunge una,\n" +
                                    "poi la spesa si marca “da farsi rimborsare” dall'editor.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                        }
                    }
                }

                items(elenco, key = { it.person.id }) { persona ->
                    SchedaPersona(
                        persona = persona,
                        selezione = selezione,
                        onSeleziona = { credito ->
                            selezione = if (credito.id in selezione) selezione - credito.id
                            else selezione + credito.id
                        },
                        onModifica = {
                            personaInModifica = PersonDraft(
                                it.person.id, it.person.name, it.person.notes, it.person.color,
                            )
                        },
                        onArchivia = { p, archivia ->
                            val esito = crediti.setPersonArchived(p.person.id, archivia)
                            when (esito) {
                                is ClaimResult.Saved -> aggiornato()
                                is ClaimResult.Invalid -> problemi = esito.problems
                            }
                        },
                        onSalda = { daSaldare = it },
                        onRinuncia = { crediti.waive(it.id); aggiornato() },
                        onRiapri = { crediti.reopen(it.id); aggiornato() },
                        onApriMovimento = onApriTransazione,
                    )
                }
            }
        }
    }
}

@Composable
private fun SchedaPersona(
    persona: PersonClaims,
    selezione: Set<String>,
    onSeleziona: (ClaimView) -> Unit,
    onModifica: (PersonClaims) -> Unit,
    onArchivia: (PersonClaims, Boolean) -> Unit,
    onSalda: (ClaimView) -> Unit,
    onRinuncia: (ClaimView) -> Unit,
    onRiapri: (ClaimView) -> Unit,
    onApriMovimento: (String) -> Unit,
) {
    var aperta by remember { mutableStateOf(persona.person.outstanding > 0) }
    var mostraChiusi by remember { mutableStateOf(false) }
    val tinta = coloreDaHex(persona.person.color) ?: MaterialTheme.colorScheme.primary

    Card(Modifier.fillMaxWidth()) {
        Column {
            Row(
                Modifier.fillMaxWidth().clickable { aperta = !aperta }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(12.dp).clip(CircleShape).background(tinta))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        persona.person.name,
                        fontWeight = FontWeight.Medium,
                        color = if (persona.person.archived)
                            MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        buildList {
                            if (persona.open.isNotEmpty()) add("${persona.open.size} da rientrare")
                            if (persona.closed.isNotEmpty()) add("${persona.closed.size} chiusi")
                            if (persona.person.archived) add("archiviata")
                            if (isEmpty()) add("nessun credito")
                        }.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    importo(persona.person.outstanding),
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = if (persona.person.outstanding > 0) verde()
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                MenuPersona(
                    persona = persona,
                    onModifica = onModifica,
                    onArchivia = onArchivia,
                )
            }

            if (aperta) {
                HorizontalDivider(Modifier.padding(horizontal = 14.dp))
                persona.open.forEach { credito ->
                    RigaCredito(
                        credito = credito,
                        scelto = credito.id in selezione,
                        inSelezione = selezione.isNotEmpty(),
                        onSalda = { onSalda(credito) },
                        onRinuncia = { onRinuncia(credito) },
                        onRiapri = null,
                        onApri = {
                            if (selezione.isNotEmpty()) onSeleziona(credito)
                            else onApriMovimento(credito.txnId)
                        },
                        onLungo = { onSeleziona(credito) },
                        onVediRimborso = credito.settledByTxnId?.let {
                            { onApriMovimento(it) }
                        },
                    )
                }
                if (persona.open.isEmpty()) {
                    Text(
                        "Niente da farsi rimborsare.",
                        Modifier.padding(14.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (persona.closed.isNotEmpty()) {
                    Row(
                        Modifier.fillMaxWidth().clickable { mostraChiusi = !mostraChiusi }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            "${persona.closed.size} già chiusi",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            if (mostraChiusi) "Nascondi" else "Mostra",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    if (mostraChiusi) {
                        persona.groups.forEach { gruppo ->
                            GruppoRimborso(
                                gruppo = gruppo,
                                onRiapri = onRiapri,
                                onApriMovimento = onApriMovimento,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * I crediti chiusi dallo stesso rimborso, sotto l'entrata che li ha chiusi.
 *
 * Chi ha reso quattro cene con un bonifico solo ha fatto una cosa sola: mostrare
 * quattro righe slegate costringerebbe a ricomporla a mente ogni volta. Toccando
 * l'intestazione si apre proprio quell'entrata, che e' la domanda successiva -
 * "e dove sono finiti quei soldi?" - gia' pronta.
 */
@Composable
private fun GruppoRimborso(
    gruppo: SettlementGroup,
    onRiapri: (ClaimView) -> Unit,
    onApriMovimento: (String) -> Unit,
) {
    val entrata = gruppo.txnId
    Column(
        Modifier.fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
    ) {
        Row(
            Modifier.fillMaxWidth()
                .then(
                    if (entrata != null) Modifier.clickable { onApriMovimento(entrata) }
                    else Modifier
                )
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    when {
                        entrata == null -> "Chiusi senza un rimborso"
                        gruppo.claims.size == 1 -> "Rimborsato"
                        else -> "Rimborsati insieme, ${gruppo.claims.size} voci"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    when {
                        entrata == null -> "Ci hai rinunciato, oppure sono rientrati senza movimento."
                        else -> "${gruppo.date?.let { dataItaliana(it) }} · tocca per aprire l'entrata"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (gruppo.total > 0) {
                Text(
                    importo(gruppo.total),
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        gruppo.claims.forEach { credito ->
            RigaCredito(
                credito = credito,
                scelto = false,
                inSelezione = false,
                onSalda = null,
                onRinuncia = null,
                onRiapri = { onRiapri(credito) },
                onApri = { onApriMovimento(credito.txnId) },
                onLungo = {},
            )
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun RigaCredito(
    credito: ClaimView,
    scelto: Boolean,
    inSelezione: Boolean,
    onSalda: (() -> Unit)?,
    onRinuncia: (() -> Unit)?,
    onRiapri: (() -> Unit)?,
    onApri: () -> Unit,
    onLungo: () -> Unit,
    onVediRimborso: (() -> Unit)? = null,
) {
    Column(
        Modifier.fillMaxWidth()
            .background(
                if (scelto) MaterialTheme.colorScheme.secondaryContainer
                else androidx.compose.ui.graphics.Color.Transparent
            )
            .combinedClickable(onClick = onApri, onLongClick = onLungo)
            .padding(14.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (inSelezione) {
                androidx.compose.material3.Checkbox(checked = scelto, onCheckedChange = null, modifier = Modifier.padding(end = 10.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    credito.note?.takeIf { it.isNotBlank() } ?: "(senza nota)",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    buildString {
                        append(dataItaliana(credito.date))
                        if (credito.settled > 0) {
                            append(" · rientrati ${importo(credito.settled)} di ${importo(credito.expected)}")
                            if (credito.overpaid > 0) append(" (${importo(credito.overpaid)} in più)")
                        }
                        when (credito.status) {
                            it.mybudget.core.model.ClaimStatus.WAIVED -> append(" · hai rinunciato")
                            it.mybudget.core.model.ClaimStatus.SETTLED ->
                                if (credito.settled == 0L) append(" · chiuso")
                            else -> Unit
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(12.dp))
            Text(
                importo(if (credito.isOpen) credito.remaining else credito.expected),
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                color = if (credito.isOpen) verde() else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (!inSelezione) {
            Row {
                onSalda?.let { TextButton(onClick = it) { Text("Ho ricevuto") } }
                onRinuncia?.let { TextButton(onClick = it) { Text("Rinuncia") } }
                onRiapri?.let { TextButton(onClick = it) { Text("Riapri") } }
                // Un credito rientrato a meta' e' chiuso per meta': il gruppo
                // dei rimborsi, che sta fra i chiusi, non lo raccoglie ancora, e
                // da qui e' l'unico posto da cui arrivare a quell'entrata.
                if (credito.isOpen) {
                    onVediRimborso?.let {
                        TextButton(onClick = it) { Text("Vedi il rimborso") }
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuPersona(
    persona: PersonClaims,
    onModifica: (PersonClaims) -> Unit,
    onArchivia: (PersonClaims, Boolean) -> Unit,
) {
    var aperto by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { aperto = true }, contentPadding = PaddingValues(8.dp)) {
            androidx.compose.material3.Icon(Icons.Rounded.MoreVert, contentDescription = "Altre azioni")
        }
        DropdownMenu(expanded = aperto, onDismissRequest = { aperto = false }) {
            DropdownMenuItem(
                text = { Text("Modifica") },
                onClick = { aperto = false; onModifica(persona) },
            )
            DropdownMenuItem(
                text = { Text(if (persona.person.archived) "Riattiva" else "Archivia") },
                onClick = { aperto = false; onArchivia(persona, !persona.person.archived) },
            )
        }
    }
}

@Composable
private fun DialogoPersona(
    draft: PersonDraft,
    onAnnulla: () -> Unit,
    onSalva: (PersonDraft) -> List<String>,
) {
    var nome by remember(draft) { mutableStateOf(draft.name) }
    var note by remember(draft) { mutableStateOf(draft.notes.orEmpty()) }
    var colore by remember(draft) { mutableStateOf(draft.color) }
    var problemi by remember { mutableStateOf<List<String>>(emptyList()) }
    var confermaUscita by remember { mutableStateOf(false) }

    val modificato = nome != draft.name || note != draft.notes.orEmpty() || colore != draft.color
    fun annullaVerificando() { if (modificato) confermaUscita = true else onAnnulla() }

    if (confermaUscita) {
        DialogoConfermaUscita(onScarta = { confermaUscita = false; onAnnulla() }, onAnnulla = { confermaUscita = false })
        return
    }

    AlertDialog(
        onDismissRequest = { annullaVerificando() },
        title = { Text(if (draft.id == null) "Nuova persona" else "Modifica persona") },
        text = {
            Column {
                OutlinedTextField(
                    value = nome,
                    onValueChange = { nome = it; problemi = emptyList() },
                    label = { Text("Nome") },
                    supportingText = { Text("Può essere anche un ente, tipo CRI.") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Note") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                )
                Spacer(Modifier.height(14.dp))
                Etichetta("Colore")
                TavolozzaColori(colore) { colore = it }

                if (problemi.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        problemi.joinToString("\n"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                problemi = onSalva(draft.copy(name = nome, notes = note, color = colore))
            }) { Text(if (draft.id == null) "Crea" else "Salva") }
        },
        dismissButton = { TextButton(onClick = { annullaVerificando() }) { Text("Annulla") } },
    )
}

/**
 * "Ho ricevuto": quanto e' rientrato, di uno o piu' crediti insieme, e dove.
 *
 * Propone la somma di quello che manca, che e' quasi sempre la risposta. Si
 * puo' cambiare: i rimborsi arrivano a pezzi, e arrivano anche arrotondati per
 * eccesso.
 *
 * Il conto si chiede perche' un rimborso e' un'entrata come le altre: senza
 * dire dove sono arrivati, il saldo resterebbe indietro di quei soldi e la
 * lista delle entrate del mese non li conterebbe.
 */
@Composable
private fun DialogoSaldatura(
    crediti: List<ClaimView>,
    conti: List<AccountView>,
    onAnnulla: () -> Unit,
    onSalda: (Long, String?, LocalDate) -> List<String>,
) {
    val dovuto = crediti.sumOf { it.remaining }
    // Il giorno in cui sono arrivati i soldi, non quello in cui lo si segna:
    // l'estratto per debitore mette i rimborsi nel mese in cui sono avvenuti.
    var data by remember(crediti) { mutableStateOf(oggi()) }
    var scegliData by remember { mutableStateOf(false) }
    if (scegliData) {
        DialogoCalendario(iniziale = data, titolo = "Quando sono arrivati", onAnnulla = { scegliData = false }) {
            data = it; scegliData = false
        }
    }
    var testo by remember(crediti) {
        mutableStateOf(it.mybudget.core.model.Money(dovuto, "EUR").format())
    }
    var contoId by remember(crediti) { mutableStateOf(conti.firstOrNull()?.id) }
    var problemi by remember { mutableStateOf<List<String>>(emptyList()) }
    val quanto = leggiImporto(testo)

    AlertDialog(
        onDismissRequest = onAnnulla,
        title = { Text("Quanto è rientrato") },
        text = {
            Column {
                Text(
                    if (crediti.size == 1) {
                        val solo = crediti.single()
                        "${solo.personName} ti deve ${importo(solo.remaining)} per " +
                            "“${solo.note?.takeIf { it.isNotBlank() } ?: "senza nota"}” " +
                            "del ${dataItaliana(solo.date)}."
                    } else {
                        "${crediti.size} crediti scelti, ${importo(dovuto)} in tutto. " +
                            "Se il rimborso non li copre tutti, si chiudono prima i più vecchi."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = testo,
                    onValueChange = { testo = it; problemi = emptyList() },
                    label = { Text("Ricevuto (€)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                Spacer(Modifier.height(6.dp))
                TextButton(onClick = { scegliData = true }) { Text("Arrivati il ${dataItaliana(data)}") }
                Spacer(Modifier.height(4.dp))
                SceltaConto(
                    conti = conti,
                    scelto = contoId,
                    onScegli = { contoId = it; problemi = emptyList() },
                )
                if (quanto != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        when {
                            quanto < dovuto ->
                                "Resteranno ${importo(dovuto - quanto)} da farsi rimborsare."
                            quanto > dovuto && contoId != null ->
                                "${importo(quanto - dovuto)} in più del dovuto: nell'entrata " +
                                    "finiranno su una riga a parte."
                            quanto > dovuto ->
                                "${importo(quanto - dovuto)} in più del dovuto: va bene, " +
                                    "resta registrato così."
                            else -> "Copre esattamente quello che manca."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (problemi.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        problemi.joinToString("\n"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                problemi = if (quanto == null) listOf("Scrivi quanto è rientrato.")
                else onSalda(quanto, contoId, data)
            }) { Text("Registra") }
        },
        dismissButton = { TextButton(onClick = onAnnulla) { Text("Annulla") } },
    )
}

/**
 * Dove sono arrivati i soldi.
 *
 * "Senza movimento" c'e' ma non e' il primo della lista: i contanti passati di
 * mano capitano, ma se fosse la scelta comoda finirebbero li' anche i bonifici,
 * e allora il saldo dei conti smetterebbe di tornare.
 */
@Composable
private fun SceltaConto(
    conti: List<AccountView>,
    scelto: String?,
    onScegli: (String?) -> Unit,
) {
    var aperto by remember { mutableStateOf(false) }
    val nome = conti.firstOrNull { it.id == scelto }?.name ?: "Senza movimento"

    Column {
        Text(
            "Arrivati su",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = { aperto = true }, contentPadding = PaddingValues(4.dp)) {
            Text(nome)
            androidx.compose.material3.Icon(Icons.Rounded.ExpandMore, contentDescription = null)
        }
    }

    if (aperto) {
        val gruppi = remember(conti) {
            conti.groupBy { it.typeId }.map { (id, lista) -> it.mybudget.core.account.AccountGroup(id, lista.first().typeName, lista) }
        }
        AlertDialog(
            onDismissRequest = { aperto = false },
            title = { Text("Arrivati su") },
            text = {
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                    item {
                        Card(
                            Modifier.fillMaxWidth().padding(vertical = 3.dp).clickable {
                                onScegli(null)
                                aperto = false
                            }
                        ) {
                            Text(
                                "Senza movimento",
                                Modifier.padding(14.dp),
                                fontWeight = if (scelto == null) FontWeight.Bold else FontWeight.Normal,
                            )
                        }
                    }
                    gruppi.forEach { gruppo ->
                        item(key = "tipo-${gruppo.typeId}") {
                            Text(
                                gruppo.typeName.uppercase(),
                                Modifier.padding(top = 12.dp, bottom = 4.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        items(gruppo.accounts, key = { it.id }) { conto ->
                            val selezionato = conto.id == scelto
                            val tinta = coloreDaHex(conto.color) ?: MaterialTheme.colorScheme.primary
                            Card(
                                Modifier.fillMaxWidth().padding(vertical = 3.dp).clickable {
                                    onScegli(conto.id)
                                    aperto = false
                                }
                            ) {
                                Row(
                                    Modifier.padding(12.dp).fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        Modifier.weight(1f).padding(end = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        PallinoConto(conto.icon, tinta)
                                        Spacer(Modifier.width(10.dp))
                                        Text(
                                            conto.name,
                                            fontWeight = if (selezionato) FontWeight.Bold else FontWeight.Normal,
                                        )
                                    }
                                    Text(
                                        importo(conto.balance, conto.currency, if (conto.currency == "EUR") "€" else conto.currency),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (conto.balance < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { aperto = false }) { Text("Chiudi") }
            },
        )
    }
}
