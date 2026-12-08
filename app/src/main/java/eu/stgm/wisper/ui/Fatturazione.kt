@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package eu.stgm.wisper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.stgm.wisper.Dati
import eu.stgm.wisper.rapportino.AvvisoParcella
import eu.stgm.wisper.rapportino.Fattura
import eu.stgm.wisper.rapportino.FiltriProforma
import eu.stgm.wisper.rapportino.Giornate
import eu.stgm.wisper.rapportino.Rapportino
import eu.stgm.wisper.rapportino.RapportinoDaFatturare
import eu.stgm.wisper.rapportino.RegoleProforma
import eu.stgm.wisper.rapportino.ScadenzaCommessa
import eu.stgm.wisper.rapportino.VoceDaFatturare
import eu.stgm.wisper.rapportino.dataBreve
import eu.stgm.wisper.rapportino.giornoParole
import kotlinx.coroutines.launch

/*
 * La fatturazione sul telefono dalla 1.10.0 (docs/gestionale/vendite.md, 08/12/2026): la pagina Fatture (Da fatturare ·
 * Fatture · Ricevute · Riepilogo) non c'è più. Una parcella pro-forma nasce dall'Avviso di parcella dei rapportini o da
 * Fatturazione › Parcelle pro-forma › Nuova parcella pro-forma ([SchermataNuovaProforma]): una per cliente. Restano qui i
 * pezzi usati altrove (la fatturazione della commessa, la riga di una fattura, una voce da fatturare).
 */

/** Il giro delle letture della fatturazione: cresce dopo ogni scrittura, così le pagine aperte si rileggono. */
object RicordoFatture {
    var giro by mutableIntStateOf(0)
}

/** Le parcelle pro-forma che si preparano finiscono anche se la pagina se ne va. */
private val ambitoProforma = kotlinx.coroutines.MainScope()

/**
 * Avviso di parcella (vendite.md §4.2, Andrea: "l'invio di una parcella pro-forma"): i [lavori] scelti che si possono
 * fatturare diventano una parcella pro-forma per cliente (preparaFattura); gli altri si saltano e l'avviso dice quali e
 * perché. Con un cliente solo si apre la sua parcella pro-forma, con più clienti la pagina Parcelle pro-forma.
 */
internal fun avvisoDiParcella(dati: Dati, nav: Navigatore, avvisi: Avvisi, lavori: List<Rapportino>, onFatto: () -> Unit = {}) {
    avvisi.mostra("Preparo l'avviso di parcella…")
    ambitoProforma.launch {
        // 1.10.1: anche i lavori delle commesse a corpo (si chiede prima), e il perché di quelli fuori lo dice il server.
        dati.fase4.daFatturare(ancheACorpo = true, perche = lavori.map { it.id }.filter { it.isNotBlank() }).onSuccess { d ->
            val inCoda = dati.viste.value.filter { it.inCoda }.map { it.rapportino.idLocale }.toSet()
            val e = AvvisoParcella.dividi(lavori, d.tutte, d.fuori) { it.idLocale in inCoda }
            when {
                e.perCliente.isEmpty() -> avvisi.mostra(AvvisoParcella.fraseNessuna(e.saltati))
                e.aCorpo.isNotEmpty() -> {
                    val q = RegoleProforma.confermaACorpo(e.aCorpo, e.aCorpo.size)
                    avvisi.chiudi()
                    avvisi.chiedi(q.titolo, q.testo, q.si) {
                        ambitoProforma.launch { if (preparaProforma(dati, nav, avvisi, e.perCliente, e.saltati)) onFatto() }
                    }
                }
                preparaProforma(dati, nav, avvisi, e.perCliente, e.saltati) -> onFatto()
            }
        }.onFailure { avvisi.mostra(spiegaErrore2(it, "L'avviso di parcella non si è preparato: riprova")) }
    }
}

