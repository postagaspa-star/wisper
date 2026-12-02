/*
 * Una casella PEC finta per provare Invoice › Impostazioni e Acquisti col server di prova (02/12/2026, invoice.md §5).
 * In chiaro su 127.0.0.1 (il server la usa cosi' solo con --prova), con due fatture d'esempio dello SDI.
 *
 *   node server/strumenti/finta-pec.js [--porta 8993]
 *
 * Nelle Impostazioni: Altro, server 127.0.0.1, la porta scritta qui, indirizzo studio.esempio@pec.example, password
 * prova. Dati inventati.
 */
'use strict';

const fs = require('node:fs');
const path = require('node:path');
const { avviaImapFinto, messaggioPec, metadati } = require('../prove/imap-finto');

const i = process.argv.indexOf('--porta');
const porta = i >= 0 ? Number(process.argv[i + 1]) : 0;
const XML = path.join(__dirname, '..', 'prove', 'xml');
const xml = nome => fs.readFileSync(path.join(XML, nome));

(async () => {
  const net = require('node:net');
  const finto = await avviaImapFinto({ utente: 'studio.esempio@pec.example', password: 'prova' });
  // avviaImapFinto ascolta su una porta libera; con --porta si fa da ponte da quella scelta.
  let mostrata = finto.porta;
  if (porta) {
    const ponte = net.createServer(c => { const s = net.connect(finto.porta, '127.0.0.1'); c.pipe(s); s.pipe(c); c.on('error', () => s.destroy()); s.on('error', () => c.destroy()); });
    await new Promise(r => ponte.listen(porta, '127.0.0.1', r));
    mostrata = porta;
  }
  finto.aggiungi(messaggioPec({ allegati: [{ nome: 'IT09988776655_0A1B2.xml.p7m', dati: xml('IT09988776655_0A1B2.xml.p7m') }, { nome: 'IT09988776655_0A1B2_MT_001.xml', dati: metadati('IT09988776655_0A1B2.xml.p7m', '987654321') }] }), '2026-10-20');
  finto.aggiungi(messaggioPec({ allegati: [{ nome: 'IT01122334459_00015.xml', dati: xml('IT01122334459_00015.xml') }], data: '2026-10-21' }), '2026-10-21');
  console.log('PEC finta su 127.0.0.1:' + mostrata + ' · studio.esempio@pec.example · password prova · 2 fatture dello SDI');
})();
