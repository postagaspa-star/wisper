/*
 * Invoice (02/12/2026, docs/gestionale/invoice.md §3, §4, §6): le pagine Vendite, Acquisti, Preventivi e Parcelle
 * pro-forma con il riepilogo dell'anno e l'elenco (azione invoice), le notifiche dello SDI di ogni documento, le
 * attivita' ATECO dello studio e le righe solite dei clienti per il rapportino (§1.5).
 *
 * I numeri li fa il server: le app li mostrano e basta (computer e telefono uguali).
 */
'use strict';

const { Rifiuto, testo, numero, numeroONull, centesimi, oggi, adesso, dataIso, dataOraIso, normalizza, siNoONull } = require('../utili');
const Servizi = require('../servizi');
const R = require('../righe');
const { regoleDi } = require('../conti');

const PARTI = ['vendite', 'acquisti', 'preventivi', 'proforma'];
const NOMI_TIPO = { TD01: 'Fattura', TD02: 'Acconto', TD04: 'Nota di credito', TD05: 'Nota di debito', TD06: 'Parcella', TD24: 'Fattura differita', TD25: 'Fattura differita' };

/** I codici SdI e il loro colore (§4.3): per la pubblica amministrazione RC e' giallo (si aspetta l'esito). */
function coloreCodice(codice, esito, pa) {
  if (codice === 'RC') return pa ? 'giallo' : 'verde';
  if (codice === 'MC' || codice === 'AT' || codice === 'RIC') return 'verde';
  if (codice === 'DT') return 'giallo';
  if (codice === 'NE') return esito === 'EC02' ? 'rosso' : 'verde';
  if (codice === 'NS' || codice === 'SE') return 'rosso';
  return '';
}

/** La frase di un evento SdI (§4.2). */
function fraseCodice(n, pa) {
  const t = testo(n.testo);
  switch (n.codice) {
    case 'RC': return pa ? 'Consegnata all\'ufficio: si aspetta l\'esito' : 'Consegnata al cliente';
    case 'MC': return 'Non recapitata: il cliente la trova nella sua area riservata';
    case 'NS': return 'Scartata dallo SDI' + (t ? ': ' + t : '');
    case 'NE': return n.esito === 'EC02' ? 'Rifiutata dall\'ufficio (EC02)' + (t ? ': ' + t : '') : 'Accettata dall\'ufficio (EC01)';
    case 'DT': return 'Decorrenza termini: 15 giorni senza risposta dell\'ufficio';
    case 'AT': return 'Trasmessa, ma non recapitabile all\'ufficio';
    case 'SE': return 'Esito scartato dallo SDI' + (t ? ': ' + t : '');
    case 'RIC': return 'Ricevuta dallo SDI' + (testo(n.identificativo_sdi) ? ' (identificativo ' + n.identificativo_sdi + ')' : '');
    default: return t || n.codice;
  }
}

/**
 * Gli eventi in ordine di tempo (stesso istante: resta l'ordine in cui sono entrati). Un esito di prima della 1.8.0 ha
 * solo il giorno ("2026-10-19"): come testo viene prima delle ore dello stesso giorno, e le app lo mostrano senza ora.
 */
function inOrdineDiTempo(eventi) {
  const conPosto = eventi.map((e, i) => ({ e, i }));
  conPosto.sort((a, b) => (a.e.quando < b.e.quando ? -1 : a.e.quando > b.e.quando ? 1 : a.i - b.i));
  conPosto.forEach((x, i) => { eventi[i] = x.e; });
  return eventi;
}

/** PA (codice SDI di 6 caratteri), AZ (partita IVA), PF (privato). */
function etichettaSoggetto(s) {
  if (!s) return '';
  if (testo(s.codice_sdi).length === 6) return 'PA';
  if (testo(s.partita_iva)) return 'AZ';
  return 'PF';
}

const somma = (l, f) => centesimi(l.reduce((t, x) => t + numero(f(x)), 0));
const percento = (a, b) => (b > 0 ? Math.round(a / b * 10000) / 100 : 0);

