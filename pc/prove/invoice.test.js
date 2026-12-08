// 1.8.0 (docs/gestionale/invoice.md §3, §4, §6): le regole delle pagine di Invoice sul computer.
//   node --test "pc/prove/*.test.js"
'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');

const I = require('../ui/regole-invoice.js');

test('le colonne delle quattro pagine, come §3 (preventivi e pro-forma senza SdI)', () => {
  const t = p => I.colonne(p).map(c => c.t);
  assert.deepEqual(t('vendite'), ['Tipo', 'Numero', 'Data', 'Cliente', 'ATECO', 'Imponibile', 'IVA', 'Totale', 'Incassata', 'Scadenza', 'Email', 'SdI', '']);
  assert.deepEqual(t('acquisti'), ['Tipo', 'Numero', 'Data', 'Fornitore', 'Imponibile', 'IVA', 'Totale', 'Pagata', 'Scadenza', 'Arrivata', 'SdI']);
  assert.deepEqual(t('preventivi'), ['Numero', 'Data', 'Cliente', 'Oggetto', 'Imponibile', 'IVA', 'Totale', 'Stato', 'Validità', 'Email', '']);
  assert.deepEqual(t('proforma'), ['Numero', 'Data', 'Cliente', 'Imponibile', 'IVA', 'Totale', 'Stato', 'Scadenza', 'Email', '']);
  // 08/12/2026 (vendite.md §6): l'ultima colonna è l'occhio dell'anteprima (non negli acquisti: lì si apre la ricevuta).
  assert.deepEqual(I.NOMI_PARTI.filter(p => I.colonne(p).some(c => c.k === 'occhio')), ['vendite', 'preventivi', 'proforma']);
  assert.deepEqual(I.colonne('vendite').filter(c => c.n).map(c => c.k), ['imponibile', 'iva', 'totale']);
  assert.deepEqual(I.NOMI_PARTI.map(p => I.PARTI[p].azione), ['Importa XML', 'Importa XML', 'Nuovo preventivo', 'Nuova parcella pro-forma']);
  assert.deepEqual(I.STATI.proforma.map(s => s[1]), ['Tutte', 'Da mandare', 'Mandate']);
  assert.deepEqual(I.STATI.preventivi.map(s => s[1]), ['Tutti', 'Bozze', 'In attesa', 'Accettati', 'Rifiutati']);
});

test('colori degli stati, righe in grigio e scadenze in rosso', () => {
  assert.equal(I.coloreStato('incassata'), 'verde');
  assert.equal(I.coloreStato('pagata'), 'verde');
  assert.equal(I.coloreStato('da_incassare'), 'ambra');
  assert.equal(I.coloreStato('in_parte'), 'ambra');
  assert.equal(I.coloreStato('scaduta'), 'rosso');
  assert.equal(I.coloreStato('rifiutato'), 'rosso');
  assert.equal(I.coloreStato('in_attesa'), 'blu');
  assert.equal(I.coloreStato('mandata'), 'blu');
  assert.equal(I.coloreStato('stornata'), '');
  assert.equal(I.coloreStato('bozza'), '');
  assert.ok(I.spenta({ stato: 'stornata' }));
  assert.ok(I.spenta({ stato: 'annullata', annullata: true }));
  assert.ok(!I.spenta({ stato: 'incassata' }));
  assert.ok(I.scadenzaRossa({ stato: 'scaduta', scadenza: '2026-11-19' }, '2026-12-02'));
  assert.ok(!I.scadenzaRossa({ stato: 'incassata', scadenza: '2026-11-19', daFare: 0 }, '2026-12-02'), 'incassata: la scadenza non è aperta');
  assert.ok(!I.scadenzaRossa({ stato: 'da_incassare', scadenza: '2026-12-28', daFare: 100 }, '2026-12-02'));
  assert.ok(!I.scadenzaRossa({ stato: 'nota', scadenza: '' }, '2026-12-02'));
});

