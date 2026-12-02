/*
 * Le righe del lavoro del rapportino (02/12/2026, docs/gestionale/invoice.md §1).
 *
 * Andrea, con la foto delle "Righe dettaglio" di FlexInvoice: dopo cliente, commessa, progetto e il Lavoro svolto, le
 * righe "basate sui Servizi e Prodotti gia' esistenti"; alla domanda su cosa ci va: "Tutto cio' che ha un prezzo". Le
 * ore, i km e le indennita' sono righe: Codice, Prodotto o servizio, Q.ta', Um, Unitario, Sconto %, Tot. IE,
 * Aliquota %, Tot. IC, Attivita'.
 *
 * Le colonne di sempre del lavoro (ore_lavoro, km, compenso_ore, rimborso_km, totale...) si rifanno dalle righe, cosi'
 * chi le legge (Dashboard, commesse, costi, PDF, app di prima) non cambia. Il genere di una riga (ore, extra, viaggio,
 * km, altro) dice in quale colonna va.
 *
 * Le regole qui le rifanno uguali pc/ui/regole-righe.js e rapportino/Righe.kt: casi condivisi in prove/casi-righe.json.
 */
'use strict';

const { Rifiuto, testo, numero, numeroONull, centesimi } = require('./utili');
const Servizi = require('./servizi');

const GENERI = ['ore', 'extra', 'viaggio', 'km', 'altro'];
const DELLE_ORE = ['ore', 'extra', 'viaggio'];
const vuoto = v => v === undefined || v === null || v === '';

/** Maiuscolo, senza accenti, solo lettere e cifre (come in servizi.js). */
function piatto(s) {
  return testo(s).normalize('NFD').replace(/[̀-ͯ]/g, '').toUpperCase().replace(/[^A-Z0-9]+/g, ' ').trim();
}

const NOME_KM = /CHILOMETR|KILOMETR|\bKM\b/;

/**
 * Il genere di una riga (§1.2): unita' Ore -> extra (nome con "extra" o "straordinar"), viaggio (nome con "viaggio") o
 * ore; unita' Km, o Nr / Pz / niente con un nome da km -> km; il resto -> altro.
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

/** Tot. IE: quantita' x prezzo meno lo sconto, al centesimo. */
function importoRiga(r) {
  return centesimi(numero(r.quantita) * numero(r.prezzo) * (1 - numero(r.sconto) / 100));
}

/** Tot. IC: il Tot. IE con l'IVA della riga, al centesimo. */
function conIvaRiga(r) {
  return centesimi(importoRiga(r) * (1 + numero(r.aliquota) / 100));
}

const quattro = n => Math.round(numero(n) * 10000) / 10000;

/** Le righe salvate nel lavoro (la colonna JSON), [] se vuota o rotta. */
function righeDi(riga) {
  const s = testo(riga && riga.righe);
  if (!s) return [];
  try {
    const l = JSON.parse(s);
    return Array.isArray(l) ? l.filter(x => x && typeof x === 'object') : [];
  } catch (e) {
    return [];
  }
}

/** Una riga intera, coi conti (per il database e per le risposte). */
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

/** Le righe per la colonna JSON (senza vuoti). */
function righePerDb(lista) {
  return lista && lista.length ? JSON.stringify(lista.map(completa)) : '';
}

/**
 * Le colonne di sempre dalle righe (§1.3). tariffaPrima: quella che il lavoro aveva (resta se non ci sono ore).
 */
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
 * Le righe "altro" nella forma delle indennita' della 1.4.0 (per le app di prima), coi campi nell'ordine di
 * Servizi.pulisciIndennita: un'app di prima che le rimanda uguali non cambia il lavoro.
 */
function comeIndennita(righe) {
  return (righe || []).map(completa).filter(r => r.genere === 'altro').map(r => {
    const x = {
      idServizio: r.idServizio, codice: r.codice, descrizione: r.nome, quantita: r.quantita, unita: r.unita,
      prezzo: r.sconto ? quattro(r.prezzo * (1 - r.sconto / 100)) : r.prezzo, aliquotaIva: r.aliquota, tipo: 'servizio',
      prezzoAcquisto: null, aliquotaAcquisto: 22, fornitore: '', tag: [], note: '', immagine: '',
    };
    x.importo = Servizi.importoDi(x);
    return x;
  });
}

