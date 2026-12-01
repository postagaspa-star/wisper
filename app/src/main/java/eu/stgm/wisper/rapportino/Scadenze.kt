package eu.stgm.wisper.rapportino

import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/*
 * Lo scadenziario di spese ed entrate coi documenti (docs/gestionale/scadenziario.md).
 * Le voci SONO gli impegni della fase 4 (niente secondo scadenziario) con in più
 * categoria, dati per pagare, documenti col loro ruolo, promemoria e il richiamo per
 * la dichiarazione dei redditi. Lo stato dei soldi e quello dei documenti sono due cose
 * separate: una voce può essere pagata e mancare ancora della quietanza.
 *
 * Qui solo dati e regole, senza Android: [RegoleScadenze] decide i gruppi dell'elenco,
 * i segnali della riga, il pulsante giallo della scheda, come si legge la ripetizione e
 * i controlli di IBAN, avviso pagoPA e link. I conti veri li fa il server
 * (server/src/azioni/scadenziario.js e banche.js).
 */

private fun JSONObject.interoS(campo: String): Int = numero(campo)?.toInt() ?: 0

private fun JSONObject.testiS(campo: String): List<String> =
    optJSONArray(campo)?.let { a -> (0 until a.length()).mapNotNull { i -> if (a.isNull(i)) null else a.opt(i)?.toString()?.trim() } }.orEmpty().filter { it.isNotBlank() }

/** La voce è da richiamare in una raccolta della dichiarazione dei redditi. */
data class RichiamoVoce(val idVoce: String, val idDichiarazione: String, val nome: String, val idAllegato: String, val consegnata: Boolean)

/** Una voce dello scadenziario: una spesa o un'entrata con la sua scadenza. */
data class VoceScadenza(
    val id: String,
    /** f24 | tributo | rata | altro (altro = una voce qualsiasi). */
    val tipo: String = "altro",
    /** uscita (una spesa) | entrata. */
    val verso: String = "uscita",
    val descrizione: String = "",
    val codice: String = "",
    val scadenza: String = "",
    val importo: Double? = null,
    val importoDaScrivere: Boolean = false,
    val idConto: String = "",
    val conto: String = "",
    val idSoggetto: String = "",
    val soggetto: String = "",
    val idRicorrenza: String = "",
    val ricorrenza: RicorrenzaImpegno? = null,
    /** "ogni mese", "ogni 3 mesi", "ogni anno": lo scrive il server. */
    val ripete: String = "",
    val proposta: Boolean = false,
    val pagato: Double = 0.0,
    /** Quello che resta; null se l'importo non è ancora scritto. */
    val daPagare: Double? = null,
    /** aperto | in_parte | pagato | annullato. */
    val stato: String = "aperto",
    val statoVisto: String = "",
    val scaduto: Boolean = false,
    val giorniScaduto: Int = 0,
    val annullato: Boolean = false,
    val note: String = "",
    val puoScrivere: Boolean = false,
    val categoria: String = "",
    val categoriaNome: String = "",
    val dettagli: String = "",
    val idCommessa: String = "",
    val commessa: String = "",
    val idFattura: String = "",
    val fattura: String = "",
    val idRicevuta: String = "",
    val ricevuta: String = "",
    val beneficiario: String = "",
    val iban: String = "",
    val causale: String = "",
    val avvisoPagopa: String = "",
    val linkPagamento: String = "",
    /** "" | attesa | arrivata. */
    val quietanza: String = "",
    val quantiAllegati: Int = 0,
    /** mancano | completi | nessuno. */
    val statoDocumenti: String = "nessuno",
    val statoDocumentiVisto: String = "",
    val promemoriaAttivi: Int = 0,
    val prossimoPromemoria: String = "",
    val dichiarazioni: List<RichiamoVoce> = emptyList(),
    /** fattura | ricevuta: i soldi sono quelli del documento collegato; vuoto = della voce. */
    val soldiDi: String = "",
    /** Fiscalità (fiscalita.md): spese | tasse; vuoto = una voce di Banche (un'entrata attesa). */
    val sezione: String = "",
    val sezioneNome: String = "",
    val annoRiferimento: Int? = null,
    val tipologia: String = "",
    val dataDocumento: String = "",
    /** Il giorno in cui è stata pagata (vuoto = non pagata). */
    val dataPagamento: String = "",
    /** Quanto è segnato pagato senza la banca. */
    val pagatoFuori: Double = 0.0,
    /** Pagata con un movimento in Banche: il pagamento si cambia da lì. */
    val pagatoConMovimento: Boolean = false,
    val quietanzaNonServe: Boolean = false,
    /** "Documento", "Quietanza": quello che manca (vuoto = niente). */
    val documentiMancanti: List<String> = emptyList(),
) {
    val entrata: Boolean get() = verso == "entrata"

    /** Una voce di Fiscalità (spese personali, pagamenti e tasse): ha la sua scheda e il suo modulo. */
    val fiscale: Boolean get() = sezione.isNotBlank()

    /** Ci sono ancora soldi da pagare o da incassare. */
    val aperta: Boolean get() = (stato == "aperto" || stato == "in_parte") && !annullato
    val quietanzaAttesa: Boolean get() = quietanza == "attesa" && !annullato
    val inSerie: Boolean get() = idRicorrenza.isNotBlank()

    companion object {
        fun daJson(o: JSONObject): VoceScadenza {
            val r = o.optJSONObject("ricorrenza")
            return VoceScadenza(
                id = o.testo("id"),
                tipo = o.testo("tipo").ifBlank { "altro" },
                verso = o.testo("verso").ifBlank { "uscita" },
                descrizione = o.testo("descrizione"),
                codice = o.testo("codice"),
                scadenza = o.testo("scadenza"),
                importo = o.numero("importo"),
                importoDaScrivere = if (o.has("importoDaScrivere")) o.vero("importoDaScrivere") else o.numero("importo") == null,
                idConto = o.testo("idConto"),
                conto = o.testo("conto"),
                idSoggetto = o.testo("idSoggetto"),
                soggetto = o.testo("soggetto"),
                idRicorrenza = o.testo("idRicorrenza"),
                ricorrenza = r?.let { RicorrenzaImpegno(it.testo("regola"), it.interoS("ogni").coerceAtLeast(1), it.testo("fine")) },
                ripete = o.testo("ripete"),
                proposta = o.vero("proposta"),
                pagato = o.numero("pagato") ?: 0.0,
                daPagare = o.numero("daPagare"),
                stato = o.testo("stato").ifBlank { "aperto" },
                statoVisto = o.testo("statoVisto"),
                scaduto = o.vero("scaduto"),
                giorniScaduto = o.interoS("giorniScaduto"),
                annullato = o.vero("annullato"),
                note = o.testo("note"),
                puoScrivere = o.vero("puoScrivere"),
                categoria = o.testo("categoria"),
                categoriaNome = o.testo("categoriaNome").ifBlank { o.testo("categoria").replaceFirstChar { it.uppercase() } },
                dettagli = o.testo("dettagli"),
                idCommessa = o.testo("idCommessa"),
                commessa = o.testo("commessa"),
                idFattura = o.testo("idFattura"),
                fattura = o.testo("fattura"),
                idRicevuta = o.testo("idRicevuta"),
                ricevuta = o.testo("ricevuta"),
                beneficiario = o.testo("beneficiario"),
                iban = o.testo("iban"),
                causale = o.testo("causale"),
                avvisoPagopa = o.testo("avvisoPagopa"),
                linkPagamento = o.testo("linkPagamento"),
                quietanza = o.testo("quietanza"),
                quantiAllegati = o.interoS("quantiAllegati"),
                statoDocumenti = o.testo("statoDocumenti").ifBlank { "nessuno" },
                statoDocumentiVisto = o.testo("statoDocumentiVisto"),
                promemoriaAttivi = o.interoS("promemoriaAttivi"),
                prossimoPromemoria = o.testo("prossimoPromemoria"),
                dichiarazioni = o.optJSONArray("dichiarazioni").oggetti().map {
                    RichiamoVoce(it.testo("idVoce"), it.testo("idDichiarazione"), it.testo("nome"), it.testo("idAllegato"), it.vero("consegnata"))
                },
                soldiDi = o.testo("soldiDi"),
                sezione = o.testo("sezione"),
                sezioneNome = o.testo("sezioneNome"),
                annoRiferimento = o.numero("annoRiferimento")?.toInt()?.takeIf { it > 0 },
                tipologia = o.testo("tipologia"),
                dataDocumento = o.testo("dataDocumento"),
                dataPagamento = o.testo("dataPagamento"),
                pagatoFuori = o.numero("pagatoFuori") ?: 0.0,
                pagatoConMovimento = o.vero("pagatoConMovimento"),
                quietanzaNonServe = o.vero("quietanzaNonServe"),
                documentiMancanti = o.testiS("documentiMancanti"),
            )
        }
    }
}

