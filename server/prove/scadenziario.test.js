// Lo scadenziario di spese ed entrate coi documenti (docs/gestionale/scadenziario.md). L'esempio dell'assicurazione
// annuale dall'inizio alla fine (il punto 7 della richiesta): la voce senza importo, il promemoria 15 giorni prima sulla
// campanella, la polizza allegata e l'importo confermato, il pagamento con la disposizione, la quietanza attesa col suo
// promemoria (rimandato), la quietanza allegata che lo chiude, il richiamo nella dichiarazione dei redditi, il pacchetto
// col riepilogo, il periodo dell'anno dopo vuoto. Poi: promemoria senza doppioni quando la scadenza si sposta, le
// email, le entrate, i filtri del riepilogo, i controlli e i permessi.
//   node --test server/prove/
'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const { serverDiProva, PNG } = require('./aiuto');
const { oggi, piuGiorni } = require('../src/utili');
const { leggiZip } = require('../src/zip');

let s;
let manuel;
let lettura;
let marco;
test.before(async () => {
  s = await serverDiProva();
  manuel = await s.come('manuel@esempio.it');
  lettura = await s.come('lettura@esempio.it');
  marco = await s.come('marco@esempio.it');
  // I promemoria partono dall'ora del mattino: nelle prove da mezzanotte, cosi' girano a qualunque ora.
  s.wisper.db.esegui("UPDATE impostazioni SET valore = '\"00:00\"' WHERE chiave = 'NOTIFICHE_ORA'");
});
test.after(() => s.ferma());

const db = () => s.wisper.db;
const ok = r => { assert.equal(r.ok, true, r.errore); return r; };
const t = () => oggi();
const PDF = n => Buffer.from('%PDF-1.4\n% ' + n + '\n1 0 obj<<>>endobj\ntrailer<<>>\n%%EOF\n');
const IBAN = 'IT60X0542811101000000123456';

async function carica(chi, dati, nome) {
  const q = new URLSearchParams({ nome, mime: 'application/pdf', per: 'impegno' }).toString();
  const r = await fetch(s.url + '/carica?' + q, { method: 'POST', headers: { 'Content-Type': 'application/octet-stream', Authorization: 'Bearer ' + chi.token }, body: dati });
  return r.json();
}
async function allega(id, ruolo, nome) {
  const c = ok(await carica(manuel, PDF(nome), nome));
  return ok(await manuel('allegaVoce', { idImpegno: id, idFile: c.file.id, ruolo }));
}
const notifiche = async tipo => ok(await manuel('notifiche', {})).notifiche.filter(n => !tipo || n.tipo === tipo);
const giro = () => s.wisper.giroPromemoria();

let voce;
let fornitore;

test('1. la voce: assicurazione annuale senza importo, coi dati per pagare e quattro promemoria', async () => {
  fornitore = db().riga("SELECT id, nome FROM soggetti WHERE id = 'F004'");
  const r = ok(await manuel('salvaImpegno', { impegno: {
    tipo: 'altro', verso: 'uscita', descrizione: 'Assicurazione auto', categoria: 'Assicurazione', dettagli: 'Polizza RC auto del Doblò',
    scadenza: piuGiorni(t(), 15), importo: '', idSoggetto: fornitore.id, beneficiario: 'Assicurazioni Esempio Spa', iban: 'it60 x054 2811 1010 0000 0123 456',
    causale: 'Polizza 123456 rinnovo', linkPagamento: 'https://esempio.it/paga', ricorrenza: { regola: 'anni', ogni: 1 },
    promemoria: [{ giorni: 15 }, { giorni: 7 }, { giorni: 0, email: true }, { giorni: -3, ripetiGiorni: 7 }],
  } }));
  voce = r.impegno;
  assert.deepEqual([voce.importo, voce.importoDaScrivere, voce.categoria, voce.categoriaNome, voce.iban, voce.statoVisto, voce.statoDocumenti, voce.promemoriaAttivi],
    [null, true, 'assicurazioni', 'Assicurazioni', IBAN, 'Da pagare', 'mancano', 4]);
  // 30/11/2026 (fiscalita.md): una spesa sta in Fiscalita'. Le app di prima non mandano la sezione: la danno le parole.
  assert.deepEqual([voce.sezione, voce.annoRiferimento, voce.statoDocumentiVisto, voce.documentiMancanti], ['spese', Number(voce.scadenza.slice(0, 4)), 'Manca il documento', ['Documento']]);
  assert.equal(voce.prossimoPromemoria, t(), 'il primo promemoria (15 giorni prima) e\' oggi');
  const sc = ok(await manuel('voce', { id: voce.id }));
  assert.deepEqual(sc.promemoria.map(p => p.frase), ['15 giorni prima', '7 giorni prima', 'Il giorno della scadenza', '3 giorni dopo, poi ogni 7 giorni finché resta aperta']);
  assert.equal(sc.serie.length, 1, 'l\'anno dopo e\' oltre i 12 mesi: nasce quando questo e\' pagato');
  // La serie ricorda i promemoria (per i periodi che nasceranno).
  const ric = db().riga('SELECT modello FROM ricorrenze WHERE id = ?', voce.idRicorrenza);
  assert.equal(JSON.parse(ric.modello).promemoria.length, 4);
});