/** I prezzi imposti a una riga dalle regole del cliente (§1.4): solo per i clienti a tariffa fissa. */
function prezzoImposto(genere, regole) {
  if (!regole || regole.tariffaFissa === null || regole.tariffaFissa === undefined) return null;
  const t = numero(regole.tariffaFissa);
  if (genere === 'ore') return t;
  if (genere === 'extra') return quattro(t * (1 + numero(regole.maggExtra) / 100));
  if (genere === 'viaggio') return regole.pagaViaggio ? t : 0;
  if (genere === 'km') return regole.kmRimborsati ? numero(regole.euroKm) : 0;
  return null;
}

/** Il prezzo proposto per una riga nuova di chi non vede i prezzi (§1.4). */
function prezzoProposto(genere, s, o) {
  const t = o.tariffa;
  if (genere === 'ore') return t;
  if (genere === 'extra') return t === null || t === undefined ? null : quattro(numero(t) * (1 + numero(o.regole && o.regole.maggExtra) / 100));
  if (genere === 'viaggio') return o.regole && o.regole.pagaViaggio ? t : 0;
  if (genere === 'km') return o.regole && o.regole.kmRimborsati !== false ? numero(o.regole && o.regole.euroKm) : 0;
  return s ? numeroONull(s.prezzo) : 0;
}

/**
 * Le righe pulite di un lavoro che si salva (§1.1, §1.4).
 * @param lista  quelle che arrivano
 * @param o.vecchie   quelle che il lavoro aveva
 * @param o.servizio  id -> riga del listino (o null)
 * @param o.vedeCosti chi salva vede i prezzi
 * @param o.regole    {tariffaFissa, pagaViaggio, kmRimborsati, euroKm, maggExtra}
 * @param o.tariffa   la tariffa proposta (per le ore nuove di chi non vede i prezzi)
 * @param o.attivita  il codice ATECO di base
 * @param o.nomeCliente per il messaggio "Manca la tariffa oraria per ..."
 */
function pulisci(lista, o) {
  if (!Array.isArray(lista)) throw new Rifiuto('Righe: serve un elenco');
  const vecchie = (o.vecchie || []).map(completa);
  const usati = new Set();
  const out = [];
  lista.forEach((x0, i) => {
    const x = x0 && typeof x0 === 'object' ? x0 : {};
    const n = 'Riga ' + (i + 1) + ': ';
    if (vuoto(x.quantita) || numero(x.quantita) === 0) return;
    const quantita = numero(x.quantita);
    if (!(quantita > 0)) throw new Rifiuto(n + 'la quantità non può essere negativa');
    const idServizio = vuoto(x.idServizio) ? null : Number(x.idServizio);
    const s = idServizio ? o.servizio(idServizio) : null;
    if (idServizio && !s) throw new Rifiuto(n + 'il servizio ' + idServizio + ' non c\'è');
    const codice = x.codice === undefined && s ? testo(s.codice) : testo(x.codice);
    const nome = testo(x.nome) || (s ? testo(s.nome) : '');
    if (!nome && !codice) throw new Rifiuto(n + 'scrivi il prodotto o servizio');
    const unita = testo(x.unita) || (s ? Servizi.unitaPerRiga(s) : 'Nr');
    let id = testo(x.id);
    if (!id || usati.has(id)) {
      let k = out.length + 1;
      while (usati.has('r' + k) || lista.some(y => y && testo(y.id) === 'r' + k && y !== x0)) k++;
      id = 'r' + k;
    }
    usati.add(id);
    const genere = genereRiga({ unita, nome });
    let prezzo;
    let sconto;
    if (o.vedeCosti) {
      prezzo = vuoto(x.prezzo) ? (s ? numeroONull(s.prezzo) : null) : numero(x.prezzo);
      sconto = vuoto(x.sconto) ? 0 : numero(x.sconto);
    } else {
      const v = vecchie.find(y => y.id === id && String(y.idServizio || '') === String(idServizio || '') && y.genere === genere);
      if (v) {
        prezzo = v.prezzo;
        sconto = v.sconto;
      } else {
        prezzo = prezzoProposto(genere, s, o);
        sconto = 0;
        if ((prezzo === null || prezzo === undefined) && DELLE_ORE.indexOf(genere) >= 0) {
          throw new Rifiuto('Manca la tariffa oraria per ' + (o.nomeCliente || 'questo cliente') + ': chiedi al titolare di scriverla nella commessa o nel cliente');
        }
      }
    }
    const imposto = prezzoImposto(genere, o.regole);
    if (imposto !== null) {
      prezzo = imposto;
      sconto = 0;
    }
    if (prezzo === null || prezzo === undefined || isNaN(prezzo)) throw new Rifiuto(n + 'scrivi il prezzo');
    if (prezzo < 0) throw new Rifiuto(n + 'il prezzo non può essere negativo');
    if (!(sconto >= 0) || sconto > 100) throw new Rifiuto(n + 'lo sconto va da 0 a 100');
    out.push(completa({
      id, idServizio, codice, nome, quantita, unita, prezzo, sconto,
      aliquota: Servizi.aliquotaDa(x.aliquota, s ? numero(s.aliquota_iva) : 22),
      attivita: x.attivita === undefined ? testo(o.attivita) : testo(x.attivita),
    }));
  });
  return out;
}

