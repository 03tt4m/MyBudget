package it.mybudget.next.ui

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.window.Dialog
import it.mybudget.core.account.AccountGroup
import it.mybudget.core.account.AccountView
import it.mybudget.core.category.CategoryNode
import it.mybudget.core.category.TagNode
import it.mybudget.core.db.Currency

/*
 * I dialoghi di scelta riusati dall'editor e dalla griglia. Nessuno di loro
 * legge il database: ricevono le liste già pronte e restituiscono la scelta.
 */

@Composable
fun SelettoreConto(
    gruppi: List<AccountGroup>,
    escluso: String?,
    titolo: String,
    onScegli: (AccountView) -> Unit,
    onChiudi: () -> Unit,
) {
    var cerca by remember { mutableStateOf("") }
    val visibili = remember(gruppi, escluso, cerca) {
        val base = if (escluso == null) gruppi
        else gruppi.map { it.copy(accounts = it.accounts.filterNot { c -> c.id == escluso }) }
        if (cerca.isBlank()) base.filter { it.accounts.isNotEmpty() }
        else base.map { it.copy(accounts = it.accounts.filter { c -> c.name.contains(cerca, ignoreCase = true) }) }
            .filter { it.accounts.isNotEmpty() }
    }
    Dialog(onDismissRequest = onChiudi) {
        Surface(Modifier.widthIn(min = 380.dp, max = 460.dp).heightIn(max = 580.dp), shape = RoundedCornerShape(12.dp)) {
            Column(Modifier.padding(20.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(titolo, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    TextButton(onClick = onChiudi) { Text("Chiudi") }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = cerca, onValueChange = { cerca = it }, modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Cerca conto...") }, singleLine = true,
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    trailingIcon = if (cerca.isNotEmpty()) {
                        { IconButton(onClick = { cerca = "" }) { Icon(Icons.Rounded.Close, contentDescription = "Cancella", modifier = Modifier.size(18.dp)) } }
                    } else null,
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.fillMaxWidth()) {
                    visibili.forEach { gruppo ->
                        item(key = "g_${gruppo.typeId}") {
                            Text(gruppo.typeName.uppercase(), Modifier.padding(top = 12.dp, bottom = 4.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        items(gruppo.accounts, key = { it.id }) { conto ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).clickable { onScegli(conto) }.padding(horizontal = 6.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(conto.name, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f).padding(end = 12.dp))
                                Text(
                                    importo(conto.balance, conto.currency, conto.currency),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1, softWrap = false,
                                )
                            }
                        }
                    }
                    if (visibili.isEmpty()) {
                        item { Text("Nessun conto trovato", Modifier.padding(24.dp).fillMaxWidth(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
        }
    }
}

@Composable
fun SelettoreValuta(valute: List<Currency>, onScegli: (String) -> Unit, onChiudi: () -> Unit) {
    var cerca by remember { mutableStateOf("") }
    val trovate = remember(cerca, valute) {
        if (cerca.isBlank()) valute else valute.filter { it.code.contains(cerca, true) || it.name.contains(cerca, true) }
    }
    Dialog(onDismissRequest = onChiudi) {
        Surface(Modifier.widthIn(min = 380.dp, max = 460.dp).heightIn(max = 560.dp), shape = RoundedCornerShape(12.dp)) {
            Column(Modifier.padding(20.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Valuta", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    TextButton(onClick = onChiudi) { Text("Chiudi") }
                }
                OutlinedTextField(cerca, { cerca = it }, Modifier.fillMaxWidth().padding(vertical = 6.dp), singleLine = true, placeholder = { Text("Cerca…") })
                LazyColumn(Modifier.fillMaxWidth()) {
                    items(trovate, key = { it.code }) { v ->
                        Row(Modifier.fillMaxWidth().clickable { onScegli(v.code) }.padding(vertical = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column {
                                Text(v.code, fontWeight = FontWeight.Medium)
                                Text(v.name, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            v.symbol?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Sceglie i tag di un movimento. [onCrea] restituisce il tag creato e i
 * problemi: la creazione scrive nel database, e chi chiama decide dove.
 */
@Composable
fun SelettoreTag(
    tutti: List<TagNode>,
    scelti: Set<String>,
    onConferma: (Set<String>) -> Unit,
    onChiudi: () -> Unit,
    onCrea: ((String) -> Pair<TagNode?, List<String>>)? = null,
) {
    var selezione by remember { mutableStateOf(scelti) }
    var elenco by remember { mutableStateOf(tutti) }
    var dialogoNuovo by remember { mutableStateOf(false) }

    if (dialogoNuovo && onCrea != null) {
        DialogoTesto(
            titolo = "Nuovo tag", etichetta = "Nome tag", conferma = "Aggiungi",
            onAnnulla = { dialogoNuovo = false },
            onConferma = { nome ->
                val (nodo, errori) = onCrea(nome)
                if (nodo != null) {
                    elenco = elenco + nodo
                    selezione = selezione + nodo.id
                    dialogoNuovo = false
                }
                errori
            },
        )
    }

    Dialog(onDismissRequest = onChiudi) {
        Surface(Modifier.widthIn(min = 340.dp, max = 420.dp).heightIn(max = 500.dp), shape = RoundedCornerShape(12.dp)) {
            Column(Modifier.padding(20.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Tag", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    if (onCrea != null) TextButton(onClick = { dialogoNuovo = true }) { Text("+ Nuovo tag") }
                }
                LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false)) {
                    val attivi = elenco.filter { !it.archived }
                    if (attivi.isEmpty()) {
                        item { Text("Nessun tag disponibile.", Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    items(attivi, key = { it.id }) { t ->
                        val scelto = t.id in selezione
                        Row(
                            Modifier.fillMaxWidth().clickable { selezione = if (scelto) selezione - t.id else selezione + t.id }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            androidx.compose.material3.Checkbox(scelto, onCheckedChange = null, modifier = Modifier.padding(end = 10.dp))
                            Text(t.name)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onChiudi) { Text("Annulla") }
                    Button(onClick = { onConferma(selezione) }) { Text("Conferma") }
                }
            }
        }
    }
}

/** Un nome da scrivere: nuova persona, nuovo tag. [onConferma] restituisce i problemi, vuoto se è andata bene. */
@Composable
fun DialogoTesto(
    titolo: String,
    etichetta: String,
    conferma: String,
    iniziale: String = "",
    onAnnulla: () -> Unit,
    onConferma: (String) -> List<String>,
) {
    var testo by remember { mutableStateOf(iniziale) }
    var problemi by remember { mutableStateOf<List<String>>(emptyList()) }
    AlertDialog(
        onDismissRequest = onAnnulla,
        title = { Text(titolo) },
        text = {
            Column {
                OutlinedTextField(testo, { testo = it; problemi = emptyList() }, Modifier.fillMaxWidth(), label = { Text(etichetta) }, singleLine = true)
                if (problemi.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(problemi.joinToString("\n"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = { TextButton(onClick = { problemi = onConferma(testo) }) { Text(conferma) } },
        dismissButton = { TextButton(onClick = onAnnulla) { Text("Annulla") } },
    )
}

/**
 * Crea una categoria. La famiglia di appartenenza si sceglie da un elenco
 * dentro il dialogo stesso, non da una tendina: una tendina aperta sopra un
 * dialogo non compariva, ed era il motivo per cui non si riusciva a
 * scegliere il "genitore".
 */
@Composable
fun DialogoNuovaCategoria(
    nomeIniziale: String,
    famiglie: List<CategoryNode>,
    onAnnulla: () -> Unit,
    onCrea: (nome: String, parentId: String?) -> List<String>,
) {
    var nome by remember { mutableStateOf(nomeIniziale) }
    var parentId by remember { mutableStateOf<String?>(null) }
    var problemi by remember { mutableStateOf<List<String>>(emptyList()) }

    AlertDialog(
        onDismissRequest = onAnnulla,
        title = { Text("Nuova categoria") },
        text = {
            Column(Modifier.widthIn(min = 320.dp)) {
                OutlinedTextField(nome, { nome = it; problemi = emptyList() }, Modifier.fillMaxWidth(), label = { Text("Nome") }, singleLine = true)
                Spacer(Modifier.height(12.dp))
                Text("Dentro quale famiglia?", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LazyColumn(Modifier.heightIn(max = 220.dp).fillMaxWidth()) {
                    item {
                        RigaFamiglia("Nessuna: è una famiglia a sé", parentId == null) { parentId = null }
                    }
                    items(famiglie, key = { it.id }) { f ->
                        RigaFamiglia(f.name, parentId == f.id) { parentId = f.id }
                    }
                }
                if (problemi.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(problemi.joinToString("\n"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = { TextButton(onClick = { problemi = onCrea(nome, parentId) }) { Text("Crea") } },
        dismissButton = { TextButton(onClick = onAnnulla) { Text("Annulla") } },
    )
}

@Composable
private fun RigaFamiglia(testo: String, scelta: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp))
            .background(if (scelta) MaterialTheme.colorScheme.secondaryContainer else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(if (scelta) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant))
        Spacer(Modifier.width(10.dp))
        Text(testo, fontWeight = if (scelta) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
fun DialogoConfermaUscita(onScarta: () -> Unit, onAnnulla: () -> Unit) {
    AlertDialog(
        onDismissRequest = onAnnulla,
        title = { Text("Uscire senza salvare?") },
        text = { Text("Quello che hai scritto andrà perso.") },
        confirmButton = { TextButton(onClick = onScarta) { Text("Esci senza salvare", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = onAnnulla) { Text("Resta") } },
    )
}
