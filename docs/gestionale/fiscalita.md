# Fiscalità: spese personali, pagamenti e tasse, dichiarazione dei redditi

Accordo del 30/11/2026 (sera). Vale sopra a `scadenziario.md` dove i due si contraddicono.

## La richiesta

Andrea, il giorno dopo la 1.6.0: "Mio padre mi ha detto che però lui vorrebbe le Quietanze in un sistema a parte dalle
banche, anche perché non ha senso. E già che ci siamo, secondo me è ottimo creare una sezione per la Dichiarazione dei
Redditi a parte, prendendo come spunto la sua struttura su FlexTax".

Il modello è la mappa disegnata da Manuel (tre fogli: com'è fatto Flextax, com'è fatto Wisper oggi, le funzionalità che
vuole). La mappa sta fuori dal repository; qui c'è quello che dice.

**Flextax, Dichiarazioni › Dichiarazione aaaa**: Sintesi, Dati generali, Altri dati, Altri redditi, Immobili, Sintesi
entrate, Spese personali, Sintesi F24, Crediti imposta. In Flextax "F24 e quietanza" sta fra i Documenti, non fra i
soldi.

**Funzionalità › Fiscalità** (quello che vuole in Wisper): Spese personali, Pagamenti / tasse | F24, Banche,
Dichiarazione dei redditi. Le prime due hanno gli stessi campi, in quest'ordine:

1. Categoria
2. Anno di riferimento
3. Tipologia
4. Descrizione (del documento, o i dettagli)
5. Importo (della spesa, o il totale del documento)
6. Data documento, con il **file del documento** e la **scadenza periodica**
7. Data pagamento, con il **file della quietanza**

Categorie delle **spese personali**: Altri oneri deducibili · Contributi e previdenza obbligatoria · Contributi e
previdenza volontaria · Erogazioni liberali · Finanziamenti · Investimenti · Assicurazioni · Spese di trasporto · Spese
istruzione famiglia · Spese per attività · Spese per immobili · Spese sanitarie non presenti in Tessera Sanitaria ·
Spese sanitarie presenti in Tessera Sanitaria. La tipologia è un testo libero (con le proposte di quelle già usate).

Categorie dei **pagamenti e tasse**, con le loro tipologie:

- F24 pagamento bolli
- Dichiarazione dei redditi: Versamento unico giugno · Rata luglio · Rata agosto · Rata settembre · Rata ottobre ·
  Rata novembre · Rata dicembre · Versamento unico novembre · Versamento (tardivo) · Integrazione dichiarazione dei
  redditi
- Tassa Albo professionale
- TARI
- Liquidazione IVA: I trimestre · II trimestre · III trimestre · IV trimestre · Acconto IV trimestre
- IMU: IMU acconto · IMU acconto + saldo · IMU saldo

## Cosa si decide

1. **Una voce nuova nel menu, "Fiscalità"**, subito dopo Banche, con tre parti: **Spese personali**, **Pagamenti e
   tasse**, **Dichiarazione dei redditi**. Non è un permesso nuovo: la vede chi vede Banche e i soldi, scrive chi ha
   Banche 2.
2. **Banche torna a essere la banca**: Scadenziario (di cassa), Movimenti, Conti, Situazione. "Spese ed entrate" e
   "Dichiarazioni" (1.6.0) escono da Banche; chi arriva ai vecchi indirizzi (`#banche/voci`, `#banche/tributi`,
   `#banche/dichiarazioni`) viene portato in Fiscalità.
3. **Niente dati nuovi**: le registrazioni restano gli impegni (la tabella `impegni`, coi documenti, i promemoria e la
   quietanza della 1.6.0). Cambia dove si vedono e come si pagano. Ogni impegno ha una **sezione**: `spese` (Spese
   personali), `tasse` (Pagamenti e tasse) o vuota (resta di Banche: le entrate e gli impegni vecchi senza sezione).
4. **Si paga senza la banca.** In Fiscalità "pagata" vuol dire una **data di pagamento** (e, se si vuole, l'importo
   pagato quando è diverso) più la quietanza. Non si sceglie un conto, non nasce un movimento, non si chiede "come".
   Un pagamento segnato per sbaglio si toglie ("Non è pagata"). Le voci pagate con un movimento prima di questo
   accordo restano com'erano (il pagato è: movimenti abbinati + pagato fuori dalla banca).
5. **La previsione di cassa non cambia**: una voce di Fiscalità ancora da pagare, con l'importo, si vede nello
   Scadenziario di Banche e nei numeri della Casa come prima (sono soldi che usciranno); il clic porta alla sua scheda
   in Fiscalità. Pagata, esce dalla previsione.
