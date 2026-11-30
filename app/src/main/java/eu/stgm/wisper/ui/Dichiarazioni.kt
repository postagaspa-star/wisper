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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.stgm.wisper.Dati
import eu.stgm.wisper.rapportino.ColoreStato
import eu.stgm.wisper.rapportino.RegoleScadenze
import eu.stgm.wisper.rapportino.SchedaRaccolta
import eu.stgm.wisper.rapportino.Segnale
import eu.stgm.wisper.rapportino.VoceDichiarazione
import eu.stgm.wisper.rapportino.dataBreve
import eu.stgm.wisper.rapportino.dataDi
import eu.stgm.wisper.rapportino.dataIt
import kotlinx.coroutines.launch
import java.time.LocalDate

/*
 * Banche › Dichiarazioni (scadenziario.md): le raccolte dei documenti da portare al
 * commercialista. Una voce si richiama dalla sua scheda, anche prima di avere tutti i
 * documenti; qui si vede cosa manca, cosa è pronto e cosa è già consegnato, e si scarica
 * lo ZIP coi documenti e il riepilogo. Wisper organizza: il trattamento fiscale lo decide
 * il commercialista.
 */

/** L'elenco delle raccolte, dentro Banche. Il giallo "Nuova raccolta" lo mette la pagina. */
@Composable
internal fun PaginaDichiarazioni(dati: Dati, nav: Navigatore) {
    val c = W.colori
    var giro by remember { mutableIntStateOf(0) }
    when (val lettura = rememberLettura(Unit, giro + RicordoBanche.giro * 1000) { dati.fase4.scadenze.raccolte() }) {
        is Lettura.InCorso -> Segnaposto(160.dp)
        is Lettura.Errore -> SchedaErrore(lettura.messaggio) { giro++ }
        is Lettura.Pronta -> {
            if (lettura.dato.isEmpty()) Scheda(orizzontale = 18.dp, verticale = 16.dp) { RigaCalma("Nessuna raccolta. Dalla scheda di una voce: «Da richiamare per la dichiarazione».") }
            lettura.dato.forEach { r ->
                Scheda(orizzontale = 18.dp, verticale = 16.dp, spazio = 8.dp, modifier = Modifier.clip(RoundedCornerShape(22.dp)).clickable { nav.vai("banche-dichiarazione/${r.id}") }) {
                    Text(r.nome, style = Testi.forteGrande, color = c.testo)
                    Text(RegoleScadenze.rigaRaccolta(r), style = Testi.secondarioGrande, color = c.tenue)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        PillolaSegnale(RegoleScadenze.segnaleRaccolta(r).let { s -> if (r.consegnata && r.consegnataIl.isNotBlank()) s.copy(testo = "Consegnata il " + dataBreve(r.consegnataIl)) else s })
                        if (r.daVerificare > 0) PillolaSegnale(Segnale("${r.daVerificare} da verificare", ColoreStato.AMBRA))
                    }
                }
            }
        }
    }
}

