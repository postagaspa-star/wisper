@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package eu.stgm.wisper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.stgm.wisper.Dati
import eu.stgm.wisper.rapportino.AllegatoVoce
import eu.stgm.wisper.rapportino.ContoBanca
import eu.stgm.wisper.rapportino.PromemoriaVoce
import eu.stgm.wisper.rapportino.Raccolta
import eu.stgm.wisper.rapportino.RegoleScadenze
import eu.stgm.wisper.rapportino.RichiestaQuietanza
import eu.stgm.wisper.rapportino.RigaPromemoria
import eu.stgm.wisper.rapportino.SchedaVoce
import eu.stgm.wisper.rapportino.VoceScadenza
import eu.stgm.wisper.rapportino.dataIt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate

/*
 * I fogli della scheda di una voce (scadenziario.md): registrare un pagamento o un
 * incasso, scrivere l'importo, scegliere che documento è, i promemoria, la quietanza
 * attesa, il richiamo per la dichiarazione dei redditi. Le azioni di tutti i giorni non
 * chiedono conferma: dopo c'è un avviso, e per un pagamento l'avviso ha "Annulla".
 */

/** Una scadenza che si ripete: la modifica vale solo per questa, da questa in poi o per tutte. */
@Composable
internal fun FoglioSceltaSerie(titolo: String, onChiudi: () -> Unit, onScelta: (String) -> Unit) {
    val c = W.colori
    FoglioDalBasso(onChiudi) {
        Text(titolo, style = Testi.titoloScheda, color = c.testo)
        Text("È una scadenza che si ripete.", style = Testi.testo, color = c.testo2)
        PulsanteBordo("Solo questa", { onScelta("questa") }, Modifier.fillMaxWidth())
        PulsanteBordo("Da questa in poi", { onScelta("future") }, Modifier.fillMaxWidth())
        PulsanteBordo("Tutte", { onScelta("tutte") }, Modifier.fillMaxWidth())
        PulsanteTesto("Annulla", onChiudi, Modifier.fillMaxWidth(), colore = c.testo)
    }
}

/** "Ricordamelo fra N giorni" e "Poi ripeti ogni N giorni" (vuoto: non si ripete). */
@Composable
private fun CampiQuietanza(fra: String, onFra: (String) -> Unit, ripeti: String, onRipeti: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        CampoTesto(fra, { onFra(it.filter(Char::isDigit).take(3)) }, "Ricordamelo fra", Modifier.weight(1f), tastiera = KeyboardType.Number, suffisso = "giorni")
        CampoTesto(ripeti, { onRipeti(it.filter(Char::isDigit).take(2)) }, "Poi ripeti ogni", Modifier.weight(1f), tastiera = KeyboardType.Number, suffisso = "giorni", segnaposto = "mai")
    }
}

/** Legge i due campi della quietanza: la richiesta, o l'errore da mostrare. */
private fun leggiQuietanza(fra: String, ripeti: String, email: Boolean): Pair<RichiestaQuietanza?, String?> {
    val f = if (fra.isBlank()) RegoleScadenze.QUIETANZA_FRA_GIORNI else RegoleScadenze.leggiGiorni(fra, 0, 365) ?: return null to "Ricordamelo fra: da 0 a 365 giorni"
    val r = if (ripeti.isBlank() || ripeti.trim() == "0") null else RegoleScadenze.leggiGiorni(ripeti, 1, 90) ?: return null to "Ripeti ogni: da 1 a 90 giorni"
    return RichiestaQuietanza(f, r, email) to null
}

/**
 * Registra il pagamento (o l'incasso): importo (già quello che resta), giorno, conto se ce n'è più d'uno, come, "L'ho
 * visto sull'estratto conto" e la quietanza attesa col suo promemoria. Niente conferma: dopo, l'avviso con Annulla.
 */
