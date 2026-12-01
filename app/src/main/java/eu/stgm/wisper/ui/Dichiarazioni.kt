@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package eu.stgm.wisper.ui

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.stgm.wisper.Dati
import eu.stgm.wisper.rapportino.ColoreStato
import eu.stgm.wisper.rapportino.RegoleScadenze
import eu.stgm.wisper.rapportino.Segnale
import eu.stgm.wisper.rapportino.VoceDichiarazione
import kotlinx.coroutines.launch

/*
 * Le entrate richiamate a mano per la dichiarazione dei redditi (scadenziario.md, poi
 * fiscalita.md). Fino alla 1.6.0 qui c'erano le raccolte di Banche › Dichiarazioni: ora la
 * dichiarazione è una pagina per anno in Fiscalità (ui/FiscalitaDichiarazione.kt), dove le
 * spese e le tasse entrano da sole. Il contrassegno a mano resta per le entrate di Banche:
 * si vedono in "Altri redditi", con questa riga e queste note.
 */

/** Un'entrata richiamata: cos'è, i suoi documenti (o cosa manca, in rosso), l'importo; i tre puntini per le azioni. */
@Composable
internal fun RigaVoceRaccolta(v: VoceDichiarazione, onApri: () -> Unit, onMenu: (() -> Unit)?) {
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

/** Le note per il commercialista e "Da verificare" di un'entrata richiamata. */
@Composable
internal fun FoglioNoteVoce(dati: Dati, v: VoceDichiarazione, onChiudi: () -> Unit, onFatto: () -> Unit) {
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
            if (dati.esempio) { avvisi.mostra(SOLO_ESEMPIO); return@PulsantePrincipale }
            inCorso = true
            scope.launch {
                dati.fase4.scadenze.noteVoceRaccolta(v.id, note, verifica).onSuccess { avvisi.mostra("Salvato"); onFatto() }
                    .onFailure { errore = spiegaErrore2(it, "Non si è salvato: riprova") }
                inCorso = false
            }
        }, altezza = 56.dp, abilitato = !inCorso)
    }
}
