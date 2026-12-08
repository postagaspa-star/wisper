package eu.stgm.wisper.ui

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.stgm.wisper.Dati
import eu.stgm.wisper.Riepiloghi
import eu.stgm.wisper.Vista
import eu.stgm.wisper.rapportino.Calcolo
import eu.stgm.wisper.rapportino.Cliente
import eu.stgm.wisper.rapportino.Immagini
import eu.stgm.wisper.rapportino.Km
import eu.stgm.wisper.rapportino.Numeri
import eu.stgm.wisper.rapportino.Prestazione
import eu.stgm.wisper.rapportino.PrestazioneNuova
import eu.stgm.wisper.rapportino.Progetto
import eu.stgm.wisper.rapportino.ProgettoNuovo
import eu.stgm.wisper.rapportino.RegoleProgetti
import eu.stgm.wisper.rapportino.Righe
import eu.stgm.wisper.rapportino.Stato
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val IT = Locale.ITALY

internal fun dataLungaIt(d: LocalDate): String {
    val oggi = LocalDate.now()
    val base = d.format(DateTimeFormatter.ofPattern("EEEE d MMMM", IT))
    return when (d) {
        oggi -> "Oggi, $base"
        oggi.minusDays(1) -> "Ieri, $base"
        else -> base.replaceFirstChar { it.uppercase() }
    }
}

/**
 * Il lavoro scelto nella pagina del rapportino (11/11/2026, Andrea: "Fai lo stesso editor a tre colonne anche sul
 * telefono", scelta "Pagina unica"). Tutti i campi uno sotto l'altro, negli stessi gruppi e nello stesso ordine del
 * computer (dai piu' usati nei rapportini veri): **Per chi**, **Il lavoro**, **Strada e tariffa**, **Altro**, poi **Il
 * conto**. Niente piu' 3 passi ne' "Aggiungi al rapportino": quello che si scrive va subito nel lavoro della fila in
 * alto ([GiornataStato.sincronizza]) e si salva tutto con Salva rapportino.
 *
 * Un lavoro Inviato o Fatturato (o per chi legge soltanto) si vede col suo riepilogo, senza Cambia. Niente firma
 * (06/11/2026: "La firma non ha più senso").
 *
 * @param numero il posto del lavoro nella fila: "Lavoro 2".
 * @param onTolto dopo "Togli questo lavoro": la pagina sceglie un altro lavoro.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun ColumnScope.LavoroNellaPagina(
    dati: Dati,
    giornata: GiornataStato,
    stato: ModuloStato,
    numero: Int,
    onTolto: () -> Unit,
) {
    val c = W.colori
    val ctx = LocalContext.current
    var legaTicket by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val visita = LocalVisita.current
    val avvisi = LocalAvvisi.current
    val perm = LocalPermessi.current
    val ana by dati.anagrafiche.collectAsStateWithLifecycle()
    val viste by dati.viste.collectAsStateWithLifecycle()
    val storico by dati.storico.collectAsStateWithLifecycle()
    // Un lavoro di un mese vecchio (aperto dalla sezione Rapportini) sta solo nello storico.
    val vista: Vista? = viste.firstOrNull { it.rapportino.idLocale == stato.base.idLocale }
        ?: storico.firstOrNull { it.rapportino.idLocale == stato.base.idLocale }

    // Quello che sa il server (numero, stato, foto) può cambiare mentre il lavoro è aperto: si aggiorna la base, non i
    // campi che si stanno scrivendo.
    LaunchedEffect(vista?.rapportino?.id, vista?.rapportino?.stato, vista?.rapportino?.foto) {
        vista?.rapportino?.let { r ->
            stato.base = stato.base.copy(id = r.id, foto = r.foto, firma = r.firma, firmatario = r.firmatario,
                firmatoIl = r.firmatoIl, stato = r.stato, gruppo = r.gruppo,
                idTicket = r.idTicket.ifBlank { stato.base.idTicket }, numeroTicket = r.numeroTicket.ifBlank { stato.base.numeroTicket }, nonSiFattura = r.nonSiFattura)
        }
    }

    // Senza il permesso dei soldi (il collaboratore) niente tariffa, totale e conto: ore, km e spese sì.
    val costi = perm.costi
    // Chi vede i rapportini solo in lettura non cambia niente; un lavoro Fatturato non si cambia. Dal 13/11/2026 un lavoro
    // Inviato si cambia come gli altri (se cambia torna Da inviare).
    val scrive = perm.modifica(eu.stgm.wisper.rapportino.Moduli.RAPPORTINI)
    val bloccato = stato.base.bloccato || !scrive
    val clienteScelto: Cliente? = ana.cliente(stato.idCliente, if (stato.idCliente.isBlank()) stato.cliente else "")
    val regole = ana.regoleDi(clienteScelto, ana.commessa(stato.idCommessa))
    // I progetti (progetti.md §4.6): con la funzione accesa il lavoro vuole il progetto (solo Elettrodinamica, 06/11).
    val sessione by dati.sessione.collectAsStateWithLifecycle()
    val progettiAttivi = RegoleProgetti.attivi(sessione)
    stato.progettiAttivi = progettiAttivi
    // Commesse spenta (progetti.md §5, "i rapportini non chiedono più la commessa"): si sceglie solo il cliente.
    val commesseAccese = eu.stgm.wisper.rapportino.Moduli.COMMESSE !in sessione.interfaccia.funzioniSpente
    // La tariffa da proporre: il prezzo della commessa, se ce l'ha; altrimenti l'ultima del cliente (anche un lavoro di
    // questo rapportino, non ancora salvato).
    val prezzoCommessa = ana.commessa(stato.idCommessa)?.prezzoOrario?.takeIf { it > 0 }
    val nelRapportino = giornata.lavori.filter { it.idLocale != stato.base.idLocale }
    val propostaQui = nelRapportino.lastOrNull { l ->
        (stato.idCliente.isNotBlank() && l.idCliente == stato.idCliente) ||
            (stato.cliente.isNotBlank() && eu.stgm.wisper.rapportino.Anagrafiche.normalizza(l.cliente) == eu.stgm.wisper.rapportino.Anagrafiche.normalizza(stato.cliente))
    }?.tariffa?.takeIf { it > 0 }
    val proposta = prezzoCommessa ?: propostaQui ?: dati.tariffaProposta(clienteScelto, stato.cliente)
    // 12/11/2026 (km.md): i km da proporre (rapportino/Km.kt): l'ultima volta per lo stesso posto o la strada dallo studio.
    val kmProposte = run {
        val idProgetto = stato.idProgetto.ifBlank { stato.progettoNuovo?.idLocale.orEmpty() }
        val luogo = stato.progettoNuovo?.let { Km.Luogo(it.intestatoA, it.dove, null) }
            ?: ana.progetti.firstOrNull { stato.idProgetto.isNotBlank() && it.id == stato.idProgetto }?.let { Km.Luogo(it.intestatoA, it.dove, it.kmStudio) }
        // Dal più recente: gli altri lavori di questo rapportino (anche non ancora salvati) e quelli già scritti.
        val storico = (giornata.lavori + viste.map { it.rapportino }.filterNot { v -> giornata.lavori.any { it.idLocale == v.idLocale } })
            .filter { it.idLocale != stato.base.idLocale }.sortedByDescending { it.data }
            .map { Km.Storia(it.data.toString(), it.idCliente, it.idCommessa, it.idProgetto, it.km) }
        // Un viaggio una volta sola: con i km gia' in un lavoro prima di questo nel rapportino, Wisper non li riscrive da solo.
        val kmPrima = giornata.lavori.takeWhile { it.idLocale != stato.base.idLocale }.any { it.km > 0 }
        Km.proposte(Km.Lavoro(stato.idCliente, stato.idCommessa, idProgetto), luogo, ana.commessa(stato.idCommessa)?.kmStudio, clienteScelto?.kmStudio, storico, kmPrima)
    }
    // 1.8.0 (invoice.md §1): le righe del lavoro. Un lavoro di prima senza righe le prende dai suoi campi appena si apre;
    // in un lavoro nuovo, scelto il cliente, arrivano le sue righe solite (o ore e km), con la quantità da scrivere.
    val attivita = remember(ana.impostazioni) { Righe.attivitaDa(ana.impostazioni) }
    val attivitaBase = attivita.firstOrNull()?.codice.orEmpty()
    stato.regole = regole
    remember(stato.base.idLocale, bloccato) {
        if (!bloccato && stato.righe == null) giornata.conRighe(stato, Righe.daCampi(stato.rapportino(), regole, costi))
        true
    }
    LaunchedEffect(stato.idCliente, stato.cliente, stato.idCommessa, regole.tariffaFissa, proposta, bloccato) {
        if (!bloccato && stato.nuovo && stato.cliente.isNotBlank()) {
            stato.proponiRighe(Righe.proposte(clienteScelto, regole, regole.tariffaFissa ?: proposta, attivitaBase))
        }
    }
    LaunchedEffect(kmProposte.proposta, bloccato, stato.giroRighe, stato.rigaKm?.id) { if (!bloccato) stato.proponiKm(kmProposte.proposta?.km) }
    // "Come il lavoro prima": l'ultimo lavoro scritto prima di questo nella fila.
    val prima = giornata.lavori.takeWhile { it.idLocale != stato.base.idLocale }.lastOrNull { it.cliente.isNotBlank() }

    // Nella visita la descrizione non si può scrivere (è sotto il velo): c'è già, appena scelto il cliente.
    LaunchedEffect(stato.cliente) {
        if (dati.esempio && !bloccato && stato.cliente.isNotBlank() && stato.descrizione.isBlank()) stato.descrizione = "Collaudo del quadro della linea 2"
    }

    // La tariffa libera si propone da sola: il prezzo della commessa o l'ultima usata per questo cliente.
    LaunchedEffect(stato.idCliente, stato.cliente, stato.idCommessa, regole.tariffaFissa) {
        if (!bloccato && !stato.tariffaToccata && regole.tariffaFissa == null) stato.tariffa = Numeri.scrivi(proposta)
    }

    var chiediTogli by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }

    // ---- foto ----
    var scattoInCorso by rememberSaveable { mutableStateOf<String?>(null) }
    val fotocamera = rememberFotoSistema { riuscito ->
        val percorso = scattoInCorso ?: return@rememberFotoSistema
        scattoInCorso = null
        val scatto = File(percorso)
        if (!riuscito) { scatto.delete(); return@rememberFotoSistema }
        scope.launch {
            runCatching { dati.preparaFoto(Uri.fromFile(scatto)) }.onSuccess { stato.fotoNuove.add(it); stato.speseAperte = true }
            scatto.delete()
        }
    }
    val galleria = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            runCatching { dati.preparaFoto(uri) }.onSuccess { stato.fotoNuove.add(it); stato.speseAperte = true }
        }
    }
    fun scatta() {
        if (dati.esempio) { stato.fotoNuove.add(File("esempio-scontrino-${stato.fotoNuove.size}.jpg")); stato.speseAperte = true; return }
        val f = Immagini.fileScatto(ctx)
        scattoInCorso = f.path
        fotocamera.launch(FileProvider.getUriForFile(ctx, ctx.packageName + ".foto", f))
    }
    fun dallaGalleria() {
        if (dati.esempio) { scatta(); return }
        galleria.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    val r = stato.rapportino()
    val conto = if (!stato.cambiato && vista?.conto != null) vista.conto else Calcolo.calcola(r, regole)
    // Fase 5 (§3.3): legare dopo un lavoro scritto dalla strada solita, o toglierlo dal ticket.
    val conTicket = scrive && stato.base.id.isNotBlank() && stato.base.stato != Stato.FATTURATO && perm.vede(eu.stgm.wisper.rapportino.Moduli.TICKET) && !dati.esempio
    // L'unico lavoro di un rapportino nuovo non si toglie: per lasciar perdere c'e' la X in alto.
    val puoTogliere = scrive && eu.stgm.wisper.rapportino.Giornate.puoTogliere(stato.base) && !(giornata.nuova && giornata.lavori.size == 1)

    // ---------------------------------------------------------- la testa del lavoro
    Row(Modifier.fillMaxWidth().padding(top = 4.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Etichetta(if (giornata.lavori.size > 1) "Lavoro $numero di ${giornata.lavori.size}" else "Lavoro $numero", Modifier.weight(1f))
        if (!stato.nuovo) ParolaStato(stato.base.stato)
        if (conTicket || puoTogliere) {
            Spacer(Modifier.width(8.dp))
            PulsanteTondo(Icone.altro, "Altre azioni del lavoro", { menu = true })
        }
    }
    vista?.errore?.takeIf { it.isNotBlank() }?.let {
        Text("Il server non l'ha accettato: $it", style = Testi.secondario, color = c.rossoTesto)
    }
    if (stato.base.numeroTicket.isNotBlank() || stato.base.nonSiFattura.isNotBlank()) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (stato.base.numeroTicket.isNotBlank()) Parola5("Ticket ${stato.base.numeroTicket}", colore = eu.stgm.wisper.rapportino.ColoreFase5.GRIGIO)
        if (stato.base.nonSiFattura.isNotBlank()) Parola5(stato.base.nonSiFattura, colore = eu.stgm.wisper.rapportino.ColoreFase5.GRIGIO)
    }

    // 13/11/2026: un lavoro già inviato si cambia come gli altri; qui dice, una volta, che cosa succede se lo si cambia.
    if (!bloccato && stato.base.stato == Stato.INVIATO) {
        Text("Se lo cambi torna da inviare.", style = Testi.secondario, color = c.tenue, modifier = Modifier.bersaglio("nota-inviato"))
    }

    if (bloccato) {
        if (stato.base.bloccato) Scheda(verticale = 14.dp, spazio = 10.dp) {
            Text("Fatturato: non si cambia.", style = Testi.testo, color = c.testo2)
        }
        PassoRiepilogo(stato, vista, conto, regole, dati, solaLettura = true, commesseAccese = commesseAccese)
    } else {
        // ---------------------------------------------------------- Per chi
        // 04/12/2026 (rapportino-lavori.md §9): col cliente in cima al rapportino ([GiornataStato.unCliente]) qui si
        // sceglie il cliente del rapportino finche' manca (o dopo Cambia), poi solo commessa e progetto del lavoro. In un
        // rapportino di prima con piu' clienti tutto come prima: ogni lavoro sceglie il suo.
        val inCima = giornata.unCliente
        val sceltaAperta = giornata.sceltaCliente || (stato.perChiAperto && !(inCima && !commesseAccese))
        if (sceltaAperta || !inCima || righePerChi(stato, commesseAccese)) {
            TitoloGruppo("Per chi", Modifier.vaiAllaScelta(giornata.mostraCliente))
        }
        if (sceltaAperta) {
            PassoPerChi(stato, giornata, dati, viste, ana, regole, progettiAttivi, commesseAccese, prima = if (stato.nuovo) prima else null,
                onScelto = { visita?.azione(it); stato.chiudiPerChi() })
            if (giornata.sceltaCliente && giornata.clientePrima != null) {
                PulsanteTesto("Lascia com'era", { giornata.lasciaCliente() }, Modifier.fillMaxWidth(), colore = c.testo)
            } else if (stato.perChiAnnullabile) {
                PulsanteTesto("Lascia com'era", { stato.annullaPerChi() }, Modifier.fillMaxWidth(), colore = c.testo)
            }
        } else if (!inCima || righePerChi(stato, commesseAccese)) {
            // 08/12/2026 (§10): le prestazioni della commessa, anche quelle nate negli altri lavori e ancora in coda.
            val altriLavori = (giornata.lavori.filter { it.idLocale != stato.base.idLocale } + viste.map { it.rapportino }.filter { it.idLocale != stato.base.idLocale })
                .distinctBy { it.idLocale }
            val prestazioniCommessa = RegoleProgetti.prestazioniDellaCommessa(RegoleProgetti.tuttePrestazioni(ana, altriLavori + r), stato.chiaveCommessa)
            PerChiScelto(stato, regole, commesseAccese, clienteInCima = inCima, prestazioni = prestazioniCommessa,
                puoCrearePrestazioni = perm.modifica(eu.stgm.wisper.rapportino.Moduli.COMMESSE) && !dati.sessione.value.esterno)
        }

        if (stato.righe != null) {
            // ---------------------------------------------------------- 1.8.0: Lavoro svolto, poi le Righe
            TitoloGruppo("Lavoro svolto")
            CampoTesto(
                stato.descrizione, { stato.descrizione = it; stato.errori = stato.errori - "descrizione" }, null,
                Modifier.vaiAllErrore(stato, "descrizione").bersaglio("lavoro-svolto"), segnaposto = "Cosa hai fatto", righe = 4,
                errore = stato.errori["descrizione"],
            )
            // 03/12/2026 (Andrea): "non si devono chiamare Righe ma Righe dettaglio" (come nella foto di FlexInvoice).
            TitoloGruppo("Righe dettaglio")
            RigheDelLavoro(stato, regole, costi, kmProposte, attivitaBase)

            // ---------------------------------------------------------- Altro
            // 03/12/2026 (Andrea: "devi rimuovere le Altre Spese sotto, le righe sono fatte a posta per comprendere anche
            // questo tipo di spese"): niente più Importo e Di cosa; restano gli scontrini. Le spese di un lavoro di prima
            // restano nel lavoro così come sono (e nel conto).
            TitoloGruppo("Altro")
            SpeseDelLavoro(stato, vista, dati, onScatta = { scatta() }, onGalleria = { dallaGalleria() }, conRighe = true)
            AltroDelLavoro(stato, ana.ticketAttivo, dati, conRighe = true)
        } else {
            // ---------------------------------------------------------- Il lavoro (un lavoro di prima, senza righe)
            TitoloGruppo("Il lavoro")
            OreDiLavoro(stato)
            CampoTesto(
                stato.descrizione, { stato.descrizione = it; stato.errori = stato.errori - "descrizione" }, "Cosa hai fatto",
                Modifier.vaiAllErrore(stato, "descrizione"), righe = 4, errore = stato.errori["descrizione"],
            )

            // ---------------------------------------------------------- Strada e tariffa
            TitoloGruppo(if (costi) "Strada e tariffa" else "Strada")
            Chilometri(stato, regole, kmProposte)
            if (costi) Tariffa(stato, regole, proposta, clienteScelto, prezzoCommessa != null)

            // ---------------------------------------------------------- Altro
            TitoloGruppo("Altro")
            ViaggioEdExtra(stato, regole)
            SpeseDelLavoro(stato, vista, dati, onScatta = { scatta() }, onGalleria = { dallaGalleria() })
            AltroDelLavoro(stato, ana.ticketAttivo, dati)
        }

        // ---------------------------------------------------------- Il conto
        if (costi) {
            TitoloGruppo("Il conto")
            ContoDelLavoro(r, conto, regole)
        }
    }

    if (chiediTogli) {
        FoglioConferma(
            titolo = "Togliere questo lavoro?",
            testo = "Esce dal rapportino quando lo salvi.",
            azione = "Togli il lavoro",
            onConferma = {
                chiediTogli = false
                val foto = giornata.togli(stato.base.idLocale)
                if (!dati.esempio) (foto + stato.fotoNuove).distinct().forEach { it.delete() }
                avvisi.mostra("Lavoro tolto: salva il rapportino")
                onTolto()
            },
            onAnnulla = { chiediTogli = false },
            pericolo = true,
        )
    }

    // ---------------------------------------------------------- il menu ⋯ del lavoro
    if (menu) {
        FoglioDalBasso({ menu = false }) {
            if (conTicket) {
                if (stato.base.conTicket) VoceMenu(Icone.chiudi, "Togli dal ticket", {
                    menu = false
                    scope.launch {
                        dati.fase5.legaRapportino(stato.base.id, null).onSuccess { r -> stato.base = stato.base.copy(idTicket = "", idLocaleTicket = "", numeroTicket = "", ticket = r.ticket); stato.ticket = r.ticket; dati.aggiorna(); avvisi.mostra("Tolto dal ticket") }
                            .onFailure { avvisi.mostra(spiegaErrore2(it, "Non è stato tolto: riprova")) }
                    }
                })
                else VoceMenu(Icone.chiave, "Lega a un ticket", { menu = false; legaTicket = true })
            }
            if (puoTogliere) VoceMenu(Icone.cestino, "Togli questo lavoro", { menu = false; chiediTogli = true }, pericolo = true)
        }
    }

    if (legaTicket) FoglioLegaTicket(dati, stato.base, onChiudi = { legaTicket = false }, onLegato = { legaTicket = false })
}

/** Il titolo di un gruppo di campi della pagina (come le sezioni dell'editor del computer). */
@Composable
private fun TitoloGruppo(testo: String, modifier: Modifier = Modifier) {
    Text(testo, style = Testi.titoloScheda, color = W.colori.testo, modifier = modifier.padding(top = 14.dp))
}

