-- Lo scadenziario di spese ed entrate coi loro documenti (29/11/2026, docs/gestionale/scadenziario.md).
-- Il papa' di Andrea: "seguire ogni pratica dall'avviso di scadenza fino al pagamento o all'incasso, alla raccolta dei
-- documenti e all'eventuale utilizzo nella dichiarazione dei redditi". Lo scadenziario dei soldi c'e' gia' (gli impegni
-- della fase 4, Banche e scadenze): qui gli impegni diventano "voci" con categoria, collegamenti, dati per pagare,
-- allegati col loro ruolo, promemoria e il richiamo in una dichiarazione dei redditi. Niente di quello che c'e' cambia:
-- colonne nuove con un valore di base e tabelle nuove.

-- ------------------------------------------------------------------ impegni: le voci dello scadenziario
-- La categoria (assicurazione, utenza, imposta, abbonamento, compenso, ...): parola libera, minuscola. dettagli: la
-- descrizione lunga (descrizione resta il titolo). commessa, parcella (fattura emessa) o fattura ricevuta collegata.
ALTER TABLE impegni ADD COLUMN categoria TEXT NOT NULL DEFAULT '';
ALTER TABLE impegni ADD COLUMN dettagli TEXT NOT NULL DEFAULT '';
ALTER TABLE impegni ADD COLUMN commessa_id TEXT NOT NULL DEFAULT '' COLLATE NOCASE;
ALTER TABLE impegni ADD COLUMN fattura_id INTEGER;
ALTER TABLE impegni ADD COLUMN ricevuta_id INTEGER;
-- I dati per pagare: chi riceve, l'IBAN, la causale, il codice dell'avviso pagoPA, il link dove si paga.
ALTER TABLE impegni ADD COLUMN beneficiario TEXT NOT NULL DEFAULT '';
ALTER TABLE impegni ADD COLUMN iban TEXT NOT NULL DEFAULT '';
ALTER TABLE impegni ADD COLUMN causale TEXT NOT NULL DEFAULT '';
ALTER TABLE impegni ADD COLUMN avviso_pagopa TEXT NOT NULL DEFAULT '';
ALTER TABLE impegni ADD COLUMN link_pagamento TEXT NOT NULL DEFAULT '';
-- La quietanza: '' = non serve (o non ancora chiesta), attesa = pagato ma manca, arrivata = allegata. Separata dallo
-- stato dei soldi: una spesa puo' essere pagata con la quietanza che manca.
ALTER TABLE impegni ADD COLUMN quietanza TEXT NOT NULL DEFAULT '' CHECK (quietanza IN ('', 'attesa', 'arrivata'));
-- 30/11/2026: la quietanza e' stata chiesta (col suo promemoria)? Se una quietanza allegata viene tolta, torna attesa
-- solo se lo era; una allegata senza che nessuno la aspettasse non lascia niente da fare.
ALTER TABLE impegni ADD COLUMN quietanza_chiesta INTEGER NOT NULL DEFAULT 0 CHECK (quietanza_chiesta IN (0, 1));
CREATE INDEX impegni_ricorrenza ON impegni(ricorrenza_id, occorrenza);

-- Come si e' pagato o incassato (bonifico, pagoPA, carta, addebito, contanti, F24, assegno, altro): parola libera.
ALTER TABLE movimenti ADD COLUMN modalita TEXT NOT NULL DEFAULT '';

-- ------------------------------------------------------------------ allegati delle voci
-- Ogni voce raccoglie piu' documenti, ognuno col suo ruolo: iniziale (polizza, fattura, avviso), disposizione (l'ordine
-- di pagamento), quietanza (la prova del pagamento), altro. La disposizione e la quietanza restano documenti distinti.
-- Allegare non segna mai pagato. Un allegato tolto resta (tolto_il), come le altre cose di Wisper.
CREATE TABLE impegno_allegati (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  impegno_id INTEGER NOT NULL REFERENCES impegni(id),
  file_id TEXT NOT NULL,
  ruolo TEXT NOT NULL DEFAULT 'altro' CHECK (ruolo IN ('iniziale', 'disposizione', 'quietanza', 'altro')),
  nome TEXT NOT NULL DEFAULT '',
  nota TEXT NOT NULL DEFAULT '',
  caricato_da INTEGER,
  caricato_il TEXT,
  tolto_il TEXT
);
CREATE INDEX impegno_allegati_impegno ON impegno_allegati(impegno_id);

