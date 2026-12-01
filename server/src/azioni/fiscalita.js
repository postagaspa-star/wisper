/*
 * Fiscalita' (30/11/2026, docs/gestionale/fiscalita.md): spese personali, pagamenti e tasse, dichiarazione dei redditi.
 *
 * Manuel: "le Quietanze in un sistema a parte dalle banche"; Andrea: "una sezione per la Dichiarazione dei Redditi a
 * parte, prendendo come spunto la sua struttura su FlexTax". Le voci restano gli impegni (azioni/banche.js) coi
 * documenti, i promemoria e la quietanza dello scadenziario (azioni/scadenziario.js). Qui quello che cambia:
 *  - ogni spesa ha una sezione (spese = Spese personali, tasse = Pagamenti e tasse), la categoria di un elenco fisso,
 *    la tipologia, l'anno di riferimento, la data del documento; le entrate restano di Banche, senza sezione;
 *  - si paga senza la banca: una data (e l'importo, se diverso), niente conto, niente movimento; si torna indietro
 *    con togliPagamento. I movimenti abbinati di prima restano e contano;
 *  - una tassa pagata aspetta la quietanza finche' non la si allega o non si dice che non serve;
 *  - la dichiarazione dei redditi e' una pagina per anno con nove parti (come in Flextax): le voci ci entrano da sole
 *    dal loro anno di riferimento; cinque parti sono libere (note, documenti, stato), le altre si leggono dai dati.
 * Permessi: quelli di Banche e scadenze (banche 1 legge, 2 scrive) col permesso dei soldi.
 */
'use strict';

const { Rifiuto, testo, numero, centesimi, adesso, oggi, dataDaIso, dataOraIso } = require('../utili');
const C = require('../conti');
const F = require('../fiscalita');
const { scriviZip } = require('../zip');

