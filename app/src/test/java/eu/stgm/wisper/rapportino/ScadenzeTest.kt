package eu.stgm.wisper.rapportino

import eu.stgm.wisper.rapportino.RegoleScadenze.Filtro
import eu.stgm.wisper.rapportino.RegoleScadenze.Giallo
import eu.stgm.wisper.rapportino.RegoleScadenze.Ripeti
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Le regole dello scadenziario di spese ed entrate (scadenziario.md): i gruppi dell'elenco, i segnali della riga,
 * il pulsante giallo della scheda, come si legge la ripetizione, i controlli dei dati per pagare, i promemoria e
 * le raccolte per la dichiarazione. Solo dati inventati.
 */
class ScadenzeTest {
    private val oggi = LocalDate.of(2026, 11, 30)

    private fun voce(
        id: String, scadenza: String, importo: Double? = 100.0, entrata: Boolean = false, pagato: Double = 0.0, quietanza: String = "", proposta: Boolean = false,
        statoDocumenti: String = "nessuno", categoria: String = "", tipo: String = "altro",
    ): VoceScadenza {
        val resta = importo?.let { (it - pagato).coerceAtLeast(0.0) }
        val stato = when {
            importo != null && resta == 0.0 -> "pagato"
            pagato > 0 -> "in_parte"
            else -> "aperto"
        }
        val scaduto = stato != "pagato" && scadenza < oggi.toString()
        return VoceScadenza(
            id = id, tipo = tipo, verso = if (entrata) "entrata" else "uscita", descrizione = "Voce $id", scadenza = scadenza, importo = importo, importoDaScrivere = importo == null,
            proposta = proposta, pagato = pagato, daPagare = resta, stato = stato, scaduto = scaduto,
            statoVisto = when {
                stato == "pagato" -> if (entrata) "Incassato" else "Pagato"
                proposta -> "Proposta"
                scaduto -> "Scaduto"
                stato == "in_parte" -> if (entrata) "Incassato in parte" else "Pagato in parte"
                else -> if (entrata) "Da incassare" else "Da pagare"
            },
            quietanza = quietanza, statoDocumenti = if (quietanza == "attesa") "mancano" else statoDocumenti,
            statoDocumentiVisto = if (quietanza == "attesa") (if (entrata) "Manca riscontro dell'incasso" else "Manca quietanza") else "",
            categoria = categoria, categoriaNome = categoria.replaceFirstChar { it.uppercase() }, puoScrivere = true,
        )
    }

    // ---------------------------------------------------------------- leggere quello che manda il server

    @Test
    fun `una voce come la manda il server`() {
        val v = VoceScadenza.daJson(JSONObject("""{"id":51,"tipo":"altro","verso":"uscita","descrizione":"Polizza RC professionale","scadenza":"2026-12-15",
            "importo":null,"importoDaScrivere":true,"idConto":null,"conto":"","idSoggetto":"F009","soggetto":"Assicurazioni Esempio Spa","idRicorrenza":7,
            "ricorrenza":{"regola":"anni","ogni":1,"inizio":"2026-12-15","fine":""},"ripete":"ogni anno","proposta":false,"pagato":0,"daPagare":null,
            "stato":"aperto","statoVisto":"Da pagare","scaduto":false,"giorniScaduto":0,"annullato":false,"note":"","puoScrivere":true,
            "categoria":"assicurazione","categoriaNome":"Assicurazione","idFattura":null,"fattura":"","idRicevuta":null,"iban":"IT60X0542811101000000123456",
            "quietanza":"","quantiAllegati":0,"statoDocumenti":"nessuno","statoDocumentiVisto":"Nessun documento","promemoriaAttivi":2,
            "prossimoPromemoria":"2026-11-30","dichiarazioni":[{"idVoce":3,"idDichiarazione":1,"nome":"Redditi PF 2027","idAllegato":null,"consegnata":false}],"soldiDi":""}"""))
        assertEquals("51", v.id)
        assertNull(v.importo)
        assertTrue(v.importoDaScrivere)
        assertNull(v.daPagare)
        assertEquals("", v.idFattura)
        assertEquals("7", v.idRicorrenza)
        assertTrue(v.inSerie)
        assertEquals(RicorrenzaImpegno("anni", 1, ""), v.ricorrenza)
        assertTrue(v.aperta)
        assertFalse(v.entrata)
        assertEquals(listOf(RichiamoVoce("3", "1", "Redditi PF 2027", "", false)), v.dichiarazioni)
        assertEquals("da scrivere", RegoleScadenze.importoRiga(v))
    }

