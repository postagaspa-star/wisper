package eu.stgm.wisper.rapportino

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/*
 * Invoice (1.8.0, docs/gestionale/invoice.md §3, §4, §6): le pagine Vendite, Acquisti, Preventivi e Parcelle pro-forma
 * col riepilogo dell'anno e l'elenco (azione `invoice`), le notifiche dello SDI di ogni documento, gli acquisti dalla
 * PEC e le attività (codici ATECO) dello studio. Tutto in diretta, come la fatturazione della fase 4.
 */

/** Le quattro pagine con riepilogo ed elenco (§3), con le parole che cambiano dall'una all'altra. */
enum class ParteInvoice(
    val codice: String,
    val titolo: String,
    val fatto: String,
    val daFare: String,
    val scadute: String,
    val azione: String,
    /** Il soggetto delle righe: "cliente" o "fornitore" (per la ricerca). */
    val soggetto: String,
    /** Le notifiche dello SDI ci sono solo per vendite e acquisti (preventivi e pro-forma non passano dallo SDI). */
    val conSdi: Boolean,
) {
    VENDITE("vendite", "Vendite", "Incassato", "Da incassare", "Scadute", "Importa XML", "cliente", true),
    ACQUISTI("acquisti", "Acquisti", "Pagato", "Da pagare", "Scadute", "Importa XML", "fornitore", true),
    PREVENTIVI("preventivi", "Preventivi", "Accettati", "In attesa", "Scaduti", "Nuovo preventivo", "cliente", false),
    PROFORMA("proforma", "Parcelle pro-forma", "Incassato", "Da incassare", "Scadute", "Nuova parcella pro-forma", "cliente", false),
    ;

    companion object {
        fun da(codice: String): ParteInvoice? = entries.firstOrNull { it.codice == codice }
    }
}

/** Un messaggio dello SDI (o un fatto di Wisper, senza codice) nella finestra "Notifiche SdI" (§4.2). */
data class EventoSdi(val codice: String, val esito: String, val colore: String, val quando: String, val testo: String) {
    /** "NE EC01", "RC", "" (un fatto di Wisper). */
    val sigla: String get() = listOf(codice, esito).filter { it.isNotBlank() }.joinToString(" ")

    companion object {
        fun daJson(o: JSONObject) = EventoSdi(o.testo("codice"), o.testo("esito"), o.testo("colore"), o.testo("quando"), o.testo("testo"))
    }
}

/** La colonna SdI di un documento: l'ultimo codice col suo colore e gli eventi dal più vecchio. */
data class SdiDocumento(val codice: String, val esito: String, val colore: String, val eventi: List<EventoSdi>) {
    val sigla: String get() = listOf(codice, esito).filter { it.isNotBlank() }.joinToString(" ")

    companion object {
        fun daJson(o: JSONObject?): SdiDocumento? = o?.let {
            SdiDocumento(it.testo("codice"), it.testo("esito"), it.testo("colore"), it.optJSONArray("eventi").oggetti().map(EventoSdi::daJson))
        }
    }
}

/** Una riga dell'elenco di Invoice: una fattura, una ricevuta, un preventivo o una parcella pro-forma. */
data class RigaInvoice(
    val id: String,
    val tipo: String,
    val tipoNome: String,
    val numero: String,
    val data: String,
    val idSoggetto: String,
    val soggetto: String,
    /** PA, AZ o PF (§3). */
    val etichetta: String,
    val ateco: String,
    val oggetto: String,
    val imponibile: Double,
    val iva: Double,
    val totale: Double,
    val fatto: Double,
    val daFare: Double,
    val stato: String,
    val statoTesto: String,
    val scadenza: String,
    val annullata: Boolean,
    /** L'email partita col documento: quando (vuoto = nessuna). */
    val email: String,
    /** PEC, XML o A mano (solo acquisti). */
    val arrivata: String,
    val sdi: SdiDocumento?,
    /**
     * Una fattura fatturata in Wisper (pulsante Fattura della parcella pro-forma) che aspetta l'XML di FlexTax col numero
     * vero: per ora il numero è il riferimento (W-n). 1.10.0, vendite.md §4.5.
     */
    val inAttesaXml: Boolean = false,
) {
    /** La scadenza è passata e il documento è ancora da incassare o da pagare. */
    fun scaduta(oggi: LocalDate): Boolean = stato == "scaduta" || stato == "scaduto" ||
        (daFare > 0 && runCatching { LocalDate.parse(scadenza).isBefore(oggi) }.getOrDefault(false))

    companion object {
        fun daJson(o: JSONObject) = RigaInvoice(
            id = o.testo("id"), tipo = o.testo("tipo"), tipoNome = o.testo("tipoNome"), numero = o.testo("numero"), data = o.testo("data"),
            idSoggetto = o.testo("idSoggetto"), soggetto = o.testo("soggetto"), etichetta = o.testo("etichetta"), ateco = o.testo("ateco"),
            oggetto = o.testo("oggetto"), imponibile = o.numero("imponibile") ?: 0.0, iva = o.numero("iva") ?: 0.0, totale = o.numero("totale") ?: 0.0,
            fatto = o.numero("fatto") ?: 0.0, daFare = o.numero("daFare") ?: 0.0, stato = o.testo("stato"), statoTesto = o.testo("statoTesto"),
            scadenza = o.testo("scadenza"), annullata = o.optBoolean("annullata"), email = o.optJSONObject("email")?.testo("il").orEmpty(),
            arrivata = o.testo("arrivata"), sdi = SdiDocumento.daJson(o.optJSONObject("sdi")), inAttesaXml = o.optBoolean("inAttesaXml"),
        )
    }
}