/**
 * 04/12/2026 (§9): dopo "Cambia" sul cliente in cima al rapportino la pagina scorre fino alla scelta, nel Per chi del
 * lavoro scelto ([volta] cresce a ogni Cambia; aprendo un altro lavoro non scorre niente).
 */
@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.vaiAllaScelta(volta: Int): Modifier = composed {
    val richiesta = remember { BringIntoViewRequester() }
    val inizio = remember { volta }
    val sotto = with(LocalDensity.current) { 320.dp.toPx() }
    LaunchedEffect(volta) {
        if (volta != inizio) {
            delay(120)
            richiesta.bringIntoView(Rect(0f, 0f, 1f, sotto))
        }
    }
    this.bringIntoViewRequester(richiesta)
}

/**
 * Col cliente in cima al rapportino (§9) il Per chi del lavoro, chiuso, ha qualcosa da dire? La commessa (con la funzione
 * Commesse accesa, o se c'e'), il progetto, un errore. Senza niente (Commesse spenta, nessun progetto) non si vede.
 */
private fun righePerChi(stato: ModuloStato, commesseAccese: Boolean): Boolean {
    val r = stato.rapportino()
    val conCommessa = r.idCommessa.isNotBlank() || r.codiceProposto.isNotBlank()
    return commesseAccese || conCommessa || r.conProgetto || r.conPrestazione || (stato.progettiAttivi && stato.progettoRichiesto) ||
        "cliente" in stato.errori || "progetto" in stato.errori
}

/**
 * Cliente, commessa, progetto e prestazione scelti, ognuno col suo "Cambia" (che riapre la scelta da quel punto). La
 * commessa col suo codice (26ST047), come la conosce lo studio.
 */
