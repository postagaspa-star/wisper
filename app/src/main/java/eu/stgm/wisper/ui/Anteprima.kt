@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package eu.stgm.wisper.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.stgm.wisper.Dati
import eu.stgm.wisper.rapportino.Anagrafiche
import eu.stgm.wisper.rapportino.Fattura
import eu.stgm.wisper.rapportino.ModelliDocumenti
import eu.stgm.wisper.rapportino.Moduli
import eu.stgm.wisper.rapportino.Pacchetto
import eu.stgm.wisper.rapportino.Preventivo
import eu.stgm.wisper.rapportino.ProspettoPdf
import eu.stgm.wisper.rapportino.RegoleFiscali
import eu.stgm.wisper.rapportino.Riferimento7
import eu.stgm.wisper.rapportino.Stampa
import eu.stgm.wisper.rapportino.StatoPreventivo
import eu.stgm.wisper.rapportino.dataIt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.time.LocalDate

/*
 * L'anteprima dei documenti sul telefono (1.10.0, docs/gestionale/vendite.md §6, "come FlexTax"): toccando una riga di
 * Vendite, Parcelle pro-forma o Preventivi si apre a tutta pagina il documento com'è stampato (la prima pagina vera del
 * PDF, che un tocco ingrandisce), sotto il cliente, l'importo, la causale o l'oggetto e i pulsanti raggruppati, in fondo le
 * azioni. Solo i pulsanti che fanno già qualcosa. La scheda di prima (la fattura, il preventivo) si apre con Modifica o
 * Apri la scheda. Qui c'è anche l'invio della parcella pro-forma (§4.2), fatto come quello dei rapportini.
 */

/** Un pulsante dell'anteprima: nei gruppi a destra (sul telefono sotto) o nella fila in basso. */
internal class AzioneDoc(
    val testo: String,
    val icona: ImageVector? = null,
    val pericolo: Boolean = false,
    val bersaglio: String = "",
    val nota: String? = null,
    val fai: () -> Unit,
)

/** Il PDF dell'anteprima: si fa entrando e si rifà quando la [chiave] cambia (o con Riprova). */
@Composable
private fun rememberPdf(chiave: String?, crea: suspend () -> File): Triple<EsitoPdf?, ImageBitmap?, () -> Unit> {
    var tentativo by remember { mutableIntStateOf(0) }
    var esito by remember { mutableStateOf<EsitoPdf?>(null) }
    var immagine by remember { mutableStateOf<ImageBitmap?>(null) }
    val k = chiave?.let { "$it|$tentativo" }
    LaunchedEffect(k) {
        if (k == null) return@LaunchedEffect
        delay(120)
        esito = try {
            val f = crea()
            immagine = withContext(Dispatchers.IO) { disegnaPagine(f, 1080, 1).first.firstOrNull()?.asImageBitmap() }
            EsitoPdf(k, f, null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            EsitoPdf(k, null, (e as? Stampa.ErroreStampa)?.message ?: spiegaErrore2(e, "Il PDF non si è creato. Riprova."))
        }
    }
    return Triple(esito?.takeIf { it.chiave == k }, immagine, { tentativo++ })
}

/**
 * Un dato dell'anteprima: corto, etichetta a sinistra e valore a destra (RigaDato); lungo (la causale), il valore va
 * sotto l'etichetta. Con RigaDato la causale lunga schiacciava l'etichetta a zero, una lettera per riga (emulatore).
 */
@Composable
private fun RigaAnteprima(etichetta: String, valore: String) {
    val c = W.colori
    if (valore.length <= 26 && '\n' !in valore) RigaDato(etichetta, valore)
    else Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(etichetta, style = Testi.secondarioGrande, color = c.tenue)
        Text(valore, style = Testi.secondarioGrande.copy(fontWeight = FontWeight.Bold), color = c.testo)
    }
}

/**
 * La pagina dell'anteprima: tipo e numero, la data col codice del modello, la prima pagina del PDF, gli avvisi, i dati
 * (cliente, importo, causale…), i gruppi di pulsanti, la fila in basso e un solo giallo.
 */
