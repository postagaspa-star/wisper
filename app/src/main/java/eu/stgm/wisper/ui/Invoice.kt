@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package eu.stgm.wisper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.stgm.wisper.Dati
import eu.stgm.wisper.rapportino.Anagrafiche
import eu.stgm.wisper.rapportino.AttivitaAteco
import eu.stgm.wisper.rapportino.CodiceSdi
import eu.stgm.wisper.rapportino.Moduli
import eu.stgm.wisper.rapportino.PaginaInvoice
import eu.stgm.wisper.rapportino.ParteInvoice
import eu.stgm.wisper.rapportino.RegoleInvoice
import eu.stgm.wisper.rapportino.RigaInvoice
import eu.stgm.wisper.rapportino.Righe
import eu.stgm.wisper.rapportino.RiepilogoInvoice
import eu.stgm.wisper.rapportino.StatoPec
import kotlinx.coroutines.launch
import java.time.LocalDate

/*
 * Invoice sul telefono (1.8.0, docs/gestionale/invoice.md §3, §4, §6 e il prototipo docs/prototipo/Invoice.html, vista
 * Telefono): Vendite, Acquisti, Preventivi e Parcelle pro-forma col riepilogo dell'anno in una scheda (sei numeri su due
 * colonne e la barra) e l'elenco a schede (soggetto con l'etichetta, totale, numero e data, stato, scadenza, il codice
 * SdI tondo a destra); la finestra "Notifiche SdI" e la legenda dei codici; le Impostazioni di Invoice (gli acquisti
 * dalla PEC, le attività ATECO, i collegamenti a regole e dati).
 */

/** Anno, stato e ricerca di ogni pagina, finché l'app è aperta (tornando alla pagina si ritrovano). */
object RicordoInvoice {
    val anno = mutableStateMapOf<ParteInvoice, String>()
    val stato = mutableStateMapOf<ParteInvoice, String>()
    val cerca = mutableStateMapOf<ParteInvoice, String>()
}

/** Il colore di una pillola, dal nome che manda il server o che dà [RegoleInvoice.colore]. */
private data class Toni(val testo: Color, val fondo: Color)

@Composable
private fun toni(colore: String): Toni {
    val c = W.colori
    return when (colore) {
        "verde" -> Toni(c.firmatoTesto, c.firmatoFondo)
        "giallo" -> Toni(c.ambraTesto, c.ambraFondo)
        "rosso" -> Toni(c.rossoTesto, c.rossoTenue)
        "blu" -> Toni(c.inviatoTesto, c.inviatoFondo)
        else -> Toni(c.testo2, c.superficie2)
    }
}

// ---------------------------------------------------------------------------------- le quattro pagine