test('2. il promemoria 15 giorni prima: una notifica sola sulla campanella, anche se il giro passa di nuovo', async () => {
  const prima = (await notifiche('promemoria_scadenza')).length;
  await giro();
  await giro();
  const n = await notifiche('promemoria_scadenza');
  assert.equal(n.length, prima + 1);
  assert.equal(n[0].titolo, 'Scade fra 15 giorni: Assicurazione auto');
  assert.match(n[0].dettaglio, /importo da scrivere/);
  assert.deepEqual(n[0].collegamento, { pagina: 'voce', id: voce.id, sezione: 'spese' });
});

test('3. la voce nel calendario e nel riepilogo (in arrivo, da pagare)', async () => {
  const r = ok(await manuel('scadenzeSoldi', { da: t(), a: piuGiorni(t(), 31) }));
  assert.ok(r.voci.some(v => v.id === voce.id));
  assert.ok(r.conteggi.inArrivo >= 1 && r.conteggi.daPagare >= 1);
  assert.ok(r.fiscale.spese.some(c => c.id === 'assicurazioni' && c.nome === 'Assicurazioni'));
  const f = ok(await manuel('scadenzeSoldi', { segmento: 'daPagare', categoria: 'assicurazioni', idSoggetto: fornitore.id }));
  assert.deepEqual(f.voci.map(v => v.id), [voce.id]);
  assert.deepEqual(ok(await manuel('scadenzeSoldi', { segmento: 'daIncassare', categoria: 'assicurazioni' })).voci, []);
});

test('4. la polizza allegata e l\'importo confermato: allegare non segna pagato', async () => {
  const sc = await allega(voce.id, 'iniziale', 'Polizza 2026.pdf');
  assert.deepEqual([sc.impegno.stato, sc.impegno.statoVisto, sc.impegno.statoDocumenti, sc.impegno.allegati.iniziale], ['aperto', 'Da pagare', 'completi', 1]);
  assert.equal(sc.allegati[0].ruoloNome, 'Documento iniziale');
  // Il file si legge con banche e soldi (anche chi legge e basta), non da chi non ha banche.
  assert.equal((await lettura.file(sc.allegati[0].idFile)).status, 200);
  assert.equal((await marco.file(sc.allegati[0].idFile)).status, 403);
  // Anche un'immagine (la foto dell'avviso) si allega.
  const c = await fetch(s.url + '/carica?' + new URLSearchParams({ nome: 'avviso.png', mime: 'image/png', per: 'impegno' }), { method: 'POST', headers: { Authorization: 'Bearer ' + manuel.token }, body: PNG }).then(r => r.json());
  const sc2 = ok(await manuel('allegaVoce', { idImpegno: voce.id, idFile: c.file.id, ruolo: 'altro' }));
  ok(await manuel('togliAllegatoVoce', { id: sc2.allegati.find(a => a.ruolo === 'altro').id }));
  const conf = ok(await manuel('salvaImpegno', { impegno: { id: voce.id, importo: '480,00' }, perRicorrenza: 'questa' }));
  assert.deepEqual([conf.impegno.importo, conf.impegno.daPagare, conf.impegno.quantiAllegati], [480, 480, 1]);
});

test('5. pagato con bonifico, la disposizione allegata e la quietanza attesa fra 5 giorni; nasce l\'anno dopo, vuoto', async () => {
  // 30/11/2026 (fiscalita.md): si paga senza la banca: una data, nessun movimento (conto e modalita' delle app di prima si ignorano).
  const p = ok(await manuel('segnaPagamento', { idImpegno: voce.id, data: t(), modalita: 'bonifico', quietanza: { attesa: true, fraGiorni: 5 } }));
  assert.deepEqual([p.movimento, p.impegno.pagatoFuori, p.impegno.dataPagamento, p.impegno.pagatoConMovimento], [undefined, 480, t(), false]);
  assert.deepEqual([p.impegno.stato, p.impegno.statoVisto, p.impegno.quietanza, p.impegno.statoDocumenti, p.impegno.documentiMancanti], ['pagato', 'Pagato', 'attesa', 'mancano', ['Quietanza']]);
  const sc = await allega(voce.id, 'disposizione', 'Disposizione bonifico.pdf');
  assert.equal(sc.impegno.quietanza, 'attesa', 'la disposizione non e\' la quietanza');
  assert.equal(sc.pagamenti.length, 0);
  const q = sc.promemoria.find(x => x.tipo === 'quietanza');
  assert.deepEqual([q.data, q.prossimo, q.stato], [piuGiorni(t(), 5), piuGiorni(t(), 5), 'attivo']);
  // Il periodo dopo: stessa categoria, beneficiario e promemoria; importo, pagamenti e allegati da compilare.
  assert.equal(sc.serie.length, 2);
  const dopo = ok(await manuel('voce', { id: sc.serie[1].id }));
  assert.deepEqual([dopo.impegno.scadenza, dopo.impegno.importo, dopo.impegno.categoria, dopo.impegno.beneficiario, dopo.impegno.quantiAllegati, dopo.pagamenti.length, dopo.promemoria.length],
    [piuGiorni(t(), 15).replace(/^\d{4}/, y => String(Number(y) + 1)), null, 'assicurazioni', 'Assicurazioni Esempio Spa', 0, 0, 4]);
  assert.deepEqual([dopo.impegno.sezione, dopo.impegno.annoRiferimento], ['spese', Number(dopo.impegno.scadenza.slice(0, 4))], 'ogni periodo ha il suo anno di riferimento');
  // Nel riepilogo: pagato, ma tra le quietanze da caricare (stato dei soldi e dei documenti separati).
  // (Fra le quietanze da caricare c'e' anche l'F24 di ottobre dei dati di esempio: una tassa pagata la aspetta.)
  const r = ok(await manuel('scadenzeSoldi', { segmento: 'quietanze', sezione: 'spese' }));
  assert.deepEqual(r.voci.map(v => v.id), [voce.id]);
  assert.ok(!ok(await manuel('scadenzeSoldi', { segmento: 'daPagare' })).voci.some(v => v.id === voce.id));
});

