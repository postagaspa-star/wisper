package eu.stgm.wisper.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import eu.stgm.wisper.rapportino.Anagrafiche
import eu.stgm.wisper.rapportino.Giornata
import eu.stgm.wisper.rapportino.Giornate
import eu.stgm.wisper.rapportino.Rapportino
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate

/**
 * Il rapportino della giornata mentre lo si scrive (rapportino-lavori.md §5): la data, i lavori in ordine e il modulo
 * del lavoro scelto ([aperto]). Si salva tutto insieme con "Salva rapportino".
 *
 * [base] sono i lavori com'erano all'apertura: servono a sapere se e' cambiato qualcosa (e a non chiedere "Uscire senza
 * salvare?" per niente). Le foto fatte nei lavori aspettano in [fotoNuove] (per idLocale del lavoro) e partono dopo il
 * rapportino.
 *
 * Dal 04/12/2026 (rapportino-lavori.md §9) il cliente e' del rapportino ([cliente], in cima con Cambia): si sceglie una
 * volta e vale per tutti i lavori. [unCliente] e' falso per un rapportino di prima con lavori di clienti diversi, che
 * resta com'era (ogni lavoro col suo cliente).
 */
class GiornataStato(
    giornata: Giornata,
    val nuova: Boolean,
    /** All'apertura i lavori avevano al piu' un cliente ([Giornate.clientiDelRapportino]): il cliente sta in cima. */
    val unCliente: Boolean = Giornate.clientiDelRapportino(giornata.lavori).size <= 1,
) {
    val idLocale: String = giornata.idLocale
    var id by mutableStateOf(giornata.id)
    var data by mutableStateOf(giornata.data)
    val tecnico: String = giornata.tecnico
    val lavori = mutableStateListOf<Rapportino>().apply { addAll(giornata.lavori) }

    /** I lavori e la data com'erano all'apertura (o all'ultimo salvataggio). */
    var base by mutableStateOf(if (nuova) emptyList() else giornata.lavori)
    var dataBase by mutableStateOf(giornata.data)

    /** Le foto fatte nei lavori e non ancora in coda, per idLocale del lavoro. */
    val fotoNuove = mutableStateMapOf<String, List<File>>()

    /** Il lavoro scelto nella fila, coi suoi campi sotto (dal 11/11/2026 la pagina e' una sola, niente piu' 3 passi). */
    var aperto by mutableStateOf<ModuloStato?>(null)

    /** Il foglio "Rapportino salvato" dopo Salva rapportino. */
    var salvato by mutableStateOf(false)

    /**
     * Vero se c'e' qualcosa da salvare. Un lavoro appena aggiunto e non ancora toccato ([vuoto]) non conta: uscendo non
     * si chiede niente e Salva rapportino lo lascia fuori.
     */
    val cambiata: Boolean
        get() {
            val veri = lavori.filterNot(::vuoto)
            // Un rapportino nuovo col cliente gia' scelto ha qualcosa da salvare (come quando il cliente era del lavoro).
            return (nuova && base.isEmpty() && (veri.isNotEmpty() || cliente != null)) || data != dataBase || fotoNuove.values.any { it.isNotEmpty() } ||
                veri.size != base.size || veri.zip(base).any { (a, b) -> a.idLocale != b.idLocale || a.soloCompilato() != b.soloCompilato() }
        }

    /**
     * Un lavoro aggiunto qui e lasciato com'era: niente cliente (o solo quello del rapportino, con cui nasce), commessa,
     * progetto, ore, km, lavoro, spese, note, scontrini. Dal 04/12/2026 (§9) un lavoro aggiunto nasce col cliente, quindi
     * con le righe proposte e a volte coi km scritti da Wisper: finche' nessuno li tocca non contano.
     */
    fun vuoto(l: Rapportino): Boolean {
        if (base.any { it.idLocale == l.idLocale } || !fotoNuove[l.idLocale].isNullOrEmpty()) return false
        val m = moduli[l.idLocale]
        val kmDaSoli = m != null && m.kmAuto != null && (l.righe == null || m.righeAuto)
        val conQuantita = l.righe.orEmpty().filter { it.conQuantita }
        return (l.cliente.isBlank() || Giornate.chiaveCliente(l) == cliente?.chiave) &&
            l.idCommessa.isBlank() && l.commessa.isBlank() && l.codiceProposto.isBlank() && !l.conProgetto && !l.conPrestazione && l.descrizione.isBlank() &&
            l.oreLavoro + l.oreExtra + l.oreViaggio == 0.0 && (l.km == 0.0 || kmDaSoli) &&
            l.spese == 0.0 && l.noteSpese.isBlank() && l.luogo.isBlank() && l.noteInterne.isBlank() && l.idTicket.isBlank() && l.foto.isEmpty() &&
            l.indennita.isNullOrEmpty() && conQuantita.all { kmDaSoli && it.genere == eu.stgm.wisper.rapportino.Righe.KM }
    }

    /**
     * 1.8.0 (invoice.md §1.6): un lavoro di prima senza righe (una copia sul telefono della 1.7.0) le prende dai suoi
     * campi appena si apre. Anche "com'era" le prende, così non sembra cambiato e uscendo non si chiede niente.
     */
    fun conRighe(m: ModuloStato, righe: List<eu.stgm.wisper.rapportino.RigaLavoro>) {
        if (m.righe != null) return
        val id = m.base.idLocale
        m.righe = righe
        m.base = m.base.copy(righe = righe)
        base = base.map { if (it.idLocale == id && it.righe == null) it.copy(righe = righe) else it }
        val i = lavori.indexOfFirst { it.idLocale == id }
        if (i >= 0 && lavori[i].righe == null) lavori[i] = lavori[i].copy(righe = righe)
    }

    // ---- la pagina unica (11/11/2026): i lavori in una fila, quello scelto ([aperto]) coi suoi campi sotto

    /** Il modulo di ogni lavoro toccato in questa pagina: tornando a un lavoro si ritrova com'era (anche la scelta a meta'). */
    private val moduli = mutableMapOf<String, ModuloStato>()

    fun moduloDi(l: Rapportino): ModuloStato = moduli.getOrPut(l.idLocale) {
        aperto?.takeIf { it.base.idLocale == l.idLocale } ?: run {
            val nuovo = base.none { it.idLocale == l.idLocale }
            // Un lavoro nuovo ritrovato (dalla copia su disco) che ha gia' la sua tariffa non se la vede riproporre.
            ModuloStato(l, nuovo, tariffaToccata = !nuovo || l.tariffa != null).also { m -> fotoNuove[l.idLocale]?.let { m.fotoNuove.addAll(it) } }
        }
    }

    /** Vero se il lavoro, controllato a Salva rapportino, ha qualcosa che manca (la sua scheda nella fila ha il bordo rosso). */
    fun erroriDi(idLocale: String): Boolean = moduli[idLocale]?.errori?.isNotEmpty() == true

    /** Il lavoro da controllare a Salva rapportino: nuovo o cambiato qui (quelli che non si sono toccati il server li ha gia'). */
    fun daControllare(l: Rapportino): Boolean = base.none { it.idLocale == l.idLocale } || moduli[l.idLocale]?.cambiato == true

    /** Sceglie il lavoro da mostrare sotto la fila. */
    fun scegli(l: Rapportino) {
        aperto = moduloDi(l)
    }

    /**
     * "Aggiungi un lavoro": in fondo alla fila, scelto. Col cliente del rapportino (§9) nasce gia' per lui e chiede solo
     * commessa e progetto ([commesse]: la funzione Commesse e' accesa); senza, con la scelta del cliente aperta.
     */
    fun aggiungiLavoro(commesse: Boolean = true): ModuloStato {
        val c = cliente
        val r = lavoroNuovo().let { if (c != null) it.copy(cliente = c.cliente, idCliente = c.idCliente) else it }
        val m = ModuloStato(r, nuovo = true)
        if (c != null) { m.perChiAperto = commesse; m.sceltaCommessa = true }
        moduli[r.idLocale] = m
        lavori.add(r)
        aperto = m
        return m
    }

    /**
     * All'apertura della pagina: il lavoro gia' aperto (dalla Casa, da una commessa, dalla copia su disco) entra nella
     * fila; se no si sceglie il primo; un rapportino senza lavori ne ha subito uno nuovo (solo per chi scrive).
     */
    fun preparaPagina(scrive: Boolean) {
        val a = aperto
        if (a != null) {
            moduli[a.base.idLocale] = a
            // §9: un lavoro che arriva senza cliente in un rapportino che ce l'ha nasce col cliente del rapportino.
            cliente?.let { c ->
                if (scrive && a.nuovo && a.cliente.isBlank()) { a.cliente = c.cliente; a.idCliente = c.idCliente; a.perChiAperto = true; a.sceltaCommessa = true }
            }
            if (lavori.none { it.idLocale == a.base.idLocale }) {
                if (scrive && !a.base.bloccato) lavori.add(a.rapportino().copy(data = data, idLocaleGiornata = idLocale, idGiornata = id))
                else aperto = null
            }
            if (aperto != null) return
        }
        val primo = lavori.firstOrNull { !it.bloccato } ?: lavori.firstOrNull()
        when {
            primo != null -> scegli(primo)
            scrive -> aggiungiLavoro()
        }
    }

    // ---- 04/12/2026 (rapportino-lavori.md §9, Manuel: "vorrei selezionare il cliente una sola volta, all'inizio"): il
    // cliente del rapportino

    /**
     * Il cliente del rapportino: quello dei lavori (tutti per lui). Null finche' non si sceglie, e nei rapportini di prima
     * con lavori di clienti diversi ([unCliente] falso), dove ogni lavoro ha il suo.
     */
    val cliente: Giornate.ClienteDelRapportino? get() = if (unCliente) Giornate.clientiDelRapportino(lavori).firstOrNull() else null

    /** Mentre si sceglie un altro cliente con Cambia: quello di prima ("Lascia com'era" lo tiene). */
    var clientePrima by mutableStateOf<Giornate.ClienteDelRapportino?>(null)
        private set

    /** La scelta del cliente del rapportino e' aperta (nel Per chi del lavoro scelto): finche' manca, e dopo Cambia. */
    val sceltaCliente: Boolean get() = unCliente && (cliente == null || clientePrima != null)

    /** Il cliente si cambia se c'e' e nessun lavoro e' fatturato o dentro una fattura (come la data). */
    val clienteCambiabile: Boolean get() = cliente != null && lavori.none { it.bloccato }

    /** Cresce a ogni Cambia del cliente: la pagina scorre fino alla scelta. */
    var mostraCliente by mutableIntStateOf(0)
        private set

    /** "Cambia" sul cliente del rapportino: si riapre la scelta. */
    fun cambiaCliente() {
        if (!clienteCambiabile) return
        clientePrima = cliente
        mostraCliente++
    }

    /** "Lascia com'era": il cliente resta quello di prima. */
    fun lasciaCliente() {
        clientePrima = null
    }

    /**
     * Quanti lavori passano al cliente scelto, se va chiesto prima: con Cambia, un cliente diverso e piu' di un lavoro
     * ("Cambio il cliente del rapportino?"). 0 = niente da chiedere.
     */
    fun daConfermare(nome: String, idCliente: String): Int {
        val prima = clientePrima ?: return 0
        if (prima.chiave == Giornate.ClienteDelRapportino(idCliente, nome).chiave) return 0
        val n = lavori.count { !it.bloccato }
        return if (n > 1) n else 0
    }

    /**
     * Il cliente scelto (la prima volta o dopo Cambia): vale per tutti i lavori che si possono cambiare. Quelli che
     * avevano un altro cliente (o nessuno) lo prendono e scelgono di nuovo commessa, progetto e prestazione, che erano dell'altro
     * cliente ([commesse]: la funzione Commesse e' accesa, se no il cliente basta); le righe scritte restano. Lo stesso
     * cliente di prima non cambia niente.
     */
    fun scegliCliente(nome: String, idCliente: String, commesse: Boolean) {
        val nuovo = Giornate.ClienteDelRapportino(idCliente, nome.trim())
        clientePrima = null
        lavori.toList().forEach { l ->
            if (l.bloccato) return@forEach
            val m = moduloDi(l)
            if (m.cliente.isNotBlank() && m.idCliente.ifBlank { Anagrafiche.normalizza(m.cliente) } == nuovo.chiave) return@forEach
            m.cliente = nuovo.cliente; m.idCliente = nuovo.idCliente
            m.commessa = ""; m.idCommessa = ""; m.codiceProposto = ""
            m.togliProgetto()
            m.togliPrestazione()
            m.errori = m.errori - "cliente" - "progetto"
            m.chiudiPerChi()
            if (commesse) { m.perChiAperto = true; m.sceltaCommessa = true }
            sincronizza(m)
        }
    }

    /** Quello che si scrive nel modulo va subito nel lavoro della fila (e nella copia su disco). */
    fun sincronizza(m: ModuloStato) {
        if (lavori.none { it.idLocale == m.base.idLocale }) return
        val r = if (m.cambiato) m.rapportino().copy(data = data, idLocaleGiornata = idLocale, idGiornata = id) else m.base
        metti(r, m.fotoNuove.toList())
    }

    /** Toglie dalla fila i lavori lasciati vuoti (Salva rapportino, se ce n'e' almeno uno scritto). */
    fun togliVuoti() {
        lavori.filter(::vuoto).forEach { togli(it.idLocale) }
        if (aperto?.let { a -> lavori.none { it.idLocale == a.base.idLocale } } == true) aperto = null
    }

    /** Il rapportino com'e' adesso, da mettere in coda. */
    fun giornata(): Giornata = Giornata(idLocale, id, data, tecnico, lavori.toList())

    /** Prima di salvare: le righe senza quantità (proposte e lasciate vuote) non si salvano (invoice.md §1.1). */
    fun togliRigheVuote() {
        lavori.toList().forEachIndexed { i, l ->
            val r = l.righe ?: return@forEachIndexed
            if (r.none { !it.conQuantita }) return@forEachIndexed
            lavori[i] = l.copy(righe = r.filter { it.conQuantita })
            // 05/12/2026: anche nel modulo del lavoro. Se no, dopo il salvataggio il modulo rimetteva nel lavoro le righe
            // proposte senza quantità (e, senza la riga delle ore, rifaceva la tariffa dal suo campo): il rapportino
            // sembrava cambiato, la sua copia restava su disco e alla riapertura dell'app tornava aperto con "Uscire
            // senza salvare?" (c'era dalla 1.8.0). Il lavoro salvato resta quello di prima.
            moduli[l.idLocale]?.let { m ->
                m.righe = m.righe?.filter { it.conQuantita }
                m.tariffa = eu.stgm.wisper.rapportino.Numeri.scrivi(l.tariffa)
            }
        }
    }

    /** Dopo l'ultimo Salva rapportino: quanti lavori gia' inviati sono tornati Da inviare (lo dice il foglio "Rapportino salvato"). */
    var tornatiDaInviare by mutableStateOf(0)

    /**
     * 13/11/2026: prima di salvare, i lavori Inviati cambiati qui (tutti, se e' cambiata la data) tornano Da inviare, come
     * fara' il server: cosi' "Invia ai clienti" c'e' subito, anche senza rete.
     */
    fun riportaCambiati() {
        val nuovi = Giornate.dopoLaModifica(lavori.toList(), base, data != dataBase)
        var n = 0
        nuovi.forEachIndexed { i, l ->
            if (l.stato != lavori[i].stato) {
                lavori[i] = l
                moduli[l.idLocale]?.let { m -> m.base = m.base.copy(stato = l.stato, inviatoIl = "") }
                n++
            }
        }
        tornatiDaInviare = n
    }

    /** Un lavoro aggiunto o cambiato dal suo modulo: al suo posto, o in fondo se e' nuovo. */
    fun metti(lavoro: Rapportino, foto: List<File>) {
        val i = lavori.indexOfFirst { it.idLocale == lavoro.idLocale }
        if (i >= 0) lavori[i] = lavoro else lavori.add(lavoro)
        if (foto.isEmpty()) fotoNuove.remove(lavoro.idLocale) else fotoNuove[lavoro.idLocale] = foto
    }

    /** Toglie un lavoro (solo Da inviare: lo decide chi chiama). Le sue foto non ancora partite si buttano. */
    fun togli(idLocaleLavoro: String): List<File> {
        lavori.removeAll { it.idLocale == idLocaleLavoro }
        moduli.remove(idLocaleLavoro)
        return fotoNuove.remove(idLocaleLavoro).orEmpty()
    }

    /** Dopo Salva rapportino: quello che c'e' adesso diventa la base. */
    fun salvataAdesso() {
        base = lavori.toList()
        dataBase = data
        fotoNuove.clear()
    }

    /** Un lavoro nuovo per questo rapportino, con la data del rapportino. */
    fun lavoroNuovo(): Rapportino = Rapportino.nuovo(tecnico, data).copy(idLocaleGiornata = idLocale, idGiornata = id)

    /** "3 lavori · per 2 clienti". */
    val riassunto: String get() = if (Giornate.quantiClienti(lavori) == 0) Giornate.lavori(lavori.size) else Giornate.lavoriEClienti(lavori)

    // ---- la copia su disco, se Android chiude l'app (la fotocamera, una telefonata)

    fun aJson(): JSONObject = JSONObject()
        .put("giornata", giornata().aJson())
        .put("nuova", nuova)
        .put("unCliente", unCliente)
        .put("base", JSONArray().apply { base.forEach { put(it.aJson()) } })
        .put("dataBase", dataBase.toString())
        .put("fotoNuove", JSONObject().apply { fotoNuove.forEach { (k, v) -> put(k, JSONArray(v.map { it.path })) } })
        .put("aperto", aperto?.aJson() ?: JSONObject.NULL)

    companion object {
        fun daJson(o: JSONObject): GiornataStato {
            // Prima della 1.2 sul disco c'era il modulo di un rapportino solo: diventa un rapportino col suo lavoro aperto.
            if (!o.has("giornata")) {
                val m = ModuloStato.daJson(o)
                val g = Giornata(Giornata.nuovoIdLocale(), data = m.data, tecnico = m.base.tecnico)
                return GiornataStato(g, nuova = true).also { s ->
                    m.base = m.base.copy(idLocaleGiornata = s.idLocale)
                    s.aperto = m
                }
            }
            val g = Giornata.daJson(o.getJSONObject("giornata"))
            val baseJson = o.optJSONArray("base")
            val base = (0 until (baseJson?.length() ?: 0)).mapNotNull { baseJson!!.optJSONObject(it)?.let { j -> Rapportino.daJson(j) } }
            // Una copia scritta prima della 1.8.2 non sa se il cliente e' del rapportino: lo dicono i lavori com'erano.
            val unCliente = if (o.has("unCliente")) o.optBoolean("unCliente") else Giornate.clientiDelRapportino(base.ifEmpty { g.lavori }).size <= 1
            return GiornataStato(g, o.optBoolean("nuova"), unCliente).also { s ->
                s.base = base
                s.dataBase = runCatching { LocalDate.parse(o.optString("dataBase")) }.getOrDefault(g.data)
                o.optJSONObject("fotoNuove")?.let { f ->
                    f.keys().forEach { k ->
                        val a = f.optJSONArray(k) ?: return@forEach
                        val file = (0 until a.length()).map { File(a.getString(it)) }.filter { it.exists() }
                        if (file.isNotEmpty()) s.fotoNuove[k] = file
                    }
                }
                o.optJSONObject("aperto")?.let { s.aperto = ModuloStato.daJson(it) }
            }
        }
    }
}
