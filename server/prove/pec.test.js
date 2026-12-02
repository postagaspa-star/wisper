/*
 * 1.8.0 (02/12/2026, docs/gestionale/invoice.md §5): gli acquisti dalla PEC.
 *
 * Andrea: "Per ora dalla PEC, da sola, poi valuteremo anche il canale SDI diretto". Qui: la busta della PEC (MIME), il
 * client IMAP contro il server finto (in chiaro, solo in prova), il giro (fatture nuove, notifiche, doppioni, posta che
 * non e' dello SDI, dove era arrivato), l'errore che ferma il giro per un'ora, la password mai nel database, nel
 * registro o nelle risposte. Fatture, caselle e password sono inventate.
 *   node --test server/prove/
 */
'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { serverDiProva, giornoDeiPrototipi } = require('./aiuto');
const { avviaImapFinto, messaggioPec, metadati } = require('./imap-finto');
const { leggiMessaggio, parametri, decodificaParole } = require('../src/pec/mime');
const { Imap, quotata, dataImap } = require('../src/pec/imap');

giornoDeiPrototipi();

const XML = path.join(__dirname, 'xml');
const xml = nome => fs.readFileSync(path.join(XML, nome));
const PASSWORD = 'Prova"Pec\\2026';
const ok = r => { assert.equal(r.ok, true, JSON.stringify(r).slice(0, 400)); return r; };

// ------------------------------------------------------------------ la busta e il protocollo, da soli

test('la busta della PEC: il messaggio dello SDI dentro postacert.eml, i suoi allegati, gli oggetti codificati', () => {
  const buf = messaggioPec({ allegati: [{ nome: 'IT09988776655_0A1B2.xml.p7m', dati: xml('IT09988776655_0A1B2.xml.p7m') }, { nome: 'IT09988776655_0A1B2_MT_001.xml', dati: metadati('IT09988776655_0A1B2.xml.p7m', '987654321') }] });
  const m = leggiMessaggio(buf);
  assert.deepEqual(m.messaggi.map(x => x.da), ['"Per conto di: sdi01@pec.fatturapa.it" <posta-certificata@pec.example>', 'sdi01@pec.fatturapa.it']);
  assert.equal(m.messaggi[0].oggetto, 'POSTA CERTIFICATA: Invio File 123456789');
  assert.deepEqual(m.allegati.map(a => [a.nome, a.dentro]), [['daticert.xml', 0], ['IT09988776655_0A1B2.xml.p7m', 1], ['IT09988776655_0A1B2_MT_001.xml', 1], ['smime.p7s', 0]]);
  assert.ok(m.allegati[1].dati.equals(xml('IT09988776655_0A1B2.xml.p7m')), 'la fattura com\'era, byte per byte');
  // Nomi dei file: RFC 2231 (anche spezzati) e RFC 2047.
  assert.equal(parametri('attachment; filename*=utf-8\'\'fattura%20n%C2%B01.xml').parametri.filename, 'fattura n°1.xml');
  assert.equal(parametri('attachment; filename*0*=utf-8\'\'IT0%31; filename*1=_002.xml').parametri.filename, 'IT01_002.xml');
  assert.equal(parametri('application/xml; name="=?utf-8?B?ZmF0dHVyYS54bWw=?="').parametri.name, 'fattura.xml');
  assert.equal(decodificaParole('=?iso-8859-1?Q?Citt=E0_di_prova?='), 'Città di prova');
});

test('IMAP: le stringhe fra virgolette, la data di SEARCH, il server che non accetta la password', async () => {
  assert.equal(quotata('a"b\\c'), '"a\\"b\\\\c"');
  assert.throws(() => quotata('a\r\nb'));
  assert.equal(dataImap('2025-01-01'), '1-Jan-2025');
  const finto = await avviaImapFinto({ utente: 'studio.esempio@pec.example', password: PASSWORD });
  try {
    const imap = new Imap({ host: '127.0.0.1', porta: finto.porta, tls: false, attesaMs: 3000 });
    await imap.connetti();
    await assert.rejects(imap.login('studio.esempio@pec.example', 'sbagliata'), /La PEC non accetta indirizzo e password/);
    await imap.login('studio.esempio@pec.example', PASSWORD);
    finto.aggiungi('Subject: uno\r\n\r\nciao', '2026-10-01');
    const c = await imap.apri('INBOX');
    assert.deepEqual(c, { uidvalidity: '1001', esistono: 1 });
    assert.deepEqual(await imap.cerca('SINCE 1-Jan-2025'), [1]);
    assert.equal((await imap.messaggio(1)).toString(), 'Subject: uno\r\n\r\nciao');
    await imap.esci();
    assert.ok(!finto.comandi.some(x => /PASSWORD|sbagliata/i.test(x)), 'la password non resta nei comandi registrati');
  } finally {
    await finto.ferma();
  }
});