test('6. il promemoria della quietanza: parte il suo giorno, si rimanda, i promemoria della scadenza tacciono (pagata)', async () => {
  const sc = ok(await manuel('voce', { id: voce.id }));
  const q = sc.promemoria.find(x => x.tipo === 'quietanza');
  ok(await manuel('promemoriaData', { id: q.id, data: t() }));
  const prima = (await notifiche('promemoria_quietanza')).length;
  await giro();
  const n = await notifiche('promemoria_quietanza');
  assert.equal(n.length, prima + 1);
  assert.equal(n[0].titolo, 'Carica la quietanza: Assicurazione auto');
  assert.match(n[0].dettaglio, /resta tra i documenti mancanti/);
  const r = ok(await manuel('rimandaPromemoria', { id: q.id, giorni: 3 }));
  assert.deepEqual([r.promemoria.data, r.promemoria.prossimo, r.promemoria.ultimoIl], [piuGiorni(t(), 3), piuGiorni(t(), 3), '']);
  assert.equal(ok(await manuel('voce', { id: voce.id })).impegno.prossimoPromemoria, piuGiorni(t(), 3), 'pagata: contano solo i promemoria della quietanza');
});

test('7. la quietanza allegata chiude la richiesta e il suo promemoria', async () => {
  const sc = await allega(voce.id, 'quietanza', 'Quietanza 2026.pdf');
  assert.deepEqual([sc.impegno.quietanza, sc.impegno.statoDocumenti, sc.impegno.documentiMancanti, sc.impegno.allegati.quietanza, sc.impegno.allegati.disposizione], ['arrivata', 'completi', [], 1, 1]);
  assert.equal(sc.promemoria.find(x => x.tipo === 'quietanza').stato, 'chiuso');
  assert.deepEqual(ok(await manuel('scadenzeSoldi', { segmento: 'quietanze', sezione: 'spese' })).voci.map(v => v.id), []);
  // Riclassificata come "altro" torna attesa; di nuovo quietanza, arrivata.
  const a = sc.allegati.find(x => x.ruolo === 'quietanza');
  assert.equal(ok(await manuel('cambiaAllegatoVoce', { id: a.id, ruolo: 'altro' })).impegno.quietanza, 'attesa');
  assert.equal(ok(await manuel('cambiaAllegatoVoce', { id: a.id, ruolo: 'quietanza' })).impegno.quietanza, 'arrivata');
});

