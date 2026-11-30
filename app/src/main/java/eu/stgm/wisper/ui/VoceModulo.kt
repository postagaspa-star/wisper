@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package eu.stgm.wisper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.stgm.wisper.Dati
import eu.stgm.wisper.rapportino.Anagrafiche
import eu.stgm.wisper.rapportino.Cliente
import eu.stgm.wisper.rapportino.FiltroFatture
import eu.stgm.wisper.rapportino.PonteServer
import eu.stgm.wisper.rapportino.RegoleScadenze
import eu.stgm.wisper.rapportino.RigaPromemoria
import eu.stgm.wisper.rapportino.SchedaVoce
import eu.stgm.wisper.rapportino.VoceScadenza
import eu.stgm.wisper.rapportino.dataDi
import eu.stgm.wisper.rapportino.dataIt
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/*
 * Nuova voce / Cambia la voce (scadenziario.md): una spesa o un'entrata con la sua
 * scadenza. L'importo può restare vuoto (la bolletta che non è ancora arrivata); la voce
 * può ripetersi; i promemoria si scelgono solo alla nascita (dopo, dalla scheda). I dati
 * per pagare e i collegamenti stanno in due parti che si aprono, per non allungare la
 * pagina a chi non li usa. Salva si nasconde a tastiera aperta, come negli altri moduli.
 */

/** Il modulo di una voce: [id] nullo per una nuova. */
@Composable
fun SchermataModuloVoce(dati: Dati, nav: Navigatore, id: String?) {
    val c = W.colori
    if (id == null) {
        ModuloVoce(dati, nav, null)
        return
    }
    var giro by remember { mutableStateOf(0) }
    when (val lettura = rememberLettura(id, giro) { dati.fase4.scadenze.scheda(id) }) {
        is Lettura.Pronta -> ModuloVoce(dati, nav, lettura.dato)
        else -> Column(Modifier.fillMaxSize().background(c.fondo).padding(MarginePagina), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Testata(onIndietro = { nav.indietro() }, chiudi = true)
            TitoloPagina("Cambia la voce")
            if (lettura is Lettura.Errore) SchedaErrore(lettura.messaggio) { giro++ } else { Segnaposto(120.dp); Segnaposto(200.dp) }
        }
    }
}

/** Una parte del modulo che si apre e si richiude ("Dati per pagare", "Collegata a"). */
@Composable
private fun ParteRichiudibile(titolo: String, riassunto: String, aperta: Boolean, onCambia: () -> Unit, contenuto: @Composable ColumnScope.() -> Unit) {
    val c = W.colori
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(c.scheda)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable(onClick = onCambia).semantics { role = Role.Button }.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(titolo, style = Testi.forte, color = c.testo)
                if (!aperta && riassunto.isNotBlank()) Text(riassunto, style = Testi.secondario, color = c.tenue, maxLines = 1)
            }
            Icon(if (aperta) Icone.su else Icone.giu, if (aperta) "Chiudi" else "Apri", tint = c.tenue, modifier = Modifier.size(18.dp))
        }
        if (aperta) Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = contenuto)
    }
}

