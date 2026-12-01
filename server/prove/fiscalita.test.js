// Fiscalita' (docs/gestionale/fiscalita.md): le spese personali e i pagamenti e tasse fuori da Banche, coi campi della
// mappa di Manuel; si paga con una data, senza conto e senza movimento; una tassa pagata aspetta la quietanza; le
// sezioni, gli anni e i totali dell'elenco; lo scadenziario di cassa; le proposte di Wisper; la migrazione 016.
// (La dichiarazione dei redditi per anno, il pacchetto e i promemoria sono in scadenziario.test.js, prova 8.)
//   node --test server/prove/
'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const { serverDiProva } = require('./aiuto');
const { oggi, piuGiorni } = require('../src/utili');
const F = require('../src/fiscalita');
const CASI = require('./casi-fiscalita.json');

let s;
let manuel;
let lettura;
test.before(async () => {
  s = await serverDiProva();
  manuel = await s.come('manuel@esempio.it');
  lettura = await s.come('lettura@esempio.it');
});
test.after(() => s.ferma());

const db = () => s.wisper.db;
const ok = r => { assert.equal(r.ok, true, r.errore); return r; };
const t = () => oggi();
const ANNO = () => Number(t().slice(0, 4));
const PDF = n => Buffer.from('%PDF-1.4\n% ' + n + '\n1 0 obj<<>>endobj\ntrailer<<>>\n%%EOF\n');
async function allega(id, ruolo, nome) {
  const q = new URLSearchParams({ nome, mime: 'application/pdf', per: 'impegno' }).toString();
  const c = ok(await fetch(s.url + '/carica?' + q, { method: 'POST', headers: { 'Content-Type': 'application/octet-stream', Authorization: 'Bearer ' + manuel.token }, body: PDF(nome) }).then(r => r.json()));
  return ok(await manuel('allegaVoce', { idImpegno: id, idFile: c.file.id, ruolo }));
}
const movimenti = () => db().riga('SELECT COUNT(*) n FROM movimenti').n;
const elenco = async d => ok(await manuel('scadenzeSoldi', d));

test('i casi condivisi: categorie, parti, descrizione proposta, dichiarazione che si apre, pulsante giallo, cosa manca', () => {
  assert.deepEqual(F.SPESE, CASI.categorie.spese);
  assert.deepEqual(F.TASSE, CASI.categorie.tasse);
  assert.deepEqual(F.PARTI.map(p => p.nome), CASI.parti);
  for (const c of CASI.descrizione) assert.equal(F.descrizioneProposta(c.sezione, c.categoria, c.tipologia, c.anno), c.atteso, JSON.stringify(c));
  for (const c of CASI.nomeDichiarazione) assert.equal(F.nomeDichiarazione(c.anno), c.atteso);
  for (const c of CASI.annoDiBase) assert.equal(F.annoDichiarazioneDiBase(c.oggi, c.anni), c.atteso, c.nota);
  for (const c of CASI.azione) assert.equal(F.azionePrincipale(c.voce), c.atteso, c.nota);
  for (const c of CASI.mancano) assert.equal(F.fraseMancano(c.mancano), c.atteso);
  for (const c of CASI.soloServer.riconosci) assert.deepEqual(F.riconosci(c), c.atteso, c.descrizione);
  for (const c of CASI.soloServer.categoriaDi) assert.equal(F.categoriaDi(c.sezione, c.scritto), c.atteso, c.sezione + ' · ' + c.scritto);
});