// ------------------------------------------------------------------ dentro il server

let s;
let w;
let manuel;
let marco;
let finto;
test.before(async () => {
  s = await serverDiProva();
  w = s.wisper;
  manuel = await s.come('manuel@esempio.it');
  marco = await s.come('marco@esempio.it');
  finto = await avviaImapFinto({ utente: 'studio.esempio@pec.example', password: PASSWORD });
});
test.after(async () => {
  await finto.ferma();
  s.ferma();
});

const collega = () => manuel('salvaPec', { acceso: true, indirizzo: 'studio.esempio@pec.example', server: '127.0.0.1', porta: finto.porta, password: PASSWORD });

test('collegare la PEC: la prova, il salvataggio; la password solo nel file pec-accesso, mai nel database o nelle risposte', async () => {
  assert.equal((await manuel('salvaPec', { acceso: true, indirizzo: 'studio', server: '127.0.0.1', porta: finto.porta, password: 'x' })).errore, 'Indirizzo PEC: scrivilo per intero, come studio@pec.it');
  assert.equal((await manuel('salvaPec', { acceso: true, indirizzo: 'studio.esempio@pec.example', server: 'non un server', porta: 993, password: 'x' })).errore, 'Server: scrivi il nome del server della PEC, come imaps.pec.aruba.it');
  assert.equal((await manuel('salvaPec', { acceso: true, indirizzo: 'studio.esempio@pec.example', server: '127.0.0.1', porta: finto.porta })).errore, 'Scrivi la password della PEC');
  // Aruba e Legalmail: server e porta da soli.
  const aruba = ok(await manuel('salvaPec', { acceso: false, fornitore: 'Aruba', indirizzo: 'studio.esempio@pec.example' })).pec;
  assert.deepEqual([aruba.server, aruba.porta, aruba.fornitore], ['imaps.pec.aruba.it', 993, 'Aruba']);
  assert.equal((await manuel('provaPec', { indirizzo: 'studio.esempio@pec.example', server: '127.0.0.1', porta: finto.porta, password: 'sbagliata' })).errore, 'La PEC non accetta indirizzo e password');
  finto.aggiungi('Subject: posta di prima\r\n\r\nniente', '2024-06-01');
  assert.equal(ok(await manuel('provaPec', { indirizzo: 'studio.esempio@pec.example', server: '127.0.0.1', porta: finto.porta, password: PASSWORD })).testo, 'Collegata: 1 messaggio nella posta in arrivo');
  const r = ok(await collega());
  assert.deepEqual([r.pec.acceso, r.pec.passwordSalvata, r.pec.fornitore, r.pec.indirizzo], [true, true, 'Altro', 'studio.esempio@pec.example']);
  assert.ok(!JSON.stringify(r).includes('Prova'), 'la password non torna indietro');
  assert.ok(!JSON.stringify(ok(await manuel('pec'))).includes('Prova'));
  // Nel file pec-accesso e basta.
  assert.equal(JSON.parse(fs.readFileSync(path.join(w.dati, 'pec-accesso'), 'utf8')).password, PASSWORD);
  for (const t of w.db.righe("SELECT name FROM sqlite_master WHERE type = 'table'").map(x => x.name)) {
    const testo = JSON.stringify(w.db.righe('SELECT * FROM ' + t));
    assert.ok(!testo.includes('Prova"Pec') && !testo.includes('Prova\\"Pec'), 'la password nella tabella ' + t);
  }
  // Il collaboratore non la vede ne' la cambia.
  assert.equal((await marco('pec')).ok, false);
  assert.equal((await marco('salvaPec', { acceso: false })).ok, false);
});

