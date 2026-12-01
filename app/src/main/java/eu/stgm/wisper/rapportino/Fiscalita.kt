package eu.stgm.wisper.rapportino

import org.json.JSONObject
import java.time.LocalDate

/*
 * Fiscalità (docs/gestionale/fiscalita.md): spese personali, pagamenti e tasse, e la
 * dichiarazione dei redditi anno per anno. Le voci sono gli impegni di sempre con una
 * sezione (spese | tasse); le entrate restano in Banche. Qui solo dati e regole, senza
 * Android: le stesse di server/src/fiscalita.js e di pc/ui/regole-fiscalita.js, coi casi
 * condivisi di server/prove/casi-fiscalita.json (FiscalitaTest). I conti e gli stati veri
 * li fa il server.
 */

private fun JSONObject.interoF(campo: String): Int = numero(campo)?.toInt() ?: 0

private fun JSONObject.testiF(campo: String): List<String> =
    optJSONArray(campo)?.let { a -> (0 until a.length()).mapNotNull { i -> if (a.isNull(i)) null else a.opt(i)?.toString()?.trim() } }.orEmpty().filter { it.isNotBlank() }

/** Una categoria di Fiscalità: il codice (quello che si salva), il nome e le tipologie (fisse, o quelle già usate). */
data class CategoriaFiscale(val id: String, val nome: String, val tipologie: List<String> = emptyList(), val tipologieFisse: Boolean = false) {
    companion object {
        fun daJson(o: JSONObject): CategoriaFiscale {
            val tipologie = o.testiF("tipologie")
            return CategoriaFiscale(o.testo("id"), o.testo("nome"), tipologie, if (o.has("tipologieFisse")) o.vero("tipologieFisse") else tipologie.isNotEmpty())
        }
    }
}

/** Gli elenchi delle due parti come li manda il server (`fiscale`): senza, quelli fissi di [Fiscalita]. */
data class ListeFiscali(val spese: List<CategoriaFiscale>, val tasse: List<CategoriaFiscale>) {
    fun di(sezione: String): List<CategoriaFiscale> = if (sezione == Fiscalita.TASSE) tasse else spese
    fun categoria(sezione: String, id: String): CategoriaFiscale? = di(sezione).firstOrNull { it.id == id }

    companion object {
        fun daJson(o: JSONObject?): ListeFiscali {
            val spese = o?.optJSONArray("spese").oggetti().map(CategoriaFiscale::daJson)
            val tasse = o?.optJSONArray("tasse").oggetti().map(CategoriaFiscale::daJson)
            return ListeFiscali(spese.ifEmpty { Fiscalita.CATEGORIE_SPESE }, tasse.ifEmpty { Fiscalita.CATEGORIE_TASSE })
        }
    }
}

/** I totali delle voci in vista (`totali` di scadenzeSoldi). */
data class TotaliVoci(val importo: Double = 0.0, val pagato: Double = 0.0, val daPagare: Double = 0.0) {
    companion object {
        fun daJson(o: JSONObject?): TotaliVoci = if (o == null) TotaliVoci() else TotaliVoci(o.numero("importo") ?: 0.0, o.numero("pagato") ?: 0.0, o.numero("daPagare") ?: 0.0)
    }
}

// ---------------------------------------------------------------------------------- la dichiarazione di un anno

/** Un anno che ha qualcosa: quante voci di Fiscalità e se la dichiarazione è consegnata. */
data class AnnoFiscale(val anno: Int, val voci: Int = 0, val consegnata: Boolean = false)

/** Una delle nove parti della dichiarazione: il nome, la riga di stato e, per quelle libere, lo stato scelto. */
data class ParteDichiarazione(val id: String, val nome: String, val libera: Boolean, val riga: String, val stato: String = "", val quantiAllegati: Int = 0)

/** Un documento allegato a una parte libera. */
data class AllegatoParte(val id: String, val parte: String, val idFile: String, val nome: String, val mime: String, val byte: Long, val nota: String, val caricatoIl: String) {
    companion object {
        fun daJson(o: JSONObject) = AllegatoParte(
            id = o.testo("id"), parte = o.testo("parte"), idFile = o.testo("idFile"), nome = o.testo("nome").ifBlank { "Documento" }, mime = o.testo("mime"),
            byte = o.numero("byte")?.toLong() ?: 0L, nota = o.testo("nota"), caricatoIl = o.testo("caricatoIl"),
        )
    }
}

