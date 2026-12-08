/*
 * Wisper Ufficio: la fatturazione dietro alle pagine di Invoice (docs/gestionale/fase4.md §13; dall'08/12/2026
 * docs/gestionale/vendite.md).
 *
 * L'08/12/2026 Andrea: "rimuovere completamente la pagina Fatture, e rimuovere tutti i collegamenti ad essa collegati".
 * Il percorso adesso: dal rapportino l'Avviso di parcella (o da Parcelle pro-forma "Nuova parcella pro-forma") fa una
 * parcella pro-forma per cliente; la sua schermata è l'editor della bozza (#invoice/proforma/<id>) con Invia e Fattura;
 * Fattura (era "Passa al programma") dà il prospetto e l'XML per FlexTax e la mette in Vendite da incassare; l'XML
 * emesso torna con Importa XML. Preventivi, pro-forma e fatture si guardano in un'anteprima a pop-up (come FlexTax).
 * Qui restano: l'editor della bozza, la finestra di Fattura, l'invio della pro-forma, le anteprime, la finestra della
 * nuova pro-forma, Importa XML, le ricevute, il Da fatturare dentro la commessa.
 *
 * I conti li fa il server: qui si mostrano i suoi numeri. Le regole di regole-fatture.js servono solo all'anteprima
 * mentre si cambia una bozza; salvando tornano quelli del server.
 */