@Composable
fun SchermataInvoice(dati: Dati, nav: Navigatore, parte: ParteInvoice) {
    val c = W.colori
    val perm = LocalPermessi.current
    val avvisi = LocalAvvisi.current
    val anno = RicordoInvoice.anno[parte].orEmpty()
    val stato = RicordoInvoice.stato[parte].orEmpty()
    val cerca = RicordoInvoice.cerca[parte].orEmpty()
    var giro by remember { mutableIntStateOf(0) }
    val lettura = rememberLettura(Triple(parte, anno, stato), giro) { dati.fase4.invoice.pagina(parte, anno, stato) }
    // L'ultima pagina letta resta in vista mentre se ne legge un'altra (cambiando anno o stato niente segnaposto).
    var ultima by remember(parte) { mutableStateOf<PaginaInvoice?>(null) }
    (lettura as? Lettura.Pronta)?.dato?.let { if (ultima !== it) ultima = it }
    val p = (lettura as? Lettura.Pronta)?.dato ?: ultima
    var sdi by remember { mutableStateOf<RigaInvoice?>(null) }
    var legenda by remember { mutableStateOf(false) }
    var anni by remember { mutableStateOf(false) }
    var nuovoPreventivo by remember { mutableStateOf(false) }
    val oggi = LocalDate.now()

    // L'azione gialla (§3): Importa XML, Nuovo preventivo, Nuova parcella pro-forma (1.10.0, vendite.md §4.3); solo per chi può.
    val azione: (() -> Unit)? = when (parte) {
        ParteInvoice.VENDITE, ParteInvoice.ACQUISTI -> if (perm.modifica(Moduli.FATTURAZIONE)) ({ nav.vai("fatture-importa") }) else null
        ParteInvoice.PREVENTIVI -> if (perm.modifica(Moduli.PREVENTIVI)) ({ nuovoPreventivo = true }) else null
        ParteInvoice.PROFORMA -> if (perm.modifica(Moduli.FATTURAZIONE) && perm.costi) ({ nav.vai("proforma-nuova") }) else null
    }

    Box(Modifier.fillMaxSize().background(c.fondo)) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(MarginePagina)
                .padding(bottom = if (azione != null) SpazioSottoBarra else 40.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Testata(onIndietro = { nav.indietro() })
            // 06/12/2026 (menu.md): il gruppo del menu si chiama di nuovo Fatturazione (era Invoice).
            TitoloPagina(parte.titolo, sopra = "Fatturazione")
            if (parte == ParteInvoice.PREVENTIVI) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PulsanteRiga("Contratti", { nav.vai("contratti") })
            }
            when {
                p != null -> {
                    SchedaRiepilogo(p.riepilogo, parte, Modifier.bersaglio("invoice-riepilogo"))
                    // Anno e stato: l'anno apre la scelta, gli stati a un tocco (come le pillole del prototipo).
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PillolaAnno(p.anno.ifBlank { oggi.year.toString() }) { anni = true }
                        p.stati.forEach { (codice, nome) ->
                            val scelto = codice == stato || (stato.isBlank() && (codice == "tutte" || codice == "tutti"))
                            Pillola(nome, scelto, { RicordoInvoice.stato[parte] = if (codice == "tutte" || codice == "tutti") "" else codice }, Modifier.bersaglio("invoice-stato-$codice"), altezza = 44.dp)
                        }
                    }
                    CampoCerca(cerca, { RicordoInvoice.cerca[parte] = it }, "Numero, ${parte.soggetto}, totale")
                    val testo = Anagrafiche.normalizza(cerca)
                    val righe = if (testo.isBlank()) p.righe else p.righe.filter { r ->
                        listOf(r.numero, r.soggetto, r.oggetto, eu.stgm.wisper.rapportino.Numeri.scrivi(r.totale)).any { Anagrafiche.normalizza(it).contains(testo) }
                    }
                    Text(Testo.quanti(righe.size, "documento", "documenti"), style = Testi.secondario.copy(fontWeight = FontWeight.Bold), color = c.tenue)
                    if (righe.isEmpty()) Scheda(orizzontale = 18.dp, verticale = 4.dp) { RigaCalma(if (p.righe.isEmpty()) "Niente in questo anno" else "Niente con questi filtri") }
                    righe.forEachIndexed { i, r ->
                        SchedaDocumento(
                            r, parte, oggi, Modifier.bersaglio("invoice-riga-$i"),
                            onSdi = if (parte.conSdi) ({ sdi = r }) else null,
                        ) {
                            // 08/12/2026 (vendite.md §6): vendite, parcelle pro-forma e preventivi si aprono sull'anteprima.
                            when (parte) {
                                ParteInvoice.ACQUISTI -> nav.vai("ricevuta/${r.id}")
                                ParteInvoice.PREVENTIVI -> nav.vai("anteprima/preventivo/${r.id}")
                                else -> nav.vai("anteprima/fattura/${r.id}")
                            }
                        }
                    }
                    if (lettura is Lettura.Errore) Text(lettura.messaggio, style = Testi.secondario, color = c.rossoTesto)
                }
                else -> StatoLettura(lettura) { giro++ }
            }
        }
        if (azione != null) FondoConPulsante(Modifier.align(Alignment.BottomCenter)) {
            PulsantePrincipale(
                parte.azione, azione, Modifier.bersaglio(if (parte == ParteInvoice.PROFORMA) "nuova-proforma" else "invoice-azione"),
                icona = when (parte) { ParteInvoice.VENDITE, ParteInvoice.ACQUISTI -> Icone.carica; ParteInvoice.PREVENTIVI -> Icone.piu; else -> Icone.fatturazione },
            )
        }
    }

    sdi?.let { r -> FoglioSdi(r, onLegenda = { sdi = null; legenda = true }, onChiudi = { sdi = null }) }
    if (legenda) FoglioLegendaSdi { legenda = false }
    if (anni) FoglioDalBasso({ anni = false }) {
        Text("Anno", style = Testi.titoloScheda, color = c.testo)
        (p?.anni.orEmpty().ifEmpty { listOf(oggi.year.toString()) }).forEach { a ->
            VoceMenu(Icone.calendario, a, { anni = false; RicordoInvoice.anno[parte] = a })
        }
    }
    if (nuovoPreventivo) FoglioNuovoPreventivo(dati, nav, avvisi) { nuovoPreventivo = false }
}

