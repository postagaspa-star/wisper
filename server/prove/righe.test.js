/*
 * 1.8.0 (02/12/2026, docs/gestionale/invoice.md §1): le righe del lavoro.
 *
 * Andrea: "dopo la scelta del cliente, delle commesse e dei progetti ci deve andare la descrizione del progetto, ed in
 * seguito ci deve andare questa roba qui (foto 1) basata sui Servizi e Prodotti già esistenti"; alla domanda su cosa
 * diventa una riga: "Tutto ciò che ha un prezzo". Qui: i casi condivisi (casi-righe.json, gli stessi del computer e del
 * telefono), salvaRapportino con le righe, le app di prima, Elettrodinamica, il collaboratore senza prezzi, i lavori di
 * prima (017), la fattura dalle righe, le righe proposte. Clienti, servizi e importi d'esempio.
 *   node --test server/prove/
 */
'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const { serverDiProva, giornoDeiPrototipi } = require('./aiuto');
const R = require('../src/righe');
const CASI = require('./casi-righe.json');

giornoDeiPrototipi();

const ok = r => { assert.equal(r.ok, true, JSON.stringify(r).slice(0, 500)); return r; };
const no = (r, errore) => { assert.equal(r.ok, false, JSON.stringify(r).slice(0, 300)); if (errore) assert.equal(r.errore, errore); return r; };

// ------------------------------------------------------------------ la regola da sola

test('casi condivisi: Tot. IE e Tot. IC, il genere, le colonne del lavoro dalle righe, i prezzi imposti', () => {
  assert.ok(CASI.importi.length >= 10 && CASI.generi.length >= 15 && CASI.colonne.length >= 6 && CASI.imposti.length >= 15);
  for (const c of CASI.importi) {
    const x = R.completa(Object.assign({ nome: 'Riga di prova', unita: 'Nr' }, c.riga));
    assert.deepEqual([x.importo, x.conIva], [c.importo, c.conIva], c.nome);
  }
  for (const c of CASI.generi) assert.equal(R.genereRiga(c), c.genere, c.unita + ' · ' + c.nome);
  for (const c of CASI.colonne) assert.deepEqual(R.colonne(c.righe, c.tariffaPrima), c.atteso, c.nome);
  for (const c of CASI.imposti) assert.equal(R.prezzoImposto(c.genere, c.regole), c.prezzo, c.nome + ' · ' + c.genere);
  // Alcuni rifatti a mano: 88,5 ore a 50 col 40% = 2.655,00 (3.239,10 con l'IVA); 7 pezzi a 12,99 col 5% al 10%.
  const caso = n => CASI.importi.find(c => c.nome === n);
  assert.deepEqual([caso('sconto tondo').importo, caso('sconto tondo').conIva], [2655, 3239.1]);
  assert.deepEqual([caso('IVA al 10').importo, caso('IVA al 10').conIva], [86.38, 95.02]);
  assert.deepEqual([caso('mezzo centesimo in su').importo, caso('tutto vuoto').conIva], [0.13, 0]);
  const solito = CASI.colonne.find(c => c.nome === 'un lavoro solito').atteso;
  assert.deepEqual([solito.oreLavoro, solito.km, solito.compensoOre, solito.rimborsoKm, solito.tariffa, solito.totaleRighe], [4, 38, 180, 17.1, 45, 197.1]);
});