/** A chi si paga o da chi si incassa: i soggetti dell'anagrafica (per una spesa prima i fornitori), o uno nuovo. */
@Composable
private fun FoglioSceltaSoggetto(dati: Dati, ana: Anagrafiche, entrata: Boolean, scelto: String, onScelto: (Cliente?) -> Unit, onChiudi: () -> Unit) {
    val c = W.colori
    val avvisi = LocalAvvisi.current
    val scope = rememberCoroutineScope()
    var cerca by remember { mutableStateOf("") }
    var creo by remember { mutableStateOf(false) }
    val t = Anagrafiche.normalizza(cerca)
    val tutti = remember(ana, entrata) {
        (if (entrata) ana.clienti + ana.fornitori else ana.fornitori + ana.clienti).distinctBy { it.id }
    }
    val lista = tutti.filter { s -> t.isEmpty() || Anagrafiche.normalizza((listOf(s.nome, s.partitaIva, s.citta) + s.alias).joinToString(" ")).contains(t) }
    val nuovoNome = cerca.trim()
    FoglioDalBasso(onChiudi) {
        Text(if (entrata) "Da chi" else "A chi", style = Testi.titoloScheda, color = c.testo)
        CampoCerca(cerca, { cerca = it }, "Nome, città, partita IVA")
        Column(Modifier.fillMaxWidth().heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
            RigaVoce("Nessuno", freccia = false, fine = if (scelto.isBlank()) ({ Icon(Icone.spunta, "Scelto", tint = c.testo, modifier = Modifier.size(20.dp)) }) else null, onClick = { onScelto(null) })
            lista.forEach { s ->
                LineaElenco()
                RigaVoce(
                    s.nome, sotto = s.luogo.ifBlank { null }, freccia = false,
                    fine = if (s.id == scelto) ({ Icon(Icone.spunta, "Scelto", tint = c.testo, modifier = Modifier.size(20.dp)) }) else null,
                    onClick = { onScelto(s) },
                )
            }
        }
        if (nuovoNome.length >= 2 && lista.none { it.nome.equals(nuovoNome, ignoreCase = true) }) {
            PulsanteBordo(if (creo) "Salvo…" else "Nuovo: $nuovoNome", {
                if (creo) return@PulsanteBordo
                if (dati.esempio) { avvisi.mostra(SOLO_ESEMPIO); return@PulsanteBordo }
                creo = true
                scope.launch {
                    dati.salvaCliente(Cliente(id = "", nome = nuovoNome, cliente = entrata, fornitore = !entrata), nuovo = true)
                        .onSuccess { onScelto(it.dato) }
                        .onFailure { avvisi.mostra(spiegaErrore2(it, "Non si è salvato: riprova")) }
                    creo = false
                }
            }, Modifier.fillMaxWidth(), icona = Icone.piu)
        }
    }
}

/** Una parcella (per un'entrata) o una fattura ricevuta (per una spesa) da collegare: i soldi diventano quelli del documento. */
@Composable
private fun FoglioSceltaDocumento(dati: Dati, entrata: Boolean, scelto: String, onScelto: (String, String) -> Unit, onChiudi: () -> Unit) {
    val c = W.colori
    var giro by remember { mutableStateOf(0) }
    val lettura = rememberLettura(entrata, giro) {
        if (entrata) dati.fase4.fatture(FiltroFatture()).map { l ->
            l.filter { it.tipo == "fattura" }.map { f -> f.id to listOf(f.numero.ifBlank { f.riferimento }, f.cliente, euro(f.conti?.totale ?: f.totaleBozza)).filter { it.isNotBlank() }.joinToString(" · ") }
        }
        else dati.fase4.ricevute("tutte").map { l -> l.map { r -> r.id to listOf(r.numero, r.fornitore, euro(r.totale)).filter { it.isNotBlank() }.joinToString(" · ") } }
    }
    FoglioDalBasso(onChiudi) {
        Text(if (entrata) "Parcella" else "Fattura ricevuta", style = Testi.titoloScheda, color = c.testo)
        when (lettura) {
            is Lettura.InCorso -> Segnaposto(120.dp)
            is Lettura.Errore -> SchedaErrore(lettura.messaggio) { giro++ }
            is Lettura.Pronta -> Column(Modifier.fillMaxWidth().heightIn(max = 440.dp).verticalScroll(rememberScrollState())) {
                RigaVoce("Nessuna", freccia = false, fine = if (scelto.isBlank()) ({ Icon(Icone.spunta, "Scelta", tint = c.testo, modifier = Modifier.size(20.dp)) }) else null, onClick = { onScelto("", "") })
                lettura.dato.forEach { (idDoc, nome) ->
                    LineaElenco()
                    RigaVoce(nome, freccia = false, fine = if (idDoc == scelto) ({ Icon(Icone.spunta, "Scelta", tint = c.testo, modifier = Modifier.size(20.dp)) }) else null, onClick = { onScelto(idDoc, nome) })
                }
            }
        }
    }
}

