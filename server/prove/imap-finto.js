/*
 * Un server IMAP finto per le prove della PEC (02/12/2026, docs/gestionale/invoice.md §5): in chiaro, solo su
 * 127.0.0.1, coi messaggi che gli danno le prove. Risponde a LOGIN, EXAMINE/SELECT, UID SEARCH (SINCE e UID n:*),
 * UID FETCH (RFC822.SIZE e BODY.PEEK[]), LOGOUT; tiene l'elenco dei comandi (senza la password) per controllare che
 * il server di Wisper non cambi niente nella casella. E messaggioPec(): una busta PEC finta col messaggio dello SDI.
 * Tutti i dati sono inventati.
 */
'use strict';

const net = require('node:net');

const MESI = { Jan: 0, Feb: 1, Mar: 2, Apr: 3, May: 4, Jun: 5, Jul: 6, Aug: 7, Sep: 8, Oct: 9, Nov: 10, Dec: 11 };

/**
 * @param o.utente, o.password
 * @param o.uidvalidity
 * @return Promise<{porta, aggiungi(buf, data), comandi, imposta({password}), ferma()}>
 */
function avviaImapFinto(o) {
  const stato = { utente: o.utente, password: o.password, uidvalidity: o.uidvalidity || '1001', messaggi: [], prossimo: 1, comandi: [] };
  const server = net.createServer(sock => {
    let buf = '';
    let dentro = false;
    sock.write('* OK IMAP finto pronto\r\n');
    sock.on('error', () => null);
    sock.on('data', d => {
      buf += d.toString('latin1');
      let k;
      while ((k = buf.indexOf('\r\n')) >= 0) {
        const riga = buf.slice(0, k);
        buf = buf.slice(k + 2);
        rispondi(riga);
      }
    });
    const scrivi = s => sock.write(s);
    function rispondi(riga) {
      const m = /^(\S+)\s+(.*)$/.exec(riga);
      if (!m) return;
      const tag = m[1];
      const cmd = m[2];
      stato.comandi.push(/^LOGIN /i.test(cmd) ? 'LOGIN ***' : cmd);
      let x;
      if ((x = /^LOGIN "((?:[^"\\]|\\.)*)" "((?:[^"\\]|\\.)*)"$/i.exec(cmd))) {
        const u = x[1].replace(/\\(.)/g, '$1');
        const p = x[2].replace(/\\(.)/g, '$1');
        if (u === stato.utente && p === stato.password) { dentro = true; return scrivi(tag + ' OK LOGIN completed\r\n'); }
        return scrivi(tag + ' NO [AUTHENTICATIONFAILED] Invalid credentials\r\n');
      }
      if (/^LOGOUT$/i.test(cmd)) { scrivi('* BYE ciao\r\n' + tag + ' OK LOGOUT completed\r\n'); return sock.end(); }
      if (!dentro) return scrivi(tag + ' BAD prima il LOGIN\r\n');
      if (/^(EXAMINE|SELECT) "?INBOX"?$/i.test(cmd)) {
        return scrivi('* ' + stato.messaggi.length + ' EXISTS\r\n* OK [UIDVALIDITY ' + stato.uidvalidity + '] UIDs valid\r\n' + tag + ' OK [READ-ONLY] done\r\n');
      }
      if ((x = /^UID SEARCH SINCE (\d{1,2})-([A-Za-z]{3})-(\d{4})$/i.exec(cmd))) {
        const da = Date.UTC(Number(x[3]), MESI[x[2]], Number(x[1]));
        const l = stato.messaggi.filter(mm => mm.data >= da).map(mm => mm.uid);
        return scrivi('* SEARCH' + (l.length ? ' ' + l.join(' ') : '') + '\r\n' + tag + ' OK SEARCH completed\r\n');
      }
      if ((x = /^UID SEARCH UID (\d+):\*$/i.exec(cmd))) {
        let l = stato.messaggi.filter(mm => mm.uid >= Number(x[1])).map(mm => mm.uid);
        // Come i server veri: n:* con n oltre l'ultimo da' l'ultimo.
        if (!l.length && stato.messaggi.length) l = [stato.messaggi[stato.messaggi.length - 1].uid];
        return scrivi('* SEARCH' + (l.length ? ' ' + l.join(' ') : '') + '\r\n' + tag + ' OK SEARCH completed\r\n');
      }
      if ((x = /^UID FETCH ([\d,]+) \(UID RFC822\.SIZE\)$/i.exec(cmd))) {
        let out = '';
        for (const u of x[1].split(',').map(Number)) {
          const i = stato.messaggi.findIndex(mm => mm.uid === u);
          if (i >= 0) out += '* ' + (i + 1) + ' FETCH (UID ' + u + ' RFC822.SIZE ' + stato.messaggi[i].dati.length + ')\r\n';
        }
        return scrivi(out + tag + ' OK FETCH completed\r\n');
      }
      if ((x = /^UID FETCH (\d+) \(UID BODY\.PEEK\[\]\)$/i.exec(cmd))) {
        const i = stato.messaggi.findIndex(mm => mm.uid === Number(x[1]));
        if (i < 0) return scrivi(tag + ' OK FETCH completed\r\n');
        const mm = stato.messaggi[i];
        sock.write('* ' + (i + 1) + ' FETCH (UID ' + mm.uid + ' BODY[] {' + mm.dati.length + '}\r\n');
        sock.write(mm.dati);
        return scrivi(')\r\n' + tag + ' OK FETCH completed\r\n');
      }
      return scrivi(tag + ' BAD comando che il server finto non conosce\r\n');
    }
  });
  return new Promise(ok => server.listen(0, '127.0.0.1', () => ok({
    porta: server.address().port,
    comandi: stato.comandi,
    /** Un messaggio nella posta in arrivo (data: 'aaaa-mm-gg'). Torna il suo UID. */
    aggiungi(dati, data) {
      const uid = stato.prossimo++;
      stato.messaggi.push({ uid, dati: Buffer.isBuffer(dati) ? dati : Buffer.from(dati, 'latin1'), data: Date.parse((data || '2026-10-20') + 'T00:00:00Z') });
      return uid;
    },
    imposta(x) { Object.assign(stato, x); },
    ferma() { return new Promise(r => server.close(() => r())); },
  })));
}