/** Un pagamento (o un incasso) registrato sulla voce. */
data class PagamentoVoce(
    val id: String, val data: String, val importo: Double?, val conto: String, val modalita: String, val verificato: Boolean, val descrizione: String,
) {
    companion object {
        fun daJson(o: JSONObject) = PagamentoVoce(
            id = o.testo("id"), data = o.testo("data"),
            // Per una voce collegata conta la parte abbinata al documento, non tutto il movimento.
            importo = o.numero("abbinato") ?: o.numero("importo"),
            conto = o.testo("conto"), modalita = o.testo("modalita"),
            verificato = o.testo("livello") == "verificato" || o.vero("verificato"), descrizione = o.testo("descrizione"),
        )
    }
}

/** Un documento allegato alla voce, col suo ruolo: iniziale | disposizione | quietanza | altro. */
data class AllegatoVoce(
    val id: String, val idFile: String, val ruolo: String, val ruoloNome: String, val nome: String, val mime: String, val byte: Long, val nota: String, val caricatoIl: String,
) {
    companion object {
        fun daJson(o: JSONObject) = AllegatoVoce(
            id = o.testo("id"), idFile = o.testo("idFile"), ruolo = o.testo("ruolo").ifBlank { "altro" }, ruoloNome = o.testo("ruoloNome"),
            nome = o.testo("nome").ifBlank { "Documento" }, mime = o.testo("mime"), byte = o.numero("byte")?.toLong() ?: 0L, nota = o.testo("nota"),
            caricatoIl = o.testo("caricatoIl"),
        )
    }
}

/** Un promemoria: della scadenza (a giorni), della quietanza o della dichiarazione (a giorno fisso). */
data class PromemoriaVoce(
    val id: String,
    /** scadenza | quietanza | dichiarazione. */
    val tipo: String,
    /** Per quelli della scadenza: più di zero = prima, zero = il giorno, meno di zero = dopo. */
    val giorni: Int,
    val data: String,
    val ripetiGiorni: Int?,
    val interno: Boolean,
    val email: Boolean,
    val stato: String,
    val prossimo: String,
    val nota: String,
    val frase: String,
) {
    val attivo: Boolean get() = stato == "attivo"

    companion object {
        fun daJson(o: JSONObject) = PromemoriaVoce(
            id = o.testo("id"), tipo = o.testo("tipo"), giorni = o.interoS("giorni"), data = o.testo("data"),
            ripetiGiorni = o.numero("ripetiGiorni")?.toInt()?.takeIf { it > 0 }, interno = if (o.has("interno")) o.vero("interno") else true, email = o.vero("email"),
            stato = o.testo("stato"), prossimo = o.testo("prossimo"), nota = o.testo("nota"), frase = o.testo("frase"),
        )
    }
}

/** Un periodo della stessa serie (lo storico in fondo alla scheda). */
data class PeriodoSerie(val id: String, val scadenza: String, val importo: Double?, val statoVisto: String, val stato: String, val quantiAllegati: Int, val questa: Boolean)

/** La scheda di una voce: tutto in un posto. */
data class SchedaVoce(
    val voce: VoceScadenza,
    val pagamenti: List<PagamentoVoce> = emptyList(),
    val allegati: List<AllegatoVoce> = emptyList(),
    val promemoria: List<PromemoriaVoce> = emptyList(),
    val dichiarazioni: List<VoceDichiarazione> = emptyList(),
    val serie: List<PeriodoSerie> = emptyList(),
    val categorie: List<String> = emptyList(),
    /** Gli elenchi di Fiscalità (categorie e tipologie), per il modulo. */
    val fiscale: ListeFiscali = Fiscalita.LISTE,
) {
    /** I promemoria della scadenza, quelli che si cambiano coi giorni. */
    val promemoriaScadenza: List<PromemoriaVoce> get() = promemoria.filter { it.tipo == "scadenza" && it.attivo }

    /** Il promemoria della quietanza ancora da far partire. */
    val promemoriaQuietanza: PromemoriaVoce? get() = promemoria.firstOrNull { it.tipo == "quietanza" && it.attivo }

    companion object {
        fun daJson(o: JSONObject): SchedaVoce {
            val i = o.optJSONObject("impegno") ?: throw PonteServer.Rifiutato("Il server non ha restituito la voce")
            return SchedaVoce(
                voce = VoceScadenza.daJson(i),
                pagamenti = o.optJSONArray("pagamenti").oggetti().map(PagamentoVoce::daJson),
                allegati = o.optJSONArray("allegati").oggetti().map(AllegatoVoce::daJson),
                promemoria = o.optJSONArray("promemoria").oggetti().map(PromemoriaVoce::daJson),
                dichiarazioni = o.optJSONArray("dichiarazioni").oggetti().map(VoceDichiarazione::daJson),
                serie = o.optJSONArray("serie").oggetti().map {
                    PeriodoSerie(it.testo("id"), it.testo("scadenza"), it.numero("importo"), it.testo("statoVisto"), it.testo("stato"), it.interoS("quantiAllegati"), it.vero("questa"))
                },
                categorie = o.optJSONObject("proposte")?.testiS("categorie").orEmpty(),
                fiscale = ListeFiscali.daJson(o.optJSONObject("proposte")?.optJSONObject("fiscale")),
            )
        }
    }
}

