package eu.stgm.wisper.rapportino

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.util.Base64

/** Un pagamento appena registrato: il movimento (per "Annulla") e la voce com'è diventata. */
data class PagamentoFatto(val idMovimento: String, val voce: VoceScadenza?)

/** Quello che torna da salvaImpegno: la voce e, per una serie nuova, quanti periodi sono nati. */
data class VoceSalvata(val voce: VoceScadenza, val periodi: Int)

/** Come si chiede la quietanza: fra quanti giorni il promemoria, ogni quanti si ripete, anche per email. */
data class RichiestaQuietanza(val fraGiorni: Int = RegoleScadenze.QUIETANZA_FRA_GIORNI, val ripetiGiorni: Int? = null, val email: Boolean = false) {
    fun perServer(): JSONObject = JSONObject().put("attesa", true).put("fraGiorni", fraGiorni).put("ripetiGiorni", ripetiGiorni ?: JSONObject.NULL).put("email", email)
}

/**
 * Le azioni dello scadenziario di spese ed entrate (server/src/azioni/scadenziario.js e banche.js), coi nomi
 * esatti del server. Tutto in diretta come il resto di Banche: un pagamento ripetuto da una coda sono soldi
 * sbagliati. Lanciano le eccezioni di [PonteServer]; [ServizioScadenze] le fa diventare Result.
 */
class AzioniScadenze(private val t: TrasportoFase4) {

    private fun corpo(azione: String) = JSONObject().put("azione", azione)
    private fun id(x: String): Any = PonteServer.idJson(x)
    private fun scheda(r: JSONObject): SchedaVoce = SchedaVoce.daJson(r)
    private fun voce(r: JSONObject): VoceScadenza = VoceScadenza.daJson(r.optJSONObject("impegno") ?: throw PonteServer.Rifiutato("Il server non ha restituito la voce"))

    // -------------------------------------------------- le voci

    /** scadenzeSoldi: le voci di un filtro ([da] e [a] valgono solo per "tutte": il calendario). */
    suspend fun elenco(segmento: String, testo: String = "", da: String = "", a: String = "", sezione: String = "", anno: String = "", categoria: String = ""): ElencoVoci =
        ElencoVoci.daJson(t.leggiAzione("scadenzeSoldi", buildList {
            add("segmento" to segmento)
            // 30/11/2026 (fiscalita.md): spese | tasse | banche (le entrate attese); senza, tutte le voci (il calendario).
            if (sezione.isNotBlank()) add("sezione" to sezione)
            // L'anno di riferimento (un numero, o "tutti") conta solo in "tutte"; la categoria è il suo codice.
            if (anno.isNotBlank()) add("anno" to anno)
            if (categoria.isNotBlank()) add("categoria" to categoria)
            if (testo.isNotBlank()) add("testo" to testo.trim())
            if (da.isNotBlank()) add("da" to da)
            if (a.isNotBlank()) add("a" to a)
        }))

    suspend fun scheda(idVoce: String): SchedaVoce = scheda(t.leggiAzione("voce", listOf("id" to idVoce)))

    /** salvaImpegno coi campi dello scadenziario e, per una voce nuova, i promemoria. */
    suspend fun salva(voce: JSONObject, perRicorrenza: String? = null): VoceSalvata {
        val c = corpo("salvaImpegno").put("impegno", voce)
        if (!perRicorrenza.isNullOrBlank()) c.put("perRicorrenza", perRicorrenza)
        val r = t.scriviAzione(c)
        return VoceSalvata(voce(r), r.optInt("occorrenze", 0))
    }

    /** L'importo di una voce nata senza: di una serie cambia solo questo periodo. */
    suspend fun scriviImporto(idVoce: String, importo: Double, inSerie: Boolean): VoceScadenza =
        salva(JSONObject().put("id", id(idVoce)).put("importo", importo), if (inSerie) "questa" else null).voce

    suspend fun conferma(idVoce: String): VoceScadenza = voce(t.scriviAzione(corpo("confermaImpegno").put("id", id(idVoce))))

