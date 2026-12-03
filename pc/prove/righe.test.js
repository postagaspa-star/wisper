'use strict';
// Le righe del lavoro del rapportino (docs/gestionale/invoice.md §1): le regole del computer contro i casi condivisi col
// server e col telefono (server/prove/casi-righe.json), al centesimo; poi gli aiuti dell'editor (i numeri scritti
// all'italiana, la riga da un servizio, le righe di un lavoro di prima, quelle da proporre, quelle da mandare).
const { test } = require('node:test');
const assert = require('node:assert');
const RR = require('../ui/regole-righe.js');
const casi = require('../../server/prove/casi-righe.json');

test('Tot. IE e Tot. IC delle righe: come i casi condivisi, al centesimo', () => {
  for (const c of casi.importi) {
    assert.equal(RR.importoRiga(c.riga), c.importo, c.nome + ' (Tot. IE)');
    assert.equal(RR.conIvaRiga(c.riga), c.conIva, c.nome + ' (Tot. IC)');
    const r = RR.completa(c.riga);
    assert.equal(r.importo, c.importo, c.nome + ' (completa)');
    assert.equal(r.conIva, c.conIva, c.nome + ' (completa)');
  }
});

test('il genere di una riga (ore, extra, viaggio, km, altro): come i casi condivisi', () => {
  for (const c of casi.generi) assert.equal(RR.genereRiga({ unita: c.unita, nome: c.nome }), c.genere, c.unita + ' · ' + c.nome);
});

test('le colonne di sempre del lavoro dalle righe: come i casi condivisi', () => {
  for (const c of casi.colonne) assert.deepEqual(RR.colonne(c.righe, c.tariffaPrima), c.atteso, c.nome);
});

test('i prezzi imposti dal cliente a tariffa fissa (Elettrodinamica): come i casi condivisi', () => {
  for (const c of casi.imposti) assert.equal(RR.prezzoImposto(c.genere, c.regole), c.prezzo, c.nome + ' · ' + c.genere);
});

test('i numeri scritti all\'italiana: la virgola, il punto delle migliaia, i quattro decimali', () => {
  assert.equal(RR.leggiNumero(''), null);
  assert.equal(RR.leggiNumero('  '), null);
  assert.equal(RR.leggiNumero('2,5'), 2.5);
  assert.equal(RR.leggiNumero('2.5'), 2.5);
  assert.equal(RR.leggiNumero('1.840'), 1840, 'il difetto della 1.7.0: "1.840" non è 1,84');
  assert.equal(RR.leggiNumero('1.840,50'), 1840.5);
  assert.equal(RR.leggiNumero('12.500.000'), 12500000);
  assert.equal(RR.leggiNumero('0.432'), 0.432, 'uno zero davanti non è un migliaio');
  assert.equal(RR.leggiNumero('0,4321'), 0.4321);
  assert.equal(RR.leggiNumero('45 €'), 45);
  assert.equal(RR.leggiNumero('22%'), 22);
  assert.ok(isNaN(RR.leggiNumero('due')));
  assert.ok(isNaN(RR.leggiNumero('1,2,3')));
  assert.equal(RR.scriviNumero(0.4321), '0,4321');
  assert.equal(RR.scriviNumero(1840), '1840', 'senza il punto delle migliaia: si rilegge uguale');
  assert.equal(RR.scriviNumero(37.5), '37,5');
  assert.equal(RR.scriviNumero(null), '');
  assert.equal(RR.scriviNumero(0), '0');
  for (const n of [0.125, 1840, 1840.5, 0.4321, 33.3333, 2655]) assert.equal(RR.leggiNumero(RR.scriviNumero(n)), n, 'si rilegge ' + n);
});