@Composable
private fun ModuloVoce(dati: Dati, nav: Navigatore, scheda: SchedaVoce?) {
    val c = W.colori
    val avvisi = LocalAvvisi.current
    val scope = rememberCoroutineScope()
    val ana by dati.anagrafiche.collectAsStateWithLifecycle()
    val x0: VoceScadenza? = scheda?.voce
    val nuovo = x0 == null

    var verso by remember { mutableStateOf(x0?.verso ?: "uscita") }
    var tipo by remember { mutableStateOf(x0?.tipo ?: "altro") }
    var titolo by remember { mutableStateOf(x0?.descrizione.orEmpty()) }
    var categoria by remember { mutableStateOf(x0?.categoria.orEmpty()) }
    var idSoggetto by remember { mutableStateOf(x0?.idSoggetto.orEmpty()) }
    var soggetto by remember { mutableStateOf(x0?.soggetto.orEmpty()) }
    var scadenza by remember { mutableStateOf(x0?.scadenza?.let(::dataDi)) }
    var importo by remember { mutableStateOf(importoNelCampo(x0?.importo)) }
    var codice by remember { mutableStateOf(x0?.codice.orEmpty()) }
    var ripeti by remember { mutableStateOf(RegoleScadenze.ripetiDi(x0?.ricorrenza)) }
    var ogni by remember { mutableStateOf((x0?.ricorrenza?.ogni ?: 2).toString()) }
    var anni by remember { mutableStateOf(x0?.ricorrenza?.regola == "anni") }
    var fine by remember { mutableStateOf(x0?.ricorrenza?.fine?.let(::dataDi)) }
    var dettagli by remember { mutableStateOf(x0?.dettagli.orEmpty()) }
    var promemoria by remember { mutableStateOf(RegoleScadenze.PROMEMORIA_DI_BASE) }
    var beneficiario by remember { mutableStateOf(x0?.beneficiario.orEmpty()) }
    var iban by remember { mutableStateOf(x0?.iban.orEmpty()) }
    var causale by remember { mutableStateOf(x0?.causale.orEmpty()) }
    var pagopa by remember { mutableStateOf(x0?.avvisoPagopa.orEmpty()) }
    var link by remember { mutableStateOf(x0?.linkPagamento.orEmpty()) }
    var idCommessa by remember { mutableStateOf(x0?.idCommessa.orEmpty()) }
    var idFattura by remember { mutableStateOf(x0?.idFattura.orEmpty()) }
    var fattura by remember { mutableStateOf(x0?.fattura.orEmpty()) }
    var idRicevuta by remember { mutableStateOf(x0?.idRicevuta.orEmpty()) }
    var ricevuta by remember { mutableStateOf(x0?.ricevuta.orEmpty()) }
    var note by remember { mutableStateOf(x0?.note.orEmpty()) }

    var categorie by remember { mutableStateOf(RegoleScadenze.categorie(scheda?.categorie.orEmpty())) }
    var pagareAperto by remember { mutableStateOf(x0 != null && listOf(x0.beneficiario, x0.iban, x0.causale, x0.avvisoPagopa, x0.linkPagamento).any { it.isNotBlank() }) }
    var collegataAperto by remember { mutableStateOf(x0 != null && listOf(x0.idCommessa, x0.idFattura, x0.idRicevuta).any { it.isNotBlank() }) }
    var errori by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var foglio by remember { mutableStateOf("") }
    var salvo by remember { mutableStateOf(false) }

    // Le categorie già usate nello studio: per una voce nuova si chiedono al server (la scheda le ha già).
    LaunchedEffect(Unit) {
        if (nuovo) dati.fase4.scadenze.elenco(RegoleScadenze.Filtro.PROPOSTE.segmento).onSuccess { categorie = RegoleScadenze.categorie(it.categorie) }
    }

    val entrata = verso == "entrata"
    // Con soldi già registrati il verso non si cambia: un pagamento non diventa un incasso.
    val versoFermo = !nuovo && (x0?.pagato ?: 0.0) > 0
    fun togliErrore(campo: String) { if (campo in errori) errori = errori - campo }

    fun manda(perRicorrenza: String?) {
        val regola = RegoleScadenze.regolaDi(ripeti, RegoleScadenze.leggiOgni(ogni) ?: 1, anni)
        val o = JSONObject()
            .put("verso", verso).put("tipo", tipo).put("descrizione", titolo.trim()).put("categoria", categoria.trim().lowercase())
            .put("scadenza", scadenza.toString())
            .put("importo", if (importo.isBlank()) JSONObject.NULL else importoScritto(importo))
            .put("codice", if (tipo == "f24" || tipo == "tributo") codice.trim() else "")
            .put("idSoggetto", idSoggetto).put("dettagli", dettagli.trim())
            .put("beneficiario", beneficiario.trim()).put("iban", RegoleScadenze.ibanPulito(iban)).put("causale", causale.trim())
            .put("avvisoPagopa", RegoleScadenze.avvisoPulito(pagopa)).put("linkPagamento", link.trim())
            .put("idCommessa", idCommessa)
            .put("idFattura", if (entrata && idFattura.isNotBlank()) PonteServer.idJson(idFattura) else JSONObject.NULL)
            .put("idRicevuta", if (!entrata && idRicevuta.isNotBlank()) PonteServer.idJson(idRicevuta) else JSONObject.NULL)
            .put("note", note.trim())
        // Una voce che non si ripeteva e continua a non ripetersi: la ricorrenza non si tocca.
        if (!(x0 != null && !x0.inSerie && regola == null)) {
            o.put("ricorrenza", if (regola == null) JSONObject.NULL else JSONObject().put("regola", regola.regola).put("ogni", regola.ogni).also { r -> fine?.let { r.put("fine", it.toString()) } })
        }
        if (x0 != null) o.put("id", PonteServer.idJson(x0.id))
        else o.put("promemoria", JSONArray().apply { RegoleScadenze.ordina(promemoria).forEach { put(it.perServer()) } })
        salvo = true
        scope.launch {
            dati.fase4.scadenze.salva(o, perRicorrenza)
                .onSuccess { r ->
                    RicordoBanche.giro++
                    if (nuovo) {
                        avvisi.mostra(if (r.periodi > 1) "Voce aggiunta: ${r.periodi} periodi nei prossimi 12 mesi" else "Voce aggiunta")
                        nav.indietro()
                        nav.vai("banche-voce/${r.voce.id}")
                    } else {
                        avvisi.mostra("Salvata")
                        nav.indietro()
                    }
                }
                .onFailure { avvisi.mostra(spiegaErrore2(it, "La voce non si è salvata: riprova")) }
            salvo = false
        }
    }

    fun salva() {
        if (salvo) return
        val e = HashMap<String, String>()
        if (titolo.isBlank()) e["titolo"] = "Scrivi il titolo"
        if (scadenza == null) e["scadenza"] = "Scrivi quando scade"
        if (importo.isNotBlank() && importoScritto(importo) == null) e["importo"] = "Non è un importo"
        if (ripeti == RegoleScadenze.Ripeti.ALTRO && RegoleScadenze.leggiOgni(ogni) == null) e["ogni"] = RegoleScadenze.ERRORE_OGNI
        RegoleScadenze.erroreIban(iban)?.let { e["iban"] = it }
        RegoleScadenze.errorePagopa(pagopa)?.let { e["pagopa"] = it }
        RegoleScadenze.erroreLink(link)?.let { e["link"] = it }
        if (nuovo) RegoleScadenze.errorePromemoria(promemoria)?.let { e["promemoria"] = it }
        errori = e
        if (e.isNotEmpty()) {
            if (listOf("iban", "pagopa", "link").any { it in e }) pagareAperto = true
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
            TitoloPagina(if (nuovo) "Nuova voce" else "Cambia la voce")

            if (versoFermo) Text((if (entrata) "Entrata" else "Spesa") + " · ci sono già soldi registrati", style = Testi.secondarioGrande, color = c.tenue)
            else Segmenti(listOf("uscita" to "Spesa", "entrata" to "Entrata"), verso, { v ->
                if (v != verso) { verso = v; idFattura = ""; fattura = ""; idRicevuta = ""; ricevuta = "" }
            }, Modifier.bersaglio("voce-verso"))
            Segmenti(listOf("altro" to "Voce", "tributo" to "Tributo", "f24" to "F24", "rata" to "Rata"), tipo, { tipo = it })

            CampoTesto(titolo, { titolo = it; togliErrore("titolo") }, "Titolo", Modifier.fillMaxWidth().bersaglio("voce-titolo"), segnaposto = if (entrata) "Rimborso, affitto, contributo" else "Polizza, bolletta, canone", errore = errori["titolo"])

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CampoTesto(categoria, { categoria = it }, "Categoria", Modifier.fillMaxWidth())
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    categorie.forEach { k -> Pillola(k.replaceFirstChar { it.uppercase() }, categoria.trim().equals(k, ignoreCase = true), { categoria = if (categoria.trim().equals(k, ignoreCase = true)) "" else k }, altezza = 48.dp) }
                }
            }

            CampoDaScegliere(if (entrata) "Da chi" else "A chi", soggetto.ifBlank { "Nessuno" }, idSoggetto.isBlank(), { foglio = "soggetto" })

            CampoQuando("Scadenza", scadenza?.let { dataIt(it.toString()) }, { foglio = "scadenza" }, Modifier.bersaglio("voce-scadenza"), errore = errori["scadenza"])

            CampoTesto(importo, { importo = it; togliErrore("importo") }, "Importo previsto", Modifier.fillMaxWidth().bersaglio("voce-importo"), tastiera = KeyboardType.Decimal, suffisso = "€",
                segnaposto = "si può scrivere dopo", errore = errori["importo"])

            if (tipo == "f24" || tipo == "tributo") CampoTesto(codice, { codice = it }, "Codice tributo", Modifier.fillMaxWidth(), segnaposto = "1040, 6033")

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Ripeti", style = Testi.secondarioGrande.copy(fontWeight = FontWeight.Bold), color = c.testo)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    RegoleScadenze.Ripeti.entries.forEach { r -> Pillola(r.nome, ripeti == r, { ripeti = r; togliErrore("ogni") }, altezza = 48.dp) }
                }
                if (ripeti == RegoleScadenze.Ripeti.ALTRO) Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
                    CampoTesto(ogni, { ogni = it.filter(Char::isDigit).take(3); togliErrore("ogni") }, "Ogni", Modifier.weight(1f), tastiera = KeyboardType.Number, errore = errori["ogni"])
                    Segmenti(listOf(false to "mesi", true to "anni"), anni, { anni = it }, Modifier.weight(1f))
                }
                if (ripeti != RegoleScadenze.Ripeti.MAI) CampoQuando("Ripeti fino al", fine?.let { dataIt(it.toString()) }, { foglio = "fine" }, onTogli = { fine = null })
            }

            CampoTesto(dettagli, { dettagli = it }, "Descrizione", Modifier.fillMaxWidth(), righe = 2)

            if (nuovo) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Promemoria", style = Testi.secondarioGrande.copy(fontWeight = FontWeight.Bold), color = c.testo)
                EditorPromemoria(promemoria) { promemoria = it; togliErrore("promemoria") }
                errori["promemoria"]?.let { Text(it, style = Testi.secondario, color = c.rossoTesto) }
            }

            ParteRichiudibile(
                if (entrata) "Dati per incassare" else "Dati per pagare",
                listOf(beneficiario, RegoleScadenze.ibanAGruppi(iban), if (pagopa.isNotBlank()) "pagoPA" else "", if (link.isNotBlank()) "link" else "").filter { it.isNotBlank() }.joinToString(" · "),
                pagareAperto, { pagareAperto = !pagareAperto },
            ) {
                CampoTesto(beneficiario, { beneficiario = it }, "Beneficiario", Modifier.fillMaxWidth())
                CampoTesto(iban, { iban = it.uppercase(); togliErrore("iban") }, "IBAN", Modifier.fillMaxWidth(),
                    errore = errori["iban"] ?: if (RegoleScadenze.ibanPulito(iban).length >= 15) RegoleScadenze.erroreIban(iban) else null)
                CampoTesto(causale, { causale = it }, "Causale", Modifier.fillMaxWidth())
                CampoTesto(pagopa, { pagopa = it; togliErrore("pagopa") }, "Avviso pagoPA", Modifier.fillMaxWidth(), tastiera = KeyboardType.Number, segnaposto = "18 cifre", errore = errori["pagopa"])
                CampoTesto(link, { link = it; togliErrore("link") }, "Link per pagare", Modifier.fillMaxWidth(), tastiera = KeyboardType.Uri, segnaposto = "https://", errore = errori["link"])
            }

            ParteRichiudibile(
                "Collegata a",
                listOf(idCommessa, if (entrata) fattura else ricevuta).filter { it.isNotBlank() }.joinToString(" · "),
                collegataAperto, { collegataAperto = !collegataAperto },
            ) {
                val commessa = ana.commesse.firstOrNull { it.id.equals(idCommessa, ignoreCase = true) }
                CampoDaScegliere("Commessa", if (idCommessa.isBlank()) "Nessuna" else listOfNotNull(idCommessa, commessa?.descrizione).joinToString(" · "), idCommessa.isBlank(), { foglio = "commessa" })
                if (idCommessa.isNotBlank()) PulsanteTesto("Togli la commessa", { idCommessa = "" }, colore = c.testo)
                if (entrata) CampoDaScegliere("Parcella", fattura.ifBlank { "Nessuna" }, idFattura.isBlank(), { foglio = "documento" })
                else CampoDaScegliere("Fattura ricevuta", ricevuta.ifBlank { "Nessuna" }, idRicevuta.isBlank(), { foglio = "documento" })
            }

            CampoTesto(note, { note = it }, "Note", Modifier.fillMaxWidth(), righe = 2)
        }
        if (!tastiera) FondoConPulsante(Modifier.align(Alignment.BottomCenter), sopraBarra = false) {
            PulsantePrincipale(if (salvo) "Salvo…" else "Salva", ::salva, Modifier.bersaglio("voce-salva"), icona = Icone.spunta, abilitato = !salvo)
        }
    }

    when (foglio) {
        "scadenza" -> FinestraGiorno(scadenza, { scadenza = it; togliErrore("scadenza"); foglio = "" }, { foglio = "" })
        "fine" -> FinestraGiorno(fine ?: scadenza?.plusYears(1), { fine = it; foglio = "" }, { foglio = "" })
        "soggetto" -> FoglioSceltaSoggetto(dati, ana, entrata, idSoggetto, { s -> idSoggetto = s?.id.orEmpty(); soggetto = s?.nome.orEmpty(); foglio = "" }, { foglio = "" })
        "commessa" -> FoglioSceltaCommessa(ana, idCommessa, { idCommessa = it; foglio = "" }, { foglio = "" })
        "documento" -> FoglioSceltaDocumento(dati, entrata, if (entrata) idFattura else idRicevuta, { idDoc, nome ->
            if (entrata) { idFattura = idDoc; fattura = nome } else { idRicevuta = idDoc; ricevuta = nome }
            foglio = ""
        }, { foglio = "" })
        "serie" -> FoglioSceltaSerie("Cambiare solo questo periodo?", { foglio = "" }) { per -> foglio = ""; manda(per) }
    }
}
