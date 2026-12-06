// Fiscalità (docs/gestionale/fiscalita.md) fatta con l'interfaccia vera, cliccando come una persona, contro il server di
// prova: una spesa personale già pagata coi campi della mappa, un pagamento da pagare (Segna pagata con la sola data,
// la quietanza che manca, Non serve, Aspetto la quietanza, Allega, Non è pagata), una voce pagata dal conto, le proposte
// di Wisper, i filtri, la dichiarazione dei redditi dell'anno con le sue nove parti, poi Banche › Entrate attese e gli
// indirizzi di prima che portano in Fiscalità. Dopo ogni passo si controlla col server che sia successo davvero.
// I file si allegano dai pulsanti veri: al posto della finestra di Windows il finto ponte dà "Verbale di prova.pdf".
// Edge senza finestra, profilo temporaneo (mai il browser di chi lavora).
//
//   node server/src/avvio.js --prova --porta 8471 --dati <cartella temporanea NUOVA>
//   node pc/prove/finto-ponte.js 8473 --server http://localhost:8471
//   node pc/prove/prova-flussi-fiscalita.js --porta 8473 --server http://localhost:8471 [--uscita <schermate>]
'use strict';

const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { spawn } = require('node:child_process');
const assert = require('node:assert/strict');
const { portaDevtools, chiudiEdge: chiudiEdgeCdp, togliCartella } = require('./edge-prova.js');

const C = require('../ui/conti.js');
const RFi = require('../ui/regole-fiscalita.js');

const arg = process.argv.slice(2);
const opz = (n, d) => { const i = arg.indexOf(n); return i >= 0 ? arg[i + 1] : d; };
const PORTA = Number(opz('--porta', 8473));
const USCITA = opz('--uscita', '');
const EDGE = 'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe';
const BASE = 'http://localhost:' + PORTA;
const aspetta = ms => new Promise(r => setTimeout(r, ms));
const iso = d => d.getFullYear() + '-' + String(d.getMonth() + 1).padStart(2, '0') + '-' + String(d.getDate()).padStart(2, '0');
const fraGiorni = n => { const d = new Date(); d.setHours(12, 0, 0, 0); d.setDate(d.getDate() + n); return iso(d); };
const lunga = i => i.slice(8, 10) + '/' + i.slice(5, 7) + '/' + i.slice(0, 4);
const OGGI = fraGiorni(0);
const ANNO = Number(OGGI.slice(0, 4));