test('la riga da un servizio di Prodotti e servizi: codice, nome, unità, prezzo e aliquota; quantità e sconto restano', () => {
  const base = { id: 'r2', quantita: 3, sconto: 10, attivita: '71.12.10' };
  const r = RR.daServizio({ id: 7, codice: 'ASS-H', nome: 'Assistenza tecnica oraria', unita: 'h', prezzo: 45, aliquotaIva: 10 }, base);
  assert.deepEqual(r, { id: 'r2', quantita: 3, sconto: 10, attivita: '71.12.10', idServizio: 7, codice: 'ASS-H', nome: 'Assistenza tecnica oraria', unita: 'Ore', prezzo: 45, aliquota: 10 });
  assert.equal(RR.daServizio({ id: 1, nome: 'Collaudo', modo: 'corpo', prezzo: null }).unita, 'A corpo');
  assert.equal(RR.daServizio({ id: 1, nome: 'Collaudo', prezzo: null }).prezzo, null, 'senza prezzo resta da scrivere');
  assert.equal(RR.daServizio({ id: 1, nome: 'Trasferta', unita: 'km', prezzo: 0.45 }).unita, 'Km');
  assert.equal(RR.daServizio({ id: 1, nome: 'Trasferta', unita: 'giorni' }).unita, 'Giorni');
  assert.equal(RR.daServizio({ id: 1, nome: 'Trasferta' }).aliquota, 22);
});

test('le righe di un lavoro di prima (senza righe): dalle colonne, come il server per le app di prima', () => {
  const l = { oreLavoro: 6, oreViaggio: 1, oreExtra: 1.5, km: 40, tariffa: 30, pagaViaggio: false, kmRimborsati: true, euroKm: 0.4, maggExtra: 20,
    indennita: [{ idServizio: 3, codice: 'IND-TR', descrizione: 'Indennità di trasferta', quantita: 2, unita: 'Giorni', prezzo: 30, aliquotaIva: 22 }] };
  const righe = RR.righeDelLavoro(l);
  assert.deepEqual(righe.map(r => [r.id, r.nome, r.quantita, r.unita, r.prezzo, RR.genereRiga(r)]), [
    ['r1', 'Ore di lavoro', 6, 'Ore', 30, 'ore'], ['r2', 'Ore di viaggio', 1, 'Ore', 0, 'viaggio'], ['r3', 'Ore extra', 1.5, 'Ore', 36, 'extra'],
    ['r4', 'Rimborso chilometrico', 40, 'Km', 0.4, 'km'], ['r5', 'Indennità di trasferta', 2, 'Giorni', 30, 'altro']]);
  const k = RR.conti(righe, 30);
  assert.deepEqual([k.oreLavoro, k.oreViaggio, k.oreExtra, k.km, k.compensoOre, k.rimborsoKm, k.importoAltre, k.totaleRighe], [6, 1, 1.5, 40, 234, 16, 60, 310]);
  // Con le righe del server si usano quelle.
  const conRighe = RR.righeDelLavoro({ oreLavoro: 9, righe: [{ id: 'r1', idServizio: 5, codice: 'CT', nome: 'Consulenza', quantita: 2, unita: 'Ore', prezzo: 50, sconto: 0, aliquota: 22, attivita: '', genere: 'ore', importo: 100, conIva: 122 }] });
  assert.deepEqual(conRighe, [{ id: 'r1', idServizio: 5, codice: 'CT', nome: 'Consulenza', quantita: 2, unita: 'Ore', prezzo: 50, sconto: 0, aliquota: 22, attivita: '' }]);
  // Il collaboratore non vede i prezzi: la riga arriva senza, e resta senza.
  assert.equal(RR.righeDelLavoro({ righe: [{ id: 'r1', nome: 'Ore di lavoro', quantita: 2, unita: 'Ore' }] })[0].prezzo, null);
});

test('le righe da proporre per un cliente: le sue righe solite senza quantità, o ore e km', () => {
  const solite = [{ idServizio: 4, codice: 'CON', nome: 'Consulenza', quantita: null, unita: 'Ore', prezzo: 45, sconto: 0, aliquota: 22, attivita: '71.12.10', genere: 'ore' },
    { idServizio: 9, codice: 'KMR', nome: 'Rimborso km', quantita: null, unita: 'Km', prezzo: 0.45, sconto: 0, aliquota: 22, attivita: '71.12.10', genere: 'km' }];
  const p = RR.proposte({ righeSolite: solite }, { kmRimborsati: true, euroKm: 0.4 }, 50, '');
  assert.deepEqual(p.map(r => [r.id, r.codice, r.quantita, r.prezzo, r.attivita]), [['r1', 'CON', null, 45, '71.12.10'], ['r2', 'KMR', null, 0.45, '71.12.10']]);
  const senza = RR.proposte({ righeSolite: [] }, { kmRimborsati: true, euroKm: 0.4 }, 50, '71.12.10');
  assert.deepEqual(senza.map(r => [r.nome, r.unita, r.prezzo, r.attivita]), [['Ore di lavoro', 'Ore', 50, '71.12.10'], ['Rimborso chilometrico', 'Km', 0.4, '71.12.10']]);
  assert.equal(RR.proposte(null, { kmRimborsati: false }, null, '').length, 1, 'senza rimborso dei km solo le ore');
  assert.equal(RR.proposte(null, { kmRimborsati: false }, null, '')[0].prezzo, null, 'senza tariffa il prezzo resta da scrivere');
  assert.equal(RR.rigaKm(senza).nome, 'Rimborso chilometrico');
  assert.equal(RR.rigaKm([senza[0]]), null);
});

