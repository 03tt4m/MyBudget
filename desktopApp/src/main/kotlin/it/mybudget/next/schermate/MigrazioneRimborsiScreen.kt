package it.mybudget.next.schermate

import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.ExpandLess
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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.mybudget.core.claim.ExpenseMatch
import it.mybudget.core.claim.RefundCandidate
import it.mybudget.core.claim.RefundDecision
import it.mybudget.core.claim.RefundMigration
import it.mybudget.core.model.Money
import kotlinx.datetime.LocalDate

/**
 * La conversione dei rimborsi dello storico in crediti verso persone.
 *
 * Sta su Windows e non sul telefono per lo stesso motivo dell'import: e'
 * un'operazione una tantum su cinque anni di movimenti, e trecento abbinamenti
 * da rivedere prima di scrivere hanno bisogno di un monitor. Su uno schermo da
 * sei pollici si finirebbe per accettare tutto senza guardare, che e' il modo
 * in cui una migrazione scrive trecento cose sbagliate in un colpo.
 *
 * Niente si scrive senza spunta: ogni riga dice quale spesa ha trovato e
 * perche', e chi si pensa abbia rimborsato. Quello che non ha una spesa resta
 * l'entrata che e' sempre stato.
 */
@Composable
fun MigrazioneRimborsiScreen(container: Contenitore, onChiudi: () -> Unit) {
    val migrazione = remember { RefundMigration(container.db, container.ledgerId) }
    var revisione by remember { mutableIntStateOf(0) }

    // Cinque anni di movimenti da abbinare: si leggono fuori dal thread dell'interfaccia.
    val proposte by produceState(emptyList<it.mybudget.core.claim.RefundCandidate>(), revisione) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { migrazione.candidates() }
    }
    val annullabile by produceState<String?>(null, revisione) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { migrazione.lastBatch() }
    }
    val scope = rememberCoroutineScope()
    var scelte by remember(proposte) { mutableStateOf(sceltaIniziale(proposte)) }
    var esito by remember { mutableStateOf<String?>(null) }

    val abbinabili = proposte.count { it.matches.isNotEmpty() }
    // Le stesse condizioni con cui si scrive: un pulsante che dice cinque e
    // poi ne converte quattro lascia a chiedersi quale sia rimasto indietro.
    val pronte = scelte.values.filter { it.inclusa && it.lineId != null && it.persona.isNotBlank() }
    val daScrivere = pronte.size

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        "Rimborsi dello storico",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        when {
                            proposte.isEmpty() -> "Non c'è niente da convertire."
                            abbinabili == 0 ->
                                "${proposte.size} rimborsi, nessuno con una spesa da abbinare."
                            else ->
                                "${proposte.size} rimborsi da convertire, $abbinabili con una " +
                                    "spesa proposta. Gli altri restano come sono."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = onChiudi) { Text("Chiudi") }
            }

            esito?.let { testo ->
                Box(
                    Modifier.fillMaxWidth().padding(horizontal = 28.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer)
                        .clickable { esito = null }
                        .padding(16.dp)
                ) {
                    Text(
                        testo,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
                Spacer(Modifier.height(12.dp))
            }

            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 28.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(proposte, key = { it.txnId }) { proposta ->
                    RigaProposta(
                        proposta = proposta,
                        scelta = scelte.getValue(proposta.txnId),
                        onCambia = { scelte = scelte + (proposta.txnId to it) },
                    )
                }
            }

            Row(
                Modifier.fillMaxWidth().padding(28.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val daAnnullare = annullabile
                if (daAnnullare != null) {
                    TextButton(onClick = {
                        scope.launch {
                            val disfatti = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { migrazione.revert(daAnnullare) }
                            esito = "Annullata la conversione precedente: $disfatti crediti tolti. " +
                                "Le entrate sono tornate come erano."
                            container.store.invalida()
                            revisione++
                        }
                    }) { Text("Annulla la conversione precedente") }
                } else {
                    Spacer(Modifier.width(8.dp))
                }

                Button(
                    enabled = daScrivere > 0,
                    onClick = {
                        val decisioni = pronte
                            .map { RefundDecision(it.txnId, it.persona.trim(), it.lineId!!) }
                        scope.launch {
                            val fatto = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { migrazione.apply(decisioni) }
                            esito = buildString {
                                append("Convertiti ${fatto.claims} rimborsi")
                                if (fatto.people > 0) append(", create ${fatto.people} persone")
                                append(".")
                                if (fatto.problems.isNotEmpty()) {
                                    append("\n")
                                    append(fatto.problems.joinToString("\n"))
                                }
                            }
                            container.store.invalida()
                            revisione++
                        }
                    },
                ) {
                    Text(
                        if (daScrivere == 1) "Converti 1 rimborso"
                        else "Converti $daScrivere rimborsi"
                    )
                }
            }
        }
    }
}