/** Quante voci chiedono attenzione, per le pillole dei filtri. */
data class ConteggiVoci(
    val aperte: Int = 0, val daPagare: Int = 0, val daIncassare: Int = 0, val scadute: Int = 0, val quietanze: Int = 0, val dichiarazione: Int = 0, val proposte: Int = 0,
) {
    companion object {
        fun daJson(o: JSONObject?): ConteggiVoci = if (o == null) ConteggiVoci() else ConteggiVoci(
            o.interoS("aperte"), o.interoS("daPagare"), o.interoS("daIncassare"), o.interoS("scadute"), o.interoS("quietanze"), o.interoS("dichiarazione"), o.interoS("proposte"),
        )
    }
}

/** La risposta di scadenzeSoldi: le voci di un filtro coi conteggi di tutti. */
data class ElencoVoci(
    val oggi: String = "",
    val segmento: String = "",
    val conteggi: ConteggiVoci = ConteggiVoci(),
    val voci: List<VoceScadenza> = emptyList(),
    val categorie: List<String> = emptyList(),
    /** Fiscalità: la parte chiesta (spese | tasse | banche), gli anni che hanno qualcosa, i totali delle voci in vista, gli elenchi. */
    val sezione: String = "",
    val anni: List<Int> = emptyList(),
    val totali: TotaliVoci = TotaliVoci(),
    val fiscale: ListeFiscali = Fiscalita.LISTE,
) {
    companion object {
        fun daJson(o: JSONObject) = ElencoVoci(
            oggi = o.testo("oggi"), segmento = o.testo("segmento"), conteggi = ConteggiVoci.daJson(o.optJSONObject("conteggi")),
            voci = o.optJSONArray("voci").oggetti().map(VoceScadenza::daJson), categorie = o.testiS("categorie"),
            sezione = o.testo("sezione"),
            anni = o.optJSONArray("anni")?.let { a -> (0 until a.length()).mapNotNull { i -> a.optInt(i, 0).takeIf { it > 0 } } }.orEmpty(),
            totali = TotaliVoci.daJson(o.optJSONObject("totali")), fiscale = ListeFiscali.daJson(o.optJSONObject("fiscale")),
        )
    }
}

// ---------------------------------------------------------------------------------- le dichiarazioni dei redditi

/** Una voce dentro una raccolta: completa se ha i suoi documenti. */
data class VoceDichiarazione(
    val id: String,
    val idDichiarazione: String,
    val idImpegno: String,
    /** Se c'è, si richiama solo quel documento e non tutta la voce. */
    val idAllegato: String = "",
    val descrizione: String = "",
    val categoriaNome: String = "",
    val soggetto: String = "",
    val verso: String = "uscita",
    val scadenza: String = "",
    val importo: Double? = null,
    val statoVisto: String = "",
    val allegati: List<AllegatoVoce> = emptyList(),
    val note: String = "",
    val daVerificare: Boolean = false,
    val consegnata: Boolean = false,
    val completa: Boolean = false,
    val mancano: List<String> = emptyList(),
    /** Consegnata | Mancano documenti | Pronta. */
    val statoRaccolta: String = "",
) {
    companion object {
        fun daJson(o: JSONObject): VoceDichiarazione {
            val v = o.optJSONObject("voce") ?: JSONObject()
            return VoceDichiarazione(
                id = o.testo("id"), idDichiarazione = o.testo("idDichiarazione"), idImpegno = o.testo("idImpegno").ifBlank { v.testo("id") }, idAllegato = o.testo("idAllegato"),
                descrizione = v.testo("descrizione"), categoriaNome = v.testo("categoriaNome"), soggetto = v.testo("soggetto"), verso = v.testo("verso").ifBlank { "uscita" },
                scadenza = v.testo("scadenza"), importo = v.numero("importo"), statoVisto = v.testo("statoVisto"),
                allegati = o.optJSONArray("allegati").oggetti().map(AllegatoVoce::daJson), note = o.testo("note"), daVerificare = o.vero("daVerificare"),
                consegnata = o.vero("consegnata"), completa = o.vero("completa"), mancano = o.testiS("mancano"), statoRaccolta = o.testo("statoRaccolta"),
            )
        }
    }
}

/** Una raccolta: i documenti da portare al commercialista per una dichiarazione. */
data class Raccolta(
    val id: String, val annoImposta: Int = 0, val nome: String = "", val note: String = "", val consegnata: Boolean = false, val consegnataIl: String = "",
    val voci: Int = 0, val complete: Int = 0, val mancano: Int = 0, val daVerificare: Int = 0, val prossimoPromemoria: String = "",
) {
    companion object {
        fun daJson(o: JSONObject) = Raccolta(
            id = o.testo("id"), annoImposta = o.interoS("annoImposta"), nome = o.testo("nome"), note = o.testo("note"), consegnata = o.vero("consegnata"),
            consegnataIl = o.testo("consegnataIl"), voci = o.interoS("voci"), complete = o.interoS("complete"), mancano = o.interoS("mancano"),
            daVerificare = o.interoS("daVerificare"), prossimoPromemoria = o.testo("prossimoPromemoria"),
        )
    }
}

data class SchedaRaccolta(val raccolta: Raccolta, val voci: List<VoceDichiarazione> = emptyList(), val promemoria: List<PromemoriaVoce> = emptyList()) {
    /** Il promemoria per prepararla, se ce n'è uno ancora da far partire. */
    val promemoriaAttivo: PromemoriaVoce? get() = promemoria.firstOrNull { it.attivo }

    companion object {
        fun daJson(o: JSONObject) = SchedaRaccolta(
            raccolta = Raccolta.daJson(o.optJSONObject("dichiarazione") ?: throw PonteServer.Rifiutato("Il server non ha restituito la raccolta")),
            voci = o.optJSONArray("voci").oggetti().map(VoceDichiarazione::daJson),
            promemoria = o.optJSONArray("promemoria").oggetti().map(PromemoriaVoce::daJson),
        )
    }
}

// ---------------------------------------------------------------------------------- le regole

/** Un promemoria della scadenza mentre lo si prepara: [giorni] > 0 prima, 0 il giorno, < 0 dopo. */
data class RigaPromemoria(val giorni: Int, val ripetiGiorni: Int? = null, val interno: Boolean = true, val email: Boolean = false) {
    fun perServer(): JSONObject = JSONObject().put("giorni", giorni).put("ripetiGiorni", ripetiGiorni ?: JSONObject.NULL).put("interno", interno).put("email", email)
}

/** Una parola col suo colore: i colori sono quelli di [ColoreStato]. */
data class Segnale(val testo: String, val colore: String)

/** Un gruppo dell'elenco: titolo, voci e, per le scadute, quanto resta. */
data class GruppoVoci(val chiave: String, val titolo: String, val voci: List<VoceScadenza>, val totale: String = "", val rosso: Boolean = false)

