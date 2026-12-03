'use strict';
// Fiscalità (docs/gestionale/fiscalita.md): le regole del computer contro i casi condivisi col server e col telefono
// (server/prove/casi-fiscalita.json; le parti in soloServer valgono solo per il server), il menu e i collegamenti.
const { test } = require('node:test');
const assert = require('node:assert');
const F = require('../ui/regole-fiscalita.js');
const R = require('../ui/regole.js');
const C = require('../ui/regole-casa.js');
const casi = require('../../server/prove/casi-fiscalita.json');

test('le categorie delle due parti sono quelle dei casi, nello stesso ordine', () => {
  assert.deepEqual(F.SPESE, casi.categorie.spese);
  assert.deepEqual(F.TASSE, casi.categorie.tasse);
  const l = F.liste();
  assert.deepEqual(l.spese.map(c => [c.id, c.nome]), casi.categorie.spese);
  assert.deepEqual(l.tasse.map(c => [c.id, c.nome, c.tipologie]), casi.categorie.tasse);
  assert.ok(l.spese.every(c => !c.tipologieFisse), 'nelle spese la tipologia si scrive a mano');
  assert.deepEqual(l.tasse.filter(c => c.tipologieFisse).map(c => c.id), ['redditi', 'iva', 'imu']);
  assert.deepEqual(F.tipologieDi('tasse', 'imu'), ['IMU acconto', 'IMU acconto + saldo', 'IMU saldo']);
  assert.deepEqual(F.tipologieDi('tasse', 'tari'), []);
  assert.equal(F.nomeCategoria('spese', 'assicurazioni'), 'Assicurazioni');
  assert.equal(F.nomeCategoria('tasse', 'assicurazioni'), '', 'una categoria vale nella sua parte');
});

test('le nove parti della dichiarazione, nell\'ordine dei casi; cinque sono libere', () => {
  assert.deepEqual(F.PARTI.map(p => p.nome), casi.parti);
  assert.deepEqual(F.PARTI.filter(p => p.libera).map(p => p.id), ['generali', 'altri_dati', 'altri_redditi', 'immobili', 'crediti']);
  assert.deepEqual(F.STATI_PARTE.map(s => s[1]), ['Da fare', 'Fatto', 'Non mi riguarda']);
});

for (const k of casi.descrizione) {
  test('descrizione proposta: ' + k.atteso, () => assert.equal(F.descrizioneProposta(k.sezione, k.categoria, k.tipologia, k.anno), k.atteso));
}

for (const k of casi.nomeDichiarazione) {
  test('nome della dichiarazione dei redditi ' + k.anno, () => assert.equal(F.nomeDichiarazione(k.anno), k.atteso));
}

for (const k of casi.annoDiBase) {
  test('la dichiarazione che si apre: ' + k.nota, () => assert.equal(F.annoDichiarazioneDiBase(k.oggi, k.anni), k.atteso));
}

for (const k of casi.azione) {
  test('il pulsante giallo della scheda: ' + k.nota, () => assert.equal(F.azionePrincipale(k.voce), k.atteso));
}

for (const k of casi.mancano) {
  test('documenti che mancano: ' + (k.atteso || 'niente'), () => assert.equal(F.fraseMancano(k.mancano), k.atteso));
}

test('il menu: Fiscalità subito dopo Invoice (03/12/2026), per chi vede Banche e i soldi; non è un permesso', () => {
  const tutti = R.vociMenu(R.permessiTutti(), false).map(v => v.modulo);
  assert.equal(tutti[tutti.indexOf('fatturazione') + 1], 'fiscalita');
  assert.ok(!('fiscalita' in R.permessiTutti()), 'non è una riga dei permessi');
  assert.ok(!R.RIGHE_PERMESSI.some(r => r.modulo === 'fiscalita'));
  const vede = p => R.vociMenu(p, false).some(v => v.modulo === 'fiscalita');
  assert.equal(vede({ banche: 1, costi: 1 }), true);
  assert.equal(vede({ banche: 2 }), false, 'senza i soldi non si vede');
  assert.equal(vede({ costi: 1, fatturazione: 2 }), false, 'senza Banche non si vede');
  assert.ok(!R.vociMenu(R.permessiTutti(), true).some(v => v.modulo === 'fiscalita'), 'non per l\'esterno');
  assert.equal(R.moduloDi('#fiscalita/dichiarazione/2026'), 'fiscalita');
  assert.equal(R.paginaPermessa({ banche: 1, costi: 1 }, '#fiscalita/tasse'), true);
  assert.equal(R.paginaPermessa({ banche: 1 }, '#fiscalita/tasse'), false);
  const fai = C.VOCI_FAI.fiscalita;
  assert.deepEqual([fai.breve, fai.f, fai.t], ['Fiscalità', '#FBEFD5', '#8A5A00']);
  const altre = Object.keys(C.VOCI_FAI).filter(k => k !== 'fiscalita').map(k => C.VOCI_FAI[k]);
  assert.ok(!altre.some(v => v.f.toUpperCase() === '#FBEFD5' && v.t.toUpperCase() === '#8A5A00'), 'la coppia di colori è solo sua');
});