test('il giro: le fatture dello SDI diventano ricevute "dalla PEC", le notifiche si scrivono, il resto della posta no', async () => {
  // Una fattura di un fornitore coi metadati, una seconda fattura (un professionista con la ritenuta), la ricevuta di
  // consegna di una fattura dello studio, una mail qualunque con un XML (non dallo SDI: si lascia stare).
  finto.aggiungi(messaggioPec({ allegati: [{ nome: 'IT09988776655_0A1B2.xml.p7m', dati: xml('IT09988776655_0A1B2.xml.p7m') }, { nome: 'IT09988776655_0A1B2_MT_001.xml', dati: metadati('IT09988776655_0A1B2.xml.p7m', '987654321') }], data: '2026-10-20' }), '2026-10-20');
  finto.aggiungi(messaggioPec({ allegati: [{ nome: 'IT01122334459_00015.xml', dati: xml('IT01122334459_00015.xml') }], data: '2026-10-21' }), '2026-10-21');
  finto.aggiungi(messaggioPec({ allegati: [{ nome: 'IT00000000000_00045_RC_001.xml', dati: xml('IT00000000000_00045_RC_001.xml') }], oggetto: 'Ricevuta di consegna 111111111', data: '2026-10-21' }), '2026-10-21');
  finto.aggiungi(messaggioPec({ da: 'qualcuno@pec.example', allegati: [{ nome: 'IT09988776655_0A1B3.xml', dati: xml('IT01122334459_00015.xml') }], data: '2026-10-21' }), '2026-10-21');
  const r = ok(await manuel('controllaPec'));
  assert.deepEqual([r.nuove, r.notifiche], [2, 1]);
  // La mail qualunque e' "non dello SDI"; quella del 2024 non si guarda nemmeno (la prima volta: dal 1 gennaio 2025).
  assert.equal(r.testo, '2 fatture nuove · 1 messaggio non dello SDI lasciato stare');
  assert.ok(!finto.comandi.some(c => c === 'UID FETCH 1 (UID BODY.PEEK[])'));
  // Le ricevute: arrivate dalla PEC, con l'XML com'era; la colonna SdI con la ricezione e l'identificativo.
  const acquisti = ok(await manuel('invoice', { parte: 'acquisti' })).righe;
  const comel = acquisti.find(x => x.numero === '1301');
  assert.deepEqual([comel.arrivata, comel.soggetto, comel.totale], ['PEC', 'Comel Forniture Elettriche', 117.58]);
  assert.deepEqual(comel.sdi.eventi.map(e => [e.codice, e.colore, e.testo]), [['RIC', 'verde', 'Ricevuta dallo SDI (identificativo 987654321)'], ['', '', 'Arrivata in Wisper dalla PEC']]);
  const riga = w.db.riga("SELECT * FROM fatture_ricevute WHERE numero = '1301'");
  assert.deepEqual([riga.arrivata_da, riga.origine, riga.nome_file_sdi], ['pec', 'xml', 'IT09988776655_0A1B2.xml.p7m']);
  assert.ok(riga.file_id && riga.arrivata_il.startsWith('2026-10-20T'));
  assert.ok(acquisti.find(x => x.numero === '15' && x.arrivata === 'PEC'));
  // La ricevuta di consegna della 45/2026: nella finestra Notifiche SdI della vendita.
  const v45 = ok(await manuel('invoice', { parte: 'vendite' })).righe.find(x => x.numero === '45/2026');
  assert.deepEqual(v45.sdi.eventi.filter(e => e.codice).map(e => e.codice), ['RC']);
  assert.equal(w.db.riga("SELECT origine FROM notifiche_sdi WHERE codice = 'RC'").origine, 'pec');
  // La casella non si tocca: niente STORE, niente EXPUNGE, i messaggi letti con BODY.PEEK in sola lettura.
  assert.ok(finto.comandi.every(c => !/STORE|EXPUNGE|COPY|MOVE|DELETE/i.test(c)));
  assert.ok(finto.comandi.some(c => /^EXAMINE/i.test(c)) && finto.comandi.filter(c => /BODY/i.test(c)).every(c => /BODY\.PEEK\[\]/.test(c)));
  // Lo stato: ultimo controllo, quante nuove; una riga negli accessi.
  const p = ok(await manuel('pec')).pec;
  assert.deepEqual([p.esito, p.errore, p.nuove, p.nuoveTotale], ['ok', '', 2, 2]);
  assert.ok(w.db.riga("SELECT id FROM accessi WHERE azione = 'giroPec' AND esito LIKE 'ok:%'"));
});