/** Una raccolta nuova: l'anno d'imposta (fino a giugno quello passato) e, se si vuole, un nome e una nota. */
@Composable
internal fun FoglioNuovaRaccolta(dati: Dati, onChiudi: () -> Unit, onFatta: (String) -> Unit) {
    val c = W.colori
    val avvisi = LocalAvvisi.current
    val scope = rememberCoroutineScope()
    var anno by remember { mutableStateOf(RegoleScadenze.annoImpostaDiBase(LocalDate.now()).toString()) }
    var nome by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var errore by remember { mutableStateOf<String?>(null) }
    var inCorso by remember { mutableStateOf(false) }
    FoglioDalBasso(onChiudi) {
        Text("Nuova raccolta", style = Testi.titoloScheda, color = c.testo)
        CampoTesto(anno, { anno = it.filter(Char::isDigit).take(4); errore = null }, "Anno d'imposta", Modifier.fillMaxWidth(), tastiera = KeyboardType.Number)
        CampoTesto(nome, { nome = it }, "Nome", Modifier.fillMaxWidth(), segnaposto = RegoleScadenze.leggiAnno(anno)?.let(RegoleScadenze::nomeRaccolta).orEmpty())
        CampoTesto(note, { note = it }, "Note", Modifier.fillMaxWidth(), righe = 2)
        errore?.let { Text(it, style = Testi.secondario, color = c.rossoTesto) }
        PulsantePrincipale(if (inCorso) "Salvo…" else "Crea la raccolta", {
            if (inCorso) return@PulsantePrincipale
            val a = RegoleScadenze.leggiAnno(anno) ?: run { errore = "Anno d'imposta: scrivi l'anno"; return@PulsantePrincipale }
            if (dati.esempio) { avvisi.mostra(SOLO_ESEMPIO); return@PulsantePrincipale }
            inCorso = true
            scope.launch {
                dati.fase4.scadenze.nuovaRaccolta(a, nome, note)
                    .onSuccess { s -> avvisi.mostra("Raccolta creata: " + s.raccolta.nome); onFatta(s.raccolta.id) }
                    .onFailure { errore = spiegaErrore2(it, "Non si è salvata: riprova") }
                inCorso = false
            }
        }, altezza = 56.dp, abilitato = !inCorso)
    }
}

/** Quale foglio è aperto sopra la raccolta. */
private sealed interface FoglioRaccolta {
    data class MenuVoce(val v: VoceDichiarazione) : FoglioRaccolta
    data class Note(val v: VoceDichiarazione) : FoglioRaccolta
    data class Togli(val v: VoceDichiarazione) : FoglioRaccolta
    data object Promemoria : FoglioRaccolta
}