-- ------------------------------------------------------------------ dichiarazioni dei redditi
-- Una raccolta per dichiarazione ("Redditi PF 2027 - anno d'imposta 2026"): organizza e ritrova i documenti, non da'
-- nessun trattamento fiscale. consegnata_il: quando la raccolta e' andata al commercialista.
CREATE TABLE dichiarazioni (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  anno_imposta INTEGER NOT NULL,
  modello TEXT NOT NULL DEFAULT 'Redditi PF',
  nome TEXT NOT NULL DEFAULT '',
  note TEXT NOT NULL DEFAULT '',
  consegnata_il TEXT NOT NULL DEFAULT '',
  creato TEXT,
  modificato TEXT
);

-- Le voci (o un solo allegato di una voce) da richiamare in quella dichiarazione, anche prima di avere tutti i
-- documenti. allegato_id vuoto = tutta la voce. Una voce tolta resta (tolta_il).
CREATE TABLE dichiarazione_voci (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  dichiarazione_id INTEGER NOT NULL REFERENCES dichiarazioni(id),
  impegno_id INTEGER NOT NULL REFERENCES impegni(id),
  allegato_id INTEGER REFERENCES impegno_allegati(id),
  note TEXT NOT NULL DEFAULT '',
  da_verificare INTEGER NOT NULL DEFAULT 1 CHECK (da_verificare IN (0, 1)),
  consegnata_il TEXT NOT NULL DEFAULT '',
  -- 30/11/2026: consegnata insieme alla raccolta (se la raccolta si riapre, torna da consegnare) o segnata da sola.
  con_la_raccolta INTEGER NOT NULL DEFAULT 0 CHECK (con_la_raccolta IN (0, 1)),
  creato TEXT,
  modificato TEXT,
  tolta_il TEXT
);
CREATE INDEX dichiarazione_voci_dichiarazione ON dichiarazione_voci(dichiarazione_id);
CREATE INDEX dichiarazione_voci_impegno ON dichiarazione_voci(impegno_id);

-- ------------------------------------------------------------------ promemoria
-- tipo scadenza: "giorni" prima della scadenza della voce (0 = il giorno, negativo = dopo; ripeti_giorni: dopo la
-- scadenza si ripete finche' la voce resta aperta). Si calcola dalla scadenza di oggi: se la scadenza cambia, cambia
-- anche lui, senza doppioni (mandato_per = la scadenza per cui e' gia' partito).
-- tipo quietanza: il giorno "data" (dopo il pagamento), finche' la quietanza non arriva; si rimanda e si ripete.
-- tipo dichiarazione: il giorno "data" per preparare la raccolta, indipendente dalla scadenza e dal pagamento.
-- interno = la campanella (e il telefono), email = un'email a chi lo riceve (se il postino e' collegato).
CREATE TABLE promemoria (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  tipo TEXT NOT NULL CHECK (tipo IN ('scadenza', 'quietanza', 'dichiarazione')),
  impegno_id INTEGER REFERENCES impegni(id),
  dichiarazione_id INTEGER REFERENCES dichiarazioni(id),
  giorni INTEGER,
  data TEXT NOT NULL DEFAULT '',
  ripeti_giorni INTEGER,
  interno INTEGER NOT NULL DEFAULT 1 CHECK (interno IN (0, 1)),
  email INTEGER NOT NULL DEFAULT 0 CHECK (email IN (0, 1)),
  utente_id INTEGER,
  stato TEXT NOT NULL DEFAULT 'attivo' CHECK (stato IN ('attivo', 'chiuso')),
  mandato_per TEXT NOT NULL DEFAULT '',
  ultimo_il TEXT NOT NULL DEFAULT '',
  volte INTEGER NOT NULL DEFAULT 0,
  chiuso_il TEXT NOT NULL DEFAULT '',
  nota TEXT NOT NULL DEFAULT '',
  creato TEXT,
  modificato TEXT
);
CREATE INDEX promemoria_impegno ON promemoria(impegno_id, stato);
CREATE INDEX promemoria_dichiarazione ON promemoria(dichiarazione_id, stato);
CREATE INDEX promemoria_stato ON promemoria(stato);