@Composable
private fun PerChiScelto(
    stato: ModuloStato,
    regole: eu.stgm.wisper.rapportino.Regole,
    commesseAccese: Boolean,
    /** 04/12/2026 (§9): il cliente sta in cima al rapportino; qui solo commessa, progetto e prestazione. */
    clienteInCima: Boolean = false,
    /** 08/12/2026 (§10): le prestazioni della commessa del lavoro (anche quelle ancora in coda). */
    prestazioni: List<Prestazione> = emptyList(),
    /** Chi puo' cambiare le commesse crea anche una prestazione nuova nel rapportino. */
    puoCrearePrestazioni: Boolean = false,
) {
    val c = W.colori
    val r = stato.rapportino()
    Scheda(verticale = 4.dp, spazio = 0.dp) {
        // Una riga sottile fra due righe, non sopra la prima.
        var sopra = false
        if (!clienteInCima) {
            RigaRiepilogo(
                r.cliente.ifBlank { "Manca il cliente" },
                if (stato.idCliente.isBlank()) "Cliente nuovo · tariffa libera" else if (regole.tariffaFissa != null) "Tariffa fissa" else "Tariffa libera",
                false,
            ) { stato.apriPerChi(commessa = false, progetto = false) }
            sopra = true
        }
        val conCommessa = r.idCommessa.isNotBlank() || r.codiceProposto.isNotBlank()
        if (commesseAccese || conCommessa) {
            if (sopra) Box(Modifier.fillMaxWidth().height(1.dp).background(c.riga))
            sopra = true
            RigaRiepilogo(
                listOf(r.idCommessa.ifBlank { r.codiceProposto }, r.commessa).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "Senza commessa" },
                if (r.idCommessa.isBlank() && r.codiceProposto.isNotBlank()) "Commessa nuova" else "Commessa",
                !commesseAccese,
            ) { stato.apriPerChi(commessa = true, progetto = false) }
        }
        // I progetti (progetti.md §4.6-7): dal 06/11/2026 obbligatorio solo per Elettrodinamica; per gli altri "Nessun
        // progetto", e senza commessa niente riga.
        if (r.conProgetto || (stato.progettiAttivi && (stato.progettoRichiesto || conCommessa))) {
            if (sopra) Box(Modifier.fillMaxWidth().height(1.dp).background(c.riga))
            RigaRiepilogo(
                r.etichettaProgetto.ifBlank { if (stato.progettoRichiesto) "Manca il progetto" else "Senza progetto" },
                r.progettoIntestatoA.takeIf { it.isNotBlank() }?.let { "Intestato a $it" } ?: "Progetto",
                !stato.progettiAttivi,
            ) {
                // Col cliente in cima non c'e' una scelta del cliente nel lavoro: si riparte dalla commessa.
                if (conCommessa || stato.progettoRichiesto) stato.apriPerChi(commessa = true, progetto = true)
                else stato.apriPerChi(commessa = clienteInCima, progetto = false)
            }
            sopra = true
        }
        // 08/12/2026 (rapportino-lavori.md §10): la prestazione della commessa, facoltativa. La riga c'e' con una commessa
        // che ha prestazioni, o per chi puo' crearne una (anche su una commessa che non ne ha), o se il lavoro ne ha una.
        if (conCommessa && (r.conPrestazione || (commesseAccese && (prestazioni.isNotEmpty() || puoCrearePrestazioni)))) {
            if (sopra) Box(Modifier.fillMaxWidth().height(1.dp).background(c.riga))
            RigaRiepilogo(
                r.nomePrestazione.ifBlank { "Senza prestazione" },
                if (r.prestazioneNuova != null && r.idPrestazione.isBlank()) "Prestazione nuova" else "Prestazione",
                !commesseAccese,
                Modifier.bersaglio("prestazione-riga"),
            ) { stato.apriPerChi(commessa = true, progetto = false, prestazione = true) }
        }
    }
    (stato.errori["cliente"] ?: stato.errori["progetto"])?.let { Text(it, style = Testi.secondario, color = c.rossoTesto) }
}

/** Le ore di lavoro: il più e il meno, e 4, 6, 8 a un tocco. */
@Composable
private fun OreDiLavoro(stato: ModuloStato) {
    val c = W.colori
    val visita = LocalVisita.current
    Scheda(Modifier.vaiAllErrore(stato, "oreLavoro")) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Ore di lavoro", style = Testi.titoloSezione, color = c.testo, modifier = Modifier.weight(1f))
            Stepper(Numeri.ore(Numeri.leggi(stato.oreLavoro) ?: 0.0), { stato.cambia("oreLavoro", -0.5) }, { stato.cambia("oreLavoro", 0.5) }, "lavoro")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(4.0, 6.0, 8.0).forEach { h ->
                Pillola(
                    Numeri.ore(h), (Numeri.leggi(stato.oreLavoro) ?: 0.0) == h,
                    {
                        stato.oreLavoro = Numeri.scrivi(h); stato.errori = stato.errori - "oreLavoro"
                        visita?.azione("ore-${h.toInt()}")
                    },
                    Modifier.weight(1f).bersaglio("ore-${h.toInt()}").portaInVista("ore-${h.toInt()}"),
                )
            }
        }
        stato.errori["oreLavoro"]?.let { Text(it, style = Testi.secondario, color = c.rossoTesto) }
    }
}

/**
 * I chilometri (12/11/2026, km.md): in un lavoro nuovo li scrive Wisper (ModuloStato.proponiKm); le pillole "Ultima volta"
 * (l'ultimo lavoro per lo stesso posto), "Dallo studio" (la strada dallo studio, andata e ritorno) e "Senza auto".
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chilometri(stato: ModuloStato, regole: eu.stgm.wisper.rapportino.Regole, proposte: Km.Proposte) {
    val c = W.colori
    val visita = LocalVisita.current
    Scheda(Modifier.vaiAllErrore(stato, "km")) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Chilometri", style = Testi.titoloSezione, color = c.testo, modifier = Modifier.weight(1f))
            CampoTesto(
                stato.km, { t -> if (t.all { it.isDigit() || it == ',' || it == '.' }) stato.scegliKm(t) }, null,
                Modifier.width(128.dp), segnaposto = "0", tastiera = KeyboardType.Decimal, suffisso = "km",
                stile = Testi.titoloScheda, errore = stato.errori["km"],
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val ultima = proposte.ultima?.takeIf { it != proposte.studio }
            if (ultima != null) {
                Pillola(
                    "Ultima volta · ${Numeri.scrivi(ultima)} km", Numeri.leggi(stato.km) == ultima,
                    { stato.scegliKm(Numeri.scrivi(ultima)); visita?.azione("km-ultimi") },
                    Modifier.bersaglio("km-ultimi").portaInVista("km-ultimi"), altezza = 44.dp,
                )
            }
            proposte.studio?.let { km ->
                Pillola("Dallo studio · ${Numeri.scrivi(km)} km", Numeri.leggi(stato.km) == km, { stato.scegliKm(Numeri.scrivi(km)); visita?.azione("km-ultimi") },
                    if (ultima == null) Modifier.bersaglio("km-ultimi").portaInVista("km-ultimi") else Modifier, altezza = 44.dp)
            }
            Pillola("Senza auto", stato.km.isNotBlank() && Numeri.leggi(stato.km) == 0.0, { stato.scegliKm("0") }, altezza = 44.dp)
        }
        if (!regole.kmRimborsati) Text("Questo cliente non rimborsa i km", style = Testi.piccolo, color = c.tenue)
    }
}

/** La tariffa: fissa per il cliente, o quella scritta qui (proposta: il prezzo della commessa o l'ultima usata). */
@Composable
private fun Tariffa(
    stato: ModuloStato,
    regole: eu.stgm.wisper.rapportino.Regole,
    proposta: Double?,
    cliente: Cliente?,
    /** La tariffa proposta e' il prezzo della commessa, non l'ultima del cliente. */
    daCommessa: Boolean,
) {
    val c = W.colori
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp).vaiAllErrore(stato, "tariffa"), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(if (regole.tariffaFissa != null) "Tariffa fissa ${stato.cliente}" else "Tariffa oraria", style = Testi.secondarioGrande.copy(fontWeight = FontWeight.Bold), color = c.testo)
            if (regole.tariffaFissa == null) Text(
                when {
                    stato.cliente.isBlank() -> "scegli prima il cliente"
                    daCommessa && Numeri.leggi(stato.tariffa) == proposta -> "il prezzo della commessa"
                    daCommessa -> "la commessa è a ${Numeri.scrivi(proposta)} €/h"
                    proposta != null && Numeri.leggi(stato.tariffa) == proposta -> "l'ultima usata per ${(cliente?.nome ?: stato.cliente).substringBefore(' ')}"
                    proposta != null -> "l'ultima volta era ${Numeri.scrivi(proposta)} €/h"
                    else -> "prima volta per questo cliente"
                },
                style = Testi.piccolo, color = c.tenue,
            )
        }
        if (regole.tariffaFissa != null) {
            Text(
                "${Numeri.scrivi(regole.tariffaFissa)} €/h", style = Testi.forte, color = c.testo,
                modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(c.superficie2).padding(horizontal = 12.dp, vertical = 10.dp),
            )
        } else {
            CampoTesto(
                stato.tariffa, { t -> if (t.all { it.isDigit() || it == ',' || it == '.' }) { stato.tariffa = t; stato.tariffaToccata = true; stato.errori = stato.errori - "tariffa" } },
                null, Modifier.width(132.dp), segnaposto = "0", tastiera = KeyboardType.Decimal, suffisso = "€/h", stile = Testi.forteGrande,
            )
        }
    }
    stato.errori["tariffa"]?.let { Text(it, style = Testi.secondario, color = c.rossoTesto, modifier = Modifier.padding(horizontal = 4.dp)) }
}

/** Le ore di viaggio (pagate o no, per il cliente) e, se aperte, le ore extra. */
@Composable
private fun ViaggioEdExtra(stato: ModuloStato, regole: eu.stgm.wisper.rapportino.Regole) {
    val c = W.colori
    Scheda(Modifier.vaiAllErrore(stato, "oreViaggio", "oreExtra")) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Viaggio", style = Testi.titoloSezione, color = c.testo)
                Text(if (regole.pagaViaggio) "pagato" else "non pagato", style = Testi.piccolo, color = c.tenue)
            }
            Stepper(Numeri.ore(Numeri.leggi(stato.oreViaggio) ?: 0.0), { stato.cambia("oreViaggio", -0.5) }, { stato.cambia("oreViaggio", 0.5) }, "viaggio")
        }
        if (stato.extraAperto) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(c.riga))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Extra", style = Testi.titoloSezione, color = c.testo)
                    if (regole.maggExtra > 0) Text("+${Numeri.scrivi(regole.maggExtra)}%", style = Testi.piccolo, color = c.tenue)
                }
                Stepper(Numeri.ore(Numeri.leggi(stato.oreExtra) ?: 0.0), { stato.cambia("oreExtra", -0.5) }, { stato.cambia("oreExtra", 0.5) }, "extra")
            }
        }
    }
}