    @Test
    fun `la scheda, l'elenco e la raccolta come li manda il server`() {
        val scheda = SchedaVoce.daJson(JSONObject("""{"ok":true,"impegno":{"id":8,"verso":"entrata","descrizione":"Parcella 12","scadenza":"2026-12-01","importo":500,
            "pagato":200,"daPagare":300,"stato":"in_parte","statoVisto":"Incassato in parte","idFattura":12,"fattura":"12/2026","soldiDi":"fattura","quietanza":"attesa"},
            "pagamenti":[{"id":4,"data":"2026-11-20","importo":900,"abbinato":200,"conto":"Conto studio","modalita":"bonifico","livello":"verificato","descrizione":"Incasso"}],
            "allegati":[{"id":2,"idFile":"F-1","ruolo":"quietanza","ruoloNome":"Riscontro dell'incasso","nome":"contabile.pdf","mime":"application/pdf","byte":1200,"nota":"","caricatoIl":"2026-11-21T10:00:00"}],
            "promemoria":[{"id":1,"tipo":"scadenza","giorni":7,"data":"","ripetiGiorni":null,"interno":true,"email":false,"stato":"attivo","prossimo":"2026-11-24","frase":"7 giorni prima"},
              {"id":2,"tipo":"quietanza","giorni":0,"data":"2026-12-05","ripetiGiorni":7,"interno":true,"email":true,"stato":"attivo","prossimo":"2026-12-05","frase":"Quietanza: il 05/12/2026, poi ogni 7 giorni"},
              {"id":3,"tipo":"quietanza","giorni":0,"data":"2026-11-01","ripetiGiorni":null,"interno":true,"email":false,"stato":"chiuso","prossimo":"","frase":""}],
            "dichiarazioni":[],"serie":[{"id":7,"scadenza":"2026-11-01","importo":500,"statoVisto":"Incassato","stato":"pagato","quantiAllegati":1,"questa":false},
              {"id":8,"scadenza":"2026-12-01","importo":500,"statoVisto":"Incassato in parte","stato":"in_parte","quantiAllegati":1,"questa":true}],
            "proposte":{"categorie":["affitto","utenza"]}}"""))
        assertTrue(scheda.voce.entrata)
        // Di un movimento più grande conta la parte abbinata alla voce.
        assertEquals(200.0, scheda.pagamenti.single().importo!!, 0.0)
        assertTrue(scheda.pagamenti.single().verificato)
        assertEquals(1200L, scheda.allegati.single().byte)
        assertEquals(listOf(7), scheda.promemoriaScadenza.map { it.giorni })
        assertEquals("2", scheda.promemoriaQuietanza!!.id)
        assertEquals(7, scheda.promemoriaQuietanza!!.ripetiGiorni)
        assertEquals(listOf(false, true), scheda.serie.map { it.questa })
        assertEquals(listOf("affitto", "utenza"), scheda.categorie)
        assertEquals("Manca il riscontro dell'incasso · promemoria il 05/12, poi ogni 7 giorni", RegoleScadenze.fraseQuietanzaAttesa(scheda.voce, scheda.promemoriaQuietanza))

        val elenco = ElencoVoci.daJson(JSONObject("""{"ok":true,"oggi":"2026-11-30","segmento":"aperte","conteggi":{"aperte":4,"inArrivo":2,"daPagare":3,"daIncassare":1,
            "scadute":1,"quietanze":1,"dichiarazione":2,"proposte":0},"voci":[{"id":1,"descrizione":"Affitto","scadenza":"2026-12-01","importo":850}],"categorie":["affitto"]}"""))
        assertEquals(ConteggiVoci(aperte = 4, daPagare = 3, daIncassare = 1, scadute = 1, quietanze = 1, dichiarazione = 2, proposte = 0), elenco.conteggi)
        assertEquals("Affitto", elenco.voci.single().descrizione)

        val raccolta = SchedaRaccolta.daJson(JSONObject("""{"ok":true,"dichiarazione":{"id":1,"annoImposta":2026,"nome":"Redditi PF 2027 – anno d'imposta 2026","consegnata":false,
            "consegnataIl":"","voci":2,"complete":1,"mancano":1,"daVerificare":1,"prossimoPromemoria":"2027-05-10"},
            "voci":[{"id":3,"idDichiarazione":1,"idImpegno":51,"idAllegato":null,"voce":{"id":51,"descrizione":"Polizza RC professionale","categoriaNome":"Assicurazione",
              "soggetto":"Assicurazioni Esempio Spa","verso":"uscita","scadenza":"2026-11-24","importo":640,"statoVisto":"Pagato"},"allegati":[],"note":"","daVerificare":true,
              "consegnata":false,"completa":false,"mancano":["Quietanza","Nessun documento allegato"],"statoRaccolta":"Mancano documenti"}],
            "promemoria":[{"id":9,"tipo":"dichiarazione","data":"2027-05-10","stato":"attivo","prossimo":"2027-05-10","frase":"Dichiarazione: il 10/05/2027"}]}"""))
        assertEquals(2026, raccolta.raccolta.annoImposta)
        assertEquals("51", raccolta.voci.single().idImpegno)
        assertEquals(listOf("Quietanza", "Nessun documento allegato"), raccolta.voci.single().mancano)
        assertEquals("9", raccolta.promemoriaAttivo!!.id)
        assertEquals("Manca: quietanza, nessun documento allegato", RegoleScadenze.documentiVoceRaccolta(raccolta.voci.single()))
        assertEquals("Assicurazione · Assicurazioni Esempio Spa · 24/11/2026", RegoleScadenze.sottoVoceRaccolta(raccolta.voci.single()))
    }

    // ---------------------------------------------------------------- l'elenco

    @Test
    fun `i gruppi dell'elenco, scadute con quanto resta, la settimana fino a sette giorni, poi più avanti`() {
        val voci = listOf(
            voce("scaduta", "2026-11-28", 300.0),
            voce("in-parte", "2026-11-29", 500.0, pagato = 200.0),
            voce("oggi", "2026-11-30"),
            voce("fra-7", "2026-12-07"),
            voce("fra-8", "2026-12-08"),
            voce("senza-importo", "2027-01-15", importo = null),
            voce("quietanza", "2026-11-24", 640.0, pagato = 640.0, quietanza = "attesa"),
            voce("chiusa", "2026-11-10", 80.0, pagato = 80.0),
        )
        val g = RegoleScadenze.gruppi(voci, oggi)
        assertEquals(listOf("scadute", "settimana", "documenti", "avanti", "chiuse"), g.map { it.chiave })
        assertEquals(listOf("Scadute", "Questa settimana", "Documenti da caricare", "Più avanti", "Chiuse"), g.map { it.titolo })
        assertEquals(listOf("scaduta", "in-parte"), g[0].voci.map { it.id })
        // Il totale è quello che resta: 300 + (500 − 200).
        assertEquals("600,00 €", g[0].totale)
        assertTrue(g[0].rosso)
        assertEquals(listOf("oggi", "fra-7"), g[1].voci.map { it.id })
        assertEquals(listOf("quietanza"), g[2].voci.map { it.id })
        assertEquals(listOf("fra-8", "senza-importo"), g[3].voci.map { it.id })
        assertEquals(listOf("chiusa"), g[4].voci.map { it.id })
        assertTrue(g.drop(1).all { !it.rosso && it.totale.isEmpty() })
        // I gruppi vuoti non ci sono.
        assertEquals(listOf("avanti"), RegoleScadenze.gruppi(listOf(voce("a", "2027-03-01")), oggi).map { it.chiave })
        assertTrue(RegoleScadenze.gruppi(emptyList(), oggi).isEmpty())
        // I gruppi lunghi si accorciano (Più avanti a dieci, Chiuse a venti), gli altri mai; cercando si vede tutto.
        assertEquals(listOf(null, null, null, 10, 20), g.map { RegoleScadenze.inVista(it.chiave) })
        assertTrue(g.all { RegoleScadenze.inVista(it.chiave, cercando = true) == null })
    }

    @Test
    fun `nel totale spese ed entrate non si sommano fra loro`() {
        val spesa = voce("s", "2026-11-20", 1240.0)
        val entrata = voce("e", "2026-11-21", 500.0, entrata = true)
        assertEquals("1.240,00 €", RegoleScadenze.totale(listOf(spesa)))
        assertEquals("+ 500,00 €", RegoleScadenze.totale(listOf(entrata)))
        assertEquals("da pagare 1.240,00 € · da incassare 500,00 €", RegoleScadenze.totale(listOf(spesa, entrata)))
        assertEquals("1.240,00 €", RegoleScadenze.totale(listOf(spesa, voce("x", "2026-11-22", importo = null))))
        assertEquals("", RegoleScadenze.totale(emptyList()))
    }

