/*
 * Gli acquisti dalla PEC (02/12/2026, docs/gestionale/invoice.md §5). Andrea: "Per ora dalla PEC, da sola, poi
 * valuteremo anche il canale SDI diretto".
 *
 * Il server apre la casella PEC dello studio (IMAP su TLS, in sola lettura: EXAMINE e BODY.PEEK, i messaggi restano
 * come sono), guarda i messaggi nuovi dal piu' vecchio, prende quelli dello SDI (il messaggio dentro la busta della
 * PEC viene da @pec.fatturapa.it), ne tira fuori la fattura e i metadati e li passa al lettore FatturaPA di sempre.
 * Ogni fattura per lo studio diventa una fattura ricevuta (come "Importa XML" con le scelte di base); le notifiche
 * vanno nella finestra Notifiche SdI. Il resto della posta non si guarda.
 *
 * La password sta solo nel file pec-accesso della cartella dei dati (permessi 600): mai nel database, nel foglio, nel
 * registro, nelle copie, nelle risposte, nei log.
 */
'use strict';

const fs = require('node:fs');
const path = require('node:path');
const { Rifiuto, testo, adesso, istante, adessoMs, dataOraIso, oggi } = require('../utili');
const { leggiFatturePA } = require('../fatturapa');
const { Imap, dataImap } = require('../pec/imap');
const { leggiMessaggio, indirizzoDi } = require('../pec/mime');

const SERVER_NOTI = [
  { nome: 'Aruba', server: 'imaps.pec.aruba.it', porta: 993 },
  { nome: 'Legalmail', server: 'mbox.cert.legalmail.it', porta: 993 },
];
const MASSIMO_MESSAGGI = 20;
const MASSIMO_BYTE = 15 * 1024 * 1024;
const PAUSA_DOPO_ERRORE = 60 * 60 * 1000;
// Come nel ritorno dell'XML (ritorno.js): le autofatture e le integrazioni non si importano.
const AUTOFATTURE = ['TD16', 'TD17', 'TD18', 'TD19', 'TD20', 'TD21', 'TD29'];
const chiavePiva = v => testo(v).toUpperCase().replace(/[\s.\-]/g, '').replace(/^IT(?=\d{11}$)/, '');
/** Il mittente dei messaggi dello SDI (dentro la busta della PEC). */
const DALLO_SDI = /@pec\.fatturapa\.it$/i;

const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
const HOST = /^[A-Za-z0-9]([A-Za-z0-9-]*[A-Za-z0-9])?(\.[A-Za-z0-9]([A-Za-z0-9-]*[A-Za-z0-9])?)+$|^\d{1,3}(\.\d{1,3}){3}$/;