object RegoleScadenze {

    // -------------------------------------------------- i filtri dell'elenco

    /** Le pillole in cima all'elenco, nell'ordine in cui si vedono. [segmento] è il nome del filtro per il server. */
    enum class Filtro(val segmento: String, val nome: String) {
        APERTE("aperte", "Aperte"),
        SCADUTE("scadute", "Scadute"),
        DA_PAGARE("daPagare", "Da pagare"),
        DA_INCASSARE("daIncassare", "Da incassare"),
        QUIETANZE("quietanze", "Quietanze"),
        DICHIARAZIONE("dichiarazione", "Dichiarazione"),
        TUTTE("tutte", "Tutte"),
        PROPOSTE("proposte", "Proposte di Wisper"),
    }

    /** Quante voci ha un filtro (Tutte non si conta: non chiede niente). */
    fun quante(f: Filtro, c: ConteggiVoci): Int = when (f) {
        Filtro.APERTE -> c.aperte
        Filtro.SCADUTE -> c.scadute
        Filtro.DA_PAGARE -> c.daPagare
        Filtro.DA_INCASSARE -> c.daIncassare
        Filtro.QUIETANZE -> c.quietanze
        Filtro.DICHIARAZIONE -> c.dichiarazione
        Filtro.PROPOSTE -> c.proposte
        Filtro.TUTTE -> 0
    }

    /**
     * Le pillole da mostrare: sempre le sette, col numero dove c'è qualcosa (non su Aperte e Tutte, che sono
     * l'elenco intero); "Proposte di Wisper · N" solo se ce ne sono, o se è il filtro in cui si è.
     */
    fun pillole(c: ConteggiVoci, scelto: Filtro = Filtro.APERTE): List<Pair<Filtro, String>> = buildList {
        for (f in Filtro.entries) {
            if (f == Filtro.PROPOSTE) continue
            val n = quante(f, c)
            add(f to if (n > 0 && f != Filtro.APERTE && f != Filtro.TUTTE) "${f.nome} · $n" else f.nome)
        }
        if (c.proposte > 0 || scelto == Filtro.PROPOSTE) add(Filtro.PROPOSTE to if (c.proposte > 0) "${Filtro.PROPOSTE.nome} · ${c.proposte}" else Filtro.PROPOSTE.nome)
    }

    /**
     * I filtri di Banche › Entrate attese (fiscalita.md): le spese e le tasse stanno in Fiscalità, qui restano le
     * entrate. Niente "Da pagare" né "Da incassare" (sono tutte da incassare), niente proposte (nascono fra le tasse).
     */
    val FILTRI_ENTRATE = listOf(Filtro.APERTE, Filtro.SCADUTE, Filtro.QUIETANZE, Filtro.DICHIARAZIONE, Filtro.TUTTE)

    /** Le pillole delle entrate attese: la quietanza di un'entrata è il riscontro dell'incasso. */
    fun pilloleEntrate(c: ConteggiVoci): List<Pair<Filtro, String>> = FILTRI_ENTRATE.map { f ->
        val nome = if (f == Filtro.QUIETANZE) "Riscontri" else f.nome
        val n = quante(f, c)
        f to if (n > 0 && f != Filtro.APERTE && f != Filtro.TUTTE) "$nome · $n" else nome
    }

    /** Il filtro delle entrate da usare: uno di prima che qui non c'è più torna su Aperte. */
    fun filtroEntrate(f: Filtro): Filtro = if (f in FILTRI_ENTRATE) f else Filtro.APERTE

    fun vuotoEntrate(f: Filtro): String = when (f) {
        Filtro.APERTE -> "Nessuna entrata attesa."
        Filtro.TUTTE -> "Nessuna entrata."
        else -> "Niente qui."
    }

    /** La frase dell'elenco vuoto. */
    fun vuoto(f: Filtro): String = when (f) {
        Filtro.APERTE -> "Niente di aperto."
        Filtro.TUTTE -> "Nessuna voce."
        else -> "Niente qui."
    }

    // -------------------------------------------------- i gruppi dell'elenco

    const val GIORNI_SETTIMANA = 7L

    /**
     * L'elenco a gruppi: Scadute (con quanto resta), Questa settimana (entro 7 giorni), quelle già pagate a cui
     * manca la quietanza (Documenti da caricare: prima di Più avanti, che con le serie è lungo un anno), Più avanti
     * e, quando ci sono, le Chiuse. L'ordine dentro ogni gruppo è quello in cui arrivano le voci (il server le dà
     * per scadenza). I gruppi vuoti non ci sono.
     */
    fun gruppi(voci: List<VoceScadenza>, oggi: LocalDate): List<GruppoVoci> {
        val scadute = ArrayList<VoceScadenza>()
        val settimana = ArrayList<VoceScadenza>()
        val avanti = ArrayList<VoceScadenza>()
        val documenti = ArrayList<VoceScadenza>()
        val chiuse = ArrayList<VoceScadenza>()
        val limite = oggi.plusDays(GIORNI_SETTIMANA)
        for (v in voci) {
            val giorno = dataDi(v.scadenza)
            when {
                !v.aperta -> if (v.quietanzaAttesa) documenti.add(v) else chiuse.add(v)
                giorno != null && giorno.isBefore(oggi) -> scadute.add(v)
                giorno != null && !giorno.isAfter(limite) -> settimana.add(v)
                else -> avanti.add(v)
            }
        }
        return buildList {
            if (scadute.isNotEmpty()) add(GruppoVoci("scadute", "Scadute", scadute, totale(scadute), rosso = true))
            if (settimana.isNotEmpty()) add(GruppoVoci("settimana", "Questa settimana", settimana))
            if (documenti.isNotEmpty()) add(GruppoVoci("documenti", "Documenti da caricare", documenti))
            if (avanti.isNotEmpty()) add(GruppoVoci("avanti", "Più avanti", avanti))
            if (chiuse.isNotEmpty()) add(GruppoVoci("chiuse", "Chiuse", chiuse))
        }
    }

    /**
     * Quante voci di un gruppo si mostrano prima di "Mostra le altre N": Più avanti (con le serie è lungo un anno:
     * bastano le prime) e Chiuse. Gli altri gruppi si vedono interi; cercando, si vede tutto quello che si è trovato.
     */
    fun inVista(chiave: String, cercando: Boolean = false): Int? = when {
        cercando -> null
        chiave == "avanti" -> 10
        chiave == "chiuse" -> 20
        else -> null
    }

