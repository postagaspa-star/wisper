package eu.stgm.wisper.rapportino

import org.json.JSONArray
import org.json.JSONObject
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.Normalizer
import java.util.Locale

/*
 * Le righe del lavoro del rapportino (1.8.0, docs/gestionale/invoice.md §1).
 *
 * Andrea, con la foto delle "Righe dettaglio" di FlexInvoice: dopo cliente, commessa, progetto e il Lavoro svolto, le
 * righe "basate sui Servizi e Prodotti già esistenti"; e nelle righe va "Tutto ciò che ha un prezzo": le ore, i km e le
 * indennità sono righe (Codice, Prodotto o servizio, Q.tà, Um, Unitario, Sconto %, Tot. IE, Aliquota %, Tot. IC,
 * Attività).
 *
 * Le colonne di sempre del lavoro (ore, km, compenso, rimborso, totale) si rifanno dalle righe ([Righe.colonne]): il genere
 * di una riga (ore, extra, viaggio, km, altro) dice in quale colonna va. Le regole sono quelle di server/src/righe.js e di
 * pc/ui/regole-righe.js, coi casi condivisi di server/prove/casi-righe.json (RigheTest).
 */

/**
 * Una riga del lavoro (invoice.md §1.1). [quantita] null = da scrivere (le righe proposte arrivano così: senza quantità
 * non si salvano). [prezzo] null = non scritto, o non visto (chi non ha il permesso dei soldi: il server tiene il suo).
 */
data class RigaLavoro(
    /** Stabile dentro il lavoro: "r1", "r2"... (le dà chi crea la riga). */
    val id: String = "",
    /** Il servizio in Prodotti e servizi; vuoto per una riga scritta a mano (Nuova riga). */
    val idServizio: String = "",
    val codice: String = "",
    /** Prodotto o servizio. */
    val nome: String = "",
    val quantita: Double? = null,
    val unita: String = "Nr",
    /** Unitario, IVA esclusa. */
    val prezzo: Double? = null,
    /** Sconto %, da 0 a 100. */
    val sconto: Double = 0.0,
    /** Aliquota IVA %, da 0 a 100 (22 se manca). */
    val aliquota: Double = 22.0,
    /** Il codice ATECO della riga; vuoto = quello di base dello studio (lo mette il server). */
    val attivita: String = "",
    /** Tot. IE e Tot. IC come li ha calcolati il server, se li ha mandati. */
    val importoServer: Double? = null,
    val conIvaServer: Double? = null,
) {
    val genere: String get() = Righe.genere(unita, nome)

    /** Tot. IE, rifatto qui come il server (anche prima che risponda). */
    val importo: Double get() = Righe.importo(this)

    /** Tot. IC. */
    val conIva: Double get() = Righe.conIva(this)

    /** La quantità c'è (e non è zero): la riga si salva. */
    val conQuantita: Boolean get() = (quantita ?: 0.0) != 0.0

    /** "ASS-H · Assistenza tecnica oraria", o il solo nome, o "Riga nuova". */
    val titolo: String get() = listOf(codice, nome).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "Riga nuova" }

    /**
     * "2 Ore × 45,00 €", "2 Ore × 45,00 € − 10%"; senza i soldi "2 Ore". Senza quantità: "Quantità da scrivere" (col
     * prezzo, se c'è: "Quantità da scrivere × 45,00 €").
     */
    fun dettaglio(conPrezzi: Boolean): String {
        val q = quantita?.let { (Righe.scrivi(it) + " " + unita).trim() } ?: "Quantità da scrivere"
        if (!conPrezzi) return q
        val p = prezzo?.let { " × " + Righe.euroUnitario(it) } ?: if (quantita == null) "" else " × prezzo da scrivere"
        val s = if (sconto != 0.0) " − " + Righe.scrivi(sconto) + "%" else ""
        return q + p + s
    }

    /** Quello che parte con salvaRapportino (invoice.md §7). L'attività vuota non si manda: la mette il server. */
    fun perServer(): JSONObject = JSONObject()
        .put("id", id)
        .put("idServizio", idServizio.takeIf { it.isNotBlank() }?.let { PonteServer.idJson(it) } ?: JSONObject.NULL)
        .put("codice", codice.trim())
        .put("nome", nome.trim())
        .put("quantita", quantita ?: JSONObject.NULL)
        .put("unita", unita.trim())
        .put("prezzo", prezzo ?: JSONObject.NULL)
        .put("sconto", sconto)
        .put("aliquota", aliquota)
        .apply { if (attivita.isNotBlank()) put("attivita", attivita.trim()) }

    /** Per le copie sul telefono e per i PDF: come sopra, più genere, Tot. IE e Tot. IC. */
    fun aJson(): JSONObject = perServer().put("attivita", attivita).put("genere", genere)
        .put("importo", importoServer ?: importo).put("conIva", conIvaServer ?: conIva)

    /** Senza quello che aggiunge il server: per capire se una riga è cambiata. */
    fun senzaServer(): RigaLavoro = copy(importoServer = null, conIvaServer = null)

    companion object {
        fun daJson(o: JSONObject) = RigaLavoro(
            id = o.testo("id"),
            idServizio = o.primoTesto("idServizio", "id_servizio"),
            codice = o.testo("codice"),
            nome = o.primoTesto("nome", "descrizione"),
            quantita = o.numero("quantita"),
            unita = if (o.has("unita")) o.testo("unita") else "Nr",
            prezzo = o.numero("prezzo"),
            sconto = o.numero("sconto") ?: 0.0,
            aliquota = o.numero("aliquota") ?: 22.0,
            attivita = o.testo("attivita"),
            importoServer = o.numero("importo"),
            conIvaServer = o.numero("conIva"),
        )

        fun lista(a: JSONArray?): List<RigaLavoro> = a.oggetti().map(::daJson)
    }
}

