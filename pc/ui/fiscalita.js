/*
 * Wisper Ufficio: Fiscalità (docs/gestionale/fiscalita.md, 30/11/2026; prototipo docs/prototipo/Fiscalita.html).
 *
 * Tre parti in cima: Spese personali (#fiscalita/spese, quella che si apre da sola), Pagamenti e tasse
 * (#fiscalita/tasse), Dichiarazione dei redditi (#fiscalita/dichiarazione, anche con l'anno). Le voci delle prime due
 * sono gli impegni di Banche con la sezione, la categoria di un elenco fisso, la tipologia, l'anno di riferimento e la
 * data del documento: qui si pagano senza la banca (una data, niente conto, niente movimento) e ognuna ha il suo
 * documento e, pagata, la sua quietanza. La dichiarazione è una pagina per anno con nove parti: le voci ci entrano da
 * sole dal loro anno di riferimento.
 *
 * Non è un permesso nuovo: la vede chi vede Banche e i soldi, scrive chi ha Banche 2. I pezzi comuni con le entrate
 * attese di Banche (documenti, promemoria, la finestra dell'importo) vengono da scadenziario.js (W.Banche.SC.pezzi).
 */
(function (radice) {
  'use strict';

  radice.WisperFiscalita = function (W) {
    const { S, C, B, Rete } = W;
    const RF = radice.WisperRegoleFatture;
    const RFi = radice.WisperRegoleFiscalita;
    const { h, aggiungi, svuota, icona, pillola, avviso, lavora, finestra, conferma, apriMenu, campo, selezione, segmenti, cerca, segnaposto } = B;
    const pezzi = () => W.Banche.SC.pezzi;
    const scrive = () => W.puo('banche', 2) && W.soldi();
    const oggi = () => C.oggiIso();
    const euro = n => C.euro(n);
    const breve = iso => (iso ? W.dataBreve(iso) : '');
    const lunga = iso => (iso ? iso.slice(8, 10) + '/' + iso.slice(5, 7) + '/' + iso.slice(0, 4) : '');
    const annoOggi = () => Number(oggi().slice(0, 4));
    const piuGiorni = (iso, n) => { const d = new Date(iso + 'T12:00:00'); d.setDate(d.getDate() + n); return d.getFullYear() + '-' + String(d.getMonth() + 1).padStart(2, '0') + '-' + String(d.getDate()).padStart(2, '0'); };
    const plurale = (n, uno, piu) => (n === 1 ? '1 ' + uno : n + ' ' + piu);
    const PARTI_PAGINA = [['spese', 'Spese personali'], ['tasse', 'Pagamenti e tasse'], ['dichiarazione', 'Dichiarazione dei redditi']];
    const PAROLE = {
      spese: { nuova: 'Nuova spesa', cerca: 'Cerca una spesa', aggiunta: 'Spesa aggiunta', nessuna: 'Nessuna spesa.' },
      tasse: { nuova: 'Nuovo pagamento', cerca: 'Cerca un pagamento', aggiunta: 'Pagamento aggiunto', nessuna: 'Nessun pagamento.' },
    };
    const RIPETI = [['mai', 'Mai'], ['mese', 'Ogni mese'], ['tremesi', 'Ogni 3 mesi'], ['seimesi', 'Ogni 6 mesi'], ['anno', 'Ogni anno'], ['altro', 'Altro…']];
    const REGOLE = { mese: { regola: 'mesi', ogni: 1 }, tremesi: { regola: 'mesi', ogni: 3 }, seimesi: { regola: 'mesi', ogni: 6 }, anno: { regola: 'anni', ogni: 1 } };
    const ripetiDi = r => { if (!r) return 'mai'; const n = Number(r.ogni) || 1; if (r.regola === 'anni') return n === 1 ? 'anno' : 'altro'; return n === 1 ? 'mese' : n === 3 ? 'tremesi' : n === 6 ? 'seimesi' : 'altro'; };

    const filtriNuovi = () => ({ segmento: 'aperte', anno: '', categoria: '', testo: '' });
    const M = {
      filtri: { spese: filtriNuovi(), tasse: filtriNuovi() }, dati: { spese: null, tasse: null }, fiscale: null, giro: 0, timer: null,
      apriVoce: null, pronta: null, dich: null, parte: 'sintesi',
    };
    /** Entrando in una pagina si rilegge (il telefono o un'altra persona possono aver cambiato); fuori dalla dichiarazione si torna alla Sintesi. */
    function daRileggere() {
      M.dati.spese = null;
      M.dati.tasse = null;
      M.dich = null;
      if (W.percorso().indexOf('fiscalita/dichiarazione') !== 0) M.parte = 'sintesi';
    }

    const aperta = x => x && (x.stato === 'aperto' || x.stato === 'in_parte') && !x.annullato;
    const coloreDoc = x => (x.statoDocumenti === 'mancano' ? 'rosso' : x.statoDocumenti === 'completi' ? 'verde' : 'grigio');
    /** La parola dei soldi: una voce pagata dice quando. */
    const parolaSoldi = x => (x.proposta && x.stato !== 'pagato' ? 'Proposta' : x.stato === 'pagato' && x.dataPagamento ? 'Pagato il ' + breve(x.dataPagamento) : x.statoVisto);
    const quantiDocumenti = x => { const a = x.allegati || {}; return (a.iniziale || 0) + (a.disposizione || 0) + (a.altro || 0); };
    /** Le categorie di una parte: quelle del server (con le tipologie già usate), o l'elenco fisso finché non sono arrivate. */
    const categorieDi = sez => ((M.fiscale || RFi.liste())[sez] || []);

    function conDati(contenitore, prepara, disegna) {
      const zona = h('div', { class: 'sezione' }, segnaposto(4, 64));
      aggiungi(contenitore, [zona]);
      prepara().then(() => { zona.remove(); disegna(); }).catch(e => {
        if (e && e.accesso === false) return;
        aggiungi(svuota(zona), [h('div', { class: e && e.rete ? 'banda calma' : 'banda' }, icona('avviso', 20), h('span', { class: 'spazio' }, (e && e.message) || String(e)),
          h('button', { type: 'button', class: 'btn piccolo', onclick: () => { daRileggere(); W.disegnaPagina(); } }, 'Riprova'))]);
      });
    }

    function testata(titolo, destra) {
      return h('div', { class: 'testata alta' }, h('div', { class: 'titoli' }, h('span', { class: 'dove' }, 'Fiscalità'), h('h1', null, titolo)),
        destra ? h('div', { class: 'azioni-testa' }, destra) : null);
    }

    function segmentiFiscalita(parte) {
      return segmenti(PARTI_PAGINA, parte, x => W.vai('#fiscalita/' + x), 'segmenti-fatt');
    }

    // ===================================================================== la pagina

    function vista(pagina, a1, a2, filtro) {
      const f = filtro || {};
      if (a1 === 'voce' && a2) { voceDaIndirizzo(pagina, a2); return; }
      if (a1 === 'dichiarazione') { paginaDichiarazione(pagina, a2, f); return; }
      const sez = a1 === 'tasse' ? 'tasse' : 'spese';
      if (f.proposte) M.filtri.tasse.segmento = 'proposte';
      if (f.segmento && ['aperte', 'tutte', 'proposte'].indexOf(f.segmento) >= 0) M.filtri[sez].segmento = f.segmento;
      if (f.voce || f.id) M.apriVoce = f.voce || f.id;
      paginaElenco(pagina, sez);
    }

    /** #fiscalita/voce/<id>: si legge la voce, si va alla sua parte e lì si apre la scheda (un'entrata si apre in Banche). */
    function voceDaIndirizzo(pagina, id) {
      aggiungi(pagina, [testata('Fiscalità'), segmentiFiscalita('')]);
      let s = null;
      conDati(pagina, async () => { s = await Rete.get('/server/voce?id=' + encodeURIComponent(id)); }, () => {
        const sez = s.impegno.sezione;
        if (!sez) { S.filtroBanche = { voce: s.impegno.id }; location.replace('#banche/entrate'); return; }
        M.apriVoce = s.impegno.id;
        M.pronta = s;
        location.replace('#fiscalita/' + sez);
      });
    }

    // ===================================================================== l'elenco di una parte

    function domanda(sez) {
      const f = M.filtri[sez];
      const q = { sezione: sez, segmento: f.segmento };
      // "Da fare" non guarda l'anno (una tassa dell'anno scorso ancora da pagare deve vedersi); "Tutte" sì.
      if (f.segmento === 'tutte') q.anno = f.anno || String(annoOggi());
      if (f.categoria) q.categoria = f.categoria;
      if (f.testo) q.testo = f.testo;
      return '?' + new URLSearchParams(q).toString();
    }

    function paginaElenco(pagina, sez) {
      const p = PAROLE[sez];
      const barra = h('div', { class: 'filtri filtri-voci' });
      const zona = h('div', { class: 'zona-fisc' }, segnaposto(4, 64));
      const giallo = scrive() ? h('button', { type: 'button', class: 'btn giallo', 'data-azione': 'nuova-voce', onclick: () => moduloVoce(sez, null, salvata) }, icona('piu', 18, 2.6), p.nuova) : null;
      aggiungi(pagina, [testata(RFi.NOMI_SEZIONI[sez], giallo), segmentiFiscalita(sez), barra, zona]);
      carica(sez, barra, zona, false);
    }

    /** Dopo un salvataggio: tutto si rilegge; di una voce nuova l'avviso offre la scheda (può non stare nel filtro che si guarda). */
    function salvata(ris) {
      rinfresca();
      if (ris && ris.nuova && ris.impegno) avviso(PAROLE[ris.impegno.sezione === 'tasse' ? 'tasse' : 'spese'].aggiunta + (ris.occorrenze ? ': ' + plurale(ris.occorrenze, 'periodo', 'periodi') + ' nei prossimi 12 mesi' : ''),
        false, null, { testo: 'Apri', fn: () => apriScheda(ris.impegno.id) });
    }

    function rinfresca() { daRileggere(); W.Banche.daRileggere(); W.caricaDashboard(); W.disegnaPagina(); }

    /** Legge le voci col filtro di adesso. soloElenco: la barra dei filtri resta com'è (si sta scrivendo nel Cerca). */
    async function carica(sez, barra, zona, soloElenco) {
      const giro = ++M.giro;
      let d;
      try { d = await Rete.get('/server/scadenzeSoldi' + domanda(sez)); } catch (e) {
        if (giro !== M.giro || (e && e.accesso === false)) return;
        aggiungi(svuota(zona), [h('div', { class: e && e.rete ? 'banda calma' : 'banda' }, icona('avviso', 20), h('span', { class: 'spazio' }, (e && e.message) || String(e)),
          h('button', { type: 'button', class: 'btn piccolo', onclick: () => W.disegnaPagina() }, 'Riprova'))]);
        return;
      }
      if (giro !== M.giro) return;
      M.dati[sez] = d;
      if (d.fiscale) M.fiscale = d.fiscale;
      if (!soloElenco) disegnaBarra(sez, barra, zona);
      disegnaElenco(sez, zona);
      if (M.apriVoce) {
        const id = M.apriVoce;
        const pronta = M.pronta && String(M.pronta.impegno.id) === String(id) ? M.pronta : null;
        M.apriVoce = null;
        M.pronta = null;
        W.Banche.apriVoce(id, pronta);
      }
    }

    function disegnaBarra(sez, barra, zona) {
      const f = M.filtri[sez];
      const d = M.dati[sez];
      const c = d.conteggi || {};
      const cambia = (k, v) => { f[k] = v; W.disegnaPagina(); };
      const scelto = f.anno || String(annoOggi());
      const anni = (d.anni || []).map(String);
      if (scelto !== 'tutti' && anni.indexOf(scelto) < 0) anni.unshift(scelto);
      aggiungi(svuota(barra), [
        f.segmento === 'proposte'
          ? h('button', { type: 'button', class: 'pillola scelta', title: 'Torna a Da fare', onclick: () => cambia('segmento', 'aperte') }, 'Proposte di Wisper', icona('chiudi', 14, 2.6))
          : segmenti([['aperte', 'Da fare'], ['tutte', 'Tutte']], f.segmento, x => cambia('segmento', x)),
        sez === 'tasse' && c.proposte && f.segmento !== 'proposte'
          ? h('button', { type: 'button', class: 'pillola', 'data-azione': 'proposte-voci', onclick: () => cambia('segmento', 'proposte') }, 'Proposte di Wisper · ' + c.proposte) : null,
        f.segmento === 'tutte' ? selezione(anni.map(a => [a, 'Anno ' + a]).concat([['tutti', 'Tutti gli anni']]), scelto, x => cambia('anno', x), { 'aria-label': 'Anno di riferimento' }) : null,
        selezione([['', 'Ogni categoria']].concat(categorieDi(sez).map(k => [k.id, k.nome])), f.categoria, x => cambia('categoria', x), { 'aria-label': 'Categoria' }),
        cerca(f.testo, PAROLE[sez].cerca, x => { f.testo = x; clearTimeout(M.timer); M.timer = setTimeout(() => carica(sez, barra, zona, true), 400); })]);
    }

    function disegnaElenco(sez, zona) {
      const f = M.filtri[sez];
      const d = M.dati[sez];
      const voci = d.voci || [];
      const t = d.totali || {};
      svuota(zona);
      if (f.segmento === 'tutte') {
        const quale = f.anno === 'tutti' ? 'Tutti gli anni' : 'Anno ' + (f.anno || annoOggi());
        const pagate = voci.filter(x => x.stato === 'pagato').length;
        const aperte = voci.filter(aperta).length;
        aggiungi(zona, [h('div', { class: 'tre-riquadri', 'data-zona': 'totali' },
          W.riquadro('Totale · ' + quale, euro(t.importo), plurale(voci.length, 'voce', 'voci')),
          W.riquadro('Pagato', euro(t.pagato), pagate ? plurale(pagate, 'pagata', 'pagate') : 'ancora niente'),
          W.riquadro('Da pagare', euro(t.daPagare), aperte ? plurale(aperte, 'aperta', 'aperte') : 'niente da pagare'))]);
      }
      const conProposte = scrive() && voci.some(x => x.proposta && aperta(x));
      const colonne = '82px minmax(0, 1fr) 112px 150px 236px ' + (conProposte ? '104px' : '24px');
      const tab = h('div', { class: 'tab tab-voci tab-fisc' }, h('div', { class: 'r testa', style: { gridTemplateColumns: colonne } },
        h('span', null, 'Data'), h('span', null, 'Voce'), h('span', { class: 'n' }, 'Importo'), h('span', null, 'Soldi'), h('span', null, 'Documenti'), h('span', null, '')));
      voci.forEach(x => {
        const data = x.dataDocumento || x.scadenza;
        const parola = parolaSoldi(x);
        const sotto = [x.categoriaNome, x.tipologia, aperta(x) && x.scadenza && x.scadenza !== data ? 'scade il ' + breve(x.scadenza) : ''].filter(Boolean).join(' · ');
        const mancano = (x.documentiMancanti || []).length > 0;
        aggiungi(tab, [h('div', { class: 'r cliccabile' + (aperta(x) || mancano ? '' : ' spento'), style: { gridTemplateColumns: colonne }, role: 'button', tabindex: '0', 'data-voce': x.id,
          onclick: () => apriScheda(x.id), onkeydown: e => { if (e.key === 'Enter') apriScheda(x.id); } },
        h('span', null, breve(data), data && data.slice(0, 4) !== oggi().slice(0, 4) ? h('span', { class: 'tenue piccolo' }, ' ' + data.slice(0, 4)) : null),
        h('span', { class: 'doppia' }, h('span', null, x.descrizione), h('span', null, sotto)),
        h('span', { class: 'n forte' }, x.importo === null || x.importo === undefined ? h('span', { class: 'tenue' }, 'da scrivere') : euro(x.importo)),
        h('span', null, pillola(parola, RF.coloreStato(parola))),
        // Lo stato dei documenti si dice solo quando manca qualcosa.
        h('span', null, mancano ? pillola(x.statoDocumentiVisto, 'rosso') : null),
        h('span', { class: 'icone-voce' },
          x.promemoriaAttivi ? h('span', { class: 'tenue', title: x.prossimoPromemoria ? 'Prossimo promemoria: ' + lunga(x.prossimoPromemoria) : 'Promemoria' }, icona('campana', 16, 2.2)) : null,
          x.proposta && aperta(x) && scrive() ? h('button', { type: 'button', class: 'btn piccolo', onclick: async e => { e.stopPropagation(); if (await confermaProposta(x)) rinfresca(); } }, 'Conferma') : null))]);
      });
      if (!voci.length) aggiungi(tab, [h('p', { class: 'vuoto' }, f.segmento === 'aperte' ? 'Niente da fare.' : f.segmento === 'proposte' ? 'Nessuna proposta.' : PAROLE[sez].nessuna)]);
      aggiungi(zona, [tab]);
    }

    async function confermaProposta(x) {
      const r = await lavora('Confermo', () => Rete.post('/server/confermaImpegno', { id: x.id }));
      if (r) avviso('Proposta confermata: ' + x.descrizione);
      return r;
    }

    // ===================================================================== la scheda di una voce

    async function apriScheda(id, pronta) {
      const s = pronta || await lavora('Apro la voce', () => Rete.get('/server/voce?id=' + encodeURIComponent(id)));
      if (!s) return;
      // Un'entrata non è di Fiscalità: la sua scheda è quella di Banche.
      if (!s.impegno.sezione) { W.Banche.apriVoce(id, s); return; }
      if (s.proposte && s.proposte.fiscale) M.fiscale = s.proposte.fiscale;
      let chiudi;
      let cambiata = false;
      let chiusa = false;
      const zona = h('div', { class: 'scheda-voce' });
      const rileggi = async nuova => {
        const r = nuova || await Rete.get('/server/voce?id=' + encodeURIComponent(id)).catch(e => { avviso(e.message, true); return null; });
        if (!r) return;
        Object.assign(s, r);
        disegna();
      };
      // Le azioni rispondono con la scheda intera (impegno e allegati): allora non si rilegge.
      // (Un "Annulla" premuto nell'avviso dopo aver chiuso la scheda: si rifà la pagina.)
      const fatto = r => { if (chiusa) { rinfresca(); return null; } cambiata = true; daRileggere(); W.Banche.daRileggere(); return rileggi(r && r.impegno && r.allegati ? r : null); };
      const disegna = () => {
        aggiungi(svuota(zona), [corpoScheda(s, fatto, () => chiudi())]);
        const t = document.querySelector('.finestra.scheda-voce-f .testa-f h2');
        if (t) t.textContent = s.impegno.descrizione;
      };
      disegna();
      const altro = scrive() && !s.impegno.annullato ? h('button', { type: 'button', class: 'tondo piccolo', 'aria-label': 'Altre azioni', title: 'Altre azioni' }, icona('altro', 18)) : null;
      if (altro) {
        altro.addEventListener('click', () => apriMenu(altro, [
          { testo: 'Cambia la voce', fn: () => moduloVoce(s.impegno.sezione, s.impegno, () => fatto()) },
          // Una voce pagata non si toglie: prima "Non è pagata", che sta in vista nella scheda.
          s.impegno.pagato > 0 ? null : { testo: 'Togli la voce', pericolo: true, fn: async () => { if (await pezzi().togliVoce(s.impegno)) { cambiata = true; chiudi(); } } },
        ]));
      }
      chiudi = finestra({ titolo: s.impegno.descrizione, larghezza: 'larga scheda-voce-f', testaExtra: altro, corpo: [zona], fuoco: false,
        allaChiusura: () => { chiusa = true; if (cambiata) rinfresca(); },
        pulsanti: ['spazio', h('button', { type: 'button', class: 'btn grande', onclick: () => chiudi() }, 'Chiudi')] });
    }

    function corpoScheda(s, fatto, chiudiScheda) {
      const x = s.impegno;
      const P = pezzi();
      const sc = scrive() && !x.annullato;
      const azione = sc ? RFi.azionePrincipale(x) : '';
      const parola = parolaSoldi(x);
      const pulsanteGiallo = {
        conferma: () => h('button', { type: 'button', class: 'btn giallo', 'data-azione': 'principale', onclick: async () => { const r = await confermaProposta(x); if (r) fatto(); } }, icona('spunta', 18, 2.6), 'Conferma'),
        importo: () => h('button', { type: 'button', class: 'btn giallo', 'data-azione': 'principale', onclick: () => P.scriviImporto(x, fatto) }, 'Scrivi l\'importo'),
        paga: () => h('button', { type: 'button', class: 'btn giallo', 'data-azione': 'principale', onclick: () => segnaPagata(x, fatto) }, icona('spunta', 18, 2.6), 'Segna pagata'),
        quietanza: () => h('button', { type: 'button', class: 'btn giallo', 'data-azione': 'principale', onclick: () => allega(x, 'quietanza', fatto) }, icona('carica', 18, 2.2), 'Allega la quietanza'),
      }[azione];
      // In alto: i soldi e i documenti, separati.
      const testa = h('div', { class: 'testa-voce' },
        h('div', { class: 'cifre-voce' },
          h('div', null, h('span', { class: 'etichetta' }, 'Importo'), h('b', { class: 'importo-voce' }, x.importo === null || x.importo === undefined ? 'da scrivere' : euro(x.importo))),
          h('div', null, h('span', { class: 'etichetta' }, 'Scadenza'), h('b', { class: x.scaduto ? 'rosso-testo' : '' }, lunga(x.scadenza))),
          h('div', null, h('span', { class: 'etichetta' }, 'Soldi'), pillola(parola, RF.coloreStato(parola)), x.pagato > 0 && x.stato !== 'pagato' ? h('span', { class: 'tenue' }, 'restano ' + euro(x.daPagare)) : null),
          h('div', null, h('span', { class: 'etichetta' }, 'Documenti'), pillola(x.statoDocumentiVisto, coloreDoc(x)))),
        h('p', { class: 'tenue sotto-voce' }, [x.sezioneNome, x.categoriaNome, x.tipologia, x.annoRiferimento ? 'anno ' + x.annoRiferimento : '', x.soggetto, x.ripete].filter(Boolean).join(' · ')),
        x.dettagli ? h('p', { class: 'dettagli-voce' }, x.dettagli) : null,
        sc ? h('div', { class: 'azioni-voce' },
          pulsanteGiallo ? pulsanteGiallo() : null,
          h('button', { type: 'button', class: 'btn', onclick: () => moduloVoce(x.sezione, x, () => fatto()) }, 'Cambia la voce')) : null);

      // Il documento (tutto quello che non è la quietanza).
      const documenti = s.allegati.filter(a => a.ruolo !== 'quietanza');
      const doc = P.sezione('Documento', sc ? h('button', { type: 'button', class: 'btn piccolo', onclick: () => allega(x, 'iniziale', fatto) }, icona('carica', 16, 2.2), 'Allega il documento') : null, [
        x.dataDocumento ? h('p', { class: 'tenue' }, 'Data del documento: ' + lunga(x.dataDocumento)) : null,
        documenti.length ? h('div', { class: 'lista-voce' }, documenti.map(a => P.rigaAllegato(a, x, sc, fatto)))
          : h('div', { class: 'banda calma' }, icona('avviso', 18), h('span', { class: 'spazio' }, 'Manca il documento'))]);

      // Il pagamento: senza la banca (una data), o con un movimento di prima.
      const righePagamento = [];
      if (x.pagatoConMovimento) {
        righePagamento.push(h('div', { class: 'banda calma' }, icona('banca', 18), h('span', { class: 'spazio' }, 'Pagata con un movimento in Banche'),
          h('button', { type: 'button', class: 'btn piccolo', onclick: () => { chiudiScheda(); W.vai('#banche/movimenti'); } }, 'Apri i movimenti')));
        if (s.pagamenti.length) righePagamento.push(h('div', { class: 'lista-voce' }, s.pagamenti.map(m => h('div', { class: 'riga-voce' },
          h('span', null, lunga(m.data)), h('b', null, euro(m.abbinato || m.importo)), h('span', { class: 'tenue' }, [m.modalita, m.conto].filter(Boolean).join(' · '))))));
      }
      if (x.pagatoFuori > 0) {
        righePagamento.push(h('div', { class: 'riga-voce', 'data-zona': 'pagata' }, icona('spunta', 18, 2.6),
          h('span', null, (x.stato === 'pagato' ? 'Pagata il ' : 'Pagata in parte il ') + lunga(x.dataPagamento)), h('b', null, euro(x.pagatoFuori)),
          x.stato !== 'pagato' ? h('span', { class: 'tenue' }, 'restano ' + euro(x.daPagare)) : null,
          // Un oggetto bloccato dice lì come si sblocca: il pulsante sta in vista, non nel menu.
          sc ? h('button', { type: 'button', class: 'btn piccolo a-destra', 'data-azione': 'non-pagata', onclick: () => nonPagata(x, fatto) }, 'Non è pagata') : null));
      }
      if (!righePagamento.length) righePagamento.push(h('p', { class: 'tenue' }, 'Non ancora pagata' + (x.scadenza ? ' · scade il ' + lunga(x.scadenza) : '')));
      const pagamento = P.sezione('Pagamento', null, righePagamento);

      const quietanza = P.sezione('Quietanza', sc && x.quietanza !== 'arrivata' && azione !== 'quietanza'
        ? h('button', { type: 'button', class: 'btn piccolo', onclick: () => allega(x, 'quietanza', fatto) }, icona('carica', 16, 2.2), 'Allega la quietanza') : null, statoQuietanza(s, sc, fatto));

      // I promemoria della scadenza.
      const prom = s.promemoria.filter(p => p.tipo === 'scadenza');
      const promemoria = P.sezione('Promemoria', sc ? h('button', { type: 'button', class: 'btn piccolo', onclick: () => P.modificaPromemoria(x, prom, fatto) }, 'Cambia i promemoria') : null,
        prom.length ? h('div', { class: 'lista-voce' }, prom.map(p => h('div', { class: 'riga-voce' }, icona('campana', 16, 2.2), h('span', null, p.frase),
          h('span', { class: 'tenue' }, [p.interno ? 'campanella' : '', p.email ? 'email' : ''].filter(Boolean).join(' e ')),
          h('span', { class: 'tenue' }, !aperta(x) ? 'non serve più: pagata' : p.prossimo ? (p.prossimo <= oggi() ? 'oggi' : 'prossimo ' + lunga(p.prossimo)) : 'già partito')))) : h('p', { class: 'tenue' }, 'Nessun promemoria della scadenza.'));

      // I dati per pagare e il link (pagare dentro Wisper non c'è: qui si segna quello fatto fuori).
      const datiPagare = [['Beneficiario', x.beneficiario], ['IBAN', x.iban ? RF.ibanAGruppi(x.iban) : ''], ['Causale', x.causale], ['Avviso pagoPA', x.avvisoPagopa]].filter(r => r[1]);
      const pagare = datiPagare.length || x.linkPagamento ? P.sezione('Per pagare', x.linkPagamento ? h('button', { type: 'button', class: 'btn piccolo', onclick: () => P.apriLink(x.linkPagamento) }, icona('link', 16, 2.2), 'Apri il link per pagare') : null,
        datiPagare.length ? h('div', { class: 'griglia-dati' }, datiPagare.map(r => [h('span', { class: 'tenue' }, r[0]), h('span', { class: 'copiabile' }, r[1],
          h('button', { type: 'button', class: 'btn testo piccolo', title: 'Copia', onclick: () => P.copia(r[1].replace(/\s/g, r[0] === 'IBAN' || r[0] === 'Avviso pagoPA' ? '' : ' ')) }, 'Copia'))])) : null) : null;

      // La dichiarazione dei redditi: la voce ci entra da sola dal suo anno di riferimento.
      const dich = x.annoRiferimento ? P.sezione('Dichiarazione dei redditi', null, h('div', { class: 'lista-voce' },
        h('div', { class: 'riga-voce cliccabile', role: 'button', tabindex: '0', 'data-azione': 'apri-dichiarazione',
          onclick: () => { chiudiScheda(); W.vai('#fiscalita/dichiarazione/' + x.annoRiferimento); }, onkeydown: e => { if (e.key === 'Enter') e.currentTarget.click(); } },
        icona('scudo', 16, 2.2), h('span', null, 'Entra nella dichiarazione dei redditi ' + x.annoRiferimento), h('span', { class: 'freccia a-destra' }, icona('freccia', 16, 2.2))))) : null;

      const coll = [x.commessa ? h('button', { type: 'button', class: 'pill p-grigio', onclick: () => { chiudiScheda(); W.vai('#commesse/' + encodeURIComponent(x.idCommessa)); } }, 'Commessa ' + x.commessa) : null,
        x.ricevuta ? h('button', { type: 'button', class: 'pill p-grigio', onclick: () => { chiudiScheda(); W.vaiA({ pagina: 'ricevuta', id: x.idRicevuta }); } }, 'Fattura ricevuta ' + x.ricevuta) : null].filter(Boolean);
      const collegamenti = coll.length ? P.sezione('Collegata a', null, h('div', { class: 'pillole' }, coll)) : null;

      const storico = s.serie.length > 1 ? P.sezione('Gli altri periodi', null, h('div', { class: 'lista-voce' }, s.serie.map(o => h('div', { class: 'riga-voce' + (o.questa ? ' questa' : ' cliccabile'), role: o.questa ? null : 'button', tabindex: o.questa ? null : '0',
        onclick: o.questa ? null : () => { chiudiScheda(); apriScheda(o.id); } },
      h('span', null, lunga(o.scadenza)), h('b', null, o.importo === null ? 'da scrivere' : euro(o.importo)), pillola(o.statoVisto, RF.coloreStato(o.statoVisto)),
      h('span', { class: 'tenue' }, o.quantiAllegati ? plurale(o.quantiAllegati, 'documento', 'documenti') : 'nessun documento'), o.questa ? h('span', { class: 'tenue' }, 'questa') : null)))) : null;

      return [testa, h('div', { class: 'colonne-voce' }, h('div', null, doc, pagamento, quietanza), h('div', null, promemoria, pagare, dich, collegamenti, storico, x.note ? P.sezione('Note', null, h('p', null, x.note)) : null))];
    }

    /** La quietanza: allegata, mancante (Rimanda il promemoria, Non serve), non attesa (Aspetto la quietanza), o ancora niente (non è pagata). */
    function statoQuietanza(s, sc, fatto) {
      const x = s.impegno;
      const P = pezzi();
      const allegate = s.allegati.filter(a => a.ruolo === 'quietanza');
      const q = s.promemoria.find(p => p.tipo === 'quietanza' && p.stato === 'attivo');
      const dice = async corpo => { const r = await lavora('Salvo', () => Rete.post('/server/quietanza', Object.assign({ idImpegno: x.id }, corpo))); if (r) fatto(r); return r; };
      if (x.quietanza === 'arrivata' || allegate.length) {
        return [h('div', { class: 'banda calma' }, icona('spunta', 18, 2.4), h('span', { class: 'spazio' }, 'Quietanza allegata')),
          h('div', { class: 'lista-voce' }, allegate.map(a => P.rigaAllegato(a, x, sc, fatto)))];
      }
      if (x.quietanza === 'attesa') {
        return h('div', { class: 'banda giallina banda-quietanza', 'data-zona': 'manca-quietanza' }, icona('avviso', 18),
          h('span', { class: 'spazio' }, 'Manca la quietanza' + (q ? ' · promemoria il ' + lunga(q.prossimo || q.data) + (q.ripetiGiorni ? ', poi ogni ' + q.ripetiGiorni + ' giorni' : '') : '')),
          sc && q ? h('button', { type: 'button', class: 'btn piccolo', onclick: () => P.rimanda(q, fatto) }, 'Rimanda') : null,
          sc && !q ? h('button', { type: 'button', class: 'btn piccolo', onclick: async () => { if (await dice({ attesa: true, fraGiorni: 5 })) avviso('Te lo ricordo fra 5 giorni'); } }, 'Ricordamelo fra 5 giorni') : null,
          sc ? h('button', { type: 'button', class: 'btn piccolo', 'data-azione': 'non-serve', onclick: () => dice({ attesa: false }) }, 'Non serve') : null);
      }
      if (x.pagato > 0) {
        return h('div', { class: 'riga-voce' }, h('span', null, x.quietanzaNonServe ? 'Non serve' : 'Nessuna quietanza attesa'),
          sc ? h('button', { type: 'button', class: 'btn piccolo a-destra', 'data-azione': 'aspetto-quietanza', onclick: async () => { if (await dice({ attesa: true, fraGiorni: 5 })) avviso('Aspetto la quietanza: te lo ricordo fra 5 giorni'); } }, 'Aspetto la quietanza') : null);
      }
      return h('p', { class: 'tenue' }, 'Nessuna quietanza.');
    }

    /** Allega un documento a una voce: il documento (iniziale) o la quietanza. Allegare non segna pagato. */
    async function allega(x, ruolo, fatto) {
      if (S.esempio) { avviso('Nella visita non si carica niente'); return; }
      const f = await W.Archivio.scegliFile('documenti');
      if (!f) return;
      const ris = await caricaEAllega(x.id, f, ruolo);
      if (!ris) return;
      avviso(ruolo === 'quietanza' ? 'Quietanza allegata' : 'Documento allegato');
      fatto(ris);
    }

    async function caricaEAllega(idImpegno, f, ruolo) {
      const idFile = 'voce-' + idImpegno + '-' + ruolo + '-' + Date.now();
      const c = await lavora('Carico ' + f.nome, () => W.Archivio.carica(f, 'impegno', idFile));
      if (!c) return null;
      return lavora('Allego', () => Rete.post('/server/allegaVoce', { idImpegno, idFile: c.file.id, ruolo }));
    }

    /** "Segna pagata": la data, l'importo (già scritto col resto da pagare) e il promemoria della quietanza. Niente conto, niente "come". */
    function segnaPagata(x, fatto) {
      const residuo = x.importo === null || x.importo === undefined ? null : Number(x.daPagare);
      const data = h('input', { type: 'date', value: oggi(), max: oggi() });
      const importo = h('input', { type: 'text', inputmode: 'decimal', value: residuo ? W.R.numeroCampo(residuo) : '', 'aria-label': 'Importo pagato' });
      // In Pagamenti e tasse la quietanza si aspetta di base; in Spese personali solo se lo si chiede.
      const ricorda = h('input', { type: 'checkbox', checked: x.sezione === 'tasse' });
      const zonaImporto = h('div');
      const disegnaImporto = errore => aggiungi(svuota(zonaImporto), [campo('Importo pagato', B.conSuffisso(importo, '€'), errore)]);
      disegnaImporto('');
      let chiudi;
      const vai = async () => {
        const imp = RF.leggiImporto(importo.value);
        if (imp === null || imp <= 0) { disegnaImporto('Scrivi quanto hai pagato'); importo.focus(); return; }
        if (residuo && imp > residuo + 0.004) { disegnaImporto('Al massimo ' + euro(residuo)); importo.focus(); return; }
        const corpo = { idImpegno: x.id, data: data.value || oggi(), importo: imp };
        if (x.quietanza !== 'arrivata' && ricorda.checked) corpo.quietanza = { attesa: true, fraGiorni: 5 };
        const r = await lavora('Segno', () => Rete.post('/server/segnaPagamento', corpo));
        if (!r) return;
        chiudi();
        avviso(r.impegno && r.impegno.quietanza === 'attesa' ? 'Segnata pagata: manca la quietanza' : r.impegno && r.impegno.stato !== 'pagato' ? 'Segnata pagata in parte' : 'Segnata pagata',
          false, null, { testo: 'Annulla', fn: () => nonPagata(x, fatto, true) });
        fatto();
      };
      chiudi = finestra({ titolo: 'Segna pagata', fuoco: false, corpo: [h('div', { class: 'fila' },
        h('p', { class: 'sotto-titolo', style: { margin: 0 } }, x.descrizione + (residuo ? ' · da pagare ' + euro(residuo) : '')),
        h('div', { class: 'riga-campi' }, campo('Data del pagamento', data), zonaImporto),
        x.quietanza === 'arrivata' ? null : h('label', { class: 'spunta-campo riquadrata' }, ricorda, 'Ricordami la quietanza fra 5 giorni'))],
      pulsanti: ['spazio', h('button', { type: 'button', class: 'btn testo grande', onclick: () => chiudi() }, 'Annulla'), h('button', { type: 'button', class: 'btn giallo grande', onclick: vai }, 'Segna pagata')] });
    }

    /** "Non è pagata": toglie il pagamento senza la banca. */
    async function nonPagata(x, fatto, subito) {
      const r = await lavora('Tolgo il pagamento', () => Rete.post('/server/togliPagamento', { idImpegno: x.id }));
      if (!r) return;
      avviso(subito ? 'Annullato: è tornata com\'era' : 'Non è più segnata pagata');
      fatto(r);
    }

    // ===================================================================== il modulo di una voce (nuova o da cambiare)

    /** I campi nell'ordine della mappa: categoria, anno, tipologia, descrizione, importo, documento, scadenza, pagamento. Sotto, chiuso, Altro. */
    function moduloVoce(sez, x0, dopo) {
      const nuovo = !x0;
      const P = pezzi();
      const x = x0 ? JSON.parse(JSON.stringify(x0)) : { sezione: sez, categoria: '', tipologia: '', annoRiferimento: null, descrizione: '', importo: null, dataDocumento: oggi(), scadenza: '', ricorrenza: null,
        idSoggetto: '', idCommessa: '', idRicevuta: null, note: '' };
      const conMovimento = !!(x0 && x0.pagatoConMovimento);
      let ripeti = ripetiDi(x.ricorrenza);
      let ogniCosa = x.ricorrenza && x.ricorrenza.regola === 'anni' ? 'anni' : 'mesi';
      // L'anno segue la data del documento e la scadenza segue la data del documento, finché non si toccano a mano.
      let annoDaSolo = nuovo;
      let scadenzaDaSola = nuovo;
      const inp = (val, attr) => h('input', Object.assign({ type: 'text', value: val === null || val === undefined ? '' : val }, attr || {}));
      const giorno = (val, attr) => h('input', Object.assign({ type: 'date', value: val || '' }, attr || {}));
      // Una descrizione uguale a quella proposta resta vuota: così segue la categoria, la tipologia e l'anno.
      const eraProposta = !nuovo && x.descrizione === RFi.descrizioneProposta(x.sezione, x.categoria, x.tipologia, x.annoRiferimento);
      const pagataFuori = !nuovo && x.pagatoFuori > 0;
      const v = {
        anno: inp(x.annoRiferimento || (x.dataDocumento || oggi()).slice(0, 4), { inputmode: 'numeric', maxlength: '4' }),
        tipologia: inp(x.tipologia, { list: 'tipologie-fisc' }),
        descrizione: inp(nuovo || eraProposta ? '' : x.descrizione),
        importo: inp(x.importo === null || x.importo === undefined ? '' : W.R.numeroCampo(x.importo), { inputmode: 'decimal' }),
        dataDocumento: giorno(x.dataDocumento),
        scadenza: giorno(x.scadenza || x.dataDocumento),
        ogni: inp(x.ricorrenza ? String(x.ricorrenza.ogni || 1) : '2', { inputmode: 'numeric', 'aria-label': 'Ogni quanti' }),
        fine: giorno(x.ricorrenza && x.ricorrenza.fine),
        dataPagamento: giorno(pagataFuori ? x.dataPagamento : '', { max: oggi() }),
        importoPagato: inp(pagataFuori && x.pagatoFuori !== x.importo ? W.R.numeroCampo(x.pagatoFuori) : '', { inputmode: 'decimal' }),
        beneficiario: inp(x.beneficiario), iban: inp(x.iban ? RF.ibanAGruppi(x.iban) : '', { autocomplete: 'off', spellcheck: 'false' }), causale: inp(x.causale),
        avvisoPagopa: inp(x.avvisoPagopa, { inputmode: 'numeric', placeholder: '18 cifre' }), linkPagamento: inp(x.linkPagamento, { placeholder: 'https://…' }),
        note: h('textarea', { rows: 2 }),
      };
      v.note.value = x.note || '';
      const file = { iniziale: null, quietanza: null };
      // I promemoria si scelgono qui solo per una voce nuova (poi dalla scheda): di base per i pagamenti, non per le spese.
      const prom = nuovo ? P.righePromemoria(sez === 'tasse' ? [{ giorni: 15 }, { giorni: 0 }] : []) : null;
      const errori = {};
      let ricevute = null;
      let altroAperto = false;
      const zona = h('div', { class: 'fila' });
      const annoScritto = () => { const n = Number(v.anno.value.trim()); return Number.isInteger(n) && n >= 2000 && n <= 2100 ? n : null; };
      const tipologiaScritta = () => (categoria() && categoria().tipologieFisse ? x.tipologia || '' : v.tipologia.value.trim());
      const categoria = () => categorieDi(sez).find(k => k.id === x.categoria) || null;
      const proposta = () => RFi.descrizioneProposta(sez, x.categoria, tipologiaScritta(), annoScritto());
      const aggiornaProposta = () => { v.descrizione.placeholder = proposta(); };
      v.anno.addEventListener('input', () => { annoDaSolo = false; aggiornaProposta(); });
      v.tipologia.addEventListener('input', aggiornaProposta);
      v.scadenza.addEventListener('input', () => { scadenzaDaSola = false; });
      v.dataDocumento.addEventListener('input', () => {
        if (annoDaSolo && v.dataDocumento.value) v.anno.value = v.dataDocumento.value.slice(0, 4);
        if (scadenzaDaSola) v.scadenza.value = v.dataDocumento.value;
        aggiornaProposta();
      });
      const zonaPagato = h('div');
      const mostraPagato = () => { zonaPagato.style.display = v.dataPagamento.value ? '' : 'none'; };
      v.dataPagamento.addEventListener('input', mostraPagato);
      const soggetti = () => (S.ana.soggetti || []).filter(s => !s.archiviato || s.id === x.idSoggetto).slice().sort((a, b) => a.nome.localeCompare(b.nome));
      const commesse = (S.ana.commesse || []).slice().sort((a, b) => String(b.id).localeCompare(String(a.id)));
      const nuovoSoggetto = () => {
        const nome = h('input', { type: 'text' });
        let chiudiN;
        const crea = async () => {
          const n = nome.value.trim();
          if (!n) { nome.focus(); return; }
          const ris = await lavora('Creo', () => Rete.post('/server/salvaSoggetto', { soggetto: { nome: n, cliente: false, fornitore: true } }));
          if (!ris) return;
          await W.ricaricaAnagrafiche().catch(() => null);
          x.idSoggetto = (ris.soggetto || {}).id || '';
          chiudiN();
        };
        chiudiN = finestra({ titolo: 'Nuovo fornitore o ente', allaChiusura: () => disegna(), corpo: [campo('Nome', nome)],
          pulsanti: ['spazio', h('button', { type: 'button', class: 'btn testo grande', onclick: () => chiudiN() }, 'Annulla'), h('button', { type: 'button', class: 'btn giallo grande', onclick: crea }, 'Crea')] });
      };
      /** Il campo di un file da allegare: quanti ce ne sono già, il pulsante, o il nome di quello scelto (parte col salvataggio). */
      const campoFile = (etichetta, ruolo, gia, testo) => {
        const scegli = async () => {
          if (S.esempio) { avviso('Nella visita non si carica niente'); return; }
          const f = await W.Archivio.scegliFile('documenti');
          if (f) { file[ruolo] = f; disegna(); }
        };
        return h('div', { class: 'campo' }, h('label', null, etichetta), h('div', { class: 'allega-campo', 'data-file': ruolo },
          file[ruolo] ? [icona('file', 18, 2.2), h('span', { class: 'nome-allegato' }, file[ruolo].nome), h('button', { type: 'button', class: 'btn testo piccolo', onclick: () => { file[ruolo] = null; disegna(); } }, 'Togli')]
            : [h('button', { type: 'button', class: 'btn', onclick: scegli }, icona('carica', 18, 2.2), testo), gia ? h('span', { class: 'tenue' }, gia === 1 ? 'uno c\'è già' : gia + ' ci sono già') : null]));
      };
      let chiudi;
      const disegna = () => {
        const cat = categoria();
        const altroPieno = !!(x.beneficiario || x.iban || x.causale || x.avvisoPagopa || x.linkPagamento || x.idSoggetto || x.idCommessa || x.idRicevuta || x.note
          || errori.iban || errori.avvisoPagopa || errori.linkPagamento);
        const altro = h('details', { class: 'gruppo-campi', open: altroAperto || altroPieno || undefined, ontoggle: e => { altroAperto = e.currentTarget.open; } },
          h('summary', null, nuovo ? 'Altro: promemoria, dati per pagare, note' : 'Altro: dati per pagare, collegamenti, note'),
          h('div', { class: 'fila' },
            prom ? h('div', { class: 'campo' }, h('label', null, 'Promemoria'), prom.el) : null,
            h('div', { class: 'riga-campi' }, campo('Beneficiario', v.beneficiario), campo('IBAN', v.iban, errori.iban)),
            campo('Causale', v.causale),
            h('div', { class: 'riga-campi' }, campo('Avviso pagoPA', v.avvisoPagopa, errori.avvisoPagopa), campo('Link per pagare', v.linkPagamento, errori.linkPagamento)),
            campo('A chi (fornitore, ente…)', selezione([['', '—']].concat(soggetti().map(s => [s.id, s.nome])).concat(W.puo('clienti', 2) ? [['+', 'Nuovo…']] : []), x.idSoggetto || '', t => { if (t === '+') { nuovoSoggetto(); return; } x.idSoggetto = t; })),
            h('div', { class: 'riga-campi' },
              campo('Commessa', selezione([['', '—']].concat(commesse.map(m => [m.id, m.id + ' ' + (m.descrizione || '')])), x.idCommessa || '', t => { x.idCommessa = t; })),
              campo('Fattura ricevuta', ricevute ? selezione([['', '—']].concat(ricevute.map(r => [String(r.id), r.numero + ' · ' + (r.fornitore || '') + ' · ' + euro(r.totale)])), x.idRicevuta ? String(x.idRicevuta) : '', t => { x.idRicevuta = t ? Number(t) : null; })
                : h('span', { class: 'tenue' }, 'Leggo le fatture ricevute…'))),
            campo('Note', v.note)));
        aggiornaProposta();
        aggiungi(svuota(zonaPagato), [campo('Importo pagato', B.conSuffisso(v.importoPagato, '€'), errori.importoPagato)]);
        v.importoPagato.placeholder = v.importo.value.trim() || '';
        mostraPagato();
        aggiungi(svuota(zona), [
          h('datalist', { id: 'tipologie-fisc' }, ((cat && !cat.tipologieFisse && cat.tipologie) || []).map(k => h('option', { value: k }))),
          h('div', { class: 'riga-campi campi-fisc' },
            campo('Categoria', selezione([['', 'Scegli…']].concat(categorieDi(sez).map(k => [k.id, k.nome])), x.categoria, t => { x.categoria = t; x.tipologia = ''; v.tipologia.value = ''; delete errori.categoria; disegna(); }, { 'aria-label': 'Categoria' }), errori.categoria),
            campo('Anno di riferimento', v.anno, errori.anno)),
          campo('Tipologia', cat && cat.tipologieFisse
            ? selezione([['', '—']].concat(cat.tipologie.map(k => [k, k])), x.tipologia || '', t => { x.tipologia = t; aggiornaProposta(); }, { 'aria-label': 'Tipologia' }) : v.tipologia),
          campo('Descrizione', v.descrizione),
          h('div', { class: 'riga-campi' }, campo('Importo', B.conSuffisso(v.importo, '€'), errori.importo), campo('Data documento', v.dataDocumento, errori.dataDocumento),
            campoFile('Documento', 'iniziale', nuovo ? 0 : quantiDocumenti(x), 'Allega il documento')),
          h('div', { class: 'riga-campi' }, campo('Scadenza', v.scadenza),
            campo('Scadenza periodica', selezione(RIPETI, ripeti, t => { ripeti = t; disegna(); }, { 'aria-label': 'Scadenza periodica' }))),
          ripeti !== 'mai' ? h('div', { class: 'riga-campi' },
            ripeti === 'altro' ? campo('Ogni', v.ogni, errori.ogni) : null,
            ripeti === 'altro' ? campo('Mesi o anni', selezione([['mesi', 'mesi'], ['anni', 'anni']], ogniCosa, t => { ogniCosa = t; })) : null,
            campo('Ripeti fino al (vuoto: sempre)', v.fine)) : null,
          conMovimento
            // Bloccato: dice lì come si cambia.
            ? h('div', { class: 'banda calma' }, icona('banca', 18), h('span', { class: 'spazio' }, 'Pagata con un movimento in Banche'),
              h('button', { type: 'button', class: 'btn piccolo', onclick: () => { chiudi(); W.vai('#banche/movimenti'); } }, 'Apri i movimenti'))
            : h('div', { class: 'riga-campi' }, campo('Data pagamento', v.dataPagamento, errori.dataPagamento), zonaPagato,
              campoFile('Quietanza', 'quietanza', nuovo ? 0 : (x.allegati || {}).quietanza || 0, 'Allega la quietanza')),
          altro]);
      };
      disegna();
      Rete.get('/server/ricevute').then(r => r.ricevute || []).catch(() => []).then(l => { ricevute = l; disegna(); });
      const salva = async () => {
        Object.keys(errori).forEach(k => delete errori[k]);
        const imp = v.importo.value.trim() ? RF.leggiImporto(v.importo.value) : null;
        const pagato = v.importoPagato.value.trim() ? RF.leggiImporto(v.importoPagato.value) : null;
        const paga = !conMovimento && !!v.dataPagamento.value;
        if (!x.categoria) errori.categoria = 'Scegli la categoria';
        if (annoScritto() === null) errori.anno = 'Un anno, per esempio ' + annoOggi();
        if (v.importo.value.trim() && (imp === null || imp < 0)) errori.importo = 'Non è un importo';
        if (!v.dataDocumento.value && !v.scadenza.value && !paga) errori.dataDocumento = 'Scrivi quando';
        if (paga && v.dataPagamento.value > oggi()) errori.dataPagamento = 'Non può essere dopo oggi';
        if (paga && v.importoPagato.value.trim() && (pagato === null || pagato <= 0)) errori.importoPagato = 'Non è un importo';
        if (paga && !v.importoPagato.value.trim() && !(imp > 0)) errori.importo = 'Scrivi quanto hai pagato';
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
          sezione: sez, categoria: x.categoria, tipologia: tipologiaScritta(), annoRiferimento: annoScritto(), descrizione: v.descrizione.value.trim(), importo: imp,
          dataDocumento: v.dataDocumento.value, scadenza: v.scadenza.value,
          ricorrenza: regola ? Object.assign({}, regola, v.fine.value ? { fine: v.fine.value } : {}) : null,
          beneficiario: v.beneficiario.value.trim(), iban, causale: v.causale.value.trim(), avvisoPagopa: pagopa, linkPagamento: v.linkPagamento.value.trim(),
          idSoggetto: x.idSoggetto || '', idCommessa: x.idCommessa || '', idRicevuta: x.idRicevuta || '', note: v.note.value,
        };
        // Pagata con un movimento: la data del pagamento non si manda (si cambia da Banche).
        if (!conMovimento) {
          impegno.dataPagamento = v.dataPagamento.value;
          if (paga && pagato !== null) impegno.importoPagato = pagato;
        }
        if (nuovo) Object.assign(impegno, { verso: 'uscita', tipo: sez === 'tasse' ? 'tributo' : 'altro' });
        if (prom) impegno.promemoria = prom.valore();
        if (x0) impegno.id = x0.id;
        let perRicorrenza;
        if (x0 && x0.idRicorrenza) { perRicorrenza = await W.Banche.sceltaRicorrenza('Cambiare solo questo periodo?'); if (!perRicorrenza) return; }
        if (x0 && !x0.idRicorrenza && ripeti === 'mai') delete impegno.ricorrenza;
        const ris = await lavora('Salvo', () => Rete.post('/server/salvaImpegno', perRicorrenza ? { impegno, perRicorrenza } : { impegno }));
        if (!ris) return;
        // I file scelti partono adesso che la voce c'è: se uno non va, la voce resta salvata e lo dice l'avviso.
        for (const ruolo of ['iniziale', 'quietanza']) {
          if (!file[ruolo]) continue;
          const a = await caricaEAllega(ris.impegno.id, file[ruolo], ruolo);
          if (a && a.impegno) ris.impegno = a.impegno;
        }
        chiudi();
        if (!nuovo) avviso('Salvata');
        if (dopo) dopo(Object.assign({ nuova: nuovo }, ris));
      };
      chiudi = finestra({ titolo: nuovo ? PAROLE[sez].nuova : 'Cambia: ' + x.descrizione, larghezza: 'media', fuoco: false, corpo: [zona],
        pulsanti: ['spazio', h('button', { type: 'button', class: 'btn testo grande', onclick: () => chiudi() }, 'Annulla'), h('button', { type: 'button', class: 'btn giallo grande', onclick: salva }, 'Salva')] });
    }

    // ===================================================================== la dichiarazione dei redditi

    function paginaDichiarazione(pagina, a2, f) {
      const q = /^\d{4}$/.test(a2 || '') ? '?anno=' + a2 : f.id ? '?id=' + encodeURIComponent(f.id) : '';
      const titolo = h('h1', null, 'Dichiarazione dei redditi');
      const azioni = h('div', { class: 'azioni-testa' });
      const corpo = h('div', { class: 'dich-colonne' });
      aggiungi(pagina, [h('div', { class: 'testata alta' }, h('div', { class: 'titoli' }, h('span', { class: 'dove' }, 'Fiscalità'), titolo), azioni), segmentiFiscalita('dichiarazione')]);
      conDati(pagina, async () => { M.dich = await Rete.get('/server/dichiarazioneAnno' + q); }, () => {
        aggiungi(pagina, [corpo]);
        disegnaDichiarazione(titolo, azioni, corpo);
      });
    }

    function disegnaDichiarazione(titolo, azioni, corpo) {
      const s = M.dich;
      const d = s.dichiarazione;
      const sc = scrive();
      const ridisegna = () => disegnaDichiarazione(titolo, azioni, corpo);
      const aggiorna = r => { M.dich = r; ridisegna(); };
      const rileggi = async () => { const r = await Rete.get('/server/dichiarazioneAnno?anno=' + s.anno).catch(e => { avviso(e.message, true); return null; }); if (r) aggiorna(r); };
      titolo.textContent = d.nome;
      const anni = (s.anni || []).map(a => a.anno);
      if (anni.indexOf(s.anno) < 0) { anni.push(s.anno); anni.sort((a, b) => b - a); }
      aggiungi(svuota(azioni), [
        selezione(anni.map(a => [String(a), 'Redditi ' + a]), String(s.anno), x => W.vai('#fiscalita/dichiarazione/' + x), { 'aria-label': 'Anno dei redditi' }),
        h('button', { type: 'button', class: 'btn giallo', 'data-azione': 'scarica', onclick: () => scarica(s) }, icona('scarica', 18, 2.2), 'Scarica documenti e riepilogo')]);
      if (!s.parti.some(p => p.id === M.parte)) M.parte = 'sintesi';
      // A sinistra le nove parti col loro stato; a destra quella scelta.
      const vociParti = r => r.parti.map(p => h('button', { type: 'button', class: 'dich-parte' + (p.id === M.parte ? ' scelta' : ''), 'data-parte': p.id, 'aria-pressed': p.id === M.parte ? 'true' : 'false',
        onclick: () => { M.parte = p.id; ridisegna(); } }, h('b', null, p.nome), h('span', { class: 'tenue' }, p.riga)));
      const sinistra = h('div', { class: 'dich-parti' }, vociParti(s));
      const destra = h('div', { class: 'dich-corpo', 'data-parte-aperta': M.parte });
      // Le note si salvano da sole: dopo si rifà solo la colonna di sinistra, per non togliere il fuoco a chi scrive.
      const ctx = { s, d, sc, aggiorna, rileggi, rifaSinistra: r => { M.dich = r; aggiungi(svuota(sinistra), vociParti(r)); } };
      const libere = { generali: s.generali, altri_dati: s.altriDati, altri_redditi: s.altriRedditi, immobili: s.immobili, crediti: s.crediti };
      const nome = (s.parti.find(p => p.id === M.parte) || {}).nome || '';
      if (M.parte === 'sintesi') aggiungi(destra, parteSintesi(ctx));
      else if (M.parte === 'entrate') aggiungi(destra, parteEntrate(ctx, nome));
      else if (M.parte === 'spese') aggiungi(destra, parteSpese(ctx, nome));
      else if (M.parte === 'f24') aggiungi(destra, parteF24(ctx, nome));
      else aggiungi(destra, parteLibera(ctx, M.parte, nome, libere[M.parte] || { note: '', stato: '', allegati: [] }));
      aggiungi(svuota(corpo), [sinistra, destra]);
    }

    function testaParte(nome, destra) {
      return h('div', { class: 'testa-parte' }, h('h2', null, nome), destra || null);
    }

    function parteSintesi(ctx) {
      const { s, d, sc } = ctx;
      const si = s.sintesi;
      const prom = (s.promemoria || []).find(p => p.stato === 'attivo') || null;
      const mancano = [
        si.mancaDocumento ? (si.mancaDocumento === 1 ? 'Manca 1 documento' : 'Mancano ' + si.mancaDocumento + ' documenti') : '',
        si.mancaQuietanza ? (si.mancaQuietanza === 1 ? 'Manca 1 quietanza' : 'Mancano ' + si.mancaQuietanza + ' quietanze') : '',
        si.daPagare ? (si.daPagare === 1 ? '1 voce ancora da pagare' : si.daPagare + ' voci ancora da pagare') : ''].filter(Boolean);
      const vuota = !(si.spese.quante + si.tasse.quante);
      const consegna = async () => {
        if (!d.consegnata && mancano.length && !(await conferma('Segnarla consegnata?', mancano.join(', ') + '. La segno consegnata lo stesso?', 'Segna consegnata'))) return;
        const r = await lavora('Salvo', () => Rete.post('/server/consegnaDichiarazione', { anno: s.anno, consegnata: !d.consegnata }));
        if (!r) return;
        avviso(d.consegnata ? 'Dichiarazione riaperta' : 'Consegnata al commercialista');
        ctx.rileggi();
      };
      return [
        testaParte('Sintesi', d.consegnata ? pillola('Consegnata il ' + lunga(d.consegnataIl), 'verde') : pillola('In raccolta', 'blu')),
        h('div', { class: 'quattro-riquadri' },
          W.riquadro('Spese personali', euro(si.spese.importo), plurale(si.spese.quante, 'spesa', 'spese') + ' · pagato ' + euro(si.spese.pagato)),
          W.riquadro('Pagamenti e tasse', euro(si.tasse.importo), plurale(si.tasse.quante, 'pagamento', 'pagamenti') + ' · pagato ' + euro(si.tasse.pagato)),
          W.riquadro('Fatturato', euro(si.fatturato), 'parcelle del ' + s.anno),
          W.riquadro('Incassato', euro(si.incassato), 'nel ' + s.anno)),
        pezzi().sezione('Cosa manca', null, mancano.length
          ? h('div', { class: 'lista-voce', 'data-zona': 'manca' }, mancano.map(m => h('div', { class: 'riga-voce' }, icona('avviso', 16, 2.2), h('span', null, m))))
          : h('div', { class: 'banda calma' }, icona(vuota ? 'cartella' : 'spunta', 18, 2.4), h('span', { class: 'spazio' }, vuota ? 'Ancora vuota' : 'Non manca niente'))),
        pezzi().sezione('Promemoria', null, h('div', { class: 'riga-voce' }, icona('campana', 16, 2.2),
          h('span', null, prom ? 'Promemoria il ' + lunga(prom.prossimo || prom.data) + (prom.ripetiGiorni ? ', poi ogni ' + prom.ripetiGiorni + ' giorni' : '') : 'Nessun promemoria'),
          prom && prom.nota ? h('span', { class: 'tenue' }, prom.nota) : null,
          sc ? h('button', { type: 'button', class: 'btn piccolo a-destra', 'data-azione': 'promemoria-dich', onclick: () => promemoriaDichiarazione(s, prom, ctx.rileggi) }, prom ? 'Cambia' : 'Metti un promemoria') : null)),
        pezzi().sezione('Consegna', null, h('div', { class: 'riga-voce' }, icona(d.consegnata ? 'spunta' : 'invia', 16, 2.4),
          h('span', null, d.consegnata ? 'Consegnata al commercialista il ' + lunga(d.consegnataIl) : 'Non ancora consegnata al commercialista'),
          sc ? h('button', { type: 'button', class: 'btn piccolo a-destra', 'data-azione': 'consegna', onclick: consegna }, d.consegnata ? 'Riapri' : 'Segna consegnata') : null)),
      ];
    }

    function promemoriaDichiarazione(s, p, rileggi) {
      const data = h('input', { type: 'date', value: p ? (p.prossimo || p.data) : piuGiorni(oggi(), 30), min: oggi() });
      const ripeti = h('input', { type: 'text', inputmode: 'numeric', value: p && p.ripetiGiorni ? String(p.ripetiGiorni) : '', placeholder: 'no' });
      const email = h('input', { type: 'checkbox', checked: !!(p && p.email) });
      const nota = h('input', { type: 'text', value: p ? p.nota || '' : '', placeholder: 'Portare tutto al commercialista' });
      let chiudi;
      const vai = async () => {
        if (!data.value) { data.focus(); return; }
        const corpo = { data: data.value, ripetiGiorni: ripeti.value.trim() || null, email: email.checked, nota: nota.value };
        const r = await lavora('Salvo', () => Rete.post('/server/promemoriaData', p ? Object.assign({ id: p.id }, corpo) : Object.assign({ tipo: 'dichiarazione', anno: s.anno }, corpo)));
        if (!r) return;
        chiudi();
        avviso('Promemoria il ' + lunga(data.value));
        rileggi();
      };
      chiudi = finestra({ titolo: 'Promemoria: ' + s.dichiarazione.nome, fuoco: false, corpo: [h('div', { class: 'fila' },
        h('div', { class: 'riga-campi' }, campo('Il giorno', data), campo('Poi ripeti ogni', B.conSuffisso(ripeti, 'giorni'))), campo('Cosa ricordare', nota),
        h('label', { class: 'spunta-campo' }, email, 'Anche per email'))],
      pulsanti: ['spazio', p ? h('button', { type: 'button', class: 'btn testo grande', onclick: async () => { const r = await lavora('Tolgo', () => Rete.post('/server/chiudiPromemoria', { id: p.id })); if (r) { chiudi(); rileggi(); } } }, 'Togli') : null,
        h('button', { type: 'button', class: 'btn testo grande', onclick: () => chiudi() }, 'Annulla'), h('button', { type: 'button', class: 'btn giallo grande', onclick: vai }, 'Salva')] });
    }

    /** Una parte libera: lo stato, le note per il commercialista (si salvano da sole), i documenti. */
    function parteLibera(ctx, id, nome, dati) {
      const { s, sc } = ctx;
      const salva = corpo => Rete.post('/server/salvaParteDichiarazione', Object.assign({ anno: s.anno, parte: id }, corpo));
      const cambiaStato = async x => { const r = await lavora('Salvo', () => salva({ stato: x })); if (r) ctx.aggiorna(r); };
      const note = h('textarea', { rows: 5, 'aria-label': 'Note per il commercialista', disabled: !sc });
      note.value = dati.note || '';
      if (sc) B.salvaDaSolo(note, { leggi: t => ({ valore: String(t || '') }), salva: async val => { const r = await salva({ note: val }); ctx.rifaSinistra(r); } });
      const allegaQui = async () => {
        if (S.esempio) { avviso('Nella visita non si carica niente'); return; }
        const f = await W.Archivio.scegliFile('documenti');
        if (!f) return;
        const c = await lavora('Carico ' + f.nome, () => W.Archivio.carica(f, 'impegno', 'dich-' + s.anno + '-' + id + '-' + Date.now()));
        if (!c) return;
        const r = await lavora('Allego', () => Rete.post('/server/allegaDichiarazione', { anno: s.anno, parte: id, idFile: c.file.id }));
        if (!r) return;
        avviso('Documento allegato');
        ctx.aggiorna(r);
      };
      const rigaDoc = a => {
        const apre = () => W.apriFile({ id: a.idFile, nome: a.nome, mime: a.mime });
        const menu = h('button', { type: 'button', class: 'tondo piccolo', 'aria-label': 'Azioni del documento' }, icona('altro', 16));
        menu.addEventListener('click', e => {
          e.stopPropagation();
          apriMenu(menu, [{ testo: 'Apri', fn: apre },
            sc ? { testo: 'Togli', pericolo: true, fn: async () => {
              if (!(await conferma('Togliere il documento?', a.nome + ': va nel cestino dei file.', 'Togli', true))) return;
              const r = await lavora('Tolgo', () => Rete.post('/server/togliAllegatoDichiarazione', { id: a.id }));
              if (r) ctx.aggiorna(r);
            } } : null]);
        });
        return h('div', { class: 'riga-voce cliccabile', role: 'button', tabindex: '0', onclick: apre }, icona(a.mime === 'application/pdf' ? 'file' : 'immagine', 18, 2.2),
          h('span', { class: 'nome-allegato' }, a.nome), h('span', { class: 'tenue' }, a.caricatoIl ? breve(a.caricatoIl.slice(0, 10)) : ''), menu);
      };
      const stato = sc ? segmenti(RFi.STATI_PARTE, dati.stato || '', cambiaStato, 'stato-parte')
        : pillola((RFi.STATI_PARTE.find(x => x[0] === (dati.stato || '')) || ['', 'Da fare'])[1], dati.stato === 'fatto' ? 'verde' : 'grigio');
      const prima = [];
      if (id === 'generali') {
        // Lo studio si legge dalle Impostazioni: qui non si cambia, si dice dove.
        const studio = dati.studio || [];
        prima.push(pezzi().sezione('Lo studio', W.puo('amministrazione') ? h('button', { type: 'button', class: 'btn piccolo', onclick: () => W.vai('#amministrazione/studio') }, 'Apri le Impostazioni') : null,
          studio.length ? h('div', { class: 'griglia-dati' }, studio.map(r => [h('span', { class: 'tenue' }, r.etichetta), h('span', { class: 'forte' }, r.valore)]))
            : h('p', { class: 'tenue' }, 'Nelle Impostazioni dello studio non c\'è ancora niente.')));
      }
      if (id === 'altri_redditi') {
        // Le entrate di Banche richiamate a mano per questa dichiarazione.
        const voci = dati.voci || [];
        if (voci.length) {
          prima.push(pezzi().sezione('Entrate richiamate', null, h('div', { class: 'lista-voce' }, voci.map(vd => {
            const menu = sc ? h('button', { type: 'button', class: 'tondo piccolo', 'aria-label': 'Azioni' }, icona('altro', 16)) : null;
            if (menu) {
              menu.addEventListener('click', e => {
                e.stopPropagation();
                apriMenu(menu, [{ testo: 'Note e verifica…', fn: () => pezzi().noteVoceDich(vd, ctx.rileggi) },
                  { testo: 'Non richiamarla più', pericolo: true, fn: async () => { const r = await lavora('Tolgo', () => Rete.post('/server/togliVoceDichiarazione', { id: vd.id })); if (r) ctx.rileggi(); } }]);
              });
            }
            return h('div', { class: 'riga-voce cliccabile', role: 'button', tabindex: '0', onclick: () => W.Banche.apriVoce(vd.voce.id) },
              h('span', { class: 'nome-allegato' }, vd.voce.descrizione), h('b', null, vd.voce.importo === null ? 'da scrivere' : euro(vd.voce.importo)),
              pillola(vd.voce.statoVisto, RF.coloreStato(vd.voce.statoVisto)), vd.mancano.length ? pillola('Mancano documenti', 'rosso') : null,
              vd.daVerificare ? pillola('Da verificare', 'giallo') : null, menu);
          }))));
        }
      }
      return [
        testaParte(nome, stato),
        prima,
        h('div', { class: 'campo' }, h('label', null, 'Note per il commercialista'), note),
        pezzi().sezione('Documenti', sc ? h('button', { type: 'button', class: 'btn piccolo', 'data-azione': 'allega-parte', onclick: allegaQui }, icona('carica', 16, 2.2), 'Allega') : null,
          dati.allegati.length ? h('div', { class: 'lista-voce' }, dati.allegati.map(rigaDoc)) : h('p', { class: 'tenue' }, 'Nessun documento.')),
      ];
    }

    function parteEntrate(ctx, nome) {
      const e = ctx.s.entrate;
      const colonne = 'minmax(0, 1.4fr) 100px 150px 150px';
      const mesi = (e.mesi || []);
      return [
        testaParte(nome, pillola('Dalle parcelle del ' + ctx.s.anno, 'grigio')),
        h('div', { class: 'tre-riquadri' },
          W.riquadro('Fatturato', euro(e.fatturato), plurale(e.fatture || 0, 'parcella', 'parcelle')),
          W.riquadro('Incassato', euro(e.incassato), 'nel ' + ctx.s.anno),
          W.riquadro('Ritenute', euro(e.ritenute), 'd\'acconto subite')),
        mesi.length ? h('div', { class: 'tab tab-fisc' },
          h('div', { class: 'r testa', style: { gridTemplateColumns: colonne } }, h('span', null, 'Mese'), h('span', { class: 'n' }, 'Parcelle'), h('span', { class: 'n' }, 'Fatturato'), h('span', { class: 'n' }, 'Incassato')),
          mesi.map(m => h('div', { class: 'r' + (m.fatture || m.incassato ? '' : ' spento'), style: { gridTemplateColumns: colonne } },
            h('span', { class: 'forte' }, m.nome), h('span', { class: 'n' }, String(m.fatture || 0)), h('span', { class: 'n' }, euro(m.fatturato)), h('span', { class: 'n' }, euro(m.incassato)))),
          h('div', { class: 'r piede', style: { gridTemplateColumns: colonne } }, h('span', null, 'Totale ' + ctx.s.anno), h('span', { class: 'n' }, String(e.fatture || 0)), h('span', { class: 'n' }, euro(e.fatturato)), h('span', { class: 'n' }, euro(e.incassato))))
          : h('div', { class: 'banda calma' }, icona('fatturazione', 18), h('span', { class: 'spazio' }, 'Nessuna parcella emessa nel ' + ctx.s.anno)),
      ];
    }

    const pillDocumento = v => (quantiDocumenti(v) ? pillola('Allegato', 'verde') : pillola('Manca', 'rosso'));
    const pillQuietanza = v => (v.quietanza === 'arrivata' || (v.allegati || {}).quietanza ? pillola('Allegata', 'verde') : v.quietanza === 'attesa' ? pillola('Manca', 'rosso') : h('span', { class: 'tenue' }, '—'));
    const apriDaParte = v => { apriScheda(v.id); };

    function parteSpese(ctx, nome) {
      const sp = ctx.s.spese;
      const colonne = '82px minmax(0, 2fr) 120px 130px 110px 110px';
      return [
        testaParte(nome, pillola(plurale(sp.quante, 'spesa', 'spese') + ' · ' + euro(sp.importo), 'grigio')),
        sp.categorie.length ? sp.categorie.map(c => h('div', { class: 'sezione', 'data-categoria': c.id },
          h('div', { class: 'testa-sezione-voce' }, h('h3', null, c.nome), h('span', { class: 'tenue' }, plurale(c.quante, 'spesa', 'spese') + ' · ' + euro(c.importo) + ' · pagato ' + euro(c.pagato))),
          h('div', { class: 'tab tab-fisc' },
            h('div', { class: 'r testa', style: { gridTemplateColumns: colonne } }, h('span', null, 'Data'), h('span', null, 'Spesa'), h('span', { class: 'n' }, 'Importo'), h('span', null, 'Pagata il'), h('span', null, 'Documento'), h('span', null, 'Quietanza')),
            c.voci.map(v => h('div', { class: 'r cliccabile', style: { gridTemplateColumns: colonne }, role: 'button', tabindex: '0', onclick: () => apriDaParte(v), onkeydown: e => { if (e.key === 'Enter') apriDaParte(v); } },
              h('span', null, breve(v.dataDocumento || v.scadenza)), h('span', { class: 'doppia' }, h('span', null, v.descrizione), h('span', null, v.tipologia || '')),
              h('span', { class: 'n forte' }, v.importo === null ? h('span', { class: 'tenue' }, 'da scrivere') : euro(v.importo)),
              h('span', null, v.dataPagamento ? breve(v.dataPagamento) : h('span', { class: 'tenue' }, 'da pagare')), h('span', null, pillDocumento(v)), h('span', null, pillQuietanza(v)))))))
          : h('div', { class: 'banda calma' }, icona('cartella', 18), h('span', { class: 'spazio' }, 'Nessuna spesa personale con anno di riferimento ' + ctx.s.anno)),
      ];
    }

    function parteF24(ctx, nome) {
      const t = ctx.s.f24;
      const colonne = '96px minmax(0, 2fr) 120px 130px 120px';
      return [
        testaParte(nome, pillola(plurale(t.quante, 'pagamento', 'pagamenti') + ' · ' + euro(t.importo) + ' · pagato ' + euro(t.pagato), 'grigio')),
        t.voci.length ? h('div', { class: 'tab tab-fisc' },
          h('div', { class: 'r testa', style: { gridTemplateColumns: colonne } }, h('span', null, 'Scadenza'), h('span', null, 'Pagamento'), h('span', { class: 'n' }, 'Importo'), h('span', null, 'Pagato il'), h('span', null, 'Quietanza')),
          t.voci.map(v => h('div', { class: 'r cliccabile', style: { gridTemplateColumns: colonne }, role: 'button', tabindex: '0', onclick: () => apriDaParte(v), onkeydown: e => { if (e.key === 'Enter') apriDaParte(v); } },
            h('span', null, breve(v.scadenza), v.scadenza && v.scadenza.slice(0, 4) !== String(ctx.s.anno) ? h('span', { class: 'tenue piccolo' }, ' ' + v.scadenza.slice(0, 4)) : null),
            h('span', { class: 'doppia' }, h('span', null, v.descrizione), h('span', null, [v.categoriaNome, v.tipologia].filter(Boolean).join(' · '))),
            h('span', { class: 'n forte' }, v.importo === null ? h('span', { class: 'tenue' }, 'da scrivere') : euro(v.importo)),
            h('span', null, v.dataPagamento ? breve(v.dataPagamento) : h('span', { class: 'tenue' }, 'da pagare')), h('span', null, pillQuietanza(v)))))
          : h('div', { class: 'banda calma' }, icona('cartella', 18), h('span', { class: 'spazio' }, 'Nessun pagamento con anno di riferimento ' + ctx.s.anno)),
      ];
    }

    /** "Scarica documenti e riepilogo": lo ZIP per il commercialista (Riepilogo.csv e una cartella per parte). */
    async function scarica(s) {
      if (S.esempio) { avviso('Nella visita non si salva niente'); return; }
      const p = await lavora('Preparo il pacchetto', () => Rete.post('/server/pacchettoDichiarazione', { anno: s.anno }));
      if (!p) return;
      const r = await lavora('Salvo', () => W.Api.post('/locale/salva-file', { nome: p.nome, base64: p.base64 }));
      if (r && r.ok) avviso((p.file === 1 ? '1 documento' : p.file + ' documenti') + ' e il riepilogo salvati in ' + r.percorso);
    }

    return { vista, apriScheda, daRileggere, M };
  };
})(window);