/**
 * Le righe di un lavoro mandato dalle app di prima (senza "righe", §1.6): dalle ore, dalla tariffa, dai km e dalle
 * indennita' gia' pulite, con le regole di calcola(). Ogni riga tiene il servizio (e id, aliquota, attivita') della
 * riga di prima dello stesso genere.
 */
function daCampi(r, regole, tariffa, indennita, vecchie, attivita) {
  const prima = (vecchie || []).map(completa);
  const diGenere = g => prima.find(x => x.genere === g);
  const out = [];
  const usati = new Set();
  const metti = (genere, nomeBase, unitaBase, quantita, prezzo) => {
    if (!(numero(quantita) > 0)) return;
    const v = diGenere(genere);
    let id = v && !usati.has(v.id) ? v.id : '';
    if (!id) { let k = 1; while (usati.has('r' + k) || prima.some(y => y.id === 'r' + k)) k++; id = 'r' + k; }
    usati.add(id);
    out.push(completa({
      id, idServizio: v ? v.idServizio : null, codice: v ? v.codice : '', nome: v ? v.nome : nomeBase, quantita, unita: v ? v.unita : unitaBase,
      prezzo, sconto: 0, aliquota: v ? v.aliquota : 22, attivita: v ? v.attivita : testo(attivita),
    }));
  };
  const t = numero(tariffa);
  metti('ore', 'Ore di lavoro', 'Ore', r.oreLavoro, t);
  metti('viaggio', 'Ore di viaggio', 'Ore', r.oreViaggio, regole.pagaViaggio ? t : 0);
  metti('extra', 'Ore extra', 'Ore', r.oreExtra, quattro(t * (1 + numero(regole.maggExtra) / 100)));
  metti('km', 'Rimborso chilometrico', 'Km', r.km, regole.kmRimborsati ? numero(regole.euroKm) : 0);
  const altre = prima.filter(x => x.genere === 'altro');
  (indennita || []).forEach((x, i) => {
    const q = vuoto(x.quantita) ? 1 : numero(x.quantita);
    if (!(q > 0)) return;
    const v = altre[i] && (testo(altre[i].codice) === testo(x.codice) || altre[i].nome === testo(x.descrizione)) ? altre[i] : null;
    let id = v && !usati.has(v.id) ? v.id : '';
    if (!id) { let k = 1; while (usati.has('r' + k) || prima.some(y => y.id === 'r' + k)) k++; id = 'r' + k; }
    usati.add(id);
    out.push(completa({
      id, idServizio: x.idServizio, codice: x.codice, nome: x.descrizione, quantita: q, unita: testo(x.unita) || 'Nr', prezzo: numero(x.prezzo),
      sconto: 0, aliquota: vuoto(x.aliquotaIva) ? 22 : x.aliquotaIva, attivita: v ? v.attivita : testo(attivita),
    }));
  });
  return out;
}

/**
 * Le righe di un lavoro di prima (migrazione 017, §1.6), dalle sue colonne. Gli importi scritti non si toccano mai: se
 * le righe fatte con la regola non tornano al centesimo col compenso o col rimborso scritti (dati di versioni vecchie,
 * arrotondamenti delle ore extra), le ore extra (o quelle di lavoro) prendono il prezzo che torna (4 decimali), e cosi'
 * i km; se nemmeno cosi' torna, l'importo scritto diventa una riga a corpo e le ore o i km restano a prezzo zero.
 */