/** Le colonne di sempre del lavoro, rifatte dalle righe (invoice.md §1.3). */
data class ColonneRighe(
    val oreLavoro: Double,
    val oreExtra: Double,
    val oreViaggio: Double,
    val km: Double,
    val compensoOre: Double,
    val rimborsoKm: Double,
    val importoAltre: Double,
    val tariffa: Double,
    val euroKm: Double?,
    val oreTotali: Double,
    val totaleRighe: Double,
    val totaleConIva: Double,
)

object Righe {
    const val ORE = "ore"
    const val EXTRA = "extra"
    const val VIAGGIO = "viaggio"
    const val KM = "km"
    const val ALTRO = "altro"
    private val DELLE_ORE = setOf(ORE, EXTRA, VIAGGIO)

    /** Le unità di Prodotti e servizi (Nr, Ore, Pz, Km, Giorni, A corpo). */
    val UNITA: List<String> get() = Servizi.UNITA

    /** Le aliquote IVA che si scelgono con un tocco. */
    val ALIQUOTE: List<Double> get() = Servizi.ALIQUOTE

    /** Come Math.round di JavaScript: il mezzo va verso l'alto. */
    fun centesimi(n: Double): Double = Math.floor(n * 100 + 0.5) / 100.0
    fun quattro(n: Double): Double = Math.floor(n * 10000 + 0.5) / 10000.0

    /** Maiuscolo, senza accenti, solo lettere e cifre (piatto() di server/src/righe.js). */
    fun piatto(s: String?): String =
        Normalizer.normalize(s.orEmpty().trim(), Normalizer.Form.NFD).replace(Regex("[̀-ͯ]"), "")
            .uppercase(Locale.ROOT).replace(Regex("[^A-Z0-9]+"), " ").trim()

    private val NOME_KM = Regex("""CHILOMETR|KILOMETR|\bKM\b""")
    private val NOME_EXTRA = Regex("""\bEXTRA\b|STRAORDINAR""")

    /**
     * Il genere di una riga (§1.2): unità Ore -> extra (nome con "extra" o "straordinar"), viaggio (nome con "viaggio")
     * o ore; unità Km, o Nr / Pz / niente con un nome da km -> km; il resto -> altro.
     */
    fun genere(unita: String?, nome: String?): String {
        val u = piatto(unita)
        val n = piatto(nome)
        if (u == "ORE" || u == "ORA" || u == "H") {
            if (NOME_EXTRA.containsMatchIn(n)) return EXTRA
            if (n.contains("VIAGGIO")) return VIAGGIO
            return ORE
        }
        if (u == "KM") return KM
        if ((u == "NR" || u == "N" || u == "NUM" || u == "PZ" || u.isEmpty()) && NOME_KM.containsMatchIn(n)) return KM
        return ALTRO
    }

