package eu.stgm.wisper.rapportino

import org.json.JSONObject
import java.time.LocalDate
import java.util.UUID

/*
 * I progetti (03/11/2026, chiesti da Manuel; accordo docs/gestionale/progetti.md): cliente -> commessa -> progetto ->
 * rapportino. Ogni progetto ha un codice (a mano le prime volte, poi proposto da Wisper con la regola trovata nei primi:
 * [CodiciProgetto], la stessa di server/src/codici-progetto.js), a chi e' intestato (facoltativo ma sempre visibile) e
 * una descrizione. Il cliente del progetto e' quello della sua commessa.
 *
 * Sul telefono i progetti arrivano con le anagrafiche (servono senza rete, per il rapportino); quelli nati in un
 * rapportino senza rete viaggiano dentro il rapportino ([ProgettoNuovo]) finche' il server non li crea.
 */

/** Un progetto come lo manda il server (progetti.md §2). */
data class Progetto(
    /** L'id del server (un numero, come testo). Vuoto per un progetto nato sul telefono e non ancora arrivato. */
    val id: String,
    /** Quello del telefono che l'ha creato dentro un rapportino ("P-..."): il server non ne fa un secondo. */
    val idLocale: String = "",
    val idCommessa: String,
    val idCliente: String = "",
    val codice: String,
    val intestatoA: String = "",
    val descrizione: String = "",
    /** 12/11/2026 (km.md): dove si lavora (di solito la sede di chi e' Intestato a). */
    val dove: String = "",
    /** I km dallo studio, andata e ritorno, calcolati dal server dal [dove]; null = non si sanno. */
    val kmStudio: Double? = null,
    /** "APERTO" o "CHIUSO". */
    val stato: String = APERTO,
    val codiceAutomatico: Boolean = false,
    val creato: String = "",
    val modificato: String = "",
    val rapportini: Int = 0,
    val ore: Double = 0.0,
    val ultimoRapportino: String = "",
) {
    val aperto: Boolean get() = !stato.equals(CHIUSO, ignoreCase = true)

    /** Nato sul telefono, ancora in coda dentro un rapportino. */
    val inAttesa: Boolean get() = id.isBlank()

    /** "ED-003 · Quadro QE1": come si mostra nei rapportini e nelle scelte. */
    val etichetta: String get() = etichetta(codice, descrizione)

    /** "Aperto" o "Chiuso". */
    val parolaStato: String get() = if (aperto) "Aperto" else "Chiuso"

    /** Per la regola del codice. */
    fun perCodice(): CodiciProgetto.PerCodice = CodiciProgetto.PerCodice(id.toLongOrNull() ?: 0L, codice, idCommessa, idCliente, creato)

    fun aJson(): JSONObject = JSONObject()
        .put("id", PonteServer.idJson(id)).put("idLocale", idLocale).put("idCommessa", idCommessa).put("idCliente", idCliente)
        .put("codice", codice).put("intestatoA", intestatoA).put("descrizione", descrizione).put("stato", stato)
        .put("codiceAutomatico", codiceAutomatico).put("creato", creato).put("modificato", modificato)
        .put("rapportini", rapportini).put("ore", ore).put("ultimoRapportino", ultimoRapportino)
        .put("dove", dove).apply { if (kmStudio != null) put("kmStudio", kmStudio) }

    companion object {
        const val APERTO = "APERTO"
        const val CHIUSO = "CHIUSO"

        fun etichetta(codice: String, descrizione: String): String =
            listOf(codice.trim(), descrizione.trim()).filter { it.isNotBlank() }.joinToString(" · ")

        fun daJson(o: JSONObject) = Progetto(
            id = o.testo("id"),
            idLocale = o.testo("idLocale"),
            idCommessa = o.testo("idCommessa"),
            idCliente = o.testo("idCliente"),
            codice = o.testo("codice"),
            intestatoA = o.testo("intestatoA"),
            descrizione = o.testo("descrizione"),
            dove = o.testo("dove"),
            kmStudio = o.numero("kmStudio"),
            stato = o.testo("stato").uppercase().ifBlank { APERTO },
            codiceAutomatico = o.vero("codiceAutomatico"),
            creato = o.testo("creato"),
            modificato = o.testo("modificato"),
            rapportini = o.numero("rapportini")?.toInt() ?: 0,
            ore = o.numero("ore") ?: 0.0,
            ultimoRapportino = o.testo("ultimoRapportino"),
        )
    }
}

