@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package eu.stgm.wisper.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.stgm.wisper.Dati
import eu.stgm.wisper.rapportino.AttivitaAteco
import eu.stgm.wisper.rapportino.Km
import eu.stgm.wisper.rapportino.Numeri
import eu.stgm.wisper.rapportino.Regole
import eu.stgm.wisper.rapportino.RigaLavoro
import eu.stgm.wisper.rapportino.Righe
import eu.stgm.wisper.rapportino.Servizi
import eu.stgm.wisper.rapportino.VoceListino

/*
 * Le righe del lavoro sul telefono (1.8.0, docs/gestionale/invoice.md §1.1 e il prototipo docs/prototipo/Invoice.html,
 * vista Telefono). Ogni riga è una scheda (codice e nome, "2 Ore × 45,00 €", Tot. IE a destra) che si apre nella sua
 * schermata con tutti i campi; sotto le schede "Nuova riga"; in fondo Tot. IE e Tot. IC del lavoro. Le pillole delle ore
 * (4, 6, 8 h) stanno sotto la prima riga di ore, quelle dei km (Ultima volta, Dallo studio, Senza auto) sotto la riga
 * dei km.
 *
 * 03/12/2026 (Andrea): il gruppo si chiama "Righe dettaglio"; "ci devono già essere tre righe pronte" (sotto le righe
 * del lavoro, righe vuote fino a tre: [Righe.vuoteDaMostrare]); "il tasto Inserisci Articolo non deve esistere": il
 * servizio si sceglie dentro la riga (Da Prodotti e servizi, con "Nuovo" per crearne uno), o scrivendo il suo codice
 * nel campo Codice ([Righe.conCodice]).
 *
 * Chi non vede i prezzi vede e scrive codice, nome, quantità e unità; niente prezzo, sconto, IVA, attività, Tot. IE e
 * Tot. IC (§1.4).
 */

/**
 * Il gruppo "Righe dettaglio" del lavoro: le sue righe, poi le righe vuote pronte fino a tre, "Nuova riga" e i totali.
 * Nella visita guidata il passo "riga-vuota" illumina la prima riga vuota (o Nuova riga, se le righe sono già tre).
 */