test('i lavori di prima (017): le righe dicono gli importi gia\' scritti, anche quando la regola non tornava', () => {
  const base = { tariffa: 30, paga_viaggio: 0, km_rimborsati: 1, euro_km: 0.9, magg_extra: 0, indennita: '' };
  // Un lavoro che torna: le righe della regola, senza servizio ne' codice.
  const giusto = R.daColonne(Object.assign({}, base, { ore_lavoro: 8, ore_extra: 0, ore_viaggio: 1.5, km: 96, compenso_ore: 240, rimborso_km: 86.4 }));
  assert.deepEqual(giusto.map(r => [r.id, r.nome, r.quantita, r.unita, r.prezzo, r.importo, r.genere, r.codice]), [
    ['r1', 'Ore di lavoro', 8, 'Ore', 30, 240, 'ore', ''],
    ['r2', 'Ore di viaggio', 1.5, 'Ore', 0, 0, 'viaggio', ''],
    ['r3', 'Rimborso chilometrico', 96, 'Km', 0.9, 86.4, 'km', ''],
  ]);
  // Uno scritto da una versione vecchia con 285 di compenso (8 + 1 extra a 30 farebbero 270): l'extra prende il prezzo
  // che torna, e il compenso resta 285. Gli importi scritti non si toccano mai.
  const vecchio = Object.assign({}, base, { ore_lavoro: 8, ore_extra: 1, ore_viaggio: 1.5, km: 96, compenso_ore: 285, rimborso_km: 86.4 });
  const righe = R.daColonne(vecchio);
  const c = R.colonne(righe, 30);
  assert.deepEqual([c.oreLavoro, c.oreExtra, c.oreViaggio, c.km, c.compensoOre, c.rimborsoKm, c.tariffa], [8, 1, 1.5, 96, 285, 86.4, 30]);
  assert.equal(righe.find(r => r.genere === 'extra').prezzo, 45);
  // Il rimborso che non torna (3 decimali scritti a mano): i km prendono l'euro al km che torna.
  const km = R.daColonne(Object.assign({}, base, { ore_lavoro: 2, km: 37, compenso_ore: 60, rimborso_km: 25.53 }));
  assert.equal(R.colonne(km, 30).rimborsoKm, 25.53);
  // Un compenso senza ore: una riga a corpo, le ore (nessuna) a zero.
  const senzaOre = R.daColonne(Object.assign({}, base, { ore_lavoro: 0, km: 0, compenso_ore: 120, rimborso_km: 0 }));
  assert.deepEqual(senzaOre.map(r => [r.nome, r.quantita, r.unita, r.importo]), [['Compenso', 1, 'A corpo', 120]]);
  // Le righe fatte dalle colonne non sono "sue": la fattura le fa con la regola di sempre.
  const riga = Object.assign({}, vecchio, { righe: R.righePerDb(righe) });
  assert.deepEqual(R.righeProprie(riga), []);
  const toccata = Object.assign({}, riga, { righe: R.righePerDb(righe.map(r => (r.genere === 'ore' ? Object.assign({}, r, { codice: 'CON' }) : r))) });
  assert.equal(R.righeProprie(toccata).length, 4);
});

// ------------------------------------------------------------------ dentro il server

let s;
let w;
let manuel;
let marco;
let CON;
let KMA;
test.before(async () => {
  s = await serverDiProva();
  w = s.wisper;
  manuel = await s.come('manuel@esempio.it');
  marco = await s.come('marco@esempio.it');
  CON = w.db.riga("SELECT id FROM listino WHERE codice = 'CON'").id;
  KMA = ok(await manuel('salvaVoceListino', { voce: { nome: 'Rimborso chilometrico | Auto di esempio', codice: 'KMA', prezzo: 0.76, aliquotaIva: 22, unita: 'Km', tipo: 'servizio' } })).voce.id;
});
test.after(() => s.ferma());

let k = 0;
const rapportino = (lavori, data) => {
  const n = ++k;
  return { idLocale: 'rg-' + n, data: data || '2026-10-20', tecnico: 'Manuel Gasparotto',
    lavori: lavori.map((l, i) => Object.assign({ idLocale: 'rg-' + n + '-' + (i + 1), descrizione: 'Verifica del quadro' }, l)) };
};
const salva = async (chi, lavori, data) => ok(await chi('salvaRapportino', { rapportino: rapportino(lavori, data) })).rapportino;
const riga = id => w.db.riga('SELECT * FROM rapportini WHERE id = ?', id);