/**
 * Un progetto nato sul telefono dentro un rapportino, anche senza rete (progetti.md §2): parte con il rapportino come
 * `progettoNuovo` e il server lo crea sotto la commessa del rapportino. Lo stesso [idLocale] rimandato (o usato da un
 * secondo rapportino) non fa un secondo progetto. [codiceProposto]: il codice l'ha proposto il telefono, quindi se nel
 * frattempo e' stato preso il server usa il successivo libero.
 */
data class ProgettoNuovo(
    val idLocale: String,
    val codice: String,
    val codiceProposto: Boolean,
    val intestatoA: String = "",
    val descrizione: String = "",
    /** 12/11/2026: dove si lavora (km.md). */
    val dove: String = "",
) {
    fun aJson(): JSONObject = JSONObject().put("idLocale", idLocale).put("codice", codice).put("codiceProposto", codiceProposto)
        .put("intestatoA", intestatoA).put("descrizione", descrizione).apply { if (dove.isNotBlank()) put("dove", dove) }

    /** Come un progetto (in attesa) della commessa [idCommessa]: per le scelte e la regola del codice. */
    fun comeProgetto(idCommessa: String, idCliente: String, creato: String): Progetto =
        Progetto(id = "", idLocale = idLocale, idCommessa = idCommessa, idCliente = idCliente, codice = codice, intestatoA = intestatoA,
            descrizione = descrizione, dove = dove, creato = creato)

    companion object {
        fun nuovoIdLocale(): String = "P-" + UUID.randomUUID().toString().replace("-", "").take(16)

        fun daJson(o: JSONObject?): ProgettoNuovo? {
            if (o == null) return null
            val idLocale = o.testo("idLocale")
            if (idLocale.isBlank() && o.testo("codice").isBlank() && o.testo("descrizione").isBlank()) return null
            return ProgettoNuovo(idLocale, o.testo("codice"), o.vero("codiceProposto"), o.testo("intestatoA"), o.testo("descrizione"), o.testo("dove"))
        }

        fun da(p: Progetto, codiceProposto: Boolean): ProgettoNuovo = ProgettoNuovo(p.idLocale, p.codice, codiceProposto, p.intestatoA, p.descrizione, p.dove)
    }
}

/**
 * 08/12/2026 (rapportino-lavori.md §10, Andrea: "con la possibilità anche di crearne una nuova sul momento (come con
 * commesse e progetti)"): una prestazione nata sul telefono dentro un lavoro, anche senza rete. Parte col rapportino come
 * `prestazioneNuova` e il server la crea sotto la commessa del lavoro (anche una commessa che nasce col rapportino); con
 * lo stesso [idLocale] (la coda che riprova, o un secondo lavoro che l'ha scelta) non ne fa una seconda, e una con lo
 * stesso nome nella commessa la riusa.
 */
data class PrestazioneNuova(
    val idLocale: String,
    val nome: String,
    val descrizione: String = "",
) {
    fun aJson(): JSONObject = JSONObject().put("idLocale", idLocale).put("nome", nome).put("descrizione", descrizione)

    /** Come una prestazione (in attesa) della commessa [idCommessa]: per la scelta degli altri lavori. In fondo all'elenco. */
    fun comePrestazione(idCommessa: String): Prestazione =
        Prestazione(id = "", idCommessa = idCommessa, nome = nome, descrizione = descrizione, ordine = Int.MAX_VALUE, idLocale = idLocale)

    companion object {
        fun nuovoIdLocale(): String = "PR-" + UUID.randomUUID().toString().replace("-", "").take(16)

        fun daJson(o: JSONObject?): PrestazioneNuova? {
            if (o == null) return null
            val idLocale = o.testo("idLocale")
            if (idLocale.isBlank() && o.testo("nome").isBlank()) return null
            return PrestazioneNuova(idLocale, o.testo("nome"), o.testo("descrizione"))
        }

        fun da(p: Prestazione): PrestazioneNuova = PrestazioneNuova(p.idLocale, p.nome, p.descrizione)
    }
}

/**
 * Il codice proposto per un progetto nuovo: la regola di server/src/codici-progetto.js portata riga per riga, con gli
 * stessi casi di prova (server/prove/casi-codici-progetto.json, CodiciProgettoTest). Telefono e server devono proporre
 * lo stesso codice anche senza rete.
 *
 * Wisper guarda gli ultimi tre codici (o gli ultimi due, se i tre non tornano) dei progetti della stessa commessa, poi
 * dello stesso cliente, poi di tutti. Le parti fisse devono essere uguali, un solo numero deve cambiare (il contatore,
 * con gli zeri davanti se li hanno); il codice della commessa dentro il codice e l'anno di nascita del progetto (4 o 2
 * cifre) si riconoscono. Il nuovo e' il piu' alto piu' uno; mai un codice gia' dato a un progetto dello stesso cliente.
 */