    /** La riga come la usa il server per i conti (completa() di righe.js): numeri a 4 decimali, aliquota 22 se manca. */
    private data class Numeri4(val quantita: Double, val prezzo: Double, val sconto: Double, val aliquota: Double)

    private fun numeri(quantita: Double?, prezzo: Double?, sconto: Double?, aliquota: Double?) =
        Numeri4(quattro(quantita ?: 0.0), quattro(prezzo ?: 0.0), quattro(sconto ?: 0.0), if (aliquota == null) 22.0 else quattro(aliquota))

    /** Tot. IE = centesimi(quantità × prezzo × (1 − sconto/100)). */
    fun importo(quantita: Double?, prezzo: Double?, sconto: Double?): Double {
        val x = numeri(quantita, prezzo, sconto, null)
        return centesimi(x.quantita * x.prezzo * (1 - x.sconto / 100))
    }

    /** Tot. IC = centesimi(Tot. IE × (1 + aliquota/100)); aliquota null = 22. */
    fun conIva(quantita: Double?, prezzo: Double?, sconto: Double?, aliquota: Double?): Double {
        val a = if (aliquota == null) 22.0 else quattro(aliquota)
        return centesimi(importo(quantita, prezzo, sconto) * (1 + a / 100))
    }

    fun importo(r: RigaLavoro): Double = importo(r.quantita, r.prezzo, r.sconto)
    fun conIva(r: RigaLavoro): Double = conIva(r.quantita, r.prezzo, r.sconto, r.aliquota)

    /**
     * Le colonne di sempre dalle righe (§1.3). [tariffaPrima]: quella che il lavoro aveva (resta se non ci sono ore).
     */
    fun colonne(righe: List<RigaLavoro>?, tariffaPrima: Double?): ColonneRighe {
        val l = righe.orEmpty()
        fun somma(generi: Set<String>, campo: (RigaLavoro) -> Double): Double {
            var t = 0.0
            for (r in l) if (r.genere in generi) t += campo(r)
            return t
        }
        fun ore(g: String) = centesimi(somma(setOf(g)) { quattro(it.quantita ?: 0.0) })
        val oreRiga = l.firstOrNull { it.genere == ORE } ?: l.firstOrNull { it.genere == EXTRA } ?: l.firstOrNull { it.genere == VIAGGIO }
        val primaKm = l.firstOrNull { it.genere == KM }
        val oreLavoro = ore(ORE)
        val oreExtra = ore(EXTRA)
        val oreViaggio = ore(VIAGGIO)
        val compenso = centesimi(somma(DELLE_ORE) { it.importo })
        val rimborso = centesimi(somma(setOf(KM)) { it.importo })
        val altre = centesimi(somma(setOf(ALTRO)) { it.importo })
        var conIva = 0.0
        for (r in l) conIva += r.conIva
        return ColonneRighe(
            oreLavoro = oreLavoro, oreExtra = oreExtra, oreViaggio = oreViaggio, km = ore(KM),
            compensoOre = compenso, rimborsoKm = rimborso, importoAltre = altre,
            tariffa = if (oreRiga != null) quattro(oreRiga.prezzo ?: 0.0) else (tariffaPrima ?: 0.0),
            euroKm = primaKm?.let { quattro(it.prezzo ?: 0.0) },
            oreTotali = centesimi(oreLavoro + oreExtra + oreViaggio),
            totaleRighe = centesimi(compenso + rimborso + altre),
            totaleConIva = centesimi(conIva),
        )
    }