let spesa;
test('una spesa personale gia\' pagata si registra in una volta: i campi della mappa, nessun movimento in Banche', async () => {
  const prima = movimenti();
  const giorno = piuGiorni(t(), -20);
  const r = ok(await manuel('salvaImpegno', { impegno: { sezione: 'spese', categoria: 'Spese sanitarie non presenti in Tessera Sanitaria', tipologia: 'Fisioterapia',
    dataDocumento: giorno, dataPagamento: piuGiorni(t(), -18), importo: '65,00' } }));
  spesa = r.impegno;
  assert.deepEqual([spesa.sezione, spesa.sezioneNome, spesa.categoria, spesa.categoriaNome, spesa.tipologia, spesa.annoRiferimento, spesa.dataDocumento, spesa.scadenza],
    ['spese', 'Spese personali', 'sanitarie_fuori_ts', 'Spese sanitarie non presenti in Tessera Sanitaria', 'Fisioterapia', Number(giorno.slice(0, 4)), giorno, giorno]);
  assert.equal(spesa.descrizione, 'Spese sanitarie non presenti in Tessera Sanitaria · Fisioterapia · ' + giorno.slice(0, 4));
  assert.deepEqual([spesa.stato, spesa.statoVisto, spesa.pagato, spesa.pagatoFuori, spesa.dataPagamento, spesa.pagatoConMovimento, spesa.daPagare],
    ['pagato', 'Pagato', 65, 65, piuGiorni(t(), -18), false, 0]);
  assert.equal(movimenti(), prima, 'niente conto, niente movimento');
  // Una spesa personale non aspetta la quietanza da sola; il documento manca finche' non si allega.
  assert.deepEqual([spesa.quietanza, spesa.documentiMancanti, spesa.statoDocumentiVisto], ['', ['Documento'], 'Manca il documento']);
  const sc = await allega(spesa.id, 'iniziale', 'Ricevuta fisioterapia.pdf');
  assert.deepEqual([sc.impegno.documentiMancanti, sc.impegno.statoDocumenti, sc.pagamenti.length], [[], 'completi', 0]);
  // Pagata e senza niente da aspettare: non e' fra le cose da fare, e' fra tutte quelle del suo anno.
  assert.ok(!(await elenco({ sezione: 'spese', segmento: 'aperte' })).voci.some(v => v.id === spesa.id));
  assert.ok((await elenco({ sezione: 'spese', segmento: 'tutte', anno: spesa.annoRiferimento })).voci.some(v => v.id === spesa.id));
  assert.ok(!(await elenco({ sezione: 'spese', segmento: 'tutte', anno: spesa.annoRiferimento - 3 })).voci.some(v => v.id === spesa.id));
  // L'importo pagato diverso; poi il pagamento tolto dal modulo (la data vuota) e rimesso.
  const parte = ok(await manuel('salvaImpegno', { impegno: { id: spesa.id, dataPagamento: piuGiorni(t(), -18), importoPagato: 40 } })).impegno;
  assert.deepEqual([parte.stato, parte.statoVisto, parte.pagato, parte.daPagare], ['in_parte', 'Scaduto', 40, 25], 'il resto e\' oltre la sua data');
  assert.equal(ok(await manuel('salvaImpegno', { impegno: { id: spesa.id, note: 'una nota' } })).impegno.pagato, 40, 'senza la data nella richiesta il pagamento resta com\'era');
  const tolto = ok(await manuel('salvaImpegno', { impegno: { id: spesa.id, dataPagamento: '' } })).impegno;
  assert.deepEqual([tolto.stato, tolto.pagato, tolto.dataPagamento], ['aperto', 0, '']);
  assert.equal(ok(await manuel('salvaImpegno', { impegno: { id: spesa.id, dataPagamento: t() } })).impegno.stato, 'pagato');
  // Senza date non si sa quando; senza importo non si sa quanto.
  assert.equal((await manuel('salvaImpegno', { impegno: { sezione: 'spese', categoria: 'assicurazioni' } })).errore, 'Data del documento: scrivi quando');
  assert.equal((await manuel('salvaImpegno', { impegno: { sezione: 'spese', categoria: 'assicurazioni', dataPagamento: t() } })).errore, 'Importo: scrivi quanto hai pagato');
  assert.equal((await lettura('salvaImpegno', { impegno: { sezione: 'spese', categoria: 'assicurazioni', dataDocumento: t(), importo: 1 } })).permesso, false);
});