test('i collegamenti: le voci e la dichiarazione portano in Fiscalità, un\'entrata resta in Banche', () => {
  assert.deepEqual(R.destinazione({ pagina: 'impegni' }), { hash: '#fiscalita/tasse', filtro: {} });
  assert.deepEqual(R.destinazione({ pagina: 'impegni', id: 7 }), { hash: '#fiscalita/tasse', filtro: { id: 7 } });
  assert.deepEqual(R.destinazione({ pagina: 'impegni', filtro: { proposte: true } }), { hash: '#fiscalita/tasse', filtro: { proposte: true } });
  assert.deepEqual(R.destinazione({ pagina: 'voce', id: 12, sezione: 'tasse' }), { hash: '#fiscalita/voce/12', filtro: null });
  assert.deepEqual(R.destinazione({ pagina: 'voce', id: 12, sezione: 'spese' }), { hash: '#fiscalita/voce/12', filtro: null });
  assert.deepEqual(R.destinazione({ pagina: 'voce', id: 12 }), { hash: '#fiscalita/voce/12', filtro: null }, 'senza sezione la scheda decide da sola dove sta la voce');
  assert.deepEqual(R.destinazione({ pagina: 'voce', id: 12, sezione: '' }), { hash: '#banche/entrate', filtro: { voce: 12 } });
  assert.deepEqual(R.destinazione({ pagina: 'dichiarazione', id: 3, anno: 2026 }), { hash: '#fiscalita/dichiarazione/2026', filtro: null });
  assert.deepEqual(R.destinazione({ pagina: 'dichiarazione', id: 3 }), { hash: '#fiscalita/dichiarazione', filtro: { id: 3 } });
  assert.deepEqual(R.destinazione({ pagina: 'dichiarazione' }), { hash: '#fiscalita/dichiarazione', filtro: null });
  assert.deepEqual(R.destinazione({ pagina: 'scadenziario' }), { hash: '#banche', filtro: null }, 'lo scadenziario di cassa resta in Banche');
});

// --------------------------------------------------------------------------- i dati di esempio (visita guidata, --esempio)

const E = require('../ui/esempio.js');
const RF = require('../ui/regole-fatture.js');
const esempio = (chi, oggi) => { const d = E.crea({ chi, oggi: oggi || '2026-12-01' }); return (p, c) => E.gestisci(d, c ? 'POST' : 'GET', '/server/' + p, c); };

test('esempio: le due parti hanno voci da fare, una pagata senza quietanza e una proposta di Wisper; le entrate restano in Banche', () => {
  const g = esempio('manuel');
  const spese = g('scadenzeSoldi?sezione=spese&segmento=aperte');
  const tasse = g('scadenzeSoldi?sezione=tasse&segmento=aperte');
  const entrate = g('scadenzeSoldi?sezione=banche&segmento=aperte');
  assert.ok(spese.voci.length >= 2 && spese.voci.every(v => v.sezione === 'spese' && v.verso === 'uscita'));
  assert.ok(tasse.voci.length >= 3 && tasse.voci.every(v => v.sezione === 'tasse'));
  assert.ok(entrate.voci.length >= 2 && entrate.voci.every(v => v.sezione === '' && v.verso === 'entrata' && v.annoRiferimento === null));
  assert.equal(entrate.sezione, 'banche');
  const senzaQuietanza = tasse.voci.filter(v => v.stato === 'pagato' && v.quietanza === 'attesa');
  assert.equal(senzaQuietanza.length, 1, 'una pagata a cui manca la quietanza resta fra le cose da fare');
  assert.equal(senzaQuietanza[0].statoDocumentiVisto, 'Manca la quietanza');
  assert.equal(F.azionePrincipale(senzaQuietanza[0]), 'quietanza');
  assert.equal(tasse.conteggi.proposte, 1);
  assert.equal(g('scadenzeSoldi?sezione=tasse&segmento=proposte').voci[0].statoVisto, 'Proposta');
  assert.ok(spese.voci.some(v => v.importo === null && v.importoDaScrivere), 'una spesa con l\'importo ancora da scrivere');
  // Le categorie sono quelle delle regole, coi nomi giusti.
  spese.voci.concat(tasse.voci).forEach(v => assert.equal(v.categoriaNome, F.nomeCategoria(v.sezione, v.categoria), v.descrizione));
  assert.deepEqual(spese.fiscale.tasse.map(c => c.id), F.TASSE.map(c => c[0]));
});

