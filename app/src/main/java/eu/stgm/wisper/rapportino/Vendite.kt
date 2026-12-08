package eu.stgm.wisper.rapportino

import java.time.YearMonth

/*
 * 1.10.0 (docs/gestionale/vendite.md §4.2, §4.3): le regole della parcella pro-forma fatta dai rapportini, uguali a quelle
 * del computer (avvisoDaRapportini e daFatturarePerFinestra in pc/ui/fatture.js). Le cose da fatturare sono quelle del
 * server (azione daFatturare); qui si scelgono, si raggruppano per rapportino e si dividono per cliente: una parcella
 * pro-forma per cliente (preparaFattura, invariata).
 */

/**
 * Un rapportino da fatturare nella pagina Nuova parcella pro-forma: i suoi lavori dello stesso cliente (un rapportino con
 * due clienti sono due righe), il numero della giornata, quanto vale (coi lavori e le loro spese), commesse e progetti.
 */
data class RapportinoDaFatturare(
    val chiave: String,
    val numero: String,
    val idCliente: String,
    val cliente: String,
    val data: String,
    val voci: List<VoceDaFatturare>,
    val importo: Double,
    val commesse: Set<String>,
    val progetti: Set<String>,
    /** Il testo in cui cerca la barra (numero, cliente, commesse, progetti, lavori). */
    val testo: String,
) {
    val mese: String get() = data.take(7)
}

/** I filtri della pagina: la ricerca e le quattro scelte (vuoto = tutti). */
data class FiltriProforma(
    val testo: String = "",
    val cliente: String = "",
    val mese: String = "",
    val commessa: String = "",
    val progetto: String = "",
) {
    val vuoti: Boolean get() = testo.isBlank() && cliente.isBlank() && mese.isBlank() && commessa.isBlank() && progetto.isBlank()
}

object RegoleProforma {
    /** I rapportini da fatturare e le altre cose (spese senza rapportino né ticket, scadenze delle commesse a corpo, ore, ticket). */
    data class Elenco(val rapportini: List<RapportinoDaFatturare>, val altre: List<VoceDaFatturare>)

    /**
     * Dalle voci del server ([DaFatturare.tutte], anche quelle di Più avanti) e dai lavori che il telefono conosce
     * ([lavori], per id del server): un lavoro va col suo rapportino ([Rapportino.idGiornata], o il suo numero se non lo
     * sa); le spese di un rapportino o di un ticket vanno con loro (le porta il server) e non sono a parte.
     */
    fun elenco(d: DaFatturare, lavori: Map<String, Rapportino>): Elenco {
        data class Pezzo(val numero: String, val idCliente: String, val cliente: String, var data: String, val voci: MutableList<VoceDaFatturare> = mutableListOf(),
                         var importo: Double = 0.0, val commesse: MutableSet<String> = linkedSetOf(), val progetti: MutableSet<String> = linkedSetOf(), val testi: MutableList<String> = mutableListOf())
        val rap = LinkedHashMap<String, Pezzo>()
        val altre = mutableListOf<VoceDaFatturare>()
        d.tutte.distinctBy { it.chiave }.forEach { v ->
            when {
                v.tipo == "rapportino" -> {
                    val l = lavori[v.id]
                    val numero = l?.idGiornata?.takeIf { it.isNotBlank() } ?: v.id
                    val chiave = numero + "|" + v.idCliente
                    val x = rap.getOrPut(chiave) { Pezzo(numero, v.idCliente, v.cliente, v.data) }
                    if (v.data.isNotBlank() && (x.data.isBlank() || v.data < x.data)) x.data = v.data
                    x.voci.add(v)
                    x.importo = RegoleFattura.centesimi(x.importo + (v.totaleConSpese ?: v.importo))
                    if (v.idCommessa.isNotBlank()) x.commesse.add(v.idCommessa)
                    l?.progetto?.takeIf { it.isNotBlank() }?.let { x.progetti.add(it) }
                    x.testi.add(listOf(v.titolo, v.dettaglio, l?.descrizione.orEmpty(), l?.progettoDescrizione.orEmpty(), l?.progettoIntestatoA.orEmpty()).filter { it.isNotBlank() }.joinToString(" "))
                }
                v.tipo == "spesa" && (v.idRapportino.isNotBlank() || v.gruppo.startsWith("ticket:")) -> Unit
                else -> altre.add(v)
            }
        }
        val lista = rap.map { (k, x) ->
            RapportinoDaFatturare(k, x.numero, x.idCliente, x.cliente, x.data, x.voci.toList(), x.importo, x.commesse, x.progetti,
                listOf(x.numero, x.cliente, x.commesse.joinToString(" "), x.progetti.joinToString(" "), x.testi.joinToString(" ")).joinToString(" "))
        }.sortedWith(compareByDescending<RapportinoDaFatturare> { it.data }.thenBy { it.numero })
        return Elenco(lista, altre)
    }

