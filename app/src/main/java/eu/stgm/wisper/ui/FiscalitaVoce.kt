@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package eu.stgm.wisper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.stgm.wisper.Dati
import eu.stgm.wisper.rapportino.AllegatoVoce
import eu.stgm.wisper.rapportino.Fiscalita
import eu.stgm.wisper.rapportino.PromemoriaVoce
import eu.stgm.wisper.rapportino.RegoleScadenze
import eu.stgm.wisper.rapportino.SchedaVoce
import eu.stgm.wisper.rapportino.Segnale
import eu.stgm.wisper.rapportino.VoceScadenza
import eu.stgm.wisper.rapportino.dataIt
import kotlinx.coroutines.launch
import java.time.LocalDate

/*
 * La scheda di una spesa personale o di un pagamento (fiscalita.md): l'importo e gli
 * stati in alto, poi Documento, Pagamento, Quietanza, Promemoria, i dati per pagare, gli
 * altri periodi e la dichiarazione in cui entra. Qui si paga senza la banca: niente
 * conto, niente "come". Un solo giallo che cambia col bisogno ([Fiscalita.azionePrincipale]):
 * Conferma → Scrivi l'importo → Segna pagata → Allega la quietanza → niente. Una voce
 * pagata dice lì come si torna indietro ("Non è pagata").
 */

/** I ruoli che il titolo della sezione dice già (Documento, Quietanza): sotto il nome del file non si ripetono. */
private val RUOLI_DETTI_DAL_TITOLO = setOf("iniziale", "quietanza")

/** Quale foglio è aperto sopra la scheda. */
private sealed interface FoglioFiscale {
    data object Menu : FoglioFiscale
    data object Paga : FoglioFiscale
    data object Importo : FoglioFiscale
    data class Allega(val ruolo: String) : FoglioFiscale
    data class MenuAllegato(val a: AllegatoVoce) : FoglioFiscale
    data class TogliAllegato(val a: AllegatoVoce) : FoglioFiscale
    data object Promemoria : FoglioFiscale
    data class Rimanda(val p: PromemoriaVoce) : FoglioFiscale
    data object Togli : FoglioFiscale
}

/** Foto o file per un documento: il ruolo lo dice la sezione da cui si parte (il documento, o la quietanza). */
@Composable
internal fun FoglioFotoOFile(titolo: String, onChiudi: () -> Unit, onFoto: () -> Unit, onFile: () -> Unit) {
    val c = W.colori
    FoglioDalBasso(onChiudi) {
        Text(titolo, style = Testi.titoloScheda, color = c.testo)
        PulsanteBordo("Scatta una foto", onFoto, Modifier.fillMaxWidth(), icona = Icone.fotocamera)
        PulsanteBordo("Scegli un file", onFile, Modifier.fillMaxWidth(), icona = Icone.graffetta)
    }
}