/** Il riepilogo dell'anno (§3): sei numeri e le percentuali delle tre barre. */
data class RiepilogoInvoice(
    val n: Int = 0,
    val totale: Double = 0.0,
    val imponibile: Double = 0.0,
    val iva: Double = 0.0,
    val fatto: Double = 0.0,
    val daFare: Double = 0.0,
    val scadute: Double = 0.0,
    val nScadute: Int = 0,
    val percentuale: Double = 0.0,
    val percentualeDaFare: Double = 0.0,
    val percentualeScadute: Double = 0.0,
) {
    companion object {
        fun daJson(o: JSONObject?): RiepilogoInvoice = if (o == null) RiepilogoInvoice() else RiepilogoInvoice(
            n = o.optInt("n"), totale = o.numero("totale") ?: 0.0, imponibile = o.numero("imponibile") ?: 0.0, iva = o.numero("iva") ?: 0.0,
            fatto = o.numero("fatto") ?: 0.0, daFare = o.numero("daFare") ?: 0.0, scadute = o.numero("scadute") ?: 0.0, nScadute = o.optInt("nScadute"),
            percentuale = o.numero("percentuale") ?: 0.0, percentualeDaFare = o.numero("percentualeDaFare") ?: 0.0,
            percentualeScadute = o.numero("percentualeScadute") ?: 0.0,
        )
    }
}

/** Una pagina di Invoice: l'anno, gli anni che si possono scegliere, il riepilogo, gli stati e l'elenco filtrato. */
data class PaginaInvoice(
    val parte: ParteInvoice,
    val anno: String,
    val anni: List<String>,
    val riepilogo: RiepilogoInvoice,
    /** [codice, nome]: "tutte" e gli altri, come li manda il server. */
    val stati: List<Pair<String, String>>,
    val righe: List<RigaInvoice>,
) {
    companion object {
        fun daJson(o: JSONObject, parte: ParteInvoice): PaginaInvoice {
            val stati = o.optJSONArray("stati")?.let { a ->
                (0 until a.length()).mapNotNull { i -> a.optJSONArray(i)?.let { p -> p.optString(0) to p.optString(1) } }
            }.orEmpty()
            return PaginaInvoice(
                parte = parte, anno = o.testo("anno"),
                anni = o.optJSONArray("anni")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty(),
                riepilogo = RiepilogoInvoice.daJson(o.optJSONObject("riepilogo")),
                stati = stati, righe = o.optJSONArray("righe").oggetti().map(RigaInvoice::daJson),
            )
        }
    }
}

/** Un server PEC noto (Aruba, Legalmail). */
data class ServerPec(val nome: String, val server: String, val porta: Int)

/** Lo stato degli acquisti dalla PEC (§5, §6.1). La password non torna mai: solo se c'è. */
data class StatoPec(
    val acceso: Boolean = false,
    val indirizzo: String = "",
    val server: String = "",
    val porta: Int? = null,
    /** Aruba, Legalmail, Altro, o vuoto se non è mai stata collegata. */
    val fornitore: String = "",
    val passwordSalvata: Boolean = false,
    val ultimoGiro: String = "",
    /** ok, errore, o vuoto. */
    val esito: String = "",
    val errore: String = "",
    val nuove: Int = 0,
    val nuoveTotale: Int = 0,
    val fermoFinoA: String = "",
    val serverNoti: List<ServerPec> = emptyList(),
) {
    companion object {
        fun daJson(o: JSONObject?): StatoPec = if (o == null) StatoPec() else StatoPec(
            acceso = o.optBoolean("acceso"), indirizzo = o.testo("indirizzo"), server = o.testo("server"),
            porta = o.numero("porta")?.toInt(), fornitore = o.testo("fornitore"), passwordSalvata = o.optBoolean("passwordSalvata"),
            ultimoGiro = o.testo("ultimoGiro"), esito = o.testo("esito"), errore = o.testo("errore"), nuove = o.optInt("nuove"),
            nuoveTotale = o.optInt("nuoveTotale"), fermoFinoA = o.testo("fermoFinoA"),
            serverNoti = o.optJSONArray("serverNoti").oggetti().map { ServerPec(it.testo("nome"), it.testo("server"), it.optInt("porta", 993)) },
        )
    }
}

