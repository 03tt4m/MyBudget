package it.mybudget.android

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.sp
import it.mybudget.core.db.Account
import it.mybudget.core.db.Category
import it.mybudget.core.model.CategoryKind
import it.mybudget.core.model.TxnKind
import it.mybudget.core.home.oggi
import it.mybudget.core.txn.Calcolatrice
import it.mybudget.core.txn.LineDraft
import it.mybudget.core.txn.SaveResult
import it.mybudget.core.txn.TransactionDraft
import kotlinx.datetime.LocalDate

/**
 * Inserimento e modifica di un movimento.
 *
 * L'obiettivo e' salvare una spesa normale in tre tocchi: importo sul
 * tastierino, eventualmente una categoria diversa da quella proposta, e salva.
 * Tutto il resto - data, conto, nota - arriva gia' compilato con quello che si
 * e' usato l'ultima volta, e si tocca solo quando serve cambiarlo.
 */
@Composable
fun EditorTransazione(
    container: AppContainer,
    transazioneDaModificare: String?,
    onChiudi: () -> Unit,
) {
    val esistente = remember(transazioneDaModificare) {
        transazioneDaModificare?.let { container.transactions.load(it) }
    }

    var tipo by remember { mutableStateOf(esistente?.kind ?: TxnKind.EXPENSE) }
    val predefiniti = remember(tipo) { container.suggestions.defaults(tipo) }

    val conti = remember { container.db.accountQueries.selectActiveAccounts(container.ledgerId).executeAsList() }
    val categorie = remember(tipo) {
        val genere = if (tipo == TxnKind.INCOME) CategoryKind.INCOME else CategoryKind.EXPENSE
        container.db.categoryQueries.selectAllCategories(container.ledgerId).executeAsList()
            .filter { it.kind == genere.code }
    }

    val calc = remember(esistente) {
        Calcolatrice(esistente?.lines?.firstOrNull()?.amount?.let { kotlin.math.abs(it) } ?: 0)
    }
    var versioneCalc by remember { mutableIntStateOf(0) }

    var data by remember { mutableStateOf(esistente?.date ?: oggi()) }
    var nota by remember { mutableStateOf(esistente?.note.orEmpty()) }
    var contoId by remember { mutableStateOf(esistente?.lines?.firstOrNull()?.accountId ?: predefiniti.accountId) }
    var contoDestinazione by remember { mutableStateOf(esistente?.lines?.getOrNull(1)?.accountId) }
    var categoriaId by remember { mutableStateOf(esistente?.lines?.firstOrNull()?.categoryId ?: predefiniti.categoryId) }

    var selettoreCategorie by remember { mutableStateOf(false) }
    var selettoreConti by remember { mutableStateOf<Int?>(null) }
    var confermaCancellazione by remember { mutableStateOf(false) }
    var problemi by remember { mutableStateOf<List<String>>(emptyList()) }

    val suggerimenti = remember(nota, tipo) {
        if (nota.length < 2) emptyList() else container.suggestions.notes(nota, tipo, limite = 3)
    }

    fun costruisci(): TransactionDraft {
        val importo = calc.value
        val righe = when (tipo) {
            TxnKind.TRANSFER -> listOf(
                LineDraft(contoId.orEmpty(), null, amount = -importo),
                LineDraft(contoDestinazione.orEmpty(), null, amount = importo),
            )
            TxnKind.INCOME -> listOf(LineDraft(contoId.orEmpty(), categoriaId, amount = importo))
            else -> listOf(LineDraft(contoId.orEmpty(), categoriaId, amount = -importo))
        }
        return TransactionDraft(
            id = esistente?.id, kind = tipo, date = data, note = nota, lines = righe,
        )
    }

    // Il tasto indietro deve riportare da dove si e' arrivati, non chiudere
    // l'applicazione: senza, un movimento a meta' si perde e si finisce fuori.
    BackHandler(enabled = true) {
        when {
            selettoreCategorie -> selettoreCategorie = false
            selettoreConti != null -> selettoreConti = null
            confermaCancellazione -> confermaCancellazione = false
            else -> onChiudi()
        }
    }

    if (selettoreCategorie) {
        SelettoreCategorie(
            categorie = categorie,
            selezionata = categoriaId,
            onScegli = { categoriaId = it; selettoreCategorie = false },
            onChiudi = { selettoreCategorie = false },
        )
        return
    }

    selettoreConti?.let { quale ->
        SelettoreConti(
            conti = conti,
            selezionato = if (quale == 0) contoId else contoDestinazione,
            onScegli = {
                if (quale == 0) contoId = it else contoDestinazione = it
                selettoreConti = null
            },
            onChiudi = { selettoreConti = null },
        )
        return
    }

    if (confermaCancellazione) {
        AlertDialog(
            onDismissRequest = { confermaCancellazione = false },
            title = { Text("Eliminare il movimento?") },
            text = { Text("Sparisce dagli elenchi e dai totali. L'operazione non si annulla.") },
            confirmButton = {
                TextButton(onClick = {
                    esistente?.id?.let { container.transactions.delete(it) }
                    confermaCancellazione = false
                    onChiudi()
                }) { Text("Elimina") }
            },
            dismissButton = {
                TextButton(onClick = { confermaCancellazione = false }) { Text("Annulla") }
            },
        )
    }

    // Quando si scrive la nota si apre la tastiera di sistema, che coprirebbe
    // sia il tastierino sia il pulsante Salva. In quel momento il tastierino
    // non serve - si sta scrivendo testo, non cifre - quindi sparisce e lascia
    // il posto al pulsante, che deve restare raggiungibile.
    val tastieraAperta = WindowInsets.ime.getBottom(LocalDensity.current) > 0

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().imePadding().padding(horizontal = 16.dp)) {

            Row(
                Modifier.fillMaxWidth().padding(top = 28.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onChiudi) { Text("Annulla") }
                Text(
                    if (esistente == null) "Nuovo movimento" else "Modifica",
                    fontWeight = FontWeight.SemiBold,
                )
                if (esistente != null) {
                    TextButton(onClick = { confermaCancellazione = true }) { Text("Elimina") }
                } else {
                    Spacer(Modifier.size(64.dp))
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    TxnKind.EXPENSE to "Spesa",
                    TxnKind.INCOME to "Entrata",
                    TxnKind.TRANSFER to "Giroconto",
                ).forEach { (k, etichetta) ->
                    FilterChip(
                        selected = tipo == k,
                        onClick = { tipo = k; categoriaId = null },
                        label = { Text(etichetta) },
                    )
                }
            }

            // --- l'importo, la cosa piu' grande dello schermo ---
            Spacer(Modifier.height(20.dp))
            Box(Modifier.fillMaxWidth(), Alignment.Center) {
                Text(
                    "${calc.display} €".also { versioneCalc },
                    fontSize = 44.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = when (tipo) {
                        TxnKind.INCOME -> MaterialTheme.colorScheme.primary
                        TxnKind.TRANSFER -> MaterialTheme.colorScheme.onSurface
                        else -> MaterialTheme.colorScheme.error
                    },
                )
            }
            if (calc.hasPendingOperation) {
                Text(
                    "operazione in corso",
                    Modifier.fillMaxWidth(),
                    style = MaterialTheme.typography.labelSmall,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(16.dp))
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AssistChip(
                    onClick = { selettoreConti = 0 },
                    label = { Text(conti.firstOrNull { it.id == contoId }?.name ?: "Scegli conto") },
                )
                if (tipo == TxnKind.TRANSFER) {
                    Text("→", Modifier.padding(top = 8.dp))
                    AssistChip(
                        onClick = { selettoreConti = 1 },
                        label = {
                            Text(conti.firstOrNull { it.id == contoDestinazione }?.name ?: "Conto di arrivo")
                        },
                    )
                } else {
                    AssistChip(
                        onClick = { selettoreCategorie = true },
                        label = {
                            Text(categorie.firstOrNull { it.id == categoriaId }?.name ?: "Categoria")
                        },
                    )
                }
                AssistChip(
                    onClick = { data = data.minusUnGiorno() },
                    label = { Text(etichettaData(data)) },
                )
            }

            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = nota,
                onValueChange = { nota = it },
                label = { Text("Nota") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            )

            // Con cinque anni di storico dentro, quasi sempre la nota che si
            // sta scrivendo esiste gia': accettandola arrivano anche categoria
            // e conto di quella volta.
            suggerimenti.forEach { s ->
                Row(
                    Modifier.fillMaxWidth().padding(top = 6.dp).clickable {
                        nota = s.note
                        s.categoryId?.let { categoriaId = it }
                        s.accountId?.let { contoId = it }
                    },
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(s.note, style = MaterialTheme.typography.bodySmall)
                    Text(
                        "usata ${s.uses} volte",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (problemi.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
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

            Spacer(Modifier.weight(1f))

            if (!tastieraAperta) {
                Tastierino(
                    onCifra = { calc.digit(it); versioneCalc++ },
                    onOperazione = { calc.operation(it); versioneCalc++ },
                    onUguale = { calc.equals(); versioneCalc++ },
                    onCancella = { calc.backspace(); versioneCalc++ },
                )
                Spacer(Modifier.height(10.dp))
            }
            Button(
                onClick = {
                    if (calc.hasPendingOperation) calc.equals()
                    when (val esito = container.transactions.save(costruisci())) {
                        is SaveResult.Saved -> onChiudi()
                        is SaveResult.Invalid -> problemi = esito.problems
                    }
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) {
                Text(if (esistente == null) "Salva" else "Salva modifiche")
            }
            Spacer(Modifier.height(if (tastieraAperta) 8.dp else 20.dp))
        }
    }
}

/**
 * Tastierino numerico con le quattro operazioni.
 *
 * La spesa reale arriva spesso gia' in pezzi: "12,50 + 8" quando si divide un
 * conto. Senza calcolatrice, tocca farlo a mente prima di aprire l'app.
 */
@Composable
private fun Tastierino(
    onCifra: (Int) -> Unit,
    onOperazione: (Char) -> Unit,
    onUguale: () -> Unit,
    onCancella: () -> Unit,
) {
    val righe = listOf(
        listOf("7", "8", "9", "÷"),
        listOf("4", "5", "6", "×"),
        listOf("1", "2", "3", "−"),
        listOf("C", "0", "=", "+"),
    )
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        righe.forEach { riga ->
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                riga.forEach { tasto ->
                    val operatore = tasto in listOf("÷", "×", "−", "+", "=")
                    Card(
                        Modifier.weight(1f).height(56.dp).clickable {
                            when (tasto) {
                                "C" -> onCancella()
                                "=" -> onUguale()
                                "÷" -> onOperazione('/')
                                "×" -> onOperazione('*')
                                "−" -> onOperazione('-')
                                "+" -> onOperazione('+')
                                else -> onCifra(tasto.toInt())
                            }
                        },
                    ) {
                        Box(Modifier.fillMaxSize(), Alignment.Center) {
                            Text(
                                tasto,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = if (operatore) FontWeight.Normal else FontWeight.Medium,
                                color = if (operatore) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SelettoreCategorie(
    categorie: List<Category>,
    selezionata: String?,
    onScegli: (String) -> Unit,
    onChiudi: () -> Unit,
) {
    val famiglie = categorie.filter { it.parent_id == null }
    Surface(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            item {
                Spacer(Modifier.height(28.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Categoria", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    TextButton(onClick = onChiudi) { Text("Chiudi") }
                }
                Spacer(Modifier.height(8.dp))
            }
            items(famiglie, key = { it.id }) { famiglia ->
                val figli = categorie.filter { it.parent_id == famiglia.id }
                Column(Modifier.padding(vertical = 4.dp)) {
                    Card(
                        Modifier.fillMaxWidth().clickable { onScegli(famiglia.id) },
                    ) {
                        Text(
                            famiglia.name,
                            Modifier.padding(14.dp),
                            fontWeight = if (famiglia.id == selezionata) FontWeight.Bold else FontWeight.Medium,
                        )
                    }
                    figli.forEach { figlio ->
                        Text(
                            figlio.name,
                            Modifier.fillMaxWidth().clickable { onScegli(figlio.id) }
                                .padding(start = 26.dp, top = 10.dp, bottom = 10.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (figlio.id == selezionata) FontWeight.Bold else FontWeight.Normal,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SelettoreConti(
    conti: List<Account>,
    selezionato: String?,
    onScegli: (String) -> Unit,
    onChiudi: () -> Unit,
) {
    Surface(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            item {
                Spacer(Modifier.height(28.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Conto", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    TextButton(onClick = onChiudi) { Text("Chiudi") }
                }
                Spacer(Modifier.height(8.dp))
            }
            items(conti, key = { it.id }) { conto ->
                Card(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { onScegli(conto.id) },
                ) {
                    Text(
                        conto.name,
                        Modifier.padding(14.dp),
                        fontWeight = if (conto.id == selezionato) FontWeight.Bold else FontWeight.Normal,
                    )
                }
            }
        }
    }
}

private fun LocalDate.minusUnGiorno(): LocalDate = LocalDate.fromEpochDays(toEpochDays() - 1)

private fun etichettaData(data: LocalDate): String {
    val adesso = oggi()
    return when (data.toEpochDays()) {
        adesso.toEpochDays() -> "Oggi"
        adesso.toEpochDays() - 1 -> "Ieri"
        else -> {
            val mesi = listOf(
                "gen", "feb", "mar", "apr", "mag", "giu",
                "lug", "ago", "set", "ott", "nov", "dic",
            )
            "${data.day} ${mesi[data.month.ordinal]}"
        }
    }
}