/**
 * Una parcella pro-forma per cliente (preparaFattura, invariata). Con una sola si apre il suo editor, con più la pagina
 * Parcelle pro-forma con l'avviso "Preparate N parcelle pro-forma, una per cliente". Vero se ne ha preparata almeno una.
 */
internal suspend fun preparaProforma(
    dati: Dati,
    nav: Navigatore,
    avvisi: Avvisi,
    per: Map<String, List<VoceDaFatturare>>,
    saltati: List<AvvisoParcella.Saltato> = emptyList(),
): Boolean {
    val fatte = mutableListOf<Fattura>()
    for ((idCliente, voci) in per) {
        val f = dati.fase4.preparaFattura(idCliente, voci, null, ancheACorpo = true).getOrElse {
            avvisi.mostra(spiegaErrore2(it, "La parcella pro-forma non si è preparata: riprova"))
            null
        } ?: break
        fatte.add(f)
    }
    RicordoFatture.giro++
    if (fatte.isEmpty()) return false
    avvisi.mostra(AvvisoParcella.fraseFatte(fatte.map { it.riferimento }, saltati))
    if (fatte.size == 1) nav.apriPila(Sezione.FATTURAZIONE, listOf("invoice/proforma", "fattura/${fatte[0].id}"))
    else nav.apriPila(Sezione.FATTURAZIONE, listOf("invoice/proforma"))
    return true
}

// ---------------------------------------------------------------------------------- nuova parcella pro-forma

/**
 * Nuova parcella pro-forma (vendite.md §4.3, Andrea: "una schermata grande con i rapportini da fatturare, la barra di
 * ricerca e i filtri"): i rapportini da fatturare (una riga = un rapportino per cliente, coi suoi lavori), la ricerca e i
 * filtri cliente, mese, commessa e progetto, la casella per rapportino e Scegli tutti; sotto, per i clienti scelti (o per
 * tutti se non ce n'è), le altre cose da fatturare (spese al cliente, scadenze delle commesse a corpo, ticket). Il giallo
 * Prepara la parcella pro-forma ne fa una per cliente. "Senza rapportini" fa una parcella pro-forma vuota.
 */
