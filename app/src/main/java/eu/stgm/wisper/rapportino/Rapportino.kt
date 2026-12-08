package eu.stgm.wisper.rapportino

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.UUID

/**
 * Un rapportino: una giornata di lavoro per un cliente.
 *
 * La prima parte sono i campi che si compilano. La seconda e' quello che sa
 * solo il foglio: il numero RAP/2026/0001, i conti fatti dallo script, la firma
 * e lo stato. Sul telefono quei campi arrivano quando il foglio ha risposto;
 * fino ad allora i conti si mostrano con [Calcolo], che fa la stessa formula.
 *
 * [idLocale] nasce sul telefono e non cambia mai: e' quello che permette al
 * foglio di riconoscere un rapportino gia' scritto, sia quando un invio si
 * ripete perche' la risposta si era persa, sia quando lo si riapre per
 * correggerlo.
 */
data class Rapportino(
    val idLocale: String,
    val data: LocalDate,
    val tecnico: String = "",
    val idCliente: String = "",
    val cliente: String = "",
    val idCommessa: String = "",
    val commessa: String = "",
    /**
     * Per una commessa nuova, nata qui: il codice che avra' (26ST047), deciso sul
     * telefono anche senza rete. Il foglio lo usa se e' ancora libero, altrimenti
     * le da' il primo libero e lo rimanda in idCommessa.
     */
    val codiceProposto: String = "",
    /**
     * Dal 03/11/2026 (progetti.md §2): il progetto della commessa. [idProgetto] l'id del server (vuoto se nessuno, o se e'
     * nato qui e non e' ancora arrivato: allora c'e' [progettoNuovo]); [progetto] il codice, [progettoDescrizione] e
     * [progettoIntestatoA] per mostrarlo ("ED-003 · Quadro QE1") e per il PDF.
     */
    val idProgetto: String = "",
    val progetto: String = "",
    val progettoDescrizione: String = "",
    val progettoIntestatoA: String = "",
    val progettoNuovo: ProgettoNuovo? = null,
    /**
     * 08/12/2026 (rapportino-lavori.md §10): la prestazione della commessa a cui si riferisce il lavoro, facoltativa.
     * [idPrestazione] l'id del server (vuoto = nessuna, o nata qui e non ancora arrivata: allora c'e' [prestazioneNuova]);
     * [prestazione] il nome, per mostrarla. [prestazioneNota] e' falso per un lavoro letto da una copia o da un server di
     * prima, che non sa niente della prestazione: allora non si manda, e il server tiene quella che il lavoro aveva.
     */
    val idPrestazione: String = "",
    val prestazione: String = "",
    val prestazioneNuova: PrestazioneNuova? = null,
    val prestazioneNota: Boolean = true,
    val ticket: String = "",
    val luogo: String = "",
    val descrizione: String = "",
    val oreLavoro: Double = 0.0,
    val oreExtra: Double = 0.0,
    val oreViaggio: Double = 0.0,
    val km: Double = 0.0,
    val spese: Double = 0.0,
    val noteSpese: String = "",
    /** La tariffa scritta nel rapportino. Null per i gruppi a tariffa fissa: la decide il foglio. */
    val tariffa: Double? = null,
    /** Note per se'. Non finiscono mai sul PDF del cliente. */
    val noteInterne: String = "",

    // ---- dal foglio ----
    val id: String = "",
    val gruppo: String = "",
    val foto: List<FileRemoto> = emptyList(),
    val firma: FileRemoto? = null,
    val firmatario: String = "",
    val firmatoIl: String = "",
    val stato: Stato = Stato.BOZZA,
    /** I conti dello script. Null finche' il foglio non ha risposto. */
    val conto: Conto? = null,
    val modificato: String = "",
    /** "2026-10-15T17:30:00" quando e' stato segnato inviato; vuoto se non lo e'. */
    val inviatoIl: String = "",
    val fatturatoIl: String = "",
    /** Quando il foglio ha scritto la riga la prima volta. */
    val creato: String = "",
    /**
     * Quanto costava un'ora quando il foglio ha fatto il conto (per il margine
     * delle commesse). Null = non scritto: vale quello di oggi.
     */
    val costoOrario: Double? = null,
    /**
     * Dalla fase 3 (§14.7): "" (non serve) | "da_approvare" | "approvato" |
     * "respinto". Gli stati di sempre non cambiano; uno da approvare non si manda
     * al cliente finche' non e' approvato.
     */
    val statoApprovazione: String = "",
    /** Il motivo del rifiuto, se e' respinto. */
    val motivoRifiuto: String = "",
    /**
     * Fase 5 (§16.2): il ticket di cui e' il rapportino. [idTicket] e' l'id interno
     * del server; [idLocaleTicket] quello di un ticket nato sul telefono e non ancora
     * partito. [numeroTicket] il numero (TK/2026/0014) per la pillola: il campo
     * [ticket] resta il testo di sempre, stampato nel PDF (lo riempie il server).
     */
    val idTicket: String = "",
    val idLocaleTicket: String = "",
    val numeroTicket: String = "",
    /** "Nel contratto CA/2026/002" o "Non si fattura" per un ticket chiuso così, se no vuoto. */
    val nonSiFattura: String = "",
    /**
     * Fase 6 (§3.9, §7.8): gli strumenti usati, con lo stato della taratura del giorno
     * del rapportino. Null = non toccati (non si mandano: il server non cambia niente);
     * una lista (anche vuota) si manda intera.
     */
    val strumenti: List<StrumentoUsato>? = null,
    /** Fase 6: l'incarico dell'esterno (lo mette il server). */
    val idIncarico: String = "",
    /** Fase 7 (fase7.md §10.4): "" firmato sul telefono o col foglio, "portale" firmato nel portale, e da chi. */
    val firmaModo: String = "",
    val firmaReferente: String = "",
    /** Fase 7: pubblicato nel portale, da firmare là, visto dal cliente (e l'id della pubblicazione, se il server lo manda). */
    val portalePubblicato: Boolean = false,
    val portaleDaFirmare: Boolean = false,
    val portaleVistoIl: String = "",
    val portaleId: String = "",
    /**
     * Dal 06/11/2026 (docs/gestionale/rapportino-lavori.md) questa riga e' un **lavoro**: il rapportino e' la giornata
     * coi suoi lavori. [idGiornata] il numero del rapportino (RAP/2026/0153, lo da' il server: per le righe di prima e'
     * il loro id), [idLocaleGiornata] quello nato sul telefono ("G-...", finche' il server non ha risposto), [posizione]
     * l'ordine nel rapportino (1, 2...; 0 = non detto).
     */
    val idGiornata: String = "",
    val idLocaleGiornata: String = "",
    val posizione: Int = 0,
    /**
     * 1.4.0 (servizi.md §2): le indennità del lavoro. Null = non conosciute (un server o una copia di prima che non le
     * manda): allora non si mandano, e il server tiene quelle che il lavoro aveva (anche fatte dal computer). Un elenco
     * (anche vuoto) si manda intero: è quello letto, con le modifiche fatte qui.
     */
    val indennita: List<Indennita>? = null,
    /**
     * 1.8.0 (invoice.md §1): le righe del lavoro (le ore, i km, le indennità e tutto quello che ha un prezzo). Null = non
     * conosciute (una copia o un rapportino in coda della versione di prima): allora non si mandano e il server le rifà dai
     * campi di sempre. Un elenco (anche vuoto) si manda intero e vince su ore, tariffa, km e indennità.
     */
    val righe: List<RigaLavoro>? = null,
) {
    /** Da inviare: scritto e non ancora mandato (il FIRMATO di prima vale come Da inviare: la firma non c'e' piu'). */
    val daInviare: Boolean get() = stato == Stato.BOZZA || stato == Stato.FIRMATO

    /** Ha un progetto (scelto, o nato qui e ancora in coda). */
    val conProgetto: Boolean get() = idProgetto.isNotBlank() || progettoNuovo != null

    /** Ha una prestazione (scelta, o nata qui e ancora in coda). */
    val conPrestazione: Boolean get() = idPrestazione.isNotBlank() || prestazioneNuova != null

    /** Il nome della prestazione del lavoro, o vuoto senza. */
    val nomePrestazione: String
        get() = prestazioneNuova?.takeIf { idPrestazione.isBlank() }?.nome ?: prestazione

    /** "ED-003 · Quadro QE1", o vuoto senza progetto. */
    val etichettaProgetto: String
        get() = progettoNuovo?.takeIf { idProgetto.isBlank() }?.let { Progetto.etichetta(it.codice, it.descrizione) }
            ?: Progetto.etichetta(progetto, progettoDescrizione)

    /** Il rapportino e' di un ticket (anche nato senza rete). */
    val conTicket: Boolean get() = idTicket.isNotBlank() || idLocaleTicket.isNotBlank()

    /** La chiave del ticket per le azioni del server: l'id, o l'idLocale di uno nato senza rete. */
    val chiaveTicket: String get() = idTicket.ifBlank { idLocaleTicket }

    /** La pillola dell'elenco: "Da approvare", "Respinto: motivo", o null. */
    val pillolaApprovazione: String?
        get() = when (statoApprovazione) {
            "da_approvare" -> "Da approvare"
            "respinto" -> if (motivoRifiuto.isBlank()) "Respinto" else "Respinto: $motivoRifiuto"
            else -> null
        }

    /**
     * Fatturato: il lavoro non si tocca piu'. Dal 13/11/2026 (Andrea: "anche dopo averlo inviato devi poterlo modificare
     * liberamente") un lavoro Inviato si cambia come gli altri: se cambia torna Da inviare ([Giornate.dopoLaModifica]).
     */
    val bloccato: Boolean get() = stato in Stato.BLOCCATI

    val oreTotali: Double get() = oreLavoro + oreExtra + oreViaggio

    /**
     * 21/11/2026 (Andrea): le ore non sono mai obbligatorie (dal 13/11 lo erano solo senza indennita'). Un lavoro senza ore
     * si salva e si manda, ma prima lo dice un avviso ([Giornate.nuoviSenzaOre], [Giornate.fraseSenzaOre]).
     */
    val senzaOre: Boolean get() = oreTotali <= 0.0

    /** I campi che si compilano, senza quello che aggiunge il foglio: per capire se e' cambiato qualcosa. */
    fun soloCompilato(): Rapportino = Rapportino(
        idLocale = idLocale, data = data, tecnico = tecnico, idCliente = idCliente,
        cliente = cliente, idCommessa = idCommessa, commessa = commessa, codiceProposto = codiceProposto,
        idProgetto = idProgetto, progettoNuovo = progettoNuovo?.takeIf { idProgetto.isBlank() }, ticket = ticket,
        idPrestazione = idPrestazione, prestazione = nomePrestazione, prestazioneNuova = prestazioneNuova?.takeIf { idPrestazione.isBlank() },
        prestazioneNota = prestazioneNota,
        luogo = luogo, descrizione = descrizione, oreLavoro = oreLavoro, oreExtra = oreExtra,
        oreViaggio = oreViaggio, km = km, spese = spese, noteSpese = noteSpese,
        tariffa = tariffa, noteInterne = noteInterne,
        idTicket = idTicket, idLocaleTicket = idLocaleTicket, numeroTicket = numeroTicket,
        strumenti = strumenti,
        // L'importo del server non e' una cosa compilata: due elenchi uguali coi conti fatti o no sono lo stesso elenco.
        // 1.8.0: con le righe contano le righe (ore, km e indennita' vengono da loro).
        indennita = if (righe != null) null else indennita?.map { it.copy(importoServer = null) },
        righe = righe?.map { it.senzaServer() },
    )

    /** Quello che si manda allo script con "salvaRapportino". */
    fun perIlFoglio(): JSONObject = JSONObject()
        .put("idLocale", idLocale)
        .put("id", id)
        .put("data", data.format(ISO))
        .put("tecnico", tecnico)
        .put("idCliente", idCliente)
        .put("cliente", cliente)
        .put("idCommessa", idCommessa)
        .put("commessa", commessa)
        .put("codiceProposto", codiceProposto)
        .put("ticket", ticket)
        .put("luogo", luogo)
        .put("descrizione", descrizione)
        .put("oreLavoro", oreLavoro)
        .put("oreExtra", oreExtra)
        .put("oreViaggio", oreViaggio)
        .put("km", km)
        .put("spese", spese)
        .put("noteSpese", noteSpese)
        .put("tariffa", tariffa ?: JSONObject.NULL)
        .put("noteInterne", noteInterne)
        .apply {
            // Fase 5: l'id del ticket se il server lo conosce, se no l'idLocale del ticket nato qui.
            if (idTicket.isNotBlank()) put("idTicket", PonteServer.idJson(idTicket))
            else if (idLocaleTicket.isNotBlank()) put("idLocaleTicket", idLocaleTicket)
            // Fase 6: l'elenco intero degli strumenti, solo se è stato toccato (§17.13).
            strumenti?.let { l -> put("strumenti", JSONArray().apply { l.forEach { put(it.perServer()) } }) }
            // 03/11/2026: il progetto scelto, o quello nato qui (progettoNuovo). Il server toglie il progetto a un rapportino
            // salvato senza: per questo l'id parte sempre, anche con la funzione Progetti spenta.
            if (idProgetto.isNotBlank()) put("idProgetto", PonteServer.idJson(idProgetto))
            else progettoNuovo?.let { put("progettoNuovo", it.aJson()) }
            // 08/12/2026 (rapportino-lavori.md §10): la prestazione parte sempre (null = Senza prestazione: il server la
            // toglie), o quella nata qui. Solo un lavoro che non la conosce (una copia di prima) non la manda.
            if (prestazioneNota) {
                put("idPrestazione", if (idPrestazione.isNotBlank()) PonteServer.idJson(idPrestazione) else JSONObject.NULL)
                if (idPrestazione.isBlank()) prestazioneNuova?.let { put("prestazioneNuova", it.aJson()) }
            }
            // 1.4.0: l'elenco intero delle indennità, se conosciuto (anche vuoto: si sono tolte tutte).
            // 1.8.0: le righe intere, se conosciute: con le righe il server ignora ore, tariffa, km e indennità.
            if (righe != null) {
                remove("indennita")
                put("righe", JSONArray().apply { righe.forEach { put(it.perServer()) } })
            } else indennita?.let { l -> put("indennita", JSONArray().apply { l.forEach { put(it.perServer()) } }) }
        }

    /** Tutto, per le copie sul telefono (coda e ultimo elenco letto). */
    fun aJson(): JSONObject = perIlFoglio()
        .put("foto", JSONArray().apply { foto.forEach { put(it.aJson()) } })
        .put("firma", firma?.aJson() ?: JSONObject.NULL)
        .put("firmatario", firmatario)
        .put("firmatoIl", firmatoIl)
        .put("stato", stato.name)
        .put("modificato", modificato)
        .put("inviatoIl", inviatoIl)
        .put("fatturatoIl", fatturatoIl)
        .put("creato", creato)
        .put("costoOrario", costoOrario ?: JSONObject.NULL)
        .put("statoApprovazione", statoApprovazione)
        .put("motivoRifiuto", motivoRifiuto)
        .put("idLocaleTicket", idLocaleTicket)
        .put("numeroTicket", numeroTicket)
        .put("nonSiFattura", nonSiFattura)
        .put("idIncarico", idIncarico)
        .put("firmaModo", firmaModo)
        .put("firmaReferente", firmaReferente)
        .put("portale", JSONObject().put("pubblicato", portalePubblicato).put("daFirmare", portaleDaFirmare).put("vistoIl", portaleVistoIl).put("pubblicazione", portaleId))
        .put("progetto", progetto).put("progettoDescrizione", progettoDescrizione).put("progettoIntestatoA", progettoIntestatoA)
        .put("prestazione", prestazione)
        .put("idGiornata", idGiornata).put("idLocaleGiornata", idLocaleGiornata).put("posizione", posizione)
        .apply {
            // Sul telefono il progetto nato qui resta anche dopo che il server l'ha creato (finché non arriva la risposta).
            progettoNuovo?.let { if (!has("progettoNuovo")) put("progettoNuovo", it.aJson()) }
            prestazioneNuova?.let { if (!has("prestazioneNuova")) put("prestazioneNuova", it.aJson()) }
            // Sul telefono gli strumenti restano interi (nome, matricola, stato di quel giorno).
            strumenti?.let { l -> put("strumenti", JSONArray().apply { l.forEach { put(it.aJson()) } }) }
            // Sul telefono le indennità tengono anche l'importo.
            indennita?.let { l -> put("indennita", JSONArray().apply { l.forEach { put(it.aJson()) } }) }
            // 1.8.0: le righe coi loro Tot. IE e Tot. IC.
            righe?.let { l -> put("righe", JSONArray().apply { l.forEach { put(it.aJson()) } }) }
            if (idTicket.isNotBlank() && !has("idTicket")) put("idTicket", PonteServer.idJson(idTicket))
            conto?.let {
                put("oreTotali", it.oreTotali)
                put("compensoOre", it.compensoOre)
                put("rimborsoKm", it.rimborsoKm)
                put("totale", it.totale)
                put("tariffaApplicata", it.tariffa)
                put("euroKm", it.euroKm)
                put("pagaViaggio", it.pagaViaggio)
                put("kmRimborsati", it.kmRimborsati)
                put("maggExtra", it.maggExtra)
                put("importoIndennita", it.indennita)
            }
        }

    companion object {
        val ISO: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE

        fun nuovo(tecnico: String, oggi: LocalDate = LocalDate.now()) = Rapportino(
            idLocale = nuovoIdLocale(),
            data = oggi,
            tecnico = tecnico,
        )

        fun nuovoIdLocale(): String = "W-" + UUID.randomUUID().toString().replace("-", "").take(16)

        /**
         * Da JSON: sia la risposta dello script sia le copie sul telefono.
         *
         * Lo script manda i conti con i loro nomi (tariffa = quella applicata);
         * le copie locali li hanno sotto "tariffaApplicata", perche' "tariffa"
         * li' e' quella scritta a mano. Si capisce dalla presenza di "totale".
         */
        fun daJson(o: JSONObject, dalFoglio: Boolean = false): Rapportino {
            val haConto = o.has("totale") && !o.isNull("totale")
            val tariffaApplicata = when {
                dalFoglio -> o.numero("tariffa")
                else -> o.numero("tariffaApplicata")
            }
            val conto = if (haConto) Conto(
                oreTotali = o.numero("oreTotali") ?: 0.0,
                tariffa = tariffaApplicata ?: 0.0,
                compensoOre = o.numero("compensoOre") ?: 0.0,
                rimborsoKm = o.numero("rimborsoKm") ?: 0.0,
                totale = o.numero("totale") ?: 0.0,
                euroKm = o.numero("euroKm") ?: 0.0,
                pagaViaggio = o.optBoolean("pagaViaggio", false),
                kmRimborsati = o.optBoolean("kmRimborsati", true),
                maggExtra = o.numero("maggExtra") ?: 0.0,
                // 1.4.0: la somma delle indennità (un server di prima non la manda: 0).
                indennita = o.numero("importoIndennita") ?: 0.0,
            ) else null
            val id = o.testo("id")
            return Rapportino(
                // I rapportini del primo Wisper non hanno idLocale: li si
                // riconosce dal numero, e alla prima modifica ne prendono uno.
                idLocale = o.testo("idLocale").ifBlank { if (id.isNotBlank()) "R-$id" else nuovoIdLocale() },
                data = runCatching { LocalDate.parse(o.testo("data"), ISO) }.getOrDefault(LocalDate.now()),
                tecnico = o.testo("tecnico"),
                idCliente = o.testo("idCliente"),
                cliente = o.testo("cliente"),
                idCommessa = o.testo("idCommessa"),
                commessa = o.testo("commessa"),
                codiceProposto = o.testo("codiceProposto"),
                idProgetto = o.testo("idProgetto"),
                progetto = o.testo("progetto"),
                progettoDescrizione = o.testo("progettoDescrizione"),
                progettoIntestatoA = o.testo("progettoIntestatoA"),
                progettoNuovo = ProgettoNuovo.daJson(o.optJSONObject("progettoNuovo")),
                idPrestazione = o.testo("idPrestazione"),
                prestazione = o.testo("prestazione"),
                prestazioneNuova = PrestazioneNuova.daJson(o.optJSONObject("prestazioneNuova")),
                // Un server o una copia di prima non hanno il campo: allora la prestazione non e' conosciuta.
                prestazioneNota = o.has("idPrestazione") || o.has("prestazioneNuova"),
                ticket = o.testo("ticket"),
                luogo = o.testo("luogo"),
                descrizione = o.testo("descrizione"),
                oreLavoro = o.numero("oreLavoro") ?: 0.0,
                oreExtra = o.numero("oreExtra") ?: 0.0,
                oreViaggio = o.numero("oreViaggio") ?: 0.0,
                km = o.numero("km") ?: 0.0,
                spese = o.numero("spese") ?: 0.0,
                noteSpese = o.testo("noteSpese"),
                // Dal foglio la tariffa e' sempre quella applicata: riaprendo un
                // rapportino privato la si ritrova scritta nel campo.
                // 21/11/2026: anche zero (la tariffa puo' essere zero); senza il permesso dei soldi il server non la manda (null).
                tariffa = if (dalFoglio) tariffaApplicata?.takeIf { it >= 0 } else o.numero("tariffa"),
                noteInterne = o.testo("noteInterne"),
                id = id,
                gruppo = o.testo("gruppo"),
                foto = o.optJSONArray("foto").oggetti().map(FileRemoto::daJson).filter { it.id.isNotBlank() },
                firma = o.optJSONObject("firma")?.let(FileRemoto::daJson)?.takeIf { it.id.isNotBlank() },
                firmatario = o.testo("firmatario"),
                firmatoIl = o.testo("firmatoIl"),
                stato = Stato.da(o.testo("stato")),
                conto = conto,
                modificato = o.testo("modificato"),
                inviatoIl = o.testo("inviatoIl"),
                fatturatoIl = o.testo("fatturatoIl"),
                creato = o.testo("creato"),
                costoOrario = o.numero("costoOrario"),
                statoApprovazione = o.testo("statoApprovazione"),
                motivoRifiuto = o.testo("motivoRifiuto"),
                idTicket = o.testo("idTicket"),
                idLocaleTicket = o.testo("idLocaleTicket"),
                numeroTicket = o.testo("numeroTicket"),
                nonSiFattura = o.testo("nonSiFattura"),
                strumenti = if (o.has("strumenti") && !o.isNull("strumenti")) StrumentoUsato.lista(o.optJSONArray("strumenti")) else null,
                idIncarico = o.testo("idIncarico"),
                firmaModo = o.testo("firmaModo"),
                firmaReferente = o.testo("firmaReferente"),
                portalePubblicato = o.optJSONObject("portale")?.vero("pubblicato") == true,
                portaleDaFirmare = o.optJSONObject("portale")?.vero("daFirmare") == true,
                portaleVistoIl = o.optJSONObject("portale")?.testo("vistoIl").orEmpty(),
                portaleId = o.optJSONObject("portale")?.primoTesto("pubblicazione", "id", "idPubblicazione").orEmpty(),
                idGiornata = o.testo("idGiornata"),
                idLocaleGiornata = o.testo("idLocaleGiornata"),
                posizione = o.numero("posizione")?.toInt() ?: 0,
                indennita = if (o.has("indennita") && !o.isNull("indennita")) Indennita.lista(o.optJSONArray("indennita")) else null,
                righe = if (o.has("righe") && !o.isNull("righe")) RigaLavoro.lista(o.optJSONArray("righe")) else null,
            )
        }
    }

    /**
     * Il rapportino nella forma esatta in cui lo manda lo script (rapportinoDaRiga):
     * e' quella che leggono i PDF di pc/ui/documenti.js, quindi i nomi dei campi
     * non si cambiano. "tariffa" qui e' quella applicata, come sul foglio.
     *
     * @param conto quello del foglio, o quello ricalcolato sul telefono se il
     *        rapportino e' cambiato qui e non e' ancora partito.
     * @param fotoInAttesa gli id delle foto ancora sul telefono: Dati.file() le
     *        trova in locale, cosi' il PDF le ha anche senza rete.
     * @param firmaInAttesa l'id della firma ancora sul telefono, se c'e'.
     */
    fun comeDalFoglio(
        conto: Conto? = this.conto,
        fotoInAttesa: List<String> = emptyList(),
        firmaInAttesa: String? = null,
    ): JSONObject = JSONObject()
        .put("id", id)
        .put("idLocale", idLocale)
        .put("data", data.format(ISO))
        .put("tecnico", tecnico)
        .put("idCliente", idCliente)
        .put("cliente", cliente)
        .put("gruppo", gruppo)
        .put("idCommessa", idCommessa)
        .put("commessa", commessa)
        // 03/11/2026 (progetti.md §4.7): la riga Progetto del PDF (codice e descrizione) e, se c'è, Intestato a.
        .put("idProgetto", idProgetto.takeIf { it.isNotBlank() }?.let { PonteServer.idJson(it) } ?: JSONObject.NULL)
        .put("progetto", progetto.ifBlank { progettoNuovo?.codice.orEmpty() })
        .put("progettoDescrizione", progettoDescrizione.ifBlank { progettoNuovo?.descrizione.orEmpty() })
        .put("progettoIntestatoA", progettoIntestatoA.ifBlank { progettoNuovo?.intestatoA.orEmpty() })
        // 08/12/2026 (rapportino-lavori.md §10): la prestazione del lavoro, per i modelli che la vogliono.
        .put("idPrestazione", idPrestazione.takeIf { it.isNotBlank() }?.let { PonteServer.idJson(it) } ?: JSONObject.NULL)
        .put("prestazione", nomePrestazione)
        .put("ticket", ticket)
        .put("luogo", luogo)
        .put("descrizione", descrizione)
        .put("oreLavoro", oreLavoro)
        .put("oreExtra", oreExtra)
        .put("oreViaggio", oreViaggio)
        .put("oreTotali", conto?.oreTotali ?: oreTotali)
        .put("km", km)
        .put("spese", spese)
        .put("noteSpese", noteSpese)
        .put("foto", JSONArray().apply {
            foto.forEach { put(it.aJson()) }
            fotoInAttesa.forEach { put(FileRemoto(it, "").aJson()) }
        })
        .put("tariffa", conto?.tariffa ?: tariffa ?: 0.0)
        .put("pagaViaggio", conto?.pagaViaggio ?: false)
        .put("kmRimborsati", conto?.kmRimborsati ?: true)
        .put("euroKm", conto?.euroKm ?: 0.0)
        .put("maggExtra", conto?.maggExtra ?: 0.0)
        .put("compensoOre", conto?.compensoOre ?: 0.0)
        .put("rimborsoKm", conto?.rimborsoKm ?: 0.0)
        .put("totale", conto?.totale ?: 0.0)
        .put("costoOrario", costoOrario ?: JSONObject.NULL)
        .put("noteInterne", noteInterne)
        .put("firma", (firmaInAttesa?.let { FileRemoto(it, "") } ?: firma)?.aJson() ?: JSONObject.NULL)
        .put("firmatario", firmatario)
        .put("firmatoIl", firmatoIl)
        .put("stato", stato.name)
        .put("inviatoIl", inviatoIl)
        .put("fatturatoIl", fatturatoIl)
        .put("creato", creato)
        .put("modificato", modificato)
        // Fase 6 (§3.9): la riga Strumenti del PDF la fa pc/ui/documenti.js, solo quando ce ne sono.
        .put("strumenti", JSONArray().apply { strumenti.orEmpty().forEach { put(it.aJson()) } })
        // 1.4.0 (servizi.md §2): le indennità sotto il lavoro, col loro importo (dentro l'importo del lavoro). Dalla 1.8.0
        // (invoice.md §1.7) con le righe sono le righe "altro", nella stessa forma: i modelli RAP-01/02/03 restano come sono.
        .put("indennita", JSONArray().apply { (if (righe != null) Righe.comeIndennita(righe) else indennita.orEmpty()).forEach { put(it.aJson()) } })
        .put("importoIndennita", conto?.indennita ?: if (righe != null) Righe.colonne(righe, tariffa).importoAltre else Servizi.somma(indennita))
        .apply { righe?.let { l -> put("righe", JSONArray().apply { l.filter { it.conQuantita }.forEach { put(it.aJson()) } }) } }
        // 06/11/2026: il rapportino del lavoro (la colonna N° del riepilogo) e il posto nel rapportino.
        .put("idGiornata", idGiornata.ifBlank { id })
        .put("numero", idGiornata.ifBlank { id })
        .put("posizione", posizione)
}