let tassa;
test('un pagamento: categoria e tipologia dell\'elenco; pagata (anche in parte) aspetta la quietanza; non serve; il pagamento si toglie', async () => {
  const prima = movimenti();
  tassa = ok(await manuel('salvaImpegno', { impegno: { sezione: 'tasse', categoria: 'iva', tipologia: 'IV trimestre', annoRiferimento: ANNO() - 1, scadenza: piuGiorni(t(), 10), importo: 1500 } })).impegno;
  assert.deepEqual([tassa.descrizione, tassa.categoriaNome, tassa.annoRiferimento, tassa.statoVisto, tassa.dataDocumento],
    ['Liquidazione IVA · IV trimestre · ' + (ANNO() - 1), 'Liquidazione IVA', ANNO() - 1, 'Da pagare', '']);
  // Da fare non guarda l'anno: una tassa dell'anno scorso ancora da pagare si vede.
  const daFare = await elenco({ sezione: 'tasse', segmento: 'aperte', anno: ANNO() });
  assert.ok(daFare.voci.some(v => v.id === tassa.id));
  assert.ok(daFare.anni.indexOf(ANNO() - 1) >= 0 && daFare.anni.indexOf(ANNO()) >= 0);
  assert.ok(!(await elenco({ sezione: 'spese', segmento: 'tutte' })).voci.some(v => v.id === tassa.id));
  // In parte, poi il resto: una data, nessun movimento.
  assert.equal((await manuel('segnaPagamento', { idImpegno: tassa.id, importo: 2000 })).errore, '«' + tassa.descrizione + '» ha ancora da pagare 1.500,00: non puoi segnarne 2.000,00');
  const p1 = ok(await manuel('segnaPagamento', { idImpegno: tassa.id, importo: 500, data: piuGiorni(t(), -1), idConto: 1, modalita: 'F24' }));
  assert.deepEqual([p1.movimento, p1.impegno.stato, p1.impegno.statoVisto, p1.impegno.pagatoFuori, p1.impegno.daPagare, p1.impegno.quietanza], [undefined, 'in_parte', 'Pagato in parte', 500, 1000, 'attesa']);
  const p2 = ok(await manuel('segnaPagamento', { idImpegno: tassa.id, data: t() })).impegno;
  assert.deepEqual([p2.stato, p2.pagatoFuori, p2.dataPagamento, p2.quietanza, p2.documentiMancanti, p2.statoDocumentiVisto],
    ['pagato', 1500, t(), 'attesa', ['Documento', 'Quietanza'], 'Mancano documento e quietanza']);
  assert.equal(movimenti(), prima);
  assert.equal((await manuel('segnaPagamento', { idImpegno: tassa.id })).errore, '«' + tassa.descrizione + '» è già pagata');
  assert.ok((await elenco({ sezione: 'tasse', segmento: 'aperte' })).voci.some(v => v.id === tassa.id), 'pagata ma la quietanza manca: resta da fare');
  // La quietanza allegata chiude; tolta, una tassa pagata la aspetta di nuovo.
  const conQ = await allega(tassa.id, 'quietanza', 'Quietanza F24.pdf');
  assert.deepEqual([conQ.impegno.quietanza, conQ.impegno.documentiMancanti], ['arrivata', ['Documento']]);
  assert.equal(ok(await manuel('togliAllegatoVoce', { id: conQ.allegati[0].id })).impegno.quietanza, 'attesa');
  // "Non serve": non la aspetta piu', nemmeno dopo un pagamento tolto e rifatto.
  const ns = ok(await manuel('quietanza', { idImpegno: tassa.id, attesa: false })).impegno;
  assert.deepEqual([ns.quietanza, ns.quietanzaNonServe, ns.documentiMancanti], ['', true, ['Documento']]);
  assert.ok(!(await elenco({ sezione: 'tasse', segmento: 'aperte' })).voci.some(v => v.id === tassa.id));
  const tolto = ok(await manuel('togliPagamento', { idImpegno: tassa.id })).impegno;
  assert.deepEqual([tolto.stato, tolto.pagatoFuori, tolto.dataPagamento, tolto.statoVisto], ['aperto', 0, '', 'Da pagare']);
  assert.equal(ok(await manuel('segnaPagamento', { idImpegno: tassa.id, data: t() })).impegno.quietanza, '');
  // Chiesta di nuovo (col promemoria): torna attesa; il pagamento tolto la chiude col suo promemoria.
  const chiesta = ok(await manuel('quietanza', { idImpegno: tassa.id, attesa: true, fraGiorni: 3 }));
  assert.deepEqual([chiesta.impegno.quietanza, chiesta.impegno.quietanzaNonServe, chiesta.promemoria.filter(p => p.tipo === 'quietanza' && p.stato === 'attivo').length], ['attesa', false, 1]);
  const via = ok(await manuel('togliPagamento', { idImpegno: tassa.id }));
  assert.deepEqual([via.impegno.quietanza, via.promemoria.filter(p => p.tipo === 'quietanza' && p.stato === 'attivo').length], ['', 0]);
  assert.equal((await lettura('togliPagamento', { idImpegno: tassa.id })).permesso, false);
});