const a64 = buf => buf.toString('base64').replace(/.{1,76}/g, '$&\r\n');

/**
 * Una busta PEC finta (come quelle di Aruba e Legalmail): il testo della PEC, daticert.xml, postacert.eml col messaggio
 * di chi l'ha mandata (lo SDI, se da = sdi01@pec.fatturapa.it) e i suoi allegati.
 * @param o.allegati [{nome, dati}]   o.da   o.data ('aaaa-mm-gg')   o.oggetto
 */
function messaggioPec(o) {
  const data = new Date((o.data || '2026-10-20') + 'T09:30:00+02:00').toUTCString().replace('GMT', '+0000');
  const da = o.da || 'sdi01@pec.fatturapa.it';
  const interno = [
    'From: ' + da, 'To: studio.esempio@pec.example', 'Subject: ' + (o.oggetto || 'Invio File 123456789'), 'Date: ' + data, 'MIME-Version: 1.0',
    'Content-Type: multipart/mixed; boundary="interno"', '', '--interno', 'Content-Type: text/plain; charset=utf-8', '',
    'Il file è stato inviato dal Sistema di Interscambio.',
  ];
  for (const a of o.allegati || []) {
    const dati = Buffer.isBuffer(a.dati) ? a.dati : Buffer.from(a.dati, 'utf8');
    interno.push('--interno', 'Content-Type: application/octet-stream; name="' + a.nome + '"', 'Content-Transfer-Encoding: base64',
      'Content-Disposition: attachment; filename="' + a.nome + '"', '', a64(dati).trimEnd());
  }
  interno.push('--interno--', '');
  const busta = [
    'From: "Per conto di: ' + da + '" <posta-certificata@pec.example>', 'To: studio.esempio@pec.example',
    'Subject: =?UTF-8?B?' + Buffer.from('POSTA CERTIFICATA: ' + (o.oggetto || 'Invio File 123456789'), 'utf8').toString('base64') + '?=',
    'Date: ' + data, 'X-Trasporto: posta-certificata', 'MIME-Version: 1.0', 'Content-Type: multipart/signed; protocol="application/pkcs7-signature"; boundary="firma"', '',
    '--firma', 'Content-Type: multipart/mixed; boundary="busta"', '',
    '--busta', 'Content-Type: text/plain; charset=iso-8859-1', 'Content-Transfer-Encoding: quoted-printable', '',
    'Messaggio di posta certificata: il messaggio originale =E8 allegato.',
    '--busta', 'Content-Type: application/xml; name="daticert.xml"', 'Content-Disposition: inline; filename="daticert.xml"', '',
    '<?xml version="1.0"?><postacert tipo="posta-certificata" errore="nessuno"/>',
    '--busta', 'Content-Type: message/rfc822; name="postacert.eml"', 'Content-Disposition: inline; filename="postacert.eml"', '',
    interno.join('\r\n'),
    '--busta--', '',
    '--firma', 'Content-Type: application/pkcs7-signature; name="smime.p7s"', 'Content-Transfer-Encoding: base64', 'Content-Disposition: attachment; filename="smime.p7s"', '',
    'TUlJRklSTUFGSU5UQQ==', '--firma--', '',
  ];
  return Buffer.from(busta.join('\r\n'), 'utf8');
}

/** I metadati dello SDI di una fattura ricevuta (MetadatiInvioFile), inventati. */
function metadati(nomeFile, identificativo) {
  return '<?xml version="1.0" encoding="UTF-8"?><types:MetadatiInvioFile xmlns:types="http://www.fatturapa.gov.it/sdi/messaggi/v1.0" versione="1.0">' +
    '<IdentificativoSdI>' + identificativo + '</IdentificativoSdI><NomeFile>' + nomeFile + '</NomeFile><Hash>00</Hash>' +
    '<CodiceDestinatario>0000000</CodiceDestinatario><Formato>FPR12</Formato><TentativiInvio>1</TentativiInvio><MessageId>1</MessageId></types:MetadatiInvioFile>';
}

module.exports = { avviaImapFinto, messaggioPec, metadati };