/** Un codice della legenda SdI (§4.3). */
data class CodiceSdi(val sigla: String, val colore: String, val titolo: String, val frase: String)

/** Le regole di Invoice che non dipendono dallo schermo (prove in InvoiceTest). */
object RegoleInvoice {
    /** La legenda dei codici SdI, in tre gruppi, coi testi del prototipo (§4.3). */
    val LEGENDA: List<Pair<String, List<CodiceSdi>>> = listOf(
        "Privati (B2B e B2C)" to listOf(
            CodiceSdi("RC", "verde", "Consegnata", "la fattura è arrivata al cliente."),
            CodiceSdi("MC", "verde", "Mancata consegna", "non recapitata, ma emessa: il cliente la trova nella sua area riservata."),
            CodiceSdi("NS", "rosso", "Scartata", "lo SDI l'ha rifiutata: va corretta e mandata di nuovo."),
        ),
        "Pubblica amministrazione" to listOf(
            CodiceSdi("RC", "giallo", "Consegnata", "arrivata all'ufficio, che deve ancora rispondere."),
            CodiceSdi("NS", "rosso", "Scartata", "lo SDI l'ha rifiutata."),
            CodiceSdi("NE EC01", "verde", "Accettata", "l'ufficio l'ha accettata."),
            CodiceSdi("NE EC02", "rosso", "Rifiutata", "l'ufficio l'ha rifiutata: serve una nota di credito."),
            CodiceSdi("SE", "rosso", "Esito scartato", "la risposta dell'ufficio non era valida."),
            CodiceSdi("DT", "giallo", "Decorrenza termini", "15 giorni senza risposta dell'ufficio: la fattura resta valida."),
            CodiceSdi("AT", "verde", "Trasmessa, non recapitabile", "lo SDI non ha potuto consegnarla all'ufficio, ma vale come trasmessa."),
        ),
        "Acquisti" to listOf(
            CodiceSdi("RIC", "verde", "Ricevuta", "la fattura del fornitore è arrivata dallo SDI."),
        ),
    )

    private val IT = java.util.Locale.ITALY

    /** Un istante del server ("2026-12-02T10:42:00" o con la zona) come data e ora locali. */
    fun istante(s: String): LocalDateTime? {
        val t = s.trim()
        if (t.isEmpty()) return null
        return runCatching { LocalDateTime.parse(t.take(19)) }.getOrNull()
            ?: runCatching { java.time.OffsetDateTime.parse(t).atZoneSameInstant(java.time.ZoneId.systemDefault()).toLocalDateTime() }.getOrNull()
            ?: runCatching { LocalDate.parse(t.take(10)).atStartOfDay() }.getOrNull()
    }

    /**
     * "oggi 10:42", "ieri 18:05", "28/11 09:10", "28/11/2025 09:10". Un istante col solo giorno (gli esiti di prima della
     * 1.8.0) esce senza ora: "oggi", "28/11".
     */
    fun quando(s: String, oggi: LocalDate = LocalDate.now()): String {
        val d = istante(s) ?: return ""
        val soloGiorno = !s.trim().contains('T')
        val ora = if (soloGiorno) "" else " " + d.format(DateTimeFormatter.ofPattern("H:mm"))
        val g = d.toLocalDate()
        return when {
            g == oggi -> "oggi$ora"
            g == oggi.minusDays(1) -> "ieri$ora"
            g.year == oggi.year -> g.format(DateTimeFormatter.ofPattern("dd/MM", IT)) + ora
            else -> g.format(DateTimeFormatter.ofPattern("dd/MM/yyyy", IT)) + ora
        }
    }