object CodiciProgetto {

    /** Quello che serve alla regola di un progetto: {id, codice, idCommessa, idCliente, creato}. */
    data class PerCodice(val id: Long, val codice: String, val idCommessa: String, val idCliente: String, val creato: String)

    /** Il codice proposto e dove si e' trovata la forma: "commessa", "cliente", "tutti" (vuoti se niente). */
    data class Proposta(val codice: String, val da: String)

    private const val COMMESSA = '\u0001'
    private const val CAMPIONI = 3

    private enum class Tipo { COMMESSA, NUMERO, TESTO }

    private data class Pezzo(val tipo: Tipo, val valore: String)

    /** Un posto della forma: testo, commessa, anno4, anno2, fisso, contatore. */
    private data class Posto(val tipo: String, val valore: String = "", val larghezza: Int = 0)

    private class Letto(val n: Long, val anno4: Long?, val anno2: Long?)

    private val PEZZI = Regex("\u0001|[0-9]+|[^0-9\u0001]+")

    private fun ordina(progetti: List<PerCodice>): List<PerCodice> =
        progetti.sortedWith { a, b ->
            val c = a.creato.compareTo(b.creato)
            if (c != 0) c else a.id.compareTo(b.id)
        }

    private fun annoDi(p: PerCodice, annoDiOggi: Int): Int {
        val n = p.creato.take(4).toIntOrNull() ?: 0
        return if (n in 1900..2999) n else annoDiOggi
    }

    /** Il codice della commessa conta solo se lungo almeno 3. */
    private fun pezzi(codice: String, codiceCommessa: String): List<Pezzo> {
        var s = codice.trim()
        val k = codiceCommessa.trim()
        if (k.length >= 3) {
            val i = s.uppercase().indexOf(k.uppercase())
            if (i >= 0) s = s.substring(0, i) + COMMESSA + s.substring(i + k.length)
        }
        return PEZZI.findAll(s).map { m ->
            val v = m.value
            Pezzo(if (v == COMMESSA.toString()) Tipo.COMMESSA else if (v[0].isAsciiDigit()) Tipo.NUMERO else Tipo.TESTO, v)
        }.toList()
    }

    private fun Char.isAsciiDigit(): Boolean = this in '0'..'9'

    /** La forma comune di 2 o 3 codici, o null. */
    private fun forma(campioni: List<PerCodice>, annoDiOggi: Int): List<Posto>? {
        if (campioni.size < 2) return null
        val scomposti = campioni.map { pezzi(it.codice, it.idCommessa) }
        val n = scomposti[0].size
        if (n == 0 || scomposti.any { it.size != n }) return null
        val posti = mutableListOf<Posto>()
        var contatori = 0
        for (i in 0 until n) {
            val tipo = scomposti[0][i].tipo
            if (scomposti.any { it[i].tipo != tipo }) return null
            val valori = scomposti.map { it[i].valore }
            when (tipo) {
                // Le parti fisse si confrontano senza badare alle maiuscole; nel codice nuovo va come nell'ultimo.
                Tipo.TESTO -> {
                    if (valori.any { it.uppercase() != valori[0].uppercase() }) return null
                    posti += Posto("testo", valori.last())
                }
                Tipo.COMMESSA -> posti += Posto("commessa")
                Tipo.NUMERO -> {
                    val anni = campioni.map { annoDi(it, annoDiOggi) }
                    when {
                        valori.withIndex().all { (j, v) -> v == anni[j].toString() } -> posti += Posto("anno4")
                        valori.withIndex().all { (j, v) -> v.length == 2 && v == (anni[j] % 100).toString().padStart(2, '0') } -> posti += Posto("anno2")
                        valori.all { it == valori[0] } -> posti += Posto("fisso", valori[0])
                        else -> {
                            contatori++
                            val stessa = valori.all { it.length == valori[0].length }
                            posti += Posto("contatore", larghezza = if (stessa && valori.any { it[0] == '0' }) valori[0].length else 0)
                        }
                    }
                }
            }
        }
        return if (contatori == 1) posti else null
    }