/**
 * Le spese: importo e di cosa, gli scontrini fotografati o presi dalla galleria. Con le righe ([conRighe], dal 03/12/2026)
 * solo gli scontrini: le spese sono righe.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SpeseDelLavoro(stato: ModuloStato, vista: Vista?, dati: Dati, onScatta: () -> Unit, onGalleria: () -> Unit, conRighe: Boolean = false) {
    val c = W.colori
    val ctx = LocalContext.current
    val remote = stato.base.foto
    val inAttesa = vista?.fotoInAttesa.orEmpty()
    val nessuna = remote.isEmpty() && inAttesa.isEmpty() && stato.fotoNuove.isEmpty()
    Scheda(Modifier.vaiAllErrore(stato, "spese")) {
        Text(if (conRighe) "Scontrini" else "Spese", style = Testi.titoloSezione, color = c.testo)
        if (!conRighe) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CampoTesto(
                stato.spese, { t -> if (t.all { it.isDigit() || it == ',' || it == '.' }) { stato.spese = t; stato.errori = stato.errori - "spese" } },
                "Importo", Modifier.weight(1f), segnaposto = "0", tastiera = KeyboardType.Decimal, suffisso = "€", errore = stato.errori["spese"],
            )
            CampoTesto(stato.noteSpese, { stato.noteSpese = it }, "Di cosa", Modifier.weight(1.4f), segnaposto = "Pranzo, pedaggio…")
        }
        if (!nessuna) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                remote.forEach { f ->
                    RiquadroFoto(Immagini.fotoLocale(ctx, f.id), onApri = { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(f.url))) },
                        onTogli = { dati.togliFoto(stato.base.idLocale, f, null) })
                }
                inAttesa.forEach { f -> RiquadroFoto(f, null, onTogli = { dati.togliFoto(stato.base.idLocale, null, f) }) }
                stato.fotoNuove.forEach { f -> RiquadroFoto(f, null, onTogli = { stato.fotoNuove.remove(f); if (!dati.esempio) f.delete() }) }
            }
        }
        // Ognuno largo quanto la sua scritta: se non stanno in una riga, "Dalla galleria" va sotto (mai scritte tagliate).
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PulsanteBordo(
                if (nessuna) "Fotografa lo scontrino" else "Un altro scontrino", onScatta,
                Modifier.bersaglio("scontrino").portaInVista("scontrino"), icona = Icone.fotocamera, altezza = 48.dp, tratteggiato = true,
            )
            PulsanteBordo("Dalla galleria", onGalleria, icona = Icone.galleria, altezza = 48.dp)
        }
    }
}

/**
 * Quello che serve di rado: chiuso in una riga di pillole finché non serve (ore extra, luogo, nota, strumenti). Dalla
 * 1.4.0 le indennità (servizi.md §2): le righe sopra le pillole, "+ Indennità" sempre per ultima.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.AltroDelLavoro(stato: ModuloStato, ticketAttivo: Boolean, dati: Dati, conRighe: Boolean = false) {
    // Fase 6 (§3.9): gli strumenti usati, chiusi in una riga come la nota; aperti se il rapportino ne ha.
    val conMezzi = LocalPermessi.current.vede(eu.stgm.wisper.rapportino.Moduli.MEZZI)
    val avvisi = LocalAvvisi.current
    if (stato.luogoAperto) CampoTesto(stato.luogo, { stato.luogo = it }, "Luogo")
    if (ticketAttivo || stato.ticket.isNotBlank()) CampoTesto(stato.ticket, { stato.ticket = it }, "Ticket")
    if (stato.notaAperta) CampoTesto(stato.noteInterne, { stato.noteInterne = it }, "Nota per te, non va al cliente", righe = 2)
    if (conMezzi && stato.strumentiAperti) StrumentiUsati(stato, dati)
    // 1.8.0: con le righe le ore extra e le indennità sono righe (dal 03/12/2026 anche le spese).
    if (conRighe) {
        val chiusi = listOfNotNull(
            if (!stato.luogoAperto) "+ Luogo" to { stato.luogoAperto = true } else null,
            if (!stato.notaAperta) "+ Una nota per te" to { stato.notaAperta = true } else null,
            if (conMezzi && !stato.strumentiAperti) "+ Strumenti usati" to { stato.strumentiAperti = true; if (stato.strumenti == null) stato.strumenti = emptyList() } else null,
        )
        if (chiusi.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            chiusi.forEach { (testo, apri) -> Pillola(testo, false, apri, altezza = 44.dp) }
        }
        return
    }
    RigheIndennita(
        stato.indennita.orEmpty(), LocalPermessi.current.costi,
        onApri = { stato.apriIndennita(it) },
        onTogli = { n ->
            val prima = stato.indennita
            stato.togliIndennita(n)
            avvisi.mostra("Indennità tolta", annulla = { stato.indennita = prima })
        },
    )
    val chiusi = listOfNotNull(
        if (!stato.extraAperto) "+ Ore extra" to { stato.extraAperto = true } else null,
        if (!stato.luogoAperto) "+ Luogo" to { stato.luogoAperto = true } else null,
        if (!stato.notaAperta) "+ Una nota per te" to { stato.notaAperta = true } else null,
        if (conMezzi && !stato.strumentiAperti) "+ Strumenti usati" to { stato.strumentiAperti = true; if (stato.strumenti == null) stato.strumenti = emptyList() } else null,
        // Sempre l'ultima: un lavoro può avere più indennità.
        "+ Indennità" to { stato.nuovaIndennita() },
    )
    if (chiusi.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        chiusi.forEach { (testo, apri) -> Pillola(testo, false, apri, altezza = 44.dp) }
    }
}

/** Il conto del lavoro (come la colonna a destra del computer): ore per tariffa, km, spese e il totale. */
@Composable
private fun ContoDelLavoro(r: eu.stgm.wisper.rapportino.Rapportino, conto: eu.stgm.wisper.rapportino.Conto, regole: eu.stgm.wisper.rapportino.Regole) {
    val c = W.colori
    Scheda(verticale = 16.dp, spazio = 8.dp) {
        if (r.righe != null) RigheDelConto(r, conto)
        else {
            val orePagate = r.oreLavoro + r.oreExtra + if (conto.pagaViaggio || regole.pagaViaggio) r.oreViaggio else 0.0
            RigaConto("Ore · ${Numeri.ore(orePagate)} × ${Numeri.scrivi(conto.tariffa)} €", Numeri.euro(conto.compensoOre))
            RigaConto("Km · ${Numeri.scrivi(r.km)} × ${Numeri.scrivi(conto.euroKm)} €", Numeri.euro(conto.rimborsoKm))
            RigaConto("Spese", Numeri.euro(r.spese))
            if (!r.indennita.isNullOrEmpty() || conto.indennita > 0) RigaConto("Indennità", Numeri.euro(conto.indennita))
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.bordoScheda))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Text("Totale del lavoro", style = Testi.forteGrande, color = c.testo, modifier = Modifier.weight(1f))
            EuroAnimati(conto.totale, Testi.titoloScheda)
        }
    }
}

/**
 * Il conto di un lavoro con le righe (1.8.0): le ore e i km come prima (dalle righe di quel genere), poi le altre righe
 * ("Indennità" se sono tutte indennità, se no "Altre righe", invoice.md §1.7) e le spese. Dal 03/12/2026 le spese sono
 * righe: la riga "Spese" c'è solo per un lavoro di prima che le ha.
 */
@Composable
private fun RigheDelConto(r: eu.stgm.wisper.rapportino.Rapportino, conto: eu.stgm.wisper.rapportino.Conto) {
    val l = r.righe.orEmpty().filter { it.conQuantita }
    if (r.oreTotali > 0 || conto.compensoOre > 0) RigaConto("Ore · ${Numeri.ore(r.oreTotali)}", Numeri.euro(conto.compensoOre))
    if (r.km > 0 || conto.rimborsoKm > 0) RigaConto("Km · ${Numeri.scrivi(r.km)}", Numeri.euro(conto.rimborsoKm))
    if (l.any { it.genere == Righe.ALTRO }) RigaConto(if (Righe.soloIndennita(l)) "Indennità" else "Altre righe", Numeri.euro(conto.indennita))
    if (r.spese != 0.0) RigaConto("Spese", Numeri.euro(r.spese))
}

/** Dopo Salva rapportino con qualcosa che manca: la pagina scorre fino al primo campo con l'errore. */
@OptIn(ExperimentalFoundationApi::class)
internal fun Modifier.vaiAllErrore(stato: ModuloStato, vararg campi: String): Modifier = composed {
    val richiesta = remember { BringIntoViewRequester() }
    var alto by remember { mutableStateOf(0) }
    // Sotto il campo resta lo spazio per l'avviso (se no copre la frase rossa).
    val spazio = with(LocalDensity.current) { 120.dp.toPx() }
    val volta = stato.mostraErrore
    LaunchedEffect(volta) {
        if (volta > 0 && stato.primoErrore?.let { it in campi } == true) {
            delay(150)
            richiesta.bringIntoView(Rect(0f, 0f, 1f, alto + spazio))
        }
    }
    this.bringIntoViewRequester(richiesta).onSizeChanged { alto = it.height }
}

/**
 * Nella visita guidata la pagina scorre da sola fino all'elemento del passo (le ore, i km, lo scontrino), lasciando
 * sotto lo spazio per il fumetto.
 */
@OptIn(ExperimentalFoundationApi::class)
internal fun Modifier.portaInVista(id: String): Modifier = composed {
    val v = LocalVisita.current
    val qui = v != null && v.attiva && v.corrente.bersaglio == id
    val richiesta = remember { BringIntoViewRequester() }
    var alto by remember { mutableStateOf(0) }
    val spazio = with(LocalDensity.current) { 220.dp.toPx() }
    LaunchedEffect(qui) {
        if (qui) {
            delay(120)
            richiesta.bringIntoView(Rect(0f, 0f, 1f, alto + spazio))
        }
    }
    this.bringIntoViewRequester(richiesta).onSizeChanged { alto = it.height }
}