/** "Nuovo preventivo": vuoto, o da un modello (come la pagina dei preventivi di sempre). */
@Composable
private fun FoglioNuovoPreventivo(dati: Dati, nav: Navigatore, avvisi: Avvisi, onChiudi: () -> Unit) {
    val c = W.colori
    val tutti by dati.preventivi.collectAsStateWithLifecycle()
    val modelli = tutti.filter { it.modello }
    LaunchedEffect(modelli.isEmpty()) { if (modelli.isEmpty()) { onChiudi(); nav.vai("preventivo-nuovo") } }
    if (modelli.isEmpty()) return
    FoglioDalBasso(onChiudi) {
        Text("Nuovo preventivo", style = Testi.titoloScheda, color = c.testo)
        VoceMenu(Icone.piu, "Preventivo vuoto", { onChiudi(); nav.vai("preventivo-nuovo") })
        Etichetta("Da un modello")
        Column(Modifier.fillMaxWidth().heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
            modelli.forEachIndexed { i, m ->
                if (i > 0) LineaElenco()
                RigaVoce(m.oggetto, icona = Icone.copia, onClick = { onChiudi(); usaModello(dati, nav, m, avvisi) })
            }
        }
    }
}

/** L'anno scelto: la pillola che apre la scelta degli anni. */
@Composable
private fun PillolaAnno(anno: String, onClick: () -> Unit) {
    val c = W.colori
    Row(
        Modifier.height(44.dp).clip(RoundedCornerShape(50)).background(c.superficie2).clickable(onClick = onClick)
            .semantics { role = Role.Button; contentDescription = "Anno $anno: cambia" }
            .padding(start = 14.dp, end = 10.dp).bersaglio("invoice-anno"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(anno, style = Testi.pulsanteSecondario, color = c.testo)
        Icon(Icone.giu, null, tint = c.testo, modifier = Modifier.size(18.dp))
    }
}

/**
 * Il riepilogo dell'anno (§3, telefono): Totale e Imponibile · IVA, Incassato (o Pagato, Accettati) e Da incassare (o Da
 * pagare, In attesa), la barra, e le Scadute col loro numero.
 */
@Composable
internal fun SchedaRiepilogo(r: RiepilogoInvoice, parte: ParteInvoice, modifier: Modifier = Modifier) {
    val c = W.colori
    Scheda(modifier, orizzontale = 16.dp, verticale = 16.dp, spazio = 12.dp) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            NumeroRiepilogo("Totale", euro(r.totale), c.testo, Modifier.weight(1f))
            NumeroRiepilogo("Imponibile · IVA", euro(r.imponibile) + " · " + euro(r.iva), c.testo, Modifier.weight(1f), piccolo = true)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            NumeroRiepilogo(parte.fatto, euro(r.fatto), c.firmatoTesto, Modifier.weight(1f))
            NumeroRiepilogo(parte.daFare, euro(r.daFare), c.ambraTesto, Modifier.weight(1f))
        }
        BarraRiepilogo(r)
        NumeroRiepilogo(
            parte.scadute + if (r.nScadute > 0) " · ${r.nScadute}" else "", euro(r.scadute),
            if (r.scadute > 0) c.rossoTesto else c.testo, Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun NumeroRiepilogo(etichetta: String, valore: String, colore: Color, modifier: Modifier = Modifier, piccolo: Boolean = false) {
    val c = W.colori
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(etichetta.uppercase(), style = Testi.etichetta.copy(fontWeight = FontWeight.ExtraBold), color = c.tenue, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(valore, style = Testi.forteGrande.copy(fontSize = if (piccolo) 15.sp else 18.sp, fontWeight = FontWeight.ExtraBold), color = colore)
    }
}

/** La barra: incassato (verde), da incassare non scaduto (ambra), scaduto (rosso), sul totale fatto + da fare. */
@Composable
private fun BarraRiepilogo(r: RiepilogoInvoice) {
    val c = W.colori
    val base = r.fatto + r.daFare
    val pezzi = if (base <= 0) emptyList() else listOf(
        r.fatto / base to Color(0xFF12B76A),
        (r.daFare - r.scadute).coerceAtLeast(0.0) / base to Color(0xFFF79009),
        r.scadute / base to c.rossoPieno,
    ).filter { it.first > 0.0005 }
    Row(
        Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(8.dp)).background(c.superficie2)
            .semantics { contentDescription = RegoleInvoice.percento(r.percentuale) },
    ) {
        pezzi.forEach { (quota, colore) -> Box(Modifier.weight(quota.toFloat()).height(8.dp).background(colore)) }
        val resto = 1.0 - pezzi.sumOf { it.first }
        if (resto > 0.0005) Spacer(Modifier.weight(resto.toFloat()))
    }
}

/**
 * Un documento dell'elenco: il soggetto con l'etichetta (PA, AZ, PF) e il totale; sotto tipo, numero e data; poi lo
 * stato, la scadenza e (vendite e acquisti) il codice SdI tondo a destra, che apre le notifiche.
 */
@Composable
internal fun SchedaDocumento(r: RigaInvoice, parte: ParteInvoice, oggi: LocalDate, modifier: Modifier = Modifier, onSdi: (() -> Unit)?, onClick: () -> Unit) {
    val c = W.colori
    Column(
        modifier.fillMaxWidth().heightIn(min = 64.dp).clip(RoundedCornerShape(18.dp)).background(c.scheda)
            .clickable(onClick = onClick).padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 12.dp)
            .let { if (r.annullata) it.alpha(0.6f) else it },
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(r.soggetto.ifBlank { "Senza ${parte.soggetto}" }, style = Testi.forte, color = c.testo)
                if (r.etichetta.isNotBlank()) {
                    val t = toni(if (r.etichetta == "PA") "blu" else "")
                    Text(
                        r.etichetta, style = Testi.pillola.copy(fontWeight = FontWeight.ExtraBold), color = t.testo, maxLines = 1,
                        modifier = Modifier.align(Alignment.CenterVertically).clip(RoundedCornerShape(6.dp)).background(t.fondo).padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
            }
            Text(euro(r.totale), style = Testi.forte, color = c.testo, maxLines = 1)
        }
        Text(
            // 1.10.0 (vendite.md §4.5): una fatturata in Wisper ha per numero il riferimento (W-8) finché FlexTax non dà il suo.
            listOf(listOf(r.tipoNome.takeIf { parte != ParteInvoice.PREVENTIVI && parte != ParteInvoice.PROFORMA }, r.numero).filterNotNull().filter { it.isNotBlank() }.joinToString(" "),
                RegoleInvoice.numeroDaFlexTax(r).orEmpty(), RegoleInvoice.data(r.data))
                .filter { it.isNotBlank() }.joinToString(" · "),
            style = Testi.secondario.copy(fontWeight = FontWeight.SemiBold), color = c.tenue,
        )
        if (parte == ParteInvoice.PREVENTIVI && r.oggetto.isNotBlank()) Text(r.oggetto, style = Testi.secondario, color = c.tenue, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val t = toni(RegoleInvoice.colore(r.stato))
                Pillolina(r.statoTesto.ifBlank { r.stato }, t.testo, t.fondo)
                RegoleInvoice.scadenza(r, parte)?.let { s ->
                    val rossa = r.scaduta(oggi)
                    Pillolina(s, if (rossa) c.rossoTesto else c.testo2, if (rossa) c.rossoTenue else c.superficie2)
                }
                if (r.arrivata == "PEC") Pillolina("Dalla PEC", c.testo2, c.superficie2)
            }
            if (onSdi != null && r.sdi != null) ChipSdi(r.sdi.sigla.ifBlank { "·" }, r.sdi.colore, onSdi, Modifier.bersaglio("invoice-sdi"))
        }
    }
}