@Composable
private fun PaginaAnteprima(
    nav: Navigatore,
    sopra: String,
    titolo: String,
    sotto: String,
    codice: String,
    pdf: Triple<EsitoPdf?, ImageBitmap?, () -> Unit>,
    righe: List<Pair<String, String>>,
    avvisiDoc: List<Pair<String, Boolean>> = emptyList(),
    gruppi: List<Pair<String, List<AzioneDoc>>>,
    basso: List<AzioneDoc>,
    giallo: AzioneDoc?,
    inCorso: Boolean = false,
) {
    val c = W.colori
    var grande by remember { mutableStateOf(false) }
    val (esito, immagine, riprova) = pdf
    Box(Modifier.fillMaxSize().background(c.fondo)) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(MarginePagina)
                .padding(bottom = if (giallo != null) SpazioSottoBarra else 40.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Testata(onIndietro = { nav.indietro() })
            TitoloPagina(titolo, sopra = sopra)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (sotto.isNotBlank()) Text(sotto, style = Testi.secondarioGrande, color = c.tenue)
                SiglaModello(codice)
            }
            CornicePdf(immagine, esito, onIngrandisci = { if (esito?.file != null) grande = true }, onRiprova = riprova)
            avvisiDoc.forEach { (testo, rosso) ->
                Text(
                    testo, style = Testi.secondarioGrande.copy(fontWeight = FontWeight.Bold), color = if (rosso) c.rossoTesto else c.gialloTesto,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (rosso) c.rossoTenue else c.gialloTenue).padding(12.dp),
                )
            }
            Scheda(Modifier.bersaglio("anteprima-dati"), orizzontale = 18.dp, verticale = 14.dp, spazio = 4.dp) {
                righe.filter { it.second.isNotBlank() }.forEach { (k, v) -> RigaAnteprima(k, v) }
            }
            gruppi.filter { it.second.isNotEmpty() }.forEach { (nome, azioni) ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Etichetta(nome)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        azioni.forEach { a -> PulsanteAzioneDoc(a, inCorso) }
                    }
                }
            }
            if (basso.isNotEmpty()) {
                LineaElenco()
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    basso.forEach { a -> PulsanteAzioneDoc(a, inCorso) }
                }
            }
        }
        if (giallo != null) FondoConPulsante(Modifier.align(Alignment.BottomCenter)) {
            PulsantePrincipale(giallo.testo, { if (!inCorso) giallo.fai() }, Modifier.let { if (giallo.bersaglio.isNotBlank()) it.bersaglio(giallo.bersaglio) else it },
                icona = giallo.icona, abilitato = !inCorso)
        }
    }
    val f = esito?.file
    if (grande && f != null) AnteprimaGrande(f, immagine) { grande = false }
}

@Composable
private fun PulsanteAzioneDoc(a: AzioneDoc, inCorso: Boolean) {
    val c = W.colori
    val m = if (a.bersaglio.isNotBlank()) Modifier.bersaglio(a.bersaglio) else Modifier
    if (a.pericolo) PulsanteTesto(a.testo, { if (!inCorso) a.fai() }, m, colore = c.rossoTesto)
    else PulsanteBordo(a.testo, { if (!inCorso) a.fai() }, m, icona = a.icona, altezza = 48.dp, nota = a.nota)
}

/** "Parcella pro-forma", "Nota di credito", "Fattura" (TD01) o "Parcella": il nome del documento. */
internal fun nomeDocumento(x: Fattura): String = when {
    x.nota -> "Nota di credito"
    x.bozza -> "Parcella pro-forma"
    x.tipoDocumento.equals("TD01", ignoreCase = true) -> "Fattura"
    else -> "Parcella"
}

/** Il PDF di una fattura: la parcella pro-forma (FAT-01) per una bozza, se no la parcella o la fattura (FAT-02). */
internal suspend fun pdfFattura(ctx: Context, ana: Anagrafiche, x: Fattura, p: Pacchetto): File {
    val regole = RegoleFiscali.da(ana.impostazioni)
    val oggi = LocalDate.now().toString()
    return if (x.bozza && !x.nota) {
        Stampa.documentoFase4(
            ctx, "avvisoParcella", p.modello, ProspettoPdf.avviso(p.modello, ana.ragioneSociale, regole), "Parcella pro-forma ${x.riferimento} ${x.cliente}",
            JSONObject().put("oggi", oggi).put("impostazioni", JSONObject(ana.impostazioni)),
        )
    } else {
        val titolo = nomeDocumento(x)
        Stampa.documentoFase4(
            ctx, "parcella", p.modello, ProspettoPdf.avviso(p.modello, ana.ragioneSociale, regole, titolo = titolo, preParcella = false),
            "$titolo ${x.numero.ifBlank { x.riferimento }} ${x.cliente}",
            JSONObject().put("oggi", oggi).put("titolo", titolo).put("impostazioni", JSONObject(ana.impostazioni)),
        )
    }
}

// ---------------------------------------------------------------------------------- fattura e parcella pro-forma

/**
 * L'anteprima di una fattura (vendite.md §6): una bozza si vede come parcella pro-forma (FAT-01: Anagrafica, Invia, PDF;
 * in basso Elimina, Modifica, Fattura; giallo Invia finché non è mandata, poi Fattura), le altre come fattura o parcella
 * (FAT-02: Incassi, Anagrafica, Invia, PDF, XML; in basso Nota di credito, Torna in bozza, Segna emessa senza XML, Scarta,
 * Apri la scheda; giallo Importa l'XML emesso se aspetta l'XML, Segna un incasso se resta da incassare).
 */
