/*
 * Wisper Ufficio: le righe del lavoro del rapportino (1.8.0, docs/gestionale/invoice.md §1).
 *
 * Andrea, con la foto delle "Righe dettaglio" di FlexInvoice: dopo cliente, commessa, progetto e il Lavoro svolto, le
 * righe "basate sui Servizi e Prodotti già esistenti"; nelle righe va "Tutto ciò che ha un prezzo": le ore, i km e le
 * indennità. Codice, Prodotto o servizio, Q.tà, Um, Unitario, Sconto %, Tot. IE, Aliquota %, Tot. IC, Attività.
 *
 * Le regole sono quelle del server (server/src/righe.js) e del telefono (rapportino/Righe.kt): i casi condivisi stanno in
 * server/prove/casi-righe.json e li ritrova pc/prove/righe.test.js al centesimo. Il server rifà comunque i conti quando
 * il lavoro si salva: qui servono a vederli mentre si scrive.
 *
 * In più gli aiuti dell'editor (niente disegno): leggere e scrivere i numeri all'italiana, la riga da un servizio, le
 * righe di un lavoro di prima, quelle da proporre per un cliente, quelle da mandare al server.
 */
(function (radice, fabbrica) {
  'use strict';
  if (typeof module === 'object' && module.exports) module.exports = fabbrica();
  else radice.WisperRegoleRighe = fabbrica();
}(typeof self !== 'undefined' ? self : this, function () {
  'use strict';

  /** Le unità di Prodotti e servizi (come regole-servizi.js) e le aliquote della tendina. */
  const UNITA = ['Nr', 'Ore', 'Pz', 'Km', 'Giorni', 'A corpo'];
  const ALIQUOTE = [22, 10, 5, 4, 0];
  const GENERI = ['ore', 'extra', 'viaggio', 'km', 'altro'];
  const DELLE_ORE = ['ore', 'extra', 'viaggio'];

  const vuoto = v => v === undefined || v === null || v === '';
  const testo = v => (v === undefined || v === null ? '' : String(v)).trim();
  /** Come numero() del server: vuoto = 0, "6,5" = 6.5. */
  function numero(v) {
    if (v === null || v === undefined || v === '') return 0;
    if (typeof v === 'number') return isNaN(v) ? 0 : v;
    const n = parseFloat(String(v).replace(',', '.'));
    return isNaN(n) ? 0 : n;
  }
  const centesimi = n => Math.round(n * 100) / 100;
  const quattro = n => Math.round(numero(n) * 10000) / 10000;

  /** Maiuscolo, senza accenti, solo lettere e cifre (come piatto() del server). */
  function piatto(s) {
    return testo(s).normalize('NFD').replace(/[̀-ͯ]/g, '').toUpperCase().replace(/[^A-Z0-9]+/g, ' ').trim();
  }

  const NOME_KM = /CHILOMETR|KILOMETR|\bKM\b/;

  /**
   * Il genere di una riga (§1.2): unità Ore -> extra (nome con "extra" o "straordinar"), viaggio (nome con "viaggio") o
   * ore; unità Km, o Nr / Pz / niente con un nome da km -> km; il resto -> altro.
   */
  function genereRiga(r) {
    const u = piatto(r && r.unita);
    const nome = piatto(r && r.nome);
    if (u === 'ORE' || u === 'ORA' || u === 'H') {
      if (/\bEXTRA\b|STRAORDINAR/.test(nome)) return 'extra';
      if (/VIAGGIO/.test(nome)) return 'viaggio';
      return 'ore';
    }
    if (u === 'KM') return 'km';
    if ((u === 'NR' || u === 'N' || u === 'NUM' || u === 'PZ' || !u) && NOME_KM.test(nome)) return 'km';
    return 'altro';
  }

  /** Tot. IE: quantità x prezzo meno lo sconto, al centesimo. */
  function importoRiga(r) {
    return centesimi(numero(r.quantita) * numero(r.prezzo) * (1 - numero(r.sconto) / 100));
  }

  /** Tot. IC: il Tot. IE con l'IVA della riga, al centesimo. */
  function conIvaRiga(r) {
    return centesimi(importoRiga(r) * (1 + numero(r.aliquota) / 100));
  }

  /** Una riga intera coi conti, come la scrive il server. */
  function completa(r) {
    const o = {
      id: testo(r.id), idServizio: vuoto(r.idServizio) ? null : Number(r.idServizio), codice: testo(r.codice), nome: testo(r.nome),
      quantita: quattro(r.quantita), unita: testo(r.unita), prezzo: quattro(r.prezzo), sconto: quattro(r.sconto),
      aliquota: vuoto(r.aliquota) ? 22 : quattro(r.aliquota), attivita: testo(r.attivita),
    };
    o.genere = genereRiga(o);
    o.importo = importoRiga(o);
    o.conIva = conIvaRiga(o);
    return o;
  }

  /** Le colonne di sempre del lavoro dalle righe (§1.3). tariffaPrima: quella che il lavoro aveva (resta senza ore). */
  function colonne(righe, tariffaPrima) {
    const l = (righe || []).map(completa);
    const somma = (gen, campo) => l.filter(r => gen.indexOf(r.genere) >= 0).reduce((t, r) => t + numero(r[campo]), 0);
    const ore = gen => Math.round(somma([gen], 'quantita') * 100) / 100;
    const primaDi = gen => l.find(r => r.genere === gen);
    const oreRiga = primaDi('ore') || primaDi('extra') || primaDi('viaggio');
    const o = {
      oreLavoro: ore('ore'), oreExtra: ore('extra'), oreViaggio: ore('viaggio'), km: ore('km'),
      compensoOre: centesimi(somma(DELLE_ORE, 'importo')), rimborsoKm: centesimi(somma(['km'], 'importo')),
      importoAltre: centesimi(somma(['altro'], 'importo')),
      tariffa: oreRiga ? numero(oreRiga.prezzo) : (tariffaPrima === undefined || tariffaPrima === null ? 0 : numero(tariffaPrima)),
      euroKm: primaDi('km') ? numero(primaDi('km').prezzo) : null,
    };
    o.oreTotali = Math.round((o.oreLavoro + o.oreExtra + o.oreViaggio) * 100) / 100;
    o.totaleRighe = centesimi(o.compensoOre + o.rimborsoKm + o.importoAltre);
    o.totaleConIva = centesimi(l.reduce((t, r) => t + r.conIva, 0));
    return o;
  }

  /**
   * I prezzi imposti dalle regole del cliente (§1.4), solo per i clienti a tariffa fissa (Elettrodinamica): le ore alla
   * tariffa, le extra con la maggiorazione, il viaggio a zero se non si paga, i km a zero se non si rimborsano. null = libero.
   */
  function prezzoImposto(genere, regole) {
    if (!regole || regole.tariffaFissa === null || regole.tariffaFissa === undefined) return null;
    const t = numero(regole.tariffaFissa);
    if (genere === 'ore') return t;
    if (genere === 'extra') return quattro(t * (1 + numero(regole.maggExtra) / 100));
    if (genere === 'viaggio') return regole.pagaViaggio ? t : 0;
    if (genere === 'km') return regole.kmRimborsati ? numero(regole.euroKm) : 0;
    return null;
  }

  // ------------------------------------------------------------------ i numeri dei campi

  /**
   * Un numero scritto all'italiana: null se vuoto, NaN se non è un numero. "1,5" e "1.5" = 1,5; "1.840" e "1.840,50" con
   * il punto delle migliaia (dalla 1.7.0: un numero riscritto col punto delle migliaia non deve diventare 1,84); "0.432"
   * resta 0,432 (uno zero davanti non è un migliaio).
   */
  function leggiNumero(t) {
    const s0 = String(t === null || t === undefined ? '' : t).replace(/[\s€%]/g, '');
    if (!s0) return null;
    if (!/^-?[\d.,]+$/.test(s0)) return NaN;
    let s = s0;
    if (s.indexOf(',') >= 0) s = s.replace(/\./g, '').replace(',', '.');
    else if (/^-?[1-9]\d{0,2}(\.\d{3})+$/.test(s)) s = s.replace(/\./g, '');
    if (!/^-?\d+(\.\d+)?$/.test(s)) return NaN;
    return Number(s);
  }

  /** Un numero da rimettere in un campo: con la virgola, fino a quattro decimali, senza il punto delle migliaia. */
  function scriviNumero(n) {
    if (n === null || n === undefined || n === '' || typeof n === 'number' && !isFinite(n)) return '';
    const x = Number(n);
    if (!isFinite(x)) return String(n);
    return String(Math.round(x * 10000) / 10000).replace('.', ',');
  }

  /** L'unità di una riga presa da un servizio: Ore, Km, quelle di Prodotti e servizi, o quella scritta. */
  function unitaServizio(s) {
    const u = piatto(s && s.unita);
    if (u === 'ORE' || u === 'ORA' || u === 'H') return 'Ore';
    if (u === 'KM') return 'Km';
    const scritta = testo(s && s.unita);
    if (scritta) return UNITA.find(x => piatto(x) === piatto(scritta)) || scritta;
    if (s && s.modo === 'ore') return 'Ore';
    if (s && s.modo === 'corpo') return 'A corpo';
    return 'Nr';
  }

  /** Il prossimo id libero ("r4" dopo r1, r2, r3). */
  function nuovoId(righe) {
    let n = 0;
    (righe || []).forEach(r => { const m = /^r(\d+)$/.exec(testo(r && r.id)); if (m) n = Math.max(n, Number(m[1])); });
    return 'r' + (n + 1);
  }

  /** Una riga vuota (Nuova riga): Nr, IVA 22, l'attività di base. */
  function rigaVuota(righe, attivita) {
    return { id: nuovoId(righe), idServizio: null, codice: '', nome: '', quantita: null, unita: 'Nr', prezzo: null, sconto: 0, aliquota: 22, attivita: testo(attivita) };
  }

  /** Una riga ancora da scrivere: niente codice, niente nome, niente quantità. */
  function eVuota(r) {
    return !testo(r && r.codice) && !testo(r && r.nome) && (!r || r.quantita === null || r.quantita === undefined || r.quantita === '');
  }

  /**
   * 03/12/2026 (Andrea: "ci devono già essere tre righe pronte"): l'editor mostra sempre almeno tre righe, con quelle
   * vuote in fondo. Le vuote non si salvano (perSalvare tiene solo quelle con la quantità) e non danno errori.
   */
  const RIGHE_PRONTE = 3;
  function conRighePronte(righe, attivita) {
    const l = (righe || []).slice();
    while (l.length < RIGHE_PRONTE) l.push(rigaVuota(l, attivita));
    return l;
  }

  /**
   * 03/12/2026 (Andrea: "il tasto Inserisci Articolo non deve esistere"): il servizio di una riga si sceglie dalla riga.
   * Un codice scritto nella riga uguale a quello di un servizio attivo (senza badare a maiuscole e spazi) è quel servizio.
   */
  function servizioDalCodice(servizi, codice) {
    const piano = c => testo(c).replace(/\s+/g, '').toUpperCase();
    const c = piano(codice);
    if (!c) return null;
    return (servizi || []).find(s => s && s.attivo !== false && s.attivo !== 0 && piano(s.codice) === c) || null;
  }

  /** La riga presa da un servizio di Prodotti e servizi (la lente, o il codice scritto): quantità e sconto restano. */
  function daServizio(s, base) {
    const b = base || {};
    return Object.assign({}, b, {
      idServizio: s.id === undefined || s.id === null ? null : Number(s.id), codice: testo(s.codice), nome: testo(s.nome || s.descrizione),
      unita: unitaServizio(s), prezzo: s.prezzo === undefined || s.prezzo === null || s.prezzo === '' ? null : numero(s.prezzo),
      aliquota: s.aliquotaIva === undefined || s.aliquotaIva === null || s.aliquotaIva === '' ? 22 : numero(s.aliquotaIva),
    });
  }

  /**
   * Le righe di un lavoro che non le ha (dati di esempio, server di prima della 1.8.0): dalle sue colonne, come fa il
   * server per le app di prima (daCampi): ore di lavoro, di viaggio ed extra, i km, le indennità come righe "altro".
   */
  function daColonne(l) {
    const x = l || {};
    const t = numero(x.tariffa);
    const out = [];
    const metti = (nome, unita, q, prezzo) => {
      if (!(numero(q) > 0)) return;
      out.push({ id: 'r' + (out.length + 1), idServizio: null, codice: '', nome, quantita: numero(q), unita, prezzo: quattro(prezzo), sconto: 0, aliquota: 22, attivita: '' });
    };
    metti('Ore di lavoro', 'Ore', x.oreLavoro, t);
    metti('Ore di viaggio', 'Ore', x.oreViaggio, x.pagaViaggio ? t : 0);
    metti('Ore extra', 'Ore', x.oreExtra, t * (1 + numero(x.maggExtra) / 100));
    metti('Rimborso chilometrico', 'Km', x.km, x.kmRimborsati === false ? 0 : numero(x.euroKm));
    (Array.isArray(x.indennita) ? x.indennita : []).forEach(i => {
      const q = vuoto(i.quantita) ? 1 : numero(i.quantita);
      if (!(q > 0)) return;
      out.push({ id: 'r' + (out.length + 1), idServizio: vuoto(i.idServizio) ? null : Number(i.idServizio), codice: testo(i.codice), nome: testo(i.descrizione || i.nome),
        quantita: q, unita: testo(i.unita) || 'Nr', prezzo: numero(i.prezzo), sconto: 0, aliquota: vuoto(i.aliquotaIva) ? 22 : numero(i.aliquotaIva), attivita: '' });
    });
    return out;
  }

  /** Le righe con cui si apre un lavoro già scritto: le sue, o quelle fatte dalle colonne. */
  function righeDelLavoro(l) {
    if (l && Array.isArray(l.righe) && l.righe.length) {
      return l.righe.map(r => ({
        id: testo(r.id), idServizio: vuoto(r.idServizio) ? null : Number(r.idServizio), codice: testo(r.codice), nome: testo(r.nome),
        quantita: vuoto(r.quantita) ? null : numero(r.quantita), unita: testo(r.unita) || 'Nr',
        prezzo: vuoto(r.prezzo) ? null : numero(r.prezzo), sconto: vuoto(r.sconto) ? 0 : numero(r.sconto),
        aliquota: vuoto(r.aliquota) ? 22 : numero(r.aliquota), attivita: testo(r.attivita),
      }));
    }
    return daColonne(l);
  }

  /**
   * Le righe da proporre per il cliente di un lavoro nuovo (§1.5), con la quantità vuota: le righeSolite che il server
   * mette su ogni cliente; senza (dati di esempio, cliente nuovo) una riga di ore alla tariffa e, se i km si rimborsano,
   * una di km all'euro al km.
   */
  function proposte(cliente, regole, tariffa, attivita) {
    const solite = cliente && Array.isArray(cliente.righeSolite) ? cliente.righeSolite : null;
    const base = testo(attivita);
    let out;
    if (solite && solite.length) {
      out = solite.map(r => ({
        idServizio: vuoto(r.idServizio) ? null : Number(r.idServizio), codice: testo(r.codice), nome: testo(r.nome), quantita: null,
        unita: testo(r.unita) || 'Nr', prezzo: vuoto(r.prezzo) ? null : numero(r.prezzo), sconto: vuoto(r.sconto) ? 0 : numero(r.sconto),
        aliquota: vuoto(r.aliquota) ? 22 : numero(r.aliquota), attivita: r.attivita === undefined ? base : testo(r.attivita),
      }));
    } else {
      const g = regole || {};
      out = [{ idServizio: null, codice: '', nome: 'Ore di lavoro', quantita: null, unita: 'Ore', prezzo: vuoto(tariffa) ? null : numero(tariffa), sconto: 0, aliquota: 22, attivita: base }];
      if (g.kmRimborsati !== false) out.push({ idServizio: null, codice: '', nome: 'Rimborso chilometrico', quantita: null, unita: 'Km', prezzo: numero(g.euroKm), sconto: 0, aliquota: 22, attivita: base });
    }
    return out.map((r, i) => Object.assign({ id: 'r' + (i + 1) }, r));
  }

  /** La prima riga dei km (dove va la proposta dei km), o null. */
  function rigaKm(righe) {
    return (righe || []).find(r => genereRiga(r) === 'km') || null;
  }

  /** Una riga conta (si salva, entra nei totali) se ha una quantità sopra zero. */
  const conta = r => !!r && typeof r.quantita === 'number' && isFinite(r.quantita) && r.quantita > 0;

  /**
   * Gli errori delle righe, riga per riga: [{ indice, campo, frase }]. Le righe senza quantità non si guardano (non si
   * salvano). soldi: chi scrive vede i prezzi (senza, prezzo e sconto li decide il server).
   */
  function errori(righe, soldi) {
    const out = [];
    (righe || []).forEach((r, i) => {
      const err = (campo, frase) => out.push({ indice: i, campo, frase });
      if (typeof r.quantita === 'number' && isNaN(r.quantita)) { err('quantita', 'Quantità: non è un numero'); return; }
      if (typeof r.quantita === 'number' && r.quantita < 0) { err('quantita', 'La quantità non può essere negativa'); return; }
      if (!conta(r)) return;
      if (!testo(r.nome) && !testo(r.codice)) err('nome', 'Scrivi il prodotto o servizio');
      if (soldi) {
        if (r.prezzo === null || r.prezzo === undefined || r.prezzo === '') err('prezzo', 'Scrivi il prezzo');
        else if (typeof r.prezzo === 'number' && isNaN(r.prezzo)) err('prezzo', 'Prezzo: non è un numero');
        else if (numero(r.prezzo) < 0) err('prezzo', 'Il prezzo non può essere negativo');
        if (typeof r.sconto === 'number' && isNaN(r.sconto)) err('sconto', 'Sconto: non è un numero');
        else if (numero(r.sconto) < 0 || numero(r.sconto) > 100) err('sconto', 'Lo sconto va da 0 a 100');
      }
      if (typeof r.aliquota === 'number' && (isNaN(r.aliquota) || r.aliquota < 0 || r.aliquota > 100)) err('aliquota', 'L\'aliquota va da 0 a 100');
    });
    return out;
  }

  /**
   * Le righe come le vuole salvaRapportino (§7): solo quelle con la quantità; senza i soldi niente prezzo né sconto (il
   * server tiene quelli che la riga aveva, per id).
   */
  function perSalvare(righe, soldi) {
    return (righe || []).filter(conta).map(r => {
      const o = { id: testo(r.id), idServizio: vuoto(r.idServizio) ? null : Number(r.idServizio), codice: testo(r.codice), nome: testo(r.nome),
        quantita: quattro(r.quantita), unita: testo(r.unita) || 'Nr', aliquota: vuoto(r.aliquota) ? 22 : quattro(r.aliquota), attivita: testo(r.attivita) };
      if (soldi) { o.prezzo = vuoto(r.prezzo) ? null : quattro(r.prezzo); o.sconto = vuoto(r.sconto) ? 0 : quattro(r.sconto); }
      return o;
    });
  }

  /** I conti delle righe che contano (Tot. IE e Tot. IC del lavoro, e le colonne di sempre). */
  function conti(righe, tariffaPrima) {
    return colonne((righe || []).filter(conta).map(r => Object.assign({}, r, {
      prezzo: typeof r.prezzo === 'number' && isNaN(r.prezzo) ? 0 : r.prezzo, sconto: typeof r.sconto === 'number' && isNaN(r.sconto) ? 0 : r.sconto,
    })), tariffaPrima);
  }

  /** Sposta una riga (la maniglia): da -> a, in un elenco nuovo. */
  function sposta(righe, da, a) {
    const l = (righe || []).slice();
    if (da < 0 || da >= l.length || a < 0 || a >= l.length || da === a) return l;
    const [x] = l.splice(da, 1);
    l.splice(a, 0, x);
    return l;
  }

  /** "2 Ore × 45,00 €": la riga in breve (il conto a destra, la finestra della riga). */
  function inBreve(r, euro, numeroFmt, soldi) {
    const q = numeroFmt(numero(r.quantita)) + (testo(r.unita) ? ' ' + testo(r.unita) : '');
    if (!soldi) return q;
    return q + ' × ' + euro(numero(r.prezzo)) + (numero(r.sconto) ? ' − ' + numeroFmt(numero(r.sconto)) + '%' : '');
  }

  /** Le attività ATECO dello studio dall'impostazione ATTIVITA_ATECO (elenco o JSON): [{ codice, descrizione }]. */
  function attivitaDa(v) {
    let l = v;
    if (typeof v === 'string') { try { l = JSON.parse(v || '[]'); } catch (e) { l = []; } }
    return Array.isArray(l) ? l.filter(x => x && testo(x.codice)).map(x => ({ codice: testo(x.codice), descrizione: testo(x.descrizione) })) : [];
  }

  return {
    UNITA, ALIQUOTE, GENERI, DELLE_ORE, piatto, genereRiga, importoRiga, conIvaRiga, completa, colonne, prezzoImposto,
    leggiNumero, scriviNumero, unitaServizio, nuovoId, rigaVuota, eVuota, RIGHE_PRONTE, conRighePronte, servizioDalCodice,
    daServizio, daColonne, righeDelLavoro, proposte, rigaKm,
    conta, errori, perSalvare, conti, sposta, inBreve, attivitaDa,
  };
}));
