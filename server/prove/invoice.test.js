/*
 * 1.8.0 (02/12/2026, docs/gestionale/invoice.md §3, §4, §6): le pagine di Invoice (Vendite, Acquisti, Preventivi,
 * Parcelle pro-forma) col riepilogo e l'elenco, la colonna SdI con le notifiche importate, le attivita' ATECO.
 *
 * Andrea: "prima ci deve essere un riassunto dei dati più importanti, e subito sotto un elenco [...] una colonna
 * chiamata Sdi: quella dovrà aprire un pop-up". Fatture, clienti e notifiche sono d'esempio (prove/xml e qui).
 *   node --test server/prove/
 */
'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { serverDiProva, giornoDeiPrototipi } = require('./aiuto');

giornoDeiPrototipi();

const XML = path.join(__dirname, 'xml');
const file = nome => ({ nome, base64: fs.readFileSync(path.join(XML, nome)).toString('base64') });
const scritto = (nome, xml) => ({ nome, base64: Buffer.from(xml, 'utf8').toString('base64') });
const NS = 'xmlns:types="http://www.fatturapa.gov.it/sdi/messaggi/v1.0" versione="1.0"';

const ok = r => { assert.equal(r.ok, true, JSON.stringify(r).slice(0, 400)); return r; };
const cent = n => Math.round(n * 100) / 100;

let s;
let manuel;
let marco;
test.before(async () => {
  s = await serverDiProva();
  manuel = await s.come('manuel@esempio.it');
  marco = await s.come('marco@esempio.it');
});
test.after(() => s.ferma());

/** Il riepilogo torna con l'elenco intero dell'anno. */
function controllaRiepilogo(r) {
  const k = r.riepilogo;
  assert.equal(k.n, r.righe.length);
  assert.equal(k.totale, cent(r.righe.reduce((t, x) => t + x.totale, 0)));
  assert.equal(k.imponibile, cent(r.righe.reduce((t, x) => t + x.imponibile, 0)));
  assert.equal(k.base, cent(k.fatto + k.daFare));
  assert.equal(k.percentuale, k.base > 0 ? Math.round(k.fatto / k.base * 10000) / 100 : 0);
  assert.equal(k.percentualeDaFare, k.base > 0 ? Math.round(k.daFare / k.base * 10000) / 100 : 0);
  // Le date dalla piu' recente.
  const date = r.righe.map(x => x.data);
  assert.deepEqual(date, date.slice().sort().reverse());
}

test('Vendite: il riepilogo dell\'anno, l\'elenco con stato, scadenza, etichetta e la colonna SdI; i filtri cambiano solo l\'elenco', async () => {
  const r = ok(await manuel('invoice', { parte: 'vendite' }));
  assert.deepEqual([r.parte, r.anno, r.anni], ['vendite', '2026', ['2026']]);
  controllaRiepilogo(r);
  const n45 = r.righe.find(x => x.numero === '45/2026');
  assert.deepEqual([n45.tipoNome, n45.soggetto, n45.etichetta, n45.stato, n45.statoTesto, n45.scadenza], ['Fattura', 'Rossi Impianti Srl', 'AZ', 'da_incassare', 'Da incassare', '2026-11-18']);
  // L'esito di prima della 1.8.0 (segnato sulla fattura, senza la notifica): RC verde. Ha solo il giorno (19/10), e
  // gli eventi vanno in ordine di tempo: prima dell'XML importato il 20/10.
  assert.deepEqual([n45.sdi.codice, n45.sdi.colore], ['RC', 'verde']);
  assert.deepEqual(n45.sdi.eventi.map(e => e.codice), ['RC', '']);
  // I filtri: lo stato, il testo (cliente, numero, oggetto). Il riepilogo resta quello dell'anno.
  const scadute = ok(await manuel('invoice', { parte: 'vendite', stato: 'scaduta' }));
  assert.deepEqual(scadute.righe.map(x => x.numero), ['39/2026']);
  assert.deepEqual(scadute.riepilogo, r.riepilogo);
  assert.deepEqual(ok(await manuel('invoice', { parte: 'vendite', testo: 'elettrodinamica' })).righe.map(x => x.numero), ['38/2026']);
  assert.deepEqual(ok(await manuel('invoice', { parte: 'vendite', idSoggetto: 'C002' })).righe.map(x => x.numero), ['45/2026', '39/2026']);
  assert.deepEqual(ok(await manuel('invoice', { parte: 'vendite', anno: '2025' })).righe, []);
});

