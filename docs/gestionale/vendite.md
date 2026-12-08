# Le vendite dal rapportino alla fattura, il menu di Manuel, l'anteprima dei documenti

Accordo dell'08/12/2026. Uscirà come **1.10.0** (telefono codice 33, computer 1.10.0) col server **0.19.0** (schema 17,
nessuna migrazione). Vale sopra a `menu.md` per l'ordine e i nomi del menu e sopra a `invoice.md` e `fase4.md` per il
percorso dal rapportino alla fattura. La Previdenza (punto 6 di Manuel) ha un accordo suo, dopo questa versione.

## 1. Le richieste

Andrea, con sei foto (le prime tre di Wisper, le altre tre di FlexTax; dati veri: mai nel repository):

- "dobbiamo ristrutturare il workflow delle vendite: la prima cosa è rimuovere completamente la pagina Fatture, e
  rimuovere tutti i collegamenti ad essa collegati";
- dal rapportino: Inviare (foto 1, "anche con più rapportini di clienti diversi deve apparire questa schermata"),
  Modificare ("tramite una matitina, ma solo se clicchi dentro ad un rapportino singolo"), vedere il PDF (solo dal
  rapportino singolo), Segnare da Inviare, Avviso di Parcella ("l'invio di una parcella pro-forma: dovrà aprire la
  stessa schermata della foto 2, che una volta inviata dovrà apparire nella pagina Parcelle pro-forma"), "e poi basta";
- Parcelle pro-forma: al posto di "Da fatturare" in alto a destra un pulsante per creare una parcella pro-forma "che ti
  dovrà permettere di selezionare i rapportini con tutti i filtri e la barra di ricerca"; da lì si fattura ("al posto
  del tasto passa al programma ci deve essere quello con scritto Fattura"), poi la fattura va in Vendite come Da
  incassare; Vendite resta com'è, con l'importazione degli XML delle fatture fatte fuori da Wisper;
- preventivi, parcelle pro-forma e parcelle: cliccandoci si vede l'anteprima, "come su FlexTax un tasto con un occhio",
  in un pop-up, "mettendo però solo i tasti di cui abbiamo le funzioni";
- sul NAS: due correzioni ai dati veri (i rapportini di un cliente tornati Da inviare, una fattura tornata Da
  incassare), fatte l'08/12 alle 17:44 con le azioni del server, come Andrea, dopo la copia
  `dati-prima-della-correzione-20261208-1744`.

Manuel (per messaggio ad Andrea), il menu in 8 punti: Fatturazione = Vendite, Parcelle proforma, Preventivi, Acquisti,
Spese, Clienti e fornitori (senza Fiscalità); "Project Management" diventa **Lavoro** con Commesse, Progetti, Prodotti e
servizi, Rapportini, Ticket; Fiscalità = Spese personali, Pagamenti, Banche, Dichiarazioni dei redditi; Calendario =
Scadenze; Documenti = Documenti partita IVA, Immobili ("prima di modificarlo, chiarire cosa contiene e a cosa serve"),
Archivio documenti (il Documenti di Altro); Previdenza con un cruscotto suo; Impostazioni come ora, con Impostazioni
fatture dentro le impostazioni dello studio e "distinguere chiaramente la configurazione delle banche dalla loro
gestione nel menu Fiscalità"; Altro si elimina.

## 2. Le risposte di Andrea (08/12/2026)

1. **Fattura**: "In Vendite subito, emette FlexTax". Il pulsante Fattura mette la parcella in Vendite come Da incassare,
   col prospetto e l'XML per FlexTax; numero e invio allo SdI restano a FlexTax; l'XML importato si attacca alla stessa
   fattura, senza doppioni.
2. **WhatsApp e Portale clienti** (in Altro, non nella lista di Manuel): in Impostazioni, dopo Integrazioni.
3. **Previdenza**: subito dopo questa versione, a parte (prima le regole EPPI da verificare).

## 3. Il menu

| Voce o gruppo | Dentro | Cosa apre |
|---|---|---|
| Dashboard | | la Dashboard |
| Fatturazione | Vendite, Parcelle pro-forma, Preventivi, Acquisti, Spese, Clienti e fornitori | `#invoice/vendite`, `#invoice/proforma`, `#invoice/preventivi`, `#invoice/acquisti`, `#spese`, `#clienti` |
| Lavoro (era Project management) | Commesse, Progetti, Prodotti e servizi, Rapportini, Ticket | le pagine di sempre |
| Fiscalità | Spese personali, Pagamenti, Banche, Dichiarazioni dei redditi | `#fiscalita/spese`, `#fiscalita/tasse`, `#banche`, `#fiscalita/dichiarazione` |
| Calendario | Scadenze | `#attivita/calendario` |
| Documenti | Documenti partita IVA, Immobili, Archivio documenti | Work in Progress, Work in Progress, `#documenti` |
| Previdenza | | Work in Progress (fino alla versione della Previdenza) |
| Impostazioni | Studio e utenti, Persone, Modelli, Mezzi, Collaboratori, Integrazioni, WhatsApp, Portale clienti, Conti bancari | `#amministrazione`, …, `#comunicazioni`, `#portale`, `#banche/conti` |

- **Conti bancari** (era la seconda Banche): la configurazione (i conti dello studio) col nome diverso dalla gestione
  (Fiscalità › Banche: scadenziario, entrate, movimenti). Scelta mia per "distinguere chiaramente".
- **Impostazioni fatture** (la PEC degli acquisti, le attività ATECO) è una riga di Studio e utenti:
  `#amministrazione/fatture`; `#invoice/impostazioni` ci porta.
- **Pagamenti** e **Dichiarazioni dei redditi**: i nomi di Manuel; le pagine non cambiano.
- **Immobili** resta Work in Progress: la domanda di Manuel ("cosa contiene e a cosa serve") ha la risposta nel
  messaggio di consegna; si costruisce quando Manuel decide.
- I numerini della fatturazione (i clienti con qualcosa da fatturare) vanno su **Parcelle pro-forma**, dove si prepara
  la parcella. Le regole restano in `MENU_MAPPA` (`pc/ui/regole.js`) e `MenuMappa` (`ui/Navigazione.kt`), casi in
  `pc/prove/casi-menu.json`.

## 4. Dal rapportino alla parcella pro-forma

### 4.1 Le azioni di un rapportino

- **Un rapportino aperto** (il pannello a destra sul computer, la pagina sul telefono): Invia (giallo quando c'è
  qualcosa da mandare), **Modifica** con la matita, PDF, Segna da inviare (era "Riporta da inviare", solo per gli
  inviati fuori da una fattura), **Avviso di parcella**. Niente menu ⋯: **Elimina** sta dentro Modifica, in fondo
  all'editor (rosso, come "Togli questo lavoro"), alle stesse condizioni di prima.
- **Più rapportini scelti** (la barra in basso): Invia, Segna da inviare, Avviso di parcella, Scegli tutti, togli la
  scelta. Spariscono "Segna inviati" (sta nella finestra d'invio: "Segna inviati senza email") e "Segna fatturati a
  mano" (si fattura dalla parcella pro-forma).
- **Invia** apre sempre la finestra della foto 1, anche con rapportini di clienti diversi (una scheda per cliente, come
  dalla 1.2.0).

### 4.2 Avviso di parcella

- Prende i lavori dei rapportini scelti che si possono fatturare (Da inviare o Inviati, approvati se serve, fuori da
  ogni parcella o fattura, non di una commessa a corpo): le stesse regole di `sorgentiDaFatturare`. Le spese di un
  rapportino vengono con lui. Quelli che non si possono fatturare si saltano e l'avviso dice quali e perché.
- **Una parcella pro-forma per cliente** (`preparaFattura`, invariata). Con un cliente solo si apre la sua schermata
  (foto 2); con più clienti si va su Parcelle pro-forma: "Preparate 3 parcelle pro-forma, una per cliente".
- La schermata della parcella pro-forma è l'editor della bozza di sempre (righe dai Servizi, conti, data, scadenza,
  pagamento, causale, ritenuta, documento TD01/TD06, nota per te), all'indirizzo `#invoice/proforma/<id>`
  (`#fatturazione/bozza/<id>` ci porta). In alto: ⋯ (Elimina = scarta la bozza, con le cose che tornano da fatturare),
  Anteprima (l'occhio), **Invia** e **Fattura**. Un solo giallo: Invia finché la pro-forma non è stata mandata, poi
  Fattura.
- **Invia** apre la finestra d'invio nella forma della foto 1: a sinistra il documento (FAT-01), a destra A, Oggetto,
  Messaggio, Annulla, Solo il PDF, Invia l'email (`inviaAvviso`, invariata). Mandata, la riga in Parcelle pro-forma dice
  Mandata.

### 4.3 Parcelle pro-forma

- Solo le bozze (`stato = 'bozza'`): quelle fatturate passano in Vendite.
- Giallo in alto a destra **Nuova parcella pro-forma** (al posto di "Da fatturare"): una finestra grande coi rapportini
  da fatturare, la barra di ricerca e i filtri dei Rapportini (cliente, mese, commessa, progetto), una casella per
  rapportino e "Scegli tutti"; sotto, per i clienti scelti, le altre cose da fatturare che non sono rapportini (spese al
  cliente, scadenze delle commesse a corpo, ticket chiusi), anche loro con la casella. Giallo **Prepara la parcella
  pro-forma** (una per cliente, come 4.2). È il "Da fatturare" di prima dentro una finestra: le cose da fatturare non
  si perdono.
- Una riga si apre nell'anteprima (§6); l'occhio sulla riga fa lo stesso.

### 4.4 Fattura

- **Fattura** (era "Passa al programma") apre la finestra del prospetto per FlexTax: i campi da copiare, il prospetto
  in PDF (FAT-03), l'XML da completare; giallo **Fattura** (era "Segna come passata al programma", `passaAlProgramma`
  invariata). Con qualcosa che manca il giallo non c'è e la finestra dice cosa manca.
- Fatturata, la parcella esce da Parcelle pro-forma e va in **Vendite** come Da incassare (stato `pronta`: il numero lo
  dà FlexTax). Quando si importa l'XML emesso si attacca a lei (`confermaXml`, invariata) e prende numero e data.

### 4.5 Vendite e Acquisti

- Vendite: le fatture emesse e quelle fatturate in Wisper che aspettano l'XML (`pronta`), con le stesse colonne; per
  queste il numero è il riferimento (W-8) con "numero da FlexTax", lo stato si conta dagli incassi come le altre
  (Da incassare, In parte, Incassata, Scaduta). Giallo Importa XML, come oggi.
- Acquisti: come oggi; una riga apre la ricevuta nella sua finestra (era nella pagina Fatture).

## 5. Via la pagina Fatture

`#fatturazione` (Da fatturare · Fatture · Ricevute · Scadenze di pagamento · Riepilogo) non c'è più. Dove portavano i
collegamenti:

| Prima | Adesso |
|---|---|
| `#fatturazione` (Da fatturare), Casa e Dashboard "Da fatturare…" | `#rapportini` nel segmento Da fatturare (col mese, se c'era) |
| una fattura (`fattura`, `fatture`, `#fatturazione/fatture`) | Vendite con la sua anteprima aperta |
| una bozza (`#fatturazione/bozza/<id>`) | `#invoice/proforma/<id>` |
| una ricevuta (`ricevuta`, `ricevute`) | Acquisti con la sua finestra aperta |
| "Prepara la bozza" (rapportino, commessa) | Avviso di parcella / Prepara la parcella pro-forma |
| Scadenze di pagamento, Riepilogo del fatturato | il riepilogo di Vendite e il Calendario › Scadenze |
| Modelli FAT-01/02/03 "Dove esce" | Parcelle pro-forma, Vendite |

## 6. L'anteprima dei documenti (come FlexTax)

Un pop-up grande (non una pagina): in testa il tipo, il numero e la data ("Parcella n. 12 del 01/12/2026"); a sinistra
il documento com'è stampato (lo stesso HTML del PDF, in una cornice che scorre); a destra il cliente, l'importo, la
causale o l'oggetto e i pulsanti raggruppati; in basso la fila delle azioni. Solo i pulsanti che fanno già qualcosa:

| Documento | A destra | In basso |
|---|---|---|
| Preventivo (PRE-01) | Anagrafica · Invia: E-mail con PDF · PDF: Scarica, Apri | Modifica, Duplica, Nuova revisione, Accetta / Crea la commessa (secondo lo stato), Rifiuta; giallo quello di oggi (`RP.azioneGialla`) |
| Parcella pro-forma (FAT-01) | Anagrafica · Invia: E-mail con PDF · PDF: Scarica, Apri | Elimina (rosso), Modifica, Fattura; giallo Invia finché non è mandata, poi Fattura |
| Fattura o parcella (FAT-02), da FlexTax o in attesa dell'XML | Incassi (con Segna un incasso) · Scadenza · Anagrafica · Invia: Copia PDF per il cliente, Promemoria di pagamento · PDF: Scarica, Apri · XML: Scarica XML (quando c'è) | Nota di credito, Torna in bozza e Scarta (solo in attesa dell'XML), Segna emessa senza XML; giallo Importa l'XML emesso (in attesa) o Segna un incasso (da incassare) |

Sul computer: una riga o l'occhio aprono l'anteprima; Esc o la X la chiudono. Sul telefono: un tocco sulla riga apre
l'anteprima a tutto schermo (la pagina del documento come immagine, che si ingrandisce), le stesse azioni sotto.

## 7. Server 0.19.0

- `invoice {parte: vendite}`: anche le fatture `pronta` (tipo fattura), riga con `inAttesaXml: true`, `numero` = il
  riferimento; stato dagli incassi; `scaduta` vale anche per le `pronta`.
- `invoice {parte: proforma}`: solo le `bozza`.
- Il resto delle azioni non cambia: `preparaFattura`, `salvaFattura`, `scartaFattura`, `inviaAvviso`, `pacchetto`,
  `passaAlProgramma`, `confermaXml`, `tornaInBozza`, `segnaEmessa`, `segnaIncasso`, `preparaNotaCredito`.

## 8. Cosa si decide (dove la richiesta taceva)

- Elimina dentro Modifica (la richiesta elenca le azioni "e poi basta").
- Una pro-forma per cliente; più clienti: la pagina delle pro-forma.
- La finestra "Nuova parcella pro-forma" tiene anche le cose da fatturare che non sono rapportini (sul NAS l'08/12: 1
  scadenza di una commessa e 3 spese al cliente), che senza la pagina Fatture non avrebbero più un posto.
- Fattura sta in vista anche prima di mandare la pro-forma (a un ente pubblico la pro-forma può non servire), ma è gialla solo dopo.
- I numerini della fatturazione su Parcelle pro-forma; "Da fatturare" della Dashboard porta ai Rapportini.
- Conti bancari in Impostazioni (la configurazione), Banche in Fiscalità (la gestione).
- I testi che rimandavano alla pagina Da fatturare ora dicono dove si fattura: il ticket chiuso "Chiuso: da fatturare
  con una parcella pro-forma (…)", la funzione Invoice spenta "Spariscono Vendite, Parcelle pro-forma e Acquisti" (server,
  computer e telefono).
- Il rapportino di un ticket ancora aperto non ha Avviso di parcella: il lavoro aspetta la chiusura del ticket (le regole
  di sempre di `sorgentiDaFatturare`).
- La prova del menu laterale apre Documenti (non più Altro) come gruppo vicino al fondo: Impostazioni, con nove voci, in
  620 pixel di altezza non sta intera.

## 9. 1.10.1: i lavori delle commesse a corpo (08/12/2026 sera)

Andrea, con la foto del telefono (tre rapportini Da inviare dello stesso cliente, tutti scelti, Avviso di parcella):
"Nessuno di questi lavori si può mettere in una parcella pro-forma: [...] (è già in una parcella pro-forma, o la sua
commessa si fattura a corpo)". "Che significa che non puoi fare una parcella pro-forma perché ce n'è un'altra? Ed il bello
è che non c'è neanche una parcella pro-forma [...] E cosa significa che la commessa si fattura a corpo".

