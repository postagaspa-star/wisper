/*
 * Wisper Ufficio: Invoice (docs/gestionale/invoice.md, 02/12/2026; prototipo docs/prototipo/Invoice.html).
 *
 * Le pagine del sottomenu di Fatturazione: Vendite (#invoice/vendite), Acquisti (#invoice/acquisti), Preventivi
 * (#invoice/preventivi), Parcelle pro-forma (#invoice/proforma), con in cima il riepilogo dell'anno (sei tessere) e sotto
 * l'elenco coi filtri; il codice SdI di una riga apre la finestra delle notifiche, da lì "Codici SdI" la legenda.
 * 08/12/2026 (vendite.md): una riga, o il suo occhio, apre l'anteprima a pop-up (una ricevuta la sua finestra); la
 * parcella pro-forma si modifica in #invoice/proforma/<id>; il giallo di Parcelle pro-forma è "Nuova parcella pro-forma".
 * Le impostazioni delle fatture (la PEC degli acquisti, le attività ATECO) sono una riga di Studio e utenti
 * (#amministrazione/fatture; #invoice/impostazioni ci porta).
 *
 * Le regole senza DOM (colonne, colori, riepilogo, stato della PEC) stanno in regole-invoice.js.
 */
(function (radice) {
  'use strict';

  radice.WisperInvoice = function (W) {
    const { S, C, B, Rete } = W;
    const RI = radice.WisperRegoleInvoice;
    const RR = radice.WisperRegoleRighe;
    const { h, aggiungi, svuota, icona, tondo, pillola, avviso, lavora, finestra, conferma, campo, selezione, cerca, segnaposto } = B;
    const euro = n => C.euro(n);
    const oggi = () => C.oggiIso();
    const scriveFatture = () => W.puo('fatturazione', 2) && W.soldi();
    const filtriNuovi = () => ({ anno: '', stato: '', testo: '', idSoggetto: '', mese: '', aperti: false });
    const M = {
      filtri: { vendite: filtriNuovi(), acquisti: filtriNuovi(), preventivi: filtriNuovi(), proforma: filtriNuovi() },
      dati: {}, soggetti: {}, giro: 0, timer: null, pec: null,
    };

    /** Entrando si rilegge (il telefono, la PEC o un'altra persona possono aver cambiato). */
    function daRileggere() {
      M.dati = {};
      M.pec = null;
    }

    function testata(titolo, destra, dove) {
      return h('div', { class: 'testata alta' }, h('div', { class: 'titoli' }, h('span', { class: 'dove' }, dove || 'Fatturazione'), h('h1', null, titolo)),
        destra ? h('div', { class: 'azioni-testa' }, destra) : null);
    }

    function errore(zona, e) {
      if (e && e.accesso === false) return;
      aggiungi(svuota(zona), [h('div', { class: e && e.rete ? 'banda calma' : 'banda' }, icona('avviso', 20), h('span', { class: 'spazio' }, (e && e.message) || String(e)),
        h('button', { type: 'button', class: 'btn piccolo', onclick: () => { daRileggere(); W.disegnaPagina(); } }, 'Riprova'))]);
    }

    // ===================================================================== la pagina

    /** "#invoice/vendite", "#invoice/acquisti", "#invoice/preventivi", "#invoice/proforma", "#invoice/proforma/<id>". */
    function vista(pagina, a1, filtro, a2) {
      const parte = a1 || 'vendite';
      // 08/12/2026: le impostazioni delle fatture stanno in Studio e utenti; la parcella pro-forma ha la sua pagina.
      if (parte === 'impostazioni') { location.replace('#amministrazione/fatture'); return; }
      if (parte === 'proforma' && a2) { W.Fatture.paginaBozza(pagina, decodeURIComponent(a2)); return; }
      if (RI.NOMI_PARTI.indexOf(parte) < 0) { location.replace('#invoice/vendite'); return; }
      // Senza il permesso dei soldi il riepilogo non si vede (il server lo rifiuta): i preventivi nella loro pagina di sempre.
      if (parte === 'preventivi' && !W.soldi()) { location.replace('#preventivi'); return; }
      const f = M.filtri[parte];
      if (filtro) ['anno', 'stato', 'idSoggetto', 'mese', 'testo'].forEach(k => { if (filtro[k] !== undefined) f[k] = String(filtro[k]); });
      // Da un collegamento ("fattura", "ricevuta"): la sua anteprima si apre appena c'è la pagina.
      M.apri = filtro && (filtro.apri || filtro.id) ? String(filtro.apri || filtro.id) : null;
      paginaElenco(pagina, parte);
    }

    // ===================================================================== Vendite, Acquisti, Preventivi, Pro-forma (§3)

    function azioneGialla(parte) {
      const P = RI.PARTI[parte];
      if (parte === 'vendite' || parte === 'acquisti') {
        const importa = scriveFatture() ? h('button', { type: 'button', class: 'btn giallo', 'data-azione': 'importa-xml', onclick: () => W.Fatture.importaXml() }, icona('importa', 18, 2.4), P.azione) : null;
        // Una fattura ricevuta senza XML (era nella pagina Fatture › Ricevute).
        if (parte === 'acquisti' && importa) return [h('button', { type: 'button', class: 'btn', 'data-azione': 'ricevuta-a-mano', onclick: () => W.Fatture.moduloRicevuta(null) }, 'Nuova senza XML'), importa];
        return importa;
      }
      if (parte === 'preventivi') {
        return W.puo('preventivi', 2) ? h('button', { type: 'button', class: 'btn giallo', 'data-azione': 'nuovo-preventivo', onclick: () => W.vai('#preventivi/nuovo') }, icona('piu', 18, 2.6), P.azione) : null;
      }
      // 08/12/2026 (vendite.md §4.3): al posto di "Da fatturare" la finestra per preparare una parcella pro-forma.
      return scriveFatture() ? h('button', { type: 'button', class: 'btn giallo', 'data-azione': 'nuova-proforma', 'data-visita': 'nuova-proforma', onclick: () => W.Fatture.nuovaProforma() },
        icona('piu', 18, 2.6), P.azione) : null;
    }

    function paginaElenco(pagina, parte) {
      const P = RI.PARTI[parte];
      const zone = {
        riepilogo: h('div', { class: 'riepilogo-inv', 'data-zona': 'riepilogo' }, segnaposto(1, 92)),
        barra: h('div', { class: 'filtri filtri-inv' }),
        altri: h('div', { class: 'filtri filtri-inv altri' }),
        elenco: h('div', { class: 'zona-inv' }, segnaposto(5, 48)),
      };
      aggiungi(pagina, [testata(P.titolo, azioneGialla(parte)), zone.riepilogo, zone.barra, zone.altri, zone.elenco]);
      carica(parte, zone, false);
    }

    /** Legge la parte coi filtri di adesso. soloElenco: riepilogo e filtri restano (si sta scrivendo nel Cerca). */
    async function carica(parte, zone, soloElenco) {
      const giro = ++M.giro;
      let d;
      try { d = await Rete.get('/server/' + RI.indirizzo(parte, M.filtri[parte])); } catch (e) {
        if (giro !== M.giro) return;
        errore(zone.elenco, e);
        if (!soloElenco) svuota(zone.riepilogo);
        return;
      }
      if (giro !== M.giro) return;
      M.dati[parte] = d;
      // I soggetti del filtro: quelli visti nell'anno (con un filtro attivo l'elenco è più corto: si tengono quelli di prima).
      const visti = M.soggetti[parte + d.anno] || [];
      RI.soggetti(d.righe).forEach(s => { if (!visti.some(x => x.id === s.id)) visti.push(s); });
      visti.sort((a, b) => a.nome.localeCompare(b.nome, 'it'));
      M.soggetti[parte + d.anno] = visti;
      if (!soloElenco) {
        disegnaRiepilogo(parte, zone.riepilogo);
        disegnaBarra(parte, zone);
      }
      disegnaElenco(parte, zone.elenco);
      if (M.apri && !soloElenco) { const id = M.apri; M.apri = null; apri(parte, { id }); }
    }

    function disegnaRiepilogo(parte, zona) {
      const d = M.dati[parte];
      svuota(zona);
      RI.tessere(parte, d.riepilogo, d.anno).forEach((t, i) => {
        const barra = t.perc === undefined ? null : h('div', { class: 'barra-inv' }, h('i'));
        if (barra) barra.firstChild.style.width = Math.max(0, Math.min(100, t.perc)) + '%';
        const tessera = h('div', { class: 'tessera-inv' + (t.classe ? ' ' + t.classe : '') },
          h('span', { class: 'et' }, t.et), h('span', { class: 'num' }, euro(t.num)),
          barra, t.perc === undefined ? null : h('span', { class: 'perc' }, RI.percTesto(t.perc)));
        tessera.style.animationDelay = (i * 40) + 'ms';
        aggiungi(zona, [tessera]);
      });
    }

    function disegnaBarra(parte, zone) {
      const P = RI.PARTI[parte];
      const f = M.filtri[parte];
      const d = M.dati[parte];
      const cambia = (k, v) => { f[k] = v; carica(parte, zone, false); };
      const anni = (d.anni || []).map(String);
      const anno = f.anno || d.anno;
      if (anni.indexOf(String(anno)) < 0) anni.unshift(String(anno));
      const stati = d.stati || RI.STATI[parte];
      const quanti = (f.idSoggetto ? 1 : 0) + (f.mese ? 1 : 0);
      aggiungi(svuota(zone.barra), [
        cerca(f.testo, P.cerca, x => { f.testo = x; clearTimeout(M.timer); M.timer = setTimeout(() => carica(parte, zone, true), 350); }),
        selezione(anni.map(a => [a, 'Anno ' + a]), anno, x => { f.anno = x; f.idSoggetto = ''; cambia('anno', x); }, { 'aria-label': 'Anno', 'data-filtro': 'anno' }),
        selezione(stati, f.stato || stati[0][0], x => cambia('stato', x), { 'aria-label': 'Stato', 'data-filtro': 'stato' }),
        h('button', { type: 'button', class: 'btn' + (f.aperti || quanti ? ' scelto-inv' : ''), 'aria-expanded': f.aperti ? 'true' : 'false', 'data-azione': 'filtri',
          onclick: () => { f.aperti = !f.aperti; disegnaBarra(parte, zone); } }, icona('filtro', 18, 2.2), 'Filtri' + (quanti ? ' · ' + quanti : ''))]);
      svuota(zone.altri);
      zone.altri.classList.toggle('nascosto', !f.aperti);
      if (!f.aperti) return;
      const sogg = M.soggetti[parte + d.anno] || [];
      aggiungi(zone.altri, [
        selezione([['', P.tuttiSoggetti]].concat(sogg.map(s => [s.id, s.nome])), f.idSoggetto, x => cambia('idSoggetto', x), { 'aria-label': P.soggetto, 'data-filtro': 'soggetto' }),
        selezione([['', 'Tutti i mesi']].concat(RI.MESI.map((m, i) => [String(i + 1).padStart(2, '0'), m])), f.mese, x => cambia('mese', x), { 'aria-label': 'Mese', 'data-filtro': 'mese' }),
        quanti ? h('button', { type: 'button', class: 'btn testo', onclick: () => { f.idSoggetto = ''; f.mese = ''; carica(parte, zone, false); } }, 'Togli i filtri') : null]);
    }

    function disegnaElenco(parte, zona) {
      const d = M.dati[parte];
      const f = M.filtri[parte];
      const righe = d.righe || [];
      const col = RI.colonne(parte);
      svuota(zona);
      const filtrato = !!(f.testo || f.idSoggetto || f.mese || (f.stato && f.stato !== 'tutte' && f.stato !== 'tutti'));
      aggiungi(zona, [h('div', { class: 'contati-inv', 'aria-live': 'polite' }, RI.contati(righe.length))]);
      if (!righe.length) { aggiungi(zona, [h('div', { class: 'vuota-inv' }, RI.vuoto(parte, filtrato))]); return; }
      const corpo = h('tbody');
      righe.forEach((r, i) => {
        const tr = h('tr', { class: RI.spenta(r) ? 'spenta' : null, tabindex: '0', 'data-id': String(r.id), title: 'Apri',
          onclick: () => apri(parte, r), onkeydown: e => { if (e.key === 'Enter') apri(parte, r); } },
        col.map(c => { const td = cella(parte, c, r, d); td.classList.add('c-' + c.k); return td; }));
        tr.style.animationDelay = Math.min(i, 12) * 30 + 'ms';
        aggiungi(corpo, [tr]);
      });
      aggiungi(zona, [h('div', { class: 'tabella-inv' }, h('table', { class: 'elenco-inv' },
        h('thead', null, h('tr', null, col.map(c => h('th', { class: (c.n ? 'n ' : '') + 'c-' + c.k, scope: 'col' }, c.t)))), corpo))]);
    }

    function cella(parte, c, r, d) {
      switch (c.k) {
        case 'tipo': return h('td', null, r.tipoNome || r.tipo || '');
        // 08/12/2026: fatturata in Wisper e in attesa dell'XML di FlexTax: il riferimento (W-8), il numero arriva con l'XML.
        case 'numero': return h('td', { class: 'forte' }, r.numero || '', r.inAttesaXml ? h('span', { class: 'da-flextax' }, 'numero da FlexTax') : null);
        case 'data': return h('td', null, RI.data(r.data));
        case 'soggetto': return h('td', { class: 'forte sogg' }, r.soggetto || '', r.etichetta ? h('span', { class: 'etic' + (r.etichetta === 'PA' ? ' pa' : ''), title: { PA: 'Pubblica amministrazione', AZ: 'Azienda', PF: 'Privato' }[r.etichetta] || '' }, r.etichetta) : null);
        case 'ateco': return h('td', null, r.ateco || '');
        case 'oggetto': return h('td', { class: 'ogg' }, r.oggetto || '');
        case 'imponibile': case 'iva': return h('td', { class: 'n' }, euro(r[c.k]));
        case 'totale': return h('td', { class: 'n forte' }, euro(r.totale));
        case 'stato': {
          const col = RI.coloreStato(r.stato);
          return h('td', null, pillola(r.statoTesto || '', col === 'ambra' ? 'giallo' : col || 'grigio'));
        }
        case 'scadenza': return h('td', null, RI.scadenzaRossa(r, d.oggi || oggi()) ? pillola(RI.data(r.scadenza), 'rosso') : RI.data(r.scadenza));
        case 'email': return h('td', null, r.email ? h('span', { class: 'busta' }, RI.email(r.email)) : null);
        case 'arrivata': return h('td', null, r.arrivata || '');
        case 'sdi': {
          const s = r.sdi;
          const b = h('button', { type: 'button', class: 'sdi-tondo' + (s && s.colore ? ' ' + s.colore : ''), 'aria-label': 'Notifiche SdI: ' + RI.codiceSdi(s), 'data-azione': 'sdi',
            onclick: e => { e.stopPropagation(); finestraSdi(r); } }, RI.codiceSdi(s));
          return h('td', null, b);
        }
        case 'occhio': return h('td', null, h('button', { type: 'button', class: 'tondo piccolo occhio-inv', 'aria-label': 'Anteprima', title: 'Anteprima', 'data-azione': 'anteprima',
          onclick: e => { e.stopPropagation(); apri(parte, r); } }, icona('occhio', 18, 2.2)));
        default: return h('td');
      }
    }

    /**
     * Un clic su una riga (o sul suo occhio) apre l'anteprima a pop-up (08/12/2026, vendite.md §6): la fattura, la parcella
     * pro-forma, il preventivo. Una ricevuta apre la sua finestra.
     */
    function apri(parte, r) {
      if (parte === 'acquisti') { W.Fatture.apriRicevuta(r.id); return; }
      if (parte === 'preventivi') { W.Preventivi.anteprima(r.id); return; }
      W.Fatture.anteprima(r.id);
    }

    // ===================================================================== la finestra SdI e la legenda (§4.2, §4.3)

    function finestraSdi(r) {
      let chiudi;
      const eventi = RI.eventiSdi(r.sdi);
      const corpo = h('div', { class: 'eventi-sdi' }, eventi.length ? eventi.map(e => h('div', { class: 'evento-sdi' },
        h('span', { class: 'sdi-tondo' + (e.colore ? ' ' + e.colore : '') + (e.codice ? '' : ' vuoto') }, e.codice || '·'),
        h('span', { class: 'testo' }, e.testo), h('span', { class: 'quando' }, e.quando)))
        : [h('div', { class: 'evento-sdi' }, h('span', { class: 'sdi-tondo vuoto' }, '·'), h('span', { class: 'testo' }, 'Nessuna notifica in Wisper'))]);
      chiudi = finestra({
        titolo: RI.titoloSdi(r), corpo, larghezza: 'finestra-sdi', fuoco: false,
        pulsanti: [h('button', { type: 'button', class: 'btn', 'data-azione': 'codici-sdi', onclick: () => { chiudi(); legenda(); } }, 'Codici SdI'), 'spazio',
          h('button', { type: 'button', class: 'btn giallo', onclick: () => chiudi() }, 'Chiudi')],
      });
    }

    function legenda() {
      let chiudi;
      const corpo = h('div', { class: 'legenda-sdi' }, RI.LEGENDA.map(g => [h('h3', null, g.gruppo),
        g.voci.map(v => h('p', null, h('span', { class: 'sdi-tondo ' + v[1] }, v[0]), h('span', null, h('b', null, v[2]), ': ' + v[3])))]));
      chiudi = finestra({
        titolo: 'Codici SdI', corpo, larghezza: 'finestra-sdi', fuoco: false,
        pulsanti: ['spazio', h('button', { type: 'button', class: 'btn giallo', onclick: () => chiudi() }, 'Chiudi')],
      });
    }

    // ===================================================================== Impostazioni (§6)

    function paginaImpostazioni(pagina) {
      if (!(W.puo('fatturazione') && W.soldi())) { W.senzaPermesso(pagina); return; }
      const scrive = scriveFatture();
      const m = { acceso: false, fornitore: 'Aruba', indirizzo: '', server: '', porta: '993', password: '' };
      const att = { lista: RR.attivitaDa(S.ana.impostazioni && S.ana.impostazioni.ATTIVITA_ATECO), cambiata: false };
      let pecCambiata = false;
      const salva = scrive ? h('button', { type: 'button', class: 'btn giallo', 'data-azione': 'salva-impostazioni-invoice', onclick: () => salvaTutto() }, 'Salva') : null;
      const zonaPec = h('div', { class: 'scheda scheda-inv', 'data-zona': 'pec' }, segnaposto(3, 48));
      const zonaAtt = h('div', { class: 'scheda scheda-inv', 'data-zona': 'ateco' });
      const zonaRegole = h('div', { class: 'scheda scheda-inv', 'data-zona': 'regole' });
      aggiungi(pagina, [testata('Impostazioni fatture', salva, 'Amministrazione'), zonaPec, zonaAtt, zonaRegole]);

      const carica = async () => {
        try { M.pec = (await Rete.get('/server/pec')).pec || {}; } catch (e) { errore(zonaPec, e); return; }
        prendi(M.pec);
        disegnaPec();
      };
      const prendi = p => {
        m.acceso = !!p.acceso;
        m.fornitore = RI.fornitore(p, p.serverNoti);
        m.indirizzo = p.indirizzo || '';
        m.server = m.fornitore === 'Altro' ? p.server || '' : '';
        m.porta = m.fornitore === 'Altro' ? String(p.porta || 993) : '993';
        m.password = '';
        pecCambiata = false;
      };

      function disegnaPec() {
        const p = M.pec || {};
        const st = RI.statoPec(p, oggi());
        const tocca = () => { pecCambiata = true; };
        const interr = h('button', { type: 'button', class: 'interruttore' + (m.acceso ? ' acceso' : ''), role: 'switch', 'aria-checked': m.acceso ? 'true' : 'false',
          'aria-label': 'Acquisti dalla PEC', disabled: !scrive, 'data-campo': 'acceso',
          onclick: () => { m.acceso = !m.acceso; tocca(); disegnaPec(); } }, h('i'));
        const indirizzo = h('input', { type: 'email', value: m.indirizzo, disabled: !scrive, autocomplete: 'off', spellcheck: 'false', 'data-campo': 'indirizzo',
          oninput: e => { m.indirizzo = e.target.value; tocca(); } });
        const noti = (p.serverNoti && p.serverNoti.length ? p.serverNoti : RI.SERVER_NOTI);
        const server = selezione(noti.map(s => [s.nome, RI.nomeServer(s)]).concat([['Altro', 'Altro']]), m.fornitore,
          x => { m.fornitore = x; tocca(); disegnaPec(); }, { 'aria-label': 'Server', disabled: !scrive, 'data-campo': 'fornitore' });
        const altroServer = m.fornitore === 'Altro' ? h('input', { type: 'text', value: m.server, disabled: !scrive, autocomplete: 'off', spellcheck: 'false', 'data-campo': 'server',
          oninput: e => { m.server = e.target.value; tocca(); } }) : null;
        const altraPorta = m.fornitore === 'Altro' ? h('input', { type: 'text', inputmode: 'numeric', value: m.porta, disabled: !scrive, 'data-campo': 'porta',
          oninput: e => { m.porta = e.target.value; tocca(); } }) : null;
        // La password non si legge mai dal server: il campo è vuoto, "già salvata" se c'è.
        const password = h('input', { type: 'password', value: m.password, disabled: !scrive, autocomplete: 'new-password', 'data-campo': 'password',
          placeholder: p.passwordSalvata ? 'già salvata' : '', oninput: e => { m.password = e.target.value; tocca(); } });
        const azioni = scrive ? h('div', { class: 'azioni-pec' },
          h('button', { type: 'button', class: 'btn', 'data-azione': 'prova-pec', onclick: () => provaPec() }, 'Prova il collegamento'),
          h('button', { type: 'button', class: 'btn', 'data-azione': 'controlla-pec', disabled: !p.acceso, onclick: () => controllaPec() }, 'Controlla adesso'),
          p.indirizzo || p.passwordSalvata ? h('button', { type: 'button', class: 'btn testo pericolo', 'data-azione': 'scollega-pec', onclick: () => scollegaPec() }, 'Scollega') : null) : null;
        aggiungi(svuota(zonaPec), [
          h('h2', null, 'Acquisti dalla PEC'),
          h('div', { class: 'riga-interr' }, interr, h('span', { class: 'forte' }, m.acceso ? 'Acceso' : 'Spento')),
          h('div', { class: 'stato-pec ' + st.classe, 'data-zona': 'stato-pec', role: 'status' }, icona(st.classe === 'errore' ? 'avviso' : st.classe === 'ok' ? 'spunta' : 'interruttore', 18, 2.4), h('span', null, st.testo)),
          h('div', { class: 'due-colonne campi-pec' },
            campo('Indirizzo PEC', indirizzo), campo('Server', server),
            altroServer ? campo('Server della posta in arrivo', altroServer) : null, altraPorta ? campo('Porta', altraPorta) : null,
            campo('Password', password)),
          azioni]);
      }

      async function provaPec() {
        const err = RI.erroriPec(Object.assign({}, m, { acceso: false }), (M.pec || {}).passwordSalvata);
        if (err.length) { avviso(err[0].frase, true); return; }
        if (!m.password && !(M.pec || {}).passwordSalvata) { avviso('Scrivi la password della PEC', true); return; }
        const corpo = RI.datiPec(m);
        delete corpo.acceso;
        const r = await lavora('Provo il collegamento', () => Rete.post('/server/provaPec', corpo));
        if (r) avviso(r.testo || 'Collegata');
      }

      async function controllaPec() {
        if (pecCambiata) { avviso('Prima salva le modifiche della PEC', true); return; }
        const r = await lavora('Controllo la PEC', () => Rete.post('/server/controllaPec', {}));
        if (!r) { await carica(); return; }
        avviso(r.testo || 'Controllata');
        if (r.pec) { M.pec = r.pec; prendi(r.pec); }
        delete M.dati.acquisti;
        disegnaPec();
        W.caricaDashboard();
      }

      async function scollegaPec() {
        if (!(await conferma('Scollegare la PEC?', 'Wisper smette di leggere la casella e la password si cancella. Le fatture già arrivate restano.', 'Scollega', true))) return;
        const r = await lavora('Scollego la PEC', () => Rete.post('/server/scollegaPec', {}));
        if (!r) return;
        M.pec = r.pec || {};
        prendi(M.pec);
        disegnaPec();
        avviso('PEC scollegata');
        W.caricaDashboard();
      }

      // ------------------------------------------------------------- Attività (ATECO)
      function disegnaAttivita() {
        const lista = att.lista;
        const tocca = () => { att.cambiata = true; };
        const righe = lista.map((a, i) => h('div', { class: 'riga-ateco', 'data-indice': String(i) },
          h('input', { type: 'text', class: 'cod-ateco', value: a.codice, disabled: !scrive, 'aria-label': 'Codice ATECO ' + (i + 1), placeholder: '71.12.10', inputmode: 'decimal',
            oninput: e => { a.codice = e.target.value; tocca(); } }),
          h('input', { type: 'text', class: 'descr', value: a.descrizione, disabled: !scrive, 'aria-label': 'Descrizione ' + (i + 1),
            oninput: e => { a.descrizione = e.target.value; tocca(); } }),
          i === 0 ? h('span', { class: 'pill p-grigio base' }, 'Di base') : h('span', { class: 'base' }),
          scrive ? h('span', { class: 'tondi-ateco' },
            tondo('su', 'Più in alto', () => { if (i === 0) return; lista.splice(i - 1, 0, lista.splice(i, 1)[0]); tocca(); disegnaAttivita(); }, 'piccolo' + (i === 0 ? ' invisibile' : '')),
            tondo('giu', 'Più in basso', () => { if (i === lista.length - 1) return; lista.splice(i + 1, 0, lista.splice(i, 1)[0]); tocca(); disegnaAttivita(); }, 'piccolo' + (i === lista.length - 1 ? ' invisibile' : '')),
            tondo('cestino', 'Togli', () => { lista.splice(i, 1); tocca(); disegnaAttivita(); }, 'piccolo')) : null));
        aggiungi(svuota(zonaAtt), [h('h2', null, 'Attività (ATECO)'),
          lista.length ? h('div', { class: 'elenco-ateco' }, h('div', { class: 'riga-ateco testa' }, h('span', null, 'Codice'), h('span', null, 'Descrizione')), righe)
            : h('p', { class: 'tenue' }, 'Nessuna attività'),
          scrive ? h('div', null, h('button', { type: 'button', class: 'btn', 'data-azione': 'aggiungi-ateco', onclick: () => {
            lista.push({ codice: '', descrizione: '' }); tocca(); disegnaAttivita();
            const ultimi = zonaAtt.querySelectorAll('input.cod-ateco');
            if (ultimi.length) ultimi[ultimi.length - 1].focus();
          } }, icona('piu', 18, 2.6), 'Aggiungi un\'attività')) : null]);
      }

      // ------------------------------------------------------------- Regole e dati
      function disegnaRegole() {
        const vede = hash => radice.WisperRegole.paginaPermessa(W.perm(), hash) && W.funzioneAccesa(radice.WisperRegole.moduloDi(hash));
        const link = (testo, hash, ic) => (vede(hash) ? h('button', { type: 'button', class: 'btn', onclick: () => W.vai(hash) }, icona(ic, 18, 2.2), testo) : null);
        const pulsanti = [link('Regole fiscali', '#amministrazione/fiscale', 'fatturazione'), link('Dati dello studio', '#amministrazione/studio', 'studio'), link('Conti bancari', '#banche/conti', 'banca')].filter(Boolean);
        aggiungi(svuota(zonaRegole), [h('h2', null, 'Regole e dati'),
          pulsanti.length ? h('div', { class: 'azioni-regole' }, pulsanti) : h('p', { class: 'tenue' }, 'Le regole fiscali, i dati dello studio e i conti li cambia chi ha l\'Amministrazione o le Banche.')]);
      }

      async function salvaTutto() {
        if (!pecCambiata && !att.cambiata) { avviso('Niente da salvare'); return; }
        if (att.cambiata) {
          const e = RI.erroriAttivita(att.lista);
          if (e.length) { avviso(e[0].frase, true); return; }
        }
        if (pecCambiata) {
          const e = RI.erroriPec(m, (M.pec || {}).passwordSalvata);
          if (e.length) { avviso(e[0].frase, true); const c = zonaPec.querySelector('[data-campo="' + e[0].campo + '"]'); if (c) c.focus(); return; }
        }
        let fatto = true;
        if (pecCambiata) {
          const r = await lavora('Salvo la PEC', () => Rete.post('/server/salvaPec', RI.datiPec(m)));
          if (r) { M.pec = r.pec || {}; prendi(M.pec); disegnaPec(); } else fatto = false;
        }
        if (att.cambiata && fatto) {
          const r = await lavora('Salvo le attività', () => Rete.post('/server/salvaAttivitaAteco', { attivita: RI.attivitaPulite(att.lista) }));
          if (r) {
            att.lista = RR.attivitaDa(r.attivita);
            att.cambiata = false;
            if (S.ana.impostazioni) S.ana.impostazioni.ATTIVITA_ATECO = r.attivita;
            disegnaAttivita();
          } else fatto = false;
        }
        if (fatto) { avviso('Impostazioni salvate'); W.caricaDashboard(); }
      }

      disegnaAttivita();
      disegnaRegole();
      carica();
    }

    return { vista, M, daRileggere, finestraSdi, legenda, paginaImpostazioni };
  };
})(window);