test('pagata con un movimento in Banche, come prima: conta, la data e\' quella del movimento, si cambia da li\'', async () => {
  const v = ok(await manuel('salvaImpegno', { impegno: { sezione: 'tasse', categoria: 'tari', scadenza: piuGiorni(t(), 5), importo: 200 } })).impegno;
  assert.equal(v.descrizione, 'TARI · ' + piuGiorni(t(), 5).slice(0, 4));
  const conto = db().riga('SELECT id FROM conti WHERE predefinito = 1').id;
  const m = ok(await manuel('salvaMovimento', { movimento: { idConto: conto, data: piuGiorni(t(), -2), verso: 'uscita', importo: 200, categoria: 'tributo', descrizione: 'TARI',
    abbinamenti: [{ tipo: 'impegno', id: v.id, importo: 200 }] } }));
  const pagata = ok(await manuel('voce', { id: v.id }));
  assert.deepEqual([pagata.impegno.stato, pagata.impegno.pagatoConMovimento, pagata.impegno.pagatoFuori, pagata.impegno.dataPagamento, pagata.impegno.quietanza, pagata.pagamenti.length],
    ['pagato', true, 0, piuGiorni(t(), -2), 'attesa', 1]);
  assert.equal((await manuel('salvaImpegno', { impegno: { id: v.id, dataPagamento: t() } })).errore, '«' + v.descrizione + '» è pagata con un movimento in Banche: il pagamento si cambia da lì');
  assert.equal((await manuel('togliPagamento', { idImpegno: v.id })).errore, '«' + v.descrizione + '» è pagata con un movimento in Banche: annulla il movimento da lì');
  ok(await manuel('annullaMovimento', { id: m.movimento.id, motivo: 'prova' }));
  const dopo = ok(await manuel('voce', { id: v.id })).impegno;
  assert.deepEqual([dopo.stato, dopo.quietanza, dopo.dataPagamento], ['aperto', '', '']);
  ok(await manuel('togliImpegno', { id: v.id }));
});

test('le sezioni: Banche tiene le entrate; gli elenchi delle categorie con le tipologie; i totali', async () => {
  const entrata = ok(await manuel('salvaImpegno', { impegno: { verso: 'entrata', descrizione: 'Rimborso atteso', categoria: 'Rimborso', scadenza: piuGiorni(t(), 8), importo: 90, sezione: 'spese' } })).impegno;
  assert.deepEqual([entrata.sezione, entrata.categoria, entrata.categoriaNome, entrata.annoRiferimento], ['', 'rimborso', 'Rimborso', null], 'un\'entrata non ha sezione');
  const banche = await elenco({ sezione: 'banche', segmento: 'tutte' });
  assert.ok(banche.voci.length >= 1 && banche.voci.every(v => v.verso === 'entrata' && v.sezione === ''));
  assert.equal(banche.sezione, 'banche');
  const spese = await elenco({ sezione: 'spese', segmento: 'tutte' });
  const tasse = await elenco({ sezione: 'tasse', segmento: 'tutte' });
  assert.ok(spese.voci.length && spese.voci.every(v => v.sezione === 'spese' && v.verso === 'uscita'));
  assert.ok(tasse.voci.length && tasse.voci.every(v => v.sezione === 'tasse'));
  // Senza sezione tutto resta com'era (le app di prima): tutte le voci insieme.
  assert.equal((await elenco({ segmento: 'tutte' })).voci.length, banche.voci.length + spese.voci.length + tasse.voci.length);
  assert.equal((await manuel('scadenzeSoldi', { sezione: 'altro' })).errore, 'Sezione: spese, tasse o banche');
  // Gli elenchi: le tipologie fisse dell'IVA; per le spese quelle gia' usate.
  const iva = tasse.fiscale.tasse.find(c => c.id === 'iva');
  assert.deepEqual([iva.nome, iva.tipologieFisse, iva.tipologie], ['Liquidazione IVA', true, ['I trimestre', 'II trimestre', 'III trimestre', 'IV trimestre', 'Acconto IV trimestre']]);
  const san = spese.fiscale.spese.find(c => c.id === 'sanitarie_fuori_ts');
  assert.deepEqual([san.tipologieFisse, san.tipologie], [false, ['Fisioterapia']]);
  assert.deepEqual(spese.fiscale.spese.map(c => c.nome), CASI.categorie.spese.map(c => c[1]));
  // I totali di quello che si vede; il filtro per categoria e per tipologia; la ricerca trova il nome della categoria.
  const una = await elenco({ sezione: 'spese', segmento: 'tutte', categoria: 'sanitarie_fuori_ts', tipologia: 'fisioterapia' });
  assert.deepEqual([una.voci.map(v => v.id), una.totali], [[spesa.id], { importo: 65, pagato: 65, daPagare: 0 }]);
  assert.ok((await elenco({ sezione: 'spese', segmento: 'tutte', testo: 'tessera sanitaria' })).voci.some(v => v.id === spesa.id));
  ok(await manuel('togliImpegno', { id: entrata.id }));
});

