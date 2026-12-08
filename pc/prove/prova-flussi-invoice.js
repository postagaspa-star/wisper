// Invoice (docs/gestionale/invoice.md, 1.8.0) fatto con l'interfaccia vera, cliccando come una persona, contro il server di
// prova: il menu della mappa con Fatturazione e il suo gruppo, Vendite col riepilogo, i filtri e la finestra delle notifiche SdI coi
// codici, le Impostazioni con la PEC finta (Prova il collegamento, Salva, Controlla adesso) e le attività ATECO, gli
// Acquisti arrivati dalla PEC, Preventivi e Parcelle pro-forma, il rapportino con le Righe dettaglio (tre pronte, proposte, codice e lente,
// salvato e riaperto) e il collaboratore che non vede i prezzi. Dopo ogni passo si controlla col server.
// Edge senza finestra, profilo temporaneo (mai il browser di chi lavora).
//
//   node server/src/avvio.js --prova --porta 8740 --dati <cartella temporanea NUOVA>
//   node pc/prove/finto-ponte.js 8741 --server http://localhost:8740
//   node server/strumenti/finta-pec.js --porta 8749
//   node pc/prove/prova-flussi-invoice.js --porta 8741 --pec 8749 [--uscita <schermate>]
//   (WISPER_DEVTOOLS_PORTA per la porta di DevTools)
'use strict';

const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { spawn } = require('node:child_process');
const assert = require('node:assert/strict');
const { portaDevtools, chiudiEdge: chiudiEdgeCdp, togliCartella, scriviInRiga } = require('./edge-prova.js');

const C = require('../ui/conti.js');
const RR = require('../ui/regole-righe.js');

const arg = process.argv.slice(2);
const opz = (n, d) => { const i = arg.indexOf(n); return i >= 0 ? arg[i + 1] : d; };
const PORTA = Number(opz('--porta', 8741));
const PEC = Number(opz('--pec', 0));
const USCITA = opz('--uscita', '');
const EDGE = 'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe';
const BASE = 'http://localhost:' + PORTA;
const aspetta = ms => new Promise(r => setTimeout(r, ms));
const GIRO = Date.now().toString(36).slice(-4).toUpperCase();