/** Una raccolta: quanto è pronta, le voci divise per cosa manca, lo ZIP da scaricare, la consegna. */
@Composable
fun SchermataDichiarazione(dati: Dati, nav: Navigatore, id: String) {
    val c = W.colori
    val ctx = LocalContext.current
    val avvisi = LocalAvvisi.current
    val scope = rememberCoroutineScope()
    val scrive = scriveBanche()
    var giro by remember { mutableIntStateOf(0) }
    val lettura = rememberLettura(id, giro) { dati.fase4.scadenze.raccolta(id) }
    var scheda by remember(id) { mutableStateOf<SchedaRaccolta?>(null) }
    LaunchedEffect(lettura) { (lettura as? Lettura.Pronta)?.let { scheda = it.dato } }
    var foglio by remember { mutableStateOf<FoglioRaccolta?>(null) }
    var scarico by remember { mutableStateOf(false) }
    val s = scheda

    fun fatto(nuova: SchedaRaccolta? = null) {
        RicordoBanche.giro++
        if (nuova != null) scheda = nuova else giro++
    }

    /** La raccolta va (o torna) al commercialista: niente conferma, dopo c'è Annulla. */
    fun consegna(consegnata: Boolean, conAnnulla: Boolean = true) {
        scope.launch {
            dati.fase4.scadenze.consegna(id, consegnata)
                .onSuccess { nuova ->
                    val frase = if (consegnata) "Consegnata al commercialista" else "Raccolta riaperta"
                    if (conAnnulla) avvisi.mostra(frase) { consegna(!consegnata, conAnnulla = false) } else avvisi.mostra(frase)
                    fatto(nuova)
                }
                .onFailure { avvisi.mostra(spiegaErrore2(it, "Non si è salvato: riprova")) }
        }
    }

    fun scarica() {
        if (scarico) return
        if (dati.esempio) { avvisi.mostra(SOLO_ESEMPIO); return }
        scarico = true
        avvisi.mostra("Preparo i documenti…")
        scope.launch {
            dati.fase4.scadenze.pacchetto(id)
                .onSuccess { f -> condividiFile(ctx, f, s?.raccolta?.nome ?: "Dichiarazione", "application/zip") }
                .onFailure { avvisi.mostra(spiegaErrore2(it, "Il file non si è preparato: riprova")) }
            scarico = false
        }
    }

    val conGiallo = s != null && s.voci.isNotEmpty()
    Box(Modifier.fillMaxSize().background(c.fondo)) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(MarginePagina).padding(bottom = if (conGiallo) 130.dp else 40.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Testata(onIndietro = { nav.indietro() })
            when {
                s == null && lettura is Lettura.Errore -> SchedaErrore(lettura.messaggio) { giro++ }
                s == null -> { Segnaposto(120.dp); Segnaposto(200.dp) }
                else -> {
                    val r = s.raccolta
                    TitoloPagina(r.nome, sopra = "Dichiarazione dei redditi", etichettaSopra = true)
                    Scheda(orizzontale = 18.dp, verticale = 16.dp, spazio = 10.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("${r.complete} di ${r.voci} complete", style = Testi.forteGrande, color = c.testo, modifier = Modifier.weight(1f).bersaglio("raccolta-quante"))
                            PillolaSegnale(RegoleScadenze.segnaleRaccolta(r))
                        }
                        BarraAvanzamento(RegoleScadenze.percentoRaccolta(r))
                        val sotto = listOfNotNull(
                            if (r.consegnata && r.consegnataIl.isNotBlank()) "consegnata il " + dataIt(r.consegnataIl) else null,
                            if (r.daVerificare > 0) "${r.daVerificare} da verificare col commercialista" else null,
                            s.promemoriaAttivo?.let { p -> "promemoria il " + dataIt(p.prossimo.ifBlank { p.data }) },
                        ).joinToString(" · ")
                        if (sotto.isNotBlank()) Text(sotto, style = Testi.secondarioGrande, color = c.tenue)
                    }
                    if (r.note.isNotBlank()) Text(r.note, style = Testi.testo, color = c.testo2)

                    if (s.voci.isEmpty()) Scheda(orizzontale = 18.dp, verticale = 16.dp) { RigaCalma("Nessuna voce: dalla scheda di una voce, «Da richiamare per la dichiarazione».") }
                    RegoleScadenze.gruppiRaccolta(s.voci).forEach { (titolo, voci) ->
                        TitoloSezione(titolo, valore = voci.size.toString())
                        SchedaElenco {
                            voci.forEachIndexed { i, v ->
                                if (i > 0) LineaElenco()
                                RigaVoceRaccolta(v, onApri = { nav.vai("banche-voce/${v.idImpegno}") }, onMenu = if (scrive) ({ foglio = FoglioRaccolta.MenuVoce(v) }) else null)
                            }
                        }
                    }

                    if (scrive) {
                        PulsanteBordo(if (s.promemoriaAttivo != null) "Cambia il promemoria" else "Promemoria per prepararla", { foglio = FoglioRaccolta.Promemoria }, Modifier.fillMaxWidth(), icona = Icone.campanella)
                        if (r.consegnata) PulsanteBordo("Riapri la raccolta", { consegna(false) }, Modifier.fillMaxWidth(), icona = Icone.riapri)
                        else if (s.voci.isNotEmpty()) PulsanteBordo("Segna consegnata", { consegna(true) }, Modifier.fillMaxWidth(), icona = Icone.spunta)
                    }
                }
            }
        }
        if (conGiallo) FondoConPulsante(Modifier.align(Alignment.BottomCenter)) {
            PulsantePrincipale(if (scarico) "Preparo…" else "Scarica documenti e riepilogo", { scarica() }, Modifier.bersaglio("scarica-raccolta"), icona = Icone.scarica, abilitato = !scarico)
        }
    }

    val f = foglio
    if (s != null && f != null) {
        val chiudi = { foglio = null }
        when (f) {
            is FoglioRaccolta.MenuVoce -> FoglioDalBasso(chiudi) {
                Text(f.v.descrizione, style = Testi.titoloScheda, color = c.testo, maxLines = 2, overflow = TextOverflow.Ellipsis)
                VoceMenu(Icone.matita, "Note e verifica", { foglio = FoglioRaccolta.Note(f.v) })
                VoceMenu(Icone.spunta, if (f.v.consegnata) "Non ancora consegnata" else "Segna consegnata", {
                    foglio = null
                    scope.launch {
                        dati.fase4.scadenze.consegnaVoceRaccolta(f.v.id, !f.v.consegnata)
                            .onSuccess { avvisi.mostra(if (f.v.consegnata) "Torna da consegnare" else "Segnata consegnata"); fatto() }
                            .onFailure { avvisi.mostra(spiegaErrore2(it, "Non si è salvato: riprova")) }
                    }
                })
                VoceMenu(Icone.cestino, "Non richiamarla più", { foglio = FoglioRaccolta.Togli(f.v) }, pericolo = true)
            }
            is FoglioRaccolta.Note -> FoglioNoteVoce(dati, f.v, chiudi) { foglio = null; fatto() }
            is FoglioRaccolta.Togli -> FoglioConferma("Non richiamarla più?", f.v.descrizione + ": esce dalla raccolta, la voce e i suoi documenti restano.", "Non richiamarla", pericolo = true, onAnnulla = chiudi, onConferma = {
                foglio = null
                scope.launch {
                    dati.fase4.scadenze.togliVoceRaccolta(f.v.id).onSuccess { avvisi.mostra("Non è più da richiamare"); fatto() }
                        .onFailure { avvisi.mostra(spiegaErrore2(it, "Non è stata tolta: riprova")) }
                }
            })
            FoglioRaccolta.Promemoria -> FoglioPromemoriaRaccolta(dati, s, chiudi) { foglio = null; fatto() }
        }
    }
}