/** Una parte libera: lo stato ("" da fare | fatto | non_serve), le note per il commercialista, i documenti. */
data class ParteLibera(val note: String = "", val stato: String = "", val allegati: List<AllegatoParte> = emptyList()) {
    companion object {
        fun daJson(o: JSONObject?): ParteLibera = if (o == null) ParteLibera() else ParteLibera(o.testo("note"), o.testo("stato"), o.optJSONArray("allegati").oggetti().map(AllegatoParte::daJson))
    }
}

/** Una voce di Fiscalità dentro la dichiarazione: quello che serve per la riga (la scheda si apre con l'id). */
data class VoceBreve(
    val id: String, val sezione: String, val descrizione: String, val categoria: String, val categoriaNome: String, val tipologia: String, val soggetto: String,
    val dataDocumento: String, val scadenza: String, val importo: Double?, val pagato: Double, val daPagare: Double?, val dataPagamento: String,
    val stato: String, val statoVisto: String, val proposta: Boolean, val quietanza: String, val quantiAllegati: Int,
    val documentiMancanti: List<String>, val statoDocumentiVisto: String, val note: String,
) {
    companion object {
        fun daJson(o: JSONObject) = VoceBreve(
            id = o.testo("id"), sezione = o.testo("sezione"), descrizione = o.testo("descrizione"), categoria = o.testo("categoria"), categoriaNome = o.testo("categoriaNome"),
            tipologia = o.testo("tipologia"), soggetto = o.testo("soggetto"), dataDocumento = o.testo("dataDocumento"), scadenza = o.testo("scadenza"),
            importo = o.numero("importo"), pagato = o.numero("pagato") ?: 0.0, daPagare = o.numero("daPagare"), dataPagamento = o.testo("dataPagamento"),
            stato = o.testo("stato").ifBlank { "aperto" }, statoVisto = o.testo("statoVisto"), proposta = o.vero("proposta"), quietanza = o.testo("quietanza"),
            quantiAllegati = o.interoF("quantiAllegati"), documentiMancanti = o.testiF("documentiMancanti"), statoDocumentiVisto = o.testo("statoDocumentiVisto"), note = o.testo("note"),
        )
    }
}

/** Le spese personali di una categoria, col totale. */
data class CategoriaSpese(val id: String, val nome: String, val quante: Int, val importo: Double, val pagato: Double, val voci: List<VoceBreve>)

/** Un mese della Sintesi entrate. */
data class MeseEntrate(val mese: String, val nome: String, val fatture: Int, val fatturato: Double, val totale: Double, val incassato: Double)

/** I numeri della Sintesi. */
data class SintesiDichiarazione(
    val speseQuante: Int = 0, val speseImporto: Double = 0.0, val spesePagato: Double = 0.0,
    val tasseQuante: Int = 0, val tasseImporto: Double = 0.0, val tassePagato: Double = 0.0,
    val mancaDocumento: Int = 0, val mancaQuietanza: Int = 0, val daPagare: Int = 0, val fatturato: Double = 0.0, val incassato: Double = 0.0,
)