test('salvaRapportino con le righe: le colonne di sempre rifatte dalle righe, le righe vuote tolte, i campi di prima ignorati', async () => {
  const r = await salva(manuel, [{
    idCliente: 'C002', oreLavoro: 99, tariffa: 1, km: 500, // con le righe questi non contano
    righe: [
      { id: 'r1', idServizio: CON, quantita: 3, prezzo: 45 },
      { id: 'r2', idServizio: KMA, quantita: 40 },
      { id: 'r3', nome: 'Materiale di consumo', unita: 'Pz', quantita: 2, prezzo: 12.5, aliquota: 10 },
      { id: 'r4', nome: 'Riga lasciata vuota', unita: 'Nr', quantita: '', prezzo: 10 },
      { id: 'r5', nome: 'Riga a zero', unita: 'Nr', quantita: 0, prezzo: 10 },
    ],
  }]);
  const l = r.lavori[0];
  assert.deepEqual(l.righe.map(x => [x.id, x.idServizio, x.codice, x.nome, x.quantita, x.unita, x.prezzo, x.sconto, x.aliquota, x.genere, x.importo, x.conIva]), [
    ['r1', CON, 'CON', 'Ore di consulenza', 3, 'Ore', 45, 0, 22, 'ore', 135, 164.7],
    ['r2', KMA, 'KMA', 'Rimborso chilometrico | Auto di esempio', 40, 'Km', 0.76, 0, 22, 'km', 30.4, 37.09],
    ['r3', null, '', 'Materiale di consumo', 2, 'Pz', 12.5, 0, 10, 'altro', 25, 27.5],
  ]);
  assert.deepEqual([l.oreLavoro, l.oreTotali, l.km, l.tariffa, l.compensoOre, l.rimborsoKm, l.importoIndennita, l.totale], [3, 3, 40, 45, 135, 30.4, 25, 190.4]);
  // Le righe "altro" anche come indennita' della 1.4.0, per le app di prima.
  assert.deepEqual(l.indennita.map(i => [i.descrizione, i.quantita, i.unita, i.prezzo]), [['Materiale di consumo', 2, 'Pz', 12.5]]);
  // Nel database, e alla lettura, le stesse righe.
  const db = riga(l.id);
  assert.deepEqual([db.ore_lavoro, db.km, db.compenso_ore, db.rimborso_km, db.importo_indennita, db.totale], [3, 40, 135, 30.4, 25, 190.4]);
  assert.deepEqual(JSON.parse(db.righe).map(x => x.id), ['r1', 'r2', 'r3']);
  const letto = ok(await manuel('rapportini', { tutti: true })).rapportini.find(x => x.id === l.id);
  assert.deepEqual(letto.righe, l.righe);
  // La tariffa si ricorda dal prezzo della prima riga di ore.
  assert.equal(w.db.riga("SELECT ultima_tariffa FROM soggetti WHERE id = 'C002'").ultima_tariffa, 45);
});

test('i rifiuti delle righe: prodotto o servizio, prezzo, sconto, quantita\' negativa, servizio che non c\'e\'', async () => {
  const prova = righe => manuel('salvaRapportino', { rapportino: rapportino([{ idCliente: 'C003', righe }]) });
  no(await prova([{ quantita: 1, prezzo: 10 }]), 'Riga 1: scrivi il prodotto o servizio');
  no(await prova([{ nome: 'Ore di lavoro', unita: 'Ore', quantita: 1, prezzo: 45 }, { nome: 'Sopralluogo', unita: 'A corpo', quantita: 1 }]), 'Riga 2: scrivi il prezzo');
  no(await prova([{ nome: 'Sopralluogo', unita: 'A corpo', quantita: 1, prezzo: -5 }]), 'Riga 1: il prezzo non può essere negativo');
  no(await prova([{ nome: 'Sopralluogo', unita: 'A corpo', quantita: 1, prezzo: 50, sconto: 120 }]), 'Riga 1: lo sconto va da 0 a 100');
  no(await prova([{ nome: 'Sopralluogo', unita: 'A corpo', quantita: -1, prezzo: 50 }]), 'Riga 1: la quantità non può essere negativa');
  no(await prova([{ idServizio: 999, quantita: 1 }]), 'Riga 1: il servizio 999 non c\'è');
  // Il prezzo zero si', e un servizio a corpo prende il suo prezzo: Collaudo a 380.
  const COL = w.db.riga("SELECT id FROM listino WHERE codice = 'COL'").id;
  const l = ok(await prova([{ nome: 'Ore di lavoro', unita: 'Ore', quantita: 2, prezzo: 0 }, { idServizio: COL, quantita: 1 }])).rapportino.lavori[0];
  assert.deepEqual(l.righe.map(x => [x.nome, x.prezzo, x.importo]), [['Ore di lavoro', 0, 0], ['Collaudo', 380, 380]]);
  assert.deepEqual([l.oreLavoro, l.compensoOre, l.importoIndennita, l.totale], [2, 0, 380, 380]);
});

test('Elettrodinamica: i prezzi di ore, extra, viaggio e km li impone il cliente, qualunque cosa arrivi', async () => {
  const l = (await salva(manuel, [{ idCliente: 'C001', righe: [
    { nome: 'Ore di lavoro', unita: 'Ore', quantita: 4, prezzo: 99 },
    { nome: 'Ore extra', unita: 'Ore', quantita: 1, prezzo: 99, sconto: 50 },
    { nome: 'Ore di viaggio', unita: 'Ore', quantita: 1.5, prezzo: 99 },
    { nome: 'Rimborso chilometrico', unita: 'Km', quantita: 30, prezzo: 9 },
    { nome: 'Materiale', unita: 'Pz', quantita: 1, prezzo: 7 },
  ] }])).lavori[0];
  const extra = Math.round(30 * (1 + l.maggExtra / 100) * 10000) / 10000;
  assert.deepEqual(l.righe.map(x => [x.genere, x.prezzo, x.sconto]), [
    ['ore', 30, 0], ['extra', extra, 0], ['viaggio', l.pagaViaggio ? 30 : 0, 0], ['km', l.kmRimborsati ? l.euroKm : 0, 0], ['altro', 7, 0],
  ]);
  assert.equal(l.tariffa, 30);
});

