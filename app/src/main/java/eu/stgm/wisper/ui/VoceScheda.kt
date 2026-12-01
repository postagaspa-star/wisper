@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package eu.stgm.wisper.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import eu.stgm.wisper.Dati
import eu.stgm.wisper.rapportino.AllegatoVoce
import eu.stgm.wisper.rapportino.ColoreStato
import eu.stgm.wisper.rapportino.Immagini
import eu.stgm.wisper.rapportino.PromemoriaVoce
import eu.stgm.wisper.rapportino.RegoleScadenze
import eu.stgm.wisper.rapportino.SchedaVoce
import eu.stgm.wisper.rapportino.Segnale
import eu.stgm.wisper.rapportino.VoceScadenza
import eu.stgm.wisper.rapportino.dataDi
import eu.stgm.wisper.rapportino.dataIt
import eu.stgm.wisper.rapportino.giornoParole
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

/*
 * La scheda di una voce dello scadenziario (scadenziario.md): soldi e documenti in alto,
 * separati; poi documenti e quietanza, pagamenti, dati per pagare, promemoria,
 * dichiarazione dei redditi, collegamenti, gli altri periodi della serie, note.
 * Un solo giallo in basso, deciso da [RegoleScadenze.giallo]: registrare il pagamento
 * finché è aperta, allegare la quietanza quando è pagata e la si aspetta, altrimenti
 * niente. Allegare un documento non segna mai pagato.
 */

/** Quale foglio è aperto sopra la scheda. */
private sealed interface FoglioVoce {
    data object Menu : FoglioVoce
    data object Paga : FoglioVoce
    data object Importo : FoglioVoce
    data class Allega(val ruolo: String) : FoglioVoce
    data class MenuAllegato(val a: AllegatoVoce) : FoglioVoce
    data class Ruolo(val a: AllegatoVoce) : FoglioVoce
    data class TogliAllegato(val a: AllegatoVoce) : FoglioVoce
    data object Promemoria : FoglioVoce
    data class Rimanda(val p: PromemoriaVoce) : FoglioVoce
    data object Quietanza : FoglioVoce
    data class Richiama(val a: AllegatoVoce?) : FoglioVoce
    data object Togli : FoglioVoce
}

/** Il documento scelto: fotocamera o un file del telefono. */
internal class DocumentoScelto(val nome: String, val mime: String, val byte: ByteArray)

/** "Scatta una foto" e "Scegli un file" per un documento: tornano le due azioni. Nella visita non si carica niente. */
@Composable
internal fun rememberSceltaDocumento(dati: Dati, onScelto: (DocumentoScelto) -> Unit): Pair<() -> Unit, () -> Unit> {
    val ctx = LocalContext.current
    val avvisi = LocalAvvisi.current
    val scope = rememberCoroutineScope()
    var scatto by rememberSaveable { mutableStateOf<String?>(null) }
    val fotocamera = rememberFotoSistema { ok ->
        val p = scatto ?: return@rememberFotoSistema
        scatto = null
        val f = File(p)
        if (!ok) { f.delete(); return@rememberFotoSistema }
        scope.launch {
            runCatching { dati.preparaFoto(Uri.fromFile(f)) }.onSuccess { r ->
                onScelto(DocumentoScelto("Foto del " + dataIt(LocalDate.now().toString()).replace('/', '-') + ".jpg", "image/jpeg", withContext(Dispatchers.IO) { r.readBytes() }))
            }.onFailure { avvisi.mostra("La foto non si legge: riprova") }
            f.delete()
        }
    }
    val scegli = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { leggiFileScelto(ctx, uri) } }
                .onSuccess { (nome, mime, byte) -> onScelto(DocumentoScelto(nome, mime, byte)) }
                .onFailure { avvisi.mostra(it.message ?: "Il file non si legge") }
        }
    }
    val foto = {
        if (dati.esempio) avvisi.mostra(SOLO_ESEMPIO) else {
            val f = Immagini.fileScatto(ctx)
            scatto = f.path
            fotocamera.launch(FileProvider.getUriForFile(ctx, ctx.packageName + ".foto", f))
        }
    }
    val file = { if (dati.esempio) avvisi.mostra(SOLO_ESEMPIO) else scegli.launch("*/*") }
    return foto to file
}

