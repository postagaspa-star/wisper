# Scadenziario di spese ed entrate coi documenti

29/11/2026. Branch `ccr-96bc3708-acyw30`, da rivedere prima di unirlo. Schema 15 (migrazione
`015-scadenziario.sql`). Non ancora pubblicato: niente numero di versione, niente diario.

## La richiesta

Il papà di Andrea vuole seguire ogni pratica dall'avviso di scadenza fino al pagamento o all'incasso,
alla raccolta dei documenti e all'eventuale uso nella dichiarazione dei redditi. È "finita" quando
l'esempio dell'assicurazione annuale (punto 7 della richiesta) si gestisce dall'inizio alla fine senza
promemoria o archivi tenuti a parte.

## La decisione principale: niente secondo scadenziario

In Wisper c'erano già due cose con le date:

| | `scadenze` (fasi 5 e 6) | `impegni` (fase 4, Banche e scadenze) |
|---|---|---|
| Cosa | verifiche degli impianti, documenti, revisioni, visite mediche | F24, tributi, rate, affitto |
| Soldi | no | sì: entrata o uscita, importo anche da scrivere |
| Ripetizione | la prossima nasce quando si fa | una riga per ogni periodo, 12 mesi avanti |
| Pagamento | "fatta" | movimento in banca abbinato (anche in parte) |

La richiesta è fatta di soldi: le voci dello scadenziario **sono gli impegni**, con quello che mancava.
Così ogni informazione sta in un posto solo e continua a entrare nel saldo previsto, nella situazione
finanziaria e nello scadenziario di cassa. La pagina "Tributi e F24" diventa "Spese ed entrate" (i
tributi ci sono ancora, con le proposte di Wisper da confermare); l'indirizzo `#banche/tributi` resta e
apre la pagina nuova.

## Cosa c'è

**La voce** (`impegni` + colonne nuove): titolo, categoria (parola libera, con proposte), descrizione,
spesa o entrata, soggetto, importo previsto (anche vuoto, si scrive quando si conosce), scadenza,
ripetizione (mese, 3 mesi, 6 mesi, anno, fino a una data), collegamento a commessa, parcella (solo
entrate) o fattura ricevuta (solo spese), note. I dati per pagare: beneficiario, IBAN (controllato),
causale, avviso pagoPA (18 cifre), link per pagare (solo `https://`). Ogni periodo di una serie ha la sua
voce: importi, pagamenti e allegati suoi. Pagato un periodo, se il successivo non c'è ancora nasce
subito, vuoto (`assicuraProssima`): l'anno dopo dell'assicurazione si vede appena pagata quella di
quest'anno, non due settimane prima della scadenza.

**Pagamento o incasso**: data, importo (tutto o in parte), conto, modalità (bonifico, pagoPA, carta,
addebito, F24, contanti, assegno, altro: colonna nuova `movimenti.modalita`). Il pagamento fatto fuori da
Wisper si registra e basta; pagare dentro Wisper resta da valutare a parte. Il link per pagare si apre
dalla scheda.

**I documenti** (`impegno_allegati`): ognuno col suo ruolo, documento iniziale, disposizione di
pagamento, quietanza, altro. Disposizione e quietanza restano distinte. **Allegare non segna mai pagato**
(provato). I file arrivano con `/carica?per=impegno` (Banche 2 e il permesso dei soldi) e si leggono con
Banche 1 e i soldi (file di tipo `impegno`: per questo la migrazione rifà la tabella `file`, come la 014).

**La quietanza**: registrando il pagamento si spunta "Aspetto la quietanza" con "ricordamelo fra N giorni"
(5 di base) e, se si vuole, "poi ripeti ogni N giorni". La voce resta tra le quietanze da caricare
finché un allegato classificato quietanza non arriva: allora la richiesta e il suo promemoria si
chiudono. Il promemoria si rimanda (domani, fra 3 giorni, una settimana, un giorno scelto). Se la
quietanza viene tolta o riclassificata, torna "attesa".

**I promemoria** (`promemoria`), tre tipi:
- *della scadenza*: quanti se ne vogliono, N giorni prima, il giorno, N giorni dopo (questi si possono
  ripetere ogni N giorni finché la voce resta aperta). Si contano dalla scadenza di oggi: se la scadenza
  cambia, si spostano. Ognuno parte una volta per scadenza (`mandato_per`); se ne scadono più insieme
  parte una notifica sola; uno "prima" superato da uno più vicino già partito tace (niente doppioni
  quando la data si sposta). Uno "prima" non parte dopo la scadenza, e nessuno parte su una voce pagata.
- *della quietanza*: un giorno fisso, si rimanda e si ripete.
- *della dichiarazione*: un giorno fisso per preparare la raccolta, indipendente da scadenze e pagamenti.