module.exports = {
  // ------------------------------------------------------------------ le attivita' ATECO (§6)

  /** Le attivita' dello studio: [{codice, descrizione}]. */
  attivitaAteco() {
    const v = this.leggiImpostazioni().ATTIVITA_ATECO;
    let l = v;
    if (typeof v === 'string') {
      try { l = JSON.parse(v || '[]'); } catch (e) { l = []; }
    }
    return Array.isArray(l) ? l.filter(x => x && testo(x.codice)).map(x => ({ codice: testo(x.codice), descrizione: testo(x.descrizione) })) : [];
  },

  /** Il codice ATECO di base delle righe: la prima attivita' ('' se non ce ne sono). */
  attivitaBase() {
    const l = this.attivitaAteco();
    return l.length ? l[0].codice : '';
  },

  /** salvaAttivitaAteco {attivita: [{codice, descrizione}]}: l'elenco intero. */
  salvaAttivitaAteco(d) {
    const lista = Array.isArray(d.attivita) ? d.attivita : [];
    const viste = new Set();
    const pulite = lista.map((x, i) => {
      const codice = testo(x && x.codice);
      if (!/^\d{2}(\.\d{1,2}){0,2}$/.test(codice)) throw new Rifiuto('Attività ' + (i + 1) + ': il codice ATECO si scrive così: 71.12.10');
      if (viste.has(codice)) throw new Rifiuto('Il codice ' + codice + ' c\'è due volte');
      viste.add(codice);
      return { codice, descrizione: testo(x.descrizione).slice(0, 160) };
    });
    this.salvaImpostazioni({ ATTIVITA_ATECO: pulite });
    return { ok: true, attivita: this.attivitaAteco() };
  },

  // ------------------------------------------------------------------ le righe solite dei clienti (§1.5)

  /**
   * Ogni cliente con righeSolite: le righe del suo ultimo lavoro con le righe (senza quantita'), o una riga di ore e una
   * di km (se si rimborsano) col servizio che scegliServizio sceglierebbe. Le righe di ore e km senza servizio prendono
   * quello di scegliServizio, cosi' i lavori nuovi hanno il codice.
   */
  conRigheSolite(clienti) {
    if (!Array.isArray(clienti) || !clienti.length) return clienti;
    const servizi = this.db.righe('SELECT * FROM listino WHERE attivo = 1 ORDER BY ordine, id');
    const nomi = this.db.righe('SELECT id, nome FROM soggetti').map(s => s.nome);
    const storico = {};
    const tutti = [];
    this.db.righe("SELECT f.cliente_id c, r.codice FROM fattura_righe r JOIN fatture f ON f.id = r.fattura_id WHERE r.codice <> '' AND f.stato <> 'scartata' ORDER BY f.id DESC, r.id DESC LIMIT 2000")
      .forEach(x => { (storico[x.c] = storico[x.c] || []).push(x.codice); if (tutti.length < 400) tutti.push(x.codice); });
    const ultime = {};
    // L'ultimo lavoro del cliente: se le sue righe sono solo quelle fatte dalle colonne (un lavoro di prima della 1.8.0)
    // non valgono come solite, e si propongono le ore e i km col servizio.
    for (const x of this.db.righe("SELECT * FROM rapportini WHERE righe <> '' AND UPPER(stato) <> 'ANNULLATO' ORDER BY data DESC, creato DESC, id DESC")) {
      if (!(x.id_cliente in ultime)) ultime[x.id_cliente] = R.righeProprie(x);
    }
    const imp = this.leggiImpostazioni();
    const gruppi = this.leggiGruppi();
    const base = this.attivitaBase();
    const conServizio = servizi.some(s => testo(s.codice) && Servizi.genereDiUnita(s.unita, s.modo, s.nome));
    return clienti.map(c => {
      const scegli = (genere, prezzo) => (conServizio ? Servizi.scegliServizio({
        servizi, genere, prezzo, cliente: c.nome, altriClienti: nomi.filter(n => n !== c.nome), storicoCliente: storico[c.id] || [], storicoTutti: tutti,
      }) : null);
      const daServizio = (s, genere, riga) => Object.assign({}, riga, {
        idServizio: s.id, codice: testo(s.codice), nome: testo(s.nome), unita: Servizi.unitaPerRiga(s, genere),
        aliquota: s.aliquota_iva === null || s.aliquota_iva === undefined ? 22 : numero(s.aliquota_iva),
      });
      let righe;
      if (ultime[c.id] && ultime[c.id].length) {
        righe = R.senzaQuantita(ultime[c.id]).map(r => {
          if (r.idServizio || (r.genere !== 'ore' && r.genere !== 'km')) return r;
          const s = scegli(r.genere, r.prezzo);
          return s ? Object.assign(daServizio(s, r.genere, r), { genere: r.genere }) : r;
        });
      } else {
        let regole;
        try {
          regole = regoleDi(c, gruppi, imp, null);
        } catch (e) {
          regole = { tariffaFissa: null, kmRimborsati: true, euroKm: numero(imp.EURO_KM) };
        }
        const tariffa = regole.tariffaFissa !== null && regole.tariffaFissa !== undefined ? numero(regole.tariffaFissa) : numeroONull(c.ultimaTariffa);
        const ore = { idServizio: null, codice: '', nome: 'Ore di lavoro', quantita: null, unita: 'Ore', prezzo: tariffa, sconto: 0, aliquota: 22, attivita: base, genere: 'ore' };
        const so = scegli('ore', tariffa);
        righe = [so ? Object.assign(daServizio(so, 'ore', ore), { genere: 'ore' }) : ore];
        if (regole.kmRimborsati) {
          const euroKm = numero(regole.euroKm);
          const km = { idServizio: null, codice: '', nome: 'Rimborso chilometrico', quantita: null, unita: 'Km', prezzo: euroKm, sconto: 0, aliquota: 22, attivita: base, genere: 'km' };
          const sk = scegli('km', euroKm);
          righe.push(sk ? Object.assign(daServizio(sk, 'km', km), { genere: 'km' }) : km);
        }
      }
      return Object.assign({}, c, { righeSolite: righe });
    });
  },

  // ------------------------------------------------------------------ le notifiche dello SDI (§4)

  /**
   * Il documento di una notifica dello SDI (o di un esito, o dei metadati di una fattura ricevuta): la fattura emessa
   * col suo NomeFile, o la fattura ricevuta, o (lo scarto dell'esito, che il NomeFile non l'ha) quello di una notifica
   * di prima con lo stesso identificativo SdI. {verso, idFattura, idRicevuta} o null.
   */
  destinoNotifica(doc) {
    const nome = testo(doc.nomeFileFattura);
    if (nome) {
      const f = this.db.riga("SELECT id FROM fatture WHERE nome_file_sdi = ? AND stato IN ('emessa', 'annullata', 'pronta') ORDER BY id DESC LIMIT 1", nome);
      if (f) return { verso: 'vendita', idFattura: f.id, idRicevuta: null };
      const r = this.db.riga('SELECT id FROM fatture_ricevute WHERE nome_file_sdi = ? ORDER BY id DESC LIMIT 1', nome);
      if (r) return { verso: 'acquisto', idFattura: null, idRicevuta: r.id };
    }
    const id = testo(doc.identificativoSdi);
    if (id) {
      const n = this.db.riga('SELECT * FROM notifiche_sdi WHERE identificativo_sdi = ? AND (fattura_id IS NOT NULL OR ricevuta_id IS NOT NULL) ORDER BY id DESC LIMIT 1', id);
      if (n) return { verso: n.verso, idFattura: n.fattura_id, idRicevuta: n.ricevuta_id };
    }
    return null;
  },

  /**
   * Scrive una notifica (una volta sola: la chiave e' l'impronta del file, o codice e nome del file). Torna la riga,
   * o null se c'era gia'. n: {codice, esito, nomeFile, nomeFileFattura, identificativoSdi, quando, testo},
   * destino: {verso, idFattura, idRicevuta}, origine: 'xml' | 'pec', dati: i byte del file (per l'impronta).
   */
  registraNotifica(n, destino, origine, dati) {
    const chiave = dati && dati.length
      ? 'h:' + require('node:crypto').createHash('sha256').update(dati).digest('hex').slice(0, 40)
      : 'n:' + [testo(n.codice), testo(n.nomeFile), testo(n.identificativoSdi), testo(n.esito)].join('|');
    if (this.db.riga('SELECT id FROM notifiche_sdi WHERE chiave = ?', chiave)) return null;
    const id = this.inserisci('notifiche_sdi', {
      chiave, codice: testo(n.codice), esito: /^EC0[12]$/.test(testo(n.esito)) ? testo(n.esito) : '', verso: destino && destino.verso === 'acquisto' ? 'acquisto' : 'vendita',
      fattura_id: destino ? destino.idFattura || null : null, ricevuta_id: destino ? destino.idRicevuta || null : null,
      nome_file_fattura: testo(n.nomeFileFattura), identificativo_sdi: testo(n.identificativoSdi),
      quando: testo(n.quando) || adesso(), testo: testo(n.testo).slice(0, 500), file_id: null, origine: origine === 'pec' ? 'pec' : 'xml', creato: adesso(),
    }, 'id', 'notifica dello SDI ' + testo(n.codice) + (testo(n.esito) ? ' ' + testo(n.esito) : '') + ' per ' + (testo(n.nomeFileFattura) || testo(n.identificativoSdi)));
    return this.db.riga('SELECT * FROM notifiche_sdi WHERE id = ?', id);
  },

  /** Le notifiche per fattura (vendite) o per ricevuta (acquisti): {id: [righe]} in ordine di tempo. */
  notifichePer(colonna, ids) {
    const out = {};
    if (!ids.length) return out;
    this.db.righe('SELECT * FROM notifiche_sdi WHERE ' + colonna + ' IN (' + ids.map(Number).join(',') + ') ORDER BY quando, id')
      .forEach(n => { (out[n[colonna]] = out[n[colonna]] || []).push(n); });
    return out;
  },

  /** La colonna SdI di una vendita: {codice, esito, colore, eventi}. */
  sdiVendita(f, notifiche, pa) {
    const eventi = [];
    if (testo(f.emessa_il) && f.stato !== 'pronta') {
      eventi.push({ codice: '', esito: '', colore: '', quando: dataOraIso(f.emessa_il), testo: 'Emessa nel programma (XML importato in Wisper)' });
    }
    for (const n of notifiche || []) {
      eventi.push({ codice: n.codice, esito: n.esito, colore: coloreCodice(n.codice, n.esito, pa), quando: dataOraIso(n.quando), testo: fraseCodice(n, pa) });
    }
    // Gli esiti di prima della 1.8.0 (RC, MC, NS segnati sulla fattura, senza la riga della notifica).
    if (!(notifiche || []).length && f.esito_sdi) {
      const codice = { consegnata: 'RC', non_consegnata: 'MC', scartata: 'NS' }[f.esito_sdi];
      if (codice) eventi.push({ codice, esito: '', colore: coloreCodice(codice, '', pa), quando: dataOraIso(f.esito_il), testo: fraseCodice({ codice }, pa) });
    }
    inOrdineDiTempo(eventi);
    const ultimo = eventi.filter(e => e.codice).pop();
    return { codice: ultimo ? ultimo.codice : '', esito: ultimo ? ultimo.esito : '', colore: ultimo ? ultimo.colore : '', eventi };
  },

  /** La colonna SdI di un acquisto: la ricezione dallo SDI e l'arrivo in Wisper. */
  sdiAcquisto(r, notifiche) {
    const eventi = (notifiche || []).map(n => ({ codice: n.codice, esito: n.esito, colore: coloreCodice(n.codice, n.esito, false), quando: dataOraIso(n.quando), testo: fraseCodice(n, false) }));
    if (r.arrivata_da === 'pec') eventi.push({ codice: '', esito: '', colore: '', quando: dataOraIso(r.arrivata_il), testo: 'Arrivata in Wisper dalla PEC' });
    else if (r.origine === 'xml') eventi.push({ codice: '', esito: '', colore: '', quando: dataOraIso(r.creato), testo: 'XML importato in Wisper' });
    inOrdineDiTempo(eventi);
    const ultimo = eventi.filter(e => e.codice).pop();
    if (!eventi.length) return null;
    return { codice: ultimo ? ultimo.codice : '', esito: ultimo ? ultimo.esito : '', colore: ultimo ? ultimo.colore : '', eventi };
  },

  // ------------------------------------------------------------------ le pagine (§3)

  /**
   * invoice {parte: vendite|acquisti|preventivi|proforma, anno?, stato?, testo?, idSoggetto?, mese?} -> {parte, anno, anni,
   * riepilogo, righe}. Il riepilogo e' dell'anno intero (i filtri cambiano solo l'elenco).
   */
  invoice(d) {
    d = d || {};
    const parte = testo(d.parte) || 'vendite';
    if (PARTI.indexOf(parte) < 0) throw new Rifiuto('Parte: vendite, acquisti, preventivi o proforma');
    const anno = /^\d{4}$/.test(testo(d.anno)) ? testo(d.anno) : oggi().slice(0, 4);
    const fatti = parte === 'vendite' ? this.invoiceVendite(anno) : parte === 'acquisti' ? this.invoiceAcquisti(anno)
      : parte === 'preventivi' ? this.invoicePreventivi(anno) : this.invoiceProforma(anno);
    const stato = testo(d.stato);
    const cerca = normalizza(d.testo);
    const mese = /^\d{1,2}$/.test(testo(d.mese)) ? testo(d.mese).padStart(2, '0') : '';
    const righe = fatti.righe.filter(r => {
      if (stato && stato !== 'tutte' && stato !== 'tutti' && (r.filtri || []).indexOf(stato) < 0 && r.stato !== stato) return false;
      if (testo(d.idSoggetto) && r.idSoggetto !== testo(d.idSoggetto)) return false;
      if (mese && String(r.data).slice(5, 7) !== mese) return false;
      if (cerca && ![r.numero, r.soggetto, r.oggetto, String(r.totale).replace('.', ',')].some(t => normalizza(t).indexOf(cerca) >= 0)) return false;
      return true;
    }).map(r => { const o = Object.assign({}, r); delete o.filtri; return o; });
    const anni = Array.from(new Set(fatti.anni.concat([oggi().slice(0, 4), anno]).filter(a => /^\d{4}$/.test(a)))).sort().reverse();
    return { ok: true, parte, anno, anni, oggi: oggi(), riepilogo: fatti.riepilogo, stati: fatti.stati, righe };
  },

  /** I soggetti per etichetta e nome. */
  soggettiPerInvoice() {
    const s = {};
    this.db.righe('SELECT id, nome, codice_sdi, partita_iva FROM soggetti').forEach(x => { s[x.id] = x; });
    return s;
  },

  /** Le email partite con un documento: {id: quando} (l'ultima). */
  emailPartite(colonna) {
    const out = {};
    this.db.righe("SELECT " + colonna + " k, MAX(mandato_il) q FROM comunicazioni WHERE canale = 'email' AND stato = 'mandato' AND " + colonna + ' IS NOT NULL GROUP BY ' + colonna)
      .forEach(x => { if (x.k !== null && x.k !== '') out[x.k] = x.q; });
    return out;
  },

  /** La prima scadenza ancora aperta (o l'ultima). */
  scadenzaAperta(scadenze) {
    const aperta = (scadenze || []).find(s => centesimi(numero(s.coperta)) < centesimi(numero(s.importo)));
    const s = aperta || (scadenze || [])[(scadenze || []).length - 1];
    return s ? s.data : '';
  },

  invoiceVendite(anno) {
    // 1.10.0 (vendite.md §4.4): anche le fatture "pronta", fatturate in Wisper col pulsante Fattura e in attesa dell'XML di
    // FlexTax (numero e invio allo SdI): sono gia' vendite da incassare.
    const tutte = this.db.righe("SELECT * FROM fatture WHERE stato IN ('emessa', 'annullata', 'pronta') ORDER BY data DESC, id DESC");
    const anni = Array.from(new Set(tutte.map(f => String(f.data).slice(0, 4))));
    const delle = tutte.filter(f => String(f.data).slice(0, 4) === anno);
    const a = this.aiutiFatture(delle);
    const sog = this.soggettiPerInvoice();
    const mail = this.emailPartite('fattura_id');
    const notifiche = this.notifichePer('fattura_id', delle.map(f => f.id));
    const ateco = this.attivitaBase();
    const righe = delle.map(f => {
      const x = this.riassuntoFattura(f, a);
      const s = sog[f.cliente_id];
      const et = etichettaSoggetto(s);
      const nota = f.tipo === 'nota';
      const segno = nota ? -1 : 1;
      let stato;
      let statoTesto;
      if (f.stato === 'annullata') { stato = 'stornata'; statoTesto = 'Stornata'; } else if (nota) { stato = 'nota'; statoTesto = 'Nota di credito'; } else if (x.residuo <= 0) { stato = 'incassata'; statoTesto = 'Incassata'; } else if (x.scaduta) { stato = 'scaduta'; statoTesto = 'Scaduta'; } else if (x.incassato > 0) { stato = 'in_parte'; statoTesto = 'In parte'; } else { stato = 'da_incassare'; statoTesto = 'Da incassare'; }
      const filtri = [];
      if (['da_incassare', 'in_parte', 'scaduta'].indexOf(stato) >= 0) filtri.push('da_incassare');
      if (stato === 'incassata') filtri.push('incassate');
      if (stato === 'scaduta') filtri.push('scadute');
      return {
        id: f.id, tipo: f.tipo_documento, tipoNome: nota ? 'Nota di credito' : NOMI_TIPO[f.tipo_documento] || f.tipo_documento, numero: f.numero || f.riferimento,
        data: f.data, idSoggetto: f.cliente_id, soggetto: s ? s.nome : '', etichetta: et, ateco, oggetto: f.causale,
        imponibile: centesimi(segno * numero(f.base_iva)), iva: centesimi(segno * numero(f.iva)), totale: centesimi(segno * numero(f.totale)),
        fatto: nota || f.stato === 'annullata' ? 0 : x.incassato, daFare: nota || f.stato === 'annullata' ? 0 : Math.max(0, x.residuo),
        stato, statoTesto, scadenza: nota ? '' : this.scadenzaAperta(x.scadenze), annullata: f.stato === 'annullata',
        email: mail[f.id] ? { il: dataOraIso(mail[f.id]) } : null, sdi: this.sdiVendita(f, notifiche[f.id], et === 'PA'), filtri,
        inAttesaXml: f.stato === 'pronta',
      };
    });
    return { anni, righe, riepilogo: this.riepilogoInvoice(righe), stati: [['tutte', 'Tutte'], ['da_incassare', 'Da incassare'], ['incassate', 'Incassate'], ['scadute', 'Scadute']] };
  },

  invoiceAcquisti(anno) {
    const tutte = this.db.righe('SELECT * FROM fatture_ricevute ORDER BY data DESC, id DESC');
    const anni = Array.from(new Set(tutte.map(r => String(r.data).slice(0, 4))));
    const delle = tutte.filter(r => String(r.data).slice(0, 4) === anno);
    const a = this.aiutiRicevute(delle);
    const sog = this.soggettiPerInvoice();
    const notifiche = this.notifichePer('ricevuta_id', delle.map(r => r.id));
    const righe = delle.map(r => {
      const x = this.ricevutaCompleta(r, a);
      const s = sog[r.fornitore_id];
      const nota = r.tipo_documento === 'TD04';
      const segno = nota ? -1 : 1;
      let stato;
      let statoTesto;
      if (r.stato === 'annullata') { stato = 'annullata'; statoTesto = 'Annullata'; } else if (nota) { stato = 'nota'; statoTesto = 'Nota di credito'; } else if (x.daPagare <= 0) { stato = 'pagata'; statoTesto = 'Pagata'; } else if (x.scaduta) { stato = 'scaduta'; statoTesto = 'Scaduta'; } else if (x.pagato > 0) { stato = 'in_parte'; statoTesto = 'Pagata in parte'; } else { stato = 'da_pagare'; statoTesto = 'Da pagare'; }
      const filtri = [];
      if (['da_pagare', 'in_parte', 'scaduta'].indexOf(stato) >= 0) filtri.push('da_pagare');
      if (stato === 'pagata') filtri.push('pagate');
      if (stato === 'scaduta') filtri.push('scadute');
      return {
        id: r.id, tipo: r.tipo_documento, tipoNome: NOMI_TIPO[r.tipo_documento] || r.tipo_documento, numero: r.numero, data: r.data,
        idSoggetto: r.fornitore_id, soggetto: s ? s.nome : '', etichetta: etichettaSoggetto(s), ateco: '', oggetto: r.descrizione,
        imponibile: centesimi(segno * (numero(r.imponibile) + numero(r.contributo))), iva: centesimi(segno * numero(r.iva)), totale: centesimi(segno * numero(r.totale)),
        fatto: nota || r.stato === 'annullata' ? 0 : x.pagato, daFare: nota || r.stato === 'annullata' ? 0 : Math.max(0, x.daPagare),
        stato, statoTesto, scadenza: nota ? '' : this.scadenzaAperta(x.scadenze), annullata: r.stato === 'annullata',
        arrivata: r.arrivata_da === 'pec' ? 'PEC' : r.origine === 'xml' ? 'XML' : 'A mano', email: null,
        sdi: this.sdiAcquisto(r, notifiche[r.id]), filtri,
      };
    });
    return { anni, righe, riepilogo: this.riepilogoInvoice(righe), stati: [['tutte', 'Tutte'], ['da_pagare', 'Da pagare'], ['pagate', 'Pagate'], ['scadute', 'Scadute']] };
  },

  invoicePreventivi(anno) {
    const elenco = this.elencoPreventivi({});
    const anni = Array.from(new Set(elenco.map(x => String(x.riga.data).slice(0, 4))));
    const delle = elenco.filter(x => String(x.riga.data).slice(0, 4) === anno && x.riga.modello !== 1 && x.riga.stato !== 'SOSTITUITO');
    const sog = this.soggettiPerInvoice();
    const mail = this.emailPartite('preventivo_id');
    const adesso = oggi();
    const righe = delle.map(({ riga: p, conti }) => {
      const s = sog[p.cliente_id];
      const k = conti || {};
      const scaduto = p.stato === 'INVIATO' && p.scadenza && p.scadenza < adesso;
      const stato = p.stato === 'ACCETTATO' ? 'accettato' : p.stato === 'RIFIUTATO' ? 'rifiutato' : p.stato === 'INVIATO' ? (scaduto ? 'scaduto' : 'in_attesa') : 'bozza';
      const statoTesto = { accettato: 'Accettato', rifiutato: 'Rifiutato', scaduto: 'Scaduto', in_attesa: 'In attesa', bozza: 'Bozza' }[stato];
      const filtri = [{ accettato: 'accettati', rifiutato: 'rifiutati', scaduto: 'in_attesa', in_attesa: 'in_attesa', bozza: 'bozze' }[stato]];
      const totale = numero(k.totale);
      return {
        id: p.id, tipo: 'preventivo', tipoNome: 'Preventivo', numero: p.numero + (p.revisione ? ' rev. ' + p.revisione : ''), data: p.data,
        idSoggetto: p.cliente_id, soggetto: s ? s.nome : '', etichetta: etichettaSoggetto(s), ateco: '', oggetto: p.oggetto,
        imponibile: centesimi(numero(k.baseIva !== undefined ? k.baseIva : k.imponibile)), iva: centesimi(numero(k.iva)), totale: centesimi(totale),
        fatto: stato === 'accettato' ? totale : 0, daFare: stato === 'in_attesa' || stato === 'scaduto' ? totale : 0, scadutoImporto: stato === 'scaduto' ? totale : 0,
        rifiutato: stato === 'rifiutato' ? totale : 0,
        stato, statoTesto, scadenza: p.scadenza, annullata: false,
        email: mail[p.id] || p.inviato_il ? { il: dataOraIso(mail[p.id] || p.inviato_il) } : null, sdi: null, filtri,
      };
    });
    const vive = righe.filter(r => r.stato !== 'bozza');
    const fatto = somma(vive, r => r.fatto);
    const base = centesimi(fatto + somma(vive, r => r.daFare) + somma(vive, r => r.rifiutato));
    const riepilogo = {
      n: righe.length, totale: somma(righe, r => r.totale), imponibile: somma(righe, r => r.imponibile), iva: somma(righe, r => r.iva),
      fatto, daFare: somma(vive, r => r.daFare), scadute: somma(vive, r => r.scadutoImporto), nScadute: vive.filter(r => r.stato === 'scaduto').length, base,
    };
    riepilogo.percentuale = percento(riepilogo.fatto, base);
    riepilogo.percentualeDaFare = percento(riepilogo.daFare, base);
    riepilogo.percentualeScadute = percento(riepilogo.scadute, base);
    righe.forEach(r => { delete r.scadutoImporto; delete r.rifiutato; });
    return { anni, righe, riepilogo, stati: [['tutti', 'Tutti'], ['bozze', 'Bozze'], ['in_attesa', 'In attesa'], ['accettati', 'Accettati'], ['rifiutati', 'Rifiutati']] };
  },

  invoiceProforma(anno) {
    // 1.10.0 (vendite.md §4.3): solo le bozze; fatturate (pronta) vanno in Vendite.
    const tutte = this.db.righe("SELECT * FROM fatture WHERE stato = 'bozza' AND tipo = 'fattura' ORDER BY id DESC");
    const dataDi = f => f.data || dataIso(f.creato) || '';
    const anni = Array.from(new Set(tutte.map(f => String(dataDi(f)).slice(0, 4))));
    const delle = tutte.filter(f => String(dataDi(f)).slice(0, 4) === anno);
    const a = this.aiutiFatture(delle);
    const sog = this.soggettiPerInvoice();
    const mail = this.emailPartite('fattura_id');
    const righe = delle.map(f => {
      const x = this.riassuntoFattura(f, a);
      const s = sog[f.cliente_id];
      const mandata = testo(f.avviso_inviato_il) || mail[f.id] || '';
      let stato;
      let statoTesto;
      if (x.incassato > 0 && x.residuo <= 0) { stato = 'pagata'; statoTesto = 'Pagata'; } else if (x.scaduta) { stato = 'scaduta'; statoTesto = 'Scaduta'; } else if (mandata) { stato = 'mandata'; statoTesto = 'Mandata'; } else { stato = 'da_mandare'; statoTesto = 'Da mandare'; }
      const filtri = [stato === 'pagata' ? 'pagate' : mandata ? 'mandate' : 'da_mandare'];
      return {
        id: f.id, tipo: 'proforma', tipoNome: 'Parcella pro-forma', numero: f.riferimento, data: dataDi(f),
        idSoggetto: f.cliente_id, soggetto: s ? s.nome : '', etichetta: etichettaSoggetto(s), ateco: this.attivitaBase(), oggetto: f.causale,
        imponibile: centesimi(numero(f.base_iva)), iva: centesimi(numero(f.iva)), totale: centesimi(numero(f.totale)),
        fatto: x.incassato, daFare: Math.max(0, x.residuo), stato, statoTesto, scadenza: this.scadenzaAperta(x.scadenze), annullata: false,
        pronta: f.stato === 'pronta', email: mandata ? { il: dataOraIso(mandata) } : null, sdi: null, filtri,
      };
    });
    // 08/12/2026: solo bozze, che non si pagano (si fatturano): niente "Pagate".
    return { anni, righe, riepilogo: this.riepilogoInvoice(righe), stati: [['tutte', 'Tutte'], ['da_mandare', 'Da mandare'], ['mandate', 'Mandate']] };
  },

  /** Il riepilogo di vendite, acquisti e pro-forma: le annullate non contano, le note contano in meno. */
  riepilogoInvoice(righe) {
    const vive = righe.filter(r => !r.annullata);
    const fatto = somma(vive, r => r.fatto);
    const daFare = somma(vive, r => r.daFare);
    const scadute = somma(vive.filter(r => r.stato === 'scaduta'), r => r.daFare);
    const base = centesimi(fatto + daFare);
    return {
      n: righe.length, totale: somma(vive, r => r.totale), imponibile: somma(vive, r => r.imponibile), iva: somma(vive, r => r.iva),
      fatto, daFare, scadute, nScadute: vive.filter(r => r.stato === 'scaduta').length, base,
      percentuale: percento(fatto, base), percentualeDaFare: percento(daFare, base), percentualeScadute: percento(scadute, base),
    };
  },
};