    /**
     * Lo stato degli acquisti dalla PEC in una frase (§6.1): "Ultimo controllo oggi 10:42 · 2 fatture nuove", l'errore,
     * "Spenta", "Non ancora collegata".
     */
    fun statoPec(p: StatoPec, oggi: LocalDate = LocalDate.now()): String {
        if (p.indirizzo.isBlank() && !p.passwordSalvata) return "Non ancora collegata"
        if (p.esito == "errore" && p.errore.isNotBlank()) {
            val fermo = quando(p.fermoFinoA, oggi)
            return p.errore + if (fermo.isNotBlank() && p.acceso) " · riprova da sola $fermo" else ""
        }
        if (!p.acceso) return "Spenta"
        val giro = quando(p.ultimoGiro, oggi)
        if (giro.isBlank()) return "Accesa · il primo controllo fra poco"
        val nuove = when (p.nuove) {
            0 -> "niente di nuovo"
            1 -> "1 fattura nuova"
            else -> "${p.nuove} fatture nuove"
        }
        return "Ultimo controllo $giro · $nuove"
    }

    /** Il fornitore della PEC da proporre: quello salvato, o Aruba la prima volta. */
    fun fornitore(p: StatoPec): String = p.fornitore.ifBlank { "Aruba" }

    /** "38% del totale" (senza decimali se tondo). */
    fun percento(n: Double): String = Numeri.scrivi(Math.round(n * 10) / 10.0) + "% del totale"

    /** La data di una riga: "02/12/2026". */
    fun data(s: String): String = runCatching { LocalDate.parse(s.take(10)).format(DateTimeFormatter.ofPattern("dd/MM/yyyy", IT)) }.getOrDefault(s)

    /**
     * Il colore della pillola dello stato, come nel prototipo: verde quando è chiuso bene (incassata, pagata, accettato),
     * blu quando è partito e si aspetta il cliente (in attesa, mandata), ambra quando c'è da fare (da incassare, da pagare,
     * in parte, da mandare), rosso quando è scaduto o rifiutato, grigio per stornate, annullate, note di credito e bozze.
     */
    fun colore(stato: String): String = when (stato) {
        "incassata", "pagata", "accettato" -> "verde"
        "in_attesa", "mandata" -> "blu"
        "da_incassare", "da_pagare", "in_parte", "da_mandare" -> "giallo"
        "scaduta", "scaduto", "rifiutato" -> "rosso"
        else -> "grigio"
    }

    /**
     * La pillola della scadenza accanto allo stato (prototipo, telefono): "Scadenza 31/12/2026", per i preventivi "Valido
     * fino al 31/12/2026"; niente per i documenti annullati o senza data. Rossa se il documento è scaduto ([RigaInvoice.scaduta]).
     */
    fun scadenza(r: RigaInvoice, parte: ParteInvoice): String? {
        if (r.scadenza.isBlank() || r.annullata) return null
        val d = runCatching { LocalDate.parse(r.scadenza.take(10)) }.getOrNull() ?: return null
        val giorno = d.format(DateTimeFormatter.ofPattern("dd/MM/yyyy", IT))
        return if (parte == ParteInvoice.PREVENTIVI) "Valido fino al $giorno" else "Scadenza $giorno"
    }

    /** "Fattura 45/2026", "Parcella pro-forma W-16", "Preventivo PR/2026/012": il titolo della finestra SdI e delle schede. */
    fun titolo(r: RigaInvoice): String = listOf(r.tipoNome.ifBlank { "Documento" }, r.numero).filter { it.isNotBlank() }.joinToString(" ")

    /** La scritta accanto al numero di una vendita in attesa dell'XML (vendite.md §4.5); null per le altre. */
    fun numeroDaFlexTax(r: RigaInvoice): String? = if (r.inAttesaXml) "numero da FlexTax" else null

    /** Le attività dello studio da mandare con salvaAttivitaAteco: quelle senza codice si lasciano fuori. */
    fun attivitaDaSalvare(l: List<AttivitaAteco>): List<AttivitaAteco> =
        l.map { it.copy(codice = it.codice.trim(), descrizione = it.descrizione.trim()) }.filter { it.codice.isNotBlank() }

    /** Il codice ATECO come lo vuole il server (71.12.10): due cifre, poi fino a due gruppi di una o due cifre. */
    fun atecoValido(codice: String): Boolean = Regex("""^\d{2}(\.\d{1,2}){0,2}$""").matches(codice.trim())
}

/**
 * Le azioni di Invoice coi nomi del server (§7). Le funzioni lanciano le eccezioni di [PonteServer]; [ServizioInvoice] le
 * fa diventare Result.
 */
class Invoice(private val t: TrasportoFase4) {
    private fun corpo(azione: String) = JSONObject().put("azione", azione)

