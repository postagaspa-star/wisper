/*
 * Lo scadenziario di spese ed entrate coi loro documenti (29/11/2026, docs/gestionale/scadenziario.md).
 *
 * Non e' un secondo scadenziario: le voci sono gli impegni della fase 4 (Banche e scadenze, azioni/banche.js), che
 * avevano gia' entrata o uscita, l'importo anche da scrivere, il soggetto, la ripetizione con una riga per ogni periodo
 * (ogni annualita' ha importi, pagamenti e allegati suoi; le passate restano nello storico) e il pagamento registrato a
 * parte, come movimento abbinato. Qui le voci prendono quello che mancava:
 *  - categoria, descrizione lunga, commessa / parcella / fattura ricevuta collegata, i dati per pagare;
 *  - gli allegati col loro ruolo (iniziale, disposizione, quietanza, altro): allegare non segna MAI pagato;
 *  - la quietanza attesa dopo il pagamento, col promemoria che si rimanda e si ripete e si chiude quando arriva;
 *  - i promemoria della scadenza (piu' d'uno, giorni prima o dopo, sulla campanella e/o per email), calcolati dalla
 *    scadenza di oggi: se la scadenza cambia cambiano anche loro, senza doppioni;
 *  - il richiamo in una dichiarazione dei redditi (tutta la voce o un allegato), con le note per il commercialista,
 *    "da verificare", lo stato di raccolta e consegna, il pacchetto ZIP col riepilogo e il suo promemoria.
 *
 * 30/11/2026 (docs/gestionale/fiscalita.md): le spese sono uscite da Banche e stanno in Fiscalita' (azioni/fiscalita.js:
 * sezione, categorie fisse, pagamento senza la banca, la dichiarazione per anno e il suo pacchetto). Qui restano i
 * documenti, i promemoria, la quietanza e l'elenco; il richiamo a mano vale per le entrate.
 *
 * Il contrassegno per la dichiarazione organizza e ritrova i documenti: non da' nessun trattamento fiscale.
 * Lo stato dei soldi (da pagare, pagato, incassato) e quello dei documenti (completi, mancano) restano separati.
 * Permessi: quelli di Banche e scadenze (banche 1 legge, 2 scrive) col permesso dei soldi.
 */
'use strict';

const { Rifiuto, testo, numero, adesso, oggi, dataDaIso, dataOraIso, piuGiorni } = require('../utili');
const C = require('../conti');
const F = require('../fiscalita');

const RUOLI = ['iniziale', 'disposizione', 'quietanza', 'altro'];
const NOMI_RUOLI = { iniziale: 'Documento iniziale', disposizione: 'Disposizione di pagamento', quietanza: 'Quietanza', altro: 'Altro' };
/** Le categorie proposte (la categoria e' libera: queste sono solo le prime che si offrono). */
const CATEGORIE = ['assicurazione', 'utenza', 'imposta', 'abbonamento', 'compenso', 'affitto', 'canone', 'rata', 'altro'];
// 01/12/2026 (fiscalita.md): in Banche restano solo le entrate attese: le proposte sono le loro.
const CATEGORIE_ENTRATE = ['compenso', 'affitto', 'canone', 'rimborso', 'contributo', 'altro'];
const MODALITA = ['bonifico', 'pagoPA', 'carta', 'addebito', 'contanti', 'F24', 'assegno', 'altro'];
// 30/11/2026: "aperte" (quello che resta da fare: la pagina si apre li') e "proposte" (le proposte di Wisper da confermare).
const SEGMENTI = ['tutte', 'aperte', 'inArrivo', 'daPagare', 'daIncassare', 'scadute', 'quietanze', 'dichiarazione', 'proposte'];
const GIORNI_IN_ARRIVO = 30;
/** Da pagare e da incassare: le scadute e quelle dei prossimi 3 mesi (le serie arrivano a 12 mesi: tutte insieme sarebbero rumore). */
const GIORNI_DA_PAGARE = 90;

const si = v => v === true || v === 1 || v === '1' || v === 'true';
const vuoto = v => v === undefined || v === null || v === '';
const dataIt = iso => (iso ? iso.slice(8, 10) + '/' + iso.slice(5, 7) + '/' + iso.slice(0, 4) : '');
const dataBreve = iso => (iso ? iso.slice(8, 10) + '/' + iso.slice(5, 7) : '');
const giorniTra = (da, a) => Math.round((Date.parse(a + 'T12:00:00') - Date.parse(da + 'T12:00:00')) / 86400000);
const maiuscola = t => (t ? t.charAt(0).toUpperCase() + t.slice(1) : '');
const intero = (v, min, max, nome) => {
  const n = Number(String(v).replace(',', '.'));
  if (!Number.isInteger(n) || n < min || n > max) throw new Rifiuto(nome + ': da ' + min + ' a ' + max);
  return n;
};
/** "15 giorni prima", "Il giorno della scadenza", "3 giorni dopo, poi ogni 7 giorni". */
function frasePromemoria(p) {
  if (p.tipo === 'scadenza') {
    const g = p.giorni || 0;
    const base = g === 0 ? 'Il giorno della scadenza' : g > 0 ? (g === 1 ? '1 giorno prima' : g + ' giorni prima') : (g === -1 ? '1 giorno dopo' : -g + ' giorni dopo');
    return base + (p.ripeti_giorni && g <= 0 ? ', poi ogni ' + (p.ripeti_giorni === 1 ? 'giorno' : p.ripeti_giorni + ' giorni') + ' finché resta aperta' : '');
  }
  const cosa = p.tipo === 'quietanza' ? 'Quietanza' : 'Dichiarazione';
  return cosa + ': il ' + dataIt(p.data) + (p.ripeti_giorni ? ', poi ogni ' + (p.ripeti_giorni === 1 ? 'giorno' : p.ripeti_giorni + ' giorni') : '');
}