/** La risposta di dichiarazioneAnno: la dichiarazione dei redditi di un anno con le sue nove parti. */
data class DichiarazioneAnno(
    val anno: Int,
    val anni: List<AnnoFiscale> = emptyList(),
    val annoDiBase: Int = anno,
    /** Vuoto finché non si scrive niente: la riga nasce alla prima cosa che si salva. */
    val id: String = "",
    val nome: String = Fiscalita.nomeDichiarazione(anno),
    val note: String = "",
    val consegnata: Boolean = false,
    val consegnataIl: String = "",
    val prossimoPromemoria: String = "",
    val parti: List<ParteDichiarazione> = emptyList(),
    val sintesi: SintesiDichiarazione = SintesiDichiarazione(),
    /** Dati generali: lo studio dalle Impostazioni, in sola lettura (etichetta, valore). */
    val studio: List<Pair<String, String>> = emptyList(),
    /** Le parti libere per id: generali, altri_dati, altri_redditi, immobili, crediti. */
    val libere: Map<String, ParteLibera> = emptyMap(),
    /** Le entrate richiamate a mano da Banche: stanno fra gli Altri redditi. */
    val altriRedditi: List<VoceDichiarazione> = emptyList(),
    val fatture: Int = 0,
    val fatturato: Double = 0.0,
    val incassato: Double = 0.0,
    val mesi: List<MeseEntrate> = emptyList(),
    val categorie: List<CategoriaSpese> = emptyList(),
    val pagamenti: List<VoceBreve> = emptyList(),
    val promemoria: List<PromemoriaVoce> = emptyList(),
) {
    fun parte(id: String): ParteDichiarazione? = parti.firstOrNull { it.id == id }
    fun libera(id: String): ParteLibera = libere[id] ?: ParteLibera()

    /** Il promemoria per prepararla, se ce n'è uno ancora da far partire. */
    val promemoriaAttivo: PromemoriaVoce? get() = promemoria.firstOrNull { it.attivo }

    companion object {
        fun daJson(o: JSONObject): DichiarazioneAnno {
            val d = o.optJSONObject("dichiarazione") ?: JSONObject()
            val anno = o.interoF("anno").takeIf { it > 0 } ?: d.interoF("annoImposta")
            if (anno <= 0) throw PonteServer.Rifiutato("Il server non ha restituito la dichiarazione")
            val s = o.optJSONObject("sintesi") ?: JSONObject()
            val ss = s.optJSONObject("spese") ?: JSONObject()
            val st = s.optJSONObject("tasse") ?: JSONObject()
            val e = o.optJSONObject("entrate") ?: JSONObject()
            val generali = o.optJSONObject("generali")
            val altri = o.optJSONObject("altriRedditi")
            return DichiarazioneAnno(
                anno = anno,
                anni = o.optJSONArray("anni").oggetti().map { AnnoFiscale(it.interoF("anno"), it.interoF("voci"), it.vero("consegnata")) },
                annoDiBase = o.interoF("annoDiBase").takeIf { it > 0 } ?: anno,
                id = d.testo("id"), nome = d.testo("nome").ifBlank { Fiscalita.nomeDichiarazione(anno) }, note = d.testo("note"),
                consegnata = d.vero("consegnata"), consegnataIl = d.testo("consegnataIl"), prossimoPromemoria = d.testo("prossimoPromemoria"),
                parti = o.optJSONArray("parti").oggetti().map { ParteDichiarazione(it.testo("id"), it.testo("nome"), it.vero("libera"), it.testo("riga"), it.testo("stato"), it.interoF("quantiAllegati")) },
                sintesi = SintesiDichiarazione(
                    ss.interoF("quante"), ss.numero("importo") ?: 0.0, ss.numero("pagato") ?: 0.0, st.interoF("quante"), st.numero("importo") ?: 0.0, st.numero("pagato") ?: 0.0,
                    s.interoF("mancaDocumento"), s.interoF("mancaQuietanza"), s.interoF("daPagare"), s.numero("fatturato") ?: 0.0, s.numero("incassato") ?: 0.0,
                ),
                studio = generali?.optJSONArray("studio").oggetti().map { it.testo("etichetta") to it.testo("valore") }.filter { it.second.isNotBlank() },
                libere = mapOf(
                    "generali" to ParteLibera.daJson(generali), "altri_dati" to ParteLibera.daJson(o.optJSONObject("altriDati")), "altri_redditi" to ParteLibera.daJson(altri),
                    "immobili" to ParteLibera.daJson(o.optJSONObject("immobili")), "crediti" to ParteLibera.daJson(o.optJSONObject("crediti")),
                ),
                altriRedditi = altri?.optJSONArray("voci").oggetti().map(VoceDichiarazione::daJson),
                fatture = e.interoF("fatture"), fatturato = e.numero("fatturato") ?: 0.0, incassato = e.numero("incassato") ?: 0.0,
                mesi = e.optJSONArray("mesi").oggetti().map { MeseEntrate(it.testo("mese"), it.testo("nome"), it.interoF("fatture"), it.numero("fatturato") ?: 0.0, it.numero("totale") ?: 0.0, it.numero("incassato") ?: 0.0) },
                categorie = o.optJSONObject("spese")?.optJSONArray("categorie").oggetti().map {
                    CategoriaSpese(it.testo("id"), it.testo("nome"), it.interoF("quante"), it.numero("importo") ?: 0.0, it.numero("pagato") ?: 0.0, it.optJSONArray("voci").oggetti().map(VoceBreve::daJson))
                },
                pagamenti = o.optJSONObject("f24")?.optJSONArray("voci").oggetti().map(VoceBreve::daJson),
                promemoria = o.optJSONArray("promemoria").oggetti().map(PromemoriaVoce::daJson),
            )
        }
    }
}