// ============================================================================ Per chi

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ColumnScope.PassoPerChi(
    stato: ModuloStato,
    /** Il rapportino: col cliente in cima ([GiornataStato.unCliente]) il cliente scelto qui e' il suo (§9). */
    giornata: GiornataStato,
    dati: Dati,
    viste: List<Vista>,
    ana: eu.stgm.wisper.rapportino.Anagrafiche,
    regole: eu.stgm.wisper.rapportino.Regole,
    progettiAttivi: Boolean,
    commesseAccese: Boolean,
    /** Dal secondo lavoro in poi: il lavoro prima, per "Come il lavoro prima" (stesso cliente, commessa e progetto). */
    prima: eu.stgm.wisper.rapportino.Rapportino? = null,
    onScelto: (String) -> Unit,
) {
    val c = W.colori
    val visita = LocalVisita.current
    val altri = viste.filterNot { it.rapportino.idLocale == stato.base.idLocale }.map { it.rapportino }
    // Per l'ultimo progetto (§9): anche i lavori di questo rapportino, com'e' adesso (prima di quelli gia' salvati).
    val lavori = (giornata.lavori.filter { it.idLocale != stato.base.idLocale } + altri).distinctBy { it.idLocale }
    val inCima = giornata.unCliente

    /**
     * 08/12/2026 (rapportino-lavori.md §10): le prestazioni che il lavoro puo' scegliere, anche quelle nate negli altri
     * lavori (di questo rapportino o in coda) e in questo: il server ne fa una sola per idLocale.
     */
    fun prestazioniTutte(): List<Prestazione> = RegoleProgetti.tuttePrestazioni(ana, lavori + stato.rapportino())

    /**
     * Scelti commessa e progetto (o la commessa sola, se il progetto non c'e' o non serve): la prestazione. Il passo si
     * apre da solo solo se la commessa ne ha almeno una e il lavoro non ne ha gia' una; niente scelta automatica, nemmeno
     * con una sola. Altrimenti il Per chi si chiude come prima (la riga Prestazione ha il suo Cambia).
     */
    fun dopoProgetto(azione: String) {
        val commessa = stato.chiaveCommessa
        if (!commesseAccese || commessa.isBlank() || stato.conPrestazione ||
            RegoleProgetti.prestazioniDellaCommessa(prestazioniTutte(), commessa).isEmpty()
        ) { onScelto(azione); return }
        visita?.azione(azione)
        stato.ricerca = ""
        stato.sceltaCommessa = true; stato.sceltaProgetto = false; stato.sceltaPrestazione = true
    }

    /** Scelto il cliente: si sceglie la commessa; con Commesse spenta si va avanti senza. */
    fun dopoCliente(azione: String) {
        stato.commessa = ""; stato.idCommessa = ""; stato.codiceProposto = ""
        stato.togliProgetto()
        stato.togliPrestazione()
        stato.errori = stato.errori - "cliente"
        if (commesseAccese) stato.sceltaCommessa = true else onScelto(azione)
    }

    /**
     * 04/12/2026 (rapportino-lavori.md §9): col cliente in cima il cliente scelto qui e' quello del rapportino e vale per
     * tutti i lavori ([GiornataStato.scegliCliente]); dopo Cambia, con piu' di un lavoro, prima lo chiede. Poi [dopo] (per
     * un recente: la sua commessa e il suo progetto, in questo lavoro). In un rapportino di prima con piu' clienti il
     * cliente e' solo di questo lavoro, come prima.
     */
    var daConfermare by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    fun prendiCliente(nome: String, id: String, dopo: () -> Unit) {
        if (!inCima) { stato.cliente = nome; stato.idCliente = id; dopo(); return }
        val fai = { giornata.scegliCliente(nome, id, commesseAccese); stato.ricerca = ""; dopo() }
        val n = giornata.daConfermare(nome, id)
        if (n > 1) daConfermare = "I $n lavori passano a ${nome.trim()}: commessa e progetto si scelgono di nuovo." to fai else fai()
    }

    /** Dopo il cliente del rapportino scelto dalla ricerca: il lavoro e' gia' sulla commessa (o, con Commesse spenta, a posto). */
    fun dopoClienteInCima(azione: String) {
        if (commesseAccese) visita?.azione(azione) else onScelto(azione)
    }

    /**
     * Scelta la commessa: con i progetti accesi si sceglie il progetto. Per Elettrodinamica e' obbligatorio (uno solo
     * aperto: e' gia' scelto); per gli altri clienti (06/11/2026) e' facoltativo: senza progetti aperti si va avanti con
     * "Nessun progetto" (dal riepilogo lo si sceglie lo stesso), altrimenti si sceglie, anche "Nessun progetto".
     */
    fun dopoCommessa(azione: String) {
        stato.togliProgetto()
        // 08/12/2026 (§10): un'altra commessa toglie la prestazione; la stessa scelta di nuovo la tiene.
        stato.togliPrestazioneSeAltra()
        if (!progettiAttivi) { dopoProgetto(azione); return }
        val obbligatorio = RegoleProgetti.progettoObbligatorio(stato.cliente)
        val commessa = stato.idCommessa.ifBlank { stato.codiceProposto }
        if (!obbligatorio && commessa.isBlank()) { onScelto(azione); return }
        val aperti = RegoleProgetti.apertiDi(ana, altri, commessa)
        if (obbligatorio && aperti.size == 1) { stato.scegliProgetto(aperti.first()); dopoProgetto(azione); return }
        if (!obbligatorio && aperti.isEmpty()) { dopoProgetto(azione); return }
        stato.sceltaCommessa = true
        stato.sceltaProgetto = true
    }

    /** rapportino-lavori.md §5.2: dal secondo lavoro, lo stesso cliente con la stessa commessa e lo stesso progetto. */
    @Composable
    fun ComePrima(p: eu.stgm.wisper.rapportino.Rapportino) {
        SchedaScelta(
            nome = p.cliente,
            titolo = "Come il lavoro prima",
            sotto = p.cliente,
            piccolo = listOf(p.idCommessa.ifBlank { p.codiceProposto }.ifBlank { p.commessa }, p.etichettaProgetto, p.nomePrestazione).filter { it.isNotBlank() }.joinToString(" · "),
            modifier = Modifier.bersaglio("come-prima"),
        ) {
            stato.cliente = p.cliente; stato.idCliente = p.idCliente
            stato.commessa = p.commessa; stato.idCommessa = p.idCommessa; stato.codiceProposto = p.codiceProposto
            stato.idProgetto = p.idProgetto; stato.progetto = p.progetto; stato.progettoDescrizione = p.progettoDescrizione
            stato.progettoIntestatoA = p.progettoIntestatoA; stato.progettoNuovo = p.progettoNuovo
            // 08/12/2026 (§10): anche la prestazione, che e' della stessa commessa.
            stato.prestazioneDa(p)
            p.tariffa?.let { stato.tariffa = Numeri.scrivi(it); stato.tariffaToccata = true }
            stato.errori = stato.errori - "cliente" - "progetto"
            onScelto("come-prima")
        }
    }

    // Il titolo "Per chi" e' della pagina; la data e' del rapportino (si cambia li'), non del lavoro.

    // Col cliente in cima il lavoro sceglie il cliente solo quando e' quello del rapportino (finche' manca, o dopo Cambia).
    val passoCliente = if (inCima) giornata.sceltaCliente else !stato.sceltaCommessa || !commesseAccese
    if (passoCliente) {
        // rapportino-lavori.md §5.2: dal secondo lavoro, in cima, lo stesso cliente con la stessa commessa e lo stesso
        // progetto; ore, km e lavoro nuovi. Col cliente in cima "Come il lavoro prima" sta con le commesse.
        if (!inCima && prima != null && prima.cliente.isNotBlank() && !stato.sceltaCommessa) ComePrima(prima)
        val recenti = Riepiloghi.recenti(viste.filterNot { it.rapportino.idLocale == stato.base.idLocale }, ana, conProgetti = progettiAttivi, soloClienti = !commesseAccese)
        if (recenti.isNotEmpty()) Etichetta("Recenti", Modifier.padding(top = 4.dp))
        recenti.forEachIndexed { i, rc ->
            val pr = rc.progetto
            SchedaScelta(
                nome = rc.cliente,
                titolo = rc.cliente,
                sotto = pr?.etichetta ?: rc.commessa.ifBlank { if (commesseAccese) "Senza commessa" else "" },
                piccolo = if (pr != null) listOf(rc.idCommessa, rc.commessa).filter { it.isNotBlank() }.joinToString(" · ") else rc.idCommessa,
                modifier = Modifier.bersaglio("recente-$i"),
            ) {
                // Un recente sceglie il cliente (del rapportino, col cliente in cima) e la commessa e il progetto di
                // questo lavoro.
                prendiCliente(rc.cliente, rc.idCliente) {
                    if (!commesseAccese) { dopoCliente("recente-$i"); return@prendiCliente }
                    stato.commessa = rc.commessa; stato.idCommessa = rc.idCommessa; stato.codiceProposto = ""
                    stato.togliPrestazioneSeAltra()
                    stato.errori = stato.errori - "cliente"
                    when {
                        pr != null -> { stato.scegliProgetto(pr); dopoProgetto("recente-$i") }
                        // Un recente senza progetto di un cliente che non lo vuole: si riprende com'era, senza progetto.
                        progettiAttivi && !RegoleProgetti.progettoObbligatorio(rc.cliente) -> dopoProgetto("recente-$i")
                        else -> dopoCommessa("recente-$i")
                    }
                }
            }
        }
        CampoTesto(
            stato.ricerca, { stato.ricerca = it }, "Altro cliente", Modifier.padding(top = 4.dp),
            segnaposto = "Scrivi il nome", iconaInizio = Icone.cerca, errore = stato.errori["cliente"],
        )
        val testo = stato.ricerca.trim()
        if (testo.isNotEmpty()) {
            val trovati = ana.clienti.filter { cl ->
                (listOf(cl.nome) + cl.alias).any { it.contains(testo, ignoreCase = true) }
            }.sortedBy { it.nome.lowercase() }.take(6)
            trovati.forEach { cl ->
                SchedaScelta(nome = cl.nome, titolo = cl.nome, sotto = if (cl.tariffaFissa != null) "Tariffa fissa" else "", piccolo = "", compatta = true) {
                    if (inCima) prendiCliente(cl.nome, cl.id) { dopoClienteInCima("cliente") }
                    else prendiCliente(cl.nome, cl.id) { dopoCliente("cliente") }
                }
            }
            // Fase 6 (§8.4): l'esterno scrive solo sulle commesse dei suoi incarichi (cliente o commessa nuovi no).
            if (!dati.sessione.value.esterno && trovati.none { it.nome.equals(testo, ignoreCase = true) }) {
                // Un cliente nuovo ha la tariffa libera: Elettrodinamica, l'unica fissa, c'è già.
                PulsanteBordo("Cliente nuovo «$testo»", {
                    if (inCima) prendiCliente(testo, "") { dopoClienteInCima("cliente") }
                    else prendiCliente(testo, "") { dopoCliente("cliente") }
                }, Modifier.fillMaxWidth(), icona = Icone.piu, tratteggiato = true)
            }
        }
    } else if (stato.sceltaPrestazione && commesseAccese && stato.chiaveCommessa.isNotBlank()) {
        // 08/12/2026 (§10): "Cambia" torna al progetto (con i progetti accesi) o alla commessa.
        SceltaPrestazione(stato, prestazioniTutte(), onIndietro = {
            stato.sceltaPrestazione = false
            stato.sceltaProgetto = progettiAttivi
        }, onScelto = onScelto)
    } else if (stato.sceltaProgetto) {
        SceltaProgetto(stato, dati, ana, altri, lavori, onIndietro = { stato.sceltaProgetto = false }, onScelto = { dopoProgetto("progetto") })
    } else {
        if (inCima) {
            // Col cliente in cima al rapportino (§9) qui solo commessa e progetto; "Come il lavoro prima" resta, per loro.
            if (prima != null && prima.cliente.isNotBlank()) ComePrima(prima)
        } else Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
            Iniziali(stato.cliente, dimensione = 44.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stato.cliente, style = Testi.forteGrande, color = c.testo)
                Text(if (stato.idCliente.isBlank()) "Cliente nuovo · tariffa libera" else if (regole.tariffaFissa != null) "Tariffa fissa" else "Tariffa libera", style = Testi.secondario, color = c.tenue)
            }
            PulsanteTesto("Cambia", { stato.sceltaCommessa = false })
        }
        Etichetta("Commessa", Modifier.padding(top = 6.dp))
        stato.errori["cliente"]?.let { Text(it, style = Testi.secondario, color = c.rossoTesto) }
        val commesse = if (stato.idCliente.isBlank()) emptyList() else ana.commesseAperteDi(stato.idCliente)
        commesse.forEach { m ->
            SchedaScelta(nome = stato.cliente, titolo = m.descrizione, sotto = m.indirizzo, piccolo = m.id, compatta = true) {
                stato.commessa = m.descrizione; stato.idCommessa = m.id; stato.codiceProposto = ""
                stato.errori = stato.errori - "cliente"
                dopoCommessa("commessa")
            }
        }
        val esterno = dati.sessione.value.esterno
        // Per Elettrodinamica coi progetti accesi la commessa serve (il progetto sta sotto la commessa): "Senza commessa"
        // non c'e'. Per gli altri clienti c'e' di nuovo (06/11/2026).
        if (!esterno && !stato.progettoRichiesto) PulsanteBordo("Senza commessa", { stato.commessa = ""; stato.idCommessa = ""; stato.codiceProposto = ""; stato.togliProgetto(); stato.togliPrestazione(); onScelto("commessa") }, Modifier.fillMaxWidth())
        var nuova by remember { mutableStateOf("") }
        if (!esterno) CampoTesto(nuova, { nuova = it }, "Commessa nuova", segnaposto = "Come la chiami tu")
        if (nuova.isNotBlank() && !esterno) {
            // Il codice della commessa nuova si sa subito, anche senza rete.
            val codice = ana.prossimoCodiceCommessa(stato.data.year)
            PulsanteBordo("Usa «${nuova.trim()}» · $codice", {
                stato.commessa = nuova.trim(); stato.idCommessa = ""; stato.codiceProposto = codice
                stato.errori = stato.errori - "cliente"
                dopoCommessa("commessa")
            }, Modifier.fillMaxWidth(), icona = Icone.piu)
        }
    }

    // §9: un altro cliente per tutto il rapportino, con piu' di un lavoro, si conferma.
    daConfermare?.let { (testo, fai) ->
        FoglioConferma(
            titolo = "Cambio il cliente del rapportino?",
            testo = testo,
            azione = "Cambia il cliente",
            onConferma = { daConfermare = null; fai() },
            onAnnulla = { daConfermare = null },
        )
    }
}