    /**
     * Quanto resta nel gruppo: spese ed entrate non si sommano fra loro. Solo spese "1.240,00 €", solo entrate
     * "+ 500,00 €", tutte e due "da pagare 1.240,00 € · da incassare 500,00 €". Le voci senza importo non contano.
     */
    fun totale(voci: List<VoceScadenza>): String {
        val resta = { l: List<VoceScadenza> -> RegoleFattura.centesimi(l.sumOf { it.daPagare ?: 0.0 }) }
        val spese = voci.filter { !it.entrata }
        val entrate = voci.filter { it.entrata }
        return when {
            spese.isNotEmpty() && entrate.isNotEmpty() -> "da pagare " + Numeri.euro(resta(spese)) + " · da incassare " + Numeri.euro(resta(entrate))
            entrate.isNotEmpty() -> "+ " + Numeri.euro(resta(entrate))
            spese.isNotEmpty() -> Numeri.euro(resta(spese))
            else -> ""
        }
    }

    // -------------------------------------------------- la riga dell'elenco

    private val BREVE = DateTimeFormatter.ofPattern("dd/MM")
    private val BREVE_ANNO = DateTimeFormatter.ofPattern("dd/MM/yy")

    /** "15/12", e "15/01/27" se non è l'anno di oggi. */
    fun scadenzaBreve(iso: String, oggi: LocalDate): String {
        val d = dataDi(iso) ?: return iso
        return d.format(if (d.year == oggi.year) BREVE else BREVE_ANNO)
    }

    private val TIPI = mapOf("tributo" to "Tributo", "f24" to "F24", "rata" to "Rata")

    /** Il nome del tipo, solo per tributi, F24 e rate (una voce qualsiasi non lo dice). */
    fun nomeTipo(tipo: String): String = TIPI[tipo].orEmpty()

    /** Sotto il titolo, in piccolo: la scadenza, la categoria (o il soggetto, o il tipo), "ogni mese". */
    fun sottoRiga(v: VoceScadenza, oggi: LocalDate): String =
        listOf(scadenzaBreve(v.scadenza, oggi), v.categoriaNome.ifBlank { v.soggetto.ifBlank { nomeTipo(v.tipo) } }, v.ripete).filter { it.isNotBlank() }.joinToString(" · ")

    /**
     * In testa alla scheda: "Scade martedì 15 dicembre", e per un giorno già passato
     * "Scadeva venerdì 27 novembre · scaduta da 3 giorni" (il ritardo solo se la voce è ancora aperta).
     */
    fun fraseScadenza(v: VoceScadenza, oggi: LocalDate): String {
        val g = dataDi(v.scadenza)
        return (if (g != null && g.isBefore(oggi)) "Scadeva " else "Scade ") + giornoParole(v.scadenza) +
            (if (g != null && g.year != oggi.year) " ${g.year}" else "") +
            if (v.scaduto && v.giorniScaduto > 0) " · scaduta da " + (if (v.giorniScaduto == 1) "1 giorno" else "${v.giorniScaduto} giorni") else ""
    }

    /**
     * Nel calendario la voce dice da sola se è una spesa o un'entrata e a che punto è:
     * "Da pagare: Polizza RC", "Da incassare: Parcella 12", "Pagato: Bolletta di ottobre".
     */
    fun titoloCalendario(v: VoceScadenza): String = when {
        !v.aperta -> if (v.entrata) "Incassato" else "Pagato"
        v.entrata -> "Da incassare"
        else -> "Da pagare"
    } + ": " + v.descrizione

    /** Sotto, nel calendario: la categoria (o il soggetto) e l'importo, "da scrivere" se non si sa. */
    fun sottoCalendario(v: VoceScadenza): String =
        listOf(v.categoriaNome.ifBlank { v.soggetto.ifBlank { nomeTipo(v.tipo) } }, importoRiga(v)).filter { it.isNotBlank() }.joinToString(" · ")

    /** I pallini del calendario: per giorno, quante voci restano da pagare o da incassare (le chiuse non fanno pallino). */
    fun palliniCalendario(voci: List<VoceScadenza>): Map<String, Int> = voci.filter { it.aperta && !it.annullato }.groupingBy { it.scadenza.take(10) }.eachCount()

    /** A destra: "da scrivere" se l'importo non è noto, "+ 1.200,00 €" per un'entrata, "340,00 €" per una spesa. */
    fun importoRiga(v: VoceScadenza): String = when {
        v.importo == null -> "da scrivere"
        v.entrata -> "+ " + Numeri.euro(v.importo)
        else -> Numeri.euro(v.importo)
    }

    /** La parola dei soldi: "Proposta" finché Wisper la propone, poi quella del server. */
    fun parolaSoldi(v: VoceScadenza): String = if (v.proposta && v.aperta) "Proposta" else v.statoVisto

    fun coloreSoldi(parola: String): String = when {
        parola == "Pagato" || parola == "Incassato" -> ColoreStato.VERDE
        parola.startsWith("Scadut") -> ColoreStato.ROSSO
        parola.contains("in parte") -> ColoreStato.AMBRA
        parola == "Proposta" -> ColoreStato.AMBRA
        parola == "Da pagare" || parola == "Da incassare" -> ColoreStato.BLU
        else -> ColoreStato.GRIGIO
    }

    /** Rosso solo se manca qualcosa; verde se ci sono; grigio se non ce ne sono e non servono. */
    fun coloreDocumenti(statoDocumenti: String): String = when (statoDocumenti) {
        "mancano" -> ColoreStato.ROSSO
        "completi" -> ColoreStato.VERDE
        else -> ColoreStato.GRIGIO
    }

    fun segnaleSoldi(v: VoceScadenza): Segnale = parolaSoldi(v).let { Segnale(it, coloreSoldi(it)) }
    fun segnaleDocumenti(v: VoceScadenza): Segnale = Segnale(v.statoDocumentiVisto.ifBlank { "Nessun documento" }, coloreDocumenti(v.statoDocumenti))

    /** Nella riga: sempre i soldi; i documenti solo quando mancano (il resto si vede nella scheda). */
    fun segnaliRiga(v: VoceScadenza): List<Segnale> = listOfNotNull(segnaleSoldi(v), if (v.statoDocumenti == "mancano") segnaleDocumenti(v) else null)

    /** Nella scheda tutti e due, sempre: soldi e documenti sono due cose. */
    fun segnaliScheda(v: VoceScadenza): List<Segnale> = listOf(segnaleSoldi(v), segnaleDocumenti(v))

    // -------------------------------------------------- la scheda

    /** Il pulsante giallo della scheda: uno solo, o nessuno. */
    enum class Giallo { PAGA, QUIETANZA, NIENTE }

    fun giallo(v: VoceScadenza, scrive: Boolean): Giallo = when {
        !scrive || v.annullato -> Giallo.NIENTE
        v.aperta -> Giallo.PAGA
        v.quietanzaAttesa -> Giallo.QUIETANZA
        else -> Giallo.NIENTE
    }

    fun testoGiallo(v: VoceScadenza, g: Giallo): String = when (g) {
        Giallo.PAGA -> registra(v)
        Giallo.QUIETANZA -> if (v.entrata) "Allega il riscontro" else "Allega la quietanza"
        Giallo.NIENTE -> ""
    }