test('date, email, codice SdI e finestra delle notifiche', () => {
  assert.equal(I.data('2026-11-28'), '28/11/2026');
  assert.equal(I.dataOra('2026-11-28T09:31:00'), '28/11/2026 09:31');
  assert.equal(I.dataOra('2026-11-28 09:31'), '28/11/2026 09:31');
  assert.equal(I.email({ il: '2026-11-28T09:31:00' }), 'Inviata 28/11');
  assert.equal(I.email(null), '');
  assert.equal(I.codiceSdi({ codice: 'NE', esito: 'EC01' }), 'NE EC01');
  assert.equal(I.codiceSdi({ codice: 'RC', esito: '' }), 'RC');
  assert.equal(I.codiceSdi({ codice: '', eventi: [] }), '—');
  assert.equal(I.codiceSdi(null), '—');
  assert.equal(I.titoloSdi({ tipoNome: 'Parcella', numero: '41/2026' }), 'Notifiche SdI · Parcella 41/2026');
  const ev = I.eventiSdi({ codice: 'NE', esito: 'EC01', eventi: [
    { codice: '', esito: '', colore: '', quando: '2026-10-30T08:50:00', testo: 'Emessa nel programma (XML importato in Wisper)' },
    { codice: 'NE', esito: 'EC01', colore: 'verde', quando: '2026-11-03T14:22:00', testo: 'Accettata dall\'ufficio (EC01)' },
  ] });
  assert.deepEqual(ev.map(e => [e.codice, e.colore, e.quando]), [['', '', '30/10/2026 08:50'], ['NE EC01', 'verde', '03/11/2026 14:22']]);
  assert.deepEqual(I.eventiSdi(null), []);
  // Gli esiti salvati prima della 1.8.0 hanno la data sola: niente "0:00". L'ordine è quello del server (inOrdineDiTempo).
  const vecchi = I.eventiSdi({ eventi: [
    { codice: 'RC', colore: 'verde', quando: '2026-10-19', testo: 'Consegnata al cliente' },
    { codice: '', colore: '', quando: '2026-10-19T08:10:00', testo: 'Emessa nel programma (XML importato in Wisper)' },
  ] });
  assert.deepEqual(vecchi.map(e => e.quando), ['19/10/2026', '19/10/2026 08:10'], 'la data sola senza ora, e nessun riordino');
});

test('il riepilogo in sei tessere, con le percentuali del server o rifatte', () => {
  const r = { n: 6, totale: 10437.27, imponibile: 4190, iva: 940.17, fatto: 3001.05, daFare: 1797.26, scadute: 787.84, nScadute: 1,
    base: 4798.31, percentuale: 62.54, percentualeDaFare: 37.46, percentualeScadute: 16.42 };
  const t = I.tessere('vendite', r, '2026');
  assert.deepEqual(t.map(x => x.et), ['Totale 2026', 'Imponibile', 'IVA', 'Incassato', 'Da incassare', 'Scadute · 1']);
  assert.deepEqual(t.map(x => x.classe), ['', '', '', 'verde', 'ambra', 'rosso']);
  assert.equal(t[3].perc, 62.54);
  assert.equal(I.percTesto(62.54), '62,5% del totale');
  assert.equal(I.percTesto(0), '0% del totale');
  // Senza le percentuali (fatto + da fare = la base).
  const s = I.tessere('preventivi', { fatto: 300, daFare: 100, scadute: 0 });
  assert.deepEqual(s.slice(3).map(x => [x.et, x.perc]), [['Accettati', 75], ['In attesa', 25], ['Scaduti', 0]]);
  assert.equal(I.tessere('acquisti', {})[3].et, 'Pagato');
  assert.equal(I.contati(1), '1 documento');
  assert.equal(I.contati(33), '33 documenti');
});

test('filtri e indirizzo dell\'azione invoice', () => {
  assert.deepEqual(I.filtri({ anno: '2026', stato: 'tutte', testo: '  rossi ', idSoggetto: '', mese: null }), { anno: '2026', testo: 'rossi' });
  assert.equal(I.indirizzo('acquisti', { anno: 2025, stato: 'scadute' }), 'invoice?parte=acquisti&anno=2025&stato=scadute');
  assert.equal(I.indirizzo('vendite', { testo: 'a&b' }), 'invoice?parte=vendite&testo=a%26b');
  assert.deepEqual(I.soggetti([{ idSoggetto: 'C2', soggetto: 'Rossi' }, { idSoggetto: 'C1', soggetto: 'Bianchi' }, { idSoggetto: 'C2', soggetto: 'Rossi' }, { idSoggetto: null }]),
    [{ id: 'C1', nome: 'Bianchi' }, { id: 'C2', nome: 'Rossi' }]);
});

test('la legenda dei codici SdI (§4.3): tre gruppi, i colori del server', () => {
  assert.deepEqual(I.LEGENDA.map(g => g.gruppo), ['Privati (B2B e B2C)', 'Pubblica amministrazione', 'Acquisti']);
  const colori = {};
  I.LEGENDA.forEach(g => g.voci.forEach(v => { colori[g.gruppo + ' ' + v[0]] = v[1]; }));
  assert.equal(colori['Privati (B2B e B2C) RC'], 'verde');
  assert.equal(colori['Pubblica amministrazione RC'], 'giallo');
  assert.equal(colori['Pubblica amministrazione NE EC02'], 'rosso');
  assert.equal(colori['Pubblica amministrazione DT'], 'giallo');
  assert.equal(colori['Acquisti RIC'], 'verde');
  I.LEGENDA.forEach(g => g.voci.forEach(v => assert.ok(!/!/.test(v[3]), 'niente punti esclamativi')));
});

