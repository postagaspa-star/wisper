'use strict';
/*
 * 1.11.0 (docs/gestionale/rapportino-lavori.md §10, Andrea, 08/12/2026: "nei rapportini sotto ai progetti bisogna
 * aggiungere [...] la possibilità di scegliere la prestazione a cui si riferisce il rapportino, con la possibilità anche di
 * crearne una nuova sul momento"): la prestazione del lavoro, scelta o nuova, e le app di prima che non la conoscono.
 */
const test = require('node:test');
const assert = require('node:assert/strict');
const { serverDiProva } = require('./aiuto');

let s;
let manuel;
let marco;
test.before(async () => {
  s = await serverDiProva();
  manuel = await s.come('manuel@esempio.it');
  marco = await s.come('marco@esempio.it');
});
test.after(() => s.ferma());

const ok = r => { assert.equal(r.ok, true, r.errore); return r; };
const prestazioneDi = (commessa, nome) => s.wisper.db.riga('SELECT * FROM prestazioni WHERE commessa_id = ? AND nome = ?', commessa, nome);
let n = 0;
const lavoro = extra => Object.assign({ idLocale: 'prest-' + (++n), data: '2026-10-20', idCliente: 'C002', idCommessa: '26ST002', descrizione: 'Prova della prestazione', oreLavoro: 2, tariffa: 42 }, extra);
const salva = async (chi, extra) => chi('salvaRapportino', { rapportino: lavoro(extra) });

test('scelta: il lavoro tiene la prestazione della sua commessa, col nome', async () => {
  const pe = prestazioneDi('26ST002', 'Progetto esecutivo');
  const r = ok(await salva(manuel, { idPrestazione: pe.id })).rapportino;
  assert.deepEqual([r.idPrestazione, r.prestazione], [pe.id, 'Progetto esecutivo']);
  const riga = s.wisper.db.riga('SELECT id_prestazione, prestazione FROM rapportini WHERE id = ?', r.id);
  assert.deepEqual([riga.id_prestazione, riga.prestazione], [pe.id, 'Progetto esecutivo']);
  // Il nome che si vede è quello di oggi; nel lavoro resta quello di quando è stato scritto.
  ok(await manuel('salvaPrestazione', { prestazione: { id: pe.id, nome: 'Progetto esecutivo del quadro' } }));
  const letto = ok(await manuel('rapportini')).rapportini.find(x => x.id === r.id);
  assert.equal(letto.prestazione, 'Progetto esecutivo del quadro');
  ok(await manuel('salvaPrestazione', { prestazione: { id: pe.id, nome: 'Progetto esecutivo' } }));
});

test('una prestazione di un\'altra commessa, o senza commessa, non va', async () => {
  const altra = prestazioneDi('26ST001', 'Sopralluogo');
  assert.equal((await salva(manuel, { idPrestazione: altra.id })).errore, 'La prestazione «Sopralluogo» è della commessa 26ST001, non della 26ST002');
  assert.equal((await salva(manuel, { idCommessa: '', idPrestazione: altra.id })).errore, 'La prestazione «Sopralluogo» è della commessa 26ST001: scegli quella commessa');
  assert.equal((await salva(manuel, { idPrestazione: 999999 })).errore, 'Prestazione non trovata: scegline un\'altra');
});

test('le app di prima non la mandano: resta quella che aveva, se la commessa non cambia', async () => {
  const dl = prestazioneDi('26ST002', 'Direzione lavori');
  const primo = lavoro({ idPrestazione: dl.id });
  const r = ok(await manuel('salvaRapportino', { rapportino: primo })).rapportino;
  const senzaCampo = Object.assign({}, primo, { id: r.id, descrizione: 'Cambiato da un telefono 1.10.1' });
  delete senzaCampo.idPrestazione;
  const r2 = ok(await manuel('salvaRapportino', { rapportino: senzaCampo })).rapportino;
  assert.deepEqual([r2.idPrestazione, r2.prestazione], [dl.id, 'Direzione lavori'], 'stessa commessa: resta');
  // "Senza prestazione" è un null mandato apposta.
  const r3 = ok(await manuel('salvaRapportino', { rapportino: Object.assign({}, primo, { id: r.id, idPrestazione: null }) })).rapportino;
  assert.deepEqual([r3.idPrestazione, r3.prestazione], [null, '']);
  // Cambiata la commessa senza il campo, la prestazione di prima non vale più.
  ok(await manuel('salvaRapportino', { rapportino: Object.assign({}, primo, { id: r.id }) }));
  const r4 = ok(await manuel('salvaRapportino', { rapportino: Object.assign({}, senzaCampo, { idCommessa: '26ST005' }) })).rapportino;
  assert.equal(r4.idPrestazione, null);
});