@Composable
fun SchermataNuovaProforma(dati: Dati, nav: Navigatore) {
    val c = W.colori
    val avvisi = LocalAvvisi.current
    val visita = LocalVisita.current
    val scrive = scriveFatture()
    var giro by remember { mutableIntStateOf(0) }
    val lettura = rememberLettura(Unit, giro + RicordoFatture.giro * 1000) { dati.fase4.daFatturare(ancheACorpo = true) }
    val viste by dati.viste.collectAsStateWithLifecycle()
    val storico by dati.storico.collectAsStateWithLifecycle()
    var filtri by remember { mutableStateOf(FiltriProforma()) }
    var scelti by remember { mutableStateOf(setOf<String>()) }
    var sceltiAltri by remember { mutableStateOf(setOf<String>()) }
    var foglio by remember { mutableStateOf<String?>(null) }
    var preparo by remember { mutableStateOf(false) }
    // 1.10.1: la domanda prima di mettere i lavori di una commessa a corpo.
    var chiediCorpo by remember { mutableStateOf<RegoleProforma.Conferma?>(null) }
    val d = (lettura as? Lettura.Pronta)?.dato
    val lavori = remember(viste, storico) {
        (storico + viste).map { it.rapportino }.filter { it.id.isNotBlank() }.associateBy { it.id }
    }
    val elenco = remember(d, lavori) { d?.let { RegoleProforma.elenco(it, lavori) } }
    val rapportini = elenco?.rapportini.orEmpty()
    val altre = elenco?.altre.orEmpty()
    val inVista = rapportini.filter { RegoleProforma.passa(it, filtri) }
    val clientiScelti = RegoleProforma.clientiScelti(rapportini, scelti, filtri)
    val altreInVista = RegoleProforma.altreInVista(altre, clientiScelti)
    // Le altre cose di un cliente non più scelto si tolgono dalla scelta.
    val altriScelti = sceltiAltri.filter { k -> altreInVista.any { it.chiave == k } }.toSet()
    val per = RegoleProforma.perCliente(rapportini, scelti, altre, altriScelti)
    val quante = rapportini.count { it.chiave in scelti } + altriScelti.size
    val totale = RegoleProforma.totale(rapportini, scelti, altre, altriScelti)

    Box(Modifier.fillMaxSize().background(c.fondo)) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(MarginePagina).padding(bottom = 190.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Testata(onIndietro = { nav.indietro() }, chiudi = true) {
                if (scrive) PulsanteTesto("Senza rapportini", { nav.vai("fattura-nuova") }, Modifier.bersaglio("senza-rapportini"), colore = c.testo)
            }
            TitoloPagina("Nuova parcella pro-forma", sopra = "Fatturazione")
            when {
                elenco == null -> StatoLettura(lettura) { giro++ }
                else -> {
                    CampoCerca(filtri.testo, { filtri = filtri.copy(testo = it) }, "Rapportino, cliente, commessa")
                    val clienti = RegoleProforma.clienti(rapportini, altre)
                    val mesi = RegoleProforma.mesi(rapportini)
                    val commesse = RegoleProforma.commesse(rapportini)
                    val progetti = RegoleProforma.progetti(rapportini)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PillolaFiltro(clienti.firstOrNull { it.first == filtri.cliente }?.second ?: "Tutti i clienti", filtri.cliente.isNotBlank(), "filtro-cliente") { foglio = "cliente" }
                        if (mesi.isNotEmpty()) PillolaFiltro(mesi.firstOrNull { it.first == filtri.mese }?.second ?: "Tutti i mesi", filtri.mese.isNotBlank(), "filtro-mese") { foglio = "mese" }
                        if (commesse.isNotEmpty()) PillolaFiltro(filtri.commessa.ifBlank { "Tutte le commesse" }, filtri.commessa.isNotBlank(), "filtro-commessa") { foglio = "commessa" }
                        if (progetti.isNotEmpty()) PillolaFiltro(filtri.progetto.ifBlank { "Tutti i progetti" }, filtri.progetto.isNotBlank(), "filtro-progetto") { foglio = "progetto" }
                    }
                    if (scrive && inVista.isNotEmpty()) {
                        val tutti = inVista.all { it.chiave in scelti }
                        val qualcuno = inVista.any { it.chiave in scelti }
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
                                .toggleable(value = tutti, role = Role.Checkbox, onValueChange = {
                                    scelti = if (tutti) scelti - inVista.map { it.chiave }.toSet() else scelti + inVista.map { it.chiave }
                                    visita?.azione("scegli-tutto")
                                })
                                .bersaglio("scegli-tutto"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CasellaTre(tutti, parziale = qualcuno && !tutti)
                            Spacer(Modifier.width(4.dp))
                            Text("Scegli tutti", style = Testi.pulsanteSecondario, color = c.testo, modifier = Modifier.weight(1f))
                            Text(Testo.quanti(inVista.size, "rapportino", "rapportini"), style = Testi.secondario, color = c.tenue)
                        }
                    }
                    SchedaElenco {
                        when {
                            rapportini.isEmpty() -> RigaCalma("Nessun rapportino da fatturare")
                            inVista.isEmpty() -> RigaCalma("Nessun rapportino con questi filtri")
                        }
                        inVista.forEachIndexed { i, x ->
                            if (i > 0) LineaElenco()
                            RigaRapportinoDaFatturare(x, x.chiave in scelti, scrive, Modifier.let { if (i == 0) it.bersaglio("rapportino-pf-0") else it }) {
                                scelti = if (x.chiave in scelti) scelti - x.chiave else scelti + x.chiave
                            }
                        }
                    }
                    if (altreInVista.isNotEmpty()) {
                        TitoloSezione(
                            if (clientiScelti.isEmpty()) "Altre cose da fatturare"
                            else if (clientiScelti.size == 1) "Altre cose da fatturare per lo stesso cliente" else "Altre cose da fatturare per gli stessi clienti",
                        )
                        SchedaElenco {
                            altreInVista.forEachIndexed { i, v ->
                                if (i > 0) LineaElenco()
                                RigaVoceDaFatturare(
                                    v, v.chiave in altriScelti, scrive,
                                    sotto = listOf(v.cliente, quandoAltro(v), v.dettaglio).filter { it.isNotBlank() }.joinToString(" · "),
                                    onCambia = { sceltiAltri = if (v.chiave in altriScelti) altriScelti - v.chiave else altriScelti + v.chiave },
                                    onLungo = {},
                                )
                            }
                        }
                    }
                }
            }
        }
        if (scrive) FondoConPulsante(Modifier.align(Alignment.BottomCenter), sopraBarra = false) {
            Text(
                if (quante == 0) "Scegli i rapportini da fatturare"
                else listOfNotNull(
                    Testo.quanti(rapportini.count { it.chiave in scelti }, "rapportino", "rapportini").takeIf { scelti.isNotEmpty() },
                    (if (altriScelti.size == 1) "1 altra cosa" else "${altriScelti.size} altre cose").takeIf { altriScelti.isNotEmpty() },
                    euro(totale), Testo.quanti(per.size, "cliente", "clienti"),
                ).joinToString(" · "),
                style = Testi.secondario.copy(fontWeight = FontWeight.Bold), color = c.tenue,
            )
            PulsantePrincipale(
                if (preparo) "Preparo…" else RegoleProforma.pulsante(per.size),
                {
                    if (preparo) return@PulsantePrincipale
                    if (per.isEmpty()) { avvisi.mostra("Scegli almeno un rapportino"); return@PulsantePrincipale }
                    val aCorpo = RegoleProforma.aCorpoScelti(rapportini, scelti)
                    if (aCorpo.isNotEmpty()) { chiediCorpo = RegoleProforma.confermaACorpo(aCorpo, aCorpo.size); return@PulsantePrincipale }
                    preparo = true
                    visita?.azione("prepara-bozza")
                    ambitoProforma.launch {
                        preparaProforma(dati, nav, avvisi, per)
                        preparo = false
                    }
                },
                Modifier.bersaglio("prepara-proforma"), abilitato = quante > 0 && !preparo, icona = Icone.fatturazione,
            )
        }
    }

    chiediCorpo?.let { q ->
        FoglioConferma(q.titolo, q.testo, q.si, onConferma = {
            chiediCorpo = null
            preparo = true
            visita?.azione("prepara-bozza")
            ambitoProforma.launch {
                preparaProforma(dati, nav, avvisi, per)
                preparo = false
            }
        }, onAnnulla = { chiediCorpo = null })
    }

    foglio?.let { quale ->
        val voci: List<Pair<String, String>> = when (quale) {
            "cliente" -> listOf("" to "Tutti i clienti") + RegoleProforma.clienti(rapportini, altre)
            "mese" -> listOf("" to "Tutti i mesi") + RegoleProforma.mesi(rapportini)
            "commessa" -> listOf("" to "Tutte le commesse") + RegoleProforma.commesse(rapportini).map { it to it }
            else -> listOf("" to "Tutti i progetti") + RegoleProforma.progetti(rapportini).map { it to it }
        }
        val attuale = when (quale) { "cliente" -> filtri.cliente; "mese" -> filtri.mese; "commessa" -> filtri.commessa; else -> filtri.progetto }
        FoglioDalBasso({ foglio = null }) {
            Text(when (quale) { "cliente" -> "Cliente"; "mese" -> "Mese"; "commessa" -> "Commessa"; else -> "Progetto" }, style = Testi.titoloScheda, color = c.testo)
            Column(Modifier.fillMaxWidth().heightIn(max = 440.dp).verticalScroll(rememberScrollState())) {
                voci.forEachIndexed { i, (k, nome) ->
                    if (i > 0) LineaElenco()
                    RigaVoce(nome, freccia = false,
                        fine = if (k == attuale) ({ Icon(Icone.spunta, "Scelto", tint = c.testo, modifier = Modifier.size(20.dp)) }) else null,
                        onClick = {
                            foglio = null
                            filtri = when (quale) {
                                "cliente" -> filtri.copy(cliente = k)
                                "mese" -> filtri.copy(mese = k)
                                "commessa" -> filtri.copy(commessa = k)
                                else -> filtri.copy(progetto = k)
                            }
                        })
                }
            }
        }
    }
}

