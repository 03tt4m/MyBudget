package it.mybudget.android

import it.mybudget.ui.*

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import it.mybudget.core.claim.Reimbursed
import it.mybudget.core.model.Money
import it.mybudget.core.txn.LineDraft
import kotlin.math.abs

/**
 * Le voci di un movimento diviso, e le spese che un'entrata sta rimborsando.
 *
 * Un movimento puo' avere piu' righe: una cena divisa fra due categorie, uno
 * split ricostruito dall'import, e soprattutto l'entrata di un rimborso, che
 * nasce con una riga per ogni spesa rimborsata piu' una per l'eventuale extra.
 *
 * L'editor prima ne leggeva una sola e al salvataggio riscriveva quella:
 * bastava aprire una di queste transazioni e premere Salva per far sparire
 * tutto il resto, e con lui dei soldi che erano entrati davvero.
 */

/** Una voce mentre la si sta compilando: testo, perche' e' quello che si scrive. */
data class VoceInModifica(
    /** Nullo per una voce nuova, altrimenti la sua posizione fra le altre. */
    val indice: Int?,
    val importo: String,
    val contoId: String?,
    val categoriaId: String?,
    val nota: String,
    /**
     * La riga da cui si e' partiti, per non perdere per strada quello che la
     * finestra non mostra: la valuta e i tassi di cambio. Ricostruirla da zero
     * farebbe diventare euro una riga in franchi senza dirlo a nessuno.
     */
    val originale: LineDraft? = null,
) {
    /** La riga rimessa insieme con quello che si e' scritto. */
    fun applicata(centesimi: Long, entrata: Boolean): LineDraft {
        val conSegno = if (entrata) centesimi else -centesimi
        val base = originale ?: LineDraft(accountId = "", amount = 0)
        return base.copy(
            accountId = contoId.orEmpty(),
            categoryId = categoriaId,
            amount = conSegno,
            // In valuta base i due importi coincidono. Quando non e' la stessa,
            // l'importo in euro si rifa' dal tasso applicato invece di restare
            // quello di prima, che parlava di un'altra cifra.
            amountBase = when {
                base.currency == "EUR" -> null
                base.appliedRate != null -> (conSegno * base.appliedRate!!).toLong()
                else -> base.amountBase
            },
            note = nota.ifBlank { null },
        )
    }

    companion object {
        fun da(riga: LineDraft, indice: Int) = VoceInModifica(
            indice = indice,
            // Senza segno: il verso lo decide il tipo di movimento, e vederlo
            // negativo in una spesa e' una ripetizione che confonde e basta.
            importo = Money(abs(riga.amount), riga.currency).format(),
            contoId = riga.accountId,
            categoriaId = riga.categoryId,
            nota = riga.note.orEmpty(),
            originale = riga,
        )
    }
}

/**
 * Le voci oltre la prima.
 *
 * La prima riga resta quella grande in cima, con il tastierino: e' il caso di
 * tutti i giorni e non deve cambiare. Le altre stanno qui sotto, e la scheda
 * compare vuota - solo il pulsante per aggiungerne - finche' non servono.
 */
@Composable
fun SchedaVoci(
    voci: List<LineDraft>,
    entrata: Boolean,
    /** L'importo della prima riga, per poter dire il totale. */
    primaVoce: Long,
    /** Come si chiama la prima riga: la sua categoria, se l'ha gia' scelta. */
    titoloPrimaVoce: String?,
    nomeConto: (String?) -> String?,
    nomeCategoria: (String?) -> String?,
    onApri: (Int) -> Unit,
    onAggiungi: () -> Unit,
) {
    if (voci.isEmpty()) {
        TextButton(onClick = onAggiungi) { Text("+ Dividi in più voci") }
        return
    }

    val totale = primaVoce + voci.sumOf { abs(it.amount) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = 6.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    "Diviso in ${voci.size + 1} voci",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    "in tutto ${importo(totale)}",
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = FontFamily.Monospace,
                    color = if (entrata) verde() else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            HorizontalDivider(Modifier.padding(horizontal = 14.dp))

            // La prima non si tocca da qui: si modifica in cima, dove c'e' il
            // tastierino. Mostrarla lo stesso serve a far tornare il conto.
            RigaVoce(
                titolo = titoloPrimaVoce ?: "Voce principale",
                sotto = "importo e categoria si cambiano qui sopra",
                valore = primaVoce,
                entrata = entrata,
                onClick = null,
            )
            voci.forEachIndexed { indice, riga ->
                RigaVoce(
                    titolo = riga.note?.takeIf { it.isNotBlank() }
                        ?: nomeCategoria(riga.categoryId)
                        ?: "(senza descrizione)",
                    sotto = listOfNotNull(
                        nomeCategoria(riga.categoryId)?.takeIf { !riga.note.isNullOrBlank() },
                        nomeConto(riga.accountId),
                    ).joinToString(" · ").ifBlank { "manca la categoria" },
                    valore = abs(riga.amount),
                    entrata = entrata,
                    onClick = { onApri(indice) },
                )
            }
            TextButton(onClick = onAggiungi, modifier = Modifier.padding(start = 6.dp)) {
                Text("+ Aggiungi una voce")
            }
        }
    }
}

