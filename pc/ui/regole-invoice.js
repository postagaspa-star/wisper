// 1.8.0 (docs/gestionale/invoice.md §3, §4, §6): le regole delle pagine di Invoice sul computer, senza DOM, provate con
// Node (pc/prove/invoice.test.js). Vendite, Acquisti, Preventivi e Parcelle pro-forma: colonne, stati, colori, riepilogo;
// la finestra delle notifiche SdI e la legenda dei codici; lo stato della PEC nelle Impostazioni.
(function (radice) {
  'use strict';

  /**
   * Le quattro pagine con riepilogo ed elenco (§3). colonne: [chiave, intestazione, 'n' se è un importo].
   * fatto / daFare / scadute: i nomi delle tre tessere con la barra.
   */
  const PARTI = {
    vendite: {
      titolo: 'Vendite', soggetto: 'Cliente', azione: 'Importa XML', sdi: true, cerca: 'Cerca numero, cliente, importo',
      fatto: 'Incassato', daFare: 'Da incassare', scadute: 'Scadute', tuttiSoggetti: 'Tutti i clienti', documento: 'fattura',
      colonne: [['tipo', 'Tipo'], ['numero', 'Numero'], ['data', 'Data'], ['soggetto', 'Cliente'], ['ateco', 'ATECO'],
        ['imponibile', 'Imponibile', 'n'], ['iva', 'IVA', 'n'], ['totale', 'Totale', 'n'], ['stato', 'Incassata'], ['scadenza', 'Scadenza'],
        ['email', 'Email'], ['sdi', 'SdI'], ['occhio', '']],
    },
    acquisti: {
      titolo: 'Acquisti', soggetto: 'Fornitore', azione: 'Importa XML', sdi: true, cerca: 'Cerca numero, fornitore, importo',
      fatto: 'Pagato', daFare: 'Da pagare', scadute: 'Scadute', tuttiSoggetti: 'Tutti i fornitori', documento: 'fattura',
      colonne: [['tipo', 'Tipo'], ['numero', 'Numero'], ['data', 'Data'], ['soggetto', 'Fornitore'],
        ['imponibile', 'Imponibile', 'n'], ['iva', 'IVA', 'n'], ['totale', 'Totale', 'n'], ['stato', 'Pagata'], ['scadenza', 'Scadenza'],
        ['arrivata', 'Arrivata'], ['sdi', 'SdI']],
    },
    preventivi: {
      titolo: 'Preventivi', soggetto: 'Cliente', azione: 'Nuovo preventivo', sdi: false, cerca: 'Cerca numero, cliente, oggetto',
      fatto: 'Accettati', daFare: 'In attesa', scadute: 'Scaduti', tuttiSoggetti: 'Tutti i clienti', documento: 'preventivo',
      colonne: [['numero', 'Numero'], ['data', 'Data'], ['soggetto', 'Cliente'], ['oggetto', 'Oggetto'],
        ['imponibile', 'Imponibile', 'n'], ['iva', 'IVA', 'n'], ['totale', 'Totale', 'n'], ['stato', 'Stato'], ['scadenza', 'Validità'],
        ['email', 'Email'], ['occhio', '']],
    },
    // 08/12/2026 (vendite.md §4.3): solo le bozze; il giallo prepara una parcella pro-forma nuova (era "Da fatturare").
    proforma: {
      titolo: 'Parcelle pro-forma', soggetto: 'Cliente', azione: 'Nuova parcella pro-forma', sdi: false, cerca: 'Cerca numero, cliente, importo',
      fatto: 'Incassato', daFare: 'Da incassare', scadute: 'Scadute', tuttiSoggetti: 'Tutti i clienti', documento: 'parcella',
      colonne: [['numero', 'Numero'], ['data', 'Data'], ['soggetto', 'Cliente'],
        ['imponibile', 'Imponibile', 'n'], ['iva', 'IVA', 'n'], ['totale', 'Totale', 'n'], ['stato', 'Stato'], ['scadenza', 'Scadenza'],
        ['email', 'Email'], ['occhio', '']],
    },
  };
  const NOMI_PARTI = ['vendite', 'acquisti', 'preventivi', 'proforma'];

  /** Gli stati quando il server non li manda (le app di prova): [valore, nome]. */
  const STATI = {
    vendite: [['tutte', 'Tutte'], ['da_incassare', 'Da incassare'], ['incassate', 'Incassate'], ['scadute', 'Scadute']],
    acquisti: [['tutte', 'Tutte'], ['da_pagare', 'Da pagare'], ['pagate', 'Pagate'], ['scadute', 'Scadute']],
    preventivi: [['tutti', 'Tutti'], ['bozze', 'Bozze'], ['in_attesa', 'In attesa'], ['accettati', 'Accettati'], ['rifiutati', 'Rifiutati']],
    proforma: [['tutte', 'Tutte'], ['da_mandare', 'Da mandare'], ['mandate', 'Mandate']],
  };

  const MESI = ['Gennaio', 'Febbraio', 'Marzo', 'Aprile', 'Maggio', 'Giugno', 'Luglio', 'Agosto', 'Settembre', 'Ottobre', 'Novembre', 'Dicembre'];

  function colonne(parte) {
    return (PARTI[parte] || PARTI.vendite).colonne.map(c => ({ k: c[0], t: c[1], n: c[2] === 'n' }));
  }

  /**
   * Il colore della pillola dello stato di una riga (come il prototipo): fatto verde, da fare ambra, scaduto e rifiutato
   * rosso, mandato e in attesa blu; stornate, annullate, note e bozze grigie.
   */
  function coloreStato(stato) {
    switch (stato) {
      case 'incassata': case 'pagata': case 'accettato': return 'verde';
      case 'da_incassare': case 'da_pagare': case 'in_parte': case 'da_mandare': return 'ambra';
      case 'scaduta': case 'scaduto': case 'rifiutato': return 'rosso';
      case 'in_attesa': case 'mandata': return 'blu';
      default: return '';
    }
  }

  /** La riga si legge in grigio: annullata o stornata (§3: "anche annullate, in grigio"). */
  function spenta(r) {
    return !!(r && (r.annullata || r.stato === 'stornata' || r.stato === 'annullata'));
  }

  /** La scadenza in rosso: la prima ancora aperta è passata. */
  function scadenzaRossa(r, oggi) {
    if (!r || !r.scadenza) return false;
    if (r.stato === 'scaduta' || r.stato === 'scaduto') return true;
    return !!oggi && r.scadenza < oggi && Number(r.daFare) > 0;
  }

  /** "2026-11-28" -> "28/11/2026". */
  function data(iso) {
    const m = /^(\d{4})-(\d{2})-(\d{2})/.exec(String(iso || ''));
    return m ? m[3] + '/' + m[2] + '/' + m[1] : String(iso || '');
  }

  /** "2026-11-28T09:31:00" o "2026-11-28 09:31" -> "28/11/2026 09:31". */
  function dataOra(iso) {
    const m = /^(\d{4})-(\d{2})-(\d{2})(?:[T ](\d{2}):(\d{2}))?/.exec(String(iso || ''));
    if (!m) return String(iso || '');
    return m[3] + '/' + m[2] + '/' + m[1] + (m[4] ? ' ' + m[4] + ':' + m[5] : '');
  }

  /** La colonna Email: "Inviata 28/11" se dall'app è partita un'email con quel documento. */
  function email(e) {
    if (!e || !e.il) return '';
    const m = /^\d{4}-(\d{2})-(\d{2})/.exec(String(e.il));
    return 'Inviata' + (m ? ' ' + m[2] + '/' + m[1] : '');
  }

  /** Il codice SdI scritto sul pulsante tondo: "RC", "NE EC01"; "—" se non ce n'è. */
  function codiceSdi(s) {
    if (!s || !s.codice) return '—';
    return s.codice + (s.esito ? ' ' + s.esito : '');
  }

  /** Il titolo della finestra: "Notifiche SdI · Parcella 41/2026". */
  function titoloSdi(r) {
    return 'Notifiche SdI · ' + [r && r.tipoNome, r && r.numero].filter(Boolean).join(' ');
  }

  /** Gli eventi della finestra, dal più vecchio: [{codice, colore, testo, quando}]; vuoto = "Nessuna notifica in Wisper". */
  function eventiSdi(s) {
    return ((s && s.eventi) || []).map(e => ({
      codice: e.codice ? e.codice + (e.esito ? ' ' + e.esito : '') : '',
      colore: e.colore || '', testo: e.testo || '', quando: dataOra(e.quando),
    }));
  }

  /** Il riepilogo §3: sei tessere (tre senza barra, tre con la barra e "N% del totale"). */
  function tessere(parte, r, anno) {
    const P = PARTI[parte] || PARTI.vendite;
    const x = r || {};
    const n = v => Number(v) || 0;
    const base = x.base !== undefined ? n(x.base) : n(x.fatto) + n(x.daFare);
    const perc = (v, dato) => dato !== undefined ? n(dato) : (base > 0 ? Math.round(n(v) / base * 10000) / 100 : 0);
    const sc = n(x.nScadute);
    return [
      { classe: '', et: 'Totale' + (anno ? ' ' + anno : ''), num: n(x.totale) },
      { classe: '', et: 'Imponibile', num: n(x.imponibile) },
      { classe: '', et: 'IVA', num: n(x.iva) },
      { classe: 'verde', et: P.fatto, num: n(x.fatto), perc: perc(x.fatto, x.percentuale) },
      { classe: 'ambra', et: P.daFare, num: n(x.daFare), perc: perc(x.daFare, x.percentualeDaFare) },
      { classe: 'rosso', et: P.scadute + (sc ? ' · ' + sc : ''), num: n(x.scadute), perc: perc(x.scadute, x.percentualeScadute) },
    ];
  }

  /** "28,8% del totale" (una cifra dopo la virgola, come il prototipo). */
  function percTesto(p) {
    const v = Math.round((Number(p) || 0) * 10) / 10;
    return String(v).replace('.', ',') + '% del totale';
  }

  /** "33 documenti" sopra l'elenco. */
  function contati(n) {
    return n === 1 ? '1 documento' : (n || 0) + ' documenti';
  }

  /** La frase quando l'elenco è vuoto. */
  function vuoto(parte, filtrato) {
    if (filtrato) return 'Nessun documento con questi filtri';
    return { vendite: 'Nessuna fattura emessa in quest\'anno', acquisti: 'Nessuna fattura ricevuta in quest\'anno',
      preventivi: 'Nessun preventivo in quest\'anno', proforma: 'Nessuna parcella pro-forma in quest\'anno' }[parte] || 'Nessun documento';
  }

  /** La legenda dei codici SdI (§4.3), testi del prototipo. [codice, colore, nome, spiegazione]. */
  const LEGENDA = [
    { gruppo: 'Privati (B2B e B2C)', voci: [
      ['RC', 'verde', 'Consegnata', 'la fattura è arrivata al cliente.'],
      ['MC', 'verde', 'Mancata consegna', 'non recapitata, ma emessa: il cliente la trova nella sua area riservata.'],
      ['NS', 'rosso', 'Scartata', 'lo SDI l\'ha rifiutata: va corretta e mandata di nuovo.'],
    ] },
    { gruppo: 'Pubblica amministrazione', voci: [
      ['RC', 'giallo', 'Consegnata', 'arrivata all\'ufficio, che deve ancora rispondere.'],
      ['NS', 'rosso', 'Scartata', 'lo SDI l\'ha rifiutata.'],
      ['NE EC01', 'verde', 'Accettata', 'l\'ufficio l\'ha accettata.'],
      ['NE EC02', 'rosso', 'Rifiutata', 'l\'ufficio l\'ha rifiutata: serve una nota di credito.'],
      ['SE', 'rosso', 'Esito scartato', 'la risposta dell\'ufficio non era valida.'],
      ['DT', 'giallo', 'Decorrenza termini', '15 giorni senza risposta dell\'ufficio: la fattura resta valida.'],
      ['AT', 'verde', 'Trasmessa, non recapitabile', 'lo SDI non ha potuto consegnarla all\'ufficio, ma vale come trasmessa.'],
    ] },
    { gruppo: 'Acquisti', voci: [
      ['RIC', 'verde', 'Ricevuta', 'la fattura del fornitore è arrivata dallo SDI.'],
    ] },
  ];

  /** I filtri da mandare al server (vuoti tolti). */
  function filtri(f) {
    const x = f || {};
    const out = {};
    ['anno', 'stato', 'testo', 'idSoggetto', 'mese'].forEach(k => {
      const v = x[k] === undefined || x[k] === null ? '' : String(x[k]).trim();
      if (v !== '' && v !== 'tutte' && v !== 'tutti') out[k] = v;
    });
    return out;
  }

  /** L'indirizzo dell'azione `invoice` coi filtri. */
  function indirizzo(parte, f) {
    const q = Object.assign({ parte }, filtri(f));
    return 'invoice?' + Object.keys(q).map(k => k + '=' + encodeURIComponent(q[k])).join('&');
  }

  /** I soggetti dell'elenco per il filtro (dal più frequente non serve: in ordine di nome). */
  function soggetti(righe) {
    const visti = new Map();
    (righe || []).forEach(r => { if (r.idSoggetto !== null && r.idSoggetto !== undefined && r.idSoggetto !== '' && !visti.has(String(r.idSoggetto))) visti.set(String(r.idSoggetto), r.soggetto || String(r.idSoggetto)); });
    return Array.from(visti, ([id, nome]) => ({ id, nome })).sort((a, b) => a.nome.localeCompare(b.nome, 'it'));
  }

  // ------------------------------------------------------------------ Impostazioni (§6)

  const SERVER_NOTI = [
    { nome: 'Aruba', server: 'imaps.pec.aruba.it', porta: 993 },
    { nome: 'Legalmail', server: 'mbox.cert.legalmail.it', porta: 993 },
  ];

  /** Il nome della scelta del server: "Aruba (imaps.pec.aruba.it)". */
  function nomeServer(s) {
    return s.nome + ' (' + s.server + ')';
  }

  /** Il fornitore della PEC dai dati salvati: Aruba, Legalmail, Altro ('' = niente ancora: Aruba). */
  function fornitore(pec, noti) {
    const p = pec || {};
    if (p.fornitore) return p.fornitore;
    if (!p.server) return 'Aruba';
    return (noti || SERVER_NOTI).some(s => s.server === p.server) ? (noti || SERVER_NOTI).find(s => s.server === p.server).nome : 'Altro';
  }

  /** Quello che si manda a salvaPec / provaPec dal modulo. La password solo se è stata scritta. */
  function datiPec(m) {
    const x = m || {};
    const out = { acceso: !!x.acceso, fornitore: x.fornitore || 'Aruba', indirizzo: String(x.indirizzo || '').trim() };
    if (out.fornitore === 'Altro') {
      out.server = String(x.server || '').trim();
      out.porta = String(x.porta || '').trim() || '993';
    }
    if (x.password) out.password = String(x.password);
    return out;
  }

  /** Gli errori del modulo prima di mandarlo (il server controlla lo stesso): [{campo, frase}]. */
  function erroriPec(m, passwordSalvata) {
    const x = datiPec(m);
    const out = [];
    if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(x.indirizzo)) out.push({ campo: 'indirizzo', frase: 'Scrivi l\'indirizzo PEC per intero, come studio@pec.it' });
    if (x.fornitore === 'Altro') {
      if (!/^[a-z0-9.-]+$/i.test(x.server || '')) out.push({ campo: 'server', frase: 'Scrivi il nome del server della PEC' });
      const p = Number(x.porta);
      if (!(Number.isInteger(p) && p > 0 && p < 65536)) out.push({ campo: 'porta', frase: 'La porta è un numero, di solito 993' });
    }
    if (x.acceso && !x.password && !passwordSalvata) out.push({ campo: 'password', frase: 'Scrivi la password della PEC' });
    return out;
  }

  /** "oggi 10:42", "ieri 10:42", "28/11 10:42". */
  function quandoBreve(iso, oggi) {
    const m = /^(\d{4})-(\d{2})-(\d{2})(?:[T ](\d{2}):(\d{2}))?/.exec(String(iso || ''));
    if (!m) return '';
    const g = m[1] + '-' + m[2] + '-' + m[3];
    const ora = m[4] ? ' ' + m[4] + ':' + m[5] : '';
    if (oggi && g === oggi) return 'oggi' + ora;
    if (oggi) {
      const d = new Date(oggi + 'T12:00:00');
      d.setDate(d.getDate() - 1);
      const ieri = d.getFullYear() + '-' + String(d.getMonth() + 1).padStart(2, '0') + '-' + String(d.getDate()).padStart(2, '0');
      if (g === ieri) return 'ieri' + ora;
    }
    return m[3] + '/' + m[2] + ora;
  }

  /**
   * Lo stato della PEC in una riga (§6): {classe: 'ok' | 'errore' | 'spenta', testo}.
   * "Ultimo controllo oggi 10:42 · 2 fatture nuove", o l'errore.
   */
  function statoPec(pec, oggi) {
    const p = pec || {};
    if (!p.acceso) {
      if (!p.indirizzo) return { classe: 'spenta', testo: 'Non collegata' };
      return { classe: 'spenta', testo: 'Spenta' + (p.passwordSalvata ? '' : ' · manca la password') };
    }
    if (p.esito === 'errore') {
      const fermo = p.fermoFinoA ? quandoBreve(p.fermoFinoA, oggi) : '';
      return { classe: 'errore', testo: 'Non si legge: ' + (p.errore || 'errore sconosciuto') + (fermo ? ' · riprovo ' + fermo : '') };
    }
    if (!p.ultimoGiro) return { classe: 'ok', testo: 'Accesa · ancora nessun controllo' };
    const n = Number(p.nuove) || 0;
    return { classe: 'ok', testo: 'Ultimo controllo ' + quandoBreve(p.ultimoGiro, oggi) + ' · ' + (n === 0 ? 'nessuna fattura nuova' : n === 1 ? '1 fattura nuova' : n + ' fatture nuove') };
  }

  /** Le attività ATECO pulite per salvaAttivitaAteco (le righe vuote tolte). */
  function attivitaPulite(lista) {
    return (lista || []).map(a => ({ codice: String(a.codice || '').trim(), descrizione: String(a.descrizione || '').trim() }))
      .filter(a => a.codice || a.descrizione);
  }

  /** Gli errori delle attività (come il server): [{indice, frase}]. */
  function erroriAttivita(lista) {
    const out = [];
    const viste = new Set();
    attivitaPulite(lista).forEach((a, i) => {
      if (!/^\d{2}(\.\d{1,2}){0,2}$/.test(a.codice)) out.push({ indice: i, frase: 'Attività ' + (i + 1) + ': il codice ATECO si scrive così: 71.12.10' });
      else if (viste.has(a.codice)) out.push({ indice: i, frase: 'Attività ' + (i + 1) + ': il codice ' + a.codice + ' c\'è già' });
      viste.add(a.codice);
    });
    return out;
  }

  const RegoleInvoice = {
    PARTI, NOMI_PARTI, STATI, MESI, LEGENDA, SERVER_NOTI,
    colonne, coloreStato, spenta, scadenzaRossa, data, dataOra, email, codiceSdi, titoloSdi, eventiSdi,
    tessere, percTesto, contati, vuoto, filtri, indirizzo, soggetti,
    nomeServer, fornitore, datiPec, erroriPec, quandoBreve, statoPec, attivitaPulite, erroriAttivita,
  };

  if (typeof module !== 'undefined' && module.exports) module.exports = RegoleInvoice;
  else radice.WisperRegoleInvoice = RegoleInvoice;
})(typeof window !== 'undefined' ? window : globalThis);