// ---------------------------------------------------------------------------------- le regole

object Fiscalita {
    const val SPESE = "spese"
    const val TASSE = "tasse"

    /** Le due parti, nell'ordine in cui si vedono. */
    val SEZIONI = listOf(SPESE, TASSE)

    fun nomeSezione(sezione: String): String = when (sezione) {
        SPESE -> "Spese personali"
        TASSE -> "Pagamenti e tasse"
        else -> ""
    }

    /** Le categorie delle spese personali: il codice è quello che si salva, il nome quello che si legge. */
    val CATEGORIE_SPESE = listOf(
        "oneri_deducibili" to "Altri oneri deducibili",
        "previdenza_obbligatoria" to "Contributi e previdenza obbligatoria",
        "previdenza_volontaria" to "Contributi e previdenza volontaria",
        "erogazioni" to "Erogazioni liberali",
        "finanziamenti" to "Finanziamenti",
        "investimenti" to "Investimenti",
        "assicurazioni" to "Assicurazioni",
        "trasporto" to "Spese di trasporto",
        "istruzione" to "Spese istruzione famiglia",
        "attivita" to "Spese per attività",
        "immobili" to "Spese per immobili",
        "sanitarie_fuori_ts" to "Spese sanitarie non presenti in Tessera Sanitaria",
        "sanitarie_ts" to "Spese sanitarie presenti in Tessera Sanitaria",
        "altre_spese" to "Altre spese",
    ).map { CategoriaFiscale(it.first, it.second) }

    /** Le categorie di pagamenti e tasse, con le tipologie fisse dove ci sono. */
    val CATEGORIE_TASSE = listOf(
        Triple("bolli", "F24 pagamento bolli", emptyList<String>()),
        Triple("redditi", "Dichiarazione dei redditi", listOf(
            "Versamento unico giugno", "Rata luglio", "Rata agosto", "Rata settembre", "Rata ottobre", "Rata novembre", "Rata dicembre",
            "Versamento unico novembre", "Versamento (tardivo)", "Integrazione dichiarazione dei redditi",
        )),
        Triple("albo", "Tassa Albo professionale", emptyList<String>()),
        Triple("tari", "TARI", emptyList<String>()),
        Triple("iva", "Liquidazione IVA", listOf("I trimestre", "II trimestre", "III trimestre", "IV trimestre", "Acconto IV trimestre")),
        Triple("imu", "IMU", listOf("IMU acconto", "IMU acconto + saldo", "IMU saldo")),
        Triple("altri_pagamenti", "Altri pagamenti", emptyList<String>()),
    ).map { CategoriaFiscale(it.first, it.second, it.third, it.third.isNotEmpty()) }

    val LISTE = ListeFiscali(CATEGORIE_SPESE, CATEGORIE_TASSE)

    fun categorie(sezione: String): List<CategoriaFiscale> = LISTE.di(sezione)

    /** Il nome di una categoria dal codice; vuoto se il codice non c'è. */
    fun nomeCategoria(sezione: String, categoria: String): String = categorie(sezione).firstOrNull { it.id == categoria }?.nome.orEmpty()

    /** Una parte della dichiarazione: quelle libere hanno stato, note e documenti; le altre le calcola Wisper. */
    data class Parte(val id: String, val nome: String, val libera: Boolean)

