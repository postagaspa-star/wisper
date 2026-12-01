@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package eu.stgm.wisper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.stgm.wisper.Dati
import eu.stgm.wisper.rapportino.Fiscalita
import eu.stgm.wisper.rapportino.PonteServer
import eu.stgm.wisper.rapportino.RegoleScadenze
import eu.stgm.wisper.rapportino.SchedaVoce
import eu.stgm.wisper.rapportino.VoceScadenza
import eu.stgm.wisper.rapportino.dataDi
import eu.stgm.wisper.rapportino.dataIt
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/*
 * Nuova spesa / Nuovo pagamento e il loro "Cambia" (fiscalita.md): i campi nell'ordine
 * della mappa. Categoria, anno di riferimento, tipologia, descrizione (può restare vuota:
 * si propone da sola), importo, data del documento col documento, scadenza e scadenza
 * periodica, data del pagamento con la quietanza. Sotto, richiuso, "Altro": promemoria,
 * dati per pagare, a chi, note. Niente conto e niente "come si è pagato": qui si paga
 * senza la banca. I documenti scelti si caricano dopo il salvataggio. Salva si nasconde a
 * tastiera aperta, come negli altri moduli.
 */

/** Il modulo di una voce di Fiscalità: [id] nullo per una nuova (nella parte [sezione]). */
@Composable
fun SchermataModuloFiscale(dati: Dati, nav: Navigatore, sezione: String, id: String?) {
    val c = W.colori
    if (id == null) {
        ModuloFiscale(dati, nav, if (sezione == Fiscalita.TASSE) Fiscalita.TASSE else Fiscalita.SPESE, null)
        return
    }
    var giro by remember { mutableStateOf(0) }
    val lettura = rememberLettura(id, giro) { dati.fase4.scadenze.scheda(id) }
    val letta = (lettura as? Lettura.Pronta)?.dato
    // Un'entrata attesa ha il suo modulo in Banche.
    LaunchedEffect(letta?.voce?.id) { if (letta != null && !letta.voce.fiscale) { nav.indietro(); nav.vai("banche-voce-modifica/$id") } }
    if (letta != null && letta.voce.fiscale) ModuloFiscale(dati, nav, letta.voce.sezione, letta)
    else Column(Modifier.fillMaxSize().background(c.fondo).padding(MarginePagina), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Testata(onIndietro = { nav.indietro() }, chiudi = true)
        TitoloPagina("Cambia")
        if (lettura is Lettura.Errore) SchedaErrore(lettura.messaggio) { giro++ } else { Segnaposto(120.dp); Segnaposto(200.dp) }
    }
}

/** Il documento (o la quietanza) accanto alla sua data: quello scelto si vede col nome e si può togliere; si carica al salvataggio. */
@Composable
private fun CampoAllegato(etichetta: String, scelto: DocumentoScelto?, gia: Int, onAllega: () -> Unit, onTogli: () -> Unit, modifier: Modifier = Modifier) {
    val c = W.colori
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(etichetta, style = Testi.secondarioGrande.copy(fontWeight = FontWeight.Bold), color = c.testo)
        if (scelto != null) Row(
            Modifier.fillMaxWidth().heightIn(min = 54.dp).clip(RoundedCornerShape(16.dp)).background(c.foglio).border(1.5.dp, c.bordoCampo, RoundedCornerShape(16.dp)).padding(start = 16.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(if (scelto.mime.startsWith("image/")) Icone.immagine else Icone.documento, null, tint = c.tenue, modifier = Modifier.size(18.dp))
            Text(RegoleScadenze.nomeFileInRiga(scelto.nome), style = Testi.testoGrande, color = c.testo, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onTogli).semantics { contentDescription = "Togli: $etichetta" }, contentAlignment = Alignment.Center) {
                Icon(Icone.chiudi, null, tint = c.tenue, modifier = Modifier.size(16.dp))
            }
        } else PulsanteBordo(if (gia > 0) "Allega un altro" else "Allega", onAllega, Modifier.fillMaxWidth(), icona = Icone.graffetta)
        if (gia > 0) Text(if (gia == 1) "Già allegato: 1" else "Già allegati: $gia", style = Testi.secondario, color = c.tenue)
    }
}

