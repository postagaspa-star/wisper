// La prestazione del lavoro nel rapportino (08/12/2026, docs/gestionale/rapportino-lavori.md §10): i casi di
// casi-prestazioni.json, gli stessi del telefono (RegoleProgetti.prestazioniDellaCommessa, prestazioniInVista,
// nomeNuovaPrestazione). Qui si confronta anche l'ordine.
'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('fs');
const path = require('path');

const RP = require('../ui/regole-progetti.js');

const casi = JSON.parse(fs.readFileSync(path.join(__dirname, 'casi-prestazioni.json'), 'utf8'));
const ids = l => l.map(p => Number(p.id));

test('prestazioni della commessa: ogni caso di casi-prestazioni.json', () => {
  for (const c of casi.prestazioniDellaCommessa) {
    assert.deepEqual(ids(RP.prestazioniDellaCommessa(casi.prestazioni, c.idCommessa)), c.attese, c.nome);
  }
});

test('prestazioni in vista nella scelta del lavoro: ogni caso di casi-prestazioni.json', () => {
  for (const c of casi.prestazioniInVista) {
    assert.deepEqual(ids(RP.prestazioniInVista(casi.prestazioni, c.idCommessa, c.idScelta, c.testo)), c.inVista, c.nome);
  }
});

test('il nome proposto per una prestazione nuova: ogni caso di casi-prestazioni.json', () => {
  for (const c of casi.nomeNuovaPrestazione) {
    assert.equal(RP.nomeNuovaPrestazione(casi.prestazioni, c.idCommessa, c.testo), c.nomeNuova, c.nome);
  }
});