-- ------------------------------------------------------------------ file: il tipo "impegno" (gli allegati delle voci)
-- Come la 014 (il tipo "servizio"): la tabella si rifa' identica, con un tipo in piu'.
CREATE TABLE file_nuova (
  id TEXT PRIMARY KEY,
  nome TEXT NOT NULL DEFAULT '',
  mime TEXT NOT NULL DEFAULT '',
  byte INTEGER,
  sha256 TEXT,
  percorso TEXT,
  tipo TEXT NOT NULL CHECK (tipo IN ('spesa', 'firma', 'firmaTecnico', 'documento', 'attivita', 'preventivo', 'fattura', 'ricevuta',
    'ticket', 'caricato', 'inviato', 'guasto', 'km', 'firma_consegna', 'portale', 'logo', 'servizio', 'impegno')),
  rapportino_id TEXT REFERENCES rapportini(id),
  commessa_id TEXT,
  id_client TEXT,
  drive_url TEXT,
  creato TEXT NOT NULL,
  cestinato TEXT,
  attivita_id INTEGER,
  preventivo_id INTEGER,
  spesa_id INTEGER,
  fattura_id INTEGER,
  ricevuta_id INTEGER,
  documento_id INTEGER,
  versione_id INTEGER,
  ticket_id INTEGER,
  fuori_il TEXT NOT NULL DEFAULT '',
  fuori_no TEXT NOT NULL DEFAULT '',
  caricato_da INTEGER,
  svuotato TEXT,
  manutenzione_id INTEGER,
  lettura_id INTEGER,
  consegna_id INTEGER,
  assegnazione_id INTEGER,
  caricamento_id INTEGER
);
INSERT INTO file_nuova (id, nome, mime, byte, sha256, percorso, tipo, rapportino_id, commessa_id, id_client, drive_url, creato, cestinato,
    attivita_id, preventivo_id, spesa_id, fattura_id, ricevuta_id, documento_id, versione_id, ticket_id, fuori_il, fuori_no, caricato_da, svuotato,
    manutenzione_id, lettura_id, consegna_id, assegnazione_id, caricamento_id)
  SELECT id, nome, mime, byte, sha256, percorso, tipo, rapportino_id, commessa_id, id_client, drive_url, creato, cestinato,
    attivita_id, preventivo_id, spesa_id, fattura_id, ricevuta_id, documento_id, versione_id, ticket_id, fuori_il, fuori_no, caricato_da, svuotato,
    manutenzione_id, lettura_id, consegna_id, assegnazione_id, caricamento_id FROM file ORDER BY rowid;
DROP TABLE file;
ALTER TABLE file_nuova RENAME TO file;
CREATE INDEX file_rapportino ON file(rapportino_id, tipo);
CREATE INDEX file_commessa ON file(commessa_id);
CREATE INDEX file_attivita ON file(attivita_id);
CREATE INDEX file_preventivo ON file(preventivo_id);
CREATE INDEX file_spesa ON file(spesa_id);
CREATE INDEX file_fattura ON file(fattura_id);
CREATE INDEX file_ricevuta ON file(ricevuta_id);
CREATE INDEX file_documento ON file(documento_id);
CREATE INDEX file_ticket ON file(ticket_id);
CREATE INDEX file_fuori ON file(fuori_il, fuori_no);
CREATE INDEX file_sha ON file(sha256);
CREATE INDEX file_manutenzione ON file(manutenzione_id);
-- La lettura dei km (fase 6): l'indice cambia nome perche' "file_lettura" ora e' la tabella della ricerca (§12.4).
CREATE INDEX file_lettura_km ON file(lettura_id);
CREATE INDEX file_consegna ON file(consegna_id);
CREATE INDEX file_assegnazione ON file(assegnazione_id);
CREATE INDEX file_caricamento ON file(caricamento_id);
