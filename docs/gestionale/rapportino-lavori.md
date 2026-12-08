# Il rapportino con più lavori, senza firma (06/11/2026)

Dalla riunione di Andrea con Manuel del 06/11/2026. Scelte di Andrea in chat:

- "Un rapportino deve essere l'insieme di più lavori (che equivalgono al rapportino attuale) dello stesso giorno",
  ognuno con la sua commessa, il suo progetto, la sua descrizione, i suoi km, la sua tariffa, le sue ore.
- I lavori di uno stesso rapportino possono essere di **clienti diversi**.
- "La firma non ha più senso, bisogna toglierla."
- Il progetto è obbligatorio solo per Elettrodinamica, riconosciuta **dal nome** (`server/prove/casi-progetto-obbligatorio.json`).
- Si costruisce direttamente nell'app (niente prototipo da approvare). La tela del 06/11
  (https://claude.ai/artifact/MXdzpyGya4zMrLgJ2EjaW5) dà solo la direzione: lì alcune scritte non stavano nei loro
  contenitori, nell'app non deve succedere.

Server 0.13.0, telefono 1.2.0, computer 1.2.0 (insieme alle correzioni piccole dello stesso giorno).

## 1. Parole sullo schermo

- **Rapportino** = la giornata: data, chi l'ha scritto, numero (N° 153), i suoi lavori.
- **Lavoro** = una voce del rapportino, cioè quello che fino alla 1.1 era un rapportino intero.
- Stati, del **lavoro**: **Da inviare** → **Inviato** → **Fatturato** (più Annullato). Lo stato è del lavoro perché i
  lavori di clienti diversi partono in momenti diversi. Il rapportino mostra il riassunto ("2 da inviare · 1 inviato").
- Le parole "Da firmare", "Firmato", "Fai firmare", "Firma del cliente" non compaiono più nei rapportini. Un lavoro
  FIRMATO di prima si mostra come **Da inviare**. (Firme di preventivi, consegne di attrezzature ecc. restano.)
- Segmenti dell'elenco: **Tutti | Da inviare | Da fatturare**.

## 2. Dati (server)

- Tabella nuova **`giornate`** (il rapportino): `id` TEXT PRIMARY KEY = il numero visibile (`RAP/2026/0153`, dalla
  numerazione `rapportino` di oggi), `id_locale` UNIQUE, `data`, `tecnico`, `utente_id`, `creato`, `modificato`.
- La tabella **`rapportini`** resta e ogni riga è un **lavoro** (tutti i campi di oggi: cliente, commessa, progetto,
  ore, km, tariffa congelata, spese, stato, approvazione…), più `id_giornata` e `posizione` (ordine nel rapportino).
  Così conti, fatture (`fattura_sorgenti` tipo `rapportino`), ore, budget, progetti, Dashboard, portale e copie
  notturne continuano a lavorare riga per riga.
- Id dei lavori nuovi: `<id della giornata>-<n>` (`RAP/2026/0153-2`). Le righe che ci sono già tengono il loro id.
- Migrazione: ogni riga che c'è diventa un rapportino con un solo lavoro (`giornate.id` = id della riga,
  `posizione` 1), con copia del database prima, come le altre migrazioni. Il numero visibile non cambia.
- **Migrazione 012 (07/11/2026, server 0.13.1)**: Andrea: "gli 8 rapportini dovevano essere raggruppati con il nuovo
  sistema a giornate". I rapportini di prima (un lavoro solo, con lo stesso id del rapportino) dello stesso giorno e della
  stessa persona (utente e nome del tecnico) diventano un rapportino solo, col numero del primo scritto; i lavori in fila
  nell'ordine in cui erano stati scritti (`creato`, poi id). Cambiano solo `id_giornata` e `posizione`; i rapportini
  rimasti vuoti si tolgono; nel registro una riga per lavoro spostato. Quelli fatti con la 1.2 non si toccano: due
  rapportini nello stesso giorno, fatti apposta, restano due (scelta di Andrea: "Due separati vanno bene").
- La numerazione dei rapportini conta le `giornate` (e gli id delle righe vecchie): il prossimo numero non ripete
  mai un numero già dato.