let dich;
test('8. la dichiarazione dei redditi di un anno: le voci ci entrano da sole, le nove parti, il pacchetto, il promemoria, la consegna', async () => {
  const anno = ok(await manuel('voce', { id: voce.id })).impegno.annoRiferimento;
  // Un'altra spesa dello stesso anno, registrata coi campi della mappa e senza documenti: la descrizione la propone Wisper.
  const spesa = ok(await manuel('salvaImpegno', { impegno: { sezione: 'spese', categoria: 'sanitarie_ts', tipologia: 'Visita specialistica', annoRiferimento: anno,
    dataDocumento: piuGiorni(t(), -40), importo: 120 } })).impegno;
  assert.deepEqual([spesa.descrizione, spesa.scadenza, spesa.categoriaNome, spesa.annoRiferimento],
    ['Spese sanitarie presenti in Tessera Sanitaria · Visita specialistica · ' + anno, piuGiorni(t(), -40), 'Spese sanitarie presenti in Tessera Sanitaria', anno]);
  const d = ok(await manuel('dichiarazioneAnno', { anno }));
  assert.equal(d.dichiarazione.nome, 'Dichiarazione ' + (anno + 1) + ' · redditi ' + anno);
  assert.equal(d.dichiarazione.id, null, 'chi legge non scrive: la riga nasce alla prima cosa scritta');
  assert.deepEqual(d.parti.map(p => p.nome), ['Sintesi', 'Dati generali', 'Altri dati', 'Altri redditi', 'Immobili', 'Sintesi entrate', 'Spese personali', 'Sintesi F24', 'Crediti imposta']);
  const cat = id => d.spese.categorie.find(c => c.id === id);
  assert.ok(cat('assicurazioni').voci.some(v => v.id === voce.id), 'la voce entra da sola, dal suo anno di riferimento');
  assert.deepEqual(cat('sanitarie_ts').voci.map(v => [v.id, v.documentiMancanti]), [[spesa.id, ['Documento']]]);
  assert.ok(d.sintesi.mancaDocumento >= 1 && d.sintesi.spese.quante >= 2);
  assert.match(d.parti[0].riga, /^Manca/);
  assert.ok(Array.isArray(d.generali.studio) && Array.isArray(d.entrate.mesi));
  // Una parte libera: note, stato e un documento. La dichiarazione nasce adesso.
  const p1 = ok(await manuel('salvaParteDichiarazione', { anno, parte: 'immobili', note: 'Casa di abitazione: nessuna variazione', stato: 'fatto' }));
  dich = p1.dichiarazione;
  assert.ok(dich.id);
  const c1 = ok(await carica(manuel, PDF('visura'), 'Visura catastale.pdf'));
  const p2 = ok(await manuel('allegaDichiarazione', { anno, parte: 'immobili', idFile: c1.file.id }));
  assert.deepEqual([p2.immobili.note, p2.immobili.stato, p2.immobili.allegati.map(a => a.nome), p2.parti.find(p => p.id === 'immobili').riga],
    ['Casa di abitazione: nessuna variazione', 'fatto', ['Visura catastale.pdf'], 'Fatto']);
  assert.equal((await lettura.file(c1.file.id)).status, 200);
  assert.equal((await marco.file(c1.file.id)).status, 403);
  assert.match((await manuel('salvaParteDichiarazione', { anno, parte: 'spese', note: 'x' })).errore, /^Parte: generali/);
  assert.equal((await lettura('salvaParteDichiarazione', { anno, parte: 'immobili', note: 'x' })).permesso, false);
  // Il pacchetto: il riepilogo, le spese per categoria coi loro documenti, i documenti delle parti.
  const p = ok(await manuel('pacchettoDichiarazione', { anno }));
  assert.equal(p.nome, 'Dichiarazione ' + (anno + 1) + ' · redditi ' + anno + '.zip');
  const z = leggiZip(Buffer.from(p.base64, 'base64'));
  assert.equal(z.nomi[0], 'Riepilogo.csv');
  assert.ok(z.nomi.some(n => /^Spese personali\/Assicurazioni\/\d{2} Assicurazione auto\/Quietanza - Quietanza 2026\.pdf$/.test(n)), z.nomi.join(', '));
  assert.ok(z.nomi.indexOf('Immobili/Visura catastale.pdf') >= 0, z.nomi.join(', '));
  const csv = z.leggi('Riepilogo.csv').toString('utf8');
  assert.match(csv, /Spese personali;Assicurazioni;;Assicurazione auto;.*480,00/);
  assert.match(csv, /Visita specialistica.*;Documento;/);
  assert.match(csv, /Immobili;.*Fatto;Visura catastale\.pdf;;Casa di abitazione/);
  // Il promemoria della dichiarazione, con l'anno, indipendente da scadenze e pagamenti.
  const pr = ok(await manuel('promemoriaData', { tipo: 'dichiarazione', anno, data: t(), nota: 'Portare tutto al commercialista' }));
  await giro();
  const n = await notifiche('promemoria_dichiarazione');
  assert.equal(n[0].titolo, 'Prepara i documenti: ' + dich.nome);
  assert.match(n[0].dettaglio, /^\d+ voci · \d+ con documenti mancanti · Portare tutto al commercialista$/);
  assert.deepEqual(n[0].collegamento, { pagina: 'dichiarazione', id: dich.id, anno });
  // Consegnata: il promemoria si ferma. Poi riaperta.
  const c = ok(await manuel('consegnaDichiarazione', { anno, consegnata: true }));
  assert.equal(c.dichiarazione.consegnata, true);
  const dopo = ok(await manuel('dichiarazioneAnno', { anno }));
  assert.match(dopo.parti[0].riga, /^Consegnata il /);
  assert.equal(dopo.promemoria.find(x => x.id === pr.promemoria.id).prossimo, '');
  ok(await manuel('consegnaDichiarazione', { anno, consegnata: false }));
  // Un documento della parte si toglie.
  assert.deepEqual(ok(await manuel('togliAllegatoDichiarazione', { id: p2.immobili.allegati[0].id })).immobili.allegati, []);
});

test('promemoria senza doppioni: la scadenza spostata li sposta; uno "prima" superato da uno piu\' vicino gia\' partito tace', async () => {
  const v = ok(await manuel('salvaImpegno', { impegno: { tipo: 'altro', descrizione: 'Canone software', categoria: 'abbonamento', scadenza: piuGiorni(t(), 7), importo: 99,
    promemoria: [{ giorni: 7 }, { giorni: 15 }] } })).impegno;
  await giro();
  let n = await notifiche('promemoria_scadenza');
  assert.equal(n[0].titolo, 'Scade fra 7 giorni: Canone software', 'il 15 e il 7 dovuti insieme: una notifica sola');
  const quante = n.length;
  // Spostata di 10 giorni: il 7 riparte fra 10 giorni; il 15 (cade fra 2 giorni) parte la' (per la scadenza nuova).
  ok(await manuel('salvaImpegno', { impegno: { id: v.id, scadenza: piuGiorni(t(), 17) } }));
  const sc = ok(await manuel('voce', { id: v.id }));
  assert.deepEqual(sc.promemoria.map(p => [p.giorni, p.prossimo]), [[15, piuGiorni(t(), 2)], [7, piuGiorni(t(), 10)]]);
  // Spostata a fra 3 giorni e passata una notte: parte il "7 prima" (dovuto), il 15 e' superato e tace.
  ok(await manuel('salvaImpegno', { impegno: { id: v.id, scadenza: piuGiorni(t(), 3) } }));
  db().esegui("UPDATE promemoria SET ultimo_il = ? WHERE impegno_id = ? AND ultimo_il = ?", piuGiorni(t(), -1), v.id, t());
  await giro();
  n = await notifiche('promemoria_scadenza');
  assert.equal(n.length, quante + 1);
  assert.equal(n[0].titolo, 'Scade fra 3 giorni: Canone software');
  assert.ok(db().righe("SELECT mandato_per FROM promemoria WHERE impegno_id = ? AND stato = 'attivo'", v.id).every(p => p.mandato_per === piuGiorni(t(), 3)));
  // Togliere un promemoria lo chiude; i promemoria della scadenza di una voce pagata non partono.
  const s2 = ok(await manuel('salvaPromemoria', { idImpegno: v.id, promemoria: [{ giorni: 0 }] }));
  assert.deepEqual(s2.promemoria.map(p => p.giorni), [0]);
});

