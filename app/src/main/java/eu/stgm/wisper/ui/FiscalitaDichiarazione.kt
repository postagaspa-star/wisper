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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.stgm.wisper.Dati
import eu.stgm.wisper.rapportino.AllegatoParte
import eu.stgm.wisper.rapportino.DichiarazioneAnno
import eu.stgm.wisper.rapportino.Fiscalita
import eu.stgm.wisper.rapportino.RegoleScadenze
import eu.stgm.wisper.rapportino.VoceBreve
import eu.stgm.wisper.rapportino.VoceDichiarazione
import eu.stgm.wisper.rapportino.dataDi
import eu.stgm.wisper.rapportino.dataIt
import kotlinx.coroutines.launch
import java.time.LocalDate

/*
 * Fiscalità › Dichiarazione (fiscalita.md §8): la dichiarazione dei redditi di un anno.
 * In cima la scelta dell'anno ("Redditi 2026"), la scheda col nome e lo stato, poi nove
 * righe, una per parte; ogni parte si apre a tutta pagina. Sintesi, Sintesi entrate,
 * Spese personali e Sintesi F24 le calcola Wisper dalle voci; le altre sono libere: uno
 * stato a tre pillole, le note per il commercialista e i documenti. Il giallo della
 * pagina è "Scarica documenti e riepilogo". Wisper organizza: il trattamento fiscale lo
 * decide il commercialista.
 */

/**
 * Il corpo della dichiarazione di un anno, dentro la pagina Fiscalità o a tutta pagina. [anno] nullo = quella che il
 * server apre per prima (o quella con l'id [idDichiarazione], da un collegamento). L'anno letto va in
 * [RicordoFiscalita.annoInVista], per il pulsante che scarica.
 */
@Composable
internal fun ContenutoDichiarazione(dati: Dati, nav: Navigatore, anno: Int?, idDichiarazione: String, onAnno: (Int) -> Unit) {
    val c = W.colori
    var giro by remember { mutableIntStateOf(0) }
    val lettura = rememberLettura(anno to idDichiarazione, giro + RicordoFiscalita.giro * 1000) { dati.fase4.scadenze.dichiarazioneAnno(anno, idDichiarazione) }
    var scelta by remember { mutableStateOf(false) }
    LaunchedEffect(lettura) { RicordoFiscalita.annoInVista = (lettura as? Lettura.Pronta)?.dato?.anno }
    when (lettura) {
        is Lettura.InCorso -> { Segnaposto(48.dp); Segnaposto(110.dp); Segnaposto(320.dp) }
        is Lettura.Errore -> SchedaErrore(lettura.messaggio) { giro++ }
        is Lettura.Pronta -> {
            val d = lettura.dato
            // La scelta dell'anno: una pillola che apre l'elenco degli anni che hanno qualcosa.
            Row(
                Modifier.height(48.dp).clip(RoundedCornerShape(50)).background(c.testo).clickable { scelta = true }
                    .semantics { role = Role.DropdownList }.padding(horizontal = 16.dp).bersaglio("anno-dichiarazione"),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(Fiscalita.nomeRedditi(d.anno), style = Testi.secondarioGrande.copy(fontWeight = FontWeight.ExtraBold), color = c.foglio, maxLines = 1)
                Icon(Icone.giu, null, tint = c.foglio, modifier = Modifier.size(14.dp))
            }
            Scheda(orizzontale = 18.dp, verticale = 16.dp, spazio = 8.dp, modifier = Modifier.bersaglio("scheda-dichiarazione")) {
                Text(d.nome, style = Testi.titoloScheda, color = c.testo)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    PillolaSegnale(Fiscalita.segnaleDichiarazione(d))
                }
                d.promemoriaAttivo?.let { p -> Text("Promemoria il " + dataIt(p.prossimo.ifBlank { p.data }), style = Testi.secondarioGrande, color = c.tenue) }
            }
            SchedaElenco(Modifier.bersaglio("parti-dichiarazione")) {
                d.parti.forEachIndexed { i, p ->
                    if (i > 0) LineaElenco()
                    RigaVoce(p.nome, sotto = p.riga.ifBlank { null }, onClick = { nav.vai("fiscalita-parte/${d.anno}/${p.id}") })
                }
            }
            if (scelta) FoglioScelta(
                "Dichiarazione dei redditi",
                d.anni.map { a ->
                    Triple(a.anno, Fiscalita.nomeRedditi(a.anno), listOfNotNull(if (a.voci > 0) Testo.quanti(a.voci, "voce", "voci") else null, if (a.consegnata) "consegnata" else null).joinToString(" · ").ifBlank { null })
                },
                d.anno, { scelta = false; onAnno(it) }, { scelta = false },
            )
        }
    }
}