@Composable
fun SchermataVoce(dati: Dati, nav: Navigatore, id: String) {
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
    // Una spesa o una tassa ha la sua scheda in Fiscalità: un collegamento di prima che porta qui la apre là.
    LaunchedEffect(scheda?.voce?.id) { scheda?.voce?.let { v -> if (v.fiscale) { nav.indietro(); nav.vai("fiscalita-voce/${v.id}") } } }
    var foglio by remember { mutableStateOf<FoglioVoce?>(null) }
    var carico by remember { mutableStateOf(false) }
    // Il ruolo scelto per il documento che si sta per scattare o scegliere: resta mentre la fotocamera è davanti.
    var ruoloScelto by rememberSaveable { mutableStateOf("") }
    val s = scheda?.takeIf { !it.voce.fiscale }
    val oggi = LocalDate.now()

    /** Dopo una scrittura: l'elenco si rilegge quando ci si torna; la scheda è quella arrivata, o si rilegge. */
    fun fatto(nuova: SchedaVoce? = null) {
        RicordoBanche.giro++
        if (nuova != null) scheda = nuova else giro++
    }

    val (foto, file) = rememberSceltaDocumento(dati) { doc ->
        val v = scheda?.voce ?: return@rememberSceltaDocumento
        val ruolo = ruoloScelto.ifBlank { RegoleScadenze.ruoloProposto(v) }
        carico = true
        scope.launch {
            dati.fase5.carica(doc.nome, doc.mime, doc.byte, per = "impegno", idFile = RegoleScadenze.idFileVoce(v.id, System.currentTimeMillis()))
                .mapCatching { f -> dati.fase4.scadenze.allega(v.id, f.id, ruolo).getOrThrow() }
                .onSuccess { nuova -> avvisi.mostra(RegoleScadenze.avvisoAllegato(ruolo, v)); fatto(nuova) }
                .onFailure { avvisi.mostra(spiegaErrore2(it, "Il documento non si è caricato: riprova")) }
            carico = false
        }
    }

    fun apri(a: AllegatoVoce) {
        avvisi.mostra("Apro ${a.nome}…")
        scope.launch { apriFile5(ctx, dati, a.idFile, a.nome, a.mime)?.let { avvisi.mostra(it) } }
    }

    fun conferma(v: VoceScadenza) {
        scope.launch {
            dati.fase4.scadenze.conferma(v.id)
                .onSuccess { avvisi.mostra("Proposta confermata: " + v.descrizione); fatto() }
                .onFailure { avvisi.mostra(spiegaErrore2(it, "Non è stata confermata: riprova")) }
        }
    }

    val scrive = permesso && s?.voce?.puoScrivere == true
    val giallo = s?.let { RegoleScadenze.giallo(it.voce, scrive) } ?: RegoleScadenze.Giallo.NIENTE

    Box(Modifier.fillMaxSize().background(c.fondo)) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(MarginePagina).padding(bottom = if (giallo == RegoleScadenze.Giallo.NIENTE) 40.dp else 130.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Testata(onIndietro = { nav.indietro() }) { if (scrive) PulsanteTondo(Icone.altro, "Altre azioni", { foglio = FoglioVoce.Menu }) }
            when {
                s == null && lettura is Lettura.Errore -> SchedaErrore(lettura.messaggio) { giro++ }
                s == null -> { Segnaposto(140.dp); Segnaposto(200.dp) }
                else -> {
                    val v = s.voce
                    TestataVoce(v, oggi, scrive, onImporto = { foglio = FoglioVoce.Importo })
                    if (carico) Text("Carico il documento…", style = Testi.secondarioGrande, color = c.tenue)

                    SezioneVoce("Documenti") {
                        RigaQuietanza(
                            s, scrive,
                            onAllega = { foglio = FoglioVoce.Allega("quietanza") },
                            onRimanda = { p -> foglio = FoglioVoce.Rimanda(p) },
                            onRicorda = { foglio = FoglioVoce.Quietanza },
                            onNonServe = {
                                scope.launch {
                                    dati.fase4.scadenze.quietanza(v.id, null).onSuccess { fatto(it) }.onFailure { avvisi.mostra(spiegaErrore2(it, "Non si è salvato: riprova")) }
                                }
                            },
                        )
                        if (s.allegati.isEmpty()) Text("Nessun documento.", style = Testi.secondarioGrande, color = c.tenue)
                        s.allegati.forEachIndexed { i, a ->
                            if (i > 0) LineaElenco()
                            RigaAllegato(a, v.entrata, onApri = { apri(a) }, onMenu = if (scrive) ({ foglio = FoglioVoce.MenuAllegato(a) }) else null)
                        }
                        if (scrive) PulsanteBordo("Allega un documento", { foglio = FoglioVoce.Allega("") }, Modifier.fillMaxWidth(), icona = Icone.graffetta)
                    }

                    if (s.pagamenti.isNotEmpty()) SezioneVoce(RegoleScadenze.titoloPagamenti(v) + " registrati") {
                        s.pagamenti.forEachIndexed { i, p ->
                            if (i > 0) LineaElenco()
                            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(dataIt(p.data), style = Testi.forte, color = c.testo)
                                    Text(
                                        listOf(RegoleScadenze.nomeModalita(p.modalita), p.conto, if (p.verificato) "visto in banca" else "registrato").filter { it.isNotBlank() }.joinToString(" · "),
                                        style = Testi.secondario, color = c.tenue,
                                    )
                                }
                                Text(euro(p.importo), style = Testi.forte, color = if (v.entrata) c.firmatoTesto else c.testo)
                            }
                        }
                    }

                    val datiPagare = listOf(
                        Triple("Beneficiario", v.beneficiario, v.beneficiario), Triple("IBAN", RegoleScadenze.ibanAGruppi(v.iban), v.iban),
                        Triple("Causale", v.causale, v.causale), Triple("Avviso pagoPA", v.avvisoPagopa, v.avvisoPagopa),
                    ).filter { it.second.isNotBlank() }
                    if (datiPagare.isNotEmpty() || v.linkPagamento.isNotBlank()) SezioneVoce(if (v.entrata) "Per incassare" else "Per pagare") {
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
                        if (scrive) PulsanteBordo("Cambia i promemoria", { foglio = FoglioVoce.Promemoria }, Modifier.fillMaxWidth(), icona = Icone.campanella)
                    }

                    SezioneVoce("Dichiarazione dei redditi") {
                        if (s.dichiarazioni.isEmpty()) Text("Non è da richiamare.", style = Testi.secondarioGrande, color = c.tenue)
                        s.dichiarazioni.forEachIndexed { i, d ->
                            if (i > 0) LineaElenco()
                            val nome = v.dichiarazioni.firstOrNull { it.idVoce == d.id }?.nome.orEmpty().ifBlank { "Dichiarazione" }
                            Column(
                                Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(12.dp)).clickable { nav.vai("fiscalita-dichiarazione/id-${d.idDichiarazione}") }.padding(vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(nome, style = Testi.forte, color = c.testo)
                                if (d.idAllegato.isNotBlank()) Text("solo: " + (d.allegati.firstOrNull()?.nome ?: "allegato tolto"), style = Testi.secondario, color = c.tenue)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    PillolaSegnale(Segnale(d.statoRaccolta, RegoleScadenze.coloreVoceRaccolta(d)))
                                    if (d.daVerificare) PillolaSegnale(Segnale("Da verificare col commercialista", ColoreStato.AMBRA))
                                }
                                if (d.note.isNotBlank()) Text(d.note, style = Testi.secondario, color = c.tenue)
                            }
                        }
                        if (scrive) PulsanteBordo("Da richiamare per la dichiarazione", { foglio = FoglioVoce.Richiama(null) }, Modifier.fillMaxWidth(), icona = Icone.scudo)
                    }

                    if (v.commessa.isNotBlank() || v.fattura.isNotBlank() || v.ricevuta.isNotBlank()) SezioneVoce("Collegata a", senzaMargine = true) {
                        var prima = true
                        if (v.commessa.isNotBlank()) { prima = false; RigaVoce("Commessa", sotto = v.commessa, onClick = { nav.vai("commessa/${v.idCommessa}") }) }
                        if (v.fattura.isNotBlank()) { if (!prima) LineaElenco(); prima = false; RigaVoce("Parcella", sotto = v.fattura, onClick = { nav.vai("fattura/${v.idFattura}") }) }
                        if (v.ricevuta.isNotBlank()) { if (!prima) LineaElenco(); RigaVoce("Fattura ricevuta", sotto = v.ricevuta, onClick = { nav.vai("ricevuta/${v.idRicevuta}") }) }
                    }

                    if (s.serie.size > 1) SezioneVoce("Gli altri periodi") {
                        s.serie.forEachIndexed { i, o ->
                            if (i > 0) LineaElenco()
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(12.dp))
                                    .let { m -> if (o.questa) m else m.clickable { nav.vai("banche-voce/${o.id}") } },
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

                    if (v.note.isNotBlank()) SezioneVoce("Note") { Text(v.note, style = Testi.testo, color = c.testo2) }
                }
            }
        }
        if (s != null && giallo != RegoleScadenze.Giallo.NIENTE) FondoConPulsante(Modifier.align(Alignment.BottomCenter)) {
            PulsantePrincipale(
                RegoleScadenze.testoGiallo(s.voce, giallo),
                { foglio = if (giallo == RegoleScadenze.Giallo.PAGA) FoglioVoce.Paga else FoglioVoce.Allega("quietanza") },
                Modifier.bersaglio("giallo-voce"), icona = if (giallo == RegoleScadenze.Giallo.PAGA) (if (s.voce.entrata) Icone.entrata else Icone.spunta) else Icone.graffetta,
                abilitato = !carico,
            )
        }
    }

    // ---------------------------------------------------------------- i fogli
    val f = foglio
    if (s != null && f != null) {
        val v = s.voce
        val chiudi = { foglio = null }
        when (f) {
            FoglioVoce.Menu -> FoglioDalBasso(chiudi) {
                Text(v.descrizione, style = Testi.titoloScheda, color = c.testo, maxLines = 2, overflow = TextOverflow.Ellipsis)
                VoceMenu(Icone.matita, if (v.entrata) "Cambia l'entrata" else "Cambia la voce", { foglio = null; nav.vai("banche-voce-modifica/${v.id}") })
                if (v.importoDaScrivere && v.aperta) VoceMenu(Icone.matita, "Scrivi l'importo", { foglio = FoglioVoce.Importo })
                VoceMenu(Icone.graffetta, "Allega un documento", { foglio = FoglioVoce.Allega("") })
                VoceMenu(Icone.scudo, "Da richiamare per la dichiarazione", { foglio = FoglioVoce.Richiama(null) })
                if (v.proposta && v.aperta) VoceMenu(Icone.spunta, "Conferma la proposta", { foglio = null; conferma(v) })
                if (RegoleScadenze.puoTogliere(v)) VoceMenu(Icone.cestino, "Togli la voce", { foglio = FoglioVoce.Togli }, pericolo = true)
            }
            FoglioVoce.Paga -> FoglioPagaVoce(dati, v, chiudi) { foglio = null; fatto() }
            FoglioVoce.Importo -> FoglioImportoVoce(dati, v, chiudi) { foglio = null; fatto() }
            is FoglioVoce.Allega -> FoglioAllegaVoce(v, f.ruolo, chiudi, onFoto = { r -> ruoloScelto = r; foglio = null; foto() }, onFile = { r -> ruoloScelto = r; foglio = null; file() })
            is FoglioVoce.MenuAllegato -> FoglioDalBasso(chiudi) {
                Text(f.a.nome, style = Testi.titoloScheda, color = c.testo, maxLines = 2, overflow = TextOverflow.Ellipsis)
                VoceMenu(Icone.documento, "Apri", { foglio = null; apri(f.a) })
                VoceMenu(Icone.matita, "Che documento è", { foglio = FoglioVoce.Ruolo(f.a) })
                VoceMenu(Icone.scudo, "Da richiamare per la dichiarazione (solo questo)", { foglio = FoglioVoce.Richiama(f.a) })
                VoceMenu(Icone.cestino, "Togli", { foglio = FoglioVoce.TogliAllegato(f.a) }, pericolo = true)
            }
            is FoglioVoce.Ruolo -> FoglioRuoloAllegato(v, f.a.ruolo, chiudi) { ruolo ->
                foglio = null
                if (ruolo != f.a.ruolo) scope.launch {
                    dati.fase4.scadenze.cambiaRuolo(f.a.id, ruolo)
                        .onSuccess { nuova -> avvisi.mostra(if (ruolo == "quietanza") RegoleScadenze.avvisoAllegato(ruolo, v) else "Ora è: " + RegoleScadenze.nomeRuolo(ruolo, v.entrata).lowercase()); fatto(nuova) }
                        .onFailure { avvisi.mostra(spiegaErrore2(it, "Non si è salvato: riprova")) }
                }
            }
            is FoglioVoce.TogliAllegato -> FoglioConferma("Togliere il documento?", f.a.nome + ": va nel cestino dei file.", "Togli", pericolo = true, onAnnulla = chiudi, onConferma = {
                foglio = null
                scope.launch {
                    dati.fase4.scadenze.togliAllegato(f.a.id).onSuccess { nuova -> avvisi.mostra("Documento tolto"); fatto(nuova) }
                        .onFailure { avvisi.mostra(spiegaErrore2(it, "Non è stato tolto: riprova")) }
                }
            })
            FoglioVoce.Promemoria -> FoglioPromemoriaVoce(dati, s, chiudi) { nuova -> foglio = null; fatto(nuova) }
            is FoglioVoce.Rimanda -> FoglioRimanda(dati, f.p, chiudi) { foglio = null; fatto() }
            FoglioVoce.Quietanza -> FoglioQuietanza(dati, v, chiudi) { nuova -> foglio = null; fatto(nuova) }
            is FoglioVoce.Richiama -> FoglioRichiama(dati, v, f.a, chiudi) { foglio = null; fatto() }
            FoglioVoce.Togli -> {
                val togli: (String?) -> Unit = { per ->
                    foglio = null
                    scope.launch {
                        dati.fase4.scadenze.togli(v.id, per)
                            .onSuccess { n -> avvisi.mostra(if (n > 1) "$n scadenze tolte" else "Voce tolta"); RicordoBanche.giro++; nav.indietro() }
                            .onFailure { avvisi.mostra(spiegaErrore2(it, "Non è stata tolta: riprova")) }
                    }
                }
                if (v.inSerie) FoglioSceltaSerie("Togliere solo questa scadenza?", chiudi) { per -> togli(per) }
                else FoglioConferma("Togliere la voce?", v.descrizione + ": non si cancella, resta segnata come tolta.", "Togli", { togli(null) }, chiudi, pericolo = true)
            }
        }
    }
}