## 3. Azioni

- **`salvaRapportino`, forma nuova**: `{ idLocale, id?, data, tecnico?, lavori: [ { idLocale, id?, …gli stessi campi di
  un rapportino della 1.1 (idCliente/cliente, idCommessa/commessa, codiceProposto, idProgetto/progettoNuovo,
  descrizione, oreLavoro, oreExtra, oreViaggio, km, spese, noteSpese, tariffa, luogo, ticket, noteInterne,
  strumenti…) } ] }` → `{ ok, rapportino }` con `rapportino = { id, idLocale, data, tecnico, lavori: [lavoro come lo
  manda l'azione rapportini], totale }`.
  - Almeno un lavoro. Ogni lavoro ha le sue regole congelate (tariffa, €/km, viaggio, costo) come oggi.
  - Un lavoro che c'era e non è più nell'elenco viene tolto, solo se è Da inviare e non è in una fattura; altrimenti
    rifiuto "Il lavoro per X è già inviato: non si toglie" (o "…è in una fattura…").
  - Un lavoro Inviato o Fatturato non si cambia (come oggi il rapportino firmato): rifiuto con la frase di oggi.
  - Lo stesso `idLocale` (del rapportino e dei lavori) rimandato dalla coda del telefono non crea doppioni.
  - Il cambio di data del rapportino vale per tutti i suoi lavori Da inviare.
- **`salvaRapportino`, forma di prima** (senza `lavori`, dalle app 1.1 e dalle code): funziona come oggi e crea o
  aggiorna un rapportino con un solo lavoro. La risposta è quella di oggi, più `idGiornata`.
- **`rapportini`** (lettura) manda i lavori come oggi, più `idGiornata`, `posizione`, `numero` (= idGiornata). Le app
  nuove raggruppano per `idGiornata`; le app 1.1 vedono ogni lavoro come un rapportino (va bene finché si aggiornano).
- **Togliere un rapportino** (oggi "Elimina", solo bozze): toglie il rapportino e i suoi lavori se sono tutti Da inviare
  e fuori dalle fatture.
- **Stati**: Da inviare = `BOZZA` (e il `FIRMATO` di prima). `inviaEmail` e `stato INVIATO` accettano i lavori Da inviare
  (oggi vogliono FIRMATO). "Riporta da inviare" porta un Inviato a `BOZZA`. Le app 1.1 che caricano una firma e
  chiedono FIRMATO continuano a funzionare (il server lo accetta ancora), ma le app nuove non lo usano mai.
- **Da fatturare** (`fatture.js` ~217, ~254, ~389, ~1564): prende anche i lavori `BOZZA`. Sparisce la sezione "Da far
  firmare · non si fatturano finché non sono firmati"; "Segna fatturato" vale per Da inviare e Inviato.
- **Approvazione** dei collaboratori: per lavoro, come oggi.
- **Portale**: le app nuove non offrono più "Fallo firmare nel portale"; "Pubblica nel portale" resta, per lavoro.

## 4. Invio

- Si scelgono rapportini interi o singoli lavori. All'invio le app **dividono per destinatario** (chi paga del lavoro, la
  stessa regola di oggi `intestatarioRapportino` / `chiPaga`): un'email per destinatario, con **solo i suoi lavori**,
  attraverso l'`inviaEmail` di oggi (`ids` = i lavori di quel destinatario). Nessun cliente vede i lavori di un altro.
- Per ogni destinatario: campo A già scritto con la sua email; oggetto e frase da `periodoInvio` sulle date dei suoi
  lavori (`server/prove/casi-invio.json`): se i suoi lavori sono di **un solo rapportino** vale il caso "un rapportino
  solo" ("Rapportino 153 del 05/11/2026"); con più rapportini giorno/settimana/mese come nei casi.
- PDF: un solo rapportino → il PDF del rapportino con i lavori di quel destinatario (righe: progetto, commessa,
  descrizione, ore lavoro/viaggio/extra, km, spese, importi se "Con gli importi"); più rapportini → il riepilogo, una
  riga per lavoro (Data, N°, Progetto, Lavoro svolto, Ore, Km, Totale). Codice del progetto dove c'era la commessa,
  commessa nel riquadro Mittente (come le correzioni dello stesso giorno). Nessun riquadro firma per il cliente; un
  lavoro vecchio che ha una firma la mostra ancora.