    @Test
    fun `le pillole dei filtri coi conteggi, le proposte solo se ci sono`() {
        val c = ConteggiVoci(aperte = 6, daPagare = 4, daIncassare = 0, scadute = 1, quietanze = 2, dichiarazione = 0, proposte = 0)
        assertEquals(
            listOf("Aperte", "Scadute · 1", "Da pagare · 4", "Da incassare", "Quietanze · 2", "Dichiarazione", "Tutte"),
            RegoleScadenze.pillole(c).map { it.second },
        )
        assertEquals(Filtro.APERTE, RegoleScadenze.pillole(c).first().first)
        val conProposte = RegoleScadenze.pillole(c.copy(proposte = 3))
        assertEquals(Filtro.PROPOSTE to "Proposte di Wisper · 3", conProposte.last())
        // Arrivati dal collegamento "proposte" quando nel frattempo sono state confermate: la pillola resta, senza numero.
        assertEquals(Filtro.PROPOSTE to "Proposte di Wisper", RegoleScadenze.pillole(c, Filtro.PROPOSTE).last())
        assertEquals(listOf("aperte", "scadute", "daPagare", "daIncassare", "quietanze", "dichiarazione", "tutte", "proposte"), Filtro.entries.map { it.segmento })
        assertEquals("Niente di aperto.", RegoleScadenze.vuoto(Filtro.APERTE))
        assertEquals("Nessuna voce.", RegoleScadenze.vuoto(Filtro.TUTTE))
        assertEquals("Niente qui.", RegoleScadenze.vuoto(Filtro.QUIETANZE))
    }

    @Test
    fun `la riga, sotto il titolo e a destra`() {
        val bolletta = voce("b", "2026-12-15", 142.3, categoria = "utenza").copy(ripete = "ogni mese")
        assertEquals("15/12 · Utenza · ogni mese", RegoleScadenze.sottoRiga(bolletta, oggi))
        assertEquals("142,30 €", RegoleScadenze.importoRiga(bolletta))
        // Un altro anno si dice; senza categoria il soggetto, poi il tipo.
        assertEquals("15/01/27 · Luce e Gas Esempio Spa", RegoleScadenze.sottoRiga(voce("x", "2027-01-15").copy(soggetto = "Luce e Gas Esempio Spa"), oggi))
        assertEquals("16/12 · F24", RegoleScadenze.sottoRiga(voce("f", "2026-12-16", tipo = "f24"), oggi))
        assertEquals("+ 1.200,00 €", RegoleScadenze.importoRiga(voce("e", "2026-12-01", 1200.0, entrata = true)))
        assertEquals("da scrivere", RegoleScadenze.importoRiga(voce("n", "2026-12-01", importo = null)))
    }

    @Test
    fun `i segnali della riga, i soldi sempre, i documenti solo se mancano`() {
        // Aperta, niente documenti: solo i soldi, blu.
        assertEquals(listOf(Segnale("Da pagare", ColoreStato.BLU)), RegoleScadenze.segnaliRiga(voce("a", "2026-12-10")))
        assertEquals(listOf(Segnale("Da incassare", ColoreStato.BLU)), RegoleScadenze.segnaliRiga(voce("e", "2026-12-10", entrata = true)))
        // Documenti completi: nella riga non si dicono.
        assertEquals(1, RegoleScadenze.segnaliRiga(voce("c", "2026-12-10", statoDocumenti = "completi")).size)
        // Scaduta: rosso.
        assertEquals(Segnale("Scaduto", ColoreStato.ROSSO), RegoleScadenze.segnaliRiga(voce("s", "2026-11-20")).first())
        assertEquals(Segnale("Pagato in parte", ColoreStato.AMBRA), RegoleScadenze.segnaleSoldi(voce("p", "2026-12-20", 500.0, pagato = 100.0)))
        // Pagata, ma la quietanza manca: verde i soldi, rosso i documenti. Due cose separate.
        val polizza = voce("q", "2026-11-24", 640.0, pagato = 640.0, quietanza = "attesa")
        assertEquals(listOf(Segnale("Pagato", ColoreStato.VERDE), Segnale("Manca quietanza", ColoreStato.ROSSO)), RegoleScadenze.segnaliRiga(polizza))
        assertEquals(
            listOf(Segnale("Incassato", ColoreStato.VERDE), Segnale("Manca riscontro dell'incasso", ColoreStato.ROSSO)),
            RegoleScadenze.segnaliRiga(voce("r", "2026-11-24", 640.0, entrata = true, pagato = 640.0, quietanza = "attesa")),
        )
        // Una proposta di Wisper si chiama Proposta finché resta aperta.
        assertEquals(Segnale("Proposta", ColoreStato.AMBRA), RegoleScadenze.segnaleSoldi(voce("w", "2026-12-16", proposta = true)))
        assertEquals(Segnale("Proposta", ColoreStato.AMBRA), RegoleScadenze.segnaleSoldi(voce("w", "2026-12-16", proposta = true).copy(statoVisto = "Da pagare")))
        // Nella scheda tutti e due, sempre.
        assertEquals(listOf(Segnale("Da pagare", ColoreStato.BLU), Segnale("Nessun documento", ColoreStato.GRIGIO)), RegoleScadenze.segnaliScheda(voce("a", "2026-12-10")))
        assertEquals(
            Segnale("2 documenti", ColoreStato.VERDE),
            RegoleScadenze.segnaliScheda(voce("c", "2026-12-10", statoDocumenti = "completi").copy(statoDocumentiVisto = "2 documenti"))[1],
        )
    }

    // ---------------------------------------------------------------- la scheda

    @Test
    fun `il pulsante giallo della scheda, uno solo o nessuno`() {
        val aperta = voce("a", "2026-12-10")
        val entrata = voce("e", "2026-12-10", entrata = true)
        val inParte = voce("p", "2026-12-10", 500.0, pagato = 100.0)
        val conQuietanza = voce("q", "2026-11-24", 640.0, pagato = 640.0, quietanza = "attesa")
        val incassataConRiscontro = voce("r", "2026-11-24", 640.0, entrata = true, pagato = 640.0, quietanza = "attesa")
        val chiusa = voce("c", "2026-11-10", 80.0, pagato = 80.0)

        assertEquals(Giallo.PAGA, RegoleScadenze.giallo(aperta, true))
        assertEquals("Registra il pagamento", RegoleScadenze.testoGiallo(aperta, Giallo.PAGA))
        assertEquals("Registra l'incasso", RegoleScadenze.testoGiallo(entrata, RegoleScadenze.giallo(entrata, true)))
        assertEquals(Giallo.PAGA, RegoleScadenze.giallo(inParte, true))
        // Aperta e con la quietanza attesa (pagata in parte): prima si finisce di pagare.
        assertEquals(Giallo.PAGA, RegoleScadenze.giallo(inParte.copy(quietanza = "attesa"), true))
        assertEquals(Giallo.QUIETANZA, RegoleScadenze.giallo(conQuietanza, true))
        assertEquals("Allega la quietanza", RegoleScadenze.testoGiallo(conQuietanza, Giallo.QUIETANZA))
        assertEquals("Allega il riscontro", RegoleScadenze.testoGiallo(incassataConRiscontro, RegoleScadenze.giallo(incassataConRiscontro, true)))
        assertEquals(Giallo.NIENTE, RegoleScadenze.giallo(chiusa, true))
        assertEquals("", RegoleScadenze.testoGiallo(chiusa, Giallo.NIENTE))
        // Chi non scrive non ha gialli; una voce annullata nemmeno.
        assertEquals(Giallo.NIENTE, RegoleScadenze.giallo(aperta, false))
        assertEquals(Giallo.NIENTE, RegoleScadenze.giallo(conQuietanza, false))
        assertEquals(Giallo.NIENTE, RegoleScadenze.giallo(aperta.copy(annullato = true, stato = "annullato"), true))
    }