@Composable
private fun RigaVoce(
    titolo: String,
    sotto: String,
    valore: Long,
    entrata: Boolean,
    onClick: (() -> Unit)?,
) {
    Row(
        Modifier.fillMaxWidth()
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                titolo,
                style = MaterialTheme.typography.bodyMedium,
                color = if (onClick == null) MaterialTheme.colorScheme.onSurfaceVariant
                else MaterialTheme.colorScheme.onSurface,
            )
            if (sotto.isNotBlank()) {
                Text(
                    sotto,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Text(
            importo(valore),
            fontFamily = FontFamily.Monospace,
            style = MaterialTheme.typography.bodyMedium,
            color = if (entrata) verde() else MaterialTheme.colorScheme.onSurface,
        )
        if (onClick != null) {
            Spacer(Modifier.width(6.dp))
            Text("›", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Una voce alla volta: importo, dove va, e come si chiama. */
@Composable
fun DialogoVoce(
    voce: VoceInModifica,
    entrata: Boolean,
    nomeConto: String?,
    nomeCategoria: String?,
    onCambia: (VoceInModifica) -> Unit,
    onScegliConto: () -> Unit,
    onScegliCategoria: () -> Unit,
    onAnnulla: () -> Unit,
    onElimina: (() -> Unit)?,
    onConferma: (LineDraft) -> Unit,
) {
    val quanto = leggiImporto(voce.importo)

    AlertDialog(
        onDismissRequest = onAnnulla,
        title = { Text(if (voce.indice == null) "Aggiungi una voce" else "Modifica la voce") },
        text = {
            Column {
                OutlinedTextField(
                    value = voce.importo,
                    onValueChange = { onCambia(voce.copy(importo = it)) },
                    label = { Text("Importo (€)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                Spacer(Modifier.height(10.dp))
                RigaSceltaCompatta("Categoria", nomeCategoria, onScegliCategoria)
                RigaSceltaCompatta("Conto", nomeConto, onScegliConto)
                Spacer(Modifier.height(4.dp))
                OutlinedTextField(
                    value = voce.nota,
                    onValueChange = { onCambia(voce.copy(nota = it)) },
                    label = { Text("Descrizione") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                onElimina?.let {
                    Spacer(Modifier.height(6.dp))
                    TextButton(onClick = it, contentPadding = PaddingValues(4.dp)) {
                        Text("Togli questa voce", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                // Una voce senza importo o senza conto non e' una voce a meta':
                // e' una riga che al salvataggio verrebbe rifiutata, e tanto
                // vale dirlo adesso invece che dopo.
                enabled = quanto != null && quanto > 0 &&
                    !voce.contoId.isNullOrBlank() && !voce.categoriaId.isNullOrBlank(),
                onClick = { onConferma(voce.applicata(quanto!!, entrata)) },
            ) { Text(if (voce.indice == null) "Aggiungi" else "Salva") }
        },
        dismissButton = { TextButton(onClick = onAnnulla) { Text("Annulla") } },
    )
}

@Composable
private fun RigaSceltaCompatta(etichetta: String, valore: String?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            etichetta,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                valore ?: "Scegli",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (valore != null) FontWeight.Medium else FontWeight.Normal,
                color = if (valore != null) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.error,
            )
            Spacer(Modifier.width(6.dp))
            Text("›", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * Che cosa sta rimborsando questa entrata.
 *
 * Non si indovina dalle righe - quelle portano un testo - ma si legge dalle
 * saldature, che sanno esattamente quale credito hanno chiuso. Ogni voce porta
 * alla spesa che rimborsa: e' la domanda che ci si fa aprendo un bonifico da
 * centocinquanta euro tre mesi dopo.
 *
 * @param totale l'importo dell'entrata, per poter dire quanto di quei soldi non
 *   sta rimborsando niente.
 */
@Composable
fun SchedaSpeseRimborsate(
    rimborsate: List<Reimbursed>,
    totale: Long,
    onApriSpesa: (String) -> Unit,
) {
    val coperto = rimborsate.sumOf { it.amount }
    val extra = totale - coperto

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = 6.dp)) {
            Text(
                if (rimborsate.size == 1) "Rimborsa questa spesa"
                else "Rimborsa ${rimborsate.size} spese",
                Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
            )
            HorizontalDivider(Modifier.padding(horizontal = 14.dp))

            rimborsate.forEach { voce ->
                RigaVoce(
                    titolo = voce.claim.note?.takeIf { it.isNotBlank() } ?: "(senza nota)",
                    sotto = "${voce.claim.personName} · ${dataItaliana(voce.claim.date)} · " +
                        "tocca per aprire la spesa",
                    valore = voce.amount,
                    entrata = true,
                    onClick = { onApriSpesa(voce.claim.txnId) },
                )
            }

            if (extra > 0) {
                RigaVoce(
                    titolo = "In più del dovuto",
                    sotto = "",
                    valore = extra,
                    entrata = true,
                    onClick = null,
                )
            }
        }
    }
}
