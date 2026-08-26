package it.mybudget.core.importer

import it.mybudget.core.db.MyBudgetDb

/**
 * Trasforma le righe lette in un'anteprima leggibile, e soprattutto trova i
 * problemi prima che diventino dati sbagliati.
 *
 * Le regole di riconoscimento vengono da un'analisi fatta sul file vero, dove
 * ogni insidia qui elencata si e' presentata davvero almeno una volta.
 */
class ImportAnalyzer(
    private val db: MyBudgetDb? = null,
    private val ledgerId: String? = null,
) {

    fun analyze(parsed: ParsedWorkbook): ImportPreview {
        val movimenti = parsed.movements
        val bonifici = parsed.transfers

        val conti = analizzaConti(movimenti, bonifici)
        val categorie = analizzaCategorie(movimenti)
        val avvisi = buildList {
            addAll(avvisoSaldiMancanti(conti))
            addAll(avvisoNomiSimili(conti))
            addAll(avvisoSplitManuali(movimenti))
            addAll(avvisoContiOrfani(movimenti, bonifici))
            addAll(avvisoValutaEstera(movimenti))
            addAll(avvisoDuplicati(movimenti))
            if (parsed.skipped.isNotEmpty()) {
                add(
                    ImportWarning(
                        ImportWarning.Kind.SKIPPED_ROWS,
                        "${parsed.skipped.size} righe non sono state lette e resteranno fuori dall'import.",
                        parsed.skipped.take(10).map {
                            "${it.sheet} riga ${it.line}: ${it.reason}"
                        },
                    )
                )
            }
        }

        val date = parsed.rows.map { it.date }.sorted()
        return ImportPreview(
            accounts = conti,
            categories = categorie,
            warnings = avvisi,
            skipped = parsed.skipped,
            expenses = movimenti.count { !it.income },
            incomes = movimenti.count { it.income },
            transfers = bonifici.size,
            firstDate = date.firstOrNull(),
            lastDate = date.lastOrNull(),
            totalExpenses = movimenti.filter { !it.income }.sumOf { it.amountBase },
            totalIncomes = movimenti.filter { it.income }.sumOf { it.amountBase },
        )
    }

    // ------------------------------------------------------------------ conti

    private fun analizzaConti(
        movimenti: List<ParsedRow.Movement>,
        bonifici: List<ParsedRow.Transfer>,
    ): List<DiscoveredAccount> {
        val nomi = sortedSetOf<String>()
        movimenti.forEach { nomi += it.account }
        bonifici.forEach { nomi += it.fromAccount; nomi += it.toAccount }

        return nomi.map { nome ->
            val suoi = movimenti.filter { it.account == nome }
            val entrate = suoi.filter { it.income }.sumOf { it.amountAccount }
            val uscite = suoi.filter { !it.income }.sumOf { it.amountAccount }
            val inArrivo = bonifici.filter { it.toAccount == nome }.sumOf { it.amountIn }
            val inPartenza = bonifici.filter { it.fromAccount == nome }.sumOf { it.amountOut }

            DiscoveredAccount(
                name = nome,
                movements = suoi.size +
                    bonifici.count { it.fromAccount == nome || it.toAccount == nome },
                currencies = suoi.map { it.accountCurrency }.toSet().ifEmpty { setOf("EUR") },
                suggestedType = tipoDaNome(nome),
                impliedBalance = entrate - uscite + inArrivo - inPartenza,
            )
        }
    }

    /**
     * Indovina il tipo dal nome. Non e' magia: sono i nomi che compaiono
     * davvero nel file, piu' qualche parola generica. Quando non ne riconosce
     * nessuna propone "prepagata", che e' il caso piu' frequente, e comunque
     * l'utente puo' cambiarlo.
     */
    private fun tipoDaNome(nome: String): String {
        val n = nome.lowercase()
        return when {
            n.contains("contant") || n.contains("cash") || n.contains("portafogl") -> "cash"
            n.contains("deposito") || n.contains("salvadanaio") -> "cash"
            n.contains("risparm") || n.contains("savings") -> "savings"
            n.contains("libretto") || n.contains("buoni") || n.contains("fruttifer") ||
                n.contains("titoli") || n.contains("etf") -> "investment"
            n.contains("usd") || n.contains("dollar") || n.contains("sterlin") ||
                n.contains("franch") || n.contains("ester") || n.contains("valuta") ||
                n.contains("foreign") -> "foreign"
            n.contains("saldo ") || n.contains("amazon") || n.contains("temu") ||
                n.contains("zalando") || n.contains("decathlon") || n.contains("prozis") ||
                n.contains("gift") || n.contains("regalo") || n.contains("buono") ||
                n.contains("negozio") || n.contains("credito ") -> "store"
            n.contains("carta di credito") || n.contains("credit card") -> "credit_card"
            // "Conto ..." arriva qui solo dopo che valuta estera e credito
            // negoziante hanno gia' avuto la loro occasione, quindi un nome
            // che comincia per "conto" e' quasi sempre un conto bancario.
            n.contains("banca") || n.contains("intesa") || n.contains("unicredit") ||
                n.contains("poste") || n.startsWith("conto") -> "bank"
            else -> "prepaid"
        }
    }

    // -------------------------------------------------------------- categorie

    private fun analizzaCategorie(movimenti: List<ParsedRow.Movement>): List<DiscoveredCategory> =
        movimenti.groupBy { it.income to it.category }
            .map { (chiave, righe) ->
                val (income, nome) = chiave
                // La destinazione si decide riga per riga guardando il commento:
                // per i negozi online la categoria di origine da sola non dice
                // niente, ed e' proprio quello il caso piu' numeroso.
                val destinazioni = righe.map { CategoryMapping.target(nome, income, it.note) }
                val prevalente = destinazioni.groupingBy { it.slug }.eachCount()
                    .maxByOrNull { it.value }?.key.orEmpty()
                DiscoveredCategory(
                    name = nome.ifBlank { "(senza categoria)" },
                    income = income,
                    movements = righe.size,
                    total = righe.sumOf { it.amountBase },
                    suggestedTarget = prevalente,
                    suggestedTags = destinazioni.flatMap { it.tags }.distinct(),
                )
            }
            .sortedWith(compareBy({ it.income }, { -it.movements }))

    // ---------------------------------------------------------------- avvisi

    private fun avvisoSaldiMancanti(conti: List<DiscoveredAccount>): List<ImportWarning> {
        val mancanti = conti.filter { it.needsOpeningBalance }
        if (mancanti.isEmpty()) return emptyList()
        return listOf(
            ImportWarning(
                ImportWarning.Kind.MISSING_OPENING_BALANCE,
                "${mancanti.size} conti risultano in negativo perche' manca il saldo iniziale. " +
                    "Si possono sistemare adesso o in qualunque momento dalle impostazioni del conto.",
                mancanti.map { "${it.name}: ${formatta(it.impliedBalance)}" },
            )
        )
    }

    private fun avvisoNomiSimili(conti: List<DiscoveredAccount>): List<ImportWarning> {
        val gruppi = conti.groupBy { it.name.trim().lowercase() }.filterValues { it.size > 1 }
        if (gruppi.isEmpty()) return emptyList()
        return listOf(
            ImportWarning(
                ImportWarning.Kind.SIMILAR_ACCOUNT_NAMES,
                "Alcuni conti hanno nomi che differiscono solo per spazi o maiuscole.",
                gruppi.values.map { g -> g.joinToString(" / ") { "\"${it.name}\"" } },
            )
        )
    }

    /**
     * Gli acquisti spezzati a mano su due conti, riconoscibili dal suffisso
     * "(1/2)" nel commento. Nell'app nuova diventano una transazione a due
     * righe, che e' il modo giusto di rappresentarli.
     */
    private fun avvisoSplitManuali(movimenti: List<ParsedRow.Movement>): List<ImportWarning> {
        val candidati = movimenti.filter { SPLIT.containsMatchIn(it.note) }
        if (candidati.isEmpty()) return emptyList()

        val coppie = candidati
            .groupBy { it.date to SPLIT.replace(it.note, "").trim().trimEnd('-').trim() }
            .filterValues { it.size > 1 }

        if (coppie.isEmpty()) return emptyList()
        return listOf(
            ImportWarning(
                ImportWarning.Kind.MANUAL_SPLIT,
                "${coppie.size} acquisti sembrano spezzati a mano su piu' conti. " +
                    "Vengono importati come una transazione unica con piu' righe.",
                coppie.keys.take(8).map { (data, nota) -> "$data — $nota" },
            )
        )
    }

    private fun avvisoContiOrfani(
        movimenti: List<ParsedRow.Movement>,
        bonifici: List<ParsedRow.Transfer>,
    ): List<ImportWarning> {
        val conEntrate = movimenti.filter { it.income }.map { it.account }.toSet() +
            bonifici.map { it.toAccount }.toSet()
        val orfani = movimenti.filter { !it.income }.map { it.account }.toSet() - conEntrate
        if (orfani.isEmpty()) return emptyList()
        return listOf(
            ImportWarning(
                ImportWarning.Kind.ORPHAN_ACCOUNT,
                "Alcuni conti hanno solo uscite e nessuna entrata: probabilmente sono " +
                    "doppioni di altri conti, oppure conti da archiviare.",
                orfani.sorted(),
            )
        )
    }

    private fun avvisoValutaEstera(movimenti: List<ParsedRow.Movement>): List<ImportWarning> {
        val estere = movimenti.filter { it.accountCurrency != it.baseCurrency }
        if (estere.isEmpty()) return emptyList()
        val valute = estere.map { it.accountCurrency }.toSet()
        return listOf(
            ImportWarning(
                ImportWarning.Kind.FOREIGN_CURRENCY,
                "${estere.size} movimenti sono in valuta diversa dall'euro (${valute.joinToString()}). " +
                    "Vengono importati con entrambi gli importi e il tasso ricalcolato.",
                estere.take(6).map { "${it.date} ${it.account}: ${formatta(it.amountAccount)} ${it.accountCurrency}" },
            )
        )
    }

    /**
     * Cerca movimenti gia' presenti a database con stessa data, conto e
     * importo. Non li blocca: li segnala, perche' due caffe' identici nello
     * stesso giorno sono perfettamente possibili.
     */
    private fun avvisoDuplicati(movimenti: List<ParsedRow.Movement>): List<ImportWarning> {
        val database = db ?: return emptyList()
        val registro = ledgerId ?: return emptyList()

        val esistenti = database.txnQueries.selectTxnsBetween(registro, Long.MIN_VALUE, Long.MAX_VALUE)
            .executeAsList()
        if (esistenti.isEmpty()) return emptyList()

        val chiaviEsistenti = esistenti.mapNotNull { txn ->
            database.txnQueries.selectLinesOfTxn(txn.id).executeAsList().firstOrNull()?.let { linea ->
                "${txn.txn_date}|${linea.account_id}|${kotlin.math.abs(linea.amount)}"
            }
        }.toSet()

        val sospetti = movimenti.filter { m ->
            chiaviEsistenti.any { it.endsWith("|${m.amountAccount}") }
        }
        if (sospetti.isEmpty()) return emptyList()
        return listOf(
            ImportWarning(
                ImportWarning.Kind.POSSIBLE_DUPLICATES,
                "${sospetti.size} movimenti somigliano a righe gia' presenti. " +
                    "Controllali: potrebbero essere un secondo import dello stesso file.",
                sospetti.take(8).map { "${it.date} ${it.account} ${formatta(it.amountBase)}" },
            )
        )
    }

    private fun formatta(centesimi: Long): String {
        val segno = if (centesimi < 0) "-" else ""
        val abs = kotlin.math.abs(centesimi)
        return "$segno${abs / 100},${(abs % 100).toString().padStart(2, '0')}"
    }

    private companion object {
        val SPLIT = Regex("\\(\\s*\\d\\s*/\\s*\\d\\s*\\)")
    }
}
