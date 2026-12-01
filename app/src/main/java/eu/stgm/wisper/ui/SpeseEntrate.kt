@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package eu.stgm.wisper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.stgm.wisper.Dati
import eu.stgm.wisper.rapportino.ColoreStato
import eu.stgm.wisper.rapportino.ConteggiVoci
import eu.stgm.wisper.rapportino.RegoleScadenze
import eu.stgm.wisper.rapportino.Segnale
import eu.stgm.wisper.rapportino.VoceScadenza
import eu.stgm.wisper.rapportino.dataDi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate

/*
 * Banche › Entrate attese (scadenziario.md, poi fiscalita.md): le voci in entrata dello
 * scadenziario. Fino alla 1.6.0 qui c'erano anche le spese e i tributi ("Spese ed
 * entrate"): ora stanno in Fiscalità (ui/Fiscalita.kt). Si apre su quello che resta da
 * fare; le pillole filtrano, i gruppi dicono cosa è scaduto, cosa scade in settimana e
 * cosa più avanti. Soldi e documenti sono due stati: la pillola dei documenti compare solo
 * quando mancano. Le regole sono in rapportino/Scadenze.kt ([RegoleScadenze]).
 */

/** Dove si era rimasti nell'elenco: resta quando si apre una voce e si torna indietro. */
object RicordoVoci {
    var filtro by mutableStateOf(RegoleScadenze.Filtro.APERTE)
    var cerca by mutableStateOf("")
    var conteggi by mutableStateOf(ConteggiVoci())

    /** Dalla Dashboard e dalle notifiche: l'elenco su un filtro, senza la ricerca di prima. */
    fun mostra(f: RegoleScadenze.Filtro) {
        filtro = f
        cerca = ""
    }
}

/** Una parola di stato col suo colore (soldi, documenti, ruolo di un allegato). */
@Composable
internal fun PillolaSegnale(s: Segnale, modifier: Modifier = Modifier) {
    if (s.testo.isBlank()) return
    val c = W.colori
    val (testo, fondo) = when (s.colore) {
        ColoreStato.ROSSO -> c.rossoTesto to c.rossoTenue
        ColoreStato.AMBRA -> c.gialloTesto to c.gialloTenue
        ColoreStato.VERDE -> c.firmatoTesto to c.firmatoFondo
        ColoreStato.BLU -> c.inviatoTesto to c.inviatoFondo
        else -> c.fatturatoTesto to c.fatturatoFondo
    }
    Pillolina(s.testo, testo, fondo, modifier)
}

/** I filtri come pillole alte 48 dp che scorrono di lato. */
@Composable
private fun <T> PilloleScorrevoli(opzioni: List<Pair<T, String>>, scelta: T, onScelta: (T) -> Unit, modifier: Modifier = Modifier) {
    val c = W.colori
    val scorri = rememberScrollState()
    // La pillola scelta resta in vista: arrivando da una notifica può essere l'ultima della fila.
    // Si muove solo la fila (non la pagina), e solo se la pillola è tagliata.
    val posti = remember { mutableStateMapOf<Int, Pair<Int, Int>>() }
    var largo by remember { mutableIntStateOf(0) }
    val margine = with(LocalDensity.current) { 16.dp.roundToPx() }
    val indice = opzioni.indexOfFirst { it.first == scelta }
    val posto = posti[indice]
    LaunchedEffect(indice, posto, largo) {
        val (sinistra, larghezza) = posto ?: return@LaunchedEffect
        if (largo <= 0) return@LaunchedEffect
        val vista = scorri.value
        when {
            sinistra - margine < vista -> scorri.animateScrollTo((sinistra - margine).coerceAtLeast(0))
            sinistra + larghezza + margine > vista + largo -> scorri.animateScrollTo(sinistra + larghezza + margine - largo)
        }
    }
    Row(modifier.fillMaxWidth().onSizeChanged { largo = it.width }.horizontalScroll(scorri), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        opzioni.forEachIndexed { i, (valore, nome) ->
            val su = valore == scelta
            Box(
                Modifier.onPlaced { posti[i] = it.positionInParent().x.toInt() to it.size.width }
                    .height(48.dp).clip(RoundedCornerShape(50))
                    .background(if (su) c.testo else c.foglio)
                    .border(1.5.dp, if (su) c.testo else c.bordoCampo, RoundedCornerShape(50))
                    .clickable { onScelta(valore) }
                    .semantics { role = Role.Tab; selected = su }
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(nome, style = Testi.secondarioGrande.copy(fontWeight = if (su) FontWeight.ExtraBold else FontWeight.Bold), color = if (su) c.foglio else c.testo2, maxLines = 1)
            }
        }
    }
}