    /** Torna quante scadenze sono state tolte (più di una per una serie). */
    suspend fun togli(idVoce: String, perRicorrenza: String? = null): Int {
        val c = corpo("togliImpegno").put("id", id(idVoce)).put("motivo", "tolta a mano")
        if (!perRicorrenza.isNullOrBlank()) c.put("perRicorrenza", perRicorrenza)
        return t.scriviAzione(c).optInt("tolti", 1)
    }

    /** segnaPagamento su una voce, con come si è pagato e, se serve, la quietanza attesa col suo promemoria. */
    suspend fun paga(idVoce: String, importo: Double, data: LocalDate, idConto: String, modalita: String, verificato: Boolean, quietanza: RichiestaQuietanza?): PagamentoFatto {
        val c = corpo("segnaPagamento").put("idImpegno", id(idVoce)).put("importo", importo).put("data", data.toString()).put("modalita", modalita).put("verificato", verificato)
        if (idConto.isNotBlank()) c.put("idConto", id(idConto))
        if (quietanza != null) c.put("quietanza", quietanza.perServer())
        val r = t.scriviAzione(c)
        return PagamentoFatto(r.optJSONObject("movimento")?.testo("id").orEmpty(), r.optJSONObject("impegno")?.let(VoceScadenza::daJson))
    }

    suspend fun annullaPagamento(idMovimento: String) {
        t.scriviAzione(corpo("annullaMovimento").put("id", id(idMovimento)).put("motivo", "segnato per sbaglio, annullato subito"))
    }

    /**
     * Fiscalità: "Segna pagata" senza la banca (segnaPagamento su una voce con la sezione: niente conto, niente
     * movimento). Con [ricordaQuietanza] parte il promemoria fra cinque giorni; senza, non si manda niente (una tassa
     * pagata aspetta comunque la quietanza: lo decide il server).
     */
    suspend fun pagaFuori(idVoce: String, data: LocalDate, importo: Double, ricordaQuietanza: Boolean): VoceScadenza {
        val c = corpo("segnaPagamento").put("idImpegno", id(idVoce)).put("data", data.toString()).put("importo", importo)
        if (ricordaQuietanza) c.put("quietanza", JSONObject().put("attesa", true).put("fraGiorni", Fiscalita.QUIETANZA_FRA_GIORNI))
        return voce(t.scriviAzione(c))
    }

    /** "Non è pagata": toglie il pagamento senza la banca. */
    suspend fun togliPagamento(idVoce: String): SchedaVoce = scheda(t.scriviAzione(corpo("togliPagamento").put("idImpegno", id(idVoce))))

    /** "Aspetto la quietanza" in Fiscalità: il promemoria fra cinque giorni. */
    suspend fun aspettaQuietanza(idVoce: String): SchedaVoce =
        scheda(t.scriviAzione(corpo("quietanza").put("idImpegno", id(idVoce)).put("attesa", true).put("fraGiorni", Fiscalita.QUIETANZA_FRA_GIORNI)))

    // -------------------------------------------------- i documenti e la quietanza

    /** Lega alla voce un file già caricato con /carica (per=impegno). Allegare non segna pagato. */
    suspend fun allega(idVoce: String, idFile: String, ruolo: String): SchedaVoce =
        scheda(t.scriviAzione(corpo("allegaVoce").put("idImpegno", id(idVoce)).put("idFile", idFile).put("ruolo", ruolo)))

    suspend fun cambiaRuolo(idAllegato: String, ruolo: String): SchedaVoce = scheda(t.scriviAzione(corpo("cambiaAllegatoVoce").put("id", id(idAllegato)).put("ruolo", ruolo)))

    suspend fun togliAllegato(idAllegato: String): SchedaVoce = scheda(t.scriviAzione(corpo("togliAllegatoVoce").put("id", id(idAllegato))))

    /** La quietanza serve (col promemoria) o non serve. */
    suspend fun quietanza(idVoce: String, richiesta: RichiestaQuietanza?): SchedaVoce {
        val c = if (richiesta != null) richiesta.perServer().put("azione", "quietanza") else corpo("quietanza").put("attesa", false)
        return scheda(t.scriviAzione(c.put("idImpegno", id(idVoce))))
    }

