package it.mybudget.android

import it.mybudget.ui.*

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.mybudget.core.category.TagNode
import it.mybudget.core.cercando
import it.mybudget.core.home.TagLabel

/**
 * I tag su un movimento.
 *
 * Esistevano gia' come schermata - si creavano, si rinominavano, si
 * archiviavano - ma non c'era nessun modo di attaccarne uno a una spesa: una
 * sezione del menu che non serviva a niente. Qui c'e' il pezzo che mancava.
 *
 * Sono trasversali alle categorie e risolvono i casi che un albero non regge:
 * "viaggio USA 2022" taglia di traverso alimentari, trasporti e regali. Per
 * questo se ne possono mettere piu' di uno, mentre di categoria ce n'e' una.
 */

/** Un tag come si legge in mezzo ad altre cose: pastiglia piccola e colorata. */
@Composable
fun PastigliaTag(
    nome: String,
    colore: String?,
    piccola: Boolean = false,
) {
    val tinta = coloreDaHex(colore) ?: MaterialTheme.colorScheme.primary
    Row(
        Modifier.clip(RoundedCornerShape(50))
            .background(tinta.copy(alpha = 0.14f))
            .padding(
                horizontal = if (piccola) 7.dp else 10.dp,
                vertical = if (piccola) 2.dp else 4.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(if (piccola) 5.dp else 7.dp).clip(CircleShape).background(tinta))
        Spacer(Modifier.width(if (piccola) 4.dp else 6.dp))
        Text(
            nome,
            style = if (piccola) MaterialTheme.typography.labelSmall
            else MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/**
 * La fila dei tag di un movimento, che va a capo quando non ci sta.
 *
 * `FlowRow` e non una riga che scorre: i tag di un movimento sono due o tre, e
 * uno che sparisce oltre il bordo destro non lo cerca nessuno.
 */
@Composable
fun FilaTag(tags: List<TagLabel>, piccola: Boolean = false, modifier: Modifier = Modifier) {
    if (tags.isEmpty()) return
    FlowRow(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        tags.forEach { PastigliaTag(it.name, it.color, piccola) }
    }
}

/**
 * I tag da aggiungere in un colpo ai movimenti selezionati. [onFatto] dice se
 * e' cambiato qualcosa: la selezione si svuota solo allora, cosi' chi chiude
 * senza scegliere ritrova i movimenti ancora selezionati.
 */
@Composable
fun SelettoreTagInBlocco(
    tutti: List<TagNode>,
    selezione: Set<String>,
    onAggiungi: (txnIds: Set<String>, tagIds: Set<String>) -> Int,
    onFatto: (cambiati: Boolean) -> Unit,
) = SelettoreTag(
    tutti = tutti.filter { !it.archived },
    scelti = emptySet(),
    onConferma = { tagIds -> onFatto(onAggiungi(selezione, tagIds) > 0) },
    onChiudi = { onFatto(false) },
)

/**
 * La scelta dei tag: se ne prendono quanti se ne vuole, o nessuno.
 *
 * A differenza di conto e categoria non si chiude al primo tocco - se ne
 * possono volere due - quindi ci vuole un pulsante che dica quando si ha
 * finito. La casella di ricerca c'e' per lo stesso motivo per cui c'e' fra le
 * categorie: un "viaggio USA 2022" fra trenta tag si scrive prima di quanto si
 * scorra.
 */
@Composable
fun SelettoreTag(
    tutti: List<TagNode>,
    scelti: Set<String>,
    onConferma: (Set<String>) -> Unit,
    onChiudi: () -> Unit,
    onCrea: ((String) -> Pair<String?, List<String>>)? = null,
) {
    // Si lavora su una copia e si conferma alla fine: chiudendo con il tasto
    // indietro il movimento resta con i tag che aveva, che e' quello che ci si
    // aspetta da una schermata che ha un pulsante per confermare.
    // Indietro chiude il selettore e basta: senza, lo prendeva la schermata
    // sotto, che magari annullava la selezione dei movimenti.
    androidx.activity.compose.BackHandler(onBack = onChiudi)
    var selezione by remember(scelti) { mutableStateOf(scelti) }
    var cerca by remember { mutableStateOf("") }
    var dialogoNuovo by remember { mutableStateOf(false) }

    val visibili = remember(tutti, cerca) {
        if (cerca.isBlank()) tutti else cercando(tutti, cerca) { it.name }
    }

    if (dialogoNuovo && onCrea != null) {
        DialogoNuovoTagVeloce(
            nomeIniziale = cerca,
            onAnnulla = { dialogoNuovo = false },
            onCrea = { nome ->
                val (nuovoId, errs) = onCrea(nome)
                if (nuovoId != null) {
                    selezione = selezione + nuovoId
                    dialogoNuovo = false
                }
                errs
            },
        )
    }

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            LazyColumn(Modifier.weight(1f)) {
                item {
                    IntestazioneSelettore("Tag", onChiudi, etichettaChiudi = "Annulla")
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (tutti.size > 8) {
                            Box(Modifier.weight(1f)) {
                                CasellaRicerca(cerca) { cerca = it }
                            }
                            Spacer(Modifier.width(8.dp))
                        }
                        if (onCrea != null) {
                            TextButton(onClick = { dialogoNuovo = true }) {
                                Text("+ Nuovo tag")
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }

                if (tutti.isEmpty()) {
                    item {
                        NessunRisultato(
                            "Non hai ancora nessun tag. Puoi crearne uno adesso con il pulsante qui sopra."
                        )
                    }
                } else if (visibili.isEmpty()) {
                    item {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                            NessunRisultato("Nessun tag si chiama così.")
                            if (onCrea != null && cerca.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Button(onClick = { dialogoNuovo = true }) {
                                    Text("+ Crea tag \"$cerca\"")
                                }
                            }
                        }
                    }
                }

                items(visibili, key = { it.id }) { tag ->
                    val preso = tag.id in selezione
                    Card(
                        Modifier.fillMaxWidth().padding(vertical = 3.dp).clickable {
                            selezione = if (preso) selezione - tag.id else selezione + tag.id
                        }
                    ) {
                        Row(
                            Modifier.padding(14.dp).fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                Text(if (preso) "☑" else "☐")
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(
                                        tag.name,
                                        fontWeight = if (preso) FontWeight.SemiBold
                                        else FontWeight.Normal,
                                    )
                                    Text(
                                        movimenti(tag.movements),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Box(
                                Modifier.size(14.dp).clip(CircleShape).background(
                                    coloreDaHex(tag.color) ?: MaterialTheme.colorScheme.primary
                                )
                            )
                        }
                    }
                }
            }

            Button(
                onClick = { onConferma(selezione) },
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) {
                Text(
                    when (selezione.size) {
                        0 -> "Nessun tag"
                        1 -> "Metti 1 tag"
                        else -> "Metti ${selezione.size} tag"
                    }
                )
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

/** Come si legge la scelta dei tag sulla riga chiusa dell'editor. */
fun riassuntoTag(scelti: Set<String>, tutti: List<TagNode>): String? {
    val nomi = tutti.filter { it.id in scelti }.map { it.name }
    return when (nomi.size) {
        0 -> null
        1 -> nomi.first()
        2 -> nomi.joinToString(", ")
        // Oltre due i nomi non ci starebbero comunque, e tagliati a meta' non
        // direbbero quali sono: meglio dire quanti sono e basta.
        else -> "${nomi.first()} +${nomi.size - 1}"
    }
}

/** Dialogo per creare rapidamente un nuovo tag senza uscire dall'editor. */
@Composable
private fun DialogoNuovoTagVeloce(
    nomeIniziale: String,
    onAnnulla: () -> Unit,
    onCrea: (String) -> List<String>,
) {
    var nome by remember { mutableStateOf(nomeIniziale) }
    var problemi by remember { mutableStateOf<List<String>>(emptyList()) }

    AlertDialog(
        onDismissRequest = onAnnulla,
        title = { Text("Nuovo tag") },
        text = {
            Column {
                OutlinedTextField(
                    value = nome,
                    onValueChange = { nome = it; problemi = emptyList() },
                    label = { Text("Nome tag") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (problemi.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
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
                val errs = onCrea(nome)
                problemi = errs
            }) { Text("Aggiungi") }
        },
        dismissButton = { TextButton(onClick = onAnnulla) { Text("Annulla") } },
    )
}

