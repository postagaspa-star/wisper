/*
 * Un lettore MIME piccolo, scritto a mano (02/12/2026, docs/gestionale/invoice.md §5): apre un messaggio di posta
 * (anche la busta della PEC, con dentro postacert.eml) e ne tira fuori intestazioni e allegati. Basta per i messaggi
 * dello SDI: multipart annidati, message/rfc822, base64, quoted-printable, nomi dei file con RFC 2047 e RFC 2231.
 */
'use strict';

const MASSIMO_LIVELLI = 12;
const MASSIMO_PARTI = 200;

/** Le intestazioni e il corpo: {intestazioni: {nome minuscolo: [valori]}, corpo: Buffer}. */
function dividi(buf) {
  let i = buf.indexOf('\r\n\r\n');
  let salto = 4;
  const j = buf.indexOf('\n\n');
  if (i < 0 || (j >= 0 && j < i)) { i = j; salto = 2; }
  const testa = i < 0 ? buf.toString('latin1') : buf.slice(0, i).toString('latin1');
  const corpo = i < 0 ? Buffer.alloc(0) : buf.slice(i + salto);
  const intestazioni = {};
  const righe = testa.replace(/\r\n/g, '\n').split('\n');
  let ultima = null;
  for (const r of righe) {
    if (/^[ \t]/.test(r) && ultima) { ultima.v += ' ' + r.trim(); continue; }
    const m = /^([^:\s]+):\s*(.*)$/.exec(r);
    if (!m) continue;
    ultima = { n: m[1].toLowerCase(), v: m[2] };
    (intestazioni[ultima.n] = intestazioni[ultima.n] || []).push(ultima);
  }
  const piatte = {};
  for (const k of Object.keys(intestazioni)) piatte[k] = intestazioni[k].map(x => x.v);
  return { intestazioni: piatte, corpo };
}