@Composable
fun SchermataAnteprimaFattura(dati: Dati, nav: Navigatore, id: String) {
    val c = W.colori
    val ctx = LocalContext.current
    val avvisi = LocalAvvisi.current
    val perm = LocalPermessi.current
    val scope = rememberCoroutineScope()
    val ana by dati.anagrafiche.collectAsStateWithLifecycle()
    var giro by remember { mutableIntStateOf(0) }
    val lettura = rememberLettura(id, giro + RicordoFatture.giro * 1000) { dati.fase4.fattura(id) }
    var f by remember(id) { mutableStateOf<Fattura?>(null) }
    (lettura as? Lettura.Pronta)?.dato?.let { if (f !== it) f = it }
    val x = f
    val pdf = rememberPdf(x?.let { "${it.id}|${it.stato}|${it.numero}|${it.conti?.totale}|${it.avvisoInviatoIl}" }) {
        val xx = x ?: throw Stampa.ErroreStampa("Il documento non è ancora arrivato")
        val p = dati.fase4.pacchetto(xx.id).getOrThrow()
        pdfFattura(ctx, ana, xx, p)
    }
    var scarta by remember { mutableStateOf<String?>(null) }
    var tornaBozza by remember { mutableStateOf(false) }
    var incasso by remember { mutableStateOf(false) }
    var nota by remember { mutableStateOf(false) }
    var emessaAMano by remember { mutableStateOf(false) }
    var inCorso by remember { mutableStateOf(false) }
    val allegaCopia = rememberAllegaCopia(dati, x) { giro++ }

    if (x == null) {
        Column(Modifier.fillMaxSize().background(c.fondo).padding(MarginePagina), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Testata(onIndietro = { nav.indietro() })
            when (lettura) {
                is Lettura.Errore -> SchedaErrore(lettura.messaggio) { giro++ }
                else -> { Segnaposto(80.dp); Segnaposto(300.dp) }
            }
        }
        return
    }
    val scrive = scriveFatture() && x.puoScrivere
    val nome = nomeDocumento(x)
    val pdfAzioni = listOf(
        AzioneDoc("Apri", Icone.pdf, bersaglio = "pdf-apri") { pdf.first?.file?.let { if (!Stampa.apri(ctx, it)) Stampa.condividi(ctx, it, "$nome ${x.numero.ifBlank { x.riferimento }}") } ?: avvisi.mostra("Il PDF non è ancora pronto") },
        AzioneDoc("Condividi", Icone.condividi) { pdf.first?.file?.let { Stampa.condividi(ctx, it, "$nome ${x.numero.ifBlank { x.riferimento }}") } ?: avvisi.mostra("Il PDF non è ancora pronto") },
    )
    val anagrafica = listOfNotNull(
        AzioneDoc("Apri il cliente", Icone.clienti) { nav.vai("cliente/${x.idCliente}") }.takeIf { x.idCliente.isNotBlank() && perm.vede(Moduli.CLIENTI) },
    )
    val data = if (x.data.isNotBlank()) "del " + dataIt(x.data) else ""

    if (x.bozza) {
        // ---- la parcella pro-forma (FAT-01)
        val mandata = x.avvisoInviatoIl.isNotBlank()
        val fattura = AzioneDoc(if (x.nota) "Passa a FlexTax" else "Fattura", Icone.fatturazione, bersaglio = "fattura-anteprima") { nav.vai("fattura-passa/${x.id}") }
        val invia = AzioneDoc("Invia", Icone.invia, bersaglio = "invia-proforma") { nav.vai("invio/proforma/${x.id}") }
        PaginaAnteprima(
            nav, "Parcelle pro-forma", "$nome ${x.riferimento}", data, if (x.nota) "FAT-02" else "FAT-01", pdf,
            righe = listOfNotNull(
                "Cliente" to x.cliente,
                "Da pagare" to euro(x.conti?.netto),
                "Causale" to x.causale,
                if (x.nota) null else "Inviata" to (if (mandata) "il " + dataIt(x.avvisoInviatoIl.take(10)) else "non ancora"),
            ),
            avvisiDoc = x.mancano.map { ("Prima di fatturarla manca: " + it.testo) to false },
            gruppi = listOf(
                "Anagrafica" to anagrafica,
                "Invia" to listOfNotNull(AzioneDoc("E-mail con PDF", Icone.invia, nota = ModelliDocumenti.sigla("FAT-01")) { nav.vai("invio/proforma/${x.id}") }.takeIf { scrive && !x.nota }),
                "PDF" to pdfAzioni,
            ),
            basso = listOfNotNull(
                AzioneDoc("Elimina", pericolo = true, bersaglio = "elimina-proforma") { scarta = "" }.takeIf { scrive },
                AzioneDoc("Modifica", Icone.matita, bersaglio = "modifica-proforma") { nav.vai("fattura/${x.id}") }.takeIf { scrive },
                fattura.takeIf { scrive && !(mandata || x.nota) },
            ),
            giallo = if (!scrive) null else if (mandata || x.nota) fattura else invia,
            inCorso = inCorso,
        )
    } else {
        // ---- la fattura o la parcella fatturata (FAT-02)
        val pronta = x.pronta
        val emessa = x.emessa
        val residuo = !x.nota && x.stato != "annullata" && (x.residuo ?: 0.0) > 0.004
        val segnaIncasso = AzioneDoc("Segna un incasso", Icone.piu, bersaglio = "segna-incasso") { incasso = true }.takeIf { scrive && residuo && (emessa || pronta) }
        val importa = AzioneDoc("Importa l'XML emesso", Icone.carica, bersaglio = "importa-xml") { nav.vai("fatture-importa") }.takeIf { scrive && pronta }
        val scad = x.scadenze.firstOrNull()?.data.orEmpty()
        val avvisiDoc = buildList {
            if ((x.daRestituire ?: 0.0) > 0.005) add(euro(x.daRestituire) + " da restituire o compensare" to true)
            if (x.scaduta && residuo) add("Scaduta da ${x.giorniScaduta} " + (if (x.giorniScaduta == 1) "giorno" else "giorni") + ": restano " + euro(x.residuo) to true)
            x.avvisi.forEach { add(it.testo to (it.tipo == "scarto")) }
        }
        val promemoria = vedePagamenti() && perm.vede(Moduli.COMUNICAZIONI) && x.scaduta && !x.nota && emessa && sollecitiNo(x).isBlank() && x.idCliente.isNotBlank()
        PaginaAnteprima(
            nav, "Vendite", nome + if (x.numero.isNotBlank()) " n. ${x.numero}" else " ${x.riferimento}", data, "FAT-02", pdf,
            righe = listOfNotNull(
                "Cliente" to x.cliente,
                (if (x.nota) "Totale" else "Da incassare") to euro(if (x.nota) x.conti?.totale else x.conti?.netto),
                if (pronta) "Numero" to "Lo dà FlexTax: arriva con l'XML" else null,
                if (x.nota) null else "Incassi" to (if (x.incassi.isEmpty()) "nessuno" else x.incassi.joinToString(", ") { euro(it.importo) + " il " + dataIt(it.data) } +
                    if (residuo) " · restano " + euro(x.residuo) else ""),
                if (x.nota || scad.isBlank()) null else "Scadenza" to dataIt(scad),
                "Causale" to x.causale,
                if (x.esitoSdi.isBlank()) null else "SdI" to when (x.esitoSdi) {
                    "consegnata" -> "Consegnata"
                    "non_consegnata" -> "Non consegnata: è nell'area riservata del cliente"
                    "scartata" -> "Scartata dallo SDI"
                    else -> x.esitoSdi
                },
            ),
            avvisiDoc = avvisiDoc,
            gruppi = listOf(
                "Incassi" to listOfNotNull(segnaIncasso.takeIf { importa != null }),
                "Anagrafica" to anagrafica,
                "Invia" to listOfNotNull(
                    AzioneDoc(if (copiaDi(x).isNotBlank()) "Cambia la copia PDF per il cliente" else "Copia PDF per il cliente", Icone.pdf) { allegaCopia() }.takeIf { scrive && (emessa || x.stato == "annullata") },
                    AzioneDoc("Promemoria di pagamento", Icone.whatsapp) {
                        apriMessaggio(dati, x.idCliente, "promemoria_pagamento", Riferimento7("fattura", x.id, "Fattura " + x.numero))
                    }.takeIf { promemoria },
                ),
                "PDF" to pdfAzioni,
                "XML" to listOfNotNull(x.file?.let { file ->
                    AzioneDoc("Scarica l'XML", Icone.scarica) {
                        scope.launch { dati.fase4.fileEmesso(file).onSuccess { condividiFile(ctx, it, file.nome, "application/octet-stream") }.onFailure { avvisi.mostra(spiegaErrore2(it, "Il file non si è scaricato: riprova")) } }
                    }
                }),
            ),
            basso = listOfNotNull(
                AzioneDoc("Nota di credito", Icone.riapri) { nota = true }.takeIf { scrive && emessa && !x.nota },
                AzioneDoc("Torna in bozza", Icone.indietroStato) { tornaBozza = true }.takeIf { scrive && pronta },
                AzioneDoc("Segna emessa senza XML", Icone.matita) { emessaAMano = true }.takeIf { scrive && pronta },
                AzioneDoc("Apri la scheda", Icone.lista, bersaglio = "apri-scheda") { nav.vai("fattura/${x.id}") },
                AzioneDoc("Scarta", pericolo = true) { scarta = "" }.takeIf { scrive && pronta },
            ),
            giallo = importa ?: segnaIncasso,
            inCorso = inCorso,
        )
    }

    // ---------------------------------------------------------------- fogli
    scarta?.let { domanda ->
        FoglioConferma(
            if (x.bozza) "Eliminare la ${x.riferimento}?" else "Scartare la ${x.riferimento}?",
            domanda.ifBlank { "Le cose che ha dentro tornano da fatturare. Resta nell'archivio, segnata come scartata." },
            if (x.bozza) "Elimina" else "Scarta", pericolo = true,
            onConferma = {
                val conferma = domanda.isNotBlank()
                scarta = null
                inCorso = true
                scope.launch {
                    dati.fase4.scartaFattura(x.id, "", conferma)
                        .onSuccess { RicordoFatture.giro++; avvisi.mostra("${x.riferimento} ${if (x.bozza) "eliminata" else "scartata"}: quello che aveva dentro torna da fatturare"); nav.indietro() }
                        .onFailure { e -> daConfermare(e)?.let { scarta = it.message.orEmpty() } ?: avvisi.mostra(spiegaErrore2(e, "Non è stata scartata: riprova")) }
                    inCorso = false
                }
            },
            onAnnulla = { scarta = null },
        )
    }
    if (tornaBozza) FoglioConferma(
        "Tornare in bozza?",
        "La ${x.riferimento} torna una parcella pro-forma da modificare. Fallo solo se in FlexTax non l'hai emessa.",
        "Torna in bozza",
        onConferma = {
            tornaBozza = false
            inCorso = true
            scope.launch {
                dati.fase4.tornaInBozza(x.id)
                    .onSuccess { RicordoFatture.giro++; avvisi.mostra("Tornata in bozza"); nav.apriPila(Sezione.FATTURAZIONE, listOf("invoice/proforma", "fattura/${x.id}")) }
                    .onFailure { avvisi.mostra(spiegaErrore2(it, "Non è tornata in bozza: riprova")) }
                inCorso = false
            }
        },
        onAnnulla = { tornaBozza = false },
    )
    if (incasso) FoglioSegnaSoldi(
        dati, "Segna un incasso", x.cliente + " · " + x.etichetta, x.residuo ?: 0.0, entrata = true,
        onChiudi = { incasso = false },
        onSegna = { imp, d, conto, ver -> dati.fase4.segnaIncasso(x.id, imp, d, conto, ver).map { (m, nuova) -> nuova?.let { f = it }; RicordoFatture.giro++; m.id } },
        onFatto = { giro++ },
    )
    if (nota) FoglioNotaCredito(dati, x, onChiudi = { nota = false }) { n -> nota = false; nav.vai("fattura/${n.id}") }
    if (emessaAMano) FoglioSegnaEmessa(dati, x, onChiudi = { emessaAMano = false }) { nuova -> emessaAMano = false; f = nuova; RicordoFatture.giro++ }
}