    /** Il rapportino passa i filtri: cliente, mese, commessa, progetto e la ricerca (senza accenti né maiuscole). */
    fun passa(x: RapportinoDaFatturare, f: FiltriProforma): Boolean =
        (f.cliente.isBlank() || x.idCliente == f.cliente) &&
            (f.mese.isBlank() || x.mese == f.mese) &&
            (f.commessa.isBlank() || f.commessa in x.commesse) &&
            (f.progetto.isBlank() || f.progetto in x.progetti) &&
            (f.testo.isBlank() || Anagrafiche.normalizza(x.testo).contains(Anagrafiche.normalizza(f.testo)))

    /** I clienti dei rapportini scelti (e quello del filtro): le altre cose si vedono solo per loro, o tutte se non ce n'è. */
    fun clientiScelti(rapportini: List<RapportinoDaFatturare>, scelti: Set<String>, f: FiltriProforma): Set<String> =
        (rapportini.filter { it.chiave in scelti }.map { it.idCliente } + listOfNotNull(f.cliente.takeIf { it.isNotBlank() })).toSet()

    fun altreInVista(altre: List<VoceDaFatturare>, clienti: Set<String>): List<VoceDaFatturare> =
        if (clienti.isEmpty()) altre else altre.filter { it.idCliente in clienti }

    /** Le voci da mandare a preparaFattura, divise per cliente (una parcella pro-forma per cliente), nell'ordine di scelta. */
    fun perCliente(rapportini: List<RapportinoDaFatturare>, scelti: Set<String>, altre: List<VoceDaFatturare>, sceltiAltri: Set<String>): Map<String, List<VoceDaFatturare>> {
        val per = LinkedHashMap<String, MutableList<VoceDaFatturare>>()
        rapportini.filter { it.chiave in scelti }.forEach { x -> per.getOrPut(x.idCliente) { mutableListOf() }.addAll(x.voci) }
        altre.filter { it.chiave in sceltiAltri }.forEach { v -> per.getOrPut(v.idCliente) { mutableListOf() }.add(v) }
        return per
    }

    fun totale(rapportini: List<RapportinoDaFatturare>, scelti: Set<String>, altre: List<VoceDaFatturare>, sceltiAltri: Set<String>): Double =
        RegoleFattura.centesimi(rapportini.filter { it.chiave in scelti }.sumOf { it.importo } + altre.filter { it.chiave in sceltiAltri }.sumOf { it.importo })

    /** "Prepara la parcella pro-forma", o "Prepara 3 parcelle pro-forma" con più clienti. */
    fun pulsante(clienti: Int): String = if (clienti > 1) "Prepara $clienti parcelle pro-forma" else "Prepara la parcella pro-forma"

    /** Le scelte del filtro: i mesi dal più recente ("Dicembre 2026"), commesse e progetti in ordine. */
    fun mesi(rapportini: List<RapportinoDaFatturare>): List<Pair<String, String>> =
        rapportini.map { it.mese }.filter { it.length == 7 }.distinct().sortedDescending()
            .mapNotNull { m -> runCatching { YearMonth.parse(m) }.getOrNull()?.let { m to Conti.nomeMese(it) } }