@Composable
internal fun RigheDelLavoro(
    stato: ModuloStato,
    regole: Regole,
    costi: Boolean,
    kmProposte: Km.Proposte,
    attivitaBase: String,
) {
    val c = W.colori
    val righe = stato.righe.orEmpty()
    val oreRiga = stato.rigaOre
    val kmRiga = stato.rigaKm
    val vuote = Righe.vuoteDaMostrare(righe)
    Column(Modifier.fillMaxWidth().vaiAllErrore(stato, "righe"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        righe.forEachIndexed { n, r ->
            SchedaRiga(r, costi, Modifier.bersaglio("riga-$n")) { stato.apriRiga(r.id) }
            if (r.id == oreRiga?.id) PilloleOre(stato, r)
            if (r.id == kmRiga?.id) PilloleKm(stato, r, regole, kmProposte)
        }
        repeat(vuote) { k ->
            RigaVuota(
                Modifier.bersaglio("riga-vuota-$k").let { if (k == 0) it.bersaglio("riga-vuota").portaInVista("riga-vuota") else it },
            ) { stato.apriRigaVuota(attivitaBase) }
        }
        PulsanteBordo(
            "Nuova riga", { stato.nuovaRiga(attivitaBase) },
            Modifier.fillMaxWidth().bersaglio("nuova-riga").let { if (vuote == 0) it.bersaglio("riga-vuota").portaInVista("riga-vuota") else it },
            icona = Icone.piu, altezza = 48.dp,
        )
        if (costi && righe.isNotEmpty()) {
            val conImposti = Righe.conImposti(righe, regole)
            TotaliRighe(conImposti.sumOf { it.importo }, conImposti.sumOf { it.conIva }, Modifier.bersaglio("totali-righe"))
        }
        stato.errori["righe"]?.let { Text(it, style = Testi.secondario, color = c.rossoTesto) }
    }
}

/** "Tot. IE 255,00 €" e "Tot. IC 311,10 €" uno accanto all'altro. */
@Composable
internal fun TotaliRighe(ie: Double, ic: Double, modifier: Modifier = Modifier) {
    val c = W.colori
    Row(modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Tot. IE", style = Testi.secondario.copy(fontWeight = FontWeight.Bold), color = c.tenue)
        Text(Numeri.euro(Righe.centesimi(ie)), style = Testi.forte, color = c.testo, modifier = Modifier.weight(1f))
        Text("Tot. IC", style = Testi.secondario.copy(fontWeight = FontWeight.Bold), color = c.tenue)
        Text(Numeri.euro(Righe.centesimi(ic)), style = Testi.forte, color = c.testo)
    }
}

/**
 * Una delle righe vuote pronte (03/12/2026): alta come una riga, col bordo tratteggiato come i pulsanti che aggiungono
 * qualcosa; toccata si apre a schermo intero come le altre righe, con i campi vuoti.
 */
@Composable
private fun RigaVuota(modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = W.colori
    Row(
        modifier.fillMaxWidth().heightIn(min = 60.dp).clip(RoundedCornerShape(16.dp))
            .bordoTratteggiato(c.bordoCampo, 16.dp)
            .clickable(onClick = onClick)
            .semantics { role = Role.Button }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Riga vuota", style = Testi.forte, color = c.tenue, modifier = Modifier.weight(1f), maxLines = 1)
        Icon(Icone.matita, null, tint = c.tenue, modifier = Modifier.size(20.dp))
    }
}

/** Una riga come scheda: codice · nome, sotto "2 Ore × 45,00 €"; a destra Tot. IE e l'IVA (solo coi soldi). */
@Composable
internal fun SchedaRiga(r: RigaLavoro, costi: Boolean, modifier: Modifier = Modifier, onClick: (() -> Unit)?) {
    val c = W.colori
    val senza = !r.conQuantita
    Row(
        modifier.fillMaxWidth().heightIn(min = 60.dp).clip(RoundedCornerShape(16.dp)).background(c.scheda)
            .let { m -> if (onClick != null) m.clickable(onClick = onClick) else m }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(r.titolo, style = Testi.forte, color = c.testo, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(r.dettaglio(costi), style = Testi.secondario.copy(fontWeight = FontWeight.Medium), color = if (senza) c.gialloTesto else c.tenue)
        }
        if (costi) Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(Numeri.euro(r.importoServer?.takeIf { !senza && it == r.importo } ?: r.importo), style = Testi.forte, color = if (senza) c.tenue else c.testo, maxLines = 1)
            Text("IVA " + Servizi.aliquota(r.aliquota), style = Testi.piccolo, color = c.tenue, maxLines = 1)
        }
    }
}

/** Le ore della prima riga di ore a un tocco: 4, 6, 8 h (come le pillole delle ore di prima). */
@Composable
private fun PilloleOre(stato: ModuloStato, r: RigaLavoro) {
    val visita = LocalVisita.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(4.0, 6.0, 8.0).forEach { h ->
            Pillola(
                Numeri.ore(h), r.quantita == h,
                { stato.oreSullaRiga(r.id, h); visita?.azione("ore-${h.toInt()}") },
                Modifier.weight(1f).bersaglio("ore-${h.toInt()}").portaInVista("ore-${h.toInt()}"), altezza = 44.dp,
            )
        }
    }
}

/**
 * I km della riga dei km (12/11/2026, km.md; dalla 1.8.0 sulla riga): Wisper scrive da solo la quantità in un lavoro
 * nuovo; le pillole "Ultima volta", "Dallo studio" e "Senza auto" la confermano o la cambiano.
 */
