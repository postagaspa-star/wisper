// Il cliente del rapportino e l'ultimo progetto (04/12/2026, docs/gestionale/rapportino-lavori.md §9): i casi di
// casi-cliente-progetto.json, gli stessi del telefono (Giornate.clientiDelRapportino, RegoleProgetti.ultimo e inVista).
'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('fs');
const path = require('path');

const RL = require('../ui/regole-lavori.js');
const RP = require('../ui/regole-progetti.js');

const casi = JSON.parse(fs.readFileSync(path.join(__dirname, 'casi-cliente-progetto.json'), 'utf8'));
const ids = l => l.map(p => Number(p.id)).sort((a, b) => a - b);

test('clientiDelRapportino: ogni caso di casi-cliente-progetto.json', () => {
  for (const c of casi.clientiDelRapportino) {
    assert.deepEqual(RL.clientiDelRapportino(c.lavori), c.clienti, c.nome);
  }
});

test('ultimo progetto: ogni caso di casi-cliente-progetto.json', () => {
  for (const c of casi.ultimoProgetto) {
    const progetti = casi.progetti.concat(c.progettiInPiu || []);
    const u = RP.ultimo(progetti, c.idCommessa, c.lavori);
    assert.equal(u ? Number(u.id) : null, c.ultimo, c.nome);
  }
});

test('progetti in vista nella scelta del rapportino: ogni caso di casi-cliente-progetto.json', () => {
  for (const c of casi.progettiInVista) {
    assert.deepEqual(ids(RP.inVista(casi.progetti, c.idCommessa, c.idScelto, c.testo, c.lavori)), c.inVista.slice().sort((a, b) => a - b), c.nome);
  }
});