/** Banche › Entrate attese: le voci in entrata (senza sezione). Spese e tasse stanno in Fiscalità. */
@Composable
internal fun PaginaEntrateAttese(dati: Dati, nav: Navigatore, scrive: Boolean) {
    val c = W.colori
    val avvisi = LocalAvvisi.current
    val scope = rememberCoroutineScope()
    var giro by remember { mutableIntStateOf(0) }
    val filtro = RegoleScadenze.filtroEntrate(RicordoVoci.filtro)
    var cerca by remember { mutableStateOf(RicordoVoci.cerca) }
    // La ricerca parte quando si smette di scrivere, non a ogni lettera.
    var cercato by remember { mutableStateOf(RicordoVoci.cerca) }
    LaunchedEffect(cerca) {
        if (cerca == cercato) return@LaunchedEffect
        delay(400)
        cercato = cerca
        RicordoVoci.cerca = cerca
    }
    val lettura = rememberLettura(filtro to cercato, giro + RicordoBanche.giro * 1000) { dati.fase4.scadenze.entrate(filtro.segmento, cercato) }
    LaunchedEffect(lettura) { (lettura as? Lettura.Pronta)?.let { RicordoVoci.conteggi = it.dato.conteggi } }
    // I gruppi lunghi (Più avanti, Chiuse) aperti per intero con "Mostra le altre".
    var interi by remember(filtro, cercato) { mutableStateOf(emptySet<String>()) }

    PilloleScorrevoli(RegoleScadenze.pilloleEntrate(RicordoVoci.conteggi), filtro, { RicordoVoci.filtro = it }, Modifier.bersaglio("filtri-voci"))
    CampoCerca(cerca, { cerca = it }, "Cerca un'entrata")
    when (lettura) {
        is Lettura.InCorso -> { Segnaposto(80.dp); Segnaposto(200.dp) }
        is Lettura.Errore -> SchedaErrore(lettura.messaggio) { giro++ }
        is Lettura.Pronta -> {
            val oggi = dataDi(lettura.dato.oggi) ?: LocalDate.now()
            val gruppi = RegoleScadenze.gruppi(lettura.dato.voci, oggi)
            if (gruppi.isEmpty()) Scheda(orizzontale = 18.dp, verticale = 16.dp) { RigaCalma(if (cercato.isNotBlank()) "Niente con «$cercato»." else RegoleScadenze.vuotoEntrate(filtro)) }
            gruppi.forEach { g ->
                val inVista = RegoleScadenze.inVista(g.chiave, cercato.isNotBlank())
                val corte = inVista != null && g.chiave !in interi && g.voci.size > inVista
                val voci = if (corte) g.voci.take(inVista ?: g.voci.size) else g.voci
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(g.titolo.uppercase(), style = Testi.etichetta.copy(fontWeight = FontWeight.ExtraBold), color = if (g.rosso) c.rossoTesto else c.testo2, modifier = Modifier.weight(1f))
                    if (g.totale.isNotBlank()) Text(g.totale, style = Testi.secondarioGrande.copy(fontWeight = FontWeight.Bold), color = if (g.rosso) c.rossoTesto else c.testo)
                }
                SchedaElenco {
                    voci.forEachIndexed { i, v ->
                        if (i > 0) LineaElenco()
                        RigaVoceScadenza(
                            v, oggi, onApri = { nav.vai(rottaVoce(v.id, v.sezione)) },
                            onConferma = if (scrive && v.proposta && v.aperta && v.puoScrivere) ({
                                scope.launch {
                                    dati.fase4.scadenze.conferma(v.id)
                                        .onSuccess { avvisi.mostra("Proposta confermata: " + v.descrizione); giro++ }
                                        .onFailure { avvisi.mostra(spiegaErrore2(it, "Non è stata confermata: riprova")) }
                                }
                            }) else null,
                        )
                    }
                }
                if (corte) PulsanteTesto("Mostra le altre ${g.voci.size - voci.size}", { interi = interi + g.chiave }, Modifier.fillMaxWidth())
            }
        }
    }
}

/**
 * Una voce nell'elenco: titolo, sotto in piccolo scadenza · categoria · "ogni mese"; a destra l'importo ("da
 * scrivere" se non si sa, verde col + per le entrate) e la pillola dei soldi. I documenti solo se mancano.
 */
@Composable
internal fun RigaVoceScadenza(v: VoceScadenza, oggi: LocalDate, onApri: () -> Unit, onConferma: (() -> Unit)? = null) {
    val c = W.colori
    val documenti = RegoleScadenze.segnaliRiga(v).drop(1).firstOrNull()
    Column(Modifier.fillMaxWidth().clickable(onClick = onApri).padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(v.descrizione, style = Testi.forte.copy(fontWeight = FontWeight.Bold), color = c.testo, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(RegoleScadenze.sottoRiga(v, oggi), style = Testi.secondario, color = if (v.scaduto) c.rossoTesto else c.tenue)
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    RegoleScadenze.importoRiga(v), style = Testi.forte,
                    color = when {
                        v.importo == null -> c.tenue
                        v.entrata -> c.firmatoTesto
                        else -> c.testo
                    },
                    maxLines = 1,
                )
                PillolaSegnale(RegoleScadenze.segnaleSoldi(v))
            }
        }
        if (documenti != null || onConferma != null) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (documenti != null) PillolaSegnale(documenti)
                Spacer(Modifier.weight(1f))
                if (onConferma != null) PulsanteBordo("Conferma", onConferma, icona = Icone.spunta, altezza = 48.dp)
            }
        }
    }
}