    /** Il contatore (e l'anno) di un codice che ha la forma, o null. */
    private fun leggi(posti: List<Posto>, codice: String, codiceCommessa: String): Letto? {
        val re = StringBuilder("^")
        val gruppi = mutableListOf<String>()
        for (p in posti) {
            when (p.tipo) {
                "testo", "fisso" -> re.append(Regex.escape(p.valore))
                "commessa" -> re.append(Regex.escape(codiceCommessa))
                else -> {
                    re.append(if (p.tipo == "anno4") "([0-9]{4})" else if (p.tipo == "anno2") "([0-9]{2})" else "([0-9]+)")
                    gruppi += p.tipo
                }
            }
        }
        // Escape vuoto (\Q\E) per un codice di commessa vuoto: va bene, come in JavaScript.
        val m = Regex(re.append("$").toString(), RegexOption.IGNORE_CASE).find(codice.trim()) ?: return null
        var n = 0L
        var anno4: Long? = null
        var anno2: Long? = null
        gruppi.forEachIndexed { i, tipo ->
            val v = m.groupValues[i + 1].toLongOrNull() ?: 0L
            when (tipo) {
                "contatore" -> n = v
                "anno4" -> if (anno4 == null) anno4 = v
                "anno2" -> if (anno2 == null) anno2 = v
            }
        }
        return Letto(n, anno4, anno2)
    }

    private fun scrivi(posti: List<Posto>, n: Long, codiceCommessa: String, anno: Int): String = posti.joinToString("") { p ->
        when (p.tipo) {
            "testo", "fisso" -> p.valore
            "commessa" -> codiceCommessa
            "anno4" -> anno.toString()
            "anno2" -> (anno % 100).toString().padStart(2, '0')
            else -> n.toString().padStart(p.larghezza, '0')
        }
    }

    /**
     * Il codice proposto per un progetto nuovo della commessa [idCommessa] (il suo id e' il suo codice) del cliente
     * [idCliente], con l'anno di oggi [anno]. [progetti]: tutti quelli che ci sono.
     */
    fun proponi(progetti: List<PerCodice>, idCommessa: String, idCliente: String, anno: Int): Proposta {
        val tutti = ordina(progetti.filter { it.codice.trim().isNotEmpty() })
        val gruppi = listOf(
            "commessa" to tutti.filter { it.idCommessa.uppercase() == idCommessa.uppercase() },
            "cliente" to if (idCliente.isNotEmpty()) tutti.filter { it.idCliente == idCliente } else emptyList(),
            "tutti" to tutti,
        )
        for ((da, elenco) in gruppi) {
            if (elenco.size < 2) continue
            // Gli ultimi tre; se non hanno una forma comune, gli ultimi due (la regola e' cambiata: bastano due codici nuovi).
            val posti = forma(elenco.takeLast(CAMPIONI), anno) ?: forma(elenco.takeLast(2), anno) ?: continue
            val conCommessa = posti.any { it.tipo == "commessa" }
            // Il codice della commessa dentro il codice, ma la commessa non ha ancora il suo: niente proposta, si scrive a mano.
            if (conCommessa && idCommessa.isEmpty()) continue
            val conAnno = posti.any { it.tipo == "anno4" || it.tipo == "anno2" }
            // Con la commessa nel codice si conta dentro la commessa nuova; senza, nel gruppo dove si e' trovata la forma.
            val daContare = if (conCommessa) gruppi[0].second else elenco
            val letti = daContare.mapNotNull { leggi(posti, it.codice, it.idCommessa) }
            var base = letti
            if (conAnno) {
                val diOggi = letti.filter { l -> if (l.anno4 != null) l.anno4 == anno.toLong() else l.anno2 == (anno % 100).toLong() }
                if (diOggi.isNotEmpty()) base = diOggi
            }
            var n = base.fold(0L) { max, l -> maxOf(max, l.n) } + 1
            // Mai un codice gia' dato a un progetto dello stesso cliente.
            val presi = tutti.filter { idCliente.isEmpty() || it.idCliente == idCliente }.map { it.codice.trim().uppercase() }.toSet()
            var codice = scrivi(posti, n, idCommessa, anno)
            var i = 0
            while (i < 1000 && codice.uppercase() in presi) { codice = scrivi(posti, ++n, idCommessa, anno); i++ }
            return Proposta(codice, da)
        }
        return Proposta("", "")
    }
}

/**
 * Le regole dei progetti sul telefono (progetti.md §3, §4): quali si vedono, quali si scelgono nel rapportino, il
 * codice proposto senza rete. I progetti "locali" sono quelli delle anagrafiche piu' quelli nati sul telefono e ancora
 * in coda dentro un rapportino (lo stesso progetto in due rapportini in coda e' uno solo: conta l'idLocale).
 */
object RegoleProgetti {

    /** La funzione Progetti c'e' ed e' accesa: un server di prima non manda il modulo nei permessi. */
    fun attivi(s: Sessione): Boolean =
        s.permessi.livelli.containsKey(Moduli.PROGETTI) && Moduli.PROGETTI !in s.interfaccia.funzioniSpente