/** I conti di un rapportino, come li ha fatti il foglio o [Calcolo] sul telefono. */
data class Conto(
    val oreTotali: Double,
    val tariffa: Double,
    val compensoOre: Double,
    val rimborsoKm: Double,
    val totale: Double,
    val euroKm: Double = 0.0,
    val pagaViaggio: Boolean = false,
    val kmRimborsati: Boolean = true,
    val maggExtra: Double = 0.0,
    /** 1.4.0: la somma delle indennità del lavoro (importoIndennita), già dentro [totale]. */
    val indennita: Double = 0.0,
)

/** Un file su Drive: la foto di uno scontrino o una firma. */
data class FileRemoto(val id: String, val url: String) {
    fun aJson(): JSONObject = JSONObject().put("id", id).put("url", url)

    companion object {
        fun daJson(o: JSONObject) = FileRemoto(o.testo("id"), o.testo("url"))

        /**
         * L'id di un file dal suo indirizzo: quello del server ("/file/<id>") o
         * quello di Drive dei rapportini di prima (.../d/<id>/view), come idDaUrl() nello script.
         */
        fun idDaUrl(url: String?): String {
            val u = url.orEmpty()
            return (Regex("""/file/([A-Za-z0-9_-]+)""").find(u) ?: Regex("""/d/([A-Za-z0-9_-]{10,})""").find(u)
                ?: Regex("""[?&]id=([A-Za-z0-9_-]{10,})""").find(u))
                ?.groupValues?.get(1).orEmpty()
        }
    }
}