test('lo scadenziario di cassa: una voce di Fiscalita\' da pagare c\'e\' (con la sua sezione); pagata esce, il saldo non cambia', async () => {
  const v = ok(await manuel('salvaImpegno', { impegno: { sezione: 'tasse', categoria: 'imu', tipologia: 'IMU saldo', scadenza: piuGiorni(t(), 4), importo: 310 } })).impegno;
  const prima = ok(await manuel('scadenziario', {}));
  const riga = prima.giorni.flatMap(g => g.righe).find(r => r.tipo === 'impegno' && r.id === v.id);
  assert.deepEqual([riga.sezione, riga.importo, riga.verso, riga.titolo], ['tasse', 310, 'uscita', 'IMU · IMU saldo · ' + piuGiorni(t(), 4).slice(0, 4)]);
  ok(await manuel('segnaPagamento', { idImpegno: v.id, data: t(), quietanza: { attesa: false } }));
  const dopo = ok(await manuel('scadenziario', {}));
  assert.ok(!dopo.giorni.flatMap(g => g.righe).some(r => r.tipo === 'impegno' && r.id === v.id));
  assert.equal(dopo.saldoOggi, prima.saldoOggi, 'pagare in Fiscalita\' non tocca i conti');
  ok(await manuel('togliPagamento', { idImpegno: v.id }));
  ok(await manuel('togliImpegno', { id: v.id }));
});

test('le proposte di Wisper nascono in Pagamenti e tasse; una serie da\' a ogni periodo il suo anno', async () => {
  const proposte = db().righe("SELECT * FROM impegni WHERE origine IN ('ritenute', 'bollo')");
  assert.ok(proposte.length >= 1);
  for (const p of proposte) {
    assert.deepEqual([p.sezione, p.categoria, p.anno_riferimento], ['tasse', p.origine === 'bollo' ? 'bolli' : 'altri_pagamenti', Number(p.periodo.slice(0, 4))], p.descrizione);
  }
  // Una serie mensile a cavallo dell'anno: sezione e categoria della serie, l'anno di ogni periodo.
  const serie = ok(await manuel('salvaImpegno', { impegno: { sezione: 'spese', categoria: 'finanziamenti', tipologia: 'Leasing', descrizione: 'Rata del leasing', scadenza: ANNO() + '-11-20', importo: 210,
    ricorrenza: { regola: 'mesi', ogni: 1 } } }));
  const righe = db().righe('SELECT scadenza, sezione, categoria, tipologia, anno_riferimento FROM impegni WHERE ricorrenza_id = ? ORDER BY occorrenza', serie.impegno.idRicorrenza);
  assert.ok(righe.length >= 2);
  for (const r of righe) assert.deepEqual([r.sezione, r.categoria, r.tipologia, r.anno_riferimento], ['spese', 'finanziamenti', 'Leasing', Number(r.scadenza.slice(0, 4))], r.scadenza);
  ok(await manuel('togliImpegno', { id: serie.impegno.id, perRicorrenza: 'tutte' }));
});