/** Una voce della raccolta: cos'è, i suoi documenti (o cosa manca, in rosso), l'importo; i tre puntini per le azioni. */
@Composable
private fun RigaVoceRaccolta(v: VoceDichiarazione, onApri: () -> Unit, onMenu: (() -> Unit)?) {
    val c = W.colori
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(onClick = onApri).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(v.descrizione + if (v.idAllegato.isNotBlank()) " · solo un documento" else "", style = Testi.forte.copy(fontWeight = FontWeight.Bold), color = c.testo, maxLines = 2, overflow = TextOverflow.Ellipsis)
            RegoleScadenze.sottoVoceRaccolta(v).takeIf { it.isNotBlank() }?.let { Text(it, style = Testi.secondario, color = c.tenue) }
            Text(RegoleScadenze.documentiVoceRaccolta(v), style = Testi.secondario, color = if (v.mancano.isNotEmpty() && !v.consegnata) c.rossoTesto else c.tenue)
            if (v.daVerificare || v.note.isNotBlank()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (v.daVerificare) PillolaSegnale(Segnale("Da verificare", ColoreStato.AMBRA))
                if (v.note.isNotBlank()) Text(v.note, style = Testi.secondario, color = c.testo2, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Text(if (v.importo == null) "" else (if (v.verso == "entrata") "+ " else "") + euro(v.importo), style = Testi.forte, color = if (v.verso == "entrata") c.firmatoTesto else c.testo, maxLines = 1)
        if (onMenu != null) Box(
            Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onMenu).semantics { contentDescription = "Azioni di ${v.descrizione}" },
            contentAlignment = Alignment.Center,
        ) { Icon(Icone.altro, null, tint = c.testo2, modifier = Modifier.size(20.dp)) }
    }
}

