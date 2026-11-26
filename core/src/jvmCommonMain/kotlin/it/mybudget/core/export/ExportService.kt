package it.mybudget.core.export

import it.mybudget.core.db.MyBudgetDb
import it.mybudget.core.home.DateRange
import it.mybudget.core.model.Money
import it.mybudget.core.model.TxnKind
import java.io.File
import kotlinx.datetime.LocalDate

/**
 * Che cosa un export ha bisogno di sapere prima di partire.
 *
 * Non tutti chiedono qualcosa: l'Excel dei movimenti prende tutto il registro
 * e basta. Sta scritto qui e non nella schermata perche' e' una proprieta' del
 * documento - un estratto conto senza conti non e' un estratto conto - e una
 * schermata che se lo ricordasse per conto suo se lo dimenticherebbe al primo
 * documento nuovo.
 */
enum class SceltaExport { NIENTE, CONTI, PERSONE }

/**
 * Che cosa si puo' portare via.
 *
 * Sei documenti e non uno solo perche' rispondono a domande diverse, e un
 * unico export "completo" non ne soddisferebbe nessuna: chi vuole tornare a
 * un'altra applicazione ha bisogno delle colonne di prima, chi vuole
 * archiviare ha bisogno di tutti i campi, chi deve controllare un conto ha
 * bisogno del saldo progressivo, chi vuole capire dove sono andati i soldi ha
 * bisogno dei confronti, e chi deve farsi restituire dei soldi ha bisogno di
 * qualcosa da mandare alla persona che glieli deve.
 */
enum class TipoExport(
    val etichetta: String,
    val descrizione: String,
    val estensione: String,
    /** Che cosa va scelto prima di poterlo generare. */
    val scelta: SceltaExport = SceltaExport.NIENTE,
) {
    EXCEL_COMPATIBILE(
        "Excel come prima",
        "I tre fogli Spese, Entrate e Bonifici con le colonne identiche " +
            "all'export da cui è nato questo archivio: è la porta per tornare indietro.",
        "xlsx",
    ),
    EXCEL_COMPLETO(
        "Excel completo",
        "Tutto quello che l'app sa: sottocategorie, tag, split riga per riga, " +
            "tassi applicati, crediti e conti.",
        "xlsx",
    ),
    EXCEL_ESTRATTO(
        "Estratto conto Excel",
        "Saldo iniziale, movimenti con il saldo progressivo, saldo finale in formato foglio di calcolo.",
        "xlsx",
        scelta = SceltaExport.CONTI,
    ),
    PDF_ESTRATTO(
        "Estratto conto PDF",
        "Saldo iniziale, movimenti con il saldo progressivo, saldo finale. " +
            "Di un conto solo, di una tipologia, o di quelli che scegli tu.",
        "pdf",
        scelta = SceltaExport.CONTI,
    ),
    PDF_REPORT(
        "Report analitico PDF",
        "Entrate e uscite del periodo, ripartizione per categoria a confronto con " +
            "il periodo prima, patrimonio e crediti aperti.",
        "pdf",
    ),
    PDF_PERSONE(
        "Estratto per debitore PDF",
        "Quello che hai anticipato per una persona e quello che è rientrato, in " +
            "fila: le spese già rimborsate e quelle no, con i saldi.",
        "pdf",
        scelta = SceltaExport.PERSONE,
    ),
    EXCEL_PERSONE(
        "Estratto per debitore Excel",
        "Le stesse righe dell'estratto in PDF, ma da poterci lavorare sopra.",
        "xlsx",
        scelta = SceltaExport.PERSONE,
    ),
}

/** Com'e' andata: il file scritto, oppure il motivo per cui non si e' potuto. */
sealed interface EsitoExport {
    data class Fatto(val file: File, val righe: Int) : EsitoExport
    data class Vuoto(val messaggio: String) : EsitoExport
    data class Fallito(val messaggio: String) : EsitoExport
}

/**
 * Costruisce i documenti da portare via.
 *
 * Sta in `jvmCommon` e non nel codice comune per una ragione sola: qui si
 * scrivono dei file, e un file e' `java.io.File` su tutte e due le piattaforme
 * di questo progetto. Quello che si puo' sbagliare davvero - un saldo
 * progressivo, un giroconto contato due volte - sta pero' in `ExportRepository`,
 * nel codice comune, dove i test lo raggiungono senza dover aprire un
 * documento per guardarci dentro.
 *
 * **L'export non chiede mai niente al server.** E' il documento del registro
 * che sta su questo dispositivo, e va bene cosi': se la sincronizzazione e'
 * indietro, l'export lo e' con lei, e dirlo e' meglio che far finta di sapere
 * cosa c'e' altrove.
 */