test('Banche propone le categorie delle entrate; i Dati generali non ripetono il luogo dello studio', async () => {
  const banche = await elenco({ sezione: 'banche', segmento: 'tutte' });
  for (const k of ['compenso', 'affitto', 'canone', 'rimborso', 'contributo']) assert.ok(banche.categorie.includes(k), k);
  for (const k of ['assicurazione', 'utenza', 'imposta', 'rata']) assert.ok(!banche.categorie.includes(k), k);
  // Le app di prima non mandano la sezione: tengono l'elenco di prima, che usano anche per le spese.
  assert.ok((await elenco({ segmento: 'tutte' })).categorie.includes('assicurazione'));
  // Lo studio di prova ha l'indirizzo scritto tutto insieme e anche CAP e comune nei loro campi: il luogo esce una volta.
  const d = ok(await manuel('dichiarazioneAnno', { anno: ANNO() }));
  const indirizzo = d.generali.studio.find(r => r.etichetta === 'Indirizzo').valore;
  assert.equal((indirizzo.match(/\b\d{5}\b/g) || []).length, 1, indirizzo);
});

test('la migrazione 016: le spese di prima entrano in Fiscalita\' (categoria dalle parole, anno dalla scadenza o dal richiamo); le entrate no', () => {
  const w = s.wisper;
  const ora = '2026-11-29T10:00:00+01:00';
  const metti = v => w.db.esegui('INSERT INTO impegni (tipo, verso, descrizione, codice, scadenza, importo, origine, confermato, note, categoria, creato, modificato) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)',
    v.tipo, v.verso || 'uscita', v.descrizione, '', v.scadenza, v.importo, 'mano', 1, v.note || '', v.categoria || '', ora, ora).lastInsertRowid;
  const imu = Number(metti({ tipo: 'tributo', descrizione: 'IMU saldo', scadenza: '2025-12-16', importo: 300, categoria: 'imposta' }));
  const polizza = Number(metti({ tipo: 'altro', descrizione: 'Polizza della casa', scadenza: '2025-03-01', importo: 250, categoria: 'assicurazione', note: 'Rinnovo' }));
  const entrata = Number(metti({ tipo: 'altro', verso: 'entrata', descrizione: 'Affitto percepito', scadenza: '2025-06-01', importo: 400, categoria: 'affitto' }));
  const dich = Number(w.db.esegui("INSERT INTO dichiarazioni (anno_imposta, modello, creato, modificato) VALUES (2024, 'Redditi PF', ?, ?)", ora, ora).lastInsertRowid);
  w.db.esegui('INSERT INTO dichiarazione_voci (dichiarazione_id, impegno_id, note, creato, modificato) VALUES (?,?,?,?,?)', dich, polizza, 'Chiedere se detraibile', ora, ora);
  const altre = w.db.righe("SELECT id, sezione, categoria, anno_riferimento FROM impegni WHERE sezione <> '' ORDER BY id");
  require('../src/migrazioni/016-fiscalita.js')(w.db);
  const riga = id => w.db.riga('SELECT sezione, categoria, tipologia, anno_riferimento, note FROM impegni WHERE id = ?', id);
  assert.deepEqual(Object.values(riga(imu)), ['tasse', 'imu', 'IMU saldo', 2025, '']);
  assert.deepEqual(Object.values(riga(polizza)), ['spese', 'assicurazioni', '', 2024, 'Rinnovo\nPer il commercialista: Chiedere se detraibile']);
  assert.deepEqual(Object.values(riga(entrata)), ['', 'affitto', '', null, '']);
  assert.deepEqual(w.db.righe("SELECT id, sezione, categoria, anno_riferimento FROM impegni WHERE sezione <> '' AND id NOT IN (?, ?) ORDER BY id", imu, polizza), altre, 'quelle gia\' in Fiscalita\' non si toccano');
  assert.equal(w.db.riga("SELECT COUNT(*) n FROM registro WHERE nota = 'migrazione 016: in Fiscalità' AND id_riga IN (?, ?)", String(imu), String(polizza)).n, 2);
});