    @Test
    fun `le parole di un'entrata, la quietanza è il riscontro dell'incasso`() {
        assertEquals("quietanza", RegoleScadenze.nomeQuietanza(false))
        assertEquals("riscontro dell'incasso", RegoleScadenze.nomeQuietanza(true))
        assertEquals("Manca la quietanza", RegoleScadenze.mancaQuietanza(false))
        assertEquals("Manca il riscontro dell'incasso", RegoleScadenze.mancaQuietanza(true))
        assertEquals("Aspetto la quietanza", RegoleScadenze.aspettoQuietanza(false))
        assertEquals("Aspetto il riscontro dell'incasso (contabile, ricevuta)", RegoleScadenze.aspettoQuietanza(true))
        assertEquals("Pagamenti", RegoleScadenze.titoloPagamenti(voce("a", "2026-12-10")))
        assertEquals("Incassi", RegoleScadenze.titoloPagamenti(voce("a", "2026-12-10", entrata = true)))
        assertEquals("Quietanza", RegoleScadenze.nomeRuolo("quietanza", false))
        assertEquals("Riscontro dell'incasso", RegoleScadenze.nomeRuolo("quietanza", true))
        assertEquals(listOf("iniziale", "disposizione", "quietanza", "altro"), RegoleScadenze.ruoli(false).map { it.first })
        assertEquals("Manca la quietanza", RegoleScadenze.fraseQuietanzaAttesa(voce("q", "2026-11-24", 640.0, pagato = 640.0, quietanza = "attesa"), null))
    }

    @Test
    fun `togliere, da dove vengono i soldi e la riga della testata`() {
        assertTrue(RegoleScadenze.puoTogliere(voce("a", "2026-12-10")))
        assertFalse("coi soldi registrati prima si annulla il pagamento", RegoleScadenze.puoTogliere(voce("p", "2026-12-10", 500.0, pagato = 100.0)))
        val collegata = voce("f", "2026-12-10", 500.0, entrata = true, pagato = 200.0).copy(soldiDi = "fattura", fattura = "12/2026", idFattura = "12")
        assertTrue("i soldi sono della parcella: la voce si può togliere", RegoleScadenze.puoTogliere(collegata))
        assertEquals("i soldi sono quelli della parcella 12/2026", RegoleScadenze.fraseSoldiDi(collegata))
        assertEquals("i soldi sono quelli della fattura ricevuta A/233 · Materiale Elettrico Esempio Srl",
            RegoleScadenze.fraseSoldiDi(voce("r", "2026-12-10").copy(soldiDi = "ricevuta", ricevuta = "A/233 · Materiale Elettrico Esempio Srl")))
        assertEquals("", RegoleScadenze.fraseSoldiDi(voce("a", "2026-12-10")))
        assertEquals(
            "F24 · Imposta · ogni 3 mesi · codice 6033",
            RegoleScadenze.rigaTestata(voce("i", "2026-12-16", categoria = "imposta", tipo = "f24").copy(ripete = "ogni 3 mesi", codice = "6033")),
        )
        assertEquals("", RegoleScadenze.rigaTestata(voce("a", "2026-12-10")))
    }

    @Test
    fun `la frase della scadenza in testa alla scheda, il ritardo solo se è ancora aperta`() {
        assertEquals("Scade martedì 15 dicembre", RegoleScadenze.fraseScadenza(voce("a", "2026-12-15"), oggi))
        assertEquals("Scade lunedì 30 novembre", RegoleScadenze.fraseScadenza(voce("o", "2026-11-30"), oggi))
        assertEquals("Scade venerdì 15 gennaio 2027", RegoleScadenze.fraseScadenza(voce("n", "2027-01-15"), oggi))
        assertEquals("Scadeva venerdì 27 novembre · scaduta da 3 giorni", RegoleScadenze.fraseScadenza(voce("s", "2026-11-27").copy(giorniScaduto = 3), oggi))
        assertEquals("Scadeva domenica 29 novembre · scaduta da 1 giorno", RegoleScadenze.fraseScadenza(voce("i", "2026-11-29").copy(giorniScaduto = 1), oggi))
        assertEquals("pagata: niente ritardo", "Scadeva venerdì 27 novembre", RegoleScadenze.fraseScadenza(voce("p", "2026-11-27", 100.0, pagato = 100.0), oggi))
    }

    // ---------------------------------------------------------------- registrare un pagamento, allegare