/** Cosa si e' deciso per una riga dell'anteprima. */
data class SceltaRimborso(
    val txnId: String,
    val inclusa: Boolean,
    val persona: String,
    val lineId: String?,
)

/**
 * Le spunte di partenza: dentro quelli che hanno una spesa **e** un nome, sulla
 * proposta migliore.
 *
 * Chi non ha uno dei due parte fuori e non dentro. Una riga proposta gia'
 * spuntata che non si e' guardata e' una riga che verra' scritta comunque, e
 * qui si scrive sullo storico di cinque anni.
 */
private fun sceltaIniziale(proposte: List<RefundCandidate>): Map<String, SceltaRimborso> =
    proposte.associate { proposta ->
        val migliore = proposta.matches.firstOrNull()
        proposta.txnId to SceltaRimborso(
            txnId = proposta.txnId,
            inclusa = migliore != null && proposta.suggestedPerson != null,
            persona = proposta.suggestedPerson.orEmpty(),
            lineId = migliore?.lineId,
        )
    }

@Composable
private fun RigaProposta(
    proposta: RefundCandidate,
    scelta: SceltaRimborso,
    onCambia: (SceltaRimborso) -> Unit,
) {
    val abbinata = proposta.matches.firstOrNull { it.lineId == scelta.lineId }

    Card(Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(14.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(
                checked = scelta.inclusa,
                enabled = proposta.matches.isNotEmpty(),
                onCheckedChange = { onCambia(scelta.copy(inclusa = it)) },
            )
            Spacer(Modifier.width(8.dp))

            // Il rimborso com'e' adesso.
            Column(Modifier.width(280.dp)) {
                Text(
                    proposta.note?.takeIf { it.isNotBlank() } ?: "(senza nota)",
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    "${italiana(proposta.date)} · ${Money(proposta.amount, "EUR").format()} €",
                    style = MaterialTheme.typography.bodySmall,
                    
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(16.dp))

            // Chi ha rimborsato.
            OutlinedTextField(
                value = scelta.persona,
                onValueChange = { onCambia(scelta.copy(persona = it)) },
                label = { Text("Chi ha rimborsato") },
                singleLine = true,
                modifier = Modifier.width(200.dp),
            )
            Spacer(Modifier.width(16.dp))

            // Quale spesa.
            Column(Modifier.weight(1f)) {
                if (proposta.matches.isEmpty()) {
                    Text(
                        "Nessuna spesa da abbinare: resta l'entrata che è.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    SelettoreSpesa(
                        matches = proposta.matches,
                        scelta = abbinata,
                        onScegli = { onCambia(scelta.copy(lineId = it?.lineId)) },
                    )
                }
            }
        }
    }
}

/** Quale spesa ha rimborsato, fra quelle proposte, con il motivo accanto. */
@Composable
private fun SelettoreSpesa(
    matches: List<ExpenseMatch>,
    scelta: ExpenseMatch?,
    onScegli: (ExpenseMatch?) -> Unit,
) {
    var aperto by remember { mutableStateOf(false) }

    Box {
        Column(Modifier.clickable { aperto = true }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    scelta?.let {
                        "${it.note?.takeIf { n -> n.isNotBlank() } ?: "(senza nota)"} · " +
                            "${Money(it.amount, "EUR").format()} €"
                    } ?: "Nessuna spesa",
                    fontWeight = FontWeight.Medium,
                )
                androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.ExpandMore, contentDescription = null)
            }
            Text(
                scelta?.reason ?: "questo rimborso non verrà convertito",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        DropdownMenu(expanded = aperto, onDismissRequest = { aperto = false }) {
            matches.forEach { candidata ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(
                                "${candidata.note?.takeIf { it.isNotBlank() } ?: "(senza nota)"} · " +
                                    "${Money(candidata.amount, "EUR").format()} €"
                            )
                            Text(
                                "${italiana(candidata.date)} · ${candidata.reason}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    onClick = { onScegli(candidata); aperto = false },
                )
            }
            DropdownMenuItem(
                text = { Text("Nessuna: lascialo com'è") },
                onClick = { onScegli(null); aperto = false },
            )
        }
    }
}

private val MESI = listOf(
    "gen", "feb", "mar", "apr", "mag", "giu",
    "lug", "ago", "set", "ott", "nov", "dic",
)

private fun italiana(data: LocalDate) = "${data.day} ${MESI[data.month.ordinal]} ${data.year}"



