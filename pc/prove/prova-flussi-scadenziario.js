// Lo scadenziario di spese ed entrate coi documenti (docs/gestionale/scadenziario.md) fatto con l'interfaccia vera,
// cliccando come una persona, contro il server di prova: l'esempio dell'assicurazione dall'inizio alla fine, poi le
// correzioni del 30/11/2026 (l'elenco si apre sulle aperte, la ripetizione personalizzata, il soggetto nuovo, la voce
// collegata a una parcella, le proposte di Wisper). Dopo ogni passo si controlla col server che sia successo davvero.
// I documenti si allegano "dal telefono" (un'altra persona entrata dallo stesso server): la finestra di Windows per
// scegliere un file non si clicca. Edge senza finestra, profilo temporaneo (mai il browser di chi lavora).
//
//   node server/src/avvio.js --prova --porta 8461 --dati <cartella temporanea NUOVA>
//   node pc/prove/finto-ponte.js 8463 --server http://localhost:8461
//   node pc/prove/prova-flussi-scadenziario.js --porta 8463 --server http://localhost:8461 [--uscita <schermate>]
'use strict';

const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { spawn } = require('node:child_process');
const assert = require('node:assert/strict');
const { portaDevtools, chiudiEdge: chiudiEdgeCdp, togliCartella } = require('./edge-prova.js');

const C = require('../ui/conti.js');

const arg = process.argv.slice(2);
const opz = (n, d) => { const i = arg.indexOf(n); return i >= 0 ? arg[i + 1] : d; };
const PORTA = Number(opz('--porta', 8463));
const SERVER = opz('--server', 'http://localhost:8461');
const USCITA = opz('--uscita', '');
const EDGE = 'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe';
const BASE = 'http://localhost:' + PORTA;
const aspetta = ms => new Promise(r => setTimeout(r, ms));
const iso = d => d.getFullYear() + '-' + String(d.getMonth() + 1).padStart(2, '0') + '-' + String(d.getDate()).padStart(2, '0');
const fraGiorni = n => { const d = new Date(); d.setHours(12, 0, 0, 0); d.setDate(d.getDate() + n); return iso(d); };
const lunga = i => i.slice(8, 10) + '/' + i.slice(5, 7) + '/' + i.slice(0, 4);

/** Il telefono: un'altra persona entrata dallo stesso server, che carica un documento e lo allega a una voce. */
async function telefono() {
  const chiama = async (token, corpo) => (await fetch(SERVER + '/exec', { method: 'POST',
    headers: Object.assign({ 'Content-Type': 'text/plain;charset=utf-8' }, token ? { Authorization: 'Bearer ' + token } : {}), body: JSON.stringify(corpo) })).json();
  const r = await chiama(null, { azione: 'accedi', email: 'manuel@esempio.it', password: 'prova', disp: 'telefono-di-prova', dispNome: 'Telefono di prova', app: 'prove' });
  assert.equal(r.ok, true, 'il telefono entra: ' + JSON.stringify(r));
  return {
    async allega(idImpegno, ruolo, nome) {
      const q = new URLSearchParams({ nome, mime: 'application/pdf', per: 'impegno' }).toString();
      const c = await (await fetch(SERVER + '/carica?' + q, { method: 'POST', headers: { 'Content-Type': 'application/octet-stream', Authorization: 'Bearer ' + r.token },
        body: Buffer.from('%PDF-1.4\n% ' + nome + '\n1 0 obj<<>>endobj\ntrailer<<>>\n%%EOF\n') })).json();
      assert.equal(c.ok, true, 'il telefono carica: ' + JSON.stringify(c).slice(0, 300));
      const a = await chiama(r.token, { azione: 'allegaVoce', idImpegno, idFile: c.file.id, ruolo });
      assert.equal(a.ok, true, 'il telefono allega: ' + JSON.stringify(a).slice(0, 300));
    },
  };
}

