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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import it.mybudget.core.claim.ClaimResult
import it.mybudget.core.claim.ClaimView
import it.mybudget.core.claim.PersonNode
import it.mybudget.core.home.oggi
import it.mybudget.core.model.ClaimStatus
import kotlinx.datetime.LocalDate

/**
 * Crediti, per lo schermo largo: in alto i numeri, a sinistra le persone con
 * quanto devono, a destra la tabella dei loro crediti. Si spuntano i crediti
 * e si chiudono con un rimborso solo.
 */
@Composable
fun CreditiScreen(
    container: Contenitore,
    onChiudi: () -> Unit,
    onApriTransazione: (String) -> Unit,
) {
    val claimService = container.claims
    val dataOggi = remember { oggi() }
    val snapshot by container.store.snapshot.collectAsState()
    var revisione by remember { mutableIntStateOf(0) }

    // Anche la fotografia del registro fra le chiavi: dopo una sincronizzazione
    // o una modifica fatta altrove la schermata si aggiorna da sola.
    val persone = rememberCaricato(revisione, snapshot, iniziale = emptyList<PersonNode>()) { claimService.people(includeArchived = false) }
    var personaId by remember { mutableStateOf<String?>(null) }
    var soloAperti by remember { mutableStateOf(true) }

    val tuttiCrediti = rememberCaricato(revisione, snapshot, iniziale = emptyList<ClaimView>()) { claimService.claims() }
    val crediti = remember(tuttiCrediti, personaId, soloAperti) {
        tuttiCrediti
            .filter { personaId == null || it.personId == personaId }
            .filter { !soloAperti || it.isOpen }
            .sortedWith(compareByDescending<ClaimView> { it.isOpen }.thenByDescending { it.date })
    }

    val conti = rememberCaricato(snapshot, iniziale = emptyList<it.mybudget.core.account.AccountView>()) { container.conti.activeAccountViews() }
    var rimborsoInCorso by remember { mutableStateOf<List<ClaimView>?>(null) }
    // I crediti spuntati: un rimborso solo può chiuderne più d'uno insieme.
    var scelti by remember { mutableStateOf(emptySet<String>()) }
    var messaggioEsito by remember { mutableStateOf<String?>(null) }

    if (rimborsoInCorso != null) {
        val daSaldare = rimborsoInCorso!!
        DialogoRegistraRimborso(
            crediti = daSaldare,
            conti = conti,
            oggi = dataOggi,
            onChiudi = { rimborsoInCorso = null },
            onSalva = { contoId, importoCents, data ->
                val res = claimService.settleMany(
                    claimIds = daSaldare.map { it.id },
                    total = importoCents,
                    date = data,
                    accountId = contoId,
                )
                when (res) {
                    is ClaimResult.Saved -> {
                        rimborsoInCorso = null
                        scelti = emptySet()
                        revisione++
                        container.store.invalida()
                        messaggioEsito = "Rimborso registrato: ${importo(importoCents)}."
                        emptyList()
                    }
                    is ClaimResult.Invalid -> res.problems
                }
            },
        )
    }

    val aperti = tuttiCrediti.filter { it.isOpen }
    val totaleAperto = aperti.sumOf { it.remaining }
    val inizioAnno = LocalDate(dataOggi.year, 1, 1)
    val rientratoAnno = tuttiCrediti.flatMap { it.settlements }.filter { it.date >= inizioAnno }.sumOf { it.amount }

    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            NumeroCrediti("Da farsi rimborsare", importo(totaleAperto), MaterialTheme.soldi.entrata, Modifier.weight(1f))
            NumeroCrediti("Crediti aperti", aperti.size.toString(), null, Modifier.weight(1f))
            NumeroCrediti("Rientrato quest'anno", importo(rientratoAnno), null, Modifier.weight(1f))
            NumeroCrediti(
                "Il più vecchio ancora aperto",
                aperti.minByOrNull { it.date }?.let { dataItaliana(it.date) } ?: "nessuno",
                null, Modifier.weight(1f),
            )
        }

        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            // A sinistra le persone, con quanto devono.
            Card(Modifier.width(260.dp).fillMaxHeight()) {
                Column(Modifier.fillMaxSize().padding(12.dp)) {
                    Text("Persone", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(8.dp))
                    VocePersona("Tutti", null, totaleAperto, personaId == null) { personaId = null; scelti = emptySet() }
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        items(persone.sortedByDescending { it.outstanding }, key = { it.id }) { p ->
                            VocePersona(p.name, coloreDaHex(p.color) ?: MaterialTheme.colorScheme.primary, p.outstanding, personaId == p.id) {
                                personaId = p.id; scelti = emptySet()
                            }
                        }
                    }
                }
            }

            // A destra la tabella dei crediti.
            Card(Modifier.weight(1f).fillMaxHeight()) {
                Column(Modifier.fillMaxSize().padding(16.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            persone.firstOrNull { it.id == personaId }?.let { "Crediti verso ${it.name}" } ?: "Crediti di tutte le persone",
                            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f),
                        )
                        Segmenti(listOf("Aperti", "Tutti"), if (soloAperti) 0 else 1, { soloAperti = it == 0; scelti = emptySet() })
                    }
                    Spacer(Modifier.height(10.dp))

                    val apribili = crediti.filter { it.isOpen }
                    val viste = crediti.filter { it.id in scelti }
                    Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (viste.isEmpty()) {
                            Text(
                                messaggioEsito ?: "Spunta i crediti che un rimborso chiude, o usa Rimborso su una riga.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
                            )
                            if (apribili.isNotEmpty()) TextButton(onClick = { scelti = apribili.map { it.id }.toSet() }) { Text("Seleziona gli aperti (${apribili.size})") }
                        } else {
                            Text("${viste.size} selezionati · da saldare ${importo(viste.sumOf { it.remaining })}", fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                            TextButton(onClick = { scelti = emptySet() }) { Text("Deseleziona") }
                            Button(onClick = { rimborsoInCorso = viste }) { Text("Registra rimborso") }
                        }
                    }

                    val conPersona = personaId == null
                    IntestazioneTabella(conPersona)
                    HorizontalDivider()
                    if (crediti.isEmpty()) {
                        Box(Modifier.fillMaxSize(), Alignment.Center) {
                            Text(
                                if (soloAperti) "Nessun credito aperto: nessuno ti deve niente." else "Nessun credito registrato.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        LazyColumn(Modifier.fillMaxSize()) {
                            items(crediti, key = { it.id }) { c ->
                                RigaCredito(
                                    c = c, conPersona = conPersona, scelto = c.id in scelti,
                                    onSpunta = { sel -> scelti = if (sel) scelti + c.id else scelti - c.id },
                                    onApri = { onApriTransazione(c.txnId) },
                                    onRimborso = { rimborsoInCorso = listOf(c) },
                                )
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NumeroCrediti(etichetta: String, valore: String, colore: Color?, modifier: Modifier) {
    Card(modifier) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
            Text(etichetta, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            Text(valore, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, color = colore ?: MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
private fun VocePersona(nome: String, colore: Color?, deve: Long, scelta: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
            .background(if (scelta) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (colore != null) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(colore))
            Spacer(Modifier.width(10.dp))
        }
        Text(nome, Modifier.weight(1f), fontWeight = if (scelta) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
        if (deve > 0) Text(importo(deve), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.soldi.entrata)
    }
}

private val COLONNA_CHECK = 44.dp
private val COLONNA_DATA = 116.dp
private val COLONNA_STATO = 92.dp
private val COLONNA_CIFRA = 100.dp
private val COLONNA_AZIONE = 132.dp

@Composable
private fun IntestazioneTabella(conPersona: Boolean) {
    @Composable fun t(testo: String, modifier: Modifier, fine: Boolean = false) = Text(
        testo, modifier.padding(horizontal = 6.dp), style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = if (fine) androidx.compose.ui.text.style.TextAlign.End else null,
    )
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.width(COLONNA_CHECK))
        t("Data", Modifier.width(COLONNA_DATA))
        t(if (conPersona) "Spesa e persona" else "Spesa", Modifier.weight(1f))
        t("Stato", Modifier.width(COLONNA_STATO))
        t("Anticipato", Modifier.width(COLONNA_CIFRA), fine = true)
        t("Rientrato", Modifier.width(COLONNA_CIFRA), fine = true)
        t("Da saldare", Modifier.width(COLONNA_CIFRA), fine = true)
        Spacer(Modifier.width(COLONNA_AZIONE))
    }
}

@Composable
private fun RigaCredito(
    c: ClaimView,
    conPersona: Boolean,
    scelto: Boolean,
    onSpunta: (Boolean) -> Unit,
    onApri: () -> Unit,
    onRimborso: () -> Unit,
) {
    val fine = androidx.compose.ui.text.style.TextAlign.End
    Row(
        Modifier.fillMaxWidth()
            .background(if (scelto) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .clickable(onClick = onApri).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(COLONNA_CHECK), Alignment.Center) {
            if (c.isOpen) androidx.compose.material3.Checkbox(checked = scelto, onCheckedChange = onSpunta)
        }
        Text(dataItaliana(c.date), Modifier.width(COLONNA_DATA).padding(horizontal = 6.dp), maxLines = 1, softWrap = false, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
            Text(
                c.note?.takeIf { it.isNotBlank() } ?: "Spesa condivisa", maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, fontWeight = FontWeight.Medium,
            )
            if (conPersona) Text(c.personName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        val (stato, colore) = when (c.status) {
            ClaimStatus.OPEN -> "Aperto" to MaterialTheme.colorScheme.primary
            ClaimStatus.PARTIAL -> "In parte" to MaterialTheme.soldi.avviso
            ClaimStatus.SETTLED -> "Saldato" to MaterialTheme.soldi.entrata
            ClaimStatus.WAIVED -> "Condonato" to MaterialTheme.colorScheme.onSurfaceVariant
        }
        Text(stato, Modifier.width(COLONNA_STATO).padding(horizontal = 6.dp), color = colore, style = MaterialTheme.typography.labelLarge)
        Text(importo(c.expected), Modifier.width(COLONNA_CIFRA).padding(horizontal = 6.dp), textAlign = fine)
        Text(if (c.settled > 0) importo(c.settled) else "", Modifier.width(COLONNA_CIFRA).padding(horizontal = 6.dp), textAlign = fine, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            if (c.remaining > 0 && c.isOpen) importo(c.remaining) else "",
            Modifier.width(COLONNA_CIFRA).padding(horizontal = 6.dp), textAlign = fine,
            fontWeight = FontWeight.SemiBold, color = MaterialTheme.soldi.entrata,
        )
        Box(Modifier.width(COLONNA_AZIONE), Alignment.CenterEnd) {
            if (c.isOpen) androidx.compose.material3.OutlinedButton(onClick = onRimborso, contentPadding = PaddingValues(horizontal = 14.dp)) { Text("Rimborso", maxLines = 1, softWrap = false) }
        }
    }
}

@Composable
private fun DialogoRegistraRimborso(
    crediti: List<ClaimView>,
    conti: List<it.mybudget.core.account.AccountView>,
    oggi: LocalDate,
    onChiudi: () -> Unit,
    onSalva: (contoId: String, amountCents: Long, data: LocalDate) -> List<String>,
) {
    val daSaldare = crediti.sumOf { it.remaining }
    var importoTesto by remember { mutableStateOf(it.mybudget.core.model.Money(daSaldare, "EUR").format(2)) }
    var contoId by remember { mutableStateOf(conti.firstOrNull()?.id.orEmpty()) }
    var problemi by remember { mutableStateOf(emptyList<String>()) }
    var scegliConto by remember { mutableStateOf(false) }
    // Il giorno in cui sono arrivati i soldi: l'estratto per debitore mette i rimborsi nel mese in cui sono avvenuti.
    var dataTesto by remember { mutableStateOf(dataDigitata(oggi)) }

    val persone = crediti.map { it.personName }.distinct()
    val a = when {
        persone.size == 1 -> "Da ${persone.first()}"
        else -> "Da ${persone.size} persone"
    }

    Dialog(onDismissRequest = onChiudi) {
        Card(Modifier.widthIn(min = 400.dp, max = 480.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
            Column(Modifier.padding(24.dp)) {
                Text("Registra rimborso", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    if (crediti.size == 1) "$a per '${crediti.first().note ?: "spesa"}'" else "$a per ${crediti.size} spese",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (crediti.size > 1) {
                    Spacer(Modifier.height(8.dp))
                    Column(Modifier.fillMaxWidth().heightIn(max = 140.dp).verticalScroll(rememberScrollState())) {
                        crediti.sortedBy { it.date }.forEach { c ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    "${dataItaliana(c.date)} · ${c.note?.takeIf { it.isNotBlank() } ?: "senza nota"}",
                                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f),
                                )
                                Text(importo(c.remaining), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    Text(
                        "Se il rimborso non copre tutto, si chiude per primo il debito più vecchio.",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(16.dp))

                OutlinedTextField(
                    value = importoTesto, onValueChange = { importoTesto = it },
                    label = { Text("Importo ricevuto (€)") }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                )
                Text(
                    "Da saldare in tutto: ${importo(daSaldare)}",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = dataTesto, onValueChange = { dataTesto = it },
                    label = { Text("Arrivati il") }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                    isError = leggiData(dataTesto) == null,
                )
                Spacer(Modifier.height(12.dp))

                Text("Conto dove entrano i soldi", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = { scegliConto = true }) { Text(conti.firstOrNull { it.id == contoId }?.name ?: "Scegli conto") }
                if (scegliConto) {
                    val gruppi = remember(conti) {
                        conti.groupBy { it.typeId }.map { (id, lista) -> it.mybudget.core.account.AccountGroup(id, lista.first().typeName, lista) }
                    }
                    SelettoreConto(
                        gruppi = gruppi, escluso = null, titolo = "Conto dove entrano i soldi",
                        onChiudi = { scegliConto = false },
                        onScegli = { scelta -> contoId = scelta.id; scegliConto = false },
                    )
                }

                if (problemi.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text(problemi.joinToString("\n"), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }

                Spacer(Modifier.height(20.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onChiudi) { Text("Annulla") }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = {
                        val cents = leggiImporto(importoTesto) ?: 0L
                        val data = leggiData(dataTesto)
                        problemi = when {
                            cents <= 0 -> listOf("L'importo deve essere maggiore di zero.")
                            data == null -> listOf("La data non è valida: scrivila come 26/11/2026.")
                            data > oggi -> listOf("Un rimborso non può arrivare nel futuro.")
                            else -> onSalva(contoId, cents, data)
                        }
                    }) { Text("Registra entrata") }
                }
            }
        }
    }
}