Canali: la campanella di Wisper (che è anche la notifica sul telefono) e l'email (dal postino, se è
collegato) all'indirizzo di chi ha messo il promemoria. Partono dall'ora del riepilogo del mattino
(`NOTIFICHE_ORA`), al massimo una volta al giorno, nel giro di ogni minuto (`giroPromemoria` dentro
`giroPortale`). Le notifiche sono un gruppo nuovo delle preferenze, "Scadenze e pagamenti", e portano
alla scheda della voce o alla raccolta.

**La dichiarazione dei redditi** (`dichiarazioni`, `dichiarazione_voci`): "Da richiamare per la
dichiarazione dei redditi" su una voce intera o su un solo allegato, anche prima di avere i documenti.
Si sceglie la raccolta ("Redditi PF 2027 – anno d'imposta 2026", nasce da sola dall'anno), le note per il
commercialista, "da verificare con il commercialista". Il segmento "Dichiarazioni" mostra ogni raccolta
con le voci divise in *mancano documenti*, *pronte*, *consegnate*; "Segna consegnata" (e riapri), il
promemoria, e **"Scarica documenti e riepilogo"**: uno ZIP con una cartella per voce (i documenti col
ruolo davanti al nome) e `Riepilogo.csv` per Excel. Il contrassegno organizza e ritrova: Wisper non dà
nessun trattamento fiscale, e lo scrive nel riepilogo.

**La schermata** (Banche e scadenze › Spese ed entrate): sei riquadri che sono anche i filtri (in arrivo
nei 30 giorni, spese da pagare e entrate da incassare entro 3 mesi, scadute, quietanze da caricare, per
la dichiarazione), filtri per periodo, spese o entrate, categoria, soggetto, dichiarazione, e la ricerca;
vista a elenco o a calendario del mese. Ogni riga mostra **lo stato dei soldi e quello dei documenti
separati**. Le voci compaiono anche nel Calendario di Wisper (giorno, settimana, mese) per chi vede
Banche e i soldi; un clic apre la scheda.

**La scheda della voce** è il punto d'accesso a tutto: importo, scadenza, stato dei soldi e dei
documenti; "Registra il pagamento" (o l'incasso), "Scrivi l'importo", "Cambia la voce"; i documenti e
la quietanza; i pagamenti; i dati per pagare con "Copia" e il link; i promemoria; la dichiarazione;
i collegamenti; gli altri periodi della serie (lo storico).

## Le azioni nuove del server

`scadenzeSoldi`, `voce`, `allegaVoce`, `cambiaAllegatoVoce`, `togliAllegatoVoce`, `quietanza`,
`salvaPromemoria`, `promemoriaData`, `rimandaPromemoria`, `chiudiPromemoria`, `dichiarazioni`,
`dichiarazione`, `salvaDichiarazione`, `richiamaInDichiarazione`, `cambiaVoceDichiarazione`,
`togliVoceDichiarazione`, `consegnaDichiarazione`, `pacchettoDichiarazione`. Cambiate (solo aggiunte):
`salvaImpegno` (campi nuovi e `promemoria`), `segnaPagamento` (`modalita`, `quietanza`), gli impegni
nelle risposte (campi nuovi; le entrate dicono "Da incassare / Incassato"). Tutto con i permessi di
Banche e scadenze e il permesso dei soldi. Codice in `server/src/azioni/scadenziario.js`; i punti
toccati di `banche.js` sono segnati "29/11/2026".

## Le prove

- `server/prove/scadenziario.test.js`: l'esempio dell'assicurazione passo per passo (gli 8 punti), i
  promemoria senza doppioni quando la data si sposta, le scadute che si ripetono e l'email, le entrate,
  i controlli, i permessi.
- Le prove delle migrazioni sanno della 015 (`COLONNE_015` in `prove/aiuto.js`) e dello schema 15.
- Interfaccia: l'esempio dell'assicurazione fatto cliccando (Chromium, `finto-ponte.js` contro il server
  di prova), dalla voce nuova al pacchetto ZIP, senza errori nella pagina. Anche la visita guidata (le
  voci di esempio si guardano e basta).
- Prima di questo lavoro c'erano già 2 prove del server rosse (il file `.ics` di Manuel con gli a capo,
  la chiusura dello studio legata al giorno) e 1 del computer (i tempi dei ticket col cambio dell'ora):
  sono rimaste le stesse, nient'altro.

## Cosa manca o è da decidere

- **Il telefono**: l'app Android non mostra ancora le voci nuove (qui non c'è l'SDK per compilarla). Il
  server resta compatibile: le app di oggi vedono gli impegni come prima. Le notifiche dei promemoria
  arrivano già sul telefono come tutte le altre; aprirle porta alla scheda solo sul computer.
- **Pagare dentro Wisper** (pagoPA, banca): fuori, come chiesto.
- **Il calendario in altre app** (il file `.ics`): le voci non ci vanno, per non mandare importi fuori.
  Da decidere con Andrea.
- **Esporta tutto** non ha ancora un file per allegati, promemoria e dichiarazioni (sono nella copia del
  database, come tutto).
- Le categorie sono parole libere con proposte: se diventano troppe, si può farne un elenco in
  Impostazioni.
- "Da pagare / da incassare" contano le scadute e i prossimi 3 mesi (le serie arrivano a 12 mesi: tutte
  insieme sarebbero rumore); le altre si vedono in "Tutte".

## Le correzioni del 30/11/2026 (ricontrollo)

Andrea ha fatto ricontrollare il ramo ("Non è che me lo ricontrolleresti?") e poi: "Sì, sistema tutto". Dieci punti
trovati e sistemati; dove l'accordo taceva le decisioni sono queste.

1. **Una voce collegata a una parcella o a una fattura ricevuta non ha soldi suoi.** Prima la cassa contava due
   volte (la parcella e la voce) e incassare la voce non chiudeva la parcella. Ora i soldi sono quelli del documento:
   la voce senza importo prende il totale del documento, nella previsione di cassa si conta solo il documento, "Segna
   il pagamento" dalla voce registra UN movimento abbinato al documento (`pagaVoceCollegata` in `banche.js`), i
   pagamenti del documento si vedono nella scheda della voce (`movimentiDellaVoce`), un movimento non si abbina a una
   voce collegata e una voce con pagamenti suoi non si collega dopo. Campo nuovo `soldiDi` ('fattura', 'ricevuta'
   o vuoto). Così "la stessa informazione si registra una volta sola" vale anche per i soldi.
2. **La pagina si apre su quello che resta da fare.** Segmento nuovo `aperte` (aperte, o pagate con la quietanza
   attesa); `tutte` mette prima quelle da fare dalla più vicina, poi le chiuse dalla più recente (prima in cima
   c'erano le pagate più vecchie).
3. **Le proposte di Wisper** hanno di nuovo il loro filtro (segmento `proposte`, pillola "Proposte di Wisper · N"):
   il riquadro della Dashboard porta lì.
4. **Il pacchetto per il commercialista** tiene l'estensione dei file anche coi nomi lunghi (`nomeFileSicuro`).
5. **La quietanza tolta**: se era stata chiesta torna attesa e il suo promemoria riparte (da domani al più presto);
   se non era stata chiesta (un file messo per sbaglio su una voce mai pagata) non resta niente. Colonna
   `impegni.quietanza_chiesta`.
6. **La raccolta riaperta** rimette da consegnare solo le voci consegnate insieme a lei, non quelle segnate a mano
   una per una (`dichiarazione_voci.con_la_raccolta`).
7. **Una voce che diventa una serie** coi promemoria nella stessa richiesta li dà a tutti i periodi.
8. **Il link per pagare** è solo `https://`.
9. **Niente frasi d'aiuto fisse** nelle pagine e nelle finestre (regola di `CLAUDE.md`): tolte; un passo nuovo
   nella visita guidata ("Scadenze"). Prototipo delle schermate del telefono in `docs/prototipo/Scadenziario.html`.
10. **Le prove**: la ricetta `tributo-nuovo` cliccava un pulsante che non c'è più; ricette nuove `voci`,
    `voci-tutte`, `voci-calendario`, `voce-nuova`, `voce-scheda`, `dichiarazioni`; giro cliccato nuovo
    `pc/prove/prova-flussi-scadenziario.js` (l'esempio dell'assicurazione dall'inizio alla fine, 10 passi).

Quello che mancava rispetto alla richiesta di Manuel, aggiunto: la **ripetizione personalizzata** ("Altro…": ogni N
mesi o anni), il **soggetto nuovo** scritto lì per lì nel modulo della voce (solo il nome, il resto in Clienti), il
**riscontro dell'incasso** per le entrate (è la "quietanza" delle entrate: stesso ruolo, nome suo, col suo
promemoria), i tributi riconoscibili nell'elenco (F24 · codice).

Restano fuori, come prima: pagare dentro Wisper, le voci nel calendario per le altre app (`.ics`), un file di
"Esporta tutto" per allegati, promemoria e dichiarazioni.

## Dal 01/12/2026 (1.7.0): le spese e la dichiarazione sono in Fiscalità

Manuel ha chiesto le quietanze "in un sistema a parte dalle banche". Dalla 1.7.0 le uscite di questo accordo stanno
nella voce di menu **Fiscalità** (Spese personali, Pagamenti e tasse, Dichiarazione dei redditi anno per anno) e si
pagano senza la banca; in Banche restano lo scadenziario di cassa e le **Entrate attese**, che seguono ancora le regole
scritte qui (incasso col conto e il movimento, riscontro dell'incasso, richiamo a mano per la dichiarazione). Le pagine
"Spese ed entrate" e "Dichiarazioni" di Banche, le loro ricette e il giro `prova-flussi-scadenziario.js` non ci sono
più: il giro è `pc/prove/prova-flussi-fiscalita.js`. Accordo: [fiscalita.md](fiscalita.md).