test('nuova col rapportino di una commessa nuova: si crea dopo la commessa, una volta sola', async () => {
  const l = lavoro({ idCommessa: '', commessa: 'Ampliamento del capannone', prestazioneNuova: { idLocale: 'PR-prova-1', nome: 'Rilievo', descrizione: 'Misure in campo' } });
  const r = ok(await manuel('salvaRapportino', { rapportino: l })).rapportino;
  assert.ok(r.idCommessa, 'la commessa nuova c\'è');
  const p = s.wisper.db.riga('SELECT * FROM prestazioni WHERE id_locale = ?', 'PR-prova-1');
  assert.deepEqual([p.commessa_id, p.nome, p.descrizione, r.idPrestazione, r.prestazione], [r.idCommessa, 'Rilievo', 'Misure in campo', p.id, 'Rilievo']);
  // Lo stesso rapportino che arriva di nuovo dalla coda non crea un'altra prestazione.
  ok(await manuel('salvaRapportino', { rapportino: Object.assign({}, l, { id: r.id, idCommessa: r.idCommessa, commessa: '' }) }));
  assert.equal(s.wisper.db.righe('SELECT id FROM prestazioni WHERE commessa_id = ?', r.idCommessa).length, 1);
  // Un altro lavoro con lo stesso nome nella stessa commessa usa quella che c'è.
  const r2 = ok(await salva(manuel, { idCommessa: r.idCommessa, prestazioneNuova: { idLocale: 'PR-prova-2', nome: 'rilievo' } })).rapportino;
  assert.equal(r2.idPrestazione, p.id);
  assert.equal((await salva(manuel, { idCommessa: '', commessa: '', prestazioneNuova: { idLocale: 'PR-prova-3', nome: 'Collaudo' } })).errore,
    'Per una prestazione nuova scegli prima la commessa');
});

test('il collaboratore sceglie le prestazioni ma non ne crea', async () => {
  const an = ok(await marco('anagrafiche'));
  const sue = an.prestazioni.filter(p => p.idCommessa === '26ST001');
  assert.ok(sue.length >= 3, 'vede le prestazioni delle sue commesse');
  const r = await marco('salvaRapportino', { rapportino: { idLocale: 'prest-marco-1', data: '2026-10-21', idCliente: 'C001', idCommessa: '26ST001', descrizione: 'Cablaggio', oreLavoro: 3, prestazioneNuova: { idLocale: 'PR-marco', nome: 'Cablaggio' } } });
  assert.match(r.errore, /creare prestazioni/);
  const r2 = ok(await marco('salvaRapportino', { rapportino: { idLocale: 'prest-marco-2', data: '2026-10-21', idCliente: 'C001', idCommessa: '26ST001', descrizione: 'Cablaggio', oreLavoro: 3, idPrestazione: sue[1].id } })).rapportino;
  assert.equal(r2.idPrestazione, sue[1].id);
});

test('un lavoro inviato a cui si cambia la prestazione torna da inviare (il rapportino coi lavori, come le app nuove)', async () => {
  const sop = prestazioneDi('26ST002', 'Sopralluogo');
  const pe = prestazioneDi('26ST002', 'Progetto esecutivo');
  const l = { idLocale: 'prest-g-1-1', idCliente: 'C002', idCommessa: '26ST002', descrizione: 'Sopralluogo in cantiere', oreLavoro: 2, tariffa: 42, idPrestazione: sop.id };
  const g = { idLocale: 'prest-g-1', data: '2026-10-22', tecnico: 'Manuel Gasparotto', lavori: [l] };
  const r = ok(await manuel('salvaRapportino', { rapportino: g })).rapportino;
  assert.deepEqual([r.lavori[0].idPrestazione, r.lavori[0].prestazione], [sop.id, 'Sopralluogo']);
  ok(await manuel('stato', { ids: [r.id + '-1'], stato: 'INVIATO' }));
  const uguale = ok(await manuel('salvaRapportino', { rapportino: g })).rapportino;
  assert.equal(uguale.lavori[0].stato, 'INVIATO', 'uguale: resta inviato');
  const cambiato = ok(await manuel('salvaRapportino', { rapportino: Object.assign({}, g, { lavori: [Object.assign({}, l, { idPrestazione: pe.id })] }) })).rapportino;
  assert.deepEqual([cambiato.lavori[0].stato, cambiato.lavori[0].prestazione], ['BOZZA', 'Progetto esecutivo'], 'cambiata la prestazione: torna da inviare');
});

test('una prestazione tolta dalla commessa: il lavoro che la aveva la tiene, uno nuovo non la può scegliere', async () => {
  const p = ok(await manuel('salvaPrestazione', { prestazione: { idCommessa: '26ST002', nome: 'Verifica da togliere' } })).prestazione;
  const primo = lavoro({ idPrestazione: p.id });
  const r = ok(await manuel('salvaRapportino', { rapportino: primo })).rapportino;
  ok(await manuel('togliPrestazione', { id: p.id }));
  const letto = ok(await manuel('rapportini')).rapportini.find(x => x.id === r.id);
  assert.deepEqual([letto.idPrestazione, letto.prestazione], [p.id, 'Verifica da togliere'], 'si legge col nome scritto allora');
  // L'app la rimanda com'era: il salvataggio non si rompe.
  const r2 = ok(await manuel('salvaRapportino', { rapportino: Object.assign({}, primo, { id: r.id, descrizione: 'Corretto dopo' }) })).rapportino;
  assert.deepEqual([r2.idPrestazione, r2.prestazione], [p.id, 'Verifica da togliere']);
  assert.equal((await salva(manuel, { idPrestazione: p.id })).errore, 'Prestazione non trovata: scegline un\'altra');
});
