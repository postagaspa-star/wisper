# Invoice: le righe del lavoro, il menu delle fatture, gli acquisti dalla PEC

Accordo del 02/12/2026. Uscirà come **1.8.0** (telefono codice 28, computer 1.8.0) col server **0.18.0** (schema 17).
Vale sopra a `servizi.md` e `rapportino-lavori.md` dove si contraddicono.

## La richiesta

Andrea, con sei foto del programma con cui Manuel fa le fatture (FlexInvoice): "Aspetta per il discorso delle banche,
abbiamo tante nuove modifiche da fare. Prima di tutto nei rapportini, dopo la scelta del cliente, delle commesse e dei
progetti ci deve andare la descrizione del progetto, ed in seguito ci deve andare questa roba qui (foto 1) basata sui
Servizi e Prodotto già esistenti. Poi va creata una nuova voce nel menù a lato, chiamata Invoice, che una volta cliccata
deve portare alla pagina attuale delle Fatture ma, nella barra a lato, una volta cliccata la voce Invoice sotto di essa
deve apparire un sottomenù con tutte queste opzioni (foto 2) tranne la Gestione autofatture [...] Per ognuna di queste
voci (tranne per "Clienti e Fornitori" e "Prodotti e Servizi") [...] la pagina deve essere strutturata così (foto 3 e 4):
prima ci deve essere un riassunto dei dati più importanti, e subito sotto un elenco [...]; noterai che è presente una
colonna chiamata Sdi: quella dovrà aprire un pop-up come nella foto 5, e dal bottone per le più informazioni ci sarà un
nuovo pop-up per cui dovrai ispirarti dalla foto 6. [...] per far funzionare la nuova sezione Acquisti serve essere
collegati a qualcosa, ed è per questo che volevo che tu ti collegassi allo SDI".

Le foto (fuori dal repository: hanno nomi di clienti, importi, codici e prezzi veri):