// ---------------------------------------------------------------------------------- preventivo

/**
 * L'anteprima di un preventivo (PRE-01, vendite.md §6): Anagrafica, Invia (E-mail con PDF), PDF; in basso Modifica (una
 * bozza), Duplica, Nuova revisione e Rifiuta (inviato), Apri la scheda; il giallo di oggi (Invia al cliente, Segna
 * accettato, Crea la commessa, Apri la commessa).
 */
@Composable
fun SchermataAnteprimaPreventivo(dati: Dati, nav: Navigatore, id: String) {
    val c = W.colori
    val ctx = LocalContext.current
    val avvisi = LocalAvvisi.current
    val perm = LocalPermessi.current
    val ana by dati.anagrafiche.collectAsStateWithLifecycle()
    val dettagli by dati.dettagliPreventivi.collectAsStateWithLifecycle()
    val elenco by dati.preventivi.collectAsStateWithLifecycle()
    var giro by remember { mutableIntStateOf(0) }
    var errore by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(id, giro) {
        errore = null
        dati.preventivo(id).onFailure { errore = spiegaErrore2(it, "Il server non risponde: riprova") }
    }
    val p: Preventivo? = dettagli[id] ?: elenco.firstOrNull { it.id == id }
    val completo = dettagli[id] != null
    val pdf = rememberPdf(if (completo) p?.let { "${it.id}|${it.modificato}|${it.stato}" } else null) {
        val pp = dettagli[id] ?: throw Stampa.ErroreStampa("Il preventivo non è ancora arrivato")
        Stampa.preventivo(ctx, perModello(pp), dati.anagrafichePerStampa()) { dati.file(it) }
    }
    var accetta by remember { mutableStateOf(false) }
    var rifiuta by remember { mutableStateOf(false) }
    var revisione by remember { mutableStateOf(false) }
    var motivo by remember { mutableStateOf("") }
    var inCorso by remember { mutableStateOf(false) }

    if (p == null) {
        Column(Modifier.fillMaxSize().background(c.fondo).padding(MarginePagina), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Testata(onIndietro = { nav.indietro() })
            val e = errore
            if (e != null) SchedaErrore(e) { giro++ } else { Segnaposto(80.dp); Segnaposto(300.dp) }
        }
        return
    }
    val puo = perm.modifica(Moduli.PREVENTIVI)
    val stato = p.statoVisto(LocalDate.now())
    val numero = etichettaDi(p).replace(" · ", " ")
    fun fai(cosa: String, lavoro: suspend () -> Result<*>, dopo: (Any?) -> Unit) {
        if (inCorso) return
        inCorso = true
        ambitoPreventivi.launch {
            lavoro().onSuccess { dopo(it) }.onFailure { avvisi.mostra(spiegaErrore2(it, "Non è riuscito: riprova")) }
            inCorso = false
        }
    }
    val inviato = stato == StatoPreventivo.INVIATO || stato == StatoPreventivo.SCADUTO
    val giallo: AzioneDoc? = when {
        p.modello -> null
        !puo && p.idCommessa.isNotBlank() && perm.vede(Moduli.COMMESSE) -> AzioneDoc("Apri la commessa ${p.idCommessa}") { nav.vai("commessa/${p.idCommessa}") }
        !puo -> null
        p.bozza -> AzioneDoc("Invia al cliente", Icone.invia, bersaglio = "invia-preventivo") { nav.vai("invio/preventivo/${p.id}") }
        inviato -> AzioneDoc("Segna accettato", Icone.spunta) { accetta = true }
        p.stato == StatoPreventivo.ACCETTATO && p.idCommessa.isBlank() && perm.modifica(Moduli.COMMESSE) -> AzioneDoc("Crea la commessa") {
            fai("commessa", { dati.creaCommessaDaPreventivo(p.id) }) { r ->
                val m = r as eu.stgm.wisper.rapportino.Commessa
                avvisi.mostra("Commessa ${m.id} creata")
                nav.vai("commessa/${m.id}")
            }
        }
        p.idCommessa.isNotBlank() && perm.vede(Moduli.COMMESSE) -> AzioneDoc("Apri la commessa ${p.idCommessa}") { nav.vai("commessa/${p.idCommessa}") }
        else -> null
    }
    val pdfAzioni = listOf(
        AzioneDoc("Apri", Icone.pdf) { pdf.first?.file?.let { if (!Stampa.apri(ctx, it)) Stampa.condividi(ctx, it, "Preventivo $numero") } ?: avvisi.mostra("Il PDF non è ancora pronto") },
        AzioneDoc("Condividi", Icone.condividi) { pdf.first?.file?.let { Stampa.condividi(ctx, it, "Preventivo $numero") } ?: avvisi.mostra("Il PDF non è ancora pronto") },
    )
    PaginaAnteprima(
        nav, "Preventivi", "Preventivo $numero", p.data?.let { "del " + dataIt(it.toString()) }.orEmpty(), "PRE-01", pdf,
        righe = listOfNotNull(
            "Cliente" to nomeClienteDi(p, ana),
            if (perm.costi) "Totale" to euro(totaleDi(p, ana)) else null,
            "Oggetto" to p.oggetto,
            "Stato" to when (stato) {
                StatoPreventivo.BOZZA -> "Bozza"
                StatoPreventivo.INVIATO -> "Inviato"
                StatoPreventivo.SCADUTO -> "Scaduto"
                StatoPreventivo.ACCETTATO -> "Accettato"
                StatoPreventivo.RIFIUTATO -> "Rifiutato"
                else -> stato.lowercase().replaceFirstChar { it.uppercase() }
            },
            scadenzaDi(p)?.let { "Validità" to it },
        ),
        gruppi = listOf(
            "Anagrafica" to listOfNotNull(AzioneDoc("Apri il cliente", Icone.clienti) { nav.vai("cliente/${p.idCliente}") }.takeIf { p.idCliente.isNotBlank() && perm.vede(Moduli.CLIENTI) }),
            "Invia" to listOfNotNull(AzioneDoc("E-mail con PDF", Icone.invia, nota = ModelliDocumenti.sigla("PRE-01")) { nav.vai("invio/preventivo/${p.id}") }.takeIf { puo && !p.modello && !p.bozza }),
            "PDF" to pdfAzioni,
        ),
        basso = listOfNotNull(
            AzioneDoc("Modifica", Icone.matita) { nav.vai("preventivo-modifica/${p.id}/1/0") }.takeIf { puo && (p.bozza || p.modello) },
            AzioneDoc("Duplica", Icone.copia) {
                fai("duplica", { dati.duplicaPreventivo(p.id, false) }) { r -> val n = r as Preventivo; avvisi.mostra("Creato ${n.numero}"); nav.vai("anteprima/preventivo/${n.id}") }
            }.takeIf { puo && !p.modello },
            AzioneDoc("Nuova revisione", Icone.copia) { revisione = true }.takeIf { puo && !p.modello && inviato },
            AzioneDoc("Apri la scheda", Icone.lista, bersaglio = "apri-scheda") { nav.vai("preventivo/${p.id}") },
            AzioneDoc("Rifiutato", pericolo = true) { motivo = ""; rifiuta = true }.takeIf { puo && !p.modello && inviato },
        ),
        giallo = giallo,
        inCorso = inCorso,
    )
    if (revisione) FoglioConferma(
        "Fare una nuova revisione?",
        "La ${etichettaDi(p).substringAfter(" · ", "prima versione")} resta da consultare. La nuova è una bozza da cambiare e rimandare.",
        "Nuova revisione",
        onConferma = {
            revisione = false
            fai("revisione", { dati.nuovaRevisione(p.id) }) { r -> val n = r as Preventivo; avvisi.mostra("Revisione ${n.revisione} in bozza"); nav.vai("preventivo-modifica/${n.id}") }
        },
        onAnnulla = { revisione = false },
    )
    if (rifiuta) FoglioDalBasso({ rifiuta = false }) {
        Text("Segnare rifiutato?", style = Testi.titoloScheda, color = c.testo)
        CampoTesto(motivo, { motivo = it }, "Perché", segnaposto = "Per esempio: ha scelto un altro studio", righe = 2)
        PulsantePrincipale("Segna rifiutato", {
            rifiuta = false
            fai("rifiuta", { dati.rifiutaPreventivo(p.id, motivo) }) { avvisi.mostra("Segnato rifiutato") }
        }, altezza = 56.dp)
        PulsanteTesto("Annulla", { rifiuta = false }, Modifier.fillMaxWidth(), colore = c.testo)
    }
    if (accetta) FoglioAccetta(dati, nav, dettagli[id] ?: p, ana, perm.costi) { accetta = false }
}