    @Test
    fun `registrare un pagamento, come si paga e la quietanza già spuntata`() {
        assertEquals(listOf("Bonifico", "pagoPA", "Carta", "Addebito in conto", "F24", "Contanti", "Assegno", "Altro"), RegoleScadenze.MODALITA.map { it.second })
        assertEquals("bonifico", RegoleScadenze.modalitaDiBase(voce("a", "2026-12-10")))
        assertEquals("F24", RegoleScadenze.modalitaDiBase(voce("f", "2026-12-16", tipo = "f24")))
        assertEquals("pagoPA", RegoleScadenze.modalitaDiBase(voce("p", "2026-12-16", tipo = "f24").copy(avvisoPagopa = "301000000012345678")))
        assertEquals("tutti per una spesa", RegoleScadenze.MODALITA, RegoleScadenze.modalitaPer(voce("a", "2026-12-10")))
        assertEquals("per un incasso solo i modi con cui si viene pagati", listOf("Bonifico", "Carta", "Contanti", "Assegno", "Altro"), RegoleScadenze.modalitaPer(voce("e", "2026-12-10", entrata = true)).map { it.second })
        assertEquals("bonifico", RegoleScadenze.modalitaDiBase(voce("e", "2026-12-16", entrata = true, tipo = "f24").copy(avvisoPagopa = "301000000012345678")))
        assertEquals("Addebito in conto", RegoleScadenze.nomeModalita("addebito"))
        assertEquals("F24", RegoleScadenze.nomeModalita("f24"))
        assertEquals("giroconto", RegoleScadenze.nomeModalita("giroconto"))

        // Assicurazioni, imposte e tributi: la quietanza si aspetta già.
        assertTrue(RegoleScadenze.quietanzaDiBase(voce("a", "2026-12-10", categoria = "assicurazione")))
        assertTrue(RegoleScadenze.quietanzaDiBase(voce("a", "2026-12-10", categoria = "Assicurazioni")))
        assertTrue(RegoleScadenze.quietanzaDiBase(voce("i", "2026-12-10", categoria = "imposta")))
        assertTrue(RegoleScadenze.quietanzaDiBase(voce("i", "2026-12-10", categoria = "imposte")))
        assertTrue(RegoleScadenze.quietanzaDiBase(voce("t", "2026-12-10", tipo = "tributo")))
        assertFalse(RegoleScadenze.quietanzaDiBase(voce("u", "2026-12-10", categoria = "utenza")))
        assertFalse("per un'entrata no", RegoleScadenze.quietanzaDiBase(voce("e", "2026-12-10", entrata = true, categoria = "assicurazione")))
        assertFalse("se c'è già no", RegoleScadenze.quietanzaDiBase(voce("a", "2026-12-10", categoria = "assicurazione").copy(quietanza = "arrivata")))
        assertEquals(5, RegoleScadenze.QUIETANZA_FRA_GIORNI)

        assertNull(RegoleScadenze.erroreImportoPagamento(640.0, 640.0))
        assertNull(RegoleScadenze.erroreImportoPagamento(100.0, 640.0))
        assertNull("senza importo scritto si registra quello che si è pagato", RegoleScadenze.erroreImportoPagamento(100.0, null))
        assertEquals("Importo: scrivi quanto", RegoleScadenze.erroreImportoPagamento(null, 640.0))
        assertEquals("Importo: scrivi quanto", RegoleScadenze.erroreImportoPagamento(0.0, 640.0))
        assertEquals("Al massimo 640,00 €", RegoleScadenze.erroreImportoPagamento(640.01, 640.0))
        assertEquals(7, RegoleScadenze.leggiGiorni(" 7 ", 1, 90))
        assertNull(RegoleScadenze.leggiGiorni("0", 1, 90))
        assertNull(RegoleScadenze.leggiGiorni("91", 1, 90))
        assertNull(RegoleScadenze.leggiGiorni("sette", 1, 90))

        // Quello che parte per il server.
        val q = RichiestaQuietanza(fraGiorni = 5, ripetiGiorni = 7).perServer()
        assertTrue(q.getBoolean("attesa"))
        assertEquals(5, q.getInt("fraGiorni"))
        assertEquals(7, q.getInt("ripetiGiorni"))
        assertFalse(q.getBoolean("email"))
        assertTrue(RichiestaQuietanza().perServer().isNull("ripetiGiorni"))
    }

    @Test
    fun `allegare un documento, il ruolo proposto e l'avviso, senza segnare pagato`() {
        val nuova = voce("a", "2026-12-10")
        assertEquals("iniziale", RegoleScadenze.ruoloProposto(nuova))
        assertEquals("altro", RegoleScadenze.ruoloProposto(nuova.copy(quantiAllegati = 1)))
        val conQuietanza = voce("q", "2026-11-24", 640.0, pagato = 640.0, quietanza = "attesa").copy(quantiAllegati = 1)
        assertEquals("quietanza", RegoleScadenze.ruoloProposto(conQuietanza))
        assertEquals("Documento iniziale allegato (la voce resta da pagare)", RegoleScadenze.avvisoAllegato("iniziale", nuova))
        assertEquals("Disposizione di pagamento allegato (la voce resta da incassare)", RegoleScadenze.avvisoAllegato("disposizione", voce("e", "2026-12-10", entrata = true)))
        assertEquals("Quietanza allegata: la richiesta è chiusa", RegoleScadenze.avvisoAllegato("quietanza", conQuietanza))
        assertEquals("Riscontro allegato: la richiesta è chiusa", RegoleScadenze.avvisoAllegato("quietanza", conQuietanza.copy(verso = "entrata")))
        assertEquals("Altro allegato", RegoleScadenze.avvisoAllegato("altro", conQuietanza))
        assertEquals(ColoreStato.VERDE, RegoleScadenze.coloreRuolo("quietanza"))
        assertEquals(ColoreStato.GRIGIO, RegoleScadenze.coloreRuolo("iniziale"))
        assertEquals("voce-51-1700000000000", RegoleScadenze.idFileVoce("51", 1_700_000_000_000))
        assertEquals("Polizza.pdf", RegoleScadenze.nomeFileInRiga("Polizza.pdf"))
        assertEquals("Quietanza-polizza-esempi….pdf", RegoleScadenze.nomeFileInRiga("Quietanza-polizza-esempio-dello-studio.pdf", 29))
        assertEquals("Un nome lungo senza esten…", RegoleScadenze.nomeFileInRiga("Un nome lungo senza estensione alla fine"))
    }

    // ---------------------------------------------------------------- la ripetizione

    @Test
    fun `la ripetizione si legge e si riscrive uguale`() {
        assertEquals(Ripeti.MAI, RegoleScadenze.ripetiDi(null))
        assertEquals(Ripeti.MESE, RegoleScadenze.ripetiDi(RicorrenzaImpegno("mesi", 1, "")))
        assertEquals(Ripeti.TRE_MESI, RegoleScadenze.ripetiDi(RicorrenzaImpegno("mesi", 3, "")))
        assertEquals(Ripeti.SEI_MESI, RegoleScadenze.ripetiDi(RicorrenzaImpegno("mesi", 6, "")))
        assertEquals(Ripeti.ANNO, RegoleScadenze.ripetiDi(RicorrenzaImpegno("anni", 1, "")))
        assertEquals(Ripeti.ALTRO, RegoleScadenze.ripetiDi(RicorrenzaImpegno("mesi", 2, "")))
        assertEquals(Ripeti.ALTRO, RegoleScadenze.ripetiDi(RicorrenzaImpegno("anni", 2, "")))

        assertNull(RegoleScadenze.regolaDi(Ripeti.MAI))
        assertEquals(RegoleScadenze.RegolaRipeti("mesi", 1), RegoleScadenze.regolaDi(Ripeti.MESE))
        assertEquals(RegoleScadenze.RegolaRipeti("mesi", 3), RegoleScadenze.regolaDi(Ripeti.TRE_MESI))
        assertEquals(RegoleScadenze.RegolaRipeti("mesi", 6), RegoleScadenze.regolaDi(Ripeti.SEI_MESI))
        assertEquals(RegoleScadenze.RegolaRipeti("anni", 1), RegoleScadenze.regolaDi(Ripeti.ANNO))
        assertEquals(RegoleScadenze.RegolaRipeti("mesi", 2), RegoleScadenze.regolaDi(Ripeti.ALTRO, 2))
        assertEquals(RegoleScadenze.RegolaRipeti("anni", 2), RegoleScadenze.regolaDi(Ripeti.ALTRO, 2, anni = true))
        assertEquals(RegoleScadenze.RegolaRipeti("mesi", 1), RegoleScadenze.regolaDi(Ripeti.ALTRO, 0))

        // Avanti e indietro: ogni regola del server torna la stessa.
        for (r in listOf(RicorrenzaImpegno("mesi", 1, ""), RicorrenzaImpegno("mesi", 3, ""), RicorrenzaImpegno("mesi", 6, ""), RicorrenzaImpegno("anni", 1, ""),
            RicorrenzaImpegno("mesi", 2, ""), RicorrenzaImpegno("anni", 5, ""))) {
            val dopo = RegoleScadenze.regolaDi(RegoleScadenze.ripetiDi(r), r.ogni, r.regola == "anni")!!
            assertEquals(r.regola, dopo.regola)
            assertEquals(r.ogni, dopo.ogni)
        }
        assertEquals("ogni mese", RegoleScadenze.fraseRipeti(RegoleScadenze.RegolaRipeti("mesi", 1)))
        assertEquals("ogni 3 mesi", RegoleScadenze.fraseRipeti(RegoleScadenze.RegolaRipeti("mesi", 3)))
        assertEquals("ogni anno", RegoleScadenze.fraseRipeti(RegoleScadenze.RegolaRipeti("anni", 1)))
        assertEquals("ogni 2 anni", RegoleScadenze.fraseRipeti(RegoleScadenze.RegolaRipeti("anni", 2)))
        assertEquals("", RegoleScadenze.fraseRipeti(null))
        assertEquals(12, RegoleScadenze.leggiOgni("12"))
        assertNull(RegoleScadenze.leggiOgni("0"))
        assertNull(RegoleScadenze.leggiOgni("121"))
        assertNull(RegoleScadenze.leggiOgni(""))
        assertEquals(listOf("Mai", "Ogni mese", "Ogni 3 mesi", "Ogni 6 mesi", "Ogni anno", "Altro…"), Ripeti.entries.map { it.nome })
    }