6. **I campi sono quelli della mappa, in quell'ordine.** Una spesa già pagata si registra in una volta: nella stessa
   finestra si scrivono data del documento e data del pagamento e si allegano documento e quietanza. La descrizione
   può restare vuota: Wisper propone "categoria · tipologia · anno". L'anno di riferimento parte dall'anno della data
   del documento. "Scadenza periodica" è la ripetizione della 1.6.0 (mai, ogni mese, 3 o 6 mesi, anno, ogni N mesi o
   anni) con la sua **scadenza** (di base la data del documento). Le altre cose della 1.6.0 restano, richiuse sotto
   "Altro": promemoria, dati per pagare, a chi, collegamenti, note.
7. **Le categorie sono elenchi fissi** (sopra). Per i dati di prima e per le proposte di Wisper che non rientrano
   nella mappa c'è una categoria in più per parte: "Altre spese" e "Altri pagamenti".
8. **La dichiarazione dei redditi è una pagina per anno**, con le nove parti di Flextax nello stesso ordine. Una voce
   di Fiscalità entra da sola nella dichiarazione del suo **anno di riferimento** (non serve più "Da richiamare": il
   contrassegno a mano resta solo per le voci senza sezione). La dichiarazione dell'anno nasce da sola alla prima voce.
   - **Sintesi**: a che punto è (in raccolta, consegnata al commercialista), quante spese e quanti pagamenti coi
     totali, cosa manca (documenti, quietanze), il promemoria, "Scarica documenti e riepilogo", "Segna consegnata".
   - **Dati generali**: i dati dello studio dalle Impostazioni (nome, codice fiscale, partita IVA, indirizzo,
     qualifica), da leggere; sotto, note e documenti.
   - **Altri dati**, **Altri redditi**, **Immobili**, **Crediti imposta**: per ognuna note per il commercialista,
     documenti allegati e uno stato (da fare, fatto, non mi riguarda). Wisper non interpreta: raccoglie.
   - **Sintesi entrate**: dalle fatture di Wisper, il fatturato e l'incassato dell'anno, mese per mese (sola lettura).
   - **Spese personali**: le spese con quell'anno di riferimento, raggruppate per categoria coi totali; per ognuna
     documento e quietanza, presenti o mancanti.
   - **Sintesi F24**: i pagamenti e le tasse di quell'anno: scadenza, importo, pagato il, quietanza.
   Il nome: "Dichiarazione 2027 · redditi 2026" (l'anno di riferimento delle voci è l'anno dei redditi).
9. **I dati di prima** (migrazione 016): ogni spesa (uscita) prende una sezione. Tributi e F24, e le categorie che
   parlano di imposte, vanno in Pagamenti e tasse; le altre in Spese personali. La categoria si riconosce dalle parole
   (IVA → Liquidazione IVA, assicurazione → Assicurazioni, affitto → Spese per immobili…), altrimenti "Altri
   pagamenti" o "Altre spese". L'anno di riferimento è l'anno della scadenza (o quello della dichiarazione in cui la
   voce era stata richiamata a mano). Le entrate non si toccano: restano voci di Banche (§ Costruendo, 2). Le proposte
   di Wisper (ritenute, bollo) nascono in Pagamenti e tasse.
10. **La riorganizzazione di tutto il menu per aree** disegnata nel terzo foglio della mappa (Fatturazione, Project
    management, Fiscalità, Calendario, Archivio documentale, Previdenza, Impostazioni) non si fa adesso: qui si fa
    solo la parte Fiscalità.

## Le schermate

**Elenco (Spese personali, Pagamenti e tasse)**: "Da fare" (da pagare, o pagate con la quietanza che manca: di
qualunque anno) e "Tutte", con l'anno di riferimento (di base quello in corso, e "Tutti gli anni") e il totale; il
filtro per categoria; la ricerca. Una riga: data,
descrizione, categoria · tipologia, importo, stato dei soldi (Da pagare, Scaduto, Pagato il gg/mm), stato dei
documenti solo quando manca qualcosa (Manca il documento, Manca la quietanza). Un solo giallo: "Nuova spesa" /
"Nuovo pagamento". Le proposte di Wisper hanno la loro pillola in Pagamenti e tasse.

**Scheda**: quella della 1.6.0, senza conto e senza "come". Il giallo cambia col bisogno: Scrivi l'importo → Segna
pagata (chiede solo la data, e se aspettare la quietanza) → Allega la quietanza → niente.

**Dichiarazione dei redditi**: la scelta dell'anno e le nove parti (sul computer un elenco a sinistra e la parte a
destra; sul telefono un elenco di nove righe, ognuna con una riga di stato, e la parte a pagina intera).

Regole di sempre: niente emoji, niente frasi d'aiuto fisse, un solo giallo per schermata, tocchi di almeno 48 dp, tema
chiaro e scuro, italiano semplice. Il colore della voce "Fiscalità" nel menu è nuovo e non è quello di un'altra voce.

