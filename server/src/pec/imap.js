/*
 * Un client IMAP piccolo, scritto a mano (02/12/2026, docs/gestionale/invoice.md §5): quanto serve per leggere la
 * casella PEC dello studio senza cambiarla. LOGIN, SELECT della posta in arrivo, UID SEARCH, UID FETCH con BODY.PEEK
 * (i messaggi non diventano "letti"), LOGOUT. Nessuna dipendenza.
 *
 * Su TLS (porta 993, certificato controllato). In chiaro solo se chi lo crea lo chiede (il server IMAP finto delle
 * prove, su 127.0.0.1). La password non finisce mai in un errore: il comando LOGIN non si ripete nei messaggi.
 */
'use strict';

const net = require('node:net');
const tls = require('node:tls');

const CRLF = Buffer.from('\r\n');
const MB = 1024 * 1024;

class ErroreImap extends Error {}

/** Una stringa IMAP fra virgolette (con \ e " protetti). Un a capo non puo' starci: si rifiuta. */
function quotata(s) {
  const t = String(s === undefined || s === null ? '' : s);
  if (/[\r\n\0]/.test(t)) throw new ErroreImap('Il testo contiene un a capo');
  return '"' + t.replace(/\\/g, '\\\\').replace(/"/g, '\\"') + '"';
}

const MESI = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
/** La data come la vuole SEARCH SINCE: 1-Jan-2025. */
function dataImap(iso) {
  const [a, m, g] = String(iso).slice(0, 10).split('-').map(Number);
  return g + '-' + MESI[m - 1] + '-' + a;
}

class Imap {
  /**
   * @param o.host, o.porta
   * @param o.tls          false solo per il server finto delle prove
   * @param o.attesaMs     quanto si aspetta una risposta (30 s)
   * @param o.massimoByte  oltre, la risposta si rifiuta (16 MB: un messaggio fino a 15 MB e il resto)
   */
  constructor(o) {
    this.host = String(o.host || '');
    this.porta = Number(o.porta) || 993;
    this.tls = o.tls !== false;
    this.attesaMs = o.attesaMs || 30000;
    this.massimoByte = o.massimoByte || 16 * MB;
    this.buf = Buffer.alloc(0);
    this.attese = [];
    this.n = 0;
    this.chiuso = false;
    this.errore = null;
  }

  /** Apre la connessione e aspetta il saluto del server. */
  connetti() {
    return new Promise((ok, no) => {
      let fatto = false;
      const fine = (err) => {
        if (fatto) return;
        fatto = true;
        if (err) no(err); else ok();
      };
      const opzioni = { host: this.host, port: this.porta };
      this.sock = this.tls ? tls.connect(Object.assign({ servername: net.isIP(this.host) ? undefined : this.host }, opzioni)) : net.connect(opzioni);
      this.sock.setTimeout(this.attesaMs);
      this.sock.on('timeout', () => this.rompi(new ErroreImap('Il server della PEC non risponde')));
      this.sock.on('error', err => this.rompi(new ErroreImap(spiegaErrore(err, this.host))));
      this.sock.on('close', () => this.rompi(new ErroreImap('Il server della PEC ha chiuso la connessione')));
      this.sock.on('data', d => this.arrivati(d));
      this.attese.push({ tag: null, righe: [], ok: r => (/^\* (OK|PREAUTH)\b/i.test(r.righe[0] ? r.righe[0].testo : '') ? fine() : fine(new ErroreImap('Il server della PEC non saluta come un server IMAP'))), no: fine });
    });
  }

  /** Chiude tutto con un errore: le attese finiscono. */
  rompi(err) {
    if (this.chiuso) return;
    this.chiuso = true;
    this.errore = err;
    const attese = this.attese;
    this.attese = [];
    for (const a of attese) a.no(err);
    try { this.sock.destroy(); } catch (e) { /* gia' chiuso */ }
  }

  arrivati(d) {
    this.buf = this.buf.length ? Buffer.concat([this.buf, d]) : d;
    if (this.buf.length > this.massimoByte) return this.rompi(new ErroreImap('Risposta troppo grande dal server della PEC'));
    for (;;) {
      const r = this.leggiRisposta();
      if (!r) return;
      this.risposta(r);
    }
  }

  /**
   * Una risposta intera dal buffer: una riga, con i suoi letterali ({n} e poi n byte). {testo, letterali} o null se
   * non e' ancora arrivata tutta.
   */
  leggiRisposta() {
    let pos = 0;
    let testo = '';
    const letterali = [];
    for (;;) {
      const fine = this.buf.indexOf(CRLF, pos);
      if (fine < 0) return null;
      const riga = this.buf.slice(pos, fine).toString('latin1');
      const m = /\{(\d+)\}$/.exec(riga);
      if (!m) {
        testo += riga;
        this.buf = this.buf.slice(fine + 2);
        return { testo, letterali };
      }
      const n = Number(m[1]);
      const inizio = fine + 2;
      if (this.buf.length < inizio + n) return null;
      letterali.push(this.buf.slice(inizio, inizio + n));
      testo += riga.slice(0, m.index) + '{' + (letterali.length - 1) + '}';
      pos = inizio + n;
    }
  }

  risposta(r) {
    const a = this.attese[0];
    if (!a) return;
    if (a.tag === null) {
      // Il saluto.
      this.attese.shift();
      a.righe.push(r);
      return a.ok(a);
    }
    if (r.testo.startsWith(a.tag + ' ')) {
      this.attese.shift();
      const resto = r.testo.slice(a.tag.length + 1);
      if (/^OK\b/i.test(resto)) return a.ok({ righe: a.righe, fine: resto });
      return a.no(new ErroreImap(a.errore(resto)));
    }
    a.righe.push(r);
  }

  /** Un comando: {righe, fine}. errore(testo): la frase se il server dice NO o BAD (il comando non c'e' dentro). */
  comando(cmd, errore) {
    if (this.chiuso) return Promise.reject(this.errore || new ErroreImap('Connessione chiusa'));
    const tag = 'W' + (++this.n);
    return new Promise((ok, no) => {
      this.attese.push({ tag, righe: [], ok, no, errore: errore || (t => 'Il server della PEC ha risposto: ' + pulisci(t)) });
      this.sock.write(tag + ' ' + cmd + '\r\n');
    });
  }

  async login(utente, password) {
    await this.comando('LOGIN ' + quotata(utente) + ' ' + quotata(password), t => (/AUTHENTICATIONFAILED|AUTHORIZATIONFAILED|invalid|password|credential|fail/i.test(t)
      ? 'La PEC non accetta indirizzo e password' : 'La PEC non fa entrare: ' + pulisci(t)));
  }

  /** SELECT della posta in arrivo: {uidvalidity, esistono}. */
  async apri(cartella) {
    const r = await this.comando('EXAMINE ' + quotata(cartella || 'INBOX'));
    let uidvalidity = '';
    let esistono = 0;
    for (const x of r.righe) {
      const v = /\[UIDVALIDITY (\d+)\]/i.exec(x.testo);
      if (v) uidvalidity = v[1];
      const e = /^\* (\d+) EXISTS/i.exec(x.testo);
      if (e) esistono = Number(e[1]);
    }
    return { uidvalidity, esistono };
  }

  /** UID SEARCH: gli UID, in ordine. criterio: 'SINCE 1-Jan-2025' o 'UID 41:*'. */
  async cerca(criterio) {
    const r = await this.comando('UID SEARCH ' + criterio);
    const uid = [];
    for (const x of r.righe) {
      const m = /^\* SEARCH\b(.*)$/i.exec(x.testo);
      if (m) for (const n of m[1].trim().split(/\s+/)) if (/^\d+$/.test(n)) uid.push(Number(n));
    }
    return uid.sort((a, b) => a - b);
  }

  /** Quanto pesa ogni messaggio: {uid: byte}. */
  async pesi(uid) {
    if (!uid.length) return {};
    const r = await this.comando('UID FETCH ' + uid.join(',') + ' (UID RFC822.SIZE)');
    const out = {};
    for (const x of r.righe) {
      const u = /\bUID (\d+)/i.exec(x.testo);
      const s = /\bRFC822\.SIZE (\d+)/i.exec(x.testo);
      if (u && s) out[Number(u[1])] = Number(s[1]);
    }
    return out;
  }

  /** Il messaggio intero (senza segnarlo come letto), o null se non c'e' piu'. */
  async messaggio(uid) {
    const r = await this.comando('UID FETCH ' + Number(uid) + ' (UID BODY.PEEK[])');
    for (const x of r.righe) {
      if (/\bFETCH\b/i.test(x.testo) && /BODY\[\]\s*\{0\}/i.test(x.testo) && x.letterali.length) return x.letterali[0];
    }
    return null;
  }

  async esci() {
    try { await this.comando('LOGOUT'); } catch (e) { /* si chiude lo stesso */ }
    this.chiudi();
  }

  chiudi() {
    this.chiuso = true;
    try { if (this.sock) this.sock.destroy(); } catch (e) { /* gia' chiuso */ }
  }
}

/** Le risposte del server, corte e senza caratteri strani (finiscono nelle Impostazioni). */
function pulisci(t) {
  return String(t || '').replace(/^(NO|BAD)\s+/i, '').replace(/\[[A-Z-]+\]\s*/g, '').replace(/[^\x20-\x7E -ÿ]/g, '').slice(0, 160).trim();
}

function spiegaErrore(err, host) {
  const c = err && err.code;
  if (c === 'ENOTFOUND' || c === 'EAI_AGAIN') return 'Il server della PEC ' + host + ' non si trova: controlla il nome';
  if (c === 'ECONNREFUSED') return 'Il server della PEC rifiuta la connessione: controlla server e porta';
  if (c === 'ETIMEDOUT' || c === 'ENETUNREACH' || c === 'EHOSTUNREACH') return 'Il server della PEC non si raggiunge';
  if (c && /CERT|SELF_SIGNED|UNABLE_TO_VERIFY/i.test(c)) return 'Il certificato del server della PEC non è valido';
  return 'Collegamento alla PEC non riuscito' + (c ? ' (' + c + ')' : '');
}

module.exports = { Imap, ErroreImap, quotata, dataImap, pulisci };
