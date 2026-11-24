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

@Composable
fun CreditiScreen(
    container: Contenitore,
    onChiudi: () -> Unit,
    onApriTransazione: (String) -> Unit,
) {
    val claimService = container.claims
    val dataOggi = remember { oggi() }
    var revisione by remember { mutableIntStateOf(0) }

    val persone = rememberCaricato(revisione, iniziale = emptyList<PersonNode>()) { claimService.people(includeArchived = false) }
    var personaSelezionata by remember { mutableStateOf<PersonNode?>(null) }

    val tuttiCrediti = rememberCaricato(revisione, iniziale = emptyList<ClaimView>()) { claimService.claims() }
    val crediti = remember(tuttiCrediti, personaSelezionata) {
        if (personaSelezionata != null) tuttiCrediti.filter { it.personId == personaSelezionata!!.id }
        else tuttiCrediti.filter { it.isOpen }
    }

    val conti = rememberCaricato(iniziale = emptyList<it.mybudget.core.account.AccountView>()) { container.conti.activeAccountViews() }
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
                        messaggioEsito = "Rimborso registrato con successo!"
                        emptyList()
                    }
                    is ClaimResult.Invalid -> res.problems
                }
            },
        )
    }

    val totaleCreditiAperti = remember(persone) { persone.sumOf { it.outstanding } }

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
                        "Crediti, Debiti e Rimborsi",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Totale da farsi rimborsare: ", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        importo(totaleCreditiAperti),
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.soldi.entrata,
                    )
                }
            }

            // La barra della selezione: spuntare più crediti e chiuderli con un rimborso solo.
            val daSelezionare = crediti.filter { it.isOpen }
            if (daSelezionare.isNotEmpty()) {
                val viste = crediti.filter { it.id in scelti }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (viste.isEmpty()) {
                        Text("Spunta i crediti che il rimborso chiude.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton(onClick = { scelti = daSelezionare.map { it.id }.toSet() }) { Text("Seleziona tutti (${daSelezionare.size})") }
                    } else {
                        Text(
                            "${viste.size} selezionati · da saldare ${importo(viste.sumOf { it.remaining })}",
                            fontWeight = FontWeight.Medium,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { scelti = daSelezionare.map { it.id }.toSet() }) { Text("Tutti") }
                            TextButton(onClick = { scelti = emptySet() }) { Text("Nessuno") }
                            Button(onClick = { rimborsoInCorso = viste }) { Text("Registra rimborso per i selezionati") }
                        }
                    }
                }
            }
            messaggioEsito?.let { msg ->
                Box(
                    Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Text(msg, color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.bodySmall)
                }
            }

            HorizontalDivider()

            Row(Modifier.fillMaxSize()) {
                // Colonna Sinistra: Elenco Persone
                Column(
                    Modifier.width(260.dp).fillMaxHeight().background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)).padding(16.dp),
                ) {
                    Text("Persone e Quote", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))

                    val tutteScelta = personaSelezionata == null
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                            .background(if (tutteScelta) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                            .clickable { personaSelezionata = null; scelti = emptySet() }.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Tutti i crediti aperti", fontWeight = if (tutteScelta) FontWeight.Bold else FontWeight.Normal)
                    }

                    Spacer(Modifier.height(4.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(4.dp))

                    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(persone, key = { it.id }) { p ->
                            val selezionata = personaSelezionata?.id == p.id
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                                    .background(if (selezionata) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                                    .clickable { personaSelezionata = p; scelti = emptySet() }.padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        Modifier.size(10.dp).clip(CircleShape)
                                            .background(coloreDaHex(p.color) ?: MaterialTheme.colorScheme.primary),
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text(p.name, fontWeight = if (selezionata) FontWeight.Bold else FontWeight.Normal)
                                }
                                if (p.outstanding > 0) {
                                    Text(
                                        importo(p.outstanding),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.soldi.entrata,
                                    )
                                }
                            }
                        }
                    }
                }

                // Colonna Destra: Dettaglio Crediti
                LazyColumn(
                    Modifier.weight(1f).fillMaxHeight(),
                    contentPadding = PaddingValues(24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item {
                        Text(
                            personaSelezionata?.let { "Crediti verso ${it.name}" } ?: "Tutti i Crediti Aperti",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(4.dp))
                    }

                    if (crediti.isEmpty()) {
                        item {
                            Box(Modifier.fillMaxWidth().padding(top = 40.dp), Alignment.Center) {
                                Text("Nessun credito in sospeso per questa persona", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    } else {
                        items(crediti, key = { it.id }) { c ->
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
                                    Column(Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            if (c.isOpen) {
                                                androidx.compose.material3.Checkbox(
                                                    checked = c.id in scelti,
                                                    onCheckedChange = { sel -> scelti = if (sel) scelti + c.id else scelti - c.id },
                                                )
                                            }
                                            Text(c.note?.takeIf { it.isNotBlank() } ?: "Spesa condivisa", fontWeight = FontWeight.SemiBold)
                                            Spacer(Modifier.width(10.dp))
                                            val badgeColor = when (c.status) {
                                                ClaimStatus.OPEN -> Color(0xFF3B82F6)
                                                ClaimStatus.PARTIAL -> MaterialTheme.soldi.avviso
                                                ClaimStatus.SETTLED -> MaterialTheme.soldi.entrata
                                                ClaimStatus.WAIVED -> MaterialTheme.colorScheme.surfaceVariant
                                            }
                                            Box(Modifier.clip(RoundedCornerShape(4.dp)).background(badgeColor).padding(horizontal = 6.dp, vertical = 2.dp)) {
                                                Text(c.status.name, fontSize = 10.sp, color = Color.White, fontWeight = FontWeight.Bold)
                                            }
                                        }

                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            "${dataItaliana(c.date)} · ${c.personName}" +
                                                (if (c.settled > 0) " · Rimborsati già ${importo(c.settled)}" else ""),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }

                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text("Da saldare", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Text(
                                                importo(c.remaining),
                                                style = MaterialTheme.typography.titleMedium,
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.Bold,
                                                color = if (c.remaining > 0) MaterialTheme.soldi.entrata else MaterialTheme.colorScheme.onSurface,
                                            )
                                        }

                                        if (c.isOpen) {
                                            Button(onClick = { rimborsoInCorso = listOf(c) }) {
                                                Text("Registra Rimborso")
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

    val persone = crediti.map { it.personName }.distinct()
    val a = when {
        persone.size == 1 -> "Da ${persone.first()}"
        else -> "Da ${persone.size} persone"
    }

    Dialog(onDismissRequest = onChiudi) {
        Card(Modifier.widthIn(min = 400.dp, max = 480.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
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
                                Text(importo(c.remaining), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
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
                        problemi = if (cents <= 0) listOf("L'importo deve essere maggiore di zero.") else onSalva(contoId, cents, oggi)
                    }) { Text("Registra entrata") }
                }
            }
        }
    }
}