module.exports = {
  // ------------------------------------------------------------------ la password (solo su disco)

  filePec() {
    return this.dati ? path.join(this.dati, 'pec-accesso') : null;
  },

  passwordPec() {
    const f = this.filePec();
    if (!f) return this._passwordPec || '';
    try {
      const x = JSON.parse(fs.readFileSync(f, 'utf8'));
      return typeof x.password === 'string' ? x.password : '';
    } catch (e) {
      return '';
    }
  },

  scriviPasswordPec(password) {
    const f = this.filePec();
    if (!f) { this._passwordPec = password; return; }
    if (!password) { fs.rmSync(f, { force: true }); return; }
    fs.writeFileSync(f, JSON.stringify({ password }) + '\n', { mode: 0o600 });
    try { fs.chmodSync(f, 0o600); } catch (e) { /* Windows */ }
  },

  // ------------------------------------------------------------------ lo stato e le impostazioni

  rigaPec() {
    // La riga c'e' dalla migrazione 017; se qualcuno l'ha tolta (una pulizia a mano) torna spenta.
    let p = this.db.riga('SELECT * FROM pec WHERE id = 1');
    if (!p) {
      this.db.esegui('INSERT OR IGNORE INTO pec (id) VALUES (1)');
      p = this.db.riga('SELECT * FROM pec WHERE id = 1');
    }
    return p;
  },

  /** pec -> {pec: {acceso, indirizzo, server, porta, passwordSalvata, ultimoGiro, esito, errore, nuove, ...}}. */
  pecStato() {
    return { ok: true, pec: this.pecPerApp() };
  },

  pecPerApp() {
    const p = this.rigaPec();
    const noto = SERVER_NOTI.find(s => s.server === p.server);
    return {
      acceso: p.acceso === 1, indirizzo: p.indirizzo, server: p.server, porta: p.porta, fornitore: p.server ? (noto ? noto.nome : 'Altro') : '',
      passwordSalvata: !!this.passwordPec(), ultimoGiro: dataOraIso(p.ultimo_giro), esito: p.esito, errore: p.errore,
      nuove: p.nuove, nuoveTotale: p.nuove_totale, fermoFinoA: dataOraIso(p.fermo_fino_a), serverNoti: SERVER_NOTI,
    };
  },

  /** I valori di un modulo: quelli scritti, o quelli salvati. */
  valoriPec(d) {
    const p = this.rigaPec();
    const x = d || {};
    let server = x.server !== undefined ? testo(x.server).toLowerCase() : p.server;
    let porta = x.porta !== undefined && testo(x.porta) !== '' ? Number(x.porta) : p.porta;
    const noto = SERVER_NOTI.find(s => s.nome.toLowerCase() === testo(x.fornitore).toLowerCase());
    if (noto) { server = noto.server; porta = noto.porta; }
    const indirizzo = x.indirizzo !== undefined ? testo(x.indirizzo).toLowerCase() : p.indirizzo;
    const password = x.password !== undefined && x.password !== null && String(x.password) !== '' ? String(x.password) : this.passwordPec();
    if (!EMAIL.test(indirizzo)) throw new Rifiuto('Indirizzo PEC: scrivilo per intero, come studio@pec.it');
    if (!HOST.test(server)) throw new Rifiuto('Server: scrivi il nome del server della PEC, come imaps.pec.aruba.it');
    if (!(Number.isInteger(porta) && porta > 0 && porta < 65536)) throw new Rifiuto('Porta: un numero, di solito 993');
    if (String(password).length > 200 || /[\r\n\0]/.test(password)) throw new Rifiuto('Password: non valida');
    return { indirizzo, server, porta, password };
  },

  /** salvaPec {acceso?, fornitore?, indirizzo?, server?, porta?, password?}. Cambiare casella riparte da capo. */
  salvaPec(d) {
    const p = this.rigaPec();
    const v = this.valoriPec(d);
    const acceso = d.acceso === undefined ? p.acceso === 1 : d.acceso === true || d.acceso === 'si' || d.acceso === 1;
    if (acceso && !v.password) throw new Rifiuto('Scrivi la password della PEC');
    const altraCasella = v.indirizzo !== p.indirizzo || v.server !== p.server;
    if (d.password !== undefined && d.password !== null && String(d.password) !== '') this.scriviPasswordPec(String(d.password));
    const cambi = { indirizzo: v.indirizzo, server: v.server, porta: v.porta, acceso: acceso ? 1 : 0, modificato: adesso() };
    if (altraCasella) Object.assign(cambi, { uidvalidity: '', ultimo_uid: 0, esito: '', errore: '', nuove: 0, fermo_fino_a: '' });
    // Riaccesa o con la password nuova: la pausa dopo un errore non vale piu'.
    if (acceso && (p.acceso !== 1 || d.password)) Object.assign(cambi, { fermo_fino_a: '', errore: '' });
    this.aggiorna('pec', 1, cambi, 'id', acceso ? 'PEC collegata' : 'PEC spenta');
    return { ok: true, pec: this.pecPerApp() };
  },

  /** scollegaPec: si spegne, la password si cancella, si dimentica dove era arrivata. */
  scollegaPec() {
    this.scriviPasswordPec('');
    this.aggiorna('pec', 1, { acceso: 0, uidvalidity: '', ultimo_uid: 0, esito: '', errore: '', nuove: 0, fermo_fino_a: '', modificato: adesso() }, 'id', 'PEC scollegata');
    return { ok: true, pec: this.pecPerApp() };
  },

  /** Una connessione IMAP (in chiaro solo verso il server finto delle prove, solo con --prova). */
  imapPec(v) {
    const inChiaro = !!this.prova && (v.server === '127.0.0.1' || v.server === 'localhost');
    return new Imap({ host: v.server, porta: v.porta, tls: !inChiaro, attesaMs: this.prova ? 5000 : 30000 });
  },

  /** provaPec {fornitore?, indirizzo?, server?, porta?, password?}: entra, guarda la posta in arrivo, esce. Non salva niente. */
  async provaPec(d) {
    const v = this.valoriPec(d);
    if (!v.password) throw new Rifiuto('Scrivi la password della PEC');
    const imap = this.imapPec(v);
    try {
      await imap.connetti();
      await imap.login(v.indirizzo, v.password);
      const c = await imap.apri('INBOX');
      await imap.esci();
      return { ok: true, testo: 'Collegata: ' + c.esistono + (c.esistono === 1 ? ' messaggio' : ' messaggi') + ' nella posta in arrivo' };
    } catch (err) {
      imap.chiudi();
      throw new Rifiuto(err.message);
    }
  },

  /** controllaPec: un giro adesso (anche se in pausa dopo un errore). */
  async controllaPec() {
    const p = this.rigaPec();
    if (p.acceso !== 1) throw new Rifiuto('La PEC non è collegata: accendila in Invoice › Impostazioni');
    const r = await this.giroPec({ subito: true });
    if (r.errore) throw new Rifiuto(r.errore);
    const frase = r.nuove ? r.nuove + (r.nuove === 1 ? ' fattura nuova' : ' fatture nuove') : 'Nessuna fattura nuova';
    const altri = r.altri === 1 ? ' · 1 messaggio non dello SDI lasciato stare' : r.altri ? ' · ' + r.altri + ' messaggi non dello SDI lasciati stare' : '';
    return { ok: true, nuove: r.nuove, notifiche: r.notifiche, testo: frase + altri, pec: this.pecPerApp() };
  },

  // ------------------------------------------------------------------ il giro

  /**
   * Un giro: i messaggi nuovi (al massimo 20, fino a 15 MB), dal piu' vecchio. Si ricorda l'ultimo UID dopo ogni
   * messaggio. Un errore ferma il giro per un'ora. {nuove, notifiche, letti, altri, errore?, motivo?}.
   */
  async giroPec(opzioni) {
    const o = opzioni || {};
    if (this.giroPecInCorso) return { nuove: 0, notifiche: 0, letti: 0, altri: 0, motivo: 'giro già in corso' };
    const p = this.rigaPec();
    if (p.acceso !== 1) return { nuove: 0, notifiche: 0, letti: 0, altri: 0, motivo: 'spenta' };
    // Invoice spenta in Amministrazione › Funzioni: la casella non si legge (i dati e la password restano).
    if (this.moduliSpenti().indexOf('fatturazione') >= 0) return { nuove: 0, notifiche: 0, letti: 0, altri: 0, motivo: 'funzione spenta' };
    if (!o.subito && p.fermo_fino_a && p.fermo_fino_a > adesso()) return { nuove: 0, notifiche: 0, letti: 0, altri: 0, motivo: 'in pausa' };
    const password = this.passwordPec();
    if (!password) return this.erroreGiroPec('Manca la password della PEC: scrivila di nuovo in Invoice › Impostazioni');
    this.giroPecInCorso = true;
    const v = { indirizzo: p.indirizzo, server: p.server, porta: p.porta };
    const imap = this.imapPec(v);
    const conto = { nuove: 0, notifiche: 0, letti: 0, altri: 0 };
    try {
      await imap.connetti();
      await imap.login(v.indirizzo, password);
      const c = await imap.apri('INBOX');
      let ultimo = p.ultimo_uid;
      if (!c.uidvalidity || c.uidvalidity !== p.uidvalidity) {
        // La casella e' nuova (o il server ha rinumerato): si riparte dal 1 gennaio dell'anno prima.
        ultimo = 0;
        this.db.esegui('UPDATE pec SET uidvalidity = ?, ultimo_uid = 0 WHERE id = 1', c.uidvalidity);
      }
      const anno = Number(oggi().slice(0, 4)) - 1;
      const uid = (ultimo ? await imap.cerca('UID ' + (ultimo + 1) + ':*') : await imap.cerca('SINCE ' + dataImap(anno + '-01-01')))
        .filter(u => u > ultimo).slice(0, MASSIMO_MESSAGGI);
      const pesi = await imap.pesi(uid);
      for (const u of uid) {
        if (!(pesi[u] > MASSIMO_BYTE)) {
          const buf = await imap.messaggio(u);
          if (buf) {
            conto.letti++;
            const r = this.db.transazione(() => this.messaggioPec(buf));
            if (r.sdi) { conto.nuove += r.nuove; conto.notifiche += r.notifiche; } else conto.altri++;
          }
        } else conto.altri++;
        this.db.esegui('UPDATE pec SET ultimo_uid = ? WHERE id = 1', u);
      }
      await imap.esci();
      const p2 = this.rigaPec();
      this.db.esegui('UPDATE pec SET ultimo_giro = ?, esito = ?, errore = \'\', nuove = ?, nuove_totale = ?, fermo_fino_a = \'\' WHERE id = 1',
        adesso(), 'ok', conto.nuove, p2.nuove_totale + conto.nuove);
      if (conto.nuove || conto.notifiche) {
        this.registraAccesso({ azione: 'giroPec', disp: 'nas', dispNome: 'PEC', app: 'server' }, 'ok: ' + conto.nuove + ' fatture, ' + conto.notifiche + ' notifiche', null);
        if (conto.nuove) this.aggiornaProposte();
      }
      return conto;
    } catch (err) {
      imap.chiudi();
      return Object.assign(conto, this.erroreGiroPec(err instanceof Rifiuto || /PEC|server/i.test(err.message) ? err.message : 'Errore nella lettura della PEC: ' + err.message));
    } finally {
      this.giroPecInCorso = false;
    }
  },

  /** Un errore del giro: si scrive (Impostazioni, Dashboard), una riga negli Accessi, pausa di un'ora. */
  erroreGiroPec(frase) {
    const fermo = istante(new Date(adessoMs() + PAUSA_DOPO_ERRORE));
    this.db.esegui('UPDATE pec SET ultimo_giro = ?, esito = ?, errore = ?, nuove = 0, fermo_fino_a = ? WHERE id = 1', adesso(), 'errore', testo(frase).slice(0, 300), fermo);
    this.registraAccesso({ azione: 'giroPec', disp: 'nas', dispNome: 'PEC', app: 'server' }, 'errore', null);
    return { nuove: 0, notifiche: 0, letti: 0, altri: 0, errore: frase };
  },

  /**
   * Un messaggio della casella: se dentro c'e' un messaggio dello SDI, fatture e notifiche. {sdi, nuove, notifiche}.
   * Si chiama dentro una transazione.
   */
  messaggioPec(buf) {
    const m = leggiMessaggio(buf);
    // Lo SDI e' il mittente del messaggio dentro la busta (postacert.eml), non della busta.
    const dalloSdi = new Set(m.messaggi.map((x, i) => (DALLO_SDI.test(indirizzoDi(x.da)) ? i : -1)).filter(i => i >= 0));
    const file = m.allegati.filter(a => dalloSdi.has(a.dentro) && /\.(xml|p7m|zip)$/i.test(a.nome) && !/^daticert\.xml$/i.test(a.nome))
      .map(a => ({ nome: a.nome, dati: a.dati }));
    if (!dalloSdi.size || !file.length) return { sdi: false, nuove: 0, notifiche: 0 };
    const quando = this.quandoDelMessaggio(m.messaggi[[...dalloSdi][0]]);
    return Object.assign({ sdi: true }, this.importaDallaPec(file, quando));
  },

  quandoDelMessaggio(x) {
    const d = new Date(x && x.data);
    return isNaN(d.getTime()) ? adesso() : istante(d);
  },

  /** I file dello SDI di un messaggio: le fatture per lo studio diventano ricevute, le notifiche si scrivono. */
  importaDallaPec(file, quando) {
    const { documenti } = leggiFatturePA(file, { metadati: true });
    const studio = this.identitaStudio();
    const metadati = documenti.filter(x => x.genere === 'metadati');
    const out = { nuove: 0, notifiche: 0 };
    for (const doc of documenti.filter(x => x.genere === 'fattura')) {
      if (AUTOFATTURE.indexOf(doc.tipoDocumento) >= 0) continue;
      const perLoStudio = chiavePiva(doc.cessionario.partitaIva) === studio.piva || (studio.cf && testo(doc.cessionario.codiceFiscale).toUpperCase() === studio.cf);
      const dalloStudio = chiavePiva(doc.cedente.partitaIva) === studio.piva;
      if (!perLoStudio || dalloStudio) continue;
      const p = this.propostaRicevuta(doc, new Map());
      if (p.proposta.azione === 'gia') continue;
      const scelte = { categoria: p.proposta.categoria };
      if (p.proposta.idIncarico) Object.assign(scelte, { idIncarico: p.proposta.idIncarico });
      const r = this.creaRicevutaDaXml(doc, scelte, doc.originale);
      if (!r) continue;
      this.db.esegui('UPDATE fatture_ricevute SET arrivata_da = \'pec\', arrivata_il = ? WHERE id = ?', quando, r.id);
      const mt = metadati.find(x => x.nomeFileFattura === doc.nomeFile) || metadati[0] || {};
      this.registraNotifica({ codice: 'RIC', esito: '', nomeFile: doc.nomeFile, nomeFileFattura: doc.nomeFile, identificativoSdi: mt.identificativoSdi || '', quando, testo: '' },
        { verso: 'acquisto', idFattura: null, idRicevuta: r.id }, 'pec', doc.originale);
      out.nuove++;
    }
    for (const doc of documenti.filter(x => x.genere === 'esito' || x.genere === 'notifica')) {
      const destino = this.destinoNotifica(doc);
      if (!destino) continue;
      if (doc.genere === 'esito' && destino.idFattura) this.applicaEsito({ doc, proposta: null }, { idFattura: destino.idFattura }, new Map());
      if (this.registraNotifica(Object.assign({}, doc, { quando: doc.quando || quando }), destino, 'pec', doc.originale)) out.notifiche++;
    }
    return out;
  },

  /** Per la Dashboard del titolare: la PEC in errore. null se va bene (o e' spenta). */
  avvisoPec() {
    const p = this.rigaPec();
    if (!p || p.acceso !== 1 || p.esito !== 'errore') return null;
    return { errore: p.errore, dal: dataOraIso(p.ultimo_giro) };
  },
};