test('le app di prima (senza righe): le righe dai campi; restano se i campi non cambiano, si rifanno tenendo il servizio', async () => {
  const r = await salva(manuel, [{ idCliente: 'C003', oreLavoro: 2, tariffa: 40, km: 10 }]);
  const l = r.lavori[0];
  assert.deepEqual(l.righe.map(x => [x.id, x.nome, x.quantita, x.unita, x.prezzo, x.codice]), [['r1', 'Ore di lavoro', 2, 'Ore', 40, ''], ['r2', 'Rimborso chilometrico', 10, 'Km', l.euroKm, '']]);
  assert.deepEqual([l.compensoOre, l.rimborsoKm], [80, Math.round(10 * l.euroKm * 100) / 100]);
  // Il computer nuovo mette il servizio sulla riga delle ore (stesso prezzo).
  const lavoro = Object.assign({}, l, { righe: [Object.assign({}, l.righe[0], { idServizio: CON, codice: 'CON', nome: 'Ore di consulenza' }), l.righe[1]] });
  ok(await manuel('salvaRapportino', { rapportino: { id: r.id, idLocale: r.idLocale, data: r.data, tecnico: r.tecnico, lavori: [lavoro] } }));
  // L'app di prima lo rimanda uguale: le righe restano (anche il servizio).
  const vecchia = { id: r.id, idLocale: r.idLocale, data: r.data, tecnico: r.tecnico, lavori: [{ id: l.id, idLocale: l.idLocale, idCliente: 'C003', descrizione: l.descrizione, oreLavoro: 2, tariffa: 40, km: 10 }] };
  let dopo = ok(await manuel('salvaRapportino', { rapportino: vecchia })).rapportino.lavori[0];
  assert.deepEqual(dopo.righe.map(x => [x.id, x.codice, x.quantita]), [['r1', 'CON', 2], ['r2', '', 10]]);
  // Cambia le ore: le righe si rifanno, e la riga delle ore tiene il servizio di prima.
  vecchia.lavori[0].oreLavoro = 3;
  dopo = ok(await manuel('salvaRapportino', { rapportino: vecchia })).rapportino.lavori[0];
  assert.deepEqual(dopo.righe.map(x => [x.id, x.codice, x.nome, x.quantita, x.prezzo]), [['r1', 'CON', 'Ore di consulenza', 3, 40], ['r2', '', 'Rimborso chilometrico', 10, l.euroKm]]);
  assert.equal(dopo.compensoOre, 120);
});

test('il collaboratore senza prezzi: scrive quantita\' e servizi, i prezzi li mette il server e non li vede', async () => {
  const r = ok(await marco('salvaRapportino', { rapportino: rapportino([{ idCliente: 'C002', righe: [
    { id: 'r1', nome: 'Ore di lavoro', unita: 'Ore', quantita: 2, prezzo: 999 },
    { id: 'r2', idServizio: KMA, quantita: 12 },
  ] }]) })).rapportino;
  const l = r.lavori[0];
  for (const x of l.righe) for (const c of ['prezzo', 'sconto', 'importo', 'conIva']) assert.equal(c in x, false, c);
  assert.deepEqual(l.righe.map(x => [x.id, x.nome, x.quantita, x.unita]), [['r1', 'Ore di lavoro', 2, 'Ore'], ['r2', 'Rimborso chilometrico | Auto di esempio', 12, 'Km']]);
  // Nel database: la tariffa proposta del cliente (non 999) e l'euro al km del lavoro.
  const db = riga(l.id);
  const [ore, km] = JSON.parse(db.righe);
  assert.equal(ore.prezzo, db.tariffa);
  assert.ok(ore.prezzo > 0 && ore.prezzo !== 999);
  assert.equal(km.prezzo, db.euro_km);
  // Il titolare porta le ore a 50; il collaboratore risalva la stessa riga: il prezzo resta quello del titolare.
  const delTitolare = ok(await manuel('rapportini', { tutti: true })).rapportini.find(x => x.id === l.id);
  ok(await manuel('salvaRapportino', { rapportino: { id: r.id, idLocale: r.idLocale, data: r.data, lavori: [Object.assign({}, delTitolare, { righe: [Object.assign({}, delTitolare.righe[0], { prezzo: 50 }), delTitolare.righe[1]] })] } }));
  ok(await marco('salvaRapportino', { rapportino: { id: r.id, idLocale: r.idLocale, data: r.data, lavori: [Object.assign({}, l, { righe: [{ id: 'r1', nome: 'Ore di lavoro', unita: 'Ore', quantita: 3 }, { id: 'r2', idServizio: KMA, quantita: 12 }] })] } }));
  assert.deepEqual(JSON.parse(riga(l.id).righe).map(x => [x.quantita, x.prezzo]), [[3, 50], [12, km.prezzo]]);
  assert.equal(riga(l.id).compenso_ore, 150);
});