    fun registra(v: VoceScadenza): String = if (v.entrata) "Registra l'incasso" else "Registra il pagamento"
    fun registrato(v: VoceScadenza): String = if (v.entrata) "Incasso segnato" else "Pagamento segnato"
    fun titoloPagamenti(v: VoceScadenza): String = if (v.entrata) "Incassi" else "Pagamenti"

    /** Per un'entrata la quietanza è il riscontro dell'incasso (contabile, ricevuta): stesso ruolo, altro nome. */
    fun nomeQuietanza(entrata: Boolean): String = if (entrata) "riscontro dell'incasso" else "quietanza"
    fun mancaQuietanza(entrata: Boolean): String = if (entrata) "Manca il riscontro dell'incasso" else "Manca la quietanza"
    fun quietanzaAllegata(entrata: Boolean): String = if (entrata) "Riscontro dell'incasso allegato" else "Quietanza allegata"
    fun aspettoQuietanza(entrata: Boolean): String = if (entrata) "Aspetto il riscontro dell'incasso (contabile, ricevuta)" else "Aspetto la quietanza"

    /** "Manca la quietanza · promemoria il 05/12, poi ogni 7 giorni". */
    fun fraseQuietanzaAttesa(v: VoceScadenza, p: PromemoriaVoce?): String {
        val base = mancaQuietanza(v.entrata)
        if (p == null) return base
        val giorno = p.prossimo.ifBlank { p.data }
        return base + " · promemoria il " + dataBreve(giorno) + (p.ripetiGiorni?.let { ", poi ogni " + giorni(it) } ?: "")
    }

    /** Una voce si toglie solo se non ha soldi suoi già registrati (o se i soldi sono quelli del documento collegato). */
    fun puoTogliere(v: VoceScadenza): Boolean = !v.annullato && (v.pagato == 0.0 || v.soldiDi.isNotBlank())

    /** "i soldi sono quelli della parcella 12/2026": una voce collegata si paga una volta sola, sul documento. */
    fun fraseSoldiDi(v: VoceScadenza): String = when (v.soldiDi) {
        "fattura" -> "i soldi sono quelli della parcella " + v.fattura
        "ricevuta" -> "i soldi sono quelli della fattura ricevuta " + v.ricevuta
        else -> ""
    }

    /** La riga piccola della testata: tipo · categoria · soggetto · ripetizione · da dove vengono i soldi. */
    fun rigaTestata(v: VoceScadenza): String =
        listOf(nomeTipo(v.tipo), v.categoriaNome, v.soggetto, v.ripete, if (v.codice.isNotBlank()) "codice " + v.codice else "", fraseSoldiDi(v))
            .filter { it.isNotBlank() }.joinToString(" · ")

    // -------------------------------------------------- registrare un pagamento

    /** Come si è pagato: il valore per il server e il nome da leggere. */
    val MODALITA = listOf(
        "bonifico" to "Bonifico", "pagoPA" to "pagoPA", "carta" to "Carta", "addebito" to "Addebito in conto",
        "F24" to "F24", "contanti" to "Contanti", "assegno" to "Assegno", "altro" to "Altro",
    )

    fun nomeModalita(m: String): String = MODALITA.firstOrNull { it.first.equals(m, ignoreCase = true) }?.second ?: m

    /** pagoPA, F24 e addebito in conto sono modi di pagare una spesa: per un incasso non si propongono. */
    private val SOLO_SPESA = setOf("pagoPA", "F24", "addebito")

    fun modalitaPer(v: VoceScadenza): List<Pair<String, String>> = if (v.entrata) MODALITA.filter { it.first !in SOLO_SPESA } else MODALITA

    /** La modalità già scelta: pagoPA se c'è l'avviso, F24 per un F24, altrimenti bonifico (sempre bonifico per un'entrata). */
    fun modalitaDiBase(v: VoceScadenza): String = when {
        v.entrata -> "bonifico"
        v.avvisoPagopa.isNotBlank() -> "pagoPA"
        v.tipo == "f24" -> "F24"
        else -> "bonifico"
    }

    /**
     * "Aspetto la quietanza" già spuntata: per assicurazioni, imposte e tributi (come sul computer), solo per una
     * spesa e solo se la quietanza non c'è già.
     */
    fun quietanzaDiBase(v: VoceScadenza): Boolean =
        !v.entrata && v.quietanza != "arrivata" && Regex("assicuraz|impost|tribut").containsMatchIn((v.categoria + " " + v.tipo).lowercase())

    const val QUIETANZA_FRA_GIORNI = 5

    /** L'importo da registrare: scritto, più di zero e non più di quello che resta. Torna l'errore, o null. */
    fun erroreImportoPagamento(importo: Double?, resta: Double?): String? = when {
        importo == null || importo <= 0.0 -> "Importo: scrivi quanto"
        resta != null && importo > resta + 0.005 -> "Al massimo " + Numeri.euro(resta)
        else -> null
    }

    /** Un numero intero fra [da] e [a], o null se non lo è. */
    fun leggiGiorni(testo: String, da: Int, a: Int): Int? = testo.trim().toIntOrNull()?.takeIf { it in da..a }

    // -------------------------------------------------- i documenti

    /** I quattro ruoli di un documento: valore, nome e a cosa serve. */
    fun ruoli(entrata: Boolean): List<Triple<String, String, String>> = listOf(
        Triple("iniziale", "Documento iniziale", "polizza, fattura, avviso"),
        Triple("disposizione", "Disposizione di pagamento", "l'ordine dato alla banca"),
        if (entrata) Triple("quietanza", "Riscontro dell'incasso", "contabile, ricevuta") else Triple("quietanza", "Quietanza", "la prova che è pagato"),
        Triple("altro", "Altro", ""),
    )

    fun nomeRuolo(ruolo: String, entrata: Boolean): String = ruoli(entrata).firstOrNull { it.first == ruolo }?.second ?: "Altro"

    /** Il ruolo già scelto quando si allega: il primo documento è quello iniziale; poi la quietanza se la si aspetta. */
    fun ruoloProposto(v: VoceScadenza): String = when {
        v.quantiAllegati == 0 -> "iniziale"
        v.quietanzaAttesa -> "quietanza"
        else -> "altro"
    }

    fun coloreRuolo(ruolo: String): String = when (ruolo) {
        "quietanza" -> ColoreStato.VERDE
        "disposizione" -> ColoreStato.BLU
        else -> ColoreStato.GRIGIO
    }

    /** Cosa dire dopo aver allegato: allegare non segna mai pagato. */
    fun avvisoAllegato(ruolo: String, v: VoceScadenza): String = when {
        ruolo == "quietanza" -> (if (v.entrata) "Riscontro allegato" else "Quietanza allegata") + ": la richiesta è chiusa"
        v.aperta -> nomeRuolo(ruolo, v.entrata) + " allegato (la voce resta " + (if (v.entrata) "da incassare" else "da pagare") + ")"
        else -> nomeRuolo(ruolo, v.entrata) + " allegato"
    }

    /** L'id del file caricato per una voce: lo stesso file riprovato non si allega due volte. */
    fun idFileVoce(idVoce: String, adesso: Long): String = "voce-$idVoce-$adesso"