/** Il codice SdI tondo e colorato: si legge anche senza colore. Toccabile (48 dp) se apre le notifiche. */
@Composable
private fun ChipSdi(sigla: String, colore: String, onClick: (() -> Unit)?, modifier: Modifier = Modifier, larghezzaMinima: androidx.compose.ui.unit.Dp = 48.dp) {
    val t = toni(colore)
    Box(
        modifier.heightIn(min = if (onClick != null) 48.dp else 28.dp)
            .let { if (onClick != null) it.clip(RoundedCornerShape(50)).clickable(onClick = onClick).semantics { role = Role.Button; contentDescription = "Notifiche SdI: $sigla" } else it },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            sigla, style = Testi.pillola.copy(fontWeight = FontWeight.ExtraBold), color = t.testo, maxLines = 1,
            modifier = Modifier.widthIn(min = larghezzaMinima).clip(RoundedCornerShape(50)).background(t.fondo)
                .padding(horizontal = 10.dp, vertical = if (onClick != null) 7.dp else 4.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

/** "Notifiche SdI · Fattura 45/2026" (§4.2): gli eventi dal più vecchio, poi Codici SdI e Chiudi. */
@Composable
private fun FoglioSdi(r: RigaInvoice, onLegenda: () -> Unit, onChiudi: () -> Unit) {
    val c = W.colori
    val eventi = r.sdi?.eventi.orEmpty()
    FoglioDalBasso(onChiudi) {
        Text("Notifiche SdI · " + r.numero.ifBlank { RegoleInvoice.titolo(r) }, style = Testi.titoloScheda, color = c.testo)
        Column(Modifier.fillMaxWidth().heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (eventi.isEmpty()) Text("Nessuna notifica in Wisper", style = Testi.testo, color = c.testo2)
            eventi.forEach { e ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ChipSdi(e.sigla.ifBlank { "·" }, if (e.sigla.isBlank()) "" else e.colore, null, larghezzaMinima = 64.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(e.testo, style = Testi.testo, color = c.testo)
                        RegoleInvoice.quando(e.quando).takeIf { it.isNotBlank() }?.let { Text(it, style = Testi.secondario, color = c.tenue) }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PulsanteBordo("Codici SdI", onLegenda, Modifier.weight(1f).bersaglio("codici-sdi"), altezza = 56.dp)
            PulsantePrincipale("Chiudi", onChiudi, Modifier.weight(1f), altezza = 56.dp)
        }
    }
}

/** La legenda dei codici SdI (§4.3): privati, pubblica amministrazione, acquisti. */
@Composable
internal fun FoglioLegendaSdi(onChiudi: () -> Unit) {
    val c = W.colori
    FoglioDalBasso(onChiudi) {
        Text("Codici SdI", style = Testi.titoloScheda, color = c.testo)
        Column(Modifier.fillMaxWidth().heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            RegoleInvoice.LEGENDA.forEach { (gruppo, codici) ->
                Text(gruppo, style = Testi.forte, color = c.testo, modifier = Modifier.padding(top = 6.dp))
                codici.forEach { k -> RigaLegenda(k) }
            }
        }
        PulsantePrincipale("Chiudi", onChiudi, altezza = 56.dp)
    }
}

@Composable
private fun RigaLegenda(k: CodiceSdi) {
    val c = W.colori
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ChipSdi(k.sigla, k.colore, null, larghezzaMinima = 72.dp)
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.ExtraBold)) { append(k.titolo) }
                append(": " + k.frase)
            },
            style = Testi.secondarioGrande, color = c.testo2, modifier = Modifier.weight(1f),
        )
    }
}