async function main() {
  const profilo = fs.mkdtempSync(path.join(os.tmpdir(), 'wisper-edge-invoice-'));
  const porta = portaDevtools(9750, 100);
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
        fs.writeFileSync(path.join(USCITA, 'invoice-' + nome + (scuro ? '-scuro' : '') + '.png'), Buffer.from(f.result.data, 'base64'));
      }
      await cdp('Emulation.setEmulatedMedia', { features: [{ name: 'prefers-color-scheme', value: 'light' }] });
    };
    /** Clic su un pulsante dal suo testo (dove: il selettore del contenitore, si prende l'ultimo: la finestra in cima). */
    const clicca = async (testo, dove, attesa) => {
      const ok = await valuta(`(() => {
        const radice = ${dove ? `[...document.querySelectorAll(${JSON.stringify(dove)})].pop()` : 'document'};
        if (!radice) return 'manca ' + ${JSON.stringify(dove || '')};
        const tutti = [...radice.querySelectorAll('button, a.btn, [role=button], [role=menuitem]')].filter(x => x.offsetParent !== null || x.closest('.menu'));
        const pulito = x => x.textContent.replace(/\\s+/g, ' ').trim();
        const b = tutti.find(x => pulito(x) === ${JSON.stringify(testo)}) || tutti.find(x => pulito(x).startsWith(${JSON.stringify(testo)}));
        if (!b) return 'non trovo il pulsante fra: ' + tutti.map(pulito).filter(Boolean).slice(0, 40).join(' | ');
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
    /** Scrive in un campo dal selettore (l'ultimo che si vede). */
    const metti = async (selettore, valore) => {
      const ok = await valuta(`(() => { const i = [...document.querySelectorAll(${JSON.stringify(selettore)})].filter(x => x.offsetParent !== null).pop(); if (!i) return 'non trovo ' + ${JSON.stringify(selettore)};
        i.focus(); i.value = ${JSON.stringify(String(valore))}; i.dispatchEvent(new Event('input', { bubbles: true })); i.dispatchEvent(new Event('change', { bubbles: true })); return true; })()`);
      if (ok !== true) throw new Error('Campo ' + selettore + ': ' + ok);
      await aspetta(250);
    };
    const server = async (azione, corpo) => valuta(corpo
      ? `fetch('/server/${azione}', { method: 'POST', body: JSON.stringify(${JSON.stringify(corpo)}) }).then(r => r.json())`
      : `fetch('/server/${azione}').then(r => r.json())`);
    const vai = async hash => { await valuta(`location.hash = ${JSON.stringify(hash)}; true`); await aspetta(1500); };
    const hashOra = () => valuta('location.hash');
    const titolo = () => valuta("(document.querySelector('#principale h1') || {}).textContent || ''");
    const testoFinestra = () => valuta("([...document.querySelectorAll('.finestra')].pop() || {}).innerText || ''");
    const finestre = () => valuta("document.querySelectorAll('.velo').length");
    const gialliPagina = () => valuta("[...document.querySelectorAll('#principale .btn.giallo')].filter(x => x.offsetParent !== null).map(x => x.textContent.trim())");
    const vociMenu = () => valuta("[...document.querySelectorAll('#voci .voce')].map(x => x.dataset.nome)");
    const sottoMenu = () => valuta("[...document.querySelectorAll('#voci .voce-sotto')].map(x => x.dataset.nome)");
    const passo = msg => { passi++; console.log('ok  ' + msg); };
    // Gli avvisi spariscono dopo 3 s: si tiene nota di quelli comparsi.
    const guardaAvvisi = () => valuta(`(() => {
      window.__avvisiVisti = [];
      if (window.__guardiaAvvisi) window.__guardiaAvvisi.disconnect();
      window.__guardiaAvvisi = new MutationObserver(m => m.forEach(x => x.addedNodes.forEach(n => { if (n.textContent) window.__avvisiVisti.push(n.textContent); })));
      window.__guardiaAvvisi.observe(document.querySelector('#avvisi'), { childList: true, subtree: true });
      return true;
    })()`);
    const avvisoCheDice = async (re, ms) => {
      const fine = Date.now() + (ms || 10000);
      let ultimo = '';
      while (Date.now() < fine) {
        ultimo = await valuta("(window.__avvisiVisti || []).concat([document.querySelector('#avvisi').innerText]).join(' | ')");
        if (re.test(ultimo)) return ultimo;
        await aspetta(150);
      }
      assert.match(ultimo, re, 'l\'avviso atteso non è comparso');
      return ultimo;
    };
    const entra = async email => {
      await valuta("fetch('/locale/esci', { method: 'POST', body: '{}' }).then(r => r.json())");
      await cdp('Page.navigate', { url: BASE + '/?g=' + Date.now() + '#dashboard' });
      await aspetta(1200);
      for (let i = 0; i < 25 && !(await valuta("!!document.querySelector('.accesso') || (b => { if (b) b.click(); return false; })([...document.querySelectorAll('.pagina-accesso button')].find(x => x.textContent.trim() === 'Entra con email e password'))")); i++) await aspetta(200);
      await valuta(`(() => { const f = document.querySelector('.accesso'); f.querySelector('input[type=email]').value = ${JSON.stringify(email)}; f.querySelector('input[type=password]').value = 'prova'; f.requestSubmit(); return true; })()`);
      for (let i = 0; i < 40 && !(await valuta("!!document.querySelector('#voci .voce')")); i++) await aspetta(250);
      await aspetta(1200);
    };
    /** Le righe dell'elenco di Invoice: [{id, testo}] e i numeri delle tessere. */
    const righeInv = () => valuta("[...document.querySelectorAll('table.elenco-inv tbody tr')].map(r => ({ id: r.dataset.id, testo: r.innerText.replace(/\\s+/g, ' ').trim() }))");
    const tessere = () => valuta("[...document.querySelectorAll('.tessera-inv')].map(t => ({ et: t.querySelector('.et').textContent, num: t.querySelector('.num').textContent }))");
    const aspettaElenco = async () => { for (let i = 0; i < 40 && !(await valuta("!!document.querySelector('.tessera-inv') && !!document.querySelector('.contati-inv, .vuota-inv')")); i++) await aspetta(200); await aspetta(300); };

    await cdp('Runtime.enable');
    await cdp('Page.enable');
    await cdp('Emulation.setDeviceMetricsOverride', { width: 1440, height: 900, deviceScaleFactor: 1, mobile: false });
    await cdp('Page.navigate', { url: BASE + '/vuota' });
    await aspetta(400);
    await valuta("localStorage.setItem('wisper-visita-2', '1'); true");
    await entra('manuel@esempio.it');

    // ------------------------------------------------------------- 1. Il menu: Fatturazione col suo gruppo
    // 08/12/2026 (vendite.md §3, i punti di Manuel): la pagina Fatture non c'è più. Fatturazione = Vendite, Parcelle
    // pro-forma, Preventivi, Acquisti, Spese, Clienti e fornitori; Project management si chiama Lavoro e ha anche Ticket;
    // Altro non c'è più. I gruppi sono tendine (1.8.3): il clic apre e chiude le voci e non cambia pagina.
    let voci = await vociMenu();
    assert.deepEqual(voci, ['Dashboard', 'Fatturazione', 'Lavoro', 'Fiscalità', 'Calendario', 'Documenti', 'Previdenza', 'Impostazioni'],
      'il menu: ' + voci.join(', '));
    assert.deepEqual(await sottoMenu(), [], 'sulla Dashboard i gruppi sono chiusi');
    const fatt = "document.querySelector('[data-visita=nav-fatturazione]')";
    const primaDiFatt = await hashOra();
    assert.equal(await valuta(fatt + ".tagName + ' ' + " + fatt + ".getAttribute('aria-expanded') + ' ' + !!" + fatt + ".querySelector('.freccia-gruppo svg')"), 'BUTTON false true', 'Fatturazione è un pulsante chiuso con la freccia');
    await premi('[data-visita=nav-fatturazione]', 800);
    assert.equal(await hashOra(), primaDiFatt, 'il clic su Fatturazione non apre pagine');
    assert.equal(await valuta(fatt + ".getAttribute('aria-expanded')"), 'true');
    assert.equal(await valuta("getComputedStyle(" + fatt + ".querySelector('.freccia-gruppo')).transform !== 'none'"), true, 'la freccia girata in su');
    assert.equal(await valuta("document.querySelectorAll('#voci .voce-sotto.attiva').length + ' ' + " + fatt + ".classList.contains('attiva')"), '0 false', 'niente acceso nel gruppo: la pagina è fuori');
    const VOCI_FATT = ['Vendite', 'Parcelle pro-forma', 'Preventivi', 'Acquisti', 'Spese', 'Clienti e fornitori'];
    assert.deepEqual(await sottoMenu(), VOCI_FATT);
    assert.equal(await valuta("!!document.querySelector('[data-visita=nav-fatture], [data-visita=nav-altro]')"), false, 'niente Fatture né Altro');
    // Più gruppi aperti insieme: aprire Documenti non chiude Fatturazione.
    await premi('[data-visita=nav-documentale]', 800);
    assert.deepEqual(await sottoMenu(), VOCI_FATT.concat(['Documenti partita IVA', 'Immobili', 'Archivio documenti']));
    await premi('[data-visita=nav-documentale]', 800);
    await premi('[data-visita=nav-fatturazione]', 800);
    assert.deepEqual(await sottoMenu(), [], 'il secondo clic richiude');
    assert.equal(await valuta(fatt + ".getAttribute('aria-expanded')"), 'false');
    assert.equal(await hashOra(), primaDiFatt);
    await premi('[data-visita=nav-fatturazione]', 800);
    await premi('[data-visita=nav-vendite]', 1500);
    assert.equal(await hashOra(), '#invoice/vendite', 'Vendite');
    assert.equal(await valuta("document.querySelector('#voci .voce-sotto.attiva').dataset.nome"), 'Vendite');
    assert.equal(await valuta(fatt + ".classList.contains('attiva')"), false, 'col gruppo aperto si accende la voce, non il gruppo');
    // Richiuso su una sua pagina, si accende Fatturazione (la pagina è nascosta lì dentro).
    await premi('[data-visita=nav-fatturazione]', 800);
    assert.deepEqual(await sottoMenu(), []);
    assert.equal(await valuta(fatt + ".classList.contains('attiva')"), true, 'chiuso su Vendite, Fatturazione accesa');
    assert.equal(await hashOra(), '#invoice/vendite', 'richiudere non cambia pagina');
    await premi('[data-visita=nav-fatturazione]', 800);
    await foto('menu');
    // La pagina di prima porta a Vendite o ai Rapportini da fatturare (vendite.md §5).
    await vai('#fatturazione/fatture');
    assert.equal(await hashOra(), '#invoice/vendite', 'il vecchio indirizzo di Fatture porta a Vendite');
    await vai('#fatturazione');
    assert.equal(await hashOra(), '#rapportini', 'il vecchio Da fatturare porta ai Rapportini');
    // Documenti partita IVA non c'è ancora: mostra solo "Work in Progress".
    await premi('[data-visita=nav-documentale]', 800);
    await premi('[data-visita=nav-partita-iva]', 1500);
    assert.equal(await hashOra(), '#wip/partita-iva');
    assert.equal(await valuta("document.querySelector('#principale').innerText.trim()"), 'Work in Progress', 'solo Work in Progress');
    assert.equal(await valuta("document.querySelector('#voci .voce-sotto.attiva').dataset.nome"), 'Documenti partita IVA');
    // Clienti e fornitori ora sta in Fatturazione, Prodotti e servizi e Ticket in Lavoro.
    await vai('#clienti');
    assert.deepEqual(await sottoMenu(), VOCI_FATT, 'aperto solo il gruppo della pagina');
    assert.equal(await valuta("document.querySelector('#voci .voce-sotto.attiva').dataset.nome"), 'Clienti e fornitori');
    await premi('[data-visita=nav-gestione]', 800);
    await premi('[data-visita=nav-servizi]', 1500);
    assert.equal(await titolo(), 'Prodotti e servizi');
    assert.deepEqual(await sottoMenu(), ['Commesse', 'Progetti', 'Prodotti e servizi', 'Rapportini', 'Ticket'], 'Lavoro col Ticket');
    await premi('[data-visita=nav-ticket]', 1500);
    assert.equal(await hashOra(), '#ticket');
    // Su una voce sola i gruppi si richiudono da soli.
    await premi('[data-visita=nav-dashboard]', 1500);
    assert.deepEqual(await sottoMenu(), [], 'fuori dai gruppi le tendine si richiudono');
    // Col menu richiuso a icone le voci di un gruppo si aprono accanto, come un menu; la voce scelta apre la pagina.
    const primaIcone = await hashOra();
    await premi('#richiudi', 800);
    await premi('[data-visita=nav-fatturazione]', 800);
    assert.equal(await hashOra(), primaIcone, 'a icone il clic su Fatturazione non apre pagine');
    const accanto = await valuta("(() => { const m = document.querySelector('.menu'); const r = m.getBoundingClientRect(), v = " + fatt + ".getBoundingClientRect(); return [...m.querySelectorAll('button')].map(b => b.textContent).join(', ') + ' | ' + (r.left >= v.right) ; })()");
    assert.equal(accanto, VOCI_FATT.join(', ') + ' | true', 'le voci accanto alla voce');
    await foto('menu-icone');
    await valuta("[...document.querySelectorAll('.menu button')].find(b => b.textContent === 'Acquisti').click(); true");
    await aspetta(1500);
    assert.equal(await hashOra(), '#invoice/acquisti', 'Acquisti dal menu accanto');
    assert.equal(await valuta(fatt + ".classList.contains('attiva')"), true, 'a icone si accende Fatturazione');
    await premi('#richiudi', 800);
    assert.deepEqual(await sottoMenu(), VOCI_FATT, 'riaperto il menu, Fatturazione è aperta su Acquisti');
    assert.equal(await valuta("document.querySelector('#voci .voce-sotto.attiva').dataset.nome"), 'Acquisti');
    passo('menu: Dashboard, Fatturazione (' + VOCI_FATT.join(', ') + '), Lavoro (con Ticket), Fiscalità, Calendario, Documenti, Previdenza, Impostazioni; niente Fatture né Altro; i vecchi indirizzi portano a Vendite e ai Rapportini; i gruppi sono tendine; Documenti partita IVA è Work in Progress; a icone le voci si aprono accanto');

    // ------------------------------------------------------------- 2. Vendite: riepilogo, elenco, filtri
    await premi('[data-visita=nav-vendite]', 1500);
    await aspettaElenco();
    assert.equal(await hashOra(), '#invoice/vendite');
    assert.equal(await titolo(), 'Vendite');
    assert.deepEqual(await gialliPagina(), ['Importa XML'], 'un solo giallo: Importa XML');
    const vendite = await server('invoice?parte=vendite');
    assert.ok(vendite.ok && vendite.righe.length > 0, 'il server ha vendite di prova: ' + JSON.stringify(vendite).slice(0, 200));
    const t1 = await tessere();
    assert.equal(t1.length, 6, 'sei tessere');
    assert.equal(t1[0].et, 'Totale ' + vendite.anno);
    assert.equal(t1[0].num, C.euro(vendite.riepilogo.totale), 'il totale del server');
    assert.equal(t1[3].num, C.euro(vendite.riepilogo.fatto), 'incassato');
    assert.equal(t1[4].num, C.euro(vendite.riepilogo.daFare), 'da incassare');
    let righe = await righeInv();
    assert.equal(righe.length, vendite.righe.length, 'una riga per documento');
    const intestazioni = await valuta("[...document.querySelectorAll('table.elenco-inv th')].map(t => t.textContent)");
    assert.deepEqual(intestazioni, ['Tipo', 'Numero', 'Data', 'Cliente', 'ATECO', 'Imponibile', 'IVA', 'Totale', 'Incassata', 'Scadenza', 'Email', 'SdI', '']);
    await foto('vendite');
    // Il filtro dello stato e la ricerca vanno al server.
    const scadute = await server('invoice?parte=vendite&stato=scadute');
    await valuta("(() => { const s = [...document.querySelectorAll('.barra-inv, .filtri-inv select')].filter(x => x.tagName === 'SELECT' && [...x.options].some(o => o.value === 'scadute')).pop(); s.value = 'scadute'; s.dispatchEvent(new Event('change', { bubbles: true })); return true; })()");
    await aspetta(1200);
    righe = await righeInv();
    assert.equal(righe.length, scadute.righe.length, 'Scadute: le righe del server (' + scadute.righe.length + ')');
    await valuta("(() => { const s = [...document.querySelectorAll('.filtri-inv select')].filter(x => [...x.options].some(o => o.value === 'scadute')).pop(); s.value = s.options[0].value; s.dispatchEvent(new Event('change', { bubbles: true })); return true; })()");
    await aspetta(1200);
    const primo = vendite.righe[0];
    await metti('.filtri-inv input[type=search]', primo.numero);
    await aspetta(1200);
    righe = await righeInv();
    assert.ok(righe.length >= 1 && righe.every(r => r.testo.indexOf(primo.numero) >= 0), 'la ricerca del numero ' + primo.numero + ': ' + righe.map(r => r.testo.slice(0, 40)).join(' | '));
    await metti('.filtri-inv input[type=search]', '');
    await aspetta(1200);
    passo('Vendite: 6 tessere coi numeri del server (' + C.euro(vendite.riepilogo.totale) + '), ' + vendite.righe.length + ' documenti con le 12 colonne, filtro Scadute e ricerca per numero');

    // ------------------------------------------------------------- 3. Le notifiche SdI e i codici
    const conEventi = vendite.righe.find(r => r.sdi && r.sdi.eventi && r.sdi.eventi.length);
    assert.ok(conEventi, 'una vendita con le notifiche SdI');
    await premi('table.elenco-inv tr[data-id="' + conEventi.id + '"] .sdi-tondo', 900);
    let t = await testoFinestra();
    assert.ok(t.indexOf('Notifiche SdI') === 0 || /Notifiche SdI/.test(t), 'la finestra delle notifiche: ' + t.slice(0, 200));
    assert.equal(await valuta("[...document.querySelectorAll('.finestra .evento-sdi')].length"), conEventi.sdi.eventi.length, 'un evento per notifica');
    conEventi.sdi.eventi.forEach(e => assert.ok(t.indexOf(e.testo) >= 0, 'l\'evento «' + e.testo + '»'));
    assert.equal(await hashOra(), '#invoice/vendite', 'il clic sul codice non apre la fattura');
    await foto('sdi');
    await clicca('Codici SdI', '.finestra', 700);
    t = await testoFinestra();
    ['Privati (B2B e B2C)', 'Pubblica amministrazione', 'Acquisti', 'Consegnata', 'Decorrenza termini', 'Ricevuta'].forEach(x => assert.ok(t.indexOf(x) >= 0, 'la legenda ha «' + x + '»'));
    await foto('legenda');
    await clicca('Chiudi', '.finestra', 500);
    assert.equal(await finestre(), 0);
    passo('Notifiche SdI · ' + conEventi.numero + ': ' + conEventi.sdi.eventi.length + ' eventi, poi Codici SdI con la legenda, Chiudi');
    // 08/12/2026 (vendite.md §6): un clic sulla riga apre l'anteprima della fattura, una finestra sopra Vendite.
    await premi('table.elenco-inv tr[data-id="' + conEventi.id + '"] td.c-numero', 2500);
    assert.equal(await hashOra(), '#invoice/vendite', 'la riga non cambia pagina');
    for (let i = 0; i < 20 && !(await valuta("!!document.querySelector('.finestra.documento .mod-grande')")); i++) await aspetta(250);
    assert.ok(await valuta("!!document.querySelector('.finestra.documento .mod-grande')"), "l'anteprima col documento");
    assert.ok((await testoFinestra()).indexOf('Fattura n. ' + conEventi.numero) >= 0, "il titolo dell'anteprima: " + (await testoFinestra()).slice(0, 80));
    await premi('.finestra.documento .testa-f [aria-label=Chiudi]', 600);
    assert.equal(await finestre(), 0);
    // L'occhio fa lo stesso.
    await premi('table.elenco-inv tr[data-id="' + conEventi.id + '"] [data-azione=anteprima]', 2500);
    assert.ok(await valuta("!!document.querySelector('.finestra.documento')"), "l'occhio apre l'anteprima");
    await premi('.finestra.documento .testa-f [aria-label=Chiudi]', 600);
    passo("un clic sulla riga (o sull'occhio) apre l'anteprima della fattura " + conEventi.numero + ', senza cambiare pagina');

    // ------------------------------------------------------------- 4. Impostazioni: la PEC finta e le attività ATECO
    // 08/12/2026: Impostazioni fatture è una riga di Impostazioni › Studio e utenti; l'indirizzo di prima porta lì.
    await vai('#invoice/impostazioni');
    for (let i = 0; i < 30 && !(await valuta("!!document.querySelector('[data-zona=pec] [data-campo=indirizzo]')")); i++) await aspetta(200);
    assert.equal(await hashOra(), '#amministrazione/fatture');
    assert.equal(await titolo(), 'Impostazioni fatture');
    assert.deepEqual(await gialliPagina(), ['Salva']);
    assert.ok(PEC > 0, 'serve --pec <porta della PEC finta>');
    await premi('[data-zona=pec] [data-campo=acceso]', 300);
    await metti('[data-zona=pec] [data-campo=indirizzo]', 'studio.esempio@pec.example');
    await valuta("(() => { const s = document.querySelector('[data-zona=pec] [data-campo=fornitore]'); s.value = 'Altro'; s.dispatchEvent(new Event('change', { bubbles: true })); return true; })()");
    await aspetta(300);
    await metti('[data-zona=pec] [data-campo=server]', '127.0.0.1');
    await metti('[data-zona=pec] [data-campo=porta]', String(PEC));
    await metti('[data-zona=pec] [data-campo=password]', 'prova');
    await guardaAvvisi();
    await premi('[data-azione=prova-pec]', 2500);
    await avvisoCheDice(/Collegata: 2 messaggi nella posta in arrivo/);
    assert.equal((await server('pec')).pec.acceso, false, 'la prova non salva niente');
    await guardaAvvisi();
    await premi('[data-azione=salva-impostazioni-invoice]', 2000);
    await avvisoCheDice(/Impostazioni salvate/);
    const pec = (await server('pec')).pec;
    assert.equal(pec.acceso, true);
    assert.equal(pec.passwordSalvata, true);
    assert.equal(pec.server, '127.0.0.1');
    assert.ok(JSON.stringify(pec).indexOf('prova') < 0, 'la password non torna mai dal server');
    assert.equal(await valuta("document.querySelector('[data-zona=pec] [data-campo=password]').value"), '', 'il campo della password resta vuoto');
    assert.equal(await valuta("document.querySelector('[data-zona=pec] [data-campo=password]').placeholder"), 'già salvata');
    await guardaAvvisi();
    await premi('[data-azione=controlla-pec]', 3500);
    await avvisoCheDice(/2 fatture nuove/);
    const statoPec = await valuta("document.querySelector('[data-zona=stato-pec]').innerText");
    assert.match(statoPec, /Ultimo controllo oggi \d\d:\d\d · 2 fatture nuove/, 'lo stato della PEC: ' + statoPec);
    await foto('impostazioni');
    passo('Impostazioni: PEC finta (Altro, 127.0.0.1:' + PEC + '), Prova il collegamento senza salvare, Salva (password mai rimandata), Controlla adesso: "' + statoPec + '"');
    // Le attività: una sbagliata non si salva, una giusta sì.
    const attPrima = ((await server('anagrafiche')).impostazioni || {}).ATTIVITA_ATECO;
    await premi('[data-azione=aggiungi-ateco]', 400);
    await metti('[data-zona=ateco] input.cod-ateco', '7490');
    await metti('[data-zona=ateco] input.descr', 'Altre attività professionali ' + GIRO);
    await guardaAvvisi();
    await premi('[data-azione=salva-impostazioni-invoice]', 1200);
    await avvisoCheDice(/il codice ATECO si scrive così: 71\.12\.10/);
    await metti('[data-zona=ateco] input.cod-ateco', '74.90.99');
    await guardaAvvisi();
    await premi('[data-azione=salva-impostazioni-invoice]', 1800);
    await avvisoCheDice(/Impostazioni salvate/);
    const attDopo = ((await server('anagrafiche')).impostazioni || {}).ATTIVITA_ATECO;
    const lista = RR.attivitaDa(attDopo);
    assert.ok(lista.some(a => a.codice === '74.90.99' && a.descrizione.indexOf(GIRO) > 0), 'l\'attività sul server: ' + JSON.stringify(attDopo) + ' (prima ' + JSON.stringify(attPrima) + ')');
    passo('Attività ATECO: "7490" rifiutato con la frase giusta, "74.90.99" salvato (' + lista.length + ' attività)');

    // ------------------------------------------------------------- 5. Acquisti: le fatture arrivate dalla PEC
    // 08/12/2026: Impostazioni fatture sta in Impostazioni › Studio e utenti, quindi qui la tendina Fatturazione è chiusa.
    assert.equal(await valuta("document.querySelector('[data-visita=nav-fatturazione]').getAttribute('aria-expanded')"), 'false', 'su Impostazioni fatture è aperto Impostazioni, non Fatturazione');
    assert.equal(await valuta("document.querySelector('#voci .voce-sotto.attiva').dataset.nome"), 'Studio e utenti');
    await premi('[data-visita=nav-fatturazione]', 800);
    await premi('[data-visita=nav-acquisti]', 1500);
    await aspettaElenco();
    assert.equal(await titolo(), 'Acquisti');
    const acquisti = await server('invoice?parte=acquisti');
    const dallaPec = acquisti.righe.filter(r => r.arrivata === 'PEC');
    assert.equal(dallaPec.length, 2, 'le 2 fatture della PEC finta: ' + acquisti.righe.map(r => r.numero + ' ' + r.arrivata).join(', '));
    righe = await righeInv();
    assert.equal(righe.length, acquisti.righe.length);
    assert.equal(righe.filter(r => / PEC /.test(' ' + r.testo + ' ')).length, 2, 'la colonna Arrivata dice PEC');
    const t5 = await tessere();
    assert.equal(t5[0].num, C.euro(acquisti.riepilogo.totale));
    assert.equal(t5[3].et, 'Pagato');
    await foto('acquisti');
    passo('Acquisti: ' + acquisti.righe.length + ' documenti, 2 arrivati dalla PEC (colonna Arrivata), tessere dal server');

    // ------------------------------------------------------------- 6. Preventivi e Parcelle pro-forma
    await premi('[data-visita=nav-preventivi]', 1500);
    await aspettaElenco();
    assert.equal(await titolo(), 'Preventivi');
    assert.deepEqual(await gialliPagina(), ['Nuovo preventivo']);
    const prev = await server('invoice?parte=preventivi');
    assert.equal((await righeInv()).length, prev.righe.length);
    assert.equal((await tessere())[3].et, 'Accettati');
    await premi('[data-visita=nav-proforma]', 1500);
    await aspettaElenco();
    assert.equal(await titolo(), 'Parcelle pro-forma');
    assert.deepEqual(await gialliPagina(), ['Nuova parcella pro-forma'], 'il giallo delle parcelle pro-forma');
    const pro = await server('invoice?parte=proforma');
    const righePro = await righeInv();
    assert.equal(righePro.length, pro.righe.length);
    passo('Preventivi (' + prev.righe.length + ', giallo Nuovo preventivo) e Parcelle pro-forma (' + pro.righe.length + ') coi numeri del server');

    // ------------------------------------------------------------- 7. Il rapportino con le righe
    await vai('#rapportini');
    await clicca('Nuovo rapportino', '#principale', 1200);
    await metti('.finestra .zona-lavoro input[type=search]', 'Rossi');
    await aspetta(400);
    await valuta("(() => { const b = [...document.querySelectorAll('.finestra .zona-lavoro .scelta-card')].find(x => /Rossi Impianti/.test(x.textContent)); b.click(); return true; })()");
    await aspetta(700);
    await valuta("(() => { const b = [...document.querySelectorAll('.finestra .zona-lavoro .pillola')].find(x => x.textContent.trim().startsWith('26ST002')); if (b) b.click(); return true; })()");
    await aspetta(700);
    const proposte = await valuta("[...document.querySelectorAll('.finestra table.righe tbody tr')].map(t => ({ nome: t.querySelector('[data-campo=nome]').value, q: t.querySelector('[data-campo=quantita]').value, prezzo: (t.querySelector('[data-campo=prezzo]') || {}).value }))");
    assert.ok(proposte.length >= 1 && proposte.some(r => RR.genereRiga({ unita: 'Ore', nome: r.nome }) === 'ore' || /ore|consulenza/i.test(r.nome)), 'le righe proposte per Rossi: ' + JSON.stringify(proposte));
    assert.equal(await valuta(scriviInRiga('ore', 'quantita', '3,5')), true);
    assert.equal(await valuta(scriviInRiga('ore', 'prezzo', '45', true)), true);
    // 03/12/2026: Righe dettaglio, almeno tre righe pronte, niente Inserisci articolo né Spese sotto.
    assert.equal(await valuta("document.querySelector('.finestra [data-sezione=righe] h3').textContent"), 'Righe dettaglio');
    assert.ok(await valuta("document.querySelectorAll('.finestra table.righe tbody tr').length") >= 3, 'tre righe pronte');
    assert.equal(await valuta("!!document.querySelector('.finestra [data-azione=inserisci-articolo]')"), false, 'niente Inserisci articolo');
    assert.equal(await valuta("[...document.querySelectorAll('.finestra .zona-lavoro label')].some(l => /^(Spese|Di cosa)$/.test(l.textContent.trim()))"), false, 'niente Spese sotto');
    // Il codice di un servizio scritto in una riga vuota la riempie.
    const vuota = await valuta("[...document.querySelectorAll('.finestra table.righe tbody tr')].findIndex(t => !t.querySelector('[data-campo=nome]').value && !t.querySelector('[data-campo=codice]').value)");
    assert.ok(vuota >= 0, 'una riga vuota');
    await valuta("(() => { const i = document.querySelectorAll('.finestra table.righe tbody tr')[" + vuota + "].querySelector('[data-campo=codice]'); i.focus(); i.value = 'sop'; i.dispatchEvent(new Event('input', { bubbles: true })); i.dispatchEvent(new Event('change', { bubbles: true })); return true; })()");
    await aspetta(400);
    const dalCodice = await valuta("(() => { const t = document.querySelectorAll('.finestra table.righe tbody tr')[" + vuota + "]; return { codice: t.querySelector('[data-campo=codice]').value, nome: t.querySelector('[data-campo=nome]').value, fuoco: document.activeElement && document.activeElement.dataset.campo }; })()");
    assert.deepEqual(dalCodice, { codice: 'SOP', nome: 'Sopralluogo e rilievo', fuoco: 'quantita' }, 'il codice scritto è il servizio: ' + JSON.stringify(dalCodice));
    // La lente di un'altra riga vuota: Prodotti e servizi con la ricerca.
    await valuta("(() => { const t = [...document.querySelectorAll('.finestra table.righe tbody tr')].find(x => !x.querySelector('[data-campo=nome]').value); if (!t) [...document.querySelectorAll('.finestra [data-azione=nuova-riga]')][0].click(); return true; })()");
    await aspetta(300);
    await valuta("(() => { const t = [...document.querySelectorAll('.finestra table.righe tbody tr')].find(x => !x.querySelector('[data-campo=nome]').value); t.querySelector('[data-azione=lente]').click(); return true; })()");
    await aspetta(900);
    t = await testoFinestra();
    assert.match(t, /^Scegli il servizio della riga/, 'la finestra Prodotti e servizi della riga');
    await metti('.finestra-articolo input[type=search]', 'sopral');
    await aspetta(300);
    const trovati = await valuta("[...document.querySelectorAll('.finestra-articolo .scelta-articolo button')].map(b => b.innerText.replace(/\\s+/g, ' '))");
    assert.ok(trovati.length === 1 && /Sopralluogo/.test(trovati[0]), 'la ricerca trova il sopralluogo: ' + trovati.join(' | '));
    await foto('articolo');
    await premi('.finestra-articolo .scelta-articolo button', 600);
    assert.equal(await finestre(), 1, 'la scelta chiude la finestra');
    assert.equal(await valuta("document.activeElement && document.activeElement.dataset.campo"), 'quantita', 'il fuoco va sulla quantità della riga scelta');
    await valuta("(() => { const i = document.activeElement; i.value = '1'; i.dispatchEvent(new Event('input', { bubbles: true })); i.dispatchEvent(new Event('change', { bubbles: true })); return true; })()");
    await aspetta(300);
    await metti('.finestra textarea[data-campo=descrizione]', 'Collaudo delle partenze ' + GIRO);
    // I conti mentre si scrive, come regole-righe.js.
    const scritte = await valuta("[...document.querySelectorAll('.finestra table.righe tbody tr')].map(t => ({ nome: t.querySelector('[data-campo=nome]').value, quantita: t.querySelector('[data-campo=quantita]').value, unita: t.querySelector('[data-campo=unita]').value, prezzo: t.querySelector('[data-campo=prezzo]').value, sconto: t.querySelector('[data-campo=sconto]').value, aliquota: t.querySelector('[data-campo=aliquota]').value }))");
    const conteggio = RR.conti(scritte.map(r => ({ nome: r.nome, unita: r.unita, quantita: RR.leggiNumero(r.quantita), prezzo: RR.leggiNumero(r.prezzo), sconto: RR.leggiNumero(r.sconto) || 0, aliquota: Number(r.aliquota) })));
    const totali = await valuta("document.querySelector('.finestra .totali-righe').innerText.replace(/\\s+/g, ' ')");
    assert.ok(totali.indexOf('Tot. IE ' + C.euro(conteggio.totaleRighe)) >= 0 && totali.indexOf('Tot. IC ' + C.euro(conteggio.totaleConIva)) >= 0, 'i totali delle righe: ' + totali + ' (attesi ' + C.euro(conteggio.totaleRighe) + ' / ' + C.euro(conteggio.totaleConIva) + ')');
    await foto('rapportino');
    await guardaAvvisi();
    await clicca('Salva rapportino', '.finestra', 2000);
    await avvisoCheDice(/Salvato: RAP\/\d{4}\/\d{4}/);
    const salvato = (await server('rapportini')).rapportini.find(r => r.descrizione === 'Collaudo delle partenze ' + GIRO);
    assert.ok(salvato, 'il lavoro è sul server');
    const nomi = (salvato.righe || []).map(r => r.nome + ' ' + r.quantita);
    assert.ok((salvato.righe || []).some(r => /Sopralluogo/.test(r.nome) && Number(r.quantita) === 1), 'la riga del sopralluogo: ' + nomi.join(', '));
    assert.ok((salvato.righe || []).every(r => r.nome), 'le righe vuote non si salvano: ' + nomi.join(', '));
    assert.ok((salvato.righe || []).some(r => r.genere === 'ore' && Number(r.quantita) === 3.5), 'la riga delle ore: ' + nomi.join(', '));
    assert.equal(Number(salvato.oreTotali), 3.5, 'le ore di sempre rifatte dalle righe');
    assert.equal(Number(salvato.totale), conteggio.totaleRighe, 'il totale è la somma dei Tot. IE');
    passo('Rapportino per Rossi: Righe dettaglio con tre righe pronte, niente Inserisci articolo né Spese; righe proposte, ore 3,5, codice SOP scritto in una riga, lente (ricerca "sopral"), Tot. IE ' + C.euro(conteggio.totaleRighe) + ' e Tot. IC ' + C.euro(conteggio.totaleConIva) + '; salvato con le righe (' + nomi.join(', ') + ')');
    // Riaperto: le righe tornano come erano.
    await valuta("document.querySelectorAll('.pannello').forEach(p => p.remove()); true");
    await vai('#rapportini/elenco');
    await valuta(`(() => { const r = [...document.querySelectorAll('.tab .r[data-chiave]')].find(x => x.dataset.chiave === ${JSON.stringify(salvato.id)}); if (r) r.click(); return !!r; })()`);
    await aspetta(900);
    await clicca('Modifica', '.pannello', 1200);
    const riaperte = await valuta("[...document.querySelectorAll('.finestra table.righe tbody tr')].map(t => t.querySelector('[data-campo=nome]').value + ' ' + t.querySelector('[data-campo=quantita]').value)");
    (salvato.righe || []).forEach(r => assert.ok(riaperte.indexOf(r.nome + ' ' + RR.scriviNumero(r.quantita)) >= 0, 'riaperta la riga ' + r.nome + ': ' + riaperte.join(' | ')));
    await clicca('Annulla', '.finestra', 600);
    passo('Riaperto con Modifica: le stesse righe (' + riaperte.join(', ') + ')');

    // ------------------------------------------------------------- 8. Il collaboratore: Fatturazione coi suoi pezzi, righe senza prezzi
    await entra('marco@esempio.it');
    voci = await vociMenu();
    assert.ok(voci.indexOf('Fatturazione') > 0, 'Marco vede Fatturazione: ' + voci.join(', '));
    const primaMarco = await hashOra();
    await premi('[data-visita=nav-fatturazione]', 1500);
    const sottoMarco = await sottoMenu();
    // 08/12/2026: senza fatture né soldi, nel gruppo restano Spese e Clienti e fornitori.
    assert.deepEqual(sottoMarco, ['Spese', 'Clienti e fornitori'], 'il gruppo di Marco: ' + sottoMarco.join(', '));
    assert.equal(await hashOra(), primaMarco, 'anche per Marco il gruppo apre solo la tendina');
    await vai('#invoice/vendite');
    assert.match(await valuta("document.querySelector('#principale').innerText"), /Non hai il permesso/);
    assert.equal((await server('invoice?parte=vendite')).permesso, false, 'il server dice no');
    await vai('#rapportini');
    await clicca('Nuovo rapportino', '#principale', 1200);
    // Un cliente senza progetto obbligatorio (Elettrodinamica lo vuole).
    const sceltoMarco = await valuta("(() => { const b = [...document.querySelectorAll('.finestra .zona-lavoro .scelta-card')].find(x => !/Elettrodinamica/.test(x.textContent)); if (!b) return ''; b.click(); return b.textContent.replace(/\\s+/g, ' ').trim(); })()");
    assert.ok(sceltoMarco, 'un cliente per Marco');
    await aspetta(800);
    const testate = await valuta("[...document.querySelectorAll('.finestra table.righe thead th')].map(t => t.textContent)");
    assert.ok(testate.indexOf('Unitario €') < 0 && testate.indexOf('Tot. IE €') < 0 && testate.indexOf('Tot. IC €') < 0, 'senza i soldi niente prezzi: ' + testate.join(', '));
    assert.equal(await valuta("!!document.querySelector('.finestra .totali-righe')"), false, 'e niente totali');
    assert.equal(await valuta(scriviInRiga('ore', 'quantita', '2')), true);
    await metti('.finestra textarea[data-campo=descrizione]', 'Cablaggio di Marco ' + GIRO);
    await guardaAvvisi();
    await clicca('Salva rapportino', '.finestra', 2000);
    await avvisoCheDice(/Salvato: RAP\/\d{4}\/\d{4}/);
    const diMarco = (await server('rapportini')).rapportini.find(r => r.descrizione === 'Cablaggio di Marco ' + GIRO);
    assert.ok(diMarco && (diMarco.righe || []).some(r => r.genere === 'ore' && Number(r.quantita) === 2), 'il lavoro di Marco con la riga delle ore: ' + JSON.stringify(diMarco && diMarco.righe));
    passo('Marco (collaboratore): Fatturazione con ' + sottoMarco.join(', ') + ', niente Vendite (pagina e server), righe senza prezzi né totali; salvato con le ore');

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