- Una finestra (computer) o una pagina (telefono) **Invio rapportino / Invio rapportini** con una scheda per
  destinatario (email, oggetto, cosa parte), "Con gli importi", "Cambia il messaggio", **Invia N email** (giallo),
  "Solo i PDF", "Segna inviati senza email". Dopo l'invio i lavori di chi ha ricevuto l'email sono Inviati.

## 5. Schermate

Stile di oggi (`docs/aspetto.md`): il design "Fai" è in pausa.

**Telefono**
1. **Il rapportino** (nuovo o riaperto): titolo "Rapportino", data con "Cambia", "N lavori · per N clienti", una scheda per
   lavoro (cerchio del cliente, cliente, commessa · progetto, "Intestato a …" se c'è, descrizione su una riga, ore e km,
   importo, stato se non è Da inviare), **Aggiungi un lavoro** (tratteggiato). Barra in basso: ore e km del giorno,
   totale, **Salva rapportino** (giallo). Toccare un lavoro Da inviare lo apre; uno Inviato si apre in sola lettura.
   Dopo il salvataggio: foglio "Rapportino salvato · N lavori per N clienti" con **Invia ai clienti** e **Più tardi**.
2. **Un lavoro** in 3 passi (Per chi → Ore e strada → Il lavoro), come i passi di oggi senza il Riepilogo: l'ultimo
   pulsante è **Aggiungi al rapportino** (o **Fatto** se il lavoro c'era già) e torna al rapportino. Nel passo 1, dal
   secondo lavoro in poi, in cima **Come il lavoro prima** (stesso cliente, commessa e progetto; ore, km e lavoro nuovi).
   Progetto: con Elettrodinamica obbligatorio; per gli altri "Nessun progetto" già scelto. "Togli questo lavoro" nel
   menu ⋯ del lavoro (solo Da inviare).
3. **Oggi / Dashboard**: la scheda del giorno parla del rapportino di oggi e dei suoi lavori.
4. **Rapportini**: un blocco per rapportino (N°, data, "N lavori · N clienti", riassunto degli stati, totale) con i suoi
   lavori sotto. Dal 07/11/2026 (1.2.1, Andrea: "non devono poter essere selezionati i lavori singoli"): la casella c'è
   solo sulla testata del rapportino e lo sceglie intero; la testata sta su fondo più scuro, fra un rapportino e l'altro
   c'è più spazio; scelto = bordo scuro e lavori in giallo chiaro. Barra "N rapportini scelti", sotto "N lavori · N
   clienti · €", con **Cosa faccio** (Da inviare, Segna inviati, Segna fatturati).
5. **Invio** (§4).

**Computer**
1. **Modulo del rapportino** in una finestra larga: in alto data con Cambia; a sinistra l'elenco dei lavori (schede come
   sul telefono, quella scelta evidenziata), **Aggiungi un lavoro**, **Copia il lavoro scelto**; a destra il lavoro scelto
   (Per chi con recenti e ricerca, Progetto, Ore e strada con gli stepper, tariffa, Cosa hai fatto, spese, luogo, nota,
   ticket, strumenti), "Togli questo lavoro". In basso: lavori, ore e km del giorno, **Totale del giorno**, Annulla,
   **Salva rapportino** (giallo). Gli errori dicono quale lavoro ("Lavoro 2: scegli il progetto") e lo aprono.