const PACCHETTO_MAX_BYTE = 60 * 1048576;
const si = v => v === true || v === 1 || v === '1' || v === 'true';
const vuoto = v => v === undefined || v === null || v === '';
const dataIt = iso => (iso ? iso.slice(8, 10) + '/' + iso.slice(5, 7) + '/' + iso.slice(0, 4) : '');
const intero = (v, min, max, nome) => {
  const n = Number(String(v).replace(',', '.'));
  if (!Number.isInteger(n) || n < min || n > max) throw new Rifiuto(nome + ': da ' + min + ' a ' + max);
  return n;
};
const plurale = (n, uno, piu) => (n === 1 ? '1 ' + uno : n + ' ' + piu);
const nomeSicuro = t => String(t || '').replace(/[\\/:*?"<>|\r\n\t]+/g, ' ').replace(/\s+/g, ' ').trim().slice(0, 80) || 'senza nome';
const nomeFileSicuro = t => {
  const tutto = String(t || '').replace(/[\\/:*?"<>|\r\n\t]+/g, ' ').replace(/\s+/g, ' ').trim();
  const m = /\.[A-Za-z0-9]{1,8}$/.exec(tutto);
  const est = m ? m[0] : '';
  const corpo = (est ? tutto.slice(0, -est.length) : tutto).slice(0, 80 - est.length).trim();
  return (corpo || 'senza nome') + est;
};

module.exports = {
  // ------------------------------------------------------------------ i campi di una voce (chiamati da banche.js)

  /**
   * La sezione e i campi della mappa dalla richiesta (prima = la riga che c'era, v = tipo e verso gia' letti). Un'entrata
   * non ha sezione. Una spesa ce l'ha sempre: quella scritta, quella di prima, o (le app di prima, che non la mandano)
   * quella riconosciuta dalle sue parole.
   */
  valoriFiscali(x, prima, v) {
    const p = prima || {};
    if (v.verso !== 'uscita') return { sezione: '', anno_riferimento: null, tipologia: '', data_documento: '' };
    const parole = {
      tipo: v.tipo, categoria: x.categoria !== undefined ? x.categoria : p.categoria,
      descrizione: x.descrizione !== undefined ? x.descrizione : p.descrizione, codice: x.codice !== undefined ? x.codice : p.codice,
    };
    const ric = F.riconosci(parole);
    const scritta = x.sezione !== undefined ? testo(x.sezione) : p.sezione || '';
    const sezione = F.SEZIONI.indexOf(scritta) >= 0 ? scritta : ric.sezione;
    const o = { sezione };
    const catScritta = x.categoria !== undefined ? testo(x.categoria) : (p.sezione === sezione ? p.categoria || '' : '');
    o.categoria = catScritta ? F.categoriaDi(sezione, catScritta, { tipo: v.tipo, descrizione: parole.descrizione })
      : (ric.sezione === sezione ? ric.categoria : F.DI_RISERVA[sezione]);
    o.tipologia = x.tipologia !== undefined ? testo(x.tipologia).slice(0, 80)
      : prima ? p.tipologia || '' : (ric.sezione === sezione && ric.categoria === o.categoria ? ric.tipologia : '');
    o.data_documento = x.dataDocumento !== undefined ? (testo(x.dataDocumento) ? dataDaIso(x.dataDocumento) : '') : p.data_documento || '';
    if (!vuoto(x.annoRiferimento)) o.anno_riferimento = intero(x.annoRiferimento, 2000, 2100, 'Anno di riferimento');
    else if (prima && p.anno_riferimento) o.anno_riferimento = p.anno_riferimento;
    else {
      const quando = o.data_documento || (x.scadenza !== undefined && testo(x.scadenza) ? dataDaIso(x.scadenza) : p.scadenza)
        || (testo(x.dataPagamento) ? dataDaIso(x.dataPagamento) : '') || oggi();
      o.anno_riferimento = F.annoDi(quando);
    }
    return o;
  },

  /**
   * Il pagamento senza la banca scritto nel modulo: dataPagamento (vuota = non pagata) e, se diverso dall'importo,
   * importoPagato. Senza dataPagamento nella richiesta resta com'era. v e' la voce gia' letta: se non ha l'importo,
   * prende quello pagato.
   */
  valoriPagamentoFuori(x, prima, v) {
    const p = prima || {};
    const o = { pagato_fuori: prima && p.pagato_fuori !== undefined ? p.pagato_fuori : null, pagato_fuori_il: p.pagato_fuori_il || '' };
    if (!v.sezione) return { pagato_fuori: null, pagato_fuori_il: '' };
    if (x.dataPagamento === undefined) return o;
    const quando = testo(x.dataPagamento) ? dataDaIso(x.dataPagamento) : '';
    if (!quando) return { pagato_fuori: null, pagato_fuori_il: '' };
    if (prima && this.pagatoConMovimenti(prima.id) > 0) throw new Rifiuto('«' + v.descrizione + '» è pagata con un movimento in Banche: il pagamento si cambia da lì');
    const comEra = prima && numero(p.pagato_fuori) > 0 && quando === p.pagato_fuori_il && v.importo === p.importo;
    const quanto = !vuoto(x.importoPagato) ? centesimi(numero(x.importoPagato)) : comEra ? p.pagato_fuori : v.importo;
    if (quanto === null || !(quanto > 0)) throw new Rifiuto('Importo: scrivi quanto hai pagato');
    if (v.importo === null) v.importo = quanto;
    return { pagato_fuori: quanto, pagato_fuori_il: quando };
  },

  /** I campi di Fiscalita' di una voce per le app. s: {pagato, conMovimenti, doc} gia' calcolati da impegnoDaRiga. */
  campiFiscali(i, s) {
    let dataPagamento = i.pagato_fuori_il || '';
    if (s.conMovimenti > 0 || (s.doc && s.doc.pagato > 0)) {
      const ultimo = this.movimentiDellaVoce(i).map(m => m.data).sort().pop() || '';
      if (ultimo > dataPagamento) dataPagamento = ultimo;
    }
    return {
      sezione: i.sezione || '', sezioneNome: F.NOMI_SEZIONI[i.sezione] || '', annoRiferimento: i.anno_riferimento || null, tipologia: i.tipologia || '',
      dataDocumento: i.data_documento || '', dataPagamento: s.pagato > 0 ? dataPagamento : '', pagatoFuori: numero(i.pagato_fuori),
      pagatoConMovimento: s.conMovimenti > 0, quietanzaNonServe: i.quietanza_non_serve === 1,
    };
  },

  /** Gli elenchi delle categorie, con le tipologie: quelle fisse, o (dove sono libere) quelle gia' usate. */
  listeFiscali() {
    const l = F.liste();
    const usate = {};
    for (const r of this.db.righe("SELECT sezione, categoria, tipologia, COUNT(*) n FROM impegni WHERE sezione <> '' AND tipologia <> '' AND annullato = 0 GROUP BY sezione, categoria, tipologia ORDER BY n DESC, tipologia")) {
      const k = r.sezione + '|' + r.categoria;
      (usate[k] = usate[k] || []).push(r.tipologia);
    }
    for (const sezione of F.SEZIONI) {
      for (const c of l[sezione]) {
        c.tipologieFisse = c.tipologie.length > 0;
        if (!c.tipologieFisse) c.tipologie = (usate[sezione + '|' + c.id] || []).slice(0, 12);
      }
    }
    return l;
  },

  // ------------------------------------------------------------------ pagare senza la banca

  /** La quietanza dopo un pagamento: q {attesa: true, fraGiorni?...} mette il promemoria, {attesa: false} dice che non serve. */
  quietanzaDopoPagamento(id, q, dal) {
    if (q && q.attesa !== undefined) {
      if (si(q.attesa)) this.chiediQuietanza(id, Object.assign({}, q, { dal: dal || oggi() }));
      else this.quietanzaNonServe(id);
    }
    this.ricontrollaQuietanza(id);
  },

  quietanzaNonServe(id) {
    const i = this.rigaImpegno(id);
    if (i.quietanza === 'arrivata') return;
    this.aggiorna('impegni', i.id, { quietanza: '', quietanza_chiesta: 0, quietanza_non_serve: 1, modificato: adesso() }, 'id', 'quietanza non serve');
    this.chiudiPromemoriaQuietanza(i.id);
  },

  /**
   * Il pagamento di una voce di Fiscalita' (da segnaPagamento): {importo?, data?, quietanza?}. Una data e, se diverso, un
   * importo (anche in parte): niente conto, niente movimento. Una voce senza importo prende quello pagato; una proposta
   * pagata e' confermata.
   */
  pagaFuoriBanca(voce, d) {
    const x = this.impegnoDaRiga(voce);
    if (x.stato === 'pagato') throw new Rifiuto('«' + voce.descrizione + '» è già pagata');
    const importo = vuoto(d.importo) ? x.daPagare : centesimi(numero(d.importo));
    if (importo === null || !(importo > 0)) throw new Rifiuto('Importo: scrivi quanto');
    if (x.daPagare !== null && importo > x.daPagare + 0.001) {
      throw new Rifiuto('«' + voce.descrizione + '» ha ancora da pagare ' + C.euroIt(x.daPagare) + ': non puoi segnarne ' + C.euroIt(importo));
    }
    const data = testo(d.data) ? dataDaIso(d.data) : oggi();
    const v = { pagato_fuori: centesimi(numero(voce.pagato_fuori) + importo), pagato_fuori_il: data, modificato: adesso() };
    if (voce.importo === null) v.importo = importo;
    if (voce.confermato !== 1) v.confermato = 1;
    this.aggiorna('impegni', voce.id, v, 'id', 'pagata il ' + dataIt(data));
    this.quietanzaDopoPagamento(voce.id, d.quietanza, data);
    const dopo = this.impegnoDaRiga(this.rigaImpegno(voce.id));
    if (dopo.stato === 'pagato') this.assicuraProssima(voce.id);
    return { ok: true, impegno: this.impegnoDaRiga(this.rigaImpegno(voce.id)) };
  },

  /** togliPagamento {idImpegno}: "Non è pagata". Toglie il pagamento senza la banca; la quietanza non si aspetta piu'. */
  togliPagamento(d) {
    const i = this.rigaImpegno(d.idImpegno);
    if (i.annullato === 1) throw new Rifiuto('La voce è annullata: non si cambia');
    if (!(numero(i.pagato_fuori) > 0)) {
      if (this.pagatoConMovimenti(i.id) > 0) throw new Rifiuto('«' + i.descrizione + '» è pagata con un movimento in Banche: annulla il movimento da lì');
      throw new Rifiuto('«' + i.descrizione + '» non è segnata pagata');
    }
    const v = { pagato_fuori: null, pagato_fuori_il: '', modificato: adesso() };
    if (i.quietanza === 'attesa') Object.assign(v, { quietanza: '', quietanza_chiesta: 0 });
    this.aggiorna('impegni', i.id, v, 'id', 'pagamento tolto');
    if (i.quietanza === 'attesa') this.chiudiPromemoriaQuietanza(i.id);
    this.ricontrollaQuietanza(i.id);
    return this.schedaVoce({ id: i.id });
  },

  // ------------------------------------------------------------------ la dichiarazione dei redditi, una pagina per anno

  /**
   * La dichiarazione di {id} | {idDichiarazione} | {anno}. Con l'anno e senza una riga, crea = true la fa nascere (le
   * azioni che scrivono); altrimenti torna una riga vuota senza id (chi legge non scrive).
   */
  dichiarazioneDi(d, crea) {
    const id = testo(d.id) || testo(d.idDichiarazione);
    if (id) return this.rigaDichiarazione(id);
    const anno = intero(d.anno, 2000, 2100, 'Anno');
    let x = this.db.riga('SELECT * FROM dichiarazioni WHERE anno_imposta = ? ORDER BY id LIMIT 1', anno);
    if (!x && crea) {
      const nuovo = this.inserisci('dichiarazioni', { anno_imposta: anno, modello: 'Redditi PF', nome: '', note: '', creato: adesso(), modificato: adesso() }, 'id',
        'nuova dichiarazione: ' + F.nomeDichiarazione(anno));
      x = this.rigaDichiarazione(nuovo);
    }
    return x || { id: null, anno_imposta: anno, modello: 'Redditi PF', nome: '', note: '', consegnata_il: '' };
  },

  /** Gli anni che hanno qualcosa (voci di Fiscalita' o una dichiarazione), piu' quest'anno: [{anno, voci, consegnata}], dal piu' recente. */
  anniFiscali() {
    const m = new Map();
    const metti = a => { const n = Number(a); if (!m.has(n)) m.set(n, { anno: n, voci: 0, consegnata: false }); return m.get(n); };
    metti(F.annoDi(oggi()));
    for (const r of this.db.righe("SELECT anno_riferimento a, COUNT(*) n FROM impegni WHERE sezione <> '' AND annullato = 0 AND anno_riferimento IS NOT NULL GROUP BY anno_riferimento")) metti(r.a).voci += r.n;
    for (const x of this.db.righe('SELECT anno_imposta, consegnata_il FROM dichiarazioni')) { const a = metti(x.anno_imposta); if (x.consegnata_il) a.consegnata = true; }
    return Array.from(m.values()).sort((a, b) => b.anno - a.anno);
  },

  /** Le voci di Fiscalita' di un anno di riferimento, come le vedono le app (in ordine di data). */
  vociFiscaliDi(anno) {
    return this.db.righe("SELECT * FROM impegni WHERE sezione <> '' AND annullato = 0 AND anno_riferimento = ? ORDER BY COALESCE(NULLIF(data_documento, ''), scadenza), id", anno)
      .map(i => this.impegnoDaRiga(i));
  },

  allegatoParteDaRiga(a) {
    const f = this.db.riga('SELECT * FROM file WHERE id = ?', a.file_id) || {};
    return { id: a.id, parte: a.parte, idFile: a.file_id, url: '/file/' + a.file_id, nome: a.nome || f.nome || '', mime: f.mime || '', byte: f.byte || 0, nota: a.nota,
      caricatoIl: dataOraIso(a.caricato_il) };
  },

  /** Lo studio per i Dati generali: [{etichetta, valore}], solo quello che e' scritto nelle Impostazioni. */
  datiGeneraliStudio() {
    const imp = this.leggiImpostazioni();
    const luogo = [testo(imp.STUDIO_CAP), testo(imp.STUDIO_COMUNE), testo(imp.STUDIO_PROVINCIA) ? '(' + testo(imp.STUDIO_PROVINCIA) + ')' : ''].filter(Boolean).join(' ');
    const albo = [testo(imp.ALBO), testo(imp.ALBO_PROVINCIA), testo(imp.ALBO_NUMERO) ? 'n. ' + testo(imp.ALBO_NUMERO) : ''].filter(Boolean).join(' ');
    // INDIRIZZO e' via e numero; uno scritto tutto insieme ("..., 36016 Thiene (VI)") si taglia al CAP, come nella fattura,
    // quando CAP e comune ci sono gia' nei loro campi: altrimenti il luogo uscirebbe due volte.
    const via = luogo ? testo(imp.INDIRIZZO).replace(/,\s*\d{5}\b.*$/, '') : testo(imp.INDIRIZZO);
    return [
      ['Nome', imp.RAGIONE_SOCIALE], ['Qualifica', imp.STUDIO_QUALIFICA], ['Codice fiscale', imp.CODICE_FISCALE], ['Partita IVA', imp.PARTITA_IVA],
      ['Indirizzo', [via, luogo].filter(Boolean).join(', ')], ['Albo', albo], ['Email', imp.EMAIL], ['PEC', imp.PEC],
    ].map(r => ({ etichetta: r[0], valore: testo(r[1]) })).filter(r => r.valore);
  },

  /**
   * dichiarazioneAnno {anno? | id?}: la dichiarazione dei redditi di un anno con le sue nove parti (fiscalita.md §8).
   * Senza anno si apre quella che si sta preparando (annoDichiarazioneDiBase). Solo lettura: la riga della
   * dichiarazione nasce alla prima cosa che si scrive.
   */
  dichiarazioneAnno(d) {
    d = d || {};
    const anni = this.anniFiscali();
    const annoDiBase = F.annoDichiarazioneDiBase(oggi(), anni);
    const x = this.dichiarazioneDi(testo(d.id) || testo(d.idDichiarazione) || !vuoto(d.anno) ? d : { anno: annoDiBase }, false);
    const anno = x.anno_imposta;
    const voci = this.vociFiscaliDi(anno);
    const breve = v => ({
      id: v.id, sezione: v.sezione, descrizione: v.descrizione, categoria: v.categoria, categoriaNome: v.categoriaNome, tipologia: v.tipologia, soggetto: v.soggetto,
      dataDocumento: v.dataDocumento, scadenza: v.scadenza, importo: v.importo, pagato: v.pagato, daPagare: v.daPagare, dataPagamento: v.dataPagamento, stato: v.stato,
      statoVisto: v.statoVisto, proposta: v.proposta, quietanza: v.quietanza, allegati: v.allegati, quantiAllegati: v.quantiAllegati, documentiMancanti: v.documentiMancanti,
      statoDocumentiVisto: v.statoDocumentiVisto, note: v.note,
    });
    const somma = (l, k) => centesimi(l.reduce((t, v) => t + numero(v[k]), 0));
    const manca = (l, cosa) => l.filter(v => v.documentiMancanti.indexOf(cosa) >= 0).length;
    const spese = voci.filter(v => v.sezione === 'spese');
    const tasse = voci.filter(v => v.sezione === 'tasse');
    const righeParti = x.id ? this.db.righe('SELECT * FROM dichiarazione_parti WHERE dichiarazione_id = ?', x.id) : [];
    const allegati = x.id ? this.db.righe('SELECT * FROM dichiarazione_allegati WHERE dichiarazione_id = ? AND tolto_il IS NULL ORDER BY caricato_il, id', x.id) : [];
    const libera = id => {
      const r = righeParti.find(p => p.parte === id) || {};
      return { note: r.note || '', stato: r.stato || '', allegati: allegati.filter(a => a.parte === id).map(a => this.allegatoParteDaRiga(a)) };
    };
    const libere = {};
    for (const id of F.PARTI_LIBERE) libere[id] = libera(id);
    // Le entrate richiamate a mano in questa dichiarazione (le voci senza sezione): stanno fra gli Altri redditi.
    const richiamate = x.id ? this.db.righe("SELECT v.* FROM dichiarazione_voci v JOIN impegni i ON i.id = v.impegno_id WHERE v.dichiarazione_id = ? AND v.tolta_il IS NULL AND i.sezione = '' AND i.annullato = 0 ORDER BY v.id", x.id)
      .map(v => this.voceDichiarazioneDaRiga(v)) : [];
    const fatt = this.riepilogoFatturato({ anno: String(anno), per: 'mese' });
    const mesi = fatt.righe.map(r => ({ mese: r.chiave, nome: r.nome, fatture: r.fatture, fatturato: r.compenso, totale: r.totale, incassato: r.incassato }));
    const categorie = F.SPESE.map(c => {
      const l = spese.filter(v => v.categoria === c[0]);
      return { id: c[0], nome: c[1], quante: l.length, importo: somma(l, 'importo'), pagato: somma(l, 'pagato'), voci: l.map(breve) };
    }).filter(c => c.quante);
    const mancaDocumento = manca(voci, 'Documento');
    const mancaQuietanza = manca(voci, 'Quietanza');
    const daPagare = voci.filter(v => v.stato === 'aperto' || v.stato === 'in_parte').length;
    const prom = x.id ? this.db.righe('SELECT * FROM promemoria WHERE dichiarazione_id = ? ORDER BY stato, data, id', x.id).map(p => this.promemoriaDaRiga(p, null, x)) : [];
    const prossimo = prom.filter(p => p.stato === 'attivo' && p.prossimo).map(p => p.prossimo).sort()[0] || '';
    const euro = n => C.euroIt(n);
    const rigaLibera = p => (p.stato === 'fatto' ? 'Fatto' : p.stato === 'non_serve' ? 'Non mi riguarda'
      : p.allegati.length ? plurale(p.allegati.length, 'documento', 'documenti') : p.note ? 'Con note' : 'Da fare');
    const cosaManca = [mancaDocumento ? plurale(mancaDocumento, 'documento', 'documenti') : '', mancaQuietanza ? plurale(mancaQuietanza, 'quietanza', 'quietanze') : ''].filter(Boolean);
    const righe = {
      sintesi: x.consegnata_il ? 'Consegnata il ' + dataIt(x.consegnata_il) : cosaManca.length ? (mancaDocumento + mancaQuietanza === 1 ? 'Manca ' : 'Mancano ') + cosaManca.join(' e ')
        : voci.length ? 'In raccolta' : 'Ancora vuota',
      generali: rigaLibera(libere.generali) === 'Da fare' ? 'Dalle Impostazioni dello studio' : rigaLibera(libere.generali),
      entrate: fatt.totali.fatture ? 'Fatturato ' + euro(fatt.fatturato) + ' · incassato ' + euro(fatt.incassato) : 'Nessuna parcella emessa',
      spese: spese.length ? plurale(spese.length, 'spesa', 'spese') + ' · ' + euro(somma(spese, 'importo')) : 'Nessuna spesa',
      f24: tasse.length ? plurale(tasse.length, 'pagamento', 'pagamenti') + ' · ' + euro(somma(tasse, 'importo')) : 'Nessun pagamento',
    };
    const parti = F.PARTI.map(p => ({
      id: p.id, nome: p.nome, libera: p.libera, riga: righe[p.id] || rigaLibera(libere[p.id]),
      stato: p.libera ? libere[p.id].stato : '', quantiAllegati: p.libera ? libere[p.id].allegati.length : 0,
    }));
    return {
      ok: true, anno, anni, annoDiBase,
      dichiarazione: { id: x.id, annoImposta: anno, nome: this.nomeDichiarazione(x), note: x.note || '', consegnata: !!x.consegnata_il, consegnataIl: x.consegnata_il || '',
        prossimoPromemoria: prossimo },
      parti,
      sintesi: {
        spese: { quante: spese.length, importo: somma(spese, 'importo'), pagato: somma(spese, 'pagato') },
        tasse: { quante: tasse.length, importo: somma(tasse, 'importo'), pagato: somma(tasse, 'pagato') },
        mancaDocumento, mancaQuietanza, daPagare, fatturato: fatt.fatturato, incassato: fatt.incassato,
      },
      generali: Object.assign({ studio: this.datiGeneraliStudio() }, libere.generali),
      altriDati: libere.altri_dati,
      altriRedditi: Object.assign({ voci: richiamate }, libere.altri_redditi),
      immobili: libere.immobili,
      crediti: libere.crediti,
      entrate: { fatture: fatt.totali.fatture, fatturato: fatt.fatturato, totale: fatt.totali.totale, ritenute: fatt.totali.ritenute, incassato: fatt.incassato, mesi },
      spese: { quante: spese.length, importo: somma(spese, 'importo'), pagato: somma(spese, 'pagato'), categorie },
      f24: { quante: tasse.length, importo: somma(tasse, 'importo'), pagato: somma(tasse, 'pagato'), voci: tasse.map(breve) },
      promemoria: prom,
    };
  },

  parteLibera(parte) {
    const p = testo(parte);
    if (F.PARTI_LIBERE.indexOf(p) < 0) throw new Rifiuto('Parte: ' + F.PARTI_LIBERE.join(', '));
    return p;
  },

  /** salvaParteDichiarazione {anno | id, parte, note?, stato?: '' | fatto | non_serve}: le note e lo stato di una parte libera. */
  salvaParteDichiarazione(d) {
    const x = this.dichiarazioneDi(d, true);
    const parte = this.parteLibera(d.parte);
    const prima = this.db.riga('SELECT * FROM dichiarazione_parti WHERE dichiarazione_id = ? AND parte = ?', x.id, parte);
    const v = { modificato: adesso() };
    if (d.note !== undefined) v.note = testo(d.note).slice(0, 4000);
    if (d.stato !== undefined) {
      if (F.STATI_PARTE.indexOf(testo(d.stato)) < 0) throw new Rifiuto('Stato: fatto, non_serve o niente');
      v.stato = testo(d.stato);
    }
    if (prima) this.aggiorna('dichiarazione_parti', prima.id, v);
    else this.inserisci('dichiarazione_parti', Object.assign({ dichiarazione_id: x.id, parte, creato: adesso() }, v));
    return this.dichiarazioneAnno({ id: x.id });
  },

  /** allegaDichiarazione {anno | id, parte, idFile (da /carica, per=impegno), nota?}: un documento di una parte libera. */
  allegaDichiarazione(d) {
    const x = this.dichiarazioneDi(d, true);
    const parte = this.parteLibera(d.parte);
    const gia = this.db.riga('SELECT id FROM dichiarazione_allegati WHERE dichiarazione_id = ? AND parte = ? AND file_id = ? AND tolto_il IS NULL', x.id, parte, testo(d.idFile));
    if (!gia) {
      const f = this.fileDaLegare(d.idFile);
      this.aggiorna('file', f.id, { tipo: 'impegno' }, 'id', 'allegato alla dichiarazione dei redditi');
      this.inserisci('dichiarazione_allegati', { dichiarazione_id: x.id, parte, file_id: f.id, nome: f.nome, nota: testo(d.nota).slice(0, 300), caricato_da: this.mioId() || null, caricato_il: adesso() },
        'id', 'documento allegato a ' + this.nomeDichiarazione(x));
    }
    return this.dichiarazioneAnno({ id: x.id });
  },

  /** togliAllegatoDichiarazione {id}: il documento va nel cestino dei file. */
  togliAllegatoDichiarazione(d) {
    const a = this.db.riga('SELECT * FROM dichiarazione_allegati WHERE id = ? AND tolto_il IS NULL', Number(d.id) || 0);
    if (!a) throw new Rifiuto('Documento ' + testo(d.id) + ' non trovato');
    this.aggiorna('dichiarazione_allegati', a.id, { tolto_il: adesso() }, 'id', 'documento tolto');
    this.db.esegui('UPDATE file SET cestinato = ? WHERE id = ? AND cestinato IS NULL', adesso(), a.file_id);
    return this.dichiarazioneAnno({ id: a.dichiarazione_id });
  },

  /**
   * pacchettoDichiarazione {anno | id}: uno ZIP per il commercialista. Dentro: Riepilogo.csv (per Excel, col punto e
   * virgola) con le spese personali, i pagamenti e le tasse, le entrate richiamate e le note delle parti; una cartella
   * per parte coi suoi documenti (le spese per categoria, ogni voce coi suoi file, il ruolo davanti al nome).
   */
  pacchettoDichiarazione(d) {
    const s = this.dichiarazioneAnno(d);
    const file = [];
    let byte = 0;
    const usati = new Set();
    const metti = (cartella, nome, idFile) => {
      const f = this.db.riga('SELECT * FROM file WHERE id = ?', idFile);
      if (!f || !f.percorso) return;
      let dati;
      try { dati = require('node:fs').readFileSync(this.percorsoFile(f.percorso)); } catch (e) { return; }
      byte += dati.length;
      if (byte > PACCHETTO_MAX_BYTE) throw new Rifiuto('I documenti superano i ' + Math.round(PACCHETTO_MAX_BYTE / 1048576) + ' MB: scaricali uno per uno');
      let n = cartella + '/' + nomeFileSicuro(nome);
      while (usati.has(n.toLowerCase())) n = n.replace(/(\.[a-z0-9]+)?$/i, ' (2)$1');
      usati.add(n.toLowerCase());
      file.push({ nome: n, dati });
    };
    const righe = [['Parte', 'Categoria', 'Tipologia', 'Descrizione', 'Anno di riferimento', 'Data documento', 'Scadenza', 'Importo', 'Pagato il', 'Pagato', 'Stato', 'Documenti', 'Mancano', 'Note']];
    const allegatiDi = id => this.db.righe('SELECT * FROM impegno_allegati WHERE impegno_id = ? AND tolto_il IS NULL ORDER BY caricato_il, id', id).map(a => this.allegatoDaRiga(a, 'uscita'));
    const voce = (parte, cartella, v, n) => {
      const allegati = allegatiDi(v.id);
      const dove = cartella + '/' + String(n).padStart(2, '0') + ' ' + nomeSicuro(v.descrizione);
      for (const a of allegati) metti(dove, a.ruoloNome + ' - ' + a.nome, a.idFile);
      righe.push([parte, v.categoriaNome, v.tipologia, v.descrizione, s.anno, dataIt(v.dataDocumento), dataIt(v.scadenza), v.importo === null ? '' : C.euroIt(v.importo),
        dataIt(v.dataPagamento), v.pagato ? C.euroIt(v.pagato) : '', v.statoVisto, allegati.map(a => a.ruoloNome + ': ' + a.nome).join(' | '), v.documentiMancanti.join(', '), v.note]);
    };
    let n = 0;
    for (const c of s.spese.categorie) for (const v of c.voci) voce('Spese personali', 'Spese personali/' + nomeSicuro(c.nome), v, ++n);
    n = 0;
    for (const v of s.f24.voci) voce('Pagamenti e tasse', 'Pagamenti e tasse', v, ++n);
    n = 0;
    for (const r of s.altriRedditi.voci) {
      const dove = 'Altri redditi/' + String(++n).padStart(2, '0') + ' ' + nomeSicuro(r.voce.descrizione);
      for (const a of r.allegati) metti(dove, a.ruoloNome + ' - ' + a.nome, a.idFile);
      righe.push(['Altri redditi', r.voce.categoriaNome, '', r.voce.descrizione, s.anno, '', dataIt(r.voce.scadenza), r.voce.importo === null ? '' : C.euroIt(r.voce.importo), '',
        r.voce.pagato ? C.euroIt(r.voce.pagato) : '', r.voce.statoVisto, r.allegati.map(a => a.ruoloNome + ': ' + a.nome).join(' | '), r.mancano.join(', '), r.note]);
    }
    const NOMI_STATO = { '': 'Da fare', fatto: 'Fatto', non_serve: 'Non mi riguarda' };
    const libere = { generali: s.generali, altri_dati: s.altriDati, altri_redditi: s.altriRedditi, immobili: s.immobili, crediti: s.crediti };
    for (const p of F.PARTI.filter(x => x.libera)) {
      const l = libere[p.id];
      for (const a of l.allegati) metti(p.nome, a.nome, a.idFile);
      if (l.note || l.allegati.length || l.stato) righe.push([p.nome, '', '', '', s.anno, '', '', '', '', '', NOMI_STATO[l.stato], l.allegati.map(a => a.nome).join(' | '), '', l.note]);
    }
    const cella = x => { const t = String(x === null || x === undefined ? '' : x); return /[;"\n\r]/.test(t) ? '"' + t.replace(/"/g, '""') + '"' : t; };
    const nome = s.dichiarazione.nome;
    const testa = [[nome], ['Preparato da Wisper il ' + dataIt(oggi()) + '. Organizza i documenti: il trattamento fiscale lo decide il commercialista.'],
      ['Fatturato ' + s.anno, C.euroIt(s.entrate.fatturato), 'Incassato', C.euroIt(s.entrate.incassato)], []];
    const csv = '﻿' + testa.concat(righe).map(r => r.map(cella).join(';')).join('\r\n') + '\r\n';
    const quanti = file.length;
    file.unshift({ nome: 'Riepilogo.csv', dati: Buffer.from(csv, 'utf8') });
    const zip = scriviZip(file, new Date());
    if (s.dichiarazione.id) this.annota('dichiarazioni', s.dichiarazione.id, null, { file: quanti }, 'pacchetto scaricato');
    return { ok: true, nome: nomeSicuro(nome) + '.zip', byte: zip.length, file: quanti, voci: s.spese.quante + s.f24.quante + s.altriRedditi.voci.length, base64: zip.toString('base64') };
  },
};