test('scaduta: il promemoria "dopo" si ripete finche\' resta aperta; l\'email parte a chi l\'ha chiesta', async () => {
  const mandate = [];
  const vero = s.wisper.postino;
  s.wisper.postino = { configurato: () => true, email: async m => { mandate.push(m); return { ok: true }; } };
  try {
    const v = ok(await manuel('salvaImpegno', { impegno: { tipo: 'tributo', descrizione: 'Tassa rifiuti', categoria: 'imposta', scadenza: piuGiorni(t(), -3), importo: 210,
      promemoria: [{ giorni: 7 }, { giorni: -3, ripetiGiorni: 2, email: true }] } })).impegno;
    assert.equal(v.statoVisto, 'Scaduto');
    const r = await giro();
    assert.ok(r.email >= 1);
    const e = mandate.find(m => /Tassa rifiuti/.test(m.oggetto));
    assert.equal(e.a, 'manuel@esempio.it');
    assert.equal(e.oggetto, 'Wisper · Scaduta da 3 giorni: Tassa rifiuti');
    assert.ok(ok(await manuel('scadenzeSoldi', { segmento: 'scadute' })).voci.some(x => x.id === v.id));
    // Fra due giorni di nuovo (una sola volta al giorno), e il "7 prima" non parte dopo la scadenza.
    const p = db().riga("SELECT * FROM promemoria WHERE impegno_id = ? AND giorni = -3", v.id);
    assert.equal(ok(await manuel('voce', { id: v.id })).promemoria.find(x => x.id === p.id).prossimo, piuGiorni(t(), 2));
    assert.equal(ok(await manuel('voce', { id: v.id })).promemoria.find(x => x.giorni === 7).prossimo, '');
  } finally { s.wisper.postino = vero; }
});

test('le entrate: un compenso si incassa (le parole dell\'incasso)', async () => {
  const v = ok(await manuel('salvaImpegno', { impegno: { tipo: 'altro', verso: 'entrata', descrizione: 'Compenso collaudo', categoria: 'compenso', scadenza: piuGiorni(t(), 20), importo: 900 } })).impegno;
  assert.deepEqual([v.statoVisto, v.soldiDi], ['Da incassare', '']);
  assert.ok(ok(await manuel('scadenzeSoldi', { segmento: 'daIncassare' })).voci.some(x => x.id === v.id));
  const i = ok(await manuel('segnaPagamento', { idImpegno: v.id, importo: 400, modalita: 'bonifico' }));
  assert.deepEqual([i.movimento.verso, i.impegno.statoVisto, i.impegno.daPagare], ['entrata', 'Incassato in parte', 500]);
});

// 30/11/2026 (scadenziario.md §10): i soldi di una voce collegata a una parcella o a una fattura ricevuta sono quelli
// del documento: nella cassa si contano una volta sola, e il pagamento si registra una volta sola, da una parte o dall'altra.
const centesimi = n => Math.round(n * 100) / 100;
const cassa = async () => { const r = ok(await manuel('scadenziario', { a: piuGiorni(t(), 400) })); return (r.scaduti || []).concat(...(r.giorni || []).map(g => g.righe)); };
const somma = (l, verso) => centesimi(l.filter(x => x.verso === verso).reduce((a, x) => a + (x.importo || 0), 0));