2. **Rapportini**: una scheda per rapportino (07/11/2026: "non si capisce quando inizia un rapportino e quando
   finisce"), le intestazioni delle colonne sopra tutte le schede. Testata della scheda su fondo più scuro con la sola
   casella, N°, data, chi l'ha scritto, lavori, clienti, stati, ore, km, totale; sotto le righe dei lavori senza casella
   (Cliente, Commessa, Progetto, Lavoro svolto, Ore, Km, Totale, Stato). Si sceglie il rapportino intero; barra "N
   rapportini scelti · N lavori · N clienti · €" con **Da inviare**, Segna inviati, Segna fatturati a mano.
3. **Pannello del rapportino** (a destra): numero, data, i lavori con il loro stato e importo, totale; pulsanti: **Invia
   ai clienti** (giallo se c'è qualcosa da inviare), Modifica, PDF, ⋯ (Riporta da inviare, Segna inviato senza email,
   Segna fatturato, Elimina). Sparisce "Carica il foglio firmato".
   **13/11/2026 (1.4.1)**: Andrea: "una volta inviati i rapportini non si possono più modificare o tirare indietro".
   "Riporta da inviare" esce dal menu ⋯: è un pulsante in vista nel pannello (sotto Invia ai clienti), dentro il lavoro
   fermo nella finestra del rapportino e nella pagina del telefono (il lavoro torna da scrivere al suo posto), e nella
   barra dei rapportini scelti ("Cosa faccio" sul telefono). Sul computer, nel lavoro fermo: "Non ancora fatturato" per
   quello segnato a mano, "Apri la bozza" per quello in una bozza di fattura.
4. **Invio rapportini** (§4): a sinistra l'anteprima del PDF del destinatario scelto, a destra una scheda per destinatario.

**Testi che stanno nei contenitori**: niente larghezze fisse per i contenitori di testo (pulsanti, pillole, schede, celle):
i testi lunghi vanno a capo o si accorciano con i puntini mostrando tutto al tocco/al passaggio. Va provato con il nome
cliente più lungo dei dati di esempio, sul telefono a 360 dp con caratteri grandi (scala 1,3) e sul computer a 1024 e
1440 di larghezza, in tema chiaro e scuro.

## 6. Prove

- Server: forma nuova e vecchia di `salvaRapportino`, idempotenza con `idLocale`, togliere lavori (permesso e rifiutato),
  lavori bloccati, numerazione, migrazione delle righe di prima (numeri uguali, un lavoro per rapportino), Da fatturare
  con `BOZZA`, `inviaEmail` su lavori Da inviare, stessa riga vista dalle app 1.1.
- Computer: regole di raggruppamento e di divisione per destinatario con casi in `pc/prove/`, giri cliccati aggiornati
  (rapportino con 3 lavori di 2 clienti, invio diviso, elenco con caselle), schermate.
- Telefono: test di Gradle per raggruppamento, divisione per destinatario e coda (un rapportino con più lavori senza rete
  che parte una volta sola), schermate sull'emulatore.

## 7. Cambiamenti del 13/11/2026 (1.4.2, server 0.15.1)

1. **Un lavoro Inviato si modifica come uno Da inviare** (Andrea: "anche dopo averlo inviato devi poterlo modificare
   liberamente, e nel caso tu lo faccia poi il sistema te lo deve segnare come da inviare"). Restano fermi solo i
   lavori fatturati o dentro una fattura. `salvaRapportino` confronta lavoro per lavoro: quello cambiato torna
   `BOZZA`, quelli uguali restano `INVIATO`. In cima al lavoro: "Inviato · se lo cambi torna da inviare"; dopo il
   salvataggio il computer propone "Invia di nuovo", il telefono scrive "Era già inviato: adesso torna da inviare".
   "Riporta da inviare" resta nel pannello e nella barra dei rapportini scelti.
2. **Indennità senza ore**: con almeno un'indennità le ore non sono obbligatorie. Prima di mandarlo al cliente
   (Invia ai clienti, Segna inviati) compare la conferma "Indennità senza ore" con "Invia lo stesso" e Annulla. Il
   salvataggio non chiede niente: la conferma sta all'invio, che è il "bottone per inviare" della richiesta.
   (Cambiato il 21/11/2026: vedi §8.)

## 8. Cambiamenti del 21/11/2026 (1.5.1, server 0.15.4)

Richiesta di Andrea: "tutte da fare nei rapportini. Non bisogna mettere le ore come obbligatorie, ma se non sono messe
deve apparire un avviso prima di confermare del tutto; la tariffa orario può essere zero; nella selezione dei progetti
essa deve essere come quella delle commesse: prima i vari progetti, poi la barra di ricerca, e sotto il tasto per creare
un nuovo progetto, e ci devi anche mettere il tasto per farlo senza progetto nella stessa posizione di quello per le
commesse".

1. **Le ore non sono mai obbligatorie.** Dal 13/11 lo erano solo senza indennità; ora un lavoro senza ore si salva
   sempre. Prima però lo dice un avviso, **Mancano le ore**: "Nel lavoro per Rossi Impianti non sono segnate ore.
   Salvo lo stesso?", con **Salva lo stesso** e Annulla (Annulla lascia il rapportino aperto sul lavoro senza ore).
   L'avviso esce a Salva rapportino per i lavori nuovi e per quelli che le ore le avevano; un lavoro già salvato senza
   ore non lo richiede a ogni correzione. Torna prima di mandarlo al cliente (Invia ai clienti, Segna inviati): "… Lo
   mando lo stesso?", com'era per le indennità. Regola: `RL.senzaOre`, `RL.nuoviSenzaOre`, `RL.fraseSenzaOre` in
   `pc/ui/regole-lavori.js` = `Rapportino.senzaOre`, `Giornate.nuoviSenzaOre`, `Giornate.fraseSenzaOre` sul telefono.
   Il server le ore non le ha mai volute.
2. **La tariffa oraria può essere zero.** Va scritta (il campo vuoto resta "Scrivi la tariffa": un lavoro salvato a
   zero per dimenticanza non si vedrebbe), ma zero vale. Server: `salvaLavoro` rifiuta solo la tariffa non scritta o
   sotto zero; `lavoroUguale` guarda anche lo zero (portare a zero la tariffa di un lavoro inviato è un cambio: torna
   da inviare); chi non vede i prezzi e corregge un suo lavoro messo a zero dal titolare lo lascia a zero. Zero non
   diventa "l'ultima tariffa" del cliente: la volta dopo si propone quella di prima. Riaprendo il lavoro lo zero è
   scritto nel campo. Nella fattura le ore a tariffa zero non fanno una riga da 0,00 € (`righeRapportini`): il lavoro
   resta fra le sorgenti e diventa fatturato con gli altri.
3. **La scelta del progetto è come quella della commessa.** Nell'ordine: i progetti aperti della commessa; per
   ultimo **Senza progetto** (prima era "Nessun progetto", per primo), nello stesso posto di "Senza commessa" e solo
   per chi non è Elettrodinamica; la barra **Cerca un progetto**; sotto, **Nuovo progetto**. La barra cerca nel
   codice, nella descrizione e in "Intestato a" (`testoProgetto` in `app.js`, `RegoleProgetti.cerca` sul telefono) e
   lascia in vista solo i progetti che c'entrano (quello scelto resta sempre). Quello che si è scritto senza trovare
   niente è già nella Descrizione del progetto nuovo, come il nome scritto per la commessa nuova. Sul computer barra
   e pulsante sono lo stesso blocco di "Come la chiami tu" e "Commessa nuova"; sul telefono "Senza progetto" è un
   pulsante col bordo come "Senza commessa". Sul telefono la barra sta sotto l'elenco: mentre si scrive l'elenco si
   accorcia e il progetto trovato finirebbe sopra, fuori dalla vista; la pagina scorre quel tanto che serve per tenere
   insieme i progetti trovati e la barra, quanti ne stanno sopra la tastiera (`SceltaProgetto` in `ui/Rapportino.kt`).

Decisioni prese costruendo: l'avviso delle ore c'è sia al salvataggio sia prima dell'invio ("prima di confermare del
tutto" può voler dire l'uno o l'altro); la barra della commessa resta com'è (ci si scrive il nome di quella nuova, non
cerca); le ore a tariffa zero non vanno in fattura come riga a zero.

Prove: `server/prove/rapportino-lavori.test.js` e `conti.test.js` (21/11/2026), `pc/prove/rapportino-lavori.test.js`,
i giri `prova-flussi-lavori.js` (avviso, Annulla, Salva lo stesso, tariffa zero, conferma prima dell'invio) e
`prova-flussi-progetti.js` (ordine dei pezzi, la barra che cerca, la descrizione dalla barra, Senza progetto per
ultimo), `GiornateTest` e `ProgettiTest` sul telefono. Schermate: `rapportino-progetto`, `rapportino-progetto-cerca`,
`rapportino-senza-progetto`, `rapportino-senza-ore` in `pc/prove/schermate.js`.

## 9. Cambiamenti del 04/12/2026 (1.8.2): un cliente per rapportino, l'ultimo progetto

Manuel, per messaggio ad Andrea: "1. Rapportini: quando creo un rapportino, vorrei selezionare il cliente una sola
volta, all'inizio. Poi devo poter aggiungere uno o più lavori per quel cliente senza riselezionarlo a ogni voce. Se
nella stessa giornata lavoro per clienti diversi, creo un rapportino separato per ciascuno. 2. Progetti: puoi
aggiungere una barra di ricerca come quella delle commesse? Nella schermata iniziale mostrerei solo l'ultimo progetto,
così la lista non occupa tutta la schermata. Per trovare gli altri uso la ricerca testuale."

Alle due domande Andrea ha risposto: il punto 2 è la **scelta del progetto nel rapportino** (la pagina Progetti del
menu ha già la barra in cima e resta com'è); i rapportini già scritti con lavori di clienti diversi **restano come
sono**.

1. **Il cliente è del rapportino.** Si sceglie una volta, all'inizio, con la scelta di oggi (i recenti, la barra "Scrivi
   il nome", "Cliente nuovo «…»"); poi sta in cima al rapportino con **Cambia**, e ogni lavoro (il primo, quelli
   aggiunti con "Aggiungi un lavoro", quelli copiati) è per quel cliente: nel lavoro "Per chi" chiede solo commessa e
   progetto, come oggi dopo il cliente (le pillole o le schede delle commesse, "Senza commessa", la commessa nuova;
   poi il progetto). Un recente (cliente con la sua commessa e il suo progetto) sceglie il cliente del rapportino e la
   commessa e il progetto del lavoro dove lo si tocca. Un lavoro aggiunto parte subito con le righe solite del cliente.
   - **Cambia** riapre la scelta del cliente, con **Lascia com'era**. Un cliente diverso vale per tutti i lavori che si
     possono cambiare: la commessa e il progetto di prima erano dell'altro cliente, quindi si scelgono di nuovo; le
     righe scritte restano. Con più di un lavoro prima lo chiede: "Cambio il cliente del rapportino?" / "I 3 lavori
     passano a Bianchi Srl: commessa e progetto si scelgono di nuovo." / **Cambia il cliente**.
   - Con un lavoro fatturato o dentro una fattura il cliente non si cambia più (come la data): niente Cambia.
   - Un rapportino nuovo nello stesso giorno per un altro cliente si fa come oggi (Nuovo rapportino): niente unione
     automatica (scelta di Andrea del 07/11, "Due separati vanno bene").
   - **Rapportini di prima con più clienti** (`RL.clientiDelRapportino` / `Giornate.clientiDelRapportino` con più di un
     cliente): restano come sono, numeri compresi; aprendoli ogni lavoro ha il suo cliente nel suo "Per chi", come fino
     alla 1.8.1 (anche un lavoro aggiunto lì lo sceglie da sé). Il cliente in cima c'è solo quando i lavori ne hanno uno.
   - **Server**: invariato. Accetta ancora i lavori di clienti diversi nello stesso rapportino (quelli di prima e le app
     1.8.1 finché non si aggiornano): la regola è delle app. Un cliente nuovo scritto in più lavori dello stesso
     rapportino diventa un cliente solo (il secondo lavoro trova per nome quello creato dal primo: prova in
     `server/prove/rapportino-lavori.test.js`).
   - **Computer** (`moduloRapportino` e `formaLavoro` in `pc/ui/app.js`): il cliente in cima alla colonna dei lavori
     (`.cliente-rap`: "Cliente", nome, tariffa fissa o libera, Cambia; "Scegli il cliente" finché manca; niente
     iniziali: la colonna è stretta e il nome andava a capo a metà parola); la scelta resta dov'era, nella sezione Per
     chi del lavoro scelto. Le schede dei lavori a sinistra hanno per titolo la commessa (il cliente è sopra). Nel
     rapportino di prima con più clienti niente `.cliente-rap` e tutto come prima.
   - **Telefono** (`ui/RapportinoGiornata.kt`, `GiornataStato.kt`, `ModuloStato.kt`, `ui/Rapportino.kt`): sotto la riga
     della data una riga uguale per il cliente (iniziali, nome, Cambia); finché manca, nella pagina c'è la scelta del
     cliente (Recenti, "Altro cliente"). "Come il lavoro prima" resta, per commessa e progetto. Sul telefono fino alla
     1.8.1 "Nuovo rapportino" riapriva il rapportino del giorno (uno al giorno, 06/11): ora **"Nuovo rapportino"** dei
     Rapportini e **"Scrivi un rapportino"** della Casa aprono sempre un rapportino nuovo, come sul computer;
     **"Aggiungi un lavoro"** sotto il rapportino di oggi aggiunge a quello (c'è solo quando oggi hai un rapportino:
     con più rapportini si tocca quello giusto). Partendo da una commessa, un progetto, un ticket o "Come ieri" il
     cliente è già deciso: il lavoro va nel rapportino del giorno dello stesso cliente, se c'è, altrimenti in uno nuovo
     (`giornataDel` in `MainActivity.kt`).
2. **Nella scelta del progetto solo l'ultimo, gli altri con la barra.** Con la barra "Cerca un progetto" vuota si vedono
   solo l'ultimo progetto aperto della commessa e quello già scelto nel lavoro (se è un altro); scrivendo compaiono
   tutti quelli che c'entrano (codice, descrizione, Intestato a), come la barra di oggi; scelto un progetto la barra
   si svuota e restano l'ultimo e quello scelto. L'ordine resta: l'ultimo progetto (o i due), **Senza progetto** (dove
   non è obbligatorio), la barra, **Nuovo progetto**. Così la barra resta in vista anche sul telefono. L'**ultimo** è
   il più recente fra il giorno in cui il progetto è nato, l'ultimo rapportino che lo usa (`ultimoRapportino` del
   server: per un collaboratore i suoi) e i lavori che l'app ha già (anche appena salvati); a parità di giorno quello creato dopo. Un progetto chiuso non è mai l'ultimo (resta in vista
   solo se è quello scelto). Con un solo progetto aperto la scelta da sola di oggi (Elettrodinamica) non cambia.
   Regola: `RP.ultimo` e `RP.inVista` in `pc/ui/regole-progetti.js` = `RegoleProgetti.ultimo` e `inVista` sul telefono.