@Composable
internal fun FoglioPagaVoce(dati: Dati, v: VoceScadenza, onChiudi: () -> Unit, onFatto: () -> Unit) {
    val c = W.colori
    val avvisi = LocalAvvisi.current
    val scope = rememberCoroutineScope()
    var conti by remember { mutableStateOf<List<ContoBanca>?>(null) }
    var conto by remember { mutableStateOf("") }
    var importo by remember { mutableStateOf(importoNelCampo(v.daPagare?.takeIf { it > 0 })) }
    var data by remember { mutableStateOf(LocalDate.now()) }
    var modalita by remember { mutableStateOf(RegoleScadenze.modalitaDiBase(v)) }
    var verificato by remember { mutableStateOf(false) }
    val conQuietanza = v.quietanza != "arrivata"
    var aspetto by remember { mutableStateOf(RegoleScadenze.quietanzaDiBase(v)) }
    var fra by remember { mutableStateOf(RegoleScadenze.QUIETANZA_FRA_GIORNI.toString()) }
    var ripeti by remember { mutableStateOf("") }
    var errore by remember { mutableStateOf<String?>(null) }
    var inCorso by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        dati.fase4.conti().onSuccess { l ->
            conti = l
            conto = l.firstOrNull { it.id == v.idConto && it.attivo }?.id ?: l.firstOrNull { it.predefinito }?.id ?: l.firstOrNull()?.id.orEmpty()
        }.onFailure { conti = emptyList(); errore = spiegaErrore2(it, "I conti non si leggono: riprova") }
    }
    val senzaConti = conti?.isEmpty() == true && errore == null
    FoglioDalBasso(onChiudi) {
        Text(RegoleScadenze.registra(v), style = Testi.titoloScheda, color = c.testo)
        Text(
            v.descrizione + when (v.soldiDi) {
                "fattura" -> " · va sulla parcella " + v.fattura
                "ricevuta" -> " · va sulla fattura ricevuta " + v.ricevuta
                else -> ""
            },
            style = Testi.secondarioGrande, color = c.tenue,
        )
        if (senzaConti) {
            Text("Prima scrivi il conto in Banche › Conti: il pagamento si registra su un conto.", style = Testi.testo, color = c.testo2)
            PulsanteBordo("Chiudi", onChiudi, Modifier.fillMaxWidth())
            return@FoglioDalBasso
        }
        // I giorni del promemoria e l'errore nascono in fondo, sotto il pulsante: si portano in vista quando compaiono.
        val scorri = rememberScrollState()
        var spuntata by remember { mutableStateOf(false) }
        LaunchedEffect(aspetto, spuntata, errore) {
            if ((aspetto && spuntata) || errore != null) { delay(150); scorri.animateScrollTo(scorri.maxValue) }
        }
        Column(Modifier.heightIn(max = 520.dp).verticalScroll(scorri), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CampoImportoGrande(importo, { importo = it; errore = null }, null)
            PulsanteData("Quando", data) { data = it }
            conti?.takeIf { it.size > 1 }?.let { l ->
                Etichetta("Conto")
                SceltaConto(l, conto) { conto = it }
            }
            Etichetta("Come")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                RegoleScadenze.modalitaPer(v).forEach { (k, nome) -> Pillola(nome, modalita == k, { modalita = k }, altezza = 48.dp) }
            }
            RigaCasella("L'ho visto sull'estratto conto", verificato) { verificato = !verificato }
            if (conQuietanza) {
                RigaCasella(RegoleScadenze.aspettoQuietanza(v.entrata), aspetto) { aspetto = !aspetto; spuntata = true; errore = null }
                if (aspetto) CampiQuietanza(fra, { fra = it; errore = null }, ripeti, { ripeti = it; errore = null })
            }
            errore?.let { Text(it, style = Testi.secondario, color = c.rossoTesto) }
        }
        PulsantePrincipale(if (inCorso) "Salvo…" else RegoleScadenze.registra(v), {
            if (inCorso) return@PulsantePrincipale
            val n = importoScritto(importo)
            RegoleScadenze.erroreImportoPagamento(n, v.daPagare)?.let { errore = it; return@PulsantePrincipale }
            val quietanza = if (conQuietanza && aspetto) {
                val (q, e) = leggiQuietanza(fra, ripeti, false)
                if (q == null) { errore = e; return@PulsantePrincipale }
                q
            } else null
            inCorso = true
            scope.launch {
                dati.fase4.scadenze.paga(v.id, n ?: 0.0, data, conto, modalita, verificato, quietanza)
                    .onSuccess { fatto ->
                        val frase = RegoleScadenze.registrato(v) + if (quietanza != null) ": " + (if (v.entrata) "il riscontro" else "la quietanza") + " resta da caricare" else ""
                        if (fatto.idMovimento.isBlank()) avvisi.mostra(frase) else avvisi.mostra(frase) {
                            ambitoFase3.launch {
                                dati.fase4.scadenze.annullaPagamento(fatto.idMovimento)
                                    .onSuccess { avvisi.mostra("Annullato: è tornato com'era"); onFatto() }
                                    .onFailure { avvisi.mostra(spiegaErrore2(it, "Non si è annullato: annullalo da Movimenti")) }
                            }
                        }
                        onFatto()
                    }
                    .onFailure { errore = spiegaErrore2(it, "Non si è salvato: riprova") }
                inCorso = false
            }
        }, Modifier.bersaglio("registra-pagamento"), altezza = 56.dp, abilitato = !inCorso && conti != null)
    }
}

