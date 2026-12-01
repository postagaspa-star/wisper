/*
 * Fiscalita' (30/11/2026, docs/gestionale/fiscalita.md): le regole in un posto solo.
 *
 * Le categorie delle spese personali e dei pagamenti e tasse sono elenchi fissi (la mappa di Manuel, come in Flextax),
 * con una categoria in piu' per parte per quello che non rientra. Nel database sta il codice; il nome lo danno questi
 * elenchi. Qui anche: come si riconosce la categoria di una spesa nata prima (o scritta da un'app di prima), la
 * descrizione che Wisper propone quando non la si scrive, quale dichiarazione si apre per prima, il pulsante giallo
 * della scheda. Gli stessi casi (server/prove/casi-fiscalita.json) valgono per il computer (pc/ui/regole-fiscalita.js)
 * e per il telefono (rapportino/Fiscalita.kt).
 */
'use strict';

const SEZIONI = ['spese', 'tasse'];
const NOMI_SEZIONI = { spese: 'Spese personali', tasse: 'Pagamenti e tasse' };

/** Spese personali: [codice, nome]. L'ordine e' quello della mappa. */
const SPESE = [
  ['oneri_deducibili', 'Altri oneri deducibili'],
  ['previdenza_obbligatoria', 'Contributi e previdenza obbligatoria'],
  ['previdenza_volontaria', 'Contributi e previdenza volontaria'],
  ['erogazioni', 'Erogazioni liberali'],
  ['finanziamenti', 'Finanziamenti'],
  ['investimenti', 'Investimenti'],
  ['assicurazioni', 'Assicurazioni'],
  ['trasporto', 'Spese di trasporto'],
  ['istruzione', 'Spese istruzione famiglia'],
  ['attivita', 'Spese per attività'],
  ['immobili', 'Spese per immobili'],
  ['sanitarie_fuori_ts', 'Spese sanitarie non presenti in Tessera Sanitaria'],
  ['sanitarie_ts', 'Spese sanitarie presenti in Tessera Sanitaria'],
  ['altre_spese', 'Altre spese'],
];

/** Pagamenti e tasse: [codice, nome, tipologie]. Dove le tipologie sono un elenco, si sceglie da li'. */
const TASSE = [
  ['bolli', 'F24 pagamento bolli', []],
  ['redditi', 'Dichiarazione dei redditi', ['Versamento unico giugno', 'Rata luglio', 'Rata agosto', 'Rata settembre', 'Rata ottobre', 'Rata novembre',
    'Rata dicembre', 'Versamento unico novembre', 'Versamento (tardivo)', 'Integrazione dichiarazione dei redditi']],
  ['albo', 'Tassa Albo professionale', []],
  ['tari', 'TARI', []],
  ['iva', 'Liquidazione IVA', ['I trimestre', 'II trimestre', 'III trimestre', 'IV trimestre', 'Acconto IV trimestre']],
  ['imu', 'IMU', ['IMU acconto', 'IMU acconto + saldo', 'IMU saldo']],
  ['altri_pagamenti', 'Altri pagamenti', []],
];

const DI_RISERVA = { spese: 'altre_spese', tasse: 'altri_pagamenti' };

/** Le nove parti della dichiarazione, nell'ordine di Flextax. libera: note, documenti e stato scritti a mano. */
const PARTI = [
  { id: 'sintesi', nome: 'Sintesi', libera: false },
  { id: 'generali', nome: 'Dati generali', libera: true },
  { id: 'altri_dati', nome: 'Altri dati', libera: true },
  { id: 'altri_redditi', nome: 'Altri redditi', libera: true },
  { id: 'immobili', nome: 'Immobili', libera: true },
  { id: 'entrate', nome: 'Sintesi entrate', libera: false },
  { id: 'spese', nome: 'Spese personali', libera: false },
  { id: 'f24', nome: 'Sintesi F24', libera: false },
  { id: 'crediti', nome: 'Crediti imposta', libera: true },
];
const PARTI_LIBERE = PARTI.filter(p => p.libera).map(p => p.id);
const STATI_PARTE = ['', 'fatto', 'non_serve'];