module.exports = {
  // ------------------------------------------------------------------ i campi delle voci (chiamati da banche.js)

  /** I campi dello scadenziario dalla richiesta (prima = la riga che c'era, v = i campi gia' letti da valoriImpegno). */
  valoriVoceScadenza(x, prima, v) {
    const p = prima || {};
    const o = {};
    const parola = (k, campo, max) => { o[campo] = x[k] !== undefined ? testo(x[k]).slice(0, max) : p[campo] || ''; };
    // 30/11/2026 (fiscalita.md): in Fiscalita' la categoria e' quella dell'elenco, gia' letta da valoriFiscali.
    o.categoria = v.sezione ? v.categoria : x.categoria !== undefined ? testo(x.categoria).toLowerCase().slice(0, 40) : p.categoria || '';
    parola('dettagli', 'dettagli', 2000);
    parola('beneficiario', 'beneficiario', 200);
    parola('causale', 'causale', 300);
    parola('avvisoPagopa', 'avviso_pagopa', 40);
    o.avviso_pagopa = o.avviso_pagopa.replace(/\s/g, '');
    if (o.avviso_pagopa && !/^\d{18}$/.test(o.avviso_pagopa)) throw new Rifiuto('Avviso pagoPA: il codice ha 18 cifre');
    o.iban = x.iban !== undefined ? testo(x.iban).replace(/\s/g, '').toUpperCase() : p.iban || '';
    if (o.iban && !C.ibanValido(o.iban)) throw new Rifiuto('IBAN: non sembra giusto');
    o.link_pagamento = x.linkPagamento !== undefined ? testo(x.linkPagamento).slice(0, 500) : p.link_pagamento || '';
    if (o.link_pagamento && !/^https:\/\/\S+$/i.test(o.link_pagamento)) throw new Rifiuto('Link per pagare: un indirizzo che comincia con https://');
    if (x.idCommessa !== undefined) {
      o.commessa_id = testo(x.idCommessa).toUpperCase();
      if (o.commessa_id && !this.db.riga('SELECT id FROM commesse WHERE id = ?', o.commessa_id)) throw new Rifiuto('Commessa ' + o.commessa_id + ' non trovata');
    } else o.commessa_id = p.commessa_id || '';
    if (x.idFattura !== undefined) {
      o.fattura_id = vuoto(x.idFattura) ? null : Number(x.idFattura);
      if (o.fattura_id !== null && !this.db.riga('SELECT id FROM fatture WHERE id = ?', o.fattura_id)) throw new Rifiuto('Parcella ' + x.idFattura + ' non trovata');
    } else o.fattura_id = prima ? p.fattura_id : null;
    if (x.idRicevuta !== undefined) {
      o.ricevuta_id = vuoto(x.idRicevuta) ? null : Number(x.idRicevuta);
      if (o.ricevuta_id !== null && !this.db.riga('SELECT id FROM fatture_ricevute WHERE id = ?', o.ricevuta_id)) throw new Rifiuto('Fattura ricevuta ' + x.idRicevuta + ' non trovata');
    } else o.ricevuta_id = prima ? p.ricevuta_id : null;
    if (o.fattura_id !== null && v.verso !== 'entrata') throw new Rifiuto('Una parcella si collega a un\'entrata');
    if (o.ricevuta_id !== null && v.verso !== 'uscita') throw new Rifiuto('Una fattura ricevuta si collega a una spesa');
    // 30/11/2026: i soldi di una voce collegata sono quelli del documento. Una voce che ha gia' pagamenti suoi non si
    // collega dopo: gli stessi soldi finirebbero contati due volte.
    const era = k => (p[k] === undefined || p[k] === null ? null : p[k]);
    const nuovoLegame = (o.fattura_id !== null && o.fattura_id !== era('fattura_id')) || (o.ricevuta_id !== null && o.ricevuta_id !== era('ricevuta_id'));
    if (prima && nuovoLegame && this.pagatoSuoImpegno(prima.id) > 0) {
      throw new Rifiuto('«' + prima.descrizione + '» ha già ' + (v.verso === 'entrata' ? 'incassi' : 'pagamenti') + ' registrati: annulla prima il movimento, poi collegala');
    }
    return o;
  },

  /** I campi in piu' di una voce per le app: collegamenti, dati per pagare, documenti, promemoria, dichiarazioni. */
  extraImpegno(i, stato) {
    const allegati = { iniziale: 0, disposizione: 0, quietanza: 0, altro: 0 };
    this.db.righe('SELECT ruolo, COUNT(*) n FROM impegno_allegati WHERE impegno_id = ? AND tolto_il IS NULL GROUP BY ruolo', i.id).forEach(r => { allegati[r.ruolo] = r.n; });
    const quanti = allegati.iniziale + allegati.disposizione + allegati.quietanza + allegati.altro;
    // 30/11/2026 (fiscalita.md): in Fiscalita' ogni voce ha il suo documento e, pagata, la sua quietanza.
    const mancano = (i.sezione && !(allegati.iniziale + allegati.disposizione + allegati.altro) ? ['Documento'] : [])
      .concat(i.quietanza === 'attesa' ? [i.verso === 'entrata' ? 'Riscontro dell\'incasso' : 'Quietanza'] : []);
    const commessa = i.commessa_id ? this.db.riga('SELECT id, descrizione FROM commesse WHERE id = ?', i.commessa_id) : null;
    const fattura = i.fattura_id ? this.db.riga('SELECT * FROM fatture WHERE id = ?', i.fattura_id) : null;
    const ricevuta = i.ricevuta_id ? this.db.riga('SELECT r.numero, s.nome FROM fatture_ricevute r LEFT JOIN soggetti s ON s.id = r.fornitore_id WHERE r.id = ?', i.ricevuta_id) : null;
    const prom = this.db.righe("SELECT * FROM promemoria WHERE impegno_id = ? AND stato = 'attivo'", i.id);
    const aperta = i.annullato !== 1 && stato !== 'pagato';
    const prossimi = prom.map(p => this.quandoPromemoria(p, i)).filter(q => q && (aperta || q.tipo !== 'scadenza')).map(q => q.data).sort();
    const dich = this.db.righe('SELECT v.id, v.dichiarazione_id, v.allegato_id, d.nome, d.anno_imposta, d.modello, d.consegnata_il, v.consegnata_il voce_consegnata FROM dichiarazione_voci v JOIN dichiarazioni d ON d.id = v.dichiarazione_id WHERE v.impegno_id = ? AND v.tolta_il IS NULL ORDER BY d.anno_imposta, v.id', i.id);
    return {
      categoria: i.categoria || '', categoriaNome: (i.sezione && F.nomeCategoria(i.sezione, i.categoria)) || maiuscola(i.categoria || ''), dettagli: i.dettagli || '',
      idCommessa: i.commessa_id || '', commessa: commessa ? commessa.id + (commessa.descrizione ? ' ' + commessa.descrizione : '') : '',
      idFattura: i.fattura_id === null || i.fattura_id === undefined ? null : i.fattura_id, fattura: fattura ? this.etichettaFattura(fattura) : '',
      idRicevuta: i.ricevuta_id === null || i.ricevuta_id === undefined ? null : i.ricevuta_id, ricevuta: ricevuta ? ricevuta.numero + (ricevuta.nome ? ' · ' + ricevuta.nome : '') : '',
      beneficiario: i.beneficiario || '', iban: i.iban || '', causale: i.causale || '', avvisoPagopa: i.avviso_pagopa || '', linkPagamento: i.link_pagamento || '',
      quietanza: i.quietanza || '', allegati, quantiAllegati: quanti, documentiMancanti: mancano,
      statoDocumenti: mancano.length ? 'mancano' : quanti ? 'completi' : 'nessuno',
      statoDocumentiVisto: mancano.length ? (i.sezione ? F.fraseMancano(mancano) : 'Manca ' + mancano.join(', ').toLowerCase()) : quanti ? (quanti === 1 ? '1 documento' : quanti + ' documenti') : 'Nessun documento',
      promemoriaAttivi: prom.length, prossimoPromemoria: prossimi[0] || '',
      dichiarazioni: dich.map(d => ({ idVoce: d.id, idDichiarazione: d.dichiarazione_id, nome: this.nomeDichiarazione(d), idAllegato: d.allegato_id, consegnata: !!(d.consegnata_il || d.voce_consegnata) })),
    };
  },

  // ------------------------------------------------------------------ salvare una voce coi suoi promemoria

  /**
   * salvaImpegno {impegno: {...i campi di banche.js e di valoriVoce, promemoria?: [{giorni, ripetiGiorni?, interno?, email?}]},
   * perRicorrenza?}. I promemoria della scadenza valgono per la voce; su una serie anche per le occorrenze aperte seguenti
   * (future, tutte, o una serie nuova) e per quelle che nasceranno.
   */
  salvaImpegno(d) {
    const x = (d && d.impegno) || d || {};
    const eraSerie = testo(x.id) ? !!this.rigaImpegno(x.id).ricorrenza_id : false;
    const r = this.salvaImpegnoBase(d);
    // 30/11/2026 (fiscalita.md §6): una spesa registrata gia' pagata: la quietanza segue il pagamento, il periodo dopo nasce.
    if (r.impegno.sezione) {
      const pagataOra = x.dataPagamento !== undefined && testo(x.dataPagamento);
      this.quietanzaDopoPagamento(r.impegno.id, pagataOra ? x.quietanza : null, pagataOra ? dataDaIso(x.dataPagamento) : '');
      if (r.impegno.stato === 'pagato') this.assicuraProssima(r.impegno.id);
      r.impegno = this.impegnoDaRiga(this.rigaImpegno(r.impegno.id));
    }
    if (!Array.isArray(x.promemoria)) return r;
    const lista = this.leggiListaPromemoria(x.promemoria);
    const id = r.impegno.id;
    this.scriviPromemoriaScadenza(id, lista);
    const i = this.rigaImpegno(id);
    const per = testo(d.perRicorrenza) || 'questa';
    // Una voce nuova, o una che diventa una serie adesso: i promemoria sono di tutti i periodi (30/11/2026).
    const nasceSerie = !testo(x.id) || !eraSerie;
    if (i.ricorrenza_id && (nasceSerie || per !== 'questa')) this.promemoriaSullaSerie(i, lista, nasceSerie || per === 'tutte');
    r.impegno = this.impegnoDaRiga(this.rigaImpegno(id));
    return r;
  },

  /** salvaPromemoria {idImpegno, promemoria: [...], perRicorrenza?: questa|future|tutte}: solo i promemoria della scadenza. */
  salvaPromemoria(d) {
    const i = this.rigaImpegno(d.idImpegno);
    if (i.annullato === 1) throw new Rifiuto('La voce è annullata: non si cambia');
    const lista = this.leggiListaPromemoria(d.promemoria);
    this.scriviPromemoriaScadenza(i.id, lista);
    const per = testo(d.perRicorrenza) || 'questa';
    if (['questa', 'future', 'tutte'].indexOf(per) < 0) throw new Rifiuto('Quali: questa, future o tutte');
    if (i.ricorrenza_id && per !== 'questa') this.promemoriaSullaSerie(i, lista, per === 'tutte');
    return this.schedaVoce({ id: i.id });
  },

  leggiListaPromemoria(l) {
    if (!Array.isArray(l)) throw new Rifiuto('Promemoria: un elenco');
    if (l.length > 10) throw new Rifiuto('Promemoria: al massimo 10 per voce');
    const visti = new Set();
    return l.map(p => {
      const giorni = intero(vuoto(p.giorni) ? 0 : p.giorni, -365, 365, 'Giorni del promemoria');
      const ripeti = vuoto(p.ripetiGiorni) || Number(p.ripetiGiorni) === 0 ? null : intero(p.ripetiGiorni, 1, 90, 'Ripeti ogni');
      if (ripeti && giorni > 0) throw new Rifiuto('Si ripete solo un promemoria del giorno della scadenza o dopo');
      const interno = p.interno === undefined ? true : si(p.interno);
      const email = si(p.email);
      if (!interno && !email) throw new Rifiuto('Promemoria: scegli almeno la campanella o l\'email');
      const k = giorni + '|' + ripeti;
      if (visti.has(k)) throw new Rifiuto('Due promemoria uguali: ' + frasePromemoria({ tipo: 'scadenza', giorni, ripeti_giorni: ripeti }).toLowerCase());
      visti.add(k);
      return { giorni, ripetiGiorni: ripeti, interno, email };
    });
  },

  /**
   * I promemoria della scadenza di una voce diventano questi: quelli uguali restano (col ricordo di quando sono gia'
   * partiti: niente doppioni), quelli che non ci sono piu' si chiudono, i nuovi nascono.
   */
  scriviPromemoriaScadenza(idImpegno, lista, idUtente) {
    const ora = adesso();
    const io = idUtente || this.mioId() || null;
    const attivi = this.db.righe("SELECT * FROM promemoria WHERE impegno_id = ? AND tipo = 'scadenza' AND stato = 'attivo'", idImpegno);
    const tenuti = new Set();
    for (const p of lista) {
      const gia = attivi.find(a => !tenuti.has(a.id) && a.giorni === p.giorni && (a.ripeti_giorni || null) === (p.ripetiGiorni || null));
      if (gia) {
        tenuti.add(gia.id);
        if (gia.interno !== (p.interno ? 1 : 0) || gia.email !== (p.email ? 1 : 0)) this.aggiorna('promemoria', gia.id, { interno: p.interno ? 1 : 0, email: p.email ? 1 : 0, modificato: ora });
        continue;
      }
      this.inserisci('promemoria', { tipo: 'scadenza', impegno_id: idImpegno, giorni: p.giorni, ripeti_giorni: p.ripetiGiorni, interno: p.interno ? 1 : 0, email: p.email ? 1 : 0,
        utente_id: io, stato: 'attivo', creato: ora, modificato: ora });
    }
    for (const a of attivi) if (!tenuti.has(a.id)) this.aggiorna('promemoria', a.id, { stato: 'chiuso', chiuso_il: ora, modificato: ora }, 'id', 'promemoria tolto');
  },

  /** I promemoria della serie: nel modello (per le occorrenze che nasceranno) e sulle occorrenze aperte (da questa, o tutte). */
  promemoriaSullaSerie(i, lista, tutte) {
    const ric = this.db.riga('SELECT * FROM ricorrenze WHERE id = ?', i.ricorrenza_id);
    if (!ric) return;
    const m = JSON.parse(ric.modello || '{}');
    m.promemoria = lista;
    this.aggiorna('ricorrenze', ric.id, { modello: JSON.stringify(m), modificato: adesso() });
    for (const o of this.occorrenzeAperte(ric.id, tutte ? ric.inizio : i.occorrenza, i.id)) this.scriviPromemoriaScadenza(o.id, lista, i.utente_id);
  },

  /** I promemoria di un'occorrenza nuova di una serie (generaImpegni). */
  promemoriaDaModello(idImpegno, lista, idUtente) {
    try { this.scriviPromemoriaScadenza(idImpegno, this.leggiListaPromemoria(lista), idUtente); } catch (e) { /* un modello vecchio o rotto: senza promemoria */ }
  },

  /** I promemoria della scadenza di una voce, come vanno nel modello di una serie (null se non ne ha). */
  modelloPromemoriaDi(idImpegno) {
    const l = this.db.righe("SELECT * FROM promemoria WHERE impegno_id = ? AND tipo = 'scadenza' AND stato = 'attivo' ORDER BY giorni DESC, id", idImpegno);
    return l.length ? l.map(p => ({ giorni: p.giorni, ripetiGiorni: p.ripeti_giorni, interno: p.interno === 1, email: p.email === 1 })) : null;
  },

  // ------------------------------------------------------------------ quando parte un promemoria

  /**
   * Il prossimo giorno in cui parte (null se non parte piu'): {data, tipo}. i = la voce (per quelli della scadenza),
   * d = la dichiarazione (per quelli della dichiarazione).
   */
  quandoPromemoria(p, i, d) {
    if (p.stato !== 'attivo') return null;
    if (p.tipo === 'scadenza') {
      if (!i || !i.scadenza) return null;
      const base = piuGiorni(i.scadenza, -(p.giorni || 0));
      if (p.mandato_per !== i.scadenza) {
        // Uno di "prima" non parte dopo la scadenza (lo dice la voce, Scaduta; poi ci sono quelli di "dopo").
        if (p.giorni > 0 && oggi() > i.scadenza) return null;
        return { data: base, tipo: p.tipo };
      }
      if (!p.ripeti_giorni || p.giorni > 0) return null;
      return { data: piuGiorni(p.ultimo_il || base, p.ripeti_giorni), tipo: p.tipo };
    }
    if (p.tipo === 'quietanza' && i && i.quietanza !== 'attesa') return null;
    if (p.tipo === 'dichiarazione' && d && d.consegnata_il) return null;
    if (!p.ultimo_il) return { data: p.data, tipo: p.tipo };
    if (!p.ripeti_giorni) return null;
    const dopo = piuGiorni(p.ultimo_il, p.ripeti_giorni);
    return { data: dopo > p.data ? dopo : p.data, tipo: p.tipo };
  },

  promemoriaDaRiga(p, i, d) {
    const q = this.quandoPromemoria(p, i || (p.impegno_id ? this.db.riga('SELECT * FROM impegni WHERE id = ?', p.impegno_id) : null),
      d || (p.dichiarazione_id ? this.db.riga('SELECT * FROM dichiarazioni WHERE id = ?', p.dichiarazione_id) : null));
    return {
      id: p.id, tipo: p.tipo, idImpegno: p.impegno_id, idDichiarazione: p.dichiarazione_id, giorni: p.giorni, data: p.data, ripetiGiorni: p.ripeti_giorni,
      interno: p.interno === 1, email: p.email === 1, stato: p.stato, prossimo: q ? q.data : '', ultimoIl: p.ultimo_il, volte: p.volte, chiusoIl: p.chiuso_il,
      nota: p.nota, frase: frasePromemoria(p),
    };
  },

  /**
   * promemoriaData {id?, tipo: quietanza|dichiarazione, idImpegno?|idDichiarazione?, data? | fraGiorni?, ripetiGiorni?,
   * interno?, email?, nota?}: un promemoria a giorno fisso (nuovo o cambiato).
   */
  promemoriaData(d) {
    const prima = testo(d.id) ? this.rigaPromemoria(d.id) : null;
    if (prima && prima.tipo === 'scadenza') throw new Rifiuto('I promemoria della scadenza si cambiano coi giorni');
    const tipo = prima ? prima.tipo : testo(d.tipo);
    if (['quietanza', 'dichiarazione'].indexOf(tipo) < 0) throw new Rifiuto('Tipo: quietanza o dichiarazione');
    let idImpegno = prima ? prima.impegno_id : null;
    let idDich = prima ? prima.dichiarazione_id : null;
    if (!prima && tipo === 'quietanza') idImpegno = this.rigaImpegno(d.idImpegno).id;
    if (!prima && tipo === 'dichiarazione') idDich = this.dichiarazioneDi({ idDichiarazione: d.idDichiarazione, anno: d.anno }, true).id;
    const data = !vuoto(d.data) ? dataDaIso(d.data) : !vuoto(d.fraGiorni) ? piuGiorni(oggi(), intero(d.fraGiorni, 0, 365, 'Fra quanti giorni')) : prima ? prima.data : '';
    if (!data) throw new Rifiuto('Quando: scrivi il giorno');
    const ripeti = d.ripetiGiorni !== undefined ? (vuoto(d.ripetiGiorni) || Number(d.ripetiGiorni) === 0 ? null : intero(d.ripetiGiorni, 1, 90, 'Ripeti ogni')) : prima ? prima.ripeti_giorni : null;
    const interno = d.interno !== undefined ? si(d.interno) : prima ? prima.interno === 1 : true;
    const email = d.email !== undefined ? si(d.email) : prima ? prima.email === 1 : false;
    if (!interno && !email) throw new Rifiuto('Promemoria: scegli almeno la campanella o l\'email');
    const ora = adesso();
    const v = { data, ripeti_giorni: ripeti, interno: interno ? 1 : 0, email: email ? 1 : 0, nota: d.nota !== undefined ? testo(d.nota).slice(0, 300) : prima ? prima.nota : '', modificato: ora };
    let id;
    if (prima) {
      id = prima.id;
      // Un giorno nuovo (anche un rinvio) riparte: il promemoria torna a partire quel giorno.
      if (data !== prima.data) Object.assign(v, { ultimo_il: '', stato: 'attivo', chiuso_il: '' });
      this.aggiorna('promemoria', id, v, 'id', data !== prima.data ? 'promemoria rimandato al ' + dataIt(data) : 'promemoria cambiato');
    } else {
      id = this.inserisci('promemoria', Object.assign(v, { tipo, impegno_id: idImpegno, dichiarazione_id: idDich, utente_id: this.mioId() || null, stato: 'attivo', creato: ora }));
    }
    return { ok: true, promemoria: this.promemoriaDaRiga(this.rigaPromemoria(id)) };
  },

  /** rimandaPromemoria {id, data? | giorni?}: un promemoria a giorno fisso parte piu' avanti (giorni: da oggi). */
  rimandaPromemoria(d) {
    const p = this.rigaPromemoria(d.id);
    if (p.tipo === 'scadenza') throw new Rifiuto('I promemoria della scadenza si cambiano coi giorni');
    const data = !vuoto(d.data) ? dataDaIso(d.data) : piuGiorni(oggi(), intero(vuoto(d.giorni) ? 1 : d.giorni, 1, 365, 'Rimanda di'));
    if (data < oggi()) throw new Rifiuto('Rimanda: a oggi o più avanti');
    return this.promemoriaData({ id: p.id, data });
  },

  /** chiudiPromemoria {id}: non parte piu'. */
  chiudiPromemoria(d) {
    const p = this.rigaPromemoria(d.id);
    if (p.stato === 'attivo') this.aggiorna('promemoria', p.id, { stato: 'chiuso', chiuso_il: adesso(), modificato: adesso() }, 'id', 'promemoria chiuso');
    return { ok: true, promemoria: this.promemoriaDaRiga(this.rigaPromemoria(p.id)) };
  },

  rigaPromemoria(id) {
    const p = this.db.riga('SELECT * FROM promemoria WHERE id = ?', Number(id) || 0);
    if (!p) throw new Rifiuto('Promemoria ' + testo(id) + ' non trovato');
    return p;
  },

  // ------------------------------------------------------------------ la quietanza

  /**
   * La quietanza attesa (dopo un pagamento, o da sola): la voce la segna mancante e nasce il promemoria fraGiorni
   * dopo il pagamento (5 di base). Se c'e' gia' un promemoria della quietanza aperto, si cambia quello.
   */
  chiediQuietanza(idImpegno, o) {
    const i = this.rigaImpegno(idImpegno);
    if (i.quietanza === 'arrivata') return null;
    this.aggiorna('impegni', i.id, { quietanza: 'attesa', quietanza_chiesta: 1, quietanza_non_serve: 0, modificato: adesso() }, 'id', 'quietanza attesa');
    const fra = vuoto(o.fraGiorni) ? 5 : intero(o.fraGiorni, 0, 365, 'Ricordami fra');
    const data = piuGiorni(o.dal ? dataDaIso(o.dal) : oggi(), fra);
    const gia = this.db.riga("SELECT * FROM promemoria WHERE impegno_id = ? AND tipo = 'quietanza' AND stato = 'attivo' ORDER BY id DESC", i.id);
    const v = { data: data < oggi() ? oggi() : data, ripetiGiorni: o.ripetiGiorni, interno: o.interno === undefined ? true : si(o.interno), email: si(o.email), nota: o.nota };
    return this.promemoriaData(gia ? Object.assign({ id: gia.id }, v) : Object.assign({ tipo: 'quietanza', idImpegno: i.id }, v)).promemoria;
  },

  /** quietanza {idImpegno, attesa: true|false, fraGiorni?, ripetiGiorni?, email?}: la quietanza serve (col promemoria) o non serve. */
  quietanza(d) {
    const i = this.rigaImpegno(d.idImpegno);
    if (i.annullato === 1) throw new Rifiuto('La voce è annullata: non si cambia');
    if (si(d.attesa)) {
      if (i.quietanza === 'arrivata') throw new Rifiuto('La quietanza è già allegata');
      this.chiediQuietanza(i.id, d);
    } else if (i.sezione) {
      // 30/11/2026 (fiscalita.md): in Fiscalita' "non serve" si ricorda (una tassa pagata altrimenti la aspetta).
      this.quietanzaNonServe(i.id);
    } else {
      if (i.quietanza === 'attesa' || i.quietanza_chiesta === 1) {
        this.aggiorna('impegni', i.id, { quietanza: i.quietanza === 'attesa' ? '' : i.quietanza, quietanza_chiesta: 0, modificato: adesso() }, 'id', 'quietanza non serve');
      }
      this.chiudiPromemoriaQuietanza(i.id);
    }
    return this.schedaVoce({ id: i.id });
  },

  chiudiPromemoriaQuietanza(idImpegno) {
    for (const p of this.db.righe("SELECT id FROM promemoria WHERE impegno_id = ? AND tipo = 'quietanza' AND stato = 'attivo'", idImpegno)) {
      this.aggiorna('promemoria', p.id, { stato: 'chiuso', chiuso_il: adesso(), modificato: adesso() }, 'id', 'quietanza arrivata: promemoria chiuso');
    }
  },

  /** Dopo un cambio degli allegati: c'e' una quietanza -> arrivata (e il promemoria si chiude); non c'e' piu' -> di nuovo attesa. */
  ricontrollaQuietanza(idImpegno) {
    const i = this.rigaImpegno(idImpegno);
    const c = this.db.riga("SELECT COUNT(*) n FROM impegno_allegati WHERE impegno_id = ? AND ruolo = 'quietanza' AND tolto_il IS NULL", i.id).n;
    if (c && i.quietanza !== 'arrivata') {
      this.aggiorna('impegni', i.id, { quietanza: 'arrivata', modificato: adesso() }, 'id', 'quietanza allegata');
      this.chiudiPromemoriaQuietanza(i.id);
    } else if (!c && i.quietanza === 'arrivata') {
      // 30/11/2026: torna attesa solo se era stata chiesta (col suo promemoria, che riparte da domani); una quietanza
      // allegata senza che nessuno la aspettasse, tolta, non lascia niente da fare.
      // 30/11/2026 (fiscalita.md): una tassa pagata la aspetta comunque (finche' non si dice che non serve).
      const tassaPagata = i.sezione === 'tasse' && i.quietanza_non_serve !== 1 && this.pagatoImpegno(i.id, i) > 0;
      if (i.quietanza_chiesta !== 1 && !tassaPagata) { this.aggiorna('impegni', i.id, { quietanza: '', modificato: adesso() }, 'id', 'quietanza tolta'); return; }
      this.aggiorna('impegni', i.id, { quietanza: 'attesa', modificato: adesso() }, 'id', 'quietanza tolta: di nuovo attesa');
      const p = this.db.riga("SELECT * FROM promemoria WHERE impegno_id = ? AND tipo = 'quietanza' ORDER BY id DESC LIMIT 1", i.id);
      if (p && p.stato !== 'attivo') {
        const domani = piuGiorni(oggi(), 1);
        this.aggiorna('promemoria', p.id, { stato: 'attivo', chiuso_il: '', ultimo_il: '', data: p.data > domani ? p.data : domani, modificato: adesso() }, 'id', 'quietanza tolta: il promemoria riparte');
      }
    } else if (!c && i.sezione === 'tasse' && i.annullato !== 1) {
      // 30/11/2026 (fiscalita.md): senza quietanza allegata, una tassa pagata la aspetta; tolto il pagamento, non piu'
      // (se non era stata chiesta a mano, col suo promemoria).
      const pagata = this.pagatoImpegno(i.id, i) > 0;
      if (pagata && i.quietanza === '' && i.quietanza_non_serve !== 1) this.aggiorna('impegni', i.id, { quietanza: 'attesa', modificato: adesso() }, 'id', 'pagata: manca la quietanza');
      else if (!pagata && i.quietanza === 'attesa' && i.quietanza_chiesta !== 1) this.aggiorna('impegni', i.id, { quietanza: '', modificato: adesso() }, 'id', 'non pagata: la quietanza non si aspetta');
    }
  },

  // ------------------------------------------------------------------ gli allegati

  /** allegaVoce {idImpegno, idFile (da /carica, per=impegno), ruolo, nota?}. Allegare non segna pagato. */
  allegaVoce(d) {
    const i = this.rigaImpegno(d.idImpegno);
    if (i.annullato === 1) throw new Rifiuto('La voce è annullata: non si allega niente');
    const ruolo = testo(d.ruolo) || 'altro';
    if (RUOLI.indexOf(ruolo) < 0) throw new Rifiuto('Che documento è? ' + RUOLI.join(', '));
    // La stessa coda che ripete: lo stesso file gia' allegato a questa voce non si allega due volte.
    const gia = this.db.riga('SELECT * FROM impegno_allegati WHERE impegno_id = ? AND file_id = ? AND tolto_il IS NULL', i.id, testo(d.idFile));
    if (!gia) {
      const f = this.fileDaLegare(d.idFile);
      this.aggiorna('file', f.id, { tipo: 'impegno' }, 'id', 'allegato a una scadenza');
      this.inserisci('impegno_allegati', { impegno_id: i.id, file_id: f.id, ruolo, nome: f.nome, nota: testo(d.nota).slice(0, 300), caricato_da: this.mioId() || null, caricato_il: adesso() },
        'id', NOMI_RUOLI[ruolo].toLowerCase() + ' allegato a «' + i.descrizione + '»');
    }
    this.ricontrollaQuietanza(i.id);
    return this.schedaVoce({ id: i.id });
  },

  /** cambiaAllegatoVoce {id, ruolo?, nota?}: classificarlo come quietanza chiude la richiesta. */
  cambiaAllegatoVoce(d) {
    const a = this.rigaAllegato(d.id);
    const v = {};
    if (d.ruolo !== undefined) {
      if (RUOLI.indexOf(testo(d.ruolo)) < 0) throw new Rifiuto('Che documento è? ' + RUOLI.join(', '));
      v.ruolo = testo(d.ruolo);
    }
    if (d.nota !== undefined) v.nota = testo(d.nota).slice(0, 300);
    if (Object.keys(v).length) this.aggiorna('impegno_allegati', a.id, v, 'id', v.ruolo && v.ruolo !== a.ruolo ? 'ora è: ' + NOMI_RUOLI[v.ruolo].toLowerCase() : 'allegato cambiato');
    this.ricontrollaQuietanza(a.impegno_id);
    return this.schedaVoce({ id: a.impegno_id });
  },

  /** togliAllegatoVoce {id}: resta nel cestino dei file, come le altre cose di Wisper. */
  togliAllegatoVoce(d) {
    const a = this.rigaAllegato(d.id);
    this.aggiorna('impegno_allegati', a.id, { tolto_il: adesso() }, 'id', 'allegato tolto');
    this.db.esegui('UPDATE file SET cestinato = ? WHERE id = ? AND cestinato IS NULL', adesso(), a.file_id);
    this.ricontrollaQuietanza(a.impegno_id);
    return this.schedaVoce({ id: a.impegno_id });
  },

  rigaAllegato(id) {
    const a = this.db.riga('SELECT * FROM impegno_allegati WHERE id = ? AND tolto_il IS NULL', Number(id) || 0);
    if (!a) throw new Rifiuto('Allegato ' + testo(id) + ' non trovato');
    return a;
  },

  /** Per un'entrata la "quietanza" e' il riscontro dell'incasso (contabile, ricevuta): stesso ruolo, altro nome. */
  allegatoDaRiga(a, verso) {
    const f = this.db.riga('SELECT * FROM file WHERE id = ?', a.file_id) || {};
    return { id: a.id, idImpegno: a.impegno_id, idFile: a.file_id, url: '/file/' + a.file_id, ruolo: a.ruolo, ruoloNome: a.ruolo === 'quietanza' && verso === 'entrata' ? 'Riscontro dell\'incasso' : NOMI_RUOLI[a.ruolo], nome: a.nome || f.nome || '',
      mime: f.mime || '', byte: f.byte || 0, nota: a.nota, caricatoIl: dataOraIso(a.caricato_il) };
  },

  // ------------------------------------------------------------------ la scheda di una voce

  /** voce {id}: tutto della voce in un posto: soldi, pagamenti, documenti, promemoria, dichiarazioni, lo storico della serie. */
  schedaVoce(d) {
    const i = this.rigaImpegno(d.id);
    const nomi = this.nomiBanche();
    // 30/11/2026: anche i movimenti del documento collegato (i soldi di una voce collegata sono quelli).
    const pagamenti = this.movimentiDellaVoce(i).map(m => Object.assign(this.movimentoDaRiga(m, nomi), { abbinato: m.abbinato }));
    const serie = i.ricorrenza_id ? this.db.righe('SELECT * FROM impegni WHERE ricorrenza_id = ? ORDER BY occorrenza, id', i.ricorrenza_id).map(o => {
      const x = this.impegnoDaRiga(o);
      return { id: x.id, scadenza: x.scadenza, importo: x.importo, statoVisto: x.statoVisto, stato: x.stato, statoDocumenti: x.statoDocumenti, quantiAllegati: x.quantiAllegati, questa: x.id === i.id };
    }) : [];
    const voci = this.db.righe('SELECT * FROM dichiarazione_voci WHERE impegno_id = ? AND tolta_il IS NULL ORDER BY id', i.id).map(v => this.voceDichiarazioneDaRiga(v, i));
    return {
      ok: true, impegno: this.impegnoDaRiga(i), pagamenti,
      allegati: this.db.righe('SELECT * FROM impegno_allegati WHERE impegno_id = ? AND tolto_il IS NULL ORDER BY caricato_il, id', i.id).map(a => this.allegatoDaRiga(a, i.verso)),
      promemoria: this.db.righe('SELECT * FROM promemoria WHERE impegno_id = ? AND (stato = \'attivo\' OR tipo <> \'scadenza\') ORDER BY stato, tipo DESC, giorni DESC, data, id', i.id).map(p => this.promemoriaDaRiga(p, i)),
      dichiarazioni: voci, serie,
      proposte: { categorie: this.categorieUsate(i.verso === 'entrata' && !i.sezione), modalita: MODALITA, ruoli: RUOLI.map(r => ({ id: r, nome: NOMI_RUOLI[r] })), fiscale: this.listeFiscali() },
    };
  },

  /**
   * Le categorie da proporre per una voce senza sezione. Per le entrate attese di Banche (entrate = true) le loro e
   * quelle gia' usate nelle entrate; senza, l'elenco di prima (le app della 1.6.0 lo usano anche per le spese).
   */
  categorieUsate(entrate) {
    const usate = this.db.righe("SELECT DISTINCT categoria FROM impegni WHERE categoria <> '' AND sezione = ''" + (entrate ? " AND verso = 'entrata'" : '') + ' ORDER BY categoria').map(r => r.categoria);
    return Array.from(new Set((entrate ? CATEGORIE_ENTRATE : CATEGORIE).concat(usate)));
  },

  // ------------------------------------------------------------------ il riepilogo (la schermata dello scadenziario)

  /**
   * 30/11/2026 (fiscalita.md): sezione (spese, tasse, o banche = le entrate, senza sezione) limita le voci e i conteggi a
   * quella parte; anno (in "tutte") tiene quelle con quell'anno di riferimento. "aperte" non guarda l'anno: una tassa
   * dell'anno scorso ancora da pagare deve vedersi. Senza sezione tutto resta com'era (le app di prima).
   * scadenzeSoldi {segmento?, sezione?, anno?, da?, a?, verso?, categoria?, idSoggetto?, idDichiarazione?, testo?}: le voci e i conteggi di
   * quello che chiede attenzione (in arrivo nei prossimi 30 giorni, spese da pagare e entrate da incassare entro 3 mesi, scadute,
   * quietanze da caricare, documenti da preparare per la dichiarazione). Da / a valgono per "tutte" (e il calendario).
   */
  scadenzeSoldi(d) {
    d = d || {};
    const segmento = testo(d.segmento) || 'tutte';
    if (SEGMENTI.indexOf(segmento) < 0) throw new Rifiuto('Quali: ' + SEGMENTI.join(', '));
    const t = oggi();
    const sezione = d.sezione === undefined || d.sezione === null ? null : testo(d.sezione) === 'banche' ? '' : testo(d.sezione);
    if (sezione !== null && sezione !== '' && F.SEZIONI.indexOf(sezione) < 0) throw new Rifiuto('Sezione: spese, tasse o banche');
    const tutte = this.db.righe('SELECT * FROM impegni WHERE annullato = 0' + (sezione === null ? '' : ' AND sezione = ?') + ' ORDER BY scadenza, id', ...(sezione === null ? [] : [sezione]))
      .map(i => this.impegnoDaRiga(i));
    const aperta = x => x.stato === 'aperto' || x.stato === 'in_parte';
    const daPreparare = new Set(this.db.righe("SELECT v.impegno_id FROM dichiarazione_voci v JOIN dichiarazioni d ON d.id = v.dichiarazione_id WHERE v.tolta_il IS NULL AND v.consegnata_il = '' AND d.consegnata_il = ''").map(r => r.impegno_id));
    const prova = {
      tutte: () => true,
      aperte: x => aperta(x) || x.quietanza === 'attesa',
      proposte: x => aperta(x) && x.proposta,
      inArrivo: x => aperta(x) && x.scadenza >= t && x.scadenza <= piuGiorni(t, GIORNI_IN_ARRIVO),
      daPagare: x => aperta(x) && x.verso === 'uscita' && x.scadenza <= piuGiorni(t, GIORNI_DA_PAGARE),
      daIncassare: x => aperta(x) && x.verso === 'entrata' && x.scadenza <= piuGiorni(t, GIORNI_DA_PAGARE),
      scadute: x => aperta(x) && x.scadenza < t,
      quietanze: x => x.quietanza === 'attesa',
      dichiarazione: x => daPreparare.has(x.id),
    };
    const conteggi = {};
    for (const k of SEGMENTI.slice(1)) conteggi[k] = tutte.filter(prova[k]).length;
    const somma = l => l.reduce((s, x) => s + (x.importo === null ? 0 : Math.max(0, x.importo - x.pagato)), 0);
    let voci = tutte.filter(prova[segmento]);
    // 30/11/2026: in "tutte" prima quello che resta da fare (per scadenza), poi le chiuse dalla piu' recente.
    if (segmento === 'tutte') voci = voci.filter(prova.aperte).concat(voci.filter(x => !prova.aperte(x)).reverse());
    const da = testo(d.da) ? dataDaIso(d.da) : '';
    const a = testo(d.a) ? dataDaIso(d.a) : '';
    if (segmento === 'tutte') {
      if (da) voci = voci.filter(x => x.scadenza >= da);
      if (a) voci = voci.filter(x => x.scadenza <= a);
      if (!vuoto(d.anno) && testo(d.anno) !== 'tutti') { const anno = intero(d.anno, 2000, 2100, 'Anno'); voci = voci.filter(x => x.annoRiferimento === anno); }
    }
    if (testo(d.verso)) voci = voci.filter(x => x.verso === testo(d.verso));
    if (testo(d.categoria)) voci = voci.filter(x => x.categoria === testo(d.categoria).toLowerCase());
    if (testo(d.tipologia)) voci = voci.filter(x => x.tipologia.toLowerCase() === testo(d.tipologia).toLowerCase());
    if (testo(d.idSoggetto)) voci = voci.filter(x => x.idSoggetto === testo(d.idSoggetto));
    if (testo(d.idDichiarazione)) {
      const n = Number(d.idDichiarazione);
      voci = voci.filter(x => x.dichiarazioni.some(v => v.idDichiarazione === n));
    }
    const cerca = testo(d.testo).toLowerCase();
    if (cerca) voci = voci.filter(x => [x.descrizione, x.soggetto, x.categoria, x.categoriaNome, x.tipologia, x.dettagli, x.note, x.beneficiario, x.causale].some(v => String(v || '').toLowerCase().indexOf(cerca) >= 0));
    const tot = k => Math.round(voci.reduce((s, x) => s + (Number(x[k]) || 0), 0) * 100) / 100;
    const anni = Array.from(new Set(tutte.map(x => x.annoRiferimento).filter(Boolean).concat(sezione ? [F.annoDi(t)] : []))).sort((x, y) => y - x);
    const soggetti = {};
    tutte.forEach(x => { if (x.idSoggetto) soggetti[x.idSoggetto] = x.soggetto; });
    return {
      ok: true, oggi: t, segmento, conteggi, voci,
      importi: { daPagare: Math.round(somma(tutte.filter(prova.daPagare)) * 100) / 100, daIncassare: Math.round(somma(tutte.filter(prova.daIncassare)) * 100) / 100 },
      categorie: this.categorieUsate(sezione === ''), soggetti: Object.keys(soggetti).map(id => ({ id, nome: soggetti[id] })).sort((x, y) => x.nome.localeCompare(y.nome)),
      dichiarazioni: this.leggiDichiarazioni().dichiarazioni,
      sezione: sezione === null ? null : sezione || 'banche', anni, totali: { importo: tot('importo'), pagato: tot('pagato'), daPagare: tot('daPagare') }, fiscale: this.listeFiscali(),
    };
  },

  // ------------------------------------------------------------------ le dichiarazioni dei redditi

  nomeDichiarazione(d) {
    if (d.nome) return d.nome;
    return F.nomeDichiarazione(d.anno_imposta);
  },

  rigaDichiarazione(id) {
    const d = this.db.riga('SELECT * FROM dichiarazioni WHERE id = ?', Number(id) || 0);
    if (!d) throw new Rifiuto('Dichiarazione ' + testo(id) + ' non trovata');
    return d;
  },

  /** Una voce della dichiarazione: completa se ha i suoi documenti (l'allegato scelto, o almeno uno e nessuno che manca). */
  voceDichiarazioneDaRiga(v, i) {
    i = i || this.db.riga('SELECT * FROM impegni WHERE id = ?', v.impegno_id);
    const x = this.impegnoDaRiga(i);
    const a = v.allegato_id ? this.db.riga('SELECT * FROM impegno_allegati WHERE id = ?', v.allegato_id) : null;
    const allegati = a ? (a.tolto_il ? [] : [this.allegatoDaRiga(a, i.verso)])
      : this.db.righe('SELECT * FROM impegno_allegati WHERE impegno_id = ? AND tolto_il IS NULL ORDER BY caricato_il, id', i.id).map(z => this.allegatoDaRiga(z, i.verso));
    const mancano = a ? (a.tolto_il ? ['L\'allegato scelto è stato tolto'] : [])
      : x.documentiMancanti.concat(allegati.length ? [] : ['Nessun documento allegato']);
    return {
      id: v.id, idDichiarazione: v.dichiarazione_id, idImpegno: i.id, idAllegato: v.allegato_id,
      voce: { id: x.id, descrizione: x.descrizione, categoria: x.categoria, categoriaNome: x.categoriaNome, soggetto: x.soggetto, verso: x.verso, scadenza: x.scadenza,
        importo: x.importo, pagato: x.pagato, statoVisto: x.statoVisto, stato: x.stato },
      allegati, note: v.note, daVerificare: v.da_verificare === 1, consegnata: !!v.consegnata_il, consegnataIl: v.consegnata_il,
      completa: !mancano.length, mancano, statoRaccolta: v.consegnata_il ? 'Consegnata' : mancano.length ? 'Mancano documenti' : 'Pronta',
    };
  },

  dichiarazioneDaRiga(d) {
    const voci = this.db.righe('SELECT * FROM dichiarazione_voci WHERE dichiarazione_id = ? AND tolta_il IS NULL', d.id).map(v => this.voceDichiarazioneDaRiga(v));
    const prom = this.db.righe("SELECT * FROM promemoria WHERE dichiarazione_id = ? AND stato = 'attivo'", d.id).map(p => this.quandoPromemoria(p, null, d)).filter(Boolean).map(q => q.data).sort();
    return {
      id: d.id, annoImposta: d.anno_imposta, modello: d.modello, nome: this.nomeDichiarazione(d), nomeScritto: d.nome, note: d.note,
      consegnata: !!d.consegnata_il, consegnataIl: d.consegnata_il, voci: voci.length, complete: voci.filter(v => v.completa).length,
      mancano: voci.filter(v => !v.completa && !v.consegnata).length, daVerificare: voci.filter(v => v.daVerificare).length,
      prossimoPromemoria: prom[0] || '', creato: dataOraIso(d.creato),
    };
  },

  /** dichiarazioni {}: le raccolte, la piu' recente prima. */
  leggiDichiarazioni() {
    return { ok: true, dichiarazioni: this.db.righe('SELECT * FROM dichiarazioni ORDER BY anno_imposta DESC, id DESC').map(d => this.dichiarazioneDaRiga(d)) };
  },

  /** dichiarazione {id}: la raccolta con le sue voci (complete e con documenti mancanti) e i promemoria. */
  schedaDichiarazione(d) {
    const x = this.rigaDichiarazione(d.id);
    const voci = this.db.righe('SELECT * FROM dichiarazione_voci WHERE dichiarazione_id = ? AND tolta_il IS NULL ORDER BY id', x.id).map(v => this.voceDichiarazioneDaRiga(v));
    voci.sort((a, b) => (a.completa === b.completa ? a.voce.scadenza.localeCompare(b.voce.scadenza) : a.completa ? 1 : -1));
    return {
      ok: true, dichiarazione: this.dichiarazioneDaRiga(x), voci,
      promemoria: this.db.righe('SELECT * FROM promemoria WHERE dichiarazione_id = ? ORDER BY stato, data, id', x.id).map(p => this.promemoriaDaRiga(p, null, x)),
    };
  },

  /** salvaDichiarazione {dichiarazione: {id?, annoImposta, modello?, nome?, note?}}. */
  salvaDichiarazione(d) {
    const x = d.dichiarazione || d;
    const prima = testo(x.id) ? this.rigaDichiarazione(x.id) : null;
    const anno = x.annoImposta !== undefined ? intero(x.annoImposta, 2000, 2100, 'Anno d\'imposta') : prima ? prima.anno_imposta : null;
    if (!anno) throw new Rifiuto('Anno d\'imposta: scrivi l\'anno');
    const v = {
      anno_imposta: anno, modello: x.modello !== undefined ? testo(x.modello).slice(0, 60) || 'Redditi PF' : prima ? prima.modello : 'Redditi PF',
      nome: x.nome !== undefined ? testo(x.nome).slice(0, 120) : prima ? prima.nome : '', note: x.note !== undefined ? testo(x.note).slice(0, 2000) : prima ? prima.note : '',
      modificato: adesso(),
    };
    const nome = this.nomeDichiarazione(v);
    const doppia = this.db.righe('SELECT * FROM dichiarazioni WHERE id <> ?', prima ? prima.id : 0).find(y => this.nomeDichiarazione(y).toLowerCase() === nome.toLowerCase());
    if (doppia) throw new Rifiuto('C\'è già: ' + nome);
    let id;
    if (prima) { id = prima.id; this.aggiorna('dichiarazioni', id, v); } else id = this.inserisci('dichiarazioni', Object.assign(v, { creato: adesso() }), 'id', 'nuova raccolta: ' + nome);
    return this.schedaDichiarazione({ id });
  },

  /**
   * richiamaInDichiarazione {idImpegno, idAllegato?, idDichiarazione? | annoImposta?, note?, daVerificare?}: "Da richiamare
   * per la dichiarazione dei redditi", anche prima di avere tutti i documenti. Con l'anno e senza una raccolta per
   * quell'anno, la raccolta nasce (Redditi PF). La stessa voce (o lo stesso allegato) due volte nella stessa: si cambia.
   */
  richiamaInDichiarazione(d) {
    const i = this.rigaImpegno(d.idImpegno);
    let dich;
    if (testo(d.idDichiarazione)) dich = this.rigaDichiarazione(d.idDichiarazione);
    else if (!vuoto(d.annoImposta)) {
      const anno = intero(d.annoImposta, 2000, 2100, 'Anno d\'imposta');
      dich = this.db.riga("SELECT * FROM dichiarazioni WHERE anno_imposta = ? AND modello = 'Redditi PF' ORDER BY id LIMIT 1", anno);
      if (!dich) dich = this.rigaDichiarazione(this.salvaDichiarazione({ dichiarazione: { annoImposta: anno } }).dichiarazione.id);
    } else throw new Rifiuto('Scegli la dichiarazione o l\'anno d\'imposta');
    if (dich.consegnata_il) throw new Rifiuto('La raccolta «' + this.nomeDichiarazione(dich) + '» è già consegnata: riaprila prima');
    const idAllegato = vuoto(d.idAllegato) ? null : this.rigaAllegato(d.idAllegato).id;
    if (idAllegato !== null && this.rigaAllegato(idAllegato).impegno_id !== i.id) throw new Rifiuto('L\'allegato non è di questa voce');
    // 30/11/2026 (fiscalita.md): una spesa entra nella dichiarazione dal suo anno di riferimento: richiamarla (le app di
    // prima) vuol dire darle quell'anno.
    if (i.sezione && i.anno_riferimento !== dich.anno_imposta) this.aggiorna('impegni', i.id, { anno_riferimento: dich.anno_imposta, modificato: adesso() }, 'id', 'anno di riferimento ' + dich.anno_imposta);
    const gia = this.db.riga('SELECT * FROM dichiarazione_voci WHERE dichiarazione_id = ? AND impegno_id = ? AND IFNULL(allegato_id, 0) = ? AND tolta_il IS NULL', dich.id, i.id, idAllegato || 0);
    const v = { note: d.note !== undefined ? testo(d.note).slice(0, 1000) : gia ? gia.note : '', da_verificare: d.daVerificare !== undefined ? (si(d.daVerificare) ? 1 : 0) : gia ? gia.da_verificare : 1, modificato: adesso() };
    let id;
    if (gia) { id = gia.id; this.aggiorna('dichiarazione_voci', id, v); } else {
      id = this.inserisci('dichiarazione_voci', Object.assign(v, { dichiarazione_id: dich.id, impegno_id: i.id, allegato_id: idAllegato, creato: adesso() }), 'id',
        '«' + i.descrizione + '» da richiamare in ' + this.nomeDichiarazione(dich));
    }
    return { ok: true, voce: this.voceDichiarazioneDaRiga(this.db.riga('SELECT * FROM dichiarazione_voci WHERE id = ?', id)), dichiarazione: this.dichiarazioneDaRiga(dich) };
  },

  rigaVoceDichiarazione(id) {
    const v = this.db.riga('SELECT * FROM dichiarazione_voci WHERE id = ? AND tolta_il IS NULL', Number(id) || 0);
    if (!v) throw new Rifiuto('Voce ' + testo(id) + ' non trovata');
    return v;
  },

  /** cambiaVoceDichiarazione {id, note?, daVerificare?, consegnata?}. */
  cambiaVoceDichiarazione(d) {
    const v = this.rigaVoceDichiarazione(d.id);
    const x = { modificato: adesso() };
    if (d.note !== undefined) x.note = testo(d.note).slice(0, 1000);
    if (d.daVerificare !== undefined) x.da_verificare = si(d.daVerificare) ? 1 : 0;
    if (d.consegnata !== undefined) { x.consegnata_il = si(d.consegnata) ? (v.consegnata_il || oggi()) : ''; x.con_la_raccolta = 0; }
    this.aggiorna('dichiarazione_voci', v.id, x);
    return { ok: true, voce: this.voceDichiarazioneDaRiga(this.db.riga('SELECT * FROM dichiarazione_voci WHERE id = ?', v.id)) };
  },

  /** togliVoceDichiarazione {id}: non si richiama piu' (la voce e i documenti restano). */
  togliVoceDichiarazione(d) {
    const v = this.rigaVoceDichiarazione(d.id);
    this.aggiorna('dichiarazione_voci', v.id, { tolta_il: adesso(), modificato: adesso() }, 'id', 'non più da richiamare');
    return { ok: true, dichiarazione: this.dichiarazioneDaRiga(this.rigaDichiarazione(v.dichiarazione_id)) };
  },

  /** consegnaDichiarazione {id, consegnata}: la raccolta e' andata al commercialista (le voci con lei); i suoi promemoria si fermano. */
  consegnaDichiarazione(d) {
    const x = this.dichiarazioneDi(d, true);
    const c = d.consegnata === undefined ? true : si(d.consegnata);
    const giorno = c ? (x.consegnata_il || oggi()) : '';
    this.aggiorna('dichiarazioni', x.id, { consegnata_il: giorno, modificato: adesso() }, 'id', c ? 'raccolta consegnata' : 'raccolta riaperta');
    // 30/11/2026: le voci consegnate insieme alla raccolta tornano da consegnare se la raccolta si riapre (quelle
    // segnate una per una restano com'erano).
    if (c) this.db.esegui("UPDATE dichiarazione_voci SET consegnata_il = ?, con_la_raccolta = 1, modificato = ? WHERE dichiarazione_id = ? AND tolta_il IS NULL AND consegnata_il = ''", giorno, adesso(), x.id);
    else this.db.esegui("UPDATE dichiarazione_voci SET consegnata_il = '', con_la_raccolta = 0, modificato = ? WHERE dichiarazione_id = ? AND con_la_raccolta = 1", adesso(), x.id);
    return this.schedaDichiarazione({ id: x.id });
  },

  // ------------------------------------------------------------------ il giro dei promemoria (ogni minuto, dall'ora del mattino)

  /**
   * I promemoria che partono oggi: ognuno una volta al giorno al massimo, dall'ora del riepilogo del mattino
   * (NOTIFICHE_ORA). Per una voce, piu' promemoria della scadenza dovuti insieme fanno una notifica sola. La campanella
   * subito (nella transazione), le email dopo (il postino e' lento). Torna {notifiche, email}.
   */
  async giroPromemoria(o) {
    o = o || {};
    if (!o.forza) {
      const [hh, mm] = String(this.leggiImpostazioni().NOTIFICHE_ORA || '08:00').split(':').map(Number);
      const ora = new Date(require('../utili').adessoMs());
      if (ora.getHours() * 60 + ora.getMinutes() < (hh || 0) * 60 + (mm || 0)) return { notifiche: 0, email: 0 };
    }
    const daMandare = this.db.transazione(() => this.come(require('../wisper').SISTEMA, () => this.promemoriaDiOggi()));
    let email = 0;
    if (daMandare.length && this.postino && this.postino.configurato && this.postino.configurato()) {
      const nome = testo(this.leggiImpostazioni().RAGIONE_SOCIALE) || 'Wisper';
      for (const m of daMandare) {
        try {
          await this.postino.email({ a: m.a, nome, oggetto: 'Wisper · ' + m.titolo, messaggio: m.titolo + '\n' + m.dettaglio + '\n\nApri Wisper › ' + (m.dove || 'Fiscalità') + ' per la scheda, i documenti e le azioni da fare.' });
          email++;
        } catch (err) { console.error('[promemoria] email non partita: ' + (err && err.message ? err.message : err)); }
      }
    }
    return { notifiche: this.ultimeNotifichePromemoria || 0, email };
  },

  /** Scrive le notifiche dei promemoria dovuti oggi e segna partiti; torna le email da mandare [{a, titolo, dettaglio}]. */
  promemoriaDiOggi() {
    const t = oggi();
    const email = [];
    let notifiche = 0;
    const manda = (utenti, conEmail, tipo, titolo, dettaglio, collegamento) => {
      const ids = Array.from(new Set(utenti.filter(Boolean)));
      const perInterno = ids.filter(u => u.interno);
      notifiche += this.notifica(perInterno.map(u => u.id), tipo, titolo, dettaglio, collegamento);
      for (const u of ids.filter(x => x.email)) {
        const r = this.db.riga('SELECT email FROM utenti WHERE id = ? AND attivo = 1', u.id);
        if (r && /@/.test(r.email || '')) email.push({ a: r.email, titolo, dettaglio, dove: collegamento && collegamento.sezione === '' ? 'Banche' : 'Fiscalità' });
      }
    };
    const destinatari = l => {
      // Chi l'ha messo; se non c'e' piu', i titolari.
      const m = new Map();
      for (const p of l) {
        const chi = p.utente_id && this.db.riga('SELECT id FROM utenti WHERE id = ? AND attivo = 1', p.utente_id) ? [p.utente_id] : this.utentiDeiRuoli(['titolare']);
        for (const id of chi) {
          const x = m.get(id) || { id, interno: false, email: false };
          x.interno = x.interno || p.interno === 1;
          x.email = x.email || p.email === 1;
          m.set(id, x);
        }
      }
      return Array.from(m.values());
    };
    const segna = (p, i) => this.db.esegui('UPDATE promemoria SET ultimo_il = ?, mandato_per = ?, volte = volte + 1, modificato = ? WHERE id = ?', t, i ? i.scadenza : p.mandato_per, adesso(), p.id);
    // Le voci: i promemoria della scadenza e quelli della quietanza.
    const perVoce = new Map();
    for (const p of this.db.righe("SELECT * FROM promemoria WHERE stato = 'attivo' AND impegno_id IS NOT NULL AND ultimo_il < ? ORDER BY id", t)) {
      if (!perVoce.has(p.impegno_id)) perVoce.set(p.impegno_id, []);
      perVoce.get(p.impegno_id).push(p);
    }
    for (const [idImpegno, lista] of perVoce) {
      const riga = this.db.riga('SELECT * FROM impegni WHERE id = ?', idImpegno);
      if (!riga) continue;
      if (riga.annullato === 1) {
        for (const p of lista) this.db.esegui("UPDATE promemoria SET stato = 'chiuso', chiuso_il = ? WHERE id = ?", adesso(), p.id);
        continue;
      }
      const i = this.impegnoDaRiga(riga);
      const aperta = i.stato === 'aperto' || i.stato === 'in_parte';
      const dovuti = lista.filter(p => { const q = this.quandoPromemoria(p, riga); return q && q.data <= t; });
      // Uno di "prima" superato da uno piu' vicino gia' partito per questa scadenza (la data si e' spostata): niente doppione.
      const giaPartiti = this.db.righe("SELECT giorni FROM promemoria WHERE impegno_id = ? AND tipo = 'scadenza' AND stato = 'attivo' AND mandato_per = ?", idImpegno, riga.scadenza).map(p => p.giorni);
      const superato = p => p.tipo === 'scadenza' && p.giorni > 0 && p.mandato_per !== riga.scadenza && giaPartiti.some(g => g >= 0 && g < p.giorni);
      for (const p of dovuti.filter(superato)) this.db.esegui('UPDATE promemoria SET mandato_per = ?, modificato = ? WHERE id = ?', riga.scadenza, adesso(), p.id);
      const scad = dovuti.filter(p => p.tipo === 'scadenza' && !superato(p));
      if (scad.length && aperta) {
        const g = giorniTra(t, i.scadenza);
        const cosa = i.verso === 'entrata' ? 'da incassare' : 'da pagare';
        const titolo = (g > 1 ? 'Scade fra ' + g + ' giorni' : g === 1 ? 'Scade domani' : g === 0 ? 'Scade oggi' : 'Scaduta da ' + (-g === 1 ? '1 giorno' : -g + ' giorni')) + ': ' + i.descrizione;
        const dettaglio = [dataBreve(i.scadenza), i.importo === null ? 'importo da scrivere' : C.euroIt(i.daPagare === null ? i.importo : i.daPagare) + ' ' + cosa, i.soggetto,
          i.documentiMancanti.length ? 'manca ' + i.documentiMancanti.join(', ').toLowerCase() : ''].filter(Boolean).join(' · ');
        manda(destinatari(scad), true, 'promemoria_scadenza', titolo, dettaglio, { pagina: 'voce', id: i.id, sezione: i.sezione });
      }
      for (const p of scad) segna(p, riga);
      const quiet = dovuti.filter(p => p.tipo === 'quietanza');
      if (quiet.length) {
        const pag = { d: i.dataPagamento || this.movimentiDellaVoce(riga).map(m => m.data).sort().pop() || '' };
        manda(destinatari(quiet), true, 'promemoria_quietanza', (i.verso === 'entrata' ? 'Carica il riscontro dell\'incasso: ' : 'Carica la quietanza: ') + i.descrizione,
          [pag && pag.d ? (i.verso === 'entrata' ? 'Incassata il ' : 'Pagata il ') + dataBreve(pag.d) : '', i.soggetto, 'la voce resta tra i documenti mancanti'].filter(Boolean).join(' · '),
          { pagina: 'voce', id: i.id, sezione: i.sezione });
        for (const p of quiet) segna(p, null);
      }
    }
    // Le dichiarazioni.
    for (const p of this.db.righe("SELECT * FROM promemoria WHERE stato = 'attivo' AND tipo = 'dichiarazione' AND ultimo_il < ? ORDER BY id", t)) {
      const dr = this.db.riga('SELECT * FROM dichiarazioni WHERE id = ?', p.dichiarazione_id);
      const q = dr ? this.quandoPromemoria(p, null, dr) : null;
      if (!q || q.data > t) continue;
      // 30/11/2026 (fiscalita.md): le voci della dichiarazione sono quelle di Fiscalita' con quell'anno di riferimento.
      const voci = this.vociFiscaliDi(dr.anno_imposta);
      const mancano = voci.filter(v => v.documentiMancanti.length).length;
      manda(destinatari([p]), true, 'promemoria_dichiarazione', 'Prepara i documenti: ' + this.nomeDichiarazione(dr),
        [voci.length === 1 ? '1 voce' : voci.length + ' voci', mancano ? (mancano === 1 ? '1 con documenti mancanti' : mancano + ' con documenti mancanti') : voci.length ? 'tutte complete' : '', p.nota].filter(Boolean).join(' · '),
        { pagina: 'dichiarazione', id: dr.id, anno: dr.anno_imposta });
      segna(p, null);
    }
    this.ultimeNotifichePromemoria = notifiche;
    return email;
  },
};

Object.defineProperties(module.exports, {
  RUOLI_ALLEGATI: { value: RUOLI },
  CATEGORIE_VOCI: { value: CATEGORIE },
  MODALITA_PAGAMENTO: { value: MODALITA },
});
