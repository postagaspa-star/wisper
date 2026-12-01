@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package eu.stgm.wisper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.stgm.wisper.Dati
import eu.stgm.wisper.rapportino.CategoriaFiscale
import eu.stgm.wisper.rapportino.Fiscalita
import eu.stgm.wisper.rapportino.ListeFiscali
import eu.stgm.wisper.rapportino.VoceScadenza
import eu.stgm.wisper.rapportino.dataDi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate

/*
 * Fiscalità (docs/gestionale/fiscalita.md, prototipo docs/prototipo/Fiscalita.html): la
 * voce del menu dopo Banche, con tre parti su una riga: Spese personali (si apre qui),
 * Pagamenti e tasse, Dichiarazione. Le prime due sono elenchi di voci coi filtri a
 * pillole (Da fare non guarda l'anno; Tutte sì) e il totale in testa; la terza è la
 * dichiarazione dei redditi di un anno con le sue nove parti (ui/FiscalitaDichiarazione.kt).
 * Le regole sono in rapportino/Fiscalita.kt. Un solo giallo in basso.
 */

/** Le tre parti in cima alla pagina, nell'ordine in cui si vedono. */
enum class ParteFiscalita(val nome: String, val sezione: String) {
    SPESE("Spese personali", Fiscalita.SPESE),
    TASSE("Pagamenti e tasse", Fiscalita.TASSE),
    DICHIARAZIONE("Dichiarazione", ""),
}

/** Dove si era rimasti: resta quando si apre una voce e si torna indietro. */
object RicordoFiscalita {
    var parte by mutableStateOf(ParteFiscalita.SPESE)

    /** Cresce a ogni scrittura: gli elenchi e la dichiarazione si rileggono quando ci si torna. */
    var giro by mutableIntStateOf(0)

    private val filtri = mutableStateMapOf<String, Fiscalita.Filtro>()
    private val anni = mutableStateMapOf<String, String>()
    private val categorie = mutableStateMapOf<String, String>()
    private val cercati = mutableStateMapOf<String, String>()

    /** L'anno della dichiarazione scelto; null = quello che il server apre per primo. */
    var annoDichiarazione by mutableStateOf<Int?>(null)

    /** L'anno della dichiarazione in vista: quello che "Scarica documenti e riepilogo" scarica. */
    var annoInVista by mutableStateOf<Int?>(null)

    fun filtro(sezione: String): Fiscalita.Filtro = filtri[sezione] ?: Fiscalita.Filtro.DA_FARE
    fun filtro(sezione: String, f: Fiscalita.Filtro) { filtri[sezione] = f }
    fun anno(sezione: String): String = anni[sezione] ?: LocalDate.now().year.toString()
    fun anno(sezione: String, a: String) { anni[sezione] = a }
    fun categoria(sezione: String): String = categorie[sezione].orEmpty()
    fun categoria(sezione: String, c: String) { categorie[sezione] = c }
    fun cerca(sezione: String): String = cercati[sezione].orEmpty()
    fun cerca(sezione: String, t: String) { cercati[sezione] = t }

    /** Dalla Casa, dalle notifiche e dalla visita: una parte su un filtro, senza la categoria e la ricerca di prima. */
    fun mostra(p: ParteFiscalita, f: Fiscalita.Filtro = Fiscalita.Filtro.DA_FARE) {
        parte = p
        if (p.sezione.isNotBlank()) {
            filtri[p.sezione] = f
            categorie.remove(p.sezione)
            cercati.remove(p.sezione)
        }
    }

    /** La dichiarazione di un anno (null = quella che si sta preparando). */
    fun mostraDichiarazione(anno: Int?) {
        parte = ParteFiscalita.DICHIARAZIONE
        annoDichiarazione = anno
    }
}

/** La rotta della scheda di una voce: in Fiscalità se ha la sezione (spese, tasse), in Banche se è un'entrata attesa. */
internal fun rottaVoce(id: String, sezione: String): String = if (sezione.isNotBlank()) "fiscalita-voce/$id" else "banche-voce/$id"

/**
 * Le tre parti larghe uguali su una riga sola, anche su uno schermo stretto: il carattere si stringe finché la parola
 * più lunga ("Dichiarazione") ci sta intera; i nomi di due parole vanno a capo.
 */