    /** Il prezzo imposto a una riga dalle regole del cliente (§1.4): solo per i clienti a tariffa fissa (Elettrodinamica). */
    fun prezzoImposto(genere: String, regole: Regole?): Double? {
        val t = regole?.tariffaFissa ?: return null
        return when (genere) {
            ORE -> t
            EXTRA -> quattro(t * (1 + regole.maggExtra / 100))
            VIAGGIO -> if (regole.pagaViaggio) t else 0.0
            KM -> if (regole.kmRimborsati) regole.euroKm else 0.0
            else -> null
        }
    }

    /** Le righe coi prezzi imposti dalle regole (nessuno per i clienti a tariffa libera). */
    fun conImposti(righe: List<RigaLavoro>, regole: Regole?): List<RigaLavoro> =
        if (regole?.tariffaFissa == null) righe
        else righe.map { r -> prezzoImposto(r.genere, regole)?.let { p -> if (p == r.prezzo && r.sconto == 0.0) r else r.copy(prezzo = p, sconto = 0.0) } ?: r }

    /** Il conto di un lavoro con le righe: le colonne e il totale con le spese, come salvaLavoro del server. */
    fun conto(righe: List<RigaLavoro>, spese: Double, regole: Regole, tariffaPrima: Double?): Conto {
        val col = colonne(conImposti(righe, regole), tariffaPrima)
        return Conto(
            oreTotali = col.oreTotali,
            tariffa = col.tariffa,
            compensoOre = col.compensoOre,
            rimborsoKm = col.rimborsoKm,
            totale = centesimi(col.totaleRighe + centesimi(spese)),
            euroKm = col.euroKm ?: regole.euroKm,
            pagaViaggio = regole.pagaViaggio,
            kmRimborsati = regole.kmRimborsati,
            maggExtra = regole.maggExtra,
            indennita = col.importoAltre,
        )
    }

    /**
     * Le righe "altro" nella forma delle indennità della 1.4.0 (per i PDF di sempre: sotto il lavoro, "codice · nome ·
     * quantità unità"), come comeIndennita() del server.
     */
    fun comeIndennita(righe: List<RigaLavoro>?): List<Indennita> = righe.orEmpty().filter { it.genere == ALTRO && it.conQuantita }.map { r ->
        Indennita(
            idServizio = r.idServizio, codice = r.codice, descrizione = r.nome, quantita = quattro(r.quantita ?: 0.0), unita = r.unita,
            prezzo = r.prezzo?.let { p -> if (r.sconto != 0.0) quattro(p * (1 - r.sconto / 100)) else quattro(p) },
            aliquotaIva = r.aliquota, importoServer = r.importo,
        )
    }

    /** Le righe "altro" sono tutte indennità? (Nel conto "Indennità"; con altre righe "Altre righe", §1.7.) */
    fun soloIndennita(righe: List<RigaLavoro>?): Boolean =
        righe.orEmpty().filter { it.genere == ALTRO && it.conQuantita }.all { Servizi.normalizza(it.nome).trimStart().startsWith("indennita") }

    /** Il primo id libero ("r1", "r2"...) per una riga nuova. */
    fun idNuovo(righe: List<RigaLavoro>): String {
        val usati = righe.map { it.id }.toSet()
        var k = 1
        while ("r$k" in usati) k++
        return "r$k"
    }

    /**
     * Le righe di un lavoro di prima, senza righe (una copia sul telefono della 1.7.0): dalle ore, dalla tariffa, dai km
     * e dalle indennità, con le regole congelate nel lavoro (o quelle di oggi). Come daCampi() del server, senza servizio.
     * [conPrezzi] falso: i prezzi non si sanno (il server tiene i suoi, riga per riga).
     */
    fun daCampi(r: Rapportino, regole: Regole, conPrezzi: Boolean): List<RigaLavoro> {
        val k = r.conto
        val pagaViaggio = k?.pagaViaggio ?: regole.pagaViaggio
        val kmRimborsati = k?.kmRimborsati ?: regole.kmRimborsati
        val euroKm = k?.euroKm ?: regole.euroKm
        val magg = k?.maggExtra ?: regole.maggExtra
        val t = regole.tariffaFissa ?: k?.tariffa ?: r.tariffa ?: 0.0
        val out = mutableListOf<RigaLavoro>()
        fun metti(nome: String, unita: String, quantita: Double, prezzo: Double) {
            if (quantita <= 0.0) return
            out.add(RigaLavoro(id = "r" + (out.size + 1), nome = nome, quantita = quantita, unita = unita, prezzo = if (conPrezzi) prezzo else null))
        }
        metti("Ore di lavoro", "Ore", r.oreLavoro, t)
        metti("Ore di viaggio", "Ore", r.oreViaggio, if (pagaViaggio) t else 0.0)
        metti("Ore extra", "Ore", r.oreExtra, quattro(t * (1 + magg / 100)))
        metti("Rimborso chilometrico", "Km", r.km, if (kmRimborsati) euroKm else 0.0)
        r.indennita.orEmpty().forEach { i ->
            val q = i.quantita ?: 1.0
            if (q > 0) out.add(RigaLavoro(
                id = "r" + (out.size + 1), idServizio = i.idServizio, codice = i.codice, nome = i.descrizione, quantita = q,
                unita = i.unita.ifBlank { "Nr" }, prezzo = if (conPrezzi) i.prezzo else null, aliquota = i.aliquotaIva,
            ))
        }
        return out
    }