class ExportService(
    private val db: MyBudgetDb,
    private val ledgerId: String,
) {

    private val dati = ExportRepository(db, ledgerId)

    /**
     * Chi puo' comparire in un estratto per debitore.
     *
     * Passa da qui e non da [ExportRepository] perche' le due interfacce
     * parlano con un oggetto solo: la schermata chiede "cosa posso esportare e
     * per chi" e non deve sapere che sotto ci sono due classi.
     */
    fun debitori(): List<Pair<String, String>> = dati.debitori()

    /**
     * @param accountIds per l'estratto conto: vuoto vuol dire tutti i conti.
     * @param titoloConti come si chiama la scelta fatta - "Contanti", "Conti
     *   bancari", "3 conti scelti" - e non si ricava da qui: chi ha scelto sa
     *   perche' l'ha fatto, e "Conto Principale, Contanti, Revolut" in cima a
     *   un documento e' un titolo che non si legge.
     * @param personId per l'estratto per debitore: nullo vuol dire tutti.
     */
    fun esporta(
        tipo: TipoExport,
        destinazione: File,
        periodo: DateRange,
        nomePeriodo: String,
        accountIds: Set<String> = emptySet(),
        titoloConti: String = "Tutti i conti",
        personId: String? = null,
        periodoPrima: DateRange? = null,
        nomePeriodoPrima: String? = null,
        modalitaGiroconti: ModalitaGiroconti = ModalitaGiroconti.INCLUDI,
        raggruppamento: RaggruppamentoConti = RaggruppamentoConti.CRONOLOGICO,
    ): EsitoExport = try {
        when (tipo) {
            TipoExport.EXCEL_COMPATIBILE -> excelCompatibile(destinazione, periodo)
            TipoExport.EXCEL_COMPLETO -> excelCompleto(destinazione, periodo)
            TipoExport.EXCEL_ESTRATTO ->
                excelEstrattoConto(destinazione, accountIds, titoloConti, periodo, modalitaGiroconti, raggruppamento)
            TipoExport.PDF_ESTRATTO ->
                estrattoConto(destinazione, accountIds, titoloConti, periodo, nomePeriodo, modalitaGiroconti, raggruppamento)

            TipoExport.PDF_REPORT ->
                report(destinazione, periodo, nomePeriodo, periodoPrima, nomePeriodoPrima)

            TipoExport.PDF_PERSONE -> estrattoPersone(destinazione, personId, periodo, nomePeriodo)
            TipoExport.EXCEL_PERSONE -> excelPersone(destinazione, personId, periodo)
        }
    } catch (guaio: Exception) {
        // Un export che fallisce non deve chiudere l'app: il file a meta' si
        // toglie di mezzo, perche' un .xlsx troncato si apre e mostra dei dati
        // che sembrano veri.
        destinazione.delete()
        EsitoExport.Fallito(guaio.message ?: "Non è stato possibile scrivere il file.")
    }

    /**
     * Come si chiama il file.
     *
     * La data davanti e in formato ISO, non "28 agosto": e' l'unico modo perche'
     * una cartella con dentro venti export si ordini da sola nell'ordine in cui
     * sono stati fatti.
     */
    fun nomeFile(tipo: TipoExport, oggi: LocalDate, dettaglio: String? = null): String {
        val pezzi = listOfNotNull(
            "mybudget",
            "%04d-%02d-%02d".format(oggi.year, oggi.month.ordinal + 1, oggi.day),
            when (tipo) {
                TipoExport.EXCEL_COMPATIBILE -> "movimenti"
                TipoExport.EXCEL_COMPLETO -> "completo"
                TipoExport.EXCEL_ESTRATTO -> "estratto"
                TipoExport.PDF_ESTRATTO -> "estratto"
                TipoExport.PDF_REPORT -> "report"
                TipoExport.PDF_PERSONE, TipoExport.EXCEL_PERSONE -> "debitori"
            },
            dettaglio?.let { pulisci(it) }?.takeIf { it.isNotEmpty() },
        )
        return pezzi.joinToString("-") + "." + tipo.estensione
    }

    // ----------------------------------------------------------- i documenti

    /**
     * I tre fogli come li faceva l'applicazione di prima.
     *
     * Le colonne sono quelle, nello stesso ordine, comprese quelle che questa
     * applicazione non riempie mai - "Importo in valuta della transazione" -
     * perche' "compatibile" vuol dire che il lettore dell'import lo riconosce
     * senza sapere chi l'ha scritto. E' la porta d'uscita: finche' esiste, i
     * cinque anni di storico non sono prigionieri di questa app.
     *
     * Le rettifiche di cassa finiscono fra le spese o fra le entrate secondo il
     * segno. Non hanno un foglio loro nel formato vecchio, e lasciarle fuori
     * vorrebbe dire un foglio che non torna con i saldi dell'app.
     */
    private fun excelCompatibile(destinazione: File, periodo: DateRange): EsitoExport {
        val voci = dati.voci(periodo)
        if (voci.isEmpty()) return EsitoExport.Vuoto("Nel periodo scelto non c'è nessun movimento.")

        val movimenti = voci.filter { it.tipo != TxnKind.TRANSFER }
        val spese = movimenti.filter { it.esce }
        val entrate = movimenti.filterNot { it.esce }
        val giroconti = dati.giroconti(voci)

        fun rigaMovimento(voce: VoceEsportata) = listOf(
            Cella.Data(voce.data.toEpochDays().toLong()),
            Cella.Testo(voce.categoriaCompleta.orEmpty()),
            Cella.Testo(voce.conto),
            // Sempre positivo, come nel file di origine: li' il verso lo diceva
            // il foglio in cui la riga stava, non il segno.
            Cella.Soldi(abs(voce.importoBase)),
            Cella.Testo(voce.valutaBase),
            Cella.Soldi(abs(voce.importo)),
            Cella.Testo(voce.valuta),
            Cella.Vuota,
            Cella.Vuota,
            Cella.Testo(voce.tag.joinToString(", ")),
            Cella.Testo(notaCompleta(voce)),
        )

        XlsxWriter().write(
            destinazione,
            listOf(
                Foglio(
                    "Spese", "elenco spese", COLONNE_MOVIMENTI,
                    spese.map { rigaMovimento(it) },
                ),
                Foglio(
                    "Entrate", "elenco entrate", COLONNE_MOVIMENTI,
                    entrate.map { rigaMovimento(it) },
                ),
                Foglio(
                    "Bonifici", "elenco bonifici", COLONNE_BONIFICI,
                    giroconti.map { g ->
                        listOf(
                            Cella.Data(g.data.toEpochDays().toLong()),
                            Cella.Testo(g.da),
                            Cella.Testo(g.a),
                            Cella.Soldi(g.importoUscita),
                            Cella.Testo(g.valutaUscita),
                            Cella.Soldi(g.importoEntrata),
                            Cella.Testo(g.valutaEntrata),
                            Cella.Testo(g.nota.orEmpty()),
                        )
                    },
                ),
            ),
        )
        return EsitoExport.Fatto(destinazione, spese.size + entrate.size + giroconti.size)
    }

    /**
     * Tutto quello che l'applicazione sa, su quattro fogli.
     *
     * Una riga per riga di movimento e non per movimento: e' l'unico modo per
     * far vedere uno split, che nel formato vecchio si poteva solo simulare
     * scrivendo due volte la stessa spesa. Le colonne "Voce" e "Di" rimettono
     * insieme i pezzi leggendo il foglio.
     */
    private fun excelCompleto(destinazione: File, periodo: DateRange): EsitoExport {
        val voci = dati.voci(periodo)
        if (voci.isEmpty()) return EsitoExport.Vuoto("Nel periodo scelto non c'è nessun movimento.")

        val report = dati.report(periodo, "")
        val movimenti = Foglio(
            "Movimenti", "tutti i movimenti, una riga per voce",
            listOf(
                "Data", "Ora", "Tipo", "Conto", "Categoria", "Sottocategoria",
                "Importo", "Valuta", "Importo in valuta base", "Valuta base",
                "Tasso applicato", "Tasso di riferimento",
                "Nota", "Nota della voce", "Persona", "Tag", "Voce", "Di", "Movimento",
            ),
            voci.map { voce ->
                listOf(
                    Cella.Data(voce.data.toEpochDays().toLong()),
                    Cella.Testo(voce.minuti?.let { ora(it) }.orEmpty()),
                    Cella.Testo(nomeTipo(voce.tipo)),
                    Cella.Testo(voce.conto),
                    Cella.Testo(voce.famiglia ?: voce.categoria.orEmpty()),
                    Cella.Testo(if (voce.famiglia == null) "" else voce.categoria.orEmpty()),
                    // Col segno, qui: questo foglio non ha un foglio per verso,
                    // e senza il segno una colonna di importi non si somma.
                    Cella.Soldi(voce.importo),
                    Cella.Testo(voce.valuta),
                    Cella.Soldi(voce.importoBase),
                    Cella.Testo(voce.valutaBase),
                    voce.tassoApplicato?.let { Cella.Decimale(it) } ?: Cella.Vuota,
                    voce.tassoRiferimento?.let { Cella.Decimale(it) } ?: Cella.Vuota,
                    Cella.Testo(voce.nota.orEmpty()),
                    Cella.Testo(voce.notaRiga.orEmpty()),
                    Cella.Testo(voce.persona.orEmpty()),
                    Cella.Testo(voce.tag.joinToString(", ")),
                    Cella.Numero(voce.voce.toLong()),
                    Cella.Numero(voce.voci.toLong()),
                    // L'identificatore del movimento: e' quello che permette di
                    // rimettere insieme le voci di uno split con un filtro,
                    // invece di fidarsi che siano righe consecutive.
                    Cella.Testo(voce.txnId),
                )
            },
        )

        val conti = Foglio(
            "Conti", "i conti e i loro saldi",
            listOf(
                "Conto", "Tipo", "Valuta", "Saldo", "Saldo iniziale", "Dal",
                "Nella liquidità", "Nel patrimonio", "Movimenti", "Stato",
            ),
            report.conti.map { conto ->
                listOf(
                    Cella.Testo(conto.name),
                    Cella.Testo(conto.typeName),
                    Cella.Testo(conto.currency),
                    Cella.Soldi(conto.balance),
                    Cella.Soldi(conto.openingBalance),
                    Cella.Data(conto.openingDate.toEpochDays().toLong()),
                    Cella.Testo(if (conto.countsLiquidity) "sì" else "no"),
                    Cella.Testo(if (conto.countsNetWorth) "sì" else "no"),
                    Cella.Numero(conto.movements.toLong()),
                    Cella.Testo(if (conto.archived) "archiviato" else "attivo"),
                )
            },
        )

        val crediti = Foglio(
            "Crediti", "i soldi anticipati per qualcun altro",
            listOf(
                "Persona", "Data", "Descrizione", "Atteso", "Rientrato", "Da rientrare",
                "Valuta", "Stato",
            ),
            dati.tuttiICrediti().map { credito ->
                listOf(
                    Cella.Testo(credito.personName),
                    Cella.Data(credito.date.toEpochDays().toLong()),
                    Cella.Testo(credito.note.orEmpty()),
                    Cella.Soldi(credito.expected),
                    Cella.Soldi(credito.settled),
                    Cella.Soldi(credito.remaining),
                    Cella.Testo(credito.currency),
                    Cella.Testo(credito.status.code),
                )
            },
        )

        val categorie = Foglio(
            "Per categoria", "quanto pesa ogni categoria nel periodo",
            listOf("Verso", "Categoria", "Importo", "Movimenti", "Quota sul totale"),
            report.uscitePerCategoria.map { fetta ->
                listOf(
                    Cella.Testo("uscite"),
                    Cella.Testo(fetta.nome),
                    Cella.Soldi(fetta.adesso),
                    Cella.Numero(fetta.movimenti.toLong()),
                    Cella.Testo(percentuale(fetta.adesso, report.riepilogo.expense)),
                )
            } + report.entratePerCategoria.map { fetta ->
                listOf(
                    Cella.Testo("entrate"),
                    Cella.Testo(fetta.nome),
                    Cella.Soldi(fetta.adesso),
                    Cella.Numero(fetta.movimenti.toLong()),
                    Cella.Testo(percentuale(fetta.adesso, report.riepilogo.income)),
                )
            },
        )

        XlsxWriter().write(destinazione, listOf(movimenti, conti, crediti, categorie))
        return EsitoExport.Fatto(destinazione, voci.size)
    }

    /**
     * L'estratto conto, impaginato come quello di una banca.
     *
     * L'ordine e' dal vecchio al nuovo, al contrario di come l'app mostra i
     * movimenti: e' l'unico verso in cui il saldo progressivo si legge, perche'
     * ogni riga dice quanto restava **dopo** quella sopra.
     *
     * Con piu' conti compare la colonna del conto, e con uno solo no: una
     * colonna che ripete duecento volte la stessa parola e' spazio tolto alla
     * descrizione, che e' l'unica cosa che aiuta a riconoscere un movimento.
     */
    private fun estrattoConto(
        destinazione: File,
        accountIds: Set<String>,
        titolo: String,
        periodo: DateRange,
        nomePeriodo: String,
        modalitaGiroconti: ModalitaGiroconti = ModalitaGiroconti.INCLUDI,
        raggruppamento: RaggruppamentoConti = RaggruppamentoConti.CRONOLOGICO,
    ): EsitoExport {
        val estratto = dati.estrattoConto(accountIds, periodo, titolo, modalitaGiroconti, raggruppamento)
            ?: return EsitoExport.Fallito("Nessuno dei conti scelti esiste più.")
        val totaleRighe = estratto.sezioniValuta.sumOf { it.righe.size + it.girocontiSeparati.size }
        if (totaleRighe == 0 && estratto.sezioniValuta.all { it.saldoIniziale == 0L }) {
            return EsitoExport.Vuoto("Su ${estratto.titolo} non c'è nessun movimento nel periodo.")
        }

        val pdf = PdfWriter()
        pdf.documento {
            pdf.titolo(estratto.titolo, 16f)
            pdf.sottotitolo(
                "Estratto conto - $nomePeriodo" +
                    (if (estratto.modalitaGiroconti == ModalitaGiroconti.ESCLUDI) " - Senza giroconti" else "") +
                    (if (estratto.raggruppamento == RaggruppamentoConti.DIVISI_PER_CONTO) " - Diviso per conto" else "")
            )
            pdf.separatore(sopra = 0f, sotto = 10f)
        }

        estratto.sezioniValuta.forEachIndexed { sIndex, sezione ->
            if (sIndex > 0) {
                pdf.nuovaPagina()
            }
            if (estratto.sezioniValuta.size > 1) {
                pdf.titolo(if (sezione.valuta == "EUR") "Conti in euro" else "Conti in ${sezione.valuta}", 14f)
                pdf.sottotitolo(
                    "${sezione.conti.size} ${if (sezione.conti.size == 1) "conto" else "conti"}: " +
                        sezione.conti.joinToString(", ") { it.name }
                )
                pdf.separatore(sopra = 2f, sotto = 6f)
            }

            pdf.voce("Saldo iniziale (${sezione.valuta})", soldi(sezione.saldoIniziale, sezione.valuta), forte = true)
            pdf.voce("Entrate nel periodo", soldi(sezione.entrate, sezione.valuta))
            pdf.voce("Uscite nel periodo", soldi(-sezione.uscite, sezione.valuta))
            pdf.voce("Saldo finale (${sezione.valuta})", soldi(sezione.saldoFinale, sezione.valuta), forte = true)
            pdf.separatore()

            if (estratto.raggruppamento == RaggruppamentoConti.DIVISI_PER_CONTO) {
                sezione.sottoSezioniConto.forEachIndexed { cIndex, sottoConto ->
                    if (cIndex > 0) {
                        pdf.spazio(10f)
                        pdf.assicura(80f)
                    }
                    pdf.titolo("Conto: ${sottoConto.conto.name} (${sottoConto.conto.typeName})", 12f)
                    pdf.voce("Saldo iniziale conto", soldi(sottoConto.saldoIniziale, sezione.valuta))
                    pdf.voce("Entrate conto", soldi(sottoConto.entrate, sezione.valuta))
                    pdf.voce("Uscite conto", soldi(-sottoConto.uscite, sezione.valuta))
                    pdf.voce("Saldo finale conto", soldi(sottoConto.saldoFinale, sezione.valuta), forte = true)
                    pdf.spazio(4f)

                    if (sottoConto.righe.isEmpty()) {
                        pdf.paragrafo("Nessun movimento ordinario nel periodo.")
                    } else {
                        val colonne = listOf(
                            ColonnaPdf("Data", 55f),
                            ColonnaPdf("Descrizione", 205f),
                            ColonnaPdf("Categoria", 110f),
                            ColonnaPdf("Importo", 72f, numerica = true),
                            ColonnaPdf("Saldo", 73f, numerica = true),
                        )
                        pdf.tabella(colonne, sottoConto.righe.map { r ->
                            listOf(
                                dataBreve(r.data),
                                r.descrizione,
                                r.categoria.orEmpty(),
                                soldi(r.importo, null),
                                soldi(r.saldoDopo, null),
                            )
                        })
                    }

                    if (sottoConto.girocontiSeparati.isNotEmpty()) {
                        pdf.spazio(6f)
                        pdf.assicura(70f)
                        pdf.titolo("Giroconti e trasferimenti di ${sottoConto.conto.name}", 11f)
                        val colGiro = listOf(
                            ColonnaPdf("Data", 55f),
                            ColonnaPdf("Descrizione", 270f),
                            ColonnaPdf("Categoria", 110f),
                            ColonnaPdf("Importo", 80f, numerica = true),
                        )
                        pdf.tabella(colGiro, sottoConto.girocontiSeparati.map { r ->
                            listOf(dataBreve(r.data), r.descrizione, r.categoria.orEmpty(), soldi(r.importo, null))
                        })
                    }
                    pdf.separatore()
                }
            } else {
                if (sezione.righe.isEmpty() && sezione.girocontiSeparati.isEmpty()) {
                    pdf.paragrafo("Nessun movimento registrato per la valuta ${sezione.valuta} nel periodo.")
                } else {
                    if (sezione.righe.isNotEmpty()) {
                        val colonne = buildList {
                            add(ColonnaPdf("Data", 55f))
                            if (sezione.piuDiUnConto) add(ColonnaPdf("Conto", 85f))
                            add(ColonnaPdf("Descrizione", if (sezione.piuDiUnConto) 135f else 215f))
                            add(ColonnaPdf("Categoria", if (sezione.piuDiUnConto) 100f else 105f))
                            add(ColonnaPdf("Importo", 70f, numerica = true))
                            add(ColonnaPdf("Saldo", 70f, numerica = true))
                        }
                        pdf.tabella(colonne, sezione.righe.map { riga ->
                            buildList {
                                add(dataBreve(riga.data))
                                if (sezione.piuDiUnConto) add(riga.conto)
                                add(riga.descrizione)
                                add(riga.categoria.orEmpty())
                                add(soldi(riga.importo, null))
                                add(soldi(riga.saldoDopo, null))
                            }
                        })
                    }

                    if (sezione.girocontiSeparati.isNotEmpty()) {
                        pdf.spazio(8f)
                        pdf.assicura(70f)
                        pdf.titolo("Giroconti e trasferimenti tra conti (${sezione.valuta})", 12f)
                        val colGiro = buildList {
                            add(ColonnaPdf("Data", 55f))
                            if (sezione.piuDiUnConto) add(ColonnaPdf("Conto", 85f))
                            add(ColonnaPdf("Descrizione", if (sezione.piuDiUnConto) 185f else 270f))
                            add(ColonnaPdf("Categoria", 110f))
                            add(ColonnaPdf("Importo", 80f, numerica = true))
                        }
                        pdf.tabella(colGiro, sezione.girocontiSeparati.map { r ->
                            buildList {
                                add(dataBreve(r.data))
                                if (sezione.piuDiUnConto) add(r.conto)
                                add(r.descrizione)
                                add(r.categoria.orEmpty())
                                add(soldi(r.importo, null))
                            }
                        })
                    }

                    if (sezione.piuDiUnConto) {
                        pdf.spazio(8f)
                        pdf.assicura(60f)
                        pdf.paragrafo("Riepilogo saldi per conto (${sezione.valuta}) alla fine del periodo:")
                        pdf.spazio(4f)
                        pdf.tabella(
                            colonne = listOf(
                                ColonnaPdf("Conto", 300f),
                                ColonnaPdf("Tipo", 120f),
                                ColonnaPdf("Saldo", 95f, numerica = true),
                            ),
                            righe = sezione.conti.map {
                                listOf(it.name, it.typeName, soldi(it.balance, null))
                            },
                        )
                    }
                }
            }
        }

        pdf.salva(destinazione)
        return EsitoExport.Fatto(destinazione, totaleRighe)
    }

    private fun excelEstrattoConto(
        destinazione: File,
        accountIds: Set<String>,
        titolo: String,
        periodo: DateRange,
        modalitaGiroconti: ModalitaGiroconti,
        raggruppamento: RaggruppamentoConti,
    ): EsitoExport {
        val estratto = dati.estrattoConto(accountIds, periodo, titolo, modalitaGiroconti, raggruppamento)
            ?: return EsitoExport.Fallito("Nessuno dei conti scelti esiste più.")
        val totaleRighe = estratto.sezioniValuta.sumOf { it.righe.size + it.girocontiSeparati.size }
        if (totaleRighe == 0 && estratto.sezioniValuta.all { it.saldoIniziale == 0L }) {
            return EsitoExport.Vuoto("Su ${estratto.titolo} non c'è nessun movimento nel periodo.")
        }

        val colonneMovimenti = listOf("Data", "Conto", "Descrizione", "Categoria", "Importo", "Saldo")
        val colonneGiroconti = listOf("Data", "Conto", "Descrizione", "Categoria", "Importo")

        fun rigaToCelle(riga: RigaEstratto, conSaldo: Boolean): List<Cella> = buildList {
            add(Cella.Data(riga.data.toEpochDays().toLong()))
            add(Cella.Testo(riga.conto))
            add(Cella.Testo(riga.descrizione))
            add(Cella.Testo(riga.categoria.orEmpty()))
            add(Cella.Soldi(riga.importo))
            if (conSaldo) add(Cella.Soldi(riga.saldoDopo))
        }

        val fogli = buildList {
            estratto.sezioniValuta.forEach { sezione ->
                val suffissoVal = if (estratto.sezioniValuta.size > 1) " (${sezione.valuta})" else ""
                if (estratto.raggruppamento == RaggruppamentoConti.DIVISI_PER_CONTO) {
                    sezione.sottoSezioniConto.forEach { sotto ->
                        val nomeFoglio = pulisci("${sotto.conto.name}$suffissoVal").take(31)
                        add(
                            Foglio(
                                nomeFoglio,
                                "Estratto ${sotto.conto.name}$suffissoVal",
                                colonneMovimenti,
                                sotto.righe.map { rigaToCelle(it, conSaldo = true) },
                            )
                        )
                        if (sotto.girocontiSeparati.isNotEmpty()) {
                            val nomeFoglioGiro = pulisci("Giroconti ${sotto.conto.name}").take(31)
                            add(
                                Foglio(
                                    nomeFoglioGiro,
                                    "Giroconti ${sotto.conto.name}",
                                    colonneGiroconti,
                                    sotto.girocontiSeparati.map { rigaToCelle(it, conSaldo = false) },
                                )
                            )
                        }
                    }
                } else {
                    val nomeFoglio = pulisci("Estratto$suffissoVal").take(31)
                    add(
                        Foglio(
                            nomeFoglio,
                            "Estratto conto$suffissoVal",
                            colonneMovimenti,
                            sezione.righe.map { rigaToCelle(it, conSaldo = true) },
                        )
                    )
                    if (sezione.girocontiSeparati.isNotEmpty()) {
                        val nomeFoglioGiro = pulisci("Giroconti$suffissoVal").take(31)
                        add(
                            Foglio(
                                nomeFoglioGiro,
                                "Giroconti e trasferimenti$suffissoVal",
                                colonneGiroconti,
                                sezione.girocontiSeparati.map { rigaToCelle(it, conSaldo = false) },
                            )
                        )
                    }
                }
            }
        }

        XlsxWriter().write(destinazione, fogli)
        return EsitoExport.Fatto(destinazione, totaleRighe)
    }

    /**
     * L'estratto per debitore: una persona per pagina.
     *
     * Una pagina per persona e non un elenco unico, perche' e' un documento che
     * si manda: si condivide la pagina di chi deve i soldi, non quella di tutti
     * gli altri insieme.
     */
    private fun estrattoPersone(
        destinazione: File,
        personId: String?,
        periodo: DateRange,
        nomePeriodo: String,
    ): EsitoExport {
        val estratti = dati.estrattiPersone(periodo, personId).filterNot { it.vuoto }
        if (estratti.isEmpty()) {
            return EsitoExport.Vuoto(
                if (personId == null) "Non hai anticipato niente per nessuno nel periodo scelto."
                else "Per questa persona non c'è niente nel periodo scelto."
            )
        }

        val pdf = PdfWriter()
        // Niente intestazione ripetuta: qui il titolo cambia da una pagina
        // all'altra, perche' ogni pagina e' di una persona diversa.
        pdf.documento()

        estratti.forEachIndexed { indice, estratto ->
            if (indice > 0) pdf.nuovaPagina()
            paginaDiUnDebitore(pdf, estratto, nomePeriodo)
        }

        pdf.salva(destinazione)
        return EsitoExport.Fatto(destinazione, estratti.sumOf { it.righe.size })
    }

    private fun paginaDiUnDebitore(
        pdf: PdfWriter,
        estratto: EstrattoPersona,
        nomePeriodo: String,
    ) {
        val valuta = estratto.valuta
        pdf.titolo(estratto.persona, 16f)
        pdf.sottotitolo(
            "Conti in sospeso - $nomePeriodo - " +
                "${dataBreve(estratto.periodo.from)} - ${dataBreve(estratto.periodo.to)}"
        )
        pdf.separatore(sopra = 0f, sotto = 10f)

        // In testa i numeri che rispondono a "quanto mi deve": prima il
        // periodo scelto, poi quello che si trascina dai periodi prima.
        val anticipato = estratto.delPeriodo.sumOf { it.anticipato }
        val rientratoDelPeriodo = estratto.delPeriodo.sumOf { it.rientrato }
        val rimborsiDiPrima = estratto.rimborsiDiPrima.sumOf { it.importo }
        val apertoDiPrima = estratto.apertiDiPrima.sumOf { it.resta }
        pdf.voce("Anticipato nel periodo", soldi(anticipato, valuta))
        pdf.voce("Già rientrato di queste spese", soldi(-rientratoDelPeriodo, valuta))
        if (rimborsiDiPrima > 0) {
            pdf.voce("Rimborsato nel periodo di spese precedenti", soldi(-rimborsiDiPrima, valuta))
        }
        pdf.voce("Resta aperto dei periodi precedenti", soldi(apertoDiPrima, valuta))
        pdf.voce("Totale dovuto a fine periodo", soldi(estratto.totaleDovuto, valuta), forte = true)
        if (estratto.rientratoSuccessivamente > 0) {
            pdf.voce("Deve ancora oggi", soldi(estratto.deveAncoraOggi, valuta))
        }
        pdf.separatore()

        val colonneCrediti = listOf(
            ColonnaPdf("Data", 55f),
            ColonnaPdf("Descrizione", 250f),
            ColonnaPdf("Anticipato", 75f, numerica = true),
            ColonnaPdf("Rientrato", 65f, numerica = true),
            ColonnaPdf("Resta", 70f, numerica = true),
        )
        fun righeCrediti(crediti: List<CreditoAllaData>) = crediti.map {
            listOf(
                dataBreve(it.credito.date),
                it.descrizione,
                soldi(it.anticipato, null),
                soldi(it.rientrato, null),
                soldi(it.resta, null),
            )
        }

        pdf.titolo("Spese del periodo", 13f)
        if (estratto.delPeriodo.isEmpty()) {
            pdf.paragrafo("Nel periodo non hai anticipato niente per questa persona.")
        } else {
            pdf.tabella(colonne = colonneCrediti, righe = righeCrediti(estratto.delPeriodo))
        }

        if (estratto.rimborsiDiPrima.isNotEmpty()) {
            pdf.spazio(14f)
            pdf.assicura(110f)
            pdf.titolo("Rimborsi in questo periodo di spese precedenti", 13f)
            pdf.tabella(
                colonne = listOf(
                    ColonnaPdf("Data spesa", 65f),
                    ColonnaPdf("Descrizione", 240f),
                    ColonnaPdf("Rimborsato il", 75f),
                    ColonnaPdf("Importo", 70f, numerica = true),
                ),
                righe = estratto.rimborsiDiPrima.map {
                    listOf(dataBreve(it.dataSpesa), it.descrizione, dataBreve(it.dataRimborso), soldi(it.importo, null))
                },
            )
            pdf.spazio(6f)
            pdf.voce("Totale rimborsato di spese precedenti", soldi(rimborsiDiPrima, valuta), dimensione = 9.5f, forte = true)
        }

        if (estratto.apertiDiPrima.isNotEmpty()) {
            pdf.spazio(14f)
            pdf.assicura(110f)
            pdf.titolo("Ancora aperto dei periodi precedenti", 13f)
            pdf.tabella(colonne = colonneCrediti, righe = righeCrediti(estratto.apertiDiPrima))
            pdf.spazio(6f)
            pdf.voce("Totale aperto dei periodi precedenti", soldi(apertoDiPrima, valuta), dimensione = 9.5f, forte = true)
        }

        pdf.spazio(10f)
        pdf.voce("Totale dovuto", soldi(estratto.totaleDovuto, valuta), forte = true)

        if (estratto.rimborsateSuccessivamente.isNotEmpty()) {
            pdf.spazio(14f)
            pdf.assicura(110f)
            pdf.titolo("Rimborsate successivamente", 13f)
            pdf.paragrafo(
                "Queste spese erano ancora aperte alla fine del periodo, " +
                    "ma sono state rimborsate in seguito."
            )
            pdf.spazio(4f)
            pdf.tabella(
                colonne = listOf(
                    ColonnaPdf("Data anticipo", 65f),
                    ColonnaPdf("Descrizione", 200f),
                    ColonnaPdf("Anticipato", 75f, numerica = true),
                    ColonnaPdf("Rimborsato il", 75f, numerica = true),
                    ColonnaPdf("Rimborsato", 70f, numerica = true),
                ),
                righe = estratto.rimborsateSuccessivamente.sortedBy { it.date }.map { credito ->
                    listOf(
                        dataBreve(credito.date),
                        credito.note.orEmpty(),
                        soldi(credito.expected, null),
                        credito.settlements.maxOfOrNull { it.date }?.let { dataBreve(it) }.orEmpty(),
                        soldi(credito.settled, null),
                    )
                },
            )
            pdf.spazio(6f)
            pdf.voce(
                "Totale rimborsato successivamente",
                soldi(estratto.rimborsateSuccessivamente.sumOf { it.settled }, valuta),
                dimensione = 9.5f, forte = true,
            )
        }
    }

    /**
     * Le stesse righe dell'estratto per debitore, ma in un foglio.
     *
     * Tutti i debitori in un foglio solo e non uno per persona: in Excel la
     * divisione si fa con un filtro, e venti fogli sono venti posti in cui
     * guardare per fare una somma.
     */
    private fun excelPersone(
        destinazione: File,
        personId: String?,
        periodo: DateRange,
    ): EsitoExport {
        val estratti = dati.estrattiPersone(periodo, personId).filterNot { it.vuoto }
        if (estratti.isEmpty()) {
            return EsitoExport.Vuoto("Non c'è nessun credito nel periodo scelto.")
        }

        val movimenti = Foglio(
            "Movimenti", "quello che hai anticipato e quello che è rientrato",
            listOf("Persona", "Data", "Descrizione", "Stato", "Importo", "Deve dopo", "Valuta"),
            estratti.flatMap { estratto ->
                estratto.righe.map { riga ->
                    listOf(
                        Cella.Testo(estratto.persona),
                        Cella.Data(riga.data.toEpochDays().toLong()),
                        Cella.Testo(riga.descrizione),
                        Cella.Testo(statoRiga(riga)),
                        Cella.Soldi(riga.importo),
                        Cella.Soldi(riga.dovutoDopo),
                        Cella.Testo(estratto.valuta),
                    )
                }
            },
        )

        val haRientriSuccessivi = estratti.any { it.rientratoSuccessivamente > 0 }
        val colonneRiepilogo = buildList {
            add("Persona")
            add("Doveva prima")
            add("Anticipato")
            add("Rientrato")
            if (haRientriSuccessivi) add("Rientrate successivamente")
            add("Deve ancora")
            add("Crediti aperti")
            add("Valuta")
        }
        val riepilogo = Foglio(
            "Riepilogo", "una riga per persona",
            colonneRiepilogo,
            estratti.map { estratto ->
                buildList {
                    add(Cella.Testo(estratto.persona))
                    add(Cella.Soldi(estratto.dovutoPrima))
                    add(Cella.Soldi(estratto.anticipato))
                    add(Cella.Soldi(estratto.rientrato))
                    if (haRientriSuccessivi) add(Cella.Soldi(estratto.rientratoSuccessivamente))
                    add(Cella.Soldi(if (estratto.rientratoSuccessivamente > 0) estratto.deveAncoraOggi else estratto.dovutoDopo))
                    add(Cella.Numero(estratto.ancoraAperti.size.toLong()))
                    add(Cella.Testo(estratto.valuta))
                }
            },
        )

        val aperti = Foglio(
            "Aperti", "i crediti che non sono ancora rientrati",
            listOf("Persona", "Data", "Descrizione", "Anticipato", "Rientrato", "Resta", "Valuta"),
            estratti.flatMap { estratto ->
                estratto.ancoraAperti.sortedBy { it.date }.map { credito ->
                    listOf(
                        Cella.Testo(estratto.persona),
                        Cella.Data(credito.date.toEpochDays().toLong()),
                        Cella.Testo(credito.note.orEmpty()),
                        Cella.Soldi(credito.expected),
                        Cella.Soldi(credito.settled),
                        Cella.Soldi(credito.remaining),
                        Cella.Testo(credito.currency),
                    )
                }
            },
        )

        val rimborsatiDopo = Foglio(
            "Rimborsati dopo", "crediti chiusi dopo la fine del periodo",
            listOf("Persona", "Data anticipo", "Descrizione", "Anticipato", "Rimborsato il", "Rimborsato", "Valuta"),
            estratti.flatMap { estratto ->
                estratto.rimborsateSuccessivamente.sortedBy { it.date }.map { credito ->
                    listOf(
                        Cella.Testo(estratto.persona),
                        Cella.Data(credito.date.toEpochDays().toLong()),
                        Cella.Testo(credito.note.orEmpty()),
                        Cella.Soldi(credito.expected),
                        Cella.Testo(
                            credito.settlements.maxOfOrNull { it.date }
                                ?.let { dataBreve(it) }.orEmpty()
                        ),
                        Cella.Soldi(credito.settled),
                        Cella.Testo(credito.currency),
                    )
                }
            },
        )

        val fogli = buildList {
            add(movimenti)
            add(riepilogo)
            add(aperti)
            if (estratti.any { it.rimborsateSuccessivamente.isNotEmpty() }) add(rimborsatiDopo)
        }

        XlsxWriter().write(destinazione, fogli)
        return EsitoExport.Fatto(destinazione, estratti.sumOf { it.righe.size })
    }

    /**
     * Come si chiama una riga dell'estratto per debitore.
     *
     * Tre stati e non due: "rimborsata" e "da avere" distinguono le spese che
     * si sono chiuse da quelle che aspettano ancora, ed e' la distinzione per
     * cui il documento esiste. "rimborso" invece e' il soldo che rientra, che
     * non e' una spesa.
     */
    private fun statoRiga(riga: RigaPersona): String = when {
        riga.importo < 0 -> "rimborso"
        riga.rimborsato -> "rimborsata"
        else -> "da avere"
    }

    /**
     * Il report: dove sono andati i soldi, e come e' cambiato rispetto a prima.
     *
     * Il confronto col periodo precedente e' la parte che vale: "quattrocento
     * euro di alimentari" non dice niente da solo, "quattrocento contro
     * duecentottanta" dice tutto.
     */
    private fun report(
        destinazione: File,
        periodo: DateRange,
        nomePeriodo: String,
        periodoPrima: DateRange?,
        nomePeriodoPrima: String?,
    ): EsitoExport {
        val r = dati.report(periodo, nomePeriodo, periodoPrima, nomePeriodoPrima)
        if (r.riepilogo.movements == 0) {
            return EsitoExport.Vuoto("Nel periodo scelto non c'è nessun movimento.")
        }
        val valuta = r.valutaBase

        val pdf = PdfWriter()
        pdf.documento {
            pdf.titolo("Report - $nomePeriodo", 16f)
            pdf.sottotitolo(
                "${dataBreve(periodo.from)} - ${dataBreve(periodo.to)} - " +
                    "${r.riepilogo.movements} movimenti - $valuta"
            )
            pdf.separatore(sopra = 0f, sotto = 10f)
        }

        pdf.voce("Entrate", soldi(r.riepilogo.income, valuta))
        pdf.voce("Uscite", soldi(-r.riepilogo.expense, valuta))
        pdf.voce("Differenza", soldi(r.riepilogo.balance, valuta), forte = true)
        r.riepilogoPrima?.let { prima ->
            pdf.spazio(4f)
            pdf.paragrafo(
                "Nel periodo prima${r.nomePeriodoPrima?.let { " ($it)" }.orEmpty()}: " +
                    "entrate ${soldi(prima.income, valuta)}, " +
                    "uscite ${soldi(-prima.expense, valuta)}, " +
                    "differenza ${soldi(prima.balance, valuta)}."
            )
        }
        pdf.separatore()

        sezioneCategorie(pdf, "Dove sono andate le uscite", r.uscitePerCategoria, r.riepilogo.expense, valuta)
        if (r.entratePerCategoria.isNotEmpty()) {
            pdf.spazio(10f)
            sezioneCategorie(pdf, "Da dove sono arrivate le entrate", r.entratePerCategoria, r.riepilogo.income, valuta)
        }

        pdf.spazio(14f)
        pdf.assicura(120f)
        pdf.titolo("Patrimonio", 13f)
        pdf.voce("Liquidità", soldi(r.liquidita, valuta))
        pdf.voce("Patrimonio netto", soldi(r.patrimonio, valuta), forte = true)
        pdf.spazio(4f)
        pdf.tabella(
            colonne = listOf(
                ColonnaPdf("Conto", 250f),
                ColonnaPdf("Tipo", 125f),
                ColonnaPdf("Valuta", 45f),
                ColonnaPdf("Saldo", 95f, numerica = true),
            ),
            righe = r.conti.map { conto ->
                listOf(conto.name, conto.typeName, conto.currency, soldi(conto.balance, null))
            },
        )

        if (r.creditiAperti.isNotEmpty()) {
            pdf.spazio(14f)
            pdf.assicura(120f)
            pdf.titolo("Crediti aperti", 13f)
            pdf.paragrafo(
                "Soldi anticipati per qualcun altro e non ancora rientrati: " +
                    "${soldi(r.creditiAperti.sumOf { it.remaining }, valuta)} in tutto."
            )
            pdf.spazio(4f)
            pdf.tabella(
                colonne = listOf(
                    ColonnaPdf("Persona", 130f),
                    ColonnaPdf("Data", 55f),
                    ColonnaPdf("Descrizione", 190f),
                    ColonnaPdf("Atteso", 70f, numerica = true),
                    ColonnaPdf("Da avere", 70f, numerica = true),
                ),
                righe = r.creditiAperti.map { credito ->
                    listOf(
                        credito.personName,
                        dataBreve(credito.date),
                        credito.note.orEmpty(),
                        soldi(credito.expected, null),
                        soldi(credito.remaining, null),
                    )
                },
            )
        }

        pdf.salva(destinazione)
        return EsitoExport.Fatto(destinazione, r.riepilogo.movements)
    }

    private fun sezioneCategorie(
        pdf: PdfWriter,
        titolo: String,
        fette: List<ConfrontoCategoria>,
        totale: Long,
        valuta: String,
    ) {
        pdf.assicura(140f)
        pdf.titolo(titolo, 13f)
        pdf.tabella(
            colonne = listOf(
                ColonnaPdf("Categoria", 190f),
                ColonnaPdf("Importo", 80f, numerica = true),
                ColonnaPdf("Quota", 50f, numerica = true),
                ColonnaPdf("Mov.", 40f, numerica = true),
                ColonnaPdf("Prima", 80f, numerica = true),
                ColonnaPdf("Variazione", 75f, numerica = true),
            ),
            righe = fette.map { fetta ->
                listOf(
                    fetta.nome,
                    soldi(fetta.adesso, null),
                    percentuale(fetta.adesso, totale),
                    fetta.movimenti.toString(),
                    fetta.prima?.let { soldi(it, null) }.orEmpty(),
                    // "nuova" e non "+100%": una categoria che prima non
                    // c'era non e' cresciuta, e' comparsa.
                    when {
                        fetta.prima == null -> ""
                        fetta.prima == 0L -> "nuova"
                        else -> fetta.variazione?.let { (if (it > 0) "+" else "") + "$it%" }.orEmpty()
                    },
                )
            },
        )
        pdf.spazio(6f)
        pdf.voce("Totale", soldi(totale, valuta), dimensione = 9.5f, forte = true)
    }

    // ------------------------------------------------------------------ pezzi

    private fun notaCompleta(voce: VoceEsportata): String = listOfNotNull(
        voce.nota?.takeIf { it.isNotBlank() },
        voce.notaRiga?.takeIf { it.isNotBlank() },
        // Lo split non esisteva nel formato vecchio: senza dirlo, tre righe
        // uguali sembrerebbero tre spese fatte davvero tre volte.
        if (voce.voci > 1) "(voce ${voce.voce} di ${voce.voci})" else null,
    ).joinToString(" - ")

    private fun abs(valore: Long) = if (valore < 0) -valore else valore

    private fun soldi(minor: Long, valuta: String?): String {
        val cifra = Money(minor, valuta ?: "EUR").format()
        return when (valuta) {
            null -> cifra
            "EUR" -> "$cifra €"
            else -> "$cifra $valuta"
        }
    }

    private fun percentuale(parte: Long, totale: Long): String =
        if (totale == 0L) "" else "${kotlin.math.round(parte * 100.0 / totale).toInt()}%"

    private fun ora(minuti: Int): String =
        "${minuti / 60}:${(minuti % 60).toString().padStart(2, '0')}"

    private fun dataBreve(data: LocalDate): String =
        "%02d/%02d/%04d".format(data.day, data.month.ordinal + 1, data.year)

    private fun nomeTipo(tipo: TxnKind): String = when (tipo) {
        TxnKind.EXPENSE -> "uscita"
        TxnKind.INCOME -> "entrata"
        TxnKind.TRANSFER -> "giroconto"
        TxnKind.ADJUSTMENT -> "rettifica"
    }

    /** Un pezzo di nome di file che non faccia arrabbiare nessun filesystem. */
    private fun pulisci(testo: String): String = testo.lowercase()
        .map { if (it.isLetterOrDigit()) it else '-' }
        .joinToString("")
        .trim('-')
        .replace(Regex("-+"), "-")
        .take(40)

    private companion object {
        /**
         * Le colonne dell'export da cui e' nato questo archivio, nell'ordine.
         *
         * Sono trascritte e non ricavate da niente perche' **sono** la
         * specifica: cambiarne una qui vuol dire produrre un file che il
         * lettore dell'import non riconosce piu', e la prova che dice se
         * combaciano e' quella che riesporta e rilegge.
         */
        val COLONNE_MOVIMENTI = listOf(
            "Data e ora", "Categoria", "Conto",
            "Importo in valuta predefinita", "Valuta predefinita",
            "Importo in valuta del conto", "Valuta conto",
            "Importo in valuta della transazione", "Valuta transazione",
            "Tag", "Commento",
        )

        val COLONNE_BONIFICI = listOf(
            "Data e ora", "In uscita", "In entrata",
            "Importo nella valuta in uscita", "Valuta in uscita",
            "Importo nella valuta in entrata", "Valuta in entrata",
            "Commento",
        )
    }
}