## Costruendo (decisioni prese dove l'accordo taceva)

1. **"Da fare" non guarda l'anno.** Una tassa dell'anno scorso ancora da pagare (l'IVA del quarto trimestre scade a
   marzo) deve vedersi: l'anno di riferimento filtra solo "Tutte".
2. **Le entrate restano in Banche**, in un segmento loro: Scadenziario · **Entrate attese** · Movimenti · Conti ·
   Situazione. Sono le voci in entrata della 1.6.0 (senza sezione): si incassano come prima, col conto e il movimento,
   e il loro documento è il "riscontro dell'incasso". Una spesa ha sempre una sezione, un'entrata mai.
3. **La categoria nel database è un codice** (`iva`, `assicurazioni`…); il nome lo danno gli elenchi di
   `server/src/fiscalita.js`. La tipologia è un elenco dove la mappa lo dà (IVA, IMU, Dichiarazione dei redditi),
   altrimenti un testo libero con le proposte di quelle già usate.
4. **La quietanza.** Una tassa pagata la aspetta da sola ("Manca la quietanza", e resta fra le cose da fare) finché non
   la si allega o non si dice "Non serve"; il promemoria è una scelta di chi paga. Una spesa personale la aspetta solo
   se lo si chiede (lo scontrino della farmacia è già tutto). "Manca il documento" si vede sulla voce e nella
   dichiarazione, ma da solo non mette la voce fra le cose da fare.
5. **Pagare in Fiscalità non tocca i conti.** Il saldo di Banche resta quello scritto più i movimenti: si aggiorna a
   mano, come sempre, oppure registrando il movimento in Banche e abbinandolo alla voce (resta possibile: allora la
   voce risulta pagata dal movimento, e il pagamento si cambia da lì).
6. **Le app di prima (1.6.0)** continuano a funzionare finché non si aggiornano: una spesa salvata senza sezione la
   prende dalle sue parole; il conto e il "come" mandati col pagamento si ignorano; "Da richiamare per la
   dichiarazione" su una spesa le dà quell'anno di riferimento.
7. **La dichiarazione che si apre per prima** è quella dell'anno scorso finché ha qualcosa e non è consegnata (è quella
   che si sta preparando), altrimenti quella di quest'anno.
8. **La migrazione non tocca le serie**: i periodi che nasceranno prendono sezione e categoria dalle parole della
   serie, finché qualcuno non la cambia.
9. **Il pacchetto per il commercialista** (ZIP): `Riepilogo.csv` e una cartella per parte (le spese per categoria, ogni
   voce coi suoi file e il ruolo davanti al nome; i documenti delle parti libere).
10. **I dati di esempio**: l'affitto di settembre e l'F24 di ottobre restano pagati con un movimento abbinato, come si
    faceva prima (i numeri di Banche e della Casa non cambiano).

Azioni nuove del server: `togliPagamento {idImpegno}`, `dichiarazioneAnno {anno? | id?}`, `salvaParteDichiarazione
{anno, parte, note?, stato?}`, `allegaDichiarazione {anno, parte, idFile}`, `togliAllegatoDichiarazione {id}`;
`pacchettoDichiarazione`, `consegnaDichiarazione` e `promemoriaData` accettano `anno`. `scadenzeSoldi` accetta
`sezione` (spese, tasse, banche), `anno`, `tipologia` e manda `anni`, `totali`, `fiscale` (gli elenchi). Una voce ha in
più `sezione`, `sezioneNome`, `annoRiferimento`, `tipologia`, `dataDocumento`, `dataPagamento`, `pagatoFuori`,
`pagatoConMovimento`, `quietanzaNonServe`; `salvaImpegno` accetta `sezione`, `categoria` (codice o nome),
`tipologia`, `annoRiferimento`, `dataDocumento`, `dataPagamento` (vuota = non pagata), `importoPagato`, `quietanza`.

## Per chi costruisce

- **Server** (schema 16, 0.17.0): colonne nuove su `impegni` (`sezione`, `anno_riferimento`, `tipologia`,
  `data_documento`, `pagato_fuori`, `pagato_fuori_il`); le note, lo stato e i documenti delle parti della
  dichiarazione (senza rifare la tabella `file`: se serve un tipo di file si riusa `impegno`). Le categorie e le
  tipologie stanno in un file solo (`server/src/fiscalita.js`), coi casi condivisi in
  `server/prove/casi-fiscalita.json` (riconoscimento delle categorie di prima, descrizione proposta, anno, in quale
  dichiarazione entra una voce). `scadenzeSoldi` filtra per `sezione` e `anno` e manda categorie, tipologie e anni;
  `salvaImpegno` accetta i campi nuovi e la data di pagamento; `segnaPagamento` su una voce di Fiscalità segna il
  pagato fuori dalla banca (le app 1.6.0 che mandano conto e modalità funzionano lo stesso: si ignorano);
  un'azione per togliere il pagamento; `dichiarazione` manda le nove parti. Le azioni e i campi della 1.6.0 restano.