/** Quando si fattura una cosa che non è un rapportino: la scadenza a parole, la data, o il tipo. */
private fun quandoAltro(v: VoceDaFatturare): String = when (v.tipo) {
    "scadenza" -> ScadenzaCommessa.quandoParole(v.quando, v.data)
    "spesa" -> (if (v.anticipazione) "Spesa anticipata" else "Spesa") + if (v.data.isNotBlank()) " del " + dataBreve(v.data) else ""
    "ticket" -> "Intervento"
    "ore" -> "Ore registrate"
    else -> if (v.data.isNotBlank()) dataBreve(v.data) else ""
}

/** Il filtro della pagina: il nome scelto (o "Tutti i …"), scuro quando c'è un filtro; apre la scelta. */
@Composable
private fun PillolaFiltro(testo: String, scelto: Boolean, bersaglio: String, onClick: () -> Unit) {
    Pillola(testo, scelto, onClick, Modifier.bersaglio(bersaglio), altezza = 48.dp)
}

/** La casella di Scegli tutti: vuota col bordo, piena con la spunta, o col trattino (una parte scelta). */
@Composable
private fun CasellaTre(scelta: Boolean, parziale: Boolean) {
    val c = W.colori
    val piena = scelta || parziale
    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(if (piena) c.testo else c.foglio)
                .border(2.dp, if (piena) c.testo else c.bordoCampo, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
        ) {
            when {
                scelta -> Icon(Icone.spunta, null, tint = c.foglio, modifier = Modifier.size(16.dp))
                parziale -> Box(Modifier.width(12.dp).height(2.5.dp).clip(RoundedCornerShape(2.dp)).background(c.foglio))
            }
        }
    }
}