/** In alto: spesa o entrata, il titolo, l'importo grande, la scadenza, soldi e documenti (due pillole), la riga piccola. */
@Composable
private fun TestataVoce(v: VoceScadenza, oggi: LocalDate, scrive: Boolean, onImporto: () -> Unit) {
    val c = W.colori
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TitoloPagina(v.descrizione, sopra = if (v.entrata) "Entrata" else "Spesa", etichettaSopra = true)
        Text(
            if (v.importo == null) "da scrivere" else (if (v.entrata) "+ " else "") + euro(v.importo),
            style = Testi.totale,
            color = when {
                v.importo == null -> c.tenue
                v.entrata -> c.firmatoTesto
                else -> c.testo
            },
            modifier = Modifier.bersaglio("importo-voce"),
        )
        Text(RegoleScadenze.fraseScadenza(v, oggi), style = Testi.forte, color = if (v.scaduto) c.rossoTesto else c.testo)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            RegoleScadenze.segnaliScheda(v).forEach { PillolaSegnale(it) }
        }
        if (v.pagato > 0 && v.aperta) Text((if (v.entrata) "incassati " else "pagati ") + euro(v.pagato) + " · restano " + euro(v.daPagare), style = Testi.secondarioGrande, color = c.testo2)
        RegoleScadenze.rigaTestata(v).takeIf { it.isNotBlank() }?.let { Text(it, style = Testi.secondarioGrande, color = c.tenue) }
        if (v.dettagli.isNotBlank()) Text(v.dettagli, style = Testi.testo, color = c.testo2)
        if (scrive && v.importoDaScrivere && v.aperta) PulsanteBordo("Scrivi l'importo", onImporto, Modifier.fillMaxWidth(), icona = Icone.matita)
    }
}