function daColonne(riga) {
  const t = numero(riga.tariffa);
  const ind = Servizi.indennitaDi(riga);
  const regole = { pagaViaggio: riga.paga_viaggio === 1, kmRimborsati: riga.km_rimborsati !== 0, euroKm: riga.euro_km, maggExtra: riga.magg_extra };
  const campi = { oreLavoro: riga.ore_lavoro, oreViaggio: riga.ore_viaggio, oreExtra: riga.ore_extra, km: riga.km };
  let righe = daCampi(campi, regole, t, ind, [], '');
  const somma = gen => centesimi(righe.filter(r => gen.indexOf(r.genere) >= 0).reduce((s, r) => s + r.importo, 0));
  const compenso = centesimi(numero(riga.compenso_ore));
  if (somma(DELLE_ORE) !== compenso) {
    // Prima prova: le ore extra (o, senza, le ore di lavoro) prendono il prezzo che fa tornare il compenso.
    const conOre = righe.filter(r => DELLE_ORE.indexOf(r.genere) >= 0 && r.quantita > 0);
    const daAdattare = conOre.find(r => r.genere === 'extra') || conOre.find(r => r.genere === 'ore') || conOre[0];
    let fatto = false;
    if (daAdattare) {
      const resto = centesimi(compenso - conOre.filter(r => r !== daAdattare).reduce((s, r) => s + r.importo, 0));
      const nuova = completa(Object.assign({}, daAdattare, { prezzo: quattro(resto / daAdattare.quantita) }));
      if (resto >= 0 && nuova.importo === resto) { Object.assign(daAdattare, nuova); fatto = true; }
    }
    if (!fatto && compenso > 0) {
      // Se no, il compenso diventa una riga a corpo e le ore restano a zero (si contano, non si pagano due volte).
      for (const r of righe) if (DELLE_ORE.indexOf(r.genere) >= 0) Object.assign(r, completa(Object.assign({}, r, { prezzo: 0 })));
      righe.unshift(completa({ id: 'r0', idServizio: null, codice: '', nome: 'Compenso', quantita: 1, unita: 'A corpo', prezzo: compenso, sconto: 0, aliquota: 22, attivita: '' }));
    } else if (!fatto) {
      for (const r of righe) if (DELLE_ORE.indexOf(r.genere) >= 0) Object.assign(r, completa(Object.assign({}, r, { prezzo: 0 })));
    }
  }
  const rimborso = centesimi(numero(riga.rimborso_km));
  if (somma(['km']) !== rimborso) {
    const km = righe.find(r => r.genere === 'km');
    const nuova = km && km.quantita > 0 ? completa(Object.assign({}, km, { prezzo: quattro(rimborso / km.quantita) })) : null;
    if (nuova && nuova.importo === rimborso) Object.assign(km, nuova);
    else if (km) {
      Object.assign(km, completa(Object.assign({}, km, { prezzo: 0 })));
      if (rimborso > 0) righe.push(completa({ id: 'rk', idServizio: null, codice: '', nome: 'Rimborso chilometrico', quantita: 1, unita: 'A corpo', prezzo: rimborso, sconto: 0, aliquota: 22, attivita: '' }));
    }
  }
  return righe.map((r, i) => completa(Object.assign({}, r, { id: 'r' + (i + 1) })));
}

/**
 * Le righe di un lavoro per la fattura (§1.8): le sue, se le ha scritte qualcuno; [] se sono solo quelle che la 017 (o
 * un'app di prima) ha fatto dalle colonne. Quei lavori vanno in fattura con la regola di sempre, cosi' una bozza rifatta
 * dopo la 1.8.0 dice le stesse righe di prima.
 */
function righeProprie(riga) {
  const l = righeDi(riga);
  if (!l.length) return [];
  // Si guarda cosa dicono le righe, non l'id ne' l'attivita' (un'app di prima mette quella di base).
  const chiave = lista => JSON.stringify(lista.map(completa).map(r => [r.idServizio, r.codice, r.nome, r.quantita, r.unita, r.prezzo, r.sconto, r.aliquota]));
  return chiave(l) === chiave(daColonne(riga)) ? [] : l;
}

/** Le righe senza la quantita' (le righe solite di un cliente, §1.5). */
function senzaQuantita(righe) {
  return (righe || []).map(completa).map(r => ({
    idServizio: r.idServizio, codice: r.codice, nome: r.nome, quantita: null, unita: r.unita, prezzo: r.prezzo, sconto: r.sconto,
    aliquota: r.aliquota, attivita: r.attivita, genere: r.genere,
  }));
}

/** Due elenchi di righe sono uguali? (Quelle che chi salva vede: senza prezzi per chi non li vede.) */
function uguali(a, b, vedeCosti) {
  const chiave = l => JSON.stringify((l || []).map(completa).map(r => [r.id, r.idServizio, r.codice, r.nome, r.quantita, r.unita, r.aliquota, r.attivita]
    .concat(vedeCosti ? [r.prezzo, r.sconto] : [])));
  return chiave(a) === chiave(b);
}

module.exports = {
  GENERI, DELLE_ORE, piatto, genereRiga, importoRiga, conIvaRiga, righeDi, completa, righePerDb, colonne, comeIndennita,
  prezzoImposto, pulisci, daCampi, daColonne, righeProprie, senzaQuantita, uguali,
};
