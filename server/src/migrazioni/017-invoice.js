/*
 * Migrazione 017, dopo l'SQL (02/12/2026, docs/gestionale/invoice.md §1.6): i lavori di prima ricevono le loro righe.
 *
 * Dalle colonne: "Ore di lavoro" (Ore, alla tariffa), "Ore di viaggio" (alla tariffa se il viaggio si pagava, se no
 * zero), "Ore extra" (la tariffa con la maggiorazione), "Rimborso chilometrico" (Km, all'euro al km se rimborsati, se
 * no zero), le indennita' come righe loro. Senza servizio ne' codice: la fattura di questi lavori segue la regola della
 * 1.4.4 di sempre.
 *
 * Gli importi gia' scritti (compenso, rimborso, totale) non si toccano: dove le righe fatte con la regola non tornano al
 * centesimo, le righe si adattano agli importi (R.daColonne). Cosi' "Da fatturare", la bozza e il lavoro dicono lo
 * stesso numero di prima.
 */
'use strict';

const R = require('../righe');

module.exports = function migrazione017(db) {
  for (const r of db.righe("SELECT * FROM rapportini WHERE righe = '' ORDER BY id")) {
    db.esegui('UPDATE rapportini SET righe = ? WHERE id = ?', R.righePerDb(R.daColonne(r)), r.id);
  }
};
