/*
 * Migrazione 016, dopo l'SQL (30/11/2026, docs/gestionale/fiscalita.md §9): le spese di prima entrano in Fiscalita'.
 *
 * Ogni spesa (un impegno in uscita, anche annullato) prende la sezione (Pagamenti e tasse per tributi, F24 e quello
 * che parla di imposte; Spese personali per il resto), la categoria dell'elenco riconosciuta dalle parole, la
 * tipologia dove si legge (il trimestre dell'IVA, acconto o saldo dell'IMU) e l'anno di riferimento: quello della
 * dichiarazione in cui era stata richiamata a mano, altrimenti l'anno della scadenza. Le note scritte per il
 * commercialista nel richiamo passano nelle note della voce. Le entrate non si toccano. I pagamenti di prima (movimenti
 * abbinati) restano com'erano. Le serie che si ripetono non si toccano: i periodi che nasceranno prendono sezione e
 * categoria dalle parole della serie (generaImpegni), finche' qualcuno non la cambia.
 */
'use strict';

const { adesso } = require('../utili');
const F = require('../fiscalita');

module.exports = function migrazione016(db) {
  const ora = adesso();
  const registro = (id, prima, dopo) => db.esegui(
    'INSERT INTO registro (quando, utente_id, utente, disp, azione, tabella, id_riga, prima, dopo, nota) VALUES (?,?,?,?,?,?,?,?,?,?)',
    ora, null, 'sistema', '', 'migrazione', 'impegni', String(id), JSON.stringify(prima), JSON.stringify(dopo), 'migrazione 016: in Fiscalità');

  // Solo quelle ancora senza sezione (subito dopo l'SQL: tutte): rifatta, non tocca quelle gia' sistemate.
  for (const i of db.righe("SELECT * FROM impegni WHERE verso = 'uscita' AND sezione = '' ORDER BY id")) {
    const r = F.riconosci({ tipo: i.tipo, categoria: i.categoria, descrizione: i.descrizione, codice: i.codice });
    const richiamo = db.riga(
      'SELECT d.anno_imposta, v.note FROM dichiarazione_voci v JOIN dichiarazioni d ON d.id = v.dichiarazione_id WHERE v.impegno_id = ? AND v.tolta_il IS NULL ORDER BY v.id LIMIT 1', i.id);
    const anno = richiamo ? richiamo.anno_imposta : F.annoDi(i.scadenza) || null;
    const perIlCommercialista = richiamo && String(richiamo.note || '').trim() ? 'Per il commercialista: ' + String(richiamo.note).trim() : '';
    const note = [i.note, perIlCommercialista].filter(x => String(x || '').trim()).join('\n');
    db.esegui('UPDATE impegni SET sezione = ?, categoria = ?, tipologia = ?, anno_riferimento = ?, note = ? WHERE id = ?', r.sezione, r.categoria, r.tipologia, anno, note, i.id);
    registro(i.id, { categoria: i.categoria }, { sezione: r.sezione, categoria: r.categoria, tipologia: r.tipologia, annoRiferimento: anno });
  }
};