**Cosa succedeva.** La commessa di quei lavori era stata creata scegliendo "Come si fattura: A corpo". Per Wisper (fase 4,
§15.2) una commessa a corpo si fattura con le scadenze del contratto (acconto, avanzamenti, saldo) e i suoi rapportini non
si fatturano mai, per non far pagare due volte lo stesso lavoro. Il telefono non sapeva quale dei due motivi fosse e li
scriveva insieme. Sul NAS l'08/12: 6 commesse a corpo su 13, 5 senza nessuna scadenza (su quelle non si poteva fatturare
niente), 8 lavori bloccati.

**Scelta di Andrea** (fra "Senza scadenze, i rapportini", "Sempre, se li scegli" e "Restano fuori, avviso chiaro"):
**"Sempre, se li scegli"**. Con Avviso di parcella, e nella finestra Nuova parcella pro-forma, i lavori di una commessa a
corpo entrano sempre dopo una domanda, anche se la commessa ha le scadenze (il rischio di far pagare due volte lo stesso
lavoro lo decide chi sceglie).

**Come funziona.**
- Server 0.19.1: `daFatturare {ancheACorpo: si}` mette anche i lavori delle commesse a corpo, con `commessaACorpo: true`;
  `preparaFattura {ancheACorpo: true}` li accetta. Senza (Dashboard, pagina della commessa, app di prima) tutto come
  prima: i soldi da fatturare della commessa non cambiano.