// ---------------------------------------------------------------------------------- Impostazioni

/**
 * Le Impostazioni di Invoice (§6): gli acquisti dalla PEC, le attività dello studio (codici ATECO), i collegamenti a
 * Regole fiscali, Dati dello studio e Conti. La password della PEC non si vede mai: il campo vuoto dice "già salvata".
 */
@Composable
fun SchermataImpostazioniInvoice(dati: Dati, nav: Navigatore) {
    val c = W.colori
    val perm = LocalPermessi.current
    val avvisi = LocalAvvisi.current
    val scope = rememberCoroutineScope()
    val scrive = perm.modifica(Moduli.FATTURAZIONE)
    var giro by remember { mutableIntStateOf(0) }
    val lettura = rememberLettura(Unit, giro) { dati.fase4.invoice.pec() }
    // Lo stato della PEC (letto, poi quello che torna da Salva, Controlla adesso, Scollega) e i campi che si scrivono:
    // i campi ripartono solo da una lettura nuova, da Salva e da Scollega (Controlla adesso non tocca quello che si scrive).
    var pec by remember { mutableStateOf<StatoPec?>(null) }
    var modulo by remember { mutableStateOf<ModuloPec?>(null) }
    (lettura as? Lettura.Pronta)?.dato?.let { if (pec == null) { pec = it; modulo = ModuloPec(it) } }

    Box(Modifier.fillMaxSize().background(c.fondo)) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(MarginePagina).padding(bottom = if (scrive) SpazioSottoBarra else 40.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Testata(onIndietro = { nav.indietro() })
            // 08/12/2026 (vendite.md §3): una riga di Studio e utenti, non più una voce del menu.
            TitoloPagina("Impostazioni fatture", sopra = "Studio e utenti")
            TitoloSezione("Acquisti dalla PEC")
            val p = pec
            val m0 = modulo
            if (p == null || m0 == null) StatoLettura(lettura) { giro++ }
            else PartePec(dati, m0, p, scrive, onStato = { pec = it }, onNuovo = { pec = it; modulo = ModuloPec(it) })
            TitoloSezione("Attività (ATECO)")
            ParteAteco(dati, scrive)
            TitoloSezione("Regole e dati")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val amm = perm.vede(Moduli.AMMINISTRAZIONE)
                if (amm) PulsanteRiga("Regole fiscali", { nav.vai("amm/fiscale") }, Modifier.bersaglio("invoice-regole"))
                if (amm) PulsanteRiga("Dati dello studio", { nav.vai("amm/studio") })
                if (perm.vede(Moduli.BANCHE)) PulsanteRiga("Conti", { RicordoBanche.segmento = SegmentoBanche.CONTI; nav.sezione(Sezione.BANCHE) })
            }
        }
        if (scrive) modulo?.let { m ->
            FondoConPulsante(Modifier.align(Alignment.BottomCenter)) {
                PulsantePrincipale(if (m.salvo) "Salvo…" else "Salva", {
                    if (m.salvo) return@PulsantePrincipale
                    m.errore()?.let { avvisi.mostra(it); return@PulsantePrincipale }
                    m.salvo = true
                    scope.launch {
                        dati.fase4.invoice.salvaPec(m.acceso, m.fornitore, m.indirizzo, m.server, m.porta, m.password)
                            .onSuccess { nuovo -> pec = nuovo; modulo = ModuloPec(nuovo); avvisi.mostra(if (nuovo.acceso) "Salvata: Wisper guarda la PEC ogni 5 minuti" else "Salvata") }
                            .onFailure { avvisi.mostra(spiegaErrore2(it, "La PEC non si è salvata: riprova")) }
                        m.salvo = false
                    }
                }, Modifier.bersaglio("pec-salva"), icona = Icone.spunta, abilitato = !m.salvo)
            }
        }
    }
}