test('PEC: il fornitore, i dati da mandare, gli errori e lo stato in una riga', () => {
  assert.equal(I.fornitore({ server: 'imaps.pec.aruba.it' }), 'Aruba');
  assert.equal(I.fornitore({ server: '127.0.0.1' }), 'Altro');
  assert.equal(I.fornitore({ fornitore: 'Legalmail' }), 'Legalmail');
  assert.equal(I.fornitore({}), 'Aruba');
  assert.equal(I.nomeServer(I.SERVER_NOTI[0]), 'Aruba (imaps.pec.aruba.it)');
  assert.deepEqual(I.datiPec({ acceso: true, fornitore: 'Aruba', indirizzo: ' studio@pec.example ', server: 'x', password: '' }),
    { acceso: true, fornitore: 'Aruba', indirizzo: 'studio@pec.example' }, 'senza password scritta non la manda (resta quella salvata)');
  assert.deepEqual(I.datiPec({ acceso: false, fornitore: 'Altro', indirizzo: 'a@b.it', server: '127.0.0.1', porta: '', password: 'prova' }),
    { acceso: false, fornitore: 'Altro', indirizzo: 'a@b.it', server: '127.0.0.1', porta: '993', password: 'prova' });
  assert.deepEqual(I.erroriPec({ acceso: true, fornitore: 'Aruba', indirizzo: 'studio' }, false).map(e => e.campo), ['indirizzo', 'password']);
  assert.deepEqual(I.erroriPec({ acceso: true, fornitore: 'Aruba', indirizzo: 'studio@pec.it' }, true), [], 'la password già salvata basta');
  assert.deepEqual(I.erroriPec({ fornitore: 'Altro', indirizzo: 'a@b.it', server: 'non valido!', porta: '99999' }, false).map(e => e.campo), ['server', 'porta']);
  const oggi = '2026-12-02';
  assert.equal(I.quandoBreve('2026-12-02T10:42:00', oggi), 'oggi 10:42');
  assert.equal(I.quandoBreve('2026-12-01T18:05:00', oggi), 'ieri 18:05');
  assert.equal(I.quandoBreve('2026-11-28T09:00:00', oggi), '28/11 09:00');
  assert.deepEqual(I.statoPec({ acceso: true, ultimoGiro: '2026-12-02T10:42:00', esito: 'ok', nuove: 2 }, oggi), { classe: 'ok', testo: 'Ultimo controllo oggi 10:42 · 2 fatture nuove' });
  assert.equal(I.statoPec({ acceso: true, ultimoGiro: '2026-12-02T10:42:00', esito: 'ok', nuove: 1 }, oggi).testo, 'Ultimo controllo oggi 10:42 · 1 fattura nuova');
  assert.equal(I.statoPec({ acceso: true, ultimoGiro: '2026-12-02T10:42:00', esito: 'ok', nuove: 0 }, oggi).testo, 'Ultimo controllo oggi 10:42 · nessuna fattura nuova');
  const err = I.statoPec({ acceso: true, esito: 'errore', errore: 'password sbagliata', fermoFinoA: '2026-12-02T11:42:00' }, oggi);
  assert.equal(err.classe, 'errore');
  assert.equal(err.testo, 'Non si legge: password sbagliata · riprovo oggi 11:42');
  assert.equal(I.statoPec({}, oggi).testo, 'Non collegata');
  assert.equal(I.statoPec({ indirizzo: 'a@b.it', passwordSalvata: true }, oggi).testo, 'Spenta');
  assert.equal(I.statoPec({ acceso: true }, oggi).testo, 'Accesa · ancora nessun controllo');
});

test('attività ATECO: righe vuote tolte, codice come il server, niente doppioni', () => {
  assert.deepEqual(I.attivitaPulite([{ codice: ' 71.12.10 ', descrizione: 'Ingegneria' }, { codice: '', descrizione: '' }]), [{ codice: '71.12.10', descrizione: 'Ingegneria' }]);
  assert.deepEqual(I.erroriAttivita([{ codice: '71.12.10' }, { codice: '7112' }, { codice: '71.12.10' }]).map(e => e.frase),
    ['Attività 2: il codice ATECO si scrive così: 71.12.10', 'Attività 3: il codice 71.12.10 c\'è già']);
  assert.deepEqual(I.erroriAttivita([{ codice: '71' }, { codice: '71.1' }, { codice: '74.90.99' }]), []);
});