    suspend fun pagina(parte: ParteInvoice, anno: String = "", stato: String = "", testo: String = "", idSoggetto: String = ""): PaginaInvoice =
        PaginaInvoice.daJson(t.leggiAzione("invoice", buildList {
            add("parte" to parte.codice)
            if (anno.isNotBlank()) add("anno" to anno)
            if (stato.isNotBlank()) add("stato" to stato)
            if (testo.isNotBlank()) add("testo" to testo.trim())
            if (idSoggetto.isNotBlank()) add("idSoggetto" to idSoggetto)
        }), parte)

    suspend fun pec(): StatoPec = StatoPec.daJson(t.leggiAzione("pec").optJSONObject("pec"))

    private fun modulo(azione: String, fornitore: String, indirizzo: String, server: String, porta: String, password: String): JSONObject {
        val c = corpo(azione).put("fornitore", fornitore).put("indirizzo", indirizzo.trim())
        if (fornitore == "Altro") {
            c.put("server", server.trim())
            if (porta.isNotBlank()) c.put("porta", porta.trim().toIntOrNull() ?: porta.trim())
        }
        // La password parte solo se scritta: vuota = quella già salvata (il server non la rimanda mai).
        if (password.isNotEmpty()) c.put("password", password)
        return c
    }

    suspend fun salvaPec(acceso: Boolean, fornitore: String, indirizzo: String, server: String, porta: String, password: String): StatoPec =
        StatoPec.daJson(t.scriviAzione(modulo("salvaPec", fornitore, indirizzo, server, porta, password).put("acceso", acceso)).optJSONObject("pec"))

    /** Entra, guarda la posta in arrivo, esce: niente si salva. Torna la frase del server. */
    suspend fun provaPec(fornitore: String, indirizzo: String, server: String, porta: String, password: String): Pair<Boolean, String> {
        val r = t.scriviAzione(modulo("provaPec", fornitore, indirizzo, server, porta, password))
        return r.optBoolean("ok") to r.testo("testo")
    }

    /** Un giro adesso: quante fatture nuove, la frase e lo stato dopo. */
    suspend fun controllaPec(): Triple<String, StatoPec, Int> {
        val r = t.scriviAzione(corpo("controllaPec"))
        return Triple(r.testo("testo"), StatoPec.daJson(r.optJSONObject("pec")), r.optInt("nuove"))
    }

    suspend fun scollegaPec(): StatoPec = StatoPec.daJson(t.scriviAzione(corpo("scollegaPec")).optJSONObject("pec"))

    suspend fun salvaAttivitaAteco(l: List<AttivitaAteco>): List<AttivitaAteco> {
        val r = t.scriviAzione(corpo("salvaAttivitaAteco").put("attivita", JSONArray().apply { RegoleInvoice.attivitaDaSalvare(l).forEach { put(it.aJson()) } }))
        return r.optJSONArray("attivita").oggetti().map { AttivitaAteco(it.testo("codice"), it.testo("descrizione")) }
    }
}

/** Quello che le schermate di Invoice chiamano: le azioni come Result (le scritture rileggono la Dashboard). */
class ServizioInvoice(
    trasporto: TrasportoFase4,
    private val esecutore: EsecutoreFase4,
    private val dopoScrittura: () -> Unit = {},
    private val impostazioniCambiate: suspend () -> Unit = {},
) {
    val i = Invoice(trasporto)

    suspend fun pagina(parte: ParteInvoice, anno: String = "", stato: String = "", testo: String = "") =
        esecutore.esegui { i.pagina(parte, anno, stato, testo) }

    suspend fun pec() = esecutore.esegui { i.pec() }
    suspend fun salvaPec(acceso: Boolean, fornitore: String, indirizzo: String, server: String, porta: String, password: String) =
        esecutore.esegui { i.salvaPec(acceso, fornitore, indirizzo, server, porta, password) }.also { if (it.isSuccess) dopoScrittura() }
    suspend fun provaPec(fornitore: String, indirizzo: String, server: String, porta: String, password: String) =
        esecutore.esegui { i.provaPec(fornitore, indirizzo, server, porta, password) }
    suspend fun controllaPec() = esecutore.esegui { i.controllaPec() }.also { if (it.isSuccess) dopoScrittura() }
    suspend fun scollegaPec() = esecutore.esegui { i.scollegaPec() }.also { if (it.isSuccess) dopoScrittura() }
    suspend fun salvaAttivitaAteco(l: List<AttivitaAteco>) =
        esecutore.esegui { i.salvaAttivitaAteco(l) }.also { if (it.isSuccess) { dopoScrittura(); impostazioniCambiate() } }
}