// ---------------------------------------------------------------------------------- invio della parcella pro-forma

/**
 * Invia la parcella pro-forma (vendite.md §4.2: "dovrà aprire la stessa schermata della foto 2", l'invio come quello dei
 * rapportini): il documento (FAT-01) com'è, A, Oggetto e Messaggio; Annulla, Solo il PDF, Invia l'email (inviaAvviso).
 * Non cambia lo stato: la segna mandata (poi il giallo della parcella pro-forma diventa Fattura).
 */
@Composable
fun SchermataInvioProforma(dati: Dati, nav: Navigatore, id: String) {
    val c = W.colori
    val ctx = LocalContext.current
    val avvisi = LocalAvvisi.current
    val scope = rememberCoroutineScope()
    val ana by dati.anagrafiche.collectAsStateWithLifecycle()
    var giro by remember { mutableIntStateOf(0) }
    val lettura = rememberLettura(id, giro) { dati.fase4.fattura(id) }
    // L'email del cliente com'è adesso (il campo A la prende da sola finché non la si scrive a mano).
    LaunchedEffect(Unit) { if (!dati.esempio) dati.aggiorna() }
    val x = (lettura as? Lettura.Pronta)?.dato
    val pdf = rememberPdf(x?.let { "${it.id}|${it.conti?.totale}" }) {
        val xx = x ?: throw Stampa.ErroreStampa("La parcella pro-forma non è ancora arrivata")
        pdfFattura(ctx, ana, xx, dati.fase4.pacchetto(xx.id).getOrThrow())
    }
    var aScritto by rememberSaveable(id) { mutableStateOf<String?>(null) }
    var oggettoScritto by rememberSaveable(id) { mutableStateOf<String?>(null) }
    var messaggioScritto by rememberSaveable(id) { mutableStateOf<String?>(null) }
    var erroreA by remember { mutableStateOf<String?>(null) }
    var erroreInvio by remember { mutableStateOf<String?>(null) }
    var foglioMessaggio by remember { mutableStateOf(false) }
    var inRete by remember { mutableStateOf(false) }
    var grande by remember { mutableStateOf(false) }
    BackHandler(enabled = inRete) { }

    if (x == null) {
        Column(Modifier.fillMaxSize().background(c.fondo).padding(MarginePagina), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Testata(onIndietro = { nav.indietro() }, chiudi = true)
            when (lettura) {
                is Lettura.Errore -> SchedaErrore(lettura.messaggio) { giro++ }
                else -> Segnaposto(300.dp)
            }
        }
        return
    }
    val studio = ana.impostazione(Anagrafiche.RAGIONE_SOCIALE).ifBlank { ana.ragioneSociale }
    val a = aScritto ?: ana.cliente(x.idCliente)?.email.orEmpty()
    val oggetto = oggettoScritto ?: ("Parcella pro-forma ${x.riferimento}" + if (studio.isNotBlank()) " · $studio" else "")
    val firma = ana.impostazione(Anagrafiche.TECNICO).ifBlank { studio }
    val messaggio = messaggioScritto ?: "Buongiorno,\nin allegato la parcella pro-forma. La fattura arriva al pagamento.\n\nCordiali saluti\n$firma"
    val (esito, immagine, riprova) = pdf

    fun manda() {
        if (inRete) return
        val indirizzo = a.trim()
        if (indirizzo.isBlank()) { erroreA = "Manca l'indirizzo: scrivilo qui (lo puoi salvare in Clienti)"; return }
        val file = esito?.file
        if (file == null) { erroreInvio = esito?.errore ?: "Il PDF non è ancora pronto. Riprova fra poco."; return }
        erroreInvio = null
        inRete = true
        scope.launch {
            dati.fase4.inviaAvviso(x.id, indirizzo, oggetto, messaggio, file)
                .onSuccess {
                    RicordoFatture.giro++
                    avvisi.mostra("Parcella pro-forma inviata a $indirizzo: quando è il momento, Fattura")
                    nav.indietro()
                }
                .onFailure { erroreInvio = spiegaErrore2(it, "L'email non è partita: guarda la posta inviata prima di riprovare") }
            inRete = false
        }
    }

    val tastiera = WindowInsets.isImeVisible
    Box(Modifier.fillMaxSize().background(c.fondo)) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(MarginePagina).padding(bottom = 250.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Testata(onIndietro = { if (!inRete) nav.indietro() }, chiudi = true)
            TitoloPagina(x.cliente, sopra = "Invio parcella pro-forma · ${x.riferimento}")
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(euro(x.conti?.netto) + " da pagare · non è una fattura", style = Testi.secondarioGrande, color = c.tenue)
                SiglaModello("FAT-01")
            }
            CornicePdf(immagine, esito, onIngrandisci = { if (esito?.file != null) grande = true }, onRiprova = riprova)
            CampoTesto(a, { aScritto = it; erroreA = null }, "A", Modifier.bersaglio("invio-proforma-a"), segnaposto = "email di ${x.cliente}", errore = erroreA, tastiera = KeyboardType.Email)
            Scheda(orizzontale = 18.dp, verticale = 6.dp, spazio = 0.dp) {
                RigaVoce("Messaggio", sotto = oggetto, onClick = { foglioMessaggio = true })
            }
        }
        if (!tastiera) FondoConPulsante(Modifier.align(Alignment.BottomCenter), sopraBarra = false) {
            erroreInvio?.let { Text(it, style = Testi.secondario, color = c.rossoTesto, modifier = Modifier.fillMaxWidth()) }
            PulsantePrincipale(if (inRete) "Invio in corso…" else "Invia l'email", { manda() }, Modifier.bersaglio("invia-email"), icona = if (inRete) null else Icone.invia, abilitato = !inRete)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PulsanteBordo("Solo il PDF", {
                    esito?.file?.let { if (!Stampa.apri(ctx, it)) avvisi.mostra("Sul telefono non c'è un'app per i PDF: usa Condividi") } ?: avvisi.mostra("Il PDF non è ancora pronto")
                }, Modifier.weight(1f), icona = Icone.pdf)
                PulsanteBordo("Condividi", { esito?.file?.let { Stampa.condividi(ctx, it, "Parcella pro-forma ${x.riferimento}") } }, Modifier.weight(1f), icona = Icone.condividi)
            }
            PulsanteTesto("Annulla", { if (!inRete) nav.indietro() }, Modifier.fillMaxWidth().height(48.dp), colore = c.tenue)
        }
    }
    if (foglioMessaggio) FoglioDalBasso({ foglioMessaggio = false }) {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Messaggio", style = Testi.titoloScheda, color = c.testo)
            CampoTesto(oggetto, { oggettoScritto = it }, "Oggetto")
            CampoTesto(messaggio, { messaggioScritto = it }, "Messaggio", righe = 6)
            PulsantePrincipale("Fatto", { foglioMessaggio = false }, altezza = 52.dp)
        }
    }
    val file = esito?.file
    if (grande && file != null) AnteprimaGrande(file, immagine) { grande = false }
}
