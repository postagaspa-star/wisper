-- Fiscalita' (30/11/2026, docs/gestionale/fiscalita.md). Manuel: "le Quietanze in un sistema a parte dalle banche";
-- Andrea: "una sezione per la Dichiarazione dei Redditi a parte". Le spese dello scadenziario (1.6.0) escono da Banche
-- e diventano Spese personali e Pagamenti e tasse, coi campi della mappa di Manuel; si pagano con una data, senza
-- conto e senza movimento; la dichiarazione dei redditi diventa una pagina per anno con le sue nove parti.
-- Niente di quello che c'e' cambia: colonne nuove con un valore di base e tabelle nuove. Le righe di prima le sistema
-- 016-fiscalita.js.

-- ------------------------------------------------------------------ impegni: la sezione e i campi della mappa
-- sezione: spese (Spese personali), tasse (Pagamenti e tasse), '' (un'entrata: resta di Banche).
ALTER TABLE impegni ADD COLUMN sezione TEXT NOT NULL DEFAULT '' CHECK (sezione IN ('', 'spese', 'tasse'));
-- L'anno di riferimento (l'anno dei redditi: decide in quale dichiarazione entra la voce). Vuoto per le entrate.
ALTER TABLE impegni ADD COLUMN anno_riferimento INTEGER;
-- La tipologia dentro la categoria ("III trimestre", "IMU saldo"; libera per le spese personali).
ALTER TABLE impegni ADD COLUMN tipologia TEXT NOT NULL DEFAULT '';
ALTER TABLE impegni ADD COLUMN data_documento TEXT NOT NULL DEFAULT '';
-- Pagata senza la banca: quanto e quando. Vuoto = non pagata cosi' (i movimenti abbinati di prima restano e contano).
ALTER TABLE impegni ADD COLUMN pagato_fuori REAL;
ALTER TABLE impegni ADD COLUMN pagato_fuori_il TEXT NOT NULL DEFAULT '';
-- "La quietanza non serve": una tassa pagata la aspetta finche' non lo si dice.
ALTER TABLE impegni ADD COLUMN quietanza_non_serve INTEGER NOT NULL DEFAULT 0 CHECK (quietanza_non_serve IN (0, 1));
CREATE INDEX impegni_sezione ON impegni(sezione, anno_riferimento);

-- ------------------------------------------------------------------ le parti della dichiarazione dei redditi
-- Dati generali, Altri dati, Altri redditi, Immobili, Crediti imposta: per ognuna note per il commercialista, uno
-- stato ('' = da fare, fatto, non_serve = non mi riguarda) e i suoi documenti. Wisper raccoglie, non interpreta.
CREATE TABLE dichiarazione_parti (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  dichiarazione_id INTEGER NOT NULL REFERENCES dichiarazioni(id),
  parte TEXT NOT NULL CHECK (parte IN ('generali', 'altri_dati', 'altri_redditi', 'immobili', 'crediti')),
  note TEXT NOT NULL DEFAULT '',
  stato TEXT NOT NULL DEFAULT '' CHECK (stato IN ('', 'fatto', 'non_serve')),
  creato TEXT,
  modificato TEXT,
  UNIQUE (dichiarazione_id, parte)
);

-- I documenti di una parte (i file sono del tipo "impegno", come gli allegati delle voci). Uno tolto resta (tolto_il).
CREATE TABLE dichiarazione_allegati (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  dichiarazione_id INTEGER NOT NULL REFERENCES dichiarazioni(id),
  parte TEXT NOT NULL CHECK (parte IN ('generali', 'altri_dati', 'altri_redditi', 'immobili', 'crediti')),
  file_id TEXT NOT NULL,
  nome TEXT NOT NULL DEFAULT '',
  nota TEXT NOT NULL DEFAULT '',
  caricato_da INTEGER,
  caricato_il TEXT,
  tolto_il TEXT
);
CREATE INDEX dichiarazione_allegati_dichiarazione ON dichiarazione_allegati(dichiarazione_id, parte);
