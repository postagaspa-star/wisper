/*
 * Wisper Ufficio: l'interfaccia (docs/gestionale/fase1-schermate.md, docs/aspetto.md).
 *
 * Si entra con email e password (la pagina di accesso), poi la barra laterale
 * con le voci che il proprio ruolo può vedere, nell'ordine delle specifiche:
 * Dashboard (la casa: cosa fare adesso), Clienti e fornitori, Progetti e
 * commesse, Rapportini, Fatturazione (la vecchia Fine mese), Amministrazione.
 *
 * Tutto quello che si vede viene dal server, e ogni modifica va al server
 * subito: i conti e i permessi li decide lui, qui si mostrano. Le pagine dei
 * moduli stanno in clienti.js, commesse.js e amministrazione.js; qui ci sono
 * la navigazione, la Dashboard, i rapportini e la fatturazione. Durante la visita
 * guidata le stesse pagine girano sui dati di esempio (esempio.js).
 */
(function () {
  'use strict';

  const C = window.WisperConti;
  const D = window.WisperDocumenti;
  const R = window.WisperRegole;
  const B = window.WisperBase;
  const Api = window.WisperApi;
  const Visita = window.WisperVisita;
  const Esempio = window.WisperEsempio;
  const RA = window.WisperRegoleAttivita;
  const RO = window.WisperRegoleOreSpese;
  const K7 = window.WisperRegoleComunicazioni;
  const Q8 = window.WisperRegoleFase8;
  const RP = window.WisperRegoleProgetti;
  // 12/11/2026: i km da proporre nel lavoro (dal luogo del lavoro, docs/gestionale/km.md).
  const RK = window.WisperRegoleKm;
  const RI = window.WisperRegoleInvio;
  // 06/11/2026: il rapportino con più lavori (raggruppare, stati senza firma, invio diviso per destinatario).
  const RL = window.WisperRegoleLavori;
  const RSV = window.WisperRegoleServizi;
  // 1.8.0 (invoice.md §1): le righe del lavoro (Codice, Prodotto o servizio, Q.tà, Unitario, Tot. IE, Tot. IC).
  const RRi = window.WisperRegoleRighe;
  const { $, h, aggiungi, svuota, icona, tondo, iniziali, stato, avviso, lavora, finestra, conferma, apriMenu, chiudiMenu,
    campo, conSuffisso, selezione, segmenti, cerca, riga, quadrato, segnaposto } = B;

  // ======================================================================= stato

  const meseDiOggi = () => C.oggiIso().slice(0, 7);
  const filtriRapportini = f => Object.assign({ testo: '', mese: meseDiOggi(), quali: 'tutti', stato: '', chi: '', cliente: '', commessa: '', a: '' }, f || {});
  const filtriCommesse = f => Object.assign({ testo: '', stato: 'APERTA', cliente: '', ritardo: false, responsabile: '' }, f || {});

  function leggiLato() {
    try { return localStorage.getItem('wisper-lato') === 'chiuso'; } catch (e) { return false; }
  }

  const S = {
    // null = non lo so ancora; false = serve l'accesso; true = dentro.
    entrato: null,
    erroreAccesso: '',
    uscito: false,
    // La pagina di accesso: '' o 'qr' = il codice per il telefono, 'password' = il modulo con email e password.
    modoAccesso: '',
    caricato: false,
    erroreLettura: '',
    io: null,
    ana: anaVuota(),
    rapportini: [],
    ultimaLettura: null,
    dash: null,
    dashErrore: '',
    mese: meseDiOggi(),
    filtri: filtriRapportini(),
    scelti: new Set(),
    aperto: null,
    // Il lavoro aperto nel pannello del rapportino (null = nessuno, o il rapportino dalla sua riga).
    lavoroAperto: null,
    apriDopo: null,
    filtriCommesse: filtriCommesse(),
    filtriSoggetti: { tipo: 'clienti', testo: '', archiviati: false },
    schedaCommessa: {},
    schedaSoggetto: {},
    esempio: null,
    veri: null,
    latoChiuso: leggiLato(),
  };

  function anaVuota() {
    return { soggetti: [], clienti: [], fornitori: [], commesse: [], progetti: null, referenti: [], sedi: [], prestazioni: [], utenti: [], numerazioni: [], gruppi: [], impostazioni: {} };
  }

  /** I permessi di chi è entrato. */
  const perm = () => (S.io && S.io.permessi) || {};
  const puo = (modulo, minimo) => R.puo(perm(), modulo, minimo);
  const soldi = () => puo('costi');
  /** Le funzioni spente dello studio (io.interfaccia.funzioniSpente, accordo progetti.md §5): tutte si possono spegnere. */
  const spente = () => (S.io && S.io.interfaccia && Array.isArray(S.io.interfaccia.funzioniSpente) ? S.io.interfaccia.funzioniSpente : []);
  const funzioneAccesa = modulo => spente().indexOf(modulo) < 0;
  const eTitolare = () => !!(S.io && S.io.utente && S.io.utente.ruolo === 'titolare');
  /** La funzione Progetti è accesa e il server li conosce: il rapportino chiede il progetto (progetti.md §4.6). */
  const progettiAccesi = () => Array.isArray(S.ana.progetti) && funzioneAccesa('progetti') && funzioneAccesa('commesse');

  // ======================================================================= rete

  /** Le chiamate: al server (tramite il programma), oppure ai dati di esempio durante la visita. */
  const copia = o => JSON.parse(JSON.stringify(o));

  function daEsempio(metodo, percorso, corpo) {
    const r = copia(Esempio.gestisci(S.esempio, metodo, percorso, corpo || {}));
    if (r && r.ok === false) {
      const e = new Error(r.errore || 'Non si può');
      e.permesso = r.permesso;
      e.dati = r;
      return Promise.reject(e);
    }
    return Promise.resolve(r);
  }

  /** Accesso scaduto o revocato: si torna alla pagina di accesso (i dati restano dove sono). */
  function errore(e, scrittura) {
    if (e && e.accesso === false && !S.esempio) {
      S.entrato = false;
      S.uscito = true;
      chiudiPannello(true);
      document.querySelectorAll('.velo').forEach(x => x.remove());
      mostra();
    } else if (e && e.rete && scrittura && !(e.dati && e.dati.porta)) {
      // Le risposte "riprova" della porta Google hanno già le parole giuste ("Il server dello studio non risponde
      // dalle 10:42"): restano come sono. Riprovando, il programma rimanda la stessa scrittura con lo stesso id.
      e.message = 'Serve la rete per salvare: riprova quando c\'è';
    }
    throw e;
  }

  const Rete = {
    get(percorso) {
      if (S.esempio && percorso.indexOf('/server/') === 0) return daEsempio('GET', percorso);
      return Api.get(percorso).catch(e => errore(e, false));
    },
    post(percorso, corpo) {
      if (S.esempio) {
        if (percorso.indexOf('/server/') === 0) return daEsempio('POST', percorso, corpo);
        if (percorso === '/locale/pdf') return Promise.resolve({ ok: true, percorso: '', nome: 'esempio.pdf', base64: '' });
        if (percorso === '/locale/scegli-file' || percorso === '/locale/salva-file') return Promise.resolve({ ok: false });
      }
      return Api.post(percorso, corpo).catch(e => errore(e, percorso.indexOf('/server/') === 0));
    },
  };

  // ======================================================================= dati

  /**
   * Le anagrafiche come le manda il server: clienti e fornitori diventano
   * un'anagrafica sola (soggetti), come nel database; "clienti" resta per le
   * pagine dei rapportini e delle commesse.
   */
  function normalizzaAna(ana) {
    const a = ana || {};
    const perId = new Map();
    const metti = (lista, chiave) => (lista || []).forEach(x => {
      const s = Object.assign({}, perId.get(x.id) || {}, x);
      if (s[chiave] === undefined || s[chiave] === null) s[chiave] = true;
      if (s.cliente === undefined) s.cliente = false;
      if (s.fornitore === undefined) s.fornitore = false;
      s.cliente = !!s.cliente;
      s.fornitore = !!s.fornitore;
      s.archiviato = !!s.archiviato;
      if (!Array.isArray(s.alias)) s.alias = R.aliasDi(s);
      perId.set(x.id, s);
    });
    metti(a.clienti, 'cliente');
    metti(a.fornitori, 'fornitore');
    const soggetti = Array.from(perId.values());
    return {
      soggetti,
      clienti: soggetti.filter(s => s.cliente),
      fornitori: soggetti.filter(s => s.fornitore),
      commesse: (a.commesse || []).map(m => Object.assign({ persone: [], archiviata: false, modello: false }, m, { archiviata: !!m.archiviata, modello: !!m.modello, persone: m.persone || [] })),
      referenti: a.referenti || [],
      sedi: a.sedi || [],
      prestazioni: a.prestazioni || [],
      utenti: a.utenti || [],
      numerazioni: a.numerazioni || [],
      gruppi: a.gruppi || [],
      impostazioni: conLogoDaIo(a.impostazioni || {}),
      // Fase 6 (§17.2): i mezzi e i miei strumenti con l'ultima taratura (per il rapportino), solo con mezzi ≥ 1.
      mezzi: a.mezzi || [],
      mieiStrumenti: a.mieiStrumenti || [],
      // 03/11/2026 (progetti.md): i progetti delle commesse; null = un server che non li conosce ancora.
      progetti: Array.isArray(a.progetti) ? a.progetti : null,
    };
  }

  /**
   * Fase 8 (§9.3): il logo e la riga in fondo ai PDF. A chi non riceve quelle impostazioni (l'esterno ne ha poche) le dà
   * "io" (logo, pdfLogo, pdfPiede): così anche i suoi rapportini escono col logo. Chi le riceve resta com'è.
   */
  function conLogoDaIo(imp) {
    const i = (S.io && S.io.interfaccia) || {};
    if (imp.STUDIO_LOGO !== undefined || !i.logo) return imp;
    // 06/11/2026: anche il nome accanto al logo (PDF_NOME, di base sì; il server lo manda come pdfNome).
    return Object.assign({}, imp, { STUDIO_LOGO: i.logo, PDF_LOGO: i.pdfLogo !== false, PDF_NOME: imp.PDF_NOME !== undefined ? imp.PDF_NOME : i.pdfNome !== false,
      PDF_PIEDE: imp.PDF_PIEDE !== undefined ? imp.PDF_PIEDE : (i.pdfPiede || '') });
  }

  async function caricaAnagrafiche() {
    S.ana = normalizzaAna(await Rete.get('/server/anagrafiche?archiviati=1'));
  }
  const ricaricaAnagrafiche = caricaAnagrafiche;

  /** Chi sono e cosa posso fare: si rilegge a ogni apertura (i permessi possono essere cambiati). */
  async function caricaIo() {
    const ris = await Rete.get('/server/io');
    S.io = { utente: ris.utente || {}, permessi: ris.permessi || {}, titolare: ris.titolare || '', ragioneSociale: ris.ragioneSociale || '', interfaccia: ris.interfaccia || {} };
  }

  async function caricaDashboard() {
    if (!puo('dashboard')) return;
    try {
      const [dash] = await Promise.all([Rete.get('/server/dashboard'),
        // Fase 5: per il collaboratore il numerino di Ticket conta anche i suoi (conteggi.miei).
        S.io && S.io.utente && S.io.utente.ruolo === 'collaboratore' && puo('ticket') ? Rete.get('/server/tickets?segmento=aperti').then(r => { Ticket.M.miei = (r.conteggi && r.conteggi.miei) || 0; }).catch(() => null) : null]);
      // 07/11/2026: niente più Ore; un server di prima manda ancora le voci del timer e delle ore respinte.
      S.dash = R.dashSenzaOre(dash);
      S.dashErrore = '';
      if (S.caricato) disegnaLato();
    } catch (e) {
      if (e.accesso === false) return;
      S.dashErrore = e.message || String(e);
    }
  }

  /** Avvio: il programma sa se su questo computer si è già entrati. */
  async function carica(silenzioso) {
    if (S.esempio) return;
    const st = await Api.get('/locale/stato').catch(() => ({ entrato: false, rete: true }));
    S.locale = st;
    S.versione = st.versione;
    S.aggiornamento = st.aggiornamento || null;
    mostraAggiornamento();
    // 13/11/2026: dopo un aggiornamento lo si dice una volta ("ora hai la 1.4.2"), così si sa che è andato.
    try {
      const prima = localStorage.getItem('wisper-versione');
      if (S.versione && prima && prima !== S.versione) avviso('Wisper Ufficio aggiornato: ora hai la versione ' + S.versione, false, 6000);
      if (S.versione) localStorage.setItem('wisper-versione', S.versione);
    } catch (e) { /* senza memoria non lo dice */ }
    if (st.appenaInstallato && !S.dettoInstallato) {
      S.dettoInstallato = true;
      avviso('Wisper Ufficio è installato: lo trovi in Start e sul Desktop. Il file scaricato si può cancellare.', false, 10000);
    }
    // Aperto col doppio clic sul file dell'email: adesso sa la strada da fuori casa.
    if (st.appenaCollegato) avviso('Collegato: da fuori casa Wisper Ufficio passa da Google', false, 8000);
    if (!st.entrato) {
      S.entrato = false;
      S.caricato = false;
      aggiornaStatoServer();
      mostra();
      return;
    }
    S.entrato = true;
    await leggiTutto(silenzioso);
  }

  async function leggiTutto(silenzioso) {
    S.erroreLettura = '';
    const fatto = await lavora(silenzioso ? 'Rileggo' : 'Leggo i dati', async () => {
      try {
        await caricaIo();
        const voglioRapportini = puo('rapportini') || puo('fatturazione') || puo('commesse');
        const [, rap] = await Promise.all([caricaAnagrafiche(), voglioRapportini ? Rete.get('/server/rapportini') : Promise.resolve({ rapportini: [] })]);
        S.rapportini = rap.rapportini || [];
        S.caricato = true;
        S.ultimaLettura = new Date();
        return true;
      } catch (e) {
        if (e.accesso === false) throw e;
        S.erroreLettura = e.message || String(e);
        S.rete = !!e.rete;
        throw e;
      }
    });
    if (fatto) await caricaDashboard();
    if (fatto) { rileggiPromemoria().then(controllaPromemoria); }
    aggiornaStatoServer();
    if (silenzioso) ridisegna(); else mostra();
    if (fatto && !S.esempio && !visitaVista()) setTimeout(iniziaVisita, 400);
  }

  /**
   * Mette (o rimette) nell'elenco i lavori che il server ha appena restituito. Un rapportino intero ({ id, lavori }, da
   * salvaRapportino e ripristinaRapportino) porta i suoi lavori: quelli che non ci sono più (tolti) escono dall'elenco.
   */
  function accogli(lista) {
    const piatta = [];
    (lista || []).forEach(x => {
      if (!x) return;
      if (!Array.isArray(x.lavori)) { piatta.push(x); return; }
      const vivi = new Set(x.lavori.map(l => l.id || l.idLocale));
      for (let i = S.rapportini.length - 1; i >= 0; i -= 1) {
        const l = S.rapportini[i];
        if (RL.giornataDi(l) === String(x.id) && !vivi.has(l.id || l.idLocale)) S.rapportini.splice(i, 1);
      }
      // L'ordine del rapportino: prima il lavoro 1 (unshift li mette in cima uno alla volta).
      x.lavori.slice().reverse().forEach(l => piatta.push(Object.assign({ idGiornata: x.id, data: x.data, tecnico: x.tecnico }, l)));
    });
    piatta.forEach(r => {
      if (!r) return;
      const i = S.rapportini.findIndex(x => (r.idLocale && x.idLocale === r.idLocale) || (r.id && x.id === r.id));
      if (r.stato === 'ANNULLATO') { if (i >= 0) S.rapportini.splice(i, 1); return; }
      if (i >= 0) S.rapportini[i] = r; else S.rapportini.unshift(r);
    });
    // I numeri della Dashboard cambiano con i rapportini: si rileggono senza fretta.
    caricaDashboard();
    // Fase 3: le spese di un rapportino sono righe di Spese e trasferte.
    Spese.daRileggere();
  }

  const cliente = id => S.ana.soggetti.find(c => c.id === id);
  const commessa = id => S.ana.commesse.find(m => m.id === id);
  const utente = id => S.ana.utenti.find(u => String(u.id) === String(id));
  /** I clienti che si possono scegliere in un rapportino o in una commessa nuova: niente archiviati. */
  const clientiAttivi = () => S.ana.clienti.filter(c => !c.archiviato);
  const trova = chiave => S.rapportini.find(x => x.id === chiave || x.idLocale === chiave);
  const attivi = () => S.rapportini.filter(r => r.stato !== 'ANNULLATO');
  const somma = lista => C.totali(lista).totale;
  const nRapportini = n => n === 1 ? '1 rapportino' : n + ' rapportini';
  const meseMinuscolo = m => C.nomeMese(m).split(' ')[0].toLowerCase();
  const GIORNI = ['dom', 'lun', 'mar', 'mer', 'gio', 'ven', 'sab'];
  const giornoSett = iso => GIORNI[new Date(iso + 'T12:00:00').getDay()];
  const dataBreve = iso => C.data(iso).slice(0, 5);
  const MESI_LUNGHI = ['gennaio', 'febbraio', 'marzo', 'aprile', 'maggio', 'giugno', 'luglio', 'agosto', 'settembre', 'ottobre', 'novembre', 'dicembre'];
  const GIORNI_LUNGHI = ['domenica', 'lunedì', 'martedì', 'mercoledì', 'giovedì', 'venerdì', 'sabato'];
  const dataLunga = iso => { const d = new Date(iso + 'T12:00:00'); return GIORNI_LUNGHI[d.getDay()] + ' ' + d.getDate() + ' ' + MESI_LUNGHI[d.getMonth()]; };

  /**
   * Chi paga un rapportino, cioè a chi si fattura: il suo cliente. Elettrodinamica
   * è un cliente come gli altri (a tariffa fissa); il cliente finale presso cui si
   * lavora per lei non conta. È lo stesso raggruppamento del telefono.
   */
  function chiPaga(r) {
    const c = cliente(r.idCliente) || { nome: r.cliente };
    return {
      chiave: 'c:' + (r.idCliente || C.normalizza(r.cliente)), nome: c.nome, email: c.email || '',
      righe: [R.indirizzoCompleto(c), c.partitaIva ? 'P.IVA ' + c.partitaIva : '', c.email],
    };
  }

  function perChiPaga(lista) {
    const gruppi = new Map();
    lista.forEach(r => {
      const chi = chiPaga(r);
      if (!gruppi.has(chi.chiave)) gruppi.set(chi.chiave, Object.assign(chi, { lista: [] }));
      gruppi.get(chi.chiave).lista.push(r);
    });
    return Array.from(gruppi.values()).sort((a, b) => somma(b.lista) - somma(a.lista));
  }

  /**
   * Il campo A di una finestra d'invio è vuoto: si rileggono i clienti (l'email può essere stata scritta poco fa da un
   * altro computer o dal telefono) e, se adesso c'è e il campo è ancora vuoto, si mette. calcola() -> l'email coi dati nuovi.
   */
  function emailFresca(input, calcola) {
    if (!input || input.value.trim() || S.esempio) return;
    caricaAnagrafiche().then(() => {
      const fresca = calcola();
      if (fresca && !input.value.trim()) input.value = fresca;
    }).catch(() => null);
  }

  /** Dove cercare il cliente di un rapportino per l'email (regole-invio.js): dal suo id, dal nome, dalla commessa. */
  const trovaPerInvio = () => ({
    cliente: id => cliente(id),
    perNome: nome => S.ana.soggetti.find(c => C.normalizza(c.nome) === C.normalizza(nome)),
    commessa: id => commessa(id),
  });

  // (intestatarioRiepilogo con "Vari clienti" tolto il 07/11/2026: l'invio divide i lavori per destinatario, preparaInvio.)

  function periodoDi(lista) {
    const mesi = Array.from(new Set(lista.map(r => String(r.data).slice(0, 7)))).sort();
    if (!mesi.length) return '';
    if (mesi.length === 1) return C.nomeMese(mesi[0]);
    return C.nomeMese(mesi[0]) + ' – ' + C.nomeMese(mesi[mesi.length - 1]);
  }

  // ======================================================================= navigazione

  // 13/11/2026: dopo un riavvio per una versione nuova si torna alla pagina in cui si era (ricordaDoveSono, due minuti).
  try {
    const r = JSON.parse(localStorage.getItem('wisper-riparti') || 'null');
    localStorage.removeItem('wisper-riparti');
    if (r && Date.now() - Number(r.quando) < 120000 && /^#[\w\-\/.%]+$/.test(r.da || '') && !location.hash) history.replaceState(null, '', r.da);
  } catch (e) { /* si riparte dalla Casa */ }

  /** L'indirizzo della pagina: "commesse/26ST044", "amministrazione/utenti/3"... */
  function percorso() {
    return (location.hash || '#dashboard').slice(1) || 'dashboard';
  }

  window.addEventListener('hashchange', () => {
    // 06/12/2026: i gruppi del menu seguono la pagina nuova (aperto il suo, chiusi gli altri).
    S.gruppiAperti = null;
    // Fase 3: entrando in una pagina ore e spese si rileggono (un telefono può averle cambiate).
    Ore.daRileggere();
    Spese.daRileggere();
    // Fase 4: fatture e banche si rileggono entrando (il telefono o un'altra persona possono averle cambiate).
    Fatture.daRileggere();
    Banche.daRileggere();
    // 30/11/2026: anche Fiscalità (spese, pagamenti e tasse, dichiarazione dei redditi).
    Fiscalita.daRileggere();
    // 1.8.0: anche Invoice (vendite, acquisti, preventivi, pro-forma, la PEC).
    Invoice.daRileggere();
    // 08/12/2026: l'anteprima di un documento (pop-up) non resta aperta sulla pagina dopo.
    Fatture.chiudiAnteprima();
    // Fase 5: Documenti e Ticket si rileggono entrando da un'altra voce; i loro pannelli si chiudono cambiando pagina.
    const modulo5 = percorso().split('/')[0];
    if (modulo5 !== S.moduloPrima) { if (modulo5 === 'documenti') Archivio.daRileggere(); if (modulo5 === 'ticket') Ticket.daRileggere(); }
    // Fase 6: le schede delle persone (dati personali e riservati) non restano in memoria fuori dalla loro pagina.
    if (modulo5 !== S.moduloPrima) { Persone.daRileggere(); Mezzi.daRileggere(); Collaboratori.daRileggere(); }
    Persone.chiudiPannello(true);
    // Fase 7: i pannelli della comunicazione e del file dal cliente si chiudono cambiando pagina; entrando si rilegge.
    Comunicazioni.chiudiPannello(true);
    Portale.chiudiPannello(true);
    if (modulo5 !== S.moduloPrima) { if (modulo5 === 'comunicazioni') Comunicazioni.daRileggere(); if (modulo5 === 'portale') Portale.daRileggere(); }
    // Fase 8: il pannello del collegamento si chiude cambiando pagina; entrando in Integrazioni si rilegge lo stato vero.
    if (percorso().split('/')[0] !== 'integrazioni') Integrazioni.chiudiPannello(true);
    if (percorso() !== 'amministrazione/controlli' && W.Sistema8) W.Sistema8.chiudiPannello(true);
    if (modulo5 !== S.moduloPrima && modulo5 === 'integrazioni') Integrazioni.daRileggere();
    // 03/11/2026: i progetti si rileggono entrando (quanti rapportini e quante ore li conta il server).
    if (modulo5 !== S.moduloPrima && modulo5 === 'progetti') Progetti.daRileggere();
    S.moduloPrima = modulo5;
    Archivio.M.aperto = null;
    Ticket.M.aperto = null;
    Ticket.M.contrattoAperto = null;
    mostra();
    const nome = percorso().split('/')[0];
    if (nome === 'rapportini') Visita.azione('nav-rapportini');
    // 08/12/2026: la visita va avanti quando si arriva su Parcelle pro-forma.
    if (percorso() === 'invoice/proforma') Visita.azione('nav-proforma');
  });

  /** Cambio di pagina: si chiude il pannello e si ridisegna da capo. */
  function mostra() {
    chiudiPannello(true);
    document.querySelectorAll('.pannello').forEach(p => p.remove());
    disegnaPagina(true);
    $('#principale').scrollTop = 0;
  }

  /** Dopo un'azione: la stessa pagina coi dati nuovi, il pannello resta aperto. */
  function ridisegna() {
    const scorri = $('#principale').scrollTop;
    disegnaPagina();
    $('#principale').scrollTop = scorri;
    if (S.aperto) disegnaPannello();
  }

  function vai(hash) {
    if (location.hash === hash) mostra(); else location.hash = hash;
  }

  /** Dove porta una riga della Dashboard (o un numero): l'elenco giusto, già filtrato. */
  function vaiA(collegamento) {
    const c = collegamento || {};
    if (c.pagina === 'nuovoRapportino') { moduloRapportino(null, { data: c.data }); return; }
    const d = R.destinazione(c);
    let f = d.filtro;
    // I giorni senza rapportino: si scrive quello del giorno più recente che manca.
    if (d.hash === '#rapportini' && f && f.senzaRapportino && puo('rapportini', 2)) {
      const giorni = ((S.dash && S.dash.numeri && S.dash.numeri.giorniSenzaRapportino) || []).slice().sort();
      if (giorni.length) { moduloRapportino(null, { data: giorni[giorni.length - 1] }); return; }
    }
    if (d.hash === '#commesse') S.filtriCommesse = filtriCommesse(f || {});
    if (c.pagina === 'commessa' && f && f.sezione) S.schedaCommessa[c.id] = f.sezione;
    // Rapportini ha i segmenti Rapportini · Da approvare. Dal 07/11/2026 niente Ore: i collegamenti di prima col segmento
    // "ore" (ore della settimana, timer) aprono i Rapportini senza filtri; "N cose respinte" apre i rapportini respinti
    // (il server nuovo lo manda già così: segmento "rapportini", stato "respinta").
    if (d.hash === '#rapportini' && f && f.segmento === 'daApprovare') {
      S.filtroOre = { segmento: 'daApprovare' };
      vai(d.hash);
      return;
    }
    if (d.hash === '#rapportini' && f && f.segmento === 'ore') f = f.stato === 'respinta' ? { stato: 'respinta' } : null;
    if (d.hash === '#rapportini') Ore.M.segmento = 'rapportini';
    if (d.hash === '#spese') S.filtroSpese = f ? Object.assign({}, f, c.id ? { id: c.id } : {}) : null;
    if (d.hash === '#rapportini') {
      const x = f || {};
      // "stato": BOZZA (e il FIRMATO di prima) è il segmento Da inviare; gli altri stati una pillola col filtro. Di tutti
      // i mesi. Dal 06/11/2026 niente firma: i collegamenti vecchi a "firmare" portano a Da inviare; "a" = fino a quel giorno.
      const daInviare = x.quali === 'inviare' || x.quali === 'firmare' || x.stato === 'BOZZA' || x.stato === 'FIRMATO';
      const quali = daInviare ? 'inviare' : (x.quali === 'fatturare' ? 'fatturare' : 'tutti');
      S.filtri = filtriRapportini({ quali, stato: x.stato && !daInviare ? x.stato : '',
        mese: x.stato || daInviare || x.a ? '' : (x.mese !== undefined ? x.mese : meseDiOggi()),
        cliente: x.idCliente || x.cliente || '', commessa: x.idCommessa || x.commessa || '', a: x.a || '' });
      S.scelti.clear();
      S.apriDopo = x.apri || x.id || null;
    }
    // Fase 4: Fatturazione (fatture da aprire, filtri) e Banche e scadenze (giorno, proposte, conto).
    if (d.hash.indexOf('#fatturazione') === 0) S.filtroFatture = f ? Object.assign({}, f) : null;
    if (d.hash.indexOf('#banche') === 0) S.filtroBanche = f ? Object.assign({}, f) : null;
    if (d.hash.indexOf('#fiscalita') === 0) S.filtroFiscalita = f ? Object.assign({}, f) : null;
    // 1.8.0: Invoice (anno, stato, soggetto delle quattro pagine con l'elenco).
    if (d.hash.indexOf('#invoice') === 0) S.filtroInvoice = f ? Object.assign({}, f) : null;
    if (d.hash === '#clienti' && f) S.filtriSoggetti = Object.assign({ tipo: 'clienti', testo: '', archiviati: false }, f);
    // Fase 5: una scadenza senza il permesso dei documenti (una visita di un contratto) si apre sulla pagina dove si è.
    if (c.pagina === 'scadenza' && !puo('documenti')) { Archivio.apriScadenza(c.id); return; }
    if (d.hash.indexOf('#documenti') === 0) S.filtroDocumenti = f ? Object.assign({}, f) : null;
    if (d.hash.indexOf('#ticket') === 0) S.filtroTicket = f ? Object.assign({}, f) : null;
    // Fase 6: persone, mezzi, collaboratori (la propria scheda è "Io").
    if (c.pagina === 'persona' && S.io && S.io.interfaccia && String(c.id) === String(S.io.interfaccia.idPersona) && !puo('persone', 2)) { vai('#persone/io'); return; }
    if (d.hash.indexOf('#persone') === 0) S.filtroPersone = f ? Object.assign({}, f) : null;
    if (d.hash.indexOf('#mezzi') === 0) S.filtroMezzi = f ? Object.assign({}, f) : null;
    if (d.hash.indexOf('#collaboratori') === 0) S.filtroCollaboratori = f ? Object.assign({}, f) : null;
    // Fase 7: comunicazioni (cliente, commessa) e portale (cliente degli accessi).
    if (d.hash.indexOf('#comunicazioni') === 0) S.filtroComunicazioni = f ? Object.assign({}, f) : null;
    if (d.hash.indexOf('#portale') === 0) S.filtroPortale = f ? Object.assign({}, f) : null;
    // Fase 8: Integrazioni (segmento) e Tutto quello che c'è da fare (sezione, area).
    if (d.hash.indexOf('#integrazioni') === 0) S.filtroIntegrazioni = f ? Object.assign({}, f) : null;
    if (d.hash === '#dashboard/tutto') { S.filtroTutto = f ? Object.assign({}, f) : null; Dash8.M.tutto = null; }
    // Fase 2: il segmento dei preventivi, il segmento o il giorno delle attività.
    if (d.hash === '#preventivi' && f) {
      const seg = f.segmento || { BOZZA: 'bozze', INVIATO: 'inviati', SCADUTO: 'scaduti', ACCETTATO: 'accettati' }[String(f.stato || '').toUpperCase()];
      if (seg) Preventivi.M.filtri.segmento = seg;
    }
    // Le attività: "non assegnate" è il segmento Non assegnate; un gruppo (oggi) è di tutti, o solo mio per il collaboratore.
    if (d.hash.indexOf('#attivita') === 0) {
      S.filtroAttivita = f ? Object.assign({}, f, f.nonAssegnate ? { segmento: 'libere' } : f.gruppo && !f.segmento ? { segmento: S.dash && S.dash.per === 'collaboratore' ? 'mie' : 'squadra' } : {}) : null;
    }
    vai(d.hash);
  }

  function disegnaPagina(entra) {
    const p = percorso();
    const [nome, a1, a2] = p.split('/');
    // I vecchi indirizzi della 0.4.0.
    if (nome === 'finemese') { location.replace('#rapportini'); return; }
    if (nome === 'impostazioni') { location.replace('#amministrazione'); return; }
    chiudiMenu();
    document.body.classList.toggle('fuori', S.entrato === false && !S.esempio);
    disegnaLato();
    const main = svuota($('#principale'));
    const pagina = h('div', { class: 'pagina' + (entra ? ' entra' : '') });
    aggiungi(main, [pagina]);

    if (S.entrato === false && !S.esempio) { vistaAccesso(pagina); return; }
    if (S.entrato === null) { aggiungi(pagina, [segnaposto(3, 90)]); return; }
    if (!S.caricato) {
      if (S.erroreLettura) {
        aggiungi(pagina, [h('div', { class: S.rete ? 'banda calma' : 'banda' }, icona('avviso', 20),
          h('span', { class: 'spazio' }, S.rete ? 'Il server non risponde: controlla la rete e riprova.' : S.erroreLettura),
          h('button', { type: 'button', class: 'btn piccolo', onclick: () => leggiTutto() }, 'Riprova'))]);
      } else {
        aggiungi(pagina, [segnaposto(4, 80)]);
      }
      return;
    }
    // 03/11/2026 (progetti.md §5): anche la Dashboard si spegne. Senza Dashboard (spenta o senza permesso) si apre la
    // prima voce accesa del menu; senza nessuna voce, la pagina "Nessuna funzione accesa".
    const modulo0 = R.moduloDi(p);
    // 30/11/2026: una voce che si vede con un modulo solo (Fiscalità con Banche) si spegne con la funzione di quello.
    const modulo = modulo0 && R.VEDE_CON[modulo0] && R.VEDE_CON[modulo0].length === 1 && !funzioneAccesa(R.VEDE_CON[modulo0][0]) ? R.VEDE_CON[modulo0][0] : modulo0;
    if (modulo === 'dashboard' && !(puo('dashboard') && funzioneAccesa('dashboard'))) {
      // (L'Amministrazione che il titolare vede spenta, solo per Funzioni, non è una voce accesa.)
      const prima = vociAccese().find(v => v.modulo !== 'dashboard' && funzioneAccesa(v.modulo));
      if (prima) { location.replace('#' + prima.modulo); return; }
      nessunaFunzione(pagina);
      return;
    }
    // Amministrazione spenta: il titolare la vede lo stesso, con dentro solo Funzioni accese (per riaccenderla).
    const ammSoloFunzioni = modulo === 'amministrazione' && !funzioneAccesa('amministrazione') && eTitolare();
    // Fase 8 (§9.5): una funzione spenta lo dice con le parole del server, non come un permesso che manca.
    if (modulo && !funzioneAccesa(modulo) && !ammSoloFunzioni) {
      const nomeF = ((Q8.SPEGNIBILI[modulo]) || {}).nome || modulo;
      aggiungi(pagina, [h('div', { class: 'calmo grande' }, icona('interruttore', 22, 2.2),
        h('span', null, 'La funzione ' + nomeF + ' è spenta: ' + (eTitolare() ? 'si accende in Amministrazione › Funzioni accese.' : 'per riaccenderla chiedi a ' + titolare() + '.')))]);
      return;
    }
    if (!ammSoloFunzioni && !R.paginaPermessa(perm(), p)) { senzaPermesso(pagina); return; }

    if (nome === 'clienti') a1 ? Clienti.scheda(pagina, decodeURIComponent(a1)) : Clienti.vista(pagina);
    else if (nome === 'commesse') a1 ? Commesse.pagina(pagina, decodeURIComponent(a1)) : Commesse.vista(pagina);
    else if (nome === 'progetti') Progetti.vista(pagina, a1 ? decodeURIComponent(a1) : '');
    else if (nome === 'rapportini') { const f = S.filtroOre; S.filtroOre = null; Ore.vista(pagina, a1 ? decodeURIComponent(a1) : '', f); }
    else if (nome === 'spese') { const f = S.filtroSpese; S.filtroSpese = null; Spese.vista(pagina, a1 ? decodeURIComponent(a1) : '', f); }
    else if (nome === 'fatturazione') { const f = S.filtroFatture; S.filtroFatture = null; Fatture.vista(pagina, a1 || '', a2 || '', f); }
    else if (nome === 'banche') { const f = S.filtroBanche; S.filtroBanche = null; Banche.vista(pagina, a1 || '', f); }
    else if (nome === 'fiscalita') { const f = S.filtroFiscalita; S.filtroFiscalita = null; Fiscalita.vista(pagina, a1 || '', a2 ? decodeURIComponent(a2) : '', f); }
    // 1.8.0 (invoice.md): Vendite, Acquisti, Preventivi, Parcelle pro-forma e Impostazioni di Invoice.
    else if (nome === 'invoice') { const f = S.filtroInvoice; S.filtroInvoice = null; Invoice.vista(pagina, a1 || '', f, a2 || ''); }
    else if (nome === 'amministrazione') Amministrazione.vista(pagina, a1 || '', a2 ? decodeURIComponent(a2) : '');
    else if (nome === 'preventivi') Preventivi.vista(pagina, a1 ? decodeURIComponent(a1) : '', a2 || '');
    else if (nome === 'servizi') Servizi.vista(pagina);
    else if (nome === 'modelli') Modelli.vista(pagina, a1 ? decodeURIComponent(a1) : '');
    else if (nome === 'attivita' && a1 === 'altreapp') Integrazioni.calendarioAltre(pagina);
    else if (nome === 'attivita') { const f = S.filtroAttivita; S.filtroAttivita = null; Attivita.vista(pagina, a1 ? decodeURIComponent(a1) : '', f); }
    // Fase 5: Documenti e Ticket e assistenza.
    else if (nome === 'documenti') { const f = S.filtroDocumenti; S.filtroDocumenti = null; Archivio.vista(pagina, a1 || '', a2 ? decodeURIComponent(a2) : '', f); }
    else if (nome === 'ticket') { const f = S.filtroTicket; S.filtroTicket = null; Ticket.vista(pagina, a1 || '', a2 ? decodeURIComponent(a2) : '', f); }
    // Fase 6: Persone e risorse umane, Mezzi e attrezzature, Collaboratori esterni.
    else if (nome === 'persone') { const f = S.filtroPersone; S.filtroPersone = null; Persone.vista(pagina, a1 || '', a2 ? decodeURIComponent(a2) : '', f); }
    else if (nome === 'mezzi') { const f = S.filtroMezzi; S.filtroMezzi = null; Mezzi.vista(pagina, a1 || '', a2 ? decodeURIComponent(a2) : '', f); }
    else if (nome === 'collaboratori') { const f = S.filtroCollaboratori; S.filtroCollaboratori = null; Collaboratori.vista(pagina, a1 || '', a2 ? decodeURIComponent(a2) : '', f); }
    // Fase 7: WhatsApp e comunicazioni, Portale clienti.
    else if (nome === 'comunicazioni') { const f = S.filtroComunicazioni; S.filtroComunicazioni = null; Comunicazioni.vista(pagina, a1 || '', a2 || '', f); }
    else if (nome === 'portale') { const f = S.filtroPortale; S.filtroPortale = null; Portale.vista(pagina, a1 || '', a2 || '', f); }
    // Fase 8: Integrazioni, Tutto quello che c'è da fare, Il calendario in altre app.
    else if (nome === 'integrazioni') { const f = S.filtroIntegrazioni; S.filtroIntegrazioni = null; Integrazioni.vista(pagina, a1 ? decodeURIComponent(a1) : '', f); }
    else if (nome === 'dashboard' && a1 === 'tutto' && Dash8.attiva()) { const f = S.filtroTutto; S.filtroTutto = null; Dash8.paginaTutto(pagina, f); }
    // 06/12/2026 (menu.md): le voci della mappa che non ci sono ancora.
    else if (nome === 'wip' && R.voceAttiva(p)) paginaWip(pagina);
    else vistaDashboard(pagina);
  }

  /**
   * Una scrittura che il server può fermare per chiedere conferma (fase 2: un preventivo a cui manca
   * qualcosa per legge, un appuntamento che si sovrappone): risponde serveConferma; si chiede alla
   * persona (domanda, con la risposta del server) e, se dice sì, si rimanda con conferma: true.
   */
  async function scriviConConferma(testo, percorso, corpo, domanda) {
    const prova = c => lavora(testo, async () => {
      try { return await Rete.post(percorso, c); } catch (e) { if (e && e.dati && e.dati.serveConferma) return { daConfermare: e.dati }; throw e; }
    });
    const ris = await prova(corpo);
    if (!ris || !ris.daConfermare) return ris;
    if (!(await domanda(ris.daConfermare))) return null;
    return prova(Object.assign({}, corpo, { conferma: true }));
  }

  /** Il nome del titolare da citare: quello che dice il server, altrimenti il primo titolare attivo. */
  function titolare() {
    return S.io && S.io.titolare ? S.io.titolare.split(' ')[0] : R.titolareDi(S.ana.utenti);
  }

  /** 06/12/2026 (Andrea: "se cliccate devono mostrare solo Work in Progress"): le voci della mappa che non ci sono ancora. */
  function paginaWip(pagina) {
    aggiungi(pagina, [h('div', { class: 'wip' }, h('p', null, 'Work in Progress'))]);
  }

  /** La scheda calma di chi non ha il permesso per una pagina. */
  function senzaPermesso(pagina) {
    aggiungi(pagina, [h('div', { class: 'calmo grande' }, icona('scudo', 22, 2.2),
      h('span', null, 'Non hai il permesso per vedere questa pagina. Chiedi a ' + titolare() + '.'))]);
  }

  /**
   * Le voci del menu di chi è entrato, senza le funzioni spente (fase 8 §9.5). Accordo progetti.md §5: con Amministrazione
   * spenta il titolare la vede lo stesso (dentro c'è solo Funzioni accese, per riaccendere quello che ha spento).
   */
  function vociAccese() {
    // 1.4.0: i Servizi spariscono solo se sono spente tutte e tre le funzioni che li usano.
    const voci = Q8.senzaSpente(R.vociMenu(perm(), eEsterno()), spente())
      .filter(v => !R.VEDE_CON[v.modulo] || R.VEDE_CON[v.modulo].some(m => funzioneAccesa(m) && puo(m, 1)));
    if (eTitolare() && !funzioneAccesa('amministrazione') && !voci.some(v => v.modulo === 'amministrazione')) {
      const amm = R.VOCI_MENU.find(v => v.modulo === 'amministrazione');
      if (amm) voci.push(amm);
    }
    return voci;
  }

  /** Tutte le funzioni spente (o nessuna permessa): la pagina lo dice, e al titolare dà la strada per riaccenderle. */
  function nessunaFunzione(pagina) {
    aggiungi(pagina, [h('div', { class: 'testata' }, h('h1', null, 'Nessuna funzione accesa')),
      h('div', { class: 'calmo grande' }, icona('interruttore', 22, 2.2),
        h('span', { class: 'spazio' }, eTitolare() ? 'Lo studio ha spento tutte le funzioni. I dati restano: si riaccendono da Funzioni accese.'
          : 'Non c\'è niente di acceso per te. I dati restano: chiedi a ' + titolare() + '.'),
        eTitolare() ? h('button', { type: 'button', class: 'btn giallo', onclick: () => vai('#amministrazione/funzioni') }, 'Funzioni') : null)]);
  }

  // ======================================================================= barra laterale

  /** Quanti clienti hanno qualcosa da fatturare nel mese: il numerino giallo su Fatturazione. */
  function clientiDaFatturare() {
    // Fase 4: il server conta i clienti con qualcosa di pronto (scadenze, rapportini, spese, ore: §15.16).
    const n = S.dash && S.dash.numeri && S.dash.numeri.soldi && S.dash.numeri.soldi.clientiDaFatturare;
    if (typeof n === 'number') return n;
    const mese = meseDiOggi();
    return perChiPaga(attivi().filter(r => RL.daFatturare(r) && !r.fattura && String(r.data).slice(0, 7) === mese && !RO.bloccoInvio(r))).length;
  }

  /** L'icona di una voce del menu, dal disegno del prototipo. */
  function iconaDi(d) {
    const s = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
    s.setAttribute('width', 18);
    s.setAttribute('height', 18);
    s.setAttribute('viewBox', '0 0 24 24');
    s.setAttribute('fill', 'none');
    s.setAttribute('stroke-width', '2.1');
    s.setAttribute('stroke-linecap', 'round');
    s.setAttribute('stroke-linejoin', 'round');
    s.setAttribute('aria-hidden', 'true');
    s.innerHTML = '<path d="' + d + '"/>';
    return s;
  }

  function quadratinoVoce(fai) {
    const q = h('span', { class: 'icona-voce' }, iconaDi(fai.d));
    q.style.setProperty('--v-f', fai.f);
    q.style.setProperty('--v-t', fai.t);
    return q;
  }

  /**
   * Il menu laterale. 06/12/2026 (docs/gestionale/menu.md): l'albero della mappa di Manuel (R.MENU_MAPPA), voci sole e
   * gruppi a tendina. Un gruppo è un pulsante con la freccia a destra (giù chiuso, su aperto; 1.8.3, Andrea: "quando clicchi
   * questa voce non si deve aprire subito una pagina, ma si deve aprire solamente il menù"): apre e chiude le sue voci e
   * basta. S.gruppiAperti = { chiave: aperto } scelto coi clic; null = come dice la pagina (aperto solo il gruppo della
   * pagina aperta), e torna null a ogni cambio di pagina. perGruppo: il disegno dopo il clic su un gruppo (il menu porta
   * in vista quel gruppo, non la voce della pagina aperta).
   */
  function disegnaLato(perGruppo) {
    const lato = $('#lato');
    lato.classList.toggle('chiuso', S.latoChiuso);
    // Fase 8 (§9.3): il nome breve dello studio nel menu, se c'è.
    const interf = (S.io && S.io.interfaccia) || {};
    const studio = interf.nomeBreve || (S.io && S.io.ragioneSociale) || S.ana.impostazioni.RAGIONE_SOCIALE || (S.locale && S.locale.studio) || 'Ufficio';
    $('#lato-studio').textContent = S.esempio ? 'Studio Tecnico GM' : studio;
    // Le voci si rifanno a ogni cambio di pagina: senza tenere il punto, il menu tornava in cima a ogni clic (04/11/2026).
    const contenitore = $('#voci');
    const cima = contenitore.scrollTop;
    // Il fuoco si ritrova per data-visita (i gruppi sono pulsanti, senza href).
    const aFuoco = contenitore.contains(document.activeElement) ? document.activeElement.getAttribute('data-visita') : null;
    const voci = svuota(contenitore);
    if (S.entrato === false && !S.esempio) { sfumaVoci(); return; }
    const attiva = R.voceAttiva(percorso());
    if (S.gruppiAperti == null) { S.gruppiAperti = {}; if (R.gruppoDi(attiva)) S.gruppiAperti[R.gruppoDi(attiva)] = true; }
    const esterno = eEsterno();
    // Col server della fase 8 i numerini arrivano già fatti con la regola sola (§8.6): S.dash.numerini {modulo: n}.
    const numerini8 = S.dash && S.dash.numerini && typeof S.dash.numerini === 'object' ? S.dash.numerini : null;
    // Un gruppo si anima e si porta in vista solo quando si apre, non a ogni pagina che ci sta dentro.
    const visti = S.gruppiVisti || {};
    const ora = {};
    let nuovo = '';
    const numerino = n => h('span', { class: 'num-v', 'aria-label': n + ' da guardare' }, n);
    // Fase 8 (§9.5): le funzioni spente spariscono dal menu di tutti.
    R.menuLaterale(vociAccese(), esterno).forEach(v => {
      // Il design Fai (fai.md §6): ogni voce ha il suo colore e la sua icona.
      const fai = window.WisperRegoleCasa.VOCI_FAI[v.fai] || {};
      if (!v.sotto) {
        const sua = attiva === v.chiave;
        // Una regola sola (§8.6): il numerino conta le cose che aspettano te; oltre 99 "99+".
        const n = Q8.numerino(numeroVoce(v, numerini8, esterno));
        aggiungi(voci, [h('a', {
          href: v.href, class: 'voce' + (sua ? ' attiva' : '') + (v.staccata ? ' staccata' : ''),
          'aria-current': sua ? 'page' : null, 'data-nome': v.nome, 'data-visita': 'nav-' + v.chiave,
        }, quadratinoVoce(fai), h('span', { class: 'lab' }, v.nome), n ? numerino(n) : null)]);
        return;
      }
      // Richiuso a icone i gruppi non si vedono: un clic sull'icona apre le sue voci accanto (apriGruppo).
      const aperta = !!S.gruppiAperti[v.chiave] && !S.latoChiuso;
      if (aperta) { ora[v.chiave] = true; if (!visti[v.chiave] && !nuovo) nuovo = v.chiave; }
      // Col gruppo chiuso (o il menu a icone) la pagina aperta è nascosta lì dentro: si accende il gruppo.
      const sua = !aperta && v.sotto.some(s => s.chiave === attiva);
      const numeri = v.sotto.map(s => numeroVoce(s, numerini8, esterno));
      // Chiuso, il gruppo porta la somma dei numerini delle sue voci; aperto li porta ognuna la sua.
      const n = aperta ? '' : Q8.numerino(numeri.reduce((a, b) => a + b, 0));
      aggiungi(voci, [h('button', {
        type: 'button', class: 'voce gruppo' + (sua ? ' attiva' : '') + (aperta ? ' aperta' : '') + (v.staccata ? ' staccata' : ''),
        'aria-current': sua ? 'true' : null, 'aria-expanded': String(aperta), 'aria-controls': 'sotto-' + v.chiave,
        'data-nome': v.nome, 'data-visita': 'nav-' + v.chiave,
        onclick: e => apriGruppo(e.currentTarget, v, attiva),
      }, quadratinoVoce(fai), h('span', { class: 'lab' }, v.nome), n ? numerino(n) : null,
      h('span', { class: 'freccia-gruppo', 'aria-hidden': 'true' }, icona('giu', 18, 2.4)))]);
      if (!aperta) return;
      aggiungi(voci, [h('div', { class: 'sotto-voci' + (nuovo === v.chiave ? ' apre' : ''), id: 'sotto-' + v.chiave, role: 'group', 'aria-label': v.nome }, v.sotto.map((s, i) => {
        const suaS = s.chiave === attiva;
        const ns = Q8.numerino(numeri[i]);
        return h('a', { href: s.href, class: 'voce-sotto' + (suaS ? ' attiva' : ''), 'aria-current': suaS ? 'page' : null,
          'data-nome': s.nome, 'data-visita': 'nav-' + s.chiave },
        h('span', { class: 'lab' }, s.nome), ns ? numerino(ns) : null);
      }))]);
    });
    voci.scrollTop = cima;
    if (aFuoco) { const f = voci.querySelector('[data-visita="' + aFuoco + '"]'); if (f) f.focus({ preventScroll: true }); }
    disegnaChi();
    disegnaCampanella();
    aggiornaStatoServer();
    // Dopo il riquadro in basso, che la prima volta cambia l'altezza del menu.
    mostraVoceAttiva(voci, nuovo, perGruppo);
    // Un gruppo conta come visto solo quando si è potuto misurare (prima dei permessi il menu non c'è ancora).
    S.gruppiVisti = voci.clientHeight > 0 ? ora : {};
    sfumaVoci();
    $('#richiudi .lab').textContent = S.latoChiuso ? 'Apri il menu' : 'Richiudi il menu';
    $('#richiudi').setAttribute('data-nome', S.latoChiuso ? 'Apri il menu' : 'Richiudi il menu');
  }

  /**
   * Il numerino di una voce del menu (il numero, da scrivere con Q8.numerino): lo porta solo la voce che è la pagina del
   * suo modulo (08/12/2026: Parcelle pro-forma per la fatturazione, dove si prepara la parcella), non le altre pagine dello
   * stesso permesso.
   */
  function numeroVoce(v, numerini8, esterno) {
    const m = v.modulo;
    if (!S.caricato || !(v.chiave === m || (v.chiave === 'proforma' && m === 'fatturazione'))) return 0;
    if (numerini8) return Number(numerini8[m]) || 0;
    if (m === 'fatturazione') return clientiDaFatturare();
    if (m === 'documenti' || m === 'ticket') return numerinoFase5(m);
    if ((m === 'persone' || m === 'mezzi' || m === 'collaboratori') && !esterno) return numerinoFase6(m);
    // Fase 7 (§11.1): da mandare oggi più preparati; da guardare.
    if (m === 'comunicazioni' || m === 'portale') return K7.numerino(S.dash && S.dash.numeri, m);
    // Fase 8 (§8.6): i collegamenti in Errore, solo per il titolare e chi ha amministrazione 2.
    if (m === 'integrazioni') return Integrazioni.numerino();
    return 0;
  }

  /**
   * Il clic sulla voce di un gruppo apre o chiude il gruppo, senza cambiare pagina (gli altri gruppi restano come sono).
   * Col menu richiuso a icone il gruppo non ci sta: le sue voci si aprono accanto, come un menu (quella della pagina
   * aperta spuntata).
   */
  function apriGruppo(voce, gruppo, attiva) {
    if (S.latoChiuso) {
      nascondiNome();
      apriMenu(voce, gruppo.sotto.map(s => ({ testo: s.nome, scelta: s.chiave === attiva, fn: () => vai(s.href) })), { accanto: $('#lato'), allinea: true });
      return;
    }
    const aperto = !S.gruppiAperti[gruppo.chiave];
    S.gruppiAperti = Object.assign({}, S.gruppiAperti, { [gruppo.chiave]: aperto });
    disegnaLato(true);
    if (aperto) Visita.azione('nav-' + gruppo.chiave);
  }

  /** La visita guidata indica una voce che sta in un gruppo chiuso: il gruppo si apre (e la voce si porta in vista). */
  function mostraNelMenu(chiave) {
    const g = R.gruppoDi(chiave);
    if (!g || S.latoChiuso || S.gruppiAperti[g]) return;
    S.gruppiAperti = Object.assign({}, S.gruppiAperti, { [g]: true });
    disegnaLato(true);
  }

  /** Se la pagina aperta è una voce tagliata dal bordo del menu (ci si arriva anche dalla Dashboard), il menu scorre quel poco che basta. */
  function mostraVoceAttiva(voci, nuovo, perGruppo) {
    const c = voci.getBoundingClientRect();
    // 1.8.0: un gruppo appena aperto si vede tutto (se ci sta), senza che la sua voce esca dall'alto: tagliato dal bordo,
    // su uno schermo basso non si capiva quante voci aveva.
    const g = nuovo && document.getElementById('sotto-' + nuovo);
    if (g && g.previousElementSibling) {
      const rg = g.getBoundingClientRect(), rp = g.previousElementSibling.getBoundingClientRect();
      if (rg.bottom > c.bottom) voci.scrollTop += Math.max(0, Math.min(rg.bottom - c.bottom + 24, rp.top - c.top - 8));
    }
    // Aperto col clic su un gruppo, il menu non torna sulla voce della pagina aperta.
    if (perGruppo) return;
    const el = voci.querySelector('.voce-sotto.attiva') || voci.querySelector('.voce.attiva');
    if (!el) return;
    const r = el.getBoundingClientRect();
    if (r.top < c.top) voci.scrollTop += r.top - c.top - 24;
    else if (r.bottom > c.bottom) voci.scrollTop += r.bottom - c.bottom + 24;
  }

  /**
   * Il menu scorre senza la barra grigia: dove ci sono altre voci sopra o sotto, il bordo sfuma (stile.css, .lato .voci).
   * La rotellina e il trascinamento funzionano come prima.
   */
  function sfumaVoci() {
    const v = $('#voci');
    v.classList.toggle('piu-su', v.scrollTop > 1);
    v.classList.toggle('piu-giu', v.scrollTop + v.clientHeight < v.scrollHeight - 1);
  }
  $('#voci').addEventListener('scroll', sfumaVoci, { passive: true });
  if (window.ResizeObserver) new ResizeObserver(sfumaVoci).observe($('#voci'));

  /**
   * Il numerino giallo di Documenti (le revisioni da approvare, solo per chi approva) e di Ticket e
   * assistenza (quelli che nessuno ha preso; per il collaboratore anche i suoi da fare): architettura §16.18.
   */
  function numerinoFase5(modulo) {
    const n = (S.dash && S.dash.numeri) || {};
    if (modulo === 'documenti') return (S.io && S.io.interfaccia && S.io.interfaccia.puoApprovareDocumenti && n.documenti && n.documenti.daApprovare) || 0;
    const t = n.ticket || {};
    const miei = S.io && S.io.utente && S.io.utente.ruolo === 'collaboratore' ? (Ticket.M.miei || 0) : 0;
    return (t.nonAssegnati || 0) + miei;
  }

  /**
   * Fase 6: il numerino giallo di Persone (le richieste da approvare, per chi approva), di Mezzi e attrezzature
   * (tarature scadute, mezzi fermi, prestiti in ritardo; per il collaboratore le sue cose) e di Collaboratori
   * esterni (con un incarico affidato e documenti non in regola): architettura §17.17.
   */
  function numerinoFase6(modulo) {
    const n = (S.dash && S.dash.numeri) || {};
    if (modulo === 'persone') return (S.io && S.io.interfaccia && S.io.interfaccia.puoApprovareAssenze && n.persone && n.persone.daApprovare) || 0;
    if (modulo === 'mezzi') { const m = n.mezzi || {}; return (m.tarateScadute || 0) + (m.fermi || 0) + (m.prestitiInRitardo || 0); }
    return (n.collaboratori && n.collaboratori.nonInRegola) || 0;
  }

  /** Fase 6: l'utente è un collaboratore esterno (ruolo esterno, legato al suo fornitore). */
  /**
   * Fase 7 (§3.16, §12): la campanella in fondo al menu, sopra il nome, col numero delle notifiche nuove.
   * Le notifiche sono di tutti (ognuno le sue): si apre Comunicazioni › Notifiche.
   */
  function disegnaCampanella() {
    const b = $('#campanella');
    if (!b) return;
    const dentro = (S.entrato && S.caricato) || S.esempio;
    b.classList.toggle('nascosto', !dentro);
    if (!dentro) return;
    const n = Comunicazioni.nuove();
    const sua = percorso() === 'comunicazioni/notifiche';
    b.classList.toggle('attiva', sua);
    b.setAttribute('data-nome', 'Notifiche' + (n ? ' · ' + n + ' nuove' : ''));
    aggiungi(svuota(b), [icona('campana', 22, 2.2), h('span', { class: 'lab' }, 'Notifiche'), n ? h('span', { class: 'num-v', 'aria-label': n + ' nuove' }, String(n)) : null]);
  }
  $('#campanella').addEventListener('click', () => vai('#comunicazioni/notifiche'));

  function eEsterno() {
    return !!(S.io && S.io.utente && (S.io.utente.ruolo === 'esterno' || (S.io.interfaccia && S.io.interfaccia.esterno)));
  }

  function disegnaChi() {
    const b = svuota($('#chi'));
    const u = (S.io && S.io.utente) || {};
    $('#esci-lato').classList.toggle('nascosto', !u.nome || !!S.esempio);
    if (!u.nome) { b.classList.add('nascosto'); return; }
    b.classList.remove('nascosto');
    b.setAttribute('data-nome', u.nome);
    // L'esterno: accanto al nome la pillola "Esterno · {il suo collaboratore}" (fase6.md §12.7).
    const est = eEsterno() && S.io.interfaccia && S.io.interfaccia.esterno;
    aggiungi(b, [h('span', { class: 'cerchio-io' }, B.lettere(u.nome)),
      h('span', { class: 'lab' }, h('b', null, u.nome), est ? h('span', { class: 'pill p-blu piccola pill-esterno' }, 'Esterno · ' + est.nome) : h('span', null, (R.RUOLI[u.ruolo] || { nome: u.ruolo || '' }).nome))]);
  }

  function aggiornaStatoServer() {
    const b = svuota($('#stato-server'));
    b.classList.remove('male');
    if (S.esempio) { aggiungi(b, [h('i', { class: 'pallino-stato' }), h('span', { class: 'lab' }, 'Dati di esempio')]); return; }
    if (S.entrato === false) { b.classList.add('nascosto'); return; }
    b.classList.remove('nascosto');
    if (S.erroreLettura || !S.caricato) {
      if (!S.erroreLettura) { aggiungi(b, [h('span', { class: 'lab' }, 'Leggo…')]); return; }
      b.classList.add('male');
      b.setAttribute('data-nome', 'Server non raggiunto · Riprova');
      aggiungi(b, [h('i', { class: 'pallino-stato' }), h('span', { class: 'lab' }, 'Server non raggiunto', h('span', { class: 'sep' }, ' · '), h('span', { class: 'riprova' }, 'Riprova'))]);
      return;
    }
    const ora = S.ultimaLettura ? S.ultimaLettura.getHours() + ':' + String(S.ultimaLettura.getMinutes()).padStart(2, '0') : '';
    b.setAttribute('data-nome', 'Collegato · letto alle ' + ora);
    aggiungi(b, [h('i', { class: 'pallino-stato' }), h('span', { class: 'lab' }, 'Collegato · letto alle ' + ora)]);
  }

  function richiudiLato() {
    S.latoChiuso = !S.latoChiuso;
    try { localStorage.setItem('wisper-lato', S.latoChiuso ? 'chiuso' : 'aperto'); } catch (e) { /* resta per questa volta */ }
    nascondiNome();
    disegnaLato();
  }

  $('#richiudi').addEventListener('click', richiudiLato);
  $('#stato-server').addEventListener('click', () => { if (!S.esempio && S.entrato) leggiTutto(true); });
  // Fase 8 (§9.2): Tu: Cambia la password, Notifiche, Aspetto, Il calendario in altre app, Esci.
  $('#chi').addEventListener('click', () => apriMenu($('#chi'), [
    S.esempio ? null : { testo: 'Cambia la password', fn: cambiaPassword },
    { testo: 'Notifiche', fn: () => vai('#amministrazione/notifiche') },
    { testo: 'Aspetto', fn: () => vai('#amministrazione/app') },
    puo('attivita') ? { testo: 'Il calendario in altre app', fn: () => vai('#attivita/altreapp') } : null,
    S.esempio ? null : '-',
    S.esempio ? null : { testo: 'Esci', fn: esci },
  ]));
  $('#esci-lato').addEventListener('click', () => esci());
  document.addEventListener('keydown', e => {
    // Ctrl+B richiude e riapre il menu (come nelle app con la barra laterale).
    if (e.ctrlKey && !e.altKey && !e.shiftKey && (e.key === 'b' || e.key === 'B') && !document.body.classList.contains('fuori')) {
      e.preventDefault();
      richiudiLato();
    }
  });

  // Richiusa, la barra mostra il nome della voce al passaggio del mouse e al fuoco.
  const nomeVoce = h('div', { class: 'nome-voce', role: 'tooltip' });
  document.body.append(nomeVoce);
  function mostraNome(el) {
    if (!S.latoChiuso || !el || !el.dataset.nome) return;
    const r = el.getBoundingClientRect();
    nomeVoce.textContent = el.dataset.nome;
    nomeVoce.style.top = (r.top + r.height / 2) + 'px';
    nomeVoce.style.left = (r.right + 10) + 'px';
    nomeVoce.classList.add('visto');
  }
  function nascondiNome() { nomeVoce.classList.remove('visto'); }
  ['mouseover', 'focusin'].forEach(t => $('#lato').addEventListener(t, e => { const el = e.target.closest('[data-nome]'); if (el) mostraNome(el); else nascondiNome(); }));
  ['mouseleave', 'focusout'].forEach(t => $('#lato').addEventListener(t, nascondiNome));

  // ======================================================================= aggiornamenti

  /**
   * Il programma scarica da solo la versione nuova quando il server la annuncia (progetti.md §6:
   * "versioni" in ogni risposta e il campanello) e la mette al suo posto. Qui si mostra soltanto: un riquadro tranquillo nella
   * barra laterale con "Riavvia Wisper Ufficio"; se nessuno lo preme il programma si riapre da solo quando è fermo
   * (riavviaDaFermo), e comunque la versione nuova parte alla prossima apertura.
   */
  function mostraAggiornamento() {
    const a = S.aggiornamento;
    const zona = svuota($('#aggiornamento'));
    const pronto = a && a.stato === 'pronto';
    zona.classList.toggle('nascosto', !pronto);
    if (!pronto) return;
    // 13/11/2026 (Andrea: "il pc di mio padre no, anche se è stato aggiornato all'ultima versione"): la versione nuova era
    // scaricata ma il programma aperto restava quello di prima. "Pronta" lo faceva sembrare già fatto: ora dice che si sta
    // ancora usando la vecchia. Col menu chiuso il riquadro spariva del tutto: resta un pulsante tondo ("agg-corto").
    aggiungi(zona, [h('b', null, 'Versione ' + a.nuova + ' scaricata'), h('span', null, 'Stai ancora usando la ' + (S.versione || 'vecchia') + '. Per passare alla nuova:'),
      h('button', { type: 'button', class: 'btn giallo', 'data-azione': 'riavvia-lato', onclick: riavvia }, 'Riavvia Wisper Ufficio'),
      h('button', { type: 'button', class: 'agg-corto', 'data-nome': 'Versione ' + a.nuova + ' scaricata: riavvia', 'aria-label': 'Riavvia Wisper Ufficio per usare la versione ' + a.nuova, onclick: riavvia }, icona('aggiorna', 20, 2.4))]);
    riavviaDaFermo();
  }

  async function riavvia() {
    ricordaDoveSono();
    await lavora('Riapro Wisper Ufficio', () => Api.post('/locale/riavvia'));
  }

  /** Prima di un riavvio: la pagina in cui si è, per tornarci (vale due minuti). */
  function ricordaDoveSono() {
    try { localStorage.setItem('wisper-riparti', JSON.stringify({ da: location.hash || '', quando: Date.now() })); } catch (e) { /* si riparte dalla Casa */ }
  }

  /**
   * 13/11/2026: con la versione nuova scaricata Wisper Ufficio si riapre da solo quando è fermo, così nessun computer
   * resta alla versione di prima perché nessuno ha premuto Riavvia. Fermo vuol dire: nessun tasto, clic o rotella da tre
   * minuti, nessuna finestra, pannello o operazione aperti, nessun campo col cursore, nessuna pagina col suo "Salva"
   * (un preventivo che si sta scrivendo), niente visita guidata. Si torna alla stessa pagina.
   */
  const FERMO_DA_MS = 3 * 60 * 1000;
  let ultimoGesto = Date.now();
  ['keydown', 'pointerdown', 'wheel'].forEach(t => document.addEventListener(t, () => { ultimoGesto = Date.now(); }, true));
  /** Niente di aperto sopra la pagina: nessuna finestra, pannello, operazione o menu, nessun campo col cursore, niente visita. */
  function nienteAperto() {
    if ($('.velo') || $('.pannello') || $('.attesa') || $('.menu')) return false;
    if (Visita.attiva) return false;
    const el = document.activeElement;
    return !(el && /^(INPUT|TEXTAREA|SELECT)$/.test(el.tagName));
  }
  function fermo(adesso) {
    if ((adesso || Date.now()) - ultimoGesto < FERMO_DA_MS) return false;
    if (!nienteAperto() || S.esempio) return false;
    if (Array.from(document.querySelectorAll('#principale button')).some(b => /^salva/i.test((b.textContent || '').trim()))) return false;
    return true;
  }
  let timerRiavvio = null;
  function riavviaDaFermo() {
    if (timerRiavvio) return;
    timerRiavvio = setInterval(() => {
      const a = S.aggiornamento;
      if (!a || a.stato !== 'pronto') { clearInterval(timerRiavvio); timerRiavvio = null; return; }
      if (!fermo()) return;
      clearInterval(timerRiavvio);
      timerRiavvio = null;
      ricordaDoveSono();
      Api.post('/locale/riavvia').catch(() => null);
    }, 20000);
  }

  // ======================================================================= il collegamento, ogni minuto

  /**
   * 13/11/2026 (Andrea: "il collegamento, quello che si vede in basso a sinistra sul menù, con il pallino verde, si deve
   * aggiornare ogni minuto"). Prima "Collegato · letto alle 9:12" restava quello dell'apertura finché non lo si premeva:
   * un rapportino scritto dal telefono non arrivava sul computer, e un server spento restava "Collegato".
   *
   * Ora ogni minuto Wisper Ufficio chiede al server se è cambiato qualcosa (una domanda sola, leggera: "novita"), senza
   * il "Rileggo…" e senza toccare quello che si sta facendo:
   *  - il server risponde: l'ora nel menu avanza; non risponde: "Server non raggiunto · Riprova", e al primo minuto buono
   *    torna "Collegato" da solo (anche se all'apertura il server era spento);
   *  - se qualcuno ha scritto qualcosa si rileggono rapportini, clienti, commesse e i numeri della Casa e del menu; ogni
   *    dieci minuti i soli numeri della Casa (cambiano anche col passare delle ore);
   *  - la pagina si rifà da sola solo se è la Casa o l'elenco dei Rapportini e sopra non c'è niente di aperto né una
   *    scelta in corso; le altre pagine leggono i loro dati quando ci si entra;
   *  - se nel frattempo si è toccato qualcosa, quello che è arrivato si butta (potrebbe essere più vecchio di un
   *    salvataggio appena fatto) e si riprova il minuto dopo.
   */
  const OGNI_MINUTO_MS = 60 * 1000;
  const CASA_OGNI_MS = 10 * 60 * 1000;
  const Vivo = { inCorso: false, impronta: null, senzaNovita: false, casaIl: 0, giroIl: 0, daRifare: false };
  window.addEventListener('hashchange', () => { Vivo.daRifare = false; });

  /** Le pagine disegnate dai dati tenuti qui: si rifanno senza chiedere altro al server (niente "Leggo…" che lampeggia). */
  function paginaDaiDati() {
    const [nome, a1] = percorso().split('/');
    if (nome === 'dashboard') return !a1;
    return nome === 'rapportini' && Ore.M.segmento === 'rapportini';
  }

  function rifaiSePuoi() {
    if (!Vivo.daRifare || !paginaDaiDati() || !nienteAperto() || S.scelti.size) return;
    Vivo.daRifare = false;
    ridisegna();
  }

  async function tieniVivo() {
    if (S.esempio || S.entrato !== true || Vivo.inCorso || $('.attesa')) return;
    Vivo.inCorso = true;
    Vivo.giroIl = Date.now();
    const gesto = ultimoGesto;
    try {
      if (!S.caricato) {
        // La prima lettura non era riuscita (server spento all'apertura): appena risponde si legge tutto.
        if (!S.erroreLettura) return;
        await Api.get('/server/io');
        await leggiTutto(true);
        return;
      }
      // Cosa rileggere: 'tutto' se qualcuno ha scritto, 'casa' ogni dieci minuti, '' se basta sapere che il server c'è.
      let impronta = Vivo.impronta;
      let cosa = 'tutto';
      if (!Vivo.senzaNovita) {
        try {
          impronta = (await Api.get('/server/novita')).impronta || '';
          cosa = impronta !== Vivo.impronta ? 'tutto' : (Date.now() - Vivo.casaIl > CASA_OGNI_MS ? 'casa' : '');
        } catch (e) {
          // Un server di prima della 0.15.2 non conosce la domanda: si rilegge tutto a ogni minuto.
          if (e && e.accesso !== false && !e.rete && /sconosciuta/i.test(e.message || '')) Vivo.senzaNovita = true; else throw e;
        }
      }
      // La Casa che non si carica non vuol dire server spento: restano i numeri di prima.
      const leggiCasa = () => (puo('dashboard') ? Api.get('/server/dashboard').catch(() => null) : Promise.resolve(null));
      let letto = null;
      if (cosa === 'tutto') {
        const voglioRapportini = puo('rapportini') || puo('fatturazione') || puo('commesse');
        const [io, ana, rap, dash] = await Promise.all([Api.get('/server/io'), Api.get('/server/anagrafiche?archiviati=1'),
          voglioRapportini ? Api.get('/server/rapportini') : Promise.resolve({ rapportini: [] }), leggiCasa()]);
        letto = { io, ana, rap, dash };
      } else if (cosa === 'casa') {
        letto = { dash: await leggiCasa() };
      }
      // Il server ha risposto: il collegamento c'è, qualunque cosa si faccia dei dati.
      S.erroreLettura = '';
      S.ultimaLettura = new Date();
      // Si è toccato qualcosa mentre si leggeva, o c'è un'operazione in corso: i dati arrivati non si usano.
      if (letto && ultimoGesto === gesto && !$('.attesa')) {
        const diverso = (a, b) => JSON.stringify(a) !== JSON.stringify(b);
        let menu = false;
        let dati = false;
        if (letto.io) {
          const nuovoIo = { utente: letto.io.utente || {}, permessi: letto.io.permessi || {}, titolare: letto.io.titolare || '', ragioneSociale: letto.io.ragioneSociale || '', interfaccia: letto.io.interfaccia || {} };
          const nuovaAna = normalizzaAna(letto.ana);
          const nuovi = letto.rap.rapportini || [];
          menu = diverso(S.io, nuovoIo);
          dati = menu || diverso(S.ana, nuovaAna) || diverso(S.rapportini, nuovi);
          S.io = nuovoIo;
          S.ana = nuovaAna;
          S.rapportini = nuovi;
          Vivo.impronta = impronta;
        }
        if (letto.dash) {
          const nuovaDash = R.dashSenzaOre(letto.dash);
          if (diverso(S.dash, nuovaDash)) { menu = true; dati = true; }
          S.dash = nuovaDash;
          S.dashErrore = '';
        }
        Vivo.casaIl = Date.now();
        if (menu) disegnaLato();
        if (dati) Vivo.daRifare = true;
      }
      aggiornaStatoServer();
      rifaiSePuoi();
    } catch (e) {
      if (e && e.accesso === false) {
        // L'accesso non vale più: alla pagina di accesso, ma non mentre si sta scrivendo qualcosa (lo dirà il salvataggio).
        if (nienteAperto()) { try { errore(e, false); } catch (x) { /* è già alla pagina di accesso */ } }
        return;
      }
      S.erroreLettura = (e && e.message) || String(e);
      S.rete = !!(e && e.rete);
      aggiornaStatoServer();
    } finally {
      Vivo.inCorso = false;
    }
  }
  setInterval(tieniVivo, OGNI_MINUTO_MS);
  // Il computer che si risveglia o la finestra che torna davanti: non si aspetta il minuto dopo.
  window.addEventListener('focus', () => { if (Date.now() - Vivo.giroIl > OGNI_MINUTO_MS) tieniVivo(); });
  // Per le prove (pc/prove/prova-collegamento.js): il giro senza aspettare il minuto, e lo stato da guardare.
  window.WisperVivo = { giro: tieniVivo, S };

  async function cercaAggiornamenti() {
    const ris = await lavora('Controllo gli aggiornamenti', () => Api.post('/locale/aggiorna'));
    if (!ris) return;
    S.aggiornamento = ris.aggiornamento || S.aggiornamento;
    mostraAggiornamento();
    const a = S.aggiornamento;
    if (a && a.stato === 'pronto') avviso('Versione ' + a.nuova + ' scaricata: riavvia Wisper Ufficio per usarla', false, null, { testo: 'Riavvia', fn: riavvia });
    else if (a) avviso(a.stato === 'errore' ? a.messaggio : (a.messaggio || 'Hai l’ultima versione'), a.stato === 'errore');
    if (percorso() === 'amministrazione/app' || percorso() === 'amministrazione') ridisegna();
  }

  /**
   * La versione di Wisper Ufficio col suo pulsante: "Controlla aggiornamenti", o "Riavvia adesso" quando la
   * versione nuova è scaricata. In cima alle Impostazioni (13/11/2026, Andrea: "non c'è un tasto semplice e veloce nelle
   * impostazioni per controllare se ci sono dei nuovi aggiornamenti") e in Aspetto.
   */
  function schedaVersione() {
    const a = S.aggiornamento;
    if (!S.versione) return null;
    const pronto = a && a.stato === 'pronto';
    return h('div', { class: 'scheda scheda-versione', 'data-scheda': 'versione' }, h('div', { class: 'voce-imp' },
      h('span', { class: 'testi' }, h('b', null, 'Versione ' + S.versione), h('span', null, statoAggiornamenti())),
      // Non gialla: il giallo del riavvio è già nel riquadro della barra laterale (un solo giallo per schermata).
      pronto ? h('button', { type: 'button', class: 'btn', 'data-azione': 'riavvia', onclick: riavvia }, 'Riavvia adesso')
        : a && a.attivi ? h('button', { type: 'button', class: 'btn', 'data-azione': 'controlla-aggiornamenti', onclick: cercaAggiornamenti }, 'Controlla aggiornamenti') : null));
  }

  // Il programma lo dice da solo quando la versione nuova è scaricata.
  if (window.chrome && window.chrome.webview) {
    window.chrome.webview.addEventListener('message', e => {
      const m = e.data || {};
      if (m.tipo !== 'aggiornamento') return;
      S.aggiornamento = Object.assign({}, S.aggiornamento || {}, { stato: 'pronto', nuova: m.versione });
      mostraAggiornamento();
      avviso('Versione ' + m.versione + ' scaricata: riavvia Wisper Ufficio per usarla', false, null, { testo: 'Riavvia', fn: riavvia });
    });
  }

  // ======================================================================= ACCESSO

  /**
   * La pagina di accesso (prototipo docs/prototipo/Collega-QR.html, accordo docs/gestionale/collega-qr.md §6): di
   * base il codice da inquadrare col telefono, come WhatsApp, coi tre passi accanto; sotto, "Entra con email e
   * password" mostra il modulo di sempre (guida §2). Il programma parla col server e tiene la chiave d'accesso per
   * sé: la pagina non la vede mai, nemmeno quando si entra col telefono.
   */
  function vistaAccesso(pagina) {
    const st = S.locale || {};
    const Coll = window.WisperCollegamento;
    fermaQr();
    // Il codice funziona solo col server di casa (attesaComputer non passa da Google): senza indirizzo di casa, il modulo.
    const conQr = !!(st.casa || st.server) && !!window.WisperQr;
    if (!conQr) S.modoAccesso = 'password';
    // Due indirizzi (porta-google.md §8): il server di casa e la porta Google (lo script del foglio). Dell'indirizzo
    // Google la pagina sa solo se c'è: lo tiene il programma, cifrato, e qui non torna mai.
    let cambiaServer = !st.server && !st.google;
    const zonaErrore = h('div', { class: 'zona-errore-accesso', 'aria-live': 'polite' });
    const mostraErrore = (testo, calmo) => {
      aggiungi(svuota(zonaErrore), testo ? [h('div', { class: calmo ? 'avviso-calmo' : 'avviso-errore', role: 'alert' }, testo)] : []);
    };
    if (S.erroreAccesso) mostraErrore(S.erroreAccesso.testo, S.erroreAccesso.calmo);
    else if (S.uscito) mostraErrore('Sei uscito da questo dispositivo: entra di nuovo.', true);
    const zonaCarta = h('div', { class: 'zona-carta' });
    const piede = !cambiaServer ? h('div', { class: 'riga-server' }, h('span', null, Coll.frase({ casa: st.casa || st.server, google: st.google, ultimoContatto: st.ultimoContatto, ultimaStrada: st.ultimaStrada })),
      h('button', { type: 'button', class: 'btn collegamento', onclick: () => {
        // Gli indirizzi si cambiano nel modulo con email e password (anche quello di casa vale per il codice dopo l'accesso).
        cambiaServer = true;
        piede.remove();
        modulo(true);
      } }, 'Cambia')) : null;
    aggiungi(pagina, [h('div', { class: 'pagina-accesso' }, h('div', { class: 'colonna-accesso' },
      h('div', { class: 'marchio-accesso' }, h('span', { class: 'simbolo-accesso', 'aria-hidden': 'true' }, simbolo(56)),
        h('div', { class: 'titoli-accesso' }, h('h1', null, 'Entra in Wisper'), st.studio ? h('p', { class: 'sotto-titolo' }, st.studio) : null)),
      zonaErrore, zonaCarta, piede))]);

    // ------------------------------------------------------------- col telefono
    const F = Coll.FRASI_QR;
    const Qr = window.WisperQr;
    const codice = () => {
      fermaQr();
      S.modoAccesso = 'qr';
      // Ogni disegno ha il suo giro, coi conti di prima: il giro di un disegno vecchio (la pagina ridisegnata mentre
      // chiedeva un codice, Riprova, Torna al codice) vede che non è più quello di adesso e si ferma da solo.
      const prima = QrGiro;
      const g = QrGiro = Object.assign(giroNuovo(), { testo: prima.testo, creato: prima.creato, codici: prima.codici, fermo: prima.fermo,
        lontani: prima.lontani, domande: prima.domande, vista: prima.vista });
      if (g.vista === 'lontano') { lontano(); return; }
      const box = h('div', { class: 'qr-box' + (g.fermo ? ' scaduto' : ''), role: 'img', 'aria-label': F.descrizioneQr });
      const disegnaQr = () => {
        svuota(box);
        box.classList.toggle('scaduto', g.fermo);
        if (g.testo) box.insertAdjacentHTML('afterbegin', Qr.svg(Qr.codifica(g.testo), { lato: 298 }));
        if (g.fermo) {
          aggiungi(box, [h('div', { class: 'qr-velo' }, h('button', { type: 'button', class: 'btn giallo grande', onclick: () => {
            Object.assign(g, { codici: 0, fermo: false, testo: '' });
            codice();
          } }, F.nuovoCodice))]);
        }
      };
      aggiungi(svuota(zonaCarta), [h('div', { class: 'carta-accesso' }, box,
        h('div', { class: 'passi-qr' }, h('h2', null, F.titolo),
          h('ol', null, F.passi.map(p => h('li', null, h('span', null, p[0], p[1] ? h('b', null, p[1]) : null, p[2])))),
          h('div', { class: 'altro-accesso' }, h('button', { type: 'button', class: 'btn-testo', onclick: () => modulo(false) }, F.altraStrada))))]);
      disegnaQr();
      if (g.fermo) return;

      /** Un codice nuovo dal programma (chiavi nuove, che restano nel programma): conta per i 5. */
      const nuovo = async tieniErrore => {
        g.testo = '';
        // Un riquadro rimasto da prima ("Sei uscito", un collegamento rifiutato) vale fino al codice dopo, non per sempre.
        if (!tieniErrore && g.codici > 0) mostraErrore('');
        disegnaQr();
        try {
          const r = await Api.post('/locale/collega-qr', {});
          if (g !== QrGiro) return false;
          g.testo = r.testo;
          g.creato = Date.now();
          g.codici++;
          disegnaQr();
          return true;
        } catch (e) {
          // Un programma che il codice non lo sa fare (o un errore suo): resta il modulo di sempre.
          if (g === QrGiro && !e.rete) { fermaQr(); modulo(false); }
          return false;
        }
      };
      /** Ogni 2 secondi, solo con la pagina in vista: il codice scade? Il telefono l'ha collegato? */
      const giro = async () => {
        if (g !== QrGiro || !document.body.contains(box)) { if (g === QrGiro) fermaQr(); return; }
        if (document.visibilityState === 'hidden' || g.occupato) return;
        g.occupato = true;
        try {
          const passo = g.testo ? Coll.codiceDopo(g.creato, g.codici, Date.now()) : 'nuovo';
          if (passo === 'fermo') { g.fermo = true; fermaQr(); disegnaQr(); return; }
          if (passo === 'nuovo' && !(await nuovo())) return;
          let r;
          try { r = await Api.get('/locale/collega-qr-stato'); } catch (e) { return; }
          if (g !== QrGiro || !document.body.contains(box)) return;
          const dopo = Coll.vistaDopo(g, r.stato);
          g.lontani = dopo.lontani;
          g.domande++;
          if (dopo.vista === 'entrato') { fermaQr(); entrato(r); return; }
          if (dopo.vista === 'lontano') { fermaQr(); g.vista = 'lontano'; lontano(); return; }
          if (dopo.vista === 'rifiutato') {
            mostraErrore(F.rifiutato);
            await nuovo(true);
          }
        } finally {
          g.occupato = false;
        }
      };
      g.tick = giro;
      g.timer = setInterval(giro, Coll.QR.OGNI_MS);
      giro();
    };

    /** Il server di casa non risponde: il computer non è in ufficio (o il server è spento). */
    const lontano = () => {
      aggiungi(svuota(zonaCarta), [h('div', { class: 'carta-accesso una' }, h('div', { class: 'esito-accesso' },
        h('div', { class: 'lontano-icona' }, icona('reteSpenta', 30, 2)),
        h('h2', null, F.lontanoTitolo), h('p', null, F.lontanoTesto),
        h('div', { class: 'altro-accesso' },
          h('button', { type: 'button', class: 'btn giallo grande', onclick: () => { QrGiro = giroNuovo(); codice(); } }, F.riprova),
          h('button', { type: 'button', class: 'btn grande', onclick: () => modulo(false) }, F.altraStrada))))]);
    };

    /** Il telefono l'ha collegato: la chiave è già salvata nel programma. La spunta per 1,2 secondi, poi la Dashboard. */
    const entrato = r => {
      const nome = (r.utente && r.utente.nome) || '';
      const spunta = h('div', { class: 'spunta-accesso' }, icona('spunta', 44, 2.6));
      aggiungi(svuota(zonaCarta), [h('div', { class: 'carta-accesso una' }, h('div', { class: 'esito-accesso', role: 'status' },
        spunta, h('h2', null, F.entrato(nome)), h('p', null, F.aproDashboard)))]);
      mostraErrore('');
      QrGiro = giroNuovo();
      setTimeout(async () => {
        S.erroreAccesso = '';
        S.uscito = false;
        S.modoAccesso = 'qr';
        S.io = { utente: r.utente || {}, permessi: r.permessi || {} };
        S.entrato = true;
        if (location.hash !== '#dashboard' && location.hash !== '') history.replaceState(null, '', '#dashboard');
        await carica();
      }, Coll.QR.ENTRATO_MS);
    };

    // ------------------------------------------------------------- con email e password
    const modulo = conIndirizzi => {
      fermaQr();
      S.modoAccesso = 'password';
      if (conIndirizzi) cambiaServer = true;
      let togliGoogle = false;
      const v = {
        server: h('input', { type: 'url', value: st.casa || st.server || '', placeholder: 'http://192.168.1.51:8400', autocomplete: 'off', spellcheck: 'false' }),
        google: h('input', { type: 'url', value: '', placeholder: st.google ? 'Già salvato' : 'https://script.google.com/…/exec', autocomplete: 'off', spellcheck: 'false' }),
        email: h('input', { type: 'email', value: S.emailAccesso || st.email || '', autocomplete: 'username', spellcheck: 'false' }),
        password: h('input', { type: 'password', autocomplete: 'current-password' }),
      };
      // Il file "Collega Wisper Ufficio.wisper" che il telefono fa mandare per email: porta l'indirizzo Google.
      const usaFile = async () => {
        try {
          await Api.post('/locale/collega-file', {});
        } catch (x) {
          if (x.dati && x.dati.annullato) return;
          mostraErrore(x.message || 'Il file non va bene.');
          return;
        }
        S.erroreAccesso = { testo: 'Collegato col file dell\'email: da fuori casa Wisper passa da Google.', calmo: true };
        await carica();
      };
      const zonaServer = h('div');
      const occhio = h('button', { type: 'button', class: 'occhio', 'aria-label': 'Mostra la password', title: 'Mostra la password', onclick: () => {
        const vedi = v.password.type === 'password';
        v.password.type = vedi ? 'text' : 'password';
        occhio.setAttribute('aria-label', vedi ? 'Nascondi la password' : 'Mostra la password');
        occhio.classList.toggle('acceso', vedi);
        v.password.focus();
      } }, icona('occhio', 22, 2.2));
      const entra = h('button', { type: 'submit', class: 'btn-entra' }, 'Entra');

      const disegnaServer = () => {
        svuota(zonaServer);
        if (!cambiaServer) return;
        aggiungi(zonaServer, [h('div', { class: 'indirizzi-accesso' },
          campo('In casa', v.server),
          campo('Da fuori, l\'indirizzo Google', v.google),
          h('div', { class: 'riga-collega' },
            h('button', { type: 'button', class: 'btn collegamento', onclick: usaFile }, 'Usa il file dell\'email'),
            st.google && !togliGoogle ? h('button', { type: 'button', class: 'btn collegamento', onclick: () => {
              togliGoogle = true;
              v.google.value = '';
              v.google.placeholder = 'https://script.google.com/…/exec';
              disegnaServer();
            } }, 'Non usare Google') : null))]);
      };
      disegnaServer();

      const form = h('form', { class: 'accesso', novalidate: true, onsubmit: async e => {
        e.preventDefault();
        const corpo = { email: v.email.value.trim(), password: v.password.value };
        if (cambiaServer) {
          corpo.casa = v.server.value.trim();
          corpo.google = v.google.value.trim();
          if (togliGoogle && !corpo.google) corpo.togliGoogle = true;
        }
        if (cambiaServer && !corpo.casa && !corpo.google && !(st.google && !togliGoogle)) { mostraErrore('Scrivi l\'indirizzo del server.'); v.server.focus(); return; }
        if (!corpo.email) { mostraErrore('Scrivi la tua email.'); v.email.focus(); return; }
        if (!corpo.password) { mostraErrore('Scrivi la password.'); v.password.focus(); return; }
        entra.disabled = true;
        entra.textContent = 'Entro…';
        S.emailAccesso = corpo.email;
        try {
          const ris = await Api.post('/locale/accedi', corpo);
          S.erroreAccesso = '';
          S.uscito = false;
          S.io = { utente: ris.utente || {}, permessi: ris.permessi || {} };
          S.entrato = true;
          QrGiro = giroNuovo();
          if (location.hash !== '#dashboard' && location.hash !== '') history.replaceState(null, '', '#dashboard');
          await carica();
        } catch (x) {
          entra.disabled = false;
          entra.textContent = 'Entra';
          // Senza rete il riquadro è grigio: non è colpa di nessuno.
          S.erroreAccesso = { testo: Coll.erroreAccesso(x), calmo: !!x.rete };
          mostraErrore(S.erroreAccesso.testo, S.erroreAccesso.calmo);
          v.password.select();
          v.password.focus();
        }
      } },
      zonaServer,
      campo('Email', v.email),
      campo('Password', h('div', { class: 'con-occhio' }, v.password, occhio)),
      entra,
      conQr ? h('button', { type: 'button', class: 'btn-testo', onclick: () => {
        // La pagina da capo (anche la riga del server, tolta da Cambia), col codice e un giro nuovo.
        S.erroreAccesso = '';
        S.uscito = false;
        S.modoAccesso = 'qr';
        QrGiro = giroNuovo();
        mostra();
      } }, F.tornaAlCodice) : null);
      aggiungi(svuota(zonaCarta), [h('div', { class: 'carta-accesso una' }, form)]);
      setTimeout(() => (cambiaServer && !v.server.value ? v.server : v.email.value ? v.password : v.email).focus(), 60);
    };

    if (S.modoAccesso === 'password') modulo(false);
    else codice();
  }

  /**
   * Entrare col telefono: il giro dei codici (collega-qr.md §6), che resta fra un disegno e l'altro della pagina di
   * accesso. testo: quello del QR di adesso; codici: quanti se ne sono mostrati (dopo 5 ci si ferma); lontani e
   * domande per regole-collegamento.js (vistaDopo); vista: 'qr' o 'lontano'.
   */
  const giroNuovo = () => ({ testo: '', creato: 0, codici: 0, fermo: false, lontani: 0, domande: 0, vista: 'qr', timer: null, tick: null, occupato: false });
  let QrGiro = giroNuovo();

  function fermaQr() {
    if (QrGiro.timer) clearInterval(QrGiro.timer);
    QrGiro.timer = null;
    QrGiro.tick = null;
  }

  // Tornando a vedere la pagina (finestra rimessa su), lo stato si chiede subito invece di aspettare il giro.
  document.addEventListener('visibilitychange', () => {
    if (document.visibilityState === 'visible' && QrGiro.tick) QrGiro.tick();
  });

  /** Il simbolo di Wisper (lo stesso dell'icona del programma). */
  function simbolo(dim) {
    const s = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
    s.setAttribute('width', dim);
    s.setAttribute('height', dim);
    s.setAttribute('viewBox', '0 0 32 32');
    s.innerHTML = '<rect width="32" height="32" rx="9" fill="#1B1B1F"/>' +
      [[16, 7.5], [22, 10], [24.5, 16], [22, 22], [16, 24.5], [10, 22], [7.5, 16], [10, 10]].map(p => '<circle cx="' + p[0] + '" cy="' + p[1] + '" r="2.2" fill="#FFC53D"/>').join('') +
      '<circle cx="16" cy="16" r="3.2" fill="#F2F4F7"/>';
    return s;
  }

  async function esci() {
    await lavora('Esco', () => Api.post('/locale/esci'));
    S.entrato = false;
    S.uscito = false;
    S.caricato = false;
    S.io = null;
    S.ana = anaVuota();
    S.rapportini = [];
    S.dash = null;
    S.erroreAccesso = '';
    // Dopo Esci la pagina di accesso riparte dal codice per il telefono, con un giro nuovo.
    S.modoAccesso = '';
    QrGiro = giroNuovo();
    history.replaceState(null, '', '#dashboard');
    // Lo stato del programma si rilegge (il nome dello studio sotto il titolo, la riga del server), poi la pagina di accesso.
    await carica();
  }

  function cambiaPassword() {
    const v = { vecchia: h('input', { type: 'password', autocomplete: 'current-password' }), nuova: h('input', { type: 'password', autocomplete: 'new-password' }), ancora: h('input', { type: 'password', autocomplete: 'new-password' }) };
    const zona = h('div', { class: 'fila' });
    let errori = {};
    const disegna = () => aggiungi(svuota(zona), [campo('Password di adesso', v.vecchia, errori.vecchia), campo('Password nuova', v.nuova, errori.nuova), campo('Ancora la password nuova', v.ancora, errori.ancora)]);
    disegna();
    let chiudi;
    const salva = async () => {
      errori = {};
      if (!v.vecchia.value) errori.vecchia = 'Scrivi la password che usi adesso';
      if (v.nuova.value.length < 8) errori.nuova = 'Almeno 8 caratteri';
      else if (v.nuova.value !== v.ancora.value) errori.ancora = 'Le due password nuove non sono uguali';
      if (Object.keys(errori).length) { disegna(); return; }
      const ok = await lavora('Cambio la password', () => Rete.post('/server/cambiaPassword', { vecchia: v.vecchia.value, nuova: v.nuova.value }));
      if (ok) { chiudi(); avviso('Password cambiata'); }
    };
    chiudi = finestra({ titolo: 'Cambia la password', corpo: zona,
      pulsanti: ['spazio', h('button', { type: 'button', class: 'btn testo grande', onclick: () => chiudi() }, 'Annulla'),
        h('button', { type: 'button', class: 'btn giallo grande', onclick: salva }, 'Cambia la password')] });
  }

  // ======================================================================= DASHBOARD

  /** L'icona di una riga della Dashboard, dal tipo che manda il server. */
  function iconaVoce(v) {
    if (v.tipo === 'commessa') return v.gravita === 'urgente' ? 'allarme' : 'commesse';
    return { budget: 'allarme', scadenza: 'calendario', firma: 'firma', giorno: 'calendario', giorni: 'calendario', fatturare: 'fatturazione',
      fatturazione: 'fatturazione', responsabile: 'clienti', sdi: 'fatturazione', cliente: 'clienti', rapportini: 'email', rapportino: 'rapportini',
      prestazioni: 'lista', preventivo: 'preventivo', preventivi: 'preventivo', attivita: 'lista', appuntamento: 'calendario', sopralluogo: 'luogo',
      calendario: 'calendario', listino: 'libro',
      // fase 3
      approvare: 'spunta', respinta: 'allarme', rimborsi: 'scontrino', veicoli: 'auto',
      // fase 4
      fattura: v.gravita === 'urgente' ? 'allarme' : 'fatturazione', ricevuta: 'scontrino', impegno: 'calendario', cassa: 'banca', conto: 'banca', fiscale: 'scudo',
      // fase 5
      ticket: 'chiaveInglese', intervento: 'calendario', scadenza: 'bandiera', documento: 'file', contratto: 'contratto', spazio: 'disco', copia: 'disco',
      // fase 6
      assenza: 'valigia', persona: 'persona', qualifica: 'libro', visita: 'calendario', mezzo: 'furgone', strumento: 'misura', prestito: 'misura',
      guasto: 'allarme', collaboratore: 'collaboratori', incarico: 'collaboratori',
      // fase 7
      portale: 'globo', messaggio: 'fumetto', pagamento: 'fatturazione',
      // fase 8 (§8.7): le voci di sistema, i collegamenti, il ripristino, le versioni, la lista di controllo
      sistema: /^integrazione/.test(String(v.oggetto || '')) ? 'spina' : v.oggetto === 'ripristino' ? 'disco' : v.oggetto === 'versioni' ? 'scarica' : v.oggetto === 'controlli' ? 'lista' : 'server',
      integrazione: 'spina', ripristino: 'disco', versione: 'scarica', controlli: 'lista' }[v.tipo] ||
      ({ urgente: 'allarme', attenzione: 'calendario', soldi: 'fatturazione' }[v.gravita] || 'lista');
  }

  function rigaDashboard(v, onclick) {
    return riga({
      sinistra: quadrato(iconaVoce(v), R.classeGravita(v.gravita)),
      titolo: v.titolo, sotto: v.dettaglio,
      // A destra solo gli importi (guida §3): i conteggi sono già nel titolo.
      destra: (v.unita === 'euro' || (!v.unita && v.gravita === 'soldi')) && typeof v.quanto === 'number' && soldi() ? h('span', { class: 'quanto' }, C.euro(v.quanto)) : null,
      onclick: onclick || (() => vaiA(v.collegamento)),
    });
  }

  /** "I tuoi incarichi" dell'esterno, con l'avanzamento (fase 6, §17.16). */
  function incarichiEsterno() {
    return h('div', { class: 'sezione-dash' }, h('span', { class: 'etichetta' }, 'I tuoi incarichi · ' + S.dash.incarichi.length),
      h('div', { class: 'scheda righe' }, S.dash.incarichi.map(i => riga({
        sinistra: h('span', { class: 'codice' }, i.idCommessa), titolo: i.titolo, sotto: [i.numero, i.commessa, i.al ? 'fino al ' + C.data(i.al) : ''].filter(Boolean).join(' · '),
        destra: i.modo === 'corpo' ? h('span', { class: 'barra-incarico' }, h('span', { class: 'barra sottile' }, h('i', { style: { width: Math.max(0, Math.min(100, Number(i.avanzamento) || 0)) + '%' } })), h('b', null, (Number(i.avanzamento) || 0) + '%')) : h('span', { class: 'pill p-blu' }, 'A ore'),
        onclick: () => vai('#collaboratori/in/' + i.id),
      }))));
  }

  function vistaDashboard(pagina) {
    // Il design Fai (fai.md §5): col server che manda le voci la casa è "Cosa vuoi fare?"; il resto qui sotto vale per un server di prima.
    if (Dash8.attiva()) { Casa.vista(pagina); return; }
    const u = (S.io && S.io.utente) || {};
    const nome = String(u.nome || '').split(' ')[0];
    const esterno = eEsterno();
    const est = esterno && S.io.interfaccia && S.io.interfaccia.esterno;
    aggiungi(pagina, [h('div', { class: 'testata alta' },
      h('div', { class: 'titoli' }, h('span', { class: 'sotto-titolo' }, R.dataTitolo(new Date())),
        h('h1', null, R.saluto() + (nome ? ', ' + nome : '')),
        est ? h('div', { class: 'pillole-testa' }, h('span', { class: 'pill p-blu' }, 'Esterno · ' + est.nome)) : null),
      puo('rapportini', 2) ? h('button', { type: 'button', class: 'btn giallo', onclick: () => moduloRapportino(null) }, icona('piu', 18, 2.6), esterno ? 'Scrivi il rapportino' : 'Nuovo rapportino') : null)]);

    // Fase 8 (§8): col server della fase 8 i quattro riquadri della persona e le sezioni coi tetti (dashboard8.js).
    if (Dash8.attiva() && !esterno) {
      // Come nel prototipo: la cosa più urgente in cima, poi i riquadri, poi le sezioni.
      if (!S.dashErrore) aggiungi(pagina, [Dash8.piuUrgente()]);
      aggiungi(pagina, [Dash8.riquadri()]);
      const corpo8 = h('div', { class: 'dash-corpo', 'data-visita': 'dashboard' });
      aggiungi(pagina, [corpo8]);
      if (S.dashErrore) {
        aggiungi(corpo8, [h('div', { class: 'banda calma' }, icona('avviso', 20), h('span', { class: 'spazio' }, 'La Dashboard non si è caricata: ' + S.dashErrore),
          h('button', { type: 'button', class: 'btn piccolo', onclick: async () => { await caricaDashboard(); ridisegna(); } }, 'Riprova'))]);
        return;
      }
      Dash8.corpo(corpo8, true);
      if ((S.dash.urgenti || []).length) corpo8.removeAttribute('data-visita');
      return;
    }

    // Fase 6 (§17.16): l'esterno vede i suoi incarichi in corso con l'avanzamento.
    if (esterno && S.dash && (S.dash.incarichi || []).length) aggiungi(pagina, [incarichiEsterno()]);

    // Fase 6 (§17.17): per chi vede le persone, Assenti oggi · Ferie da approvare · Tarature scadute · Scadenze vicine (toccabili).
    const np = S.dash && S.dash.numeri && S.dash.numeri.persone;
    if (np && puo('persone') && !esterno) {
      const nm = (S.dash.numeri.mezzi) || null;
      const nc = (S.dash.numeri.collaboratori) || null;
      const box6 = (quanti, che, fn, rosso) => h('button', { type: 'button', class: 'num-box' + (rosso && quanti > 0 ? ' rosso' : ''), onclick: fn }, h('b', null, String(quanti || 0)), h('span', null, che));
      const vicine = (np.scadenzeVicine || 0) + (nm ? nm.scadenzeVicine || 0 : 0) + (nc ? nc.documentiInScadenza || 0 : 0);
      aggiungi(pagina, [h('div', { class: 'quattro-num' },
        box6(np.assentiOggi, 'assenti oggi', () => vaiA({ pagina: 'persone', filtro: { segmento: 'ferie' } })),
        np.daApprovare !== undefined ? box6(np.daApprovare, 'ferie da approvare', () => vaiA({ pagina: 'persone', filtro: { segmento: 'ferie', daApprovare: true } })) : box6(np.scadute, 'tue scadute', () => vai('#persone/io'), true),
        nm ? box6(nm.tarateScadute, 'tarature scadute', () => vaiA({ pagina: 'mezzi', filtro: { segmento: 'strumenti', taratura: 'scadute' } }), true) : null,
        box6(vicine, 'scadenze di persone e mezzi', () => vaiA(puo('persone', 2) ? { pagina: 'persone', filtro: { segmento: 'scadenze' } } : nm ? { pagina: 'mezzi', filtro: { segmento: 'scadenze' } } : { pagina: 'persone' })))]);
    }

    // Fase 5 (§12.5): per chi vede i ticket, Ticket aperti · Urgenti · Interventi oggi · Scadenze vicine (toccabili).
    const nt = S.dash && S.dash.numeri && S.dash.numeri.ticket;
    if (nt && puo('ticket')) {
      const ns = (S.dash.numeri.scadenze) || {};
      const box5 = (quanti, che, fn, rosso) => h('button', { type: 'button', class: 'num-box' + (rosso && quanti > 0 ? ' rosso' : ''), onclick: fn }, h('b', null, String(quanti || 0)), h('span', null, che));
      aggiungi(pagina, [h('div', { class: 'quattro-num', 'data-visita': 'riquadri-ticket' },
        box5(nt.aperti, 'ticket aperti', () => vaiA({ pagina: 'tickets', filtro: { segmento: 'aperti' } })),
        box5(nt.urgenti, 'urgenti', () => vaiA({ pagina: 'tickets', filtro: { segmento: 'aperti', priorita: 'urgente' } }), true),
        box5(nt.interventiOggi, nt.interventiOggi === 1 ? 'intervento oggi' : 'interventi oggi', () => vaiA({ pagina: 'calendario', filtro: { giorno: C.oggiIso() } })),
        box5(ns.vicine !== undefined ? ns.vicine : (ns.scadute || 0) + (ns.entro || 0), 'scadenze vicine', () => (puo('documenti') ? vaiA({ pagina: 'documenti', filtro: { segmento: 'scadenze' } }) : vai('#ticket/programmati')), (ns.scadute || 0) > 0))]);
    }

    // Fase 7 (§11.1): Dal portale (da guardare) e Da mandare oggi, toccabili; il collaboratore solo Da mandare oggi (i suoi).
    const n7 = (S.dash && S.dash.numeri) || {};
    if ((n7.portale && puo('portale')) || (n7.comunicazioni && puo('comunicazioni'))) {
      const box7 = (quanti, che, fn) => h('button', { type: 'button', class: 'num-box', onclick: fn }, h('b', null, String(quanti || 0)), h('span', null, che));
      aggiungi(pagina, [h('div', { class: 'quattro-num due-num' },
        n7.portale && puo('portale') ? box7(n7.portale.daGuardare, 'dal portale', () => vaiA({ pagina: 'portale', filtro: { segmento: 'daguardare' } })) : null,
        n7.comunicazioni && puo('comunicazioni') ? box7(n7.comunicazioni.daMandareOggi, 'da mandare oggi', () => vaiA({ pagina: 'comunicazioni', filtro: { segmento: 'damandare' } })) : null)]);
    }

    // Fase 4 (§13.6): quattro riquadri dei soldi per chi vede fatture o banche: Da fatturare · Da incassare · Scaduto · Nel conto.
    const sd = S.dash && S.dash.numeri && S.dash.numeri.soldi;
    if (sd && soldi() && (R.vociMenu(perm()).some(v => v.modulo === 'fatturazione' || v.modulo === 'banche')) && sd.daIncassare !== undefined) {
      const vedeF = puo('fatturazione');
      const vedeB = puo('banche');
      const box = (quanto, che, collegamento, rosso) => h('button', { type: 'button', class: 'num-box' + (rosso ? ' rosso' : ''), disabled: !collegamento, onclick: () => collegamento && vaiA(collegamento) },
        h('b', null, C.euro(quanto)), h('span', null, che));
      aggiungi(pagina, [h('div', { class: 'quattro-num' },
        box(sd.daFatturare, 'da fatturare', vedeF ? { pagina: 'fatturazione' } : null),
        box(sd.daIncassare, 'da incassare', vedeF ? { pagina: 'fatture', filtro: { pagamento: 'aperta' } } : null),
        box(sd.scaduto, 'scaduto', vedeF ? { pagina: 'fatture', filtro: { scadute: true } } : null, C.num(sd.scaduto) > 0),
        box(sd.saldoConti, 'nel conto', vedeB ? { pagina: 'conti' } : null))]);
    }

    // I numeri delle commesse: ognuno apre Commesse sul filtro giusto.
    if (puo('commesse')) {
      const n = (S.dash && S.dash.numeri && S.dash.numeri.commesse) || (S.dash && S.dash.commesse) || R.contaCommesse(S.ana.commesse);
      const box = (quanti, che, filtro, rosso) => h('button', { type: 'button', class: 'num-box' + (rosso && quanti > 0 ? ' rosso' : ''), onclick: () => vaiA({ pagina: 'commesse', filtro }) },
        h('b', null, String(quanti || 0)), h('span', null, che));
      aggiungi(pagina, [h('div', { class: 'quattro-num' },
        box(n.aperte, n.aperte === 1 ? 'aperta' : 'aperte', { stato: 'APERTA' }),
        box(n.sospese, n.sospese === 1 ? 'sospesa' : 'sospese', { stato: 'SOSPESA' }),
        box(n.inRitardo, 'in ritardo', { stato: 'APERTA', ritardo: true }, true),
        box(n.chiuse, n.chiuse === 1 ? 'chiusa' : 'chiuse', { stato: 'CHIUSA' }))]);
    }

    const corpo = h('div', { class: 'dash-corpo', 'data-visita': 'dashboard' });
    aggiungi(pagina, [corpo]);
    if (S.dashErrore) {
      aggiungi(corpo, [h('div', { class: 'banda calma' }, icona('avviso', 20), h('span', { class: 'spazio' }, 'La Dashboard non si è caricata: ' + S.dashErrore),
        h('button', { type: 'button', class: 'btn piccolo', onclick: async () => { await caricaDashboard(); ridisegna(); } }, 'Riprova'))]);
      return;
    }
    if (!S.dash) { aggiungi(corpo, [segnaposto(4, 64)]); return; }

    const urgenti = (S.dash.urgenti || []).slice();
    const settimana = S.dash.settimana || [];
    const pianificare = S.dash.pianificare || [];
    // La cosa più urgente è la prima voce urgente: in grande, e non si ripete sotto.
    const prima = urgenti.shift();
    const sezione = (nomeSez, lista) => lista.length ? h('div', { class: 'sezione-dash' }, h('span', { class: 'etichetta' }, nomeSez + ' · ' + lista.length),
      h('div', { class: 'scheda righe' }, lista.map(rigaDashboard))) : null;
    if (!prima && !settimana.length && !pianificare.length) {
      aggiungi(corpo, [h('div', { class: 'calmo' }, icona('spunta', 20, 2.8), 'Niente da sistemare oggi')]);
      return;
    }
    // La visita illumina la cosa più urgente (se c'è): è lì che si legge "cosa fare adesso".
    if (prima) corpo.removeAttribute('data-visita');
    const piuUrgente = prima ? h('div', { class: 'piu-urgente', 'data-visita': 'dashboard' },
      h('span', { class: 'etichetta' }, 'La cosa più urgente'),
      h('div', { class: 'titolo-urgente' }, prima.titolo),
      prima.dettaglio ? h('div', { class: 'sotto-titolo' }, prima.dettaglio) : null,
      h('button', { type: 'button', class: 'btn', onclick: () => vaiA(prima.collegamento) }, prima.azione || R.testoAzione(prima.collegamento))) : null;
    aggiungi(corpo, [h('div', { class: 'griglia-dash' },
      h('div', { class: 'colonna-dash' }, piuUrgente, sezione('Urgenti', urgenti), sezione('Questa settimana', settimana)),
      h('div', { class: 'colonna-dash' }, sezione('Da pianificare', pianificare)))]);
  }

  // ======================================================================= FATTURAZIONE

  // La pagina di Fatturazione sta in fatture.js (fase 4): il fine mese di prima vive dentro Da fatturare
  // (i rapportini di un mese sono una voce, col suo Prepara riepilogo). Qui resta il riquadro dei numeri.

  function riquadro(che, quanto, nota, attr, negativo) {
    return h('div', Object.assign({ class: 'riquadro' + (negativo ? ' negativo' : '') }, attr || {}),
      h('span', { class: 'che' }, che), h('span', { class: 'quanto' }, quanto), nota ? h('span', { class: 'nota' }, nota) : null);
  }


  /** Il codice che avrà una commessa nuova: quello che dice il server (Numerazioni), o 26ST + il numero dopo l'ultimo. */
  function prossimoCodiceCommessa(anno) {
    const n = S.ana.numerazioni.find(x => x.tipo === 'commessa');
    if (n && n.formato) {
      const usati = S.ana.commesse.map(m => { const x = String(m.id).match(/(\d+)$/); return x ? Number(x[1]) : 0; });
      const prossimo = Math.max(Number(n.ultimo) || 0, ...usati, 0) + 1;
      return R.formattaNumero(n.formato, prossimo, anno || new Date().getFullYear());
    }
    return C.prossimoCodiceCommessa(S.ana.commesse.map(x => x.id), anno || new Date().getFullYear());
  }

  function vaiARapportini(filtri) {
    S.filtri = filtriRapportini(filtri);
    S.scelti.clear();
    Ore.M.segmento = 'rapportini';
    vai('#rapportini');
  }

  // ======================================================================= RAPPORTINI

  // 06/11/2026 (docs/gestionale/rapportino-lavori.md): il rapportino è la giornata (numero, data, chi l'ha scritto) con
  // più LAVORI, anche di clienti diversi; ogni lavoro è quello che fino alla 1.1 era un rapportino intero. S.rapportini
  // tiene i lavori come li manda il server (idGiornata = il numero del rapportino, posizione); qui si raggruppano
  // (regole-lavori.js). Niente firma: Da inviare (BOZZA, e il FIRMATO di prima) → Inviato → Fatturato.

  const chiaveLavoro = l => l.id || l.idLocale;

  /** Il rapportino di un lavoro o di un numero: { id, data, tecnico, lavori } coi lavori non annullati, in ordine. */
  function giornata(chiave) {
    const l = trova(chiave);
    const id = l ? RL.giornataDi(l) : chiave;
    return RL.raggruppa(attivi().filter(x => RL.giornataDi(x) === id))[0] || null;
  }

  /** "giovedì 5 novembre 2026". */
  const dataConAnno = iso => dataLunga(iso) + ' ' + String(iso).slice(0, 4);

  /** Il segmento Rapportini (ore.js mette sotto la testata i segmenti Rapportini · Da approvare, per chi approva). */
  function vistaRapportini(pagina, extra) {
    const ex = extra || {};
    const f = S.filtri;
    const mesi = Array.from(new Set(attivi().map(r => String(r.data).slice(0, 7)).concat([meseDiOggi()])))
      .filter(Boolean).sort().reverse();
    const area = h('div', { class: 'sezione' });

    const chip = (testo, togli) => h('span', { class: 'filtro-attivo' }, testo,
      h('button', { type: 'button', 'aria-label': 'Togli il filtro ' + testo, onclick: togli }, icona('chiudi', 14, 2.6)));
    const attiviFiltri = [];
    if (f.chi) {
      const g = perChiPaga(attivi()).find(x => x.chiave === f.chi);
      attiviFiltri.push(chip(g ? g.nome : 'Chi paga', () => { f.chi = ''; disegnaPagina(); }));
    }
    if (f.cliente) attiviFiltri.push(chip((cliente(f.cliente) || { nome: f.cliente }).nome, () => { f.cliente = ''; disegnaPagina(); }));
    if (f.commessa) attiviFiltri.push(chip(f.commessa, () => { f.commessa = ''; disegnaPagina(); }));
    if (f.stato) attiviFiltri.push(chip({ BOZZA: 'Da inviare', INVIATO: 'Inviati', FATTURATO: 'Fatturati', RESPINTA: 'Respinti', RESPINTO: 'Respinti' }[RL.statoVisto(f.stato)] || f.stato, () => { f.stato = ''; disegnaPagina(); }));
    // Dalla Dashboard: "lavori da inviare da più di una settimana" (fino a 7 giorni fa).
    if (f.a) attiviFiltri.push(chip('Fino al ' + C.data(f.a), () => { f.a = ''; disegnaPagina(); }));

    aggiungi(pagina, [
      h('div', { class: 'testata' }, h('div', { class: 'titoli' }, h('h1', null, 'Rapportini')),
        puo('rapportini', 2) ? h('button', { type: 'button', class: 'btn giallo', onclick: () => moduloRapportino(null) }, icona('piu', 18, 2.6), 'Nuovo rapportino') : null),
      ex.segmenti ? h('div', null, ex.segmenti) : null,
      h('div', { class: 'filtri' },
        // La scritta dentro il campo deve leggersi tutta anche a 1024 px: il campo non scende sotto la sua misura (cerca-rapportini).
        (el => { el.classList.add('cerca-rapportini'); return el; })(cerca(f.testo, 'Cliente, commessa, lavoro, numero', v => { f.testo = v; S.scelti.clear(); elencoRapportini(area); })),
        selezione([['', 'Tutti i mesi']].concat(mesi.map(m => [m, C.nomeMese(m)])), f.mese, v => { f.mese = v; S.scelti.clear(); elencoRapportini(area); }),
        segmenti([['tutti', 'Tutti'], ['inviare', 'Da inviare', { 'data-visita': 'segmento-inviare' }], ['fatturare', 'Da fatturare']], f.quali, v => {
          f.quali = v;
          f.stato = '';
          S.scelti.clear();
          disegnaPagina();
          if (v === 'inviare') Visita.azione('segmento-inviare');
        }),
        attiviFiltri),
      area]);
    elencoRapportini(area);
    // Arrivando dalla Dashboard su un rapportino preciso: si apre il suo pannello.
    if (S.apriDopo) { const k = S.apriDopo; S.apriDopo = null; if (trova(k) || giornata(k)) apriPannello(k); }
  }

  /** I lavori che passano i filtri (testo, mese, cliente, commessa, segmento, stato, fino al giorno, chi paga). */
  function filtrati() {
    const f = S.filtri;
    let lista = C.filtra(S.rapportini, { testo: f.testo, mese: f.mese, cliente: f.cliente, commessa: f.commessa });
    if (f.quali === 'inviare') lista = lista.filter(RL.daInviare);
    // Fase 5 (§16.14): i lavori di un ticket non chiuso aspettano la chiusura; quelli "nel contratto" o "non si fattura" non sono da fatturare.
    if (f.quali === 'fatturare') lista = lista.filter(r => RL.daFatturare(r) && !r.nonSiFattura && !(r.idTicket && r.ticketAperto));
    // "respinta" (dalla Dashboard, "N cose respinte") è l'approvazione, non lo stato del lavoro: i lavori respinti da chi approva.
    if (f.stato && /^respint/i.test(f.stato)) lista = lista.filter(r => /^respint/i.test(String(r.statoApprovazione || '')));
    else if (f.stato) lista = lista.filter(r => RL.statoVisto(r.stato) === RL.statoVisto(f.stato));
    if (f.a) lista = lista.filter(r => String(r.data).slice(0, 10) <= f.a);
    if (f.chi) lista = lista.filter(r => chiPaga(r).chiave === f.chi);
    return lista;
  }

  /**
   * La casella del rapportino: sceglie (o toglie) il rapportino intero, cioè tutti i suoi lavori in vista. I lavori da
   * soli non si scelgono (07/11/2026, Andrea).
   */
  function casellaRapportino(lavori, ridisegnaElenco) {
    const st = RL.casellaRapportino(lavori, S.scelti, chiaveLavoro);
    const c = h('input', { type: 'checkbox', class: 'casella casella-rap', 'aria-label': 'Scegli il rapportino', checked: st === 'tutti',
      onclick: e => {
        e.stopPropagation();
        const tutti = st !== 'tutti';
        lavori.forEach(l => (tutti ? S.scelti.add(chiaveLavoro(l)) : S.scelti.delete(chiaveLavoro(l))));
        ridisegnaElenco();
      } });
    c.indeterminate = st === 'alcuni';
    return c;
  }

  /** Commessa del lavoro a parole: "26ST044 · Nuovo magazzino" ('Senza commessa'). */
  const commessaDi = r => (r.idCommessa ? r.idCommessa + (r.commessa ? ' · ' + r.commessa : '') : (r.commessa || 'Senza commessa'));

  /**
   * Una riga di lavoro della tabella: Cliente, Commessa, Progetto, Lavoro svolto, Ore, Km, Totale, Stato. Niente casella:
   * si sceglie il rapportino intero dalla sua testata (07/11/2026); la colonna resta vuota, così le colonne restano in fila.
   */
  function rigaLavoro(r, sceglie, scelto) {
    const chiave = chiaveLavoro(r);
    const prog = progettoDi(r);
    const apri = () => { apriPannello(chiave); Visita.azione('riga-rapportino'); };
    return h('div', { class: 'r lavoro cliccabile' + (S.aperto && S.lavoroAperto === chiave ? ' scelta' : scelto ? ' nel-scelto' : ''), role: 'button', tabindex: '0', 'data-chiave': chiave,
      onclick: apri, onkeydown: e => { if (e.key === 'Enter') apri(); } },
    sceglie ? h('span') : null,
    // Nella tabella stretta (1024) commessa e progetto vanno sotto il cliente.
    h('span', { class: 'c-cliente' }, h('span', { class: 'forte' }, r.cliente || '—'), h('span', { class: 'solo-stretto' }, [commessaDi(r), prog].filter(Boolean).join(' · '))),
    h('span', { class: 'c-commessa' }, commessaDi(r)),
    h('span', { class: 'c-progetto t2' }, prog || '—'),
    h('span', { class: 'due-righe t2', title: r.descrizione || '' }, r.descrizione || ''),
    h('span', { class: 'n' }, C.numero(r.oreTotali)),
    h('span', { class: 'n' }, C.numero(r.km)),
    soldi() ? h('span', { class: 'n forte' }, C.euro(r.totale)) : null,
    statoRapportino(r));
  }

  function elencoRapportini(area) {
    svuota(area);
    const lista = filtrati();
    const ridisegnaElenco = () => elencoRapportini(area);
    // Scegliere più lavori serve a mandarli e a segnarli inviati: è di chi scrive i rapportini (riunione del 06/11/2026),
    // anche con Fatturazione spenta. Segnarli fatturati resta di chi fattura.
    const sceglie = puo('rapportini', 2);
    const fattura = puo('fatturazione', 2) && soldi() && funzioneAccesa('fatturazione');
    if (!lista.length) {
      aggiungi(area, [h('p', { class: 'vuoto' }, S.rapportini.length ? 'Nessun lavoro con questi filtri.' : 'Ancora nessun rapportino.')]);
      return;
    }
    // 11/11/2026 (Andrea): "una volta applicati i filtri e anche prima, si deve poter selezionare tutto". La casella nella
    // testata sceglie (o toglie) tutti i rapportini che si vedono, cioè quelli che passano i filtri.
    const statoTutti = RL.casellaRapportino(lista, S.scelti, chiaveLavoro);
    const scegliTutti = () => {
      const tutti = statoTutti !== 'tutti';
      lista.forEach(l => (tutti ? S.scelti.add(chiaveLavoro(l)) : S.scelti.delete(chiaveLavoro(l))));
      ridisegnaElenco();
    };
    const casellaTutti = sceglie ? h('input', { type: 'checkbox', class: 'casella casella-rap casella-tutti', 'aria-label': 'Scegli tutti i rapportini in vista',
      title: statoTutti === 'tutti' ? 'Togli la scelta' : 'Scegli tutti', 'data-azione': 'scegli-tutti', checked: statoTutti === 'tutti', onclick: scegliTutti }) : null;
    if (casellaTutti) casellaTutti.indeterminate = statoTutti === 'alcuni';
    // 07/11/2026 ("non si capisce quando inizia un rapportino e quando finisce"): ogni rapportino è una scheda a sé, con la
    // sua testata e i suoi lavori; fra una scheda e l'altra c'è spazio.
    const tab = h('div', { class: 'tab lavori a-blocchi' + (sceglie ? ' con-casella' : '') + (soldi() ? ' con-soldi' : '') + (S.scelti.size ? ' con-scelti' : '') },
      h('div', { class: 'r testa' }, sceglie ? h('span', null, casellaTutti) : null, h('span', { class: 'c-cliente' }, 'Cliente'), h('span', { class: 'c-commessa' }, 'Commessa'),
        h('span', { class: 'c-progetto' }, 'Progetto'), h('span', null, 'Lavoro svolto'), h('span', { class: 'n' }, 'Ore'), h('span', { class: 'n' }, 'Km'),
        soldi() ? h('span', { class: 'n' }, 'Totale') : null, h('span', null, 'Stato')));
    const aperta = S.aperto ? (giornata(S.aperto) || {}).id : null;
    let primo = true;
    RL.raggruppa(lista).forEach(g => {
      const t = C.totali(g.lavori);
      const apri = () => { apriPannello(g.id, true); Visita.azione('riga-rapportino'); };
      const scelto = sceglie && RL.casellaRapportino(g.lavori, S.scelti, chiaveLavoro) === 'tutti';
      const blocco = h('div', { class: 'blocco-rap' + (scelto ? ' scelto' : ''), 'data-blocco': g.id });
      aggiungi(blocco, [h('div', {
        class: 'r rap cliccabile' + (aperta === g.id && !S.lavoroAperto ? ' scelta' : ''), role: 'button', tabindex: '0', 'data-giornata': g.id,
        'data-visita': primo ? 'riga-rapportino' : null, onclick: apri, onkeydown: e => { if (e.key === 'Enter') apri(); },
      },
      sceglie ? h('span', null, casellaRapportino(g.lavori, ridisegnaElenco)) : null,
      // Il rapportino: numero, giorno, quanti lavori e clienti, gli stati; poi ore, km e totale dei suoi lavori.
      h('span', { class: 'c-rap', style: { gridColumn: (sceglie ? '2' : '1') + ' / ' + (soldi() ? '-5' : '-4') } },
        h('b', null, g.id), h('span', null, dataLunga(g.data)), g.tecnico ? h('span', { class: 'tenue' }, g.tecnico) : null,
        h('span', { class: 'tenue' }, RL.lavoriEClienti(g.lavori)), h('span', { class: 'tenue' }, RL.riassuntoStati(g.lavori))),
      h('span', { class: 'n forte' }, C.numero(t.ore)),
      h('span', { class: 'n forte' }, C.numero(t.km)),
      soldi() ? h('span', { class: 'n forte' }, C.euro(t.totale)) : null,
      h('span'))]);
      primo = false;
      g.lavori.forEach(r => aggiungi(blocco, [rigaLavoro(r, sceglie, scelto)]));
      aggiungi(tab, [blocco]);
    });
    aggiungi(area, [tab]);
    const t = C.totali(lista);
    aggiungi(area, [h('div', { class: 'totali-fondo' }, h('span', null, RL.nLavori(t.n)), h('span', null, C.ore(t.ore)), h('span', null, C.numero(t.km) + ' km'), soldi() ? h('b', null, 'Totale ' + C.euro(t.totale)) : null)]);

    const sel = lista.filter(r => S.scelti.has(chiaveLavoro(r)));
    if (sel.length && sceglie) {
      aggiungi(area, [h('div', { class: 'barra-scelti' },
        // Si scelgono rapportini interi: la barra li conta, sotto quanti lavori e clienti (07/11/2026).
        h('div', { class: 'scelti-testo' }, h('b', null, (n => (n === 1 ? '1 rapportino scelto' : n + ' rapportini scelti'))(RL.raggruppa(sel).length)),
          h('span', null, [RL.nLavori(sel.length), RL.nClienti(RL.contaClienti(sel))].join(' · ') + (soldi() ? ' · ' + C.euro(somma(sel)) : ''))),
        // Scelto qualcosa ma non tutto: "Scegli tutti" a portata di mano (quelli che passano i filtri).
        sel.length < lista.length ? h('button', { type: 'button', class: 'btn piccolo', 'data-azione': 'scegli-tutti-barra', onclick: scegliTutti }, 'Scegli tutti') : null,
        // 08/12/2026 (vendite.md §4.1): Invia (la finestra d'invio, anche con clienti diversi), Segna da inviare, Avviso di
        // parcella. "Segna inviati" sta nella finestra d'invio; "Segna fatturati a mano" non c'è più: si fattura dalla pro-forma.
        h('button', { type: 'button', class: 'btn piccolo', 'data-azione': 'da-inviare', onclick: () => preparaInvio(sel) }, 'Invia'),
        // 13/11/2026: gli inviati scelti (fuori dalle fatture) tornano da inviare anche da qui, tutti insieme.
        sel.some(r => RL.statoVisto(r.stato) === 'INVIATO' && !r.fattura) ? h('button', { type: 'button', class: 'btn piccolo', 'data-azione': 'riporta-scelti',
          onclick: () => riportaDaInviare(sel.filter(r => RL.statoVisto(r.stato) === 'INVIATO' && !r.fattura)) }, 'Segna da inviare') : null,
        fattura && sel.some(fatturabile) ? h('button', { type: 'button', class: 'btn piccolo', 'data-azione': 'avviso-parcella-scelti', onclick: () => Fatture.avvisoDaRapportini(sel) }, 'Avviso di parcella') : null,
        h('button', { type: 'button', class: 'btn piccolo solo-icona', 'aria-label': 'Deseleziona', title: 'Deseleziona', onclick: () => { S.scelti.clear(); ridisegnaElenco(); } }, icona('chiudi', 16, 2.6)))]);
    }
  }

  /** Il progetto di un lavoro a parole: "ED-003 · Quadro QE1" ('' senza progetto). */
  function progettoDi(r) {
    return RP.delRapportino(r, S.ana.progetti || []);
  }

  /** La parola dello stato e, sotto, la pillola dell'approvazione (fase 3: "Da approvare", "Respinto: motivo"). */
  function statoRapportino(r) {
    const p = RO.pillolaApprovazione(r);
    if (!p) return h('span', null, stato(RL.statoVisto(r.stato)));
    return h('span', { class: 'stato-doppio' }, stato(RL.statoVisto(r.stato)), h('span', { class: 'pill piccola p-' + p.colore, title: p.testo }, p.testo));
  }

  /**
   * Un lavoro che aspetta l'approvazione non si manda al cliente e non si fattura:
   * il server lo rifiuterebbe, qui lo si dice prima (con la sua frase). true = si può.
   */
  function puoMandare(lista) {
    const fermo = (lista || []).find(r => RO.bloccoInvio(r));
    if (!fermo) return true;
    const altri = lista.filter(r => RO.bloccoInvio(r)).length - 1;
    avviso(RO.bloccoInvio(fermo) + (altri > 0 ? ' (e altri ' + altri + ')' : ''), true);
    return false;
  }

  // ----------------------------------------------------------------------- pannello

  /**
   * Il pannello del rapportino. chiave: un lavoro (si apre il suo rapportino con quel lavoro aperto) o il numero del
   * rapportino; soloRapportino: dalla riga del rapportino (nessun lavoro aperto; uno solo si apre da sé).
   */
  function apriPannello(chiave, soloRapportino) {
    S.aperto = chiave;
    const l = soloRapportino ? null : trova(chiave);
    S.lavoroAperto = l ? chiaveLavoro(l) : null;
    disegnaPannello();
    evidenziaAperto();
  }

  /** Nelle tabelle: la riga del lavoro aperto, o quella del rapportino se nessun lavoro è aperto. */
  function evidenziaAperto() {
    const g = S.aperto ? giornata(S.aperto) : null;
    document.querySelectorAll('.tab .r[data-chiave]').forEach(x => x.classList.toggle('scelta', !!S.aperto && x.dataset.chiave === S.lavoroAperto));
    document.querySelectorAll('.tab .r[data-giornata]').forEach(x => x.classList.toggle('scelta', !!g && !S.lavoroAperto && x.dataset.giornata === g.id));
  }

  function chiudiPannello(subito) {
    const p = $('.pannello');
    S.aperto = null;
    S.lavoroAperto = null;
    document.querySelectorAll('.tab .r.scelta').forEach(x => x.classList.remove('scelta'));
    if (!p) return;
    if (subito) { p.remove(); return; }
    p.classList.add('via');
    setTimeout(() => p.remove(), 200);
  }

  function rigaConto(sinistra, destra) {
    return h('div', { class: 'rc' }, h('span', null, sinistra), h('span', null, destra));
  }

  /**
   * 1.8.0 (invoice.md §1): il conto di un lavoro dalle sue righe, una per riga che conta ("Ore di lavoro · 8 Ore × 30,00 €"
   * col suo Tot. IE), più le spese.
   */
  function contoDaRighe(righe, spese, noteSpese) {
    return (righe || []).filter(RRi.conta).map(x => rigaConto([x.nome || x.codice || 'Riga', h('small', { class: 'rc-det' }, RRi.inBreve(x, C.euro, C.numero, true))], C.euro(RRi.importoRiga(x))))
      .concat([C.num(spese) > 0 ? rigaConto('Spese' + (noteSpese ? ' · ' + noteSpese : ''), C.euro(spese)) : null]);
  }

  function righeDelConto(r, regole) {
    if (Array.isArray(r.righe) && r.righe.length) return contoDaRighe(r.righe, r.spese, r.noteSpese);
    const pagaViaggio = regole ? regole.pagaViaggio : r.pagaViaggio;
    const kmRimborsati = regole ? regole.kmRimborsati : r.kmRimborsati;
    const euroKm = regole ? regole.euroKm : r.euroKm;
    const orePagate = C.num(r.oreLavoro) + (pagaViaggio ? C.num(r.oreViaggio) : 0);
    let ore = C.ore(orePagate) + ' × ' + C.numero(r.tariffa) + ' €';
    if (C.num(r.oreExtra) > 0) ore = C.ore(orePagate) + ' + ' + C.ore(r.oreExtra) + ' extra × ' + C.numero(r.tariffa) + ' €';
    if (!pagaViaggio && C.num(r.oreViaggio) > 0) ore += ' (viaggio non pagato)';
    return [
      rigaConto(ore, C.euro(r.compensoOre)),
      rigaConto(kmRimborsati ? C.numero(r.km) + ' km × ' + C.numero(euroKm) + ' €' : 'Km non rimborsati', C.euro(r.rimborsoKm)),
      C.num(r.spese) > 0 ? rigaConto('Spese' + (r.noteSpese ? ' · ' + r.noteSpese : ''), C.euro(r.spese)) : null,
      // 1.4.0 (servizi.md §2): le indennità del lavoro, in una riga.
      C.num(r.importoIndennita) > 0 ? rigaConto((r.indennita || []).length === 1 ? (/^indennit/i.test(r.indennita[0].descrizione || '') ? r.indennita[0].descrizione : 'Indennità · ' + (r.indennita[0].descrizione || '')) : 'Indennità · ' + (r.indennita || []).length, C.euro(r.importoIndennita)) : null,
    ];
  }

  /** I destinatari dei lavori (chi paga): [{ chiave, nome, lavori }], come all'invio. */
  function destinatariDi(lavori) {
    return RL.perDestinatario(lavori, l => chiPaga(l).chiave).map(g => Object.assign({ nome: chiPaga(g.lavori[0]).nome }, g));
  }

  /** Il dettaglio di un lavoro nel pannello (com'era il pannello del rapportino fino alla 1.1, senza la firma). */
  function dettagliLavoro(r) {
    const approvazione = RO.pillolaApprovazione(r);
    return h('div', { class: 'lavoro-dettagli' },
      // Fase 7: Nel portale, col visto. Fase 4 (§15.2): la fattura in cui sta. Fase 5: il ticket, "Nel contratto" / "Non si fattura".
      r.portale && r.portale.pubblicato && Portale ? h('div', { class: 'pillole-testa' }, Portale.pillola(Object.assign({}, r.portale, { daFirmare: false }))) : null,
      r.fattura ? h('button', { type: 'button', class: 'pill ' + (r.fattura.stato === 'emessa' ? 'p-blu' : 'p-grigio') + ' pill-fattura', title: 'Apri', onclick: () => apriSuaFattura(r) }, icona('fatturazione', 14, 2.2), r.fattura.etichetta) : null,
      r.idTicket || r.nonSiFattura ? h('div', { class: 'pillole-testa' },
        r.idTicket && puo('ticket') ? h('button', { type: 'button', class: 'pill p-grigio pill-fattura', title: 'Apri il ticket', onclick: () => { chiudiPannello(true); vai('#ticket/tk/' + r.idTicket); } }, icona('chiaveInglese', 14, 2.2), 'Ticket ' + (r.numeroTicket || '')) : null,
        r.nonSiFattura ? h('span', { class: 'pill p-grigio' }, r.nonSiFattura) : null) : null,
      approvazione ? h('div', { class: approvazione.colore === 'rosso' ? 'banda' : 'banda calma' }, icona(approvazione.colore === 'rosso' ? 'avviso' : 'orologio', 20),
        h('span', { class: 'spazio' }, approvazione.colore === 'rosso' ? approvazione.testo : 'Da approvare: si manda al cliente e si fattura dopo l\'approvazione')) : null,
      // 03/11/2026: il progetto del lavoro (si apre la sua scheda) e a chi è intestato.
      progettoDi(r) ? h('div', { class: 'riga-progetto' }, h('span', { class: 'etichetta' }, 'Progetto'),
        r.idProgetto && puo('progetti') && funzioneAccesa('progetti') ? h('button', { type: 'button', class: 'btn collegamento', onclick: () => { chiudiPannello(true); vai('#progetti/' + encodeURIComponent(r.idProgetto)); } }, progettoDi(r)) : h('span', null, progettoDi(r)),
        RP.intestatoDelRapportino(r, S.ana.progetti || []) ? h('span', { class: 't2' }, 'Intestato a ' + RP.intestatoDelRapportino(r, S.ana.progetti || [])) : null) : null,
      // 1.11.0: la prestazione della commessa a cui si riferisce il lavoro.
      r.prestazione ? h('div', { class: 'riga-progetto' }, h('span', { class: 'etichetta' }, 'Prestazione'), h('span', null, r.prestazione)) : null,
      h('div', { class: 'lavoro' }, r.descrizione || '—'),
      h('div', { class: 'tre-dati' },
        h('span', null, h('em', null, 'Ore'), h('b', null, C.ore(r.oreTotali))),
        h('span', null, h('em', null, 'Km'), h('b', null, C.numero(r.km) + ' km')),
        h('span', null, h('em', null, 'Spese'), h('b', null, C.num(r.spese) ? C.euro(r.spese) : '—'))),
      // Fase 6 (§3.9): gli strumenti usati, con lo stato della taratura di quel giorno.
      bloccoStrumenti(r),
      // 1.4.0: le indennità, una per riga.
      (r.indennita || []).length ? h('div', null, h('div', { class: 'etichetta' }, 'Indennità'), r.indennita.map(x => h('div', null, RSV.rigaIndennita(x, soldi())))) : null,
      soldi() ? h('div', { class: 'conto' }, righeDelConto(r), h('div', { class: 'tot' }, h('span', null, 'Totale del lavoro'), h('span', null, C.euro(r.totale)))) : null,
      (r.foto || []).length ? h('div', null, h('div', { class: 'etichetta', style: { marginBottom: '8px' } }, 'Scontrini'),
        h('div', { class: 'miniature' }, r.foto.map(f => h('a', { href: '#', title: 'Apri lo scontrino', onclick: e => { e.preventDefault(); apriFile(f); } }, h('img', { src: '/file/' + f.id, alt: 'Scontrino' }))))) : null,
      r.luogo ? h('div', null, h('div', { class: 'etichetta' }, 'Luogo'), h('div', null, r.luogo)) : null,
      r.noteInterne ? h('div', null, h('div', { class: 'etichetta' }, 'Nota per te'), h('div', { class: 't2' }, r.noteInterne)) : null,
      vociLavoro(r).length ? h('div', { class: 'azioni-lavoro' }, (() => {
        const b = h('button', { type: 'button', class: 'btn piccolo' }, icona('altro', 18), 'Altro su questo lavoro');
        b.addEventListener('click', () => apriMenu(b, vociLavoro(r)));
        return b;
      })()) : null);
  }

  /** Le azioni su un lavoro solo (il menu nel suo dettaglio). */
  function vociLavoro(r) {
    const scrive = puo('rapportini', 2);
    const fermoAppr = !!RO.bloccoInvio(r);
    const invia = scrive && !fermoAppr;
    const fattura = puo('fatturazione', 2) && soldi() && !fermoAppr;
    const st = RL.statoVisto(r.stato);
    return [
      invia && st !== 'FATTURATO' ? { testo: st === 'INVIATO' ? 'Invia di nuovo al cliente' : 'Invia solo questo lavoro', fn: () => preparaInvio([r]) } : null,
      invia && st === 'BOZZA' ? { testo: 'Segna inviato senza email', fn: () => cambiaStato([r], 'INVIATO') } : null,
      scrive && st === 'INVIATO' && !r.fattura ? { testo: 'Segna da inviare', fn: () => riportaDaInviare([r]) } : null,
      scrive ? { testo: 'Aggiungi uno scontrino', fn: () => aggiungiFoto(r) } : null,
      // 08/12/2026: diventa fatturato da solo quando torna l'XML; si fattura con l'Avviso di parcella del rapportino.
      fattura && st === 'FATTURATO' && !r.fattura ? { testo: 'Non ancora fatturato', fn: () => cambiaStato([r], 'INVIATO') } : null,
      r.fattura && puo('fatturazione') ? { testo: 'Apri ' + (r.fattura.riferimento || 'la fattura'), fn: () => apriSuaFattura(r) } : null,
      // Fase 5 (§3.3): legare un lavoro scritto dalla strada solita a un ticket, o toglierlo.
      scrive && puo('ticket') && r.id && st !== 'FATTURATO' && !r.idTicket && !r.fattura ? { testo: 'Lega a un ticket', fn: () => legaATicket(r) } : null,
      scrive && r.idTicket && st !== 'FATTURATO' && !r.fattura ? { testo: 'Togli dal ticket', fn: () => togliDalTicket(r) } : null,
      // Fase 7 (§8.2): pubblicare nel portale (il cliente lo guarda); togliere.
      Portale && Portale.puoPubblicare('rapportino') && r.id && !(r.portale && r.portale.pubblicato) ? { testo: 'Pubblica nel portale',
        fn: async () => { const x = await Portale.pubblica('rapportino', r.id, { idCliente: r.idCliente, nomeCliente: r.cliente, titolo: 'Rapportino ' + RL.giornataDi(r) + ' del ' + C.data(r.data), bozza: false, daFirmare: false }); if (x) { await rileggiRapportini(); disegnaPannello(); } } } : null,
      Portale && Portale.puoPubblicare('rapportino') && r.portale && r.portale.pubblicato ? { testo: 'Togli dal portale', fn: () => Portale.togli(r.portale.pubblicazione || { tipo: 'rapportino', rif: r.id, idCliente: r.idCliente }, async () => { await rileggiRapportini(); disegnaPannello(); }) } : null,
    ].filter(Boolean);
  }

  function disegnaPannello() {
    const g = S.aperto ? giornata(S.aperto) : null;
    const vecchio = $('.pannello');
    if (!g) { if (vecchio) vecchio.remove(); S.aperto = null; return; }
    const scrive = puo('rapportini', 2);
    const fattura = puo('fatturazione', 2) && soldi();
    const daInviare = g.lavori.filter(RL.daInviare);
    // Un lavoro che aspetta l'approvazione non si manda e non si segna inviato (fase 3).
    const mandabili = daInviare.filter(l => !RO.bloccoInvio(l));
    const inviati = g.lavori.filter(l => RL.statoVisto(l.stato) === 'INVIATO' && !l.fattura);
    const fatturabili = g.lavori.filter(fatturabile);
    // Uno solo si apre da sé; altrimenti quello scelto nella tabella (o nessuno).
    const aperto = g.lavori.some(l => chiaveLavoro(l) === S.lavoroAperto) ? S.lavoroAperto : g.lavori.length === 1 ? chiaveLavoro(g.lavori[0]) : null;
    const t = C.totali(g.lavori);

    const scheda = l => {
      const espanso = chiaveLavoro(l) === aperto;
      const sotto = [commessaDi(l), progettoDi(l)].filter(Boolean).join(' · ');
      return h('div', { class: 'lavoro-p' + (espanso ? ' aperto' : ''), 'data-chiave': chiaveLavoro(l) },
        h('button', { type: 'button', class: 'lavoro-testa', 'aria-expanded': espanso ? 'true' : 'false', onclick: () => { S.lavoroAperto = espanso ? null : chiaveLavoro(l); disegnaPannello(); evidenziaAperto(); } },
          iniziali(l.cliente, true),
          h('span', { class: 'testi' }, h('b', null, l.cliente || '—'), h('span', null, sotto), espanso ? null : h('span', { class: 'una-riga', title: l.descrizione || '' }, l.descrizione || '')),
          h('span', { class: 'destra' }, stato(RL.statoVisto(l.stato)), soldi() ? h('b', null, C.euro(l.totale)) : null)),
        espanso ? dettagliLavoro(l) : null);
    };

    // 1.5.0: il modello del PDF (uno per destinatario: RAP-01 con una commessa sola, RAP-02 con più commesse).
    const modelliRap = [];
    destinatariDi(g.lavori).forEach(d => { const m = D.modelloRapportino(d.lavori, g.data); if (modelliRap.indexOf(m) < 0) modelliRap.push(m); });
    const sigleRap = h('span', { class: 'sigle-rap' }, modelliRap.sort().map(m => W.Modelli.sigla(m)));
    const corpo = h('div', { class: 'corpo' },
      h('div', { class: 'alto' }, h('span', { class: 'numero' }, g.id), sigleRap, tondo('chiudi', 'Chiudi', () => chiudiPannello(), 'piccolo')),
      h('div', { class: 'testa-rap' }, h('b', null, dataConAnno(g.data)), h('span', null, [g.tecnico, RL.lavoriEClienti(g.lavori)].filter(Boolean).join(' · ')),
        h('span', null, RL.riassuntoStati(g.lavori))),
      h('div', { class: 'lavori-p' }, g.lavori.map(scheda)),
      soldi() ? h('div', { class: 'conto' }, h('div', { class: 'tot' }, h('span', null, 'Totale del giorno'), h('span', null, C.euro(t.totale)))) : null);

    // PDF: uno per destinatario (nessun cliente vede i lavori di un altro).
    const destinatari = destinatariDi(g.lavori);
    const pdf = h('button', { type: 'button', class: 'btn grande' }, 'PDF');
    pdf.addEventListener('click', () => {
      if (destinatari.length === 1) { pdfRapportino({ id: g.id, data: g.data, tecnico: g.tecnico, lavori: destinatari[0].lavori }, { apri: true }); return; }
      apriMenu(pdf, destinatari.map(d => ({ testo: 'PDF per ' + d.nome, modello: D.modelloRapportino(d.lavori, g.data), fn: () => pdfRapportino({ id: g.id, data: g.data, tecnico: g.tecnico, lavori: d.lavori }, { apri: true }) })));
    });
    // 08/12/2026 (vendite.md §4.1, Andrea: Inviare, Modificare "tramite una matitina", il PDF, Segnare da Inviare, Avviso
    // di Parcella, "e poi basta"): niente menu ⋯. Elimina sta dentro Modifica, in fondo all'editor; "Segna inviato senza
    // email" nella finestra d'invio. Segna da inviare (era "Riporta da inviare", 13/11/2026) per gli inviati fuori da una fattura.
    const riporta = scrive && inviati.length ? h('button', { type: 'button', class: 'btn grande', 'data-azione': 'riporta-da-inviare', onclick: () => riportaDaInviare(inviati) },
      inviati.length === g.lavori.length || inviati.length === 1 ? 'Segna da inviare' : 'Segna da inviare i ' + inviati.length + ' inviati') : null;
    // Avviso di parcella: i lavori che si possono fatturare diventano una parcella pro-forma per cliente.
    const avvisoP = fattura && funzioneAccesa('fatturazione') && fatturabili.length ? h('button', { type: 'button', class: 'btn grande', 'data-azione': 'avviso-parcella',
      onclick: () => { chiudiPannello(true); Fatture.avvisoDaRapportini(fatturabili); } }, 'Avviso di parcella', W.Modelli.nota('FAT-01')) : null;
    // UN pulsante giallo: Invia ai clienti, quando c'è qualcosa da inviare (ogni cliente riceve solo i suoi lavori).
    const invia = scrive ? h('button', { type: 'button', class: 'btn grande' + (mandabili.length ? ' giallo' : ''), 'data-visita': 'azione-gialla', 'data-azione': 'invia-ai-clienti',
      onclick: () => preparaInvio(daInviare.length ? (mandabili.length ? mandabili : daInviare) : g.lavori) },
    'Invia ai clienti') : null;
    const modifica = scrive ? h('button', { type: 'button', class: 'btn grande', 'data-azione': 'modifica-rapportino', onclick: () => moduloRapportino(g.lavori.find(l => chiaveLavoro(l) === aperto) || g.lavori[0]) },
      icona('matita', 18, 2.2), 'Modifica') : null;
    const piede = h('div', { class: 'piede piede-rap' }, invia, h('div', { class: 'fila-piede' }, modifica, pdf), riporta, avvisoP);

    const p = h('aside', { class: 'pannello', 'aria-label': 'Il rapportino ' + g.id }, corpo, piede);
    if (vecchio) { p.style.animation = 'none'; vecchio.replaceWith(p); } else aggiungi($('#sovrapposti'), [p]);
  }

  /**
   * Fase 6: gli strumenti di un lavoro (o di un ticket), con la pillola dello stato di quel giorno, e la banda
   * quando uno era scaduto (confermato o no), non conforme o al laboratorio. Niente se non ce ne sono.
   */
  function bloccoStrumenti(r) {
    const P6 = window.WisperRegolePersone;
    const lista = (r && r.strumenti) || [];
    if (!lista.length) return null;
    const daGuardare = lista.filter(s => s.statoAllora === 'scaduta' || s.statoAllora === 'non_conforme' || s.statoAllora === 'laboratorio');
    const frase = daGuardare.length ? daGuardare.map(s => s.nome + ': ' + P6.statoAllora(s).parola.toLowerCase()).join(' · ') : '';
    return h('div', { class: 'riga-strumenti' }, h('div', { class: 'etichetta' }, 'Strumenti usati'),
      daGuardare.length ? h('div', { class: daGuardare.some(s => s.statoAllora !== 'scaduta' || !s.confermato) ? 'banda' : 'banda calma' }, icona('avviso', 18), h('span', { class: 'spazio' }, frase)) : null,
      lista.map(s => { const st = P6.statoAllora(s); return h('div', { class: 'riga-strumento' }, h('span', null, (s.codice ? s.codice + ' · ' : '') + s.nome + (s.matricola ? ' · matr. ' + s.matricola : '')), st.parola ? h('span', { class: 'pill piccola p-' + st.colore }, st.parola) : null); }));
  }

  /**
   * Una foto o un documento: il programma lo scarica dal server e lo apre col
   * programma di Windows (i file del server non si aprono nel browser: vogliono la chiave).
   */
  function apriFile(f) {
    if (S.esempio) { avviso('Nella visita i file non si aprono'); return; }
    const nome = f.nome || ('scontrino' + ({ 'image/png': '.png', 'application/pdf': '.pdf' }[f.mime] || '.jpg'));
    Rete.post('/locale/apri-documento', { id: f.id, nome }).catch(e => avviso(e.message, true));
  }

  async function cambiaStato(lista, st) {
    if (!lista.length) { avviso('Niente da cambiare', true); return false; }
    if ((st === 'INVIATO' || st === 'FATTURATO') && !puoMandare(lista)) return false;
    if (st === 'INVIATO' && !(await confermaSenzaOre(lista.filter(r => RL.statoVisto(r.stato) !== 'INVIATO')))) return false;
    const ids = lista.map(r => r.id || r.idLocale);
    const fatto = await lavora('Aggiorno', async () => {
      const ris = await Rete.post('/server/stato', { ids, stato: st });
      accogli(ris.rapportini);
      return true;
    });
    if (fatto) {
      const uno = { BOZZA: 'Riportato da inviare', INVIATO: 'Segnato inviato', FATTURATO: 'Segnato fatturato', ANNULLATO: 'Lavoro tolto' };
      const tanti = { BOZZA: 'riportati da inviare', INVIATO: 'segnati inviati', FATTURATO: 'segnati fatturati', ANNULLATO: 'tolti' };
      avviso(ids.length === 1 ? (uno[st] || 'Fatto') : ids.length + ' lavori ' + (tanti[st] || ''));
      S.scelti.clear();
      ridisegna();
    }
    return !!fatto;
  }

  /** Un lavoro che può andare in una parcella pro-forma (Avviso di parcella): da inviare o inviato, fuori da ogni fattura, approvato. */
  function fatturabile(l) {
    return RL.daFatturare(l) && !l.fattura && !RO.bloccoInvio(l) && !l.nonSiFattura && !(l.idTicket && l.ticketAperto);
  }

  /** La parcella pro-forma o la fattura in cui sta un lavoro (08/12/2026: la pro-forma nella sua pagina, la fattura in Vendite). */
  function apriSuaFattura(r) {
    if (!r.fattura) return;
    chiudiPannello(true);
    if (r.fattura.stato === 'bozza') vai('#invoice/proforma/' + r.fattura.id);
    else vaiA({ pagina: 'fattura', id: r.fattura.id });
  }

  /** Lega a un ticket: i ticket aperti di quel cliente (fase5.md §3.3). */
  async function legaATicket(r) {
    const lista = await lavora('Cerco i ticket', () => Rete.get('/server/tickets?segmento=aperti&idCliente=' + encodeURIComponent(r.idCliente)));
    if (!lista) return;
    const vivi = lista.ticket || [];
    let chiudi;
    const lega = async t => {
      chiudi();
      const x = await lavora('Lego al ticket', () => Rete.post('/server/legaRapportino', { idRapportino: r.id, idTicket: t.id }));
      if (!x) return;
      accogli([x.rapportino]);
      Ticket.daRileggere();
      avviso('Lavoro legato a ' + t.numero);
      ridisegna();
    };
    chiudi = finestra({ titolo: 'Lega a un ticket', fuoco: false,
      corpo: vivi.length ? h('div', { class: 'scheda righe' }, vivi.map(t => riga({ sinistra: quadrato('chiaveInglese'), titolo: t.numero + ' · ' + t.titolo,
        sotto: [t.impianto, t.statoVisto, t.responsabile].filter(Boolean).join(' · '), onclick: () => lega(t) }))) : h('p', { class: 'vuoto sinistra' }, 'Nessun ticket aperto di ' + r.cliente + '.'),
      pulsanti: ['spazio', h('button', { type: 'button', class: 'btn grande', onclick: () => chiudi() }, 'Chiudi')] });
  }

  async function togliDalTicket(r) {
    const ok = await conferma('Togliere dal ticket?', 'Il lavoro per ' + r.cliente + ' non sarà più del ticket ' + (r.numeroTicket || '') + '.', 'Togli dal ticket');
    if (!ok) return;
    const x = await lavora('Tolgo dal ticket', () => Rete.post('/server/legaRapportino', { idRapportino: r.id, idTicket: null }));
    if (!x) return;
    accogli([x.rapportino]);
    Ticket.daRileggere();
    avviso('Tolto dal ticket');
    ridisegna();
  }

  /** "Segna da inviare" (era "Riporta da inviare"): un lavoro mandato per sbaglio torna Da inviare senza cambiarlo (per cambiarlo basta Modifica). */
  async function riportaDaInviare(lista) {
    const ok = await conferma('Segnare da inviare?', (lista.length === 1 ? 'Il lavoro torna Da inviare' : 'I ' + lista.length + ' lavori tornano Da inviare') +
      ', come se non fosse partito: si manda di nuovo quando vuoi.', 'Segna da inviare');
    if (ok) cambiaStato(lista, 'BOZZA');
  }

  /**
   * 13/11/2026 (Andrea): le indennità non vogliono le ore; ma prima di mandare al cliente un lavoro con un'indennità e
   * senza ore si chiede conferma (un passaggio in più, solo in quel caso).
   */
  async function confermaSenzaOre(lista) {
    const frase = RL.fraseSenzaOre(lista);
    return !frase || conferma('Mancano le ore', frase + ' Lo mando lo stesso?', 'Invia lo stesso');
  }

  /** Elimina il rapportino coi suoi lavori (nessuno fatturato): restano nell'archivio come annullati, Annulla li rimette. */
  async function eliminaRapportino(g) {
    const ok = await conferma('Eliminare il rapportino?', (g.lavori.length === 1 ? 'Il rapportino sparisce' : 'Il rapportino e i suoi ' + g.lavori.length + ' lavori spariscono') +
      ' dagli elenchi. Restano nell\'archivio, segnati come annullati.', 'Elimina', true);
    if (!ok) return false;
    const fatto = await lavora('Elimino il rapportino', async () => {
      const ris = await Rete.post('/server/stato', { ids: [], idGiornata: g.id, stato: 'ANNULLATO' });
      accogli(ris.rapportini);
      return true;
    });
    if (!fatto) return false;
    avviso('Rapportino eliminato', false, null, { testo: 'Annulla', fn: () => ripristinaRapportino(g.id) });
    chiudiPannello();
    S.scelti.clear();
    ridisegna();
    return true;
  }

  async function ripristinaRapportino(id) {
    const ris = await lavora('Rimetto il rapportino', () => Rete.post('/server/ripristinaRapportino', { id }));
    if (!ris) return;
    accogli(ris.rapportino ? [ris.rapportino] : ris.rapportini);
    avviso('Rapportino rimesso com\'era');
    ridisegna();
  }

  async function aggiungiFoto(r) {
    const scelto = await Rete.post('/locale/scegli-file', { filtro: 'immagini' }).catch(() => null);
    if (!scelto || !scelto.ok) return;
    const fatto = await lavora('Carico lo scontrino', async () => {
      const ris = await Rete.post('/server/caricaFile', {
        tipo: 'spesa', id: r.id, idLocale: r.idLocale, idFile: 'pc' + Date.now().toString(36), mime: scelto.mime, base64: scelto.base64,
      });
      r.foto = (r.foto || []).concat([ris.file]);
      return true;
    });
    if (fatto) { avviso('Scontrino aggiunto'); ridisegna(); }
  }

  // ----------------------------------------------------------------------- PDF e invio

  function nomeFile(prefisso, testo) {
    return (prefisso + ' ' + testo).replace(/[\\/:*?"<>|]+/g, '-').trim();
  }

  /** Il PDF del rapportino per UN destinatario: g = { id, data, tecnico, lavori } (o un lavoro solo, come prima). */
  async function pdfRapportino(x, opzioni) {
    const o = opzioni || {};
    if (S.esempio) { avviso('Nella visita il PDF non si crea'); return null; }
    const g = Array.isArray(x.lavori) ? x : { id: RL.giornataDi(x), data: x.data, tecnico: x.tecnico, lavori: [x] };
    const html = D.rapportino({ id: g.id, data: g.data, tecnico: g.tecnico, lavori: g.lavori }, S.ana, { conImporti: !!o.conImporti, conFoto: !!o.conFoto });
    const nomeCli = (g.lavori[0] && g.lavori[0].cliente) || '';
    const ris = await lavora('Preparo il PDF', () => Rete.post('/locale/pdf', {
      html, nome: nomeFile(g.id || 'Rapportino', nomeCli + ' ' + C.data(g.data).replace(/\//g, '-')), apri: !!o.apri, base64: !!o.base64,
    }));
    if (ris && o.apri) avviso('PDF salvato in ' + ris.percorso);
    return ris;
  }

  /**
   * Invio rapportino / Invio rapportini (rapportino-lavori.md §4): i lavori scelti si dividono per destinatario (chi paga:
   * il cliente del lavoro) e partono in un'email per destinatario, con solo i suoi lavori (inviaEmail con i suoi ids).
   * Per ognuno: l'email già scritta, oggetto e frase da periodoInvio sui suoi lavori (un rapportino solo: "Rapportino
   * N del gg/mm/aaaa"), il PDF (un rapportino: il rapportino coi suoi lavori; più rapportini: il riepilogo; dal 12/11/2026
   * sono lo stesso foglio, una riga per lavoro). A sinistra l'anteprima della pagina del destinatario scelto; a destra una scheda per destinatario.
   */
  async function preparaInvio(lista0) {
    // In ordine di giorno, poi di rapportino e di posizione: i destinatari nell'ordine in cui compaiono i loro lavori.
    const lista = (lista0 || []).filter(Boolean).map((l, i) => ({ l, i })).sort((a, b) => String(a.l.data).localeCompare(String(b.l.data)) ||
      RL.giornataDi(a.l).localeCompare(RL.giornataDi(b.l)) || ((Number(a.l.posizione) || 1) - (Number(b.l.posizione) || 1)) || a.i - b.i).map(x => x.l);
    if (!lista.length) { avviso('Non c\'è niente da mandare', true); return; }
    if (!puoMandare(lista)) return;
    if (!(await confermaSenzaOre(lista))) return;
    const imp = S.ana.impostazioni;
    const firmaEmail = imp.TECNICO || imp.RAGIONE_SOCIALE || '';
    let chiudi;
    let scelto = 0;

    const gruppi = destinatariDi(lista).map((g, i) => {
      const chi = chiPaga(g.lavori[0]);
      const numero = RL.unRapportino(g.lavori);
      const p = RL.oggettoInvio(g.lavori, RI.periodoInvio);
      const x = {
        i, chiave: g.chiave, nome: chi.nome, righe: chi.righe, lavori: g.lavori, numero, periodo: periodoDi(g.lavori), inviata: false, errore: '', aperto: false,
        a: h('input', { type: 'email', value: RI.emailDestinatario(g.lavori, trovaPerInvio()) || '', placeholder: 'Scrivi l\'indirizzo', 'aria-label': 'Email di ' + chi.nome }),
        oggetto: h('input', { type: 'text', value: p.oggetto + (numero ? '' : ' · ' + chi.nome) }),
        cc: h('input', { type: 'text' }),
        messaggio: h('textarea', { rows: 5 }),
      };
      x.messaggio.value = RI.messaggioInvio(p.frase, firmaEmail);
      // Senza email in memoria si rileggono i clienti (scritta poco fa da un altro computer o dal telefono).
      emailFresca(x.a, () => RI.emailDestinatario(g.lavori, trovaPerInvio()));
      x.a.addEventListener('input', () => { if (x.errore) { x.errore = ''; disegnaSchede(); x.a.focus(); } });
      return x;
    });
    const unoSolo = !!RL.unRapportino(lista);
    // Gli importi: di base sì (12/11/2026: anche il rapportino di un giorno è il foglio per la fattura, come il riepilogo).
    const conImporti = h('input', { type: 'checkbox', checked: soldi() });
    const conFoto = h('input', { type: 'checkbox' });
    const opzioni = () => ({ conImporti: conImporti.checked, conFoto: conFoto.checked });
    const htmlDi = x => (x.numero
      ? D.rapportino({ id: x.numero, data: x.lavori[0].data, tecnico: x.lavori[0].tecnico, lavori: x.lavori }, S.ana, opzioni())
      : D.riepilogo(x.lavori, S.ana, { nome: x.nome, righe: x.righe, email: x.a.value.trim(), mostraCliente: false }, x.periodo, opzioni()));
    const nomeDi = x => (x.numero ? nomeFile(x.numero, x.nome) : nomeFile('Riepilogo', x.nome + ' ' + x.periodo));
    const creaPdf = (x, base64) => Rete.post('/locale/pdf', { html: htmlDi(x), nome: nomeDi(x), apri: !base64, base64: !!base64 });
    // "Riepilogo ottobre 2026": il mese a metà frase va minuscolo (nel titolo del PDF resta "Ottobre 2026").
    const allegato = x => (x.numero ? 'Rapportino ' + x.numero : 'Riepilogo ' + x.periodo.charAt(0).toLowerCase() + x.periodo.slice(1)) + ' · ' + RL.nLavori(x.lavori.length);

    // L'anteprima della pagina del destinatario scelto: com'è fatta, coi numeri veri.
    const foglioA4 = h('div', { class: 'foglio-a4', 'aria-hidden': 'true' });
    function disegnaAnteprima() {
      const x = gruppi[scelto];
      const t = C.totali(x.lavori);
      aggiungi(svuota(foglioA4), [
        h('div', { class: 'testa-a4' }, h('span', null, imp.RAGIONE_SOCIALE || 'Lo studio'), h('span', null, x.numero || x.periodo)),
        h('div', { class: 'linea-a4' }),
        h('div', { class: 'parti-a4' }, h('span', null, imp.RAGIONE_SOCIALE || ''), h('span', null, x.nome)),
        x.lavori.slice(0, 10).map(r => h('div', { class: 'riga-a4' }, h('span', null, (x.numero ? (r.progetto || r.idCommessa || '') + '  ' : dataBreve(r.data) + '  ') + (r.descrizione || '')),
          h('span', null, conImporti.checked ? C.euro(r.totale) : C.ore(r.oreTotali)))),
        x.lavori.length > 10 ? h('div', { class: 'riga-a4' }, h('span', null, '… e altri ' + (x.lavori.length - 10))) : null,
        h('div', { class: 'tot-a4' }, conImporti.checked ? C.euro(t.totale) : C.ore(t.ore))]);
    }
    conImporti.addEventListener('change', disegnaAnteprima);

    const schede = h('div', { class: 'destinatari' });
    function disegnaSchede() {
      aggiungi(svuota(schede), gruppi.map(x => {
        const sceglila = () => { if (scelto !== x.i) { scelto = x.i; disegnaSchede(); disegnaAnteprima(); } };
        const t = C.totali(x.lavori);
        return h('div', { class: 'dest' + (x.i === scelto ? ' scelta' : '') + (x.inviata ? ' inviata' : ''), 'data-destinatario': x.nome, onclick: sceglila },
          h('div', { class: 'dest-testa' }, iniziali(x.nome, true),
            h('span', { class: 'testi' }, h('b', null, x.nome), h('span', null, RL.nLavori(x.lavori.length) + (soldi() ? ' · ' + C.euro(t.totale) : ''))),
            x.inviata ? h('span', { class: 'pill p-verde' }, 'Inviata') : null),
          x.inviata ? null : campo('A', x.a, x.errore || null),
          h('div', { class: 'allegato' }, icona('graffetta', 16, 2.2), h('span', null, allegato(x)), W.Modelli.sigla(x.numero ? D.modelloRapportino(x.lavori, x.lavori[0].data) : 'RAP-03')),
          x.inviata ? null : x.aperto ? h('div', { class: 'fila', style: { display: 'flex', flexDirection: 'column', gap: '12px' } },
            campo('Oggetto', x.oggetto), campo('Copia anche a', x.cc), campo('Messaggio', x.messaggio))
            : h('div', { class: 'oggetto-dest' }, h('span', { class: 'tenue' }, x.oggetto.value),
              h('button', { type: 'button', class: 'btn collegamento', onclick: e => { e.stopPropagation(); x.aperto = true; sceglila(); disegnaSchede(); x.oggetto.focus(); } }, 'Cambia il messaggio')));
      }));
    }

    const rimaste = () => gruppi.filter(x => !x.inviata);
    const bottoneInvia = h('button', { type: 'button', class: 'btn grande giallo', 'data-visita': 'invia-email', 'data-azione': 'invia-email', onclick: () => manda(false) });
    const etichettaInvia = () => { const n = rimaste().length; bottoneInvia.textContent = n === 1 ? 'Invia l\'email' : 'Invia ' + n + ' email'; };

    async function manda(aMe) {
      const daMandare = aMe ? [gruppi[scelto]] : rimaste();
      // Prima i controlli: ogni email ha il suo indirizzo (niente parte a metà per un campo vuoto).
      if (!aMe) {
        const senza = daMandare.find(x => !x.a.value.trim());
        if (senza) {
          senza.errore = 'Manca l\'indirizzo: scrivilo qui (lo puoi salvare in Clienti)';
          scelto = senza.i;
          disegnaSchede(); disegnaAnteprima();
          senza.a.focus();
          return;
        }
      }
      let fatte = 0;
      for (const x of daMandare) {
        const ok = await lavora(aMe ? 'Mando la copia' : 'Mando l\'email a ' + x.nome, async () => {
          const pdf = await creaPdf(x, true);
          const ris = await Rete.post('/server/inviaEmail', {
            a: x.a.value.trim(), cc: x.cc.value.trim(), oggetto: x.oggetto.value, messaggio: x.messaggio.value,
            allegati: pdf && pdf.base64 ? [{ nome: pdf.nome, base64: pdf.base64, mime: 'application/pdf' }] : [],
            ids: x.lavori.map(r => r.id), aMe: !!aMe,
          });
          accogli(ris.rapportini);
          return true;
        });
        if (!ok) { disegnaSchede(); etichettaInvia(); if (fatte) ridisegna(); return; }
        if (aMe) { avviso('Copia mandata alla tua casella'); return; }
        x.inviata = true;
        fatte += 1;
      }
      chiudi();
      const dove = daMandare.length === 1 ? 'Email mandata a ' + daMandare[0].a.value.trim() : daMandare.length + ' email mandate';
      avviso(dove + (S.esempio ? ' (esempio: non è partito niente)' : ''));
      ridisegna();
      Visita.azione('invia-email');
    }

    async function soloPdf() {
      if (S.esempio) { avviso('Nella visita il PDF non si crea'); return; }
      let ultimo = null;
      for (const x of gruppi) {
        const ok = await lavora('Preparo il PDF', () => creaPdf(x, false));
        if (!ok) return;
        ultimo = ok;
      }
      chiudi();
      avviso(gruppi.length === 1 ? 'PDF salvato in ' + ultimo.percorso : gruppi.length + ' PDF salvati, l\'ultimo in ' + ultimo.percorso);
    }

    const altro = h('button', { type: 'button', class: 'tondo piccolo', 'aria-label': 'Altre azioni', title: 'Altre azioni' }, icona('altro', 18));
    altro.addEventListener('click', () => apriMenu(altro, [{ testo: 'Mandane una copia a me', fn: () => manda(true) }]));
    const daSegnare = lista.filter(r => r.stato !== 'FATTURATO');
    const t = C.totali(lista);
    const titolo = unoSolo ? 'Invio rapportino' : 'Invio rapportini';

    disegnaSchede();
    disegnaAnteprima();
    etichettaInvia();
    const contenuto = h('div', { class: 'riepilogo-f invio-f' },
      h('div', { class: 'anteprima' }, foglioA4),
      h('div', { class: 'scelte' },
        h('div', { class: 'titolo-r' },
          h('div', null, h('span', { class: 'secondario', 'data-titolo-invio': '' }, titolo + ' · ' + (unoSolo ? RL.unRapportino(lista) : periodoDi(lista).toLowerCase())),
            h('b', null, (gruppi.length === 1 ? gruppi[0].nome : gruppi.length + ' clienti') + (soldi() ? ' · ' + C.euro(t.totale) : ''))),
          altro, tondo('chiudi', 'Chiudi', () => chiudi(), 'piccolo')),
        schede,
        h('div', { class: 'spunte-invio' },
          soldi() ? h('label', { class: 'spunta-campo' }, conImporti, 'Con gli importi') : null,
          h('label', { class: 'spunta-campo' }, conFoto, 'Con le foto degli scontrini')),
        h('div', { class: 'bottoni' },
          h('button', { type: 'button', class: 'btn testo grande', onclick: () => chiudi() }, 'Annulla'),
          h('button', { type: 'button', class: 'btn grande', onclick: soloPdf }, 'Solo i PDF'),
          bottoneInvia),
        daSegnare.length ? h('button', { type: 'button', class: 'btn collegamento', style: { alignSelf: 'center' }, onclick: async () => {
          chiudi();
          await cambiaStato(daSegnare, 'INVIATO');
        } }, 'Segna inviati senza email') : null));
    chiudi = finestra({ contenuto, larghezza: 'media', titolo, fuoco: false });
  }

  // ----------------------------------------------------------------------- il rapportino da scrivere

  /** Le ultime coppie cliente-commessa usate: le schede da toccare per prime. */
  function recenti(quante) {
    const visti = new Set();
    const out = [];
    C.ordina(attivi(), 'data', -1).forEach(r => {
      const k = (r.idCliente || r.cliente) + '|' + (r.idCommessa || r.commessa);
      if (visti.has(k) || out.length >= quante || !r.cliente) return;
      visti.add(k);
      out.push(r);
    });
    return out;
  }

  /**
   * I km da proporre in un lavoro (12/11/2026, regole-km.js): "Ultima volta" per lo stesso posto e "Dallo studio" (kmStudio
   * che il server mette su progetti, commesse e clienti). l = { idCliente, idCommessa, idProgetto, progettoNuovo }.
   */
  function kmProposti(l, escludi, kmPrima) {
    const idProgetto = l.idProgetto !== undefined && l.idProgetto !== null && l.idProgetto !== '' ? l.idProgetto : (l.progettoNuovo ? l.progettoNuovo.idLocale : '');
    const progetto = l.progettoNuovo || (idProgetto !== '' ? (S.ana.progetti || []).find(p => String(p.id) === String(idProgetto)) : null) || null;
    // Dal più recente: a parità di giorno conta il primo dell'elenco.
    const storico = C.ordina(attivi().filter(r => r.idLocale !== escludi), 'data', -1)
      .map(r => ({ data: r.data, idCliente: r.idCliente || '', idCommessa: r.idCommessa || '', idProgetto: r.idProgetto === null || r.idProgetto === undefined ? '' : r.idProgetto, km: C.num(r.km) }));
    return RK.proposte({ lavoro: { idCliente: l.idCliente || '', idCommessa: l.idCommessa || '', idProgetto }, progetto, commessa: commessa(l.idCommessa) || null,
      cliente: cliente(l.idCliente) || null, storico, kmPrima: !!kmPrima });
  }

  /** I campi di un lavoro come li vuole salvaRapportino (gli stessi di un rapportino della 1.1). */
  function campiLavoro(l) {
    const out = { idLocale: l.idLocale, id: l.id || '' };
    ['idCliente', 'cliente', 'idCommessa', 'commessa', 'descrizione', 'luogo', 'noteSpese', 'noteInterne', 'ticket'].forEach(k => { out[k] = l[k] || ''; });
    ['oreLavoro', 'oreExtra', 'oreViaggio', 'km', 'spese'].forEach(k => { out[k] = C.num(l[k]); });
    out.idProgetto = l.idProgetto === undefined || l.idProgetto === '' ? null : l.idProgetto;
    if (l.tariffa !== undefined && l.tariffa !== null) out.tariffa = l.tariffa;
    return out;
  }

  /**
   * Un lavoro fatturato o dentro una fattura: si vede, non si cambia. Al salvataggio parte uguale (il server lo lascia
   * com'è). Dal 13/11/2026 il lavoro Inviato NON passa di qui: si cambia come gli altri e, se cambia, torna Da inviare.
   */
  function formaFerma(l, ctx) {
    const st = RL.statoVisto(l.stato);
    const perche = l.fattura ? 'È in ' + (l.fattura.etichetta || 'una fattura') + ': non si cambia.' : 'Fatturato: non si cambia.';
    // Il pulsante che lo sblocca sta qui, dove si prova a correggere (regola del 13/11/2026).
    const scrive = puo('rapportini', 2);
    let f;
    const sblocca = !ctx || !scrive ? null
      : l.fattura ? (l.fattura.stato === 'bozza' && puo('fatturazione') ? h('button', { type: 'button', class: 'btn piccolo', 'data-azione': 'apri-bozza-lavoro', onclick: () => { ctx.chiudi(); apriSuaFattura(l); } }, 'Apri la parcella pro-forma') : null)
      : st === 'FATTURATO' && puo('fatturazione', 2) && soldi() ? h('button', { type: 'button', class: 'btn piccolo', 'data-azione': 'non-ancora-fatturato', onclick: () => ctx.riporta(f) }, 'Non ancora fatturato')
      : null;
    const el = h('div', { class: 'lavoro-fermo' },
      h('div', { class: 'banda calma' }, icona('avviso', 20), h('span', { class: 'spazio' }, perche), sblocca),
      h('div', null, h('div', { style: { fontSize: '18px', fontWeight: '800' } }, l.cliente), h('div', { class: 't2' }, [commessaDi(l), progettoDi(l), l.prestazione].filter(Boolean).join(' · '))),
      dettagliFissi(l, true));
    // 11/11/2026: il conto del lavoro sta nella colonna a destra, come quello dei lavori da scrivere.
    const conto = soldi() ? h('div', { class: 'riassunto-lavoro' }, h('h3', null, 'Il conto'),
      h('div', { class: 'conto' }, righeDelConto(l), h('div', { class: 'tot' }, h('span', null, 'Totale del lavoro'), h('span', null, C.euro(l.totale))))) : null;
    f = { lavoro: l, fermo: true, el, conto, leggi: () => campiLavoro(l), valida: () => ({}), haErrori: () => false, riassunto: () => l, dataCambiata() {}, fuoco() {} };
    return f;
  }

  /** Il dettaglio di un lavoro senza le azioni (per il lavoro fermo dentro il modulo); senzaConto: il conto è a parte. */
  function dettagliFissi(r, senzaConto) {
    return h('div', { class: 'lavoro-dettagli' },
      h('div', { class: 'lavoro' }, r.descrizione || '—'),
      h('div', { class: 'tre-dati' },
        h('span', null, h('em', null, 'Ore'), h('b', null, C.ore(r.oreTotali))),
        h('span', null, h('em', null, 'Km'), h('b', null, C.numero(r.km) + ' km')),
        h('span', null, h('em', null, 'Spese'), h('b', null, C.num(r.spese) ? C.euro(r.spese) : '—'))),
      soldi() && !senzaConto ? h('div', { class: 'conto' }, righeDelConto(r), h('div', { class: 'tot' }, h('span', null, 'Totale del lavoro'), h('span', null, C.euro(r.totale)))) : null);
  }

  /**
   * Un lavoro da compilare o correggere: la sequenza di sempre (per chi, progetto, ore e strada, tariffa, il lavoro, spese,
   * luogo, nota, ticket, strumenti) col suo conto. esistente: il lavoro che c'è già; p: i dati di partenza (data, cliente,
   * commessa, progetto, ticket; copiaDa = "Copia il lavoro scelto"). ctx: data() = la data del rapportino, cambiato() =
   * qualcosa è cambiato (l'elenco dei lavori e i totali del giorno si aggiornano).
   */
  function formaLavoro(esistente, predefiniti, ctx) {
    const p = predefiniti || {};
    const c0 = p.copiaDa || null;
    // 21/11/2026: la tariffa può essere zero; "scritta" vuol dire che c'è, anche zero.
    const tariffaScritta = t => t !== null && t !== undefined && t !== '';
    // 04/12/2026 (rapportino-lavori.md §9): nel rapportino con un cliente solo il lavoro nuovo nasce col cliente del rapportino.
    const clienteRap = ctx.unCliente && !esistente && !c0 && ctx.cliente().scelto ? ctx.cliente() : null;
    const r = esistente ? Object.assign({}, esistente) : {
      idLocale: 'U-' + Date.now().toString(36) + Math.random().toString(36).slice(2, 8),
      idCliente: c0 ? c0.idCliente || '' : clienteRap ? clienteRap.idCliente : p.idCliente || '', cliente: c0 ? c0.cliente || '' : clienteRap ? clienteRap.cliente : '',
      idCommessa: c0 ? c0.idCommessa || '' : p.idCommessa || '', commessa: c0 && c0.idCommessa ? c0.commessa || '' : '',
      oreLavoro: 0, oreExtra: 0, oreViaggio: 0, km: '', spese: '',
      tariffa: c0 && tariffaScritta(c0.tariffa) ? c0.tariffa : null, descrizione: '', luogo: c0 ? c0.luogo || '' : p.luogo || '', ticket: '', noteSpese: '', noteInterne: '',
      // Fase 5 (§3.3): dal ticket il lavoro nasce già con cliente, commessa e luogo; il numero lo scrive il server.
      idTicket: p.idTicket || null, numeroTicket: p.numeroTicket || '',
      // 03/11/2026: dal progetto il lavoro nasce già con cliente, commessa e progetto (copiato: lo stesso del lavoro scelto).
      idProgetto: c0 ? (c0.idCommessa ? c0.idProgetto || null : null) : p.idProgetto || null,
      // 1.11.0: anche la prestazione, se la commessa è la stessa.
      idPrestazione: c0 && c0.idCommessa ? c0.idPrestazione || null : null, prestazione: c0 && c0.idCommessa && c0.idPrestazione ? c0.prestazione || '' : '',
    };
    if (r.idCliente && !r.cliente) r.cliente = (cliente(r.idCliente) || {}).nome || '';
    if (r.idCommessa && !r.commessa) r.commessa = (commessa(r.idCommessa) || {}).descrizione || '';

    const m = {
      idCliente: r.idCliente, cliente: r.cliente, idCommessa: r.idCommessa, commessa: r.commessa, codiceProposto: '',
      sceltaFatta: !!r.cliente, commessaFatta: !!esistente || !!r.idCommessa || !!r.idTicket, nuovoCliente: false,
      // 03/11/2026 (progetti.md §4.6): il progetto della commessa, scelto (idProgetto) o nuovo (progettoNuovo, per una commessa nuova).
      idProgetto: r.idProgetto !== undefined && r.idProgetto !== null && r.idProgetto !== '' ? r.idProgetto : null, progettoNuovo: null,
      // 1.11.0 (rapportino-lavori.md §10): la prestazione della commessa, scelta (idPrestazione) o nuova (prestazioneNuova,
      // solo per una commessa nuova: su una commessa che c'è già si crea subito).
      idPrestazione: r.idPrestazione !== undefined && r.idPrestazione !== null && r.idPrestazione !== '' ? r.idPrestazione : null, prestazioneNuova: r.prestazioneNuova || null,
    };
    let errori = {};
    // Con la funzione Progetti accesa il lavoro chiede il progetto; con Commesse spenta non chiede la commessa.
    // Dal 06/11/2026 progetto e commessa sono obbligatori solo per Elettrodinamica (RP.progettoObbligatorio, dal nome del
    // cliente): per gli altri il progetto si sceglie ma c'è "Nessun progetto", e torna "Senza commessa".
    const conProgetti = progettiAccesi();
    const conCommesse = funzioneAccesa('commesse');
    const obbligatorio = () => conProgetti && RP.progettoObbligatorio(m.cliente);
    /** I progetti che si possono scegliere: gli aperti della commessa (e quello già scelto). */
    const progettiDellaCommessa = () => RP.perRapportino(S.ana.progetti || [], m.idCommessa, m.idProgetto);
    /** Cambiata la commessa: il progetto di prima non vale più; se la commessa ne ha uno solo aperto, è quello. */
    function progettoDaCommessa() {
      m.progettoNuovo = null;
      const solo = conProgetti && m.idCommessa ? RP.sceltoDaSolo(S.ana.progetti || [], m.idCommessa) : null;
      m.idProgetto = solo ? solo.id : null;
      delete errori.progetto;
    }
    if (conProgetti && !esistente && !m.idProgetto && m.idCommessa) progettoDaCommessa();
    /** Cambiati cliente o commessa: la prestazione di prima non vale più (e non se ne sceglie una da sola). */
    function togliPrestazione() {
      m.idPrestazione = null;
      m.prestazioneNuova = null;
      r.prestazione = '';
    }
    // La commessa a cui appartiene la prestazione scelta: cambiata la commessa (in qualunque modo), la prestazione va via.
    const chiaveCommessa = () => (m.idCommessa ? String(m.idCommessa).toUpperCase() : m.commessa ? 'nuova:' + C.normalizza(m.commessa) : '');
    let commessaDellaPrestazione = chiaveCommessa();
    function controllaPrestazione() {
      const k = chiaveCommessa();
      if (k !== commessaDellaPrestazione) { togliPrestazione(); commessaDellaPrestazione = k; }
    }

    const v = {
      ricerca: h('input', { type: 'search', placeholder: 'Scrivi il nome', 'aria-label': 'Cerca il cliente' }),
      nuovaCommessa: h('input', { type: 'text', placeholder: 'Come la chiami tu', 'aria-label': 'Il nome della commessa nuova' }),
      cercaProgetto: h('input', { type: 'search', placeholder: 'Cerca un progetto', 'aria-label': 'Cerca un progetto' }),
      cercaPrestazione: h('input', { type: 'search', placeholder: 'Cerca una prestazione', 'aria-label': 'Cerca una prestazione' }),
      descrizione: h('textarea', { rows: 4, 'aria-label': 'Lavoro svolto', 'data-campo': 'descrizione' }),
      luogo: h('input', { type: 'text', value: r.luogo || '' }),
      ticket: h('input', { type: 'text', value: r.ticket || '' }),
      noteInterne: h('textarea', { rows: 2 }),
    };
    v.descrizione.value = r.descrizione || '';
    v.noteInterne.value = r.noteInterne || '';
    let commessaDellaBarra = null;
    let commessaDellaBarraPrestazione = null;

    const clienteScelto = () => (m.idCliente && cliente(m.idCliente)) || null;
    const regoleAttuali = () => C.regoleDi(clienteScelto(), S.ana.gruppi, S.ana.impostazioni, commessa(m.idCommessa));
    // Il codice che avrà una commessa nuova: si vede subito, come vuole lo studio.
    const codiceNuovo = () => prossimoCodiceCommessa(new Date(ctx.data() || Date.now()).getFullYear());
    const sottoCliente = c => (c && c.tariffaFissa !== null && c.tariffaFissa !== undefined) ? 'Tariffa fissa ' + C.numero(c.tariffaFissa) + ' €/h' : 'Tariffa libera';

    const zonaPerChi = h('div', { class: 'fila', style: { display: 'flex', flexDirection: 'column', gap: '10px' } });
    // 1.8.0: le pillole dei km (Ultima volta, Dallo studio, Senza auto) stanno sotto le righe, per la riga dei km.
    const zonaKm = h('div', { class: 'pillole pillole-km', 'data-zona': 'km' });
    const zonaErroreRighe = h('div', { class: 'errore-righe' });
    const zonaConto = h('div', { class: 'conto-vivo' });
    const zonaAltro = h('div', { class: 'fila', style: { display: 'flex', flexDirection: 'column', gap: '14px' } });
    const campoDescrizione = h('div');
    let luogoAperto = !!r.luogo;
    let notaAperta = !!r.noteInterne;
    // Fase 6 (§3.9): gli strumenti usati, chiusi in una riga come la nota; dal ticket di tipo Verifica già aperti.
    const conStrumenti = puo('mezzi') && !eEsterno();
    const strumentiScelti = (r.strumenti || []).map(s => ({ idAttrezzatura: s.idAttrezzatura, confermato: !!s.confermato, nome: s.nome, codice: s.codice, scadeAllora: s.scadeAllora, statoAllora: s.statoAllora }));
    let strumentiAperti = strumentiScelti.length > 0 || !!p.verifica;
    let catalogo = null;
    const zonaStrumenti = h('div', { class: 'fila', style: { display: 'flex', flexDirection: 'column', gap: '10px' } });

    /*
     * 1.8.0 (invoice.md §1, foto 1 della richiesta): dopo Per chi e il Lavoro svolto, le Righe, "basate sui Servizi e
     * Prodotti già esistenti"; nelle righe "tutto ciò che ha un prezzo" (ore, km, indennità): al posto delle ore coi
     * pulsanti, della tariffa, dei km e di "+ Indennità". Un lavoro nuovo, scelto il cliente, parte dalle righe che quel
     * cliente usa (righeSolite) con la quantità vuota; poi il prezzo delle ore segue la tariffa proposta e la quantità dei
     * km la proposta della 1.3.3, finché la persona non le cambia.
     */
    const attivitaStudio = RRi.attivitaDa(S.ana.impostazioni && S.ana.impostazioni.ATTIVITA_ATECO);
    const attivitaBase = attivitaStudio.length ? attivitaStudio[0].codice : '';
    const righeIniziali = esistente ? RRi.righeDelLavoro(esistente)
      : c0 ? (c0.righeTutte || c0.righe || []).map(x => Object.assign({}, x, { quantita: null, prezzoAuto: false })) : [];
    // Le righe scritte (o copiate) non si rifanno da sole quando cambia il cliente.
    let righeToccate = !!esistente || righeIniziali.length > 0;
    // La riga dei km a cui Wisper ha scritto la quantità (e quale), finché la persona non la cambia.
    let rigaKmAuto = null;
    let kmAutoValore = null;
    /** Le regole del lavoro per i prezzi fissi: quelle congelate se resta sullo stesso cliente e commessa (§1.4). */
    function regoleRighe() {
      const g = regoleAttuali();
      const stessa = esistente && m.idCliente === esistente.idCliente && String(m.idCommessa || '').toUpperCase() === String(esistente.idCommessa || '').toUpperCase();
      if (!stessa || esistente.euroKm === null || esistente.euroKm === undefined) return g;
      return Object.assign({}, g, { euroKm: C.num(esistente.euroKm), maggExtra: C.num(esistente.maggExtra), pagaViaggio: esistente.pagaViaggio === true,
        kmRimborsati: esistente.kmRimborsati !== false, tariffaFissa: g.tariffaFissa !== null && g.tariffaFissa !== undefined ? C.num(esistente.tariffa) : null });
    }
    const tabRighe = W.Righe.crea({
      righe: righeIniziali, soldi: soldi(), attivita: attivitaStudio,
      imposto: genere => RRi.prezzoImposto(genere, regoleRighe()),
      cambiato: () => { if (errori.righe) { delete errori.righe; disegnaErroreRighe(); } aggiornaConto(); },
      toccata: (riga, quale) => { righeToccate = true; if (riga === rigaKmAuto && quale === 'quantita') rigaKmAuto = null; },
      sotto: zonaKm,
    });

    /**
     * Cambiati cliente o commessa: un lavoro nuovo senza righe scritte prende quelle del cliente; il prezzo delle ore
     * messo da Wisper segue la tariffa proposta (la commessa, o l'ultima del cliente); i prezzi fissi si rimettono.
     */
    function proponiRighe() {
      if (!esistente) {
        const tariffa = C.tariffaProposta(clienteScelto(), S.rapportini, commessa(m.idCommessa));
        if (!righeToccate) {
          rigaKmAuto = null;
          tabRighe.imposta(RRi.proposte(clienteScelto(), regoleRighe(), tariffa, attivitaBase).map(x => Object.assign(x, { prezzoAuto: true })));
        }
        if (tariffa !== null && tariffa !== undefined) tabRighe.righe().forEach(x => { if (x.prezzoAuto && RRi.genereRiga(x) === 'ore') x.prezzo = tariffa; });
      }
      tabRighe.ridisegna();
      disegnaKm();
    }

    function scegliCliente(c, nuovo) {
      m.idCliente = c ? c.id : '';
      m.cliente = c ? c.nome : nuovo;
      m.sceltaFatta = true;
      m.commessaFatta = false;
      m.idCommessa = '';
      m.commessa = '';
      m.codiceProposto = '';
      m.idProgetto = null;
      m.progettoNuovo = null;
      togliPrestazione();
      delete errori.cliente;
      proponiRighe();
      disegnaPerChi();
      aggiornaConto();
    }

    function disegnaPerChi() {
      svuota(zonaPerChi);
      disegnaPerChi0();
      nascondiPerChiVuoto();
      // 12/11/2026: col progetto (o la commessa) cambia anche il posto, e i km proposti con lui.
      disegnaKm();
      ctx.cambiato();
    }

    /**
     * 04/12/2026 (rapportino-lavori.md §9, Manuel: "vorrei selezionare il cliente una sola volta, all'inizio"): nel
     * rapportino con un cliente solo la scelta del cliente è del rapportino (ctx.scegliCliente la porta in tutti i lavori)
     * e si vede finché manca o mentre lo si cambia; nel rapportino di prima con più clienti è del lavoro, come prima.
     */
    const sceltaClienteAperta = () => (ctx.unCliente ? !ctx.cliente().scelto || ctx.cambiando() : !m.sceltaFatta);
    async function prendiCliente(c, nome) {
      if (ctx.unCliente) return ctx.scegliCliente(c, nome);
      scegliCliente(c, nome);
      return true;
    }

    function disegnaPerChi0() {
      controllaPrestazione();
      if (sceltaClienteAperta()) {
        const rec = recenti(4);
        if (rec.length) {
          aggiungi(zonaPerChi, [h('div', { class: 'griglia-scelte' }, rec.map(x => h('button', {
            type: 'button', class: 'scelta-card', title: [x.cliente, conCommesse ? x.commessa : ''].filter(Boolean).join(' · '), onclick: async () => {
              const c = cliente(x.idCliente);
              if (!(await prendiCliente(c, x.cliente))) return;
              m.idCommessa = conCommesse ? x.idCommessa : ''; m.commessa = conCommesse ? x.commessa : ''; m.commessaFatta = true;
              progettoDaCommessa();
              proponiRighe(); disegnaPerChi(); aggiornaConto();
            },
          }, iniziali(x.cliente, true), h('span', { class: 'testi' }, h('b', null, x.cliente), conCommesse ? h('span', null, x.commessa || 'Senza commessa') : null))))]);
        }
        aggiungi(zonaPerChi, [h('label', { class: 'cerca' }, icona('cerca', 18), v.ricerca)]);
        const testo = v.ricerca.value.trim();
        if (testo) {
          const trovati = clientiAttivi().filter(c => C.normalizza([c.nome].concat(c.alias || []).join(' ')).indexOf(C.normalizza(testo)) >= 0)
            .sort((a, b) => a.nome.localeCompare(b.nome, 'it')).slice(0, 6);
          trovati.forEach(c => aggiungi(zonaPerChi, [h('button', { type: 'button', class: 'scelta-card', title: c.nome, onclick: () => prendiCliente(c) },
            iniziali(c.nome, true), h('span', { class: 'testi' }, h('b', null, c.nome), h('span', null, sottoCliente(c))))]));
          if (!trovati.some(c => C.normalizza(c.nome) === C.normalizza(testo))) {
            // Un cliente nuovo ha la tariffa libera: Elettrodinamica, l'unica fissa, c'è già.
            aggiungi(zonaPerChi, [h('button', { type: 'button', class: 'pillola tratteggiata', style: { alignSelf: 'flex-start' }, onclick: () => prendiCliente(null, testo) }, '+ Cliente nuovo «' + testo + '»')]);
          }
        }
        if (errori.cliente) aggiungi(zonaPerChi, [h('div', { class: 'campo' }, h('div', { class: 'errore' }, errori.cliente))]);
        return;
      }
      // Il cliente del rapportino sta in cima alla colonna dei lavori: qui solo commessa e progetto.
      if (!ctx.unCliente) aggiungi(zonaPerChi, [h('div', { class: 'scelta-card scelta' }, iniziali(m.cliente, true),
        h('span', { class: 'testi' }, h('b', null, m.cliente), h('span', null, m.idCliente ? sottoCliente(clienteScelto()) : 'Cliente nuovo · tariffa libera')),
        h('button', { type: 'button', class: 'btn collegamento', onclick: () => { m.sceltaFatta = false; disegnaPerChi(); setTimeout(() => v.ricerca.focus(), 20); } }, 'Cambia'))]);
      // Commesse spenta (progetti.md §5): il lavoro non chiede la commessa (né il progetto).
      if (!conCommesse) return;
      const aperte = m.idCliente ? S.ana.commesse.filter(x => x.idCliente === m.idCliente && !x.modello && ((x.stato === 'APERTA' && !x.archiviata) || x.id === m.idCommessa)) : [];
      const pill = (testo, scelta, fn, attr) => h('button', Object.assign({ type: 'button', class: 'pillola' + (scelta ? ' scelta' : ''), onclick: fn }, attr || {}), testo);
      const commessaScelta = () => { progettoDaCommessa(); proponiRighe(); disegnaPerChi(); aggiornaConto(); };
      aggiungi(zonaPerChi, [h('div', { class: 'etichetta' }, 'Commessa'),
        h('div', { class: 'pillole' },
          aperte.map(x => pill(x.id + ' · ' + x.descrizione, m.idCommessa === x.id, () => { m.idCommessa = x.id; m.commessa = x.descrizione; m.codiceProposto = ''; m.commessaFatta = true; commessaScelta(); })),
          m.commessa && !m.idCommessa ? pill(m.codiceProposto + ' · ' + m.commessa + ' (nuova)', true, () => {}) : null,
          // Con i progetti accesi un lavoro di Elettrodinamica ha sempre commessa e progetto (§4.6): niente "Senza commessa".
          obbligatorio() ? null : pill('Senza commessa', m.commessaFatta && !m.commessa, () => { m.idCommessa = ''; m.commessa = ''; m.codiceProposto = ''; m.commessaFatta = true; proponiRighe(); disegnaPerChi(); aggiornaConto(); })),
        h('div', { class: 'riga-nuova-commessa' }, h('div', { style: { flex: '1', minWidth: '0' } }, campo(null, v.nuovaCommessa)),
          h('button', { type: 'button', class: 'btn', onclick: () => {
            const n = v.nuovaCommessa.value.trim();
            if (!n) { v.nuovaCommessa.focus(); return; }
            m.idCommessa = ''; m.commessa = n; m.codiceProposto = codiceNuovo(); m.commessaFatta = true; v.nuovaCommessa.value = ''; progettoDaCommessa(); proponiRighe(); disegnaPerChi(); aggiornaConto();
          } }, 'Commessa nuova'))]);
      if (!conProgetti) { disegnaPrestazione(pill); return; }
      const commessaNuova = !!(m.commessa && !m.idCommessa);
      if (!m.idCommessa && !commessaNuova) {
        if (errori.progetto) aggiungi(zonaPerChi, [h('div', { class: 'campo' }, h('div', { class: 'errore' }, errori.progetto))]);
        return;
      }
      // Il progetto (progetti.md §4.6): gli aperti della commessa; uno solo aperto è già scelto.
      // 21/11/2026 (Andrea: "deve essere come quella delle commesse: prima i vari progetti, poi la barra di ricerca, e
      // sotto il tasto per creare un nuovo progetto, e [...] il tasto per farlo senza progetto nella stessa posizione di
      // quello per le commesse"): i progetti, per ultimo "Senza progetto" (dov'è "Senza commessa"; solo per chi non è
      // Elettrodinamica), poi la barra, che cerca fra i progetti della commessa, e sotto "Nuovo progetto".
      const scelti = commessaNuova ? [] : progettiDellaCommessa();
      const puoCreare = puo('progetti', 2);
      const nuovo = m.progettoNuovo;
      const facoltativo = !obbligatorio();
      // Cambiata la commessa, quello che si cercava nell'altra non vale più.
      const commessaOra = m.idCommessa || (m.codiceProposto || '') + '' + (m.commessa || '');
      if (commessaOra !== commessaDellaBarra) { v.cercaProgetto.value = ''; commessaDellaBarra = commessaOra; }
      const pillole = scelti.map(x => ({ x, el: pill(RP.etichetta(x), String(m.idProgetto) === String(x.id), () => { m.idProgetto = x.id; m.progettoNuovo = null; v.cercaProgetto.value = ''; delete errori.progetto; disegnaPerChi(); },
        { title: x.intestatoA ? 'Intestato a ' + x.intestatoA : '' }) }));
      const nienteTrovato = h('p', { class: 'vuoto sinistra' }, 'Nessun progetto con questo testo.');
      nienteTrovato.hidden = true;
      // La barra nasconde le pillole che non c'entrano, senza ridisegnare (il cursore resta dov'è); quella scelta si vede sempre.
      // 04/12/2026 (rapportino-lavori.md §9, Manuel: "mostrerei solo l'ultimo progetto [...] Per trovare gli altri uso la
      // ricerca testuale"): con la barra vuota solo l'ultimo progetto e quello scelto (RP.inVista).
      const filtra = () => {
        const testo = v.cercaProgetto.value.trim();
        const t = C.normalizza(testo);
        const visti = new Set(RP.inVista(S.ana.progetti || [], m.idCommessa, m.idProgetto, testo, S.rapportini).map(x => String(x.id)));
        let viste = 0;
        pillole.forEach(p => { const si = String(m.idProgetto) === String(p.x.id) || visti.has(String(p.x.id)); p.el.hidden = !si; if (si) viste++; });
        nienteTrovato.hidden = !(t && pillole.length && !viste);
      };
      v.cercaProgetto.oninput = filtra;
      aggiungi(zonaPerChi, [h('div', { class: 'etichetta' }, 'Progetto'),
        h('div', { class: 'pillole', 'data-campo': 'progetto' },
          pillole.map(p => p.el),
          nuovo ? pill((nuovo.codice || nuovo.codiceVisto ? (nuovo.codice || nuovo.codiceVisto) + ' · ' : '') + (nuovo.descrizione || 'Progetto') + ' (nuovo)', true, () => nuovoProgetto()) : null,
          facoltativo ? pill('Senza progetto', !m.idProgetto && !nuovo, () => { m.idProgetto = null; m.progettoNuovo = null; v.cercaProgetto.value = ''; delete errori.progetto; disegnaPerChi(); }) : null),
        nienteTrovato,
        // La barra e, sotto, il pulsante: lo stesso blocco di "Come la chiami tu" e "Commessa nuova".
        scelti.length || puoCreare ? h('div', { class: 'riga-nuova-commessa' },
          h('label', { class: 'cerca', 'data-campo': 'cerca-progetto' }, icona('cerca', 18), v.cercaProgetto),
          puoCreare && !nuovo ? h('button', { type: 'button', class: 'btn', 'data-azione': 'nuovo-progetto', onclick: () => nuovoProgetto() }, 'Nuovo progetto') : null) : null,
        !scelti.length && !nuovo && !puoCreare && !facoltativo ? h('p', { class: 'vuoto sinistra' }, 'Nessun progetto aperto in questa commessa.') : null,
        errori.progetto ? h('div', { class: 'campo' }, h('div', { class: 'errore' }, errori.progetto)) : null]);
      filtra();
      disegnaPrestazione(pill);
    }

    /**
     * 08/12/2026 (rapportino-lavori.md §10, Andrea: "nei rapportini sotto ai progetti bisogna aggiungere con lo stesso
     * stile e modo di interagire la possibilità di scegliere la prestazione a cui si riferisce il rapportino, con la
     * possibilità anche di crearne una nuova sul momento (come con commesse e progetti)"): le prestazioni della commessa
     * (tutte, nel loro ordine: sono poche), per ultimo "Senza prestazione" (dov'è "Senza commessa"), poi la barra che cerca
     * fra loro e sotto "Nuova prestazione" (per chi può cambiare le commesse). Non se ne sceglie mai una da sola.
     */
    function disegnaPrestazione(pill) {
      const commessaNuova = !!(m.commessa && !m.idCommessa);
      if (!m.idCommessa && !commessaNuova) return;
      const lista = commessaNuova ? [] : RP.prestazioniDellaCommessa(S.ana.prestazioni || [], m.idCommessa);
      const puoCreare = puo('commesse', 2);
      const nuova = m.prestazioneNuova;
      // Una prestazione tolta dalla commessa dopo il lavoro: il lavoro la tiene (col nome scritto allora) finché non si cambia.
      const tolta = m.idPrestazione && !lista.some(x => String(x.id) === String(m.idPrestazione)) ? { id: m.idPrestazione, nome: r.prestazione || 'Prestazione tolta' } : null;
      if (!lista.length && !puoCreare && !nuova && !tolta) return;
      if (chiaveCommessa() !== commessaDellaBarraPrestazione) { v.cercaPrestazione.value = ''; commessaDellaBarraPrestazione = chiaveCommessa(); }
      const scegli = x => { m.idPrestazione = x.id; m.prestazioneNuova = null; r.prestazione = x.nome; v.cercaPrestazione.value = ''; disegnaPerChi(); };
      const pillole = lista.concat(tolta ? [tolta] : []).map(x => ({ x, el: pill(x.nome, String(m.idPrestazione) === String(x.id), () => scegli(x), { title: x.descrizione || '' }) }));
      const nienteTrovato = h('p', { class: 'vuoto sinistra' }, 'Nessuna prestazione con questo testo.');
      nienteTrovato.hidden = true;
      // Come la barra dei progetti: nasconde le pillole che non c'entrano senza ridisegnare; quella scelta si vede sempre.
      const filtra = () => {
        const testo = v.cercaPrestazione.value;
        const visti = new Set(RP.prestazioniInVista(lista, m.idCommessa, m.idPrestazione, testo).map(x => String(x.id)));
        let viste = 0;
        pillole.forEach(p => { const si = String(m.idPrestazione) === String(p.x.id) || visti.has(String(p.x.id)); p.el.hidden = !si; if (si) viste++; });
        nienteTrovato.hidden = !(testo.trim() && pillole.length && !viste);
      };
      v.cercaPrestazione.oninput = filtra;
      aggiungi(zonaPerChi, [h('div', { class: 'etichetta' }, 'Prestazione'),
        h('div', { class: 'pillole', 'data-campo': 'prestazione' },
          pillole.map(p => p.el),
          nuova ? pill(nuova.nome + ' (nuova)', true, () => nuovaPrestazione()) : null,
          pill('Senza prestazione', !m.idPrestazione && !nuova, () => { togliPrestazione(); v.cercaPrestazione.value = ''; disegnaPerChi(); })),
        nienteTrovato,
        lista.length || puoCreare ? h('div', { class: 'riga-nuova-commessa' },
          h('label', { class: 'cerca', 'data-campo': 'cerca-prestazione' }, icona('cerca', 18), v.cercaPrestazione),
          puoCreare && !nuova ? h('button', { type: 'button', class: 'btn', 'data-azione': 'nuova-prestazione', onclick: () => nuovaPrestazione() }, 'Nuova prestazione') : null) : null]);
      filtra();
    }

    /**
     * "Nuova prestazione" dal lavoro: nome (già scritto se la barra non trovava niente) e descrizione. Su una commessa che
     * c'è già la prestazione si crea subito (salvaPrestazione) e resta scelta; su una commessa nuova resta nel lavoro
     * (prestazioneNuova) e il server la crea con la commessa, quando si salva il rapportino.
     */
    function nuovaPrestazione() {
      const prima = m.prestazioneNuova;
      const nome = h('input', { type: 'text', 'aria-label': 'Nome della prestazione', value: prima ? prima.nome : RP.nomeNuovaPrestazione(S.ana.prestazioni || [], m.idCommessa, v.cercaPrestazione.value) });
      const descrizione = h('textarea', { rows: 3, 'aria-label': 'Descrizione della prestazione' });
      descrizione.value = prima ? prima.descrizione || '' : '';
      const zona = h('div', { class: 'fila' });
      let errore = '';
      const disegna = () => aggiungi(svuota(zona), [campo('Nome', nome, errore), campo('Descrizione', descrizione)]);
      disegna();
      let chiudi;
      const aggiungiLa = async () => {
        const n = nome.value.trim().replace(/\s+/g, ' ');
        if (!n) { errore = 'Scrivi come si chiama la prestazione'; disegna(); nome.focus(); return; }
        const d = descrizione.value.trim();
        if (!m.idCommessa) {
          m.prestazioneNuova = { idLocale: (prima && prima.idLocale) || 'PR-' + Date.now().toString(36) + Math.random().toString(36).slice(2, 6), nome: n, descrizione: d };
          m.idPrestazione = null;
          chiudi(); v.cercaPrestazione.value = ''; disegnaPerChi();
          return;
        }
        const ris = await lavora('Aggiungo la prestazione', () => Rete.post('/server/salvaPrestazione', { prestazione: { idCommessa: m.idCommessa, nome: n, descrizione: d } }));
        if (!ris || !ris.prestazione) return;
        const x = ris.prestazione;
        const i = (S.ana.prestazioni || []).findIndex(y => String(y.id) === String(x.id));
        if (i >= 0) S.ana.prestazioni[i] = Object.assign({}, S.ana.prestazioni[i], x); else (S.ana.prestazioni = S.ana.prestazioni || []).push(x);
        chiudi();
        m.idPrestazione = x.id; m.prestazioneNuova = null; r.prestazione = x.nome; v.cercaPrestazione.value = '';
        disegnaPerChi();
        avviso('Prestazione aggiunta alla commessa ' + m.idCommessa);
      };
      nome.addEventListener('keydown', e => { if (e.key === 'Enter') { e.preventDefault(); aggiungiLa(); } });
      chiudi = finestra({
        titolo: 'Nuova prestazione', corpo: zona,
        pulsanti: ['spazio',
          h('button', { type: 'button', class: 'btn testo grande', onclick: () => chiudi() }, 'Annulla'),
          h('button', { type: 'button', class: 'btn giallo grande', 'data-azione': 'aggiungi-prestazione', onclick: aggiungiLa }, prima ? 'Salva' : 'Aggiungi')],
      });
      setTimeout(() => nome.focus(), 40);
    }
    /** Il testo in cui la barra del progetto cerca: codice, descrizione e a chi è intestato. */
    const testoProgetto = x => C.normalizza([x.codice, x.descrizione, x.intestatoA].filter(Boolean).join(' '));

    /**
     * "Nuovo progetto" dal lavoro. Su una commessa che c'è già: il modulo dei progetti col codice proposto, il progetto
     * si crea subito (creaProgetto) e resta scelto. Su una commessa nuova: i dati restano nel lavoro (progettoNuovo) e
     * il server crea commessa e progetto insieme al rapportino (il codice, se vuoto, lo propone lui).
     */
    function nuovoProgetto() {
      // Quello che si è scritto nella barra senza trovare niente è la descrizione del progetto nuovo (come il nome scritto
      // per la commessa nuova): nel modulo è già lì, e si cambia.
      const scritto = v.cercaProgetto.value.trim();
      const trovato = scritto && m.idCommessa && progettiDellaCommessa().some(x => testoProgetto(x).indexOf(C.normalizza(scritto)) >= 0);
      const daBarra = scritto && !trovato ? { descrizione: scritto } : null;
      if (m.idCommessa) {
        Progetti.modulo(null, { idCommessa: m.idCommessa, fissa: true, dati: daBarra, dopo: x => { m.idProgetto = x.id; m.progettoNuovo = null; v.cercaProgetto.value = ''; delete errori.progetto; disegnaPerChi(); } });
        return;
      }
      Progetti.modulo(null, { senzaServer: true, nomeCommessa: (m.codiceProposto ? m.codiceProposto + ' · ' : '') + m.commessa + ' (nuova)', idCliente: m.idCliente, codiceCommessa: m.codiceProposto, dati: m.progettoNuovo || daBarra,
        dopo: d => {
          v.cercaProgetto.value = '';
          // Il codice proposto e non toccato va vuoto: il server lo propone di nuovo con la commessa vera.
          m.progettoNuovo = { idLocale: (m.progettoNuovo && m.progettoNuovo.idLocale) || 'P-' + Date.now().toString(36) + Math.random().toString(36).slice(2, 6), codice: d.proposto ? '' : d.codice, codiceVisto: d.codice, codiceProposto: false, intestatoA: d.intestatoA, dove: d.dove || '', descrizione: d.descrizione };
          m.idProgetto = null; delete errori.progetto; disegnaPerChi();
        } });
    }

    /**
     * 12/11/2026 (Manuel: i km "suggeriti in automatico"): in un lavoro nuovo la quantità della riga dei km si riempie da
     * sola con la proposta (regole-km.js) e la segue se cambiano cliente, commessa o progetto, finché la persona non la
     * cambia (o tocca una pillola). Un lavoro già salvato non cambia mai da solo. 1.8.0: le pillole stanno sotto le righe.
     */
    function disegnaKm() {
      const pr = kmProposti(m, r.idLocale, ctx.kmPrima && ctx.kmPrima(r.idLocale));
      const rk = RRi.rigaKm(tabRighe.righe());
      if (!esistente && rk && (rk.quantita === null || (rk === rigaKmAuto && rk.quantita === kmAutoValore))) {
        const nuovo = pr.proposta ? C.num(pr.proposta.km) : null;
        if (nuovo !== rk.quantita) {
          kmAutoValore = nuovo;
          rigaKmAuto = nuovo === null ? null : rk;
          tabRighe.quantita(rk, nuovo);
        }
      }
      const ultima = pr.ultima !== null && pr.ultima !== pr.studio;
      const studio = pr.studio !== null;
      svuota(zonaKm);
      if (!rk && !ultima && !studio) return;
      aggiungi(zonaKm, [h('span', { class: 'etichetta-km' }, 'Km:'),
        ultima ? h('button', { type: 'button', class: 'pillola piccola', 'data-km': 'ultima', onclick: () => impostaKm(pr.ultima) }, 'Ultima volta · ' + C.numero(pr.ultima) + ' km') : null,
        studio ? h('button', { type: 'button', class: 'pillola piccola', 'data-km': 'studio', onclick: () => impostaKm(pr.studio) }, 'Dallo studio · ' + C.numero(pr.studio) + ' km') : null,
        rk ? h('button', { type: 'button', class: 'pillola piccola', 'data-km': 'senza', onclick: () => impostaKm(0) }, 'Senza auto') : null]);
    }
    /** Una pillola dei km: la quantità della riga dei km (se non c'è, la riga dei km del cliente, o "Rimborso chilometrico"). */
    function impostaKm(n) {
      let rk = RRi.rigaKm(tabRighe.righe());
      if (!rk) {
        if (!n) return;
        const g = regoleRighe();
        const modello = RRi.proposte(clienteScelto(), g, null, attivitaBase).find(x => RRi.genereRiga(x) === 'km')
          || { idServizio: null, codice: '', nome: 'Rimborso chilometrico', unita: 'Km', prezzo: g.kmRimborsati === false ? 0 : C.num(g.euroKm), sconto: 0, aliquota: 22, attivita: attivitaBase };
        rk = tabRighe.aggiungi(Object.assign({}, modello, { id: RRi.nuovoId(tabRighe.righe()), quantita: null, prezzoAuto: true }));
      }
      rigaKmAuto = null;
      righeToccate = true;
      tabRighe.quantita(rk, n);
      aggiornaConto();
      disegnaKm();
    }

    /**
     * Quello che serve di rado, in una riga sola: le aggiunte che nei rapportini veri non si usano quasi mai. 03/12/2026
     * (Andrea: "devi rimuovere le Altre Spese sotto, le righe sono fatte apposta per comprendere anche questo tipo di
     * spese"): niente più Spese e Di cosa; un lavoro di prima che le ha le tiene uguali (le rimanda al server e il conto
     * le mostra), ma non si scrivono più qui.
     */
    function disegnaAltro() {
      const ticket = S.ana.impostazioni.TICKET_ATTIVO === 'SI' || r.ticket;
      const piu = [
        !luogoAperto ? h('button', { type: 'button', class: 'pillola tratteggiata', onclick: () => { luogoAperto = true; disegnaAltro(); v.luogo.focus(); } }, '+ Luogo') : null,
        !notaAperta ? h('button', { type: 'button', class: 'pillola tratteggiata', onclick: () => { notaAperta = true; disegnaAltro(); v.noteInterne.focus(); } }, '+ Una nota per te') : null,
        conStrumenti && !strumentiAperti ? h('button', { type: 'button', class: 'pillola tratteggiata', onclick: () => { strumentiAperti = true; disegnaAltro(); disegnaStrumenti(); } }, '+ Strumenti usati') : null,
      ].filter(Boolean);
      aggiungi(svuota(zonaAltro), [
        luogoAperto ? campo('Luogo', v.luogo) : null,
        ticket ? campo('Ticket', v.ticket) : null,
        notaAperta ? campo('Nota per te, non va al cliente', v.noteInterne) : null,
        conStrumenti && strumentiAperti ? zonaStrumenti : null,
        piu.length ? h('div', { class: 'pillole' }, piu) : null]);
    }
    /**
     * Gli strumenti usati (fase6.md §3.8, §3.9): i miei strumenti come schede con lo stato della taratura alla data del
     * rapportino (ricalcolato dalla data, come il telefono senza rete), "Come l'ultima volta qui", "Altro strumento".
     * Non conforme, al laboratorio, guasto: spento, il tocco dice perché. Scaduto: si usa solo confermando (con
     * TARATURA_BLOCCO = "blocco" non si sceglie), e la conferma resta scritta nel lavoro.
     */
    const statoAllaData = s => {
      const prea = Number(S.ana.impostazioni.TARATURA_PREAVVISO_GIORNI) || 30;
      if (s.ultimaTaratura !== undefined || s.controllo !== undefined) return window.WisperRegolePersone.statoTaratura({ controllo: s.controllo, ultima: s.ultimaTaratura || null, fuoriUso: s.fuoriUso, inLaboratorio: s.stato === 'laboratorio' }, ctx.data() || C.oggiIso(), prea) || s.taratura || null;
      return s.taratura || null;
    };
    function disegnaStrumenti() {
      const P6 = window.WisperRegolePersone;
      const miei = S.ana.mieiStrumenti || [];
      const blocco = (S.io && S.io.interfaccia && S.io.interfaccia.taraturaBlocco) || 'avviso';
      const scelto = id => strumentiScelti.find(s => String(s.idAttrezzatura) === String(id));
      const altri = strumentiScelti.filter(s => !miei.some(x => String(x.id) === String(s.idAttrezzatura)));
      const chip = s => {
        const t = statoAllaData(s);
        const sc = P6.sceltaStrumento(Object.assign({}, s, { taratura: t }), blocco);
        const si = scelto(s.id);
        return h('button', { type: 'button', class: 'chip-str' + (!sc.si && !si ? ' spento' : ''), 'aria-pressed': si ? 'true' : 'false', title: sc.si ? '' : sc.motivo,
          onclick: () => tocca(s, t, sc) }, h('span', null, (s.codice ? s.codice + ' · ' : '') + s.nome),
        t ? h('span', { class: 'pill p-' + P6.coloreTaratura(t) }, t.parola + (si && si.confermato ? ' · confermato' : '')) : null);
      };
      const ultime = P6.comeUltimaVolta(S.rapportini, m.idCliente, v.luogo.value, r.id || r.idLocale);
      const nomeUltimo = id => { for (const x of S.rapportini) { const u = (x.strumenti || []).find(y => String(y.idAttrezzatura) === String(id)); if (u) return u.nome; } return ''; };
      aggiungi(svuota(zonaStrumenti), [h('div', { class: 'etichetta' }, 'Strumenti usati'),
        miei.length || altri.length ? h('div', { class: 'strumenti-scelta' }, miei.map(chip), altri.map(a => h('button', { type: 'button', class: 'chip-str', 'aria-pressed': 'true', onclick: () => { strumentiScelti.splice(strumentiScelti.indexOf(a), 1); disegnaStrumenti(); } },
          h('span', null, (a.codice ? a.codice + ' · ' : '') + (a.nome || 'Strumento')), a.statoAllora ? h('span', { class: 'pill p-' + P6.statoAllora(a).colore }, P6.statoAllora(a).parola) : null))) : null,
        h('div', { class: 'pillole' },
          ultime.length && ultime.some(id => !scelto(id)) ? h('button', { type: 'button', class: 'pillola', onclick: () => usaUltime(ultime) }, 'Come l\'ultima volta qui: ' + ultime.map(nomeUltimo).filter(Boolean).join(', ')) : null,
          h('button', { type: 'button', class: 'pillola', onclick: altroStrumento }, icona('cerca', 16, 2.4), 'Altro strumento'))]);
    }
    async function tocca(s, t, sc) {
      const i = strumentiScelti.findIndex(x => String(x.idAttrezzatura) === String(s.id));
      if (i >= 0) { strumentiScelti.splice(i, 1); disegnaStrumenti(); return; }
      if (!sc.si) { avviso(sc.motivo, true); return; }
      let confermato = false;
      if (sc.conferma) {
        confermato = await new Promise(risolvi => {
          let detto = false;
          const rispondi = x => { if (!detto) { detto = true; risolvi(x); } };
          let chiudiC;
          chiudiC = finestra({ titolo: sc.titolo, fuoco: false, allaChiusura: () => rispondi(false), corpo: h('p', { class: 'testo-forte' }, sc.frase),
            pulsanti: [h('button', { type: 'button', class: 'btn testo grande', onclick: () => { rispondi(true); chiudiC(); } }, 'Lo uso lo stesso'), 'spazio',
              h('button', { type: 'button', class: 'btn giallo grande', onclick: () => { rispondi(false); chiudiC(); } }, 'Scegli un altro strumento')] });
        });
        if (!confermato) return;
      }
      strumentiScelti.push({ idAttrezzatura: s.id, confermato, nome: s.nome, codice: s.codice, statoAllora: t ? (t.stato === 'in_scadenza' ? 'valida' : t.stato) : '' });
      disegnaStrumenti();
    }
    async function leggiCatalogo() {
      if (!catalogo) catalogo = ((await Rete.get('/server/attrezzature')).attrezzature || []).filter(a => a.controllo || a.categoria === 'strumento');
      return catalogo;
    }
    async function usaUltime(ids) {
      const tutti = await lavora('Leggo gli strumenti', leggiCatalogo);
      if (!tutti) return;
      for (const id of ids) {
        if (strumentiScelti.some(x => String(x.idAttrezzatura) === String(id))) continue;
        const s = (S.ana.mieiStrumenti || []).find(x => String(x.id) === String(id)) || tutti.find(x => String(x.id) === String(id));
        if (!s) continue;
        const t = statoAllaData(s);
        await tocca(s, t, window.WisperRegolePersone.sceltaStrumento(Object.assign({}, s, { taratura: t }), (S.io.interfaccia || {}).taraturaBlocco || 'avviso'));
      }
    }
    async function altroStrumento() {
      const tutti = await lavora('Leggo gli strumenti', leggiCatalogo);
      if (!tutti) return;
      const cerca1 = h('input', { type: 'search', placeholder: 'Codice, nome o matricola', 'aria-label': 'Cerca lo strumento' });
      const elenco = h('div', { class: 'scheda righe' });
      let chiudiA;
      const disegnaE = () => {
        const t = C.normalizza(cerca1.value);
        const l = tutti.filter(a => !t || C.normalizza([a.codice, a.nome, a.matricola, a.marca, a.modello].join(' ')).indexOf(t) >= 0).slice(0, 12);
        aggiungi(svuota(elenco), l.length ? l.map(a => {
          const sc = window.WisperRegolePersone.sceltaStrumento(a, (S.io.interfaccia || {}).taraturaBlocco || 'avviso');
          return riga({ sinistra: h('span', { class: 'codice' }, a.codice), titolo: a.nome, sotto: [a.matricola ? 'matr. ' + a.matricola : '', a.statoVisto].filter(Boolean).join(' · '),
            destra: a.taratura ? h('span', { class: 'pill p-' + window.WisperRegolePersone.coloreTaratura(a.taratura) }, a.taratura.parola) : null,
            classe: sc.si ? '' : 'non-conta', onclick: () => { if (!sc.si) { avviso(sc.motivo, true); return; } chiudiA(); tocca(a, a.taratura, sc); } });
        }) : [h('p', { class: 'vuoto sinistra' }, 'Nessuno strumento con questa ricerca.')]);
      };
      cerca1.addEventListener('input', disegnaE);
      disegnaE();
      chiudiA = finestra({ titolo: 'Altro strumento', corpo: [h('label', { class: 'cerca' }, icona('cerca', 18), cerca1), elenco], pulsanti: ['spazio', h('button', { type: 'button', class: 'btn grande', onclick: () => chiudiA() }, 'Chiudi')] });
    }

    function leggiModulo() {
      return {
        idLocale: r.idLocale,
        id: r.id || '',
        idCliente: m.idCliente,
        cliente: m.cliente,
        idCommessa: m.idCommessa,
        commessa: m.commessa,
        codiceProposto: m.idCommessa ? '' : m.codiceProposto,
        ticket: v.ticket.value.trim(),
        luogo: v.luogo.value.trim(),
        descrizione: v.descrizione.value.trim(),
        // 1.8.0: ore, km e tariffa vengono dalle righe (le rifà anche il server); servono a chi legge (elenco, Mancano le ore).
        ...(() => { const k = RRi.conti(tabRighe.righe(), r.tariffa); return { oreLavoro: k.oreLavoro, oreExtra: k.oreExtra, oreViaggio: k.oreViaggio, km: k.km, tariffa: k.tariffa }; })(),
        // 03/12/2026: le spese si scrivono come righe; quelle di un lavoro di prima restano come erano.
        spese: C.num(r.spese),
        noteSpese: r.noteSpese || '',
        noteInterne: v.noteInterne.value.trim(),
        // 1.8.0 (invoice.md §7): le righe con la quantità; con loro il server ignora ore, tariffa, km e indennità.
        righe: RRi.perSalvare(tabRighe.righe(), soldi()),
        ...(r.idTicket && !esistente ? { idTicket: r.idTicket } : {}),
        // Fase 6: l'elenco intero degli strumenti (il server congela lo stato della taratura di quel giorno).
        ...(conStrumenti ? { strumenti: strumentiScelti.map(s => ({ idAttrezzatura: s.idAttrezzatura, confermato: !!s.confermato })) } : {}),
        // 03/11/2026: il progetto. Con la funzione spenta un lavoro già scritto tiene il suo (se resta sulla stessa commessa):
        // senza idProgetto il server lo staccherebbe.
        ...(conProgetti ? (m.progettoNuovo && !m.idProgetto ? { idProgetto: null, progettoNuovo: m.progettoNuovo } : { idProgetto: m.idProgetto || null })
          : esistente && esistente.idProgetto && String(esistente.idCommessa || '').toUpperCase() === String(m.idCommessa || '').toUpperCase() ? { idProgetto: esistente.idProgetto } : {}),
        // 1.11.0 (rapportino-lavori.md §10): la prestazione. La chiave va sempre (null = Senza prestazione): senza, il server
        // terrebbe quella di prima. Con Commesse spenta non si manda: il lavoro tiene la sua.
        ...(conCommesse ? (m.prestazioneNuova && !m.idPrestazione ? { idPrestazione: null, prestazioneNuova: m.prestazioneNuova } : { idPrestazione: m.idPrestazione || null }) : {}),
        prestazione: nomePrestazione(),
      };
    }

    /** Il nome della prestazione del lavoro ('' senza): quello di oggi, o quello scritto nel lavoro se non c'è più. */
    function nomePrestazione() {
      controllaPrestazione();
      if (m.prestazioneNuova && !m.idPrestazione) return m.prestazioneNuova.nome;
      if (!m.idPrestazione) return '';
      const x = (S.ana.prestazioni || []).find(y => String(y.id) === String(m.idPrestazione));
      return x ? x.nome : r.prestazione || '';
    }

    /** I conti del lavoro dalle righe che contano, più le spese (come il server, §1.3). */
    function contoLavoro(dati) {
      const k = RRi.conti(tabRighe.righe(), r.tariffa);
      const spese = Math.round(C.num(dati.spese) * 100) / 100;
      return { oreTotali: k.oreTotali, tariffa: k.tariffa, compensoOre: k.compensoOre, rimborsoKm: k.rimborsoKm, importoIndennita: k.importoAltre,
        totale: Math.round((k.totaleRighe + spese) * 100) / 100, totaleConIva: k.totaleConIva };
    }

    /** Il lavoro coi suoi conti, per la scheda a sinistra e i totali del giorno. */
    function riassunto() {
      const dati = leggiModulo();
      const conto = contoLavoro(dati);
      const nomeProgetto = m.progettoNuovo && !m.idProgetto ? (m.progettoNuovo.codice || m.progettoNuovo.codiceVisto || m.progettoNuovo.descrizione || 'Progetto nuovo') : progettoDi({ idProgetto: m.idProgetto });
      return Object.assign({}, dati, conto, { stato: r.stato || 'BOZZA', commessaFatta: m.commessaFatta, nomeProgetto, nomePrestazione: dati.prestazione });
    }

    /** Il conto nella colonna a destra: una riga per riga che conta, le spese, il totale (Tot. IE più le spese). */
    function disegnaConto() {
      const dati = leggiModulo();
      const conto = contoLavoro(dati);
      aggiungi(svuota(zonaConto), [h('div', { class: 'conto' }, contoDaRighe(tabRighe.righe().map(x => Object.assign({}, x, {
        quantita: typeof x.quantita === 'number' && isNaN(x.quantita) ? 0 : x.quantita, prezzo: typeof x.prezzo === 'number' && isNaN(x.prezzo) ? 0 : x.prezzo,
        sconto: typeof x.sconto === 'number' && isNaN(x.sconto) ? 0 : x.sconto })), dati.spese, dati.noteSpese),
      h('div', { class: 'tot' }, h('span', null, 'Totale del lavoro'), h('span', null, C.euro(conto.totale))),
      conto.totaleConIva ? h('div', { class: 'rc con-iva' }, h('span', null, 'Con l\'IVA delle righe'), h('span', null, C.euro(Math.round((conto.totaleConIva + C.num(dati.spese)) * 100) / 100))) : null)]);
    }

    function aggiornaConto() {
      disegnaConto();
      ctx.cambiato();
    }

    // 1.8.0 (invoice.md: "dopo il progetto viene il Lavoro svolto"): il campo di "Cosa hai fatto", subito dopo Per chi.
    function disegnaDescrizione() {
      aggiungi(svuota(campoDescrizione), [campo(null, v.descrizione, errori.descrizione)]);
    }

    function valida(dati) {
      const e = {};
      if (!dati.cliente) e.cliente = 'Scegli il cliente';
      // Commessa e progetto obbligatori solo per Elettrodinamica (06/11/2026); le frasi del rifiuto restano quelle di prima.
      if (conProgetti && dati.cliente && RP.progettoObbligatorio(dati.cliente)) {
        const manca = RP.mancaProgetto({ accesi: true, idCommessa: m.idCommessa, commessaNuova: !!(m.commessa && !m.idCommessa), idProgetto: m.idProgetto, progettoNuovo: m.progettoNuovo,
          aperti: m.idCommessa ? progettiDellaCommessa().length : 0, puoCreare: puo('progetti', 2), titolare: titolare() });
        if (manca) e.progetto = manca;
      }
      if (!dati.descrizione) e.descrizione = 'Scrivi che lavoro hai fatto';
      // 21/11/2026 (Andrea): le ore non sono obbligatorie. Senza ore il lavoro si salva: prima però lo dice un avviso
      // (salva(), RL.nuoviSenzaOre), e di nuovo prima dell'invio. 1.8.0: le righe con la quantità vogliono il nome e il
      // prezzo (anche zero); quelle senza quantità non si salvano.
      const er = tabRighe.errori();
      if (er.length) e.righe = (tabRighe.righe().length > 1 ? 'Riga ' + (er[0].indice + 1) + ': ' + er[0].frase.charAt(0).toLowerCase() + er[0].frase.slice(1) : er[0].frase);
      return e;
    }

    v.ricerca.addEventListener('input', () => { m.nuovoCliente = false; const pos = v.ricerca.selectionStart; disegnaPerChi(); v.ricerca.focus(); try { v.ricerca.setSelectionRange(pos, pos); } catch (e) { /* tipo search */ } });
    v.descrizione.addEventListener('input', () => { if (errori.descrizione) { delete errori.descrizione; disegnaDescrizione(); v.descrizione.focus(); } ctx.cambiato(); });

    // Con le commesse spente e il cliente in cima al rapportino, Per chi non ha niente da chiedere: non si vede.
    const sezionePerChi = h('section', { 'data-sezione': 'per-chi' }, h('h3', null, 'Per chi'), zonaPerChi);
    const nascondiPerChiVuoto = () => { sezionePerChi.hidden = !zonaPerChi.childNodes.length; };
    disegnaPerChi0();
    nascondiPerChiVuoto();
    // Un lavoro nuovo che nasce già col cliente (dal progetto, dal ticket, da "Nuovo rapportino" di una commessa) parte
    // dalle sue righe.
    if (!esistente && !righeToccate && m.idCliente) proponiRighe();
    disegnaKm(); disegnaAltro(); disegnaDescrizione();
    if (conStrumenti && strumentiAperti) disegnaStrumenti();
    // 11/11/2026 (Andrea): tutti i campi nella colonna di mezzo, dai più usati nei rapportini veri a quelli che servono
    // di rado. Il conto va nella colonna a destra. 1.8.0: Per chi, Lavoro svolto, Righe dettaglio (il nome della foto, 03/12), Altro.
    const conto = soldi() ? h('div', { class: 'riassunto-lavoro' }, h('h3', null, 'Il conto'), zonaConto) : null;
    const el = h('div', { class: 'modulo modulo-lavoro' },
      r.numeroTicket || r.idTicket ? h('div', { class: 'pillole-testa' }, h('span', { class: 'pill p-grigio' }, icona('chiaveInglese', 14, 2.2), 'Ticket ' + (r.numeroTicket || ''))) : null,
      sezionePerChi,
      h('section', { 'data-sezione': 'lavoro-svolto' }, h('h3', null, 'Lavoro svolto'), campoDescrizione),
      h('section', { 'data-sezione': 'righe', class: 'sezione-righe' }, h('h3', null, 'Righe dettaglio'), tabRighe.el, zonaErroreRighe),
      h('section', null, h('h3', null, 'Altro'), zonaAltro));
    // Il conto all'inizio, senza avvisare l'editor (che non è ancora pronto).
    disegnaConto();

    function disegnaErroreRighe() {
      aggiungi(svuota(zonaErroreRighe), [errori.righe ? h('div', { class: 'campo' }, h('div', { class: 'errore' }, errori.righe)) : null]);
    }

    return {
      lavoro: r, fermo: false, el, conto, leggi: leggiModulo, riassunto,
      /** Tutte le righe (anche quelle senza quantità), per "Copia il lavoro scelto". */
      righeTutte: () => tabRighe.righe().filter(x => !RRi.eVuota(x)).map(x => Object.assign({}, x)),
      valida() {
        errori = valida(leggiModulo());
        disegnaPerChi0Pulito(); disegnaAltro(); disegnaDescrizione();
        tabRighe.mostraErrori(errori.righe ? tabRighe.errori().slice(0, 1) : []);
        disegnaErroreRighe();
        return errori;
      },
      haErrori: () => Object.keys(errori).length > 0,
      dataCambiata() { if (conStrumenti && strumentiAperti) disegnaStrumenti(); },
      fuoco() { if (sceltaClienteAperta()) setTimeout(() => v.ricerca.focus(), 40); },
      /** Il cliente del rapportino è cambiato (o è stato scelto): lo prende anche questo lavoro, con commessa e progetto da rifare. */
      clienteCambiato(c, nome) {
        const id = c ? c.id : '';
        const n = c ? c.nome : nome;
        if (m.sceltaFatta && String(m.idCliente || '') === String(id) && C.normalizza(m.cliente) === C.normalizza(n)) { delete errori.cliente; disegnaPerChi(); return; }
        v.ricerca.value = '';
        scegliCliente(c, n);
      },
      /** Si apre o si chiude la scelta del cliente del rapportino (Cambia, Lascia com'era). */
      ridisegnaPerChi() { v.ricerca.value = ''; disegnaPerChi(); },
    };    function disegnaPerChi0Pulito() { svuota(zonaPerChi); disegnaPerChi0(); nascondiPerChiVuoto(); }
  }

  /**
   * Il rapportino da scrivere o correggere (rapportino-lavori.md §5, computer 1): una finestra larga. In alto la data
   * con Cambia; a sinistra i lavori (la scheda scelta evidenziata), "Aggiungi un lavoro", "Copia il lavoro scelto"; a
   * destra il lavoro scelto, con tutto quello che aveva il rapportino della 1.1, e "Togli questo lavoro" (solo da
   * inviare). In basso lavori, ore e km del giorno, Totale del giorno, Annulla, Salva rapportino. Gli errori dicono
   * quale lavoro ("Lavoro 2: scegli il progetto") e lo aprono. I lavori inviati o fatturati si vedono, non si cambiano.
   *
   * esistente: un lavoro (si apre il suo rapportino con quel lavoro scelto), o null per un rapportino nuovo;
   * predefiniti: data, idCliente, idCommessa, idProgetto, luogo, idTicket, numeroTicket, verifica (il primo lavoro).
   */
  function moduloRapportino(esistente, predefiniti) {
    const p = predefiniti || {};
    const g0 = esistente ? giornata(chiaveLavoro(esistente)) : null;
    const G = g0 ? { id: g0.id, data: g0.data, tecnico: g0.tecnico }
      : { idLocale: 'G-' + Date.now().toString(36) + Math.random().toString(36).slice(2, 8), id: '', data: p.data || C.oggiIso(),
        tecnico: (S.io && S.io.utente && S.io.utente.nome) || S.ana.impostazioni.TECNICO || '' };
    const dataInput = h('input', { type: 'date', value: G.data, 'aria-label': 'La data del rapportino' });
    let dataAperta = false;
    const zonaData = h('div', { class: 'data-rap' });
    const elenco = h('div', { class: 'elenco-lavori' });
    const zonaLavoro = h('div', { class: 'zona-lavoro' });
    const riassunto = h('div', { class: 'riassunto-giorno' });
    const colDestra = h('div', { class: 'col-riassunto', 'aria-label': 'Il riassunto' });
    const forme = [];
    let scelto = 0;
    let pronto = false;
    // kmPrima: un lavoro prima di questo (o tutti, per uno che nasce adesso) ha gia' i km: allora i km non si scrivono da soli.
    const ctx = { data: () => dataInput.value || G.data, cambiato: () => { if (pronto) { disegnaElenco(); disegnaRiassunto(); } },
      kmPrima: idLocale => { const i = forme.findIndex(f => f.lavoro && f.lavoro.idLocale === idLocale); return (i < 0 ? forme : forme.slice(0, i)).some(f => C.num(f.riassunto().km) > 0); } };
    /**
     * Un lavoro fatturato a mano si sblocca da qui: "Non ancora fatturato" toglie il segno e il lavoro torna Inviato, da
     * scrivere al suo posto, senza chiudere la finestra né perdere quello che si è scritto negli altri lavori.
     */
    ctx.chiudi = () => chiudi();
    ctx.riporta = async f => {
      const l = f.lavoro;
      const st = 'INVIATO';
      const ok = await conferma('Non ancora fatturato?', 'Il lavoro per ' + l.cliente + ' torna Inviato: il segno di fatturato era stato messo a mano.', 'Non ancora fatturato');
      if (!ok) return;
      const ris = await lavora('Aggiorno', () => Rete.post('/server/stato', { ids: [l.id || l.idLocale], stato: st }));
      if (!ris) return;
      accogli(ris.rapportini);
      const nuovo = (ris.rapportini || []).find(x => chiaveLavoro(x) === chiaveLavoro(l)) || Object.assign({}, l, { stato: st });
      const i = forme.indexOf(f);
      if (i < 0) return;
      forme[i] = RL.fermo(nuovo) ? formaFerma(nuovo, ctx) : formaLavoro(nuovo, null, ctx);
      disegnaData();
      disegnaCliente();
      scegli(i);
      disegnaRiassunto();
      // Dietro la finestra l'elenco e il pannello mostrano già lo stato nuovo.
      ridisegna();
      avviso('Non più fatturato: ora si può cambiare');
      forme[i].fuoco();
    };
    /*
     * 04/12/2026 (rapportino-lavori.md §9, Manuel: "vorrei selezionare il cliente una sola volta, all'inizio. Poi devo
     * poter aggiungere uno o più lavori per quel cliente senza riselezionarlo a ogni voce"): il cliente è del rapportino,
     * in cima alla colonna dei lavori con Cambia; i lavori chiedono solo commessa e progetto. Un rapportino di prima con
     * lavori di clienti diversi resta com'è (scelta di Andrea): ogni lavoro col suo cliente, niente cliente in cima.
     */
    const clientiPrima = RL.clientiDelRapportino(g0 ? g0.lavori : []);
    const unCliente = clientiPrima.length <= 1;
    const daPredefiniti = !g0 && p.idCliente ? cliente(p.idCliente) : null;
    const R = clientiPrima[0] ? { idCliente: clientiPrima[0].idCliente, cliente: (clientiPrima[0].idCliente && (cliente(clientiPrima[0].idCliente) || {}).nome) || clientiPrima[0].cliente, scelto: true }
      : daPredefiniti ? { idCliente: daPredefiniti.id, cliente: daPredefiniti.nome, scelto: true }
      : { idCliente: '', cliente: '', scelto: false };
    // Mentre si sceglie un altro cliente con Cambia: quello di prima (Lascia com'era lo rimette).
    let primaDelCambio = null;
    const zonaCliente = h('div', { class: 'cliente-rap', 'data-zona': 'cliente-rapportino' });
    ctx.unCliente = unCliente;
    ctx.cliente = () => R;
    ctx.cambiando = () => !!primaDelCambio;
    /** Scelto il cliente (la prima volta o dopo Cambia): vale per tutti i lavori che si possono cambiare. false se annullato. */
    ctx.scegliCliente = async (c, nome) => {
      const nuovo = { idCliente: c ? c.id : '', cliente: c ? c.nome : String(nome || '').trim() };
      const uguale = x => x && String(x.idCliente || '') === nuovo.idCliente && C.normalizza(x.cliente) === C.normalizza(nuovo.cliente);
      if (primaDelCambio && uguale(primaDelCambio)) { lasciaComEra(); return true; }
      const cambiabili = forme.filter(f => !f.fermo);
      if (primaDelCambio && cambiabili.length > 1 && !(await conferma('Cambio il cliente del rapportino?',
        'I ' + cambiabili.length + ' lavori passano a ' + nuovo.cliente + ': commessa e progetto si scelgono di nuovo.', 'Cambia il cliente'))) return false;
      Object.assign(R, nuovo, { scelto: true });
      primaDelCambio = null;
      cambiabili.forEach(f => f.clienteCambiato(c, nuovo.cliente));
      disegnaCliente();
      if (pronto) { disegnaElenco(); disegnaRiassunto(); }
      return true;
    };
    function cambiaCliente() {
      primaDelCambio = { idCliente: R.idCliente, cliente: R.cliente };
      disegnaCliente();
      forme.forEach(f => { if (!f.fermo) f.ridisegnaPerChi(); });
      zonaLavoro.scrollTop = 0;
      forme[scelto].fuoco();
    }
    function lasciaComEra() {
      primaDelCambio = null;
      disegnaCliente();
      forme.forEach(f => { if (!f.fermo) f.ridisegnaPerChi(); });
    }
    function disegnaCliente() {
      zonaCliente.hidden = !unCliente;
      if (!unCliente) { svuota(zonaCliente); return; }
      const c = R.idCliente ? cliente(R.idCliente) : null;
      const tariffa = c && c.tariffaFissa !== null && c.tariffaFissa !== undefined ? 'Tariffa fissa ' + C.numero(c.tariffaFissa) + ' €/h' : 'Tariffa libera';
      const azione = !R.scelto || forme.some(f => f.fermo) ? null
        : primaDelCambio ? h('button', { type: 'button', class: 'btn collegamento', 'data-azione': 'lascia-cliente', onclick: lasciaComEra }, 'Lascia com\'era')
          : h('button', { type: 'button', class: 'btn collegamento', 'data-azione': 'cambia-cliente', onclick: cambiaCliente }, 'Cambia');
      aggiungi(svuota(zonaCliente), [h('div', { class: 'testa-cliente' }, h('span', { class: 'etichetta' }, 'Cliente'), azione),
        R.scelto ? h('div', { class: 'cliente-scelto' + (primaDelCambio ? ' in-cambio' : '') },
          h('span', { class: 'testi' }, h('b', null, R.cliente), h('span', null, R.idCliente ? tariffa : 'Cliente nuovo · tariffa libera')))
          : h('p', { class: 'manca-cliente' }, 'Scegli il cliente')]);
    }

    if (g0) g0.lavori.forEach(l => forme.push(RL.fermo(l) ? formaFerma(l, ctx) : formaLavoro(l, null, ctx)));
    else forme.push(formaLavoro(null, p, ctx));
    if (g0) {
      const i = forme.findIndex(f => chiaveLavoro(f.lavoro) === chiaveLavoro(esistente));
      scelto = i >= 0 ? i : Math.max(0, forme.findIndex(f => !f.fermo));
    }
    // La data vale per tutti i lavori: con un lavoro fatturato o in una fattura non si cambia più (con uno inviato sì:
    // cambia anche per lui, e torna da inviare).
    const dataFissa = () => forme.some(f => f.fermo);

    function disegnaData() {
      const d = dataInput.value || G.data;
      aggiungi(svuota(zonaData), [h('span', { class: 'quando' }, d ? dataConAnno(d) : 'Scegli la data'),
        dataAperta ? dataInput : dataFissa() ? null : h('button', { type: 'button', class: 'btn collegamento', 'data-azione': 'cambia-data', onclick: () => {
          dataAperta = true; disegnaData(); dataInput.focus(); try { dataInput.showPicker(); } catch (e) { /* non tutti i browser */ }
        } }, 'Cambia')]);
    }
    dataInput.addEventListener('change', () => { if (!dataInput.value) return; dataAperta = false; disegnaData(); forme.forEach(f => f.dataCambiata()); });

    function schedaElenco(f, i) {
      const x = f.riassunto();
      const err = f.haErrori();
      const prog = f.fermo ? progettoDi(x) : x.nomeProgetto;
      const comm = x.idCommessa ? x.idCommessa + (x.commessa ? ' · ' + x.commessa : '') : x.commessa ? (x.codiceProposto ? x.codiceProposto + ' · ' : '') + x.commessa + ' (nuova)' : f.fermo || x.commessaFatta ? 'Senza commessa' : '';
      // 04/12/2026: col cliente in cima al rapportino la scheda del lavoro ha per titolo la commessa.
      const conCommesse = funzioneAccesa('commesse');
      const titolo = !unCliente ? x.cliente || 'Scegli il cliente' : !R.scelto ? 'Scegli il cliente' : conCommesse ? comm || 'Senza commessa' : R.cliente;
      // 1.11.0: dopo il progetto la prestazione.
      const sotto = (unCliente ? [prog, x.prestazione] : [comm, prog, x.prestazione]).filter(Boolean).join(' · ');
      return h('button', { type: 'button', class: 'card-lavoro' + (i === scelto ? ' scelta' : '') + (err ? ' sbagliata' : ''), 'aria-pressed': i === scelto ? 'true' : 'false',
        'data-lavoro': String(i + 1), onclick: () => scegli(i) },
      h('span', { class: 'num-lav' }, String(i + 1)),
      h('span', { class: 'testi' },
        h('b', null, titolo),
        sotto ? h('span', null, sotto) : null,
        h('span', { class: 'una-riga', title: x.descrizione || '' }, x.descrizione || 'Cosa hai fatto?'),
        h('span', { class: 'numeri' }, h('span', null, C.ore(C.num(x.oreLavoro) + C.num(x.oreExtra) + C.num(x.oreViaggio)) + ' · ' + C.numero(x.km) + ' km'),
          soldi() ? h('b', null, C.euro(x.totale)) : null),
        RL.statoVisto(x.stato) !== 'BOZZA' || x.fattura ? h('span', null, stato(RL.statoVisto(x.stato))) : null));
    }

    function disegnaElenco() {
      aggiungi(svuota(elenco), [forme.map(schedaElenco)]);
    }

    function disegnaRiassunto() {
      const xs = forme.map(f => f.riassunto());
      const t = C.totali(xs);
      aggiungi(svuota(riassunto), [h('span', { class: 'conti-giorno' }, RL.nLavori(forme.length) + ' · ' + C.ore(t.oreLavoro + t.oreExtra + t.oreViaggio) + ' · ' + C.numero(t.km) + ' km'),
        soldi() ? h('span', { class: 'tot-giorno' }, 'Totale del giorno', h('b', null, C.euro(t.totale))) : null]);
    }

    /** La colonna a destra: solo il riassunto, il conto del lavoro scelto e i numeri di tutto il rapportino. */
    function disegnaDestra() {
      const f = forme[scelto];
      aggiungi(svuota(colDestra), [f.conto || null, h('div', { class: 'riassunto-rap' }, h('h3', null, 'Il rapportino'), riassunto)]);
    }

    function mostraLavoro() {
      const f = forme[scelto];
      disegnaDestra();
      // Un lavoro già inviato si cambia come gli altri: lo dice qui, una volta, che cosa succede se lo si cambia.
      const inviato = !f.fermo && RL.statoVisto(f.lavoro.stato) === 'INVIATO';
      aggiungi(svuota(zonaLavoro), [h('div', { class: 'testa-lavoro' },
        h('h3', null, 'Lavoro ' + (scelto + 1) + (forme.length > 1 ? ' di ' + forme.length : '')),
        inviato ? h('span', { class: 'nota-inviato', 'data-nota': 'inviato' }, 'Inviato · se lo cambi torna da inviare') : null,
        !f.fermo && forme.length > 1 ? h('button', { type: 'button', class: 'btn collegamento rosso', 'data-azione': 'togli-lavoro', onclick: () => togli(scelto) }, 'Togli questo lavoro') : null),
      f.el]);
    }

    function scegli(i) {
      scelto = i;
      disegnaElenco();
      mostraLavoro();
      zonaLavoro.scrollTop = 0;
    }

    function aggiungiLavoro() {
      const f = formaLavoro(null, {}, ctx);
      forme.push(f);
      scegli(forme.length - 1);
      disegnaRiassunto();
      f.fuoco();
    }

    /** "Copia il lavoro scelto": stesso cliente, commessa (se c'è già) e progetto, tariffa e luogo; ore, km e lavoro nuovi. */
    function copiaLavoro() {
      const base = forme[scelto].leggi();
      if (!base.cliente) { avviso('Il lavoro scelto non ha ancora il cliente', true); return; }
      // 1.8.0: le stesse righe (servizi e prezzi), con la quantità vuota.
      base.righeTutte = forme[scelto].righeTutte ? forme[scelto].righeTutte() : RRi.righeDelLavoro(forme[scelto].lavoro);
      const f = formaLavoro(null, { copiaDa: base }, ctx);
      forme.push(f);
      scegli(forme.length - 1);
      disegnaRiassunto();
    }

    function togli(i) {
      const f = forme.splice(i, 1)[0];
      scegli(Math.min(i, forme.length - 1));
      disegnaRiassunto();
      avviso('Lavoro ' + (i + 1) + ' tolto' + (f.lavoro.id ? ': sparisce quando salvi' : ''), false, null,
        { testo: 'Annulla', fn: () => { forme.splice(i, 0, f); scegli(i); disegnaRiassunto(); } });
    }

    let salvando = false;
    async function salva() {
      if (salvando) return;
      if (!dataInput.value) { dataAperta = true; disegnaData(); avviso('Manca la data del rapportino', true); return; }
      // I controlli lavoro per lavoro: il primo con un errore si apre e l'avviso dice quale.
      const sbagliati = [];
      forme.forEach((f, i) => { const e = f.valida(); if (Object.keys(e).length) sbagliati.push({ i, e }); });
      if (sbagliati.length) {
        const primo = sbagliati[0];
        scegli(primo.i);
        const frase = primo.e[Object.keys(primo.e)[0]];
        const altri = sbagliati.slice(1).map(x => x.i + 1);
        avviso((forme.length > 1 ? 'Lavoro ' + (primo.i + 1) + ': ' + frase.charAt(0).toLowerCase() + frase.slice(1) : frase) +
          (altri.length ? ' (anche ' + (altri.length === 1 ? 'il lavoro ' : 'i lavori ') + altri.join(', ') + ')' : ''), true);
        return;
      }
      // 21/11/2026 (Andrea: "se non sono messe deve apparire un avviso prima di confermare del tutto"): senza ore si salva,
      // ma prima lo si dice. Vale per i lavori nuovi e per quelli che le ore le avevano (RL.nuoviSenzaOre).
      const senzaOre = [];
      forme.forEach((f, i) => { if (!f.fermo && RL.nuoviSenzaOre([f.leggi()], () => (f.lavoro && f.lavoro.id ? f.lavoro : null)).length) senzaOre.push(i); });
      if (senzaOre.length && !(await conferma('Mancano le ore', RL.fraseSenzaOre(senzaOre.map(i => forme[i].leggi())) + ' Salvo lo stesso?', 'Salva lo stesso'))) {
        scegli(senzaOre[0]);
        return;
      }
      const corpo = { idLocale: G.idLocale || undefined, id: G.id || undefined, data: dataInput.value, tecnico: G.tecnico, lavori: forme.map(f => f.leggi()) };
      // 13/11/2026: i lavori Inviati di prima, per dire dopo quali il server ha riportato Da inviare.
      const prima = forme.map(f => f.lavoro).filter(Boolean);
      const nuovaAnagrafica = corpo.lavori.some(l => !l.idCliente || (l.commessa && !l.idCommessa) || !!l.progettoNuovo);
      salvando = true;
      let lavoroSbagliato = 0;
      const ris = await lavora('Salvo il rapportino', async () => {
        try { return await Rete.post('/server/salvaRapportino', { rapportino: corpo }); } catch (e) { lavoroSbagliato = Number(e && e.dati && e.dati.lavoro) || 0; throw e; }
      });
      salvando = false;
      if (!ris) { if (lavoroSbagliato && forme[lavoroSbagliato - 1]) scegli(lavoroSbagliato - 1); return; }
      const g = ris.rapportino;
      accogli([g]);
      if (nuovaAnagrafica) await ricaricaAnagrafiche().catch(() => null);
      // I progetti contano lavori e ore: si rileggono (la pagina e la scheda commessa li mostrano).
      if (progettiAccesi() && puo('progetti')) {
        Progetti.daRileggere();
        Progetti.leggi().then(() => { const dove = percorso().split('/')[0]; if (dove === 'progetti' || dove === 'commesse') ridisegna(); }).catch(() => null);
      }
      chiudi();
      const lavori = (g && g.lavori) || [];
      const tornati = RL.tornatiDaInviare(prima, lavori, chiaveLavoro);
      avviso('Salvato: ' + g.id + ' · ' + RL.nLavori(lavori.length) + (soldi() ? ' · ' + C.euro(g.totale) : '') +
        (tornati.length ? ' · ' + (tornati.length === 1 ? (lavori.length === 1 ? 'torna da inviare' : 'il lavoro per ' + tornati[0].cliente + ' torna da inviare') : tornati.length + ' lavori tornano da inviare') : ''),
      false, null, tornati.length ? { testo: 'Invia di nuovo', fn: () => preparaInvio(tornati) } : null);
      // Fase 5: il lavoro del ticket chiede "Il lavoro è finito?" (il ticket si rilegge col lavoro nuovo).
      const delTicket = !g0 && p.idTicket ? lavori.find(l => String(l.idTicket) === String(p.idTicket)) : null;
      if (delTicket) { Ticket.daRileggere(); Ticket.lavoroFinito(delTicket); if (W.percorso().indexOf('ticket') === 0) { ridisegna(); if (Ticket.M.tk) Ticket.apriPannello(delTicket.idTicket); return; } }
      S.aperto = g.id;
      S.lavoroAperto = null;
      ridisegna();
      evidenziaAperto();
    }

    disegnaData();
    disegnaCliente();
    disegnaElenco();
    disegnaRiassunto();
    mostraLavoro();
    pronto = true;
    const corpoF = h('div', { class: 'editor-rap' }, h('div', { class: 'col-elenco' }, zonaCliente, elenco), zonaLavoro, colDestra);
    // 11/11/2026 (Andrea): "Aggiungi un lavoro" un po' più in vista dei pulsanti normali, subito a sinistra di Salva
    // rapportino e a destra di Annulla (poco dopo: "di fianco (sinistra) al tasto per chiudere il rapportino").
    const chiudi = finestra({
      titolo: G.id ? 'Rapportino ' + G.id : 'Nuovo rapportino', larghezza: 'piena editor', corpo: corpoF, fuoco: false, testaExtra: zonaData,
      // 08/12/2026 (vendite.md §4.1): Elimina sta qui, in fondo a Modifica (rosso, come "Togli questo lavoro"), alle stesse
      // condizioni di prima: nessun lavoro fatturato o dentro una parcella.
      pulsanti: [g0 && puo('rapportini', 2) && !g0.lavori.some(RL.fermo) ? h('button', { type: 'button', class: 'btn testo grande pericolo', 'data-azione': 'elimina-rapportino',
        onclick: async () => { if (await eliminaRapportino(g0)) chiudi(); } }, 'Elimina il rapportino') : null,
        h('button', { type: 'button', class: 'btn testo grande', 'data-azione': 'copia-lavoro', onclick: copiaLavoro }, 'Copia il lavoro scelto'),
        'spazio', h('button', { type: 'button', class: 'btn testo grande', onclick: () => chiudi() }, 'Annulla'),
        h('button', { type: 'button', class: 'btn grande aggiungi-lavoro', 'data-azione': 'aggiungi-lavoro', onclick: aggiungiLavoro }, icona('piu', 18, 2.6), 'Aggiungi un lavoro'),
        h('button', { type: 'button', class: 'btn giallo grande', 'data-azione': 'salva-rapportino', onclick: salva }, 'Salva rapportino')],
    });
    forme[scelto].fuoco();
  }

  /** I lavori di una commessa o di un progetto: la stessa tabella, senza gruppi (la data e il numero del rapportino). */
  function tabellaRapportini(lista) {
    if (!lista.length) return h('p', { class: 'vuoto' }, 'Ancora nessun rapportino.');
    const tab = h('div', { class: 'tab lavori semplice' + (soldi() ? ' con-soldi' : '') }, h('div', { class: 'r testa' }, h('span', null, 'Data · N°'), h('span', { class: 'c-cliente' }, 'Cliente'),
      h('span', null, 'Lavoro svolto'), h('span', { class: 'n' }, 'Ore'), h('span', { class: 'n c-km' }, 'Km'),
      soldi() ? h('span', { class: 'n' }, 'Totale') : null, h('span', null, 'Stato')));
    lista.forEach(r => {
      const chiave = chiaveLavoro(r);
      aggiungi(tab, [h('div', { class: 'r cliccabile' + (S.aperto && S.lavoroAperto === chiave ? ' scelta' : ''), role: 'button', tabindex: '0', 'data-chiave': chiave, onclick: () => apriPannello(chiave) },
        h('span', { class: 'doppia' }, h('span', { class: 'forte' }, dataBreve(r.data)), h('span', { class: 'num' }, RL.giornataDi(r))),
        h('span', { class: 'c-cliente' }, h('span', { class: 'forte' }, r.cliente), h('span', { class: 'tenue' }, [r.idCommessa, progettoDi(r)].filter(Boolean).join(' · '))),
        h('span', { class: 'due-righe t2', title: r.descrizione || '' }, r.descrizione),
        h('span', { class: 'n' }, C.numero(r.oreTotali)), h('span', { class: 'n c-km' }, C.numero(r.km)),
        soldi() ? h('span', { class: 'n forte' }, C.euro(r.totale)) : null, statoRapportino(r))]);
    });
    const t = C.totali(lista);
    aggiungi(tab, [h('div', { class: 'r piede' }, h('span', { style: { gridColumn: 'span 3' } }, 'Totale · ' + RL.nLavori(t.n)),
      h('span', { class: 'n' }, C.numero(t.ore)), h('span', { class: 'n c-km' }, C.numero(t.km)),
      soldi() ? h('span', { class: 'n' }, C.euro(t.totale)) : null, h('span'))]);
    return tab;
  }

  // ======================================================================= i moduli

  /**
   * Quello che le pagine dei moduli (clienti.js, commesse.js, amministrazione.js)
   * usano di qui: lo stato, la rete, i rapportini, la navigazione.
   */
  const W = {
    S, C, D, R, B, Rete, Api, Visita,
    puo, soldi, perm, cliente, commessa, utente, clientiAttivi, attivi, somma, nRapportini, dataBreve, meseMinuscolo,
    mostra, ridisegna, disegnaPagina, vai, vaiA, vaiARapportini, ricaricaAnagrafiche, caricaDashboard, accogli,
    riquadro, apriPannello, moduloRapportino, preparaInvio, cambiaStato, tabellaRapportini, apriFile, emailFresca,
    iniziaVisita, cercaAggiornamenti, riavvia, statoAggiornamenti, schedaVersione, mostraLicenza, esci, filtriCommesse, titolare,
    // fase 2
    senzaPermesso, nomeFile, prossimoCodiceCommessa, attivitaLette, scriviConConferma,
    // fase 3
    vistaRapportini, esporta, rileggiRapportini,
    // fase 5
    percorso,
    // fase 6
    bloccoStrumenti,
    // fase 8
    leggiTutto, richiudiLato, rileggiIo: async () => { await caricaIo(); disegnaLato(); },
    // 03/11/2026 (progetti.md): progetti e funzioni che si spengono tutte
    funzioneAccesa, progettiAccesi, eTitolare, vociAccese,
  };
  const Clienti = window.WisperClienti(W);
  // I progetti (cliente -> commessa -> progetto -> rapportino): la loro pagina, la parte nella scheda commessa, il modulo.
  const Progetti = window.WisperProgetti(W);
  W.Progetti = Progetti;
  const Commesse = window.WisperCommesse(W);
  W.Commesse = Commesse;
  const Amministrazione = window.WisperAmministrazione(W);
  const Preventivi = window.WisperPreventivi(W);
  // 08/12/2026: l'anteprima del preventivo si apre anche da Fatturazione › Preventivi.
  W.Preventivi = Preventivi;
  // 1.4.0 (servizi.md): i Servizi hanno la loro voce; la finestra Indennità del rapportino sta lì.
  const Servizi = window.WisperServizi(W);
  W.Servizi = Servizi;
  // 1.8.0 (invoice.md §1): le Righe del lavoro nell'editor del rapportino (scelgono da Prodotti e servizi).
  W.Righe = window.WisperRighe(W);
  // 1.5.0 (modelli.md): i modelli dei documenti coi loro codici; le altre pagine ne usano la sigla ("Mod. RAP-01").
  const Modelli = window.WisperModelli(W);
  W.Modelli = Modelli;
  const Attivita = window.WisperAttivita(W);
  const Ore = window.WisperOre(W);
  const Spese = window.WisperSpese(W);
  // Fase 4: Fatturazione e Banche e scadenze (si chiamano a vicenda: segnare un incasso da una fattura).
  const Fatture = window.WisperFatture(W);
  const Banche = window.WisperBanche(W);
  W.Fatture = Fatture;
  W.Banche = Banche;
  // 30/11/2026 (fiscalita.md): Fiscalità usa i pezzi delle entrate attese di Banche (documenti, promemoria).
  const Fiscalita = window.WisperFiscalita(W);
  W.Fiscalita = Fiscalita;
  // 1.8.0 (invoice.md): le pagine nuove di Invoice (usano l'Importa XML delle Fatture).
  const Invoice = window.WisperInvoice(W);
  W.Invoice = Invoice;
  // Fase 5: Documenti e Ticket e assistenza usano calendario, ore, spese e la scheda dell'impianto.
  W.Attivita = Attivita;
  W.Ore = Ore;
  W.Spese = Spese;
  W.Clienti = Clienti;
  const Archivio = window.WisperArchivio(W);
  const Ticket = window.WisperTicket(W);
  W.Archivio = Archivio;
  W.Ticket = Ticket;
  // Fase 6: Persone (che porta gli aiuti comuni W.F6), Mezzi e attrezzature, Collaboratori esterni.
  W.eEsterno = eEsterno;
  const Persone = window.WisperPersone(W);
  W.Persone = Persone;
  const Mezzi = window.WisperMezzi(W);
  W.Mezzi = Mezzi;
  const Collaboratori = window.WisperCollaboratori(W);
  W.Collaboratori = Collaboratori;
  // Fase 7: WhatsApp e comunicazioni, Portale clienti (le altre pagine usano il Messaggio, Pubblica e Togli dal portale).
  W.disegnaCampanella = () => disegnaCampanella();
  const Comunicazioni = window.WisperComunicazioni(W);
  W.Comunicazioni = Comunicazioni;
  const Portale = window.WisperPortale(W);
  W.Portale = Portale;
  // Fase 8: la Dashboard coi riquadri e i tetti, Integrazioni e il calendario in altre app.
  W.rigaDashboard = rigaDashboard;
  W.iconaVoce = iconaVoce;
  W.incarichiEsterno = incarichiEsterno;
  const Dash8 = window.WisperDashboard8(W);
  W.Dash8 = Dash8;
  // Il design Fai: la casa (usa le voci di Dash8).
  const Casa = window.WisperCasa(W);
  const Integrazioni = window.WisperIntegrazioni(W);
  W.Integrazioni = Integrazioni;

  /**
   * L'esportazione per Excel (§12.13, §13.9, §14.14): il server prepara il CSV coi
   * filtri dell'elenco, il programma lo salva con la finestra Salva di Windows.
   */
  async function esporta(cosa, filtri) {
    const ris = await lavora('Preparo il file', () => Rete.post('/server/esporta', Object.assign({ cosa }, filtri || {})));
    if (!ris) return;
    if (S.esempio) { avviso('Nella visita non si salva niente'); return; }
    const fatto = await lavora('Salvo il file', () => Api.post('/locale/salva-file', { nome: ris.nome || R.nomeEsportazione(cosa), testo: ris.csv || ris.testo || '', base64: ris.base64 || '' }));
    if (fatto && fatto.ok) avviso('Salvato in ' + fatto.percorso);
  }

  /** Dopo un'approvazione i rapportini cambiano (statoApprovazione): si rileggono. */
  async function rileggiRapportini() {
    if (!(puo('rapportini') || puo('fatturazione') || puo('commesse'))) return;
    try {
      const r = await Rete.get('/server/rapportini');
      S.rapportini = r.rapportini || [];
    } catch (e) { /* alla prossima lettura */ }
  }

  // ======================================================================= promemoria

  /*
   * I promemoria delle proprie attività (fase2.md §5): un avviso nel programma e una
   * notifica di Windows, finché Wisper Ufficio è aperto. Le attività dei prossimi
   * giorni si rileggono ogni cinque minuti; ogni mezzo minuto si guarda se ne scatta
   * uno. Quelli già dati si ricordano (anche chiudendo e riaprendo il programma).
   */
  const CHIAVE_PROMEMORIA = 'wisper-promemoria-visti';
  let attivitaMie = [];
  function attivitaLette(lista) {
    const idIo = S.io && S.io.utente && S.io.utente.id;
    if (!S.esempio) attivitaMie = (lista || []).filter(a => String(a.assegnataA) === String(idIo));
  }
  function promemoriaVisti() {
    try { return JSON.parse(localStorage.getItem(CHIAVE_PROMEMORIA) || '{}') || {}; } catch (e) { return {}; }
  }
  function segnaVisto(chiave) {
    const visti = promemoriaVisti();
    visti[chiave] = Date.now();
    // Si tengono solo quelli degli ultimi tre giorni.
    Object.keys(visti).forEach(k => { if (Date.now() - visti[k] > 3 * 86400000) delete visti[k]; });
    try { localStorage.setItem(CHIAVE_PROMEMORIA, JSON.stringify(visti)); } catch (e) { /* li ridice, pazienza */ }
  }
  async function rileggiPromemoria() {
    if (S.esempio || !S.entrato || !S.caricato || !puo('attivita') || !(S.io && S.io.utente)) return;
    try {
      const r = await Api.get('/server/attivita?da=' + RA.piuGiorni(C.oggiIso(), -1) + '&a=' + RA.piuGiorni(C.oggiIso(), 2) + '&assegnata=' + encodeURIComponent(S.io.utente.id));
      attivitaLette((r.attivita || []).map(RA.normalizzaAttivita));
    } catch (e) { /* senza rete si riprova alla prossima */ }
  }
  function controllaPromemoria() {
    if (S.esempio || !S.entrato || Visita.attiva || !(S.io && S.io.utente)) return;
    RA.promemoriaDaDare(attivitaMie, new Date(), S.io.utente.id, promemoriaVisti()).forEach(({ a, chiave }) => {
      segnaVisto(chiave);
      const quando = RA.conOrario(a) && a.inizio && !a.tuttoIlGiorno ? (RA.giornoDi(a) === C.oggiIso() ? 'oggi alle ' : RA.quandoBreve(RA.giornoDi(a)) + ' alle ') + RA.ora(a.inizio) : 'per ' + RA.quandoBreve(RA.giornoDi(a));
      const testo = a.titolo + ' · ' + quando;
      avviso('Promemoria: ' + testo, false, 12000, { testo: 'Apri', fn: () => vai('#attivita/' + encodeURIComponent(a.id)) });
      Api.post('/locale/notifica', { titolo: 'Wisper · promemoria', testo }).catch(() => null);
    });
  }
  setInterval(rileggiPromemoria, 5 * 60000);
  setInterval(controllaPromemoria, 30000);

  function statoAggiornamenti() {
    const a = S.aggiornamento;
    if (!a || !a.attivi) return 'Wisper Ufficio';
    if (a.stato === 'pronto') return 'La ' + a.nuova + ' è scaricata, ma stai ancora usando la ' + S.versione + ': riavvia per passare alla nuova';
    if (a.stato === 'errore') return a.messaggio;
    return (/^Hai l.ultima versione/.test(a.messaggio || '') ? 'Hai l’ultima versione' : 'Si aggiorna da solo') + (a.controllato ? ' · controllato alle ' + a.controllato : '');
  }

  async function mostraLicenza() {
    let testo = 'Plus Jakarta Sans e Figtree, SIL Open Font License 1.1.';
    try {
      const leggi = n => fetch('font/' + n, { cache: 'no-store' }).then(r => r.text());
      testo = 'Plus Jakarta Sans (le schermate)\n\n' + await leggi('plus-jakarta-sans-OFL.txt') + '\n\nFigtree (i PDF)\n\n' + await leggi('figtree-OFL.txt');
    } catch (e) { /* resta la riga corta */ }
    let chiudi;
    chiudi = finestra({ titolo: 'Licenze', corpo: h('pre', { class: 'licenza' }, testo), fuoco: false,
      pulsanti: ['spazio', h('button', { type: 'button', class: 'btn giallo grande', onclick: () => chiudi() }, 'Chiudi')] });
  }

  document.addEventListener('keydown', e => {
    if (e.key !== 'Escape') return;
    if (chiudiMenu()) return;
    const veli = document.querySelectorAll('.velo');
    if (veli.length) { const v = veli[veli.length - 1]; if (v.chiudi) v.chiudi(); else v.remove(); } else if (S.aperto) chiudiPannello();
    else if (document.querySelector('.pannello-f6')) Persone.chiudiPannello();
    else if (document.querySelector('.pannello-com')) Comunicazioni.chiudiPannello();
    else if (document.querySelector('.pannello-integrazione')) Integrazioni.chiudiPannello();
    else if (document.querySelector('.pannello-controllo')) W.Sistema8.chiudiPannello();
    else if (document.querySelector('.pannello-file')) Portale.chiudiPannello();
    else if (document.querySelector('.pannello-doc')) Archivio.chiudiPannello();
    else if (document.querySelector('.pannello-ticket')) Ticket.chiudiPannello();
    else if (document.querySelector('.pannello-contratto')) Ticket.chiudiContrattoPannello();
    else if (document.querySelector('.pannello-fattura')) { const x = document.querySelector('.pannello-fattura [aria-label="Chiudi"]'); if (x) x.click(); }
  });

  // ======================================================================= visita guidata

  // La visita è cambiata con la fase 1 (barra laterale, Dashboard): si ripropone una volta.
  const CHIAVE_VISITA = 'wisper-visita-2';

  function visitaVista() {
    try { return localStorage.getItem(CHIAVE_VISITA) === '1'; } catch (e) { return true; }
  }

  /** Preventivi e attività tenuti in memoria dalle loro pagine: si rileggono dalla sorgente giusta (vera o di esempio). */
  function svuotaFase2() {
    Object.assign(Preventivi.M, { lista: null, listino: null, aperti: {}, bozza: null, chiave: '' });
    Object.assign(Attivita.M, { aperte: null, periodo: null, da: '', a: '' });
    // fase 3: approvazioni, spese (le Ore sono state tolte il 07/11/2026)
    Object.assign(Ore.M, { approvare: null, segmento: 'rapportini' });
    Object.assign(Spese.M, { spese: null, trasferte: null, rimborsi: null, veicoli: null, riep: null, persona: '', segmento: 'spese' });
    // fase 4: fatture, banche e scadenze
    Fatture.daRileggere();
    Object.assign(Fatture.M, { scelte: new Map(), cliente: null, conti: null });
    Banche.daRileggere();
    Fiscalita.daRileggere();
    Invoice.daRileggere();
    // fase 5
    Archivio.daRileggere();
    Ticket.daRileggere();
    Object.assign(Archivio.M, { aperto: null, doc: null });
    Object.assign(Ticket.M, { aperto: null, tk: null, contrattoAperto: null, contratto: null, miei: null });
    // fase 8
    Integrazioni.daRileggere();
    Dash8.M.tutto = null;
  }

  function iniziaVisita() {
    // Gira sui dati di esempio, con i permessi veri di chi la fa: i passi che il suo ruolo non può fare si saltano.
    if (Visita.attiva || !S.io) return;
    const chi = { titolare: 'manuel', amministrazione: 'laura', collaboratore: 'marco', lettura: 'lettura' }[S.io.utente.ruolo] || 'manuel';
    Visita.inizia({
      puo: serve => !serve || puo(serve[0], serve[1]),
      // 06/12/2026: una voce del menu dentro un gruppo chiuso (Rapportini in Project management): il gruppo si apre.
      mostra: chiave => mostraNelMenu(chiave),
      inizio: () => {
        S.veri = { ana: S.ana, rapportini: S.rapportini, mese: S.mese, filtri: S.filtri, dash: S.dash, dashErrore: S.dashErrore, filtriCommesse: S.filtriCommesse, filtriSoggetti: S.filtriSoggetti };
        S.esempio = Esempio.crea({ chi, permessi: perm() });
        S.ana = normalizzaAna(Esempio.gestisci(S.esempio, 'GET', '/server/anagrafiche?archiviati=1'));
        S.rapportini = Esempio.gestisci(S.esempio, 'GET', '/server/rapportini').rapportini;
        S.dash = Esempio.gestisci(S.esempio, 'GET', '/server/dashboard');
        S.dashErrore = '';
        S.mese = meseDiOggi();
        S.filtri = filtriRapportini();
        S.filtriCommesse = filtriCommesse();
        svuotaFase2();
        document.querySelectorAll('.velo').forEach(x => x.remove());
        vai('#dashboard');
      },
      fine: () => {
        try { localStorage.setItem(CHIAVE_VISITA, '1'); } catch (e) { /* la ripropone la prossima volta */ }
        document.querySelectorAll('.velo').forEach(x => x.remove());
        chiudiMenu();
        S.esempio = null;
        if (S.veri) { Object.assign(S, S.veri); S.veri = null; }
        svuotaFase2();
        vai('#dashboard');
        if (S.entrato) leggiTutto(true);
      },
    });
  }

  // ======================================================================= avvio

  disegnaLato();
  carica();
})();