/** Una voce nata senza importo (la bolletta, il premio da confermare): si scrive quando arriva. */
@Composable
internal fun FoglioImportoVoce(dati: Dati, v: VoceScadenza, onChiudi: () -> Unit, onFatto: () -> Unit) {
    val c = W.colori
    val avvisi = LocalAvvisi.current
    val scope = rememberCoroutineScope()
    var importo by remember { mutableStateOf(importoNelCampo(v.importo)) }
    var errore by remember { mutableStateOf<String?>(null) }
    var inCorso by remember { mutableStateOf(false) }
    FoglioDalBasso(onChiudi) {
        Text("Scrivi l'importo", style = Testi.titoloScheda, color = c.testo)
        Text(v.descrizione + " · " + (if (v.inSerie) "importo di questo periodo" else "importo definitivo"), style = Testi.secondarioGrande, color = c.tenue)
        CampoImportoGrande(importo, { importo = it; errore = null }, errore)
        PulsantePrincipale(if (inCorso) "Salvo…" else "Salva l'importo", {
            if (inCorso) return@PulsantePrincipale
            val n = importoScritto(importo)?.takeIf { it > 0 } ?: run { errore = "Importo: scrivi quanto"; return@PulsantePrincipale }
            inCorso = true
            scope.launch {
                dati.fase4.scadenze.scriviImporto(v.id, n, v.inSerie)
                    .onSuccess { avvisi.mostra("Importo confermato: " + euro(n)); onFatto() }
                    .onFailure { errore = spiegaErrore2(it, "Non si è salvato: riprova") }
                inCorso = false
            }
        }, altezza = 56.dp, abilitato = !inCorso)
    }
}

/** Allega un documento: prima che documento è (quattro scelte grandi), poi foto o file. Allegare non segna pagato. */
@Composable
internal fun FoglioAllegaVoce(v: VoceScadenza, ruolo: String, onChiudi: () -> Unit, onFoto: (String) -> Unit, onFile: (String) -> Unit) {
    val c = W.colori
    var scelto by remember { mutableStateOf(ruolo.ifBlank { RegoleScadenze.ruoloProposto(v) }) }
    FoglioDalBasso(onChiudi) {
        Text("Allega un documento", style = Testi.titoloScheda, color = c.testo)
        Column(Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Etichetta("Che documento è")
            RegoleScadenze.ruoli(v.entrata).forEach { (k, nome, sotto) -> SceltaGrande(nome, scelto == k, { scelto = k }, sotto = sotto.ifBlank { null }) }
            PulsanteBordo("Scatta una foto", { onFoto(scelto) }, Modifier.fillMaxWidth(), icona = Icone.fotocamera)
            PulsanteBordo("Scegli un file", { onFile(scelto) }, Modifier.fillMaxWidth(), icona = Icone.graffetta)
        }
    }
}