@Composable
private fun PilloleKm(stato: ModuloStato, r: RigaLavoro, regole: Regole, proposte: Km.Proposte) {
    val c = W.colori
    val visita = LocalVisita.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val ultima = proposte.ultima?.takeIf { it != proposte.studio }
        if (ultima != null) {
            Pillola(
                "Ultima volta · ${Numeri.scrivi(ultima)} km", r.quantita == ultima,
                { stato.scegliKm(Numeri.scrivi(ultima)); visita?.azione("km-ultimi") },
                Modifier.bersaglio("km-ultimi").portaInVista("km-ultimi"), altezza = 44.dp,
            )
        }
        proposte.studio?.let { km ->
            Pillola("Dallo studio · ${Numeri.scrivi(km)} km", r.quantita == km, { stato.scegliKm(Numeri.scrivi(km)); visita?.azione("km-ultimi") },
                if (ultima == null) Modifier.bersaglio("km-ultimi").portaInVista("km-ultimi") else Modifier, altezza = 44.dp)
        }
        Pillola("Senza auto", r.quantita == 0.0, { stato.scegliKm("0") }, altezza = 44.dp)
    }
    if (!regole.kmRimborsati) Text("Questo cliente non rimborsa i km", style = Testi.piccolo, color = c.tenue, modifier = Modifier.padding(horizontal = 4.dp))
}

/** I campi di una riga mentre si scrivono (testo finché non si chiude: "45," non è ancora un numero). */
private class ModuloRiga(r: RigaLavoro) {
    var idServizio by mutableStateOf(r.idServizio)
    var codice by mutableStateOf(r.codice)
    var nome by mutableStateOf(r.nome)
    var quantita by mutableStateOf(Righe.scrivi(r.quantita))
    var unita by mutableStateOf(r.unita.ifBlank { "Nr" })
    var prezzo by mutableStateOf(prezzoNelCampo(r.prezzo))
    var sconto by mutableStateOf(if (r.sconto == 0.0) "" else Righe.scrivi(r.sconto))
    var aliquota by mutableStateOf(r.aliquota)
    var attivita by mutableStateOf(r.attivita)

    fun riempiDa(v: VoceListino, regole: Regole?) {
        val n = Righe.conServizio(riga(RigaLavoro()), v, regole)
        idServizio = n.idServizio; codice = n.codice; nome = n.nome; unita = n.unita
        prezzo = prezzoNelCampo(n.prezzo); aliquota = n.aliquota
        if (Numeri.leggi(sconto) != null && n.sconto == 0.0 && Righe.prezzoImposto(n.genere, regole) != null) sconto = ""
    }

    /**
     * 03/12/2026: il Codice scritto. Col codice di un servizio attivo (senza badare a maiuscole e spazi) la riga prende
     * quel servizio, come [Righe.conCodice]: codice, nome, unità, prezzo e IVA; la quantità resta.
     */
    fun scriviCodice(t: String, listino: List<VoceListino>, regole: Regole?) {
        val v = Righe.servizioDelCodice(t, listino)
        if (v != null && !(idServizio.isNotBlank() && v.id == idServizio)) riempiDa(v, regole) else codice = t
    }

    /** La riga coi campi letti (quelli non numeri restano come in [prima]). */
    fun riga(prima: RigaLavoro): RigaLavoro = prima.copy(
        idServizio = idServizio, codice = codice.trim(), nome = nome.trim(),
        quantita = if (quantita.isBlank()) null else Numeri.leggi(quantita) ?: prima.quantita,
        unita = unita, prezzo = if (prezzo.isBlank()) null else Numeri.leggi(prezzo) ?: prima.prezzo,
        sconto = if (sconto.isBlank()) 0.0 else Numeri.leggi(sconto) ?: prima.sconto,
        aliquota = aliquota, attivita = attivita, importoServer = null, conIvaServer = null,
    )

