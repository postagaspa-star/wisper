# Il menu laterale dalla mappa "Funzionalità"

Accordo del 06/12/2026. Uscirà come **1.9.0** (telefono codice 32, computer 1.9.0); il server non cambia (0.18.0).
Vale sopra a `invoice.md` §2, §9 e §10 per l'ordine e i nomi del menu; il comportamento dei gruppi a tendina (§10) resta.

## La richiesta

Andrea, con la foto del foglio "Funzionalità" della mappa di Manuel: "Ora questa deve [essere] la disposizione del menù
laterale, e tutte le voci che per ora non esistono devono essere presenti, ma se cliccate devono mostrare solo «Work in
Progress»; per tutto quello che c'è ora nell'app ma che non c'è nella foto mettilo dentro ad una Tab (una Tab è tipo
Invoice che ha diverse voci sotto) chiamata Altro".

La foto (rami dalla radice "Funzionalità"): Dashboard; Fatturazione (Vendite, Acquisti, Spese, Fiscalità); Project
management (Commesse, Progetti (sotto commessa), Prodotti e servizi, Rapportini); Ticket; Fiscalità (Spese personali,
Pagamenti / tasse | F24, Banche, Dichiarazione dei redditi); Calendario (Scadenze); Documenti (Partita IVA, Immobili);
Previdenza; Impostazioni (Persone, Modelli, Mezzi, Collaboratori, Integrazioni, Banche).

Nella foto alcune voci hanno un numero tondo: sono rami chiusi della mappa. Nella copia del 30/11 sul NAS (cartella
condivisa, ora nel cestino) sotto Vendite ci sono Parcelle, Parcelle pro-forma e Preventivi; sotto Rapportini,
Spese personali e Pagamenti / tasse ci sono i campi delle schede (Commessa/Progetto, Prodotti, Servizi; Categoria, Anno,
Tipologia…), non pagine: nel menu non ci vanno.

## Le risposte di Andrea (06/12/2026)

1. Vendite, Parcelle pro-forma e Preventivi: "Lo devi tenere come ora, tutto diviso com'è già": restano voci separate
   del gruppo Fatturazione, come in Invoice.
2. Fatturazione › Fiscalità: **Work in Progress** (non è la sezione Fiscalità né le impostazioni delle fatture).
3. Calendario › Scadenze: **apre il calendario** di oggi (da lì restano Attività e Pianificazione).
4. La pagina delle impostazioni dello studio (studio, utenti e permessi, funzioni, copie, versione): **prima voce di
   Impostazioni**, col nome "Studio e utenti".

## Il menu

| Voce o gruppo | Dentro | Cosa apre |
|---|---|---|
| Dashboard | | la Dashboard |
| Fatturazione (era Invoice) | Fatture, Vendite, Acquisti, Preventivi, Parcelle pro-forma, Spese, Fiscalità | Fatture = Da fatturare (`#fatturazione`); le pagine di Invoice; Spese = Spese e trasferte; Fiscalità = Work in Progress |
| Project management | Commesse, Progetti, Prodotti e servizi, Rapportini | le pagine di sempre |
| Ticket | | Ticket e assistenza |
| Fiscalità | Spese personali, Pagamenti / tasse \| F24, Banche, Dichiarazione dei redditi | le tre parti di Fiscalità; Banche = scadenziario, entrate, movimenti |
| Calendario | Scadenze | il calendario (`#attivita/calendario`) |
| Documenti | Partita IVA, Immobili | Work in Progress |
| Previdenza | | Work in Progress |
| Impostazioni | Studio e utenti, Persone, Modelli, Mezzi, Collaboratori, Integrazioni, Banche | Studio e utenti = Amministrazione; Banche = i conti (`#banche/conti`) |
| Altro | Clienti e fornitori, Impostazioni fatture, Documenti, WhatsApp, Portale clienti | quello che c'è oggi e non è nella mappa |

Regole di una sola fonte: `MENU_MAPPA`, `menuLaterale`, `voceAttiva`, `gruppoDi` in `pc/ui/regole.js`; sul telefono
`ui/Navigazione.kt`. Casi condivisi: `pc/prove/casi-menu.json` (dalle voci che si vedono al menu, riga per riga).

## Cosa si decide (dove la richiesta taceva)

- **Nomi come nella foto**: Dashboard (era Casa), Fatturazione (era Invoice; anche nelle testate delle pagine e nei
  Permessi), Project management, Progetti (senza "(sotto commessa)", che è una nota della mappa), "Pagamenti / tasse |
  F24". In Amministrazione › Funzioni la funzione si chiama ancora Invoice: quel nome lo dà il server, che non cambia.
- **Le due Banche della mappa**: in Fiscalità le pagine dei soldi (scadenziario, entrate attese, movimenti), in
  Impostazioni i conti dello studio. Una pagina di Banche accende la sua voce: `#banche/conti` Impostazioni, le altre
  Fiscalità.
- **Documenti** della mappa ha Partita IVA e Immobili (non ci sono ancora); l'archivio dei documenti di oggi va in Altro
  col suo nome, Documenti.
- **Chi vede le voci Work in Progress**: Fatturazione › Fiscalità chi vede le fatture; Partita IVA, Immobili e
  Previdenza chi vede Fiscalità (Banche e i soldi), perché sono cose del titolare. L'esterno non le vede mai. La pagina
  (`#wip/<voce>`) mostra solo "Work in Progress" e ha i permessi della sua voce.
- **I gruppi**: il clic apre e chiude il gruppo e basta (1.8.3); se ne possono aprire più insieme; cambiando pagina resta
  aperto solo il gruppo della pagina. Un gruppo chiuso con dentro la pagina aperta si accende lui. Col menu a icone le
  voci di un gruppo si aprono accanto.
- **I numerini**: li porta la voce della pagina del modulo (Fatture, Rapportini, Ticket, Documenti, Persone…); un gruppo
  chiuso porta la somma delle sue voci, aperto nessuno.
- **Altro** sta in fondo, staccato da una riga.
- **La visita guidata**: il passo Spese viene dopo "Fatturazione" (il gruppo è già aperto); quando un passo indica una
  voce dentro un gruppo chiuso (Rapportini per tutti, Spese per chi non fattura) il gruppo si apre da solo.
- **Notifiche** (la campanella in fondo al menu) non è nella mappa e resta dov'è: non è una voce del menu.
- Le pagine non cambiano: Fiscalità tiene le sue schede in cima, Banche le sue.
