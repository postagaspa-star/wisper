/*
 * Wisper Ufficio: le entrate attese di Banche e scadenze (docs/gestionale/scadenziario.md del 29/11/2026, poi
 * docs/gestionale/fiscalita.md del 30/11/2026).
 *
 * Dal 30/11/2026 le spese coi loro documenti stanno in Fiscalità (fiscalita.js): qui restano le entrate da seguire
 * (rimborsi, contributi, compensi fuori dalle parcelle), il segmento "Entrate attese" di Banche. La scheda di
 * un'entrata è quella di sempre: importo e scadenza, l'incasso su un conto (un movimento), i documenti col loro ruolo, il
 * riscontro dell'incasso, i promemoria, "Da richiamare per la dichiarazione", gli altri periodi. Stato dei soldi e stato
 * dei documenti si vedono separati.
 *
 * Le voci sono gli impegni di Banche (salvaImpegno, segnaPagamento): niente si registra due volte. I pezzi che servono
 * anche a Fiscalità (i promemoria, i documenti, la finestra dell'importo) si esportano in fondo.
 */
(function (radice) {
  'use strict';

  radice.WisperScadenziario = function (W, Bn) {
    const { S, C, B, Rete } = W;
    const RF = radice.WisperRegoleFatture;
    const RFi = radice.WisperRegoleFiscalita;
    const { h, aggiungi, svuota, icona, pillola, avviso, lavora, finestra, conferma, apriMenu, campo, selezione, segmenti, cerca } = B;
    const scrive = () => W.puo('banche', 2) && W.soldi();
    const oggi = () => C.oggiIso();
    const euro = n => C.euro(n);
    const breve = iso => (iso ? W.dataBreve(iso) : '');
    const lunga = iso => (iso ? iso.slice(8, 10) + '/' + iso.slice(5, 7) + '/' + iso.slice(0, 4) : '');
    const piuGiorni = (iso, n) => { const d = new Date(iso + 'T12:00:00'); d.setDate(d.getDate() + n); return d.getFullYear() + '-' + String(d.getMonth() + 1).padStart(2, '0') + '-' + String(d.getDate()).padStart(2, '0'); };
    const MESI = ['gennaio', 'febbraio', 'marzo', 'aprile', 'maggio', 'giugno', 'luglio', 'agosto', 'settembre', 'ottobre', 'novembre', 'dicembre'];
    const GIORNI_BREVI = ['lun', 'mar', 'mer', 'gio', 'ven', 'sab', 'dom'];
    const MODALITA = [['bonifico', 'Bonifico'], ['pagoPA', 'pagoPA'], ['carta', 'Carta'], ['addebito', 'Addebito in conto'], ['F24', 'F24'], ['contanti', 'Contanti'], ['assegno', 'Assegno'], ['altro', 'Altro']];
    const RUOLI = [['iniziale', 'Documento iniziale', 'polizza, fattura, avviso'], ['disposizione', 'Disposizione di pagamento', 'l\'ordine dato alla banca'],
      ['quietanza', 'Quietanza', 'la prova che è pagato'], ['altro', 'Altro', '']];
    const nomeRuolo = r => (RUOLI.find(x => x[0] === r) || ['', r])[1];
    const SEGMENTI = [['aperte', 'Aperte'], ['tutte', 'Tutte'], ['inArrivo', 'In arrivo'], ['daPagare', 'Da pagare'], ['daIncassare', 'Da incassare'], ['scadute', 'Scadute'],
      ['quietanze', 'Riscontri da caricare'], ['dichiarazione', 'Per la dichiarazione'], ['proposte', 'Proposte di Wisper']];
    // 30/11/2026: la pagina si apre su quello che resta da fare (le chiuse si vedono con "Tutte").
    const DI_BASE = ['aperte', 'tutte'];
    const TIPI = { tributo: 'Tributo', f24: 'F24', rata: 'Rata' };
    const ruoliPer = ent => RUOLI.map(r => (ent && r[0] === 'quietanza' ? ['quietanza', 'Riscontro dell\'incasso', 'contabile, ricevuta'] : r));

    const M = {
      vista: 'elenco', segmento: 'aperte', mese: oggi().slice(0, 7), periodo: 'tutte', da: '', a: '', categoria: '', idSoggetto: '', idDichiarazione: '', testo: '',
      dati: null, apriVoce: null,
    };
    function daRileggere() { M.dati = null; }

    const coloreSoldi = parola => (/^(Pagato|Incassato)$/.test(parola) ? 'verde' : /Scadut/.test(parola) ? 'rosso' : /in parte/.test(parola) ? 'ambra' : parola === 'Proposta' ? 'giallo' : RF.coloreStato(parola));
    const coloreDoc = x => (x.statoDocumenti === 'mancano' ? 'rosso' : x.statoDocumenti === 'completi' ? 'verde' : 'grigio');
    const segnato = x => (x.importo === null || x.importo === undefined ? null : (x.verso === 'entrata' ? '+ ' : '− ') + euro(x.importo));
    const verbo = x => (x.verso === 'entrata' ? { segna: 'Segna l\'incasso', fatto: 'Incasso segnato', da: 'da incassare', titolo: 'Registra l\'incasso' } : { segna: 'Segna il pagamento', fatto: 'Pagamento segnato', da: 'da pagare', titolo: 'Registra il pagamento' });
    const aperta = x => x && (x.stato === 'aperto' || x.stato === 'in_parte') && !x.annullato;

    // ===================================================================== la pagina: Entrate attese

    function filtriQuery() {
      // 30/11/2026 (fiscalita.md): sezione banche = le voci senza sezione, cioè le entrate.
      const q = { sezione: 'banche', segmento: M.segmento };
      if (M.vista === 'calendario') {
        const [a, m] = M.mese.split('-').map(Number);
        q.segmento = 'tutte';
        q.da = M.mese + '-01';
        q.a = M.mese + '-' + String(new Date(a, m, 0).getDate()).padStart(2, '0');
      } else if (M.segmento === 'tutte' && M.periodo !== 'tutte') {
        const t = oggi();
        if (M.periodo === 'mese') { q.da = t.slice(0, 7) + '-01'; q.a = piuGiorni(t.slice(0, 7) + '-28', 4).slice(0, 7) + '-01'; q.a = piuGiorni(q.a, -1); }
        if (M.periodo === 'tre') { q.da = t; q.a = piuGiorni(t, 92); }
        if (M.periodo === 'anno') { q.da = t.slice(0, 4) + '-01-01'; q.a = t.slice(0, 4) + '-12-31'; }
        if (M.periodo === 'scelto') { if (M.da) q.da = M.da; if (M.a) q.a = M.a; }
      }
      ['categoria', 'idSoggetto', 'idDichiarazione', 'testo'].forEach(k => { if (M[k]) q[k] = M[k]; });
      return '?' + new URLSearchParams(q).toString();
    }

    function paginaVoci(pagina, filtro) {
      const f = filtro || {};
      if (f.segmento && SEGMENTI.some(s => s[0] === f.segmento)) { M.segmento = f.segmento; M.vista = 'elenco'; M.dati = null; }
      if (f.proposte) { M.segmento = 'proposte'; M.vista = 'elenco'; M.dati = null; }
      if (f.voce) M.apriVoce = f.voce;
      if (f.id) M.apriVoce = f.id;
      const destra = [
        segmenti([['elenco', 'Elenco'], ['calendario', 'Calendario']], M.vista, x => { M.vista = x; M.dati = null; W.disegnaPagina(); }),
        scrive() ? h('button', { type: 'button', class: 'btn giallo', onclick: () => moduloVoce(null, voceSalvata) }, icona('piu', 18, 2.6), 'Nuova entrata') : null,
      ];
      aggiungi(pagina, [Bn.testataBanche('Entrate attese', destra), Bn.segmentiBanche('entrate')]);
      Bn.conDati(pagina, async () => { await Bn.leggiConti().catch(() => null); M.dati = await Rete.get('/server/scadenzeSoldi' + filtriQuery()); }, () => {
        corpoVoci(pagina);
        if (M.apriVoce) { const id = M.apriVoce; M.apriVoce = null; apriVoce(id); }
      });
    }

    function voceSalvata(ris) { daRileggere(); Bn.daRileggere(); W.caricaDashboard(); W.disegnaPagina(); if (ris && ris.impegno && ris.nuova) apriVoce(ris.impegno.id); }

    function corpoVoci(pagina) {
      const d = M.dati;
      const c = d.conteggi || {};
      const riq = (seg, che, quanto, nota, rosso) => W.riquadro(che, quanto, nota, {
        role: 'button', tabindex: '0', class: 'riquadro cliccabile' + (M.segmento === seg && M.vista === 'elenco' ? ' scelto' : '') + (rosso ? ' negativo' : ''),
        onclick: () => { M.segmento = M.segmento === seg ? 'aperte' : seg; M.vista = 'elenco'; M.dati = null; W.disegnaPagina(); },
        onkeydown: e => { if (e.key === 'Enter') e.currentTarget.click(); },
      });
      aggiungi(pagina, [h('div', { class: 'riquadri-voci cinque' },
        riq('inArrivo', 'In arrivo', String(c.inArrivo || 0), 'nei prossimi 30 giorni'),
        riq('daIncassare', 'Da incassare', String(c.daIncassare || 0), euro(d.importi && d.importi.daIncassare) + ' entro 3 mesi'),
        riq('scadute', 'Scadute', String(c.scadute || 0), c.scadute ? 'ancora aperte' : 'nessuna', !!c.scadute),
        riq('quietanze', 'Riscontri da caricare', String(c.quietanze || 0), 'incassate, manca la prova', !!c.quietanze),
        riq('dichiarazione', 'Per la dichiarazione', String(c.dichiarazione || 0), 'documenti da preparare'))]);
      // I filtri: periodo (nell'elenco di tutte), categoria, soggetto, dichiarazione, cerca.
      const cambia = (k, v) => { M[k] = v; M.dati = null; W.disegnaPagina(); };
      const diBase = DI_BASE.indexOf(M.segmento) >= 0;
      const seconda = h('div', { class: 'filtri filtri-voci' },
        M.vista === 'elenco' && diBase ? segmenti([['aperte', 'Aperte'], ['tutte', 'Tutte']], M.segmento, x => cambia('segmento', x)) : null,
        M.vista === 'elenco' && !diBase ? h('button', { type: 'button', class: 'pillola scelta', title: 'Torna alle aperte', onclick: () => cambia('segmento', 'aperte') },
          (SEGMENTI.find(s => s[0] === M.segmento) || ['', ''])[1], icona('chiudi', 14, 2.6)) : null,
        M.vista === 'elenco' && c.proposte && M.segmento !== 'proposte' ? h('button', { type: 'button', class: 'pillola', 'data-azione': 'proposte-voci', onclick: () => cambia('segmento', 'proposte') }, 'Proposte di Wisper · ' + c.proposte) : null,
        M.vista === 'elenco' && M.segmento === 'tutte' ? selezione([['tutte', 'Ogni periodo'], ['mese', 'Questo mese'], ['tre', 'Prossimi 3 mesi'], ['anno', 'Quest\'anno'], ['scelto', 'Dal… al…']], M.periodo, x => cambia('periodo', x), { 'aria-label': 'Periodo' }) : null,
        M.vista === 'elenco' && M.segmento === 'tutte' && M.periodo === 'scelto' ? [h('input', { type: 'date', value: M.da, 'aria-label': 'Dal', onchange: e => cambia('da', e.target.value) }),
          h('input', { type: 'date', value: M.a, 'aria-label': 'Al', onchange: e => cambia('a', e.target.value) })] : null,
        selezione([['', 'Ogni categoria']].concat((d.categorie || []).map(k => [k, k.charAt(0).toUpperCase() + k.slice(1)])), M.categoria, x => cambia('categoria', x), { 'aria-label': 'Categoria' }),
        (d.soggetti || []).length ? selezione([['', 'Ogni soggetto']].concat(d.soggetti.map(s => [s.id, s.nome])), M.idSoggetto, x => cambia('idSoggetto', x), { 'aria-label': 'Soggetto' }) : null,
        (d.dichiarazioni || []).length ? selezione([['', 'Ogni dichiarazione']].concat(d.dichiarazioni.map(x => [String(x.id), x.nome])), M.idDichiarazione, x => cambia('idDichiarazione', x), { 'aria-label': 'Dichiarazione' }) : null,
        cerca(M.testo, 'Cerca un\'entrata', x => { M.testo = x; clearTimeout(M.timer); M.timer = setTimeout(() => { M.dati = null; W.disegnaPagina(); }, 400); }));
      aggiungi(pagina, [seconda]);
      if (M.vista === 'calendario') calendario(pagina); else elenco(pagina);
    }

    function elenco(pagina) {
      const voci = M.dati.voci || [];
      // L'ultima colonna è larga solo quanto serve (il Conferma c'è solo con una proposta): così "Manca riscontro dell'incasso" sta su una riga.
      const conProposte = scrive() && voci.some(x => x.proposta);
      const colonne = '74px minmax(0, 1fr) 120px 140px 228px ' + (conProposte ? '104px' : '48px');
      const tab = h('div', { class: 'tab tab-voci' }, h('div', { class: 'r testa', style: { gridTemplateColumns: colonne } },
        h('span', null, 'Scadenza'), h('span', null, 'Voce'), h('span', { class: 'n' }, 'Importo'), h('span', null, 'Soldi'), h('span', null, 'Documenti'), h('span', null, '')));
      voci.forEach(x => {
        const parola = x.proposta ? 'Proposta' : x.statoVisto;
        aggiungi(tab, [h('div', { class: 'r cliccabile' + (aperta(x) || x.statoDocumenti === 'mancano' ? '' : ' spento'), style: { gridTemplateColumns: colonne }, role: 'button', tabindex: '0',
          onclick: () => apriVoce(x.id), onkeydown: e => { if (e.key === 'Enter') apriVoce(x.id); } },
        h('span', { class: x.scaduto ? 'rosso-testo forte' : '' }, breve(x.scadenza), x.scadenza.slice(0, 4) !== oggi().slice(0, 4) ? h('span', { class: 'tenue piccolo' }, ' ' + x.scadenza.slice(0, 4)) : null),
        h('span', { class: 'doppia' }, h('span', null, x.descrizione), h('span', null, [TIPI[x.tipo] || '', x.codice ? 'codice ' + x.codice : '', x.categoriaNome, x.soggetto, x.ripete].filter(Boolean).join(' · ') || (x.verso === 'entrata' ? 'Entrata' : 'Spesa'))),
        h('span', { class: 'n forte' + (x.verso === 'entrata' ? ' verde-testo' : '') }, segnato(x) || h('span', { class: 'tenue' }, 'da scrivere')),
        h('span', null, pillola(parola, coloreSoldi(parola))),
        h('span', null, pillola(x.statoDocumentiVisto, coloreDoc(x))),
        h('span', { class: 'icone-voce' },
          x.promemoriaAttivi ? h('span', { class: 'tenue', title: x.prossimoPromemoria ? 'Prossimo promemoria: ' + lunga(x.prossimoPromemoria) : 'Promemoria' }, icona('campana', 16, 2.2)) : null,
          (x.dichiarazioni || []).length ? h('span', { class: 'tenue', title: 'Da richiamare: ' + x.dichiarazioni.map(v => v.nome).join(', ') }, icona('scudo', 16, 2.2)) : null,
          x.proposta && scrive() ? h('button', { type: 'button', class: 'btn piccolo', onclick: e => { e.stopPropagation(); Bn.confermaProposta(x); } }, 'Conferma') : null))]);
      });
      if (!voci.length) aggiungi(tab, [h('p', { class: 'vuoto' }, M.segmento === 'tutte' ? 'Nessuna entrata.' : M.segmento === 'aperte' ? 'Niente di aperto.' : 'Niente qui.')]);
      aggiungi(pagina, [tab]);
    }

    /** Il mese a calendario: ogni voce nel suo giorno, spese e entrate di colori diversi; un clic apre la scheda. */
    function calendario(pagina) {
      const [a, m] = M.mese.split('-').map(Number);
      const primo = new Date(a, m - 1, 1);
      const inizio = new Date(primo);
      inizio.setDate(1 - ((primo.getDay() + 6) % 7));
      const giorni = [];
      for (let i = 0; i < 42; i++) { const g = new Date(inizio); g.setDate(inizio.getDate() + i); giorni.push(g.getFullYear() + '-' + String(g.getMonth() + 1).padStart(2, '0') + '-' + String(g.getDate()).padStart(2, '0')); }
      while (giorni.length > 35 && giorni.slice(-7).every(g => g.slice(0, 7) !== M.mese)) giorni.splice(-7);
      const voci = M.dati.voci || [];
      const sposta = n => { const d = new Date(a, m - 1 + n, 1); M.mese = d.getFullYear() + '-' + String(d.getMonth() + 1).padStart(2, '0'); M.dati = null; W.disegnaPagina(); };
      aggiungi(pagina, [h('div', { class: 'testa-mese-voci' },
        h('button', { type: 'button', class: 'tondo piccolo', 'aria-label': 'Mese prima', onclick: () => sposta(-1) }, icona('indietro', 18)),
        h('b', null, MESI[m - 1].charAt(0).toUpperCase() + MESI[m - 1].slice(1) + ' ' + a),
        h('button', { type: 'button', class: 'tondo piccolo', 'aria-label': 'Mese dopo', onclick: () => sposta(1) }, icona('avanti', 18)),
        M.mese !== oggi().slice(0, 7) ? h('button', { type: 'button', class: 'btn piccolo', onclick: () => { M.mese = oggi().slice(0, 7); M.dati = null; W.disegnaPagina(); } }, 'Oggi') : null)]);
      const righe = [];
      for (let i = 0; i < giorni.length; i += 7) righe.push(giorni.slice(i, i + 7));
      aggiungi(pagina, [h('div', { class: 'tab calendario-mese' },
        h('div', { class: 'mese-testa' }, GIORNI_BREVI.map(x => h('span', null, x))),
        righe.map(r => h('div', { class: 'mese-riga' }, r.map(g => h('div', { class: 'mese-cella' + (g.slice(0, 7) !== M.mese ? ' fuori' : '') + (g === oggi() ? ' oggi' : '') },
          h('span', { class: 'num-giorno' }, String(Number(g.slice(8)))),
          voci.filter(x => x.scadenza === g).map(chipVoce))))))]);
    }

    /** Una voce come chip di calendario (anche nel Calendario delle attività). */
    function chipVoce(x) {
      const chiusa = !aperta(x);
      return h('button', { type: 'button', class: 'cal-chip c-voce ' + (x.verso === 'entrata' ? 'c-entrata' : 'c-uscita') + (chiusa ? ' fatta' : '') + (x.scaduto ? ' c-scaduta' : ''),
        title: x.descrizione + (segnato(x) ? ' · ' + segnato(x) : '') + ' · ' + x.statoVisto + ' · ' + x.statoDocumentiVisto,
        onclick: e => { e.stopPropagation(); apriVoce(x.id); } },
      icona(x.verso === 'entrata' ? 'entrata' : 'uscita', 12, 2.6), x.descrizione + (x.importo !== null && x.importo !== undefined ? ' · ' + euro(x.importo) : ''));
    }

    // ===================================================================== la scheda di una voce

    /** La scheda di una voce. 30/11/2026: una spesa (ha la sezione) si apre nella scheda di Fiscalità, da qualunque parte arrivi. */
    async function apriVoce(id, pronta) {
      const s = pronta || await lavora('Apro la voce', () => Rete.get('/server/voce?id=' + encodeURIComponent(id)));
      if (!s) return;
      if (s.impegno && s.impegno.sezione && W.Fiscalita) { W.Fiscalita.apriScheda(id, s); return; }
      let chiudi;
      const zona = h('div', { class: 'scheda-voce' });
      const rileggi = async (nuova) => {
        const r = nuova || await Rete.get('/server/voce?id=' + encodeURIComponent(id)).catch(e => { avviso(e.message, true); return null; });
        if (!r) return;
        Object.assign(s, r);
        disegna();
        daRileggere(); Bn.daRileggere();
      };
      const dopoChiusura = () => { if (M.cambiata) { M.cambiata = false; W.caricaDashboard(); W.disegnaPagina(); } };
      const fatto = r => { M.cambiata = true; return rileggi(r && r.impegno && r.allegati ? r : null); };
      const disegna = () => {
        const x = s.impegno;
        svuota(zona);
        aggiungi(zona, [corpoScheda(s, fatto, () => chiudi())]);
        const t = document.querySelector('.finestra.scheda-voce-f .testa-f h2');
        if (t) t.textContent = x.descrizione;
      };
      disegna();
      const x = s.impegno;
      const altro = scrive() && !x.annullato ? h('button', { type: 'button', class: 'tondo piccolo', 'aria-label': 'Altre azioni', title: 'Altre azioni' }, icona('altro', 18)) : null;
      if (altro) {
        altro.addEventListener('click', () => apriMenu(altro, [
          { testo: 'Cambia la voce', fn: () => moduloVoce(s.impegno, r => fatto(r)) },
          s.impegno.proposta ? { testo: 'Conferma la proposta', fn: async () => { await Bn.confermaProposta(s.impegno); fatto(); } } : null,
          s.impegno.pagato > 0 && !s.impegno.soldiDi ? null : { testo: 'Togli la voce', pericolo: true, fn: async () => { if (await togliVoce(s.impegno)) { M.cambiata = true; chiudi(); } } },
        ]));
      }
      chiudi = finestra({ titolo: x.descrizione, larghezza: 'larga scheda-voce-f', testaExtra: altro, corpo: [zona], fuoco: false, allaChiusura: dopoChiusura,
        pulsanti: ['spazio', h('button', { type: 'button', class: 'btn grande', onclick: () => chiudi() }, 'Chiudi')] });
    }

    async function togliVoce(x) {
      let perRicorrenza;
      if (x.idRicorrenza) { perRicorrenza = await Bn.sceltaRicorrenza('Togliere solo questa scadenza?'); if (!perRicorrenza) return false; }
      else if (!(await conferma('Togliere la voce?', x.descrizione + ': non si cancella, resta segnata come tolta.', 'Togli', true))) return false;
      const r = await lavora('Tolgo', () => Rete.post('/server/togliImpegno', Object.assign({ id: x.id, motivo: 'tolta a mano' }, perRicorrenza ? { perRicorrenza } : {})));
      if (r) avviso(r.tolti > 1 ? r.tolti + ' scadenze tolte' : 'Voce tolta');
      return !!r;
    }

    function sezione(titolo, destra, corpo) {
      return h('section', { class: 'sezione-voce' }, h('div', { class: 'testa-sezione-voce' }, h('h3', null, titolo), destra ? h('div', { class: 'azioni-sezione' }, destra) : null), corpo);
    }

    function corpoScheda(s, fatto, chiudiScheda) {
      const x = s.impegno;
      const sc = scrive() && !x.annullato;
      const v = verbo(x);
      const parola = x.proposta ? 'Proposta' : x.statoVisto;
      // In alto: i soldi e i documenti, separati.
      const testa = h('div', { class: 'testa-voce' },
        h('div', { class: 'cifre-voce' },
          h('div', null, h('span', { class: 'etichetta' }, x.verso === 'entrata' ? 'Entrata' : 'Spesa'), h('b', { class: 'importo-voce' + (x.verso === 'entrata' ? ' verde-testo' : '') }, x.importo === null ? 'da scrivere' : euro(x.importo))),
          h('div', null, h('span', { class: 'etichetta' }, 'Scadenza'), h('b', { class: x.scaduto ? 'rosso-testo' : '' }, lunga(x.scadenza))),
          h('div', null, h('span', { class: 'etichetta' }, 'Soldi'), pillola(parola, coloreSoldi(parola)), x.pagato > 0 && x.stato !== 'pagato' ? h('span', { class: 'tenue' }, ' restano ' + euro(x.daPagare)) : null),
          h('div', null, h('span', { class: 'etichetta' }, 'Documenti'), pillola(x.statoDocumentiVisto, coloreDoc(x)))),
        h('p', { class: 'tenue sotto-voce' }, [TIPI[x.tipo] || '', x.categoriaNome, x.soggetto, x.ripete, x.codice ? 'codice ' + x.codice : '', x.conto,
          // 30/11/2026: una voce collegata non ha soldi suoi, sono quelli del documento (si pagano una volta sola).
          x.soldiDi === 'fattura' ? 'i soldi sono quelli della parcella ' + x.fattura : x.soldiDi === 'ricevuta' ? 'i soldi sono quelli della fattura ricevuta ' + x.ricevuta : ''].filter(Boolean).join(' · ')),
        x.dettagli ? h('p', { class: 'dettagli-voce' }, x.dettagli) : null,
        h('div', { class: 'azioni-voce' },
          sc && aperta(x) ? h('button', { type: 'button', class: 'btn giallo', onclick: () => pagaVoce(x, fatto) }, icona(x.verso === 'entrata' ? 'entrata' : 'uscita', 18, 2.4), v.titolo) : null,
          sc && x.importoDaScrivere && aperta(x) ? h('button', { type: 'button', class: 'btn', onclick: () => scriviImporto(x, fatto) }, 'Scrivi l\'importo') : null,
          sc ? h('button', { type: 'button', class: 'btn', onclick: () => moduloVoce(x, fatto) }, 'Cambia la voce') : null));
      // Pagare: i dati e il link (pagare dentro Wisper si valuterà a parte: qui si registra quello fatto fuori).
      const datiPagare = [['Beneficiario', x.beneficiario], ['IBAN', x.iban ? RF.ibanAGruppi(x.iban) : ''], ['Causale', x.causale], ['Avviso pagoPA', x.avvisoPagopa]].filter(r => r[1]);
      const pagare = datiPagare.length || x.linkPagamento ? sezione(x.verso === 'entrata' ? 'Per incassare' : 'Per pagare', x.linkPagamento ? h('button', { type: 'button', class: 'btn piccolo', onclick: () => apriLink(x.linkPagamento) }, icona('link', 16, 2.2), 'Apri il link per pagare') : null,
        h('div', { class: 'griglia-dati' }, datiPagare.map(r => [h('span', { class: 'tenue' }, r[0]), h('span', { class: 'copiabile' }, r[1],
          h('button', { type: 'button', class: 'btn testo piccolo', title: 'Copia', onclick: () => copia(r[1].replace(/\s/g, r[0] === 'IBAN' || r[0] === 'Avviso pagoPA' ? '' : ' ')) }, 'Copia'))]))) : null;
      // I pagamenti (o incassi) registrati.
      const pagamenti = s.pagamenti.length ? sezione(x.verso === 'entrata' ? 'Incassi' : 'Pagamenti', null, h('div', { class: 'lista-voce' }, s.pagamenti.map(m => h('div', { class: 'riga-voce' },
        h('span', null, lunga(m.data)), h('b', null, euro(m.abbinato || m.importo)), h('span', { class: 'tenue' }, [m.modalita, m.conto, m.livello === 'verificato' ? 'visto in banca' : 'registrato'].filter(Boolean).join(' · ')))))) : null;
      // I documenti, col loro ruolo; la quietanza.
      const doc = sezione('Documenti', sc ? h('button', { type: 'button', class: 'btn piccolo', onclick: () => allegaDocumento(x, null, fatto) }, icona('carica', 16, 2.2), 'Allega un documento') : null, [
        statoQuietanza(s, sc, fatto),
        s.allegati.length ? h('div', { class: 'lista-voce' }, s.allegati.map(a => rigaAllegato(a, x, sc, fatto)))
          : h('p', { class: 'tenue' }, 'Nessun documento.')]);
      // I promemoria.
      const prom = s.promemoria.filter(p => p.tipo === 'scadenza');
      const promemoria = sezione('Promemoria', sc ? h('button', { type: 'button', class: 'btn piccolo', onclick: () => modificaPromemoria(x, prom, fatto) }, 'Cambia i promemoria') : null,
        prom.length ? h('div', { class: 'lista-voce' }, prom.map(p => h('div', { class: 'riga-voce' }, icona('campana', 16, 2.2), h('span', null, p.frase),
          h('span', { class: 'tenue' }, [p.interno ? 'campanella' : '', p.email ? 'email' : ''].filter(Boolean).join(' e ')),
          h('span', { class: 'tenue' }, !aperta(x) ? 'non serve più: ' + (x.verso === 'entrata' ? 'incassata' : 'pagata') : p.prossimo ? (p.prossimo <= oggi() ? 'oggi' : 'prossimo ' + lunga(p.prossimo)) : 'già partito')))) : h('p', { class: 'tenue' }, 'Nessun promemoria della scadenza.'));
      // La dichiarazione dei redditi.
      const dich = sezione('Dichiarazione dei redditi', sc ? h('button', { type: 'button', class: 'btn piccolo', onclick: () => richiama(x, null, fatto) }, icona('scudo', 16, 2.2), 'Da richiamare per la dichiarazione') : null,
        s.dichiarazioni.length ? h('div', { class: 'lista-voce' }, s.dichiarazioni.map(vd => h('div', { class: 'riga-voce cliccabile', role: 'button', tabindex: '0', onclick: () => { chiudiScheda(); W.vaiA({ pagina: 'dichiarazione', id: vd.idDichiarazione }); } },
          h('b', null, (x.dichiarazioni.find(z => z.idVoce === vd.id) || {}).nome || 'Dichiarazione'),
          vd.idAllegato ? h('span', { class: 'tenue' }, 'solo: ' + (vd.allegati[0] ? vd.allegati[0].nome : 'allegato tolto')) : null,
          vd.daVerificare ? pillola('Da verificare col commercialista', 'giallo') : null,
          pillola(vd.statoRaccolta, vd.consegnata ? 'verde' : vd.completa ? 'blu' : 'rosso'),
          vd.note ? h('span', { class: 'tenue' }, vd.note) : null)))
          : h('p', { class: 'tenue' }, 'Non è da richiamare.'));
      // I collegamenti.
      const coll = [x.commessa ? h('button', { type: 'button', class: 'pill p-grigio', onclick: () => { chiudiScheda(); W.vai('#commesse/' + encodeURIComponent(x.idCommessa)); } }, 'Commessa ' + x.commessa) : null,
        x.fattura ? h('button', { type: 'button', class: 'pill p-grigio', onclick: () => { chiudiScheda(); W.vaiA({ pagina: 'fattura', id: x.idFattura }); } }, 'Parcella ' + x.fattura) : null,
        x.ricevuta ? h('button', { type: 'button', class: 'pill p-grigio', onclick: () => { chiudiScheda(); W.vaiA({ pagina: 'ricevuta', id: x.idRicevuta }); } }, 'Fattura ricevuta ' + x.ricevuta) : null].filter(Boolean);
      const collegamenti = coll.length ? sezione('Collegata a', null, h('div', { class: 'pillole' }, coll)) : null;
      // Lo storico della serie.
      const storico = s.serie.length > 1 ? sezione('Gli altri periodi', null, h('div', { class: 'lista-voce' }, s.serie.map(o => h('div', { class: 'riga-voce' + (o.questa ? ' questa' : ' cliccabile'), role: o.questa ? null : 'button', tabindex: o.questa ? null : '0',
        onclick: o.questa ? null : () => { chiudiScheda(); apriVoce(o.id); } },
      h('span', null, lunga(o.scadenza)), h('b', null, o.importo === null ? 'da scrivere' : euro(o.importo)), pillola(o.statoVisto, coloreSoldi(o.statoVisto)),
      h('span', { class: 'tenue' }, o.quantiAllegati ? o.quantiAllegati + ' doc.' : 'nessun documento'), o.questa ? h('span', { class: 'tenue' }, 'questa') : null)))) : null;
      return [testa, h('div', { class: 'colonne-voce' }, h('div', null, doc, pagamenti, pagare), h('div', null, promemoria, dich, collegamenti, storico, x.note ? sezione('Note', null, h('p', null, x.note)) : null))];
    }

    function statoQuietanza(s, sc, fatto) {
      const x = s.impegno;
      const ent = x.verso === 'entrata';
      const q = s.promemoria.find(p => p.tipo === 'quietanza' && p.stato === 'attivo');
      if (x.quietanza === 'arrivata') return h('div', { class: 'banda calma' }, icona('spunta', 18, 2.4), h('span', { class: 'spazio' }, ent ? 'Riscontro dell\'incasso allegato' : 'Quietanza allegata'));
      if (x.quietanza === 'attesa') {
        return h('div', { class: 'banda giallina banda-quietanza' }, icona('avviso', 18), h('span', { class: 'spazio' }, (ent ? 'Manca il riscontro dell\'incasso' : 'Manca la quietanza') + (q ? ' · promemoria il ' + lunga(q.prossimo || q.data) + (q.ripetiGiorni ? ', poi ogni ' + q.ripetiGiorni + ' giorni' : '') : '')),
          sc ? h('button', { type: 'button', class: 'btn piccolo' + (aperta(x) ? '' : ' giallo'), onclick: () => allegaDocumento(x, 'quietanza', fatto) }, ent ? 'Allega il riscontro' : 'Allega la quietanza') : null,
          sc && q ? h('button', { type: 'button', class: 'btn piccolo', onclick: () => rimanda(q, fatto) }, 'Rimanda') : null,
          sc && !q ? h('button', { type: 'button', class: 'btn piccolo', onclick: () => chiediQuietanza(x, fatto) }, 'Ricordamelo') : null,
          sc ? h('button', { type: 'button', class: 'btn testo piccolo', onclick: async () => { const r = await lavora('Salvo', () => Rete.post('/server/quietanza', { idImpegno: x.id, attesa: false })); if (r) fatto(r); } }, 'Non serve') : null);
      }
      if (sc && x.pagato > 0) return h('div', { class: 'banda calma' }, h('span', { class: 'spazio' }, ent ? 'Serve un riscontro dell\'incasso?' : 'Serve una quietanza?'), h('button', { type: 'button', class: 'btn piccolo', onclick: () => chiediQuietanza(x, fatto) }, ent ? 'Aspetto il riscontro' : 'Aspetto la quietanza'));
      return null;
    }

    function rigaAllegato(a, x, sc, fatto) {
      const menu = h('button', { type: 'button', class: 'tondo piccolo', 'aria-label': 'Azioni del documento' }, icona('altro', 16));
      menu.addEventListener('click', e => {
        e.stopPropagation();
        apriMenu(menu, [
          { testo: 'Apri', fn: () => W.apriFile({ id: a.idFile, nome: a.nome, mime: a.mime }) },
          sc ? { testo: 'Che documento è…', fn: () => scegliRuolo(a.ruolo, x.verso === 'entrata').then(async r => { if (!r || r === a.ruolo) return; const ris = await lavora('Salvo', () => Rete.post('/server/cambiaAllegatoVoce', { id: a.id, ruolo: r })); if (ris) { avviso(r === 'quietanza' ? 'Quietanza: la richiesta è chiusa' : 'Ora è: ' + nomeRuolo(r)); fatto(ris); } }) } : null,
          sc && !x.sezione ? { testo: 'Da richiamare per la dichiarazione (solo questo)', fn: () => richiama(x, a, fatto) } : null,
          sc ? { testo: 'Togli', pericolo: true, fn: async () => { if (!(await conferma('Togliere il documento?', a.nome + ': va nel cestino dei file.', 'Togli', true))) return; const r = await lavora('Tolgo', () => Rete.post('/server/togliAllegatoVoce', { id: a.id })); if (r) fatto(r); } } : null,
        ]);
      });
      return h('div', { class: 'riga-voce cliccabile', role: 'button', tabindex: '0', onclick: () => W.apriFile({ id: a.idFile, nome: a.nome, mime: a.mime }) },
        icona(a.mime === 'application/pdf' ? 'file' : 'immagine', 18, 2.2), h('span', { class: 'nome-allegato' }, a.nome), pillola(a.ruoloNome, a.ruolo === 'quietanza' ? 'verde' : a.ruolo === 'disposizione' ? 'blu' : 'grigio'),
        h('span', { class: 'tenue' }, a.caricatoIl ? breve(a.caricatoIl.slice(0, 10)) : ''), menu);
    }

    function copia(t) {
      try { navigator.clipboard.writeText(t).then(() => avviso('Copiato'), () => avviso('Non si copia: selezionalo a mano', true)); } catch (e) { avviso('Non si copia: selezionalo a mano', true); }
    }

    function apriLink(url) {
      if (S.esempio) { avviso('Nella visita i collegamenti non si aprono'); return; }
      Rete.post('/locale/apri-collegamento', { url }).catch(e => avviso(e.message, true));
    }

    // ===================================================================== azioni della scheda

    /** Il ruolo di un documento: quattro scelte grandi. */
    function scegliRuolo(attuale, ent) {
      return new Promise(ok => {
        let chiudi;
        let detto = false;
        const di = r => { if (!detto) { detto = true; ok(r); } chiudi(); };
        chiudi = finestra({ titolo: 'Che documento è?', fuoco: false, allaChiusura: () => { if (!detto) { detto = true; ok(null); } },
          corpo: h('div', { class: 'scelte-ruolo' }, ruoliPer(ent).map(r => h('button', { type: 'button', class: 'scelta-ruolo' + (r[0] === attuale ? ' scelta' : ''), onclick: () => di(r[0]) },
            h('b', null, r[1]), r[2] ? h('span', { class: 'tenue' }, r[2]) : null))) });
      });
    }

    async function allegaDocumento(x, ruolo, fatto) {
      if (S.esempio) { avviso('Nella visita non si carica niente'); return; }
      const r = ruolo || await scegliRuolo(x.quantiAllegati ? (x.quietanza === 'attesa' ? 'quietanza' : 'altro') : 'iniziale', x.verso === 'entrata');
      if (!r) return;
      const f = await W.Archivio.scegliFile('documenti');
      if (!f) return;
      const idFile = 'voce-' + x.id + '-' + Date.now();
      const c = await lavora('Carico ' + f.nome, () => W.Archivio.carica(f, 'impegno', idFile));
      if (!c) return;
      const ris = await lavora('Allego', () => Rete.post('/server/allegaVoce', { idImpegno: x.id, idFile: c.file.id, ruolo: r }));
      if (!ris) return;
      avviso(r === 'quietanza' ? (x.verso === 'entrata' ? 'Riscontro allegato' : 'Quietanza allegata') + ': la richiesta è chiusa' : nomeRuolo(r) + ' allegato' + (aperta(ris.impegno) ? ' (la voce resta ' + verbo(x).da + ')' : ''));
      fatto(ris);
    }

    async function rimanda(q, fatto) {
      const data = h('input', { type: 'date', value: piuGiorni(oggi(), 3), min: oggi() });
      let chiudi;
      const vai = async () => {
        const r = await lavora('Rimando', () => Rete.post('/server/rimandaPromemoria', { id: q.id, data: data.value }));
        if (!r) return;
        chiudi();
        avviso('Promemoria rimandato al ' + lunga(data.value));
        fatto();
      };
      chiudi = finestra({ titolo: 'Rimanda il promemoria', fuoco: false, corpo: [h('div', { class: 'fila' },
        h('div', { class: 'pillole' }, [[1, 'Domani'], [3, 'Fra 3 giorni'], [7, 'Fra una settimana']].map(g => h('button', { type: 'button', class: 'pillola', onclick: () => { data.value = piuGiorni(oggi(), g[0]); } }, g[1]))),
        campo('Ricordamelo il', data))],
      pulsanti: ['spazio', h('button', { type: 'button', class: 'btn testo grande', onclick: () => chiudi() }, 'Annulla'), h('button', { type: 'button', class: 'btn giallo grande', onclick: vai }, 'Rimanda')] });
    }

    function campiQuietanza(attiva, ent) {
      const attesa = h('input', { type: 'checkbox', checked: !!attiva });
      const fra = h('input', { type: 'text', inputmode: 'numeric', value: '5', 'aria-label': 'Fra quanti giorni' });
      const ripeti = h('input', { type: 'text', inputmode: 'numeric', value: '', placeholder: 'no', 'aria-label': 'Ripeti ogni' });
      const email = h('input', { type: 'checkbox' });
      const dettagli = h('div', { class: 'fila rientro' }, h('div', { class: 'riga-campi' }, campo('Ricordamelo fra', B.conSuffisso(fra, 'giorni')), campo('Poi ripeti ogni', B.conSuffisso(ripeti, 'giorni'))),
        h('label', { class: 'spunta-campo' }, email, 'Anche per email'));
      const mostra = () => { dettagli.style.display = attesa.checked ? '' : 'none'; };
      attesa.addEventListener('change', mostra);
      mostra();
      return {
        el: h('div', { class: 'fila' }, h('label', { class: 'spunta-campo riquadrata' }, attesa, ent ? 'Aspetto il riscontro dell\'incasso (contabile, ricevuta)' : 'Aspetto la quietanza (la prova del pagamento)'), dettagli),
        valore: () => {
          if (!attesa.checked) return null;
          const n = Number(fra.value || 5);
          const r = ripeti.value.trim() ? Number(ripeti.value) : null;
          if (!Number.isInteger(n) || n < 0 || n > 365) return { errore: 'Ricordamelo fra: da 0 a 365 giorni' };
          if (r !== null && (!Number.isInteger(r) || r < 1 || r > 90)) return { errore: 'Ripeti ogni: da 1 a 90 giorni' };
          return { attesa: true, fraGiorni: n, ripetiGiorni: r, email: email.checked };
        },
      };
    }

    function chiediQuietanza(x, fatto) {
      const q = campiQuietanza(true, x.verso === 'entrata');
      let chiudi;
      const vai = async () => {
        const v = q.valore();
        if (!v) { chiudi(); return; }
        if (v.errore) { avviso(v.errore, true); return; }
        const r = await lavora('Salvo', () => Rete.post('/server/quietanza', Object.assign({ idImpegno: x.id }, v)));
        if (!r) return;
        chiudi();
        avviso('La voce resta tra i documenti mancanti finché non arriva');
        fatto(r);
      };
      chiudi = finestra({ titolo: x.verso === 'entrata' ? 'Il riscontro dell\'incasso' : 'La quietanza', fuoco: false, corpo: [q.el],
        pulsanti: ['spazio', h('button', { type: 'button', class: 'btn testo grande', onclick: () => chiudi() }, 'Annulla'), h('button', { type: 'button', class: 'btn giallo grande', onclick: vai }, 'Salva')] });
    }

    /** Pagare o incassare: importo (tutto o in parte), data, conto, modalità, e la quietanza attesa col promemoria. */
    async function pagaVoce(x, fatto) {
      await Bn.leggiConti().catch(() => null);
      const conti = Bn.contiAttivi();
      if (!conti.length) { avviso('Prima scrivi il conto in Banche › Conti: il pagamento si registra su un conto', true); return; }
      const v = verbo(x);
      const residuo = x.importo === null ? null : Number(x.daPagare);
      const importo = h('input', { type: 'text', inputmode: 'decimal', class: 'importo-grande', value: residuo ? W.R.numeroCampo(residuo) : '', 'aria-label': 'Importo' });
      const data = h('input', { type: 'date', value: oggi(), max: oggi() });
      let idConto = (x.idConto && conti.find(c => c.id === x.idConto) ? x.idConto : (Bn.predefinito() || conti[0]).id);
      let modalita = x.avvisoPagopa ? 'pagoPA' : x.tipo === 'f24' ? 'F24' : 'bonifico';
      const verificato = h('input', { type: 'checkbox' });
      const q = campiQuietanza(x.verso === 'uscita' && x.quietanza !== 'arrivata' && /assicuraz|imposta|tribut/.test(x.categoria + ' ' + x.tipo), x.verso === 'entrata');
      const zonaImporto = h('div', null, campo('Importo', B.conSuffisso(importo, '€')));
      let chiudi;
      const vai = async () => {
        const imp = RF.leggiImporto(importo.value);
        if (imp === null || imp <= 0) { aggiungi(svuota(zonaImporto), [campo('Importo', B.conSuffisso(importo, '€'), 'Importo: scrivi quanto')]); importo.focus(); return; }
        if (residuo && imp > residuo + 0.004) { aggiungi(svuota(zonaImporto), [campo('Importo', B.conSuffisso(importo, '€'), 'Al massimo ' + euro(residuo))]); importo.focus(); return; }
        const qv = x.quietanza === 'arrivata' ? null : q.valore();
        if (qv && qv.errore) { avviso(qv.errore, true); return; }
        const corpo = { idImpegno: x.id, importo: imp, data: data.value || oggi(), idConto, modalita, verificato: verificato.checked };
        if (qv) corpo.quietanza = qv;
        const r = await lavora('Segno', () => Rete.post('/server/segnaPagamento', corpo));
        if (!r) return;
        chiudi();
        const mov = r.movimento;
        avviso(v.fatto + (qv ? (x.verso === 'entrata' ? ': il riscontro resta da caricare' : ': la quietanza resta da caricare') : ''), false, null, mov ? { testo: 'Annulla', fn: async () => {
          const a = await lavora('Annullo', () => Rete.post('/server/annullaMovimento', { id: mov.id, motivo: 'segnato per sbaglio, annullato subito' }));
          if (a) { avviso('Annullato: è tornato com\'era'); fatto(); }
        } } : null);
        fatto();
      };
      chiudi = finestra({ titolo: v.titolo, fuoco: false, corpo: [h('div', { class: 'fila' },
        h('p', { class: 'sotto-titolo', style: { margin: 0 } }, x.descrizione + (residuo ? ' · ' + v.da + ' ' + euro(residuo) : x.importo === null ? ' · importo da scrivere' : '') +
          (x.soldiDi === 'fattura' ? ' · va sulla parcella ' + x.fattura : x.soldiDi === 'ricevuta' ? ' · va sulla fattura ricevuta ' + x.ricevuta : '')),
        zonaImporto,
        h('div', { class: 'riga-campi' }, campo('Data', data), campo('Conto', selezione(conti.map(c => [c.id, Bn.nomeConto(c)]), idConto, y => { idConto = Number(y); }))),
        campo('Come', selezione(MODALITA, modalita, y => { modalita = y; })),
        h('label', { class: 'spunta-campo riquadrata' }, verificato, 'L\'ho visto sull\'estratto conto'),
        x.quietanza === 'arrivata' ? null : q.el)],
      pulsanti: ['spazio', h('button', { type: 'button', class: 'btn testo grande', onclick: () => chiudi() }, 'Annulla'), h('button', { type: 'button', class: 'btn giallo grande', onclick: vai }, v.segna)] });
    }

    function scriviImporto(x, fatto) {
      const importo = h('input', { type: 'text', inputmode: 'decimal', class: 'importo-grande', 'aria-label': 'Importo' });
      let chiudi;
      const vai = async () => {
        const imp = RF.leggiImporto(importo.value);
        if (imp === null || imp < 0) { avviso('Importo: scrivi quanto', true); importo.focus(); return; }
        const r = await lavora('Salvo', () => Rete.post('/server/salvaImpegno', Object.assign({ impegno: { id: x.id, importo: imp } }, x.idRicorrenza ? { perRicorrenza: 'questa' } : {})));
        if (!r) return;
        chiudi();
        avviso('Importo confermato: ' + euro(imp));
        fatto();
      };
      chiudi = finestra({ titolo: 'L\'importo di ' + x.descrizione, corpo: [h('div', { class: 'fila' }, campo(x.idRicorrenza ? 'Importo di questo periodo' : 'Importo definitivo', B.conSuffisso(importo, '€')))],
      pulsanti: ['spazio', h('button', { type: 'button', class: 'btn testo grande', onclick: () => chiudi() }, 'Annulla'), h('button', { type: 'button', class: 'btn giallo grande', onclick: vai }, 'Salva')] });
    }

    // ===================================================================== i promemoria della scadenza

    /** L'editor dei promemoria: righe "N giorni prima / il giorno / N giorni dopo", ripeti, campanella, email. */
    function righePromemoria(iniziali) {
      const righe = (iniziali || []).map(p => ({ giorni: p.giorni, ripetiGiorni: p.ripetiGiorni || null, interno: p.interno !== false, email: !!p.email }));
      const zona = h('div', { class: 'fila' });
      const disegna = () => {
        svuota(zona);
        righe.forEach((p, i) => {
          const quando = p.giorni > 0 ? 'prima' : p.giorni < 0 ? 'dopo' : 'giorno';
          const n = h('input', { type: 'text', inputmode: 'numeric', class: 'corto', value: quando === 'giorno' ? '' : String(Math.abs(p.giorni)), disabled: quando === 'giorno', 'aria-label': 'Giorni' });
          n.addEventListener('input', () => { const k = Math.abs(parseInt(n.value, 10) || 0); p.giorni = quando === 'prima' ? k : -k; });
          const rip = h('input', { type: 'text', inputmode: 'numeric', class: 'corto', value: p.ripetiGiorni || '', placeholder: 'no', disabled: quando === 'prima', 'aria-label': 'Ripeti ogni' });
          rip.addEventListener('input', () => { p.ripetiGiorni = parseInt(rip.value, 10) || null; });
          const interno = h('input', { type: 'checkbox', checked: p.interno, onchange: e => { p.interno = e.target.checked; } });
          const email = h('input', { type: 'checkbox', checked: p.email, onchange: e => { p.email = e.target.checked; } });
          aggiungi(zona, [h('div', { class: 'riga-promemoria' },
            icona('campana', 16, 2.2), n,
            selezione([['prima', 'giorni prima'], ['giorno', 'il giorno della scadenza'], ['dopo', 'giorni dopo']], quando, y => {
              const k = Math.abs(p.giorni) || (y === 'giorno' ? 0 : 7);
              p.giorni = y === 'prima' ? k : y === 'dopo' ? -k : 0;
              if (y === 'prima') p.ripetiGiorni = null;
              disegna();
            }),
            quando !== 'prima' ? h('span', { class: 'tenue' }, 'ripeti ogni') : null, quando !== 'prima' ? rip : null, quando !== 'prima' ? h('span', { class: 'tenue' }, 'giorni') : null,
            h('label', { class: 'spunta-piccola' }, interno, 'Campanella'), h('label', { class: 'spunta-piccola' }, email, 'Email'),
            h('button', { type: 'button', class: 'tondo piccolo', 'aria-label': 'Togli il promemoria', onclick: () => { righe.splice(i, 1); disegna(); } }, icona('chiudi', 14)))]);
        });
        aggiungi(zona, [h('div', { class: 'pillole' },
          [[15, '15 giorni prima'], [7, '7 giorni prima'], [0, 'Il giorno'], [-3, 'Scaduta: ogni 3 giorni']].map(g => h('button', { type: 'button', class: 'pillola', onclick: () => {
            if (righe.some(r => r.giorni === g[0])) return;
            righe.push({ giorni: g[0], ripetiGiorni: g[0] < 0 ? 3 : null, interno: true, email: false });
            righe.sort((a, b) => b.giorni - a.giorni);
            disegna();
          } }, '+ ' + g[1])))]);
      };
      disegna();
      return { el: zona, valore: () => righe.map(r => ({ giorni: r.giorni, ripetiGiorni: r.giorni > 0 ? null : r.ripetiGiorni, interno: r.interno, email: r.email })) };
    }

    function modificaPromemoria(x, attuali, fatto) {
      const ed = righePromemoria(attuali);
      let chiudi;
      const salva = async () => {
        let perRicorrenza = 'questa';
        if (x.idRicorrenza) { perRicorrenza = await Bn.sceltaRicorrenza('Gli stessi promemoria anche per gli altri periodi?'); if (!perRicorrenza) return; }
        const r = await lavora('Salvo i promemoria', () => Rete.post('/server/salvaPromemoria', { idImpegno: x.id, promemoria: ed.valore(), perRicorrenza }));
        if (!r) return;
        chiudi();
        avviso('Promemoria salvati');
        fatto(r);
      };
      chiudi = finestra({ titolo: 'Promemoria: ' + x.descrizione, larghezza: 'media', fuoco: false, corpo: [ed.el],
      pulsanti: ['spazio', h('button', { type: 'button', class: 'btn testo grande', onclick: () => chiudi() }, 'Annulla'), h('button', { type: 'button', class: 'btn giallo grande', onclick: salva }, 'Salva')] });
    }

    // ===================================================================== il modulo dell'entrata (nuova o da cambiare)

    function moduloVoce(x0, dopo) {
      const nuovo = !x0;
      const x = x0 ? JSON.parse(JSON.stringify(x0)) : { verso: 'entrata', tipo: 'altro', descrizione: '', categoria: '', scadenza: oggi(), importo: null, idSoggetto: '', idConto: null, note: '', ricorrenza: null };
      const RIPETI = [['mai', 'Mai'], ['mese', 'Ogni mese'], ['tremesi', 'Ogni 3 mesi'], ['seimesi', 'Ogni 6 mesi'], ['anno', 'Ogni anno'], ['altro', 'Altro…']];
      const REGOLE = { mese: { regola: 'mesi', ogni: 1 }, tremesi: { regola: 'mesi', ogni: 3 }, seimesi: { regola: 'mesi', ogni: 6 }, anno: { regola: 'anni', ogni: 1 } };
      // 30/11/2026: "Altro…" = ogni N mesi o anni (la ripetizione personalizzata).
      const ripetiDi = r => { if (!r) return 'mai'; const n = Number(r.ogni) || 1; if (r.regola === 'anni') return n === 1 ? 'anno' : 'altro'; return n === 1 ? 'mese' : n === 3 ? 'tremesi' : n === 6 ? 'seimesi' : 'altro'; };
      let ripeti = ripetiDi(x.ricorrenza);
      let ogniCosa = x.ricorrenza && x.ricorrenza.regola === 'anni' ? 'anni' : 'mesi';
      const inp = (val, attr) => h('input', Object.assign({ type: 'text', value: val || '' }, attr || {}));
      const v = {
        descrizione: inp(x.descrizione, { placeholder: 'Rimborso, contributo, affitto…' }),
        categoria: inp(x.categoria, { list: 'categorie-voci', placeholder: 'rimborso, contributo, compenso…' }),
        scadenza: h('input', { type: 'date', value: x.scadenza || oggi() }),
        importo: inp(x.importo === null || x.importo === undefined ? '' : W.R.numeroCampo(x.importo), { inputmode: 'decimal', placeholder: 'se non lo sai ancora, lascia vuoto' }),
        codice: inp(x.codice, { placeholder: '1040, 6033…' }),
        fine: h('input', { type: 'date', value: (x.ricorrenza && x.ricorrenza.fine) || '' }),
        ogni: inp(x.ricorrenza ? String(x.ricorrenza.ogni || 1) : '2', { inputmode: 'numeric', 'aria-label': 'Ogni quanti' }),
        dettagli: h('textarea', { rows: 2 }),
        beneficiario: inp(x.beneficiario), iban: inp(x.iban ? RF.ibanAGruppi(x.iban) : '', { autocomplete: 'off', spellcheck: 'false' }), causale: inp(x.causale),
        avvisoPagopa: inp(x.avvisoPagopa, { inputmode: 'numeric', placeholder: '18 cifre' }), linkPagamento: inp(x.linkPagamento, { placeholder: 'https://…' }),
        note: h('textarea', { rows: 2 }),
      };
      v.dettagli.value = x.dettagli || '';
      v.note.value = x.note || '';
      const prom = nuovo ? righePromemoria([{ giorni: 15 }, { giorni: 0 }]) : null;
      const soggetti = () => (S.ana.soggetti || []).filter(s => !s.archiviato || s.id === x.idSoggetto).slice().sort((a, b) => a.nome.localeCompare(b.nome));
      // 30/11/2026: un soggetto che non c'è ancora si scrive qui (solo il nome: il resto in Clienti).
      const nuovoSoggetto = () => {
        const nome = h('input', { type: 'text' });
        let chiudiN;
        const crea = async () => {
          const n = nome.value.trim();
          if (!n) { nome.focus(); return; }
          const ris = await lavora('Creo', () => Rete.post('/server/salvaSoggetto', { soggetto: { nome: n, cliente: x.verso === 'entrata', fornitore: x.verso !== 'entrata' } }));
          if (!ris) return;
          await W.ricaricaAnagrafiche().catch(() => null);
          x.idSoggetto = (ris.soggetto || {}).id || '';
          chiudiN();
        };
        chiudiN = finestra({ titolo: x.verso === 'entrata' ? 'Nuovo cliente o ente' : 'Nuovo fornitore o ente', allaChiusura: () => disegna(), corpo: [campo('Nome', nome)],
          pulsanti: ['spazio', h('button', { type: 'button', class: 'btn testo grande', onclick: () => chiudiN() }, 'Annulla'), h('button', { type: 'button', class: 'btn giallo grande', onclick: crea }, 'Crea')] });
      };
      const commesse = (S.ana.commesse || []).slice().sort((a, b) => String(b.id).localeCompare(String(a.id)));
      const zona = h('div', { class: 'fila' });
      const errori = {};
      let parcelle = null;
      let ricevute = null;
      const caricaCollegamenti = async () => {
        if (x.verso === 'entrata' && !parcelle) parcelle = await Rete.get('/server/fatture').then(r => (r.fatture || []).filter(f => f.tipo === 'fattura')).catch(() => []);
        if (x.verso === 'uscita' && !ricevute) ricevute = await Rete.get('/server/ricevute').then(r => r.ricevute || []).catch(() => []);
        disegna();
      };
      let chiudi;
      const disegna = () => {
        svuota(zona);
        aggiungi(zona, [
          h('datalist', { id: 'categorie-voci' }, ((M.dati && M.dati.categorie) || ['rimborso', 'contributo', 'compenso', 'affitto', 'canone']).map(k => h('option', { value: k }))),
          campo('Titolo', v.descrizione, errori.descrizione),
          h('div', { class: 'riga-campi' }, campo('Categoria', v.categoria),
            campo(x.verso === 'entrata' ? 'Da chi (cliente, ente…)' : 'A chi (fornitore, ente…)', selezione([['', '—']].concat(soggetti().map(s => [s.id, s.nome])).concat(W.puo('clienti', 2) ? [['+', 'Nuovo…']] : []), x.idSoggetto || '', t => { if (t === '+') { nuovoSoggetto(); return; } x.idSoggetto = t; }))),
          h('div', { class: 'riga-campi' }, campo('Scadenza', v.scadenza, errori.scadenza), campo('Importo previsto', B.conSuffisso(v.importo, '€'), errori.importo),
            x.tipo === 'f24' || x.tipo === 'tributo' ? campo('Codice tributo', v.codice) : null),
          h('div', { class: 'campo' }, h('label', null, 'Ripeti'), segmenti(RIPETI, ripeti, t => { ripeti = t; disegna(); })),
          ripeti !== 'mai' ? h('div', { class: 'riga-campi' },
            ripeti === 'altro' ? campo('Ogni', v.ogni, errori.ogni) : null,
            ripeti === 'altro' ? campo('Mesi o anni', selezione([['mesi', 'mesi'], ['anni', 'anni']], ogniCosa, t => { ogniCosa = t; })) : null,
            campo('Ripeti fino al (vuoto: sempre)', v.fine)) : null,
          Bn.contiAttivi().length > 1 ? campo('Conto', selezione([['', 'Il conto predefinito']].concat(Bn.contiAttivi().map(c => [c.id, Bn.nomeConto(c)])), x.idConto || '', t => { x.idConto = t ? Number(t) : null; })) : null,
          campo('Descrizione', v.dettagli),
          prom ? h('div', { class: 'campo' }, h('label', null, 'Promemoria'), prom.el) : null,
          h('details', { class: 'gruppo-campi', open: !!(x.beneficiario || x.iban || x.causale || x.avvisoPagopa || x.linkPagamento) || undefined },
            h('summary', null, x.verso === 'entrata' ? 'Dati per l\'incasso' : 'Dati per pagare'),
            h('div', { class: 'fila' }, h('div', { class: 'riga-campi' }, campo('Beneficiario', v.beneficiario), campo('IBAN', v.iban, errori.iban)),
              campo('Causale', v.causale), h('div', { class: 'riga-campi' }, campo('Avviso pagoPA', v.avvisoPagopa, errori.avvisoPagopa), campo('Link per pagare', v.linkPagamento, errori.linkPagamento)))),
          h('details', { class: 'gruppo-campi', open: !!(x.idCommessa || x.idFattura || x.idRicevuta) || undefined },
            h('summary', null, 'Collegata a'),
            h('div', { class: 'riga-campi' },
              campo('Commessa', selezione([['', '—']].concat(commesse.map(m => [m.id, m.id + ' ' + (m.descrizione || '')])), x.idCommessa || '', t => { x.idCommessa = t; })),
              x.verso === 'entrata'
                ? campo('Parcella', parcelle ? selezione([['', '—']].concat(parcelle.map(f => [String(f.id), (f.numero || f.riferimento) + ' · ' + (f.cliente || '') + ' · ' + euro(f.totale)])), x.idFattura ? String(x.idFattura) : '', t => { x.idFattura = t ? Number(t) : null; }) : h('span', { class: 'tenue' }, 'Leggo le parcelle…'))
                : campo('Fattura ricevuta', ricevute ? selezione([['', '—']].concat(ricevute.map(r => [String(r.id), r.numero + ' · ' + (r.fornitore || '') + ' · ' + euro(r.totale)])), x.idRicevuta ? String(x.idRicevuta) : '', t => { x.idRicevuta = t ? Number(t) : null; }) : h('span', { class: 'tenue' }, 'Leggo le fatture ricevute…')))),
          campo('Note', v.note)]);
      };
      disegna();
      caricaCollegamenti();
      const salva = async () => {
        Object.keys(errori).forEach(k => delete errori[k]);
        const imp = v.importo.value.trim() ? RF.leggiImporto(v.importo.value) : null;
        if (!v.descrizione.value.trim()) errori.descrizione = 'Scrivi il titolo';
        if (!v.scadenza.value) errori.scadenza = 'Scrivi quando scade';
        if (v.importo.value.trim() && (imp === null || imp < 0)) errori.importo = 'Non è un importo';
        const iban = v.iban.value.replace(/\s+/g, '').toUpperCase();
        if (iban && !RF.ibanValido(iban)) errori.iban = 'IBAN: non sembra giusto';
        const pagopa = v.avvisoPagopa.value.replace(/\s+/g, '');
        if (pagopa && !/^\d{18}$/.test(pagopa)) errori.avvisoPagopa = 'Il codice ha 18 cifre';
        if (v.linkPagamento.value.trim() && !/^https:\/\/\S+$/i.test(v.linkPagamento.value.trim())) errori.linkPagamento = 'Un indirizzo che comincia con https://';
        let regola = REGOLE[ripeti] || null;
        if (ripeti === 'altro') {
          const n = Number(v.ogni.value.trim());
          if (!Number.isInteger(n) || n < 1 || n > 120) errori.ogni = 'Un numero da 1 a 120'; else regola = { regola: ogniCosa, ogni: n };
        }
        if (Object.keys(errori).length) { disegna(); return; }
        const impegno = {
          verso: x.verso, tipo: x.tipo, descrizione: v.descrizione.value.trim(), categoria: v.categoria.value.trim(), scadenza: v.scadenza.value, importo: imp,
          codice: x.tipo === 'f24' || x.tipo === 'tributo' ? v.codice.value.trim() : '', idSoggetto: x.idSoggetto || '', idConto: x.idConto || null,
          dettagli: v.dettagli.value, beneficiario: v.beneficiario.value.trim(), iban, causale: v.causale.value.trim(), avvisoPagopa: pagopa, linkPagamento: v.linkPagamento.value.trim(),
          idCommessa: x.idCommessa || '', idFattura: x.idFattura || '', idRicevuta: x.idRicevuta || '', note: v.note.value,
          ricorrenza: regola ? Object.assign({}, regola, v.fine.value ? { fine: v.fine.value } : {}) : null,
        };
        if (prom) impegno.promemoria = prom.valore();
        if (x0) impegno.id = x0.id;
        let perRicorrenza;
        if (x0 && x0.idRicorrenza) { perRicorrenza = await Bn.sceltaRicorrenza('Cambiare solo questo periodo?'); if (!perRicorrenza) return; }
        if (x0 && !x0.idRicorrenza && ripeti === 'mai') delete impegno.ricorrenza;
        const ris = await lavora('Salvo', () => Rete.post('/server/salvaImpegno', perRicorrenza ? { impegno, perRicorrenza } : { impegno }));
        if (!ris) return;
        chiudi();
        avviso(nuovo ? (ris.occorrenze ? 'Entrata aggiunta: ' + (ris.occorrenze === 1 ? '1 periodo' : ris.occorrenze + ' periodi') + ' nei prossimi 12 mesi' : 'Entrata aggiunta') : 'Salvata');
        if (dopo) dopo(Object.assign({ nuova: nuovo }, ris));
      };
      chiudi = finestra({ titolo: nuovo ? 'Nuova entrata' : 'Cambia: ' + x.descrizione, larghezza: 'media', corpo: [zona],
        pulsanti: ['spazio', h('button', { type: 'button', class: 'btn testo grande', onclick: () => chiudi() }, 'Annulla'), h('button', { type: 'button', class: 'btn giallo grande', onclick: salva }, 'Salva')] });
    }

    // ===================================================================== la dichiarazione dei redditi

    /** "Da richiamare per la dichiarazione": la dichiarazione di un anno (nasce se non c'è), le note, da verificare. L'entrata va fra gli Altri redditi. */
    async function richiama(x, allegato, fatto) {
      const r = await lavora('Leggo le dichiarazioni', () => Rete.get('/server/dichiarazioni'));
      if (!r) return;
      const aperte = (r.dichiarazioni || []).filter(d => !d.consegnata);
      const annoPassato = String(Number(oggi().slice(0, 4)) - (Number(oggi().slice(5, 7)) <= 6 ? 1 : 0));
      let scelta = aperte.length ? String(aperte[0].id) : 'nuova';
      const anno = h('input', { type: 'text', inputmode: 'numeric', class: 'corto', value: x.scadenza ? x.scadenza.slice(0, 4) : annoPassato, 'aria-label': 'Redditi dell\'anno' });
      const nomeNuova = () => { const n = Number(anno.value); return Number.isInteger(n) && n >= 2000 && n <= 2100 ? RFi.nomeDichiarazione(n) : ''; };
      const note = h('textarea', { rows: 3, placeholder: 'Per il commercialista: cosa chiedere, cosa controllare…' });
      const verifica = h('input', { type: 'checkbox', checked: true });
      const zona = h('div', { class: 'fila' });
      const disegna = () => {
        svuota(zona);
        aggiungi(zona, [
          h('p', { class: 'sotto-titolo', style: { margin: 0 } }, x.descrizione + (allegato ? ' · solo «' + allegato.nome + '»' : ' · tutta la voce')),
          campo('Dichiarazione', selezione(aperte.map(d => [String(d.id), d.nome]).concat([['nuova', 'Un altro anno…']]), scelta, t => { scelta = t; disegna(); })),
          scelta === 'nuova' ? h('div', { class: 'riga-campi' }, campo('Redditi dell\'anno', anno), h('p', { class: 'tenue', style: { alignSelf: 'end' } }, nomeNuova())) : null,
          campo('Note per il commercialista', note),
          h('label', { class: 'spunta-campo riquadrata' }, verifica, 'Da verificare con il commercialista')]);
      };
      anno.addEventListener('input', () => { const p = zona.querySelector('.riga-campi p'); if (p) p.textContent = nomeNuova(); });
      disegna();
      let chiudi;
      const vai = async () => {
        const corpo = { idImpegno: x.id, note: note.value, daVerificare: verifica.checked };
        if (allegato) corpo.idAllegato = allegato.id;
        if (scelta === 'nuova') corpo.annoImposta = anno.value.trim(); else corpo.idDichiarazione = Number(scelta);
        const ris = await lavora('Salvo', () => Rete.post('/server/richiamaInDichiarazione', corpo));
        if (!ris) return;
        chiudi();
        avviso('Da richiamare in ' + ris.dichiarazione.nome + (ris.voce.completa ? '' : ': mancano documenti'));
        fatto();
      };
      chiudi = finestra({ titolo: 'Da richiamare per la dichiarazione', larghezza: 'media', fuoco: false, corpo: [zona],
        pulsanti: ['spazio', h('button', { type: 'button', class: 'btn testo grande', onclick: () => chiudi() }, 'Annulla'), h('button', { type: 'button', class: 'btn giallo grande', onclick: vai }, 'Salva')] });
    }

    /** Le note per il commercialista di un'entrata richiamata (la usa anche Fiscalità › Dichiarazione › Altri redditi). */
    function noteVoceDich(v, rileggi) {
      const note = h('textarea', { rows: 3 });
      note.value = v.note || '';
      const verifica = h('input', { type: 'checkbox', checked: v.daVerificare });
      let chiudi;
      const vai = async () => {
        const r = await lavora('Salvo', () => Rete.post('/server/cambiaVoceDichiarazione', { id: v.id, note: note.value, daVerificare: verifica.checked }));
        if (!r) return;
        chiudi();
        rileggi();
      };
      chiudi = finestra({ titolo: v.voce.descrizione, corpo: [h('div', { class: 'fila' }, campo('Note per il commercialista', note), h('label', { class: 'spunta-campo riquadrata' }, verifica, 'Da verificare con il commercialista'))],
        pulsanti: ['spazio', h('button', { type: 'button', class: 'btn testo grande', onclick: () => chiudi() }, 'Annulla'), h('button', { type: 'button', class: 'btn giallo grande', onclick: vai }, 'Salva')] });
    }

    return {
      paginaVoci, apriVoce, chipVoce, daRileggere, M,
      // I pezzi che servono anche a Fiscalità (fiscalita.js).
      pezzi: { sezione, rigaAllegato, copia, apriLink, rimanda, scriviImporto, righePromemoria, modificaPromemoria, togliVoce, noteVoceDich, coloreSoldi },
    };
  };
})(window);
