-- Invoice (02/12/2026, docs/gestionale/invoice.md): le righe del lavoro, le notifiche dello SDI, gli acquisti dalla PEC.
-- Andrea: nel rapportino le "Righe dettaglio" basate sui Servizi e prodotti, con "Tutto ciò che ha un prezzo"; la voce
-- Invoice coi sottomenu, la colonna SdI con le notifiche; gli acquisti "Per ora dalla PEC, da sola".
-- Non cambia niente di quello che c'e': aggiunge colonne con un valore di base e tabelle nuove. Le righe dei lavori di
-- prima le scrive 017-invoice.js.

-- ------------------------------------------------------------------ le righe del lavoro (§1)
-- JSON: [{id, idServizio, codice, nome, quantita, unita, prezzo, sconto, aliquota, attivita, genere, importo, conIva}].
-- Le colonne di sempre (ore_lavoro, km, compenso_ore, rimborso_km, importo_indennita, totale...) si rifanno da qui.
ALTER TABLE rapportini ADD COLUMN righe TEXT NOT NULL DEFAULT '';

INSERT OR IGNORE INTO impostazioni (chiave, valore, descrizione) VALUES
  ('ATTIVITA_ATECO', '[]', 'Le attività dello studio (codice ATECO e descrizione): la prima va nelle righe dei lavori.');

-- ------------------------------------------------------------------ le notifiche dello SDI (§4)
-- Una riga per messaggio dello SDI. chiave: l'impronta del file (lo stesso file due volte non fa due righe).
-- codice: RC MC NS NE DT AT SE (vendite), RIC (una fattura d'acquisto ricevuta); esito: EC01 / EC02 per NE.
CREATE TABLE notifiche_sdi (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  chiave TEXT UNIQUE,
  codice TEXT NOT NULL,
  esito TEXT NOT NULL DEFAULT '',
  verso TEXT NOT NULL DEFAULT 'vendita' CHECK (verso IN ('vendita', 'acquisto')),
  fattura_id INTEGER REFERENCES fatture(id),
  ricevuta_id INTEGER REFERENCES fatture_ricevute(id),
  nome_file_fattura TEXT NOT NULL DEFAULT '',
  identificativo_sdi TEXT NOT NULL DEFAULT '',
  quando TEXT NOT NULL DEFAULT '',
  testo TEXT NOT NULL DEFAULT '',
  file_id TEXT,
  origine TEXT NOT NULL DEFAULT 'xml' CHECK (origine IN ('xml', 'pec')),
  creato TEXT NOT NULL DEFAULT ''
);
CREATE INDEX notifiche_sdi_fattura ON notifiche_sdi(fattura_id);
CREATE INDEX notifiche_sdi_ricevuta ON notifiche_sdi(ricevuta_id);
CREATE INDEX notifiche_sdi_nome ON notifiche_sdi(nome_file_fattura);

-- ------------------------------------------------------------------ acquisti dalla PEC (§5)
-- Da dove e' arrivata una fattura ricevuta ('pec', '' = come prima) e quando.
ALTER TABLE fatture_ricevute ADD COLUMN arrivata_da TEXT NOT NULL DEFAULT '';
ALTER TABLE fatture_ricevute ADD COLUMN arrivata_il TEXT NOT NULL DEFAULT '';

-- La casella PEC: una riga sola. La password NON sta qui: solo nel file pec-accesso della cartella dei dati.
CREATE TABLE pec (
  id INTEGER PRIMARY KEY CHECK (id = 1),
  acceso INTEGER NOT NULL DEFAULT 0,
  indirizzo TEXT NOT NULL DEFAULT '',
  server TEXT NOT NULL DEFAULT '',
  porta INTEGER NOT NULL DEFAULT 993,
  uidvalidity TEXT NOT NULL DEFAULT '',
  ultimo_uid INTEGER NOT NULL DEFAULT 0,
  ultimo_giro TEXT NOT NULL DEFAULT '',
  esito TEXT NOT NULL DEFAULT '',
  errore TEXT NOT NULL DEFAULT '',
  nuove INTEGER NOT NULL DEFAULT 0,
  nuove_totale INTEGER NOT NULL DEFAULT 0,
  fermo_fino_a TEXT NOT NULL DEFAULT '',
  modificato TEXT NOT NULL DEFAULT ''
);
INSERT INTO pec (id) VALUES (1);