    /** Il primo errore da dire, o null. Senza i soldi prezzo e sconto non si guardano. */
    fun errore(costi: Boolean): String? {
        if (nome.isBlank() && codice.isBlank()) return "Scrivi il prodotto o servizio"
        if (quantita.isNotBlank() && (Numeri.leggi(quantita) ?: -1.0) < 0) return "La quantità non è un numero"
        if (costi) {
            if (prezzo.isNotBlank() && (Numeri.leggi(prezzo) ?: -1.0) < 0) return "Il prezzo non è un numero"
            if (sconto.isNotBlank() && (Numeri.leggi(sconto) ?: -1.0).let { it < 0 || it > 100 }) return "Lo sconto va da 0 a 100"
        }
        return null
    }
}

/**
 * La schermata di una riga, sopra tutta la pagina del rapportino: Da Prodotti e servizi (la lente), Codice, Prodotto o
 * servizio, Quantità e Unità, Unitario e Sconto, IVA, Attività; in basso Tot. IE e Tot. IC e "Fatto". Quello che c'è
 * nel lavoro cambia solo con Fatto. Con la tariffa fissa (Elettrodinamica) i prezzi di ore, extra, viaggio e km non si
 * cambiano (§1.4).
 */
@Composable
internal fun SchermataRiga(dati: Dati, stato: ModuloStato, aperta: RigaAperta, regole: Regole, attivita: List<AttivitaAteco>) {
    val c = W.colori
    val perm = LocalPermessi.current
    val costi = perm.costi
    val avvisi = remember { Avvisi() }
    val m = remember(aperta) { ModuloRiga(aperta.riga) }
    val listino by dati.listino.collectAsStateWithLifecycle()
    var scegli by remember(aperta) { mutableStateOf(false) }
    // "Nuovo" dalla scelta in Prodotti e servizi: la scheda di un servizio nuovo sopra la riga, che lo prende appena salvato.
    var servizioNuovo by remember(aperta) { mutableStateOf(false) }
    var chiediTogli by remember { mutableStateOf(false) }
    val scorri = rememberScrollState()
    val tastiera = WindowInsets.isImeVisible

    fun chiudi() { stato.rigaAperta = null }
    BackHandler { chiudi() }

    val adesso = m.riga(aperta.riga)
    val imposto = Righe.prezzoImposto(adesso.genere, regole)
    val conti = if (imposto != null) adesso.copy(prezzo = imposto, sconto = 0.0) else adesso

    fun fatto() {
        // Una riga vuota aperta e lasciata vuota si chiude e basta: non entra nel lavoro.
        if (aperta.nuova && Righe.vuota(conti)) { chiudi(); return }
        m.errore(costi)?.let { avvisi.mostra(it); return }
        stato.mettiRiga(conti)
    }

    CompositionLocalProvider(LocalAvvisi provides avvisi) {
        Box(Modifier.fillMaxSize().background(c.fondo)) {
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Box(Modifier.weight(1f).fillMaxWidth().imePadding()) {
                    Column(
                        Modifier.fillMaxSize().verticalScroll(scorri).padding(MarginePagina).padding(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Testata(onIndietro = { chiudi() }, chiudi = true)
                        TitoloPagina(
                            listOf(m.codice.trim(), m.nome.trim()).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "Riga nuova" },
                            sopra = if (aperta.nuova) "Riga nuova" else "Riga",
                        )
                        val servizio = m.idServizio.takeIf { it.isNotBlank() }
                        CampoScelta("Da Prodotti e servizi", if (servizio != null) "Dal servizio ${m.codice.ifBlank { m.nome }}" else "Scritta a mano", vuoto = servizio == null) { scegli = true }
                        CampoTesto(m.codice, { m.scriviCodice(it, listino, regole) }, "Codice", Modifier.bersaglio("riga-codice"))
                        CampoTesto(m.nome, { m.nome = it }, "Prodotto o servizio", Modifier.bersaglio("riga-nome"), righe = 2)
                        CampoTesto(
                            m.quantita, { t -> if (t.all { it.isDigit() || it == ',' || it == '.' }) m.quantita = t }, "Quantità",
                            Modifier.bersaglio("riga-quantita"), segnaposto = "0", tastiera = KeyboardType.Decimal, suffisso = m.unita,
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Unità", style = Testi.secondarioGrande.copy(fontWeight = FontWeight.Bold), color = c.testo)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                (Righe.UNITA + listOf(m.unita).filter { it !in Righe.UNITA }).forEach { u ->
                                    Pillola(u, m.unita == u, { m.unita = u }, altezza = 44.dp)
                                }
                            }
                        }
                        if (costi) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                CampoTesto(
                                    if (imposto != null) prezzoNelCampo(imposto) else m.prezzo,
                                    { t -> if (t.all { it.isDigit() || it == ',' || it == '.' }) m.prezzo = t },
                                    if (imposto != null) "Unitario fisso" else "Unitario", Modifier.weight(1.3f).bersaglio("riga-prezzo"),
                                    segnaposto = "0,00", tastiera = KeyboardType.Decimal, suffisso = "€", abilitato = imposto == null,
                                )
                                CampoTesto(
                                    if (imposto != null) "" else m.sconto,
                                    { t -> if (t.all { it.isDigit() || it == ',' || it == '.' }) m.sconto = t },
                                    "Sconto", Modifier.weight(1f), segnaposto = "0", tastiera = KeyboardType.Decimal, suffisso = "%", abilitato = imposto == null,
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Aliquota IVA", style = Testi.secondarioGrande.copy(fontWeight = FontWeight.Bold), color = c.testo)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    (Righe.ALIQUOTE + listOf(m.aliquota).filter { it !in Righe.ALIQUOTE }).forEach { a ->
                                        Pillola(Servizi.aliquota(a), m.aliquota == a, { m.aliquota = a }, altezza = 44.dp)
                                    }
                                }
                            }
                            if (attivita.isNotEmpty() || m.attivita.isNotBlank()) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Attività", style = Testi.secondarioGrande.copy(fontWeight = FontWeight.Bold), color = c.testo)
                                val codici = attivita.map { it.codice } + listOf(m.attivita).filter { it.isNotBlank() && attivita.none { a -> a.codice == it } }
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    codici.forEach { k -> Pillola(k, m.attivita == k, { m.attivita = k }, altezza = 44.dp) }
                                }
                                attivita.firstOrNull { it.codice == m.attivita }?.descrizione?.takeIf { it.isNotBlank() }?.let {
                                    Text(it, style = Testi.secondario, color = c.tenue)
                                }
                            }
                        }
                        if (!aperta.nuova) PulsanteTesto("Togli la riga", { chiediTogli = true }, Modifier.fillMaxWidth(), colore = c.rossoTesto)
                    }
                    StratoAvvisi(avvisi, Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp))
                }
                // In basso Tot. IE e Tot. IC (coi soldi) e Fatto; con la tastiera aperta si nasconde.
                if (!tastiera) Column(
                    Modifier.fillMaxWidth().background(c.fondo)
                        .drawBehind { drawLine(c.bordoScheda, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx()) }
                        .navigationBarsPadding()
                        .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (costi) TotaliRighe(conti.importo, conti.conIva, Modifier.bersaglio("riga-totali"))
                    PulsantePrincipale("Fatto", { fatto() }, Modifier.bersaglio("riga-fatto"), icona = Icone.spunta)
                }
            }
        }

        if (scegli) FoglioArticoli(
            dati, costi,
            onScelto = { v -> m.riempiDa(v, regole); scegli = false },
            onNuovo = if (perm.modificaServizi && !dati.esempio) ({ scegli = false; servizioNuovo = true }) else null,
            onChiudi = { scegli = false },
        )
        if (servizioNuovo) ServizioNuovoPerRiga(dati, onCreato = { v -> m.riempiDa(v, regole) }, onChiudi = { servizioNuovo = false })
    }

    if (chiediTogli) FoglioConferma(
        "Togliere la riga?",
        "Esce dal lavoro quando salvi il rapportino.",
        "Togli", pericolo = true,
        onConferma = { chiediTogli = false; stato.togliRiga(aperta.riga.id) },
        onAnnulla = { chiediTogli = false },
    )
}

