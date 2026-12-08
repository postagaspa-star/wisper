package eu.stgm.wisper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.stgm.wisper.Dati
import eu.stgm.wisper.rapportino.AvvisoParcella
import eu.stgm.wisper.rapportino.Calcolo
import eu.stgm.wisper.rapportino.Giornate
import eu.stgm.wisper.rapportino.ModelliDocumenti
import eu.stgm.wisper.rapportino.Moduli
import eu.stgm.wisper.rapportino.Numeri
import eu.stgm.wisper.rapportino.Stampa
import eu.stgm.wisper.rapportino.Stato
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Un rapportino aperto (1.10.0, docs/gestionale/vendite.md §4.1, Andrea: "dentro al rapportino bisogna poter Inviare,
 * Modificare tramite una matitina, il PDF, Segnare da Inviare, Avviso di Parcella, e poi basta"): il giorno, il numero, i
 * suoi lavori e il totale; il giallo **Invia** (la pagina d'invio di sempre, anche con clienti diversi), **Modifica** con
 * la matita (l'editor, dove in fondo c'è Elimina), **PDF**, **Segna da inviare** (gli inviati) e **Avviso di parcella**
 * (una parcella pro-forma per cliente). Niente menu ⋯.
 *
 * @param idLocale un lavoro del rapportino; con [lavoro] Modifica apre proprio quello.
 */
@Composable
fun SchermataRapportinoAperto(dati: Dati, nav: Navigatore, idLocale: String, lavoro: Boolean) {
    val c = W.colori
    val ctx = LocalContext.current
    val avvisi = LocalAvvisi.current
    val perm = LocalPermessi.current
    val scope = rememberCoroutineScope()
    val costi = perm.costi
    val scrive = perm.modifica(Moduli.RAPPORTINI)
    val sessione by dati.sessione.collectAsStateWithLifecycle()
    val fattura = perm.modifica(Moduli.FATTURAZIONE) && costi && Moduli.FATTURAZIONE !in sessione.interfaccia.funzioniSpente
    val viste by dati.viste.collectAsStateWithLifecycle()
    val storico by dati.storico.collectAsStateWithLifecycle()
    val ana by dati.anagrafiche.collectAsStateWithLifecycle()
    val perId = remember(viste, storico) { storico.associateBy { it.rapportino.idLocale } + viste.associateBy { it.rapportino.idLocale } }
    val r = perId[idLocale]?.rapportino
    val gruppo = remember(perId, r) {
        r?.let { x ->
            val chiave = Giornate.chiaveDi(x)
            Giornate.raggruppa(perId.values.filter { Giornate.chiaveDi(it.rapportino) == chiave && it.rapportino.stato != Stato.ANNULLATO }) { it.rapportino }.firstOrNull()
        }
    }
    var chiediDaInviare by remember { mutableStateOf(false) }
    // Eliminato (dall'editor) o sparito: si torna all'elenco.
    if (gruppo == null) {
        LaunchedEffect(Unit) { nav.indietro() }
        return
    }
    val voci = gruppo.voci
    val lavori = voci.map { it.rapportino }
    val ids = lavori.map { it.idLocale }
    val conti = voci.map { v -> v.conto ?: Calcolo.calcola(v.rapportino, ana.regoleDi(ana.cliente(v.rapportino.idCliente, v.rapportino.cliente), ana.commessa(v.rapportino.idCommessa))) }
    val inviati = lavori.filter { it.stato == Stato.INVIATO }
    val fatturabili = lavori.filter { AvvisoParcella.fatturabile(it) }
    val giorno = gruppo.data.format(DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.ITALY)).replaceFirstChar { it.uppercase() }
    val modello = ModelliDocumenti.invio(true, lavori.map { ModelliDocumenti.Lavoro(it.data.toString(), it.idCommessa) }, gruppo.data.toString())

    fun pdf() {
        avvisi.mostra("Preparo il PDF…")
        scope.launch {
            runCatching {
                val ds = withContext(Dispatchers.Default) { dati.perStampa(ids) }
                if (ds.rapportini.isEmpty()) throw Stampa.ErroreStampa("Non c'è niente da mettere nel PDF")
                val g = Giornate.perPdf(ds.rapportini)
                Stampa.rapportino(ctx, g, ds.anagrafiche, costi, false, Stampa.nomeInvio(g)) { dati.file(it) }
            }.onSuccess { f ->
                avvisi.chiudi()
                if (!Stampa.apri(ctx, f)) Stampa.condividi(ctx, f, "Rapportino " + gruppo.id.ifBlank { giorno })
            }.onFailure { avvisi.mostra(spiegaErrore2(it, "Il PDF non si è creato. Riprova.")) }
        }
    }

    Box(Modifier.fillMaxSize().background(c.fondo)) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(MarginePagina).padding(bottom = if (scrive) SpazioSottoBarra else 40.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Testata(onIndietro = { nav.indietro() })
            TitoloPagina("Rapportino", sopra = gruppo.id.takeIf { it.isNotBlank() }?.let { "N° $it" })
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(giorno, style = Testi.forteGrande, color = c.testo)
                RigaAPezzi(listOf(Giornate.lavori(lavori.size), Giornate.perClienti(Giornate.quantiClienti(lavori))), Testi.secondario, c.tenue)
                Text(Giornate.riassunto(lavori), style = Testi.secondario.copy(fontWeight = FontWeight.Medium), color = c.testo2)
            }
            // Le azioni (il giallo Invia sta in fondo): Modifica con la matita e il PDF, poi Segna da inviare e Avviso di parcella.
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // Una per riga: a metà larghezza "PDF" con "Mod. RAP-01" accanto diventava "P…" (provato sull'emulatore).
                if (scrive) PulsanteBordo("Modifica", { nav.modificaRapportino(idLocale, lavoro) }, Modifier.fillMaxWidth().bersaglio("modifica-rapportino"), icona = Icone.matita)
                PulsanteBordo("PDF", { pdf() }, Modifier.fillMaxWidth().bersaglio("pdf-rapportino"), icona = Icone.pdf, nota = ModelliDocumenti.sigla(modello))
                if (scrive && inviati.isNotEmpty()) PulsanteBordo(
                    if (inviati.size == lavori.size || inviati.size == 1) "Segna da inviare" else "Segna da inviare i ${inviati.size} inviati",
                    { chiediDaInviare = true }, Modifier.fillMaxWidth().bersaglio("segna-da-inviare"), icona = Icone.indietroStato,
                )
                if (fattura && fatturabili.isNotEmpty()) PulsanteBordo(
                    "Avviso di parcella", { avvisoDiParcella(dati, nav, avvisi, fatturabili) }, Modifier.fillMaxWidth().bersaglio("avviso-parcella"),
                    icona = Icone.fatturazione, nota = ModelliDocumenti.sigla("FAT-01"),
                )
            }
            voci.forEachIndexed { i, v ->
                SchedaLavoro(v.rapportino, v, conti[i], costi) { if (scrive) nav.modificaRapportino(v.rapportino.idLocale, true) }
            }
            if (costi) Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Totale del giorno · " + Numeri.ore(lavori.sumOf { it.oreTotali }), style = Testi.secondario.copy(fontWeight = FontWeight.Bold), color = c.tenue, modifier = Modifier.weight(1f))
                Text(Numeri.euro(conti.sumOf { it.totale }), style = Testi.titoloScheda, color = c.testo)
            }
        }
        if (scrive) FondoConPulsante(Modifier.align(Alignment.BottomCenter)) {
            PulsantePrincipale("Invia", { nav.vai("invio/scelti/" + ids.joinToString(",") { android.net.Uri.encode(it) }) }, Modifier.bersaglio("invia-rapportino"), icona = Icone.invia)
        }
    }

    if (chiediDaInviare) {
        FoglioConferma(
            titolo = if (inviati.size == 1) "Segnare da inviare il lavoro inviato?" else "Segnare da inviare ${inviati.size} lavori inviati?",
            testo = "Come se non fosse partito: si manda di nuovo quando vuoi.",
            azione = "Segna da inviare",
            onConferma = {
                chiediDaInviare = false
                avvisaCambio(avvisi, dati, dati.cambiaStato(inviati.map { it.idLocale }, Stato.BOZZA), if (inviati.size == 1) "Segnato da inviare" else "${inviati.size} lavori segnati da inviare")
            },
            onAnnulla = { chiediDaInviare = false },
        )
    }
}