1. **Righe dettaglio** di un documento: Codice, Prodotto o servizio, Q.tà, Um, Unitario €, Sconto %, Tot. IE €, Aliquota
   %, Tot. IC €, Attività (il codice ATECO); per ogni riga una lente (cerca l'articolo) e una matita (apre la riga);
   sotto Nuova riga, Inserisci articolo, Calcola.
2. Il **menu** di FlexInvoice: Gestione vendite, acquisti, preventivi, parcelle pro-forma, autofatture, clienti e
   fornitori, prodotti e servizi, impostazioni.
3. e 4. La pagina delle **vendite**: in cima Totale, Imponibile, IVA, Incassato (con la barra della percentuale), Da
   incassare, Scadute; sotto l'elenco con ricerca veloce, anno, "Tutte", Filtri e le colonne Tipo, Numero, Data, Cliente
   (con l'etichetta PA o AZ), ATECO, Imponibile, IVA, Totale, Incassata, Scadenza, Email, SdI.
5. La finestra **Dettagli notifiche SdI** di una fattura: gli eventi con data e ora (l'invio, la notifica arrivata),
   coi pulsanti "Informazioni su codici SdI" e "Ok".
6. La **legenda dei codici** SdI, divisa fra privati (B2B e B2C) e pubblica amministrazione.

## Le risposte di Andrea (02/12/2026)

1. Nelle righe del lavoro va **"Tutto ciò che ha un prezzo"**: le ore, i km e le indennità diventano righe di servizi.
2. La descrizione dopo il progetto **"È il Lavoro svolto"**: il campo che c'è già sale subito dopo il progetto.
3. Preventivi, Clienti e fornitori, Servizi e prodotti **"Entrano sotto Invoice"**: non restano anche fuori.
4. Gli acquisti: **"Per ora dalla PEC, da sola, poi valuteremo anche il canale SDI diretto"**.

Perché non lo SDI diretto adesso (detto ad Andrea prima della domanda): il canale SDICoop è gratuito ma vuole
l'accreditamento sul sito dell'Agenzia con le credenziali di Manuel, un servizio raggiungibile da internet coi
certificati dello SDI e le prove di interoperabilità; gli intermediari con un'interfaccia pronta sono a pagamento. La
PEC invece la legge Wisper da sola, senza costi e senza aprire niente da fuori.

## Cosa si decide

1. **Il lavoro del rapportino ha le sue righe**, come le righe di un documento: Codice, Prodotto o servizio, Q.tà, Um,
   Unitario, Sconto %, Tot. IE, Aliquota %, Tot. IC, Attività. Le ore, i km e le indennità sono righe (§1). I campi
   Ore lavoro, Extra, Viaggio, Km e Tariffa spariscono dall'editor; i numeri di prima restano nel lavoro, calcolati
   dalle righe, così Dashboard, commesse, costi, approvazioni, PDF e app vecchie continuano a leggerli.
2. **L'ordine dell'editor**: Per chi (cliente, commessa, progetto) → **Lavoro svolto** → **Righe** → Altro (luogo,
   spese, note, ticket, strumenti). "+ Indennità" non c'è più: un'indennità è una riga ("Inserisci articolo").
3. **Invoice prende il posto di Fatturazione nel menu.** Un tocco su Invoice apre la pagina delle fatture di oggi (Da
   fatturare, Fatture, Ricevute, Scadenze di pagamento, Riepilogo) e apre sotto il sottomenu: **Vendite, Acquisti,
   Preventivi, Parcelle pro-forma, Clienti e fornitori, Prodotti e servizi, Impostazioni**. Preventivi, Clienti e
   fornitori, Servizi e prodotti escono dal menu principale. "Servizi e prodotti" si chiama **Prodotti e servizi**,
   come nella richiesta.
4. **Vendite, Acquisti, Preventivi e Parcelle pro-forma** hanno la stessa forma: in cima il riepilogo dell'anno, sotto
   l'elenco con ricerca, anno, stato e filtri (§3). I numeri li fa il server (azione `invoice`), le app li mostrano.
5. **SdI**: Wisper tiene ogni notifica dello SDI che riceve (dalla PEC o importata come XML) in una tabella sua; la
   colonna SdI mostra il codice dell'ultima e apre la finestra con gli eventi; da lì la legenda (§4). Le fatture di
   vendita le trasmette FlexTax, quindi le loro notifiche arrivano a FlexTax: in Wisper ci sono solo quelle importate.
   Quando non ce n'è nessuna la finestra lo dice.
6. **Acquisti dalla PEC**: il server legge da solo la casella PEC dello studio ogni 5 minuti, prende le fatture che lo
   SDI ci manda e le mette fra gli Acquisti, con la loro notifica di ricezione (§5). La password della PEC la scrive
   Manuel (o Andrea) nell'app; il server la tiene in un file suo sul NAS, mai nel database, nel foglio, nel registro o
   nelle copie.
7. **Impostazioni** (sotto Invoice): Acquisti dalla PEC, Attività (codici ATECO dello studio), e i collegamenti alle
   regole fiscali e ai dati dello studio che ci sono già (§6).
8. **Niente cambia** nei conti delle fatture (`contiFattura`), nei modelli dei PDF (RAP-01/02/03 restano come sono,
   §1.7), nelle regole di Elettrodinamica (§1.4), nelle Banche (la domanda sul pagamento di Fiscalità aspetta).

## §1. Le righe del lavoro

### 1.1 Una riga

```
{ id, idServizio, codice, nome, quantita, unita, prezzo, sconto, aliquota, attivita, genere, importo, conIva }
```

- `id`: stringa, stabile dentro il lavoro (`r1`, `r2`…; le dà chi crea la riga, il server ne dà una se manca).
- `idServizio`: l'id in Prodotti e servizi (`listino`), o null per una riga scritta a mano (Nuova riga).
- `codice`, `nome`: dal servizio, cambiabili nella riga (il nome è "Prodotto o servizio").
- `quantita` (≥ 0), `unita` (Nr, Ore, Pz, Km, Giorni, A corpo: quelle di Prodotti e servizi).
- `prezzo` (Unitario, IVA esclusa, ≥ 0), `sconto` (%, da 0 a 100), `aliquota` (IVA %, da 0 a 100, dal servizio, 22
  se manca), `attivita` (il codice ATECO, di base la prima attività delle Impostazioni, vuoto se non ce ne sono).
- `genere` lo decide il server (§1.2). `importo` = **Tot. IE** = `centesimi(quantita × prezzo × (1 − sconto/100))`;
  `conIva` = **Tot. IC** = `centesimi(importo × (1 + aliquota/100))`. Li calcola il server; le app li rifanno uguali
  mentre si scrive (casi condivisi `server/prove/casi-righe.json`).

Nell'editor (foto 1), sul computer una tabella con le colonne nell'ordine della foto; a sinistra di ogni riga il
cestino e la maniglia per spostarla; accanto al nome la lente (sceglie il servizio della riga) e la matita (apre la
riga intera in una finestra). Sotto: **Nuova riga** (vuota); nella 1.8.0 c'era anche **Inserisci articolo**, tolto il
03/12/2026 (§9: il servizio si sceglie dalla riga). Sul telefono ogni riga è una scheda (codice e nome, "2 Ore × 45,00
€", Tot. IE a destra) che si apre in un foglio con tutti i campi. Sotto le righe, il totale del lavoro: Tot. IE e Tot.
IC. La sezione si chiama **Righe dettaglio** e ha sempre almeno tre righe (§9).

Righe con quantità vuota o zero non si salvano (si tolgono). Una riga col prezzo zero sì (la tariffa zero vale dalla
1.5.1). Una riga che si salva vuole il nome (o il codice).

### 1.2 Il genere di una riga

Serve a ritrovare ore e km. In ordine:

1. unità **Ore**: `extra` se il nome contiene "extra" o "straordinar", `viaggio` se contiene "viaggio", altrimenti `ore`;
2. unità **Km**, oppure unità **Nr** con un nome da km (la regola `NOME_KM` della 1.4.4: "km", "chilometr"…): `km`;
3. tutto il resto: `altro`.

### 1.3 Il lavoro dalle sue righe

Il server riscrive le colonne di sempre dalle righe, così chi le legge non cambia:

- `ore_lavoro`, `ore_extra`, `ore_viaggio`, `km` = somma delle quantità delle righe di quel genere; `ore_totali` la
  somma delle tre ore;
- `compenso_ore` = somma dei Tot. IE delle righe ore, extra e viaggio; `rimborso_km` = quella delle righe km;
  `importo_indennita` = quella delle righe `altro`; `totale` = somma di tutti i Tot. IE + spese;
- `tariffa` = il prezzo della prima riga `ore` (se non ce n'è: della prima extra o viaggio; se no quella di prima);
- `indennita` (la colonna della 1.4.0) = le righe `altro` nella forma di prima, per le app vecchie.

"Mancano le ore" (1.5.1) guarda le ore così calcolate: un lavoro senza una riga di ore con quantità chiede conferma
come prima. La tariffa scritta si ricorda (`ultimaTariffa`) come prima, dal prezzo della prima riga di ore.

### 1.4 Elettrodinamica e chi non vede i prezzi

- **Cliente a tariffa fissa** (Elettrodinamica): le righe `ore` ed `extra` hanno il prezzo fisso (extra con la
  maggiorazione), le righe `viaggio` hanno prezzo zero se il viaggio non si paga, le righe `km` prezzo zero se i km
  non si rimborsano. Il server lo impone; nelle app quei prezzi non si cambiano. Come oggi le regole restano congelate
  nel lavoro (`euro_km`, `paga_viaggio`… non si riscrivono per un lavoro già scritto sullo stesso cliente e commessa).
- **Chi non vede i prezzi** (un collaboratore): vede e scrive codice, nome, quantità e unità; prezzo, sconto, Tot. IE e
  Tot. IC non li vede e non li decide. Il server tiene quelli che la riga aveva (stesso `id`); per una riga nuova mette
  la tariffa proposta (le ore), l'euro al km (i km) o il prezzo del servizio.

### 1.5 Le righe proposte

Quando si sceglie il cliente di un lavoro nuovo (senza righe scritte), l'app mette da sola le righe che quel cliente
usa, con la quantità vuota: `righeSolite` del cliente (nelle anagrafiche, quindi anche senza rete sul telefono). Il
server le prende dall'ultimo lavoro di quel cliente che ha righe; se non c'è, una riga di ore (il servizio che
`scegliServizio` della 1.4.3 sceglierebbe per quel cliente, al prezzo dell'ultima tariffa) e, se i km si rimborsano,
una riga di km all'euro al km. Una riga di ore o km senza servizio prende quello di `scegliServizio`, così i lavori
nuovi hanno il codice. Poi l'app ritocca come oggi: il prezzo delle ore con la tariffa proposta (fissa per
Elettrodinamica), la quantità dei km con la proposta della 1.3.3 (luogo del lavoro, mai se un lavoro prima nello
stesso rapportino ha già i km). Le pillole Ultima volta / Dallo studio / Senza auto stanno sulla riga dei km.

### 1.6 Le app di prima (1.7.0) e i lavori di prima

- **Un lavoro senza `righe` nella richiesta** (app vecchia): il server le rifà dai campi di prima (ore lavoro, extra,
  viaggio, tariffa, km, indennità), con le regole di `calcola` di oggi. Se il lavoro aveva già delle righe e quei campi
  non sono cambiati, le righe restano com'erano; se sono cambiati, le righe si rifanno e ognuna tiene il servizio della
  riga di prima dello stesso genere.
- **Migrazione 017**: ogni lavoro di prima riceve le sue righe dalle colonne: "Ore di lavoro" (Ore, alla tariffa),
  "Ore di viaggio" (al prezzo della tariffa se il viaggio si pagava, se no zero), "Ore extra" (tariffa con la
  maggiorazione), "Rimborso chilometrico" (Km, all'euro al km se rimborsati, se no zero), le indennità come righe
  `altro`. Senza servizio né codice. Gli importi già scritti (`compenso_ore`, `totale`…) la migrazione non li tocca:
  si ricalcolano dalle righe solo quando il lavoro si salva di nuovo. I lavori fatturati non si salvano più, quindi
  restano al centesimo.
- **Decisione presa costruendo (02/12)**: alcuni lavori scritti da versioni vecchie hanno un compenso che la regola di
  oggi non rifà (per esempio 285 € con 8 ore e 1 extra a 30 €/h). Le righe allora si adattano all'importo scritto: le
  ore extra (o quelle di lavoro) prendono il prezzo che torna, e così i km; se nemmeno così torna, l'importo diventa una
  riga "Compenso" a corpo. Così un lavoro di prima dice lo stesso numero prima e dopo.
- **Decisione presa costruendo (02/12)**: un lavoro le cui righe sono proprio quelle fatte dalle sue colonne (tutti i
  lavori di prima, e quelli scritti dalle app 1.7.0 senza cambiarne il servizio) va in fattura con la regola della
  1.4.4, come prima: una bozza rifatta dopo la 1.8.0 dice le stesse righe. Le righe scritte davvero (un servizio scelto,
  una riga aggiunta) seguono §1.8.

### 1.7 I PDF dei rapportini

I modelli RAP-01, RAP-02, RAP-03 restano come sono (colonne Lavoro, Extra, Viaggio, Km, Spese, Importo, prese dalle
colonne calcolate). Le righe `altro` vanno sotto il Lavoro svolto come oggi le indennità ("codice · nome · quantità
unità"), e nel conto con gli importi si chiamano "Altre righe" invece di "Indennità" solo se ce n'è una che non è
un'indennità.

### 1.8 La fattura dai lavori

`righeRapportini` (in `server/src/conti.js`) fa le righe della bozza dalle righe dei lavori: per ogni mese una riga
per servizio (stesso codice o nome, unità, prezzo, sconto, aliquota), "nome | mese", quantità sommata, codice, sconto e
aliquota della riga. Le righe di ore e km **senza codice** (i lavori di prima) seguono la regola della 1.4.4 di oggi
(servizio scelto da `scegliServizio`, prezzo di listino con lo sconto tondo, altrimenti la tariffa). Spese e
anticipazioni come oggi; righe a importo zero mai.

## §2. Invoice nel menu

- **Computer** (`pc/ui/regole.js`, `VOCI_MENU`): la voce `fatturazione` si chiama **Invoice** (il modulo e i
  permessi restano `fatturazione`, l'indirizzo `#fatturazione` resta). Sotto, quando la pagina aperta è Invoice o una
  delle sue voci, il sottomenu rientrato: Vendite (`#invoice/vendite`), Acquisti (`#invoice/acquisti`), Preventivi
  (`#invoice/preventivi`), Parcelle pro-forma (`#invoice/proforma`), Clienti e fornitori (`#clienti`), Prodotti e
  servizi (`#servizi`), Impostazioni (`#invoice/impostazioni`). Le voci `preventivi`, `clienti`, `servizi` escono dal
  menu principale. Il colore di Invoice è quello di Fatturazione; le voci del sottomenu non hanno colore proprio.
- **Telefono** (`ui/Navigazione.kt`): uguale nel menu laterale; un tocco su Invoice apre la pagina delle fatture e
  apre il gruppo; il gruppo resta aperto mentre si sta in una delle sue pagine. Dalla 1.8.3 Invoice apre solo il
  gruppo, su tutti e due (§10).
- **Chi vede cosa**: ogni voce del sottomenu segue il suo permesso di oggi (Vendite, Acquisti, Parcelle pro-forma e
  Impostazioni: fatturazione; Preventivi: preventivi; Clienti e fornitori: clienti; Prodotti e servizi: come oggi
  `VEDE_CON`). Invoice compare se se ne vede almeno una; senza fatturazione un tocco su Invoice apre la prima che si
  vede. L'esterno non vede Invoice (come oggi non vede Fatturazione).
- I vecchi indirizzi (`#preventivi`, `#clienti`, `#servizi`, `#fatturazione/...`) funzionano ancora: la Casa, la
  ricerca e le altre pagine ci portano come prima.

## §3. Le pagine con riepilogo ed elenco

Vendite, Acquisti, Preventivi e Parcelle pro-forma: in cima il titolo e l'azione principale (gialla), poi il
**riepilogo** dell'anno scelto, poi l'**elenco**: ricerca veloce, anno, stato ("Tutte" e gli altri), Filtri (cliente o
fornitore, mese). Un tocco su una riga apre la cosa (la fattura, la ricevuta, il preventivo, la bozza) dove si apre
oggi. Sul telefono il riepilogo è una scheda con i sei numeri su due colonne e la barra; l'elenco sono schede (numero
e data, soggetto con l'etichetta, totale, stato, il codice SdI tondo a destra).

| Pagina | Cosa elenca | Riepilogo (6 numeri) | Stati | Azione gialla |
|---|---|---|---|---|
| Vendite | fatture e note emesse (anche annullate, in grigio) | Totale, Imponibile, IVA, Incassato (barra %), Da incassare, Scadute | Tutte, Da incassare, Incassate, Scadute | Importa XML |
| Acquisti | fatture ricevute (anche annullate) | Totale, Imponibile, IVA, Pagato (barra %), Da pagare, Scadute | Tutte, Da pagare, Pagate, Scadute | Importa XML |
| Preventivi | l'ultima revisione di ogni preventivo (non i sostituiti) | Totale, Imponibile, IVA, Accettati (barra %), In attesa, Scaduti | Tutti, Bozze, In attesa, Accettati, Rifiutati | Nuovo preventivo |
| Parcelle pro-forma | bozze e pronte delle fatture | Totale, Imponibile, IVA, Incassato (barra %), Da incassare, Scadute | Tutte, Da mandare, Mandate, Pagate | Da fatturare (apre Invoice) |

- Il riepilogo come nella foto 4: sopra tre tessere (Totale, Imponibile, IVA), sotto tre tessere ognuna con la sua
  barra e "N% del totale" (Incassato, Da incassare, Scadute). Il "totale" delle percentuali è fatto + da fare.
- **Imponibile** = la base dell'IVA (compenso + contributo; per gli acquisti l'imponibile dell'XML); **IVA**;
  **Totale** = totale del documento. **Incassato**/**Pagato** e **Da incassare**/**Da pagare** come oggi
  (`pagamentoDi`, `statoRicevuta`). **Scadute** = da incassare (da pagare) delle sole scadute, col numero. Nei preventivi Accettati = totale degli accettati, la barra sui mandati (accettati ÷
  accettati + in attesa + rifiutati), In attesa = totale dei mandati senza risposta, Scaduti = in attesa con la
  validità passata. Le note di credito contano in meno.
- **Colonne del computer**. Vendite: Tipo, Numero, Data, Cliente (con l'etichetta), ATECO, Imponibile, IVA, Totale,
  Incassata, Scadenza, Email, SdI. Acquisti: Tipo, Numero, Data, Fornitore, Imponibile, IVA, Totale, Pagata, Scadenza,
  Arrivata (PEC, XML o a mano), SdI. Preventivi: Numero, Data, Cliente, Oggetto, Imponibile, IVA, Totale, Stato,
  Validità, Email. Pro-forma: Numero (W-16), Data, Cliente, Imponibile, IVA, Totale, Stato, Scadenza, Email. Preventivi
  e pro-forma non passano dallo SDI: niente colonna SdI.
- **Tipo**: TD01 Fattura, TD04 Nota di credito, TD06 Parcella, TD24 Fattura differita, gli altri col codice.
- **Scadenza**: la prima scadenza ancora aperta (rossa se passata); **Numero** e soggetto in grassetto; 33 documenti
  sopra l'elenco ("N documenti"); niente pagine: l'elenco dell'anno intero.
- **Etichetta del soggetto**: **PA** se il codice SDI ha 6 caratteri (un ufficio della pubblica amministrazione),
  **AZ** se ha la partita IVA, **PF** (privato) se no.
- **ATECO**: l'attività delle righe della fattura (la prima), o la prima delle Impostazioni.
- **Email**: "Inviata" con la data se dall'app è partita un'email con quel documento (le comunicazioni mandate, o la
  data di invio della parcella pro-forma / del preventivo), se no vuoto.
- **Incassata**: Incassata, In parte, Da incassare, Scaduta (rosso), Stornata (nota collegata).

## §4. SdI: notifiche, finestra e legenda

### 4.1 Le notifiche

Tabella nuova `notifiche_sdi`: una riga per ogni messaggio dello SDI (chiave unica = impronta del file: lo stesso file
due volte non fa due righe), col codice, il verso (vendita o acquisto), la fattura o la ricevuta, il nome del file
della fattura, l'identificativo SdI, data e ora, il testo (descrizione ed errori), il file originale, da dove è
arrivato (PEC o XML importato).

Codici: **RC** ricevuta di consegna, **MC** mancata consegna, **NS** notifica di scarto, **NE** esito del committente
(EC01 accettata, EC02 rifiutata), **DT** decorrenza termini, **AT** attestazione di trasmissione con impossibilità di
recapito, **SE** scarto dell'esito, e per gli acquisti **RIC** fattura ricevuta (dai metadati del file che lo SDI manda
insieme alla fattura).

L'importazione dell'XML (Importa XML, e la PEC) legge ora anche NotificaEsito, NotificaDecorrenzaTermini,
AttestazioneTrasmissioneFattura, ScartoEsitoCommittente e i metadati: prima li scartava ("non serve"). RC, MC e NS
fanno quello che facevano (lo scarto riporta la fattura pronta); gli altri si tengono e basta.

### 4.2 La finestra "Notifiche SdI"

Titolo "Notifiche SdI · Fattura 45/2026". Gli eventi dal più vecchio, ognuno con data e ora, il codice tondo colorato
e una frase: per le vendite il primo è "Emessa nel programma (XML importato in Wisper)" con la data di emissione, poi le
notifiche ("Consegnata al cliente", "Scartata: <motivo>"…); per gli acquisti "Ricevuta dallo SDI" con
l'identificativo, e da dove è arrivata in Wisper. Senza notifiche: "Nessuna notifica in Wisper". Sotto: "Codici SdI"
(apre la legenda) e "Chiudi" (giallo).

### 4.3 La legenda

Due gruppi, come nella foto 6 (testi nostri):

- **Privati (B2B e B2C)**: RC Consegnata (la fattura è arrivata al cliente) · MC Mancata consegna (non recapitata, ma
  emessa: il cliente la trova nella sua area riservata) · NS Scartata (lo SDI l'ha rifiutata: va corretta e mandata di
  nuovo).
- **Pubblica amministrazione**: RC Consegnata · NS Scartata · NE EC01 Accettata dall'ufficio · NE EC02 Rifiutata
  dall'ufficio · SE Esito scartato · DT Decorrenza termini (15 giorni senza risposta dell'ufficio) · AT Trasmessa ma non
  recapitabile.
- **Acquisti**: RIC Ricevuta dallo SDI.

Colori (come la foto 6): per i privati RC verde, MC verde, NS rosso; per la pubblica amministrazione RC giallo (la
consegna c'è, si aspetta l'esito dell'ufficio), NS rosso, NE EC01 verde, NE EC02 rosso, SE rosso, DT giallo, AT verde;
RIC verde. Il codice si legge anche senza colore. Il colore lo manda il server (`colore`: verde, giallo, rosso).

## §5. Gli acquisti dalla PEC

- **Come**: il server apre la casella PEC con IMAP su TLS (porta 993), guarda i messaggi nuovi dal più vecchio, li
  legge **senza segnarli come letti** (`BODY.PEEK`), tira fuori gli allegati (la busta della PEC ha dentro il messaggio
  dello SDI, con la fattura `.xml` o `.xml.p7m` e i metadati `_MT_`), li passa al lettore FatturaPA che c'è già. Ogni
  fattura per lo studio diventa una ricevuta (come "Importa XML" con le scelte di base: fornitore trovato o creato,
  categoria Altro, nessuna commessa); i doppioni non passano (la chiave della ricevuta). Le notifiche vanno in
  `notifiche_sdi`. Il resto della posta non si tocca.
- **Ogni 5 minuti**, 20 messaggi al massimo per giro, messaggi fino a 15 MB; ricorda dove è arrivato (UIDVALIDITY e
  ultimo UID); la prima volta guarda dal 1° gennaio dell'anno prima. Lascia una riga negli Accessi quando arriva
  qualcosa o quando c'è un errore (decisione presa costruendo: una riga ogni 5 minuti sarebbero 288 righe al giorno
  che non dicono niente). La casella si apre con `EXAMINE` (sola lettura). Si prendono solo i messaggi che dentro la
  busta vengono da `@pec.fatturapa.it`: una mail qualunque con un XML allegato non diventa una fattura.
  Un errore (password sbagliata, server irraggiungibile) ferma il giro per 1 ora e si vede nelle Impostazioni e nella
  Dashboard del titolare.
- **Dove stanno i dati**: indirizzo PEC, server e porta nelle impostazioni; la **password** solo nel file `pec-accesso`
  della cartella dei dati sul NAS (permessi 600), mai nel database, nel foglio, nel registro, nelle copie, nelle
  risposte, nei log. Si cambia scrivendola di nuovo; si toglie con "Scollega".
- **Server noti**: Aruba (`imaps.pec.aruba.it:993`), Legalmail (`mbox.cert.legalmail.it:993`), Altro (server e porta a
  mano).
- **Cosa deve fare Manuel** (detto ad Andrea, non scritto sotto i campi): registrare la PEC come indirizzo per ricevere
  le fatture in Fatture e Corrispettivi dell'Agenzia delle Entrate (o dare la PEC ai fornitori); da quel momento le
  fatture d'acquisto arrivano alla PEC e non più a FlexTax.
- **Prove**: un server IMAP finto in chiaro su 127.0.0.1 (solo col server di prova, `--prova`), con messaggi PEC finti
  fatti dalle prove (fatture e notifiche inventate).

## §6. Impostazioni (sotto Invoice)

Una pagina con tre schede:

1. **Acquisti dalla PEC**: interruttore, Indirizzo PEC, Server (Aruba, Legalmail, Altro; con Altro: server e porta),
   Password (vuota: "già salvata"), Prova il collegamento, Salva (giallo), Controlla adesso, Scollega; lo stato
   ("Ultimo controllo oggi 10:42 · 2 fatture nuove", o l'errore).
2. **Attività (ATECO)**: l'elenco dei codici dello studio (codice e descrizione, la prima è quella di base delle
   righe); impostazione `ATTIVITA_ATECO` (JSON `[{codice, descrizione}]`).
3. **Regole e dati**: collegamenti alle Regole fiscali, ai Dati dello studio e ai Conti, che restano dove sono.

## §7. API

- `salvaRapportino` (forma nuova): ogni lavoro può avere `righe: [{id?, idServizio?, codice?, nome, quantita, unita,
  prezzo?, sconto?, aliquota?, attivita?}]`. Con `righe` le ore, la tariffa, i km e le indennità mandati si
  ignorano. Risposta: ogni lavoro ha `righe` intere (§1.1) e i campi di sempre calcolati.
- `anagrafiche` / clienti: ogni cliente ha `righeSolite: [riga senza quantità]` (§1.5).
- `invoice {parte: vendite|acquisti|preventivi|proforma, anno?, stato?, testo?, idSoggetto?, mese?}` →
  `{parte, anno, anni: [aaaa…], riepilogo: {n, totale, imponibile, iva, fatto, percentuale, daFare, scadute,
  nScadute}, righe: [{id, tipo, tipoNome, numero, data, idSoggetto, soggetto, etichetta, ateco, oggetto, imponibile,
  iva, totale, stato, statoTesto, scadenza, email: {il} | null, arrivata, sdi: {codice, colore, eventi: [{codice,
  colore, quando, testo}]} | null}]}`. Vendite, Acquisti, Pro-forma con fatturazione ≥ 1 e i costi; Preventivi con
  preventivi ≥ 1 e i costi (il riepilogo è fatto di soldi): senza i costi le app aprono la pagina Preventivi di sempre.
- `pec` → `{pec: {acceso, indirizzo, server, porta, fornitore ('Aruba' | 'Legalmail' | 'Altro' | ''), passwordSalvata,
  ultimoGiro, esito ('ok' | 'errore' | ''), errore, nuove, nuoveTotale, fermoFinoA, serverNoti: [{nome, server,
  porta}]}}` (fatturazione ≥ 1); `salvaPec {acceso?, fornitore?, indirizzo?, server?, porta?, password?}` → `{pec}`
  (con `fornitore` Aruba o Legalmail server e porta si mettono da soli); `provaPec {fornitore?, indirizzo?, server?,
  porta?, password?}` → `{ok, testo}` ("Collegata: 3 messaggi nella posta in arrivo"); `controllaPec` → `{ok, nuove,
  notifiche, testo, pec}`; `scollegaPec` → `{pec}`. Scrivere: fatturazione ≥ 2. Con `--prova` il server 127.0.0.1 va
  in chiaro (la PEC finta: `node server/strumenti/finta-pec.js --porta 8993`, password `prova`).
- `invoice`: il filtro `stato` accetta lo stato di una riga (`scaduta`, `pagata`…) o un gruppo (`da_incassare`,
  `incassate`, `scadute`, `da_pagare`, `pagate`, `accettati`, `rifiutati`, `in_attesa`, `bozze`, `mandate`,
  `da_mandare`).
- `leggiXml` / `confermaXml`: i documenti di tipo `notifica` (`codice` NE, DT, AT, SE; `esito` EC01/EC02) si
  abbinano come gli esiti; `conteggi.notifiche`.
- Dashboard del titolare: "La PEC non si legge" (tipo `integrazione`, `collegamento: {pagina: 'invoice', id:
  'impostazioni'}`) quando il giro è in errore.
- `ATTIVITA_ATECO` si salva con `salvaImpostazioni` come le altre.
- Le app vecchie (1.7.0) continuano a funzionare: leggono i campi di sempre, scrivono senza `righe`.

## §8. Casi condivisi e prove

- `server/prove/casi-righe.json`: Tot. IE e Tot. IC, il genere (§1.2), le colonne del lavoro dalle righe (§1.3),
  Elettrodinamica (§1.4). Li ritrovano al centesimo `pc/ui/regole-righe.js` (`pc/prove/righe.test.js`) e
  `rapportino/Righe.kt` (`RigheTest`).
- Server: migrazione 017 su un database coi lavori di prima (gli importi non cambiano), app vecchie, collaboratore,
  fattura dalle righe, `invoice` per le quattro parti, notifiche importate, PEC con l'IMAP finto (giro, doppioni,
  errore e pausa, password mai nella risposta né nel registro).
- Giri cliccati: quelli che usano il menu (Fatturazione, Preventivi, Clienti, Servizi e prodotti) cercano le voci
  nuove; uno nuovo `prova-flussi-invoice.js` (menu Invoice, Vendite con la finestra SdI e la legenda, Acquisti dopo un
  giro della PEC finta, Impostazioni, un rapportino con le righe).
- Schermate con dati di esempio in `pc/prove/schermate.js` e dall'emulatore.

## §9. Le correzioni del 03/12/2026 (1.8.1)

Andrea, vista la 1.8.0: "dentro ad Invoice ci deve essere anche la voce Fatture, che è quella che si apre di default
appena clicchi su Invoice. Inoltre Invoice deve essere al terzo posto, mentre fiscalità al quarto, e le banche sopra le
spese (nel menù laterale intendo). I rapportini poi non gli hai capiti proprio: prima di tutto ci devono già essere tre
righe pronte; non si devono chiamare "Righe" ma "Righe dettaglio"; il tasto Inserisci Articolo non deve esistere; devi
rimuovere le "Altre Spese" sotto, le righe sono fatte a posta per comprendere anche questo tipo di spese; non ho capito
poi perché il conto del rapportino l'hai spostato in basso a sinistra se doveva restare in una colonna a parte a
destra, dato che non ti ho detto di spostarlo".

- **Ordine del menu** (alla domanda su da dove contare: "Casa non conta"): Casa, Commesse, Progetti, **Invoice**,
  **Fiscalità**, Calendario, Rapportini, **Banche**, **Spese**, Persone, Documenti, Modelli, Ticket, Mezzi, WhatsApp,
  Portale clienti, Collaboratori, Integrazioni, Impostazioni. Sul computer è l'ordine di `VOCI_MENU`, sul telefono
  quello di `Sezione`.
- **Fatture** è la prima voce del gruppo Invoice: la pagina di sempre della fatturazione (`#fatturazione`: Da
  fatturare, Fatture, Ricevute, Scadenze di pagamento, Riepilogo), quella che si apriva col clic su Invoice (fino alla
  1.8.2: §10); quando la
  pagina è una di queste, Fatture è accesa. Si vede col permesso delle fatture e i soldi, come Vendite.
- **Righe dettaglio**: si chiama così la sezione (il nome della foto).
- **Tre righe pronte**: un lavoro che si può cambiare ha sempre almeno tre righe; le righe solite del cliente
  riempiono le prime, poi righe vuote fino a tre (`conRighePronte`). Una riga vuota (niente codice, nome e quantità)
  non si salva e non dà errori. I km scritti da Wisper vanno nella prima riga vuota.
- **Niente Inserisci articolo**: il servizio si sceglie dalla riga, con la lente (Prodotti e servizi, con la ricerca e
  "Nuovo", che mette il servizio nuovo in quella riga) o scrivendo il suo codice: un codice uguale a quello di un
  servizio attivo, senza badare a maiuscole e spazi, riempie la riga (codice, nome, unità, prezzo, IVA; la quantità e
  lo sconto restano). Regola `servizioDalCodice` (`pc/ui/regole-righe.js` = `rapportino/Righe.kt`).
- **Niente Spese e Di cosa** in Altro: le spese si scrivono come righe. Un lavoro di prima che ha già delle spese le
  tiene uguali (le app le rimandano al server come erano; il conto le mostra ancora), ma non si scrivono più lì.
- **Il conto a destra**: sul computer le tre colonne della 1.3.1 (lavori, lavoro scelto, conto e rapportino) restano
  a ogni larghezza, sotto i 900 px il riassunto va sotto come prima. La tabella delle righe si stringe: larghezze fisse
  dalla testata col nome che prende il resto, colonne laterali più strette sotto i 1600 e i 1400 px, Attività via
  sotto i 1600 px e il Tot. IC della riga via sotto i 1300 px (restano il Tot. IC del lavoro sotto la tabella e "Con
  l'IVA delle righe" nel conto). Sul telefono il conto resta in fondo alla pagina del lavoro.

## §10. Invoice come tendina (06/12/2026, 1.8.3)

Andrea: "le voci sul menù laterale che hanno più voci sotto di loro (per ora credo ci sia solo Invoice, ma in futuro
credo che questo cambierà) devono avere una freccetta a destra, che deve fare come da menù di tendina; inoltre quando
clicchi questa voce (es. Invoice) non si deve aprire subito una pagina, ma si deve aprire solamente il menù e solo una
volta cliccata la voce specifica (es. Fatture, Preventivi, Impostazioni) si apre quella pagina".

- **La voce con le voci sotto** ha a destra una freccia: giù col gruppo chiuso, su col gruppo aperto. Il clic (sul
  telefono il tocco) apre e chiude il gruppo e **non apre pagine**: le pagine si aprono solo dalle voci del gruppo
  (Fatture, Vendite, …). Questo vale anche per chi vede Invoice senza le fatture: prima un clic apriva la prima voce che
  si vedeva, adesso apre il gruppo. Sul telefono il cassetto resta aperto dopo il tocco su Invoice.
- **Quando si apre da solo**: aprendo una pagina di Invoice (dal gruppo, dalla Casa, dalla ricerca, da un
  collegamento) il gruppo è aperto; aprendo una pagina fuori da Invoice si richiude, come una tendina che si chiude
  scegliendo altro. Decisione mia: Andrea ha detto solo come si apre.
- **Quale voce è accesa**: col gruppo aperto si accende la voce della pagina (Fatture, Clienti e fornitori, …). Col
  gruppo chiuso su una pagina di Invoice si accende Invoice, perché la pagina è nascosta lì dentro
  (`VoceInvoice.invoiceAccesa` sul telefono, `disegnaLato` sul computer).
- **Il menu richiuso a icone** (computer, Ctrl+B): il gruppo non ci sta. Il clic sull'icona di Invoice apre le sue voci
  accanto, come un menu, con la spunta su quella della pagina aperta; scegliendone una si apre la pagina.
- **Visita guidata** (computer): il passo "Invoice" chiede il clic su Invoice, il passo nuovo "Fatture" il clic su
  Fatture.
- Chi vede le fatture senza i soldi (solo con permessi fatti a mano) sul telefono apriva la pagina delle fatture col
  tocco su Invoice; adesso, come sul computer, senza i soldi le fatture non sono nel gruppo.
- **Altri gruppi**: oggi c'è solo Invoice. Sul computer la voce con le voci sotto è un pulsante `voce gruppo` e il
  disegno serve per qualunque voce con `sotto`; sul telefono è `VoceCassetto` con `aperto`. Un gruppo nuovo dovrà avere
  le sue voci in `regole.js` e in `Navigazione.kt` come `SOTTO_INVOICE` e `VoceInvoice`.

## §11. Invoice diventa Fatturazione (06/12/2026, 1.9.0)

Il menu laterale ora è quello della mappa "Funzionalità" di Manuel: `menu.md`. Il gruppo Invoice si chiama
**Fatturazione** e ha Fatture, Vendite, Acquisti, Preventivi, Parcelle pro-forma, Spese e Fiscalità (Work in Progress);
Clienti e fornitori e le Impostazioni di Invoice ("Impostazioni fatture") stanno in Altro, Prodotti e servizi in
Project management. La tendina di §10 resta com'è, per tutti i gruppi.

## Cosa resta fuori

- Il canale SDI diretto (SDICoop): dopo, se Andrea e Manuel lo vogliono (§Le risposte, punto 4).
- Le autofatture (escluse da Andrea).
- Il pulsante "Calcola" della foto 1: in Wisper i totali si rifanno mentre si scrive.
- Le notifiche delle vendite che arrivano a FlexTax: Wisper le vede solo se si importano.
- Banche: il pagamento di Fiscalità anche in Banche aspetta la risposta di Andrea.
