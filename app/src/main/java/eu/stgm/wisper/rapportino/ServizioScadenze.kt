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
    suspend fun elenco(segmento: String, testo: String = "", da: String = "", a: String = ""): ElencoVoci =
        ElencoVoci.daJson(t.leggiAzione("scadenzeSoldi", buildList {
            add("segmento" to segmento)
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

    // -------------------------------------------------- le dichiarazioni dei redditi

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
    suspend fun pacchetto(idRaccolta: String): Pair<String, ByteArray> {
        val r = t.scriviAzione(corpo("pacchettoDichiarazione").put("id", id(idRaccolta)))
        val byte = try {
            Base64.getMimeDecoder().decode(r.testo("base64"))
        } catch (_: IllegalArgumentException) {
            throw PonteServer.Rifiutato("Il file arrivato dal server non si legge")
        }
        if (byte.isEmpty()) throw PonteServer.Rifiutato("Il file arrivato dal server è vuoto")
        return RegoleScadenze.nomeZip(r.testo("nome")) to byte
    }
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

    /** Lo ZIP della raccolta salvato in cacheDir/pdf, pronto per il foglio Condividi. */
    suspend fun pacchetto(idRaccolta: String): Result<File> = esecutore.esegui {
        val (nome, byte) = azioni.pacchetto(idRaccolta)
        val dir = File(cartella ?: throw PonteServer.Rifiutato("Il file qui non si salva"), "pdf").apply { mkdirs() }
        File(dir, nome).apply { writeBytes(byte) }
    }
}