    /** Le nove parti della dichiarazione, nell'ordine in cui si vedono. */
    val PARTI = listOf(
        Parte("sintesi", "Sintesi", false),
        Parte("generali", "Dati generali", true),
        Parte("altri_dati", "Altri dati", true),
        Parte("altri_redditi", "Altri redditi", true),
        Parte("immobili", "Immobili", true),
        Parte("entrate", "Sintesi entrate", false),
        Parte("spese", "Spese personali", false),
        Parte("f24", "Sintesi F24", false),
        Parte("crediti", "Crediti imposta", true),
    )

    fun nomeParte(id: String): String = PARTI.firstOrNull { it.id == id }?.nome.orEmpty()

    /** Lo stato di una parte libera: il valore per il server e la parola. */
    val STATI_PARTE = listOf("" to "Da fare", "fatto" to "Fatto", "non_serve" to "Non mi riguarda")

    /** La descrizione proposta quando resta vuota: "categoria · tipologia · anno" (solo i pezzi che ci sono). */
    fun descrizioneProposta(sezione: String, categoria: String, tipologia: String, anno: Int?): String =
        listOf(nomeCategoria(sezione, categoria), tipologia.trim(), if (anno != null && anno != 0) anno.toString() else "").filter { it.isNotBlank() }.joinToString(" · ")

    /** "Dichiarazione 2027 · redditi 2026": l'anno è quello dei redditi. */
    fun nomeDichiarazione(anno: Int): String = "Dichiarazione ${anno + 1} · redditi $anno"

    /**
     * La dichiarazione che si apre per prima: quella dell'anno scorso finché ha qualcosa e non è consegnata (la si
     * sta preparando), altrimenti quella di quest'anno.
     */
    fun annoDichiarazioneDiBase(oggi: LocalDate, anni: List<AnnoFiscale>): Int {
        val scorso = anni.firstOrNull { it.anno == oggi.year - 1 }
        return if (scorso != null && scorso.voci > 0 && !scorso.consegnata) oggi.year - 1 else oggi.year
    }

    /** Il pulsante giallo della scheda: uno solo, quello che serve adesso, o nessuno. */
    enum class Azione(val codice: String, val testo: String) {
        CONFERMA("conferma", "Conferma"),
        IMPORTO("importo", "Scrivi l'importo"),
        PAGA("paga", "Segna pagata"),
        QUIETANZA("quietanza", "Allega la quietanza"),
        NIENTE("", ""),
    }

    /** Conferma (una proposta) → Scrivi l'importo → Segna pagata → Allega la quietanza → niente. */
    fun azionePrincipale(v: VoceScadenza): Azione = when {
        v.annullato -> Azione.NIENTE
        v.stato == "pagato" -> if (v.quietanza == "attesa") Azione.QUIETANZA else Azione.NIENTE
        v.proposta -> Azione.CONFERMA
        v.importo == null -> Azione.IMPORTO
        else -> Azione.PAGA
    }

    /** "Manca il documento", "Manca la quietanza", "Mancano documento e quietanza". */
    fun fraseMancano(mancano: List<String>): String {
        val l = mancano.map { it.trim().lowercase() }.filter { it.isNotBlank() }
        return when (l.size) {
            0 -> ""
            1 -> "Manca " + (if (l[0] == "quietanza") "la " else "il ") + l[0]
            else -> "Mancano " + l.dropLast(1).joinToString(", ") + " e " + l.last()
        }
    }

    // -------------------------------------------------- l'elenco

    /** I filtri dell'elenco: "Da fare" non guarda l'anno, "Tutte" sì; le proposte solo in Pagamenti e tasse. */
    enum class Filtro(val segmento: String, val nome: String) {
        DA_FARE("aperte", "Da fare"),
        TUTTE("tutte", "Tutte"),
        PROPOSTE("proposte", "Proposte di Wisper"),
    }

    /** Le pillole in cima: Da fare, Tutte e, quando ce ne sono (o se è il filtro in cui si è), le proposte col numero. */
    fun pillole(sezione: String, proposte: Int, scelto: Filtro): List<Pair<Filtro, String>> = buildList {
        add(Filtro.DA_FARE to Filtro.DA_FARE.nome)
        add(Filtro.TUTTE to Filtro.TUTTE.nome)
        if (sezione == TASSE && (proposte > 0 || scelto == Filtro.PROPOSTE)) add(Filtro.PROPOSTE to if (proposte > 0) "${Filtro.PROPOSTE.nome} · $proposte" else Filtro.PROPOSTE.nome)
    }

