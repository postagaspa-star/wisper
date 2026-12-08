package eu.stgm.wisper.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import eu.stgm.wisper.rapportino.Indennita
import eu.stgm.wisper.rapportino.Numeri
import eu.stgm.wisper.rapportino.Prestazione
import eu.stgm.wisper.rapportino.PrestazioneNuova
import eu.stgm.wisper.rapportino.Progetto
import eu.stgm.wisper.rapportino.ProgettoNuovo
import eu.stgm.wisper.rapportino.Rapportino
import eu.stgm.wisper.rapportino.Regole
import eu.stgm.wisper.rapportino.RegoleProgetti
import eu.stgm.wisper.rapportino.RigaLavoro
import eu.stgm.wisper.rapportino.Righe
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Il modulo mentre lo si compila. I numeri restano testo finche' non si salva:
 * "6," a meta' digitazione non e' un numero, ma non e' nemmeno un errore.
 *
 * [base] e' il rapportino da cui si parte, con quello che sa il foglio (numero,
 * stato, foto gia' caricate). Il modulo cambia solo i campi che si compilano.
 */
class ModuloStato(
    base: Rapportino,
    val nuovo: Boolean,
    tariffaToccata: Boolean = !nuovo,
    passoIniziale: Int = if (nuovo) 1 else 4,
) {
    var base by mutableStateOf(base)

    /** 1 Per chi, 2 Ore e strada, 3 Il lavoro, 4 Riepilogo. */
    var passo by mutableIntStateOf(passoIniziale)
    /** Si è arrivati a un passo da "Cambia" del riepilogo: Avanti torna lì. */
    var tornaAlRiepilogo by mutableStateOf(false)
    /** Al passo 1, dopo aver cercato un cliente: si sceglie la sua commessa. */
    var sceltaCommessa by mutableStateOf(false)
    /** Al passo 1, dopo la commessa: si sceglie il suo progetto (progetti.md §4.5). */
    var sceltaProgetto by mutableStateOf(false)
    /** 08/12/2026 (rapportino-lavori.md §10): dopo il progetto (o la commessa) si sceglie la prestazione della commessa. */
    var sceltaPrestazione by mutableStateOf(false)
    /**
     * La funzione Progetti e' accesa: il rapportino vuole il progetto. La mette la schermata a ogni composizione (dalla
     * sessione): un valore semplice, non uno stato, cosi' scriverlo mentre si disegna non fa ridisegnare niente.
     */
    var progettiAttivi = false

    /**
     * Dal 06/11/2026 il progetto (e la commessa) e' obbligatorio solo per Elettrodinamica, dal nome del cliente
     * ([RegoleProgetti.progettoObbligatorio]); per gli altri clienti si sceglie ma si puo' lasciare "Nessun progetto".
     */
    val progettoRichiesto: Boolean get() = progettiAttivi && RegoleProgetti.progettoObbligatorio(cliente)
    var ricerca by mutableStateOf("")

    /**
     * La pagina unica del rapportino (11/11/2026): la scelta di cliente, commessa e progetto aperta dentro "Per chi".
     * Aperta da sola per un lavoro nuovo senza cliente; "Cambia" la riapre ([apriPerChi]).
     */
    var perChiAperto by mutableStateOf(nuovo && base.cliente.isBlank())
    /** Cliente, commessa, progetto e tariffa di prima di "Cambia": "Lascia com'era" li rimette ([annullaPerChi]). */
    private var perChiPrima by mutableStateOf<Rapportino?>(null)
    private var perChiTariffaToccata = false
    val perChiAnnullabile: Boolean get() = perChiPrima != null

    /** "Cambia" su cliente, commessa, progetto o prestazione: si riapre la scelta da quel punto. */
    fun apriPerChi(commessa: Boolean, progetto: Boolean, prestazione: Boolean = false) {
        if (!perChiAperto || perChiPrima == null) { perChiPrima = rapportino().copy(tariffa = Numeri.leggi(tariffa)); perChiTariffaToccata = tariffaToccata }
        sceltaCommessa = commessa || prestazione; sceltaProgetto = progetto && !prestazione; sceltaPrestazione = prestazione; ricerca = ""
        perChiAperto = true
    }

    /** Scelti cliente, commessa, progetto e prestazione: restano le righe con "Cambia". */
    fun chiudiPerChi() {
        perChiPrima = null; perChiAperto = false; sceltaCommessa = false; sceltaProgetto = false; sceltaPrestazione = false; ricerca = ""
    }

    fun annullaPerChi() {
        perChiPrima?.let { p ->
            cliente = p.cliente; idCliente = p.idCliente; commessa = p.commessa; idCommessa = p.idCommessa; codiceProposto = p.codiceProposto
            idProgetto = p.idProgetto; progetto = p.progetto; progettoDescrizione = p.progettoDescrizione
            progettoIntestatoA = p.progettoIntestatoA; progettoNuovo = p.progettoNuovo
            idPrestazione = p.idPrestazione; prestazione = p.prestazione; prestazioneNuova = p.prestazioneNuova
            prestazioneNota = p.prestazioneNota; commessaPrestazione = chiaveCommessa
            tariffa = Numeri.scrivi(p.tariffa); tariffaToccata = perChiTariffaToccata
        }
        chiudiPerChi()
    }

    var extraAperto by mutableStateOf(base.oreExtra > 0)
    var speseAperte by mutableStateOf(base.spese > 0 || base.noteSpese.isNotBlank())
    var luogoAperto by mutableStateOf(base.luogo.isNotBlank())
    var notaAperta by mutableStateOf(base.noteInterne.isNotBlank())

    var data by mutableStateOf(base.data)
    var cliente by mutableStateOf(base.cliente)
    var idCliente by mutableStateOf(base.idCliente)
    var commessa by mutableStateOf(base.commessa)
    var idCommessa by mutableStateOf(base.idCommessa)
    /** Il codice di una commessa nuova scritta qui (26ST047): si vede subito. */
    var codiceProposto by mutableStateOf(base.codiceProposto)
    /** Il progetto scelto (id del server) oppure quello nato qui ([progettoNuovo]), con codice, descrizione e intestatario. */
    var idProgetto by mutableStateOf(base.idProgetto)
    var progetto by mutableStateOf(base.progetto)
    var progettoDescrizione by mutableStateOf(base.progettoDescrizione)
    var progettoIntestatoA by mutableStateOf(base.progettoIntestatoA)
    var progettoNuovo by mutableStateOf(base.progettoNuovo)
    /**
     * 08/12/2026 (rapportino-lavori.md §10): la prestazione scelta (id del server) oppure quella nata qui
     * ([prestazioneNuova]), col nome. [prestazioneNota] falso finche' un lavoro di una copia di prima non la tocca.
     */
    var idPrestazione by mutableStateOf(base.idPrestazione)
    var prestazione by mutableStateOf(base.nomePrestazione)
    var prestazioneNuova by mutableStateOf(base.prestazioneNuova?.takeIf { base.idPrestazione.isBlank() })
    var prestazioneNota by mutableStateOf(base.prestazioneNota)
    /** La commessa (codice, o quello proposto di una nuova) della prestazione: se quella del lavoro cambia, la prestazione non vale. */
    private var commessaPrestazione by mutableStateOf(base.idCommessa.ifBlank { if (base.commessa.isNotBlank()) base.codiceProposto else "" })
    var ticket by mutableStateOf(base.ticket)
    var luogo by mutableStateOf(base.luogo)
    var descrizione by mutableStateOf(base.descrizione)
    var oreLavoro by mutableStateOf(Numeri.scrivi(base.oreLavoro, vuotoSeZero = true))
    var oreExtra by mutableStateOf(Numeri.scrivi(base.oreExtra, vuotoSeZero = true))
    var oreViaggio by mutableStateOf(Numeri.scrivi(base.oreViaggio, vuotoSeZero = true))
    var km by mutableStateOf(Numeri.scrivi(base.km, vuotoSeZero = true))
    /** 12/11/2026 (km.md): i km che Wisper ha scritto da solo nel campo; null = scritti dalla persona (o niente). */
    var kmAuto by mutableStateOf<String?>(null)
    var spese by mutableStateOf(Numeri.scrivi(base.spese, vuotoSeZero = true))
    var noteSpese by mutableStateOf(base.noteSpese)
    var tariffa by mutableStateOf(Numeri.scrivi(base.tariffa))
    /** Vero se la tariffa l'ha scritta la persona: allora non la si sovrascrive con quella proposta. */
    var tariffaToccata by mutableStateOf(tariffaToccata)
    var noteInterne by mutableStateOf(base.noteInterne)

    /** Fase 6 (§3.9): gli strumenti usati (null = non toccati: non si mandano) e la riga aperta. */
    var strumenti by mutableStateOf(base.strumenti)
    var strumentiAperti by mutableStateOf(!base.strumenti.isNullOrEmpty())

    /**
     * 1.4.0 (servizi.md §2): le indennità del lavoro. Null = non conosciute (lette da un server di prima): non si mandano
     * finché non se ne aggiunge una; un elenco, anche vuoto, si manda intero.
     */
    var indennita by mutableStateOf(base.indennita)

    /** L'indennità aperta nella sua schermata (sopra la pagina del rapportino), o null. */
    var indennitaAperta by mutableStateOf<IndennitaAperta?>(null)

    /** "+ Indennità": la schermata vuota, che si apre sulla scelta del servizio. */
    // Scritta a mano parte da Nr, come sul computer (indennitaVuota): senza, il pulsante giallo chiedeva l'unità, che sta in fondo.
    fun nuovaIndennita() { indennitaAperta = IndennitaAperta(-1, Indennita(unita = "Nr")) }

    /** Una riga toccata: la sua schermata, coi campi com'erano. */
    fun apriIndennita(posizione: Int) {
        indennita?.getOrNull(posizione)?.let { indennitaAperta = IndennitaAperta(posizione, it) }
    }

    /** L'indennità fatta o cambiata nella sua schermata: al suo posto, o in fondo se è nuova. */
    fun mettiIndennita(posizione: Int, i: Indennita) {
        val l = indennita.orEmpty().toMutableList()
        if (posizione in l.indices) l[posizione] = i else l.add(i)
        indennita = l
        indennitaAperta = null
    }

    /** Toglie un'indennità: l'elenco resta (anche vuoto), così il server toglie quella che aveva. */
    fun togliIndennita(posizione: Int) {
        indennita = indennita.orEmpty().filterIndexed { j, _ -> j != posizione }
        indennitaAperta = null
    }

    // ---- 1.8.0 (invoice.md §1): le righe del lavoro

    /**
     * Le righe del lavoro: ore, km, indennità e tutto quello che ha un prezzo. Null = un lavoro di prima, senza righe
     * (una copia sul telefono della 1.7.0): la pagina le fa dai campi di sempre appena lo apre ([GiornataStato.conRighe]).
     * Con le righe, ore, km e tariffa del lavoro si rifanno da loro ([rapportino]).
     */
    var righe by mutableStateOf(base.righe)

    /** Le righe le ha proposte Wisper (§1.5) e nessuno le ha ancora toccate: cambiando cliente o commessa si rifanno. */
    var righeAuto by mutableStateOf(false)

    /** Cresce a ogni proposta di righe: la proposta dei km si rifà sulla riga nuova dei km. */
    var giroRighe by mutableIntStateOf(0)

    /** La riga aperta nella sua schermata (sopra la pagina del rapportino), o null. */
    var rigaAperta by mutableStateOf<RigaAperta?>(null)

    // 03/12/2026 (Andrea: "il tasto Inserisci Articolo non deve esistere"): niente più la scelta da Prodotti e servizi
    // sotto le righe; il servizio si sceglie dentro la riga (la scelta, o il codice scritto: Righe.conCodice).

    /**
     * Le regole del cliente scelto (con la tariffa fissa i prezzi di ore, extra, viaggio e km sono imposti, §1.4). Le mette
     * la pagina a ogni composizione, come [progettiAttivi]: un valore semplice, non uno stato.
     */
    var regole: Regole? = null

    /** Le righe proposte quando si sceglie il cliente di un lavoro nuovo (§1.5): solo se non ce ne sono di scritte. */
    fun proponiRighe(proposte: List<RigaLavoro>) {
        if (!nuovo || base.bloccato) return
        if (!righeAuto && !righe.isNullOrEmpty()) return
        if (righe == proposte) return
        righe = proposte
        righeAuto = true
        kmAuto = null
        giroRighe++
        errori = errori - "righe"
    }

    /** Le righe cambiate dalla persona: da qui Wisper non le rifà più. */
    private fun cambiaRighe(l: List<RigaLavoro>) {
        righe = Righe.conImposti(l, regole)
        righeAuto = false
        errori = errori - "righe"
    }

    /** "Nuova riga": una riga vuota (quantità 1, Nr), aperta nella sua schermata. */
    fun nuovaRiga(attivitaBase: String) {
        val l = righe.orEmpty()
        rigaAperta = RigaAperta(nuova = true, riga = RigaLavoro(id = Righe.idNuovo(l), quantita = 1.0, unita = "Nr", attivita = attivitaBase))
    }

    /**
     * 03/12/2026: una delle righe vuote pronte (fino a tre, [Righe.vuoteDaMostrare]) toccata: si apre come una riga nuova,
     * con tutti i campi vuoti (anche la quantità). Lasciata vuota non entra nel lavoro ([mettiRiga]).
     */
    fun apriRigaVuota(attivitaBase: String) {
        val l = righe.orEmpty()
        rigaAperta = RigaAperta(nuova = true, riga = RigaLavoro(id = Righe.idNuovo(l), quantita = null, unita = "Nr", attivita = attivitaBase))
    }

    /** Una riga toccata: la sua schermata, coi campi com'erano. */
    fun apriRiga(id: String) {
        righe?.firstOrNull { it.id == id }?.let { rigaAperta = RigaAperta(nuova = false, riga = it) }
    }

    /** La riga fatta o cambiata nella sua schermata: al suo posto, o in fondo se è nuova (se non è rimasta vuota). */
    fun mettiRiga(r: RigaLavoro) {
        val prima = righe.orEmpty()
        val l = prima.toMutableList()
        val i = l.indexOfFirst { it.id == r.id }
        // Una riga vuota aperta e chiusa senza scriverci niente: il lavoro resta com'era.
        if (i < 0 && Righe.vuota(r)) { rigaAperta = null; return }
        // La quantità dei km scritta a mano: Wisper non la riscrive più.
        if (i >= 0 && r.genere == Righe.KM && prima[i].quantita != r.quantita) kmAuto = null
        if (i >= 0) l[i] = r else l.add(r)
        cambiaRighe(l)
        rigaAperta = null
    }

    /** Toglie una riga (anche una proposta). */
    fun togliRiga(id: String) {
        cambiaRighe(righe.orEmpty().filterNot { it.id == id })
        rigaAperta = null
    }

    /** Una riga nuova già fatta (un servizio), in fondo. */
    fun inserisci(r: RigaLavoro) {
        cambiaRighe(righe.orEmpty() + r)
    }

    /** Le ore della prima riga di ore a un tocco (4, 6, 8 h). */
    fun oreSullaRiga(id: String, ore: Double) {
        cambiaRighe(righe.orEmpty().map { if (it.id == id) it.copy(quantita = ore) else it })
    }

    /** La prima riga dei km (le pillole Ultima volta, Dallo studio, Senza auto stanno su di lei). */
    val rigaKm: RigaLavoro? get() = righe?.firstOrNull { it.genere == Righe.KM }

    /** La prima riga delle ore (le pillole 4, 6, 8 h). */
    val rigaOre: RigaLavoro? get() = righe?.firstOrNull { it.genere == Righe.ORE }

    /** Foto fatte in questo modulo: partono quando si salva, dopo il rapportino. */
    val fotoNuove = mutableStateListOf<File>()

    var errori by mutableStateOf(emptyMap<String, String>())

    /** Cresce a ogni Salva rapportino che trova qualcosa che manca: la pagina scorre al primo campo con l'errore. */
    var mostraErrore by mutableIntStateOf(0)

    /** Il primo campo con un errore, nell'ordine della pagina (dalla 1.8.0 il Lavoro svolto viene prima delle righe). */
    val primoErrore: String? get() = listOf("cliente", "progetto", "descrizione", "righe", "oreLavoro", "km", "tariffa", "oreViaggio", "oreExtra", "spese").firstOrNull { it in errori }

    /** "ED-003 · Quadro QE1", vuoto se non c'e' progetto. */
    val etichettaProgetto: String get() = Progetto.etichetta(progetto, progettoDescrizione)

    /** Un progetto scelto dall'elenco (anche uno nato sul telefono e ancora in coda: allora resta "nuovo", con lo stesso idLocale). */
    fun scegliProgetto(p: Progetto) {
        if (p.inAttesa) {
            idProgetto = ""; progettoNuovo = ProgettoNuovo.da(p, codiceProposto = true)
        } else {
            idProgetto = p.id; progettoNuovo = null
        }
        progetto = p.codice; progettoDescrizione = p.descrizione; progettoIntestatoA = p.intestatoA
        errori = errori - "progetto"
    }

    /** Il progetto nato qui, anche senza rete: parte col rapportino. */
    fun nuovoProgetto(n: ProgettoNuovo) {
        idProgetto = ""; progettoNuovo = n
        progetto = n.codice; progettoDescrizione = n.descrizione; progettoIntestatoA = n.intestatoA
        errori = errori - "progetto"
    }

    /**
     * 12/11/2026 (Manuel: i km "suggeriti in automatico"): in un lavoro nuovo il campo segue la proposta (rapportino/Km.kt)
     * finché la persona non lo cambia o tocca una pillola. Un lavoro già salvato non cambia mai da solo.
     */
    fun proponiKm(proposta: Double?) {
        if (!nuovo || base.bloccato) return
        // 1.8.0 (§1.5): la proposta va sulla riga dei km, se il lavoro ne ha una.
        righe?.let { l ->
            val k = l.indexOfFirst { it.genere == Righe.KM }
            if (k < 0) return
            val ora = l[k].quantita?.let { Numeri.scrivi(it) }.orEmpty()
            if (ora.isNotBlank() && ora != kmAuto) return
            val p = proposta?.takeIf { it > 0 }
            val scritto = p?.let { Numeri.scrivi(it) }.orEmpty()
            if (scritto != ora) {
                righe = l.toMutableList().also { it[k] = l[k].copy(quantita = p) }
                kmAuto = scritto.ifBlank { null }
                errori = errori - "righe"
            }
            return
        }
        if (km.isNotBlank() && km != kmAuto) return
        val scritto = proposta?.let { Numeri.scrivi(it) }.orEmpty()
        if (scritto != km) { km = scritto; kmAuto = scritto.ifBlank { null }; errori = errori - "km" }
    }

    /** I km scelti dalla persona (una pillola o il campo): da qui Wisper non li cambia più. */
    fun scegliKm(valore: String) {
        if (righe != null) {
            val id = rigaKm?.id ?: return
            kmAuto = null
            cambiaRighe(righe.orEmpty().map { if (it.id == id) it.copy(quantita = Numeri.leggi(valore)) else it })
            return
        }
        km = valore; kmAuto = null; errori = errori - "km"
    }

    /** Cambiata la commessa (o il cliente), il progetto di prima non vale piu'. */
    fun togliProgetto() {
        idProgetto = ""; progettoNuovo = null; progetto = ""; progettoDescrizione = ""; progettoIntestatoA = ""
    }

    /** La commessa del lavoro (il codice, o quello proposto per una commessa nuova), vuota senza. */
    val chiaveCommessa: String get() = idCommessa.ifBlank { if (commessa.isNotBlank()) codiceProposto else "" }

    /** La prestazione scritta nel modulo, anche se nel frattempo e' cambiata la commessa. */
    private val prestazioneScritta: Boolean get() = idPrestazione.isNotBlank() || prestazioneNuova != null

    /** La prestazione e' della commessa che il lavoro ha adesso (senza commessa niente prestazione). */
    val prestazioneValida: Boolean
        get() = chiaveCommessa.isNotBlank() && chiaveCommessa.equals(commessaPrestazione, ignoreCase = true)

    /** Ha una prestazione della sua commessa (scelta, o nata qui). */
    val conPrestazione: Boolean get() = prestazioneScritta && prestazioneValida

    /**
     * Scelta di nuovo la commessa: se e' un'altra, la prestazione di prima non vale piu' (Andrea: cambiare cliente o
     * commessa toglie la prestazione); la stessa commessa la tiene.
     */
    fun togliPrestazioneSeAltra() {
        if (!prestazioneValida && (prestazioneScritta || prestazione.isNotBlank())) togliPrestazione()
    }

    /**
     * Una prestazione scelta dall'elenco della commessa (anche una nata sul telefono e ancora in coda: allora resta
     * "nuova", con lo stesso idLocale, e il server ne fa una sola).
     */
    fun scegliPrestazione(p: Prestazione) {
        if (p.inAttesa) {
            idPrestazione = ""; prestazioneNuova = PrestazioneNuova.da(p)
        } else {
            idPrestazione = p.id; prestazioneNuova = null
        }
        prestazione = p.nome; prestazioneNota = true; commessaPrestazione = chiaveCommessa
    }

    /** La prestazione nata qui, anche senza rete: parte col rapportino e il server la crea sotto la commessa. */
    fun nuovaPrestazione(n: PrestazioneNuova) {
        idPrestazione = ""; prestazioneNuova = n; prestazione = n.nome; prestazioneNota = true; commessaPrestazione = chiaveCommessa
    }

    /**
     * "Come il lavoro prima" (e le altre copie di un lavoro): la prestazione dell'altro lavoro, solo se e' della stessa
     * commessa; se no il lavoro resta senza. Da chiamare con la commessa gia' messa.
     */
    fun prestazioneDa(l: Rapportino) {
        val sua = l.idCommessa.ifBlank { if (l.commessa.isNotBlank()) l.codiceProposto else "" }
        val nuova = l.prestazioneNuova
        when {
            chiaveCommessa.isBlank() || !chiaveCommessa.equals(sua, ignoreCase = true) || !l.conPrestazione -> togliPrestazione()
            l.idPrestazione.isNotBlank() -> {
                idPrestazione = l.idPrestazione; prestazioneNuova = null; prestazione = l.nomePrestazione
                prestazioneNota = true; commessaPrestazione = chiaveCommessa
            }
            nuova != null -> nuovaPrestazione(nuova)
        }
    }

    /** "Senza prestazione", o cambiati cliente o commessa: la prestazione di prima non vale piu' (e il server la toglie). */
    fun togliPrestazione() {
        idPrestazione = ""; prestazioneNuova = null; prestazione = ""; prestazioneNota = true; commessaPrestazione = chiaveCommessa
    }

    /** Il cliente e' nuovo se non ha ancora un codice del foglio. */
    val clienteNuovo: Boolean get() = idCliente.isBlank() && cliente.isNotBlank()

    fun rapportino(): Rapportino = conRighe(base.copy(
        data = data,
        cliente = cliente.trim(),
        idCliente = idCliente,
        commessa = commessa.trim(),
        idCommessa = idCommessa,
        codiceProposto = if (idCommessa.isBlank() && commessa.isNotBlank()) codiceProposto else "",
        idProgetto = idProgetto,
        progetto = progetto,
        progettoDescrizione = progettoDescrizione,
        progettoIntestatoA = progettoIntestatoA,
        progettoNuovo = if (idProgetto.isBlank()) progettoNuovo else null,
        // Senza commessa, o con una commessa diversa da quella in cui la si era scelta, niente prestazione: il server
        // rifiuterebbe il rapportino.
        idPrestazione = if (prestazioneValida) idPrestazione else "",
        prestazione = if (prestazioneValida) prestazione else "",
        prestazioneNuova = if (prestazioneValida && idPrestazione.isBlank()) prestazioneNuova else null,
        prestazioneNota = prestazioneNota || (prestazioneScritta && !prestazioneValida),
        ticket = ticket.trim(),
        luogo = luogo.trim(),
        descrizione = descrizione.trim(),
        oreLavoro = Numeri.leggi(oreLavoro) ?: 0.0,
        oreExtra = Numeri.leggi(oreExtra) ?: 0.0,
        oreViaggio = Numeri.leggi(oreViaggio) ?: 0.0,
        km = Numeri.leggi(km) ?: 0.0,
        spese = Numeri.leggi(spese) ?: 0.0,
        noteSpese = noteSpese.trim(),
        tariffa = Numeri.leggi(tariffa),
        noteInterne = noteInterne.trim(),
        strumenti = strumenti,
        indennita = indennita,
    ))

    /**
     * Con le righe (1.8.0) ore, km e tariffa del lavoro vengono da loro (§1.3), così la fila, il totale del giorno,
     * "Mancano le ore" e i km del lavoro dopo li leggono come sempre. La tariffa è il prezzo della prima riga di ore
     * (senza prezzo, per chi non vede i soldi, resta quella che il lavoro aveva).
     */
    private fun conRighe(r: Rapportino): Rapportino {
        val l = righe ?: return r
        val col = Righe.colonne(l, r.tariffa)
        val oreRiga = l.firstOrNull { it.genere == Righe.ORE } ?: l.firstOrNull { it.genere == Righe.EXTRA } ?: l.firstOrNull { it.genere == Righe.VIAGGIO }
        return r.copy(
            oreLavoro = col.oreLavoro, oreExtra = col.oreExtra, oreViaggio = col.oreViaggio, km = col.km,
            tariffa = oreRiga?.prezzo ?: r.tariffa,
            indennita = Righe.comeIndennita(l),
            righe = l,
        )
    }

    /** Vero se c'e' qualcosa da salvare rispetto a com'era all'apertura. */
    val cambiato: Boolean
        get() = nuovo || fotoNuove.isNotEmpty() || rapportino().soloCompilato() != base.soloCompilato()

    /** Controlla solo i campi di un passo: Avanti non va oltre finché mancano. */
    fun validaPasso(n: Int, regole: Regole, chiediTariffa: Boolean = true): Boolean {
        val tutti = valida(regole, chiediTariffa)
        val delPasso = when (n) {
            1 -> setOf("cliente", "progetto")
            2 -> setOf("oreLavoro", "oreExtra", "oreViaggio", "km", "tariffa")
            3 -> setOf("descrizione", "spese")
            else -> errori.keys
        }
        errori = errori.filterKeys { it in delPasso }
        return tutti || errori.isEmpty()
    }

    /** Ore e km a passi di mezz'ora, mai sotto zero. */
    fun cambia(campo: String, delta: Double) {
        fun nuovo(t: String) = Numeri.scrivi(maxOf(0.0, Math.round(((Numeri.leggi(t) ?: 0.0) + delta) * 2) / 2.0), vuotoSeZero = true)
        when (campo) {
            "oreLavoro" -> oreLavoro = nuovo(oreLavoro)
            "oreExtra" -> oreExtra = nuovo(oreExtra)
            "oreViaggio" -> oreViaggio = nuovo(oreViaggio)
        }
        errori = errori - campo
    }

    /**
     * Controlla che il rapportino stia in piedi. Gli errori si scrivono sotto il
     * campo che li ha, con le parole di chi compila e non col nome del campo.
     *
     * @param chiediTariffa falso per chi non vede i soldi (dalla fase 1): la
     *        tariffa non la vede e non la scrive, la mette il server.
     */
    fun valida(regole: Regole, chiediTariffa: Boolean = true): Boolean {
        this.regole = regole
        val e = mutableMapOf<String, String>()
        if (cliente.isBlank()) e["cliente"] = "Scegli il cliente"
        // Progetti accesi (progetti.md §4.5): per Elettrodinamica senza progetto il rapportino non si salva, e il progetto
        // vuole la commessa. Per gli altri clienti (06/11/2026) progetto e commessa sono facoltativi.
        else if (progettoRichiesto && idProgetto.isBlank() && progettoNuovo == null) {
            if (idCommessa.isBlank() && codiceProposto.isBlank()) e["cliente"] = "Scegli la commessa" else e["progetto"] = "Scegli il progetto"
        }
        if (descrizione.isBlank()) e["descrizione"] = "Scrivi che lavoro hai fatto"
        // 1.8.0 (§1.1): con le righe i controlli sono riga per riga (quelle senza quantità non si salvano e non contano).
        // Dal 03/12/2026 le spese sono righe: il campo non c'è più (quelle di un lavoro di prima restano com'erano).
        righe?.let { l ->
            erroreRighe(l, regole, chiediTariffa)?.let { e["righe"] = it }
            errori = e
            return e.isEmpty()
        }
        listOf("oreLavoro" to oreLavoro, "oreExtra" to oreExtra, "oreViaggio" to oreViaggio, "km" to km, "spese" to spese)
            .forEach { (campo, testo) ->
                if (testo.isNotBlank() && Numeri.leggi(testo) == null) e[campo] = "Non è un numero"
            }
        // 21/11/2026 (Andrea): le ore non sono obbligatorie: senza ore il lavoro si salva, dopo un avviso (Salva rapportino).
        // E "la tariffa oraria può essere zero": va scritta, ma zero vale.
        if (chiediTariffa && regole.tariffaFissa == null && (Numeri.leggi(tariffa) ?: -1.0) < 0.0) {
            e["tariffa"] = "Scrivi la tariffa oraria"
        }
        errori = e
        return e.isEmpty()
    }

    /** Il primo problema delle righe che si salvano, come lo direbbe il server ("Riga 2: scrivi il prezzo"). */
    private fun erroreRighe(l: List<RigaLavoro>, regole: Regole, conPrezzi: Boolean): String? {
        l.forEachIndexed { i, r ->
            val n = "Riga ${i + 1}: "
            val q = r.quantita ?: return@forEachIndexed
            if (q == 0.0) return@forEachIndexed
            if (q < 0) return n + "la quantità non può essere negativa"
            if (r.nome.isBlank() && r.codice.isBlank()) return n + "scrivi il prodotto o servizio"
            if (conPrezzi) {
                if (Righe.prezzoImposto(r.genere, regole) == null && r.prezzo == null) return n + "scrivi il prezzo"
                if ((r.prezzo ?: 0.0) < 0) return n + "il prezzo non può essere negativo"
                if (r.sconto < 0 || r.sconto > 100) return n + "lo sconto va da 0 a 100"
            }
        }
        return null
    }

    // ---- la copia su disco, se Android chiude l'app mentre si fa una foto ----

    fun aJson(): JSONObject = JSONObject()
        .put("nuovo", nuovo)
        .put("passo", passo)
        .put("tariffaToccata", tariffaToccata)
        .put("base", base.aJson())
        .put("rapportino", rapportino().aJson())
        .put("fotoNuove", JSONArray(fotoNuove.map { it.path }))

    companion object {
        fun daJson(o: JSONObject): ModuloStato {
            val base = Rapportino.daJson(o.getJSONObject("base"))
            val compilato = Rapportino.daJson(o.getJSONObject("rapportino"))
            return ModuloStato(compilato.copy(id = base.id, foto = base.foto, firma = base.firma, stato = base.stato),
                o.optBoolean("nuovo"), o.optBoolean("tariffaToccata"), o.optInt("passo", 1)).also { s ->
                // Si riparte dal rapportino com'era all'apertura, cosi' "cambiato"
                // vede le modifiche fatte prima della chiusura.
                s.base = base
                val fotoNuove = o.optJSONArray("fotoNuove")
                (0 until (fotoNuove?.length() ?: 0)).map { File(fotoNuove!!.getString(it)) }
                    .filter { it.exists() }
                    .forEach { s.fotoNuove.add(it) }
            }
        }
    }
}

