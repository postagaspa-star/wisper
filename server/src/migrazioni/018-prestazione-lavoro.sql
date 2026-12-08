-- La prestazione del lavoro (08/12/2026, Andrea: "nei rapportini sotto ai progetti bisogna aggiungere con lo stesso stile
-- e modo di interagire la possibilita' di scegliere la prestazione a cui si riferisce il rapportino, con la possibilita'
-- anche di crearne una nuova sul momento"). docs/gestionale/rapportino-lavori.md §10.
-- Non cambia niente di quello che c'e': due colonne vuote nei lavori e una nelle prestazioni.

-- La prestazione della commessa a cui si riferisce il lavoro, e il suo nome com'era quando il lavoro e' stato scritto
-- (come la colonna progetto col codice). Niente vincolo: una prestazione tolta dalla commessa lascia il nome.
ALTER TABLE rapportini ADD COLUMN id_prestazione INTEGER;
ALTER TABLE rapportini ADD COLUMN prestazione TEXT NOT NULL DEFAULT '';

-- La prestazione nata col rapportino di una commessa nuova (sul telefono anche senza rete): l'id che le ha dato l'app,
-- per non crearla due volte se il rapportino arriva di nuovo.
ALTER TABLE prestazioni ADD COLUMN id_locale TEXT;
CREATE UNIQUE INDEX prestazioni_id_locale ON prestazioni(id_locale) WHERE id_locale IS NOT NULL;