    /** L'anno come lo vuole il server: un numero, o "tutti". Conta solo in "Tutte". */
    const val TUTTI_GLI_ANNI = "tutti"

    fun nomeAnno(anno: String): String = if (anno == TUTTI_GLI_ANNI) "Tutti gli anni" else "Anno $anno"

    /** Il titolo sopra l'elenco, col totale a destra. */
    fun titoloGruppo(filtro: Filtro, anno: String): String = when (filtro) {
        Filtro.DA_FARE -> "Da fare"
        Filtro.PROPOSTE -> "Proposte di Wisper"
        Filtro.TUTTE -> if (anno == TUTTI_GLI_ANNI) "Tutti gli anni" else "Anno di riferimento $anno"
    }

    /** Il totale a destra del titolo: quello che resta in "Da fare" e nelle proposte, l'importo intero in "Tutte". */
    fun totaleGruppo(filtro: Filtro, t: TotaliVoci): Double = if (filtro == Filtro.TUTTE) t.importo else t.daPagare

    fun vuoto(filtro: Filtro, cercato: String): String = when {
        cercato.isNotBlank() -> "Niente con «$cercato»."
        filtro == Filtro.DA_FARE -> "Niente da fare."
        filtro == Filtro.PROPOSTE -> "Nessuna proposta."
        else -> "Niente qui."
    }

    fun nuova(sezione: String): String = if (sezione == TASSE) "Nuovo pagamento" else "Nuova spesa"
    fun titoloScheda(sezione: String): String = if (sezione == TASSE) "Pagamento" else "Spesa"

    /** Sotto il titolo della riga: "16/11 · Liquidazione IVA · III trimestre" (la data del documento, o la scadenza). */
    fun sottoRiga(v: VoceScadenza, oggi: LocalDate): String =
        listOf(RegoleScadenze.scadenzaBreve(v.dataDocumento.ifBlank { v.scadenza }, oggi), v.categoriaNome, v.tipologia).filter { it.isNotBlank() }.joinToString(" · ")

    /** La pillola dei soldi: "Pagato il 30/11" quando si sa il giorno, altrimenti la parola di sempre. */
    fun segnaleSoldi(v: VoceScadenza): Segnale =
        if (v.stato == "pagato" && v.dataPagamento.isNotBlank()) Segnale("Pagato il " + dataBreve(v.dataPagamento), ColoreStato.VERDE) else RegoleScadenze.segnaleSoldi(v)

    /** La pillola dei documenti: solo se manca qualcosa. */
    fun segnaleDocumenti(v: VoceScadenza): Segnale? =
        if (v.documentiMancanti.isEmpty() || v.annullato) null else Segnale(v.statoDocumentiVisto.ifBlank { fraseMancano(v.documentiMancanti) }, ColoreStato.ROSSO)

    // -------------------------------------------------- la scheda e il modulo

    /** L'anno di riferimento già scritto: quello della data del documento. */
    fun annoDiBase(dataDocumento: LocalDate?, oggi: LocalDate): Int = (dataDocumento ?: oggi).year

    fun leggiAnno(testo: String): Int? = testo.trim().toIntOrNull()?.takeIf { it in 2000..2100 }

    /** "Ricordami la quietanza fra 5 giorni": già spuntata per pagamenti e tasse, non per le spese personali. */
    fun ricordaQuietanzaDiBase(sezione: String): Boolean = sezione == TASSE

    const val QUIETANZA_FRA_GIORNI = 5

    /** In testa alla scheda: "Scadenza 16/11/2026 · anno di riferimento 2026". */
    fun rigaTestata(v: VoceScadenza): String =
        listOf("Scadenza " + dataIt(v.scadenza), v.annoRiferimento?.let { "anno di riferimento $it" }.orEmpty(), v.ripete).filter { it.isNotBlank() }.joinToString(" · ")

    /** La riga che porta alla dichiarazione in cui la voce entra. */
    fun entraNella(anno: Int): String = "Entra nella dichiarazione dei redditi $anno"

    /** Una voce si toglie solo se non è segnata pagata. */
    fun puoTogliere(v: VoceScadenza): Boolean = !v.annullato && v.pagato == 0.0