/** 1.8.0: la riga nella sua schermata, coi campi da cui si parte. */
data class RigaAperta(val nuova: Boolean, val riga: RigaLavoro)

/** 1.4.0: l'indennità nella sua schermata: il posto nell'elenco del lavoro (-1 = nuova) e i campi da cui si parte. */
data class IndennitaAperta(val posizione: Int, val indennita: Indennita) {
    val nuova: Boolean get() = posizione < 0
}

/**
 * Il rapportino in corso (dal 06/11/2026 coi suoi lavori, [GiornataStato]), salvato su disco a ogni modifica.
 *
 * Fare la foto di uno scontrino apre la fotocamera, cioe' un'altra app, e su
 * un telefono con poca memoria Android puo' chiudere Wisper nel frattempo:
 * senza questa copia, al ritorno il rapportino a meta' sarebbe sparito. Il file
 * di prima (un modulo solo) si legge ancora: diventa un rapportino col lavoro aperto.
 */
class BozzaModulo(cartella: File) {
    private val file = File(cartella, "modulo-in-corso.json")

    fun esiste(): Boolean = file.exists()

    fun leggi(): GiornataStato? = runCatching { GiornataStato.daJson(JSONObject(file.readText())) }.getOrNull()

    fun scrivi(s: GiornataStato) {
        runCatching {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(s.aJson().toString())
            if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
        }
    }

    fun cancella() {
        file.delete()
    }
}