/**
 * La scelta da Prodotti e servizi dentro una riga: con la ricerca; "Nuovo" (per chi può crearli) apre la scheda di un
 * servizio nuovo, che la riga prende appena salvato.
 */
@Composable
internal fun FoglioArticoli(dati: Dati, costi: Boolean, onScelto: (VoceListino) -> Unit, onNuovo: (() -> Unit)?, onChiudi: () -> Unit) {
    val c = W.colori
    val listino by dati.listino.collectAsStateWithLifecycle()
    var cerca by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { dati.aggiornaServizi() }
    FoglioDalBasso(onChiudi) {
        Text("Prodotti e servizi", style = Testi.titoloScheda, color = c.testo)
        CampoCerca(cerca, { cerca = it }, "Cerca codice o nome")
        val voci = Servizi.elenco(listino, cerca, attivi = true)
        if (voci.isEmpty()) TestoVuoto(if (cerca.isBlank()) "Ancora nessun servizio o prodotto" else "Niente con questo nome")
        else Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
            voci.forEachIndexed { n, v ->
                if (n > 0) LineaElenco()
                RigaServizio(v, costi, Modifier.bersaglio("articolo-$n")) { onScelto(v) }
            }
        }
        if (onNuovo != null) PulsanteBordo("Nuovo", onNuovo, Modifier.fillMaxWidth().bersaglio("articolo-nuovo"), icona = Icone.piu, altezza = 52.dp)
    }
}

