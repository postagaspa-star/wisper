/*
 * Wisper Ufficio: le regole di Fiscalità (docs/gestionale/fiscalita.md, 30/11/2026).
 * Niente disegno qui: le categorie delle due parti, le nove parti della dichiarazione dei redditi, la descrizione
 * proposta, il nome e l'anno della dichiarazione, il pulsante giallo della scheda, la frase dei documenti che mancano.
 * Le stesse regole stanno nel server (server/src/fiscalita.js) e sul telefono (rapportino/Fiscalita.kt): i casi
 * condivisi sono server/prove/casi-fiscalita.json.
 */
(function (radice, fabbrica) {
  'use strict';
  if (typeof module === 'object' && module.exports) module.exports = fabbrica();
  else radice.WisperRegoleFiscalita = fabbrica();
}(typeof self !== 'undefined' ? self : this, function () {
  'use strict';

  const SEZIONI = ['spese', 'tasse'];
  const NOMI_SEZIONI = { spese: 'Spese personali', tasse: 'Pagamenti e tasse' };

  /** Spese personali: [codice, nome]. La tipologia è libera. */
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

  /** Pagamenti e tasse: [codice, nome, tipologie]. Dove l'elenco è vuoto la tipologia è libera. */
  const TASSE = [
    ['bolli', 'F24 pagamento bolli', []],
    ['redditi', 'Dichiarazione dei redditi', ['Versamento unico giugno', 'Rata luglio', 'Rata agosto', 'Rata settembre', 'Rata ottobre', 'Rata novembre', 'Rata dicembre',
      'Versamento unico novembre', 'Versamento (tardivo)', 'Integrazione dichiarazione dei redditi']],
    ['albo', 'Tassa Albo professionale', []],
    ['tari', 'TARI', []],
    ['iva', 'Liquidazione IVA', ['I trimestre', 'II trimestre', 'III trimestre', 'IV trimestre', 'Acconto IV trimestre']],
    ['imu', 'IMU', ['IMU acconto', 'IMU acconto + saldo', 'IMU saldo']],
    ['altri_pagamenti', 'Altri pagamenti', []],
  ];

  const DI_RISERVA = { spese: 'altre_spese', tasse: 'altri_pagamenti' };

  /** Le nove parti della dichiarazione dei redditi: le libere hanno note, documenti e stato; le altre si leggono dai dati. */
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

  /** Lo stato di una parte libera: il codice del server e la parola. */
  const STATI_PARTE = [['', 'Da fare'], ['fatto', 'Fatto'], ['non_serve', 'Non mi riguarda']];

  /** Le categorie delle due parti: {spese: [{id, nome, tipologie, tipologieFisse}], tasse: [...]}. */
  function liste() {
    const una = c => ({ id: c[0], nome: c[1], tipologie: (c[2] || []).slice(), tipologieFisse: (c[2] || []).length > 0 });
    return { spese: SPESE.map(una), tasse: TASSE.map(una) };
  }

  function elenco(sezione) { return sezione === 'tasse' ? TASSE : sezione === 'spese' ? SPESE : []; }

  function nomeCategoria(sezione, categoria) {
    const c = elenco(sezione).find(x => x[0] === categoria);
    return c ? c[1] : '';
  }

  /** Le tipologie fisse di una categoria (vuoto = si scrive a mano). */
  function tipologieDi(sezione, categoria) {
    const c = elenco(sezione).find(x => x[0] === categoria);
    return c && c[2] ? c[2].slice() : [];
  }

  /** La descrizione che Wisper propone quando il campo resta vuoto: "categoria · tipologia · anno". */
  function descrizioneProposta(sezione, categoria, tipologia, anno) {
    return [nomeCategoria(sezione, categoria), String(tipologia || '').trim(), anno ? String(anno) : ''].filter(Boolean).join(' · ');
  }

  const annoDi = iso => (/^\d{4}-/.test(String(iso || '')) ? Number(String(iso).slice(0, 4)) : 0);

  /** "Dichiarazione 2027 · redditi 2026": l'anno è quello dei redditi. */
  const nomeDichiarazione = anno => 'Dichiarazione ' + (Number(anno) + 1) + ' · redditi ' + Number(anno);

  /**
   * La dichiarazione che si apre da sola: quella dell'anno scorso finché ha qualcosa e non è consegnata, altrimenti
   * quella di quest'anno. anni: [{anno, voci, consegnata}].
   */
  function annoDichiarazioneDiBase(oggi, anni) {
    const ora = annoDi(oggi);
    const scorso = (anni || []).find(a => Number(a.anno) === ora - 1);
    return scorso && Number(scorso.voci) > 0 && !scorso.consegnata ? ora - 1 : ora;
  }

  /**
   * Il pulsante giallo della scheda di una voce: 'conferma' (una proposta di Wisper), 'importo' (manca l'importo),
   * 'paga' (Segna pagata), 'quietanza' (pagata, manca la quietanza), '' (niente da fare).
   */
  function azionePrincipale(v) {
    if (!v || v.annullato) return '';
    if (v.stato === 'pagato') return v.quietanza === 'attesa' ? 'quietanza' : '';
    if (v.proposta) return 'conferma';
    if (v.importo === null || v.importo === undefined || v.importo === '') return 'importo';
    return 'paga';
  }

  /** "Manca il documento", "Manca la quietanza", "Mancano documento e quietanza". */
  function fraseMancano(mancano) {
    const l = (mancano || []).map(x => String(x).toLowerCase());
    if (!l.length) return '';
    if (l.length === 1) return 'Manca ' + (l[0] === 'quietanza' ? 'la ' : 'il ') + l[0];
    return 'Mancano ' + l.slice(0, -1).join(', ') + ' e ' + l[l.length - 1];
  }

  return {
    SEZIONI, NOMI_SEZIONI, SPESE, TASSE, DI_RISERVA, PARTI, STATI_PARTE,
    liste, nomeCategoria, tipologieDi, descrizioneProposta, annoDi, nomeDichiarazione, annoDichiarazioneDiBase, azionePrincipale, fraseMancano,
  };
}));