(function (radice) {
  'use strict';

  radice.WisperFatture = function (W) {
    const { S, C, D, B, Rete, Api } = W;
    const RF = radice.WisperRegoleFatture;
    const { h, aggiungi, svuota, icona, tondo, pillola, avviso, lavora, finestra, conferma, apriMenu, campo, selezione, segmenti, cerca, riga, quadrato, segnaposto, iniziali } = B;
    const puo = W.puo;
    const scrive = () => puo('fatturazione', 2) && W.soldi();
    const scriveBanche = () => puo('banche', 2) && W.soldi();
    const imp = () => S.ana.impostazioni || {};
    const confermate = () => { const r = imp().REGOLE_FISCALI_CONFERMATE; return !!(r && typeof r === 'object' && r.data); };
    const oggi = () => C.oggiIso();
    const euro = n => C.euro(n);
    const meno = n => '− ' + C.euro(Math.abs(C.num(n)));
    const giornoBreve = iso => (iso ? W.dataBreve(iso) : '');

    const M = { df: null, dfChiave: '', scelte: new Map(), cliente: null, aperti: new Set(), conti: null, ricevute: null };

    function daRileggere() { M.df = null; M.ricevute = null; }

    function conDati(contenitore, prepara, disegna) {
      const zona = h('div', { class: 'sezione' }, segnaposto(4, 64));
      aggiungi(contenitore, [zona]);
      prepara().then(() => { zona.remove(); disegna(); }).catch(e => {
        if (e && e.accesso === false) return;
        aggiungi(svuota(zona), [h('div', { class: e && e.rete ? 'banda calma' : 'banda' }, icona('avviso', 20), h('span', { class: 'spazio' }, (e && e.message) || String(e)),
          h('button', { type: 'button', class: 'btn piccolo', onclick: () => { daRileggere(); W.disegnaPagina(); } }, 'Riprova'))]);
      });
    }

    async function leggiConti() {
      if (M.conti || !puo('banche')) return M.conti || { conti: [] };
      try { M.conti = await Rete.get('/server/conti'); } catch (e) { M.conti = { conti: [] }; }
      return M.conti;
    }

    // ===================================================================== pezzi comuni

    /** La fascia gialla tenue finché le regole non sono confermate (fase4.md §3.4). */
    function fasciaRegole() {
      if (confermate()) return null;
      return h('div', { class: 'fascia-regole', role: 'note' }, icona('avviso', 20), h('span', { class: 'spazio' }, 'Regole delle fatture da confermare col commercialista'),
        puo('amministrazione') ? h('button', { type: 'button', class: 'btn piccolo', onclick: () => W.vai('#amministrazione/fiscale') }, 'Apri') : null);
    }

    const pillStato = parola => pillola(parola, RF.coloreStato(parola));

    /** La pillola Non collegato (fase4.md §2.10): si vede che non c'è, nessun pulsante. */
    const nonCollegato = () => h('span', { class: 'pill non-collegato' }, icona('scollegato', 14, 2.2), 'Non collegato');

    /** Le righe dei conti (§13): Da confermare in giallo scuro accanto a contributo, ritenuta e bollo. */
    function schedaConti(k, f, opzioni) {
      const o = opzioni || {};
      const c = W.cliente(f.idCliente);
      const righe = RF.righeConti(k, f, { confermate: o.confermate !== undefined ? o.confermate : (f.regoleConfermate !== undefined && f.stato !== 'bozza' ? !!f.regoleConfermate : confermate()), privato: c ? !c.partitaIva : false });
      return h('div', { class: 'conti-fattura' + (o.anteprima ? ' anteprima' : '') },
        o.titolo ? h('span', { class: 'etichetta' }, o.titolo) : null,
        righe.map(r => {
          if (r.netto) return h('div', { class: 'rc-netto' }, h('span', null, r.etichetta), h('b', null, euro(r.valore)));
          if (r.totale) return h('div', { class: 'rc-totale' }, h('span', null, r.etichetta), h('b', null, euro(r.valore)));
          return h('div', { class: 'rc' }, h('span', null, r.etichetta, r.daConfermare ? h('span', { class: 'pill piccola p-giallo da-confermare' }, 'Da confermare') : null),
            h('span', null, r.valore === null ? '' : (r.valore < 0 ? meno(r.valore) : euro(r.valore))));
        }));
    }

    const QUANDO = { firma: 'Alla firma', avanzamento: 'Ad avanzamento', fine: 'A fine lavori' };
    const quandoDi = v => v.tipo === 'scadenza' ? (v.quando === 'data' ? (v.data ? 'Il ' + C.data(v.data) : 'A una data') : QUANDO[v.quando] || '') : '';

    // ===================================================================== gli indirizzi di prima

    /**
     * 08/12/2026 (vendite.md §5): #fatturazione non è più una pagina. Un indirizzo di prima (un collegamento salvato, la
     * Dashboard di un server vecchio) porta dove sono adesso le cose: Da fatturare nei Rapportini, le bozze fra le
     * Parcelle pro-forma, le fatture in Vendite, le ricevute in Acquisti.
     */
    function vista(pagina, a1, a2, filtro) {
      const f = filtro || {};
      if (a1 === 'bozza' && a2) { location.replace('#invoice/proforma/' + encodeURIComponent(a2)); return; }
      if (a1 === 'ricevute') { W.vaiA(f.apri ? { pagina: 'ricevuta', id: f.apri } : { pagina: 'ricevute' }); return; }
      if (a1 === 'fatture' || a1 === 'scadenze' || a1 === 'riepilogo') { W.vaiA(f.apri ? { pagina: 'fattura', id: f.apri } : { pagina: 'fatture' }); return; }
      W.vaiA({ pagina: 'fatturazione', filtro: f.mese ? { mese: f.mese } : null });
    }

    // ===================================================================== DA FATTURARE

    /**
     * opz (1.10.1): ancheACorpo = anche i lavori delle commesse a corpo (la finestra Nuova parcella pro-forma e l'Avviso di
     * parcella, dove si scelgono); perche = gli id dei lavori di cui il server dice perché non si possono fatturare.
     */
    async function leggiDaFatturare(filtro, opz) {
      const p = [];
      if (filtro && filtro.idCommessa) p.push('idCommessa=' + encodeURIComponent(filtro.idCommessa));
      if (opz && opz.ancheACorpo) p.push('ancheACorpo=si');
      if (opz && opz.perche && opz.perche.length) p.push('perche=' + encodeURIComponent(opz.perche.join(',')));
      const q = p.length ? '?' + p.join('&') : '';
      await Rete.get('/server/daFatturare' + q).then(r => { M.df = r; M.dfChiave = q; });
    }

    /** Le voci del server dietro una chiave scelta ("rapportino:RAP/2026/0007", "spesa:6"...). */
    function tutteLeVoci() {
      const m = new Map();
      ((M.df && M.df.gruppi) || []).forEach(g => (g.voci || []).forEach(v => m.set(v.tipo + ':' + v.id, Object.assign({ idCliente: g.idCliente }, v))));
      ((M.df && M.df.piuAvanti) || []).forEach(v => m.set(v.tipo + ':' + v.id, v));
      return m;
    }

    /**
     * Il corpo di Da fatturare dentro la pagina di una commessa (dall'08/12/2026 è l'unico posto: la pagina Da fatturare è
     * diventata la finestra "Nuova parcella pro-forma"). Il giallo della pagina è già "Modifica": il pulsante ha il bordo.
     */
    function corpoDaFatturare(contenitore, zonaBottone, opzioni) {
      const o = opzioni || {};
      const df = M.df || { gruppi: [], piuAvanti: [], inBozza: [], daFirmare: [] };
      const zona = h('div', { class: 'sezione' });
      aggiungi(contenitore, [zona]);
      // Le scelte di prima che nel frattempo non sono più da fatturare (fatturate da un'altra parte) si tolgono.
      const presenti = tutteLeVoci();
      Array.from(M.scelte.keys()).forEach(k => { if (!presenti.has(k)) M.scelte.delete(k); });
      if (!M.scelte.size) M.cliente = null;
      // Dalla Dashboard ("Da fatturare dei mesi scorsi"): i rapportini di quel mese si vedono aperti.
      if (o.filtro && o.filtro.mese) (df.gruppi || []).forEach(g => M.aperti.add('mese:' + g.idCliente + ':' + o.filtro.mese));

      const ridisegna = () => { svuota(zona); svuota(zonaBottone); disegnaTutto(); };
      const scegli = (chiave, voce, idCliente, si) => {
        if (si && M.cliente && M.cliente !== idCliente && M.scelte.size) {
          M.scelte.clear();
          avviso('Una fattura è per un cliente solo: ho tolto le altre');
        }
        if (si) { M.scelte.set(chiave, { tipo: voce.tipo, id: voce.id }); M.cliente = idCliente; } else M.scelte.delete(chiave);
        if (!M.scelte.size) M.cliente = null;
        ridisegna();
      };

      function bottonePrepara() {
        const voci = Array.from(M.scelte.values());
        const righe = M.cliente ? RF.righeVista((df.gruppi || []).find(g => g.idCliente === M.cliente) || { voci: [] }) : [];
        let totale = RF.sommaScelte(righe, new Set(M.scelte.keys())).totale;
        // Le voci scelte da Più avanti non sono nelle schede.
        (df.piuAvanti || []).forEach(v => { if (M.scelte.has(v.tipo + ':' + v.id)) totale = Math.round((totale + C.num(v.importo)) * 100) / 100; });
        const testo = 'Prepara la parcella pro-forma (' + voci.length + ')' + (voci.length ? ' · ' + euro(totale) : '');
        return h('button', { type: 'button', class: 'btn' + (o.incorporata ? '' : ' giallo'), disabled: !voci.length, 'data-visita': 'prepara-bozza', onclick: preparaBozza }, testo);
      }

      async function preparaBozza() {
        const voci = Array.from(M.scelte.values());
        if (!voci.length || !M.cliente) { avviso('Scegli almeno una cosa da fatturare', true); return; }
        // 14/11/2026: niente piu' scelta fra una riga per rapportino e una per il mese: la bozza nasce con un servizio per riga.
        const corpo = { idCliente: M.cliente, voci };
        const ris = await lavora('Preparo la parcella pro-forma', () => Rete.post('/server/preparaFattura', corpo));
        if (!ris || !ris.fattura) return;
        M.scelte.clear();
        M.cliente = null;
        daRileggere();
        W.caricaDashboard();
        avviso('Parcella pro-forma ' + ris.fattura.riferimento + ' pronta: controlla i conti');
        W.vai('#invoice/proforma/' + ris.fattura.id);
      }

      function disegnaTutto() {
        if (scrive()) aggiungi(zonaBottone, [bottonePrepara()]);
        const gruppi = df.gruppi || [];
        if (!gruppi.length) aggiungi(zona, [h('div', { class: 'calmo' }, icona('spunta', 20, 2.8), o.incorporata ? 'Niente da fatturare per questa commessa.' : 'Niente da fatturare.')]);
        gruppi.forEach((g, i) => aggiungi(zona, [schedaCliente(g, i === 0)]));

      }

      function schedaCliente(g, prima) {
        const righe = RF.righeVista(g);
        const sogg = W.cliente(g.idCliente);
        const privato = sogg ? !sogg.partitaIva : false;
        const chiavi = [];
        righe.forEach(r => { if (r.tipo === 'mese') r.rapportini.forEach(x => chiavi.push(['rapportino:' + x.voce.id, x.voce])); else chiavi.push([r.chiave, r.voce]); });
        const tutte = chiavi.length && chiavi.every(([k]) => M.scelte.has(k));
        const altro = scrive() ? h('button', { type: 'button', class: 'tondo piccolo', 'aria-label': 'Altre azioni', title: 'Altre azioni' }, icona('altro', 18)) : null;
        if (altro) altro.addEventListener('click', () => apriMenu(altro, [
          { testo: 'Le scelte sono già fatturate fuori da Wisper', fn: () => fatturateFuori(g) },
        ]));
        const colonne = '28px minmax(0, 2.4fr) 92px 64px 128px 132px';
        const tab = h('div', { class: 'tab tab-df' }, h('div', { class: 'r testa', style: { gridTemplateColumns: colonne } },
          h('span'), h('span', null, 'Cosa'), h('span', null, 'Commessa'), h('span', null, 'Data'), h('span', null, 'Quando'), h('span', { class: 'n' }, 'Importo')));
        righe.forEach(r => aggiungi(tab, rigaVoce(g, r, colonne)));
        return h('div', { class: 'scheda scheda-cliente-df' + (M.cliente === g.idCliente ? ' scelta' : '') },
          h('div', { class: 'testa-cliente-df' }, iniziali(g.cliente),
            h('div', { class: 'chi' }, h('b', null, g.cliente),
              h('span', { class: 'secondario' }, (chiavi.length === 1 ? '1 cosa pronta' : chiavi.length + ' cose pronte') + ' · ' + RF.testoRitenuta(g.sostituto, privato)),
              (g.mancano || []).length ? h('span', { class: 'manca-df' }, 'Per passarla al programma manca: ' + g.mancano.map(x => x.testo.charAt(0).toLowerCase() + x.testo.slice(1)).join('; ')) : null),
            h('span', { class: 'quanto-grande' }, euro(g.totale)), altro),
          h('div', { class: 'comandi-df' },
            scrive() ? h('button', { type: 'button', class: 'btn collegamento', 'data-visita': prima ? 'scegli-tutto' : null, onclick: () => {
              W.Visita.azione('scegli-tutto');
              if (tutte) chiavi.forEach(([k]) => M.scelte.delete(k));
              else {
                if (M.cliente && M.cliente !== g.idCliente && M.scelte.size) { M.scelte.clear(); avviso('Una fattura è per un cliente solo: ho tolto le altre'); }
                chiavi.forEach(([k, v]) => M.scelte.set(k, { tipo: v.tipo, id: v.id }));
                M.cliente = g.idCliente;
              }
              if (!M.scelte.size) M.cliente = null;
              ridisegna();
            } }, tutte ? 'Togli la scelta' : 'Scegli tutto') : h('span')),
          tab);
      }

      function casella(chiave, voce, idCliente, stato) {
        const c = h('input', { type: 'checkbox', class: 'casella-df', 'aria-label': 'Scegli ' + (voce.titolo || voce.id), checked: stato === true, disabled: !scrive(),
          onclick: e => { e.stopPropagation(); scegli(chiave, voce, idCliente, e.target.checked); } });
        if (stato === 'in parte') c.indeterminate = true;
        return c;
      }

      function rigaVoce(g, r, colonne) {
        if (r.tipo === 'mese') return rigaMese(g, r, colonne);
        const v = r.voce;
        const tipo = { scadenza: quandoDi(v) || 'Scadenza di pagamento', spesa: v.anticipazione ? 'Spesa anticipata' : 'Spesa', ore: 'Ore registrate', rapportino: 'Rapportino', ticket: 'Intervento ' + v.id }[v.tipo];
        // Fase 5: il ticket chiuso "una riga per l'intervento" è una voce sola; le sue spese anticipate vanno con lui (righe a parte, senza IVA).
        const anticipate = r.tipo === 'ticket' && (r.spese || []).length ? ' · anticipate ' + (r.spese || []).map(s => euro(s.importo)).join(', ') : '';
        return [h('div', { class: 'r' + (M.scelte.has(r.chiave) ? ' scelta' : ''), style: { gridTemplateColumns: colonne } },
          h('span', null, casella(r.chiave, v, g.idCliente, M.scelte.has(r.chiave))),
          r.tipo === 'ticket' && v.idTicket && W.puo('ticket')
            ? h('button', { type: 'button', class: 'doppia apri-rap', onclick: () => W.vai('#ticket/tk/' + v.idTicket) }, h('span', null, v.titolo), h('span', null, tipo + (v.dettaglio ? ' · ' + v.dettaglio : '') + anticipate))
            : h('span', { class: 'doppia' }, h('span', null, v.titolo), h('span', null, tipo + (v.dettaglio ? ' · ' + v.dettaglio : '') + anticipate)),
          h('span', { class: 't2' }, v.idCommessa || ''),
          h('span', { class: 't2' }, giornoBreve(v.data)),
          h('span', { class: 't2' }, v.tipo === 'scadenza' ? quandoDi(v) : (v.pronta === false ? 'più avanti' : 'pronta')),
          h('span', { class: 'n importo-df' }, h('b', null, euro(r.tipo === 'ticket' ? r.importo : v.importo)), v.anticipazione ? pillola('Senza IVA', 'grigio') : null, v.senzaPrezzo ? pillola('Senza prezzo', 'giallo') : null, v.aCorpo ? pillola('A corpo', 'grigio') : null))];
      }

      function rigaMese(g, r, colonne) {
        const scelti = r.rapportini.filter(x => M.scelte.has('rapportino:' + x.voce.id)).length;
        const stato = scelti === 0 ? false : scelti === r.rapportini.length ? true : 'in parte';
        const aperto = M.aperti.has(r.chiave);
        const riepilogo = (df.riepiloghi || []).find(x => x.idCliente === g.idCliente && x.mese === r.mese);
        const casellaMese = h('input', { type: 'checkbox', class: 'casella-df', 'aria-label': 'Scegli ' + r.titolo, checked: stato === true, disabled: !scrive(),
          onclick: e => {
            e.stopPropagation();
            const si = e.target.checked;
            if (si && M.cliente && M.cliente !== g.idCliente && M.scelte.size) { M.scelte.clear(); avviso('Una fattura è per un cliente solo: ho tolto le altre'); }
            r.rapportini.forEach(x => { const k = 'rapportino:' + x.voce.id; if (si) M.scelte.set(k, { tipo: 'rapportino', id: x.voce.id }); else M.scelte.delete(k); });
            if (si) M.cliente = g.idCliente;
            if (!M.scelte.size) M.cliente = null;
            ridisegna();
          } });
        if (stato === 'in parte') casellaMese.indeterminate = true;
        const lista = r.rapportini.map(x => W.attivi().find(z => z.id === x.voce.id)).filter(Boolean);
        const out = [h('div', { class: 'r riga-mese' + (stato === true ? ' scelta' : ''), style: { gridTemplateColumns: colonne } },
          h('span', null, casellaMese),
          h('span', { class: 'doppia' },
            h('button', { type: 'button', class: 'apri-mese', 'aria-expanded': aperto ? 'true' : 'false', onclick: () => { if (aperto) M.aperti.delete(r.chiave); else M.aperti.add(r.chiave); ridisegna(); } },
              icona(aperto ? 'giu' : 'avanti', 16, 2.6), r.titolo),
            h('span', null, 'Rapportini del mese' + (scelti && stato !== true ? ' · ' + scelti + ' scelti' : ''))),
          h('span', { class: 't2' }, Array.from(new Set(r.rapportini.map(x => x.voce.idCommessa).filter(Boolean))).join(', ')),
          h('span'),
          h('span', { class: 't2' }, 'pronti'),
          h('span', { class: 'n importo-df' }, h('b', null, euro(r.importo)))),
        h('div', { class: 'r riga-riepilogo-mese', style: { gridTemplateColumns: colonne } }, h('span'),
          h('span', { class: 'fila-riepilogo' },
            riepilogo && riepilogo.inviatoIl ? h('span', { class: 'esito' }, icona('spunta', 16, 2.8), 'Riepilogo inviato il ' + giornoBreve(String(riepilogo.inviatoIl).slice(0, 10))) : null,
            scrive() && lista.length ? h('button', { type: 'button', class: 'btn piccolo', 'data-visita': 'prepara-riepilogo', onclick: () => { W.preparaInvio(lista); W.Visita.azione('prepara-riepilogo'); } }, 'Prepara riepilogo') : null))];
        if (aperto) {
          r.rapportini.forEach(x => {
            const v = x.voce;
            const k = 'rapportino:' + v.id;
            const spese = x.spese.map(s => (s.anticipazione ? 'anticipata ' : '') + s.titolo.toLowerCase() + ' ' + euro(s.importo)).join(', ');
            out.push(h('div', { class: 'r riga-rapportino-df' + (M.scelte.has(k) ? ' scelta' : ''), style: { gridTemplateColumns: colonne } },
              h('span', null, casella(k, v, g.idCliente, M.scelte.has(k))),
              h('button', { type: 'button', class: 'doppia apri-rap', onclick: () => W.vaiA({ pagina: 'rapportino', id: v.id }) }, h('span', null, v.id + ' · ' + v.titolo),
                h('span', null, (v.dettaglio || '') + (spese ? ' · ' + spese : ''))),
              h('span', { class: 't2' }, v.idCommessa || ''),
              h('span', { class: 't2' }, giornoBreve(v.data)),
              h('span'),
              h('span', { class: 'n' }, euro(x.importo))));
          });
        }
        return out;
      }

      async function fatturateFuori(g) {
        const voci = Array.from(M.scelte.values());
        if (!voci.length || M.cliente !== g.idCliente) { avviso('Scegli prima le voci di ' + g.cliente + ' già fatturate fuori da Wisper', true); return; }
        const ok = await conferma('Già fatturate fuori da Wisper?', (voci.length === 1 ? 'La voce scelta esce' : 'Le ' + voci.length + ' voci scelte escono') +
          ' da Da fatturare e diventa fatturata senza una fattura in Wisper. Fallo solo per il lavoro fatturato prima di Wisper.', 'Sì, già fatturate');
        if (!ok) return;
        const ris = await lavora('Segno fatturate', () => Rete.post('/server/segnaFatturataFuori', { voci, nota: 'segnate da Da fatturare' }));
        if (!ris) return;
        M.scelte.clear();
        M.cliente = null;
        await W.rileggiRapportini();
        avviso((ris.fatte === 1 ? '1 voce segnata' : ris.fatte + ' voci segnate') + ' come già fatturata fuori da Wisper');
        daRileggere();
        W.caricaDashboard();
        W.disegnaPagina();
      }

      disegnaTutto();
    }

    /** Da fatturare dentro la pagina di una commessa (fase4.md §13.1: "la stessa pagina filtrata"). */
    function incorporaDaFatturare(area, idCommessa) {
      const zonaBottone = h('div', { class: 'azioni-testa' });
      aggiungi(area, [h('div', { class: 'testata' }, h('span', { class: 'spazio' }), zonaBottone)]);
      conDati(area, () => leggiDaFatturare({ idCommessa }), () => corpoDaFatturare(area, zonaBottone, { incorporata: true }));
    }

    // ===================================================================== LA BOZZA

    function paginaBozza(pagina, id) {
      const zona = h('div', { class: 'sezione' });
      aggiungi(pagina, [zona]);
      let fattura = null;
      conDati(zona, () => Promise.all([Rete.get('/server/fattura?id=' + encodeURIComponent(id)).then(r => { fattura = r.fattura; }), leggiConti()]), () => editorBozza(zona, fattura));
    }

    /**
     * L'editor della bozza (fase4.md §13.3): a sinistra le righe in tabella (trascinabili, le
     * righe di un gruppo col segno del gruppo e "era 317,88" se cambiate, Aggiungi una riga);
     * a destra i conti, data, scadenza, conto, causale, ritenuta e cosa manca; giallo Passa al
     * programma. Le modifiche restano qui finché non si salva (l'anteprima dei conti lo dice);
     * togliere una riga di un gruppo chiede conferma e salva subito (le sorgenti tornano libere).
     */
    function editorBozza(zona, f0) {
      if (!f0) { aggiungi(zona, [h('p', { class: 'vuoto' }, 'Bozza non trovata.')]); return; }
      if (f0.stato !== 'bozza') { W.vaiA({ pagina: 'fattura', id: f0.id }); return; }
      let f = f0;
      const modificabile = () => scrive() && f.modificabile !== false;
      const nota = f.tipo === 'nota';
      let righe = [];
      let campi = {};
      let sporca = false;
      const carica = x => {
        f = x;
        righe = (x.righe || []).filter(r => r.tipo !== 'bollo').map(r => Object.assign({}, r, { quantita: r.quantita, prezzo: r.prezzo, importoFisso: null }));
        campi = { data: x.data, scadenza: (x.scadenze && x.scadenze[0] && x.scadenze[0].data) || '', scadenzaAMano: !!x.scadenzaAMano, idConto: x.idConto, causale: x.causale || '',
          noteInterne: x.noteInterne || '', ritenuta: !!x.ritenuta, tipoDocumento: x.tipoDocumento };
        sporca = false;
      };
      carica(f0);
      const cliente = W.cliente(f.idCliente);
      const privato = cliente ? !cliente.partitaIva : false;

      const corpoPagina = h('div', { class: 'sezione' });
      aggiungi(zona, [corpoPagina]);

      function disegna() {
        svuota(corpoPagina);
        zonaBanda = h('div');
        aggiornaBanda();
        // 08/12/2026 (vendite.md §4.2): la schermata della parcella pro-forma. ⋯ (il prospetto, Elimina), Anteprima con
        // l'occhio, Invia e Fattura (era "Passa al programma"); un solo giallo: Invia finché non è mandata, poi Fattura.
        const mandata = !!f.avvisoInviatoIl;
        const altro = h('button', { type: 'button', class: 'btn grande', 'aria-label': 'Altre azioni', title: 'Altre azioni', style: { width: '52px', padding: '0' } }, icona('altro', 20));
        altro.addEventListener('click', () => apriMenu(altro, [
          { testo: 'Il prospetto per FlexTax', modello: 'FAT-03', fn: () => apriPassaggio(f, { soloVedere: true }) },
          modificabile() ? '-' : null,
          modificabile() ? { testo: nota ? 'Elimina la nota di credito' : 'Elimina la parcella pro-forma', pericolo: true, fn: () => scarta(f, () => W.vai('#invoice/proforma')) } : null,
        ]));
        const prima = async () => !sporca || salva();
        aggiungi(corpoPagina, [
          h('div', { class: 'indietro-riga' }, tondo('indietro', 'Torna alle parcelle pro-forma', () => W.vai('#invoice/proforma')), h('span', { class: 'dove' }, 'Fatturazione')),
          h('div', { class: 'testata alta' },
            h('div', { class: 'titoli' },
              h('div', { class: 'pillole-testa' }, nota ? pillStato('Bozza') : pillola(mandata ? 'Mandata' : 'Da mandare', mandata ? 'blu' : 'giallo'),
                h('span', { class: 'sotto-titolo' }, 'Rif. ' + f.riferimento + (mandata ? ' · mandata il ' + C.data(String(f.avvisoInviatoIl).slice(0, 10)) : '') + ' · non è ancora una fattura')),
              h('h1', null, (nota ? 'Nota di credito per ' : 'Parcella pro-forma per ') + f.cliente)),
            h('div', { class: 'azioni-testa' }, altro,
              h('button', { type: 'button', class: 'btn grande', 'data-azione': 'anteprima', onclick: async () => { if (await prima()) anteprima(f.id); } },
                icona('occhio', 18, 2.2), 'Anteprima'),
              !nota && scrive() ? h('button', { type: 'button', class: 'btn grande' + (mandata ? '' : ' giallo'), 'data-azione': 'invia-proforma', onclick: async () => { if (await prima()) avvisoParcella(f); } },
                icona('email', 18, 2.2), mandata ? 'Invia di nuovo' : 'Invia', W.Modelli.nota('FAT-01')) : null,
              scrive() ? h('button', { type: 'button', class: 'btn grande' + (mandata || nota ? ' giallo' : ''), 'data-visita': 'passa-al-programma', 'data-azione': 'fattura', onclick: passa }, nota ? 'Passa a FlexTax' : 'Fattura') : null)),
          fasciaRegole(),
          zonaBanda,
          nota && f.fatturaCollegata ? h('div', { class: 'banda calma' }, icona('fatturazione', 20), h('span', { class: 'spazio' }, 'Corregge la fattura ' + f.fatturaCollegata.numero + ' del ' + C.data(f.fatturaCollegata.data))) : null,
          (f.tornanoDaFatturare || []).length ? h('div', { class: 'banda calma' }, icona('ripeti', 20), h('span', { class: 'spazio' }, 'Quando la nota sarà emessa tornano da fatturare: ' +
            f.tornanoDaFatturare.map(g => (g.sorgenti || []).map(s => s.descrizione).join(', ')).join('; '))) : null,
          h('div', { class: 'griglia-editor' }, colonnaRighe(), colonnaConti())]);
      }

      function colonnaRighe() {
        const colonne = '22px minmax(0, 1fr) 40px';
        const tab = h('div', { class: 'tab tab-bozza' }, h('div', { class: 'r testa', style: { gridTemplateColumns: colonne } },
          h('span'), h('span', { class: 'numeri-riga testa-righe' }, h('span', null, 'Riga'), h('span', { class: 'gruppo-numeri' }, h('span', { class: 'num-fisso q' }, 'Quantità'), h('span', { class: 'num-fisso unita' }, 'Unità'),
            h('span', { class: 'num-fisso p' }, 'Prezzo'), h('span', { class: 'num-fisso s' }, 'Sconto %'), h('span', { class: 'importo-riga' }, 'Importo'))), h('span')));
        const anteprima = RF.contiFattura(RF.parametriDi(f, imp(), righe));
        righe.forEach((r, i) => aggiungi(tab, [rigaBozza(r, i, colonne, anteprima.righe[i])]));
        const bollo = (f.righe || []).find(r => r.tipo === 'bollo');
        if (bollo && !sporca) {
          aggiungi(tab, [h('div', { class: 'r riga-bozza riga-bollo', style: { gridTemplateColumns: colonne } }, h('span'),
            h('span', { class: 'cella-desc' }, h('span', { class: 'desc-fissa' }, 'Imposta di bollo'),
              h('span', { class: 'numeri-riga' }, pillola('Senza IVA', 'grigio'), h('span', { class: 'segno-gruppo' }, 'la mette e la toglie Wisper'),
                h('span', { class: 'gruppo-numeri' }, h('span', { class: 'num-fisso q' }, '1'), h('span', { class: 'num-fisso unita' }), h('span', { class: 'num-fisso p' }, euro(bollo.prezzo)), h('span', { class: 'num-fisso s' }), h('span', { class: 'importo-riga' }, euro(bollo.importo))))), h('span'))]);
        }
        if (!righe.length) aggiungi(tab, [h('p', { class: 'vuoto' }, 'Nessuna riga.')]);
        return h('div', { class: 'sezione' }, tab,
          modificabile() ? h('div', { class: 'fila-azioni' },
            h('button', { type: 'button', class: 'btn', onclick: () => { righe.push({ id: null, gruppo: '', tipo: 'compenso', codice: '', descrizione: '', quantita: 1, unita: '', prezzo: 0, sconto: 0, nuova: true }); sporca = true; disegna(); } },
              icona('piu', 18, 2.6), 'Aggiungi una riga'),
            // Da Prodotti e servizi: la riga nasce col codice, la descrizione, l'unità e il prezzo del servizio.
            h('button', { type: 'button', class: 'btn', 'data-azione': 'riga-da-servizio', onclick: e => W.Servizi.scegli(e.currentTarget, s => {
              righe.push({ id: null, gruppo: '', tipo: 'compenso', codice: s.codice || '', descrizione: s.nome || '', quantita: 1, unita: radice.WisperRegoleServizi.unitaDi(s) || '',
                prezzo: s.prezzo === null || s.prezzo === undefined ? 0 : s.prezzo, sconto: 0, nuova: true });
              sporca = true; disegna();
            }) }, icona('libro', 18, 2.2), 'Da Prodotti e servizi')) : null);
      }

      function rigaBozza(r, i, colonne, importoAnteprima) {
        const sola = !modificabile();
        const cambiata = r.gruppo && r.importoSorgenti !== null && r.importoSorgenti !== undefined && Math.abs(C.num(importoAnteprima) - C.num(r.importoSorgenti)) > 0.004;
        const segna = () => { sporca = true; disegnaConti(); disegnaBanda(); };
        const desc = h('textarea', { rows: 2, class: 'desc-riga', 'aria-label': 'Descrizione della riga ' + (i + 1), disabled: sola, oninput: e => { r.descrizione = e.target.value; segna(); } });
        desc.value = r.descrizione || '';
        const numeroIn = (valore, chiave, etichetta) => h('input', { type: 'text', inputmode: 'decimal', class: 'num-riga ' + (chiave === 'quantita' ? 'q' : chiave === 'sconto' ? 's' : 'p'), value: valore === null || valore === undefined ? '' : C.numero(valore), disabled: sola, 'aria-label': etichetta,
          onchange: e => { const v = RF.leggiNumero(e.target.value); r[chiave] = v === null ? 0 : (chiave === 'sconto' ? Math.max(0, Math.min(100, v)) : v); sporca = true; disegna(); } });
        // 13/11/2026 (Andrea: "durante la bozza della fattura non vengono mostrati i codici dei servizi"): il codice
        // della riga, come nella parcella (CODICE, DESCRIZIONE), si vede e si scrive; lo sconto in percento pure.
        const codice = h('input', { type: 'text', class: 'codice-riga', value: r.codice || '', disabled: sola, placeholder: sola ? '' : 'Codice', 'aria-label': 'Codice della riga ' + (i + 1),
          oninput: e => { r.codice = e.target.value; segna(); } });
        const unita = h('input', { type: 'text', class: 'unita-riga', value: r.unita || '', disabled: sola, 'aria-label': 'Unità di misura', oninput: e => { r.unita = e.target.value; segna(); } });
        const tipo = r.gruppo || sola
          ? pillola(r.tipo === 'anticipazione' ? 'Spesa anticipata, senza IVA' : 'Compenso', r.tipo === 'anticipazione' ? 'grigio' : 'blu')
          : h('button', { type: 'button', class: 'pill ' + (r.tipo === 'anticipazione' ? 'p-grigio' : 'p-blu') + ' cambia-tipo', title: 'Cambia: compenso o spesa anticipata',
            onclick: () => { r.tipo = r.tipo === 'anticipazione' ? 'compenso' : 'anticipazione'; sporca = true; disegna(); } }, r.tipo === 'anticipazione' ? 'Spesa anticipata, senza IVA' : 'Compenso');
        const el = h('div', { class: 'r riga-bozza' + (r.gruppo ? ' di-gruppo' : ''), style: { gridTemplateColumns: colonne }, 'data-indice': String(i) },
          sola ? h('span') : h('span', { class: 'maniglia', title: 'Trascina per spostare', draggable: 'true' }, icona('trascina', 18, 2)),
          h('span', { class: 'cella-desc' }, h('span', { class: 'codice-e-desc' }, codice, desc), h('span', { class: 'numeri-riga' }, tipo,
            r.gruppo ? h('span', { class: 'segno-gruppo', title: 'Nata dal lavoro da fatturare: toglierla lo fa tornare da fatturare' }, icona('graffetta', 13, 2.2), 'da fatturare') : null,
            cambiata ? h('span', { class: 'era' }, 'era ' + euro(r.importoSorgenti)) : null,
            h('span', { class: 'gruppo-numeri' }, numeroIn(r.quantita, 'quantita', 'Quantità'), unita, numeroIn(r.prezzo, 'prezzo', 'Prezzo'),
              numeroIn(C.num(r.sconto) ? r.sconto : null, 'sconto', 'Sconto in percento'),
              h('span', { class: 'importo-riga' }, euro(importoAnteprima))))),
          sola ? h('span') : h('button', { type: 'button', class: 'tondo piccolo togli-riga', 'aria-label': 'Togli la riga', title: 'Togli dalla bozza', onclick: () => togliRiga(i) }, icona('chiudi', 16, 2.6)));
        if (!sola) trascinabile(el, i);
        return el;
      }

      function trascinabile(el, i) {
        const maniglia = el.querySelector('.maniglia');
        maniglia.addEventListener('dragstart', e => { e.dataTransfer.effectAllowed = 'move'; e.dataTransfer.setData('text/plain', String(i)); el.classList.add('trascinata'); });
        maniglia.addEventListener('dragend', () => el.classList.remove('trascinata'));
        el.addEventListener('dragover', e => { if (Array.from(e.dataTransfer.types || []).indexOf('Files') >= 0) return; e.preventDefault(); el.classList.add('sopra'); });
        el.addEventListener('dragleave', () => el.classList.remove('sopra'));
        el.addEventListener('drop', e => {
          e.preventDefault();
          el.classList.remove('sopra');
          const da = Number(e.dataTransfer.getData('text/plain'));
          if (isNaN(da) || da === i) return;
          const [x] = righe.splice(da, 1);
          righe.splice(i, 0, x);
          sporca = true;
          disegna();
        });
      }

      async function togliRiga(i) {
        const r = righe[i];
        if (r.gruppo) {
          const sorgenti = (f.sorgenti || []).filter(s => s.attiva && s.gruppo === r.gruppo);
          const altre = righe.filter((x, j) => j !== i && x.gruppo === r.gruppo).length;
          const testo = (sorgenti.length ? 'Tornano da fatturare: ' + sorgenti.map(s => s.descrizione).join(', ') + '.' : 'La riga torna da fatturare.') +
            (altre ? ' Con lei si tolgono le altre ' + (altre === 1 ? 'riga' : altre + ' righe') + ' nate dallo stesso lavoro.' : '');
          if (!(await conferma('Togliere dalla bozza?', testo, 'Togli'))) return;
          const prima = righe;
          righe = righe.filter(x => x.gruppo !== r.gruppo);
          // Se il server dice no, le righe tornano com'erano: niente sparisce solo da qui.
          if (!(await salva('Tolgo dalla bozza'))) { righe = prima; disegna(); }
        } else {
          righe.splice(i, 1);
          sporca = true;
          disegna();
        }
      }

      let zonaConti = null;
      let zonaBanda = null;
      /** La banda "modifiche non salvate": si aggiorna da sola, senza ridisegnare i campi (il cursore resta dov'è). */
      function aggiornaBanda() {
        if (!zonaBanda) return;
        svuota(zonaBanda);
        if (!sporca) return;
        aggiungi(zonaBanda, [h('div', { class: 'banda calma' }, icona('avviso', 20), h('span', { class: 'spazio' }, 'Modifiche non ancora salvate: i conti a destra sono un\'anteprima'),
          h('button', { type: 'button', class: 'btn piccolo testo', onclick: () => { carica(f); disegna(); } }, 'Annulla'),
          h('button', { type: 'button', class: 'btn piccolo', onclick: () => salva() }, 'Salva'))]);
      }
      const disegnaBanda = aggiornaBanda;
      function disegnaConti() {
        if (!zonaConti) return;
        const k = sporca ? RF.contiFattura(RF.parametriDi(Object.assign({}, f, { ritenuta: campi.ritenuta }), imp(), righe)) : f.conti;
        aggiungi(svuota(zonaConti), [schedaConti(k, Object.assign({}, f, { ritenuta: campi.ritenuta }), { titolo: sporca ? 'I conti · anteprima' : 'I conti', anteprima: sporca })]);
      }

      function colonnaConti() {
        zonaConti = h('div', { class: 'scheda' });
        disegnaConti();
        const sola = !modificabile();
        const conti = (M.conti && M.conti.conti) || [];
        const giorni = f.scadenze && f.scadenze[0] && campi.data ? RF.giorniFra(campi.data, campi.scadenza || f.scadenze[0].data) : null;
        const inData = h('input', { type: 'date', value: campi.data || '', disabled: sola, onchange: e => { campi.data = e.target.value; sporca = true; disegna(); } });
        const inScad = h('input', { type: 'date', value: campi.scadenza || '', disabled: sola, onchange: e => { campi.scadenza = e.target.value; campi.scadenzaAMano = true; sporca = true; disegna(); } });
        const causale = h('input', { type: 'text', value: campi.causale, disabled: sola, oninput: e => { campi.causale = e.target.value; sporca = true; disegnaBanda(); } });
        const noteInt = h('textarea', { rows: 2, disabled: sola, oninput: e => { campi.noteInterne = e.target.value; sporca = true; disegnaBanda(); } });
        noteInt.value = campi.noteInterne;
        const sostituto = cliente ? (cliente.sostitutoImposta === true || (cliente.sostitutoImposta !== false && !!cliente.partitaIva)) : f.ritenuta;
        const dati = h('div', { class: 'scheda dati-bozza' },
          h('div', { class: 'riga-campi' }, campo('Data proposta', inData),
            campo('Scadenza' + (giorni !== null && !campi.scadenzaAMano ? ' · ' + giorni + ' giorni' : ''), inScad)),
          campi.scadenzaAMano && !sola ? h('button', { type: 'button', class: 'btn collegamento', style: { alignSelf: 'flex-start' }, onclick: () => { campi.scadenza = ''; campi.scadenzaAMano = false; campi.tornaCalcolata = true; sporca = true; disegna(); } }, 'Torna alla scadenza calcolata') : null,
          conti.length ? campo('Pagamento', selezione(conti.filter(c => c.attivo !== false).map(c => [c.id, 'Bonifico su ' + c.nome + (c.ultimeCifre ? ' …' + c.ultimeCifre : '')]), campi.idConto,
            x => { campi.idConto = Number(x); sporca = true; disegnaBanda(); }, { disabled: sola })) : h('div', { class: 'coppia' }, h('span', { class: 'piccolo' }, 'Pagamento'), h('b', null, f.conto ? 'Bonifico su ' + f.conto : 'Conto da scrivere in Banche e scadenze')),
          campo('Causale', causale),
          h('div', { class: 'riga-ritenuta' }, h('span', { class: 'corpo' }, h('span', { class: 'piccolo' }, 'Ritenuta'),
            h('b', null, campi.ritenuta ? 'sì' + (sostituto ? ' (' + f.cliente + ' è sostituto d\'imposta)' : ' (scritta a mano)') : (privato ? 'no, è un privato' : 'no'))),
          sola ? null : h('button', { type: 'button', class: 'btn piccolo', onclick: () => { campi.ritenuta = !campi.ritenuta; sporca = true; disegna(); } }, 'Cambia')),
          !nota ? h('div', { class: 'campo' }, h('label', null, 'Documento'), segmenti([['TD01', 'Fattura (TD01)'], ['TD06', 'Parcella (TD06)']], campi.tipoDocumento, x => { if (sola) return; campi.tipoDocumento = x; sporca = true; disegna(); }, 'piccoli')) : null,
          campo('Nota per te, non va al cliente', noteInt),
          (f.mancano || []).length ? h('div', { class: 'mancano-bozza' }, h('b', null, 'Per fatturarla manca'), f.mancano.map(x => h('span', null, x.testo))) : null);
        return h('div', { class: 'sezione destra-ferma' }, zonaConti, dati);
      }

      function corpoSalva() {
        const x = { id: f.id, data: campi.data, idConto: campi.idConto || undefined, causale: campi.causale, noteInterne: campi.noteInterne, ritenuta: campi.ritenuta,
          righe: righe.map(r => {
            const o = { tipo: r.tipo, codice: String(r.codice || '').trim(), descrizione: r.descrizione, quantita: r.quantita, unita: r.unita || '', prezzo: r.prezzo, sconto: C.num(r.sconto), tributoCliente: !!r.tributoCliente };
            if (r.id) o.id = r.id;
            if (r.gruppo) o.gruppo = r.gruppo;
            return o;
          }) };
        if (!nota) x.tipoDocumento = campi.tipoDocumento;
        if (campi.scadenzaAMano && campi.scadenza) x.scadenza = campi.scadenza;
        else if (campi.tornaCalcolata) x.scadenza = null;
        return x;
      }

      async function salva(testo) {
        const ris = await lavora(testo || 'Salvo la bozza', () => Rete.post('/server/salvaFattura', { fattura: corpoSalva() }));
        if (!ris || !ris.fattura) { disegna(); return false; }
        carica(ris.fattura);
        campi.tornaCalcolata = false;
        daRileggere();
        if ((ris.liberate || []).length) avviso('Tornano da fatturare: ' + ris.liberate.map(x => x.descrizione || x.id).join(', '));
        else avviso('Bozza salvata');
        disegna();
        return true;
      }

      async function passa() {
        if (sporca && !(await salva())) return;
        apriPassaggio(f, { dopo: dopoFattura });
      }

      disegna();
    }

    // ===================================================================== FATTURA (era PASSA AL PROGRAMMA)

    /**
     * La finestra di Fattura (fase4.md §13.3; dall'08/12/2026 vendite.md §4.4, Andrea: "al posto del tasto passa al
     * programma ci deve essere quello con scritto Fattura"): a sinistra il prospetto per sezioni, ogni campo col suo Copia;
     * a destra Scarica il prospetto (PDF), Scarica l'XML da completare, Copia tutto, Invio allo SDI · Non collegato; giallo
     * Fattura (passaAlProgramma): la parcella va in Vendite da incassare, il numero lo dà FlexTax. Con qualcosa in
     * "mancano" il giallo non c'è e la finestra dice cosa manca.
     */
    async function apriPassaggio(f, opzioni) {
      const o = opzioni || {};
      const p = await lavora('Preparo il prospetto', () => Rete.get('/server/pacchetto?id=' + f.id));
      if (!p) return;
      const modello = p.modello || {};
      const prospetto = p.prospetto || { sezioni: [], testo: '' };
      const uscite = p.uscite || [];
      const mancano = p.mancano || [];
      let chiudi;
      const copia = async (testo, bottone) => {
        const ok = await B.copiaTesto(testo);
        if (!ok) { avviso('Non riesco a copiare: seleziona il testo e copialo a mano', true); return; }
        const prima = bottone.innerHTML;
        bottone.classList.add('copiato');
        svuota(bottone);
        aggiungi(bottone, [icona('spunta', 16, 2.8), 'Copiato']);
        setTimeout(() => { bottone.classList.remove('copiato'); bottone.innerHTML = prima; }, 2000);
      };
      const sinistra = h('div', { class: 'prospetto-campi' }, prospetto.sezioni.map(s => h('div', { class: 'sez-prospetto' },
        h('span', { class: 'etichetta' }, s.titolo),
        s.campi.map(c => {
          const b = h('button', { type: 'button', class: 'btn piccolo copia', 'aria-label': 'Copia ' + c.etichetta }, icona('copia', 16, 2.2), 'Copia');
          b.addEventListener('click', () => copia(c.valore, b));
          return h('div', { class: 'campo-prospetto' }, h('span', { class: 'k' }, c.etichetta), h('span', { class: 'v' }, c.valore), b);
        }))));
      const tuttoBtn = h('button', { type: 'button', class: 'btn grande largo' }, icona('copia', 18, 2.2), 'Copia tutto');
      tuttoBtn.addEventListener('click', () => copia(prospetto.testo, tuttoBtn));
      const k = f.conti || {};
      const passabile = scrive() && !o.soloVedere && (f.stato === 'bozza') && !mancano.length;
      const destra = h('div', { class: 'prospetto-azioni' },
        h('span', { class: 'etichetta con-sigla' }, 'Prospetto per FlexTax', W.Modelli.sigla('FAT-03')),
        uscite.indexOf('prospetto') >= 0 ? h('button', { type: 'button', class: 'btn grande largo', onclick: () => pdfProspetto(f, modello) }, icona('scarica', 18, 2.2), 'Scarica il prospetto (PDF)') : null,
        uscite.indexOf('xml') >= 0 && p.xml ? h('button', { type: 'button', class: 'btn grande largo', onclick: () => salvaXml(p.xml) }, icona('file', 18, 2.2), 'Scarica l\'XML da completare') : null,
        tuttoBtn,
        h('div', { class: 'scheda totali-prospetto' },
          h('div', { class: 'rc' }, h('span', null, f.tipo === 'nota' ? 'Totale della nota' : 'Totale della fattura'), h('b', null, euro(modello.totaleDocumento !== undefined ? modello.totaleDocumento : k.totale))),
          h('div', { class: 'rc' }, h('span', null, f.tipo === 'nota' ? 'Netto stornato' : 'Netto da incassare'), h('b', null, euro(modello.nettoAPagare !== undefined ? modello.nettoAPagare : k.netto)))),
        h('div', { class: 'riga-sdi' }, h('span', { class: 'corpo' }, h('b', null, 'Invio allo SDI'), h('span', { class: 'tenue' }, 'Lo fa FlexTax')), nonCollegato()),
        mancano.length ? h('div', { class: 'mancano-bozza' }, h('b', null, 'Prima di fatturarla manca'), mancano.map(x => h('span', null, x.testo))) : null,
        passabile ? h('button', { type: 'button', class: 'btn giallo grande largo', 'data-visita': 'segna-passata', 'data-azione': 'fattura-conferma', onclick: async () => {
          const ris = await W.scriviConConferma('Fatturo', '/server/passaAlProgramma', { id: f.id },
            d => conferma('Regole non confermate', d.errore || 'Le regole delle fatture non sono ancora confermate dal commercialista: la fatturi lo stesso?', 'Fattura lo stesso'));
          if (!ris || !ris.fattura) return;
          chiudi();
          W.caricaDashboard();
          avviso(ris.fattura.riferimento + ' fatturata: è in Vendite da incassare; quando FlexTax l\'ha emessa, importa l\'XML');
          if (o.dopo) o.dopo(ris.fattura);
        } }, f.tipo === 'nota' ? 'Passa a FlexTax' : 'Fattura') : null);
      const contenuto = h('div', { class: 'finestra-passaggio' },
        h('div', { class: 'testa-f' }, h('h2', null, (o.soloVedere || f.stato !== 'bozza' ? 'Il prospetto: ' : 'Fattura: ') + f.cliente), tondo('chiudi', 'Chiudi', () => chiudi(), 'piccolo')),
        h('div', { class: 'corpo-f' },
          h('p', { class: 'sotto-titolo', style: { margin: 0 } }, 'Copia i campi in FlexTax, oppure importa l\'XML da completare. Rif. ' + f.riferimento + '.'),
          prospetto.avviso ? h('div', { class: 'fascia-regole' }, icona('avviso', 20), h('span', { class: 'spazio' }, 'Regole non ancora confermate dal commercialista: controlla i conti prima di emetterla')) : null,
          h('div', { class: 'griglia-passaggio' }, sinistra, destra)));
      chiudi = finestra({ contenuto, larghezza: 'larga', titolo: 'Fattura', fuoco: false });
    }

    async function pdfProspetto(f, modello) {
      if (S.esempio) { avviso('Nella visita il PDF non si crea'); return; }
      const conf = imp().REGOLE_FISCALI_CONFERMATE;
      const html = D.prospettoFattura(modello, { oggi: oggi(), confermateIl: conf && conf.data ? conf.data : '', logo: D.logoDi(S.ana.impostazioni), conNome: D.nomeAccantoAlLogo(S.ana.impostazioni) });
      const ris = await lavora('Preparo il PDF', () => Rete.post('/locale/pdf', { html, nome: W.nomeFile('Prospetto ' + f.riferimento, f.cliente), apri: true }));
      if (ris) avviso('PDF salvato in ' + ris.percorso);
    }

    /** 1.4.0: la parcella emessa in PDF (numero e data dell'XML tornato), come il modello della parcella di Manuel. */
    async function pdfParcella(f) {
      if (S.esempio) { avviso('Nella visita il PDF non si crea'); return; }
      const p = await lavora('Preparo il PDF', () => Rete.get('/server/pacchetto?id=' + f.id));
      if (!p) return;
      const html = D.parcella(p.modello, { oggi: oggi(), logo: D.logoDi(S.ana.impostazioni), conNome: D.nomeAccantoAlLogo(S.ana.impostazioni), impostazioni: S.ana.impostazioni });
      const tipo = (p.modello && p.modello.tipoDocumento) === 'TD04' ? 'Nota di credito' : (p.modello && p.modello.tipoDocumento) === 'TD01' ? 'Fattura' : 'Parcella';
      const ris = await lavora('Preparo il PDF', () => Rete.post('/locale/pdf', { html, nome: W.nomeFile(tipo + ' ' + String(f.numero || f.riferimento).replace(/\//g, '-'), f.cliente), apri: true }));
      if (ris) avviso('PDF salvato in ' + ris.percorso);
    }

    /** L'XML da completare: si salva col nome che dice di non inviarlo ("Bozza W-15 Rossi Impianti Srl - non inviare.xml"). */
    async function salvaXml(x) {
      if (S.esempio) { avviso('Nella visita non si salva niente'); return; }
      const ris = await lavora('Salvo l\'XML', () => Api.post('/locale/salva-file', { nome: x.nome, base64: x.base64 }));
      if (ris && ris.ok) avviso('Salvato in ' + ris.percorso + ': completalo nel programma, non inviarlo così');
    }

    /**
     * Invia la parcella pro-forma (era l'avviso di parcella; 08/12/2026, vendite.md §4.2: "dovrà aprire la stessa schermata
     * della foto 2", e l'invio come quello dei rapportini): a sinistra il documento (FAT-01) com'è, a destra A, l'allegato,
     * Oggetto e Messaggio; Annulla, Solo il PDF, Invia l'email (inviaAvviso). Non cambia lo stato: la segna mandata.
     */
    async function avvisoParcella(f) {
      const p = await lavora('Preparo la parcella pro-forma', () => Rete.get('/server/pacchetto?id=' + f.id));
      if (!p) return;
      const c = W.cliente(f.idCliente) || {};
      const a = h('input', { type: 'email', value: c.email || '', placeholder: 'Scrivi l\'indirizzo', 'aria-label': 'Email di ' + f.cliente });
      const oggetto = h('input', { type: 'text', value: 'Parcella pro-forma ' + f.riferimento + ' · ' + (imp().RAGIONE_SOCIALE || '') });
      const messaggio = h('textarea', { rows: 5 });
      messaggio.value = 'Buongiorno,\nin allegato la parcella pro-forma. La fattura arriva al pagamento.\n\nCordiali saluti\n' + (imp().TECNICO || imp().RAGIONE_SOCIALE || '');
      const html = D.avvisoParcella(p.modello, impDoc());
      const nome = W.nomeFile('Parcella pro-forma ' + f.riferimento, f.cliente);
      const netto = (p.modello || {}).nettoAPagare;
      const doc = W.Modelli.foglioDoc(html, 'Parcella pro-forma ' + f.riferimento);
      let chiudi;
      let aperto = false;
      let errore = '';
      // Senza email in memoria si rilegge il cliente: un'email appena scritta (anche altrove) c'è già (06/11/2026).
      W.emailFresca(a, () => (W.cliente(f.idCliente) || {}).email || '');
      a.addEventListener('input', () => { if (errore) { errore = ''; disegna(); a.focus(); } });
      const scheda = h('div', { class: 'destinatari' });
      function disegna() {
        aggiungi(svuota(scheda), [h('div', { class: 'dest scelta', 'data-destinatario': f.cliente },
          h('div', { class: 'dest-testa' }, iniziali(f.cliente, true), h('span', { class: 'testi' }, h('b', null, f.cliente), h('span', null, euro(netto !== undefined ? netto : (f.conti || {}).netto) + ' da pagare · non è una fattura'))),
          campo('A', a, errore || null),
          h('div', { class: 'allegato' }, icona('graffetta', 16, 2.2), h('span', null, 'Parcella pro-forma ' + f.riferimento), W.Modelli.sigla('FAT-01')),
          aperto ? h('div', { class: 'fila', style: { display: 'flex', flexDirection: 'column', gap: '12px' } }, campo('Oggetto', oggetto), campo('Messaggio', messaggio))
            : h('div', { class: 'oggetto-dest' }, h('span', { class: 'tenue' }, oggetto.value),
              h('button', { type: 'button', class: 'btn collegamento', onclick: () => { aperto = true; disegna(); oggetto.focus(); } }, 'Cambia il messaggio')))]);
      }
      const manda = async () => {
        if (!a.value.trim()) { errore = 'Manca l\'indirizzo: scrivilo qui (lo puoi salvare in Clienti)'; disegna(); a.focus(); return; }
        if (S.esempio) { chiudi(); avviso('Parcella pro-forma inviata (esempio: non è partito niente)'); return; }
        const ris = await lavora('Mando la parcella pro-forma', async () => {
          const pdf = await Rete.post('/locale/pdf', { html, nome, apri: false, base64: true });
          return Rete.post('/server/inviaAvviso', { id: f.id, a: a.value.trim(), oggetto: oggetto.value, messaggio: messaggio.value,
            allegati: pdf && pdf.base64 ? [{ nome: pdf.nome, mime: 'application/pdf', base64: pdf.base64 }] : [] });
        });
        if (!ris) return;
        chiudi();
        avviso('Parcella pro-forma inviata a ' + a.value.trim() + ': quando è il momento, Fattura');
        W.disegnaPagina();
      };
      disegna();
      const contenuto = h('div', { class: 'riepilogo-f invio-f invio-pf' },
        h('div', { class: 'anteprima' }, h('div', { class: 'mod-grande doc-invio' }, doc.el)),
        h('div', { class: 'scelte' },
          h('div', { class: 'titolo-r' },
            h('div', null, h('span', { class: 'secondario' }, 'Invio parcella pro-forma · ' + f.riferimento), h('b', null, f.cliente)),
            tondo('chiudi', 'Chiudi', () => chiudi(), 'piccolo')),
          scheda,
          h('div', { class: 'bottoni' },
            h('button', { type: 'button', class: 'btn testo grande', onclick: () => chiudi() }, 'Annulla'),
            h('button', { type: 'button', class: 'btn grande', 'data-azione': 'solo-pdf', onclick: async () => {
              if (S.esempio) { avviso('Nella visita il PDF non si crea'); return; }
              const r = await lavora('Preparo il PDF', () => Rete.post('/locale/pdf', { html, nome, apri: true }));
              if (r) { chiudi(); avviso('PDF salvato in ' + r.percorso); }
            } }, 'Solo il PDF'),
            h('button', { type: 'button', class: 'btn grande giallo', 'data-azione': 'invia-email', onclick: manda }, 'Invia l\'email'))));
      chiudi = finestra({ contenuto, larghezza: 'media', titolo: 'Invio parcella pro-forma', fuoco: false, allaChiusura: () => doc.togli() });
      doc.scala();
    }

    async function scarta(f, dopo) {
      const motivo = h('input', { type: 'text' });
      let chiudi;
      const vai = async () => {
        chiudi();
        const ris = await W.scriviConConferma('Scarto', '/server/scartaFattura', { id: f.id, motivo: motivo.value.trim() },
          d => conferma('Scartarla?', d.errore, 'Scartala', true));
        if (!ris) return;
        daRileggere();
        W.caricaDashboard();
        avviso(f.riferimento + ' scartata: quello che aveva dentro torna da fatturare');
        if (dopo) dopo(); else W.disegnaPagina();
      };
      chiudi = finestra({ titolo: 'Scartare ' + f.riferimento + '?', corpo: [h('p', { style: { margin: 0, fontSize: '16px' } }, 'Le cose che aveva dentro tornano da fatturare. Resta nell\'archivio, segnata come scartata.'), campo('Perché', motivo)],
        pulsanti: ['spazio', h('button', { type: 'button', class: 'btn testo grande', onclick: () => chiudi() }, 'Annulla'), h('button', { type: 'button', class: 'btn grande pericolo', onclick: vai }, 'Scarta')] });
    }

    // ===================================================================== L'ANTEPRIMA (vendite.md §6)

    // La finestra dell'anteprima aperta: si chiude prima di aprirne un'altra o quando la sua cosa cambia pagina.
    let chiudiAnteprima = () => {};
    const impDoc = () => ({ oggi: oggi(), logo: D.logoDi(S.ana.impostazioni), conNome: D.nomeAccantoAlLogo(S.ana.impostazioni), impostazioni: S.ana.impostazioni });
    const nomeDoc = f => (f.tipo === 'nota' ? 'Nota di credito' : f.tipoDocumento === 'TD01' ? 'Fattura' : 'Parcella');
    const btn = (testo, fn, extra) => h('button', Object.assign({ type: 'button', class: 'btn' }, extra || {}, { onclick: fn }), testo);
    const cifra = n => C.num(n) > 0.004;

    /**
     * 08/12/2026 (Andrea: "se ci clicchi sopra per vedere l'anteprima [...] devi vedere le stesse cose che vedi nelle foto",
     * "mettendo però solo i tasti di cui abbiamo le funzioni", "dev'essere un pop-up"): una bozza si vede come parcella
     * pro-forma (FAT-01), le altre come fattura o parcella (FAT-02).
     */
    async function anteprima(id) {
      const ris = await lavora('Apro il documento', () => Promise.all([Rete.get('/server/fattura?id=' + encodeURIComponent(id)), Rete.get('/server/pacchetto?id=' + encodeURIComponent(id))]));
      if (!ris || !ris[0] || !ris[0].fattura) return;
      chiudiAnteprima();
      const f = ris[0].fattura;
      if (f.stato === 'bozza') anteprimaProforma(f, ris[1] || {});
      else anteprimaFattura(f, ris[1] || {});
    }

    /** Il PDF di un documento: Scarica lo salva, Apri lo salva e lo apre. */
    async function pdfDoc(html, nome, apri) {
      if (S.esempio) { avviso('Nella visita il PDF non si crea'); return; }
      const r = await lavora('Preparo il PDF', () => Rete.post('/locale/pdf', { html, nome, apri: !!apri }));
      if (r) avviso('PDF salvato in ' + r.percorso);
    }

    /** La parcella pro-forma: chi e quanto; Anagrafica, Invia, PDF; in basso Elimina, Modifica, Fattura; giallo Invia, poi Fattura. */
    function anteprimaProforma(f, p) {
      const nota = f.tipo === 'nota';
      const mandata = !!f.avvisoInviatoIl;
      const modello = p.modello || {};
      const html = nota ? D.parcella(modello, impDoc()) : D.avvisoParcella(modello, impDoc());
      const nome = W.nomeFile((nota ? 'Nota di credito ' : 'Parcella pro-forma ') + f.riferimento, f.cliente);
      let chiudi;
      const modifica = () => { chiudi(); W.vai('#invoice/proforma/' + encodeURIComponent(f.id)); };
      const fattura = giallo => scrive() ? btn(nota ? 'Passa a FlexTax' : 'Fattura', () => { chiudi(); apriPassaggio(f, { dopo: dopoFattura }); },
        { class: 'btn grande' + (giallo ? ' giallo' : ''), 'data-azione': 'fattura' }) : null;
      const invia = giallo => scrive() && !nota ? btn(giallo ? 'Invia' : 'E-mail con PDF', () => { chiudi(); avvisoParcella(f); },
        { class: 'btn' + (giallo ? ' grande giallo' : ''), 'data-azione': giallo ? 'invia-proforma' : 'email-pdf' }) : null;
      chiudi = W.Modelli.anteprima({
        titolo: (nota ? 'Nota di credito ' : 'Parcella pro-forma ') + f.riferimento + (f.data ? ' del ' + C.data(f.data) : ''), codice: nota ? 'FAT-02' : 'FAT-01', html,
        righe: [['Cliente', f.cliente], ['Da pagare', euro(modello.nettoAPagare !== undefined ? modello.nettoAPagare : (f.conti || {}).netto)], ['Causale', f.causale],
          nota ? null : ['Inviata', mandata ? 'il ' + C.data(String(f.avvisoInviatoIl).slice(0, 10)) : 'non ancora']],
        gruppi: [
          { titolo: 'Anagrafica', pulsanti: [puo('clienti') ? btn('Apri il cliente', () => { chiudi(); W.vai('#clienti/' + encodeURIComponent(f.idCliente)); }) : null] },
          { titolo: 'Invia', pulsanti: [invia(false)] },
          { titolo: 'PDF', pulsanti: [btn('Scarica', () => pdfDoc(html, nome, false)), btn('Apri', () => pdfDoc(html, nome, true))] },
        ],
        basso: [scrive() ? btn('Elimina', () => { chiudi(); scarta(f, ricarica); }, { class: 'btn grande pericolo', 'data-azione': 'elimina' }) : null,
          scrive() ? btn('Modifica', modifica, { class: 'btn grande', 'data-azione': 'modifica' }) : null,
          mandata || nota ? null : fattura(false)],
        giallo: mandata || nota ? fattura(true) : invia(true),
      });
      chiudiAnteprima = chiudi;
    }

    /** Fatturata: la parcella è in Vendite, da incassare, con la sua anteprima aperta. */
    function dopoFattura(x) {
      daRileggere();
      W.vaiA({ pagina: 'fattura', id: x.id });
    }

    /**
     * Una fattura o parcella fatturata (in attesa dell'XML di FlexTax, o emessa): Incassi, Anagrafica, Invia, PDF, XML; in
     * basso Nota di credito, Torna in bozza e Scarta, Segna emessa senza XML; giallo Importa l'XML emesso o Segna un incasso.
     */
    function anteprimaFattura(f, p) {
      const nota = f.tipo === 'nota';
      const k = f.conti || {};
      const pronta = f.stato === 'pronta';
      const emessa = f.stato === 'emessa';
      const scad = f.scadenze && f.scadenze[0] ? f.scadenze[0].data : '';
      const html = D.parcella(p.modello || {}, impDoc());
      const numero = f.numero || f.riferimento;
      const nome = W.nomeFile(nomeDoc(f) + ' ' + String(numero).replace(/\//g, '-'), f.cliente);
      const residuo = !nota && f.stato !== 'annullata' && cifra(f.residuo);
      let chiudi;
      const avvisi = (f.avvisi || []).map(a => a.testo);
      if (f.scaduta) avvisi.unshift('Scaduta da ' + f.giorniScaduta + (f.giorniScaduta === 1 ? ' giorno' : ' giorni') + ': restano ' + euro(f.residuo));
      if (cifra(f.daRestituire)) avvisi.unshift(euro(f.daRestituire) + ' da restituire o compensare');
      const portale = W.Portale && W.Portale.puoPubblicare('fattura') && (emessa || f.stato === 'annullata');
      const incasso = scriveBanche() && residuo && (emessa || pronta) ? giallo => btn('Segna un incasso', () => { chiudi(); W.Banche.segnaIncasso(f, ricarica); },
        { class: 'btn' + (giallo ? ' grande giallo' : ''), 'data-azione': 'segna-incasso' }) : null;
      const importa = scrive() && pronta ? btn('Importa l\'XML emesso', () => { chiudi(); importaXml(); }, { class: 'btn grande giallo', 'data-azione': 'importa-xml' }) : null;
      chiudi = W.Modelli.anteprima({
        titolo: nomeDoc(f) + (f.numero ? ' n. ' + f.numero : ' ' + f.riferimento) + (f.data ? ' del ' + C.data(f.data) : ''), codice: 'FAT-02', html,
        avvisi,
        righe: [['Cliente', f.cliente], [nota ? 'Totale' : 'Da incassare', euro(nota ? k.totale : k.netto)],
          pronta ? ['Numero', 'Lo dà FlexTax: arriva con l\'XML'] : null,
          nota ? null : ['Incassi', (f.incassi || []).length ? f.incassi.map(x => euro(x.importo) + ' il ' + C.data(x.data)).join(', ') + (residuo ? ' · restano ' + euro(f.residuo) : '') : 'nessuno'],
          nota ? null : ['Scadenza', scad ? C.data(scad) : ''], ['Causale', f.causale],
          f.esitoSdi ? ['SdI', { consegnata: 'Consegnata', non_consegnata: 'Non consegnata: è nell\'area riservata del cliente', scartata: 'Scartata dallo SDI' }[f.esitoSdi] + (f.esitoIl ? ' il ' + C.data(f.esitoIl) : '')] : null],
        gruppi: [
          { titolo: 'Incassi', pulsanti: [importa && incasso ? incasso(false) : null] },
          { titolo: 'Anagrafica', pulsanti: [puo('clienti') ? btn('Apri il cliente', () => { chiudi(); W.vai('#clienti/' + encodeURIComponent(f.idCliente)); }) : null] },
          { titolo: 'Invia', pulsanti: [
            scrive() && (emessa || f.stato === 'annullata') ? btn(f.copia ? 'Cambia la copia PDF per il cliente' : 'Copia PDF per il cliente', () => allegaCopia(f)) : null,
            f.copia && f.copia.id ? btn('Apri la copia PDF', () => W.apriFile({ id: f.copia.id, nome: f.copia.nome })) : null,
            pagamenti7() && f.scaduta && !nota && emessa && !f.sollecitiNo && W.Comunicazioni ? btn('Promemoria di pagamento', () => { chiudi(); W.Comunicazioni.scrivi({ modello: 'promemoria_pagamento', canale: 'whatsapp', idCliente: f.idCliente, idReferente: referentePagamenti(f.idCliente), idFattura: f.id }); }) : null,
            pagamenti7() && emessa && !nota && residuo ? (f.sollecitiNo ? btn('Torna a proporre i promemoria', () => nonSollecitare(f, '')) : btn('Non mandare promemoria', () => chiediNonSollecitare(f))) : null,
            portale && !(f.portale && f.portale.pubblicato) ? btn('Pubblica nel portale', async () => { const r = await W.Portale.pubblica('fattura', f.id, { idCliente: f.idCliente, nomeCliente: f.cliente, titolo: nomeDoc(f) + ' ' + numero }); if (r) riapri(f); }) : null,
            portale && f.portale && f.portale.pubblicato ? btn('Togli dal portale', () => W.Portale.togli(f.portale.pubblicazione || { tipo: 'fattura', rif: f.id, idCliente: f.idCliente }, () => riapri(f))) : null] },
          { titolo: 'PDF', pulsanti: [btn('Scarica', () => pdfDoc(html, nome, false), { 'data-azione': 'pdf-scarica' }), btn('Apri', () => pdfDoc(html, nome, true)),
            btn('Prospetto per FlexTax', async () => { const x = await lavora('Preparo il prospetto', () => Rete.get('/server/pacchetto?id=' + f.id)); if (x) pdfProspetto(f, x.modello); })] },
          { titolo: 'XML', pulsanti: [f.file ? btn('Scarica l\'XML', () => W.apriFile({ id: f.file.id, nome: f.file.nome })) : null,
            pronta ? btn('Il prospetto e l\'XML da completare', () => apriPassaggio(f, { soloVedere: true })) : null] },
        ],
        basso: [scrive() && emessa && !nota ? btn('Nota di credito', () => { chiudi(); notaCredito(f); }, { class: 'btn grande' }) : null,
          scrive() && pronta ? btn('Torna in bozza', () => { chiudi(); tornaInBozza(f); }, { class: 'btn grande' }) : null,
          scrive() && pronta ? btn('Segna emessa senza XML', () => { chiudi(); segnaEmessa(f); }, { class: 'btn grande' }) : null,
          scrive() && pronta ? btn('Scarta', () => { chiudi(); scarta(f, ricarica); }, { class: 'btn grande pericolo' }) : null],
        giallo: importa || (incasso ? incasso(true) : null),
      });
      chiudiAnteprima = chiudi;
    }

    /** Dopo una modifica dalla finestra (copia, portale, promemoria): l'anteprima si riapre coi dati nuovi. */
    function riapri(f) {
      chiudiAnteprima();
      anteprima(f.id);
    }

    // ===================================================================== NUOVA PARCELLA PRO-FORMA (vendite.md §4.3)

    const RL = radice.WisperRegoleLavori;
    const TIPO_ALTRO = { scadenza: v => quandoDi(v) || 'Scadenza di pagamento', spesa: v => (v.anticipazione ? 'Spesa anticipata' : 'Spesa'), ore: () => 'Ore registrate', ticket: v => 'Intervento ' + v.id };

    /**
     * Le cose da fatturare per la finestra: i rapportini (un rapportino = i suoi lavori dello stesso cliente) e le altre
     * voci (spese, scadenze delle commesse a corpo, ticket, anche quelle di Più avanti). Le spese di un rapportino o di un
     * ticket non sono a parte: vanno con lui.
     */
    function daFatturarePerFinestra() {
      const rap = new Map();
      const altre = [];
      const lavori = new Map(W.attivi().map(r => [String(r.id), r]));
      const metti = (v, idCliente, cliente) => {
        if (v.tipo === 'rapportino') {
          const l = lavori.get(String(v.id)) || {};
          const numero = (l && RL.giornataDi(l)) || String(v.id);
          const chiave = numero + '|' + idCliente;
          if (!rap.has(chiave)) rap.set(chiave, { chiave, numero, idCliente, cliente, data: v.data, voci: [], importo: 0, commesse: new Set(), progetti: new Set(), testi: [], aCorpo: [] });
          const x = rap.get(chiave);
          x.voci.push({ tipo: 'rapportino', id: v.id });
          x.importo = Math.round((x.importo + C.num(v.totaleConSpese !== undefined ? v.totaleConSpese : v.importo)) * 100) / 100;
          if (v.idCommessa) x.commesse.add(v.idCommessa);
          // 1.10.1: un lavoro di una commessa a corpo (le commesse, una per lavoro, per la domanda prima di prepararla).
          if (v.commessaACorpo) x.aCorpo.push(v.idCommessa || '');
          const pr = l.progetto || '';
          if (pr) x.progetti.add(pr);
          x.testi.push([v.titolo, v.dettaglio, l.descrizione].filter(Boolean).join(' '));
          return;
        }
        if (v.tipo === 'spesa' && (v.idRapportino || v.idTicket)) return;
        altre.push(Object.assign({ idCliente, cliente }, v, { chiave: v.tipo + ':' + v.id }));
      };
      ((M.df && M.df.gruppi) || []).forEach(g => (g.voci || []).forEach(v => metti(v, g.idCliente, g.cliente)));
      ((M.df && M.df.piuAvanti) || []).forEach(v => metti(v, v.idCliente, v.cliente));
      const lista = Array.from(rap.values()).sort((a, b) => String(b.data).localeCompare(String(a.data)) || a.numero.localeCompare(b.numero));
      return { rapportini: lista, altre };
    }

    /** "Nuova parcella pro-forma": la finestra grande coi rapportini da fatturare, i filtri e le altre cose da fatturare. */
    async function nuovaProforma() {
      const letti = await lavora('Cerco quello che c\'è da fatturare', () => leggiDaFatturare(null, { ancheACorpo: true }).then(() => true));
      if (!letti) return;
      const { rapportini, altre } = daFatturarePerFinestra();
      const f = { testo: '', cliente: '', mese: '', commessa: '', progetto: '' };
      const scelti = new Set();
      const sceltiAltri = new Set();
      let chiudi;
      const opzioni = (lista, vuota) => [['', vuota]].concat(lista);
      const clienti = Array.from(new Map(rapportini.concat(altre).map(x => [x.idCliente, x.cliente])).entries()).sort((a, b) => String(a[1]).localeCompare(String(b[1]), 'it'));
      const mesi = Array.from(new Set(rapportini.map(x => String(x.data).slice(0, 7)))).sort().reverse().map(m => [m, W.meseMinuscolo(m).replace(/^./, c => c.toUpperCase())]);
      const commesse = Array.from(new Set([].concat(...rapportini.map(x => Array.from(x.commesse))))).sort().map(c => [c, c]);
      const progetti = Array.from(new Set([].concat(...rapportini.map(x => Array.from(x.progetti))))).sort().map(c => [c, c]);
      const zonaFiltri = h('div', { class: 'filtri filtri-pf' });
      const zonaRap = h('div', { class: 'elenco-pf', 'data-zona': 'rapportini' });
      const zonaConta = h('div', { class: 'conta-pf' });
      const zonaAltre = h('div', { class: 'altre-pf', 'data-zona': 'altre' });
      const zonaPiede = h('div', { class: 'piede-pf' });
      const passa = x => (!f.cliente || x.idCliente === f.cliente) && (!f.mese || String(x.data).slice(0, 7) === f.mese) && (!f.commessa || x.commesse.has(f.commessa))
        && (!f.progetto || x.progetti.has(f.progetto)) && (!f.testo || C.normalizza([x.numero, x.cliente, Array.from(x.commesse).join(' '), Array.from(x.progetti).join(' '), x.testi.join(' ')].join(' ')).indexOf(C.normalizza(f.testo)) >= 0);
      const inVista = () => rapportini.filter(passa);
      const clientiScelti = () => { const s = new Set(rapportini.filter(x => scelti.has(x.chiave)).map(x => x.idCliente)); if (f.cliente) s.add(f.cliente); return s; };
      const vociScelte = () => {
        const per = new Map();
        const metti = (idCliente, voce) => { if (!per.has(idCliente)) per.set(idCliente, []); per.get(idCliente).push(voce); };
        rapportini.filter(x => scelti.has(x.chiave)).forEach(x => x.voci.forEach(v => metti(x.idCliente, v)));
        altre.filter(x => sceltiAltri.has(x.chiave)).forEach(x => metti(x.idCliente, { tipo: x.tipo, id: x.id }));
        return per;
      };
      const totale = () => Math.round((rapportini.filter(x => scelti.has(x.chiave)).reduce((a, x) => a + x.importo, 0) + altre.filter(x => sceltiAltri.has(x.chiave)).reduce((a, x) => a + C.num(x.importo), 0)) * 100) / 100;
      const filtro = (k, lista, vuota, nomeAria) => selezione(opzioni(lista, vuota), f[k], v => { f[k] = v; disegnaRap(); disegnaAltre(); disegnaPiede(); }, { 'aria-label': nomeAria, 'data-filtro': k });

      function disegnaFiltri() {
        aggiungi(svuota(zonaFiltri), [
          cerca(f.testo, 'Cerca rapportino, cliente, commessa, progetto', v => { f.testo = v; disegnaRap(); disegnaPiede(); }),
          filtro('cliente', clienti, 'Tutti i clienti', 'Cliente'), filtro('mese', mesi, 'Tutti i mesi', 'Mese'),
          commesse.length ? filtro('commessa', commesse, 'Tutte le commesse', 'Commessa') : null,
          progetti.length ? filtro('progetto', progetti, 'Tutti i progetti', 'Progetto') : null]);
      }
      function disegnaRap() {
        const lista = inVista();
        svuota(zonaRap);
        const tutti = lista.length && lista.every(x => scelti.has(x.chiave));
        const qualcuno = lista.some(x => scelti.has(x.chiave));
        const tuttiOno = () => { lista.forEach(x => (tutti ? scelti.delete(x.chiave) : scelti.add(x.chiave))); W.Visita.azione('scegli-tutto'); disegnaRap(); disegnaAltre(); disegnaPiede(); };
        const casellaTutti = h('input', { type: 'checkbox', class: 'casella-df', checked: !!tutti, 'aria-label': 'Scegli tutti i rapportini in vista', 'data-azione': 'scegli-tutti-pf', disabled: !lista.length, onclick: tuttiOno });
        casellaTutti.indeterminate = !tutti && qualcuno;
        aggiungi(zonaRap, [h('div', { class: 'r testa riga-pf' }, h('span', null, casellaTutti),
          h('span', null, 'Rapportino'), h('span', null, 'Cliente'), h('span', null, 'Commessa e progetto'), h('span', { class: 'n' }, 'Importo'))]);
        aggiungi(svuota(zonaConta), [h('span', { class: 'tenue' }, lista.length === 1 ? '1 rapportino da fatturare' : lista.length + ' rapportini da fatturare'),
          lista.length ? h('button', { type: 'button', class: 'btn collegamento', 'data-visita': 'scegli-tutto', 'data-azione': 'scegli-tutti-barra-pf', onclick: tuttiOno }, tutti ? 'Togli la scelta' : 'Scegli tutti') : null]);
        if (!rapportini.length) { aggiungi(zonaRap, [h('p', { class: 'vuoto' }, 'Nessun rapportino da fatturare.')]); return; }
        if (!lista.length) { aggiungi(zonaRap, [h('p', { class: 'vuoto' }, 'Nessun rapportino con questi filtri.')]); return; }
        lista.forEach(x => {
          const si = scelti.has(x.chiave);
          const cambia = () => { if (si) scelti.delete(x.chiave); else scelti.add(x.chiave); disegnaRap(); disegnaAltre(); disegnaPiede(); };
          aggiungi(zonaRap, [h('label', { class: 'r riga-pf' + (si ? ' scelta' : ''), 'data-rapportino': x.numero },
            h('input', { type: 'checkbox', class: 'casella-df', checked: si, 'aria-label': 'Scegli ' + x.numero + ' di ' + x.cliente, onclick: cambia }),
            h('span', { class: 'doppia' }, h('span', null, x.numero), h('span', null, C.data(x.data) + ' · ' + RL.nLavori(x.voci.length))),
            h('span', { class: 'taglia forte' }, x.cliente),
            h('span', { class: 'doppia' }, h('span', null, Array.from(x.commesse).join(', ') || '—', x.aCorpo.length ? pillola('A corpo', 'grigio') : null),
              h('span', null, Array.from(x.progetti).join(', '))),
            h('span', { class: 'n forte' }, euro(x.importo)))]);
        });
      }
      function disegnaAltre() {
        svuota(zonaAltre);
        const cs = clientiScelti();
        const lista = altre.filter(x => !cs.size || cs.has(x.idCliente));
        Array.from(sceltiAltri).forEach(k => { if (!lista.some(x => x.chiave === k)) sceltiAltri.delete(k); });
        if (!lista.length) return;
        aggiungi(zonaAltre, [h('span', { class: 'etichetta' }, cs.size ? 'Altre cose da fatturare per ' + (cs.size === 1 ? 'lo stesso cliente' : 'gli stessi clienti') : 'Altre cose da fatturare'),
          h('div', { class: 'scheda righe' }, lista.map(x => {
            const si = sceltiAltri.has(x.chiave);
            return h('label', { class: 'riga voce-pf' + (si ? ' scelta' : ''), 'data-voce': x.chiave },
              h('input', { type: 'checkbox', class: 'casella-df', checked: si, 'aria-label': 'Scegli ' + (x.titolo || x.chiave), onclick: () => { if (si) sceltiAltri.delete(x.chiave); else sceltiAltri.add(x.chiave); disegnaAltre(); disegnaPiede(); } }),
              h('span', { class: 'corpo' }, h('span', { class: 't1' }, x.titolo + ' · ' + x.cliente),
                h('span', { class: 't2' }, [(TIPO_ALTRO[x.tipo] || (() => ''))(x), x.dettaglio, String(x.dettaglio || '').indexOf(x.idCommessa || '§') < 0 ? x.idCommessa : '', x.pronta === false ? x.perche : ''].filter(Boolean).join(' · '))),
              h('span', { class: 'quanto' }, euro(x.importo)));
          }))]);
      }
      const prepara = h('button', { type: 'button', class: 'btn giallo grande', 'data-visita': 'prepara-bozza', 'data-azione': 'prepara-proforma', onclick: () => vai() });
      function disegnaPiede() {
        const per = vociScelte();
        const n = rapportini.filter(x => scelti.has(x.chiave)).length + sceltiAltri.size;
        prepara.disabled = !n;
        prepara.textContent = per.size > 1 ? 'Prepara ' + per.size + ' parcelle pro-forma' : 'Prepara la parcella pro-forma';
        aggiungi(svuota(zonaPiede), [h('span', { class: 'tenue' }, n ? (n === 1 ? '1 scelta' : n + ' scelte') + ' · ' + euro(totale()) + (per.size > 1 ? ' · una per cliente' : '') : 'Scegli i rapportini da fatturare')]);
      }
      async function vai() {
        const per = vociScelte();
        if (!per.size) { avviso('Scegli almeno un rapportino', true); return; }
        // 1.10.1: i lavori delle commesse a corpo entrano se lo si conferma (Andrea: "Sempre, se li scegli").
        const aCorpo = [].concat(...rapportini.filter(x => scelti.has(x.chiave)).map(x => x.aCorpo));
        if (aCorpo.length) {
          const q = RF.confermaACorpo(aCorpo, aCorpo.length);
          if (!(await conferma(q.titolo, q.testo, q.si))) return;
        }
        chiudi();
        W.Visita.azione('prepara-bozza');
        await preparaPerCliente(per, []);
      }
      disegnaFiltri();
      disegnaRap();
      disegnaAltre();
      disegnaPiede();
      chiudi = finestra({
        titolo: 'Nuova parcella pro-forma', larghezza: 'larga nuova-pf', fuoco: false,
        corpo: h('div', { class: 'corpo-pf' }, zonaFiltri, zonaConta, zonaRap, zonaAltre),
        pulsanti: [scrive() ? btn('Senza rapportini', () => { chiudi(); nuovaFattura(); }, { class: 'btn grande', 'data-azione': 'senza-rapportini' }) : null, zonaPiede, 'spazio',
          btn('Annulla', () => chiudi(), { class: 'btn testo grande' }), prepara].filter(Boolean),
      });
      W.Visita.azione('nuova-proforma');
    }

    /**
     * Una parcella pro-forma per cliente (preparaFattura, invariata). Con un cliente solo si apre la sua; con più clienti la
     * pagina Parcelle pro-forma. saltati = i lavori dei rapportini che non si potevano fatturare (con il perché).
     */
    async function preparaPerCliente(per, saltati) {
      const fatte = [];
      for (const [idCliente, voci] of per) {
        const ris = await lavora('Preparo la parcella pro-forma', () => Rete.post('/server/preparaFattura', { idCliente, voci, ancheACorpo: true }));
        if (!ris || !ris.fattura) break;
        fatte.push(ris.fattura);
      }
      daRileggere();
      W.caricaDashboard();
      await W.rileggiRapportini();
      const resto = saltati.length ? ' · ' + (saltati.length === 1 ? 'saltato ' : 'saltati ') + RF.elencoSaltati(saltati.map(s => s.testo)) : '';
      if (!fatte.length) { if (resto) avviso('Nessuna parcella pro-forma' + resto, true); return; }
      if (fatte.length === 1) {
        avviso('Parcella pro-forma ' + fatte[0].riferimento + ' pronta: controlla i conti' + resto);
        W.vai('#invoice/proforma/' + encodeURIComponent(fatte[0].id));
      } else {
        avviso('Preparate ' + fatte.length + ' parcelle pro-forma, una per cliente' + resto);
        if (W.percorso() === 'invoice/proforma') W.disegnaPagina(); else W.vai('#invoice/proforma');
      }
    }

    /**
     * Perché un lavoro non si può mettere in una parcella pro-forma, se il server non l'ha detto (fuori di daFatturare,
     * 1.10.1: è lui a saperlo). Prima l'ultima frase era "la sua commessa si fattura a corpo" anche quando non lo era.
     */
    function motivoNo(l) {
      const st = RL.statoVisto(l.stato);
      if (l.fattura) return 'è già in ' + (l.fattura.etichetta || l.fattura.riferimento || 'una fattura');
      if (st === 'FATTURATO') return 'è già fatturato';
      if (st === 'ANNULLATO') return 'è annullato';
      if (l.statoApprovazione === 'da_approvare') return 'aspetta l\'approvazione';
      if (l.statoApprovazione === 'respinto') return 'è stato respinto';
      if (!l.idCliente) return 'non ha il cliente';
      if (l.nonSiFattura || (l.idTicket && l.ticketAperto)) return 'si fattura col suo ticket';
      return 'non è fra le cose da fatturare';
    }

    /**
     * Avviso di parcella dai rapportini (vendite.md §4.2, Andrea: "l'invio di una parcella pro-forma"): i lavori che si possono
     * fatturare diventano una parcella pro-forma per cliente; gli altri si saltano e l'avviso dice quali e perché.
     */
    async function avvisoDaRapportini(lavori) {
      const ids = (lavori || []).map(l => l.id).filter(Boolean);
      const letti = await lavora('Preparo l\'avviso di parcella', () => leggiDaFatturare(null, { ancheACorpo: true, perche: ids }).then(() => true));
      if (!letti) return;
      const voci = tutteLeVoci();
      const fuori = (M.df && M.df.fuori) || {};
      const per = new Map();
      const saltati = [];
      const aCorpo = [];
      (lavori || []).forEach(l => {
        const v = voci.get('rapportino:' + l.id);
        if (!v) { saltati.push({ testo: (l.cliente || 'Senza cliente') + ' (' + (fuori[l.id] || motivoNo(l)) + ')' }); return; }
        if (v.commessaACorpo) aCorpo.push(v.idCommessa || '');
        if (!per.has(v.idCliente)) per.set(v.idCliente, []);
        per.get(v.idCliente).push({ tipo: 'rapportino', id: v.id });
      });
      if (!per.size) {
        avviso(saltati.length === 1 ? 'Questo lavoro non si può mettere in una parcella pro-forma: ' + saltati[0].testo : 'Nessuno di questi lavori si può mettere in una parcella pro-forma: ' + RF.elencoSaltati(saltati.map(s => s.testo)), true);
        return;
      }
      // 1.10.1: i lavori delle commesse a corpo entrano se lo si conferma (Andrea: "Sempre, se li scegli").
      if (aCorpo.length) {
        const q = RF.confermaACorpo(aCorpo, aCorpo.length);
        if (!(await conferma(q.titolo, q.testo, q.si))) return;
      }
      await preparaPerCliente(per, saltati);
    }

    // ----------------------------------------------------------------------- fase 7: copia PDF, portale, promemoria di pagamento

    const pagamenti7 = () => !!(radice.WisperRegoleComunicazioni && radice.WisperRegoleComunicazioni.Permessi.pagamenti(W.perm()));
    /** Il promemoria va al referente che paga le fatture (§3.15); se non c'è, il server usa l'email del cliente. */
    function referentePagamenti(idCliente) {
      const r = S.ana.referenti.find(x => x.idSoggetto === idCliente && x.pagamenti);
      return r ? r.id : null;
    }

    /** Allega la copia PDF (§8.2): la copia di cortesia dal programma di Manuel, fino a 10 MB. */
    async function allegaCopia(f) {
      const scelto = await Rete.post('/locale/scegli-file', { filtro: 'pdf' }).catch(() => null);
      if (!scelto || !scelto.ok) return;
      if (!/\.pdf$/i.test(scelto.nome || '')) { avviso('La copia di cortesia è un PDF', true); return; }
      const r = await lavora('Allego la copia', () => Rete.post('/server/allegaCopiaFattura', { id: f.id, nome: scelto.nome, mime: 'application/pdf', base64: scelto.base64 }));
      if (!r) return;
      avviso('Copia PDF allegata: è la copia di cortesia, la fattura valida è quella del Sistema di Interscambio');
      riapri(f);
    }
    function chiediNonSollecitare(f) {
      const motivo = h('input', { type: 'text', placeholder: 'pagherà a fine mese, d\'accordo al telefono' });
      let errore = '';
      const zona = h('div', { class: 'fila' });
      const disegna = () => aggiungi(svuota(zona), [h('p', { class: 'testo-forte' }, 'Fattura ' + f.numero + ' · ' + f.cliente), campo('Motivo', motivo, errore)]);
      disegna();
      let chiudi;
      chiudi = finestra({ titolo: 'Non mandare promemoria', corpo: zona,
        pulsanti: ['spazio', h('button', { type: 'button', class: 'btn testo grande', onclick: () => chiudi() }, 'Annulla'),
          h('button', { type: 'button', class: 'btn giallo grande', onclick: async () => {
            if (!motivo.value.trim()) { errore = 'Scrivi il motivo'; disegna(); motivo.focus(); return; }
            chiudi();
            await nonSollecitare(f, motivo.value.trim());
          } }, 'Non proporli più')] });
    }
    async function nonSollecitare(f, motivo) {
      const r = await lavora('Un momento', () => Rete.post('/server/nonSollecitare', { idFattura: f.id, motivo }));
      if (!r) return;
      avviso(motivo ? 'Per questa fattura Wisper non propone più promemoria' : 'I promemoria di questa fattura tornano');
      if (W.Comunicazioni) W.Comunicazioni.daRileggere();
      W.caricaDashboard();
      riapri(f);
    }

    async function ricarica() {
      daRileggere();
      W.caricaDashboard();
      W.disegnaPagina();
    }

    async function tornaInBozza(f) {
      if (!(await conferma('Tornare in bozza?', 'La ' + f.riferimento + ' torna una parcella pro-forma da modificare. Fallo solo se in FlexTax non l\'hai emessa.', 'Torna in bozza'))) return;
      const ris = await lavora('Torno in bozza', () => Rete.post('/server/tornaInBozza', { id: f.id }));
      if (!ris) return;
      daRileggere();
      W.vai('#invoice/proforma/' + f.id);
    }

    function segnaEmessa(f) {
      const numero = h('input', { type: 'text', placeholder: 'es. 46/2026', autocomplete: 'off' });
      const data = h('input', { type: 'date', value: oggi() });
      let chiudi;
      const vai = async () => {
        if (!numero.value.trim()) { numero.focus(); avviso('Scrivi il numero che ha dato il programma', true); return; }
        const ris = await W.scriviConConferma('Segno emessa', '/server/segnaEmessa', { id: f.id, numero: numero.value.trim(), data: data.value },
          d => conferma('Il numero lo scrivi tu', d.errore, 'Segna emessa'));
        if (!ris) return;
        chiudi();
        avviso((f.tipo === 'nota' ? 'Nota di credito ' : 'Fattura ') + numero.value.trim() + ' segnata emessa');
        ricarica();
      };
      chiudi = finestra({ titolo: 'Segna emessa senza XML', corpo: [h('p', { style: { margin: 0, fontSize: '16px' } }, 'Il numero e la data che ha dato il tuo programma. Gli importi restano quelli della bozza finché non importi l\'XML.'),
        h('div', { class: 'riga-campi' }, campo('Numero', numero), campo('Data', data))],
      pulsanti: ['spazio', h('button', { type: 'button', class: 'btn testo grande', onclick: () => chiudi() }, 'Annulla'), h('button', { type: 'button', class: 'btn giallo grande', onclick: vai }, 'Segna emessa')] });
    }

    /** Prepara una nota di credito (fase4.md §9.5): tutta o righe scelte con l'importo, il motivo, cosa torna da fatturare. */
    function notaCredito(f) {
      const righe = (f.righe || []).filter(r => r.tipo !== 'bollo');
      const scelte = new Map();
      let tutta = true;
      const motivo = h('input', { type: 'text', autocomplete: 'off' });
      const zona = h('div', { class: 'fila' });
      let chiudi;
      const tornano = () => {
        const gruppi = {};
        righe.forEach(r => { if (r.gruppo) (gruppi[r.gruppo] = gruppi[r.gruppo] || []).push(r); });
        const sorg = g => (f.sorgenti || []).filter(s => s.attiva && s.gruppo === g).map(s => s.descrizione);
        if (tutta) return Array.from(new Set((f.sorgenti || []).filter(s => s.attiva).map(s => s.descrizione)));
        const out = [];
        Object.keys(gruppi).forEach(g => {
          const intere = gruppi[g].every(r => scelte.has(r.id) && Math.abs(C.num(scelte.get(r.id)) - C.num(r.importo)) < 0.005);
          if (intere) out.push(...sorg(g));
        });
        return out;
      };
      const disegna = () => {
        svuota(zona);
        aggiungi(zona, [segmenti([['tutta', 'Tutta la fattura'], ['righe', 'Righe scelte']], tutta ? 'tutta' : 'righe', x => { tutta = x === 'tutta'; disegna(); })]);
        if (!tutta) {
          aggiungi(zona, [h('div', { class: 'scheda righe' }, righe.map(r => {
            const si = scelte.has(r.id);
            const imp = h('input', { type: 'text', inputmode: 'decimal', class: 'num-riga importo-storno', value: si ? C.numero(scelte.get(r.id)) : C.numero(r.importo), disabled: !si, 'aria-label': 'Importo da stornare',
              onchange: e => { const v = RF.leggiImporto(e.target.value); scelte.set(r.id, v === null ? r.importo : Math.min(v, r.importo)); disegna(); } });
            return h('div', { class: 'riga' }, h('input', { type: 'checkbox', class: 'casella-df', checked: si, 'aria-label': 'Storna la riga', onclick: e => { if (e.target.checked) scelte.set(r.id, r.importo); else scelte.delete(r.id); disegna(); } }),
              h('span', { class: 'corpo' }, h('span', { class: 't1 piccolo-15' }, r.descrizione), h('span', { class: 't2' }, 'era ' + euro(r.importo))), imp);
          }))]);
        }
        const t = tornano();
        aggiungi(zona, [campo('Motivo', motivo), t.length ? h('div', { class: 'mancano-bozza calma' }, h('b', null, 'Tornano da fatturare quando la nota è emessa'), t.map(x => h('span', null, x))) : h('div', { class: 'tenue' }, 'Non torna niente da fatturare: si storna solo una parte.')]);
      };
      const vai = async () => {
        if (!motivo.value.trim()) { motivo.focus(); avviso('Motivo: scrivi perché la correggi', true); return; }
        const corpo = { idFattura: f.id, motivo: motivo.value.trim() };
        if (tutta) corpo.tutta = true;
        else {
          if (!scelte.size) { avviso('Scegli le righe da stornare, o tutta la fattura', true); return; }
          corpo.righe = Array.from(scelte.entries()).map(([idRiga, importo]) => { const r = righe.find(x => x.id === idRiga); return Math.abs(C.num(importo) - C.num(r.importo)) < 0.005 ? { idRiga } : { idRiga, importo }; });
        }
        const ris = await lavora('Preparo la nota di credito', () => Rete.post('/server/preparaNotaCredito', corpo));
        if (!ris || !ris.fattura) return;
        chiudi();
        daRileggere();
        avviso('Nota di credito ' + ris.fattura.riferimento + ' in bozza: controllala e passala a FlexTax');
        W.vai('#invoice/proforma/' + ris.fattura.id);
      };
      disegna();
      chiudi = finestra({ titolo: 'Nota di credito per la fattura ' + f.numero, corpo: [zona],
        pulsanti: ['spazio', h('button', { type: 'button', class: 'btn testo grande', onclick: () => chiudi() }, 'Annulla'), h('button', { type: 'button', class: 'btn giallo grande', onclick: vai }, 'Prepara la nota')] });
    }

    async function nuovaFattura() {
      const clienti = W.clientiAttivi().slice().sort((a, b) => a.nome.localeCompare(b.nome, 'it'));
      const scelta = selezione([['', 'Scegli il cliente']].concat(clienti.map(c => [c.id, c.nome])), '', () => null);
      let chiudi;
      const vai = async () => {
        if (!scelta.value) { avviso('Scegli il cliente', true); return; }
        const ris = await lavora('Preparo la parcella pro-forma', () => Rete.post('/server/nuovaFattura', { idCliente: scelta.value }));
        if (!ris || !ris.fattura) return;
        chiudi();
        daRileggere();
        W.vai('#invoice/proforma/' + ris.fattura.id);
      };
      chiudi = finestra({ titolo: 'Parcella pro-forma senza rapportini', corpo: [h('p', { style: { margin: 0, fontSize: '16px' } }, 'Una parcella pro-forma vuota, con le righe da scrivere.'), campo('Cliente', scelta)],
        pulsanti: ['spazio', h('button', { type: 'button', class: 'btn testo grande', onclick: () => chiudi() }, 'Annulla'), h('button', { type: 'button', class: 'btn giallo grande', onclick: vai }, 'Prepara la parcella pro-forma')] });
    }

    // ===================================================================== IMPORTA XML

    /** Legge un File del browser come {nome, base64}. */
    function leggiFile(file) {
      return new Promise((ok, no) => {
        const r = new FileReader();
        r.onload = () => { const s = String(r.result || ''); ok({ nome: file.name, base64: s.slice(s.indexOf(',') + 1), dim: file.size }); };
        r.onerror = () => no(new Error('Non riesco a leggere ' + file.name));
        r.readAsDataURL(file);
      });
    }

    /** I file trascinati, anche dentro una cartella (si aprono le cartelle, non gli zip: quelli li apre il server). */
    async function fileTrascinati(dt) {
      const out = [];
      const voci = Array.from(dt.items || []).map(i => (i.webkitGetAsEntry ? i.webkitGetAsEntry() : null)).filter(Boolean);
      if (!voci.length) return Array.from(dt.files || []);
      const leggiCartella = dir => new Promise(ok => {
        const lettore = dir.createReader();
        const tutte = [];
        const giro = () => lettore.readEntries(lotto => { if (!lotto.length) ok(tutte); else { tutte.push(...lotto); giro(); } }, () => ok(tutte));
        giro();
      });
      const visita = async e => {
        if (out.length > 400) return;
        if (e.isFile) out.push(await new Promise(ok => e.file(ok, () => ok(null))));
        else if (e.isDirectory) for (const x of await leggiCartella(e)) await visita(x);
      };
      for (const e of voci) await visita(e);
      return out.filter(Boolean);
    }

    /**
     * Importa XML (fase4.md §13.3, architettura.md §15.7): si trascinano file o una cartella
     * (anche zip) o si scelgono; il server legge senza cambiare niente (leggiXml) e propone;
     * la tabella "Cosa ho trovato" mostra la proposta con la certezza; niente si abbina senza
     * una scelta: le sicure sono già scelte, le altre aspettano un clic riga per riga.
     */
    function importaXml() {
      if (!scrive()) return;
      let chiudi;
      const corpo = h('div', { class: 'corpo-f' });
      const piede = h('div', { class: 'piede-f' });
      const contenuto = h('div', null, h('div', { class: 'testa-f' }, h('h2', null, 'Importa XML'), tondo('chiudi', 'Chiudi', () => chiudi(), 'piccolo')), corpo, piede);
      chiudi = finestra({ contenuto, larghezza: 'larga', titolo: 'Importa XML', fuoco: false });

      const leggi = async file => {
        if (!file.length) return;
        const pesanti = file.reduce((a, x) => a + (x.dim || (x.base64 || '').length * 0.75), 0);
        if (pesanti > 30 * 1024 * 1024) { avviso('File troppo grandi: al massimo 30 MB per volta', true); return; }
        const ris = await lavora('Leggo i file', () => Rete.post('/server/leggiXml', { file: file.map(x => ({ nome: x.nome, base64: x.base64 })) }));
        if (ris) mostraLettura(ris, file.length);
      };

      const scegli = async () => {
        const r = await Rete.post('/locale/scegli-file', { filtro: 'fatture', piu: true }).catch(e => { avviso(e.message, true); return null; });
        if (!r || !r.ok) return;
        leggi(r.file || [{ nome: r.nome, base64: r.base64 }]);
      };

      const zonaDrop = h('div', { class: 'zona-xml', role: 'button', tabindex: '0', onclick: scegli, onkeydown: e => { if (e.key === 'Enter') scegli(); } },
        icona('importa', 30, 2), h('b', null, 'Trascina qui i file o una cartella'), h('span', { class: 'tenue' }, '.xml, .p7m, .zip · fino a 300 file'),
        h('span', { class: 'btn' }, 'Scegli i file'));
      zonaDrop.addEventListener('dragover', e => { e.preventDefault(); zonaDrop.classList.add('accoglie'); });
      zonaDrop.addEventListener('dragleave', () => zonaDrop.classList.remove('accoglie'));
      zonaDrop.addEventListener('drop', async e => {
        e.preventDefault();
        zonaDrop.classList.remove('accoglie');
        try {
          const file = await fileTrascinati(e.dataTransfer);
          leggi(await Promise.all(file.map(leggiFile)));
        } catch (x) { avviso(x.message, true); }
      });
      aggiungi(corpo, [zonaDrop, h('p', { class: 'tenue', style: { margin: 0 } }, 'Fatture emesse dal tuo programma, note di credito, fatture ricevute dai fornitori ed esiti dello SDI.')]);

      function mostraLettura(ris, nFile) {
        const docs = (ris.documenti || []).map(d => Object.assign({}, d, {
          scelta: RF.sceltaIniziale(d),
          idFattura: d.proposta && d.proposta.idFattura ? d.proposta.idFattura : null,
          collega: new Set(((d.proposta && d.proposta.collegabili) || []).filter(c => c.spuntato).map(c => c.gruppo)),
          libera: new Set((d.proposta && d.proposta.libera) || []),
          creaCliente: !(d.controparte && d.controparte.idSoggetto),
          idCliente: d.controparte && d.controparte.idSoggetto ? d.controparte.idSoggetto : '',
          categoria: (d.proposta && d.proposta.categoria) || 'altro',
          idSpesa: d.proposta && d.proposta.idSpesa ? d.proposta.idSpesa : null,
        }));
        const disegna = () => {
          svuota(corpo);
          svuota(piede);
          aggiungi(corpo, [h('p', { class: 'sotto-titolo', style: { margin: 0 } }, (docs.length === 1 ? '1 documento' : docs.length + ' documenti') + ' in ' + (nFile === 1 ? '1 file' : nFile + ' file') + ' · niente cambia finché non confermi')]);
          const colonne = 'minmax(0, 1.25fr) 112px minmax(0, 2fr) 120px 200px';
          const tab = h('div', { class: 'tab tab-xml' }, h('div', { class: 'r testa', style: { gridTemplateColumns: colonne } },
            h('span', null, 'Cosa'), h('span', { class: 'n' }, 'Totale'), h('span', null, 'Cosa propongo'), h('span', null, 'Certezza'), h('span', null, 'Cosa faccio')));
          docs.forEach(d => aggiungi(tab, [rigaDoc(d, colonne, disegna)]));
          if (!docs.length) aggiungi(tab, [h('p', { class: 'vuoto' }, 'Nessuna fattura nei file caricati.')]);
          aggiungi(corpo, [tab]);
          // Il motivo dello scarto si mostra com'è, con la frase del server.
          (ris.scartati || []).forEach(s => aggiungi(corpo, [h('div', { class: 'scartato-xml' }, h('b', null, 'Scartato ' + s.nomeFile + ': '), s.motivo)]));
          const n = docs.filter(d => d.scelta && d.scelta !== 'salta').length;
          aggiungi(piede, [h('span', { class: 'spazio' }), h('button', { type: 'button', class: 'btn grande', onclick: () => chiudi() }, 'Annulla'),
            h('button', { type: 'button', class: 'btn giallo grande', onclick: () => confermaLettura(ris, docs) }, 'Conferma (' + n + ')')]);
        };
        disegna();
      }

      function rigaDoc(d, colonne, ridisegna) {
        const p = d.proposta || {};
        const k = d.conti || {};
        const certezza = RF.pillolaCertezza(d);
        const tipoNome = d.tipo === 'esito' ? 'Esito dello SDI' : d.tipo === 'ricevuta' ? (d.tipoDocumento === 'TD04' ? 'Nota di credito ricevuta ' : 'Fattura ricevuta ') + (d.numero || '')
          : (d.tipoDocumento === 'TD04' ? 'Nota di credito ' : 'Fattura ') + (d.numero || '');
        const cosa = h('span', { class: 'cosa-xml' }, h('b', null, tipoNome), h('span', null, d.tipo === 'esito' ? (d.nomeFileFattura || '') : (d.controparte && d.controparte.nome) || ''), h('span', { class: 'nome-file' }, d.nomeFile || ''));
        const proposta = h('div', { class: 'proposta-xml' });
        const testoScelta = { abbina: d.tipo === 'esito' ? 'Segna l\'esito' : 'Abbina alla ' + (riferimentoDi(d) || 'bozza'), senzaBozza: 'Registra senza bozza', nuova: 'Aggiungi alle ricevute', salta: 'Salta' };
        // Cosa propongo
        if (d.tipo === 'esito') {
          aggiungi(proposta, [h('b', null, p.azione === 'abbina' ? ({ consegnata: 'Consegnata', non_consegnata: 'Non consegnata (vale lo stesso)', scartata: 'Scartata dallo SDI: torna pronta' }[d.esito] || d.esito) + ': la segno sulla fattura ' + (p.numero || p.riferimento || '') : 'Esito per un file che Wisper non ha: lo salto')]);
          (d.errori || []).forEach(x => aggiungi(proposta, [h('span', { class: 'rosso-testo' }, x.descrizione || x.codice)]));
        } else if (d.tipo === 'ricevuta') {
          const scad = (d.scadenze || [])[0];
          aggiungi(proposta, [h('b', null, p.azione === 'gia' ? 'Già importata: la salto' : 'La aggiungo alle fatture ricevute' + (scad ? ', da pagare entro il ' + giornoBreve(scad.data) : '')),
            d.fornitoreNuovo && d.scelta === 'nuova' ? h('span', { class: 'tenue' }, 'Fornitore nuovo: lo creo dai dati dell\'XML') : null,
            d.scelta === 'nuova' ? h('label', { class: 'campo-in-riga' }, h('span', null, 'Categoria'), selezione([['materiale', 'Materiale'], ['consulenze', 'Consulenze'], ['servizi', 'Servizi'], ['utenze', 'Utenze'], ['affitto', 'Affitto'], ['altro', 'Altro']], d.categoria, x => { d.categoria = x; })) : null,
            p.idSpesa && d.scelta === 'nuova' ? h('label', { class: 'spunta-campo piccola' }, h('input', { type: 'checkbox', checked: !!d.idSpesa, onchange: e => { d.idSpesa = e.target.checked ? p.idSpesa : null; } }), 'Collegala alla spesa già fotografata') : null]);
        } else if (p.azione === 'gia') {
          aggiungi(proposta, [h('b', null, (d.avvisi && d.avvisi[0] ? d.avvisi[0].replace(/\.$/, '') : 'Già importata') + ': la salto')]);
        } else {
          const rif = riferimentoDi(d);
          const testi = {
            certa: 'È la ' + rif + ': ho trovato «Rif. Wisper ' + rif + '»',
            probabile: 'Probabilmente è la ' + rif + ': stesso cliente e stesso totale',
            diversa: 'Somiglia alla ' + rif + ', ma gli importi sono diversi',
            nessuna: d.fatturaCollegata ? 'Nota di credito per la fattura ' + d.fatturaCollegata.numero + ', senza bozza in Wisper' : 'Fatta fuori da Wisper: nessuna bozza combacia',
          };
          aggiungi(proposta, [h('b', null, testi[p.certezza] || testi.nessuna)]);
          if ((p.alternative || []).length && d.scelta === 'abbina') {
            aggiungi(proposta, [h('label', { class: 'campo-in-riga' }, h('span', null, 'Bozza'), selezione([[p.idFattura, p.riferimento]].concat(p.alternative.map(a => [a.idFattura || a.id, a.riferimento])), d.idFattura, x => { d.idFattura = Number(x); ridisegna(); }))]);
          }
          if (p.certezza === 'diversa' && (p.differenze || []).length) {
            const NOMI = { totale: 'Totale', compenso: 'Compenso', contributo: 'Contributo', iva: 'IVA', ritenuta: 'Ritenuta', anticipazioni: 'Spese anticipate', bollo: 'Bollo' };
            aggiungi(proposta, [h('div', { class: 'differenze' }, h('span', { class: 'etichetta' }, 'Bozza'), h('span', { class: 'etichetta' }, 'XML'), h('span'),
              p.differenze.map(x => [h('span', null, euro(x.bozza)), h('span', null, euro(x.xml)), h('span', { class: 'tenue' }, NOMI[x.campo] || x.campo)]))]);
            if ((p.righeMancanti || []).length && d.scelta === 'abbina') {
              const gruppi = Array.from(new Set(p.righeMancanti.map(r => r.gruppo).filter(Boolean)));
              aggiungi(proposta, [h('span', { class: 'etichetta' }, 'Tornano da fatturare'),
                gruppi.filter(g => (p.libera || []).indexOf(g) >= 0).map(g => h('label', { class: 'spunta-campo piccola' },
                  h('input', { type: 'checkbox', checked: d.libera.has(g), onchange: e => { if (e.target.checked) d.libera.add(g); else d.libera.delete(g); } }),
                  p.righeMancanti.filter(r => r.gruppo === g).map(r => r.descrizione + ' · ' + euro(r.importo)).join('; '))),
                p.righeMancanti.some(r => !r.gruppo || (p.libera || []).indexOf(r.gruppo) < 0) ? h('span', { class: 'tenue' }, 'Le altre righe mancanti restano fatturate: la parte che manca si fattura con una riga libera.') : null]);
            }
          }
          if ((d.scelta === 'senzaBozza' || (!d.scelta && p.azione === 'senzaBozza')) && d.tipoDocumento !== 'TD04') {
            if (d.clienteNuovo || !(d.controparte && d.controparte.idSoggetto)) {
              const clienti = W.clientiAttivi();
              aggiungi(proposta, [h('label', { class: 'campo-in-riga' }, h('span', null, 'Cliente'), selezione([['', 'Nuovo: lo creo dai dati dell\'XML']].concat(clienti.map(c => [c.id, c.nome])), d.creaCliente ? '' : d.idCliente,
                x => { d.creaCliente = !x; d.idCliente = x; }))]);
            }
            if ((p.collegabili || []).length) {
              aggiungi(proposta, [h('span', { class: 'etichetta' }, 'Era da fatturare in Wisper?'),
                p.collegabili.map(c => h('label', { class: 'spunta-campo piccola collegabile' }, h('input', { type: 'checkbox', checked: d.collega.has(c.gruppo), onchange: e => { if (e.target.checked) d.collega.add(c.gruppo); else d.collega.delete(c.gruppo); } }),
                  h('span', null, h('b', null, c.titolo + ' · ' + euro(c.importo)), c.spuntato ? h('span', { class: 'tenue' }, ' Stessi importi del compenso: spuntato, esce da Da fatturare') : null)))]);
            }
          }
          if (d.tipoDocumento === 'TD04' && (p.gruppiFattura || []).length) {
            aggiungi(proposta, [h('span', { class: 'etichetta' }, 'Cosa torna da fatturare?'),
              p.gruppiFattura.map(g => h('label', { class: 'spunta-campo piccola' }, h('input', { type: 'checkbox', checked: d.libera.has(g.gruppo), onchange: e => { if (e.target.checked) d.libera.add(g.gruppo); else d.libera.delete(g.gruppo); } }),
                (g.descrizione || g.gruppo) + ' · ' + euro(g.importo)))]);
          }
        }
        (d.avvisi || []).filter(a => p.azione !== 'gia').forEach(a => aggiungi(proposta, [h('span', { class: 'avviso-xml' }, a)]));

        // Cosa faccio: un pulsante che apre le scelte possibili.
        const opzioni = [];
        if (d.tipo === 'esito') { if (p.azione === 'abbina') opzioni.push('abbina'); opzioni.push('salta'); }
        else if (d.tipo === 'ricevuta') { if (p.azione !== 'gia') opzioni.push('nuova'); opzioni.push('salta'); }
        else if (p.azione === 'gia') opzioni.push('salta');
        else { if (p.idFattura) opzioni.push('abbina'); opzioni.push('senzaBozza', 'salta'); }
        const btn = h('button', { type: 'button', class: 'btn piccolo scelta-xml' + (d.scelta ? '' : ' da-scegliere'), 'aria-haspopup': 'menu' }, d.scelta ? testoScelta[d.scelta] : 'Scegli cosa fare', icona('giu', 16, 2.4));
        btn.addEventListener('click', () => apriMenu(btn, opzioni.map(x => ({ testo: testoScelta[x], scelta: d.scelta === x, fn: () => { d.scelta = x; ridisegna(); } }))));
        return h('div', { class: 'r riga-xml' + (d.scelta && d.scelta !== 'salta' ? ' scelta' : ''), style: { gridTemplateColumns: colonne } },
          cosa, h('span', { class: 'n forte' }, d.tipo === 'esito' ? '' : euro(k.totale)), proposta, h('span', null, pillola(certezza.testo, certezza.colore)), h('span', null, btn));
      }

      function riferimentoDi(d) {
        const p = d.proposta || {};
        if (!d.idFattura || d.idFattura === p.idFattura) return p.riferimento || '';
        const alt = (p.alternative || []).find(a => (a.idFattura || a.id) === d.idFattura);
        return alt ? alt.riferimento : p.riferimento || '';
      }

      async function confermaLettura(ris, docs) {
        const scelte = docs.filter(d => d.scelta && d.scelta !== 'salta').map(d => {
          const s = { chiave: d.chiave, azione: d.scelta };
          const p = d.proposta || {};
          if (d.scelta === 'abbina' && d.idFattura) s.idFattura = d.idFattura;
          if (d.scelta === 'abbina' && d.libera.size) s.libera = Array.from(d.libera);
          if (d.scelta === 'senzaBozza') {
            if (d.tipoDocumento !== 'TD04') {
              if (d.creaCliente) s.creaCliente = true; else if (d.idCliente) s.idCliente = d.idCliente;
              const voci = [];
              (p.collegabili || []).forEach(c => { if (d.collega.has(c.gruppo)) voci.push(...(c.voci || [])); });
              if (voci.length) s.collega = voci;
            } else if (d.libera.size) s.libera = Array.from(d.libera);
          }
          if (d.tipo === 'ricevuta') {
            s.categoria = d.categoria;
            if (d.idSpesa) s.idSpesa = d.idSpesa;
          }
          return s;
        });
        if (!scelte.length) { avviso('Scegli cosa fare con almeno un documento', true); return; }
        const r = await lavora('Confermo', () => Rete.post('/server/confermaXml', { idLettura: ris.idLettura, scelte }));
        if (!r) return;
        chiudi();
        const c = r.conteggi || {};
        const parti = [[c.abbinate, 'abbinata', 'abbinate'], [c.nuove, 'senza bozza', 'senza bozza'], [c.ricevute, 'ricevuta', 'ricevute'], [c.note, 'nota di credito', 'note di credito'], [c.esiti, 'esito', 'esiti']]
          .filter(x => x[0]).map(x => x[0] + ' ' + (x[0] === 1 ? x[1] : x[2]));
        avviso('Fatto: ' + (parti.join(', ') || 'niente di nuovo') + (c.saltate ? ', ' + c.saltate + (c.saltate === 1 ? ' saltata' : ' saltate') : ''));
        (r.avvisi || []).forEach(a => avviso(a, false, 8000));
        daRileggere();
        await W.rileggiRapportini();
        W.caricaDashboard();
        chiudiAnteprima();
        W.disegnaPagina();
      }
    }

    // ===================================================================== RICEVUTE

    /** 08/12/2026 (vendite.md §4.5): una riga di Acquisti apre la sua ricevuta nella finestra (era nella pagina Fatture). */
    async function apriRicevuta(id) {
      const r = await lavora('Apro la fattura ricevuta', () => Promise.all([Rete.get('/server/ricevute?stato=tutte'), leggiConti()]));
      if (!r) return;
      const x = ((r[0] && r[0].ricevute) || []).find(z => String(z.id) === String(id));
      if (!x) { avviso('Fattura ricevuta non trovata', true); return; }
      moduloRicevuta(x);
    }

    const CATEGORIE = { materiale: 'Materiale', consulenze: 'Consulenze', servizi: 'Servizi', utenze: 'Utenze', affitto: 'Affitto', altro: 'Altro' };

    /** Una fattura ricevuta: i conti, categoria e commessa, Segna pagata (giallo). Senza id: una ricevuta scritta a mano. */
    function moduloRicevuta(x0) {
      const nuova = !x0;
      const x = x0 ? JSON.parse(JSON.stringify(x0)) : { idFornitore: '', numero: '', data: oggi(), totale: '', imponibile: '', iva: '', ritenuta: '', categoria: 'materiale', idCommessa: '', descrizione: '', note: '', scadenze: [] };
      const daXml = x.origine === 'xml';
      const sola = !scrive() || x.stato === 'annullata';
      let chiudi;
      const zona = h('div', { class: 'fila' });
      const v = {
        fornitore: selezione([['', 'Scegli il fornitore']].concat(S.ana.fornitori.filter(f => !f.archiviato).map(f => [f.id, f.nome])), x.idFornitore, val => { x.idFornitore = val; }, { disabled: sola || !nuova }),
        numero: h('input', { type: 'text', value: x.numero || '', disabled: sola || !nuova }),
        data: h('input', { type: 'date', value: x.data || oggi(), disabled: sola || !nuova }),
        totale: h('input', { type: 'text', inputmode: 'decimal', value: x.totale !== '' ? C.numero(x.totale) : '', disabled: sola || !nuova }),
        imponibile: h('input', { type: 'text', inputmode: 'decimal', value: x.imponibile !== '' && x.imponibile !== undefined ? C.numero(x.imponibile) : '', disabled: sola || !nuova }),
        iva: h('input', { type: 'text', inputmode: 'decimal', value: x.iva !== '' && x.iva !== undefined ? C.numero(x.iva) : '', disabled: sola || !nuova }),
        ritenuta: h('input', { type: 'text', inputmode: 'decimal', value: C.num(x.ritenuta) ? C.numero(x.ritenuta) : '', disabled: sola || !nuova }),
        scadenza: h('input', { type: 'date', value: (x.scadenze[0] && x.scadenze[0].data) || '', disabled: sola || (daXml && !x.scadenzaStimata) || (!nuova && !x.scadenzaStimata) }),
        descrizione: h('input', { type: 'text', value: x.descrizione || '', disabled: sola || !nuova }),
        note: h('textarea', { rows: 2, disabled: sola }),
      };
      v.note.value = x.note || '';
      const commesse = S.ana.commesse.filter(m => !m.archiviata && !m.modello);
      const disegna = () => {
        svuota(zona);
        if (!nuova) {
          aggiungi(zona, [h('div', { class: 'pillole-testa' }, pillStato(x.statoVisto), x.origine === 'xml' ? pillola('Dall\'XML', 'grigio') : pillola('Scritta a mano', 'grigio'), x.scadenzaStimata ? pillola('Scadenza stimata', 'giallo') : null),
            h('div', { class: 'scheda conti-fattura conti-ricevuta' },
              [['Imponibile', x.imponibile], ['IVA', x.iva], ['Contributo', x.contributo], ['Bollo', x.bollo]].filter(r => C.num(r[1])).map(r => h('div', { class: 'rc' }, h('span', null, r[0]), h('span', null, euro(r[1])))),
              h('div', { class: 'rc-totale' }, h('span', null, 'Totale della fattura'), h('b', null, euro(x.totale))),
              C.num(x.ritenuta) ? h('div', { class: 'rc' }, h('span', null, 'Ritenuta (la versi tu con l\'F24, codice 1040)'), h('span', null, meno(x.ritenuta))) : null,
              h('div', { class: 'rc-netto' }, h('span', null, 'Da pagare'), h('b', null, euro(x.daPagare)))),
            (x.pagamenti || []).length ? h('div', { class: 'scheda righe' }, x.pagamenti.map(p => riga({ sinistra: quadrato('uscita', 'ico-grigio'), titolo: euro(p.importo), sotto: C.data(p.data) + (p.conto ? ' · ' + p.conto : ''), destra: pillStato(p.verificato ? 'Verificato in banca' : 'Registrato') }))) : null]);
        }
        if (nuova) {
          aggiungi(zona, [campo('Fornitore', v.fornitore), h('div', { class: 'riga-campi' }, campo('Numero', v.numero), campo('Data', v.data)),
            h('div', { class: 'riga-campi' }, campo('Totale', v.totale), campo('Imponibile', v.imponibile), campo('IVA', v.iva), campo('Ritenuta', v.ritenuta)),
            campo('Di cosa', v.descrizione)]);
        }
        aggiungi(zona, [h('div', { class: 'campo' }, h('label', null, 'Categoria'), h('div', { class: 'pillole' }, Object.keys(CATEGORIE).map(c => h('button', { type: 'button', class: 'pillola' + (x.categoria === c ? ' scelta' : ''), disabled: sola,
          'aria-pressed': x.categoria === c ? 'true' : 'false', onclick: () => { x.categoria = c; disegna(); } }, CATEGORIE[c])))),
        h('div', { class: 'riga-campi' }, campo('Commessa', selezione([['', 'Nessuna']].concat(commesse.map(m => [m.id, m.id + ' · ' + m.descrizione])), x.idCommessa || '', val => { x.idCommessa = val; }, { disabled: sola })),
          nuova || x.scadenzaStimata ? campo('Scadenza', v.scadenza) : null),
        // Fase 6 (§17.2): l'incarico del collaboratore (prende la commessa dell'incarico), il mezzo e lo strumento dei costi.
        f6.incarichi.length || x.idIncarico || f6.mezzi.length || f6.strumenti.length ? h('div', { class: 'riga-campi' },
          f6.incarichi.length || x.idIncarico ? campo('Incarico', selezione([['', 'Nessuno']].concat(f6.incarichi.map(i => [i.id, i.numero + ' · ' + i.titolo])).concat(x.idIncarico && !f6.incarichi.some(i => String(i.id) === String(x.idIncarico)) ? [[x.idIncarico, x.incarico || 'Incarico ' + x.idIncarico]] : []),
            x.idIncarico || '', val => { x.idIncarico = val; x.f6Toccato = true; }, { disabled: sola })) : null,
          f6.mezzi.length ? campo('Mezzo', selezione([['', 'Nessuno']].concat(f6.mezzi.map(m => [m.id, m.titolo])), x.idVeicolo || '', val => { x.idVeicolo = val; x.f6Toccato = true; }, { disabled: sola })) : null,
          f6.strumenti.length ? campo('Strumento', selezione([['', 'Nessuno']].concat(f6.strumenti.map(a => [a.id, a.codice + ' · ' + a.nome])), x.idAttrezzatura || '', val => { x.idAttrezzatura = val; x.f6Toccato = true; }, { disabled: sola })) : null) : null,
        campo('Note', v.note)]);
      };
      const f6 = { incarichi: [], mezzi: (S.ana.mezzi || []).filter(m => m.proprieta === 'studio'), strumenti: [] };
      // Gli incarichi del fornitore (collaboratori 1) e gli strumenti (mezzi 1) si leggono mentre la finestra è aperta.
      (async () => {
        try {
          if (puo('collaboratori') && x.idFornitore) f6.incarichi = ((await Rete.get('/server/incarichi?stato=tutti&idSoggetto=' + encodeURIComponent(x.idFornitore))).incarichi || []).filter(i => i.stato !== 'annullato');
          if (puo('mezzi')) f6.strumenti = (await Rete.get('/server/attrezzature')).attrezzature || [];
          if (document.body.contains(zona)) disegna();
        } catch (e) { /* senza: restano Commessa e Note */ }
      })();
      disegna();
      const salva = async () => {
        const r = {
          idFornitore: x.idFornitore, numero: v.numero.value.trim(), data: v.data.value, totale: RF.leggiImporto(v.totale.value), categoria: x.categoria, idCommessa: x.idCommessa || '', note: v.note.value,
        };
        if (!nuova) Object.assign(r, { id: x.id, idFornitore: x.idFornitore, numero: x.numero, data: x.data, totale: x.totale });
        if (x.f6Toccato) Object.assign(r, { idIncarico: x.idIncarico ? Number(x.idIncarico) : '', idVeicolo: x.idVeicolo ? Number(x.idVeicolo) : '', idAttrezzatura: x.idAttrezzatura ? Number(x.idAttrezzatura) : '' });
        if (nuova) {
          if (v.imponibile.value.trim()) r.imponibile = RF.leggiImporto(v.imponibile.value);
          if (v.iva.value.trim()) r.iva = RF.leggiImporto(v.iva.value);
          if (v.ritenuta.value.trim()) r.ritenuta = RF.leggiImporto(v.ritenuta.value);
          r.descrizione = v.descrizione.value.trim();
        }
        if ((nuova || x.scadenzaStimata) && v.scadenza.value) {
          const netto = nuova ? Math.round((C.num(r.totale) - C.num(r.ritenuta)) * 100) / 100 : C.num(x.netto);
          if (nuova || v.scadenza.value !== ((x.scadenze[0] && x.scadenze[0].data) || '')) r.scadenze = [{ data: v.scadenza.value, importo: netto }];
        }
        const ris = await lavora('Salvo la ricevuta', () => Rete.post('/server/salvaRicevuta', { ricevuta: r }));
        if (!ris) return;
        chiudi();
        avviso(nuova ? 'Fattura ricevuta aggiunta' : 'Ricevuta salvata');
        M.ricevute = null;
        W.disegnaPagina();
      };
      const annulla = async () => {
        const campoMotivo = h('input', { type: 'text' });
        let chiudi2;
        chiudi2 = finestra({ titolo: 'Annullare la ricevuta?', corpo: [h('p', { style: { margin: 0, fontSize: '16px' } }, 'Non si cancella: resta nell\'archivio, segnata come annullata, e non conta più nei pagamenti.'), campo('Perché', campoMotivo)],
          pulsanti: ['spazio', h('button', { type: 'button', class: 'btn testo grande', onclick: () => chiudi2() }, 'Lascia'), h('button', { type: 'button', class: 'btn grande pericolo', onclick: async () => {
            const r = await lavora('Annullo', () => Rete.post('/server/annullaRicevuta', { id: x.id, motivo: campoMotivo.value.trim() }));
            if (!r) return;
            chiudi2(); chiudi(); M.ricevute = null; avviso('Ricevuta annullata'); W.disegnaPagina();
          } }, 'Annulla la ricevuta')] });
      };
      const altro = !nuova && scrive() && x.stato !== 'annullata' ? h('button', { type: 'button', class: 'tondo piccolo', 'aria-label': 'Altre azioni', title: 'Altre azioni' }, icona('altro', 18)) : null;
      if (altro) altro.addEventListener('click', () => apriMenu(altro, [x.file ? { testo: 'XML ricevuto', fn: () => W.apriFile({ id: x.file.id, nome: x.file.nome }) } : null, { testo: 'Annulla la ricevuta', pericolo: true, fn: annulla }]));
      const pagabile = !nuova && scriveBanche() && x.stato !== 'annullata' && C.num(x.daPagare) > 0.004;
      chiudi = finestra({
        titolo: nuova ? 'Nuova fattura ricevuta' : x.fornitore + ' · fattura ' + x.numero, testaExtra: altro, corpo: [zona],
        pulsanti: sola ? ['spazio', h('button', { type: 'button', class: 'btn grande', onclick: () => chiudi() }, 'Chiudi')] : ['spazio',
          h('button', { type: 'button', class: 'btn testo grande', onclick: () => chiudi() }, 'Annulla'),
          h('button', { type: 'button', class: 'btn grande' + (pagabile ? '' : ' giallo'), onclick: salva }, 'Salva'),
          pagabile ? h('button', { type: 'button', class: 'btn grande giallo', onclick: () => { chiudi(); W.Banche.segnaPagamento({ ricevuta: x }, () => { daRileggere(); W.disegnaPagina(); }); } }, 'Segna pagata') : null],
      });
    }

    return { vista, M, daRileggere, incorporaDaFatturare, fasciaRegole, schedaConti, importaXml, paginaBozza, anteprima, nuovaProforma, avvisoDaRapportini,
      apriRicevuta, moduloRicevuta, nuovaFattura, chiudiAnteprima: () => chiudiAnteprima() };
  };
})(window);
