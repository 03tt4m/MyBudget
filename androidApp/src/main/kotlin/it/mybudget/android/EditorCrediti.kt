package it.mybudget.android

import it.mybudget.ui.*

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import it.mybudget.core.claim.DebitoreQuota

/**
 * Quello che nell'editor riguarda i crediti.
 *
 * Supporta la ripartizione su più debitori per importo, quote o percentuale.
 */

enum class ModalitaRipartizione(val etichetta: String) {
    IMPORTO("Per importo"),
    QUOTE("Per quote"),
    PERCENTUALE("Per percentuale"),
}

data class DebitoreVoce(
    val personaId: String,
    /** Valore digitato: euro per IMPORTO, numero di quote per QUOTE, percentuale per PERCENTUALE */
    val valoreTesto: String = "",
)

/** Cosa si e' deciso su "da farsi rimborsare" per la riga in corso. */
data class Rimborso(
    val attivo: Boolean = false,
    val debitori: List<DebitoreVoce> = emptyList(),
    val modalita: ModalitaRipartizione = ModalitaRipartizione.IMPORTO,
    /** Per retrocompatibilità con stato singolo. */
    val personaId: String? = null,
    val atteso: String = "",
) {
    val debitoriEffettivi: List<DebitoreVoce> get() {
        if (debitori.isNotEmpty()) return debitori
        if (personaId != null) return listOf(DebitoreVoce(personaId, atteso))
        return emptyList()
    }
}

/** Calcola le quote in centesimi per ciascun debitore. */
fun calcolaQuoteRimborsi(
    importoSpesa: Long,
    debitori: List<DebitoreVoce>,
    modalita: ModalitaRipartizione,
): Map<String, Long> {
    if (debitori.isEmpty()) return emptyMap()
    return when (modalita) {
        ModalitaRipartizione.IMPORTO -> {
            debitori.associate { d ->
                val quota = if (debitori.size == 1 && d.valoreTesto.isBlank()) importoSpesa
                else (leggiImporto(d.valoreTesto) ?: 0L).coerceAtLeast(0L)
                d.personaId to quota
            }
        }
        ModalitaRipartizione.QUOTE -> {
            val parti = debitori.map { d ->
                val p = d.valoreTesto.trim().toIntOrNull()?.coerceAtLeast(1) ?: 1
                d.personaId to p
            }
            val sommaParti = parti.sumOf { it.second }
            if (sommaParti <= 0) return debitori.associate { it.personaId to 0L }
            var assegnati = 0L
            val res = mutableMapOf<String, Long>()
            parti.forEachIndexed { i, (pid, p) ->
                val quota = if (i == parti.lastIndex) {
                    (importoSpesa - assegnati).coerceAtLeast(0L)
                } else {
                    val q = (importoSpesa * p) / sommaParti
                    assegnati += q
                    q
                }
                res[pid] = quota
            }
            res
        }
        ModalitaRipartizione.PERCENTUALE -> {
            debitori.associate { d ->
                val perc = d.valoreTesto.trim().replace(',', '.').toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
                val quota = kotlin.math.round(importoSpesa * (perc / 100.0)).toLong().coerceAtLeast(0L)
                d.personaId to quota
            }
        }
    }
}

/**
 * La scheda "da farsi rimborsare" su una spesa, con supporto a più debitori e ripartizioni.
 */