    // ---------------------------------------------------------------- i dati per pagare

    @Test
    fun `IBAN, avviso pagoPA e link per pagare`() {
        // L'IBAN di prova di sempre: con gli spazi e in minuscolo è lo stesso.
        assertNull(RegoleScadenze.erroreIban("IT60X0542811101000000123456"))
        assertNull(RegoleScadenze.erroreIban("it60 x054 2811 1010 0000 0123 456"))
        assertNull("vuoto va bene: non è obbligatorio", RegoleScadenze.erroreIban("  "))
        assertEquals("IBAN: non sembra giusto", RegoleScadenze.erroreIban("IT60X0542811101000000123457"))
        assertEquals("IBAN: non sembra giusto", RegoleScadenze.erroreIban("IT60X05428111010000001234"))
        assertEquals("IBAN: non sembra giusto", RegoleScadenze.erroreIban("ciao"))
        assertEquals("IT60X0542811101000000123456", RegoleScadenze.ibanPulito(" it60 x054 2811 1010 0000 0123 456 "))
        assertEquals("IT60 X054 2811 1010 0000 0123 456", RegoleScadenze.ibanAGruppi("it60x0542811101000000123456"))

        assertNull(RegoleScadenze.errorePagopa(""))
        assertNull(RegoleScadenze.errorePagopa("301000000012345678"))
        assertNull(RegoleScadenze.errorePagopa("3010 0000 0012 3456 78"))
        assertEquals("301000000012345678", RegoleScadenze.avvisoPulito("3010 0000 0012 3456 78"))
        assertEquals("Il codice ha 18 cifre", RegoleScadenze.errorePagopa("30100000001234567"))
        assertEquals("Il codice ha 18 cifre", RegoleScadenze.errorePagopa("3010000000123456789"))
        assertEquals("Il codice ha 18 cifre", RegoleScadenze.errorePagopa("30100000001234567A"))

        assertNull(RegoleScadenze.erroreLink(""))
        assertNull(RegoleScadenze.erroreLink(" https://pagamenti.esempio.it/avviso/123 "))
        assertNull(RegoleScadenze.erroreLink("HTTPS://pagamenti.esempio.it"))
        assertEquals("Un indirizzo che comincia con https://", RegoleScadenze.erroreLink("http://pagamenti.esempio.it"))
        assertEquals("Un indirizzo che comincia con https://", RegoleScadenze.erroreLink("pagamenti.esempio.it"))
        assertEquals("Un indirizzo che comincia con https://", RegoleScadenze.erroreLink("https://pagamenti esempio.it"))
        assertEquals("Un indirizzo che comincia con https://", RegoleScadenze.erroreLink("https://"))
    }

    @Test
    fun `le categorie proposte, quelle di sempre più quelle usate`() {
        assertEquals(RegoleScadenze.CATEGORIE, RegoleScadenze.categorie(emptyList()))
        assertEquals(RegoleScadenze.CATEGORIE + "contributo", RegoleScadenze.categorie(listOf("Utenza", " contributo ", "altro", "")))
    }

    @Test
    fun `per un'entrata attesa si propongono le categorie dei soldi che arrivano, più quelle usate`() {
        assertEquals(listOf("compenso", "affitto", "canone", "rimborso", "contributo"), RegoleScadenze.categorieEntrate(emptyList()))
        // Quelle di sempre che arrivano dal server (utenza, imposta…) sono delle spese: qui non si propongono.
        assertEquals(RegoleScadenze.CATEGORIE_ENTRATE + "provvigione", RegoleScadenze.categorieEntrate(RegoleScadenze.CATEGORIE + listOf(" Provvigione ", "altro", "", "affitto")))
    }

    // ---------------------------------------------------------------- i promemoria

