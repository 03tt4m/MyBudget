package it.mybudget.android

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import it.mybudget.core.claim.ClaimView
import it.mybudget.core.claim.PersonNode

/**
 * Quello che nell'editor riguarda i crediti.
 *
 * Sta in un file suo perche' l'editor ha gia' abbastanza da fare, e perche'
 * queste due schede compaiono su tipi di movimento diversi: la marcatura sulle
 * spese, il collegamento sulle entrate.
 */

/** Cosa si e' deciso su "da farsi rimborsare" per la riga in corso. */
data class Rimborso(
    val attivo: Boolean = false,
    val personaId: String? = null,
    /** Testo, perche' e' quello che si sta scrivendo. Vuoto = tutto l'importo. */
    val atteso: String = "",
)

/**
 * La spunta "da farsi rimborsare" su una spesa.
 *
 * L'importo atteso parte vuoto e vuol dire "tutto": di una spesa fatta per
 * qualcun altro torna quasi sempre tutto. Si scrive solo quando la cena era
 * anche tua.
 */
@Composable
fun SchedaRimborso(
    stato: Rimborso,
    persone: List<PersonNode>,
    importoSpesa: Long,
    onCambia: (Rimborso) -> Unit,
    onNuovaPersona: () -> Unit,
) {
    var menuPersone by remember { mutableStateOf(false) }
    val persona = persone.firstOrNull { it.id == stato.personaId }
    val atteso = leggiImporto(stato.atteso) ?: importoSpesa

    Card(Modifier.fillMaxWidth()) {
        Column {
            SpuntaConNota(
                titolo = "Da farsi rimborsare",
                nota = "Chi ti deve indietro questa spesa, e quanto.",
                valore = stato.attivo,
                onCambia = { onCambia(stato.copy(attivo = it)) },
            )

            if (stato.attivo) {
                HorizontalDivider(Modifier.padding(horizontal = 12.dp))

                Box {
                    Row(
                        Modifier.fillMaxWidth().clickable { menuPersone = true }
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Chi",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            persona?.let {
                                Box(
                                    Modifier.size(10.dp).clip(CircleShape).background(
                                        coloreDaHex(it.color) ?: MaterialTheme.colorScheme.primary
                                    )
                                )
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(
                                persona?.name ?: "Scegli",
                                fontWeight = if (persona != null) FontWeight.Medium
                                else FontWeight.Normal,
                                color = if (persona != null) MaterialTheme.colorScheme.onSurface
                                else MaterialTheme.colorScheme.error,
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("›", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    DropdownMenu(expanded = menuPersone, onDismissRequest = { menuPersone = false }) {
                        persone.forEach { p ->
                            DropdownMenuItem(
                                leadingIcon = {
                                    Box(
                                        Modifier.size(12.dp).clip(CircleShape).background(
                                            coloreDaHex(p.color) ?: MaterialTheme.colorScheme.primary
                                        )
                                    )
                                },
                                text = { Text(p.name) },
                                onClick = {
                                    menuPersone = false
                                    onCambia(stato.copy(personaId = p.id))
                                },
                            )
                        }
                        if (persone.isNotEmpty()) HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text("Aggiungi una persona…") },
                            onClick = { menuPersone = false; onNuovaPersona() },
                        )
                    }
                }

                HorizontalDivider(Modifier.padding(horizontal = 12.dp))
                Column(Modifier.padding(14.dp)) {
                    OutlinedTextField(
                        value = stato.atteso,
                        onValueChange = { onCambia(stato.copy(atteso = it)) },
                        label = { Text("Quanto ti torna (€)") },
                        placeholder = { Text(importo(importoSpesa)) },
                        supportingText = {
                            Text(
                                if (stato.atteso.isBlank()) "Vuoto: tutta la spesa."
                                else "Il resto (${importo((importoSpesa - atteso).coerceAtLeast(0))}) resta tuo."
                            )
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                }
            }
        }
    }
}

/**
 * Su un'entrata: quali crediti aperti sta chiudendo.
 *
 * Una sola entrata puo' chiuderne piu' di uno - il bonifico che copre tre
 * cene - e puo' chiuderli anche solo in parte. Selezionandoli si propone
 * quello che manca, fino a esaurire l'importo dell'entrata.
 */
@Composable
fun SchedaSaldature(
    aperti: List<ClaimView>,
    scelti: Map<String, Long>,
    importoEntrata: Long,
    /**
     * Quanto di questa entrata sta gia' rimborsando dei crediti. Non e' zero
     * quando si sta riaprendo l'entrata nata da un rimborso: quei soldi hanno
     * gia' un destinatario, e proporli una seconda volta li conterebbe due.
     */
    giaImpegnato: Long,
    onCambia: (Map<String, Long>) -> Unit,
) {
    if (aperti.isEmpty()) return

    val assegnato = scelti.values.sum()
    val residuo = importoEntrata - giaImpegnato - assegnato

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text("Chiude dei crediti", fontWeight = FontWeight.Medium)
            Text(
                if (giaImpegnato > 0)
                    "Di questa entrata, ${importo(giaImpegnato)} rimborsano già delle spese. " +
                        "Qui si aggiungono altri crediti."
                else "Segna quali rimborsi sono arrivati con questa entrata.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))

            aperti.forEach { credito ->
                val scelto = credito.id in scelti
                Row(
                    Modifier.fillMaxWidth().clickable {
                        onCambia(
                            if (scelto) scelti - credito.id
                            // Si propone quello che manca, ma senza sforare
                            // l'entrata: piu' di cosi' non e' arrivato.
                            else scelti + (credito.id to minOf(credito.remaining, residuo).coerceAtLeast(0))
                        )
                    }.padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(if (scelto) "☑" else "☐", Modifier.padding(end = 10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "${credito.personName} · ${credito.note?.takeIf { it.isNotBlank() } ?: "senza nota"}",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            dataItaliana(credito.date),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        importo(scelti[credito.id] ?: credito.remaining),
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (scelto) verde() else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (scelti.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer).padding(10.dp)
                ) {
                    Text(
                        if (residuo == 0L)
                            "L'entrata copre esattamente i crediti scelti."
                        else if (residuo > 0)
                            "${importo(residuo)} dell'entrata non chiudono nessun credito."
                        else
                            "I crediti scelti valgono ${importo(-residuo)} più dell'entrata.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
        }
    }
}