test('le notifiche dello SDI importate: RC, esito EC02 dell\'ufficio, decorrenza termini, scarto dell\'esito; una volta sola', async () => {
  const notifiche = [
    file('IT00000000000_00045_RC_001.xml'),
    scritto('IT00000000000_00045_NE_001.xml', `<types:NotificaEsito ${NS}><IdentificativoSdI>111111111</IdentificativoSdI><NomeFile>IT00000000000_00045.xml</NomeFile>
      <EsitoCommittente><Esito>EC02</Esito><Descrizione>Manca il codice CIG</Descrizione></EsitoCommittente></types:NotificaEsito>`),
    scritto('IT00000000000_00045_SE_001.xml', `<types:ScartoEsitoCommittente ${NS}><IdentificativoSdI>111111111</IdentificativoSdI><Scarto>EN01</Scarto></types:ScartoEsitoCommittente>`),
    scritto('IT00000000000_09999_DT_001.xml', `<types:NotificaDecorrenzaTermini ${NS}><IdentificativoSdI>999</IdentificativoSdI><NomeFile>IT00000000000_09999.xml</NomeFile></types:NotificaDecorrenzaTermini>`),
  ];
  const l = ok(await manuel('leggiXml', { file: notifiche }));
  const per = n => l.documenti.find(d => d.nomeFile === n);
  const ne = per('IT00000000000_00045_NE_001.xml');
  assert.deepEqual([ne.tipo, ne.codice, ne.esito, ne.proposta.azione, ne.proposta.idFattura], ['notifica', 'NE', 'EC02', 'abbina', 13]);
  assert.deepEqual(ne.avvisi, ['L\'ufficio ha rifiutato la fattura 45/2026: di solito si fa una nota di credito e una fattura nuova']);
  // Lo scarto dell'esito non ha il nome del file: si ritrova con l'identificativo SdI (quello dell'RC, gia' nel database? no,
  // l'RC e' nella stessa lettura: si abbina alla conferma, dopo l'RC).
  const dt = per('IT00000000000_09999_DT_001.xml');
  assert.deepEqual([dt.proposta.azione, dt.avvisi], ['salta', ['Notifica per un file che Wisper non ha']]);
  const scelte = l.documenti.map(d => ({ chiave: d.chiave, azione: 'abbina' }));
  const c = ok(await manuel('confermaXml', { idLettura: l.idLettura, scelte }));
  assert.deepEqual([c.conteggi.esiti, c.conteggi.notifiche, c.conteggi.saltate], [1, 2, 1]);
  const riga = ok(await manuel('invoice', { parte: 'vendite' })).righe.find(x => x.numero === '45/2026');
  // In ordine di tempo: l'RC del 19/10 prima dell'XML importato il 20/10, poi le notifiche arrivate oggi.
  assert.deepEqual(riga.sdi.eventi.map(e => [e.codice, e.esito, e.colore]), [['RC', '', 'verde'], ['', '', ''], ['NE', 'EC02', 'rosso'], ['SE', '', 'rosso']]);
  assert.deepEqual([riga.sdi.codice, riga.sdi.colore], ['SE', 'rosso']);
  assert.equal(riga.sdi.eventi[0].quando, '2026-10-19T10:05:00');
  assert.equal(riga.sdi.eventi[2].testo, 'Rifiutata dall\'ufficio (EC02): Manca il codice CIG');
  assert.equal(riga.sdi.eventi[3].testo, 'Esito scartato dallo SDI: EN01');
  // Gli stessi file un'altra volta: niente righe nuove.
  const di = ok(await manuel('leggiXml', { file: notifiche.slice(1, 3) }));
  const c2 = ok(await manuel('confermaXml', { idLettura: di.idLettura, scelte: di.documenti.map(d => ({ chiave: d.chiave, azione: 'abbina' })) }));
  assert.equal(c2.conteggi.notifiche, 0);
  assert.equal(s.wisper.db.riga('SELECT COUNT(*) n FROM notifiche_sdi WHERE fattura_id = 13').n, 3);
});