/** "text/plain; charset=utf-8; name=\"a.xml\"" -> {valore: 'text/plain', parametri: {charset, name}} (RFC 2231 compreso). */
function parametri(v) {
  const s = String(v || '');
  const pezzi = [];
  let cur = '';
  let virg = false;
  for (let k = 0; k < s.length; k++) {
    const c = s[k];
    if (c === '"' && s[k - 1] !== '\\') virg = !virg;
    if (c === ';' && !virg) { pezzi.push(cur); cur = ''; continue; }
    cur += c;
  }
  pezzi.push(cur);
  const out = { valore: pezzi[0].trim().toLowerCase(), parametri: {} };
  const continuati = {};
  for (const p of pezzi.slice(1)) {
    const m = /^\s*([^=\s]+)\s*=\s*(.*)\s*$/.exec(p);
    if (!m) continue;
    let nome = m[1].toLowerCase();
    let val = m[2].trim();
    if (val.startsWith('"') && val.endsWith('"')) val = val.slice(1, -1).replace(/\\(.)/g, '$1');
    const c = /^(.+?)\*(\d+)?(\*)?$/.exec(nome);
    if (c) {
      // RFC 2231: name*0*=utf-8''..., name*1*=..., name*=utf-8''...
      nome = c[1];
      (continuati[nome] = continuati[nome] || []).push({ n: Number(c[2] || 0), val, cod: !!c[3] || !c[2] });
      continue;
    }
    out.parametri[nome] = decodificaParole(val);
  }
  for (const [nome, l] of Object.entries(continuati)) {
    l.sort((a, b) => a.n - b.n);
    let set = 'utf-8';
    let testo = '';
    l.forEach((x, i) => {
      let v = x.val;
      if (x.cod) {
        if (i === 0) {
          const m = /^([^']*)'[^']*'(.*)$/.exec(v);
          if (m) { set = m[1] || 'utf-8'; v = m[2]; }
        }
        v = Buffer.from(v.replace(/%([0-9A-Fa-f]{2})/g, (_, h) => String.fromCharCode(parseInt(h, 16))), 'latin1').toString('latin1');
      }
      testo += v;
    });
    out.parametri[nome] = daCodifica(Buffer.from(testo, 'latin1'), set);
  }
  return out;
}

/** I byte in testo con la codifica dichiarata (utf-8, latin1, windows-1252 come latin1). */
function daCodifica(buf, set) {
  const s = String(set || '').toLowerCase();
  if (s === 'utf-8' || s === 'utf8' || s === 'us-ascii' || !s) return buf.toString('utf8');
  return buf.toString('latin1');
}

/** Le parole codificate di RFC 2047 (=?utf-8?B?...?= e =?iso-8859-1?Q?...?=). */
function decodificaParole(s) {
  return String(s || '').replace(/=\?([^?]+)\?([bBqQ])\?([^?]*)\?=(\s+(?==\?))?/g, (_, set, tipo, dati) => {
    try {
      const buf = tipo.toUpperCase() === 'B' ? Buffer.from(dati, 'base64')
        : Buffer.from(dati.replace(/_/g, ' ').replace(/=([0-9A-Fa-f]{2})/g, (x, h) => String.fromCharCode(parseInt(h, 16))), 'latin1');
      return daCodifica(buf, set);
    } catch (e) {
      return dati;
    }
  });
}

function quotedPrintable(buf) {
  const s = buf.toString('latin1').replace(/=\r?\n/g, '');
  const out = [];
  for (let k = 0; k < s.length; k++) {
    if (s[k] === '=' && /^[0-9A-Fa-f]{2}$/.test(s.slice(k + 1, k + 3))) { out.push(parseInt(s.slice(k + 1, k + 3), 16)); k += 2; } else out.push(s.charCodeAt(k) & 0xff);
  }
  return Buffer.from(out);
}

function decodificaCorpo(corpo, codifica) {
  const c = String(codifica || '').trim().toLowerCase();
  if (c === 'base64') return Buffer.from(corpo.toString('latin1').replace(/[^A-Za-z0-9+/=]/g, ''), 'base64');
  if (c === 'quoted-printable') return quotedPrintable(corpo);
  return corpo;
}

/** Le parti di un multipart, col confine. */
function partiDi(corpo, confine) {
  const sep = Buffer.from('--' + confine);
  const out = [];
  let pos = corpo.indexOf(sep);
  while (pos >= 0 && out.length < MASSIMO_PARTI) {
    let inizio = pos + sep.length;
    if (corpo.slice(inizio, inizio + 2).toString() === '--') break;
    if (corpo[inizio] === 0x0D) inizio++;
    if (corpo[inizio] === 0x0A) inizio++;
    const prossimo = corpo.indexOf(sep, inizio);
    if (prossimo < 0) { out.push(corpo.slice(inizio)); break; }
    let fine = prossimo;
    if (corpo[fine - 1] === 0x0A) fine--;
    if (corpo[fine - 1] === 0x0D) fine--;
    out.push(corpo.slice(inizio, fine));
    pos = prossimo;
  }
  return out;
}

/**
 * Un messaggio intero: {da, oggetto, data, allegati: [{nome, tipo, dati}], messaggi: [{da, oggetto, data}]}. I messaggi
 * dentro (message/rfc822, come postacert.eml della PEC) si aprono e i loro allegati vanno nella stessa lista, ognuno
 * con "dentro": l'indice del messaggio (0 = quello di fuori) da cui viene.
 */
function leggiMessaggio(buf) {
  const out = { allegati: [], messaggi: [] };
  const apri = (b, livello) => {
    const { intestazioni, corpo } = dividi(b);
    const h = n => (intestazioni[n] && intestazioni[n][0]) || '';
    const indice = out.messaggi.length;
    out.messaggi.push({ da: decodificaParole(h('from')), oggetto: decodificaParole(h('subject')), data: h('date') });
    parte(intestazioni, corpo, livello, indice);
  };
  const parte = (intestazioni, corpo, livello, indice) => {
    if (livello > MASSIMO_LIVELLI) return;
    const h = n => (intestazioni[n] && intestazioni[n][0]) || '';
    const tipo = parametri(h('content-type') || 'text/plain');
    const disp = parametri(h('content-disposition'));
    const nome = disp.parametri.filename || tipo.parametri.name || '';
    if (tipo.valore.startsWith('multipart/') && tipo.parametri.boundary) {
      for (const p of partiDi(corpo, tipo.parametri.boundary)) {
        const x = dividi(p);
        parte(x.intestazioni, x.corpo, livello + 1, indice);
      }
      return;
    }
    const dati = decodificaCorpo(corpo, h('content-transfer-encoding'));
    if (tipo.valore === 'message/rfc822') {
      apri(dati, livello + 1);
      return;
    }
    if (nome || disp.valore === 'attachment') out.allegati.push({ nome: nome || 'senza nome', tipo: tipo.valore, dati, dentro: indice });
  };
  apri(buf, 0);
  return out;
}

/** L'indirizzo dentro "Nome <indirizzo>" (minuscolo). */
function indirizzoDi(s) {
  const m = /<([^>]+)>/.exec(String(s || ''));
  return (m ? m[1] : String(s || '')).trim().toLowerCase();
}

module.exports = { leggiMessaggio, dividi, parametri, decodificaParole, indirizzoDi };
