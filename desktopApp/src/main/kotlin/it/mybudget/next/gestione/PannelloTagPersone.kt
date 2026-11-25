package it.mybudget.next.gestione

import it.mybudget.ui.soldi
import androidx.compose.runtime.collectAsState
import androidx.compose.material3.CardDefaults
import it.mybudget.ui.*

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import it.mybudget.core.category.TagDraft
import it.mybudget.core.category.TagNode
import it.mybudget.core.claim.PersonDraft
import it.mybudget.core.claim.PersonNode
import it.mybudget.next.Contenitore
import it.mybudget.next.ui.DialogoConfermaUscita
import it.mybudget.ui.coloreDaHex
import it.mybudget.ui.importo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun PannelloTag(c: Contenitore, dati: DatiGestione, operazioni: OperazioniGestione) {
    val scope = rememberCoroutineScope()
    var nuovo by remember { mutableStateOf(false) }
    var modifica by remember { mutableStateOf<TagNode?>(null) }

    suspend fun <T> scrivi(blocco: () -> T): T = withContext(Dispatchers.IO) { blocco() }.also { c.store.invalida() }

    if (nuovo || modifica != null) {
        val esistente = modifica
        DialogoTag(
            draft = esistente?.let { TagDraft(it.id, it.name, it.color) } ?: TagDraft(name = ""),
            archiviato = esistente?.archived == true,
            onChiudi = { nuovo = false; modifica = null },
            onSalva = { d ->
                val problemi = scrivi { operazioni.salvaTag(d) }
                if (problemi.isEmpty()) { nuovo = false; modifica = null }
                problemi
            },
            onArchivia = esistente?.let { e -> { scope.launch { scrivi { operazioni.archiviaTag(e) }; modifica = null } } },
        )
    }

    var selezionato by remember { mutableStateOf<String?>(null) }
    val snapshot by c.store.snapshot.collectAsState()
    ElencoConDettaglio(elenco = { largo ->
    val scelto = if (largo) selezionato ?: dati.tag.firstOrNull()?.id else null
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
            Row(Modifier.widthIn(max = 720.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("${dati.tag.size} tag", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = { nuovo = true }) { Text("+ Nuovo tag") }
            }
            Spacer(Modifier.height(12.dp))
        }
        items(dati.tag, key = { it.id }) { t ->
            Card(
                Modifier.fillMaxWidth().widthIn(max = 720.dp).clickable { if (largo) selezionato = t.id else modifica = t },
                colors = if (t.id == scelto) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer) else CardDefaults.cardColors(),
            ) {
                Row(Modifier.padding(14.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(coloreDaHex(t.color) ?: MaterialTheme.colorScheme.primary))
                        Spacer(Modifier.width(10.dp))
                        Text(t.name + if (t.archived) " (archiviato)" else "", color = if (t.archived) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                    }
                    Text("${t.movements} mov.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    }, dettaglio = {
        val tag = dati.tag.firstOrNull { it.id == selezionato } ?: dati.tag.firstOrNull()
        if (tag == null) DettaglioVuoto("Nessun tag.")
        else {
            val righe = remember(snapshot, tag.id) {
                snapshot.righe.filter { r -> snapshot.tagPerTxn[r.txnId]?.any { it.id == tag.id } == true }
            }
            SchedaDettaglio(
                titolo = tag.name,
                colore = coloreDaHex(tag.color) ?: MaterialTheme.colorScheme.primary,
                sottotitolo = if (tag.archived) "Archiviato" else null,
                cifre = cifreDiPeriodo(righe, snapshot.panoramica?.baseCurrency ?: "EUR"),
                righe = righe,
                snapshot = snapshot,
                onModifica = { modifica = tag },
            )
        }
    })
}

@Composable
private fun DialogoTag(
    draft: TagDraft,
    archiviato: Boolean,
    onChiudi: () -> Unit,
    onSalva: suspend (TagDraft) -> List<String>,
    onArchivia: (() -> Unit)?,
) {
    val scope = rememberCoroutineScope()
    var nome by remember { mutableStateOf(draft.name) }
    var colore by remember { mutableStateOf(draft.color) }
    var problemi by remember { mutableStateOf<List<String>>(emptyList()) }
    var confermaUscita by remember { mutableStateOf(false) }
    val modificato = nome != draft.name || colore != draft.color
    fun chiudiVerificando() { if (modificato) confermaUscita = true else onChiudi() }
    if (confermaUscita) DialogoConfermaUscita(onScarta = { confermaUscita = false; onChiudi() }, onAnnulla = { confermaUscita = false })

    FinestraModulo(
        titolo = if (draft.id == null) "Nuovo tag" else "Modifica tag",
        onChiudi = { chiudiVerificando() },
        onSalva = { scope.launch { problemi = onSalva(draft.copy(name = nome, color = colore)) } },
        problemi = problemi, larghezzaMax = 440,
        azioniASinistra = { if (onArchivia != null) TextButton(onClick = onArchivia) { Text(if (archiviato) "Riattiva" else "Archivia") } },
    ) {
        OutlinedTextField(nome, { nome = it }, Modifier.fillMaxWidth(), label = { Text("Nome") }, singleLine = true)
        Spacer(Modifier.height(12.dp)); Etichetta("COLORE"); Spacer(Modifier.height(4.dp))
        TavolozzaColori(colore) { colore = it }
    }
}

@Composable
fun PannelloPersone(c: Contenitore, dati: DatiGestione, operazioni: OperazioniGestione) {
    val scope = rememberCoroutineScope()
    var nuovo by remember { mutableStateOf(false) }
    var modifica by remember { mutableStateOf<PersonNode?>(null) }
    var messaggio by remember { mutableStateOf<String?>(null) }

    suspend fun <T> scrivi(blocco: () -> T): T = withContext(Dispatchers.IO) { blocco() }.also { c.store.invalida() }

    if (nuovo || modifica != null) {
        val esistente = modifica
        DialogoPersona(
            draft = esistente?.let { PersonDraft(it.id, it.name, it.notes, it.color) } ?: PersonDraft(name = ""),
            archiviata = esistente?.archived == true,
            onChiudi = { nuovo = false; modifica = null },
            onSalva = { d ->
                val problemi = scrivi { operazioni.salvaPersona(d) }
                if (problemi.isEmpty()) { nuovo = false; modifica = null }
                problemi
            },
            onArchivia = esistente?.let { e ->
                { scope.launch { messaggio = scrivi { operazioni.archiviaPersona(e) }.firstOrNull(); modifica = null } }
            },
        )
    }

    messaggio?.let {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { messaggio = null }, title = { Text("Non si può") }, text = { Text(it) },
            confirmButton = { Button(onClick = { messaggio = null }) { Text("Ho capito") } },
        )
    }

    var selezionata by remember { mutableStateOf<String?>(null) }
    val snapshot by c.store.snapshot.collectAsState()
    // I crediti dicono quali movimenti riguardano una persona: le spese anticipate e le entrate che le hanno rese.
    val crediti by androidx.compose.runtime.produceState(emptyList<it.mybudget.core.claim.ClaimView>(), snapshot) {
        value = withContext(Dispatchers.IO) { c.claims.claims() }
    }
    ElencoConDettaglio(elenco = { largo ->
    val scelta = if (largo) selezionata ?: dati.persone.firstOrNull()?.id else null
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
            Row(Modifier.widthIn(max = 720.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("${dati.persone.size} persone", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = { nuovo = true }) { Text("+ Nuova persona") }
            }
            Spacer(Modifier.height(12.dp))
        }
        items(dati.persone, key = { it.id }) { p ->
            Card(
                Modifier.fillMaxWidth().widthIn(max = 720.dp).clickable { if (largo) selezionata = p.id else modifica = p },
                colors = if (p.id == scelta) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer) else CardDefaults.cardColors(),
            ) {
                Row(Modifier.padding(14.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(coloreDaHex(p.color) ?: MaterialTheme.colorScheme.primary))
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(p.name + if (p.archived) " (archiviata)" else "", color = if (p.archived) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                            Text("${p.openClaims} aperti di ${p.totalClaims}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Text(
                        importo(p.outstanding), 
                        color = if (p.outstanding > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
    }, dettaglio = {
        val persona = dati.persone.firstOrNull { it.id == selezionata } ?: dati.persone.firstOrNull()
        if (persona == null) DettaglioVuoto("Nessuna persona.")
        else {
            val suoi = crediti.filter { it.personId == persona.id }
            val righe = remember(snapshot, suoi) {
                val txn = suoi.flatMap { cr -> listOf(cr.txnId) + cr.settlements.mapNotNull { it.txnId } }.toSet()
                snapshot.righe.filter { it.txnId in txn }
            }
            SchedaDettaglio(
                titolo = persona.name,
                colore = coloreDaHex(persona.color) ?: MaterialTheme.colorScheme.primary,
                sottotitolo = listOfNotNull(
                    "${persona.openClaims} crediti aperti su ${persona.totalClaims}",
                    persona.notes?.ifBlank { null },
                    if (persona.archived) "archiviata" else null,
                ).joinToString(" · "),
                cifre = listOf(
                    Cifra("Ti deve ancora", importo(persona.outstanding), if (persona.outstanding > 0) MaterialTheme.soldi.entrata else null),
                    Cifra("Anticipato in tutto", importo(suoi.sumOf { it.expected })),
                    Cifra("Già rientrato", importo(suoi.sumOf { it.settled })),
                ),
                righe = righe,
                snapshot = snapshot,
                onModifica = { modifica = persona },
            )
        }
    })
}

@Composable
private fun DialogoPersona(
    draft: PersonDraft,
    archiviata: Boolean,
    onChiudi: () -> Unit,
    onSalva: suspend (PersonDraft) -> List<String>,
    onArchivia: (() -> Unit)?,
) {
    val scope = rememberCoroutineScope()
    var nome by remember { mutableStateOf(draft.name) }
    var note by remember { mutableStateOf(draft.notes.orEmpty()) }
    var colore by remember { mutableStateOf(draft.color) }
    var problemi by remember { mutableStateOf<List<String>>(emptyList()) }
    var confermaUscita by remember { mutableStateOf(false) }
    val modificato = nome != draft.name || note != draft.notes.orEmpty() || colore != draft.color
    fun chiudiVerificando() { if (modificato) confermaUscita = true else onChiudi() }
    if (confermaUscita) DialogoConfermaUscita(onScarta = { confermaUscita = false; onChiudi() }, onAnnulla = { confermaUscita = false })

    FinestraModulo(
        titolo = if (draft.id == null) "Nuova persona" else "Modifica persona",
        onChiudi = { chiudiVerificando() },
        onSalva = { scope.launch { problemi = onSalva(draft.copy(name = nome, notes = note.ifBlank { null }, color = colore)) } },
        problemi = problemi, larghezzaMax = 440,
        azioniASinistra = { if (onArchivia != null) TextButton(onClick = onArchivia) { Text(if (archiviata) "Riattiva" else "Archivia") } },
    ) {
        OutlinedTextField(nome, { nome = it }, Modifier.fillMaxWidth(), label = { Text("Nome") }, singleLine = true)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), label = { Text("Note") }, singleLine = true)
        Spacer(Modifier.height(12.dp)); Etichetta("COLORE"); Spacer(Modifier.height(4.dp))
        TavolozzaColori(colore) { colore = it }
    }
}