Casi condivisi: `pc/prove/casi-cliente-progetto.json` (`pc/prove/cliente-progetto.test.js` e `ClienteProgettoTest` sul
telefono). Decisioni prese costruendo: commessa e progetto restano per lavoro (Manuel ha nominato solo il cliente); un
lavoro aggiunto non copia la commessa del lavoro prima (c'è "Copia il lavoro scelto" sul computer e "Come il lavoro
prima" sul telefono, come oggi); cambiare cliente lo chiede solo con più di un lavoro.

## 10. Cambiamenti dell'08/12/2026 (1.11.0, server 0.20.0, schema 18): la prestazione del lavoro

Andrea: "nei rapportini sotto ai progetti bisogna aggiungere con lo stesso stile e modo di interagire la possibilità di
scegliere la prestazione a cui si riferisce il rapportino, con la possibilità anche di crearne una nuova sul momento
(come con commesse e progetti)". Le prestazioni sono le fasi della commessa che c'erano già (Commesse › Prestazioni:
sopralluogo, progetto esecutivo, direzione lavori…, con valore e avanzamento).

1. **Ogni lavoro ha la sua prestazione, facoltativa.** Sotto il progetto: etichetta **Prestazione**, le prestazioni della
   commessa del lavoro come pillole (computer) o schede (telefono), per ultima **Senza prestazione** (dov'è "Senza
   commessa"), sotto la barra **Cerca una prestazione** (nome e descrizione) e **Nuova prestazione**. Si vede solo con una
   commessa scelta (anche nuova) e la funzione Commesse accesa; non dipende dalla funzione Progetti.
2. **Tutte le prestazioni della commessa, nel loro ordine**, anche quelle segnate fatte: una commessa ne ha poche (sul
   NAS l'08/12 sette in tutto, al più tre per commessa, e quattro sono già fatte) e il lavoro può continuare anche dopo
   (le ore preventivate non sono un traguardo: nota dell'08/12 nel diario). Per i progetti invece si vede solo l'ultimo
   (§9): lì ce n'erano troppi.
3. **Mai scelta da sola**, nemmeno con una prestazione sola: "Senza prestazione" è la partenza. Cambiare cliente o
   commessa la toglie. "Copia il lavoro scelto" la porta, se la commessa è la stessa.
4. **Nuova prestazione**: una finestra (sul telefono un foglio) con Nome e Descrizione; il nome è già scritto se la
   barra non trovava niente (come la descrizione del progetto nuovo). Solo per chi può cambiare le commesse (il
   collaboratore sceglie e basta). Sul computer, su una commessa che c'è già, si crea subito (`salvaPrestazione`) e
   resta scelta; su una commessa nuova resta nel lavoro e il server la crea con la commessa. Sul telefono, che lavora
   anche senza rete, resta sempre nel lavoro ("Nuova, parte col rapportino") e la crea il server al salvataggio.
5. **Server** (`server/src/azioni/rapportini.js`, `anagrafiche.js`, migrazione `018-prestazione-lavoro.sql`):
   `rapportini.id_prestazione` e `rapportini.prestazione` (il nome di quel giorno), `prestazioni.id_locale`. Il lavoro
   manda `idPrestazione` (numero, o null = Senza prestazione) oppure `prestazioneNuova {idLocale, nome, descrizione}`;
   senza la chiave `idPrestazione` (le app di prima) il lavoro tiene quella che aveva, se la commessa non cambia. La
   prestazione deve essere della commessa del lavoro. Una prestazione nuova col nome di una che c'è già nella commessa
   usa quella; lo stesso `idLocale` non fa doppioni (la coda del telefono che riprova). Il collaboratore senza permesso
   di scrivere le commesse non ne crea ("creare prestazioni: scegline una dall'elenco"). In lettura il nome è quello di
   oggi; per una prestazione tolta dalla commessa resta quello scritto nel lavoro, e il lavoro la tiene finché non la si
   cambia. Cambiare la prestazione di un lavoro inviato lo riporta Da inviare, come ogni altro cambio.
6. **Dove si vede**: nella scheda del lavoro a sinistra (dopo il progetto), nel pannello del rapportino (riga
   Prestazione), nel lavoro fermo. Nei PDF no: non era nella richiesta.
7. **Sul telefono** il "Per chi" è a passi: dopo il progetto (o la commessa, senza progetti) il passo della prestazione si
   apre da solo solo se la commessa ha prestazioni e il lavoro non ne ha già una; nel riepilogo di Per chi c'è la riga
   Prestazione col suo Cambia (anche per crearne una su una commessa che non ne ha). Le schede dicono in piccolo "Fatta"
   o "Nuova, parte col rapportino"; una prestazione nuova ancora in coda si può scegliere anche nel lavoro dopo (stesso
   `idLocale`, il server la crea una volta). Un lavoro letto da una copia di prima, senza la chiave, non la manda
   (`prestazioneNota`). La visita guidata ha il passo "La prestazione" (27 passi).

Regole condivise: `RP.prestazioniDellaCommessa`, `prestazioniInVista`, `nomeNuovaPrestazione` in
`pc/ui/regole-progetti.js` = `RegoleProgetti` sul telefono, casi `pc/prove/casi-prestazioni.json`
(`pc/prove/prestazioni-lavoro.test.js`, `PrestazioniLavoroTest`). Prove del server in
`server/prove/prestazione-lavoro.test.js`; giro cliccato del computer in `pc/prove/prova-flussi-progetti.js` (passi 15-17).