test('il giro dopo: solo i messaggi nuovi; la stessa fattura due volte non fa due ricevute', async () => {
  const prima = w.db.riga('SELECT COUNT(*) n FROM fatture_ricevute').n;
  const r = ok(await manuel('controllaPec'));
  assert.deepEqual([r.nuove, r.notifiche, r.testo], [0, 0, 'Nessuna fattura nuova']);
  // Lo stesso messaggio arriva di nuovo (succede, coi rinvii): la ricevuta c'e' gia'.
  finto.aggiungi(messaggioPec({ allegati: [{ nome: 'IT09988776655_0A1B2.xml.p7m', dati: xml('IT09988776655_0A1B2.xml.p7m') }], data: '2026-10-22' }), '2026-10-22');
  assert.equal(ok(await manuel('controllaPec')).nuove, 0);
  assert.equal(w.db.riga('SELECT COUNT(*) n FROM fatture_ricevute').n, prima);
  assert.equal(w.rigaPec().ultimo_uid, 6);
});

test('un errore (la password cambiata) ferma il giro per un\'ora, si vede nelle Impostazioni e nella Dashboard', async () => {
  finto.imposta({ password: 'cambiata' });
  const r = await manuel('controllaPec');
  assert.deepEqual([r.ok, r.errore], [false, 'La PEC non accetta indirizzo e password']);
  const p = ok(await manuel('pec')).pec;
  assert.deepEqual([p.esito, p.errore], ['errore', 'La PEC non accetta indirizzo e password']);
  assert.ok(p.fermoFinoA > p.ultimoGiro);
  // Il giro automatico aspetta; "Controlla adesso" prova lo stesso.
  assert.equal((await w.giroPec()).motivo, 'in pausa');
  const dash = ok(await manuel('dashboard', {}));
  assert.ok(JSON.stringify(dash).includes('La PEC non si legge'), 'nella Dashboard del titolare');
  assert.ok(w.db.riga("SELECT id FROM accessi WHERE azione = 'giroPec' AND esito = 'errore'"));
  // La password nuova scritta di nuovo: la pausa finisce, si riparte da dove era arrivato.
  finto.imposta({ password: PASSWORD });
  ok(await collega());
  assert.equal(ok(await manuel('pec')).pec.errore, '');
  assert.equal(ok(await manuel('controllaPec')).nuove, 0);
  // Invoice spenta in Amministrazione › Funzioni: il giro non legge la casella; riaccesa, riparte.
  ok(await manuel('salvaFunzioni', { modulo: 'fatturazione', accesa: false }));
  assert.equal((await w.giroPec({ subito: true })).motivo, 'funzione spenta');
  ok(await manuel('salvaFunzioni', { modulo: 'fatturazione', accesa: true }));
  assert.equal((await w.giroPec({ subito: true })).motivo, undefined);
});

test('scollegare: la password si cancella, il giro si ferma; in casa vera la connessione e\' sempre su TLS', async () => {
  const r = ok(await manuel('scollegaPec')).pec;
  assert.deepEqual([r.acceso, r.passwordSalvata], [false, false]);
  assert.equal(fs.existsSync(path.join(w.dati, 'pec-accesso')), false);
  assert.equal((await manuel('controllaPec')).errore, 'La PEC non è collegata: accendila in Invoice › Impostazioni');
  assert.equal((await w.giroPec()).motivo, 'spenta');
  // Fuori dalle prove anche 127.0.0.1 va su TLS.
  const prova = w.prova;
  w.prova = false;
  try {
    assert.equal(w.imapPec({ server: '127.0.0.1', porta: 993 }).tls, true);
  } finally {
    w.prova = prova;
  }
  assert.equal(w.imapPec({ server: '127.0.0.1', porta: 993 }).tls, false);
  assert.equal(w.imapPec({ server: 'imaps.pec.aruba.it', porta: 993 }).tls, true);
});