    @Test
    fun `i promemoria, quelli di base, le scorciatoie e i controlli`() {
        assertEquals(listOf(RigaPromemoria(15), RigaPromemoria(0)), RegoleScadenze.PROMEMORIA_DI_BASE)
        assertEquals(listOf("15 giorni prima", "7 giorni prima", "Il giorno", "Scaduta: ogni 3 giorni"), RegoleScadenze.SCORCIATOIE_PROMEMORIA.map { it.second })
        assertEquals("15 giorni prima", RegoleScadenze.frasePromemoria(RigaPromemoria(15)))
        assertEquals("1 giorno prima", RegoleScadenze.frasePromemoria(RigaPromemoria(1)))
        assertEquals("Il giorno della scadenza", RegoleScadenze.frasePromemoria(RigaPromemoria(0)))
        assertEquals("3 giorni dopo, poi ogni 3 giorni", RegoleScadenze.frasePromemoria(RigaPromemoria(-3, 3)))
        assertEquals("1 giorno dopo, poi ogni giorno", RegoleScadenze.frasePromemoria(RigaPromemoria(-1, 1)))
        // Prima della scadenza la ripetizione non vale.
        assertEquals("7 giorni prima", RegoleScadenze.frasePromemoria(RigaPromemoria(7, 3)))
        assertEquals("campanella", RegoleScadenze.comeAvvisa(interno = true, email = false))
        assertEquals("campanella e email", RegoleScadenze.comeAvvisa(interno = true, email = true))
        assertEquals("email", RegoleScadenze.comeAvvisa(interno = false, email = true))

        // Le scorciatoie: in ordine dal più lontano, niente doppioni; "scaduta" si ripete ogni 3 giorni.
        var l = RegoleScadenze.PROMEMORIA_DI_BASE
        l = RegoleScadenze.aggiungiPromemoria(l, 7)
        assertEquals(listOf(15, 7, 0), l.map { it.giorni })
        assertEquals(l, RegoleScadenze.aggiungiPromemoria(l, 7))
        l = RegoleScadenze.aggiungiPromemoria(l, -3)
        assertEquals(RigaPromemoria(-3, 3), l.last())
        assertEquals(l, RegoleScadenze.aggiungiPromemoria(l, -3))
        assertNull(RegoleScadenze.errorePromemoria(l))
        val dieci = (1..10).map { RigaPromemoria(it) }
        assertEquals(dieci, RegoleScadenze.aggiungiPromemoria(dieci, 20))
        // Si propongono solo le scorciatoie che mancano.
        assertEquals(listOf("7 giorni prima", "Scaduta: ogni 3 giorni"), RegoleScadenze.scorciatoieLibere(RegoleScadenze.PROMEMORIA_DI_BASE).map { it.second })
        assertTrue(RegoleScadenze.scorciatoieLibere(l).isEmpty())
        assertEquals(4, RegoleScadenze.scorciatoieLibere(emptyList()).size)
        assertTrue("al massimo non se ne aggiungono", RegoleScadenze.scorciatoieLibere(dieci).isEmpty())

        assertEquals("Al massimo 10 promemoria per voce", RegoleScadenze.errorePromemoria((1..11).map { RigaPromemoria(it) }))
        assertEquals("Scegli almeno la campanella o l'email", RegoleScadenze.errorePromemoria(listOf(RigaPromemoria(7, interno = false, email = false))))
        assertEquals("Giorni: da 0 a 365", RegoleScadenze.errorePromemoria(listOf(RigaPromemoria(366))))
        assertEquals("Ripeti ogni: da 1 a 90 giorni", RegoleScadenze.errorePromemoria(listOf(RigaPromemoria(0, 91))))
        assertEquals("Due promemoria uguali: 7 giorni prima", RegoleScadenze.errorePromemoria(listOf(RigaPromemoria(7), RigaPromemoria(7, email = true))))
        assertNull(RegoleScadenze.errorePromemoria(emptyList()))

        // Quello che parte per il server.
        val j = RigaPromemoria(-3, 3, interno = true, email = true).perServer()
        assertEquals(-3, j.getInt("giorni"))
        assertEquals(3, j.getInt("ripetiGiorni"))
        assertTrue(j.getBoolean("email"))
        assertTrue(RigaPromemoria(15).perServer().isNull("ripetiGiorni"))
    }

    @Test
    fun `i promemoria di una scheda, pronti da cambiare, e quando partono`() {
        fun p(id: String, tipo: String, giorni: Int, stato: String = "attivo", prossimo: String = "", ripeti: Int? = null) =
            PromemoriaVoce(id, tipo, giorni, "", ripeti, interno = true, email = false, stato = stato, prossimo = prossimo, nota = "", frase = "")
        val lista = listOf(p("1", "scadenza", 0), p("2", "scadenza", 15), p("3", "quietanza", 0), p("4", "scadenza", 7, stato = "chiuso"), p("5", "scadenza", -3, ripeti = 3))
        assertEquals(listOf(RigaPromemoria(15), RigaPromemoria(0), RigaPromemoria(-3, 3)), RegoleScadenze.righeDa(lista))

        val aperta = voce("a", "2026-12-15")
        assertEquals("oggi", RegoleScadenze.quandoParte(p("1", "scadenza", 15, prossimo = "2026-11-30"), aperta, oggi))
        assertEquals("oggi", RegoleScadenze.quandoParte(p("1", "scadenza", 15, prossimo = "2026-11-28"), aperta, oggi))
        assertEquals("prossimo 08/12", RegoleScadenze.quandoParte(p("1", "scadenza", 7, prossimo = "2026-12-08"), aperta, oggi))
        assertEquals("già partito", RegoleScadenze.quandoParte(p("1", "scadenza", 30), aperta, oggi))
        assertEquals("non serve più: pagata", RegoleScadenze.quandoParte(p("1", "scadenza", 7, prossimo = "2026-12-08"), voce("c", "2026-12-15", 80.0, pagato = 80.0), oggi))
        assertEquals("non serve più: incassata", RegoleScadenze.quandoParte(p("1", "scadenza", 7), voce("c", "2026-12-15", 80.0, entrata = true, pagato = 80.0), oggi))
    }

    // ---------------------------------------------------------------- le dichiarazioni dei redditi