    /**
     * Le righe proposte a un lavoro nuovo quando si sceglie il cliente (§1.5): le righe solite del cliente (dalle
     * anagrafiche, anche senza rete), con la quantità vuota; se non ce ne sono, una riga di ore e, se i km si rimborsano,
     * una di km. Poi i ritocchi: il prezzo delle ore con la tariffa proposta (fissa per Elettrodinamica), i prezzi imposti.
     */
    fun proposte(cliente: Cliente?, regole: Regole, tariffa: Double?, attivitaBase: String): List<RigaLavoro> {
        val solite = cliente?.righeSolite.orEmpty()
        val base = solite.ifEmpty {
            listOfNotNull(
                RigaLavoro(nome = "Ore di lavoro", unita = "Ore", prezzo = tariffa),
                if (regole.kmRimborsati) RigaLavoro(nome = "Rimborso chilometrico", unita = "Km", prezzo = regole.euroKm) else null,
            )
        }
        val out = mutableListOf<RigaLavoro>()
        for (r0 in base) {
            var r = r0.copy(id = "r" + (out.size + 1), quantita = null, importoServer = null, conIvaServer = null)
            if (r.attivita.isBlank() && attivitaBase.isNotBlank()) r = r.copy(attivita = attivitaBase)
            if (r.genere == ORE && tariffa != null) r = r.copy(prezzo = tariffa)
            prezzoImposto(r.genere, regole)?.let { p -> r = r.copy(prezzo = p, sconto = 0.0) }
            out.add(r)
        }
        return out
    }

    /**
     * 03/12/2026 (Andrea: "prima di tutto ci devono già essere tre righe pronte"): un lavoro che si può cambiare mostra
     * sempre almeno tre righe. Le righe che ha (anche quelle proposte, senza quantità) riempiono le prime, poi righe
     * vuote fino a tre. Le righe vuote non sono nel lavoro: si vedono e basta, e una toccata si apre come una riga nuova.
     */
    const val RIGHE_PRONTE = 3

    /** Quante righe vuote mostrare sotto quelle del lavoro: fino a [RIGHE_PRONTE] in tutto. */
    fun vuoteDaMostrare(righe: List<RigaLavoro>?): Int = (RIGHE_PRONTE - righe.orEmpty().size).coerceAtLeast(0)

    /**
     * Una riga lasciata vuota: senza codice, senza nome e senza quantità. Non entra nel lavoro, non si salva e non dà
     * errori (03/12/2026, le tre righe pronte).
     */
    fun vuota(r: RigaLavoro): Boolean = r.codice.isBlank() && r.nome.isBlank() && r.quantita == null

    private val SPAZI = Regex("\\s+")

    /** Il codice com'è per confrontarlo: senza spazi (nemmeno in mezzo) e in maiuscolo (" ass h " = "ASSH"). */
    fun chiaveCodice(codice: String?): String = codice.orEmpty().replace(SPAZI, "").uppercase(Locale.ROOT)