/** Una sezione della scheda: il nome e una scheda grigia senza bordo. */
@Composable
internal fun SezioneVoce(titolo: String, senzaMargine: Boolean = false, contenuto: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TitoloSezione(titolo)
        if (senzaMargine) SchedaElenco(contenuto = contenuto) else Scheda(orizzontale = 16.dp, verticale = 14.dp, spazio = 10.dp, contenuto = contenuto)
    }
}

/** La quietanza: allegata, attesa (col promemoria e cosa fare) oppure "serve?" dopo un pagamento. */
@Composable
private fun RigaQuietanza(s: SchedaVoce, scrive: Boolean, onAllega: () -> Unit, onRimanda: (PromemoriaVoce) -> Unit, onRicorda: () -> Unit, onNonServe: () -> Unit) {
    val c = W.colori
    val v = s.voce
    val p = s.promemoriaQuietanza
    when {
        v.quietanza == "arrivata" -> Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icone.spunta, null, tint = c.firmatoTesto, modifier = Modifier.size(18.dp))
            Text(RegoleScadenze.quietanzaAllegata(v.entrata), style = Testi.forte, color = c.firmatoTesto)
        }
        v.quietanzaAttesa -> Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.rossoTenue).padding(12.dp).bersaglio("quietanza-attesa"),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(RegoleScadenze.fraseQuietanzaAttesa(v, p), style = Testi.forte, color = c.rossoTesto)
            if (scrive) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                PulsanteBordo("Allega", onAllega, icona = Icone.graffetta, altezza = 48.dp)
                if (p != null) PulsanteBordo("Rimanda", { onRimanda(p) }, altezza = 48.dp) else PulsanteBordo("Ricordamelo", onRicorda, altezza = 48.dp)
                PulsanteTesto("Non serve", onNonServe, colore = c.testo)
            }
        }
        scrive && v.pagato > 0 -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (v.entrata) "Serve un riscontro dell'incasso?" else "Serve una quietanza?", style = Testi.secondarioGrande, color = c.testo2, modifier = Modifier.weight(1f))
            PulsanteBordo(if (v.entrata) "Aspetto il riscontro" else "Aspetto la quietanza", onRicorda, altezza = 48.dp)
        }
    }
}

/** Un documento: tocco = si apre; i tre puntini per cambiarne il ruolo, richiamarlo, toglierlo. */
@Composable
internal fun RigaAllegato(a: AllegatoVoce, entrata: Boolean, onApri: () -> Unit, onMenu: (() -> Unit)?, conRuolo: Boolean = true) {
    val c = W.colori
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onApri), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(if (a.mime.startsWith("image/")) Icone.immagine else Icone.documento, null, tint = c.tenue, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(RegoleScadenze.nomeFileInRiga(a.nome), style = Testi.forte, color = c.testo, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (conRuolo) PillolaSegnale(Segnale(a.ruoloNome.ifBlank { RegoleScadenze.nomeRuolo(a.ruolo, entrata) }, RegoleScadenze.coloreRuolo(a.ruolo)))
        }
        if (onMenu != null) Box(
            Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onMenu).semantics { contentDescription = "Azioni di ${a.nome}" },
            contentAlignment = Alignment.Center,
        ) { Icon(Icone.altro, null, tint = c.testo2, modifier = Modifier.size(20.dp)) }
    }
}