async function main() {
  const profilo = fs.mkdtempSync(path.join(os.tmpdir(), 'wisper-edge-fisc-'));
  const porta = portaDevtools(9900, 120);
  const edge = spawn(EDGE, ['--headless=new', '--disable-gpu', '--no-first-run', '--hide-scrollbars', '--user-data-dir=' + profilo, '--remote-debugging-port=' + porta, 'about:blank'], { stdio: 'ignore' });
  let ws = null;
  const errori = [];
  const daTogliere = [];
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
        fs.writeFileSync(path.join(USCITA, 'fiscalita-' + nome + (scuro ? '-scuro' : '') + '.png'), Buffer.from(f.result.data, 'base64'));
      }
      await cdp('Emulation.setEmulatedMedia', { features: [{ name: 'prefers-color-scheme', value: 'light' }] });
    };
    /** Clic su un pulsante dal suo testo (dove: il selettore del contenitore, si prende l'ultimo: la finestra in cima). */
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
    /** Clic su un elemento dal suo selettore (l'ultimo che si vede). */
    const premi = async (selettore, attesa) => {
      const ok = await valuta(`(() => { const b = [...document.querySelectorAll(${JSON.stringify(selettore)})].filter(x => x.offsetParent !== null).pop(); if (!b) return 'non lo trovo'; if (b.disabled) return 'è spento'; b.click(); return true; })()`);
      if (ok !== true) throw new Error('Clic su ' + selettore + ': ' + ok);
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
      await aspetta(200);
    };
    /** Una tendina dal suo nome (aria-label). */
    const scegli = async (nome, valore, attesa) => {
      const ok = await valuta(`(() => { const s = [...document.querySelectorAll('select')].filter(x => x.getAttribute('aria-label') === ${JSON.stringify(nome)} && x.offsetParent !== null).pop(); if (!s) return 'non trovo la tendina';
        if (![...s.options].some(o => o.value === ${JSON.stringify(String(valore))})) return 'non ha la scelta ' + ${JSON.stringify(String(valore))} + ': ' + [...s.options].map(o => o.value).join(', ');
        s.value = ${JSON.stringify(String(valore))}; s.dispatchEvent(new Event('change', { bubbles: true })); return true; })()`);
      if (ok !== true) throw new Error('Tendina "' + nome + '": ' + ok);
      await aspetta(attesa || 400);
    };
    const server = async (azione, corpo) => valuta(corpo
      ? `fetch('/server/${azione}', { method: 'POST', body: JSON.stringify(${JSON.stringify(corpo)}) }).then(r => r.json())`
      : `fetch('/server/${azione}').then(r => r.json())`);
    const vai = async hash => { await valuta(`location.hash = ${JSON.stringify(hash)}; true`); await aspetta(1500); };
    const hashOra = () => valuta('location.hash');
    const titolo = () => valuta("(document.querySelector('#principale h1') || {}).textContent || ''");
    const testoPagina = () => valuta("document.querySelector('#principale').innerText");
    const testoAvvisi = () => valuta("document.querySelector('#avvisi').innerText");
    const testoFinestra = () => valuta("([...document.querySelectorAll('.finestra')].pop() || {}).innerText || ''");
    const finestre = () => valuta("document.querySelectorAll('.velo').length");
    const gialliPagina = () => valuta("[...document.querySelectorAll('#principale .btn.giallo')].filter(x => x.offsetParent !== null).map(x => x.textContent.trim())");
    const gialliFinestra = () => valuta("[...[...document.querySelectorAll('.finestra')].pop().querySelectorAll('.btn.giallo')].filter(x => x.offsetParent !== null).map(x => x.textContent.trim())");
    const etichetteFinestra = () => valuta("[...[...document.querySelectorAll('.finestra')].pop().querySelectorAll('.campo > label')].filter(x => x.offsetParent !== null).map(x => x.textContent.trim())");
    const segmentiPagina = quale => valuta(`[...document.querySelectorAll('#principale .segmenti-fatt')[${quale || 0}].querySelectorAll('button')].map(b => b.textContent.trim())`);
    const passo = msg => { passi++; console.log('ok  ' + msg); };
    /** Le righe dell'elenco: il testo di ognuna e se è spenta (chiusa). */
    const righe = () => valuta("[...document.querySelectorAll('.tab-voci .r.cliccabile')].map(r => ({ id: r.dataset.voce || '', testo: r.innerText.replace(/\\s+/g, ' ').trim(), spenta: r.classList.contains('spento') }))");
    const segmentoScelto = () => valuta("(b => (b ? b.textContent.trim() : ''))(document.querySelector('.filtri-voci .segmenti button.scelto'))");
    const apriRiga = async (testo, anche) => {
      const ok = await valuta(`(() => { const r = [...document.querySelectorAll('.tab-voci .r.cliccabile')].find(x => x.innerText.includes(${JSON.stringify(testo)}) && x.innerText.includes(${JSON.stringify(anche || '')})); if (!r) return false; r.click(); return true; })()`);
      assert.equal(ok, true, 'la riga «' + testo + '» è nell\'elenco');
      await aspetta(1200);
    };
    const mostra = async quale => { await clicca(quale, '.filtri-voci .segmenti', 1300); };
    const chiudiFinestre = async () => { for (let i = 0; i < 4 && (await finestre()) > 0; i++) { await clicca('Chiudi', '.finestra', 700).catch(() => valuta("(b => b && b.click())([...document.querySelectorAll('.finestra .chiudi-f, .finestra [aria-label=Chiudi]')].pop())")); } };
    const aspettaFinestra = async () => { for (let i = 0; i < 30 && !(await finestre()); i++) await aspetta(200); await aspetta(500); };
    /** Aspetta che fra gli avvisi compaia una frase (spariscono dopo 3 secondi) e ne dà il testo. */
    const avvisoCheDice = async (re, ms) => {
      const fine = Date.now() + (ms || 8000);
      let ultimo = '';
      while (Date.now() < fine) { ultimo = await testoAvvisi(); if (re.test(ultimo)) return ultimo; await aspetta(150); }
      assert.match(ultimo, re, 'l\'avviso atteso non è comparso');
      return ultimo;
    };
    const voce = async id => (await server('voce?id=' + id));
    const cerca = async (sezione, testo) => (await server('scadenzeSoldi?sezione=' + sezione + '&segmento=tutte&anno=tutti&testo=' + encodeURIComponent(testo))).voci;
    const quantiMovimenti = async () => (await server('movimenti')).quante;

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

    // ------------------------------------------------------------- 1. La voce del menu e le tre parti
    // 06/12/2026 (menu.md): Fiscalità è un gruppo della mappa, dopo Ticket, con le sue quattro voci; il clic apre solo il gruppo.
    const menu = await valuta("[...document.querySelectorAll('[data-visita^=nav-]')].map(x => x.dataset.visita.slice(4))");
    assert.deepEqual(menu.slice(0, 6), ['dashboard', 'fatturazione', 'gestione', 'ticket', 'fiscalita', 'calendario'], 'il menu: ' + menu.join(', '));
    const prima = await hashOra();
    await premi('[data-visita=nav-fiscalita]', 800);
    assert.equal(await hashOra(), prima, 'il clic sul gruppo non cambia pagina');
    assert.deepEqual(await valuta("[...document.querySelectorAll('#sotto-fiscalita .voce-sotto')].map(x => x.dataset.nome)"),
      ['Spese personali', 'Pagamenti / tasse | F24', 'Banche', 'Dichiarazione dei redditi']);
    await premi('[data-visita=nav-spese-personali]', 1500);
    assert.equal(await hashOra(), '#fiscalita/spese');
    assert.equal(await titolo(), 'Spese personali', 'Fiscalità si apre sulle Spese personali');
    assert.deepEqual(await segmentiPagina(0), ['Spese personali', 'Pagamenti e tasse', 'Dichiarazione dei redditi']);
    assert.equal(await segmentoScelto(), 'Da fare', 'la pagina si apre su quello che resta da fare');
    let r = await righe();
    const speseAperte = (await server('scadenzeSoldi?sezione=spese&segmento=aperte')).voci;
    assert.equal(r.length, speseAperte.length, 'le righe sono le spese da fare');
    assert.ok(speseAperte.every(x => x.sezione === 'spese'), 'solo spese personali');
    assert.deepEqual(await gialliPagina(), ['Nuova spesa'], 'un solo pulsante giallo');
    assert.equal(await valuta("document.querySelectorAll('#principale p.tenue').length"), 0, 'niente frasi d\'aiuto fisse nella pagina');
    await foto('spese');
    passo('Fiscalità è un gruppo del menu; Spese personali apre le spese da fare (' + speseAperte.length + ')');

    // ------------------------------------------------------------- 2. Una spesa già pagata, coi campi nell'ordine della mappa
    const ilGiorno = fraGiorni(-3);
    const annoSpesa = Number(ilGiorno.slice(0, 4));
    await premi('[data-azione=nuova-voce]');
    assert.equal(await valuta("[...document.querySelectorAll('.finestra')].pop().querySelector('.testa-f h2').textContent"), 'Nuova spesa');
    await scegli('Categoria', 'sanitarie_fuori_ts');
    assert.deepEqual((await etichetteFinestra()).slice(0, 10), ['Categoria', 'Anno di riferimento', 'Tipologia', 'Descrizione', 'Importo', 'Data documento', 'Documento', 'Scadenza', 'Scadenza periodica', 'Data pagamento'],
      'i campi nell\'ordine della mappa');
    await scrivi('Tipologia', 'Visita specialistica');
    await scrivi('Importo', '95');
    await scrivi('Data documento', ilGiorno);
    const proposta = RFi.descrizioneProposta('spese', 'sanitarie_fuori_ts', 'Visita specialistica', annoSpesa);
    assert.equal(await valuta("(c => c.querySelector('input').placeholder)([...[...document.querySelectorAll('.finestra')].pop().querySelectorAll('.campo')].find(x => x.querySelector('label').textContent === 'Descrizione'))"), proposta,
      'la descrizione proposta segue categoria, tipologia e anno');
    await clicca('Allega il documento', '.finestra', 900);
    await scrivi('Data pagamento', ilGiorno);
    assert.ok((await etichetteFinestra()).includes('Importo pagato'), 'con la data del pagamento compare l\'importo pagato');
    await clicca('Allega la quietanza', '.finestra', 900);
    assert.equal(await valuta("[...document.querySelectorAll('.finestra')].pop().querySelectorAll('.allega-campo .nome-allegato').length"), 2, 'i due file scelti si vedono nel modulo');
    assert.equal(await valuta("[...[...document.querySelectorAll('.finestra')].pop().querySelectorAll('p.tenue')].filter(x => x.offsetParent !== null).length"), 0, 'niente frasi d\'aiuto fisse nel modulo');
    assert.deepEqual(await gialliFinestra(), ['Salva'], 'un solo giallo nel modulo');
    await foto('nuova-spesa');
    await clicca('Salva', '.finestra', 4000);
    assert.match(await testoAvvisi(), /Spesa aggiunta/);
    let v = (await cerca('spese', 'Visita specialistica'))[0];
    assert.ok(v, 'la spesa è sul server');
    assert.deepEqual([v.sezione, v.categoria, v.tipologia, v.annoRiferimento, v.descrizione, v.importo, v.dataDocumento, v.stato, v.dataPagamento, v.pagatoFuori, v.pagatoConMovimento],
      ['spese', 'sanitarie_fuori_ts', 'Visita specialistica', annoSpesa, proposta, 95, ilGiorno, 'pagato', ilGiorno, 95, false]);
    assert.deepEqual([v.allegati.iniziale, v.allegati.quietanza, v.quietanza, v.statoDocumenti], [1, 1, 'arrivata', 'completi'], 'documento e quietanza allegati: ' + JSON.stringify(v.allegati));
    r = await righe();
    assert.ok(!r.some(x => x.testo.includes('Visita specialistica')), 'pagata e coi documenti: non è fra le cose da fare');
    await mostra('Tutte');
    await scegli('Anno di riferimento', 'tutti', 1300);
    r = await righe();
    const rigaSpesa = r.find(x => x.id === String(v.id));
    assert.ok(rigaSpesa && rigaSpesa.spenta && rigaSpesa.testo.includes('Pagato il ' + ilGiorno.slice(8, 10) + '/' + ilGiorno.slice(5, 7)), 'in Tutte c\'è, chiusa: ' + JSON.stringify(rigaSpesa));
    assert.equal(await valuta("!!document.querySelector('[data-zona=totali]')"), true, 'in Tutte ci sono i totali');
    await apriRiga('Visita specialistica');
    let t = await testoFinestra();
    assert.ok(t.includes('Pagata il ' + lunga(ilGiorno)) && t.includes('Quietanza allegata') && t.includes('Verbale di prova.pdf') && t.includes('Entra nella dichiarazione dei redditi ' + annoSpesa), 'la scheda: ' + t.slice(0, 500));
    assert.deepEqual(await gialliFinestra(), [], 'niente da fare: nessun pulsante giallo');
    await foto('scheda-chiusa');
    await clicca('Chiudi', '.finestra');
    await mostra('Da fare');
    passo('Spesa nuova già pagata: categoria, anno, tipologia, descrizione proposta, importo, documento e quietanza; in Tutte risulta chiusa');

    // ------------------------------------------------------------- 3. Un pagamento da pagare: Segna pagata con la sola data
    await clicca('Pagamenti e tasse', '#principale .segmenti-fatt', 1500);
    assert.equal(await hashOra(), '#fiscalita/tasse');
    assert.equal(await titolo(), 'Pagamenti e tasse');
    assert.deepEqual(await gialliPagina(), ['Nuovo pagamento'], 'un solo pulsante giallo');
    await premi('[data-azione=nuova-voce]');
    await scegli('Categoria', 'iva');
    await scegli('Tipologia', 'IV trimestre');
    await scrivi('Importo', '1840');
    await scrivi('Scadenza', fraGiorni(10));
    await foto('nuovo-pagamento');
    await clicca('Salva', '.finestra', 2500);
    assert.match(await testoAvvisi(), /Pagamento aggiunto/);
    const nomeIva = RFi.descrizioneProposta('tasse', 'iva', 'IV trimestre', ANNO);
    v = (await cerca('tasse', 'IV trimestre')).find(x => x.descrizione === nomeIva);
    assert.ok(v, 'il pagamento è sul server col nome proposto: ' + nomeIva);
    const idIva = v.id;
    assert.deepEqual([v.tipo, v.sezione, v.categoria, v.annoRiferimento, v.importo, v.scadenza, v.stato, v.promemoriaAttivi, v.statoDocumentiVisto],
      ['tributo', 'tasse', 'iva', ANNO, 1840, fraGiorni(10), 'aperto', 2, 'Manca il documento']);
    const movimentiPrima = await quantiMovimenti();
    await apriRiga(nomeIva);
    assert.deepEqual(await gialliFinestra(), ['Segna pagata'], 'il giallo della scheda è Segna pagata');
    await clicca('Segna pagata', '.finestra');
    assert.equal(await valuta("[...document.querySelectorAll('.finestra')].pop().querySelector('.spunta-campo input[type=checkbox]').checked"), true, 'in Pagamenti e tasse il promemoria della quietanza è già acceso');
    assert.equal(await valuta("[...document.querySelectorAll('.finestra')].pop().querySelector('input[aria-label=\"Importo pagato\"]').value"), '1840', 'l\'importo è già scritto, senza il punto delle migliaia (si rileggerebbe 1,84)');
    assert.deepEqual(await etichetteFinestra(), ['Data del pagamento', 'Importo pagato'], 'solo la data e l\'importo: niente conto, niente "come"');
    await foto('segna-pagata');
    await clicca('Segna pagata', '.finestra', 2000);
    assert.match(await testoAvvisi(), /Segnata pagata: manca la quietanza/);
    let s = await voce(idIva);
    assert.deepEqual([s.impegno.stato, s.impegno.pagatoFuori, s.impegno.dataPagamento, s.impegno.pagatoConMovimento, s.impegno.quietanza, s.pagamenti.length],
      ['pagato', 1840, OGGI, false, 'attesa', 0]);
    assert.equal(await quantiMovimenti(), movimentiPrima, 'nessun movimento in Banche');
    assert.equal(s.promemoria.find(p => p.tipo === 'quietanza' && p.stato === 'attivo').prossimo, fraGiorni(5), 'il promemoria della quietanza è fra 5 giorni');
    t = await testoFinestra();
    assert.ok(t.includes('Pagata il ' + lunga(OGGI)) && t.includes('Manca la quietanza · promemoria il ' + lunga(fraGiorni(5))) && t.includes('Non è pagata') && t.includes('Rimanda') && t.includes('Non serve'), 'la scheda pagata: ' + t.slice(0, 600));
    assert.deepEqual(await gialliFinestra(), ['Allega la quietanza'], 'ora il giallo è Allega la quietanza');
    await foto('manca-quietanza');
    passo('Pagamento nuovo (' + nomeIva + ') segnato pagato con la sola data: niente movimento, manca la quietanza, promemoria fra 5 giorni');

    // ------------------------------------------------------------- 4. La quietanza: Non serve, Aspetto la quietanza, Allega
    await premi('[data-azione=non-serve]', 1500);
    s = await voce(idIva);
    assert.deepEqual([s.impegno.quietanza, s.impegno.quietanzaNonServe, s.impegno.stato], ['', true, 'pagato']);
    t = await testoFinestra();
    assert.ok(t.includes('Non serve') && t.includes('Aspetto la quietanza') && !t.includes('Manca la quietanza'), 'la scheda dopo Non serve: ' + t.slice(0, 500));
    assert.deepEqual(await gialliFinestra(), [], 'dopo Non serve non c\'è niente da fare');
    await premi('[data-azione=aspetto-quietanza]', 1500);
    s = await voce(idIva);
    assert.deepEqual([s.impegno.quietanza, s.impegno.quietanzaNonServe], ['attesa', false], 'Aspetto la quietanza: si torna indietro da un pulsante in vista');
    await premi('.finestra [data-azione=principale]', 300);
    await avvisoCheDice(/Quietanza allegata/);
    await aspetta(900);
    s = await voce(idIva);
    assert.deepEqual([s.impegno.quietanza, s.impegno.allegati.quietanza, s.impegno.documentiMancanti], ['arrivata', 1, ['Documento']]);
    await clicca('Allega il documento', '.finestra', 300);
    await avvisoCheDice(/Documento allegato/);
    await aspetta(900);
    s = await voce(idIva);
    assert.deepEqual([s.impegno.allegati.iniziale, s.impegno.statoDocumenti], [1, 'completi']);
    t = await testoFinestra();
    assert.ok(t.includes('Quietanza allegata') && !t.includes('Manca il documento'), 'la scheda coi documenti: ' + t.slice(0, 500));
    passo('Non serve, poi Aspetto la quietanza, poi la quietanza e il documento allegati dai loro pulsanti: non manca più niente');

    // ------------------------------------------------------------- 5. Non è pagata; poi pagata in parte
    await premi('[data-azione=non-pagata]', 1800);
    assert.match(await testoAvvisi(), /Non è più segnata pagata/);
    s = await voce(idIva);
    assert.deepEqual([s.impegno.stato, s.impegno.pagato, s.impegno.pagatoFuori, s.impegno.dataPagamento], ['aperto', 0, 0, '']);
    assert.deepEqual(await gialliFinestra(), ['Segna pagata'], 'tolto il pagamento torna Segna pagata');
    await clicca('Segna pagata', '.finestra');
    await valuta("(i => { i.value = '1000'; i.dispatchEvent(new Event('input', { bubbles: true })); })([...document.querySelectorAll('.finestra')].pop().querySelector('input[aria-label=\"Importo pagato\"]')); true");
    await clicca('Segna pagata', '.finestra', 2000);
    assert.match(await testoAvvisi(), /Segnata pagata in parte/);
    s = await voce(idIva);
    assert.deepEqual([s.impegno.stato, s.impegno.pagato, s.impegno.daPagare], ['in_parte', 1000, 840]);
    t = await testoFinestra();
    assert.ok(t.includes('Pagata in parte il ' + lunga(OGGI)) && t.includes('restano'), 'la scheda in parte: ' + t.slice(0, 500));
    await clicca('Chiudi', '.finestra');
    // In Spese personali il promemoria della quietanza è spento di base.
    const sp = await server('salvaImpegno', { impegno: { sezione: 'spese', categoria: 'trasporto', tipologia: 'Abbonamento del treno', descrizione: 'Abbonamento del treno di prova', importo: 64.5, dataDocumento: OGGI, scadenza: OGGI, verso: 'uscita', tipo: 'altro' } });
    assert.equal(sp.ok, true, JSON.stringify(sp).slice(0, 300));
    await vai('#fiscalita/voce/' + sp.impegno.id);
    await aspettaFinestra();
    assert.equal(await hashOra(), '#fiscalita/spese', 'l\'indirizzo di una voce apre la sua parte');
    assert.ok((await testoFinestra()).includes('Abbonamento del treno di prova'), 'e la sua scheda');
    await clicca('Segna pagata', '.finestra');
    assert.equal(await valuta("[...document.querySelectorAll('.finestra')].pop().querySelector('.spunta-campo input[type=checkbox]').checked"), false, 'in Spese personali il promemoria della quietanza è spento');
    await clicca('Segna pagata', '.finestra', 2000);
    s = await voce(sp.impegno.id);
    assert.deepEqual([s.impegno.stato, s.impegno.quietanza, s.promemoria.filter(p => p.tipo === 'quietanza').length], ['pagato', '', 0], 'una spesa pagata non aspetta la quietanza');
    assert.ok((await testoFinestra()).includes('Nessuna quietanza attesa'), 'e la scheda lo dice');
    await clicca('Chiudi', '.finestra');
    passo('Non è pagata riporta la voce da pagare; pagata in parte restano ' + C.euro(840) + '; una spesa personale pagata non aspetta la quietanza');

    // ------------------------------------------------------------- 6. Pagata con un movimento in Banche: si dice lì dove si cambia
    const conMovimento = (await server('scadenzeSoldi?sezione=tasse&segmento=tutte&anno=tutti')).voci.find(x => x.pagatoConMovimento);
    if (conMovimento) {
      await vai('#fiscalita/voce/' + conMovimento.id);
      await aspettaFinestra();
      assert.equal(await hashOra(), '#fiscalita/tasse');
      t = await testoFinestra();
      assert.ok(t.includes('Pagata con un movimento in Banche') && t.includes('Apri i movimenti') && !t.includes('Non è pagata'), 'la scheda: ' + t.slice(0, 500));
      await clicca('Cambia la voce', '.finestra');
      t = await testoFinestra();
      assert.ok(t.includes('Pagata con un movimento in Banche') && !(await etichetteFinestra()).includes('Data pagamento'), 'nel modulo la data del pagamento non si cambia: ' + t.slice(0, 300));
      await foto('con-movimento');
      await clicca('Annulla', '.finestra', 600);
      await clicca('Apri i movimenti', '.finestra', 1500);
      assert.equal(await hashOra(), '#banche/movimenti', 'il pulsante porta ai movimenti');
      assert.equal(await finestre(), 0);
      passo('«' + conMovimento.descrizione + '» è pagata con un movimento: scheda e modulo lo dicono e portano in Banche › Movimenti');
    } else {
      passo('Nei dati di prova non c\'è una voce pagata con un movimento (la regola è provata sul server)');
    }

    // ------------------------------------------------------------- 7. Le proposte di Wisper, Tutte con l'anno, la categoria, la ricerca
    await vai('#fiscalita/tasse');
    const conteggi = (await server('scadenzeSoldi?sezione=tasse&segmento=aperte')).conteggi;
    if (conteggi.proposte > 0) {
      await premi('[data-azione=proposte-voci]', 1300);
      r = await righe();
      assert.equal(r.length, conteggi.proposte);
      assert.ok(r.every(x => x.testo.includes('Proposta') && x.testo.includes('Conferma')), 'solo le proposte, ognuna col suo Conferma');
      await foto('proposte');
      const idProposta = r[0].id;
      await clicca('Conferma', '.tab-voci', 1800);
      assert.match(await testoAvvisi(), /Proposta confermata/);
      assert.equal((await voce(idProposta)).impegno.proposta, false, 'la proposta è confermata');
    }
    await vai('#fiscalita/tasse');
    if ((await segmentoScelto()) !== 'Da fare') await valuta("(b => b && b.click())(document.querySelector('.filtri-voci .pillola.scelta')); true");
    await aspetta(1200);
    await mostra('Tutte');
    const tutteAnno = await server('scadenzeSoldi?sezione=tasse&segmento=tutte&anno=' + ANNO);
    r = await righe();
    assert.equal(r.length, tutteAnno.voci.length, 'Tutte mostra l\'anno di oggi');
    t = await valuta("document.querySelector('[data-zona=totali]').innerText");
    assert.ok(t.includes('Anno ' + ANNO) && t.includes(C.euro(tutteAnno.totali.importo)) && t.includes(C.euro(tutteAnno.totali.pagato)) && t.includes(C.euro(tutteAnno.totali.daPagare)), 'i totali dell\'anno: ' + t);
    await foto('tasse-tutte');
    await scegli('Anno di riferimento', 'tutti', 1300);
    const tutti = await server('scadenzeSoldi?sezione=tasse&segmento=tutte&anno=tutti');
    assert.equal((await righe()).length, tutti.voci.length, 'Tutti gli anni');
    await scegli('Categoria', 'iva', 1300);
    r = await righe();
    assert.ok(r.length >= 1 && r.every(x => x.testo.includes('Liquidazione IVA')), 'la categoria filtra: ' + r.map(x => x.testo).join(' | ').slice(0, 300));
    await scegli('Categoria', '', 1300);
    await valuta("(i => { i.focus(); i.value = 'IV trimestre'; i.dispatchEvent(new Event('input', { bubbles: true })); })(document.querySelector('.filtri-voci input[type=search], .filtri-voci .cerca input')); true");
    await aspetta(1500);
    r = await righe();
    assert.ok(r.length >= 1 && r.every(x => x.testo.includes('IV trimestre')), 'la ricerca trova: ' + r.map(x => x.testo).join(' | ').slice(0, 300));
    assert.equal(await valuta("document.activeElement === document.querySelector('.filtri-voci input[type=search], .filtri-voci .cerca input')"), true, 'cercando non si perde il fuoco');
    await valuta("(i => { i.value = ''; i.dispatchEvent(new Event('input', { bubbles: true })); })(document.querySelector('.filtri-voci input[type=search], .filtri-voci .cerca input')); true");
    await aspetta(1200);
    await mostra('Da fare');
    passo((conteggi.proposte > 0 ? 'La proposta di Wisper confermata dal suo pulsante; ' : '') + 'Tutte coi totali del ' + ANNO + ', tutti gli anni, la categoria e la ricerca');

    // ------------------------------------------------------------- 8. La dichiarazione dei redditi dell'anno: nove parti
    await clicca('Dichiarazione dei redditi', '#principale .segmenti-fatt', 1800);
    assert.ok((await hashOra()).startsWith('#fiscalita/dichiarazione'));
    let d = await server('dichiarazioneAnno');
    const annoD = d.anno;
    assert.equal(await titolo(), RFi.nomeDichiarazione(annoD), 'in cima il nome con l\'anno');
    assert.deepEqual(await valuta("[...document.querySelectorAll('.dich-parte b')].map(x => x.textContent)"), RFi.PARTI.map(p => p.nome), 'le nove parti nel loro ordine');
    assert.equal(await valuta("document.querySelector('.dich-corpo').dataset.parteAperta"), 'sintesi', 'si apre sulla Sintesi');
    assert.deepEqual(await gialliPagina(), ['Scarica documenti e riepilogo'], 'un solo pulsante giallo');
    assert.equal(await valuta("document.querySelector('select[aria-label=\"Anno dei redditi\"]').value"), String(annoD));
    await foto('dichiarazione');
    // Una parte libera: nota (si salva da sola), stato, documento.
    await premi('.dich-parte[data-parte=immobili]', 700);
    assert.equal(await valuta("document.querySelector('.dich-corpo').dataset.parteAperta"), 'immobili');
    const nota = 'Ufficio in affitto, nessun immobile di proprietà';
    await valuta(`(a => { a.focus(); a.value = ${JSON.stringify(nota)}; a.dispatchEvent(new Event('input', { bubbles: true })); a.dispatchEvent(new Event('blur')); })(document.querySelector('.dich-corpo textarea')); true`);
    await aspetta(1800);
    d = await server('dichiarazioneAnno?anno=' + annoD);
    assert.equal(d.immobili.note, nota, 'la nota si salva da sola');
    assert.equal(await valuta("document.querySelector('.dich-parte[data-parte=immobili] .tenue').textContent"), 'Con note', 'la parte a sinistra dice Con note');
    await clicca('Fatto', '.dich-corpo', 1500);
    d = await server('dichiarazioneAnno?anno=' + annoD);
    assert.equal(d.immobili.stato, 'fatto');
    assert.equal(await valuta("document.querySelector('.dich-parte[data-parte=immobili] .tenue').textContent"), 'Fatto');
    assert.equal(await valuta("document.querySelector('.dich-corpo textarea').value"), nota, 'la nota è rimasta');
    await premi('[data-azione=allega-parte]', 300);
    await avvisoCheDice(/Documento allegato/);
    await aspetta(900);
    d = await server('dichiarazioneAnno?anno=' + annoD);
    assert.deepEqual([d.immobili.allegati.length, d.immobili.allegati[0].nome, d.parti.find(p => p.id === 'immobili').quantiAllegati], [1, 'Verbale di prova.pdf', 1]);
    assert.ok((await valuta("document.querySelector('.dich-corpo').innerText")).includes('Verbale di prova.pdf'), 'il documento è nella parte');
    await foto('parte-immobili');
    await clicca('Non mi riguarda', '.dich-corpo', 1500);
    assert.equal((await server('dichiarazioneAnno?anno=' + annoD)).immobili.stato, 'non_serve');
    await clicca('Fatto', '.dich-corpo', 1500);
    // Le parti che si leggono dai dati.
    await premi('.dich-parte[data-parte=spese]', 700);
    t = await valuta("document.querySelector('.dich-corpo').innerText");
    assert.ok(d.spese.categorie.every(c => t.includes(c.nome)) && d.spese.quante >= 1 && !(await valuta("!!document.querySelector('.dich-corpo textarea')")), 'le Spese personali per categoria, senza campi: ' + t.slice(0, 300));
    await premi('.dich-parte[data-parte=f24]', 700);
    t = await valuta("document.querySelector('.dich-corpo').innerText");
    assert.ok(d.f24.voci.every(x => t.includes(x.descrizione)) && d.f24.quante >= 1, 'la Sintesi F24 coi pagamenti dell\'anno: ' + t.slice(0, 300));
    if (annoD === ANNO) assert.ok(t.includes(nomeIva), 'c\'è anche il pagamento di prima');
    await premi('.dich-parte[data-parte=entrate]', 700);
    t = await valuta("document.querySelector('.dich-corpo').innerText");
    assert.ok(t.includes('Fatturato') && t.includes('Incassato') && t.includes('Ritenute') && t.includes(C.euro(d.entrate.fatturato)), 'la Sintesi entrate dalle parcelle: ' + t.slice(0, 300));
    await premi('.dich-parte[data-parte=generali]', 700);
    t = await valuta("document.querySelector('.dich-corpo').innerText");
    assert.ok(t.includes('Lo studio') && d.generali.studio.every(x => t.includes(x.valore)), 'i Dati generali dalle Impostazioni: ' + t.slice(0, 300));
    // Scarica documenti e riepilogo.
    await premi('[data-azione=scarica]', 300);
    const salvato = /documenti? e il riepilogo salvati in (.+)/.exec(await avvisoCheDice(/e il riepilogo salvati in/, 15000));
    const zip = salvato[1].trim().split('\n')[0].trim();
    daTogliere.push(zip);
    const byte = fs.readFileSync(zip);
    assert.ok(byte.slice(0, 2).toString() === 'PK' && byte.includes('Riepilogo.csv') && byte.includes('Verbale di prova.pdf'), 'lo ZIP ha il riepilogo e i documenti');
    // La Sintesi: promemoria e consegna.
    await premi('.dich-parte[data-parte=sintesi]', 700);
    await premi('[data-azione=promemoria-dich]', 700);
    await scrivi('Il giorno', fraGiorni(40));
    await clicca('Salva', '.finestra', 1800);
    d = await server('dichiarazioneAnno?anno=' + annoD);
    assert.equal(d.dichiarazione.prossimoPromemoria, fraGiorni(40));
    assert.ok((await valuta("document.querySelector('.dich-corpo').innerText")).includes('Promemoria il ' + lunga(fraGiorni(40))));
    await premi('[data-azione=consegna]', 900);
    if ((await finestre()) > 0) await clicca('Segna consegnata', '.finestra', 1800);
    d = await server('dichiarazioneAnno?anno=' + annoD);
    assert.equal(d.dichiarazione.consegnata, true);
    t = await valuta("document.querySelector('.dich-corpo').innerText");
    assert.ok(t.includes('Consegnata il ' + lunga(OGGI)) && t.includes('Riapri'), 'consegnata: si riapre da un pulsante in vista: ' + t.slice(0, 300));
    await foto('consegnata');
    await premi('[data-azione=consegna]', 1800);
    assert.equal((await server('dichiarazioneAnno?anno=' + annoD)).dichiarazione.consegnata, false, 'riaperta');
    // Un altro anno dalla tendina.
    const altro = d.anni.map(a => a.anno).find(a => a !== annoD);
    if (altro) {
      await scegli('Anno dei redditi', altro, 1800);
      assert.equal(await hashOra(), '#fiscalita/dichiarazione/' + altro);
      assert.equal(await titolo(), RFi.nomeDichiarazione(altro));
    }
    passo(RFi.nomeDichiarazione(annoD) + ': nove parti, Immobili con nota, stato e documento, le parti lette dai dati, lo ZIP scaricato, promemoria, consegnata e riaperta');

    // ------------------------------------------------------------- 9. Banche › Entrate attese
    await vai('#banche/entrate');
    assert.equal(await titolo(), 'Entrate attese');
    assert.deepEqual(await segmentiPagina(0), ['Scadenziario', 'Entrate attese', 'Movimenti', 'Conti', 'Situazione'], 'i segmenti di Banche');
    assert.ok((await gialliPagina()).length === 1 && (await gialliPagina())[0].includes('Nuova entrata'), 'un solo giallo: Nuova entrata');
    const entrate = (await server('scadenzeSoldi?sezione=banche&segmento=aperte')).voci;
    assert.ok(entrate.every(x => x.verso === 'entrata' && !x.sezione), 'solo entrate');
    assert.equal((await righe()).length, entrate.length, 'le righe sono le entrate aperte');
    assert.ok(!(await testoPagina()).includes(nomeIva), 'le spese non sono qui');
    await clicca('Nuova entrata', '#principale');
    await scrivi('Titolo', 'Rimborso del corso di aggiornamento');
    await scrivi('Scadenza', fraGiorni(9));
    await scrivi('Importo previsto', '180');
    await scrivi('Da chi (cliente, ente…)', '+');
    await aspetta(500);
    assert.match(await testoFinestra(), /Nuovo cliente o ente/);
    await scrivi('Nome', 'Collegio Esempio');
    await clicca('Crea', '.finestra', 1800);
    await clicca('Altro…', '.finestra', 300);
    await scrivi('Ogni', '2');
    await foto('entrata-nuova');
    await clicca('Salva', '.finestra', 2000);
    assert.match(await testoAvvisi(), /Entrata aggiunta/);
    const entrata = (await server('scadenzeSoldi?sezione=banche&segmento=tutte&testo=' + encodeURIComponent('Rimborso del corso'))).voci.find(x => x.scadenza === fraGiorni(9));
    assert.ok(entrata, 'l\'entrata è sul server');
    assert.deepEqual([entrata.verso, entrata.sezione, entrata.annoRiferimento, entrata.ripete, entrata.soggetto, entrata.importo, entrata.statoVisto], ['entrata', '', null, 'ogni 2 mesi', 'Collegio Esempio', 180, 'Da incassare']);
    t = await testoFinestra();
    assert.ok(t.includes('Rimborso del corso di aggiornamento') && t.includes('Da incassare') && t.includes('ogni 2 mesi') && t.includes('Registra l\'incasso'), 'si apre la scheda di Banche: ' + t.slice(0, 400));
    await foto('entrata-scheda');
    await clicca('Chiudi', '.finestra');
    // Un'entrata collegata a una parcella non ha soldi suoi (scadenziario.md): la cassa la conta una volta sola.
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
    await clicca('Segna l\'incasso', '.finestra', 1800);
    s = await voce(collegata.impegno.id);
    assert.deepEqual([s.impegno.stato, s.impegno.statoVisto, s.impegno.soldiDi], ['pagato', 'Incassato', 'fattura']);
    await chiudiFinestre();
    passo('Banche › Entrate attese: solo entrate, una nuova ogni 2 mesi per un ente scritto lì per lì; quella collegata alla parcella non raddoppia la cassa');

    // ------------------------------------------------------------- 10. Gli indirizzi di prima e la cassa portano in Fiscalità
    await vai('#banche/voci');
    assert.equal(await hashOra(), '#fiscalita/tasse', 'Banche › Spese ed entrate di prima porta in Fiscalità');
    await vai('#banche/tributi');
    assert.equal(await hashOra(), '#fiscalita/tasse', 'i Tributi di prima anche');
    assert.equal(await titolo(), 'Pagamenti e tasse');
    await vai('#banche/dichiarazioni');
    assert.equal(await hashOra(), '#fiscalita/dichiarazione', 'le Dichiarazioni di prima portano alla dichiarazione dei redditi');
    assert.equal(await titolo(), RFi.nomeDichiarazione(annoD));
    // Dallo scadenziario di cassa: una spesa apre la scheda di Fiscalità, un'entrata quella di Banche.
    await vai('#banche');
    assert.equal(await titolo(), 'Scadenziario');
    const apriCassa = async testo => {
      const ok = await valuta(`(() => { const r = [...document.querySelectorAll('.riga-scad')].find(x => x.innerText.includes(${JSON.stringify(testo)})); if (!r) return false; r.click(); return true; })()`);
      assert.equal(ok, true, 'nella cassa c\'è «' + testo + '»');
      await aspetta(1300);
    };
    await apriCassa(nomeIva);
    t = await testoFinestra();
    assert.ok(t.includes('Pagamenti e tasse · Liquidazione IVA') && t.includes('Segna pagata') && t.includes('Entra nella dichiarazione dei redditi ' + ANNO), 'dalla cassa si apre la scheda di Fiscalità: ' + t.slice(0, 400));
    await premi('[data-azione=apri-dichiarazione]', 1800);
    assert.equal(await hashOra(), '#fiscalita/dichiarazione/' + ANNO, 'dalla scheda si entra nella dichiarazione del suo anno');
    assert.equal(await finestre(), 0);
    await vai('#banche');
    await apriCassa('Rimborso del corso di aggiornamento');
    t = await testoFinestra();
    assert.ok(t.includes('Registra l\'incasso') && !t.includes('Segna pagata'), 'un\'entrata apre la scheda di Banche: ' + t.slice(0, 300));
    await chiudiFinestre();
    passo('#banche/voci, #banche/tributi e #banche/dichiarazioni portano in Fiscalità; dalla cassa una spesa apre la scheda di Fiscalità, un\'entrata quella di Banche');

    assert.deepEqual(errori, [], 'errori nella pagina');
    console.log('\n' + passi + ' passi, tutti a posto');
  } finally {
    try { if (ws) ws.close(); } catch (e) { /* già chiuso */ }
    await chiudiEdgeCdp(porta, edge);
    await aspetta(500);
    await togliCartella(profilo);
    // Lo ZIP della dichiarazione salvato dalla prova non si lascia in giro. Con unlink: su Windows rmSync con force (Node 24.12)
    // non toglie un file col "·" nel nome e non dà errore.
    daTogliere.forEach(f => { try { fs.unlinkSync(f); } catch (e) { /* resta */ } });
  }
}

main().catch(e => { console.error('NO  ' + (e && e.stack ? e.stack : e)); process.exit(1); });