/**
 * "Nuovo" dalla scelta in Prodotti e servizi di una riga: la scheda di un servizio nuovo sopra la riga aperta. Salvato,
 * la riga lo prende ([onCreato]: codice, nome, unità, prezzo e IVA; la quantità resta); chiuso senza salvare, non
 * succede niente.
 */
@Composable
internal fun ServizioNuovoPerRiga(dati: Dati, onCreato: (VoceListino) -> Unit, onChiudi: () -> Unit) {
    val listino by dati.listino.collectAsStateWithLifecycle()
    val prima = remember { listino.map { it.id }.toSet() }
    var finito by remember { mutableStateOf(false) }
    val nav = remember {
        Navigatore(
            onVai = {}, onIndietro = { finito = true }, onSezione = { _, _ -> }, onApriRapportino = { _, _ -> },
            onNuovoRapportino = { _, _, _ -> },
        )
    }
    LaunchedEffect(finito) {
        if (!finito) return@LaunchedEffect
        listino.firstOrNull { it.id !in prima }?.let(onCreato)
        onChiudi()
    }
    BackHandler { finito = true }
    Box(Modifier.fillMaxSize().background(W.colori.fondo).statusBarsPadding()) {
        SchermataServizio(dati, nav, null)
    }
}

/** Le righe di un lavoro in lettura (Fatturato, o per chi legge soltanto): le schede senza tocco e i totali. */
@Composable
internal fun RigheInLettura(righe: List<RigaLavoro>, costi: Boolean) {
    if (righe.isEmpty()) return
    val c = W.colori
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Righe dettaglio", style = Testi.secondarioGrande.copy(fontWeight = FontWeight.Bold), color = c.testo)
        righe.forEach { SchedaRiga(it, costi, onClick = null) }
        if (costi) TotaliRighe(righe.sumOf { it.importo }, righe.sumOf { it.conIva })
    }
}