async function main() {
  const profilo = fs.mkdtempSync(path.join(os.tmpdir(), 'wisper-edge-scad-'));
  const porta = portaDevtools(9860, 120);
  const edge = spawn(EDGE, ['--headless=new', '--disable-gpu', '--no-first-run', '--hide-scrollbars', '--user-data-dir=' + profilo, '--remote-debugging-port=' + porta, 'about:blank'], { stdio: 'ignore' });
  let ws = null;
  const errori = [];
  let passi = 0;
  try {
    let pagina = null;
    for (let i = 0; i < 50 && !pagina; i++) {
      await aspetta(200);
      const lista = await fetch('http://127.0.0.1:' + porta + '/json/list').then(r => r.json()).catch(() => null);
      pagina = (lista || []).find(x => x.type === 'page');
    }
    ws = new WebSocket(pagina.webSocketDebuggerUrl);
    await new Promise((ok, no) => { ws.onopen = ok; ws.onerror = no; });
    let n = 0;
    const attese = new Map();
    ws.onmessage = m => {
      const d = JSON.parse(m.data);
      if (d.id && attese.has(d.id)) { attese.get(d.id)(d); attese.delete(d.id); }
      if (d.method === 'Runtime.exceptionThrown') errori.push(d.params.exceptionDetails.exception ? d.params.exceptionDetails.exception.description : d.params.exceptionDetails.text);
    };
    const cdp = (method, params) => new Promise(ok => { const id = ++n; attese.set(id, ok); ws.send(JSON.stringify({ id, method, params: params || {} })); });
    const valuta = async espr => {
      const r = await cdp('Runtime.evaluate', { expression: espr, awaitPromise: true, returnByValue: true });
      if (r.result && r.result.exceptionDetails) throw new Error(espr.slice(0, 160) + '\n' + (r.result.exceptionDetails.exception ? r.result.exceptionDetails.exception.description : r.result.exceptionDetails.text));
      return r.result.result.value;
    };
    const foto = async nome => {
      if (!USCITA) return;
      fs.mkdirSync(USCITA, { recursive: true });
      for (const scuro of [false, true]) {
        await cdp('Emulation.setEmulatedMedia', { features: [{ name: 'prefers-color-scheme', value: scuro ? 'dark' : 'light' }] });
        await aspetta(250);
        const f = await cdp('Page.captureScreenshot', { format: 'png' });
        fs.writeFileSync(path.join(USCITA, 'scadenziario-' + nome + (scuro ? '-scuro' : '') + '.png'), Buffer.from(f.result.data, 'base64'));
      }
      await cdp('Emulation.setEmulatedMedia', { features: [{ name: 'prefers-color-scheme', value: 'light' }] });
    };
    const clicca = async (testo, dove, attesa) => {
      const ok = await valuta(`(() => {
        const radice = ${dove ? `[...document.querySelectorAll(${JSON.stringify(dove)})].pop()` : 'document'};
        if (!radice) return 'manca ' + ${JSON.stringify(dove || '')};
        const tutti = [...radice.querySelectorAll('button, a.btn, [role=button], [role=menuitem]')].filter(x => x.offsetParent !== null || x.closest('.menu'));
        const b = tutti.find(x => x.textContent.replace(/\\s+/g, ' ').trim() === ${JSON.stringify(testo)}) || tutti.find(x => x.textContent.replace(/\\s+/g, ' ').trim().startsWith(${JSON.stringify(testo)}));
        if (!b) return 'non trovo il pulsante';
        if (b.disabled) return 'il pulsante è spento';
        b.click();
        return true;
      })()`);
      if (ok !== true) throw new Error('Clic su "' + testo + '": ' + ok);
      await aspetta(attesa || 900);
    };
    const scrivi = async (etichetta, valore, dove) => {
      const ok = await valuta(`(() => {
        const radice = [...document.querySelectorAll(${JSON.stringify(dove || '.finestra')})].pop();
        if (!radice) return 'non trovo ' + ${JSON.stringify(dove || '.finestra')};
        const c = [...radice.querySelectorAll('.campo')].find(x => x.querySelector('label') && x.querySelector('label').textContent.trim() === ${JSON.stringify(etichetta)});
        if (!c) return 'non trovo il campo';
        const i = c.querySelector('input, textarea, select');
        i.readOnly = false;
        i.value = ${JSON.stringify(valore)};
        i.dispatchEvent(new Event('input', { bubbles: true }));
        i.dispatchEvent(new Event('change', { bubbles: true }));
        return true;
      })()`);
      if (ok !== true) throw new Error('Campo "' + etichetta + '": ' + ok);
      await aspetta(150);
    };
    const server = async (azione, corpo) => valuta(corpo
      ? `fetch('/server/${azione}', { method: 'POST', body: JSON.stringify(${JSON.stringify(corpo)}) }).then(r => r.json())`
      : `fetch('/server/${azione}').then(r => r.json())`);
    const vai = async hash => { await valuta(`location.hash = ${JSON.stringify(hash)}; true`); await aspetta(1500); };
    const testoPagina = () => valuta("document.querySelector('#principale').innerText");
    const testoAvvisi = () => valuta("document.querySelector('#avvisi').innerText");
    const testoFinestra = () => valuta("([...document.querySelectorAll('.finestra')].pop() || {}).innerText || ''");
    const finestre = () => valuta("document.querySelectorAll('.velo').length");
    const passo = msg => { passi++; console.log('ok  ' + msg); };
    /** Le righe dell'elenco: il testo di ognuna e se è spenta (chiusa). */
    const righe = () => valuta("[...document.querySelectorAll('.tab-voci .r.cliccabile')].map(r => ({ testo: r.innerText.replace(/\\s+/g, ' ').trim(), spenta: r.classList.contains('spento') }))");
    const segmentoScelto = () => valuta("(b => (b ? b.textContent.trim() : ''))(document.querySelector('.filtri-voci .segmenti button.scelto'))");
    const pillolaScelta = () => valuta("(b => (b ? b.textContent.trim() : ''))(document.querySelector('.filtri-voci .pillola.scelta'))");
    const apriRiga = async (testo, anche) => {
      const ok = await valuta(`(() => { const r = [...document.querySelectorAll('.tab-voci .r.cliccabile')].find(x => x.innerText.includes(${JSON.stringify(testo)}) && x.innerText.includes(${JSON.stringify(anche || '')})); if (!r) return false; r.click(); return true; })()`);
      assert.equal(ok, true, 'la riga «' + testo + '» è nell\'elenco');
      await aspetta(1100);
    };
    /** Dall'elenco: "Aperte" o "Tutte" (rilegge dal server). */
    const mostra = async quale => { await clicca(quale, '.filtri-voci .segmenti', 1300); };
    const voceDi = async titolo => (await server('scadenzeSoldi?segmento=tutte&testo=' + encodeURIComponent(titolo))).voci;

    await cdp('Runtime.enable');
    await cdp('Page.enable');
    await cdp('Emulation.setDeviceMetricsOverride', { width: 1440, height: 900, deviceScaleFactor: 1, mobile: false });
    await cdp('Page.navigate', { url: BASE + '/vuota' });
    await aspetta(400);
    await valuta("localStorage.setItem('wisper-visita-2', '1'); true");
    await valuta("fetch('/locale/esci', { method: 'POST', body: '{}' })");
    await cdp('Page.navigate', { url: BASE + '/?g=' + Date.now() + '#dashboard' });
    await aspetta(1200);
    for (let i = 0; i < 25 && !(await valuta("!!document.querySelector('.accesso') || (b => { if (b) b.click(); return false; })([...document.querySelectorAll('.pagina-accesso button')].find(x => x.textContent.trim() === 'Entra con email e password'))")); i++) await aspetta(200);
    await valuta(`(() => { const f = document.querySelector('.accesso'); f.querySelector('input[type=email]').value = 'manuel@esempio.it'; f.querySelector('input[type=password]').value = 'prova'; f.requestSubmit(); return true; })()`);
    await aspetta(3000);
    const tel = await telefono();

    // ------------------------------------------------------------- 1. La pagina si apre su quello che resta da fare
    await vai('#banche/voci');
    assert.equal(await segmentoScelto(), 'Aperte', 'la pagina si apre sulle aperte');
    let r = await righe();
    const aperteServer = (await server('scadenzeSoldi?segmento=aperte')).voci;
    assert.equal(r.length, aperteServer.length, 'le righe sono le voci aperte');
    assert.ok(r.every(x => !x.spenta), 'fra le aperte nessuna riga chiusa');
    assert.equal(await valuta("document.querySelectorAll('#principale .btn.giallo').length"), 1, 'un solo pulsante giallo');
    assert.equal(await valuta("document.querySelectorAll('#principale p.tenue').length"), 0, 'niente frasi d\'aiuto fisse nella pagina');
    await foto('aperte');
    await mostra('Tutte');
    r = await righe();
    const tutteServer = (await server('scadenzeSoldi?segmento=tutte')).voci;
    assert.equal(r.length, tutteServer.length);
    assert.ok(tutteServer.length > aperteServer.length, 'con "Tutte" si vedono anche le chiuse');
    const primaSpenta = r.findIndex(x => x.spenta);
    assert.ok(primaSpenta > 0 && r.slice(primaSpenta).every(x => x.spenta || /Manca/.test(x.testo)), 'prima quelle da fare, poi le chiuse');
    await mostra('Aperte');
    passo('L\'elenco si apre sulle ' + aperteServer.length + ' voci aperte; con "Tutte" sono ' + tutteServer.length + ', le chiuse in fondo');

    // ------------------------------------------------------------- 2. L'assicurazione: scadenza senza importo né documento
    const scade = fraGiorni(20);
    await clicca('Nuova voce');
    await scrivi('Titolo', 'Assicurazione del furgone');
    await scrivi('Categoria', 'assicurazione');
    await scrivi('Scadenza', scade);
    await clicca('Ogni anno', '.finestra', 300);
    assert.equal(await valuta("[...document.querySelectorAll('.finestra')].pop().querySelectorAll('p.tenue').length"), 0, 'niente frasi d\'aiuto fisse nel modulo');
    await foto('voce-nuova');
    await clicca('Salva', '.finestra', 1800);
    assert.match(await testoAvvisi(), /Voce aggiunta: (1 periodo|[2-9] periodi) nei prossimi 12 mesi/);
    let v = (await voceDi('Assicurazione del furgone')).find(x => x.scadenza === scade);
    assert.ok(v, 'la voce è sul server');
    assert.deepEqual([v.importo, v.importoDaScrivere, v.statoVisto, v.statoDocumentiVisto, v.ripete, v.promemoriaAttivi], [null, true, 'Da pagare', 'Nessun documento', 'ogni anno', 2]);
    let t = await testoFinestra();
    assert.ok(t.includes('da scrivere') && t.includes('Da pagare') && t.includes('Nessun documento') && t.includes(lunga(scade)), 'la scheda si apre da sola: ' + t.slice(0, 300));
    passo('Voce nuova senza importo né documento, ogni anno, con due promemoria: si apre la sua scheda');

    // ------------------------------------------------------------- 3. Arriva la polizza: l'importo si conferma, allegare non segna pagato
    await clicca('Scrivi l\'importo', '.finestra');
    await scrivi('Importo di questo periodo', '480');
    await clicca('Salva', '.finestra', 1500);
    assert.ok((await testoFinestra()).includes(C.euro(480)), 'la scheda ha l\'importo');
    await tel.allega(v.id, 'iniziale', 'Polizza del furgone.pdf');
    await clicca('Chiudi', '.finestra');
    await mostra('Tutte');
    await mostra('Aperte');
    await apriRiga('Assicurazione del furgone', C.euro(480));
    t = await testoFinestra();
    assert.ok(t.includes('Polizza del furgone.pdf') && t.includes('Documento iniziale') && t.includes('1 documento'), 'la polizza è nella scheda');
    assert.ok(t.includes('Da pagare') && !/\bPagato\b/.test(t), 'allegare un documento non segna pagato');
    await foto('scheda-da-pagare');
    passo('Importo confermato a ' + C.euro(480) + '; la polizza allegata dal telefono si vede e la voce resta da pagare');

    // ------------------------------------------------------------- 4. Pagata, con la quietanza attesa fra 5 giorni
    await clicca('Registra il pagamento', '.finestra');
    assert.equal(await valuta("(l => !!l && l.querySelector('input').checked)([...[...document.querySelectorAll('.finestra')].pop().querySelectorAll('label')].find(x => x.textContent.includes('Aspetto la quietanza')))"), true,
      'per un\'assicurazione la quietanza attesa è già spuntata');
    assert.equal(await valuta("[...document.querySelectorAll('.finestra')].pop().querySelectorAll('p.tenue').length"), 0, 'niente frasi d\'aiuto fisse nel pagamento');
    await foto('pagamento');
    await clicca('Segna il pagamento', '.finestra', 1800);
    assert.match(await testoAvvisi(), /Pagamento segnato: la quietanza resta da caricare/);
    let s = await server('voce?id=' + v.id);
    assert.deepEqual([s.impegno.stato, s.impegno.quietanza, s.impegno.statoDocumentiVisto, s.pagamenti.length], ['pagato', 'attesa', 'Manca quietanza', 1]);
    const q = s.promemoria.find(p => p.tipo === 'quietanza' && p.stato === 'attivo');
    assert.equal(q.prossimo, fraGiorni(5), 'il promemoria della quietanza è fra 5 giorni');
    t = await testoFinestra();
    assert.ok(t.includes('Pagato') && t.includes('Manca la quietanza · promemoria il ' + lunga(fraGiorni(5))), 'la scheda: pagato, quietanza che manca: ' + t.slice(0, 400));
    assert.ok(s.serie.length >= 2, 'è nato il periodo dell\'anno dopo');
    await foto('scheda-manca-quietanza');
    await clicca('Chiudi', '.finestra');
    passo('Pagamento segnato: soldi "Pagato", documenti "Manca quietanza", promemoria fra 5 giorni; è nato l\'anno dopo');

    // ------------------------------------------------------------- 5. Pagata ma non chiusa: resta fra le aperte e fra le quietanze da caricare
    r = await righe();
    assert.ok(r.some(x => x.testo.includes('Assicurazione del furgone') && x.testo.includes('Pagato') && x.testo.includes('Manca quietanza')), 'pagata con la quietanza che manca: resta fra le aperte');
    await clicca('Quietanze da caricare', '.riquadri-voci', 1300);
    assert.match(await pillolaScelta(), /^Quietanze da caricare/);
    r = await righe();
    assert.ok(r.length >= 1 && r.every(x => x.testo.includes('Manca')), 'solo quelle a cui manca la quietanza');
    await foto('quietanze');
    await clicca('Quietanze da caricare', '.filtri-voci', 1300);
    assert.equal(await segmentoScelto(), 'Aperte', 'tolto il filtro si torna alle aperte');
    passo('La voce pagata resta fra le aperte finché manca la quietanza; il riquadro "Quietanze da caricare" la trova');

    // ------------------------------------------------------------- 6. La quietanza arriva: la voce si chiude da sola
    await tel.allega(v.id, 'quietanza', 'Quietanza del furgone.pdf');
    s = await server('voce?id=' + v.id);
    assert.deepEqual([s.impegno.quietanza, s.impegno.statoDocumenti, s.promemoria.find(p => p.tipo === 'quietanza').stato], ['arrivata', 'completi', 'chiuso']);
    await mostra('Tutte');
    await mostra('Aperte');
    r = await righe();
    const annoDopo = String(Number(scade.slice(0, 4)) + 1);
    const furgone = r.filter(x => x.testo.includes('Assicurazione del furgone'));
    assert.equal(furgone.length, 1, 'fra le aperte resta solo il periodo dell\'anno dopo');
    assert.ok(furgone[0].testo.includes(annoDopo) && furgone[0].testo.includes('da scrivere'), 'l\'anno dopo, senza importo: ' + furgone[0].testo);
    await mostra('Tutte');
    await apriRiga('Assicurazione del furgone', 'Pagato');
    t = await testoFinestra();
    assert.ok(t.includes('Quietanza allegata') && t.includes('Quietanza del furgone.pdf') && t.includes('Gli altri periodi'), 'la scheda chiusa: ' + t.slice(0, 400));
    await foto('scheda-chiusa');
    passo('Allegata la quietanza la richiesta si chiude col suo promemoria; fra le aperte resta l\'anno dopo, vuoto');

    // ------------------------------------------------------------- 7. Da richiamare per la dichiarazione dei redditi
    await clicca('Da richiamare per la dichiarazione', '.finestra');
    await scrivi('Note per il commercialista', 'Chiedere se è deducibile');
    await clicca('Salva', '.finestra', 1600);
    assert.match(await testoAvvisi(), /Da richiamare in Redditi PF/);
    await clicca('Chiudi', '.finestra');
    await vai('#banche/dichiarazioni');
    assert.equal(await valuta("document.querySelectorAll('#principale p.tenue').length"), 0, 'niente frasi d\'aiuto fisse nelle Dichiarazioni');
    await clicca('Redditi PF', '#principale', 1500);
    t = await testoPagina();
    assert.ok(t.includes('Pronte · 1') && t.includes('Assicurazione del furgone') && t.includes('Da verificare'), 'la raccolta: ' + t.slice(0, 500));
    await foto('raccolta');
    const dich = (await server('dichiarazioni')).dichiarazioni[0];
    await clicca('Segna consegnata', '#principale', 1500);
    assert.equal((await server('dichiarazione?id=' + dich.id)).voci[0].consegnata, true);
    await clicca('Riapri la raccolta', '#principale', 1500);
    const riaperta = await server('dichiarazione?id=' + dich.id);
    assert.deepEqual([riaperta.dichiarazione.consegnata, riaperta.voci[0].consegnata], [false, false], 'riaperta la raccolta, le sue voci tornano da consegnare');
    assert.ok((await testoPagina()).includes('Pronte · 1'));
    passo('La voce è nella raccolta ' + dich.nome + ' con la nota; consegnata e riaperta, torna fra le pronte');

    // ------------------------------------------------------------- 8. Ripetizione personalizzata e un soggetto che non c'è ancora
    await vai('#banche/voci');
    await clicca('Nuova voce');
    await scrivi('Titolo', 'Canone del programma di calcolo');
    await scrivi('Scadenza', fraGiorni(9));
    await scrivi('Importo previsto', '50');
    await scrivi('A chi (fornitore, ente…)', '+');
    await aspetta(500);
    assert.match(await testoFinestra(), /Nuovo fornitore o ente/);
    await scrivi('Nome', 'Programmi Esempio Srl');
    await clicca('Crea', '.finestra', 1800);
    assert.equal(await valuta("(c => c.querySelector('select').selectedOptions[0].textContent)([...[...document.querySelectorAll('.finestra')].pop().querySelectorAll('.campo')].find(x => x.querySelector('label') && x.querySelector('label').textContent.startsWith('A chi')))"),
      'Programmi Esempio Srl', 'il soggetto nuovo è scelto');
    await clicca('Altro…', '.finestra', 300);
    await scrivi('Ogni', '2');
    await foto('voce-personalizzata');
    await clicca('Salva', '.finestra', 1800);
    assert.match(await testoAvvisi(), /Voce aggiunta: [5-7] periodi nei prossimi 12 mesi/);
    const canone = (await voceDi('Canone del programma di calcolo')).find(x => x.scadenza === fraGiorni(9));
    assert.deepEqual([canone.ripete, canone.soggetto, canone.importo], ['ogni 2 mesi', 'Programmi Esempio Srl', 50]);
    assert.ok((await testoFinestra()).includes('ogni 2 mesi'), 'la scheda dice ogni 2 mesi');
    await clicca('Chiudi', '.finestra');
    passo('Una voce ogni 2 mesi, per un fornitore scritto lì per lì: nasce col suo soggetto');

    // ------------------------------------------------------------- 9. Una voce collegata a una parcella non ha soldi suoi
    const cassa = async () => { const x = await server('scadenziario?a=' + fraGiorni(400)); return (x.scaduti || []).concat(...(x.giorni || []).map(g => g.righe)); };
    const somma = l => Math.round(l.filter(x => x.verso === 'entrata').reduce((a, x) => a + (x.importo || 0), 0) * 100) / 100;
    const primaCassa = await cassa();
    const parcella = primaCassa.find(x => x.tipo === 'fattura' && x.stato !== 'da_emettere');
    assert.ok(parcella, 'nei dati di prova c\'è una parcella da incassare');
    const collegata = await server('salvaImpegno', { impegno: { tipo: 'altro', verso: 'entrata', descrizione: 'Saldo della parcella di prova', categoria: 'compenso', scadenza: fraGiorni(12), idFattura: parcella.id } });
    assert.equal(collegata.ok, true, JSON.stringify(collegata).slice(0, 300));
    assert.equal(somma(await cassa()), somma(primaCassa), 'la cassa conta la parcella una volta sola');
    await mostra('Tutte');
    await mostra('Aperte');
    await apriRiga('Saldo della parcella di prova');
    t = await testoFinestra();
    assert.ok(t.includes('i soldi sono quelli della parcella'), 'la scheda dice di chi sono i soldi: ' + t.slice(0, 300));
    await clicca('Registra l\'incasso', '.finestra');
    t = await testoFinestra();
    assert.ok(t.includes('va sulla parcella') && t.includes('Aspetto il riscontro dell\'incasso'), 'l\'incasso va sulla parcella: ' + t.slice(0, 300));
    await foto('incasso-collegato');
    await clicca('Segna l\'incasso', '.finestra', 1800);
    s = await server('voce?id=' + collegata.impegno.id);
    assert.deepEqual([s.impegno.stato, s.impegno.statoVisto, s.impegno.soldiDi], ['pagato', 'Incassato', 'fattura']);
    assert.ok(!(await cassa()).some(x => x.tipo === 'fattura' && x.id === parcella.id), 'la parcella è incassata: un movimento solo');
    await clicca('Chiudi', '.finestra');
    passo('La voce collegata alla parcella non raddoppia la cassa; incassata dalla voce, la parcella risulta incassata');

    // ------------------------------------------------------------- 10. Le proposte di Wisper
    const conteggi = (await server('scadenzeSoldi?segmento=aperte')).conteggi;
    if (conteggi.proposte > 0) {
      await mostra('Tutte');
      await mostra('Aperte');
      await clicca('Proposte di Wisper', '.filtri-voci', 1300);
      assert.match(await pillolaScelta(), /^Proposte di Wisper/);
      r = await righe();
      assert.equal(r.length, conteggi.proposte);
      assert.ok(r.every(x => x.testo.includes('Proposta')), 'solo le proposte');
      await foto('proposte');
      // Il collegamento della Dashboard porta qui con lo stesso filtro.
      await vai('#dashboard');
      await valuta("WisperVivo && true");
      await valuta("location.hash = '#banche'; true");
      await aspetta(800);
      passo('Le ' + conteggi.proposte + ' proposte di Wisper si vedono da sole con la loro pillola');
    } else {
      passo('Nessuna proposta di Wisper nei dati di prova: la pillola non c\'è (il filtro è provato sul server)');
    }

    assert.deepEqual(errori, [], 'errori nella pagina');
    console.log('\n' + passi + ' passi, tutti a posto');
  } finally {
    try { if (ws) ws.close(); } catch (e) { /* già chiuso */ }
    await chiudiEdgeCdp(porta, edge);
    await aspetta(500);
    await togliCartella(profilo);
  }
}

main().catch(e => { console.error('NO  ' + (e && e.stack ? e.stack : e)); process.exit(1); });