    /**
     * Il progetto (e quindi la commessa) è obbligatorio solo per Elettrodinamica (06/11/2026, scelta di Andrea: "dal
     * nome Elettrodinamica"): il nome del cliente in minuscolo, senza accenti e senza spazi, punti, trattini o altri
     * segni contiene "elettrodinamica". Per tutti gli altri progetto e commessa sono facoltativi. Gli stessi casi del
     * computer in server/prove/casi-progetto-obbligatorio.json. Vale solo con la funzione Progetti accesa ([attivi]).
     */
    fun progettoObbligatorio(nomeCliente: String): Boolean =
        java.text.Normalizer.normalize(nomeCliente.lowercase(), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .replace(Regex("[^a-z0-9]"), "")
            .contains("elettrodinamica")

    /** I progetti nati sul telefono e ancora in coda (dentro i rapportini non ancora arrivati), uno per idLocale. */
    fun inAttesa(ana: Anagrafiche, rapportini: List<Rapportino>): List<Progetto> {
        val noti = ana.progetti.map { it.idLocale }.filter { it.isNotBlank() }.toSet()
        return rapportini.mapNotNull { r ->
            val n = r.progettoNuovo ?: return@mapNotNull null
            if (r.idProgetto.isNotBlank() || n.idLocale.isBlank() || n.idLocale in noti || r.idCommessa.isBlank() && r.codiceProposto.isBlank()) return@mapNotNull null
            val commessa = r.idCommessa.ifBlank { r.codiceProposto }
            n.comeProgetto(commessa, r.idCliente.ifBlank { ana.commessa(commessa)?.idCliente.orEmpty() }, r.creato.ifBlank { r.data.toString() + "T23:59:59" })
        }.distinctBy { it.idLocale }
    }

    /** Tutti: anagrafiche + in attesa. */
    fun tutti(ana: Anagrafiche, rapportini: List<Rapportino>): List<Progetto> = ana.progetti + inAttesa(ana, rapportini)

    /** Quelli aperti della commessa, i piu' recenti prima: le scelte del rapportino. */
    fun apertiDi(ana: Anagrafiche, rapportini: List<Rapportino>, idCommessa: String): List<Progetto> =
        if (idCommessa.isBlank()) emptyList()
        else tutti(ana, rapportini).filter { it.aperto && it.idCommessa.equals(idCommessa, ignoreCase = true) }
            .sortedWith(compareByDescending<Progetto> { it.creato }.thenByDescending { it.id.toLongOrNull() ?: Long.MAX_VALUE })

    /**
     * 21/11/2026: la barra sotto i progetti del rapportino. Cerca nel codice, nella descrizione e in "Intestato a", senza
     * badare a maiuscole, spazi e segni (come il computer, `testoProgetto` in app.js); vuota = tutti.
     */
    fun cerca(progetti: List<Progetto>, testo: String): List<Progetto> {
        val t = Anagrafiche.normalizza(testo)
        return if (t.isEmpty()) progetti
        else progetti.filter { Anagrafiche.normalizza(listOf(it.codice, it.descrizione, it.intestatoA).joinToString(" ")).contains(t) }
    }

    /** Come si riconosce un progetto: l'id del server, o l'idLocale finche' e' in attesa sul telefono (id vuoto). */
    fun chiave(p: Progetto): String = p.id.ifBlank { p.idLocale }

    /** Il progetto di un lavoro: l'id del server, o l'idLocale del progetto nato nel lavoro e ancora in coda. */
    fun chiaveDi(l: Rapportino): String = l.idProgetto.ifBlank { l.progettoNuovo?.idLocale.orEmpty() }

    /**
     * Il giorno a cui un progetto e' stato usato o aperto l'ultima volta (AAAA-MM-GG): il piu' recente fra il giorno in cui
     * e' nato, l'ultimo rapportino che il server conosce (ultimoRapportino) e i lavori che il telefono ha gia' (anche
     * quelli appena salvati e non ancora riletti). I lavori annullati non contano. Come `giornoDelProgetto` del computer.
     */
    fun giornoDelProgetto(p: Progetto, lavori: List<Rapportino>): String {
        var g = p.creato.take(10)
        val u = p.ultimoRapportino.take(10)
        if (u > g) g = u
        val k = chiave(p)
        if (k.isNotBlank()) lavori.forEach { l ->
            if (l.stato == Stato.ANNULLATO || chiaveDi(l) != k) return@forEach
            val d = l.data.toString()
            if (d > g) g = d
        }
        return g
    }

    /**
     * 04/12/2026 (rapportino-lavori.md §9, Manuel: "Nella schermata iniziale mostrerei solo l'ultimo progetto, così la
     * lista non occupa tutta la schermata. Per trovare gli altri uso la ricerca testuale"): l'ultimo progetto aperto della
     * commessa, il piu' recente fra usato e aperto ([giornoDelProgetto]); a parita' di giorno quello creato dopo, poi l'id
     * piu' alto (uno ancora in attesa sul telefono e' il piu' nuovo). Null se la commessa non ne ha di aperti. Gli stessi
     * casi del computer (pc/prove/casi-cliente-progetto.json, regole-progetti.js).
     */
    fun ultimo(progetti: List<Progetto>, idCommessa: String, lavori: List<Rapportino>): Progetto? {
        if (idCommessa.isBlank()) return null
        return progetti.filter { it.aperto && it.idCommessa.equals(idCommessa, ignoreCase = true) }
            .maxWithOrNull(compareBy<Progetto> { giornoDelProgetto(it, lavori) }.thenBy { it.creato }.thenBy { it.id.toLongOrNull() ?: Long.MAX_VALUE })
    }

    /**
     * I progetti in vista nella scelta del rapportino (§9): fra quelli aperti della commessa e quello gia' scelto (anche
     * chiuso), con la barra vuota l'[ultimo] e quello scelto (se e' un altro); con un testo tutti quelli che c'entrano
     * ([cerca]: codice, descrizione, Intestato a). [idScelto] come [chiave]. L'ordine e' quello di [progetti].
     */
    fun inVista(progetti: List<Progetto>, idCommessa: String, idScelto: String?, testo: String, lavori: List<Rapportino>): List<Progetto> {
        if (idCommessa.isBlank()) return emptyList()
        val scelto = idScelto.orEmpty()
        fun eScelto(p: Progetto) = scelto.isNotBlank() && chiave(p) == scelto
        val tutti = progetti.filter { it.idCommessa.equals(idCommessa, ignoreCase = true) && (it.aperto || eScelto(it)) }
        if (Anagrafiche.normalizza(testo).isNotEmpty()) return cerca(tutti, testo)
        val u = ultimo(progetti, idCommessa, lavori)?.let(::chiave)?.takeIf { it.isNotBlank() }
        return tutti.filter { chiave(it) == u || eScelto(it) }
    }

    /** Il codice che il telefono propone per un progetto nuovo della commessa (vuoto se Wisper non ha ancora imparato la forma). */
    fun codiceProposto(ana: Anagrafiche, rapportini: List<Rapportino>, idCommessa: String, idCliente: String, oggi: LocalDate = LocalDate.now()): String =
        CodiciProgetto.proponi(tutti(ana, rapportini).map { it.perCodice() }, idCommessa, idCliente, oggi.year).codice

    /** Il codice e' gia' di un altro progetto dello stesso cliente (maiuscole e minuscole uguali)? */
    fun codiceGiaPreso(ana: Anagrafiche, rapportini: List<Rapportino>, codice: String, idCliente: String, tranneId: String = ""): Progetto? =
        tutti(ana, rapportini).firstOrNull { p ->
            p.codice.trim().equals(codice.trim(), ignoreCase = true) && p.idCliente == idCliente && (tranneId.isBlank() || p.id != tranneId)
        }

    // ---- 08/12/2026 (rapportino-lavori.md §10, Andrea: "nei rapportini sotto ai progetti bisogna aggiungere con lo
    // stesso stile e modo di interagire la possibilità di scegliere la prestazione a cui si riferisce il rapportino"): la
    // prestazione del lavoro. Gli stessi casi del computer (pc/prove/casi-prestazioni.json, regole-progetti.js).

    /** Per la barra delle prestazioni: senza accenti, minuscole, solo lettere e cifre (come `piattoPrestazione` del computer). */
    fun piattoPrestazione(s: String?): String =
        java.text.Normalizer.normalize(s.orEmpty(), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .lowercase()
            .replace(Regex("[^a-z0-9]"), "")

    /** Come si riconosce una prestazione: l'id del server, o l'idLocale finche' e' in attesa sul telefono (id vuoto). */
    fun chiavePrestazione(p: Prestazione): String = p.id.ifBlank { p.idLocale }

    /** La prestazione di un lavoro: l'id del server, o l'idLocale di quella nata nel lavoro e ancora in coda. */
    fun chiavePrestazioneDi(l: Rapportino): String = l.idPrestazione.ifBlank { l.prestazioneNuova?.idLocale.orEmpty() }

    /**
     * Tutte le prestazioni della commessa nel loro ordine (ordine, poi id), anche quelle segnate fatte: una commessa ne
     * ha poche e il lavoro può continuare anche dopo. Il codice della commessa si confronta senza maiuscole.
     */
    fun prestazioniDellaCommessa(prestazioni: List<Prestazione>, idCommessa: String): List<Prestazione> =
        if (idCommessa.isBlank()) emptyList()
        else prestazioni.filter { it.idCommessa.equals(idCommessa, ignoreCase = true) }
            .sortedWith(compareBy<Prestazione> { it.ordine }.thenBy { it.id.toLongOrNull() ?: 0L }.thenBy { it.id })

    /**
     * Le prestazioni in vista nella scelta del lavoro: con la barra vuota tutte quelle della commessa; con un testo quelle
     * che lo hanno nel nome o nella descrizione ([piattoPrestazione]), e sempre quella scelta ([idScelta] come
     * [chiavePrestazione]).
     */
    fun prestazioniInVista(prestazioni: List<Prestazione>, idCommessa: String, idScelta: String?, testo: String): List<Prestazione> {
        val tutte = prestazioniDellaCommessa(prestazioni, idCommessa)
        val t = piattoPrestazione(testo)
        if (t.isEmpty()) return tutte
        val scelta = idScelta.orEmpty()
        return tutte.filter { p ->
            (scelta.isNotBlank() && chiavePrestazione(p) == scelta) || piattoPrestazione(listOf(p.nome, p.descrizione).filter { it.isNotBlank() }.joinToString(" ")).contains(t)
        }
    }

    /**
     * Il nome che "Nuova prestazione" propone: quello scritto nella barra (spazi ripuliti) se non trova nessuna prestazione
     * della commessa, come la descrizione del progetto nuovo; altrimenti vuoto.
     */
    fun nomeNuovaPrestazione(prestazioni: List<Prestazione>, idCommessa: String, testo: String): String {
        val scritto = testo.trim().replace(Regex("\\s+"), " ")
        val t = piattoPrestazione(scritto)
        if (t.isEmpty()) return ""
        val trovata = prestazioniDellaCommessa(prestazioni, idCommessa)
            .any { p -> piattoPrestazione(listOf(p.nome, p.descrizione).filter { it.isNotBlank() }.joinToString(" ")).contains(t) }
        return if (trovata) "" else scritto
    }

    /**
     * Le prestazioni nate sul telefono e ancora in coda (dentro i lavori non ancora arrivati al server), una per idLocale:
     * un secondo lavoro dello stesso rapportino (o di un altro in coda) sceglie la stessa, e il server ne fa una sola. Non
     * c'e' piu' se la commessa ne ha gia' una con lo stesso nome (il server, ricevuto il lavoro, l'ha creata o riusata).
     */
    fun prestazioniInAttesa(ana: Anagrafiche, rapportini: List<Rapportino>): List<Prestazione> {
        val note = ana.prestazioni.map { it.idLocale }.filter { it.isNotBlank() }.toSet()
        return rapportini.mapNotNull { r ->
            val n = r.prestazioneNuova ?: return@mapNotNull null
            val commessa = r.idCommessa.ifBlank { r.codiceProposto }
            if (r.idPrestazione.isNotBlank() || n.idLocale.isBlank() || n.idLocale in note || commessa.isBlank() || n.nome.isBlank()) return@mapNotNull null
            if (ana.prestazioniDi(commessa).any { Anagrafiche.normalizza(it.nome) == Anagrafiche.normalizza(n.nome) }) return@mapNotNull null
            n.comePrestazione(commessa)
        }.distinctBy { it.idLocale }
    }

    /** Tutte: anagrafiche + in attesa. */
    fun tuttePrestazioni(ana: Anagrafiche, rapportini: List<Rapportino>): List<Prestazione> = ana.prestazioni + prestazioniInAttesa(ana, rapportini)
}

/**
 * Le azioni dei progetti (progetti.md §2), coi nomi esatti del server. Attenzione: in creaProgetto il codice va in
 * `codiceProgetto` (il server toglie `codice` da ogni richiesta, era il codice d'accesso del foglio); dentro `campi` di
 * aggiornaProgetto si chiama `codice`.
 */
class AzioniProgetti(private val t: TrasportoFase5) {

    private fun corpo(azione: String) = JSONObject().put("azione", azione)
    private fun conProgetto(r: JSONObject): Progetto =
        Progetto.daJson(r.optJSONObject("progetto") ?: throw PonteServer.Rifiutato("Il server non ha restituito il progetto"))

    suspend fun elenco(idCommessa: String = "", stato: String = "", cerca: String = ""): List<Progetto> =
        t.leggiAzione("progetti", buildList {
            if (idCommessa.isNotBlank()) add("idCommessa" to idCommessa)
            if (stato.isNotBlank()) add("stato" to stato)
            if (cerca.isNotBlank()) add("cerca" to cerca)
        }).optJSONArray("progetti").oggetti().map(Progetto::daJson)

    /** La scheda e i suoi rapportini. */
    suspend fun scheda(id: String): Pair<Progetto, List<Rapportino>> {
        val r = t.leggiAzione("progetto", listOf("id" to id))
        return conProgetto(r) to r.optJSONArray("rapportini").oggetti().map { Rapportino.daJson(it, dalFoglio = true) }
    }

    /** Il codice che propone il server (vuoto se non ha ancora una forma). */
    /**
     * Il codice che Wisper propone. Anche per una commessa che nasce col rapportino (non c'e' ancora): [idCommessa] e' il
     * codice che avra' (se si sa) e [idCliente] il cliente (se c'e'). Il server non rifiuta mai; vuoto = non sa ancora.
     */
    suspend fun codice(idCommessa: String, idCliente: String = ""): CodiciProgetto.Proposta {
        val r = t.leggiAzione("codiceProgetto", buildList {
            add("idCommessa" to idCommessa)
            if (idCliente.isNotBlank()) add("idCliente" to idCliente)
        })
        return CodiciProgetto.Proposta(r.testo("codice"), r.testo("da"))
    }

    suspend fun crea(idCommessa: String, codice: String, codiceProposto: Boolean, intestatoA: String, descrizione: String, idLocale: String = "", dove: String = ""): Salvataggio<Progetto> {
        val c = corpo("creaProgetto").put("idCommessa", idCommessa).put("codiceProgetto", codice.trim())
            .put("intestatoA", intestatoA.trim()).put("descrizione", descrizione.trim())
        if (dove.isNotBlank()) c.put("dove", dove.trim())
        if (codiceProposto) c.put("codiceProposto", true)
        if (idLocale.isNotBlank()) c.put("idLocale", idLocale)
        val o = t.scriviAzione(c).optJSONObject("progetto") ?: throw PonteServer.Rifiutato("Il server non ha restituito il progetto")
        return Salvataggio(Progetto.daJson(o), o.vero("giaEsisteva"))
    }

    /** [campi]: codice, intestatoA, dove, descrizione, stato, idCommessa (solo quelli da cambiare). */
    suspend fun aggiorna(id: String, campi: Map<String, String>): Progetto =
        conProgetto(t.scriviAzione(corpo("aggiornaProgetto").put("id", PonteServer.idJson(id)).put("campi", JSONObject(campi))))

    suspend fun togli(id: String) {
        t.scriviAzione(corpo("togliProgetto").put("id", PonteServer.idJson(id)))
    }
}

/**
 * Quello che le schermate dei progetti chiamano: le azioni come Result, in diretta (sono cose da ufficio: senza rete
 * "Serve la rete", come le altre). Dopo ogni scrittura si rileggono le anagrafiche, che portano i progetti per il
 * rapportino. I progetti nati nel rapportino senza rete non passano di qui: viaggiano col rapportino ([ProgettoNuovo]).
 */
class ServizioProgetti(
    trasporto: TrasportoFase5,
    private val esecutore: EsecutoreFase4,
    private val dopoScrittura: suspend () -> Unit = {},
) {
    val a = AzioniProgetti(trasporto)

    private suspend fun <T> leggi(lavoro: suspend AzioniProgetti.() -> T): Result<T> = esecutore.esegui { a.lavoro() }
    private suspend fun <T> scrivi(lavoro: suspend AzioniProgetti.() -> T): Result<T> =
        esecutore.esegui { a.lavoro() }.also { if (it.isSuccess) runCatching { dopoScrittura() } }

    suspend fun scheda(id: String) = leggi { scheda(id) }
    suspend fun codice(idCommessa: String, idCliente: String = "") = leggi { codice(idCommessa, idCliente) }

    suspend fun crea(idCommessa: String, codice: String, codiceProposto: Boolean, intestatoA: String, descrizione: String, dove: String = ""): Result<Salvataggio<Progetto>> {
        if (idCommessa.isBlank()) return Result.failure(PonteServer.Rifiutato("Scegli la commessa del progetto"))
        if (descrizione.isBlank()) return Result.failure(PonteServer.Rifiutato("Scrivi la descrizione del progetto"))
        return scrivi { crea(idCommessa, codice, codiceProposto, intestatoA, descrizione, dove = dove) }
    }

    suspend fun aggiorna(id: String, campi: Map<String, String>) = scrivi { aggiorna(id, campi) }
    suspend fun chiudi(id: String, chiuso: Boolean) = scrivi { aggiorna(id, mapOf("stato" to if (chiuso) Progetto.CHIUSO else Progetto.APERTO)) }
    suspend fun togli(id: String) = scrivi { togli(id) }
}