/** Un rapportino da fatturare: casella, numero e giorno con i lavori, cliente, commesse e progetti, quanto vale. */
@Composable
private fun RigaRapportinoDaFatturare(x: RapportinoDaFatturare, scelta: Boolean, scrive: Boolean, modifier: Modifier = Modifier, onCambia: () -> Unit) {
    val c = W.colori
    Row(
        modifier.fillMaxWidth().heightIn(min = 72.dp)
            .then(if (scelta) Modifier.background(c.scelta) else Modifier)
            .let { if (scrive) it.clickable(onClick = onCambia) else it }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (scrive) CasellaScelta(scelta, "Scegli ${x.numero} di ${x.cliente}", onCambia)
        Column(Modifier.weight(1f).padding(start = 4.dp, end = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(x.cliente.ifBlank { "Senza cliente" }, style = Testi.forte, color = c.testo, maxLines = 2, overflow = TextOverflow.Ellipsis)
            RigaAPezzi(listOf(x.numero, dataBreve(x.data), Giornate.lavori(x.voci.size)), Testi.secondario, c.tenue)
            val cp = (x.commesse + x.progetti).joinToString(" · ")
            if (cp.isNotBlank()) Text(cp, style = Testi.secondario, color = c.testo2, maxLines = 2, overflow = TextOverflow.Ellipsis)
            // 1.10.1: un lavoro di una commessa a corpo (prima di prepararla si chiede).
            if (x.aCorpo.isNotEmpty()) Pillolina("A corpo", c.fatturatoTesto, c.fatturatoFondo, Modifier.padding(top = 2.dp))
        }
        Text(euro(x.importo), style = Testi.secondarioGrande.copy(fontWeight = FontWeight.ExtraBold), color = c.testo)
    }
}

/** Le ore all'italiana. */
internal object Numeri4 {
    fun ore(h: Double) = eu.stgm.wisper.rapportino.Numeri.ore(h)
}

/** Una voce da fatturare: casella, titolo, dettaglio, importo; "Senza IVA" per le spese anticipate. Tocco lungo: già fatturata fuori. */
@Composable
internal fun RigaVoceDaFatturare(
    v: VoceDaFatturare,
    scelta: Boolean,
    scrive: Boolean,
    rientrata: Boolean = false,
    sotto: String? = null,
    onCambia: () -> Unit,
    onLungo: () -> Unit,
) {
    val c = W.colori
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .combinedClickable(enabled = scrive, onClick = onCambia, onLongClick = onLungo)
            .padding(start = if (rientrata) 16.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (scrive) CasellaScelta(scelta, v.titolo, onCambia)
        Column(Modifier.weight(1f).padding(start = 4.dp, top = 6.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val titolo = when (v.tipo) {
                "scadenza" -> v.titolo + if (v.idCommessa.isNotBlank()) " · ${v.idCommessa}" else ""
                "rapportino", "ticket" -> v.id + " · " + v.titolo
                else -> v.titolo
            }
            Text(titolo, style = Testi.forte.copy(fontWeight = FontWeight.Bold), color = c.testo, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val riga = sotto ?: listOf(
                if (v.tipo == "scadenza") ScadenzaCommessa.quandoParole(v.quando, v.data) else if (v.data.isNotBlank()) dataBreve(v.data) else "",
                if (v.tipo == "scadenza") "" else v.dettaglio,
                if (v.senzaPrezzo) "senza prezzo" else "",
            ).filter { it.isNotBlank() }.joinToString(" · ")
            if (riga.isNotBlank()) Text(riga, style = Testi.secondario, color = c.tenue, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(euro(v.importo), style = Testi.secondarioGrande.copy(fontWeight = FontWeight.ExtraBold), color = c.testo)
            if (v.anticipazione) Pillolina("Senza IVA", c.fatturatoTesto, c.fatturatoFondo)
        }
    }
}

// ---------------------------------------------------------------------------------- fatture

/** Una fattura nell'elenco: numero (o Rif. W-15 in grigio), cliente, data, netto, stato; le scadute con "da 12 giorni". */
@Composable
internal fun RigaFatturaElenco(x: Fattura, onClick: () -> Unit) {
    val c = W.colori
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp).clickableRiga(onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if (x.nota) "Nota " + x.numero.ifBlank { x.riferimento } else x.numeroVisto, style = Testi.forte, color = if (x.numero.isBlank()) c.tenue else c.testo)
                Text(x.cliente, style = Testi.forte.copy(fontWeight = FontWeight.Bold), color = c.testo2, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            }
            Text(
                listOf(dataBreve(x.data), if (x.scaduta) "da ${x.giorniScaduta} giorni" else "", if (x.residuo != null && x.pagamento == "in_parte") "restano " + euro(x.residuo) else "")
                    .filter { it.isNotBlank() }.joinToString(" · "),
                style = Testi.secondario, color = if (x.scaduta) c.rossoTesto else c.tenue,
            )
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(euro(x.conti?.netto), style = Testi.forte, color = c.testo)
            PillolaStato4(if (x.nota && x.emessa) "Nota di credito" else x.statoVisto)
        }
    }
}

@Composable
private fun Modifier.clickableRiga(onClick: () -> Unit): Modifier = this.then(Modifier.combinedClickable(onClick = onClick))

// ---------------------------------------------------------------------------------- la fatturazione della commessa

/** Le scadenze di una commessa con lo stato a parola e "1.140,00 fatturati su 3.800,00". */
@Composable
internal fun ScadenzeDellaCommessa(idCommessa: String, sc: List<ScadenzaCommessa>, onApri: (() -> Unit)?) {
    val c = W.colori
    Scheda(orizzontale = 16.dp, verticale = 14.dp, spazio = 6.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CodiceCommessa(idCommessa)
            Text(sc.firstOrNull()?.commessa.orEmpty(), style = Testi.forte, color = c.testo, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (onApri != null) PulsanteTesto("Apri", onApri)
        }
        val fatturato = sc.filter { it.stato == "fatturata" || it.stato == "incassata" }.sumOf { it.importo ?: 0.0 }
        Text(euro(fatturato).removeSuffix(" €") + " fatturati su " + euro(sc.sumOf { it.importo ?: 0.0 }).removeSuffix(" €"), style = Testi.secondario, color = c.tenue)
        sc.forEach { s ->
            LineaElenco()
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(s.descrizione, style = Testi.forte.copy(fontWeight = FontWeight.Bold), color = c.testo)
                    Text(ScadenzaCommessa.quandoParole(s.quando, s.data), style = Testi.secondario, color = c.tenue)
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(euro(s.importo), style = Testi.secondarioGrande.copy(fontWeight = FontWeight.ExtraBold), color = c.testo)
                    val parola = s.statoVisto
                    when (s.stato) {
                        "incassata" -> Pillolina(parola, c.firmatoTesto, c.firmatoFondo)
                        "fatturata", "in_bozza" -> Pillolina(parola, c.inviatoTesto, c.inviatoFondo)
                        else -> Pillolina(parola, c.fatturatoTesto, c.fatturatoFondo)
                    }
                }
            }
        }
    }
}