    // -------------------------------------------------- la dichiarazione

    /** La pillola della scheda in cima: In raccolta, o Consegnata il… */
    fun segnaleDichiarazione(d: DichiarazioneAnno): Segnale =
        if (d.consegnata) Segnale("Consegnata" + (if (d.consegnataIl.isNotBlank()) " il " + dataIt(d.consegnataIl) else ""), ColoreStato.VERDE) else Segnale("In raccolta", ColoreStato.BLU)

    /** "Redditi 2026": la scelta dell'anno. */
    fun nomeRedditi(anno: Int): String = "Redditi $anno"

    /** Cosa manca, nella Sintesi: una riga per cosa, solo quelle che ci sono. */
    fun cosaManca(s: SintesiDichiarazione): List<String> = listOfNotNull(
        if (s.daPagare > 0) (if (s.daPagare == 1) "1 voce ancora da pagare" else "${s.daPagare} voci ancora da pagare") else null,
        if (s.mancaDocumento > 0) (if (s.mancaDocumento == 1) "Manca 1 documento" else "Mancano ${s.mancaDocumento} documenti") else null,
        if (s.mancaQuietanza > 0) (if (s.mancaQuietanza == 1) "Manca 1 quietanza" else "Mancano ${s.mancaQuietanza} quietanze") else null,
    )

    /**
     * Documento e quietanza di una voce dentro la dichiarazione: "Documento: c'è · quietanza: manca". Di una voce
     * non ancora pagata si dice solo il documento: la quietanza arriva dopo, e che non è pagata lo dice già la pillola.
     */
    fun documentiVoce(v: VoceBreve): String {
        val documento = "Documento: " + if (v.documentiMancanti.any { it.equals("Documento", ignoreCase = true) }) "manca" else "c'è"
        val quietanza = when {
            v.quietanza == "arrivata" -> "c'è"
            v.stato != "pagato" -> return documento
            v.documentiMancanti.any { it.equals("Quietanza", ignoreCase = true) } -> "manca"
            else -> "non serve"
        }
        return "$documento · quietanza: $quietanza"
    }

    /** In una riga della dichiarazione manca qualcosa (si scrive in rosso). */
    fun mancaQualcosa(v: VoceBreve): Boolean = v.documentiMancanti.isNotEmpty()

    /** Sotto il titolo di una voce della dichiarazione: la data (documento o scadenza) e la tipologia. */
    fun sottoVoce(v: VoceBreve): String = listOf(dataIt(v.dataDocumento.ifBlank { v.scadenza }), v.tipologia).filter { it.isNotBlank() }.joinToString(" · ")

    /** La pillola dei soldi di una voce della dichiarazione. */
    fun segnaleSoldi(v: VoceBreve): Segnale {
        val parola = when {
            v.stato == "pagato" && v.dataPagamento.isNotBlank() -> "Pagato il " + dataBreve(v.dataPagamento)
            v.proposta && v.stato != "pagato" -> "Proposta"
            else -> v.statoVisto
        }
        return Segnale(parola, if (parola.startsWith("Pagato il")) ColoreStato.VERDE else RegoleScadenze.coloreSoldi(parola))
    }

    /**
     * Un dato dello studio senza pezzi ripetuti di seguito: se l'indirizzo delle Impostazioni ha già CAP e comune, il
     * server li aggiunge un'altra volta ("Via Esempio 1, 00000 Paese (XX), 00000 Paese (XX)").
     */
    fun senzaDoppioni(valore: String): String {
        val pezzi = valore.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        return pezzi.filterIndexed { i, p -> i == 0 || !p.equals(pezzi[i - 1], ignoreCase = true) }.joinToString(", ")
    }

    /** L'id del file caricato per una parte della dichiarazione: lo stesso file riprovato non si allega due volte. */
    fun idFileParte(anno: Int, parte: String, adesso: Long): String = "dich-$anno-$parte-$adesso"

    /** Il nome del file ZIP: "Dichiarazione 2027 - redditi 2026.zip". */
    fun nomeZip(anno: Int): String = RegoleScadenze.nomeZip(nomeDichiarazione(anno).replace("·", "-"))
}