- Il perché lo dice il server: `daFatturare {perche: [id dei lavori]}` risponde `fuori: {id: frase}` per quelli che non
  sono da fatturare ("è già nella parcella pro-forma W-12", "è già nella fattura n. 34", "è già fatturato", "è annullato",
  "aspetta l'approvazione", "non ha il cliente", "si fattura quando il ticket T-3 è chiuso", "la commessa 26ST003 è a
  corpo" solo senza `ancheACorpo`…). Le frasi indovinate dalle app restano solo per un server di prima; l'ultima ora è
  "non è fra le cose da fatturare".
- La domanda (casi condivisi `pc/prove/casi-a-corpo.json`, `RF.confermaACorpo` = `RegoleProforma.confermaACorpo`):
  "Commessa a corpo · La commessa 26ST003 è a corpo: di solito si fattura con le scadenze del contratto, non coi
  rapportini. Metto lo stesso questi 3 lavori nella parcella pro-forma?" · Annulla · **Mettili lo stesso** (giallo).
- Nella finestra Nuova parcella pro-forma il rapportino con lavori a corpo ha la pillola grigia "A corpo" accanto alla
  commessa (computer) o sotto commesse e progetti (telefono); la domanda arriva a Prepara.
- Sul telefono l'Avviso di parcella parte da tre posti (pagina del rapportino, barra dei scelti, commessa): la domanda la
  mostra un foglio unico della pagina principale (`Avvisi.chiedi` + `StratoDomande`).