test('una voce collegata a una parcella: i soldi si contano una volta e l\'incasso va sulla parcella', async () => {
  const prima = await cassa();
  const rf = prima.find(x => x.tipo === 'fattura' && x.stato !== 'da_emettere');
  assert.ok(rf, 'nei dati di prova c\'e\' una parcella emessa da incassare');
  const residuo = centesimi(prima.filter(x => x.tipo === 'fattura' && x.id === rf.id).reduce((a, x) => a + x.importo, 0));
  const v = ok(await manuel('salvaImpegno', { impegno: { tipo: 'altro', verso: 'entrata', descrizione: 'Saldo della parcella', categoria: 'compenso', scadenza: piuGiorni(t(), 10), idFattura: rf.id } })).impegno;
  // Senza importo suo prende quello della parcella: da incassare resta il residuo della parcella (gia' incassata in parte o no).
  const comEra = v.pagato > 0 ? 'Incassato in parte' : 'Da incassare';
  assert.deepEqual([v.soldiDi, v.importoDaScrivere, v.daPagare, centesimi(v.importo - v.pagato), v.statoVisto], ['fattura', false, residuo, residuo, comEra]);
  assert.equal(somma(await cassa(), 'entrata'), somma(prima, 'entrata'), 'la cassa conta la parcella, non anche la voce');
  // Un movimento non si abbina alla voce: si abbina alla parcella.
  const conto = db().riga('SELECT id FROM conti ORDER BY id LIMIT 1');
  const no = await manuel('salvaMovimento', { movimento: { idConto: conto.id, verso: 'entrata', importo: 10, abbinamenti: [{ tipo: 'impegno', id: v.id, importo: 10 }] } });
  assert.match(no.errore, /è collegata a .+: abbina il movimento a quella/);
  // L'incasso segnato dalla voce: un movimento solo, abbinato alla parcella.
  const i = ok(await manuel('segnaPagamento', { idImpegno: v.id, modalita: 'bonifico' }));
  assert.deepEqual([i.movimento.verso, i.movimento.importo, i.movimento.modalita, i.impegno.stato, i.impegno.statoVisto], ['entrata', residuo, 'bonifico', 'pagato', 'Incassato']);
  assert.deepEqual(i.movimento.abbinamenti.map(a => [a.tipo, a.id]), [['fattura', rf.id]]);
  assert.ok(!(await cassa()).some(x => x.tipo === 'fattura' && x.id === rf.id), 'la parcella e\' incassata');
  assert.deepEqual(ok(await manuel('voce', { id: v.id })).pagamenti.filter(m => m.id === i.movimento.id).map(m => m.abbinato), [residuo]);
  assert.match((await manuel('segnaPagamento', { idImpegno: v.id })).errore, /già incassata/);
  // Una voce collegata si toglie anche se la parcella e' incassata (i pagamenti sono della parcella): qui resta.
  // Annullato il movimento, tornano da incassare tutte e due.
  ok(await manuel('annullaMovimento', { id: i.movimento.id, motivo: 'prova' }));
  assert.equal(ok(await manuel('voce', { id: v.id })).impegno.statoVisto, comEra);
  assert.equal(somma(await cassa(), 'entrata'), somma(prima, 'entrata'));
  // Una voce che ha gia' incassi suoi non si collega dopo (gli stessi soldi finirebbero contati due volte).
  const sola = ok(await manuel('salvaImpegno', { impegno: { tipo: 'altro', verso: 'entrata', descrizione: 'Rimborso', scadenza: piuGiorni(t(), 5), importo: 50 } })).impegno;
  ok(await manuel('segnaPagamento', { idImpegno: sola.id, importo: 20 }));
  assert.match((await manuel('salvaImpegno', { impegno: { id: sola.id, idFattura: rf.id } })).errore, /ha già incassi registrati/);
});

test('una spesa collegata a una fattura ricevuta: pagata dalla fattura, la voce lo vede', async () => {
  const prima = await cassa();
  const rr = prima.find(x => x.tipo === 'ricevuta');
  assert.ok(rr, 'nei dati di prova c\'e\' una fattura ricevuta da pagare');
  const residuo = centesimi(prima.filter(x => x.tipo === 'ricevuta' && x.id === rr.id).reduce((a, x) => a + x.importo, 0));
  const v = ok(await manuel('salvaImpegno', { impegno: { tipo: 'altro', descrizione: 'Fattura del fornitore', categoria: 'utenza', scadenza: piuGiorni(t(), 6), importo: residuo, idRicevuta: rr.id } })).impegno;
  assert.deepEqual([v.soldiDi, v.daPagare], ['ricevuta', residuo]);
  assert.equal(somma(await cassa(), 'uscita'), somma(prima, 'uscita'), 'la cassa conta la fattura ricevuta, non anche la voce');
  const p = ok(await manuel('segnaPagamento', { idRicevuta: rr.id }));
  const sc = ok(await manuel('voce', { id: v.id }));
  assert.deepEqual([sc.impegno.stato, sc.impegno.statoVisto, sc.pagamenti.map(m => m.id)], ['pagato', 'Pagato', [p.movimento.id]]);
  ok(await manuel('annullaMovimento', { id: p.movimento.id, motivo: 'prova' }));
  assert.equal(ok(await manuel('voce', { id: v.id })).impegno.statoVisto, 'Da pagare');
});

test('aperte, proposte e l\'ordine di "tutte": prima quello che resta da fare', async () => {
  const daFare = v => v.stato === 'aperto' || v.stato === 'in_parte' || v.quietanza === 'attesa';
  const tutte = ok(await manuel('scadenzeSoldi', {}));
  const primaChiusa = tutte.voci.findIndex(v => !daFare(v));
  assert.ok(primaChiusa > 0, 'in cima quelle da fare');
  assert.ok(tutte.voci.slice(primaChiusa).every(v => !daFare(v)));
  const aperteDate = tutte.voci.slice(0, primaChiusa).map(v => v.scadenza);
  const chiuseDate = tutte.voci.slice(primaChiusa).map(v => v.scadenza);
  assert.deepEqual(aperteDate, aperteDate.slice().sort(), 'le aperte dalla piu\' vicina');
  assert.deepEqual(chiuseDate, chiuseDate.slice().sort().reverse(), 'le chiuse dalla piu\' recente');
  const aperte = ok(await manuel('scadenzeSoldi', { segmento: 'aperte' }));
  assert.ok(aperte.voci.length > 0 && aperte.voci.every(daFare));
  assert.equal(aperte.conteggi.aperte, aperte.voci.length);
  // Le proposte di Wisper (il riquadro della Dashboard porta qui).
  db().esegui("UPDATE impegni SET confermato = 0 WHERE id = (SELECT id FROM impegni WHERE annullato = 0 AND descrizione = 'Canone software' LIMIT 1)");
  const proposte = ok(await manuel('scadenzeSoldi', { segmento: 'proposte' }));
  assert.ok(proposte.voci.length >= 1 && proposte.voci.every(v => v.proposta));
  assert.equal(proposte.conteggi.proposte, proposte.voci.length);
  db().esegui("UPDATE impegni SET confermato = 1 WHERE descrizione = 'Canone software'");
});