/** Per [giornoParole] negli altri file. */
internal fun giornoDi(iso: String): String = giornoParole(iso)

/**
 * La fatturazione della commessa (§13.1, §15.12): come si fattura, contratto,
 * fatturato, incassato, da fatturare, in bozza, previsto; le scadenze di pagamento
 * col loro stato; le fatture. Solo per chi vede le fatture.
 */
@Composable
internal fun FatturazioneDellaCommessa(dati: Dati, idCommessa: String, nav: Navigatore) {
    val c = W.colori
    var giro by remember { mutableIntStateOf(0) }
    val lettura = rememberLettura(idCommessa, giro + RicordoFatture.giro * 1000) { dati.fase4.fatturazioneCommessa(idCommessa) }
    when (lettura) {
        is Lettura.InCorso -> Segnaposto(120.dp)
        is Lettura.Errore -> SchedaErrore(lettura.messaggio) { giro++ }
        is Lettura.Pronta -> {
            val f = lettura.dato
            Text("Come si fattura: " + eu.stgm.wisper.rapportino.FatturazioneCommessa.modoParole(f.modoFatturazione), style = Testi.secondarioGrande, color = c.tenue)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RiquadroEuro("Contratto", f.contratto, Modifier.weight(1f))
                RiquadroEuro("Fatturato", f.fatturato, Modifier.weight(1f))
                RiquadroEuro("Incassato", f.incassato, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RiquadroEuro("Da fatturare", f.daFatturare, Modifier.weight(1f))
                RiquadroEuro("In bozza", f.inBozza, Modifier.weight(1f))
                RiquadroEuro("Previsto", f.previsto, Modifier.weight(1f))
            }
            if (f.scadenze.isNotEmpty()) ScadenzeDellaCommessa(idCommessa, f.scadenze, null)
            if (f.fatture.isNotEmpty()) {
                TitoloSezione("Fatture")
                SchedaElenco {
                    f.fatture.forEachIndexed { i, x ->
                        if (i > 0) LineaElenco()
                        RigaFatturaElenco(x) { nav.vai("fattura/${x.id}") }
                    }
                }
            }
        }
    }
}