test('esempio: Tutte con l\'anno, i totali, la categoria e la ricerca', () => {
  const g = esempio('manuel');
  const tutte = g('scadenzeSoldi?sezione=tasse&segmento=tutte&anno=2026');
  assert.deepEqual(tutte.anni, [2026]);
  const somma = k => Math.round(tutte.voci.reduce((t, v) => t + (v[k] || 0), 0) * 100) / 100;
  assert.deepEqual(tutte.totali, { importo: somma('importo'), pagato: somma('pagato'), daPagare: somma('daPagare') });
  const aperta = v => v.stato === 'aperto' || v.stato === 'in_parte' || v.quietanza === 'attesa';
  const primaChiusa = tutte.voci.findIndex(v => !aperta(v));
  assert.ok(primaChiusa > 0 && tutte.voci.slice(primaChiusa).every(v => !aperta(v)), 'prima quelle da fare, poi le chiuse');
  assert.equal(g('scadenzeSoldi?sezione=tasse&segmento=tutte&anno=2025').voci.length, 0);
  assert.equal(g('scadenzeSoldi?sezione=tasse&segmento=tutte&anno=tutti').voci.length, tutte.voci.length);
  assert.ok(g('scadenzeSoldi?sezione=tasse&segmento=tutte&anno=tutti&categoria=iva').voci.every(v => v.categoria === 'iva'));
  assert.deepEqual(g('scadenzeSoldi?sezione=spese&segmento=tutte&anno=tutti&testo=oculistica').voci.map(v => v.descrizione), ['Visita oculistica']);
});

test('esempio: Segna pagata senza la banca, la quietanza che manca, Non serve, Non è pagata', () => {
  const g = esempio('manuel');
  const imu = g('scadenzeSoldi?sezione=tasse&segmento=aperte').voci.find(v => v.categoria === 'imu');
  const movimenti = g('movimenti').quante;
  let r = g('segnaPagamento', { idImpegno: imu.id, data: '2026-12-01', importo: imu.importo, quietanza: { attesa: true, fraGiorni: 5 } });
  assert.deepEqual([r.ok, r.impegno.stato, r.impegno.dataPagamento, r.impegno.pagatoConMovimento, r.impegno.quietanza], [true, 'pagato', '2026-12-01', false, 'attesa']);
  assert.equal(g('movimenti').quante, movimenti, 'nessun movimento');
  let s = g('voce?id=' + imu.id);
  assert.equal(s.promemoria.find(p => p.tipo === 'quietanza').prossimo, '2026-12-06');
  s = g('quietanza', { idImpegno: imu.id, attesa: false });
  assert.deepEqual([s.impegno.quietanza, s.impegno.quietanzaNonServe, F.azionePrincipale(s.impegno)], ['', true, '']);
  assert.match(g('togliImpegno', { id: imu.id }).errore, /togli prima il pagamento/);
  s = g('togliPagamento', { idImpegno: imu.id });
  assert.deepEqual([s.impegno.stato, s.impegno.pagato, s.impegno.dataPagamento, F.azionePrincipale(s.impegno)], ['aperto', 0, '', 'paga']);
  // Una pagata dal conto non si tocca da qui.
  const dalConto = g('scadenzeSoldi?sezione=tasse&segmento=tutte&anno=tutti').voci.find(v => v.pagatoConMovimento);
  assert.match(g('togliPagamento', { idImpegno: dalConto.id }).errore, /movimento in Banche/);
  assert.equal(g('voce?id=' + dalConto.id).pagamenti.length, 1);
});

test('esempio: una voce nuova prende la descrizione proposta; una tassa pagata aspetta la quietanza, una spesa no', () => {
  const g = esempio('manuel');
  let r = g('salvaImpegno', { impegno: { sezione: 'spese', categoria: 'trasporto', tipologia: 'Abbonamento del treno', annoRiferimento: 2026, descrizione: '', importo: 64.5, dataDocumento: '2026-11-28', scadenza: '',
    dataPagamento: '2026-11-28', verso: 'uscita', tipo: 'altro' } });
  assert.deepEqual([r.ok, r.impegno.descrizione, r.impegno.stato, r.impegno.quietanza], [true, 'Spese di trasporto · Abbonamento del treno · 2026', 'pagato', '']);
  r = g('salvaImpegno', { impegno: { sezione: 'tasse', categoria: 'tari', annoRiferimento: 2026, descrizione: 'TARI dello studio', importo: 96, dataDocumento: '2026-11-20', scadenza: '2026-11-30', dataPagamento: '2026-11-30',
    verso: 'uscita', tipo: 'tributo' } });
  assert.deepEqual([r.impegno.stato, r.impegno.quietanza], ['pagato', 'attesa']);
  r = g('salvaImpegno', { impegno: { verso: 'entrata', tipo: 'altro', descrizione: 'Rimborso della trasferta', categoria: 'altro', scadenza: '2026-12-20', importo: 75 } });
  assert.deepEqual([r.impegno.sezione, r.impegno.statoVisto], ['', 'Da incassare']);
  const proposta = g('scadenzeSoldi?sezione=tasse&segmento=proposte').voci[0];
  assert.equal(g('confermaImpegno', { id: proposta.id }).impegno.proposta, false);
});