/** "Che documento è" per un allegato che c'è già: classificarlo come quietanza chiude la richiesta. */
@Composable
internal fun FoglioRuoloAllegato(v: VoceScadenza, attuale: String, onChiudi: () -> Unit, onScelto: (String) -> Unit) {
    val c = W.colori
    FoglioDalBasso(onChiudi) {
        Text("Che documento è", style = Testi.titoloScheda, color = c.testo)
        RegoleScadenze.ruoli(v.entrata).forEach { (k, nome, sotto) -> SceltaGrande(nome, attuale == k, { onScelto(k) }, sotto = sotto.ifBlank { null }) }
    }
}

// ---------------------------------------------------------------------------------- i promemoria

/** Più e meno attorno a un numero di giorni; [zero] è la parola quando vale zero ("mai"). */
@Composable
private fun PassoGiorni(etichetta: String, valore: Int, minimo: Int, massimo: Int, zero: String? = null, onCambia: (Int) -> Unit) {
    val c = W.colori
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(etichetta, style = Testi.secondarioGrande.copy(fontWeight = FontWeight.Bold), color = c.testo, modifier = Modifier.weight(1f))
        PulsanteTondo(Icone.meno, "Meno: $etichetta", { onCambia((valore - 1).coerceAtLeast(minimo)) }, dimensione = 48.dp)
        Text(
            if (valore == 0 && zero != null) zero else RegoleScadenze.giorni(valore).let { if (valore == 1) "1 giorno" else it },
            style = Testi.forte, color = c.testo, textAlign = TextAlign.Center, modifier = Modifier.widthIn(min = 84.dp),
        )
        PulsanteTondo(Icone.piu, "Più: $etichetta", { onCambia((valore + 1).coerceAtMost(massimo)) }, dimensione = 48.dp)
    }
}

/**
 * I promemoria della scadenza: ogni riga è "N giorni prima", "Il giorno" o "N giorni dopo (ripeti ogni N)", con
 * campanella e/o email. Una riga si tocca per cambiarla; le scorciatoie ne aggiungono una già fatta.
 */
