/*
 * Wisper Ufficio: le regole del rapportino con più lavori, senza niente di grafico (docs/gestionale/rapportino-lavori.md,
 * 06/11/2026).
 *
 * Il server manda i LAVORI (una riga per lavoro, come i rapportini della 1.1) con idGiornata = il numero del rapportino
 * e posizione = il posto nel rapportino. Qui:
 * - raggruppa: i lavori di uno stesso rapportino insieme, i rapportini più recenti prima;
 * - gli stati del lavoro a parole: Da inviare (BOZZA e il FIRMATO di prima) → Inviato → Fatturato;
 * - riassuntoStati: "2 da inviare · 1 inviato";
 * - perDestinatario: un'email per destinatario, con solo i suoi lavori (nessun cliente vede i lavori di un altro);
 * - oggettoInvio: oggetto e frase dell'email (server/prove/casi-invio.json): i lavori di un rapportino solo hanno il
 *   formato del rapportino singolo ("Rapportino RAP/2026/0153 del 05/11/2026").
 *
 * Stanno qui da sole perché si provano con Node (prove/rapportino-lavori.test.js, casi in prove/casi-rapportino-lavori.json).
 */
(function (radice) {
  'use strict';

  const statoDi = l => String((l && l.stato) || 'BOZZA').toUpperCase();

  /** Lo stato come si vede: il FIRMATO di prima è Da inviare (BOZZA). */
  function statoVisto(st) {
    const s = String(st || 'BOZZA').toUpperCase();
    return s === 'FIRMATO' ? 'BOZZA' : s;
  }

  const PAROLE = { BOZZA: 'Da inviare', INVIATO: 'Inviato', FATTURATO: 'Fatturato', ANNULLATO: 'Tolto' };
  /** La parola dello stato di un lavoro: "Da inviare", "Inviato", "Fatturato". */
  const parolaStato = st => PAROLE[statoVisto(st)] || String(st || '');

  const daInviare = l => statoVisto(statoDi(l)) === 'BOZZA';
  /** Si fattura: Da inviare o Inviato (dal 06/11/2026 anche Da inviare: non c'è più la firma da aspettare). */
  const daFatturare = l => ['BOZZA', 'INVIATO'].indexOf(statoVisto(statoDi(l))) >= 0;
  /**
   * Un lavoro che non si cambia più: fatturato o dentro una fattura (anche in bozza). Dal 13/11/2026 (Andrea: "anche dopo
   * averlo inviato devi poterlo modificare liberamente") un lavoro Inviato si cambia: se cambia il server lo riporta Da
   * inviare.
   */
  const fermo = l => statoDi(l) === 'FATTURATO' || !!(l && l.fattura);

  const numero = v => { const n = Number(String(v === null || v === undefined ? '' : v).replace(',', '.')); return isFinite(n) ? n : 0; };
  /**
   * 21/11/2026 (Andrea: "Non bisogna mettere le ore come obbligatorie, ma se non sono messe deve apparire un avviso prima
   * di confermare del tutto"): le ore non sono mai obbligatorie (dal 13/11 lo erano solo senza indennità). Un lavoro senza
   * ore si salva e si manda, ma prima lo si dice: al salvataggio quando è nuovo o le ore le aveva, e prima dell'invio.
   */
  const senzaOre = l => !!l && numero(l.oreLavoro) + numero(l.oreExtra) + numero(l.oreViaggio) <= 0;
  /** La frase dell'avviso ('' se non serve): quali lavori non hanno ore. */
  function fraseSenzaOre(lavori) {
    const senza = (lavori || []).filter(senzaOre);
    if (!senza.length) return '';
    if (senza.length === 1) return 'Nel lavoro per ' + (senza[0].cliente || 'questo cliente') + ' non sono segnate ore.';
    const nomi = Array.from(new Set(senza.map(l => l.cliente).filter(Boolean)));
    return 'In ' + senza.length + ' lavori non sono segnate ore' + (nomi.length ? ': ' + nomi.join(', ') : '') + '.';
  }
  /**
   * Al salvataggio: i lavori senza ore di cui avvisare. primaDi(lavoro) = com'era salvato (null se è nuovo). Uno che era
   * già senza ore non si chiede di nuovo a ogni correzione: l'avviso c'è stato, e torna prima dell'invio.
   */
  function nuoviSenzaOre(lavori, primaDi) {
    return (lavori || []).filter(l => { if (!senzaOre(l)) return false; const p = primaDi ? primaDi(l) : null; return !p || !senzaOre(p); });
  }
  /** Salvato un rapportino: i lavori che erano Inviati e ora sono Da inviare (cambiati dopo l'invio). chiaveDi(lavoro). */
  function tornatiDaInviare(prima, dopo, chiaveDi) {
    const inviati = new Set((prima || []).filter(l => statoDi(l) === 'INVIATO').map(chiaveDi));
    return (dopo || []).filter(l => inviati.has(chiaveDi(l)) && daInviare(l));
  }

  /** Il rapportino di un lavoro: idGiornata (server 0.13), altrimenti il suo numero (un lavoro solo, come nella 1.1). */
  const giornataDi = l => String((l && (l.idGiornata || l.numero || l.id || l.idLocale)) || '');

  const normalizza = s => String(s || '').normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase().replace(/\s+/g, ' ').trim();
  /** Lo stesso cliente: per codice, altrimenti per nome. */
  const chiaveCliente = l => (l && l.idCliente ? 'c:' + l.idCliente : 'n:' + normalizza(l && l.cliente));

  /**
   * I lavori raggruppati per rapportino: [{ id, data, tecnico, lavori }]. I lavori in ordine di posizione; i rapportini
   * dal più recente, e a parità di data nell'ordine in cui arrivano (il server li manda già in ordine). Gli annullati no.
   */
  function raggruppa(lavori) {
    const mappa = new Map();
    const ordine = [];
    (lavori || []).forEach(l => {
      if (!l || statoDi(l) === 'ANNULLATO') return;
      const k = giornataDi(l);
      if (!mappa.has(k)) { mappa.set(k, []); ordine.push(k); }
      mappa.get(k).push(l);
    });
    const gruppi = ordine.map((k, i) => {
      const ls = mappa.get(k).map((l, j) => ({ l, j }))
        .sort((a, b) => ((Number(a.l.posizione) || 1) - (Number(b.l.posizione) || 1)) || a.j - b.j).map(x => x.l);
      return { id: k, data: String(ls[0].data || '').slice(0, 10), tecnico: ls[0].tecnico || '', lavori: ls, i };
    });
    gruppi.sort((a, b) => (a.data < b.data ? 1 : a.data > b.data ? -1 : a.i - b.i));
    return gruppi.map(g => ({ id: g.id, data: g.data, tecnico: g.tecnico, lavori: g.lavori }));
  }

  /** Quanti clienti diversi. */
  const contaClienti = lavori => new Set((lavori || []).map(chiaveCliente)).size;
  const nLavori = n => (n === 1 ? '1 lavoro' : n + ' lavori');
  const nClienti = n => (n === 1 ? '1 cliente' : n + ' clienti');
  /** "3 lavori · 2 clienti" ("1 lavoro" da solo, senza "1 cliente"). */
  function lavoriEClienti(lavori) {
    const n = (lavori || []).length;
    const c = contaClienti(lavori);
    return n === 1 ? nLavori(1) : nLavori(n) + ' · ' + nClienti(c);
  }

  /** "2 da inviare · 1 inviato · 1 fatturato" (solo le parti che ci sono). */
  function riassuntoStati(lavori) {
    const c = { BOZZA: 0, INVIATO: 0, FATTURATO: 0 };
    (lavori || []).forEach(l => { const s = statoVisto(statoDi(l)); if (c[s] !== undefined) c[s] += 1; });
    const parti = [];
    if (c.BOZZA) parti.push(c.BOZZA + ' da inviare');
    if (c.INVIATO) parti.push(c.INVIATO + (c.INVIATO === 1 ? ' inviato' : ' inviati'));
    if (c.FATTURATO) parti.push(c.FATTURATO + (c.FATTURATO === 1 ? ' fatturato' : ' fatturati'));
    return parti.join(' · ');
  }

  /**
   * Un'email per destinatario: [{ chiave, lavori }], nell'ordine in cui i destinatari compaiono. chiave(lavoro) dice a chi
   * va (chi paga: il cliente del lavoro, la regola di sempre); senza, il cliente del lavoro.
   */
  function perDestinatario(lavori, chiave) {
    const di = typeof chiave === 'function' ? chiave : chiaveCliente;
    const mappa = new Map();
    (lavori || []).forEach(l => {
      const k = di(l);
      if (!mappa.has(k)) mappa.set(k, { chiave: k, lavori: [] });
      mappa.get(k).lavori.push(l);
    });
    return Array.from(mappa.values());
  }

  /**
   * 04/12/2026 (Manuel: "vorrei selezionare il cliente una sola volta, all'inizio [...] Se nella stessa giornata lavoro
   * per clienti diversi, creo un rapportino separato per ciascuno"): i clienti dei lavori di un rapportino, senza doppi,
   * nell'ordine in cui compaiono ([{ idCliente, cliente }]); un lavoro ancora senza cliente non conta. Uno o nessuno: il
   * rapportino ha il cliente in cima e i lavori non lo chiedono. Più di uno: un rapportino di prima, che resta com'è (ogni
   * lavoro col suo cliente). Casi in pc/prove/casi-cliente-progetto.json, gli stessi del telefono.
   */
  function clientiDelRapportino(lavori) {
    const visti = new Map();
    (lavori || []).forEach(l => {
      if (!l || (!l.idCliente && !normalizza(l.cliente))) return;
      const k = chiaveCliente(l);
      if (!visti.has(k)) visti.set(k, { idCliente: String(l.idCliente || ''), cliente: String(l.cliente || '').trim() });
    });
    return Array.from(visti.values());
  }

  /** I lavori sono tutti di un rapportino solo? Il suo numero, altrimenti ''. */
  function unRapportino(lavori) {
    const g = Array.from(new Set((lavori || []).map(giornataDi)));
    return g.length === 1 ? g[0] : '';
  }

  /**
   * Oggetto e frase dell'email per i lavori di un destinatario. periodoInvio = RegoleInvio.periodoInvio. Un rapportino
   * solo: "Rapportino <numero> del <data>"; più rapportini: giorno, settimana, mese o più mesi (casi-invio.json).
   */
  function oggettoInvio(lavori, periodoInvio) {
    const lista = lavori || [];
    const numero = unRapportino(lista);
    if (numero && lista.length) return periodoInvio([String(lista[0].data).slice(0, 10)], numero);
    return periodoInvio(lista.map(l => String(l.data).slice(0, 10)));
  }

  /**
   * La casella del rapportino nell'elenco: 'tutti' se tutti i suoi lavori sono scelti, 'alcuni', 'nessuno'.
   * scelti: un Set di chiavi; chiaveDi(lavoro) -> la chiave del lavoro.
   */
  function casellaRapportino(lavori, scelti, chiaveDi) {
    const n = (lavori || []).filter(l => scelti.has(chiaveDi(l))).length;
    return n === 0 ? 'nessuno' : n === lavori.length ? 'tutti' : 'alcuni';
  }

  const Regole = {
    statoVisto, parolaStato, daInviare, daFatturare, fermo, senzaOre, fraseSenzaOre, nuoviSenzaOre, tornatiDaInviare, giornataDi, chiaveCliente, raggruppa, contaClienti, nLavori, nClienti,
    lavoriEClienti, riassuntoStati, perDestinatario, unRapportino, oggettoInvio, casellaRapportino, clientiDelRapportino,
  };
  radice.WisperRegoleLavori = Regole;
  if (typeof module !== 'undefined' && module.exports) module.exports = Regole;
})(typeof window !== 'undefined' ? window : globalThis);