@Composable
private fun SegmentiParti(scelta: ParteFiscalita, onScelta: (ParteFiscalita) -> Unit, modifier: Modifier = Modifier) {
    val c = W.colori
    val misura = rememberTextMeasurer()
    val densita = LocalDensity.current
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val parti = ParteFiscalita.entries
        val base = Testi.piccolo.copy(fontWeight = FontWeight.ExtraBold)
        val largo = with(densita) { ((maxWidth - 8.dp - 4.dp * (parti.size - 1)) / parti.size - 8.dp).toPx() }
        val parola = remember(base, densita.fontScale, densita.density) {
            parti.flatMap { it.nome.split(' ') }.maxOf { misura.measure(it, base, softWrap = false).size.width }
        }
        val stretto = if (parola <= largo || parola <= 0) 1f else (largo / parola).coerceAtLeast(0.7f)
        val stile = if (stretto == 1f) base else base.copy(fontSize = base.fontSize * stretto, lineHeight = base.lineHeight * stretto)
        Row(
            Modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(RoundedCornerShape(14.dp)).background(c.superficie2).padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            parti.forEach { p ->
                val su = p == scelta
                Box(
                    Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp).clip(RoundedCornerShape(11.dp))
                        .background(if (su) c.foglio else Color.Transparent)
                        .clickable { onScelta(p) }
                        .semantics { role = Role.Tab; selected = su }
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(p.nome, style = stile.copy(fontWeight = if (su) FontWeight.ExtraBold else FontWeight.Bold), color = if (su) c.testo else c.testo2, textAlign = TextAlign.Center, maxLines = 2)
                }
            }
        }
    }
}

@Composable
fun SchermataFiscalita(dati: Dati, nav: Navigatore) {
    val c = W.colori
    val scrive = scriveBanche()
    val parte = RicordoFiscalita.parte
    val (scarico, scarica) = rememberScaricaDichiarazione(dati)
    val conGiallo = parte == ParteFiscalita.DICHIARAZIONE || scrive
    Box(Modifier.fillMaxSize().background(c.fondo)) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(top = 10.dp, bottom = if (conGiallo) 130.dp else 40.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            TestataMenu()
            TitoloPagina("Fiscalità")
            SegmentiParti(parte, { RicordoFiscalita.parte = it }, Modifier.bersaglio("fiscalita-parti"))
            when (parte) {
                ParteFiscalita.SPESE, ParteFiscalita.TASSE -> PaginaVociFiscali(dati, nav, parte.sezione, scrive)
                ParteFiscalita.DICHIARAZIONE -> ContenutoDichiarazione(dati, nav, RicordoFiscalita.annoDichiarazione, "", onAnno = { RicordoFiscalita.annoDichiarazione = it })
            }
        }
        when {
            parte == ParteFiscalita.DICHIARAZIONE -> FondoConPulsante(Modifier.align(Alignment.BottomCenter)) {
                PulsantePrincipale(
                    if (scarico) "Preparo…" else "Scarica documenti e riepilogo", { RicordoFiscalita.annoInVista?.let(scarica) },
                    Modifier.bersaglio("scarica-dichiarazione"), icona = Icone.scarica, abilitato = !scarico && RicordoFiscalita.annoInVista != null,
                )
            }
            scrive -> FondoConPulsante(Modifier.align(Alignment.BottomCenter)) {
                PulsantePrincipale(Fiscalita.nuova(parte.sezione), { nav.vai("fiscalita-voce-nuova/${parte.sezione}") }, Modifier.bersaglio("fiscalita-nuova"), icona = Icone.piu)
            }
        }
    }
}

// ---------------------------------------------------------------------------------- l'elenco di una parte