    // -------------------------------------------------- i promemoria

    suspend fun salvaPromemoria(idVoce: String, lista: List<RigaPromemoria>, perRicorrenza: String? = null): SchedaVoce {
        val c = corpo("salvaPromemoria").put("idImpegno", id(idVoce)).put("promemoria", JSONArray().apply { lista.forEach { put(it.perServer()) } })
        if (!perRicorrenza.isNullOrBlank()) c.put("perRicorrenza", perRicorrenza)
        return scheda(t.scriviAzione(c))
    }

    /** Un promemoria a giorno fisso (quietanza, dichiarazione) parte più avanti. */
    suspend fun rimandaPromemoria(idPromemoria: String, data: LocalDate) {
        t.scriviAzione(corpo("rimandaPromemoria").put("id", id(idPromemoria)).put("data", data.toString()))
    }

    suspend fun chiudiPromemoria(idPromemoria: String) {
        t.scriviAzione(corpo("chiudiPromemoria").put("id", id(idPromemoria)))
    }

    /** Il promemoria per preparare una raccolta: nuovo, o quello che c'è già cambiato. */
    suspend fun promemoriaRaccolta(idRaccolta: String, idPromemoria: String, data: LocalDate, ripetiGiorni: Int?, email: Boolean, nota: String) {
        val c = corpo("promemoriaData").put("data", data.toString()).put("ripetiGiorni", ripetiGiorni ?: JSONObject.NULL).put("email", email).put("nota", nota.trim())
        if (idPromemoria.isNotBlank()) c.put("id", id(idPromemoria)) else c.put("tipo", "dichiarazione").put("idDichiarazione", id(idRaccolta))
        t.scriviAzione(c)
    }

    // -------------------------------------------------- la dichiarazione dei redditi di un anno (fiscalita.md)

    /** dichiarazioneAnno: senza anno il server apre quella che si sta preparando; [idDichiarazione] per i collegamenti. */
    suspend fun dichiarazioneAnno(anno: Int? = null, idDichiarazione: String = ""): DichiarazioneAnno =
        DichiarazioneAnno.daJson(t.leggiAzione("dichiarazioneAnno", buildList {
            if (anno != null) add("anno" to anno.toString()) else if (idDichiarazione.isNotBlank()) add("id" to idDichiarazione)
        }))

    /** Le note e lo stato ("" | fatto | non_serve) di una parte libera: si manda solo quello che cambia. */
    suspend fun salvaParte(anno: Int, parte: String, note: String? = null, stato: String? = null): DichiarazioneAnno {
        val c = corpo("salvaParteDichiarazione").put("anno", anno).put("parte", parte)
        if (note != null) c.put("note", note.trim())
        if (stato != null) c.put("stato", stato)
        return DichiarazioneAnno.daJson(t.scriviAzione(c))
    }

    /** Lega a una parte libera un file già caricato con /carica (per=impegno). */
    suspend fun allegaParte(anno: Int, parte: String, idFile: String): DichiarazioneAnno =
        DichiarazioneAnno.daJson(t.scriviAzione(corpo("allegaDichiarazione").put("anno", anno).put("parte", parte).put("idFile", idFile)))

    suspend fun togliAllegatoParte(idAllegato: String): DichiarazioneAnno =
        DichiarazioneAnno.daJson(t.scriviAzione(corpo("togliAllegatoDichiarazione").put("id", id(idAllegato))))

    /** "Segna consegnata" e "Riapri": la risposta è quella di prima (la raccolta), la pagina si rilegge. */
    suspend fun consegnaAnno(anno: Int, consegnata: Boolean) {
        t.scriviAzione(corpo("consegnaDichiarazione").put("anno", anno).put("consegnata", consegnata))
    }