test('quello che parte per il server: le righe con la quantità; senza i soldi niente prezzo né sconto', () => {
  const righe = [
    { id: 'r1', idServizio: 4, codice: 'CON', nome: 'Consulenza', quantita: 2.5, unita: 'Ore', prezzo: 45, sconto: 0, aliquota: 22, attivita: '71.12.10' },
    { id: 'r2', idServizio: null, codice: '', nome: 'Rimborso chilometrico', quantita: null, unita: 'Km', prezzo: 0.4, sconto: 0, aliquota: 22, attivita: '' },
    { id: 'r3', idServizio: null, codice: '', nome: 'Collaudo', quantita: 0, unita: 'A corpo', prezzo: 200, sconto: 0, aliquota: 22, attivita: '' },
  ];
  assert.deepEqual(RR.perSalvare(righe, true), [{ id: 'r1', idServizio: 4, codice: 'CON', nome: 'Consulenza', quantita: 2.5, unita: 'Ore', aliquota: 22, attivita: '71.12.10', prezzo: 45, sconto: 0 }]);
  assert.deepEqual(RR.perSalvare(righe, false), [{ id: 'r1', idServizio: 4, codice: 'CON', nome: 'Consulenza', quantita: 2.5, unita: 'Ore', aliquota: 22, attivita: '71.12.10' }]);
  assert.equal(RR.conti(righe).totaleRighe, 112.5, 'le righe senza quantità non contano');
  assert.equal(RR.conti(righe).totaleConIva, 137.25);
});

test('gli errori delle righe: il nome, il prezzo (solo con i soldi), lo sconto, i numeri sbagliati', () => {
  const r = (x) => Object.assign({ id: 'r1', idServizio: null, codice: '', nome: 'Ore di lavoro', quantita: 2, unita: 'Ore', prezzo: 30, sconto: 0, aliquota: 22, attivita: '' }, x);
  assert.deepEqual(RR.errori([r()], true), []);
  assert.deepEqual(RR.errori([r({ nome: '' })], true).map(e => e.frase), ['Scrivi il prodotto o servizio']);
  assert.deepEqual(RR.errori([r({ nome: '', codice: 'CT' })], true), [], 'basta il codice');
  assert.deepEqual(RR.errori([r({ prezzo: null })], true).map(e => e.frase), ['Scrivi il prezzo']);
  assert.deepEqual(RR.errori([r({ prezzo: null })], false), [], 'chi non vede i prezzi non li scrive');
  assert.deepEqual(RR.errori([r({ prezzo: 0 })], true), [], 'il prezzo zero vale (1.5.1)');
  assert.deepEqual(RR.errori([r({ sconto: 120 })], true).map(e => e.frase), ['Lo sconto va da 0 a 100']);
  assert.deepEqual(RR.errori([r({ quantita: NaN })], true).map(e => [e.indice, e.campo]), [[0, 'quantita']]);
  assert.deepEqual(RR.errori([r({ quantita: null, nome: '' })], true), [], 'una riga senza quantità non si salva e non si guarda');
  assert.deepEqual(RR.errori([r(), r({ id: 'r2', prezzo: NaN })], true).map(e => [e.indice, e.campo]), [[1, 'prezzo']]);
});