/** La data del rapportino con "Cambia" (06/11/2026: e' del rapportino, vale per i suoi lavori da inviare). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RigaData(data: LocalDate, abilitato: Boolean, onCambia: (LocalDate) -> Unit) {
    val c = W.colori
    var aperto by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(16.dp)).background(c.foglio)
            .border(1.5.dp, c.bordoCampo, RoundedCornerShape(16.dp)).clickable(enabled = abilitato) { aperto = true }
            .padding(horizontal = 16.dp, vertical = 8.dp).bersaglio("data-rapportino"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icone.calendario, null, tint = c.testo, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(dataLungaIt(data), style = Testi.pulsanteSecondario, color = c.testo, modifier = Modifier.weight(1f))
        if (abilitato) Text("Cambia", style = Testi.pulsanteSecondario, color = c.collegamento)
    }
    if (aperto) {
        val s = rememberDatePickerState(initialSelectedDateMillis = data.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { aperto = false },
            confirmButton = {
                TextButton(onClick = {
                    s.selectedDateMillis?.let { onCambia(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                    aperto = false
                }) { Text("Ok", color = W.colori.testo) }
            },
            dismissButton = { TextButton(onClick = { aperto = false }) { Text("Annulla", color = W.colori.testo) } },
        ) { DatePicker(state = s) }
    }
}

/**
 * 04/12/2026 (rapportino-lavori.md §9, Manuel: "vorrei selezionare il cliente una sola volta, all'inizio"): il cliente
 * del rapportino, sotto la data e fatto come lei: le iniziali, il nome e [azione] ("Cambia", o "Lascia com'era" mentre se
 * ne sceglie un altro). Senza azione (un lavoro fatturato, chi legge soltanto) non si tocca.
 */
@Composable
internal fun RigaCliente(nome: String, azione: String?, onAzione: () -> Unit) {
    val c = W.colori
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(16.dp)).background(c.foglio)
            .border(1.5.dp, c.bordoCampo, RoundedCornerShape(16.dp)).clickable(enabled = azione != null, onClick = onAzione)
            .padding(horizontal = 16.dp, vertical = 8.dp).bersaglio("cliente-rapportino"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Iniziali(nome, dimensione = 32.dp)
        Spacer(Modifier.width(10.dp))
        Text(nome, style = Testi.pulsanteSecondario, color = c.testo, modifier = Modifier.weight(1f))
        if (azione != null) Text(azione, style = Testi.pulsanteSecondario, color = c.collegamento, modifier = Modifier.padding(start = 10.dp))
    }
}

/** Una scheda da toccare per scegliere: cliente e commessa in un colpo solo. */
@Composable
private fun SchedaScelta(
    nome: String,
    titolo: String,
    sotto: String,
    piccolo: String,
    modifier: Modifier = Modifier,
    compatta: Boolean = false,
    /** Al posto delle iniziali (i progetti: tutti dello stesso cliente). */
    icona: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onClick: () -> Unit,
) {
    val c = W.colori
    Row(
        modifier.fillMaxWidth().heightIn(min = if (compatta) 64.dp else 84.dp).clip(RoundedCornerShape(20.dp)).background(c.scheda)
            .border(1.dp, c.bordoScheda, RoundedCornerShape(20.dp)).clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icona != null) Box(Modifier.size(40.dp).clip(RoundedCornerShape(20.dp)).background(c.superficie2), contentAlignment = Alignment.Center) {
            Icon(icona, null, tint = c.testo, modifier = Modifier.size(20.dp))
        } else Iniziali(nome, dimensione = if (compatta) 40.dp else 48.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            // I testi vanno a capo (06/11/2026: niente puntini sulle righe), anche la commessa.
            Text(titolo, style = Testi.forteGrande, color = c.testo)
            if (sotto.isNotBlank()) Text(sotto, style = Testi.secondarioGrande.copy(fontWeight = FontWeight.Medium), color = c.testo2)
            if (piccolo.isNotBlank()) Text(piccolo, style = Testi.piccolo, color = c.tenue)
        }
        Icon(Icone.freccia, null, tint = c.tenue, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun RiquadroFoto(file: File?, onApri: (() -> Unit)?, onTogli: () -> Unit) {
    val c = W.colori
    Box(
        Modifier.size(84.dp).clip(RoundedCornerShape(14.dp)).background(c.superficie2)
            .border(1.dp, c.bordoScheda, RoundedCornerShape(14.dp))
            .let { if (onApri != null) it.clickable(onClick = onApri) else it },
        contentAlignment = Alignment.Center,
    ) {
        val bitmap = file?.let { f ->
            produceState<Bitmap?>(null, f.path) { value = withContext(Dispatchers.IO) { if (f.exists()) Immagini.miniatura(f, 360) else null } }.value
        }
        if (bitmap != null) Image(bitmap.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Icon(Icone.scontrino, null, tint = c.tenue, modifier = Modifier.size(28.dp))
        Box(
            Modifier.align(Alignment.TopEnd).padding(4.dp).size(28.dp).clip(CircleShape).background(c.testo.copy(alpha = 0.7f))
                .clickable(onClick = onTogli).semantics { contentDescription = "Togli lo scontrino" },
            contentAlignment = Alignment.Center,
        ) { Icon(Icone.chiudi, null, tint = c.foglio, modifier = Modifier.size(14.dp)) }
    }
}

// ============================================================================ Riepilogo

@Composable
private fun ColumnScope.PassoRiepilogo(
    stato: ModuloStato,
    vista: Vista?,
    conto: eu.stgm.wisper.rapportino.Conto,
    regole: eu.stgm.wisper.rapportino.Regole,
    dati: Dati,
    onCambia: (Int) -> Unit = {},
    /** Chi vede i rapportini solo in lettura: niente "Cambia". */
    solaLettura: Boolean = false,
    /** Commesse spenta: sotto il cliente non si scrive "Senza commessa" (una commessa gia' messa resta). */
    commesseAccese: Boolean = true,
) {
    val c = W.colori
    val ctx = LocalContext.current
    val bloccato = stato.base.bloccato || solaLettura
    val r = stato.rapportino()

    // La testa (Lavoro N, lo stato, il ticket, l'errore del server) e' della pagina: qui le righe e il conto.
    Scheda(verticale = 4.dp, spazio = 0.dp) {
        // La commessa col suo codice (26ST047), non con la descrizione: come la conosce lo studio.
        RigaRiepilogo(r.cliente.ifBlank { "Manca il cliente" }, r.idCommessa.ifBlank { r.codiceProposto }.ifBlank { r.commessa }.ifBlank { if (commesseAccese) "Senza commessa" else "Cliente" }, bloccato) { onCambia(1) }
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.riga))
        // I progetti (progetti.md §4.6-7): la riga Progetto, "ED-003 · Quadro QE1" e a chi e' intestato.
        // Dal 06/11/2026 obbligatorio solo per Elettrodinamica: per gli altri "Nessun progetto", e senza commessa niente riga.
        val conCommessa = r.idCommessa.isNotBlank() || r.codiceProposto.isNotBlank()
        if (r.conProgetto || (stato.progettiAttivi && (stato.progettoRichiesto || conCommessa))) {
            RigaRiepilogo(
                r.etichettaProgetto.ifBlank { if (stato.progettoRichiesto) "Manca il progetto" else "Senza progetto" },
                r.progettoIntestatoA.takeIf { it.isNotBlank() }?.let { "Intestato a $it" } ?: "Progetto",
                bloccato || !stato.progettiAttivi,
            ) { onCambia(if (conCommessa || stato.progettoRichiesto) PASSO_PROGETTO else 1) }
            Box(Modifier.fillMaxWidth().height(1.dp).background(c.riga))
        }
        // 08/12/2026 (§10): la prestazione del lavoro, se ce l'ha.
        if (r.conPrestazione) {
            RigaRiepilogo(r.nomePrestazione, "Prestazione", true) { onCambia(1) }
            Box(Modifier.fillMaxWidth().height(1.dp).background(c.riga))
        }
        RigaRiepilogo(
            listOf("${Numeri.ore(r.oreLavoro)} di lavoro", r.oreViaggio.takeIf { it > 0 }?.let { "${Numeri.ore(it)} di viaggio" },
                r.oreExtra.takeIf { it > 0 }?.let { "${Numeri.ore(it)} extra" }).filterNotNull().joinToString(" · "),
            "${Numeri.scrivi(r.km)} km", bloccato,
        ) { onCambia(2) }
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.riga))
        val scontrini = stato.base.foto.size + (vista?.fotoInAttesa?.size ?: 0) + stato.fotoNuove.size
        RigaRiepilogo(
            r.descrizione.ifBlank { "Manca il lavoro svolto" },
            when {
                r.spese > 0 || (scontrini > 0 && r.righe == null) -> "Spese ${Numeri.euro(r.spese)}" + (if (scontrini > 0) " · $scontrini " + (if (scontrini == 1) "scontrino" else "scontrini") else "")
                // 03/12/2026: con le righe le spese sono righe; qui restano gli scontrini.
                scontrini > 0 -> "$scontrini " + if (scontrini == 1) "scontrino" else "scontrini"
                r.righe != null -> "Lavoro svolto"
                else -> "Nessuna spesa"
            },
            bloccato,
        ) { onCambia(3) }
        if (r.luogo.isNotBlank()) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(c.riga))
            Text("Luogo · ${r.luogo}", style = Testi.secondario.copy(fontWeight = FontWeight.Medium), color = c.tenue, modifier = Modifier.padding(vertical = 12.dp))
        }
        // Fase 6 (§3.9): la riga Strumenti coi nomi e lo stato; Cambia riporta al passo 3.
        val strumenti = r.strumenti.orEmpty()
        if (strumenti.isNotEmpty()) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(c.riga))
            RigaRiepilogo(
                "Strumenti: " + strumenti.joinToString(", ") { it.riga },
                if (strumenti.any { it.statoAllora == eu.stgm.wisper.rapportino.ContiMezzi.SCADUTA }) "Uno strumento ha la taratura scaduta" else "Strumenti usati",
                bloccato,
            ) { onCambia(3) }
        }
    }

    // 1.8.0: le righe del lavoro, in lettura; prima della 1.8.0 le indennità (si cambiano solo da Da inviare).
    if (r.righe != null) RigheInLettura(r.righe.filter { it.conQuantita }, LocalPermessi.current.costi)
    else RigheIndennita(r.indennita.orEmpty(), LocalPermessi.current.costi, onApri = null, onTogli = null)

    if (LocalPermessi.current.costi) Scheda(verticale = 16.dp, spazio = 8.dp) {
        if (r.righe != null) RigheDelConto(r, conto)
        else {
            val orePagate = r.oreLavoro + r.oreExtra + if (conto.pagaViaggio || regole.pagaViaggio) r.oreViaggio else 0.0
            RigaConto("Ore · ${Numeri.ore(orePagate)} × ${Numeri.scrivi(conto.tariffa)} €", Numeri.euro(conto.compensoOre))
            RigaConto("Km · ${Numeri.scrivi(r.km)} × ${Numeri.scrivi(conto.euroKm)} €", Numeri.euro(conto.rimborsoKm))
            RigaConto("Spese", Numeri.euro(r.spese))
            if (!r.indennita.isNullOrEmpty() || conto.indennita > 0) RigaConto("Indennità", Numeri.euro(conto.indennita))
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.bordoScheda))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Text("Totale", style = Testi.forteGrande, color = c.testo, modifier = Modifier.weight(1f))
            EuroAnimati(conto.totale, Testi.totale)
        }
    }

    // Fase 7 (§12.6): Da firmare nel portale o Nel portale; "Firmato nel portale da …".
    if (!stato.nuovo) BloccoPortaleRapportino(dati, stato.base)
    // 06/11/2026: niente piu' firma del cliente nei rapportini. Le foto di un lavoro che non si cambia si guardano qui.
    if (bloccato) {
        if (stato.base.foto.isNotEmpty() || stato.fotoNuove.isNotEmpty()) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                stato.base.foto.forEach { f -> RiquadroFoto(Immagini.fotoLocale(ctx, f.id), { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(f.url))) }, {}) }
                stato.fotoNuove.forEach { f -> RiquadroFoto(f, null, {}) }
            }
        }
    }

    // Non va sul PDF del cliente: si vede solo qui.
    if (r.noteInterne.isNotBlank()) {
        Scheda {
            Etichetta("Nota per te")
            Text(r.noteInterne, style = Testi.testo, color = c.testo)
        }
    }
}

