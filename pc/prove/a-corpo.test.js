'use strict';
// 1.10.1 (08/12/2026): la conferma prima di mettere in una parcella pro-forma i lavori di una commessa a corpo. Gli stessi
// casi del telefono (rapportino/Vendite.kt, VenditeTest).
const test = require('node:test');
const assert = require('node:assert');
const path = require('node:path');
const fs = require('node:fs');
const RF = require('../ui/regole-fatture.js');

const tutti = JSON.parse(fs.readFileSync(path.join(__dirname, 'casi-a-corpo.json'), 'utf8'));
const casi = tutti.casi;

for (const c of casi) {
  test('a corpo: ' + c.nome, () => {
    assert.deepEqual(RF.confermaACorpo(c.commesse, c.lavori), { titolo: c.titolo, testo: c.testo, si: c.si });
  });
}

for (const c of tutti.saltati) {
  test('saltati: ' + c.nome, () => {
    assert.equal(RF.elencoSaltati(c.testi), c.frase);
  });
}