    /** Il nome di un file su una riga sola: se e' lungo si accorcia in mezzo e l'estensione resta intera ("Quietanza-polizza-es….pdf"). */
    fun nomeFileInRiga(nome: String, massimo: Int = 26): String {
        if (nome.length <= massimo) return nome
        val punto = nome.lastIndexOf('.')
        val coda = if (punto > 0 && nome.length - punto <= 6) nome.substring(punto) else ""
        val testa = (massimo - coda.length - 1).coerceAtLeast(4)
        return nome.take(testa).trimEnd() + "…" + coda
    }

    // -------------------------------------------------- la ripetizione

    enum class Ripeti(val nome: String) {
        MAI("Mai"), MESE("Ogni mese"), TRE_MESI("Ogni 3 mesi"), SEI_MESI("Ogni 6 mesi"), ANNO("Ogni anno"), ALTRO("Altro…"),
    }

    /** La regola di una serie come la vuole il server: "mesi" o "anni", ogni quanti. */
    data class RegolaRipeti(val regola: String, val ogni: Int)

    /** Da come si ripete una voce alla scelta del modulo. */
    fun ripetiDi(r: RicorrenzaImpegno?): Ripeti = when {
        r == null -> Ripeti.MAI
        r.regola == "anni" -> if (r.ogni == 1) Ripeti.ANNO else Ripeti.ALTRO
        r.regola == "mesi" -> when (r.ogni) {
            1 -> Ripeti.MESE
            3 -> Ripeti.TRE_MESI
            6 -> Ripeti.SEI_MESI
            else -> Ripeti.ALTRO
        }
        else -> Ripeti.ALTRO
    }

    /** Dalla scelta del modulo alla regola (null = non si ripete). [ogni] e [anni] contano solo per "Altro…". */
    fun regolaDi(scelta: Ripeti, ogni: Int = 1, anni: Boolean = false): RegolaRipeti? = when (scelta) {
        Ripeti.MAI -> null
        Ripeti.MESE -> RegolaRipeti("mesi", 1)
        Ripeti.TRE_MESI -> RegolaRipeti("mesi", 3)
        Ripeti.SEI_MESI -> RegolaRipeti("mesi", 6)
        Ripeti.ANNO -> RegolaRipeti("anni", 1)
        Ripeti.ALTRO -> RegolaRipeti(if (anni) "anni" else "mesi", ogni.coerceAtLeast(1))
    }

    /** "Ogni quanti" di "Altro…": un numero da 1 a 120. */
    fun leggiOgni(testo: String): Int? = leggiGiorni(testo, 1, 120)

    const val ERRORE_OGNI = "Un numero da 1 a 120"

    /** "ogni mese", "ogni 3 mesi", "ogni anno", "ogni 2 anni": come lo scrive il server. */
    fun fraseRipeti(r: RegolaRipeti?): String = when {
        r == null -> ""
        r.regola == "anni" -> if (r.ogni == 1) "ogni anno" else "ogni ${r.ogni} anni"
        else -> if (r.ogni == 1) "ogni mese" else "ogni ${r.ogni} mesi"
    }

    // -------------------------------------------------- i controlli dei dati per pagare

    /** L'IBAN senza spazi e in maiuscolo, com'è nel database. */
    fun ibanPulito(t: String): String = t.filter { !it.isWhitespace() }.uppercase()

    /** A gruppi di quattro, per leggerlo: "IT60 X054 2811 1010 0000 0123 456". */
    fun ibanAGruppi(t: String): String = ibanPulito(t).chunked(4).joinToString(" ")

    fun erroreIban(t: String): String? = if (ibanPulito(t).isEmpty() || ContoBanca.ibanValido(ibanPulito(t))) null else "IBAN: non sembra giusto"

    /** Il codice dell'avviso pagoPA senza spazi. */
    fun avvisoPulito(t: String): String = t.filter { !it.isWhitespace() }

    fun errorePagopa(t: String): String? = avvisoPulito(t).let { if (it.isEmpty() || Regex("""\d{18}""").matches(it)) null else "Il codice ha 18 cifre" }

    /** Il link per pagare: solo https, senza spazi. */
    fun erroreLink(t: String): String? = t.trim().let { if (it.isEmpty() || Regex("""(?i)https://\S+""").matches(it)) null else "Un indirizzo che comincia con https://" }

    /** Le categorie da proporre: quelle di sempre più quelle già usate (dal server), senza doppioni. */
    val CATEGORIE = listOf("assicurazione", "utenza", "imposta", "abbonamento", "compenso", "affitto", "canone", "rata")

    fun categorie(usate: List<String>): List<String> = (CATEGORIE + usate.map { it.trim().lowercase() }).filter { it.isNotBlank() && it != "altro" }.distinct()

    /**
     * Le categorie da proporre per un'entrata attesa di Banche: quelle che hanno senso per dei soldi che arrivano, più
     * quelle già usate. Le spese hanno le categorie fisse di Fiscalità: "utenza" o "imposta" qui non si propongono più.
     */
    val CATEGORIE_ENTRATE = listOf("compenso", "affitto", "canone", "rimborso", "contributo")

    fun categorieEntrate(usate: List<String>): List<String> =
        (CATEGORIE_ENTRATE + usate.map { it.trim().lowercase() }.filter { it !in CATEGORIE }).filter { it.isNotBlank() && it != "altro" }.distinct()

    // -------------------------------------------------- i promemoria

    /** Quelli di una voce nuova: 15 giorni prima e il giorno. */
    val PROMEMORIA_DI_BASE = listOf(RigaPromemoria(15), RigaPromemoria(0))

    /** Le scorciatoie: i giorni e il nome. −3 = scaduta, ogni 3 giorni finché resta aperta. */
    val SCORCIATOIE_PROMEMORIA = listOf(15 to "15 giorni prima", 7 to "7 giorni prima", 0 to "Il giorno", -3 to "Scaduta: ogni 3 giorni")

    const val PROMEMORIA_MASSIMO = 10

    fun giorni(n: Int): String = if (n == 1) "giorno" else "$n giorni"

    /** "15 giorni prima", "Il giorno della scadenza", "3 giorni dopo, poi ogni 3 giorni": come la frase del server. */
    fun frasePromemoria(p: RigaPromemoria): String {
        val g = p.giorni
        val base = when {
            g == 0 -> "Il giorno della scadenza"
            g > 0 -> if (g == 1) "1 giorno prima" else "$g giorni prima"
            else -> if (g == -1) "1 giorno dopo" else "${-g} giorni dopo"
        }
        return base + (p.ripetiGiorni?.takeIf { g <= 0 }?.let { ", poi ogni " + giorni(it) } ?: "")
    }

    /** "campanella", "email", "campanella e email". */
    fun comeAvvisa(interno: Boolean, email: Boolean): String = listOfNotNull(if (interno) "campanella" else null, if (email) "email" else null).joinToString(" e ")