@Composable
fun SchermataVoceFiscale(dati: Dati, nav: Navigatore, id: String) {
    val c = W.colori
    val ctx = LocalContext.current
    val avvisi = LocalAvvisi.current
    val scope = rememberCoroutineScope()
    val permesso = scriveBanche()
    var giro by remember { mutableIntStateOf(0) }
    val lettura = rememberLettura(id, giro) { dati.fase4.scadenze.scheda(id) }
    // L'ultima scheda buona: molte scritture la restituiscono già aggiornata, senza rileggere.
    var scheda by remember(id) { mutableStateOf<SchedaVoce?>(null) }
    LaunchedEffect(lettura) { (lettura as? Lettura.Pronta)?.let { scheda = it.dato } }
    var foglio by remember { mutableStateOf<FoglioFiscale?>(null) }
    var carico by remember { mutableStateOf(false) }
    var lavoro by remember { mutableStateOf(false) }
    // Il ruolo del documento che si sta per scattare o scegliere: resta mentre la fotocamera è davanti.
    var ruoloScelto by rememberSaveable { mutableStateOf("iniziale") }
    val s = scheda
    val oggi = LocalDate.now()

    // Un'entrata attesa aperta da qui (un collegamento di prima) ha la sua scheda in Banche.
    LaunchedEffect(s?.voce?.id, s?.voce?.fiscale) {
        val v = s?.voce ?: return@LaunchedEffect
        if (!v.fiscale) { nav.indietro(); nav.vai("banche-voce/${v.id}") }
    }

    /** Dopo una scrittura: gli elenchi si rileggono quando ci si torna; la scheda è quella arrivata, o si rilegge. */
    fun fatto(nuova: SchedaVoce? = null) {
        RicordoFiscalita.giro++
        RicordoBanche.giro++
        if (nuova != null) scheda = nuova else giro++
    }

    val (foto, file) = rememberSceltaDocumento(dati) { doc ->
        val v = scheda?.voce ?: return@rememberSceltaDocumento
        val ruolo = ruoloScelto
        carico = true
        scope.launch {
            dati.fase5.carica(doc.nome, doc.mime, doc.byte, per = "impegno", idFile = RegoleScadenze.idFileVoce(v.id, System.currentTimeMillis()))
                .mapCatching { f -> dati.fase4.scadenze.allega(v.id, f.id, ruolo).getOrThrow() }
                .onSuccess { nuova -> avvisi.mostra(if (ruolo == "quietanza") "Quietanza allegata" else "Documento allegato"); fatto(nuova) }
                .onFailure { avvisi.mostra(spiegaErrore2(it, "Il documento non si è caricato: riprova")) }
            carico = false
        }
    }

    fun apri(a: AllegatoVoce) {
        avvisi.mostra("Apro ${a.nome}…")
        scope.launch { apriFile5(ctx, dati, a.idFile, a.nome, a.mime)?.let { avvisi.mostra(it) } }
    }

    /** Una scrittura che torna la scheda: l'avviso, o l'errore del server detto com'è. */
    fun scrivi(avviso: String, errore: String = "Non si è salvato: riprova", azione: suspend () -> Result<SchedaVoce>) {
        if (lavoro) return
        lavoro = true
        scope.launch {
            azione().onSuccess { nuova -> avvisi.mostra(avviso); fatto(nuova) }.onFailure { avvisi.mostra(spiegaErrore2(it, errore)) }
            lavoro = false
        }
    }

    fun conferma(v: VoceScadenza) {
        if (lavoro) return
        lavoro = true
        scope.launch {
            dati.fase4.scadenze.conferma(v.id)
                .onSuccess { avvisi.mostra("Proposta confermata: " + v.descrizione); fatto() }
                .onFailure { avvisi.mostra(spiegaErrore2(it, "Non è stata confermata: riprova")) }
            lavoro = false
        }
    }

    val scrive = permesso && s?.voce?.puoScrivere == true
    val azione = if (s != null && scrive && s.voce.fiscale) Fiscalita.azionePrincipale(s.voce) else Fiscalita.Azione.NIENTE

    Box(Modifier.fillMaxSize().background(c.fondo)) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(MarginePagina).padding(bottom = if (azione == Fiscalita.Azione.NIENTE) 40.dp else 130.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Testata(onIndietro = { nav.indietro() }) { if (scrive) PulsanteTondo(Icone.altro, "Altre azioni", { foglio = FoglioFiscale.Menu }) }
            when {
                s == null && lettura is Lettura.Errore -> SchedaErrore(lettura.messaggio) { giro++ }
                s == null || !s.voce.fiscale -> { Segnaposto(140.dp); Segnaposto(200.dp) }
                else -> {
                    val v = s.voce
                    val documenti = s.allegati.filter { it.ruolo != "quietanza" }
                    val quietanze = s.allegati.filter { it.ruolo == "quietanza" }
                    val pagata = v.stato == "pagato"

                    // In alto: cos'è, l'importo grande, i soldi e (solo se manca qualcosa) i documenti, la scadenza e l'anno.
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        TitoloPagina(v.descrizione, sopra = Fiscalita.titoloScheda(v.sezione), etichettaSopra = true)
                        Text(if (v.importo == null) "da scrivere" else euro(v.importo), style = Testi.totale, color = if (v.importo == null) c.tenue else c.testo, modifier = Modifier.bersaglio("importo-voce"))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            PillolaSegnale(Fiscalita.segnaleSoldi(v))
                            Fiscalita.segnaleDocumenti(v)?.let { PillolaSegnale(it) }
                        }
                        Text(Fiscalita.rigaTestata(v), style = Testi.secondarioGrande, color = if (v.scaduto) c.rossoTesto else c.testo2)
                        listOf(v.categoriaNome, v.tipologia, v.soggetto).filter { it.isNotBlank() }.joinToString(" · ").takeIf { it.isNotBlank() }?.let { Text(it, style = Testi.secondarioGrande, color = c.tenue) }
                    }
                    if (carico) Text("Carico il documento…", style = Testi.secondarioGrande, color = c.tenue)

                    SezioneVoce("Documento") {
                        if (documenti.isEmpty()) Text(if (v.dataDocumento.isNotBlank()) "Del " + dataIt(v.dataDocumento) + ": non è ancora allegato." else "Non è ancora allegato.", style = Testi.secondarioGrande, color = c.tenue)
                        else if (v.dataDocumento.isNotBlank()) Text("Del " + dataIt(v.dataDocumento), style = Testi.secondarioGrande, color = c.tenue)
                        documenti.forEachIndexed { i, a ->
                            if (i > 0) LineaElenco()
                            RigaAllegato(a, false, onApri = { apri(a) }, onMenu = if (scrive) ({ foglio = FoglioFiscale.MenuAllegato(a) }) else null, conRuolo = a.ruolo !in RUOLI_DETTI_DAL_TITOLO)
                        }
                        if (scrive) PulsanteBordo(if (documenti.isEmpty()) "Allega il documento" else "Allega un altro documento", { foglio = FoglioFiscale.Allega("iniziale") }, Modifier.fillMaxWidth(), icona = Icone.graffetta)
                    }

                    SezioneVoce("Pagamento") {
                        when {
                            v.pagato <= 0.0 -> Text("Non ancora pagata", style = Testi.secondarioGrande, color = c.tenue)
                            else -> {
                                Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).bersaglio("pagamento-voce"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(euro(v.pagato), style = Testi.forte, color = c.testo)
                                    Text(
                                        (if (pagata) "pagata" else "pagati") + (if (v.dataPagamento.isNotBlank()) " il " + dataIt(v.dataPagamento) else "") +
                                            if (!pagata && v.daPagare != null) " · restano " + euro(v.daPagare) else "",
                                        style = Testi.secondarioGrande, color = c.testo2, modifier = Modifier.weight(1f),
                                    )
                                }
                                // Una voce pagata dice qui come si torna indietro: mai solo nel menu.
                                if (v.pagatoConMovimento) {
                                    // Si torna indietro annullando il movimento: il pulsante porta lì.
                                    Text("Pagata con un movimento in Banche", style = Testi.secondarioGrande, color = c.tenue)
                                    if (scrive) PulsanteBordo(
                                        "Vedi i movimenti", { RicordoBanche.segmento = SegmentoBanche.MOVIMENTI; nav.sezione(Sezione.BANCHE) },
                                        Modifier.fillMaxWidth().bersaglio("movimenti-voce"),
                                    )
                                } else if (scrive && v.pagatoFuori > 0) PulsanteBordo(
                                    "Non è pagata", { scrivi("Non è più segnata pagata", "Non si è tolto: riprova") { dati.fase4.scadenze.togliPagamento(v.id) } },
                                    Modifier.fillMaxWidth().bersaglio("non-pagata"), icona = Icone.indietroStato,
                                )
                            }
                        }
                    }

                    SezioneVoce("Quietanza") {
                        val p = s.promemoriaQuietanza
                        when {
                            v.quietanzaAttesa -> Column(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.rossoTenue).padding(12.dp).bersaglio("quietanza-attesa"),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(RegoleScadenze.fraseQuietanzaAttesa(v, p), style = Testi.forte, color = c.rossoTesto)
                                if (scrive) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    if (p != null) PulsanteBordo("Rimanda", { foglio = FoglioFiscale.Rimanda(p) }, altezza = 48.dp)
                                    PulsanteBordo("Non serve", { scrivi("La quietanza non serve") { dati.fase4.scadenze.quietanza(v.id, null) } }, altezza = 48.dp)
                                }
                            }
                            quietanze.isNotEmpty() -> {}
                            !pagata -> Text("Arriva dopo il pagamento", style = Testi.secondarioGrande, color = c.tenue)
                            else -> {
                                Text(if (v.quietanzaNonServe) "Non serve" else "Non la aspetto", style = Testi.secondarioGrande, color = c.tenue)
                                if (scrive) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    PulsanteBordo("Aspetto la quietanza", { scrivi("Manca la quietanza: te lo ricordo fra ${Fiscalita.QUIETANZA_FRA_GIORNI} giorni") { dati.fase4.scadenze.aspettaQuietanza(v.id) } }, altezza = 48.dp)
                                    PulsanteBordo("Allega", { foglio = FoglioFiscale.Allega("quietanza") }, icona = Icone.graffetta, altezza = 48.dp)
                                }
                            }
                        }
                        quietanze.forEachIndexed { i, a ->
                            if (i > 0) LineaElenco()
                            RigaAllegato(a, false, onApri = { apri(a) }, onMenu = if (scrive) ({ foglio = FoglioFiscale.MenuAllegato(a) }) else null, conRuolo = a.ruolo !in RUOLI_DETTI_DAL_TITOLO)
                        }
                    }

                    SezioneVoce("Promemoria") {
                        val prom = s.promemoriaScadenza
                        if (prom.isEmpty()) Text("Nessun promemoria della scadenza.", style = Testi.secondarioGrande, color = c.tenue)
                        prom.forEachIndexed { i, p ->
                            if (i > 0) LineaElenco()
                            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Icon(Icone.campanella, null, tint = c.tenue, modifier = Modifier.size(18.dp))
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(p.frase, style = Testi.forte, color = c.testo)
                                    Text(listOf(RegoleScadenze.comeAvvisa(p.interno, p.email), RegoleScadenze.quandoParte(p, v, oggi)).filter { it.isNotBlank() }.joinToString(" · "), style = Testi.secondario, color = c.tenue)
                                }
                            }
                        }
                        if (scrive) PulsanteBordo(if (prom.isEmpty()) "Metti un promemoria" else "Cambia i promemoria", { foglio = FoglioFiscale.Promemoria }, Modifier.fillMaxWidth(), icona = Icone.campanella)
                    }

                    val datiPagare = listOf(
                        Triple("Beneficiario", v.beneficiario, v.beneficiario), Triple("IBAN", RegoleScadenze.ibanAGruppi(v.iban), v.iban),
                        Triple("Causale", v.causale, v.causale), Triple("Avviso pagoPA", v.avvisoPagopa, v.avvisoPagopa),
                    ).filter { it.second.isNotBlank() }
                    if (datiPagare.isNotEmpty() || v.linkPagamento.isNotBlank()) SezioneVoce("Per pagare") {
                        datiPagare.forEachIndexed { i, (nome, visto, daCopiare) ->
                            if (i > 0) LineaElenco()
                            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(nome, style = Testi.secondario, color = c.tenue)
                                    Text(visto, style = Testi.forte, color = c.testo)
                                }
                                PulsanteTesto("Copia", { copiaTesto(ctx, nome, daCopiare, avvisi) }, Modifier.semantics { contentDescription = "Copia $nome" })
                            }
                        }
                        if (v.linkPagamento.isNotBlank()) PulsanteBordo("Apri il link per pagare", { apriIndirizzo5(ctx, v.linkPagamento, avvisi) }, Modifier.fillMaxWidth(), icona = Icone.link)
                    }

                    if (s.serie.size > 1) SezioneVoce("Gli altri periodi") {
                        s.serie.forEachIndexed { i, o ->
                            if (i > 0) LineaElenco()
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(12.dp))
                                    .let { m -> if (o.questa) m else m.clickable { nav.vai("fiscalita-voce/${o.id}") } },
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(dataIt(o.scadenza) + if (o.questa) " · questa" else "", style = if (o.questa) Testi.forte else Testi.testo, color = c.testo)
                                    Text(if (o.quantiAllegati > 0) Testo.quanti(o.quantiAllegati, "documento", "documenti") else "nessun documento", style = Testi.secondario, color = c.tenue)
                                }
                                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(if (o.importo == null) "da scrivere" else euro(o.importo), style = Testi.forte, color = if (o.importo == null) c.tenue else c.testo)
                                    PillolaSegnale(Segnale(o.statoVisto, RegoleScadenze.coloreSoldi(o.statoVisto)))
                                }
                            }
                        }
                    }

                    // La voce entra da sola nella dichiarazione del suo anno di riferimento: la riga la apre.
                    v.annoRiferimento?.let { anno ->
                        SchedaElenco(Modifier.bersaglio("entra-dichiarazione")) {
                            RigaVoce(Fiscalita.entraNella(anno), icona = Icone.scudo, onClick = { nav.vai("fiscalita-dichiarazione/$anno") })
                        }
                    }

                    if (v.dettagli.isNotBlank() || v.note.isNotBlank()) SezioneVoce("Note") {
                        if (v.dettagli.isNotBlank()) Text(v.dettagli, style = Testi.testo, color = c.testo2)
                        if (v.note.isNotBlank()) Text(v.note, style = Testi.testo, color = c.testo2)
                    }
                }
            }
        }
        if (s != null && azione != Fiscalita.Azione.NIENTE) FondoConPulsante(Modifier.align(Alignment.BottomCenter)) {
            PulsantePrincipale(
                azione.testo,
                {
                    when (azione) {
                        Fiscalita.Azione.CONFERMA -> conferma(s.voce)
                        Fiscalita.Azione.IMPORTO -> foglio = FoglioFiscale.Importo
                        Fiscalita.Azione.PAGA -> foglio = FoglioFiscale.Paga
                        Fiscalita.Azione.QUIETANZA -> foglio = FoglioFiscale.Allega("quietanza")
                        Fiscalita.Azione.NIENTE -> {}
                    }
                },
                Modifier.bersaglio("giallo-voce"), icona = if (azione == Fiscalita.Azione.QUIETANZA) Icone.graffetta else if (azione == Fiscalita.Azione.IMPORTO) Icone.matita else Icone.spunta,
                abilitato = !carico && !lavoro,
            )
        }
    }

    // ---------------------------------------------------------------- i fogli
    val f = foglio
    if (s != null && f != null) {
        val v = s.voce
        val chiudi = { foglio = null }
        when (f) {
            FoglioFiscale.Menu -> FoglioDalBasso(chiudi) {
                Text(v.descrizione, style = Testi.titoloScheda, color = c.testo, maxLines = 2, overflow = TextOverflow.Ellipsis)
                VoceMenu(Icone.matita, if (v.sezione == Fiscalita.TASSE) "Cambia il pagamento" else "Cambia la spesa", { foglio = null; nav.vai("fiscalita-voce-modifica/${v.id}") })
                if (v.importoDaScrivere && v.aperta) VoceMenu(Icone.matita, "Scrivi l'importo", { foglio = FoglioFiscale.Importo })
                if (Fiscalita.puoTogliere(v)) VoceMenu(Icone.cestino, if (v.sezione == Fiscalita.TASSE) "Togli il pagamento" else "Togli la spesa", { foglio = FoglioFiscale.Togli }, pericolo = true)
            }
            FoglioFiscale.Paga -> FoglioSegnaPagata(dati, v, chiudi) { foglio = null; fatto() }
            FoglioFiscale.Importo -> FoglioImportoVoce(dati, v, chiudi) { foglio = null; fatto() }
            is FoglioFiscale.Allega -> FoglioFotoOFile(
                if (f.ruolo == "quietanza") "Allega la quietanza" else "Allega il documento", chiudi,
                onFoto = { ruoloScelto = f.ruolo; foglio = null; foto() }, onFile = { ruoloScelto = f.ruolo; foglio = null; file() },
            )
            is FoglioFiscale.MenuAllegato -> FoglioDalBasso(chiudi) {
                Text(f.a.nome, style = Testi.titoloScheda, color = c.testo, maxLines = 2, overflow = TextOverflow.Ellipsis)
                VoceMenu(Icone.documento, "Apri", { foglio = null; apri(f.a) })
                VoceMenu(Icone.cestino, "Togli", { foglio = FoglioFiscale.TogliAllegato(f.a) }, pericolo = true)
            }
            is FoglioFiscale.TogliAllegato -> FoglioConferma("Togliere il documento?", f.a.nome + ": va nel cestino dei file.", "Togli", pericolo = true, onAnnulla = chiudi, onConferma = {
                foglio = null
                scrivi("Documento tolto", "Non è stato tolto: riprova") { dati.fase4.scadenze.togliAllegato(f.a.id) }
            })
            FoglioFiscale.Promemoria -> FoglioPromemoriaVoce(dati, s, chiudi) { nuova -> foglio = null; fatto(nuova) }
            is FoglioFiscale.Rimanda -> FoglioRimanda(dati, f.p, chiudi) { foglio = null; fatto() }
            FoglioFiscale.Togli -> {
                val togli: (String?) -> Unit = { per ->
                    foglio = null
                    scope.launch {
                        dati.fase4.scadenze.togli(v.id, per)
                            .onSuccess { n -> avvisi.mostra(if (n > 1) "$n scadenze tolte" else "Tolta"); RicordoFiscalita.giro++; RicordoBanche.giro++; nav.indietro() }
                            .onFailure { avvisi.mostra(spiegaErrore2(it, "Non è stata tolta: riprova")) }
                    }
                }
                if (v.inSerie) FoglioSceltaSerie("Togliere solo questa scadenza?", chiudi) { per -> togli(per) }
                else FoglioConferma("Togliere la voce?", v.descrizione + ": non si cancella, resta segnata come tolta.", "Togli", { togli(null) }, chiudi, pericolo = true)
            }
        }
    }
}