test('la fattura dalle righe: una riga per servizio nel mese, quantita\' sommata, codice e sconto della riga', async () => {
  const a = (await salva(manuel, [{ idCliente: 'C004', righe: [{ idServizio: CON, quantita: 2, prezzo: 50, sconto: 20 }, { idServizio: KMA, quantita: 30 }] }], '2026-10-06')).lavori[0];
  const b = (await salva(manuel, [{ idCliente: 'C004', righe: [{ idServizio: CON, quantita: 3, prezzo: 50, sconto: 20 }, { idServizio: KMA, quantita: 30 }, { nome: 'Relazione tecnica', unita: 'A corpo', quantita: 1, prezzo: 150 }] }], '2026-10-13')).lavori[0];
  // Da fatturare: ogni lavoro vale la somma dei suoi Tot. IE.
  const voci = ok(await manuel('daFatturare', { idCliente: 'C004' })).gruppi.find(g => g.idCliente === 'C004').voci;
  assert.deepEqual([a.id, b.id].map(id => voci.find(v => v.id === id).importo), [80 + 22.8, 120 + 22.8 + 150]);
  const f = ok(await manuel('preparaFattura', { idCliente: 'C004', voci: [a.id, b.id].map(id => ({ tipo: 'rapportino', id })) })).fattura;
  const righe = f.righe.filter(r => r.tipo !== 'bollo');
  assert.deepEqual(righe.map(r => [r.codice, r.descrizione, r.quantita, r.unita, r.prezzo, r.sconto, r.importo]), [
    ['CON', 'Ore di consulenza | ottobre', 5, 'Ore', 50, 20, 200],
    ['KMA', 'Rimborso chilometrico | Auto di esempio | ottobre', 60, 'Km', 0.76, 0, 45.6],
    ['', 'Relazione tecnica', 1, 'A corpo', 150, 0, 150],
  ]);
  assert.equal(f.conti.compenso, 395.6);
});

test('le righe proposte del cliente: dall\'ultimo lavoro con le righe; senza, le ore e i km col servizio', async () => {
  // Batokyo ha appena un lavoro con le righe (la prova di sopra): quelle, senza quantita'.
  const clienti = ok(await manuel('anagrafiche', {})).clienti;
  const batokyo = clienti.find(c => c.id === 'C004').righeSolite;
  assert.deepEqual(batokyo.map(r => [r.codice, r.nome, r.quantita, r.unita, r.prezzo, r.sconto]), [
    ['CON', 'Ore di consulenza', null, 'Ore', 50, 20], ['KMA', 'Rimborso chilometrico | Auto di esempio', null, 'Km', 0.76, 0], ['', 'Relazione tecnica', null, 'A corpo', 150, 0],
  ]);
  // Elettrodinamica: quelle del lavoro della prova di sopra; le ore e i km senza servizio prendono il loro.
  const elettro = clienti.find(c => c.id === 'C001').righeSolite;
  assert.deepEqual(elettro.map(r => [r.codice, r.genere, r.quantita]), [['CON', 'ore', null], ['', 'extra', null], ['', 'viaggio', null], ['KMA', 'km', null], ['', 'altro', null]]);
  // Un cliente nuovo, senza lavori: le ore col servizio (senza tariffa: si scrive) e i km col servizio dei km.
  const nuovo = ok(await manuel('salvaSoggetto', { soggetto: { nome: 'Officine Esempio Spa', citta: 'Thiene', provincia: 'VI' } })).soggetto.id;
  const suo = ok(await manuel('anagrafiche', {})).clienti.find(c => c.id === nuovo).righeSolite;
  assert.deepEqual(suo.map(r => [r.codice, r.genere, r.quantita, r.prezzo]), [['CON', 'ore', null, null], ['KMA', 'km', null, 0.76]]);
  // Il collaboratore le riceve senza prezzi.
  const suoi = ok(await marco('anagrafiche', {})).clienti.find(c => c.id === 'C004').righeSolite;
  assert.ok(suoi.length === 3 && suoi.every(r => !('prezzo' in r) && !('sconto' in r)));
});