@Composable
fun SchedaRimborso(
    stato: Rimborso,
    persone: List<PersonNode>,
    importoSpesa: Long,
    onCambia: (Rimborso) -> Unit,
    onNuovaPersona: () -> Unit,
) {
    var menuAggiungi by remember { mutableStateOf(false) }
    val debitori = stato.debitoriEffettivi
    val quoteCalcolate = remember(importoSpesa, debitori, stato.modalita) {
        calcolaQuoteRimborsi(importoSpesa, debitori, stato.modalita)
    }
    val sommaRimborsi = quoteCalcolate.values.sum()
    val personeMappa = remember(persone) { persone.associateBy { it.id } }

    Card(Modifier.fillMaxWidth()) {
        Column {
            SpuntaConNota(
                titolo = "Da farsi rimborsare",
                nota = "Chi ti deve indietro questa spesa, e quanto.",
                valore = stato.attivo,
                // Nessuna persona preselezionata: la prima dell'elenco
                // alfabetico non vuol dire niente, e chi non guarda finiva per
                // far rimborsare la spesa alla persona sbagliata.
                onCambia = { attivo -> onCambia(stato.copy(attivo = attivo)) },
            )

            if (stato.attivo) {
                HorizontalDivider(Modifier.padding(horizontal = 12.dp))

                // Selettore modalità ripartizione
                Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                    Text(
                        "Modalità di ripartizione",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ModalitaRipartizione.entries.forEach { mod ->
                            FilterChip(
                                selected = stato.modalita == mod,
                                onClick = { onCambia(stato.copy(modalita = mod)) },
                                label = { Text(mod.etichetta) },
                            )
                        }
                    }
                }

                HorizontalDivider(Modifier.padding(horizontal = 12.dp))

                // Elenco debitori
                Column(Modifier.padding(vertical = 4.dp)) {
                    debitori.forEachIndexed { index, deb ->
                        val p = personeMappa[deb.personaId]
                        val quotaCent = quoteCalcolate[deb.personaId] ?: 0L

                        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp)) {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        Modifier.size(12.dp).clip(CircleShape).background(
                                            coloreDaHex(p?.color) ?: MaterialTheme.colorScheme.primary
                                        )
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        p?.name ?: "Persona",
                                        fontWeight = FontWeight.Medium,
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                                if (debitori.size > 1) {
                                    IconButton(
                                        onClick = {
                                            val nuovaLista = debitori.filterIndexed { i, _ -> i != index }
                                            onCambia(stato.copy(debitori = nuovaLista))
                                        },
                                        modifier = Modifier.size(32.dp),
                                    ) {
                                        Icon(
                                            Icons.Rounded.Delete,
                                            contentDescription = "Rimuovi debitore",
                                            modifier = Modifier.size(18.dp),
                                            tint = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.height(4.dp))
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                OutlinedTextField(
                                    value = deb.valoreTesto,
                                    onValueChange = { nuovoTesto ->
                                        val aggiornati = debitori.mapIndexed { i, item ->
                                            if (i == index) item.copy(valoreTesto = nuovoTesto) else item
                                        }
                                        onCambia(stato.copy(debitori = aggiornati))
                                    },
                                    label = {
                                        Text(
                                            when (stato.modalita) {
                                                ModalitaRipartizione.IMPORTO -> "Importo (€)"
                                                ModalitaRipartizione.QUOTE -> "Quote (parti)"
                                                ModalitaRipartizione.PERCENTUALE -> "Percentuale (%)"
                                            }
                                        )
                                    },
                                    placeholder = {
                                        Text(
                                            when (stato.modalita) {
                                                ModalitaRipartizione.IMPORTO -> importo(importoSpesa)
                                                ModalitaRipartizione.QUOTE -> "1"
                                                ModalitaRipartizione.PERCENTUALE -> "50"
                                            }
                                        )
                                    },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                )
                                Text(
                                    "= ${importo(quotaCent)}",
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                        if (index < debitori.lastIndex) {
                            HorizontalDivider(Modifier.padding(horizontal = 14.dp, vertical = 4.dp))
                        }
                    }

                    // Pulsante aggiungi persona
                    Box(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                        TextButton(onClick = { menuAggiungi = true }) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                if (debitori.isEmpty()) "Scegli chi ti deve il rimborso"
                                else "+ Aggiungi un'altra persona"
                            )
                        }
                        DropdownMenu(expanded = menuAggiungi, onDismissRequest = { menuAggiungi = false }) {
                            val giaScelti = debitori.map { it.personaId }.toSet()
                            val disponibili = persone.filter { it.id !in giaScelti }
                            disponibili.forEach { p ->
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
                                        menuAggiungi = false
                                        onCambia(stato.copy(debitori = debitori + DebitoreVoce(p.id)))
                                    },
                                )
                            }
                            if (disponibili.isNotEmpty()) HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Nuova persona…") },
                                onClick = {
                                    menuAggiungi = false
                                    onNuovaPersona()
                                },
                            )
                        }
                    }

                    HorizontalDivider(Modifier.padding(horizontal = 12.dp))

                    // Riepilogo quote e carico personale
                    Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                "Totale da farsi rimborsare:",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                importo(sommaRimborsi),
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        val aTuoCarico = importoSpesa - sommaRimborsi
                        if (aTuoCarico > 0) {
                            Spacer(Modifier.height(2.dp))
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    "Resta a tuo carico:",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    importo(aTuoCarico),
                                    fontFamily = FontFamily.Monospace,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        } else if (aTuoCarico < 0) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                "Attenzione: i rimborsi superano la spesa di ${importo(-aTuoCarico)}.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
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