    /** Dal più lontano prima della scadenza a quelli dopo. */
    fun ordina(l: List<RigaPromemoria>): List<RigaPromemoria> = l.sortedWith(compareByDescending<RigaPromemoria> { it.giorni }.thenBy { it.ripetiGiorni ?: 0 })

    /** Aggiunge una scorciatoia: niente doppioni (stessi giorni e stessa ripetizione), al massimo dieci. */
    fun aggiungiPromemoria(l: List<RigaPromemoria>, giorni: Int): List<RigaPromemoria> {
        val nuovo = RigaPromemoria(giorni, if (giorni < 0) -giorni else null)
        if (l.size >= PROMEMORIA_MASSIMO || l.any { it.giorni == nuovo.giorni && it.ripetiGiorni == nuovo.ripetiGiorni }) return l
        return ordina(l + nuovo)
    }

    /** Le scorciatoie che aggiungono davvero qualcosa: quelle già in elenco non si propongono, e nessuna oltre il massimo. */
    fun scorciatoieLibere(l: List<RigaPromemoria>): List<Pair<Int, String>> = SCORCIATOIE_PROMEMORIA.filter { (g, _) -> aggiungiPromemoria(l, g).size > l.size }

    /** Come li vuole il server: almeno campanella o email, niente due uguali, la ripetizione solo dal giorno in poi. */
    fun errorePromemoria(l: List<RigaPromemoria>): String? {
        if (l.size > PROMEMORIA_MASSIMO) return "Al massimo $PROMEMORIA_MASSIMO promemoria per voce"
        val visti = HashSet<Pair<Int, Int?>>()
        for (p in l) {
            if (p.giorni !in -365..365) return "Giorni: da 0 a 365"
            if (!p.interno && !p.email) return "Scegli almeno la campanella o l'email"
            if (p.ripetiGiorni != null && p.ripetiGiorni !in 1..90) return "Ripeti ogni: da 1 a 90 giorni"
            if (!visti.add(p.giorni to p.ripetiGiorni?.takeIf { p.giorni <= 0 })) return "Due promemoria uguali: " + frasePromemoria(p).lowercase()
        }
        return null
    }

    /** I promemoria della scadenza di una scheda, pronti da cambiare. */
    fun righeDa(promemoria: List<PromemoriaVoce>): List<RigaPromemoria> =
        ordina(promemoria.filter { it.tipo == "scadenza" && it.attivo }.map { RigaPromemoria(it.giorni, it.ripetiGiorni?.takeIf { _ -> it.giorni <= 0 }, it.interno, it.email) })

    /** Quando parte: "oggi", "prossimo 30/11", "già partito"; se la voce è chiusa non serve più. */
    fun quandoParte(p: PromemoriaVoce, v: VoceScadenza, oggi: LocalDate): String = when {
        !v.aperta -> "non serve più: " + if (v.entrata) "incassata" else "pagata"
        p.prossimo.isBlank() -> "già partito"
        (dataDi(p.prossimo) ?: oggi).let { !it.isAfter(oggi) } -> "oggi"
        else -> "prossimo " + scadenzaBreve(p.prossimo, oggi)
    }

    // -------------------------------------------------- le dichiarazioni dei redditi

    /**
     * L'anno d'imposta già scritto: quello del giorno; fino a giugno quello prima (si prepara la dichiarazione
     * dell'anno passato).
     */
    fun annoImpostaDiBase(giorno: LocalDate): Int = if (giorno.monthValue <= 6) giorno.year - 1 else giorno.year

    /** L'anno d'imposta proposto per una voce: quello della sua scadenza (il costo è di quell'anno). */
    fun annoImpostaVoce(scadenza: String, oggi: LocalDate): Int = dataDi(scadenza)?.year ?: annoImpostaDiBase(oggi)

    /** Il nome che il server dà alla dichiarazione di un anno (30/11/2026, fiscalita.md: "Dichiarazione 2027 · redditi 2026"). */
    fun nomeRaccolta(annoImposta: Int): String = Fiscalita.nomeDichiarazione(annoImposta)

    fun leggiAnno(testo: String): Int? = testo.trim().toIntOrNull()?.takeIf { it in 2000..2100 }

    /** La pillola di una raccolta nell'elenco. */
    fun segnaleRaccolta(r: Raccolta): Segnale = when {
        r.consegnata -> Segnale("Consegnata", ColoreStato.VERDE)
        r.mancano > 0 -> Segnale("Mancano documenti", ColoreStato.ROSSO)
        r.voci > 0 -> Segnale("Pronta", ColoreStato.BLU)
        else -> Segnale("Vuota", ColoreStato.GRIGIO)
    }

    /** "3 voci · 2 complete · 1 con documenti mancanti". */
    fun rigaRaccolta(r: Raccolta): String = listOfNotNull(
        if (r.voci == 1) "1 voce" else "${r.voci} voci",
        if (r.voci > 0) (if (r.complete == 1) "1 completa" else "${r.complete} complete") else null,
        if (r.mancano > 0) "${r.mancano} con documenti mancanti" else null,
    ).joinToString(" · ")

    /** Quanto è pronta, da 0 a 100. */
    fun percentoRaccolta(r: Raccolta): Int = if (r.voci <= 0) 0 else (r.complete * 100 / r.voci).coerceIn(0, 100)

    fun coloreVoceRaccolta(v: VoceDichiarazione): String = when {
        v.consegnata -> ColoreStato.VERDE
        v.completa -> ColoreStato.BLU
        else -> ColoreStato.ROSSO
    }

    /** I gruppi di una raccolta: prima quello che manca, poi le pronte, in fondo le consegnate. */
    fun gruppiRaccolta(voci: List<VoceDichiarazione>): List<Pair<String, List<VoceDichiarazione>>> = listOf(
        "Mancano documenti" to voci.filter { !it.completa && !it.consegnata },
        "Pronte" to voci.filter { it.completa && !it.consegnata },
        "Consegnate" to voci.filter { it.consegnata },
    ).filter { it.second.isNotEmpty() }

    /** Sotto il titolo di una voce della raccolta: categoria · soggetto · scadenza. */
    fun sottoVoceRaccolta(v: VoceDichiarazione): String = listOf(v.categoriaNome, v.soggetto, dataIt(v.scadenza)).filter { it.isNotBlank() }.joinToString(" · ")

    /** I documenti di una voce della raccolta, o cosa manca. */
    fun documentiVoceRaccolta(v: VoceDichiarazione): String =
        if (v.mancano.isNotEmpty()) "Manca: " + v.mancano.joinToString(", ").lowercase()
        else v.allegati.joinToString(", ") { it.ruoloNome.ifBlank { it.nome } }.ifBlank { "nessun documento" }

    /** Il nome del file ZIP, senza i caratteri che Android non vuole. */
    fun nomeZip(nome: String): String = nome.replace(Regex("""[\\/:*?"<>|]"""), "-").trim().ifBlank { "Dichiarazione.zip" }.let { if (it.endsWith(".zip", ignoreCase = true)) it else "$it.zip" }
}