/** Un'immagine scaricata (la firma, il foglio firmato) ridotta al lato dato: una scansione intera pesa troppo. */
private fun immagineRidotta(byte: ByteArray, lato: Int): Bitmap? {
    val misure = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(byte, 0, byte.size, misure)
    var passo = 1
    while (maxOf(misure.outWidth, misure.outHeight) / (passo * 2) >= lato) passo *= 2
    return BitmapFactory.decodeByteArray(byte, 0, byte.size, BitmapFactory.Options().apply { inSampleSize = passo })
}

@Composable
private fun RigaRiepilogo(titolo: String, sotto: String, bloccato: Boolean, modifier: Modifier = Modifier, onCambia: () -> Unit) {
    val c = W.colori
    Row(modifier.fillMaxWidth().heightIn(min = 60.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(titolo, style = Testi.forte, color = c.testo)
            Text(sotto, style = Testi.secondario.copy(fontWeight = FontWeight.Medium), color = c.tenue)
        }
        if (!bloccato) PulsanteTesto("Cambia", onCambia)
    }
}

/** "Cambia" sulla riga del progetto del riepilogo: non e' un passo, e' la scelta del progetto dentro il passo 1. */
private const val PASSO_PROGETTO = 11

/**
 * Il campo Progetto del rapportino (progetti.md §4.6): i progetti aperti della commessa scelta (anche quelli nati sul
 * telefono e ancora in coda) e, per chi puo' crearli, **Nuovo progetto** dentro il rapportino stesso: codice gia'
 * proposto (cambiabile), intestato a, descrizione. Il progetto nuovo parte col rapportino, anche senza rete.
 *
 * 04/12/2026 (rapportino-lavori.md §9): con la barra vuota si vedono solo l'ultimo progetto della commessa e quello gia'
 * scelto ([RegoleProgetti.inVista]); gli altri si trovano scrivendo nella barra.
 *
 * @param lavori i lavori che il telefono conosce (anche quelli di questo rapportino non ancora salvati): dicono qual e'
 *        l'ultimo progetto usato.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ColumnScope.SceltaProgetto(
    stato: ModuloStato,
    dati: Dati,
    ana: eu.stgm.wisper.rapportino.Anagrafiche,
    altri: List<eu.stgm.wisper.rapportino.Rapportino>,
    lavori: List<eu.stgm.wisper.rapportino.Rapportino>,
    onIndietro: () -> Unit,
    onScelto: () -> Unit,
) {
    val c = W.colori
    val commessa = stato.idCommessa.ifBlank { stato.codiceProposto }
    val aperti = RegoleProgetti.apertiDi(ana, altri, commessa)
    // Il progetto gia' scelto nel lavoro, anche se nel frattempo e' stato chiuso: resta in vista (in fondo).
    val tutti = RegoleProgetti.tutti(ana, altri)
    val idScelto = stato.idProgetto.ifBlank { stato.progettoNuovo?.idLocale.orEmpty() }
    val sceltoChiuso = tutti.firstOrNull { !it.aperto && idScelto.isNotBlank() && RegoleProgetti.chiave(it) == idScelto && it.idCommessa.equals(commessa, ignoreCase = true) }
    val elenco = aperti + listOfNotNull(sceltoChiuso)
    val puoCrearlo = LocalPermessi.current.modifica(eu.stgm.wisper.rapportino.Moduli.PROGETTI)
    val idCliente = stato.idCliente.ifBlank { ana.commessa(commessa)?.idCliente.orEmpty() }

    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
        Iniziali(stato.cliente, dimensione = 44.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            // 07/11/2026: a capo, niente puntini (a 360 dp la commessa si tagliava).
            Text(stato.cliente, style = Testi.forteGrande, color = c.testo)
            Text(listOf(commessa, stato.commessa).filter { it.isNotBlank() }.joinToString(" · "), style = Testi.secondario, color = c.tenue)
        }
        PulsanteTesto("Cambia", onIndietro)
    }
    // Sul telefono la barra sta sotto l'elenco: mentre si scrive l'elenco si accorcia e il progetto trovato finirebbe
    // sopra, fuori dalla vista. La pagina scorre quel tanto che serve per tenere insieme i progetti trovati e la barra
    // (quanti ne stanno sopra la tastiera).
    val richiesta = remember { BringIntoViewRequester() }
    val misure = remember { FloatArray(3) } // dove comincia "Progetto", dove comincia la barra, quanto e' alta
    var scritto by remember(commessa) { mutableStateOf(0) }
    val densita = LocalDensity.current
    val tastiera = WindowInsets.ime
    val finestra = LocalView.current
    LaunchedEffect(scritto) {
        if (scritto > 0) {
            delay(120)
            val libero = finestra.rootView.height - tastiera.getBottom(densita) - with(densita) { 150.dp.toPx() } - misure[2]
            val sopra = (misure[1] - misure[0]).coerceIn(0f, libero.coerceAtLeast(0f))
            richiesta.bringIntoView(Rect(0f, -sopra, 1f, misure[2]))
        }
    }
    Etichetta("Progetto", Modifier.padding(top = 6.dp).onGloballyPositioned { misure[0] = it.positionInRoot().y })
    stato.errori["progetto"]?.let { Text(it, style = Testi.secondario, color = c.rossoTesto) }
    // 21/11/2026 (Andrea: "deve essere come quella delle commesse: prima i vari progetti, poi la barra di ricerca, e sotto
    // il tasto per creare un nuovo progetto, e [...] il tasto per farlo senza progetto nella stessa posizione di quello
    // per le commesse"): i progetti, "Senza progetto" (dov'e' "Senza commessa"), la barra che cerca fra i progetti della
    // commessa e sotto "Nuovo progetto".
    var cerca by remember(commessa) { mutableStateOf("") }
    // 04/12/2026 (Manuel: "Nella schermata iniziale mostrerei solo l'ultimo progetto, così la lista non occupa tutta la
    // schermata. Per trovare gli altri uso la ricerca testuale"): barra vuota = l'ultimo e quello scelto; scrivendo, tutti
    // quelli che c'entrano. Nell'ordine di sempre.
    val inVista = remember(tutti, commessa, idScelto, cerca, lavori) {
        RegoleProgetti.inVista(tutti, commessa, idScelto, cerca, lavori).map(RegoleProgetti::chiave).toSet()
    }
    val trovati = elenco.filter { RegoleProgetti.chiave(it) in inVista }
    trovati.forEach { p ->
        val i = elenco.indexOf(p)
        SchedaScelta(
            nome = p.codice, titolo = p.etichetta,
            sotto = p.intestatoA.takeIf { it.isNotBlank() }?.let { "Intestato a $it" } ?: "",
            piccolo = if (p.inAttesa) "Nuovo, parte col rapportino" else if (!p.aperto) "Chiuso" else "", compatta = true, icona = Icone.progetti,
            modifier = Modifier.bersaglio("progetto-$i"),
        ) {
            stato.scegliProgetto(p)
            onScelto()
        }
    }
    if (aperti.isEmpty() && !puoCrearlo && stato.progettoRichiesto) {
        Text("Questa commessa non ha progetti aperti. Chiedi all'ufficio di aprirne uno.", style = Testi.testo, color = c.testo2)
    }
    if (elenco.isNotEmpty() && trovati.isEmpty()) Text("Nessun progetto con questo testo.", style = Testi.testo, color = c.testo2)
    // Per i clienti che non lo vogliono (06/11/2026) il progetto si puo' lasciare.
    if (!stato.progettoRichiesto) {
        PulsanteBordo("Senza progetto", { stato.togliProgetto(); onScelto() }, Modifier.fillMaxWidth().bersaglio("progetto-nessuno"))
    }
    if (aperti.isNotEmpty() || puoCrearlo) {
        CampoTesto(
            cerca, { cerca = it; scritto++ }, "Cerca un progetto", segnaposto = "Codice, descrizione o intestatario", iconaInizio = Icone.cerca,
            modifier = Modifier.bersaglio("progetto-cerca").bringIntoViewRequester(richiesta)
                .onGloballyPositioned { misure[1] = it.positionInRoot().y; misure[2] = it.size.height.toFloat() },
        )
    }
    // Quello che si e' scritto nella barra senza trovare niente e' la descrizione del progetto nuovo (come il nome scritto
    // per la commessa nuova).
    if (puoCrearlo) NuovoProgettoNelRapportino(stato, dati, ana, altri, commessa, idCliente, descrizioneDaBarra = cerca.trim().takeIf { it.isNotEmpty() && trovati.isEmpty() }.orEmpty(), onScelto = onScelto)
}

@Composable
private fun NuovoProgettoNelRapportino(
    stato: ModuloStato,
    dati: Dati,
    ana: eu.stgm.wisper.rapportino.Anagrafiche,
    altri: List<eu.stgm.wisper.rapportino.Rapportino>,
    commessa: String,
    idCliente: String,
    /** Quello che si e' cercato senza trovarlo: all'apertura e' gia' nella Descrizione. */
    descrizioneDaBarra: String = "",
    onScelto: () -> Unit,
) {
    var aperto by remember(commessa) { mutableStateOf(false) }
    // Il codice proposto, come lo proporrebbe il server: la stessa regola, anche senza rete.
    val propostoQui = remember(commessa, ana.progetti, altri.size) {
        RegoleProgetti.codiceProposto(ana, altri, commessa, idCliente, stato.data)
    }
    // Con la rete lo si chiede anche al server (vede tutti i progetti, anche per una commessa che nasce col rapportino).
    var propostoServer by remember(commessa) { mutableStateOf<String?>(null) }
    val proposto = propostoServer?.takeIf { it.isNotBlank() } ?: propostoQui
    var codice by remember(commessa) { mutableStateOf(proposto) }
    LaunchedEffect(aperto, commessa) {
        if (!aperto || propostoServer != null) return@LaunchedEffect
        val prima = codice
        dati.progetti.codice(commessa, idCliente).onSuccess { p ->
            propostoServer = p.codice
            // Si scrive nel campo solo se non lo si e' gia' cambiato a mano.
            if (p.codice.isNotBlank() && (prima.isBlank() || prima == propostoQui) && codice == prima) codice = p.codice
        }
    }
    var intestatoA by remember(commessa) { mutableStateOf("") }
    // 12/11/2026 (km.md): dove si lavora; lo stesso Intestato a di un altro progetto lo riempie da solo (finché non lo si cambia).
    var dove by remember(commessa) { mutableStateOf("") }
    var doveAuto by remember(commessa) { mutableStateOf("") }
    var descrizione by remember(commessa) { mutableStateOf("") }
    var errori by remember(commessa) { mutableStateOf(emptyMap<String, String>()) }

    if (!aperto) {
        PulsanteBordo("Nuovo progetto", { aperto = true; codice = proposto; if (descrizione.isBlank()) descrizione = descrizioneDaBarra }, Modifier.fillMaxWidth().bersaglio("progetto-nuovo"), icona = Icone.piu, tratteggiato = true)
        return
    }
    Scheda {
        Text("Nuovo progetto", style = Testi.titoloScheda, color = W.colori.testo)
        CampoTesto(codice, { codice = it; errori = errori - "codice" }, "Codice", segnaposto = "Per esempio ED-001", errore = errori["codice"])
        CampoTesto(intestatoA, {
            intestatoA = it
            if (dove.isBlank() || dove == doveAuto) Km.doveDiIntestato(ana.progetti, it).let { d -> if (d.isNotBlank() || doveAuto.isNotBlank()) { dove = d; doveAuto = d } }
        }, "Intestato a", segnaposto = "Facoltativo")
        CampoTesto(dove, { dove = it }, "Dove", segnaposto = "Via, numero e comune")
        CampoTesto(descrizione, { descrizione = it; errori = errori - "descrizione" }, "Descrizione", segnaposto = "Per esempio Quadro QE1", errore = errori["descrizione"])
        PulsanteBordo("Usa questo progetto", {
            val e = mutableMapOf<String, String>()
            val cod = codice.trim()
            // Finche' Wisper non ha imparato la regola (meno di due codici) il codice si scrive a mano: senza, il server
            // rifiuterebbe il rapportino solo al salvataggio.
            if (cod.isBlank()) e["codice"] = "Scrivi il codice del progetto: dopo i primi due Wisper lo propone da solo"
            else if (RegoleProgetti.codiceGiaPreso(ana, altri, cod, idCliente) != null) e["codice"] = "Il codice $cod è già di un altro progetto di questo cliente"
            if (descrizione.isBlank()) e["descrizione"] = "Scrivi la descrizione del progetto"
            errori = e
            if (e.isEmpty()) {
                stato.nuovoProgetto(ProgettoNuovo(ProgettoNuovo.nuovoIdLocale(), cod, proposto.isNotBlank() && cod.equals(proposto, ignoreCase = true), intestatoA.trim(), descrizione.trim(), dove.trim()))
                onScelto()
            }
        }, Modifier.fillMaxWidth(), icona = Icone.spunta)
        PulsanteTesto("Annulla", { aperto = false; errori = emptyMap() }, Modifier.fillMaxWidth(), colore = W.colori.testo)
    }
}