@Composable
private fun ModuloFiscale(dati: Dati, nav: Navigatore, sezione: String, scheda: SchedaVoce?) {
    val c = W.colori
    val avvisi = LocalAvvisi.current
    val scope = rememberCoroutineScope()
    val ana by dati.anagrafiche.collectAsStateWithLifecycle()
    val x0: VoceScadenza? = scheda?.voce
    val nuovo = x0 == null
    val oggi = remember { LocalDate.now() }
    val tasse = sezione == Fiscalita.TASSE

    var liste by remember { mutableStateOf(scheda?.fiscale ?: Fiscalita.LISTE) }
    var categoria by remember { mutableStateOf(x0?.categoria.orEmpty()) }
    var anno by remember { mutableStateOf(x0?.annoRiferimento?.toString().orEmpty()) }
    // Finché non lo si tocca, l'anno di riferimento è quello della data del documento.
    var annoToccato by remember { mutableStateOf(x0?.annoRiferimento != null) }
    var tipologia by remember { mutableStateOf(x0?.tipologia.orEmpty()) }
    // Una descrizione che è ancora quella proposta resta vuota: segue categoria, tipologia e anno.
    var descrizione by remember {
        mutableStateOf(x0?.descrizione.orEmpty().let { d -> if (x0 != null && d == Fiscalita.descrizioneProposta(sezione, x0.categoria, x0.tipologia, x0.annoRiferimento)) "" else d })
    }
    var importo by remember { mutableStateOf(importoNelCampo(x0?.importo)) }
    // Una voce nuova parte dalla data di oggi, come sul computer: di solito il documento si registra quando arriva.
    var dataDocumento by remember { mutableStateOf(if (x0 == null) oggi else dataDi(x0.dataDocumento)) }
    // Senza una scadenza scritta vale la data del documento.
    var scadenza by remember { mutableStateOf(x0?.let { v -> dataDi(v.scadenza)?.takeIf { v.dataDocumento.isBlank() || v.scadenza != v.dataDocumento } }) }
    var ripeti by remember { mutableStateOf(RegoleScadenze.ripetiDi(x0?.ricorrenza)) }
    var ogni by remember { mutableStateOf((x0?.ricorrenza?.ogni ?: 2).toString()) }
    var anni by remember { mutableStateOf(x0?.ricorrenza?.regola == "anni") }
    val conMovimento = x0?.pagatoConMovimento == true
    var dataPagamento by remember { mutableStateOf(x0?.let { v -> dataDi(v.dataPagamento)?.takeIf { v.pagatoFuori > 0 } }) }
    // "Importo pagato" si scrive solo se è diverso dall'importo.
    var importoPagato by remember { mutableStateOf(x0?.let { v -> v.pagatoFuori.takeIf { it > 0 && it != v.importo } }?.let { importoNelCampo(it) }.orEmpty()) }
    var documento by remember { mutableStateOf<DocumentoScelto?>(null) }
    var quietanza by remember { mutableStateOf<DocumentoScelto?>(null) }
    // I promemoria già messi valgono per un pagamento; una spesa personale nasce senza, come sul computer.
    var promemoria by remember { mutableStateOf(if (tasse) RegoleScadenze.PROMEMORIA_DI_BASE else emptyList()) }
    var beneficiario by remember { mutableStateOf(x0?.beneficiario.orEmpty()) }
    var iban by remember { mutableStateOf(x0?.iban.orEmpty()) }
    var causale by remember { mutableStateOf(x0?.causale.orEmpty()) }
    var pagopa by remember { mutableStateOf(x0?.avvisoPagopa.orEmpty()) }
    var link by remember { mutableStateOf(x0?.linkPagamento.orEmpty()) }
    var idSoggetto by remember { mutableStateOf(x0?.idSoggetto.orEmpty()) }
    var soggetto by remember { mutableStateOf(x0?.soggetto.orEmpty()) }
    var note by remember { mutableStateOf(x0?.note.orEmpty()) }

    var altroAperto by remember { mutableStateOf(false) }
    var errori by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var foglio by remember { mutableStateOf("") }
    var salvo by remember { mutableStateOf(false) }
    // Il ruolo del documento che si sta per scattare o scegliere: resta mentre la fotocamera è davanti.
    var ruoloScelto by rememberSaveable { mutableStateOf("iniziale") }

    // Le tipologie già usate nello studio: per una voce nuova si chiedono al server (la scheda le ha già).
    LaunchedEffect(Unit) {
        if (nuovo) dati.fase4.scadenze.fiscali(sezione, Fiscalita.Filtro.DA_FARE.segmento).onSuccess { liste = it.fiscale }
    }

    val (foto, file) = rememberSceltaDocumento(dati) { doc -> if (ruoloScelto == "quietanza") quietanza = doc else documento = doc }

    fun togliErrore(campo: String) { if (campo in errori) errori = errori - campo }

    val scelta = liste.categoria(sezione, categoria)
    val annoVisto = if (annoToccato) anno else Fiscalita.annoDiBase(dataDocumento, oggi).toString()
    // Senza categoria non c'è ancora niente da proporre (resterebbe il solo anno).
    val proposta = if (categoria.isBlank()) "" else Fiscalita.descrizioneProposta(sezione, categoria, tipologia, Fiscalita.leggiAnno(annoVisto)).let { p ->
        // Il nome della categoria viene dagli elenchi del server; se non lo conosce il telefono, resta quello.
        if (scelta != null && Fiscalita.nomeCategoria(sezione, categoria).isBlank()) listOf(scelta.nome, p).filter { it.isNotBlank() }.joinToString(" · ") else p
    }
    val allegati = scheda?.allegati.orEmpty()

    /** Dopo il salvataggio: i documenti scelti si caricano e si legano alla voce. Torna false se uno non è andato. */
    suspend fun caricaScelti(idVoce: String): Boolean {
        var bene = true
        for ((doc, ruolo) in listOf(documento to "iniziale", quietanza to "quietanza")) {
            if (doc == null) continue
            val r = dati.fase5.carica(doc.nome, doc.mime, doc.byte, per = "impegno", idFile = RegoleScadenze.idFileVoce(idVoce, System.nanoTime()))
                .mapCatching { f -> dati.fase4.scadenze.allega(idVoce, f.id, ruolo).getOrThrow() }
            if (r.isFailure) bene = false
        }
        return bene
    }

    fun manda(perRicorrenza: String?) {
        val regola = RegoleScadenze.regolaDi(ripeti, RegoleScadenze.leggiOgni(ogni) ?: 1, anni)
        val quando = scadenza ?: dataDocumento ?: dataPagamento
        val o = JSONObject()
            .put("verso", "uscita").put("sezione", sezione).put("categoria", categoria).put("tipologia", tipologia.trim())
            .put("annoRiferimento", Fiscalita.leggiAnno(annoVisto) ?: JSONObject.NULL)
            .put("descrizione", descrizione.trim())
            .put("importo", if (importo.isBlank()) JSONObject.NULL else importoScritto(importo))
            .put("dataDocumento", dataDocumento?.toString().orEmpty())
            .put("scadenza", quando?.toString().orEmpty())
            .put("beneficiario", beneficiario.trim()).put("iban", RegoleScadenze.ibanPulito(iban)).put("causale", causale.trim())
            .put("avvisoPagopa", RegoleScadenze.avvisoPulito(pagopa)).put("linkPagamento", link.trim())
            .put("idSoggetto", idSoggetto).put("note", note.trim())
        // Pagata con un movimento in Banche: il pagamento si cambia da lì, qui non si manda.
        if (!conMovimento) {
            o.put("dataPagamento", dataPagamento?.toString().orEmpty())
            if (dataPagamento != null && importoPagato.isNotBlank()) o.put("importoPagato", importoScritto(importoPagato))
        }
        // Una voce che non si ripeteva e continua a non ripetersi: la ricorrenza non si tocca.
        if (!(x0 != null && !x0.inSerie && regola == null)) {
            o.put("ricorrenza", if (regola == null) JSONObject.NULL else JSONObject().put("regola", regola.regola).put("ogni", regola.ogni).also { r -> x0?.ricorrenza?.fine?.takeIf { it.isNotBlank() }?.let { r.put("fine", it) } })
        }
        if (x0 != null) o.put("id", PonteServer.idJson(x0.id))
        else {
            o.put("tipo", if (tasse) "tributo" else "altro")
            // Una voce che nasce già pagata non ha bisogno dei promemoria della scadenza.
            o.put("promemoria", JSONArray().apply { if (dataPagamento == null) RegoleScadenze.ordina(promemoria).forEach { put(it.perServer()) } })
        }
        salvo = true
        scope.launch {
            dati.fase4.scadenze.salva(o, perRicorrenza)
                .onSuccess { r ->
                    val caricati = caricaScelti(r.voce.id)
                    RicordoFiscalita.giro++
                    RicordoBanche.giro++
                    val frase = when {
                        !caricati -> "Salvata, ma un documento non si è caricato: allegalo dalla scheda"
                        nuovo && r.periodi > 1 -> "Aggiunta: ${r.periodi} periodi nei prossimi 12 mesi"
                        nuovo -> if (tasse) "Pagamento aggiunto" else "Spesa aggiunta"
                        else -> "Salvata"
                    }
                    avvisi.mostra(frase)
                    nav.indietro()
                    if (nuovo) nav.vai("fiscalita-voce/${r.voce.id}")
                }
                .onFailure { avvisi.mostra(spiegaErrore2(it, "Non si è salvata: riprova")) }
            salvo = false
        }
    }

    fun salva() {
        if (salvo) return
        val e = LinkedHashMap<String, String>()
        if (categoria.isBlank()) e["categoria"] = "Scegli la categoria"
        if (Fiscalita.leggiAnno(annoVisto) == null) e["anno"] = "Anno di riferimento: quattro cifre"
        if (importo.isNotBlank() && importoScritto(importo) == null) e["importo"] = "Non è un importo"
        if (dataDocumento == null && scadenza == null && dataPagamento == null) e["dataDocumento"] = "Scrivi la data del documento o la scadenza"
        if (ripeti == RegoleScadenze.Ripeti.ALTRO && RegoleScadenze.leggiOgni(ogni) == null) e["ogni"] = RegoleScadenze.ERRORE_OGNI
        if (dataPagamento != null && !conMovimento) {
            if (importoPagato.isNotBlank() && (importoScritto(importoPagato) ?: 0.0) <= 0.0) e["importoPagato"] = "Non è un importo"
            else if (importoPagato.isBlank() && (importoScritto(importo) ?: 0.0) <= 0.0) e["importo"] = "Scrivi quanto hai pagato"
        }
        RegoleScadenze.erroreIban(iban)?.let { e["iban"] = it }
        RegoleScadenze.errorePagopa(pagopa)?.let { e["pagopa"] = it }
        RegoleScadenze.erroreLink(link)?.let { e["link"] = it }
        if (nuovo && dataPagamento == null) RegoleScadenze.errorePromemoria(promemoria)?.let { e["promemoria"] = it }
        errori = e
        if (e.isNotEmpty()) {
            if (listOf("iban", "pagopa", "link", "promemoria").any { it in e }) altroAperto = true
            avvisi.mostra(e.values.first())
            return
        }
        if (dati.esempio) { avvisi.mostra(SOLO_ESEMPIO); return }
        if (x0 != null && x0.inSerie) foglio = "serie" else manda(null)
    }

    val tastiera = WindowInsets.isImeVisible
    Box(Modifier.fillMaxSize().background(c.fondo)) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(MarginePagina).padding(bottom = if (tastiera) 24.dp else 120.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Testata(onIndietro = { nav.indietro() }, chiudi = true)
            TitoloPagina(if (nuovo) Fiscalita.nuova(sezione) else if (tasse) "Cambia il pagamento" else "Cambia la spesa")

            CampoDaScegliere("Categoria", scelta?.nome ?: "Nessuna", scelta == null, { foglio = "categoria" }, errore = errori["categoria"], modifier = Modifier.bersaglio("fiscale-categoria"))

            CampoTesto(annoVisto, { anno = it.filter(Char::isDigit).take(4); annoToccato = true; togliErrore("anno") }, "Anno di riferimento", Modifier.fillMaxWidth(), tastiera = KeyboardType.Number, errore = errori["anno"])

            if (scelta?.tipologieFisse == true) CampoDaScegliere("Tipologia", tipologia.ifBlank { "Nessuna" }, tipologia.isBlank(), { foglio = "tipologia" })
            else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CampoTesto(tipologia, { tipologia = it.take(80) }, "Tipologia", Modifier.fillMaxWidth())
                val usate = scelta?.tipologie.orEmpty().filter { !it.equals(tipologia.trim(), ignoreCase = true) }
                if (usate.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    usate.forEach { t -> Pillola(t, false, { tipologia = t }, altezza = 48.dp) }
                }
            }

            CampoTesto(descrizione, { descrizione = it }, "Descrizione", Modifier.fillMaxWidth().bersaglio("fiscale-descrizione"), segnaposto = proposta)

            CampoTesto(importo, { importo = it; togliErrore("importo") }, "Importo", Modifier.fillMaxWidth().bersaglio("fiscale-importo"), tastiera = KeyboardType.Decimal, suffisso = "€", errore = errori["importo"])

            CampoQuando("Data documento", dataDocumento?.let { dataIt(it.toString()) }, { foglio = "dataDocumento" }, Modifier.bersaglio("fiscale-data-documento"), onTogli = { dataDocumento = null }, errore = errori["dataDocumento"])
            CampoAllegato("Documento", documento, allegati.count { it.ruolo != "quietanza" }, { foglio = "allega-iniziale" }, { documento = null })

            CampoQuando("Scadenza", (scadenza ?: dataDocumento)?.let { dataIt(it.toString()) }, { foglio = "scadenza" }, onTogli = if (scadenza != null) ({ scadenza = null }) else null)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CampoDaScegliere("Scadenza periodica", ripeti.nome.removeSuffix("…"), ripeti == RegoleScadenze.Ripeti.MAI, { foglio = "ripeti" })
                if (ripeti == RegoleScadenze.Ripeti.ALTRO) Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
                    CampoTesto(ogni, { ogni = it.filter(Char::isDigit).take(3); togliErrore("ogni") }, "Ogni", Modifier.weight(1f), tastiera = KeyboardType.Number, errore = errori["ogni"])
                    Segmenti(listOf(false to "mesi", true to "anni"), anni, { anni = it }, Modifier.weight(1f))
                }
            }

            if (conMovimento) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Data pagamento", style = Testi.secondarioGrande.copy(fontWeight = FontWeight.Bold), color = c.testo)
                Text(dataIt(x0?.dataPagamento.orEmpty()) + " · Pagata con un movimento in Banche", style = Testi.testo, color = c.testo2)
            } else {
                CampoQuando("Data pagamento", dataPagamento?.let { dataIt(it.toString()) }, { foglio = "dataPagamento" }, Modifier.bersaglio("fiscale-data-pagamento"), onTogli = { dataPagamento = null; importoPagato = "" }, vuoto = "non pagata")
                if (dataPagamento != null) CampoTesto(
                    importoPagato, { importoPagato = it; togliErrore("importoPagato") }, "Importo pagato", Modifier.fillMaxWidth(), tastiera = KeyboardType.Decimal, suffisso = "€",
                    segnaposto = importo.ifBlank { "come l'importo" }, errore = errori["importoPagato"],
                )
            }
            CampoAllegato("Quietanza", quietanza, allegati.count { it.ruolo == "quietanza" }, { foglio = "allega-quietanza" }, { quietanza = null })

            ParteRichiudibile(
                "Altro",
                listOfNotNull(
                    if (nuovo && dataPagamento == null && promemoria.isNotEmpty()) Testo.quanti(promemoria.size, "promemoria", "promemoria") else null,
                    if (listOf(beneficiario, iban, causale, pagopa, link).any { it.isNotBlank() }) "dati per pagare" else null,
                    soggetto.takeIf { it.isNotBlank() }, if (note.isNotBlank()) "note" else null,
                ).joinToString(" · ").ifBlank { "promemoria, dati per pagare, note" },
                altroAperto, { altroAperto = !altroAperto },
            ) {
                if (nuovo && dataPagamento == null) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Promemoria", style = Testi.secondarioGrande.copy(fontWeight = FontWeight.Bold), color = c.testo)
                    EditorPromemoria(promemoria) { promemoria = it; togliErrore("promemoria") }
                    errori["promemoria"]?.let { Text(it, style = Testi.secondario, color = c.rossoTesto) }
                }
                CampoTesto(beneficiario, { beneficiario = it }, "Beneficiario", Modifier.fillMaxWidth())
                CampoTesto(iban, { iban = it.uppercase(); togliErrore("iban") }, "IBAN", Modifier.fillMaxWidth(),
                    errore = errori["iban"] ?: if (RegoleScadenze.ibanPulito(iban).length >= 15) RegoleScadenze.erroreIban(iban) else null)
                CampoTesto(causale, { causale = it }, "Causale", Modifier.fillMaxWidth())
                CampoTesto(pagopa, { pagopa = it; togliErrore("pagopa") }, "Avviso pagoPA", Modifier.fillMaxWidth(), tastiera = KeyboardType.Number, segnaposto = "18 cifre", errore = errori["pagopa"])
                CampoTesto(link, { link = it; togliErrore("link") }, "Link per pagare", Modifier.fillMaxWidth(), tastiera = KeyboardType.Uri, segnaposto = "https://", errore = errori["link"])
                CampoDaScegliere("A chi", soggetto.ifBlank { "Nessuno" }, idSoggetto.isBlank(), { foglio = "soggetto" })
                CampoTesto(note, { note = it }, "Note", Modifier.fillMaxWidth(), righe = 2)
            }
        }
        if (!tastiera) FondoConPulsante(Modifier.align(Alignment.BottomCenter), sopraBarra = false) {
            PulsantePrincipale(if (salvo) "Salvo…" else "Salva", ::salva, Modifier.bersaglio("fiscale-salva"), icona = Icone.spunta, abilitato = !salvo)
        }
    }

    when (foglio) {
        "categoria" -> FoglioScelta("Categoria", opzioniCategorie(liste, sezione, conTutte = false), categoria, { k ->
            if (k != categoria) {
                categoria = k
                // Una tipologia di un altro elenco fisso non vale più.
                val nuova = liste.categoria(sezione, k)
                if (nuova?.tipologieFisse == true && tipologia !in nuova.tipologie) tipologia = ""
            }
            togliErrore("categoria")
            foglio = ""
        }, { foglio = "" })
        "tipologia" -> FoglioScelta(
            "Tipologia", listOf(Triple("", "Nessuna", null as String?)) + scelta?.tipologie.orEmpty().map { Triple(it, it, null as String?) },
            tipologia, { tipologia = it; foglio = "" }, { foglio = "" },
        )
        "ripeti" -> FoglioScelta(
            "Scadenza periodica", RegoleScadenze.Ripeti.entries.map { Triple(it, it.nome, null as String?) },
            ripeti, { ripeti = it; togliErrore("ogni"); foglio = "" }, { foglio = "" },
        )
        "dataDocumento" -> FinestraGiorno(dataDocumento, { dataDocumento = it; togliErrore("dataDocumento"); foglio = "" }, { foglio = "" })
        "scadenza" -> FinestraGiorno(scadenza ?: dataDocumento, { scadenza = it; togliErrore("dataDocumento"); foglio = "" }, { foglio = "" })
        "dataPagamento" -> FinestraGiorno(dataPagamento, { dataPagamento = it; togliErrore("dataDocumento"); foglio = "" }, { foglio = "" })
        "soggetto" -> FoglioSceltaSoggetto(dati, ana, false, idSoggetto, { s -> idSoggetto = s?.id.orEmpty(); soggetto = s?.nome.orEmpty(); foglio = "" }, { foglio = "" })
        "allega-iniziale", "allega-quietanza" -> {
            val ruolo = if (foglio == "allega-quietanza") "quietanza" else "iniziale"
            FoglioFotoOFile(if (ruolo == "quietanza") "Allega la quietanza" else "Allega il documento", { foglio = "" }, onFoto = { ruoloScelto = ruolo; foglio = ""; foto() }, onFile = { ruoloScelto = ruolo; foglio = ""; file() })
        }
        "serie" -> FoglioSceltaSerie("Cambiare solo questo periodo?", { foglio = "" }) { per -> foglio = ""; manda(per) }
    }
}