test('il pacchetto tiene le estensioni dei nomi lunghi; le entrate richiamate a mano: la raccolta riaperta rimette da consegnare le sue', async () => {
  const v = ok(await manuel('salvaImpegno', { impegno: { sezione: 'spese', categoria: 'assicurazioni', descrizione: 'Polizza dello studio', annoRiferimento: 2025,
    dataDocumento: piuGiorni(t(), 12), importo: 300 } })).impegno;
  const lungo = 'Disposizione_di_bonifico_del_12_dicembre_2026_polizza_dello_studio_banca_di_esempio.pdf';
  await allega(v.id, 'disposizione', lungo);
  const altra = ok(await manuel('salvaImpegno', { impegno: { sezione: 'spese', categoria: 'previdenza_obbligatoria', descrizione: 'Contributo previdenziale', annoRiferimento: 2025,
    dataDocumento: piuGiorni(t(), 30), importo: 80 } })).impegno;
  await allega(altra.id, 'iniziale', 'Avviso.pdf');
  const nomi = leggiZip(Buffer.from(ok(await manuel('pacchettoDichiarazione', { anno: 2025 })).base64, 'base64')).nomi.filter(n => n !== 'Riepilogo.csv');
  assert.equal(nomi.length, 2);
  assert.ok(nomi.every(n => /\.pdf$/.test(n)), nomi.join(', '));
  assert.ok(nomi.every(n => n.split('/').pop().length <= 80), nomi.join(', '));
  // Le entrate si richiamano ancora a mano e stanno fra gli Altri redditi. Una segnata consegnata da sola, poi la
  // raccolta consegnata e riaperta: torna da consegnare solo l'altra.
  const e1 = ok(await manuel('salvaImpegno', { impegno: { verso: 'entrata', descrizione: 'Affitto percepito', scadenza: piuGiorni(t(), 12), importo: 300 } })).impegno;
  const e2 = ok(await manuel('salvaImpegno', { impegno: { verso: 'entrata', descrizione: 'Rimborso della polizza', scadenza: piuGiorni(t(), 30), importo: 80 } })).impegno;
  assert.deepEqual([e1.sezione, e1.annoRiferimento], ['', null]);
  const r = ok(await manuel('richiamaInDichiarazione', { idImpegno: e1.id, annoImposta: 2025 }));
  const r2 = ok(await manuel('richiamaInDichiarazione', { idImpegno: e2.id, idDichiarazione: r.dichiarazione.id }));
  assert.deepEqual(ok(await manuel('dichiarazioneAnno', { anno: 2025 })).altriRedditi.voci.map(x => x.voce.descrizione).sort(), ['Affitto percepito', 'Rimborso della polizza']);
  ok(await manuel('cambiaVoceDichiarazione', { id: r2.voce.id, consegnata: true }));
  ok(await manuel('consegnaDichiarazione', { id: r.dichiarazione.id, consegnata: true }));
  const riaperta = ok(await manuel('consegnaDichiarazione', { id: r.dichiarazione.id, consegnata: false }));
  assert.equal(riaperta.dichiarazione.consegnata, false);
  assert.deepEqual(riaperta.voci.map(x => [x.voce.descrizione, x.consegnata]).sort(), [['Affitto percepito', false], ['Rimborso della polizza', true]]);
  assert.ok(ok(await manuel('scadenzeSoldi', { segmento: 'dichiarazione' })).voci.some(x => x.id === e1.id));
  // Una spesa richiamata da un'app di prima: prende quell'anno di riferimento.
  ok(await manuel('richiamaInDichiarazione', { idImpegno: v.id, annoImposta: 2024 }));
  assert.equal(ok(await manuel('voce', { id: v.id })).impegno.annoRiferimento, 2024);
});

test('la quietanza tolta: non chiesta non lascia niente; chiesta torna attesa e il promemoria riparte', async () => {
  const v = ok(await manuel('salvaImpegno', { impegno: { tipo: 'altro', descrizione: 'Bolletta della luce', categoria: 'utenza', scadenza: piuGiorni(t(), 20), importo: 100 } })).impegno;
  const a1 = await allega(v.id, 'quietanza', 'Ricevuta per sbaglio.pdf');
  assert.equal(a1.impegno.quietanza, 'arrivata');
  const tolta = ok(await manuel('togliAllegatoVoce', { id: a1.allegati[0].id }));
  assert.deepEqual([tolta.impegno.quietanza, tolta.impegno.statoDocumentiVisto, tolta.impegno.statoVisto], ['', 'Manca il documento', 'Da pagare']);
  assert.ok(!ok(await manuel('scadenzeSoldi', { segmento: 'quietanze' })).voci.some(x => x.id === v.id));
  // Chiesta col promemoria fra 5 giorni, arrivata (il promemoria si chiude), tolta: di nuovo attesa, il promemoria riparte.
  ok(await manuel('segnaPagamento', { idImpegno: v.id, quietanza: { attesa: true, fraGiorni: 5 } }));
  const a2 = await allega(v.id, 'quietanza', 'Quietanza luce.pdf');
  assert.equal(a2.impegno.quietanza, 'arrivata');
  assert.equal(a2.promemoria.find(p => p.tipo === 'quietanza').stato, 'chiuso');
  const tolta2 = ok(await manuel('togliAllegatoVoce', { id: a2.allegati.find(x => x.ruolo === 'quietanza').id }));
  const p = tolta2.promemoria.find(x => x.tipo === 'quietanza');
  assert.deepEqual([tolta2.impegno.quietanza, tolta2.impegno.statoDocumenti, p.stato, p.prossimo], ['attesa', 'mancano', 'attivo', piuGiorni(t(), 5)]);
  // "Non serve": non torna piu' attesa nemmeno dopo.
  ok(await manuel('quietanza', { idImpegno: v.id, attesa: false }));
  const a3 = await allega(v.id, 'quietanza', 'Quietanza luce 2.pdf');
  assert.equal(ok(await manuel('togliAllegatoVoce', { id: a3.allegati.find(x => x.ruolo === 'quietanza').id })).impegno.quietanza, '');
});