/**
 * "Segna pagata": solo il giorno, quanto (già quello che resta) e se ricordare la quietanza fra cinque giorni
 * (spuntato in Pagamenti e tasse, non nelle Spese personali). Niente conto e niente "come": qui si paga senza la banca.
 */
@Composable
private fun FoglioSegnaPagata(dati: Dati, v: VoceScadenza, onChiudi: () -> Unit, onFatto: () -> Unit) {
    val c = W.colori
    val avvisi = LocalAvvisi.current
    val scope = rememberCoroutineScope()
    var data by remember { mutableStateOf(LocalDate.now()) }
    var importo by remember { mutableStateOf(importoNelCampo(v.daPagare?.takeIf { it > 0 })) }
    var ricorda by remember { mutableStateOf(Fiscalita.ricordaQuietanzaDiBase(v.sezione)) }
    var errore by remember { mutableStateOf<String?>(null) }
    var inCorso by remember { mutableStateOf(false) }
    FoglioDalBasso(onChiudi) {
        Text("Segna pagata", style = Testi.titoloScheda, color = c.testo)
        Text(v.descrizione, style = Testi.secondarioGrande, color = c.tenue, maxLines = 2, overflow = TextOverflow.Ellipsis)
        PulsanteData("Data del pagamento", data) { data = it; errore = null }
        CampoTesto(importo, { t -> importo = t.filter { it.isDigit() || it == ',' || it == '.' }; errore = null }, "Importo pagato", Modifier.fillMaxWidth().bersaglio("importo-pagato"), tastiera = KeyboardType.Decimal, suffisso = "€", errore = errore)
        if (v.quietanza != "arrivata") RigaCasella("Ricordami la quietanza fra ${Fiscalita.QUIETANZA_FRA_GIORNI} giorni", ricorda) { ricorda = !ricorda }
        PulsantePrincipale(if (inCorso) "Salvo…" else "Segna pagata", {
            if (inCorso) return@PulsantePrincipale
            val n = importoScritto(importo)
            RegoleScadenze.erroreImportoPagamento(n, v.daPagare)?.let { errore = it; return@PulsantePrincipale }
            inCorso = true
            scope.launch {
                dati.fase4.scadenze.pagaFuori(v.id, data, n ?: 0.0, ricorda && v.quietanza != "arrivata")
                    .onSuccess { nuova -> avvisi.mostra("Segnata pagata" + if (nuova.quietanzaAttesa) ": manca la quietanza" else ""); onFatto() }
                    .onFailure { errore = spiegaErrore2(it, "Non si è salvato: riprova") }
                inCorso = false
            }
        }, Modifier.bersaglio("segna-pagata"), altezza = 56.dp, abilitato = !inCorso)
    }
}