/** Le note per il commercialista e "Da verificare" di una voce della raccolta. */
@Composable
private fun FoglioNoteVoce(dati: Dati, v: VoceDichiarazione, onChiudi: () -> Unit, onFatto: () -> Unit) {
    val c = W.colori
    val avvisi = LocalAvvisi.current
    val scope = rememberCoroutineScope()
    var note by remember { mutableStateOf(v.note) }
    var verifica by remember { mutableStateOf(v.daVerificare) }
    var errore by remember { mutableStateOf<String?>(null) }
    var inCorso by remember { mutableStateOf(false) }
    FoglioDalBasso(onChiudi) {
        Text("Note e verifica", style = Testi.titoloScheda, color = c.testo)
        Text(v.descrizione, style = Testi.secondarioGrande, color = c.tenue, maxLines = 2, overflow = TextOverflow.Ellipsis)
        CampoTesto(note, { note = it }, "Note per il commercialista", Modifier.fillMaxWidth(), righe = 3)
        RigaCasella("Da verificare con il commercialista", verifica) { verifica = !verifica }
        errore?.let { Text(it, style = Testi.secondario, color = c.rossoTesto) }
        PulsantePrincipale(if (inCorso) "Salvo…" else "Salva", {
            if (inCorso) return@PulsantePrincipale
            inCorso = true
            scope.launch {
                dati.fase4.scadenze.noteVoceRaccolta(v.id, note, verifica).onSuccess { avvisi.mostra("Salvato"); onFatto() }
                    .onFailure { errore = spiegaErrore2(it, "Non si è salvato: riprova") }
                inCorso = false
            }
        }, altezza = 56.dp, abilitato = !inCorso)
    }
}

/** Il promemoria per preparare la raccolta: un giorno, se ripeterlo, anche per email, una nota. */
@Composable
private fun FoglioPromemoriaRaccolta(dati: Dati, s: SchedaRaccolta, onChiudi: () -> Unit, onFatto: () -> Unit) {
    val c = W.colori
    val avvisi = LocalAvvisi.current
    val scope = rememberCoroutineScope()
    val p = s.promemoriaAttivo
    var data by remember { mutableStateOf(p?.let { dataDi(it.prossimo.ifBlank { it.data }) } ?: LocalDate.now().plusDays(30)) }
    var ripeti by remember { mutableStateOf(p?.ripetiGiorni?.toString().orEmpty()) }
    var email by remember { mutableStateOf(p?.email ?: false) }
    var nota by remember { mutableStateOf(p?.nota.orEmpty()) }
    var errore by remember { mutableStateOf<String?>(null) }
    var inCorso by remember { mutableStateOf(false) }
    FoglioDalBasso(onChiudi) {
        Text("Promemoria per prepararla", style = Testi.titoloScheda, color = c.testo)
        Text(s.raccolta.nome, style = Testi.secondarioGrande, color = c.tenue)
        PulsanteData("Quando", data) { data = it; errore = null }
        CampoTesto(ripeti, { ripeti = it.filter(Char::isDigit).take(2); errore = null }, "Poi ripeti ogni", Modifier.fillMaxWidth(), tastiera = KeyboardType.Number, suffisso = "giorni", segnaposto = "mai")
        RigaCasella("Anche per email", email) { email = !email }
        CampoTesto(nota, { nota = it }, "Nota", Modifier.fillMaxWidth(), segnaposto = "Portare tutto al commercialista")
        errore?.let { Text(it, style = Testi.secondario, color = c.rossoTesto) }
        PulsantePrincipale(if (inCorso) "Salvo…" else "Salva il promemoria", {
            if (inCorso) return@PulsantePrincipale
            val r = if (ripeti.isBlank() || ripeti.trim() == "0") null else RegoleScadenze.leggiGiorni(ripeti, 1, 90) ?: run { errore = "Ripeti ogni: da 1 a 90 giorni"; return@PulsantePrincipale }
            if (dati.esempio) { avvisi.mostra(SOLO_ESEMPIO); return@PulsantePrincipale }
            inCorso = true
            scope.launch {
                dati.fase4.scadenze.promemoriaRaccolta(s.raccolta.id, p?.id.orEmpty(), data, r, email, nota)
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