test('una voce che diventa una serie coi promemoria nella stessa richiesta: li hanno tutti i periodi', async () => {
  const v = ok(await manuel('salvaImpegno', { impegno: { tipo: 'altro', descrizione: 'Abbonamento rivista', categoria: 'abbonamento', scadenza: piuGiorni(t(), 25), importo: 30 } })).impegno;
  ok(await manuel('salvaImpegno', { impegno: { id: v.id, ricorrenza: { regola: 'mesi', ogni: 1 }, promemoria: [{ giorni: 7 }] } }));
  const serie = ok(await manuel('voce', { id: v.id })).serie;
  assert.ok(serie.length >= 12);
  for (const o of serie.slice(0, 3)) {
    assert.deepEqual(ok(await manuel('voce', { id: o.id })).promemoria.filter(p => p.tipo === 'scadenza').map(p => p.giorni), [7]);
  }
});

test('i controlli: IBAN, avviso pagoPA, link, parcella su una spesa, ruolo, promemoria', async () => {
  const base = { tipo: 'altro', descrizione: 'Prova', scadenza: t() };
  assert.equal((await manuel('salvaImpegno', { impegno: Object.assign({ iban: 'IT00X123' }, base) })).errore, 'IBAN: non sembra giusto');
  assert.equal((await manuel('salvaImpegno', { impegno: Object.assign({ avvisoPagopa: '1234' }, base) })).errore, 'Avviso pagoPA: il codice ha 18 cifre');
  assert.match((await manuel('salvaImpegno', { impegno: Object.assign({ linkPagamento: 'javascript:alert(1)' }, base) })).errore, /https/);
  assert.match((await manuel('salvaImpegno', { impegno: Object.assign({ linkPagamento: 'http://pagamenti.esempio.it/x' }, base) })).errore, /https/);
  const f = db().riga('SELECT id FROM fatture ORDER BY id LIMIT 1');
  if (f) assert.equal((await manuel('salvaImpegno', { impegno: Object.assign({ idFattura: f.id }, base) })).errore, 'Una parcella si collega a un\'entrata');
  assert.equal((await manuel('salvaImpegno', { impegno: Object.assign({ idCommessa: 'NONCE' }, base) })).errore, 'Commessa NONCE non trovata');
  assert.match((await manuel('salvaImpegno', { impegno: Object.assign({ promemoria: [{ giorni: 3, ripetiGiorni: 2 }] }, base) })).errore, /Si ripete solo/);
  assert.match((await manuel('salvaImpegno', { impegno: Object.assign({ promemoria: [{ giorni: 3, interno: false }] }, base) })).errore, /campanella o l'email/);
  assert.match((await manuel('salvaImpegno', { impegno: Object.assign({ promemoria: [{ giorni: 3 }, { giorni: 3 }] }, base) })).errore, /Due promemoria uguali/);
  const c = ok(await carica(manuel, PDF('x'), 'x.pdf'));
  assert.match((await manuel('allegaVoce', { idImpegno: voce.id, idFile: c.file.id, ruolo: 'ricevuta' })).errore, /Che documento/);
  assert.match((await manuel('allegaVoce', { idImpegno: voce.id, idFile: 'nonce', ruolo: 'altro' })).errore, /caricalo di nuovo/);
});

test('i permessi: chi legge vede e non scrive; senza banche niente; /carica per=impegno vuole banche 2', async () => {
  ok(await lettura('voce', { id: voce.id }));
  ok(await lettura('scadenzeSoldi', {}));
  ok(await lettura('dichiarazioni', {}));
  assert.equal((await lettura('richiamaInDichiarazione', { idImpegno: voce.id, annoImposta: 2026 })).permesso, false);
  assert.equal((await lettura('salvaPromemoria', { idImpegno: voce.id, promemoria: [] })).permesso, false);
  assert.equal((await marco('scadenzeSoldi', {})).permesso, false);
  const r = await carica(lettura, PDF('y'), 'y.pdf');
  assert.equal(r.permesso, false);
  // La preferenza "Scadenze e pagamenti" c'e' per chi vede banche.
  const g = ok(await manuel('notifichePreferenze', {}));
  assert.ok(JSON.stringify(g).indexOf('promemoria_quietanza') >= 0);
});