const liste = () => ({
  spese: SPESE.map(c => ({ id: c[0], nome: c[1], tipologie: [] })),
  tasse: TASSE.map(c => ({ id: c[0], nome: c[1], tipologie: c[2].slice() })),
});
const elenco = sezione => (sezione === 'tasse' ? TASSE : sezione === 'spese' ? SPESE : []);
const nomeCategoria = (sezione, codice) => { const c = elenco(sezione).find(x => x[0] === codice); return c ? c[1] : ''; };
const tipologieDi = (sezione, codice) => { const c = TASSE.find(x => x[0] === codice); return sezione === 'tasse' && c ? c[2] : []; };

/** Minuscole senza accenti, con gli spazi ai lati: le parole si cercano intere. */
const piano = t => ' ' + String(t || '').toLowerCase().normalize('NFD').replace(/[̀-ͯ]/g, '').replace(/[^a-z0-9°+]+/g, ' ').trim() + ' ';
const ha = (t, re) => re.test(t);

/** Il trimestre scritto in un testo ("3° trimestre", "III trimestre", "terzo trimestre", "T3"): 1-4, o 0. */
function trimestre(t) {
  const m = / (1|2|3|4)°? ?trimestre | (i|ii|iii|iv) trimestre | (primo|secondo|terzo|quarto) trimestre | t(1|2|3|4) /.exec(t);
  if (!m) return 0;
  if (m[1]) return Number(m[1]);
  if (m[2]) return ['i', 'ii', 'iii', 'iv'].indexOf(m[2]) + 1;
  if (m[3]) return ['primo', 'secondo', 'terzo', 'quarto'].indexOf(m[3]) + 1;
  return Number(m[4]);
}

/**
 * La sezione, la categoria e la tipologia di una spesa da quello che c'era prima: {tipo (f24, tributo, rata, altro),
 * categoria (la parola libera di prima), descrizione, codice (il codice tributo)}. Serve alla migrazione 016, alle
 * proposte di Wisper e alle app di prima, che non mandano la sezione. Non indovina oltre le parole: dove non sa, la
 * categoria di riserva.
 */
function riconosci(v) {
  v = v || {};
  const tipo = String(v.tipo || '').toLowerCase();
  const t = piano([v.categoria, v.descrizione].filter(Boolean).join(' '));
  const tasse = (categoria, tipologia) => ({ sezione: 'tasse', categoria, tipologia: tipologia || '' });
  const spese = categoria => ({ sezione: 'spese', categoria, tipologia: '' });
  // Il bollo dell'auto e' una spesa di trasporto, non il bollo delle fatture.
  if (ha(t, / bollo (dell )?auto| tassa automobilistica /)) return spese('trasporto');
  if (ha(t, / iva /)) {
    const n = trimestre(t);
    if (ha(t, / acconto /)) return tasse('iva', 'Acconto IV trimestre');
    return tasse('iva', n ? ['I', 'II', 'III', 'IV'][n - 1] + ' trimestre' : '');
  }
  if (ha(t, / imu /)) {
    const acconto = ha(t, / acconto /);
    const saldo = ha(t, / saldo /);
    return tasse('imu', acconto && saldo ? 'IMU acconto + saldo' : acconto ? 'IMU acconto' : saldo ? 'IMU saldo' : '');
  }
  if (ha(t, / tari /)) return tasse('tari');
  if (ha(t, / boll[oi] /)) return tasse('bolli');
  if (ha(t, / albo | collegio | ordine professionale /)) return tasse('albo');
  if (ha(t, / irpef | dichiarazione dei redditi | redditi pf | addizional[ei] | cedolare /)) return tasse('redditi');
  if (tipo === 'f24' || tipo === 'tributo' || ha(t, / f24 | impost[ae] | tass[ae] | tribut[oi] | ritenut[ae] /)) return tasse('altri_pagamenti');
  if (ha(t, / assicurazion[ei] | polizz[ae] /)) return spese('assicurazioni');
  if (ha(t, / mutuo | mutui | finanziament[oi] | prestit[oi] | leasing /)) return spese('finanziamenti');
  if (ha(t, / affitt[oi] | locazion[ei] | condomini[oa]? | immobil[ei] /)) return spese('immobili');
  if (ha(t, / fondo pensione | previdenza (volontaria|integrativa|complementare) | contribut[oi] volontar[io] /)) return spese('previdenza_volontaria');
  if (ha(t, / inps | eppi | inail | previdenz[ae] | contribut[oi] /)) return spese('previdenza_obbligatoria');
  if (ha(t, / farmac[oi]a?e? | medic[oiahe]+ | sanitar[ioae]+ | dentist[ai] | visit[ae] | ospedale | ticket sanitario /)) return spese('sanitarie_ts');
  if (ha(t, / scuol[ae] | universita | istruzione | asilo | mensa scolastica | retta /)) return spese('istruzione');
  if (ha(t, / donazion[ei] | erogazion[ei] | onlus | beneficenza /)) return spese('erogazioni');
  if (ha(t, / investiment[oi] /)) return spese('investimenti');
  if (ha(t, / treno | autobus | trasport[oi] | carburante | autostrada | pedaggi[oi]? /)) return spese('trasporto');
  if (ha(t, / utenz[ae] | luce | gas | telefon[oi] | internet | abbonament[oi] | canon[ei] | software | compens[oi] /)) return spese('attivita');
  return spese('altre_spese');
}