test('Acquisti: l\'elenco delle fatture ricevute, da dove sono arrivate, la colonna SdI degli XML', async () => {
  const l = ok(await manuel('leggiXml', { file: [file('IT09988776655_0A1B2.xml.p7m')] }));
  ok(await manuel('confermaXml', { idLettura: l.idLettura, scelte: [{ chiave: l.documenti[0].chiave, azione: 'nuova' }] }));
  const r = ok(await manuel('invoice', { parte: 'acquisti' }));
  controllaRiepilogo(r);
  const comel = r.righe.find(x => x.numero === '1301');
  assert.deepEqual([comel.soggetto, comel.arrivata, comel.stato, comel.totale], ['Comel Forniture Elettriche', 'XML', 'da_pagare', 117.58]);
  assert.deepEqual(comel.sdi.eventi.map(e => [e.codice, e.testo]), [['', 'XML importato in Wisper']]);
  const aMano = r.righe.find(x => x.numero === 'A/233');
  assert.deepEqual([aMano.arrivata, aMano.sdi], ['A mano', null]);
  const pagate = ok(await manuel('invoice', { parte: 'acquisti', stato: 'pagate' })).righe;
  assert.ok(pagate.some(x => x.numero === '12') && pagate.every(x => x.stato === 'pagata'));
  assert.deepEqual(ok(await manuel('invoice', { parte: 'acquisti', stato: 'pagata' })).righe, pagate);
});

test('Preventivi e Parcelle pro-forma: riepilogo ed elenco, niente colonna SdI; chi non le vede non le legge', async () => {
  const p = ok(await manuel('invoice', { parte: 'preventivi' }));
  controllaRiepilogo(p);
  assert.ok(p.righe.every(x => x.sdi === null && x.tipoNome === 'Preventivo'));
  assert.deepEqual(p.righe.find(x => x.numero === 'PR/2026/007').statoTesto, 'Scaduto');
  assert.ok(p.righe.find(x => x.numero === 'PR/2026/014').email.il);
  const f = ok(await manuel('invoice', { parte: 'proforma' }));
  controllaRiepilogo(f);
  // 1.10.0 (vendite.md §4.3-4.5): fra le pro-forma solo le bozze; la W-14, fatturata (passata a FlexTax) e gia' pagata, sta in Vendite.
  assert.deepEqual(f.righe.map(x => [x.numero, x.tipoNome, x.statoTesto]), [['W-15', 'Parcella pro-forma', 'Da mandare']]);
  const w14 = ok(await manuel('invoice', { parte: 'vendite' })).righe.find(x => x.numero === 'W-14');
  assert.deepEqual([w14.inAttesaXml, w14.stato, w14.tipoNome], [true, 'incassata', 'Fattura']);
  assert.ok(ok(await manuel('invoice', { parte: 'vendite' })).righe.filter(x => x.numero !== 'W-14').every(x => x.inAttesaXml === false));
  assert.equal((await manuel('invoice', { parte: 'altro' })).ok, false);
  // Il collaboratore non vede fatture ne' preventivi.
  const v = await marco('invoice', { parte: 'vendite' });
  assert.deepEqual([v.ok, v.errore], [false, 'Non hai il permesso per vedere le fatture: chiedi al titolare']);
  assert.equal((await marco('invoice', { parte: 'preventivi' })).errore, 'Non hai il permesso per vedere i preventivi: chiedi al titolare');
});

test('le attivita\' ATECO dello studio: il formato, niente doppioni; la prima va nelle righe nuove dei lavori', async () => {
  assert.equal((await manuel('salvaAttivitaAteco', { attivita: [{ codice: '7112', descrizione: 'x' }] })).errore, 'Attività 1: il codice ATECO si scrive così: 71.12.10');
  assert.equal((await manuel('salvaAttivitaAteco', { attivita: [{ codice: '71.12.10' }, { codice: '71.12.10' }] })).errore, 'Il codice 71.12.10 c\'è due volte');
  const a = ok(await manuel('salvaAttivitaAteco', { attivita: [{ codice: '71.12.10', descrizione: 'Attività degli studi d\'ingegneria' }, { codice: '74.90.99', descrizione: 'Altre attività' }] }));
  assert.deepEqual(a.attivita.map(x => x.codice), ['71.12.10', '74.90.99']);
  assert.equal((await marco('salvaAttivitaAteco', { attivita: [] })).ok, false);
  const l = ok(await manuel('salvaRapportino', { rapportino: { idLocale: 'at-1', data: '2026-10-21', lavori: [{ idLocale: 'at-1-1', idCliente: 'C003', descrizione: 'Prova',
    righe: [{ nome: 'Ore di lavoro', unita: 'Ore', quantita: 1, prezzo: 45 }, { nome: 'Sopralluogo', unita: 'A corpo', quantita: 1, prezzo: 100, attivita: '74.90.99' }] }] } })).rapportino.lavori[0];
  assert.deepEqual(l.righe.map(x => x.attivita), ['71.12.10', '74.90.99']);
  assert.equal(ok(await manuel('invoice', { parte: 'vendite' })).righe[0].ateco, '71.12.10');
});