/** I campi della PEC mentre si scrivono (la password resta solo nel campo, e solo finché non si salva). */
internal class ModuloPec(p: StatoPec) {
    var acceso by mutableStateOf(p.acceso || p.indirizzo.isBlank())
    var indirizzo by mutableStateOf(p.indirizzo)
    var fornitore by mutableStateOf(RegoleInvoice.fornitore(p))
    var server by mutableStateOf(if (p.fornitore == "Altro") p.server else "")
    var porta by mutableStateOf(if (p.fornitore == "Altro") p.porta?.toString().orEmpty() else "993")
    var password by mutableStateOf("")
    var salvo by mutableStateOf(false)
    var provo by mutableStateOf(false)
    val passwordSalvata = p.passwordSalvata

    fun errore(): String? = when {
        indirizzo.isBlank() || !indirizzo.contains('@') -> "Scrivi l'indirizzo PEC per intero"
        fornitore == "Altro" && server.isBlank() -> "Scrivi il server della PEC"
        fornitore == "Altro" && (porta.toIntOrNull() ?: 0) !in 1..65535 -> "La porta è un numero, di solito 993"
        password.isEmpty() && !passwordSalvata -> "Scrivi la password della PEC"
        else -> null
    }
}

@Composable
private fun PartePec(dati: Dati, m: ModuloPec, stato: StatoPec, scrive: Boolean, onStato: (StatoPec) -> Unit, onNuovo: (StatoPec) -> Unit) {
    val c = W.colori
    val avvisi = LocalAvvisi.current
    val scope = rememberCoroutineScope()
    var chiediScollega by remember { mutableStateOf(false) }
    var controllo by remember { mutableStateOf(false) }
    Scheda(Modifier.bersaglio("pec-stato"), orizzontale = 18.dp, verticale = 14.dp, spazio = 10.dp) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Leggi le fatture dalla PEC", style = Testi.forte, color = c.testo, modifier = Modifier.weight(1f))
            Interruttore(m.acceso, { if (scrive) m.acceso = it }, "Leggi le fatture dalla PEC")
        }
        val errore = stato.esito == "errore" && stato.errore.isNotBlank()
        Text(RegoleInvoice.statoPec(stato), style = Testi.secondario.copy(fontWeight = FontWeight.SemiBold), color = if (errore) c.rossoTesto else c.tenue)
    }
    CampoTesto(m.indirizzo, { m.indirizzo = it.trim() }, "Indirizzo PEC", Modifier.bersaglio("pec-indirizzo"), segnaposto = "studio@pec.esempio.it", tastiera = KeyboardType.Email, abilitato = scrive)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Server", style = Testi.secondarioGrande.copy(fontWeight = FontWeight.Bold), color = c.testo)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Aruba", "Legalmail", "Altro").forEach { f -> Pillola(f, m.fornitore == f, { if (scrive) m.fornitore = f }, Modifier.bersaglio("pec-$f"), altezza = 44.dp) }
        }
    }
    if (m.fornitore == "Altro") Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        CampoTesto(m.server, { m.server = it.trim() }, "Server", Modifier.weight(1f).bersaglio("pec-server"), segnaposto = "imap.esempio.it", abilitato = scrive)
        CampoTesto(m.porta, { t -> if (t.all { it.isDigit() }) m.porta = t }, "Porta", Modifier.width(112.dp), segnaposto = "993", tastiera = KeyboardType.Number, abilitato = scrive)
    }
    if (scrive) CampoPassword(m.password, { m.password = it }, "Password", Modifier.bersaglio("pec-password"), segnaposto = if (m.passwordSalvata) "già salvata" else "")
    if (scrive) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PulsanteRiga(if (m.provo) "Provo…" else "Prova il collegamento", {
            if (m.provo) return@PulsanteRiga
            m.errore()?.let { avvisi.mostra(it); return@PulsanteRiga }
            m.provo = true
            scope.launch {
                dati.fase4.invoice.provaPec(m.fornitore, m.indirizzo, m.server, m.porta, m.password)
                    .onSuccess { (ok, testo) -> avvisi.mostra(testo.ifBlank { if (ok) "Collegata" else "Non si collega" }) }
                    .onFailure { avvisi.mostra(spiegaErrore2(it, "Non si collega: controlla indirizzo, server e password")) }
                m.provo = false
            }
        }, Modifier.bersaglio("pec-prova"))
        if (stato.passwordSalvata) PulsanteRiga(if (controllo) "Controllo…" else "Controlla adesso", {
            if (controllo) return@PulsanteRiga
            controllo = true
            scope.launch {
                dati.fase4.invoice.controllaPec()
                    .onSuccess { (testo, nuovo, _) -> onStato(nuovo); avvisi.mostra(testo.ifBlank { RegoleInvoice.statoPec(nuovo) }) }
                    .onFailure { avvisi.mostra(spiegaErrore2(it, "Il controllo non è partito: riprova")) }
                controllo = false
            }
        }, Modifier.bersaglio("pec-controlla"))
        if (stato.passwordSalvata || stato.indirizzo.isNotBlank()) PulsanteRiga("Scollega", { chiediScollega = true }, Modifier.bersaglio("pec-scollega"))
    }
    if (chiediScollega) FoglioConferma(
        "Scollegare la PEC?",
        "Wisper smette di guardarla e dimentica la password. Le fatture già arrivate restano.",
        "Scollega", pericolo = true,
        onConferma = {
            chiediScollega = false
            scope.launch {
                dati.fase4.invoice.scollegaPec()
                    .onSuccess { nuovo -> onNuovo(nuovo); avvisi.mostra("PEC scollegata") }
                    .onFailure { avvisi.mostra(spiegaErrore2(it, "Non si è scollegata: riprova")) }
            }
        },
        onAnnulla = { chiediScollega = false },
    )
}