test('esempio: la dichiarazione dei redditi ha le nove parti, qualcuna compilata, e si scrive in memoria', () => {
  const g = esempio('manuel');
  let d = g('dichiarazioneAnno');
  assert.equal(d.anno, 2026);
  assert.equal(d.dichiarazione.nome, 'Dichiarazione 2027 · redditi 2026');
  assert.deepEqual(d.parti.map(p => p.nome), F.PARTI.map(p => p.nome));
  assert.deepEqual([d.immobili.stato, d.immobili.allegati.length, d.parti.find(p => p.id === 'immobili').riga], ['fatto', 1, 'Fatto']);
  assert.equal(d.parti.find(p => p.id === 'altri_dati').riga, 'Con note');
  assert.equal(d.parti.find(p => p.id === 'crediti').riga, 'Non mi riguarda');
  assert.equal(d.sintesi.spese.quante + d.sintesi.tasse.quante, g('scadenzeSoldi?sezione=spese&segmento=tutte&anno=2026').voci.length + g('scadenzeSoldi?sezione=tasse&segmento=tutte&anno=2026').voci.length);
  assert.equal(d.spese.categorie.reduce((t, c) => t + c.quante, 0), d.spese.quante);
  assert.equal(d.f24.voci.length, d.f24.quante);
  assert.ok(d.entrate.mesi.length >= 1 && d.generali.studio.some(x => x.etichetta === 'Nome'));
  d = g('salvaParteDichiarazione', { anno: 2026, parte: 'altri_redditi', note: 'Nessun altro reddito', stato: 'fatto' });
  assert.deepEqual([d.altriRedditi.note, d.altriRedditi.stato], ['Nessun altro reddito', 'fatto']);
  assert.equal(g('promemoriaData', { tipo: 'dichiarazione', anno: 2026, data: '2027-05-10' }).ok, true);
  assert.equal(g('dichiarazioneAnno?anno=2026').dichiarazione.prossimoPromemoria, '2027-05-10');
  assert.equal(g('consegnaDichiarazione', { anno: 2026, consegnata: true }).dichiarazione.consegnata, true);
  assert.equal(g('consegnaDichiarazione', { anno: 2026, consegnata: false }).dichiarazione.consegnata, false);
  // Un altro anno: vuota, nasce alla prima cosa che ci si scrive.
  assert.deepEqual([g('dichiarazioneAnno?anno=2025').dichiarazione.id, g('dichiarazioneAnno?anno=2025').sintesi.spese.quante], [null, 0]);
  // A cavallo dell'anno si apre quella dell'anno scorso, che ha le sue voci e le parti compilate.
  const gennaio = esempio('manuel', '2027-01-02')('dichiarazioneAnno');
  assert.deepEqual([gennaio.anno, gennaio.immobili.stato], [2026, 'fatto']);
});

test('esempio: nella cassa di Banche le voci dicono di che parte sono; chi non vede i soldi non vede Fiscalità', () => {
  const g = esempio('manuel');
  const s = g('scadenziario');
  const righe = (s.scaduti || []).concat(...s.giorni.map(x => x.righe)).filter(r => r.tipo === 'impegno');
  assert.ok(righe.some(r => r.sezione === 'spese') && righe.some(r => r.sezione === 'tasse') && righe.some(r => r.sezione === '' && r.verso === 'entrata'));
  assert.ok(righe.every(r => r.stato !== 'pagato'));
  const marco = esempio('marco');
  assert.equal(marco('scadenzeSoldi?sezione=spese&segmento=aperte').permesso, false);
  assert.equal(marco('dichiarazioneAnno').permesso, false);
  assert.equal(marco('segnaPagamento', { idImpegno: 5 }).permesso, false);
});

test('un importo messo in un campo non porta il punto delle migliaia: riletto è lo stesso', () => {
  // "1.840" si rileggerebbe 1,84: nei campi va numeroCampo, non il numero coi punti dei testi.
  [1840, 1000, 2380.07, 64.5, 95, 12500].forEach(n => assert.equal(RF.leggiImporto(R.numeroCampo(n)), n, String(n)));
});