/** La dichiarazione di un anno a tutta pagina: dalla scheda di una voce, dalla Casa e dalle notifiche. [chiave] è l'anno, o "id-<id>". */
@Composable
fun SchermataDichiarazioneAnno(dati: Dati, nav: Navigatore, chiave: String) {
    val c = W.colori
    val idDichiarazione = if (chiave.startsWith("id-")) chiave.removePrefix("id-") else ""
    var anno by remember(chiave) { mutableStateOf(if (idDichiarazione.isBlank()) chiave.toIntOrNull() else null) }
    val (scarico, scarica) = rememberScaricaDichiarazione(dati)
    Box(Modifier.fillMaxSize().background(c.fondo)) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(MarginePagina).padding(bottom = 130.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Testata(onIndietro = { nav.indietro() })
            TitoloPagina("Dichiarazione")
            ContenutoDichiarazione(dati, nav, anno, if (anno == null) idDichiarazione else "", onAnno = { anno = it })
        }
        FondoConPulsante(Modifier.align(Alignment.BottomCenter)) {
            PulsantePrincipale(
                if (scarico) "Preparo…" else "Scarica documenti e riepilogo", { RicordoFiscalita.annoInVista?.let(scarica) },
                icona = Icone.scarica, abilitato = !scarico && RicordoFiscalita.annoInVista != null,
            )
        }
    }
}

// ---------------------------------------------------------------------------------- una parte a tutta pagina

/** Una voce di Fiscalità dentro una parte: cos'è, l'importo, i soldi e, sotto, documento e quietanza (in rosso se manca qualcosa). */
@Composable
private fun RigaVoceBreve(v: VoceBreve, onApri: () -> Unit) {
    val c = W.colori
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(onClick = onApri).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(v.descrizione, style = Testi.forte.copy(fontWeight = FontWeight.Bold), color = c.testo, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Fiscalita.sottoVoce(v).takeIf { it.isNotBlank() }?.let { Text(it, style = Testi.secondario, color = c.tenue) }
            Text(Fiscalita.documentiVoce(v), style = Testi.secondario, color = if (Fiscalita.mancaQualcosa(v)) c.rossoTesto else c.tenue)
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(if (v.importo == null) "da scrivere" else euro(v.importo), style = Testi.forte, color = if (v.importo == null) c.tenue else c.testo, maxLines = 1)
            PillolaSegnale(Fiscalita.segnaleSoldi(v))
        }
    }
}

/** Un dato dello studio: il nome sopra e il valore sotto, così un indirizzo lungo va a capo senza schiacciare il nome. */
@Composable
private fun RigaStudio(etichetta: String, valore: String) {
    val c = W.colori
    Column(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(etichetta, style = Testi.secondario, color = c.tenue)
        Text(valore, style = Testi.forte, color = c.testo)
    }
}

/** Il titolo di un gruppo col totale a destra. */
@Composable
private fun TitoloGruppo(titolo: String, totale: String) {
    val c = W.colori
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(titolo.uppercase(), style = Testi.etichetta.copy(fontWeight = FontWeight.ExtraBold), color = c.testo2, modifier = Modifier.weight(1f))
        Text(totale, style = Testi.secondarioGrande.copy(fontWeight = FontWeight.Bold), color = c.testo, maxLines = 1)
    }
}