@Composable
internal fun EditorPromemoria(righe: List<RigaPromemoria>, onCambia: (List<RigaPromemoria>) -> Unit) {
    val c = W.colori
    var aperta by remember { mutableIntStateOf(-1) }
    fun cambia(i: Int, p: RigaPromemoria) = onCambia(righe.toMutableList().also { it[i] = p })
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (righe.isEmpty()) Text("Nessun promemoria.", style = Testi.secondarioGrande, color = c.tenue)
        righe.forEachIndexed { i, p ->
            val su = aperta == i
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(c.scheda).padding(start = 14.dp, end = 4.dp, bottom = if (su) 12.dp else 0.dp)) {
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        Modifier.weight(1f).heightIn(min = 56.dp).clip(RoundedCornerShape(12.dp)).clickable { aperta = if (su) -1 else i },
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(Icone.campanella, null, tint = c.tenue, modifier = Modifier.size(18.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(RegoleScadenze.frasePromemoria(p), style = Testi.forte, color = c.testo)
                            Text(RegoleScadenze.comeAvvisa(p.interno, p.email).ifBlank { "scegli campanella o email" }, style = Testi.secondario, color = if (p.interno || p.email) c.tenue else c.rossoTesto)
                        }
                        Icon(if (su) Icone.su else Icone.giu, null, tint = c.tenue, modifier = Modifier.size(16.dp))
                    }
                    Box(
                        Modifier.size(48.dp).clip(CircleShape).clickable { aperta = -1; onCambia(righe.filterIndexed { n, _ -> n != i }) }
                            .semantics { contentDescription = "Togli il promemoria: " + RegoleScadenze.frasePromemoria(p) },
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icone.chiudi, null, tint = c.tenue, modifier = Modifier.size(16.dp)) }
                }
                if (su) Column(Modifier.padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val quando = if (p.giorni > 0) "prima" else if (p.giorni == 0) "giorno" else "dopo"
                    Segmenti(listOf("prima" to "Prima", "giorno" to "Il giorno", "dopo" to "Dopo"), quando, { q ->
                        val n = Math.abs(p.giorni).coerceAtLeast(1)
                        cambia(i, when (q) {
                            "prima" -> p.copy(giorni = n, ripetiGiorni = null)
                            "giorno" -> p.copy(giorni = 0)
                            else -> p.copy(giorni = -n)
                        })
                    })
                    if (quando != "giorno") PassoGiorni(if (quando == "prima") "Quanto prima" else "Quanto dopo", Math.abs(p.giorni), 1, 365) { n -> cambia(i, p.copy(giorni = if (quando == "prima") n else -n)) }
                    if (quando != "prima") PassoGiorni("Poi ripeti ogni", p.ripetiGiorni ?: 0, 0, 90, zero = "mai") { n -> cambia(i, p.copy(ripetiGiorni = n.takeIf { it > 0 })) }
                    RigaCasella("Campanella", p.interno) { cambia(i, p.copy(interno = !p.interno)) }
                    RigaCasella("Email", p.email) { cambia(i, p.copy(email = !p.email)) }
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            RegoleScadenze.scorciatoieLibere(righe).forEach { (g, nome) -> Pillola("+ $nome", false, { aperta = -1; onCambia(RegoleScadenze.aggiungiPromemoria(righe, g)) }, altezza = 48.dp) }
        }
    }
}

@Composable
internal fun FoglioPromemoriaVoce(dati: Dati, s: SchedaVoce, onChiudi: () -> Unit, onFatto: (SchedaVoce) -> Unit) {
    val c = W.colori
    val avvisi = LocalAvvisi.current
    val scope = rememberCoroutineScope()
    var righe by remember { mutableStateOf(RegoleScadenze.righeDa(s.promemoria)) }
    var errore by remember { mutableStateOf<String?>(null) }
    var inCorso by remember { mutableStateOf(false) }
    var chiedi by remember { mutableStateOf(false) }
    fun salva(per: String?) {
        inCorso = true
        scope.launch {
            dati.fase4.scadenze.salvaPromemoria(s.voce.id, RegoleScadenze.ordina(righe), per)
                .onSuccess { avvisi.mostra("Promemoria salvati"); onFatto(it) }
                .onFailure { errore = spiegaErrore2(it, "Non si sono salvati: riprova") }
            inCorso = false
        }
    }
    if (chiedi) {
        FoglioSceltaSerie("Gli stessi promemoria anche per gli altri periodi?", { chiedi = false }) { per -> chiedi = false; salva(per) }
        return
    }
    FoglioDalBasso(onChiudi) {
        Text("Promemoria", style = Testi.titoloScheda, color = c.testo)
        Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            EditorPromemoria(righe) { righe = it; errore = null }
            errore?.let { Text(it, style = Testi.secondario, color = c.rossoTesto) }
        }
        PulsantePrincipale(if (inCorso) "Salvo…" else "Salva i promemoria", {
            if (inCorso) return@PulsantePrincipale
            RegoleScadenze.errorePromemoria(righe)?.let { errore = it; return@PulsantePrincipale }
            if (s.voce.inSerie) chiedi = true else salva(null)
        }, altezza = 56.dp, abilitato = !inCorso)
    }
}