test('spostare una riga con la maniglia, l\'id nuovo, la riga in breve, le attività ATECO', () => {
  const l = [{ id: 'r1' }, { id: 'r2' }, { id: 'r3' }];
  assert.deepEqual(RR.sposta(l, 0, 2).map(x => x.id), ['r2', 'r3', 'r1']);
  assert.deepEqual(RR.sposta(l, 2, 0).map(x => x.id), ['r3', 'r1', 'r2']);
  assert.deepEqual(l.map(x => x.id), ['r1', 'r2', 'r3'], 'l\'elenco di prima non cambia');
  assert.equal(RR.nuovoId(l), 'r4');
  assert.equal(RR.nuovoId([{ id: 'r9' }, { id: 'x' }]), 'r10');
  assert.equal(RR.rigaVuota(l, '71.12.10').id, 'r4');
  const euro = n => n.toFixed(2).replace('.', ',') + ' €';
  const num = n => String(n).replace('.', ',');
  assert.equal(RR.inBreve({ quantita: 2, unita: 'Ore', prezzo: 45, sconto: 0 }, euro, num, true), '2 Ore × 45,00 €');
  assert.equal(RR.inBreve({ quantita: 2, unita: 'Ore', prezzo: 45, sconto: 0 }, euro, num, false), '2 Ore');
  assert.deepEqual(RR.attivitaDa('[{"codice":"71.12.10","descrizione":"Studi di ingegneria"},{"codice":""}]'), [{ codice: '71.12.10', descrizione: 'Studi di ingegneria' }]);
  assert.deepEqual(RR.attivitaDa([{ codice: '71.12.10' }]), [{ codice: '71.12.10', descrizione: '' }]);
  assert.deepEqual(RR.attivitaDa('rotto'), []);
});

test('03/12/2026: tre righe pronte, le vuote non si salvano e non danno errori', () => {
  const tre = RR.conRighePronte([], '71.12.10');
  assert.equal(tre.length, RR.RIGHE_PRONTE);
  assert.equal(RR.RIGHE_PRONTE, 3);
  assert.deepEqual(tre.map(x => x.id), ['r1', 'r2', 'r3']);
  assert.ok(tre.every(RR.eVuota));
  assert.equal(tre[0].attivita, '71.12.10');
  const solite = [{ id: 'r1', codice: 'ORE', nome: 'Ore di lavoro', quantita: null, unita: 'Ore', prezzo: 45 }];
  const l = RR.conRighePronte(solite, '');
  assert.equal(l.length, 3, 'le righe solite riempiono le prime, poi vuote fino a tre');
  assert.equal(l[0], solite[0]);
  assert.deepEqual(l.slice(1).map(x => x.id), ['r2', 'r3']);
  assert.equal(RR.conRighePronte([1, 2, 3, 4].map(n => ({ id: 'r' + n, nome: 'x' })), '').length, 4, 'più di tre restano tutte');
  assert.ok(!RR.eVuota({ codice: 'A' }) && !RR.eVuota({ nome: 'Ore' }) && !RR.eVuota({ quantita: 2 }));
  assert.deepEqual(RR.errori(l, true), []);
  assert.deepEqual(RR.perSalvare(l, true), [], 'senza quantità niente si salva');
});

test('03/12/2026: il codice scritto nella riga è il servizio (senza badare a maiuscole e spazi)', () => {
  const servizi = [
    { id: 4, codice: 'SOP-01', nome: 'Sopralluogo', unita: 'Nr', prezzo: 80, aliquotaIva: 22 },
    { id: 5, codice: 'ORE 2', nome: 'Assistenza a ore', modo: 'ore', prezzo: 45 },
    { id: 6, codice: 'VEC', nome: 'Servizio vecchio', attivo: false },
  ];
  assert.equal(RR.servizioDalCodice(servizi, 'sop-01').id, 4);
  assert.equal(RR.servizioDalCodice(servizi, '  SOP-01 ').id, 4);
  assert.equal(RR.servizioDalCodice(servizi, 'ore2').id, 5);
  assert.equal(RR.servizioDalCodice(servizi, 'SOP'), null, 'solo il codice intero');
  assert.equal(RR.servizioDalCodice(servizi, 'VEC'), null, 'un servizio archiviato no');
  assert.equal(RR.servizioDalCodice(servizi, ''), null);
  const r = RR.daServizio(RR.servizioDalCodice(servizi, 'sop-01'), { id: 'r2', quantita: 2, sconto: 10, attivita: 'A' });
  assert.deepEqual([r.id, r.idServizio, r.codice, r.nome, r.unita, r.prezzo, r.aliquota, r.quantita, r.sconto, r.attivita],
    ['r2', 4, 'SOP-01', 'Sopralluogo', 'Nr', 80, 22, 2, 10, 'A'], 'la quantità e lo sconto della riga restano');
});