/** Le attività dello studio: codice e descrizione, la prima è quella di base delle righe; aggiungi, togli, salva. */
@Composable
private fun ParteAteco(dati: Dati, scrive: Boolean) {
    val c = W.colori
    val avvisi = LocalAvvisi.current
    val scope = rememberCoroutineScope()
    val ana by dati.anagrafiche.collectAsStateWithLifecycle()
    val salvate = remember(ana.impostazioni) { Righe.attivitaDa(ana.impostazioni) }
    val elenco = remember(salvate) { mutableStateListOf<AttivitaAteco>().apply { addAll(salvate) } }
    var salvo by remember { mutableStateOf(false) }
    val cambiate = elenco.toList() != salvate
    Scheda(orizzontale = 18.dp, verticale = 14.dp, spazio = 10.dp) {
        if (elenco.isEmpty()) Text("Nessuna attività: le righe dei lavori restano senza codice.", style = Testi.secondario, color = c.tenue)
        elenco.forEachIndexed { i, a ->
            if (i > 0) LineaElenco()
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (i == 0) Etichetta("Quella di base delle righe")
                    CampoTesto(a.codice, { t -> if (t.all { it.isDigit() || it == '.' }) elenco[i] = a.copy(codice = t) }, "Codice", Modifier.bersaglio("ateco-codice-$i"),
                        segnaposto = "71.12.10", tastiera = KeyboardType.Decimal, abilitato = scrive)
                    CampoTesto(a.descrizione, { elenco[i] = a.copy(descrizione = it) }, "Descrizione", segnaposto = "Attività degli studi d'ingegneria", abilitato = scrive)
                }
                if (scrive) PulsanteTondo(Icone.cestino, "Togli l'attività ${a.codice}", { elenco.removeAt(i) }, dimensione = 48.dp)
            }
        }
        if (scrive) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PulsanteRiga("Aggiungi un'attività", { elenco.add(AttivitaAteco("")) }, Modifier.bersaglio("ateco-aggiungi"))
            if (cambiate) PulsanteRiga(if (salvo) "Salvo…" else "Salva le attività", {
                if (salvo) return@PulsanteRiga
                RegoleInvoice.attivitaDaSalvare(elenco).firstOrNull { !RegoleInvoice.atecoValido(it.codice) }?.let {
                    avvisi.mostra("Il codice ATECO si scrive così: 71.12.10"); return@PulsanteRiga
                }
                salvo = true
                scope.launch {
                    dati.fase4.invoice.salvaAttivitaAteco(elenco.toList())
                        .onSuccess { l -> elenco.clear(); elenco.addAll(l); avvisi.mostra("Attività salvate") }
                        .onFailure { avvisi.mostra(spiegaErrore2(it, "Le attività non si sono salvate: riprova")) }
                    salvo = false
                }
            }, Modifier.bersaglio("ateco-salva"))
        }
    }
}