/** Una parte della dichiarazione di [anno] a tutta pagina. */
@Composable
fun SchermataParteDichiarazione(dati: Dati, nav: Navigatore, anno: Int, parte: String) {
    val c = W.colori
    val ctx = LocalContext.current
    val avvisi = LocalAvvisi.current
    val scope = rememberCoroutineScope()
    val scrive = scriveBanche()
    var giro by remember { mutableIntStateOf(0) }
    val lettura = rememberLettura(anno to parte, giro + RicordoFiscalita.giro * 1000) { dati.fase4.scadenze.dichiarazioneAnno(anno) }
    // L'ultima letta: le scritture delle parti libere la restituiscono già aggiornata.
    var letta by remember(anno) { mutableStateOf<DichiarazioneAnno?>(null) }
    LaunchedEffect(lettura) { (lettura as? Lettura.Pronta)?.let { letta = it.dato } }
    var lavoro by remember { mutableStateOf(false) }
    var carico by remember { mutableStateOf(false) }
    var allega by remember { mutableStateOf(false) }
    var togli by remember { mutableStateOf<AllegatoParte?>(null) }
    var promemoria by remember { mutableStateOf(false) }
    var menuEntrata by remember { mutableStateOf<VoceDichiarazione?>(null) }
    var noteEntrata by remember { mutableStateOf<VoceDichiarazione?>(null) }
    var togliEntrata by remember { mutableStateOf<VoceDichiarazione?>(null) }
    val d = letta
    val libera = Fiscalita.PARTI.firstOrNull { it.id == parte }?.libera == true
    // Le note scritte e non ancora salvate.
    var note by remember(anno, parte) { mutableStateOf<String?>(null) }

    /** Una scrittura che torna la dichiarazione: l'avviso, o l'errore del server detto com'è. */
    fun scrivi(avviso: String, azione: suspend () -> Result<DichiarazioneAnno>) {
        if (lavoro) return
        if (dati.esempio) { avvisi.mostra(SOLO_ESEMPIO); return }
        lavoro = true
        scope.launch {
            azione().onSuccess { nuova -> letta = nuova; RicordoFiscalita.giro++; if (avviso.isNotBlank()) avvisi.mostra(avviso) }
                .onFailure { avvisi.mostra(spiegaErrore2(it, "Non si è salvato: riprova")) }
            lavoro = false
        }
    }

    val (foto, file) = rememberSceltaDocumento(dati) { doc ->
        carico = true
        scope.launch {
            dati.fase5.carica(doc.nome, doc.mime, doc.byte, per = "impegno", idFile = Fiscalita.idFileParte(anno, parte, System.currentTimeMillis()))
                .mapCatching { f -> dati.fase4.scadenze.allegaParte(anno, parte, f.id).getOrThrow() }
                .onSuccess { nuova -> letta = nuova; RicordoFiscalita.giro++; avvisi.mostra("Documento allegato") }
                .onFailure { avvisi.mostra(spiegaErrore2(it, "Il documento non si è caricato: riprova")) }
            carico = false
        }
    }

    Column(
        Modifier.fillMaxSize().background(c.fondo).verticalScroll(rememberScrollState()).padding(MarginePagina).padding(bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Testata(onIndietro = { nav.indietro() })
        TitoloPagina(Fiscalita.nomeParte(parte).ifBlank { "Dichiarazione" }, sopra = Fiscalita.nomeDichiarazione(anno))
        when {
            d == null && lettura is Lettura.Errore -> SchedaErrore(lettura.messaggio) { giro++ }
            d == null -> { Segnaposto(120.dp); Segnaposto(200.dp) }
            parte == "sintesi" -> {
                val s = d.sintesi
                Scheda(orizzontale = 18.dp, verticale = 16.dp, spazio = 8.dp) {
                    Text(Fiscalita.segnaleDichiarazione(d).testo, style = Testi.titoloScheda, color = c.testo)
                    Text(Testo.quanti(s.speseQuante, "spesa personale", "spese personali") + " · " + euro(s.speseImporto), style = Testi.testo, color = c.testo2)
                    Text(Testo.quanti(s.tasseQuante, "pagamento", "pagamenti e tasse") + " · " + euro(s.tasseImporto), style = Testi.testo, color = c.testo2)
                    Text("Fatturato " + euro(s.fatturato) + " · incassato " + euro(s.incassato), style = Testi.testo, color = c.testo2)
                }
                SezioneVoce("Cosa manca") {
                    val manca = Fiscalita.cosaManca(s)
                    if (manca.isEmpty()) Text("Non manca niente.", style = Testi.secondarioGrande, color = c.tenue)
                    manca.forEach { Text(it, style = Testi.forte, color = c.rossoTesto) }
                }
                SezioneVoce("Promemoria") {
                    val p = d.promemoriaAttivo
                    Text(if (p != null) "Il " + dataIt(p.prossimo.ifBlank { p.data }) else "Nessun promemoria.", style = if (p != null) Testi.forte else Testi.secondarioGrande, color = if (p != null) c.testo else c.tenue)
                    if (scrive) PulsanteBordo(if (p != null) "Cambia il promemoria" else "Metti un promemoria", { promemoria = true }, Modifier.fillMaxWidth(), icona = Icone.campanella)
                }
                if (scrive) {
                    if (d.consegnata) PulsanteBordo("Riapri", {
                        if (dati.esempio) avvisi.mostra(SOLO_ESEMPIO) else scope.launch {
                            dati.fase4.scadenze.consegnaAnno(anno, false).onSuccess { avvisi.mostra("Dichiarazione riaperta"); RicordoFiscalita.giro++ }
                                .onFailure { avvisi.mostra(spiegaErrore2(it, "Non si è salvato: riprova")) }
                        }
                    }, Modifier.fillMaxWidth(), icona = Icone.riapri)
                    else PulsanteBordo("Segna consegnata", {
                        if (dati.esempio) avvisi.mostra(SOLO_ESEMPIO) else scope.launch {
                            dati.fase4.scadenze.consegnaAnno(anno, true).onSuccess { avvisi.mostra("Consegnata al commercialista"); RicordoFiscalita.giro++ }
                                .onFailure { avvisi.mostra(spiegaErrore2(it, "Non si è salvato: riprova")) }
                        }
                    }, Modifier.fillMaxWidth().bersaglio("segna-consegnata"), icona = Icone.spunta)
                }
            }
            parte == "entrate" -> {
                Scheda(orizzontale = 18.dp, verticale = 16.dp, spazio = 6.dp) {
                    Text(euro(d.fatturato), style = Testi.totale, color = c.testo)
                    Text("Fatturato del $anno · incassato " + euro(d.incassato), style = Testi.secondarioGrande, color = c.testo2)
                    Text(Testo.quanti(d.fatture, "parcella emessa", "parcelle emesse"), style = Testi.secondarioGrande, color = c.tenue)
                }
                val mesi = d.mesi.filter { it.fatture > 0 || it.incassato != 0.0 || it.fatturato != 0.0 }
                if (mesi.isEmpty()) Scheda(orizzontale = 18.dp, verticale = 16.dp) { RigaCalma("Nessuna parcella emessa.") }
                else SchedaElenco {
                    mesi.forEachIndexed { i, m ->
                        if (i > 0) LineaElenco()
                        RigaVoce(
                            m.nome.replaceFirstChar { it.uppercase() }, sotto = Testo.quanti(m.fatture, "parcella", "parcelle") + " · incassato " + euro(m.incassato),
                            valore = euro(m.fatturato), freccia = false,
                        )
                    }
                }
            }
            parte == "spese" -> {
                if (d.categorie.isEmpty()) Scheda(orizzontale = 18.dp, verticale = 16.dp) { RigaCalma("Nessuna spesa personale nel $anno.") }
                d.categorie.forEach { k ->
                    TitoloGruppo(k.nome, euro(k.importo))
                    SchedaElenco {
                        k.voci.forEachIndexed { i, v ->
                            if (i > 0) LineaElenco()
                            RigaVoceBreve(v) { nav.vai("fiscalita-voce/${v.id}") }
                        }
                    }
                }
            }
            parte == "f24" -> {
                if (d.pagamenti.isEmpty()) Scheda(orizzontale = 18.dp, verticale = 16.dp) { RigaCalma("Nessun pagamento nel $anno.") }
                else {
                    TitoloGruppo(Testo.quanti(d.pagamenti.size, "pagamento", "pagamenti"), euro(d.sintesi.tasseImporto))
                    SchedaElenco {
                        d.pagamenti.forEachIndexed { i, v ->
                            if (i > 0) LineaElenco()
                            RigaVoceBreve(v) { nav.vai("fiscalita-voce/${v.id}") }
                        }
                    }
                }
            }
            libera -> {
                val p = d.libera(parte)
                if (parte == "generali" && d.studio.isNotEmpty()) Scheda(orizzontale = 16.dp, verticale = 12.dp, spazio = 4.dp) {
                    d.studio.forEach { (etichetta, valore) -> RigaStudio(etichetta, Fiscalita.senzaDoppioni(valore)) }
                }
                // Le entrate di Banche contrassegnate a mano "Da richiamare per la dichiarazione": stanno qui.
                if (parte == "altri_redditi" && d.altriRedditi.isNotEmpty()) SezioneVoce("Entrate richiamate", senzaMargine = true) {
                    d.altriRedditi.forEachIndexed { i, r ->
                        if (i > 0) LineaElenco()
                        RigaVoceRaccolta(r, onApri = { nav.vai("banche-voce/${r.idImpegno}") }, onMenu = if (scrive) ({ menuEntrata = r }) else null)
                    }
                }
                // Lo stato: tre pillole, una scelta. Si salva al tocco.
                FlowRow(Modifier.bersaglio("stato-parte"), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Fiscalita.STATI_PARTE.forEach { (valore, nome) ->
                        Pillola(nome, p.stato == valore, { if (scrive && p.stato != valore) scrivi("") { dati.fase4.scadenze.salvaParte(anno, parte, stato = valore) } }, altezza = 48.dp)
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val scritto = note ?: p.note
                    CampoTesto(scritto, { note = it.take(4000) }, "Note per il commercialista", Modifier.fillMaxWidth().bersaglio("note-parte"), righe = 4, abilitato = scrive)
                    if (scrive && note != null && note != p.note) PulsanteBordo(if (lavoro) "Salvo…" else "Salva le note", {
                        val t = note.orEmpty()
                        scrivi("Note salvate") { dati.fase4.scadenze.salvaParte(anno, parte, note = t).onSuccess { note = null } }
                    }, Modifier.fillMaxWidth(), icona = Icone.spunta)
                }
                SezioneVoce("Documenti") {
                    if (carico) Text("Carico il documento…", style = Testi.secondarioGrande, color = c.tenue)
                    if (p.allegati.isEmpty() && !carico) Text("Nessun documento.", style = Testi.secondarioGrande, color = c.tenue)
                    p.allegati.forEachIndexed { i, a ->
                        if (i > 0) LineaElenco()
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(12.dp)).clickable {
                                avvisi.mostra("Apro ${a.nome}…")
                                scope.launch { apriFile5(ctx, dati, a.idFile, a.nome, a.mime)?.let { avvisi.mostra(it) } }
                            },
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(if (a.mime.startsWith("image/")) Icone.immagine else Icone.documento, null, tint = c.tenue, modifier = Modifier.size(20.dp))
                            Text(RegoleScadenze.nomeFileInRiga(a.nome, 30), style = Testi.forte, color = c.testo, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            if (scrive) Box(
                                Modifier.size(48.dp).clip(CircleShape).clickable { togli = a }.semantics { contentDescription = "Togli ${a.nome}" },
                                contentAlignment = Alignment.Center,
                            ) { Icon(Icone.chiudi, null, tint = c.tenue, modifier = Modifier.size(16.dp)) }
                        }
                    }
                    if (scrive) PulsanteBordo("Allega un documento", { allega = true }, Modifier.fillMaxWidth().bersaglio("allega-parte"), icona = Icone.graffetta)
                }
            }
            else -> Scheda(orizzontale = 18.dp, verticale = 16.dp) { RigaCalma("Questa parte non c'è.") }
        }
    }

    if (allega) FoglioFotoOFile("Allega un documento", { allega = false }, onFoto = { allega = false; foto() }, onFile = { allega = false; file() })
    togli?.let { a ->
        FoglioConferma("Togliere il documento?", a.nome + ": va nel cestino dei file.", "Togli", pericolo = true, onAnnulla = { togli = null }, onConferma = {
            togli = null
            scrivi("Documento tolto") { dati.fase4.scadenze.togliAllegatoParte(a.id) }
        })
    }
    if (promemoria && d != null) FoglioPromemoriaDichiarazione(dati, d, { promemoria = false }) { promemoria = false; RicordoFiscalita.giro++ }
    menuEntrata?.let { r ->
        FoglioDalBasso({ menuEntrata = null }) {
            Text(r.descrizione, style = Testi.titoloScheda, color = c.testo, maxLines = 2, overflow = TextOverflow.Ellipsis)
            VoceMenu(Icone.matita, "Note e verifica", { menuEntrata = null; noteEntrata = r })
            VoceMenu(Icone.cestino, "Non richiamarla più", { menuEntrata = null; togliEntrata = r }, pericolo = true)
        }
    }
    noteEntrata?.let { r -> FoglioNoteVoce(dati, r, { noteEntrata = null }) { noteEntrata = null; RicordoFiscalita.giro++ } }
    togliEntrata?.let { r ->
        FoglioConferma("Non richiamarla più?", r.descrizione + ": esce dalla dichiarazione, l'entrata e i suoi documenti restano.", "Non richiamarla", pericolo = true, onAnnulla = { togliEntrata = null }, onConferma = {
            togliEntrata = null
            if (dati.esempio) avvisi.mostra(SOLO_ESEMPIO) else scope.launch {
                dati.fase4.scadenze.togliVoceRaccolta(r.id).onSuccess { avvisi.mostra("Non è più da richiamare"); RicordoFiscalita.giro++; RicordoBanche.giro++ }
                    .onFailure { avvisi.mostra(spiegaErrore2(it, "Non è stata tolta: riprova")) }
            }
        })
    }
}

/** Il promemoria per preparare la dichiarazione: un giorno. */
@Composable
private fun FoglioPromemoriaDichiarazione(dati: Dati, d: DichiarazioneAnno, onChiudi: () -> Unit, onFatto: () -> Unit) {
    val c = W.colori
    val avvisi = LocalAvvisi.current
    val scope = rememberCoroutineScope()
    val p = d.promemoriaAttivo
    // Di base il 15 maggio dell'anno della dichiarazione, o fra un mese se è già passato.
    var data by remember {
        mutableStateOf(p?.let { dataDi(it.prossimo.ifBlank { it.data }) } ?: LocalDate.of(d.anno + 1, 5, 15).let { g -> if (g.isAfter(LocalDate.now())) g else LocalDate.now().plusDays(30) })
    }
    var errore by remember { mutableStateOf<String?>(null) }
    var inCorso by remember { mutableStateOf(false) }
    FoglioDalBasso(onChiudi) {
        Text("Promemoria", style = Testi.titoloScheda, color = c.testo)
        Text(d.nome, style = Testi.secondarioGrande, color = c.tenue)
        PulsanteData("Quando", data) { data = it; errore = null }
        errore?.let { Text(it, style = Testi.secondario, color = c.rossoTesto) }
        PulsantePrincipale(if (inCorso) "Salvo…" else "Salva il promemoria", {
            if (inCorso) return@PulsantePrincipale
            if (data.isBefore(LocalDate.now())) { errore = "A oggi o più avanti"; return@PulsantePrincipale }
            if (dati.esempio) { avvisi.mostra(SOLO_ESEMPIO); return@PulsantePrincipale }
            inCorso = true
            scope.launch {
                dati.fase4.scadenze.promemoriaAnno(d.anno, p?.id.orEmpty(), data)
                    .onSuccess { avvisi.mostra("Te lo ricordo il " + dataIt(data.toString())); onFatto() }
                    .onFailure { errore = spiegaErrore2(it, "Non si è salvato: riprova") }
                inCorso = false
            }
        }, altezza = 56.dp, abilitato = !inCorso)
        if (p != null) PulsanteTesto("Togli il promemoria", {
            scope.launch {
                dati.fase4.scadenze.chiudiPromemoria(p.id).onSuccess { avvisi.mostra("Promemoria tolto"); onFatto() }
                    .onFailure { errore = spiegaErrore2(it, "Non si è tolto: riprova") }
            }
        }, Modifier.fillMaxWidth(), colore = c.testo)
    }
}