/**
 * La categoria (il codice) di una voce di quella sezione da quello che e' stato scritto: il codice, il nome
 * dell'elenco, o parole da riconoscere; se non e' di quella sezione, la categoria di riserva.
 */
function categoriaDi(sezione, scritto, resto) {
  const lista = elenco(sezione);
  if (!lista.length) return '';
  const s = String(scritto || '').trim();
  const perCodice = lista.find(c => c[0] === s.toLowerCase());
  if (perCodice) return perCodice[0];
  const perNome = lista.find(c => c[1].toLowerCase() === s.toLowerCase());
  if (perNome) return perNome[0];
  const r = riconosci(Object.assign({}, resto || {}, { categoria: s }));
  return r.sezione === sezione ? r.categoria : DI_RISERVA[sezione];
}

/** "Liquidazione IVA · III trimestre · 2026": la descrizione quando non la si scrive. */
function descrizioneProposta(sezione, categoria, tipologia, anno) {
  return [nomeCategoria(sezione, categoria), String(tipologia || '').trim(), anno ? String(anno) : ''].filter(Boolean).join(' · ');
}

/** L'anno di una data ISO (0 se non c'e'). */
const annoDi = iso => (/^\d{4}-/.test(String(iso || '')) ? Number(String(iso).slice(0, 4)) : 0);

/** "Dichiarazione 2027 · redditi 2026". */
const nomeDichiarazione = anno => 'Dichiarazione ' + (Number(anno) + 1) + ' · redditi ' + Number(anno);

/**
 * La dichiarazione che si apre per prima: quella dell'anno scorso finche' ha qualcosa e non e' consegnata (e' quella
 * che si sta preparando), altrimenti quella di quest'anno. anni: [{anno, voci, consegnata}].
 */
function annoDichiarazioneDiBase(oggi, anni) {
  const ora = annoDi(oggi);
  const scorso = (anni || []).find(a => Number(a.anno) === ora - 1);
  return scorso && Number(scorso.voci) > 0 && !scorso.consegnata ? ora - 1 : ora;
}

/**
 * Il pulsante giallo della scheda di una voce di Fiscalita' (uno solo, cambia col bisogno): conferma (una proposta di
 * Wisper), importo (manca l'importo), paga, quietanza (pagata, la quietanza manca), '' (niente da fare).
 * v: {annullato, proposta, stato (aperto, in_parte, pagato), importo (null = da scrivere), quietanza}.
 */
function azionePrincipale(v) {
  if (!v || v.annullato) return '';
  if (v.stato === 'pagato') return v.quietanza === 'attesa' ? 'quietanza' : '';
  if (v.proposta) return 'conferma';
  if (v.importo === null || v.importo === undefined || v.importo === '') return 'importo';
  return 'paga';
}

/** "Manca il documento", "Manca la quietanza", "Mancano documento e quietanza" ('' se non manca niente). */
function fraseMancano(mancano) {
  const l = (mancano || []).map(x => String(x).toLowerCase());
  if (!l.length) return '';
  if (l.length === 1) return 'Manca ' + (l[0] === 'quietanza' ? 'la ' : 'il ') + l[0];
  return 'Mancano ' + l.slice(0, -1).join(', ') + ' e ' + l[l.length - 1];
}

module.exports = {
  SEZIONI, NOMI_SEZIONI, SPESE, TASSE, DI_RISERVA, PARTI, PARTI_LIBERE, STATI_PARTE,
  liste, nomeCategoria, tipologieDi, riconosci, categoriaDi, descrizioneProposta, annoDi, nomeDichiarazione, annoDichiarazioneDiBase,
  azionePrincipale, fraseMancano,
};