    /** Il promemoria per prepararla: nuovo per l'anno, o quello che c'è già spostato. */
    suspend fun promemoriaAnno(anno: Int, idPromemoria: String, data: LocalDate) {
        val c = corpo("promemoriaData").put("data", data.toString())
        if (idPromemoria.isNotBlank()) c.put("id", id(idPromemoria)) else c.put("tipo", "dichiarazione").put("anno", anno)
        t.scriviAzione(c)
    }

    /** Lo ZIP dell'anno coi documenti e il riepilogo: nome e byte. */
    suspend fun pacchettoAnno(anno: Int): Pair<String, ByteArray> = zip(t.scriviAzione(corpo("pacchettoDichiarazione").put("anno", anno)), Fiscalita.nomeZip(anno))

    private fun zip(r: JSONObject, nomeDiBase: String): Pair<String, ByteArray> {
        val byte = try {
            Base64.getMimeDecoder().decode(r.testo("base64"))
        } catch (_: IllegalArgumentException) {
            throw PonteServer.Rifiutato("Il file arrivato dal server non si legge")
        }
        if (byte.isEmpty()) throw PonteServer.Rifiutato("Il file arrivato dal server è vuoto")
        return RegoleScadenze.nomeZip(r.testo("nome").ifBlank { nomeDiBase }) to byte
    }

    // -------------------------------------------------- le raccolte di prima: restano per le entrate richiamate da Banche

    suspend fun raccolte(): List<Raccolta> = t.leggiAzione("dichiarazioni").optJSONArray("dichiarazioni").oggetti().map(Raccolta::daJson)

    suspend fun raccolta(idRaccolta: String): SchedaRaccolta = SchedaRaccolta.daJson(t.leggiAzione("dichiarazione", listOf("id" to idRaccolta)))

    suspend fun nuovaRaccolta(annoImposta: Int, nome: String, note: String): SchedaRaccolta =
        SchedaRaccolta.daJson(t.scriviAzione(corpo("salvaDichiarazione").put("dichiarazione", JSONObject().put("annoImposta", annoImposta).put("nome", nome.trim()).put("note", note.trim()))))

    /**
     * "Da richiamare per la dichiarazione": in una raccolta che c'è ([idRaccolta]) o in quella dell'anno
     * ([annoImposta]: se non c'è nasce). Con [idAllegato] si richiama solo quel documento.
     */
    suspend fun richiama(idVoce: String, idRaccolta: String, annoImposta: Int?, note: String, daVerificare: Boolean, idAllegato: String = ""): Pair<VoceDichiarazione, Raccolta> {
        val c = corpo("richiamaInDichiarazione").put("idImpegno", id(idVoce)).put("note", note.trim()).put("daVerificare", daVerificare)
        if (idRaccolta.isNotBlank()) c.put("idDichiarazione", id(idRaccolta)) else if (annoImposta != null) c.put("annoImposta", annoImposta)
        if (idAllegato.isNotBlank()) c.put("idAllegato", id(idAllegato))
        val r = t.scriviAzione(c)
        return VoceDichiarazione.daJson(r.optJSONObject("voce") ?: JSONObject()) to Raccolta.daJson(r.optJSONObject("dichiarazione") ?: JSONObject())
    }

    suspend fun noteVoceRaccolta(idVoceRaccolta: String, note: String, daVerificare: Boolean) {
        t.scriviAzione(corpo("cambiaVoceDichiarazione").put("id", id(idVoceRaccolta)).put("note", note.trim()).put("daVerificare", daVerificare))
    }

    suspend fun consegnaVoceRaccolta(idVoceRaccolta: String, consegnata: Boolean) {
        t.scriviAzione(corpo("cambiaVoceDichiarazione").put("id", id(idVoceRaccolta)).put("consegnata", consegnata))
    }

    /** Non si richiama più: la voce e i suoi documenti restano. */
    suspend fun togliVoceRaccolta(idVoceRaccolta: String) {
        t.scriviAzione(corpo("togliVoceDichiarazione").put("id", id(idVoceRaccolta)))
    }

    suspend fun consegna(idRaccolta: String, consegnata: Boolean): SchedaRaccolta =
        SchedaRaccolta.daJson(t.scriviAzione(corpo("consegnaDichiarazione").put("id", id(idRaccolta)).put("consegnata", consegnata)))