/** Un promemoria a giorno fisso (la quietanza, la raccolta) parte più avanti. */
@Composable
internal fun FoglioRimanda(dati: Dati, p: PromemoriaVoce, onChiudi: () -> Unit, onFatto: () -> Unit) {
    val c = W.colori
    val avvisi = LocalAvvisi.current
    val scope = rememberCoroutineScope()
    val oggi = remember { LocalDate.now() }
    var data by remember { mutableStateOf(oggi.plusDays(3)) }
    var errore by remember { mutableStateOf<String?>(null) }
    var inCorso by remember { mutableStateOf(false) }
    FoglioDalBasso(onChiudi) {
        Text("Rimanda il promemoria", style = Testi.titoloScheda, color = c.testo)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(1L to "Domani", 3L to "Fra 3 giorni", 7L to "Fra una settimana").forEach { (g, nome) -> Pillola(nome, data == oggi.plusDays(g), { data = oggi.plusDays(g); errore = null }, altezza = 48.dp) }
        }
        PulsanteData("Un altro giorno", data) { data = it; errore = null }
        errore?.let { Text(it, style = Testi.secondario, color = c.rossoTesto) }
        PulsantePrincipale(if (inCorso) "Salvo…" else "Rimanda", {
            if (inCorso) return@PulsantePrincipale
            if (data.isBefore(oggi)) { errore = "A oggi o più avanti"; return@PulsantePrincipale }
            inCorso = true
            scope.launch {
                dati.fase4.scadenze.rimandaPromemoria(p.id, data)
                    .onSuccess { avvisi.mostra("Promemoria rimandato al " + dataIt(data.toString())); onFatto() }
                    .onFailure { errore = spiegaErrore2(it, "Non si è salvato: riprova") }
                inCorso = false
            }
        }, altezza = 56.dp, abilitato = !inCorso)
    }
}

/** "Aspetto la quietanza" (o "Ricordamelo") fuori dal pagamento: fra quanti giorni, ogni quanti, anche per email. */
@Composable
internal fun FoglioQuietanza(dati: Dati, v: VoceScadenza, onChiudi: () -> Unit, onFatto: (SchedaVoce) -> Unit) {
    val c = W.colori
    val avvisi = LocalAvvisi.current
    val scope = rememberCoroutineScope()
    var fra by remember { mutableStateOf(RegoleScadenze.QUIETANZA_FRA_GIORNI.toString()) }
    var ripeti by remember { mutableStateOf("") }
    var email by remember { mutableStateOf(false) }
    var errore by remember { mutableStateOf<String?>(null) }
    var inCorso by remember { mutableStateOf(false) }
    FoglioDalBasso(onChiudi) {
        Text(if (v.entrata) "Aspetto il riscontro dell'incasso" else "Aspetto la quietanza", style = Testi.titoloScheda, color = c.testo)
        Text(v.descrizione, style = Testi.secondarioGrande, color = c.tenue)
        CampiQuietanza(fra, { fra = it; errore = null }, ripeti, { ripeti = it; errore = null })
        RigaCasella("Anche per email", email) { email = !email }
        errore?.let { Text(it, style = Testi.secondario, color = c.rossoTesto) }
        PulsantePrincipale(if (inCorso) "Salvo…" else "Salva", {
            if (inCorso) return@PulsantePrincipale
            val (q, e) = leggiQuietanza(fra, ripeti, email)
            if (q == null) { errore = e; return@PulsantePrincipale }
            inCorso = true
            scope.launch {
                dati.fase4.scadenze.quietanza(v.id, q)
                    .onSuccess { avvisi.mostra(RegoleScadenze.mancaQuietanza(v.entrata) + ": te lo ricordo"); onFatto(it) }
                    .onFailure { errore = spiegaErrore2(it, "Non si è salvato: riprova") }
                inCorso = false
            }
        }, altezza = 56.dp, abilitato = !inCorso)
    }
}