    /**
     * 03/12/2026 (Andrea: "il tasto Inserisci Articolo non deve esistere"): il servizio di una riga si sceglie dalla riga.
     * Se nel Codice si scrive il codice di un servizio attivo di Prodotti e servizi (senza badare a maiuscole e spazi), la
     * riga prende quel servizio: il primo attivo con quel codice, nell'ordine del listino. Codice vuoto o nessun servizio:
     * null. La stessa regola è in pc/ui/regole-righe.js.
     */
    fun servizioDelCodice(codice: String?, listino: List<VoceListino>): VoceListino? {
        val k = chiaveCodice(codice)
        if (k.isEmpty()) return null
        return listino.firstOrNull { it.attivo && chiaveCodice(it.codice) == k }
    }

    /**
     * La riga dopo aver scritto [codice] nel suo campo: con il codice di un servizio attivo, diverso da quello che la riga
     * ha già, prende quel servizio come dalla scelta in Prodotti e servizi ([conServizio]: codice, nome, unità, prezzo e
     * IVA; la quantità resta); altrimenti cambia solo il codice, come scritto.
     */
    fun conCodice(r: RigaLavoro, codice: String, listino: List<VoceListino>, regole: Regole?): RigaLavoro {
        val v = servizioDelCodice(codice, listino) ?: return r.copy(codice = codice)
        if (r.idServizio.isNotBlank() && v.id == r.idServizio) return r.copy(codice = codice)
        return conServizio(r, v, regole)
    }

    /** Una riga nuova da un servizio scelto in Prodotti e servizi, quantità 1. */
    fun daServizio(v: VoceListino, id: String, attivitaBase: String, regole: Regole?): RigaLavoro {
        val r = RigaLavoro(
            id = id, idServizio = v.id, codice = v.codice, nome = v.nome, quantita = 1.0, unita = Servizi.unitaDi(v).ifBlank { "Nr" },
            prezzo = v.prezzo, aliquota = v.aliquotaIva, attivita = attivitaBase,
        )
        return prezzoImposto(r.genere, regole)?.let { r.copy(prezzo = it) } ?: r
    }

    /**
     * Il servizio scelto su una riga che c'è già (dalla scelta in Prodotti e servizi, o col suo codice: [conCodice]):
     * codice, nome, unità, prezzo e IVA dal servizio, la quantità resta.
     */
    fun conServizio(r: RigaLavoro, v: VoceListino, regole: Regole?): RigaLavoro {
        val n = r.copy(idServizio = v.id, codice = v.codice, nome = v.nome, unita = Servizi.unitaDi(v).ifBlank { r.unita }, prezzo = v.prezzo ?: r.prezzo, aliquota = v.aliquotaIva)
        return prezzoImposto(n.genere, regole)?.let { n.copy(prezzo = it, sconto = 0.0) } ?: n
    }

    /** I codici ATECO dello studio (impostazione ATTIVITA_ATECO, JSON [{codice, descrizione}]). */
    fun attivitaDa(impostazioni: Map<String, String>): List<AttivitaAteco> {
        val v = impostazioni["ATTIVITA_ATECO"].orEmpty().trim()
        if (!v.startsWith("[")) return emptyList()
        return runCatching { JSONArray(v).oggetti().map { AttivitaAteco(it.testo("codice"), it.testo("descrizione")) }.filter { it.codice.isNotBlank() } }
            .getOrDefault(emptyList())
    }

    /** 6.5 -> "6,5", 0.4321 -> "0,4321" (fino a 4 decimali, per quantità e prezzi delle righe). */
    fun scrivi(n: Double?): String = if (n == null) "" else DecimalFormat("0.####", DecimalFormatSymbols(Locale.ITALY)).format(n)

    /** "45,00 €", "0,4321 €": il prezzo unitario coi decimali che ha (almeno 2). */
    fun euroUnitario(n: Double): String =
        DecimalFormat("#,##0.00##", DecimalFormatSymbols(Locale.ITALY)).format(n) + " €"
}

/** Un'attività dello studio (codice ATECO), invoice.md §6. */
data class AttivitaAteco(val codice: String, val descrizione: String = "") {
    fun aJson(): JSONObject = JSONObject().put("codice", codice.trim()).put("descrizione", descrizione.trim())
}