- **Computer**: `pc/ui/fiscalita.js` (dal codice di `scadenziario.js`), regole in `pc/ui/regole-fiscalita.js`, giro
  cliccato `pc/prove/prova-flussi-fiscalita.js`, ricette in `schermate.js`, dati di esempio, un passo della visita.
- **Telefono**: sezione Fiscalità (dal codice di `SpeseEntrate.kt`, `Voce*.kt`, `Dichiarazioni.kt`), regole in
  `rapportino/Fiscalita.kt` con le stesse prove dei casi condivisi.
- Prototipo: `docs/prototipo/Fiscalita.html`.

## Costruendo le app (01/12/2026)

Decisioni prese sul computer e sul telefono dove l'accordo taceva.

1. **Nel menu** Fiscalità viene subito dopo Banche (ocra, `#FBEFD5` / `#8A5A00`). Non è un permesso: la vede chi vede
   Banche e i soldi, scrive chi ha Banche 2; con la funzione Banche spenta è spenta anche lei.
2. **Banche** tiene Scadenziario, **Entrate attese**, Movimenti, Conti (sul computer anche Situazione). Il modulo di
   un'entrata non ha più la scelta Spesa / Entrata; le categorie proposte sono quelle delle entrate (compenso,
   affitto, canone, rimborso, contributo e quelle già usate). Le pagine "Spese ed entrate" e "Dichiarazioni" di Banche
   non ci sono più; i loro indirizzi (`#banche/voci`, `#banche/tributi`, `#banche/dichiarazioni` sul computer,
   `banche-voce/<id>` e `banche-dichiarazione/<id>` sul telefono) portano alle pagine nuove.
3. **Da dove si arriva**: una riga dello scadenziario di cassa, del Calendario, della Casa o una notifica apre la
   scheda in Fiscalità se la voce ha una sezione, in Banche se è un'entrata.
4. **Modulo**: la categoria è obbligatoria; una voce nuova parte dalla data di oggi come data del documento, l'anno di
   riferimento e la scadenza la seguono finché non si toccano; la descrizione uguale a quella proposta resta vuota
   (segue categoria, tipologia e anno); "Importo pagato" compare solo con una data di pagamento; i promemoria già
   messi (15 giorni prima e il giorno) valgono solo per un pagamento nuovo non ancora pagato.
5. **Scheda**: Allega non chiede il ruolo (dal Documento è il documento iniziale, dalla Quietanza è la quietanza);
   "Non è pagata" agisce subito e lo dice con un avviso; "Aspetto la quietanza" resta in vista anche dopo "Non serve";
   una voce pagata con un movimento dice "Pagata con un movimento in Banche" e ha il pulsante che porta ai movimenti,
   perché si cambia solo da lì.
6. **Elenco**: sul computer i riquadri dei totali (totale, pagato, da pagare) ci sono in "Tutte"; sul telefono in
   testa all'elenco c'è il totale di quello che si vede. La ricerca c'è su tutti e due.
7. **Dichiarazione**: il giallo è "Scarica documenti e riepilogo"; "Segna consegnata" chiede conferma se manca
   qualcosa; il promemoria è un giorno solo (sul telefono di base il 15 maggio dell'anno dopo); in Altri redditi ci
   sono le entrate richiamate a mano da Banche, con le loro note. Nelle parti, di una voce non pagata si dice solo il
   documento; la quietanza compare quando è pagata.
8. **Dati generali**: l'indirizzo dello studio scritto tutto insieme si taglia al CAP quando CAP e comune sono già
   nei loro campi (come nella fattura), così il luogo non esce due volte.
9. **Dati di esempio** (visita guidata e computer senza server): letture complete, scritture leggere in memoria;
   file e pacchetto ZIP non ci sono.
10. **Trovato costruendo** (c'era dalla fase 4, corretto): sul computer le finestre di Banche con un importo già
    scritto (Segna incassato, Segna pagata, movimento, abbinamento, soglia del conto) lo scrivevano coi punti delle
    migliaia e lo rileggevano diviso per mille quando era tondo (1.840 → 1,84). Ora usano `numeroCampo`.

Prove: server 743 (`prove/fiscalita.test.js`, `scadenziario.test.js`, `banche.test.js`), computer
`pc/prove/fiscalita.test.js` e il giro `prova-flussi-fiscalita.js` (10 passi), telefono `FiscalitaTest` sui casi
condivisi e `ServerDiProvaScadenzeTest` contro il server di prova.