/** Una pillola dei filtri alta 48 dp: scura se è scelta; con la freccia se apre un elenco. */
@Composable
private fun PillolaFiltro(testo: String, scelta: Boolean, onClick: () -> Unit, elenco: Boolean = false) {
    val c = W.colori
    Row(
        Modifier.height(48.dp).clip(RoundedCornerShape(50))
            .background(if (scelta) c.testo else c.foglio)
            .border(1.5.dp, if (scelta) c.testo else c.bordoCampo, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .semantics { if (elenco) role = Role.DropdownList else { role = Role.Tab; selected = scelta } }
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(testo, style = Testi.secondarioGrande.copy(fontWeight = if (scelta) FontWeight.ExtraBold else FontWeight.Bold), color = if (scelta) c.foglio else c.testo2, maxLines = 1)
        if (elenco) Icon(Icone.giu, null, tint = if (scelta) c.foglio else c.tenue, modifier = Modifier.size(14.dp))
    }
}

/** Un elenco da cui scegliere, in un foglio: la riga scelta ha la spunta. */
@Composable
internal fun <T> FoglioScelta(titolo: String, opzioni: List<Triple<T, String, String?>>, scelta: T, onScelta: (T) -> Unit, onChiudi: () -> Unit) {
    val c = W.colori
    FoglioDalBasso(onChiudi) {
        Text(titolo, style = Testi.titoloScheda, color = c.testo)
        Column(Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
            opzioni.forEachIndexed { i, (valore, nome, sotto) ->
                if (i > 0) LineaElenco()
                RigaVoce(
                    nome, sotto = sotto, freccia = false,
                    fine = if (valore == scelta) ({ Icon(Icone.spunta, "Scelta", tint = c.testo, modifier = Modifier.size(20.dp)) }) else null,
                    onClick = { onScelta(valore) },
                )
            }
        }
    }
}

/** Le categorie di una parte come righe da scegliere, con "Tutte le categorie" in cima se [conTutte]. */
internal fun opzioniCategorie(liste: ListeFiscali, sezione: String, conTutte: Boolean): List<Triple<String, String, String?>> =
    (if (conTutte) listOf(Triple("", "Tutte le categorie", null as String?)) else emptyList()) + liste.di(sezione).map { k: CategoriaFiscale -> Triple(k.id, k.nome, null as String?) }

@Composable
private fun PaginaVociFiscali(dati: Dati, nav: Navigatore, sezione: String, scrive: Boolean) {
    val c = W.colori
    val avvisi = LocalAvvisi.current
    val scope = rememberCoroutineScope()
    var giro by remember { mutableIntStateOf(0) }
    val filtro = RicordoFiscalita.filtro(sezione)
    val anno = RicordoFiscalita.anno(sezione)
    val categoria = RicordoFiscalita.categoria(sezione)
    var cerca by remember(sezione) { mutableStateOf(RicordoFiscalita.cerca(sezione)) }
    // La ricerca parte quando si smette di scrivere, non a ogni lettera.
    var cercato by remember(sezione) { mutableStateOf(RicordoFiscalita.cerca(sezione)) }
    LaunchedEffect(cerca) {
        if (cerca == cercato) return@LaunchedEffect
        delay(400)
        cercato = cerca
        RicordoFiscalita.cerca(sezione, cerca)
    }
    val lettura = rememberLettura(listOf(sezione, filtro, anno, categoria, cercato), giro + RicordoFiscalita.giro * 1000) {
        dati.fase4.scadenze.fiscali(sezione, filtro.segmento, anno, categoria, cercato)
    }
    // Quello che serve alle pillole resta dall'ultima lettura buona: le proposte da confermare, gli anni, le categorie.
    var proposte by remember(sezione) { mutableIntStateOf(0) }
    var anni by remember(sezione) { mutableStateOf(listOf(LocalDate.now().year)) }
    var liste by remember { mutableStateOf(Fiscalita.LISTE) }
    LaunchedEffect(lettura) {
        (lettura as? Lettura.Pronta)?.dato?.let { e ->
            proposte = e.conteggi.proposte
            if (e.anni.isNotEmpty()) anni = e.anni
            liste = e.fiscale
        }
    }
    var foglio by remember { mutableStateOf("") }

    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).bersaglio("fiscalita-filtri"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Fiscalita.pillole(sezione, proposte, filtro).forEach { (f, nome) -> PillolaFiltro(nome, f == filtro, { RicordoFiscalita.filtro(sezione, f) }) }
        if (filtro == Fiscalita.Filtro.TUTTE) PillolaFiltro(Fiscalita.nomeAnno(anno), false, { foglio = "anno" }, elenco = true)
        PillolaFiltro(liste.categoria(sezione, categoria)?.nome ?: "Categoria", categoria.isNotBlank(), { foglio = "categoria" }, elenco = true)
    }
    CampoCerca(cerca, { cerca = it }, if (sezione == Fiscalita.TASSE) "Cerca un pagamento" else "Cerca una spesa")
    when (lettura) {
        is Lettura.InCorso -> { Segnaposto(80.dp); Segnaposto(200.dp) }
        is Lettura.Errore -> SchedaErrore(lettura.messaggio) { giro++ }
        is Lettura.Pronta -> {
            val e = lettura.dato
            val oggi = dataDi(e.oggi) ?: LocalDate.now()
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(Fiscalita.titoloGruppo(filtro, anno).uppercase(), style = Testi.etichetta.copy(fontWeight = FontWeight.ExtraBold), color = c.testo2, modifier = Modifier.weight(1f))
                if (e.voci.isNotEmpty()) Text(euro(Fiscalita.totaleGruppo(filtro, e.totali)), style = Testi.secondarioGrande.copy(fontWeight = FontWeight.Bold), color = c.testo, modifier = Modifier.bersaglio("fiscalita-totale"))
            }
            if (e.voci.isEmpty()) Scheda(orizzontale = 18.dp, verticale = 16.dp) { RigaCalma(Fiscalita.vuoto(filtro, cercato)) }
            else SchedaElenco {
                e.voci.forEachIndexed { i, v ->
                    if (i > 0) LineaElenco()
                    RigaVoceFiscale(
                        v, oggi, onApri = { nav.vai(rottaVoce(v.id, v.sezione.ifBlank { sezione })) },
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
        }
    }

    when (foglio) {
        "anno" -> FoglioScelta(
            "Anno di riferimento",
            anni.map { Triple(it.toString(), it.toString(), null as String?) } + Triple(Fiscalita.TUTTI_GLI_ANNI, "Tutti gli anni", null as String?),
            anno, { RicordoFiscalita.anno(sezione, it); foglio = "" }, { foglio = "" },
        )
        "categoria" -> FoglioScelta("Categoria", opzioniCategorie(liste, sezione, conTutte = true), categoria, { RicordoFiscalita.categoria(sezione, it); foglio = "" }, { foglio = "" })
    }
}

/**
 * Una voce nell'elenco: la descrizione, sotto "data · categoria · tipologia"; a destra l'importo e la pillola dei
 * soldi ("Pagato il 30/11"). I documenti solo se manca qualcosa. Una proposta di Wisper si conferma da qui.
 */
@Composable
internal fun RigaVoceFiscale(v: VoceScadenza, oggi: LocalDate, onApri: () -> Unit, onConferma: (() -> Unit)? = null) {
    val c = W.colori
    val documenti = Fiscalita.segnaleDocumenti(v)
    Column(Modifier.fillMaxWidth().clickable(onClick = onApri).padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(v.descrizione, style = Testi.forte.copy(fontWeight = FontWeight.Bold), color = c.testo, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(Fiscalita.sottoRiga(v, oggi), style = Testi.secondario, color = c.tenue, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(if (v.importo == null) "da scrivere" else euro(v.importo), style = Testi.forte, color = if (v.importo == null) c.tenue else c.testo, maxLines = 1)
                PillolaSegnale(Fiscalita.segnaleSoldi(v))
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

/** "Scarica documenti e riepilogo": lo ZIP dell'anno nel foglio Condividi. Torna se sta preparando e l'azione. */
@Composable
internal fun rememberScaricaDichiarazione(dati: Dati): Pair<Boolean, (Int) -> Unit> {
    val ctx = LocalContext.current
    val avvisi = LocalAvvisi.current
    val scope = rememberCoroutineScope()
    var scarico by remember { mutableStateOf(false) }
    val scarica: (Int) -> Unit = scarica@{ anno ->
        if (scarico) return@scarica
        if (dati.esempio) { avvisi.mostra(SOLO_ESEMPIO); return@scarica }
        scarico = true
        avvisi.mostra("Preparo i documenti…")
        scope.launch {
            dati.fase4.scadenze.pacchettoAnno(anno)
                .onSuccess { f -> condividiFile(ctx, f, Fiscalita.nomeDichiarazione(anno), "application/zip") }
                .onFailure { avvisi.mostra(spiegaErrore2(it, "Il file non si è preparato: riprova")) }
            scarico = false
        }
    }
    return scarico to scarica
}