    fun commesse(rapportini: List<RapportinoDaFatturare>): List<String> = rapportini.flatMap { it.commesse }.distinct().sorted()
    fun progetti(rapportini: List<RapportinoDaFatturare>): List<String> = rapportini.flatMap { it.progetti }.distinct().sorted()
    fun clienti(rapportini: List<RapportinoDaFatturare>, altre: List<VoceDaFatturare>): List<Pair<String, String>> =
        (rapportini.map { it.idCliente to it.cliente } + altre.map { it.idCliente to it.cliente })
            .filter { it.first.isNotBlank() }.distinctBy { it.first }.sortedBy { Anagrafiche.normalizza(it.second) }
}

/**
 * L'Avviso di parcella dei rapportini (vendite.md §4.2): i lavori che si possono fatturare diventano una parcella
 * pro-forma per cliente; gli altri si saltano e l'avviso dice quali e perché.
 */
object AvvisoParcella {
    data class Saltato(val lavoro: Rapportino, val perche: String) {
        val testo: String get() = lavoro.cliente.ifBlank { "Senza cliente" } + " (" + perche + ")"
    }

    data class Esito(val perCliente: Map<String, List<VoceDaFatturare>>, val saltati: List<Saltato>)

    /** Un lavoro che si può provare a mettere in una parcella pro-forma (il resto lo dice il server con Da fatturare). */
    fun fatturabile(l: Rapportino): Boolean =
        Conti.daFatturare(l) && l.statoApprovazione != "da_approvare" && l.statoApprovazione != "respinto" && l.nonSiFattura.isBlank()

    /** Perché un lavoro non è fra quelli da fatturare del server (come motivoNo del computer). */
    fun perche(l: Rapportino, inCoda: Boolean): String = when {
        inCoda || l.id.isBlank() -> "è ancora sul telefono"
        l.stato == Stato.FATTURATO -> "è già fatturato"
        l.stato == Stato.ANNULLATO -> "è annullato"
        l.statoApprovazione == "da_approvare" -> "aspetta l'approvazione"
        l.statoApprovazione == "respinto" -> "è stato respinto"
        l.idCliente.isBlank() -> "non ha il cliente"
        l.nonSiFattura.isNotBlank() || l.conTicket -> "si fattura col suo ticket"
        else -> "è già in una parcella pro-forma, o la sua commessa si fattura a corpo"
    }

    /** Divide i [lavori] scelti per cliente con le voci di Da fatturare del server ([tutte]); [inCoda] dice chi non è partito. */
    fun dividi(lavori: List<Rapportino>, tutte: List<VoceDaFatturare>, inCoda: (Rapportino) -> Boolean = { false }): Esito {
        val voci = tutte.associateBy { it.chiave }
        val per = LinkedHashMap<String, MutableList<VoceDaFatturare>>()
        val saltati = mutableListOf<Saltato>()
        lavori.distinctBy { it.idLocale }.forEach { l ->
            val v = if (l.id.isBlank() || inCoda(l)) null else voci["rapportino:" + l.id]
            if (v == null) saltati.add(Saltato(l, perche(l, inCoda(l))))
            else per.getOrPut(v.idCliente) { mutableListOf() }.add(v)
        }
        return Esito(per, saltati)
    }

    /** "Saltato Rossi Impianti Srl (è già fatturato)", da aggiungere all'avviso; vuoto se non ne salta nessuno. */
    fun fraseSaltati(saltati: List<Saltato>): String = when (saltati.size) {
        0 -> ""
        1 -> "saltato " + saltati[0].testo
        else -> "saltati " + saltati.joinToString("; ") { it.testo }
    }

    /** L'avviso quando non si prepara niente. */
    fun fraseNessuna(saltati: List<Saltato>): String =
        if (saltati.size == 1) "Questo lavoro non si può mettere in una parcella pro-forma: " + saltati[0].testo
        else "Nessuno di questi lavori si può mettere in una parcella pro-forma: " + saltati.joinToString("; ") { it.testo }

    /** L'avviso dopo: una ("Parcella pro-forma W-12 pronta: controlla i conti") o più ("Preparate 3 parcelle pro-forma, una per cliente"). */
    fun fraseFatte(riferimenti: List<String>, saltati: List<Saltato>): String {
        val resto = fraseSaltati(saltati).takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
        return if (riferimenti.size == 1) "Parcella pro-forma ${riferimenti[0]} pronta: controlla i conti$resto"
        else "Preparate ${riferimenti.size} parcelle pro-forma, una per cliente$resto"
    }
}