enum class Stato(val etichetta: String) {
    // 06/11/2026: niente piu' firma. BOZZA e il FIRMATO di prima sono tutti e due "Da inviare".
    BOZZA("Da inviare"),
    FIRMATO("Da inviare"),
    INVIATO("Inviato"),
    FATTURATO("Fatturato"),
    ANNULLATO("Annullato");

    companion object {
        val BLOCCATI = setOf(FATTURATO)

        fun da(testo: String?): Stato =
            entries.firstOrNull { it.name.equals(testo?.trim(), ignoreCase = true) } ?: BOZZA
    }
}

// ---- piccoli aiuti per org.json, che con i null e' scomodo ----

internal fun JSONObject.testo(campo: String): String =
    if (!has(campo) || isNull(campo)) "" else optString(campo).trim()

internal fun JSONObject.numero(campo: String): Double? {
    if (!has(campo) || isNull(campo)) return null
    val v = opt(campo)
    return when (v) {
        is Number -> v.toDouble()
        is String -> Numeri.leggi(v)
        else -> null
    }?.takeIf { !it.isNaN() }
}

/** "2026-10-15" (anche "2026-10-15T..."), o null se vuota o non valida. */
internal fun JSONObject.data(campo: String): LocalDate? =
    testo(campo).takeIf { it.length >= 10 }?.let { runCatching { LocalDate.parse(it.take(10), Rapportino.ISO) }.getOrNull() }

internal fun JSONObject.booleanoONull(campo: String): Boolean? =
    if (!has(campo) || isNull(campo)) null else optBoolean(campo)

internal fun JSONArray?.oggetti(): List<JSONObject> {
    if (this == null) return emptyList()
    return (0 until length()).mapNotNull { optJSONObject(it) }
}
