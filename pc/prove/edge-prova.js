'use strict';
// Edge senza finestra per le prove cliccate: la porta di DevTools e la chiusura.
//
// - La porta: WISPER_DEVTOOLS_PORTA se c'è (per tenere le prove in un giro di porte deciso, per esempio 8740-8759 quando
//   lavorano più persone sullo stesso computer), se no un numero a caso nel giro di sempre dello script.
// - La chiusura: Browser.close da DevTools chiude il browser intero; edge.kill() da solo chiudeva solo il primo processo
//   e lasciava vivi i figli (il 04/11/2026 c'erano 216 processi "wisper-edge-*").

const aspetta = ms => new Promise(r => setTimeout(r, ms));

function portaDevtools(da, quante) {
  const scelta = Number(process.env.WISPER_DEVTOOLS_PORTA);
  return scelta > 0 ? scelta : da + Math.floor(Math.random() * quante);
}

async function chiudiEdge(porta, edge) {
  try {
    const v = await fetch('http://127.0.0.1:' + porta + '/json/version').then(r => r.json()).catch(() => null);
    if (v && v.webSocketDebuggerUrl) {
      const b = new WebSocket(v.webSocketDebuggerUrl);
      await new Promise(ok => { b.onopen = ok; b.onerror = ok; setTimeout(ok, 2000); });
      try { b.send(JSON.stringify({ id: 1, method: 'Browser.close' })); } catch (e) { /* già chiuso */ }
      await aspetta(800);
      try { b.close(); } catch (e) { /* già chiuso */ }
    }
  } catch (e) { /* già chiuso */ }
  // Si aspetta che Edge sia uscito davvero (fino a 8 s): finché è vivo tiene i file del profilo e la cartella non si
  // toglie (il 07/11/2026 restavano profili da 10-40 MB in Temp).
  if (edge && edge.exitCode === null && edge.signalCode === null) {
    await new Promise(ok => { const t = setTimeout(ok, 8000); edge.once('exit', () => { clearTimeout(t); ok(); }); });
  }
  try { if (edge && edge.exitCode === null) edge.kill(); } catch (e) { /* già chiuso */ }
  await aspetta(400);
}

/** Toglie una cartella di prova (il profilo di Edge): riprova fino a 20 s se un file è ancora aperto (i processi figli di Edge escono dopo). */
async function togliCartella(dir) {
  const fs = require('node:fs');
  for (let i = 0; i < 40; i++) {
    try { fs.rmSync(dir, { recursive: true, force: true }); return true; } catch (e) { await aspetta(500); }
  }
  return false;
}

/**
 * 1.8.0 (invoice.md §1): nell'editor del rapportino le ore, la tariffa e i km sono righe del lavoro. Il JavaScript da far
 * girare nella pagina per scrivere un campo della riga di un genere ('ore', 'km', ...) del lavoro aperto (nella finestra
 * in cima). soloSeVuoto: non tocca un campo già scritto. Torna true, o il motivo per cui non ha potuto.
 */
function scriviInRiga(genere, campo, valore, soloSeVuoto) {
  return `(() => {
    const RR = window.WisperRegoleRighe;
    const f = [...document.querySelectorAll('.velo .finestra')].pop() || document;
    const tr = [...f.querySelectorAll('table.righe tbody tr')].find(t => RR.genereRiga({ unita: t.querySelector('select[data-campo=unita]').value, nome: t.querySelector('input[data-campo=nome]').value }) === ${JSON.stringify(genere)});
    if (!tr) return 'nessuna riga di ' + ${JSON.stringify(genere)};
    const i = tr.querySelector(${JSON.stringify('input[data-campo=' + campo + ']')});
    if (!i) return 'la riga non ha il campo ' + ${JSON.stringify(campo)};
    if (${soloSeVuoto ? 'true' : 'false'} && i.value) return true;
    i.value = ${JSON.stringify(String(valore))};
    i.dispatchEvent(new Event('input', { bubbles: true }));
    i.dispatchEvent(new Event('change', { bubbles: true }));
    return true;
  })()`;
}

/**
 * 06/12/2026 (docs/gestionale/menu.md): l'espressione che dà tutte le voci del menu laterale come le vede chi apre i
 * gruppi. Il menu della mappa ha i gruppi a tendina e le voci di un gruppo chiuso non sono nella pagina: si aprono uno
 * per uno (clic veri), poi si leggono i gruppi e le loro voci, in ordine. conNumeri: "Nome 3" col numerino.
 */
function menuIntero(conNumeri) {
  return "(async () => { const v = document.getElementById('voci'); for (let i = 0; i < 20; i++) { const g = v.querySelector('.voce.gruppo[aria-expanded=\"false\"]'); if (!g) break; g.click(); await new Promise(r => setTimeout(r, 30)); }"
    + " return [...v.querySelectorAll('.voce, .voce-sotto')].map(x => x.dataset.nome" + (conNumeri ? " + (x.querySelector('.num-v') ? ' ' + x.querySelector('.num-v').textContent : '')" : '') + '); })()';
}

module.exports = { portaDevtools, chiudiEdge, togliCartella, scriviInRiga, menuIntero };