// ---------------------------------------------------------------------------------- la dichiarazione dei redditi

/**
 * "Da richiamare per la dichiarazione": in una raccolta aperta o in una nuova per l'anno d'imposta, con le note per il
 * commercialista. Si può fare anche prima di avere tutti i documenti. Con [allegato] si richiama solo quel documento.
 */
@Composable
internal fun FoglioRichiama(dati: Dati, v: VoceScadenza, allegato: AllegatoVoce?, onChiudi: () -> Unit, onFatto: () -> Unit) {
    val c = W.colori
    val avvisi = LocalAvvisi.current
    val scope = rememberCoroutineScope()
    var aperte by remember { mutableStateOf<List<Raccolta>?>(null) }
    // L'id della raccolta scelta; vuoto = una nuova.
    var scelta by remember { mutableStateOf("") }
    var anno by remember { mutableStateOf(RegoleScadenze.annoImpostaVoce(v.scadenza, LocalDate.now()).toString()) }
    var note by remember { mutableStateOf("") }
    var verifica by remember { mutableStateOf(true) }
    var errore by remember { mutableStateOf<String?>(null) }
    var inCorso by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        dati.fase4.scadenze.raccolte().onSuccess { l -> aperte = l.filter { !it.consegnata }; scelta = aperte?.firstOrNull()?.id.orEmpty() }
            .onFailure { aperte = emptyList(); errore = spiegaErrore2(it, "Le raccolte non si leggono: riprova") }
    }
    FoglioDalBasso(onChiudi) {
        Text("Da richiamare per la dichiarazione", style = Testi.titoloScheda, color = c.testo)
        Text(v.descrizione + if (allegato != null) " · solo «${allegato.nome}»" else " · tutta la voce", style = Testi.secondarioGrande, color = c.tenue, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (aperte == null) Segnaposto(64.dp)
            aperte?.forEach { r -> SceltaGrande(r.nome, scelta == r.id, { scelta = r.id; errore = null }, sotto = RegoleScadenze.rigaRaccolta(r)) }
            if (aperte != null) {
                SceltaGrande("Una raccolta nuova", scelta.isBlank(), { scelta = ""; errore = null })
                if (scelta.isBlank()) {
                    CampoTesto(anno, { anno = it.filter(Char::isDigit).take(4); errore = null }, "Anno d'imposta", Modifier.fillMaxWidth(), tastiera = KeyboardType.Number)
                    RegoleScadenze.leggiAnno(anno)?.let { Text("Nasce «" + RegoleScadenze.nomeRaccolta(it) + "»", style = Testi.secondario, color = c.tenue) }
                }
            }
            CampoTesto(note, { note = it }, "Note per il commercialista", Modifier.fillMaxWidth(), righe = 2)
            RigaCasella("Da verificare con il commercialista", verifica) { verifica = !verifica }
            errore?.let { Text(it, style = Testi.secondario, color = c.rossoTesto) }
        }
        PulsantePrincipale(if (inCorso) "Salvo…" else "Salva", {
            if (inCorso) return@PulsantePrincipale
            val a = if (scelta.isBlank()) RegoleScadenze.leggiAnno(anno) ?: run { errore = "Anno d'imposta: scrivi l'anno"; return@PulsantePrincipale } else null
            inCorso = true
            scope.launch {
                dati.fase4.scadenze.richiama(v.id, scelta, a, note, verifica, allegato?.id.orEmpty())
                    .onSuccess { (voce, raccolta) -> avvisi.mostra("Da richiamare in " + raccolta.nome + if (voce.completa) "" else ": mancano documenti"); onFatto() }
                    .onFailure { errore = spiegaErrore2(it, "Non si è salvato: riprova") }
                inCorso = false
            }
        }, altezza = 56.dp, abilitato = !inCorso && aperte != null)
    }
}