/**
 * 08/12/2026 (rapportino-lavori.md §10, Andrea: "nei rapportini sotto ai progetti bisogna aggiungere con lo stesso stile
 * e modo di interagire la possibilità di scegliere la prestazione a cui si riferisce il rapportino, con la possibilità
 * anche di crearne una nuova sul momento (come con commesse e progetti)"): la scelta della prestazione, fatta come
 * quella del progetto. Le prestazioni della commessa (tutte, anche quelle fatte, nel loro ordine, e quelle nate negli
 * altri lavori e ancora in coda), "Senza prestazione" dov'e' "Senza progetto", la barra che cerca nel nome e nella
 * descrizione ([RegoleProgetti.prestazioniInVista]: quella scelta resta in vista) e sotto, per chi puo' cambiare le
 * commesse, **Nuova prestazione**: parte col rapportino, anche senza rete (`prestazioneNuova`).
 *
 * @param tutte le prestazioni che il lavoro puo' scegliere ([RegoleProgetti.tuttePrestazioni]).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ColumnScope.SceltaPrestazione(
    stato: ModuloStato,
    tutte: List<Prestazione>,
    onIndietro: () -> Unit,
    onScelto: (String) -> Unit,
) {
    val c = W.colori
    val commessa = stato.chiaveCommessa
    val elenco = RegoleProgetti.prestazioniDellaCommessa(tutte, commessa)
    val idScelta = if (stato.conPrestazione) stato.idPrestazione.ifBlank { stato.prestazioneNuova?.idLocale.orEmpty() } else ""
    val puoCrearla = LocalPermessi.current.modifica(eu.stgm.wisper.rapportino.Moduli.COMMESSE)
    var foglio by remember(commessa) { mutableStateOf(false) }

    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
        Iniziali(stato.cliente, dimensione = 44.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(stato.cliente, style = Testi.forteGrande, color = c.testo)
            Text(listOf(commessa, stato.commessa).filter { it.isNotBlank() }.joinToString(" · "), style = Testi.secondario, color = c.tenue)
            val progetto = Progetto.etichetta(stato.progetto, stato.progettoDescrizione)
            if (progetto.isNotBlank()) Text(progetto, style = Testi.secondario, color = c.tenue)
        }
        PulsanteTesto("Cambia", onIndietro)
    }
    // Come per i progetti: la barra sta sotto l'elenco, e mentre si scrive la pagina scorre quel tanto che serve per
    // tenere insieme le prestazioni trovate e la barra (quante ne stanno sopra la tastiera).
    val richiesta = remember { BringIntoViewRequester() }
    val misure = remember { FloatArray(3) } // dove comincia "Prestazione", dove comincia la barra, quanto e' alta
    var scritto by remember(commessa) { mutableStateOf(0) }
    val densita = LocalDensity.current
    val tastiera = WindowInsets.ime
    val finestra = LocalView.current
    LaunchedEffect(scritto) {
        if (scritto > 0) {
            delay(120)
            val libero = finestra.rootView.height - tastiera.getBottom(densita) - with(densita) { 150.dp.toPx() } - misure[2]
            val sopra = (misure[1] - misure[0]).coerceIn(0f, libero.coerceAtLeast(0f))
            richiesta.bringIntoView(Rect(0f, -sopra, 1f, misure[2]))
        }
    }
    Etichetta("Prestazione", Modifier.padding(top = 6.dp).onGloballyPositioned { misure[0] = it.positionInRoot().y })
    var cerca by remember(commessa) { mutableStateOf("") }
    val trovate = RegoleProgetti.prestazioniInVista(tutte, commessa, idScelta, cerca)
    trovate.forEach { p ->
        val i = elenco.indexOf(p)
        SchedaScelta(
            nome = p.nome, titolo = p.nome, sotto = p.descrizione,
            piccolo = when {
                p.inAttesa -> "Nuova, parte col rapportino"
                p.fatta -> "Fatta"
                else -> ""
            },
            compatta = true, icona = Icone.lista,
            // Nella visita guidata la pagina scorre fino alla prestazione del passo.
            modifier = Modifier.bersaglio("prestazione-$i").portaInVista("prestazione-$i"),
        ) {
            stato.scegliPrestazione(p)
            onScelto("prestazione-$i")
        }
    }
    if (elenco.isNotEmpty() && trovate.isEmpty()) Text("Nessuna prestazione con questo testo.", style = Testi.testo, color = c.testo2)
    PulsanteBordo("Senza prestazione", { stato.togliPrestazione(); onScelto("prestazione-nessuna") }, Modifier.fillMaxWidth().bersaglio("prestazione-nessuna"))
    if (elenco.isNotEmpty() || puoCrearla) {
        CampoTesto(
            cerca, { cerca = it; scritto++ }, "Cerca una prestazione", segnaposto = "Nome o descrizione", iconaInizio = Icone.cerca,
            modifier = Modifier.bersaglio("prestazione-cerca").bringIntoViewRequester(richiesta)
                .onGloballyPositioned { misure[1] = it.positionInRoot().y; misure[2] = it.size.height.toFloat() },
        )
    }
    if (puoCrearla) {
        PulsanteBordo("Nuova prestazione", { foglio = true }, Modifier.fillMaxWidth().bersaglio("prestazione-nuova"), icona = Icone.piu, tratteggiato = true)
    }
    if (foglio) {
        // Quello che si e' scritto nella barra senza trovare niente e' il nome della prestazione nuova.
        FoglioNuovaPrestazione(
            nomeIniziale = RegoleProgetti.nomeNuovaPrestazione(tutte, commessa, cerca),
            onAggiungi = { nome, descrizione ->
                // Una con lo stesso nome nella commessa c'e' gia': si sceglie quella (il server farebbe lo stesso).
                val uguale = elenco.firstOrNull { eu.stgm.wisper.rapportino.Anagrafiche.normalizza(it.nome) == eu.stgm.wisper.rapportino.Anagrafiche.normalizza(nome) }
                if (uguale != null) stato.scegliPrestazione(uguale)
                else stato.nuovaPrestazione(PrestazioneNuova(PrestazioneNuova.nuovoIdLocale(), nome, descrizione))
                foglio = false
                onScelto("prestazione-nuova")
            },
            onAnnulla = { foglio = false },
        )
    }
}

/** Il foglio "Nuova prestazione" del rapportino: nome (obbligatorio) e descrizione, Annulla e un solo giallo, Aggiungi. */
@Composable
private fun FoglioNuovaPrestazione(nomeIniziale: String, onAggiungi: (String, String) -> Unit, onAnnulla: () -> Unit) {
    val c = W.colori
    var nome by remember { mutableStateOf(nomeIniziale) }
    var descrizione by remember { mutableStateOf("") }
    var errore by remember { mutableStateOf<String?>(null) }
    FoglioDalBasso(onAnnulla) {
        Text("Nuova prestazione", style = Testi.titoloScheda, color = c.testo)
        CampoTesto(nome, { nome = it; errore = null }, "Nome", Modifier.fillMaxWidth().bersaglio("prestazione-nome"), segnaposto = "Per esempio Collaudo", errore = errore)
        CampoTesto(descrizione, { descrizione = it }, "Descrizione", Modifier.fillMaxWidth(), segnaposto = "Facoltativa", righe = 2)
        PulsantePrincipale("Aggiungi", {
            val n = nome.trim().replace(Regex("\\s+"), " ")
            if (n.isBlank()) errore = "Scrivi come si chiama la prestazione"
            else onAggiungi(n, descrizione.trim())
        }, Modifier.bersaglio("prestazione-aggiungi"), icona = Icone.spunta, altezza = 56.dp)
        PulsanteTesto("Annulla", onAnnulla, Modifier.fillMaxWidth(), colore = c.testo)
    }
}