    @Test
    fun `le raccolte per la dichiarazione dei redditi`() {
        // Fino a giugno si prepara la dichiarazione dell'anno prima.
        assertEquals(2025, RegoleScadenze.annoImpostaDiBase(LocalDate.of(2026, 6, 30)))
        assertEquals(2026, RegoleScadenze.annoImpostaDiBase(LocalDate.of(2026, 7, 1)))
        assertEquals(2026, RegoleScadenze.annoImpostaDiBase(oggi))
        assertEquals(2027, RegoleScadenze.annoImpostaVoce("2027-01-15", oggi))
        assertEquals(2026, RegoleScadenze.annoImpostaVoce("", oggi))
        // Fiscalità (fiscalita.md): il nome è quello della dichiarazione dell'anno, l'anno è quello dei redditi.
        assertEquals("Dichiarazione 2027 · redditi 2026", RegoleScadenze.nomeRaccolta(2026))
        assertEquals(2026, RegoleScadenze.leggiAnno(" 2026 "))
        assertNull(RegoleScadenze.leggiAnno("26"))
        assertNull(RegoleScadenze.leggiAnno("duemila"))

        val r = Raccolta("1", 2026, "Redditi PF 2027", voci = 3, complete = 2, mancano = 1)
        assertEquals(Segnale("Mancano documenti", ColoreStato.ROSSO), RegoleScadenze.segnaleRaccolta(r))
        assertEquals(Segnale("Pronta", ColoreStato.BLU), RegoleScadenze.segnaleRaccolta(r.copy(complete = 3, mancano = 0)))
        assertEquals(Segnale("Consegnata", ColoreStato.VERDE), RegoleScadenze.segnaleRaccolta(r.copy(consegnata = true)))
        assertEquals(Segnale("Vuota", ColoreStato.GRIGIO), RegoleScadenze.segnaleRaccolta(Raccolta("2")))
        assertEquals("3 voci · 2 complete · 1 con documenti mancanti", RegoleScadenze.rigaRaccolta(r))
        assertEquals("1 voce · 1 completa", RegoleScadenze.rigaRaccolta(Raccolta("3", voci = 1, complete = 1)))
        assertEquals("0 voci", RegoleScadenze.rigaRaccolta(Raccolta("2")))
        assertEquals(66, RegoleScadenze.percentoRaccolta(r))
        assertEquals(0, RegoleScadenze.percentoRaccolta(Raccolta("2")))
        assertEquals(100, RegoleScadenze.percentoRaccolta(r.copy(complete = 3)))

        val manca = VoceDichiarazione("1", "1", "51", descrizione = "Polizza", mancano = listOf("Quietanza"))
        val pronta = VoceDichiarazione("2", "1", "50", descrizione = "Contributo", completa = true,
            allegati = listOf(AllegatoVoce("5", "F-5", "quietanza", "Quietanza", "q.pdf", "application/pdf", 10, "", "")))
        val consegnata = VoceDichiarazione("3", "1", "49", descrizione = "Spese mediche", completa = true, consegnata = true)
        val g = RegoleScadenze.gruppiRaccolta(listOf(pronta, consegnata, manca))
        assertEquals(listOf("Mancano documenti", "Pronte", "Consegnate"), g.map { it.first })
        assertEquals(listOf(listOf("1"), listOf("2"), listOf("3")), g.map { p -> p.second.map { it.id } })
        assertEquals(listOf("Pronte"), RegoleScadenze.gruppiRaccolta(listOf(pronta)).map { it.first })
        assertEquals(ColoreStato.ROSSO, RegoleScadenze.coloreVoceRaccolta(manca))
        assertEquals(ColoreStato.BLU, RegoleScadenze.coloreVoceRaccolta(pronta))
        assertEquals(ColoreStato.VERDE, RegoleScadenze.coloreVoceRaccolta(consegnata))
        assertEquals("Manca: quietanza", RegoleScadenze.documentiVoceRaccolta(manca))
        assertEquals("Quietanza", RegoleScadenze.documentiVoceRaccolta(pronta))
        assertEquals("nessun documento", RegoleScadenze.documentiVoceRaccolta(consegnata))

        assertEquals("Redditi PF 2027 – anno d'imposta 2026.zip", RegoleScadenze.nomeZip("Redditi PF 2027 – anno d'imposta 2026"))
        assertEquals("Redditi-2027.zip", RegoleScadenze.nomeZip("Redditi/2027.zip"))
        assertEquals("Dichiarazione.zip", RegoleScadenze.nomeZip("  "))
    }

    // ---------------------------------------------------------------- il calendario

    @Test
    fun `nel calendario spese ed entrate si distinguono dalla prima parola`() {
        val spesa = voce("s", "2026-12-15", 640.0, categoria = "assicurazione").copy(descrizione = "Polizza RC professionale")
        val entrata = voce("e", "2026-12-15", 1200.0, entrata = true).copy(descrizione = "Parcella 12/2026", soggetto = "Rossi Impianti Srl")
        val pagata = voce("p", "2026-12-15", 80.0, pagato = 80.0).copy(descrizione = "Bolletta")
        val incassata = voce("i", "2026-12-16", 80.0, entrata = true, pagato = 80.0).copy(descrizione = "Parcella 9/2026")
        assertEquals("Da pagare: Polizza RC professionale", RegoleScadenze.titoloCalendario(spesa))
        assertEquals("Da incassare: Parcella 12/2026", RegoleScadenze.titoloCalendario(entrata))
        assertEquals("Pagato: Bolletta", RegoleScadenze.titoloCalendario(pagata))
        assertEquals("Incassato: Parcella 9/2026", RegoleScadenze.titoloCalendario(incassata))
        assertEquals("Assicurazione · 640,00 €", RegoleScadenze.sottoCalendario(spesa))
        assertEquals("Rossi Impianti Srl · + 1.200,00 €", RegoleScadenze.sottoCalendario(entrata))
        assertEquals("da scrivere", RegoleScadenze.sottoCalendario(voce("n", "2026-12-15", importo = null)))
        // I pallini: solo quelle ancora da pagare o da incassare.
        assertEquals(mapOf("2026-12-15" to 2), RegoleScadenze.palliniCalendario(listOf(spesa, entrata, pagata, incassata)))
    }

    @Test
    fun `quello che parte per il server quando si registra un pagamento`() {
        // Un trasporto finto che ricorda l'ultima richiesta: i nomi dei campi sono quelli di scadenziario.js.
        var ultima = JSONObject()
        val t = object : TrasportoFase4 {
            override suspend fun leggiAzione(azione: String, parametri: List<Pair<String, String>>): JSONObject {
                ultima = JSONObject().put("azione", azione).apply { parametri.forEach { (k, v) -> put(k, v) } }
                return JSONObject().put("ok", true).put("oggi", "2026-11-30").put("segmento", parametri.toMap()["segmento"]).put("voci", JSONArray())
            }

            override suspend fun scriviAzione(corpo: JSONObject): JSONObject {
                ultima = corpo
                return JSONObject().put("ok", true).put("movimento", JSONObject().put("id", 77)).put("impegno", JSONObject().put("id", 51).put("descrizione", "Polizza"))
            }

            override suspend fun file(id: String): Pair<ByteArray, String> = ByteArray(0) to ""
        }
        val a = AzioniScadenze(t)
        kotlinx.coroutines.runBlocking {
            val fatto = a.paga("51", 640.0, oggi, "1", "bonifico", true, RichiestaQuietanza(5, 7))
            assertEquals("77", fatto.idMovimento)
            assertEquals("segnaPagamento", ultima.getString("azione"))
            assertEquals(640.0, ultima.getDouble("importo"), 0.0)
            assertEquals("2026-11-30", ultima.getString("data"))
            assertEquals("bonifico", ultima.getString("modalita"))
            assertTrue(ultima.getBoolean("verificato"))
            assertEquals(7, ultima.getJSONObject("quietanza").getInt("ripetiGiorni"))

            a.paga("51", 100.0, oggi, "", "contanti", false, null)
            assertFalse("senza quietanza attesa il campo non parte", ultima.has("quietanza"))

            a.annullaPagamento("77")
            assertEquals("annullaMovimento", ultima.getString("azione"))
            assertTrue("il motivo è obbligatorio", ultima.getString("motivo").isNotBlank())

            a.elenco("tutte", da = "2026-11-01", a = "2026-11-30")
            assertEquals("scadenzeSoldi", ultima.getString("azione"))
            assertEquals("tutte", ultima.getString("segmento"))
            assertEquals("2026-11-01", ultima.getString("da"))
            assertEquals("2026-11-30", ultima.getString("a"))
        }
    }
}
