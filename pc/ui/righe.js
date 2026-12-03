/*
 * Wisper Ufficio: le Righe del lavoro nell'editor del rapportino (1.8.0, docs/gestionale/invoice.md §1, foto 1 della
 * richiesta e prototipo docs/prototipo/Invoice.html).
 *
 * Una tabella con le colonne della foto: a sinistra il cestino e la maniglia per spostare la riga; Codice, Prodotto o
 * servizio (con la lente, che sceglie il servizio della riga, e la matita, che apre la riga intera in una finestra),
 * Q.tà, Um, Unitario, Sconto %, Tot. IE, Aliquota, Tot. IC, Attività (solo se lo studio ne ha più di una). Sotto:
 * Nuova riga e i totali Tot. IE e Tot. IC. Chi non vede i soldi vede codice, nome, quantità e unità.
 *
 * 03/12/2026 (Andrea: "ci devono già essere tre righe pronte"; "il tasto Inserisci Articolo non deve esistere"): sempre
 * almeno tre righe, le vuote in fondo; il servizio si sceglie dalla riga, con la lente o scrivendo il suo codice.
 *
 * I conti sono quelli di regole-righe.js (gli stessi del server e del telefono, casi in server/prove/casi-righe.json).
 */
(function (radice) {
  'use strict';

  radice.WisperRighe = function (W) {
    const { C, B } = W;
    const RR = radice.WisperRegoleRighe;
    const RS = radice.WisperRegoleServizi;
    const { h, aggiungi, svuota, icona, avviso, finestra, campo } = B;
    const euro = n => C.euro(n);
    const num = n => RR.scriviNumero(n);
    const numeroBreve = n => C.numero(n);
    /** I Tot. IE e Tot. IC delle righe: sempre coi due decimali ("195,00"), senza il simbolo (sta nella testata). */
    const dueDecimali = n => euro(n).replace(/\s*€\s*$/, '');
    /** Il prezzo nel campo: coi due decimali se ne ha al massimo due ("30,00", "0,76"), se no come è scritto ("0,4321"). */
    const prezzoTesto = v => (typeof v === 'number' && isFinite(v) && Math.round(v * 100) / 100 === v ? v.toFixed(2).replace('.', ',') : null);
    /** Il numero scritto in un campo (null vuoto, NaN se non è un numero). */
    const leggi = t => RR.leggiNumero(t);
    const testo = v => (v === null || v === undefined ? '' : typeof v === 'number' ? (isNaN(v) ? '' : num(v)) : String(v));

    /**
     * Le righe di un lavoro. o = {
     *   righe: [riga], soldi: bool, attivita: [{codice, descrizione}],
     *   imposto(genere) -> prezzo fisso del cliente o null, cambiato() dopo ogni cambio,
     *   toccata(riga, campo) quando la persona scrive in una riga (per le proposte che non devono più cambiare da sole),
     *   sotto: un elemento da mettere sotto la tabella (le pillole dei km)
     * }
     * Torna { el, righe(), imposta(righe), ridisegna(), applicaImposti(), mostraErrori([{indice, campo, frase}]), errori() }.
     */
    function crea(o) {
      let righe = (o.righe || []).map(x => Object.assign({}, x));
      const soldi = !!o.soldi;
      const attivita = o.attivita || [];
      const conAttivita = attivita.length >= 2;
      const base = attivita.length ? attivita[0].codice : '';
      let sbagliate = [];
      let trascinata = -1;
      const zonaTab = h('div', { class: 'tabella-righe' });
      const totIE = h('b', { 'data-tot': 'ie' });
      const totIC = h('b', { 'data-tot': 'ic' });
      const zonaSotto = h('div', { class: 'sotto-righe' });
      const el = h('div', { class: 'righe-lavoro', 'data-zona': 'righe' }, zonaTab,
        h('div', { class: 'piede-righe' },
          h('button', { type: 'button', class: 'btn', 'data-azione': 'nuova-riga', onclick: () => nuovaRiga() }, icona('piu', 18, 2.6), 'Nuova riga'),
          h('span', { class: 'spazio' }),
          soldi ? h('span', { class: 'totali-righe' }, h('span', null, 'Tot. IE ', totIE), h('span', null, 'Tot. IC ', totIC)) : null),
        zonaSotto);

      const cambiato = () => { if (o.cambiato) o.cambiato(); };
      const toccata = (r, c) => { if (o.toccata) o.toccata(r, c); };
      const impostoDi = r => (o.imposto ? o.imposto(RR.genereRiga(r)) : null);

      /** Il prezzo fisso del cliente (Elettrodinamica) entra nella riga: true se c'è. */
      function applicaImposto(r) {
        const p = impostoDi(r);
        if (p === null || p === undefined) return false;
        r.prezzo = p;
        return true;
      }

      // ------------------------------------------------------------- la tabella

      function intestazione() {
        return h('thead', null, h('tr', null,
          h('th', { class: 'azioni', 'aria-label': 'Togli o sposta' }),
          h('th', { class: 'c-codice' }, 'Codice'),
          h('th', { class: 'nome' }, 'Prodotto o servizio'),
          h('th', { class: 'n c-qta' }, 'Q.tà'),
          h('th', { class: 'c-um' }, 'Um'),
          soldi ? h('th', { class: 'n c-prezzo' }, 'Unitario €') : null,
          soldi ? h('th', { class: 'n c-sconto' }, 'Sconto %') : null,
          soldi ? h('th', { class: 'n c-ie' }, 'Tot. IE €') : null,
          soldi ? h('th', { class: 'c-iva' }, 'IVA') : null,
          soldi ? h('th', { class: 'n ic c-ic' }, 'Tot. IC €') : null,
          conAttivita ? h('th', { class: 'att' }, 'Attività') : null));
      }

      function ridisegna() {
        righe = RR.conRighePronte(righe, base);
        righe.forEach(applicaImposto);
        aggiungi(svuota(zonaTab), [h('table', { class: 'righe' + (soldi ? ' con-soldi' : '') }, intestazione(), h('tbody', null, righe.map(rigaTabella)))]);
        aggiornaTotali();
      }

      // I servizi attivi, per riconoscere il codice scritto in una riga.
      let servizi = [];
      if (W.Servizi && W.Servizi.attivi) Promise.resolve(W.Servizi.attivi()).then(l => { servizi = l || []; }).catch(() => { /* senza listino il codice resta scritto */ });

      function sbagliato(i, c) { return sbagliate.some(e => e.indice === i && e.campo === c); }

      function input(r, i, campoR, attr, alCambio) {
        const x = h('input', Object.assign({ type: 'text', value: testo(r[campoR]), 'data-campo': campoR, class: sbagliato(i, campoR) ? 'sbagliato' : null }, attr || {}));
        x.addEventListener('input', () => { alCambio(x.value); x.classList.remove('sbagliato'); });
        return x;
      }

      function rigaTabella(r, i) {
        const fisso = impostoDi(r) !== null;
        const tr = h('tr', { 'data-riga': String(i) });
        const ie = h('td', { class: 'calc', 'data-calc': 'ie' });
        const ic = h('td', { class: 'calc', 'data-calc': 'ic' });
        const aggiornaCalc = () => {
          const conta = RR.conta(r);
          ie.textContent = conta ? dueDecimali(RR.importoRiga(pulita(r))) : '';
          ic.textContent = conta ? dueDecimali(RR.conIvaRiga(pulita(r))) : '';
        };
        const numero = (campoR, aria, extra) => input(r, i, campoR, Object.assign({ inputmode: 'decimal', class: 'n' + (sbagliato(i, campoR) ? ' sbagliato' : ''), 'aria-label': aria + ', riga ' + (i + 1) }, extra || {}), t => {
          const v = leggi(t);
          r[campoR] = campoR === 'sconto' && v === null ? 0 : v;
          if (campoR === 'prezzo') r.prezzoAuto = false;
          toccata(r, campoR);
          aggiornaCalc();
          aggiornaTotali();
          cambiato();
        });
        const qta = numero('quantita', 'Quantità');
        const prezzo = soldi ? numero('prezzo', 'Unitario', fisso ? { readonly: true, class: 'n fermo', title: 'Il prezzo fisso del cliente' } : {}) : null;
        const sconto = soldi ? numero('sconto', 'Sconto') : null;
        if (prezzo && prezzoTesto(r.prezzo) !== null) prezzo.value = prezzoTesto(r.prezzo);
        [qta, prezzo, sconto].filter(Boolean).forEach(x => x.addEventListener('change', () => {
          const v = leggi(x.value);
          if (v !== null && !isNaN(v)) x.value = x === prezzo && prezzoTesto(v) !== null ? prezzoTesto(v) : num(v);
        }));
        const codice = input(r, i, 'codice', { class: 'cod-riga', 'aria-label': 'Codice, riga ' + (i + 1) }, t => { r.codice = t; toccata(r, 'codice'); cambiato(); });
        // Il codice di un servizio scritto nella riga la riempie (nome, unità, prezzo, IVA); la quantità resta.
        const dalCodice = () => {
          const sv = RR.servizioDalCodice(servizi, codice.value);
          if (!sv || (righe[i] === r && String(sv.id) === String(r.idServizio))) return;
          usaServizio(i, sv);
        };
        codice.addEventListener('change', dalCodice);
        codice.addEventListener('keydown', e => { if (e.key === 'Enter') { e.preventDefault(); dalCodice(); } });
        const nome = input(r, i, 'nome', { class: 'nome' + (sbagliato(i, 'nome') ? ' sbagliato' : ''), 'aria-label': 'Prodotto o servizio, riga ' + (i + 1) }, t => {
          const prima = RR.genereRiga(r);
          r.nome = t;
          toccata(r, 'nome');
          // Il nome dice il genere ("Ore di viaggio"): con un prezzo fisso del cliente la riga si rifà.
          if (RR.genereRiga(r) !== prima && o.imposto) { applicaImposto(r); aggiornaPrezzo(); aggiornaCalc(); aggiornaTotali(); }
          cambiato();
        });
        function aggiornaPrezzo() {
          if (!prezzo) return;
          const f = impostoDi(r) !== null;
          prezzo.readOnly = f;
          prezzo.classList.toggle('fermo', f);
          prezzo.title = f ? 'Il prezzo fisso del cliente' : '';
          if (f) prezzo.value = prezzoTesto(r.prezzo) !== null ? prezzoTesto(r.prezzo) : num(r.prezzo);
        }
        const unitaVoci = RR.UNITA.concat(r.unita && RR.UNITA.indexOf(r.unita) < 0 ? [r.unita] : []);
        const unita = h('select', { class: 'um', 'aria-label': 'Unità, riga ' + (i + 1), 'data-campo': 'unita', onchange: e => {
          r.unita = e.target.value; toccata(r, 'unita'); applicaImposto(r); aggiornaPrezzo(); aggiornaCalc(); aggiornaTotali(); cambiato();
        } }, unitaVoci.map(u => h('option', { value: u, selected: u === r.unita }, u)));
        const aliquote = RR.ALIQUOTE.concat(RR.ALIQUOTE.indexOf(Number(r.aliquota)) < 0 && r.aliquota !== null && r.aliquota !== undefined && !isNaN(r.aliquota) ? [Number(r.aliquota)] : []);
        const aliquota = soldi ? h('select', { class: 'iva', 'aria-label': 'Aliquota IVA, riga ' + (i + 1), 'data-campo': 'aliquota', onchange: e => {
          r.aliquota = Number(e.target.value); toccata(r, 'aliquota'); aggiornaCalc(); aggiornaTotali(); cambiato();
        } }, aliquote.map(a => h('option', { value: a, selected: Number(r.aliquota) === a }, a + ' %'))) : null;
        const att = conAttivita ? h('select', { class: 'att', 'aria-label': 'Attività, riga ' + (i + 1), 'data-campo': 'attivita', title: (attivita.find(a => a.codice === r.attivita) || {}).descrizione || '',
          onchange: e => { r.attivita = e.target.value; toccata(r, 'attivita'); cambiato(); } },
        attivita.concat(r.attivita && !attivita.some(a => a.codice === r.attivita) ? [{ codice: r.attivita, descrizione: '' }] : [])
          .map(a => h('option', { value: a.codice, selected: a.codice === r.attivita, title: a.descrizione }, a.codice))) : null;
        // La maniglia: si trascina col mouse, o con le frecce su e giù dalla tastiera.
        const maniglia = h('button', { type: 'button', class: 'maniglia', 'aria-label': 'Sposta la riga ' + (i + 1) + ' (frecce su e giù)', title: 'Trascina per spostare',
          onmousedown: () => { tr.draggable = true; },
          onkeydown: e => {
            if (e.key !== 'ArrowUp' && e.key !== 'ArrowDown') return;
            e.preventDefault();
            const a = e.key === 'ArrowUp' ? i - 1 : i + 1;
            if (a < 0 || a >= righe.length) return;
            righe = RR.sposta(righe, i, a);
            ridisegna();
            cambiato();
            const m = zonaTab.querySelector('tr[data-riga="' + a + '"] .maniglia');
            if (m) m.focus();
          } }, icona('trascina', 18, 2));
        tr.addEventListener('mouseup', () => { tr.draggable = false; });
        tr.addEventListener('dragstart', e => { trascinata = i; tr.classList.add('trascinata'); try { e.dataTransfer.effectAllowed = 'move'; e.dataTransfer.setData('text/plain', String(i)); } catch (x) { /* niente */ } });
        tr.addEventListener('dragend', () => { tr.draggable = false; tr.classList.remove('trascinata'); zonaTab.querySelectorAll('tr.sopra').forEach(x => x.classList.remove('sopra')); trascinata = -1; });
        tr.addEventListener('dragover', e => { if (trascinata < 0) return; e.preventDefault(); tr.classList.add('sopra'); });
        tr.addEventListener('dragleave', () => tr.classList.remove('sopra'));
        tr.addEventListener('drop', e => {
          e.preventDefault();
          if (trascinata < 0 || trascinata === i) return;
          righe = RR.sposta(righe, trascinata, i);
          trascinata = -1;
          ridisegna();
          cambiato();
        });
        aggiornaCalc();
        aggiungi(tr, [
          h('td', { class: 'azioni' }, h('span', { class: 'azioni-riga' },
            h('button', { type: 'button', class: 'icona-riga', 'aria-label': 'Togli la riga ' + (i + 1), title: 'Togli la riga', 'data-azione': 'togli-riga', onclick: () => togli(i) }, icona('cestino', 17, 2.2)),
            maniglia)),
          h('td', { class: 'td-codice' }, codice),
          h('td', { class: 'td-nome' }, h('span', { class: 'nome-riga' }, nome,
            h('button', { type: 'button', class: 'icona-riga', 'aria-label': 'Scegli il servizio della riga ' + (i + 1), title: 'Scegli il servizio', 'data-azione': 'lente', onclick: () => scegliServizio(i) }, icona('cerca', 17, 2.4)),
            h('button', { type: 'button', class: 'icona-riga', 'aria-label': 'Apri la riga ' + (i + 1), title: 'Apri la riga', 'data-azione': 'apri-riga', onclick: () => apriRiga(i) }, icona('matita', 17, 2.2)))),
          h('td', { class: 'td-n' }, qta),
          h('td', { class: 'td-um' }, unita),
          soldi ? h('td', { class: 'td-n' }, prezzo) : null,
          soldi ? h('td', { class: 'td-sconto' }, sconto) : null,
          soldi ? ie : null,
          soldi ? h('td', { class: 'td-iva' }, aliquota) : null,
          soldi ? ic : null,
          conAttivita ? h('td', { class: 'td-att' }, att) : null]);
        return tr;
      }

      /** La riga coi numeri sbagliati a zero (per i conti mentre si scrive). */
      function pulita(r) {
        const z = v => (typeof v === 'number' && isNaN(v) ? 0 : v);
        return Object.assign({}, r, { quantita: z(r.quantita), prezzo: z(r.prezzo), sconto: z(r.sconto) });
      }

      function aggiornaTotali() {
        if (!soldi) return;
        const k = RR.conti(righe);
        totIE.textContent = euro(k.totaleRighe);
        totIC.textContent = euro(k.totaleConIva);
      }

      // ------------------------------------------------------------- le azioni

      function nuovaRiga() {
        righe.push(RR.rigaVuota(righe, base));
        ridisegna();
        cambiato();
        const t = zonaTab.querySelector('tr[data-riga="' + (righe.length - 1) + '"] input.nome');
        if (t) t.focus();
      }

      function togli(i) {
        const via = righe.splice(i, 1)[0];
        ridisegna();
        cambiato();
        avviso('Riga tolta' + (via.nome ? ': ' + via.nome : ''), false, null, { testo: 'Annulla', fn: () => { righe.splice(i, 0, via); ridisegna(); cambiato(); } });
      }

      /** Un servizio scelto diventa la riga: codice, nome, unità, prezzo, IVA; quantità, sconto e attività restano. */
      function daServizio(s, r) {
        const n = RR.daServizio(s, r);
        n.prezzoAuto = false;
        applicaImposto(n);
        return n;
      }

      /** Il servizio scelto (lente, codice, "Nuovo") entra nella riga i; il cursore va alla quantità. */
      function usaServizio(i, s) {
        if (!righe[i]) return;
        righe[i] = daServizio(s, righe[i]);
        toccata(righe[i], 'servizio');
        ridisegna();
        cambiato();
        const q = zonaTab.querySelector('tr[data-riga="' + i + '"] input[data-campo="quantita"]');
        if (q) q.focus();
      }

      async function scegliServizio(i) {
        const r = righe[i];
        const s = await finestraArticolo('Scegli il servizio della riga', v => { const j = righe.indexOf(r); usaServizio(j >= 0 ? j : i, v); });
        if (!s) return;
        const j = righe.indexOf(r);
        usaServizio(j >= 0 ? j : i, s);
      }

      /** La riga intera in una finestra (la matita): gli stessi campi, uno sotto l'altro. */
      function apriRiga(i) {
        const r = righe[i];
        let chiudi;
        const piede = h('span', { class: 'conto-riga' });
        const titolo = () => [r.codice, r.nome].filter(Boolean).join(' · ') || 'Riga ' + (i + 1);
        const aggiornaPiede = () => {
          piede.textContent = soldi ? 'Tot. IE ' + euro(RR.importoRiga(pulita(r))) + ' · Tot. IC ' + euro(RR.conIvaRiga(pulita(r))) : RR.inBreve(pulita(r), euro, numeroBreve, false);
        };
        const sc = (campoR, t) => {
          const v = leggi(t);
          r[campoR] = campoR === 'sconto' && v === null ? 0 : v;
          if (campoR === 'prezzo') r.prezzoAuto = false;
          toccata(r, campoR);
          aggiornaPiede();
        };
        const campoTesto = (campoR, numerico) => {
          const x = h('input', { type: 'text', value: testo(r[campoR]), inputmode: numerico ? 'decimal' : null, 'data-campo': campoR });
          x.addEventListener('input', () => { if (numerico) sc(campoR, x.value); else { r[campoR] = x.value; toccata(r, campoR); aggiornaPiede(); } });
          return x;
        };
        const fisso = () => impostoDi(r) !== null;
        const prezzo = soldi ? campoTesto('prezzo', true) : null;
        if (prezzo && prezzoTesto(r.prezzo) !== null) prezzo.value = prezzoTesto(r.prezzo);
        const allinea = () => { applicaImposto(r); if (prezzo) { prezzo.readOnly = fisso(); prezzo.classList.toggle('fermo', fisso()); if (fisso()) prezzo.value = prezzoTesto(r.prezzo) !== null ? prezzoTesto(r.prezzo) : num(r.prezzo); } aggiornaPiede(); };
        const unita = h('select', { class: 'scelta', onchange: e => { r.unita = e.target.value; toccata(r, 'unita'); allinea(); } },
          RR.UNITA.concat(r.unita && RR.UNITA.indexOf(r.unita) < 0 ? [r.unita] : []).map(u => h('option', { value: u, selected: u === r.unita }, u)));
        const aliquota = soldi ? h('select', { class: 'scelta', onchange: e => { r.aliquota = Number(e.target.value); toccata(r, 'aliquota'); aggiornaPiede(); } },
          RR.ALIQUOTE.concat(RR.ALIQUOTE.indexOf(Number(r.aliquota)) < 0 ? [Number(r.aliquota)] : []).map(a => h('option', { value: a, selected: Number(r.aliquota) === a }, a + ' %'))) : null;
        const att = attivita.length ? h('select', { class: 'scelta', onchange: e => { r.attivita = e.target.value; toccata(r, 'attivita'); } },
          [h('option', { value: '', selected: !r.attivita }, 'Nessuna')].concat(attivita.map(a => h('option', { value: a.codice, selected: a.codice === r.attivita }, a.codice + (a.descrizione ? ' · ' + a.descrizione : ''))))) : null;
        const nome = campoTesto('nome');
        nome.addEventListener('input', allinea);
        allinea();
        const corpo = h('div', { class: 'due-colonne campi-riga' },
          campo('Codice', campoTesto('codice')), campo('Prodotto o servizio', nome),
          campo('Quantità', campoTesto('quantita', true)), campo('Unità', unita),
          soldi ? campo('Unitario €', prezzo) : null, soldi ? campo('Sconto %', campoTesto('sconto', true)) : null,
          soldi ? campo('Aliquota IVA', aliquota) : null, att ? campo('Attività', att) : null);
        aggiornaPiede();
        chiudi = finestra({
          titolo: titolo(), corpo, larghezza: 'media', fuoco: false,
          allaChiusura: () => { ridisegna(); cambiato(); },
          pulsanti: [piede, 'spazio', h('button', { type: 'button', class: 'btn giallo grande', 'data-azione': 'fatto-riga', onclick: () => chiudi() }, 'Fatto')],
        });
      }

      // ------------------------------------------------------------- la finestra Prodotti e servizi

      /**
       * La scelta da Prodotti e servizi: la ricerca, un clic sceglie, "Nuovo" ne crea uno (che poi va a nuovo(servizio)).
       * Torna il servizio o null.
       */
      async function finestraArticolo(titolo, nuovo) {
        const tutti = RS.perIndennita(await W.Servizi.attivi());
        return new Promise(risolvi => {
          let detto = false;
          const rispondi = v => { if (!detto) { detto = true; risolvi(v); } };
          let chiudi;
          const cercaIn = h('input', { type: 'search', placeholder: 'Cerca codice o nome', 'aria-label': 'Cerca in Prodotti e servizi' });
          const lista = h('div', { class: 'scelta-articolo', role: 'listbox', 'aria-label': 'Prodotti e servizi' });
          const disegna = () => {
            const voci = RS.filtraServizi(tutti, { testo: cercaIn.value });
            aggiungi(svuota(lista), voci.length ? voci.map(s => h('button', { type: 'button', role: 'option', 'data-servizio': String(s.id), onclick: () => { rispondi(s); chiudi(); } },
              h('span', { class: 'nome-art' }, s.codice ? h('b', null, s.codice) : null, s.codice ? ' · ' : null, s.nome),
              h('small', null, [soldi ? (s.prezzo === null || s.prezzo === undefined ? 'senza prezzo' : euro(s.prezzo)) : '', RS.unitaDi(s)].filter(Boolean).join(' / ')))) :
              [h('p', { class: 'vuoto sinistra' }, tutti.length ? 'Niente con questo nome.' : 'Ancora nessun prodotto o servizio.')]);
          };
          cercaIn.addEventListener('input', disegna);
          cercaIn.addEventListener('keydown', e => { if (e.key === 'Enter') { e.preventDefault(); const p = lista.querySelector('button'); if (p) p.click(); } });
          disegna();
          const pulsanteNuovo = W.puo('preventivi', 2) ? h('button', { type: 'button', class: 'btn grande', 'data-azione': 'nuovo-servizio', onclick: () => {
            const dati = cercaIn.value.trim() ? { nome: cercaIn.value.trim() } : null;
            rispondi(null);
            chiudi();
            W.Servizi.modulo(null, { dati, dopo: v => { if (!v) return; servizi = servizi.concat([v]); avviso('Aggiunto: scegli la quantità'); if (nuovo) nuovo(v); } });
          } }, icona('piu', 18, 2.6), 'Nuovo') : null;
          chiudi = finestra({
            titolo: titolo || 'Prodotti e servizi', larghezza: 'finestra-articolo', fuoco: false,
            corpo: [h('label', { class: 'cerca' }, icona('cerca', 18), cercaIn), lista],
            allaChiusura: () => rispondi(null),
            pulsanti: [pulsanteNuovo, 'spazio', h('button', { type: 'button', class: 'btn giallo grande', onclick: () => chiudi() }, 'Chiudi')].filter(Boolean),
          });
          setTimeout(() => cercaIn.focus(), 40);
        });
      }

      if (o.sotto) aggiungi(zonaSotto, [o.sotto]);
      ridisegna();

      return {
        el,
        righe: () => righe,
        imposta(nuove) { righe = (nuove || []).map(x => Object.assign({}, x)); sbagliate = []; ridisegna(); },
        ridisegna,
        /** Il prezzo fisso del cliente è cambiato (cliente o commessa nuovi): si rimette in ogni riga. */
        applicaImposti() { ridisegna(); },
        /** La quantità di una riga (i km proposti), senza ridisegnare la tabella se la riga c'è già. */
        quantita(r, q) {
          r.quantita = q;
          ridisegna();
        },
        /** Una riga da Wisper (i km): al posto della prima riga vuota, se c'è. */
        aggiungi(r) { const v = righe.findIndex(RR.eVuota); if (v >= 0) righe[v] = Object.assign({}, r, { id: righe[v].id }); else righe.push(r); ridisegna(); return righe[v >= 0 ? v : righe.length - 1]; },
        mostraErrori(lista) {
          sbagliate = lista || [];
          ridisegna();
          const primo = zonaTab.querySelector('.sbagliato');
          if (primo) primo.focus();
        },
        errori: () => RR.errori(righe, soldi),
      };
    }

    return { crea };
  };
})(window);