    /** Lo ZIP coi documenti e il riepilogo: nome e byte. */
    suspend fun pacchetto(idRaccolta: String): Pair<String, ByteArray> = zip(t.scriviAzione(corpo("pacchettoDichiarazione").put("id", id(idRaccolta))), "Dichiarazione")
}

/**
 * Quello che le schermate chiamano: le azioni di [AzioniScadenze] come Result, la Dashboard riletta dopo ogni
 * scrittura (lo fa [dopoScrittura]) e lo ZIP della raccolta dove lo vuole il foglio Condividi (cacheDir/pdf).
 */
class ServizioScadenze(
    trasporto: TrasportoFase4,
    private val cartella: File?,
    private val esecutore: EsecutoreFase4,
    private val dopoScrittura: () -> Unit = {},
) {
    val azioni = AzioniScadenze(trasporto)

    private suspend fun <T> leggi(lavoro: suspend AzioniScadenze.() -> T): Result<T> = esecutore.esegui { azioni.lavoro() }
    private suspend fun <T> scrivi(lavoro: suspend AzioniScadenze.() -> T): Result<T> = esecutore.esegui { azioni.lavoro() }.also { if (it.isSuccess) dopoScrittura() }

    suspend fun elenco(segmento: String, testo: String = "") = leggi { elenco(segmento, testo) }

    /** Banche › Entrate attese: le voci senza sezione (le entrate), coi loro conteggi. */
    suspend fun entrate(segmento: String, testo: String = "") = leggi { elenco(segmento, testo, sezione = "banche") }

    /** Fiscalità: le voci di una parte (spese | tasse). L'anno ("2026" o "tutti") vale solo in "tutte"; la categoria è il codice. */
    suspend fun fiscali(sezione: String, segmento: String, anno: String = "", categoria: String = "", testo: String = "") =
        leggi { elenco(segmento, testo, sezione = sezione, anno = if (segmento == "tutte") anno else "", categoria = categoria) }

    /** Le voci di un periodo, chiuse comprese: per il calendario. */
    suspend fun periodo(da: LocalDate, a: LocalDate) = leggi { elenco("tutte", da = da.toString(), a = a.toString()).voci }
    suspend fun scheda(idVoce: String) = leggi { scheda(idVoce) }
    suspend fun salva(voce: JSONObject, perRicorrenza: String?) = scrivi { salva(voce, perRicorrenza) }
    suspend fun scriviImporto(idVoce: String, importo: Double, inSerie: Boolean) = scrivi { scriviImporto(idVoce, importo, inSerie) }
    suspend fun conferma(idVoce: String) = scrivi { conferma(idVoce) }
    suspend fun togli(idVoce: String, perRicorrenza: String?) = scrivi { togli(idVoce, perRicorrenza) }
    suspend fun paga(idVoce: String, importo: Double, data: LocalDate, idConto: String, modalita: String, verificato: Boolean, quietanza: RichiestaQuietanza?) =
        scrivi { paga(idVoce, importo, data, idConto, modalita, verificato, quietanza) }
    suspend fun annullaPagamento(idMovimento: String) = scrivi { annullaPagamento(idMovimento) }
    suspend fun pagaFuori(idVoce: String, data: LocalDate, importo: Double, ricordaQuietanza: Boolean) = scrivi { pagaFuori(idVoce, data, importo, ricordaQuietanza) }
    suspend fun togliPagamento(idVoce: String) = scrivi { togliPagamento(idVoce) }
    suspend fun aspettaQuietanza(idVoce: String) = scrivi { aspettaQuietanza(idVoce) }

    suspend fun allega(idVoce: String, idFile: String, ruolo: String) = scrivi { allega(idVoce, idFile, ruolo) }
    suspend fun cambiaRuolo(idAllegato: String, ruolo: String) = scrivi { cambiaRuolo(idAllegato, ruolo) }
    suspend fun togliAllegato(idAllegato: String) = scrivi { togliAllegato(idAllegato) }
    suspend fun quietanza(idVoce: String, richiesta: RichiestaQuietanza?) = scrivi { quietanza(idVoce, richiesta) }

    suspend fun salvaPromemoria(idVoce: String, lista: List<RigaPromemoria>, perRicorrenza: String?) = scrivi { salvaPromemoria(idVoce, lista, perRicorrenza) }
    suspend fun rimandaPromemoria(idPromemoria: String, data: LocalDate) = scrivi { rimandaPromemoria(idPromemoria, data) }
    suspend fun chiudiPromemoria(idPromemoria: String) = scrivi { chiudiPromemoria(idPromemoria) }
    suspend fun promemoriaRaccolta(idRaccolta: String, idPromemoria: String, data: LocalDate, ripetiGiorni: Int?, email: Boolean, nota: String) =
        scrivi { promemoriaRaccolta(idRaccolta, idPromemoria, data, ripetiGiorni, email, nota) }

    suspend fun raccolte() = leggi { raccolte() }
    suspend fun raccolta(idRaccolta: String) = leggi { raccolta(idRaccolta) }
    suspend fun nuovaRaccolta(annoImposta: Int, nome: String, note: String) = scrivi { nuovaRaccolta(annoImposta, nome, note) }
    suspend fun richiama(idVoce: String, idRaccolta: String, annoImposta: Int?, note: String, daVerificare: Boolean, idAllegato: String = "") =
        scrivi { richiama(idVoce, idRaccolta, annoImposta, note, daVerificare, idAllegato) }
    suspend fun noteVoceRaccolta(idVoceRaccolta: String, note: String, daVerificare: Boolean) = scrivi { noteVoceRaccolta(idVoceRaccolta, note, daVerificare) }
    suspend fun consegnaVoceRaccolta(idVoceRaccolta: String, consegnata: Boolean) = scrivi { consegnaVoceRaccolta(idVoceRaccolta, consegnata) }
    suspend fun togliVoceRaccolta(idVoceRaccolta: String) = scrivi { togliVoceRaccolta(idVoceRaccolta) }
    suspend fun consegna(idRaccolta: String, consegnata: Boolean) = scrivi { consegna(idRaccolta, consegnata) }

    private fun salvaZip(nome: String, byte: ByteArray): File {
        val dir = File(cartella ?: throw PonteServer.Rifiutato("Il file qui non si salva"), "pdf").apply { mkdirs() }
        return File(dir, nome).apply { writeBytes(byte) }
    }

    /** Lo ZIP della raccolta salvato in cacheDir/pdf, pronto per il foglio Condividi. */
    suspend fun pacchetto(idRaccolta: String): Result<File> = esecutore.esegui {
        val (nome, byte) = azioni.pacchetto(idRaccolta)
        salvaZip(nome, byte)
    }

    // -------------------------------------------------- la dichiarazione dei redditi di un anno (fiscalita.md)

    suspend fun dichiarazioneAnno(anno: Int? = null, idDichiarazione: String = "") = leggi { dichiarazioneAnno(anno, idDichiarazione) }
    suspend fun salvaParte(anno: Int, parte: String, note: String? = null, stato: String? = null) = scrivi { salvaParte(anno, parte, note, stato) }
    suspend fun allegaParte(anno: Int, parte: String, idFile: String) = scrivi { allegaParte(anno, parte, idFile) }
    suspend fun togliAllegatoParte(idAllegato: String) = scrivi { togliAllegatoParte(idAllegato) }
    suspend fun consegnaAnno(anno: Int, consegnata: Boolean) = scrivi { consegnaAnno(anno, consegnata) }
    suspend fun promemoriaAnno(anno: Int, idPromemoria: String, data: LocalDate) = scrivi { promemoriaAnno(anno, idPromemoria, data) }

    /** Lo ZIP dell'anno (documenti e riepilogo) salvato in cacheDir/pdf, pronto per il foglio Condividi. */
    suspend fun pacchettoAnno(anno: Int): Result<File> = esecutore.esegui {
        val (nome, byte) = azioni.pacchettoAnno(anno)
        salvaZip(nome, byte)
    }
}
