package eu.stgm.wisper.rapportino

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

/**
 * Fiscalità: gli stessi casi del server e del computer (server/prove/casi-fiscalita.json, server/src/fiscalita.js,
 * pc/ui/regole-fiscalita.js). Le parti in `soloServer` valgono solo per il server. Più le regole del telefono
 * (l'elenco, la scheda, la dichiarazione) e i modelli come li manda il server.
 */
class FiscalitaTest {
    private val casi: JSONObject = run {
        val file = listOf(File("../server/prove/casi-fiscalita.json"), File("server/prove/casi-fiscalita.json")).first { it.exists() }
        JSONObject(file.readText(Charsets.UTF_8))
    }

    private fun testi(a: JSONArray): List<String> = (0 until a.length()).map { a.getString(it) }

    // -------------------------------------------------- i casi condivisi

    @Test
    fun `le categorie delle due parti, coi codici, i nomi e le tipologie`() {
        val spese = casi.getJSONObject("categorie").getJSONArray("spese")
        assertEquals(spese.length(), Fiscalita.CATEGORIE_SPESE.size)
        for (i in 0 until spese.length()) {
            val k = spese.getJSONArray(i)
            val c = Fiscalita.CATEGORIE_SPESE[i]
            assertEquals(k.getString(0), c.id)
            assertEquals(k.getString(1), c.nome)
            assertTrue(c.id, c.tipologie.isEmpty())
            assertFalse(c.id, c.tipologieFisse)
        }
        val tasse = casi.getJSONObject("categorie").getJSONArray("tasse")
        assertEquals(tasse.length(), Fiscalita.CATEGORIE_TASSE.size)
        for (i in 0 until tasse.length()) {
            val k = tasse.getJSONArray(i)
            val c = Fiscalita.CATEGORIE_TASSE[i]
            assertEquals(k.getString(0), c.id)
            assertEquals(k.getString(1), c.nome)
            assertEquals(c.id, testi(k.getJSONArray(2)), c.tipologie)
            assertEquals(c.id, c.tipologie.isNotEmpty(), c.tipologieFisse)
        }
        assertEquals("Assicurazioni", Fiscalita.nomeCategoria("spese", "assicurazioni"))
        assertEquals("Liquidazione IVA", Fiscalita.nomeCategoria("tasse", "iva"))
        assertEquals("", Fiscalita.nomeCategoria("spese", "iva"))
        assertEquals("Spese personali", Fiscalita.nomeSezione("spese"))
        assertEquals("Pagamenti e tasse", Fiscalita.nomeSezione("tasse"))
    }

    @Test
    fun `le nove parti della dichiarazione, nell'ordine`() {
        assertEquals(testi(casi.getJSONArray("parti")), Fiscalita.PARTI.map { it.nome })
        assertEquals(listOf("generali", "altri_dati", "altri_redditi", "immobili", "crediti"), Fiscalita.PARTI.filter { it.libera }.map { it.id })
        assertEquals(listOf("", "fatto", "non_serve"), Fiscalita.STATI_PARTE.map { it.first })
        assertEquals(listOf("Da fare", "Fatto", "Non mi riguarda"), Fiscalita.STATI_PARTE.map { it.second })
    }

    @Test
    fun `la descrizione proposta quando resta vuota`() {
        val elenco = casi.getJSONArray("descrizione")
        for (i in 0 until elenco.length()) {
            val k = elenco.getJSONObject(i)
            assertEquals(k.toString(), k.getString("atteso"), Fiscalita.descrizioneProposta(k.getString("sezione"), k.getString("categoria"), k.getString("tipologia"), k.getInt("anno")))
        }
        assertEquals("TARI", Fiscalita.descrizioneProposta("tasse", "tari", "", null))
    }

    @Test
    fun `il nome della dichiarazione di un anno`() {
        val elenco = casi.getJSONArray("nomeDichiarazione")
        for (i in 0 until elenco.length()) {
            val k = elenco.getJSONObject(i)
            assertEquals(k.getString("atteso"), Fiscalita.nomeDichiarazione(k.getInt("anno")))
        }
        assertEquals("Dichiarazione 2027 · redditi 2026", RegoleScadenze.nomeRaccolta(2026))
        assertEquals("Redditi 2026", Fiscalita.nomeRedditi(2026))
        assertEquals("Dichiarazione 2027 - redditi 2026.zip", Fiscalita.nomeZip(2026))
    }

    @Test
    fun `la dichiarazione che si apre per prima`() {
        val elenco = casi.getJSONArray("annoDiBase")
        for (i in 0 until elenco.length()) {
            val k = elenco.getJSONObject(i)
            val anni = k.getJSONArray("anni").oggetti().map { AnnoFiscale(it.getInt("anno"), it.getInt("voci"), it.getBoolean("consegnata")) }
            assertEquals(k.getString("nota"), k.getInt("atteso"), Fiscalita.annoDichiarazioneDiBase(LocalDate.parse(k.getString("oggi")), anni))
        }
    }

    @Test
    fun `il pulsante giallo della scheda, uno solo o nessuno`() {
        val elenco = casi.getJSONArray("azione")
        for (i in 0 until elenco.length()) {
            val k = elenco.getJSONObject(i)
            val voce = VoceScadenza.daJson(k.getJSONObject("voce").put("id", "1").put("sezione", "tasse"))
            assertEquals(k.getString("nota"), k.getString("atteso"), Fiscalita.azionePrincipale(voce).codice)
        }
        assertEquals(
            listOf("Conferma", "Scrivi l'importo", "Segna pagata", "Allega la quietanza", ""),
            listOf(Fiscalita.Azione.CONFERMA, Fiscalita.Azione.IMPORTO, Fiscalita.Azione.PAGA, Fiscalita.Azione.QUIETANZA, Fiscalita.Azione.NIENTE).map { it.testo },
        )
    }

    @Test
    fun `quello che manca, in una frase`() {
        val elenco = casi.getJSONArray("mancano")
        for (i in 0 until elenco.length()) {
            val k = elenco.getJSONObject(i)
            assertEquals(k.getString("atteso"), Fiscalita.fraseMancano(testi(k.getJSONArray("mancano"))))
        }
    }

    // -------------------------------------------------- una voce come la manda il server

    private fun voce(modifica: JSONObject.() -> Unit = {}) = VoceScadenza.daJson(
        JSONObject().put("id", 7).put("tipo", "f24").put("verso", "uscita").put("descrizione", "Liquidazione IVA · III trimestre · 2026").put("scadenza", "2026-11-16")
            .put("importo", 1840).put("pagato", 0).put("daPagare", 1840).put("stato", "aperto").put("statoVisto", "Da pagare").put("puoScrivere", true)
            .put("categoria", "iva").put("categoriaNome", "Liquidazione IVA").put("quietanza", "").put("quantiAllegati", 0)
            .put("documentiMancanti", JSONArray().put("Documento")).put("statoDocumenti", "mancano").put("statoDocumentiVisto", "Manca il documento")
            .put("sezione", "tasse").put("sezioneNome", "Pagamenti e tasse").put("annoRiferimento", 2026).put("tipologia", "III trimestre").put("dataDocumento", "")
            .put("dataPagamento", "").put("pagatoFuori", 0).put("pagatoConMovimento", false).put("quietanzaNonServe", false).apply(modifica),
    )

    @Test
    fun `i campi di Fiscalità di una voce`() {
        val v = voce()
        assertTrue(v.fiscale)
        assertEquals("tasse", v.sezione)
        assertEquals("Pagamenti e tasse", v.sezioneNome)
        assertEquals(2026, v.annoRiferimento)
        assertEquals("III trimestre", v.tipologia)
        assertEquals(listOf("Documento"), v.documentiMancanti)
        assertFalse(v.pagatoConMovimento)
        val pagata = voce {
            put("stato", "pagato").put("statoVisto", "Pagato").put("pagato", 1840).put("daPagare", 0).put("dataPagamento", "2026-11-30").put("pagatoFuori", 1840)
                .put("quietanza", "attesa").put("documentiMancanti", JSONArray().put("Documento").put("Quietanza")).put("statoDocumentiVisto", "Mancano documento e quietanza")
        }
        assertEquals("2026-11-30", pagata.dataPagamento)
        assertEquals(1840.0, pagata.pagatoFuori, 0.0)
        assertEquals(Fiscalita.Azione.QUIETANZA, Fiscalita.azionePrincipale(pagata))
        // Una voce di Banche (un'entrata attesa) non ha la sezione.
        val entrata = VoceScadenza.daJson(JSONObject().put("id", 3).put("verso", "entrata").put("descrizione", "Rimborso").put("sezione", "").put("annoRiferimento", JSONObject.NULL))
        assertFalse(entrata.fiscale)
        assertNull(entrata.annoRiferimento)
        assertTrue(entrata.documentiMancanti.isEmpty())
    }

    @Test
    fun `la riga dell'elenco, la data del documento o la scadenza, la categoria e la tipologia`() {
        val oggi = LocalDate.of(2026, 11, 30)
        assertEquals("16/11 · Liquidazione IVA · III trimestre", Fiscalita.sottoRiga(voce(), oggi))
        assertEquals("03/11 · Liquidazione IVA · III trimestre", Fiscalita.sottoRiga(voce { put("dataDocumento", "2026-11-03") }, oggi))
        assertEquals("16/01/27 · Liquidazione IVA", Fiscalita.sottoRiga(voce { put("scadenza", "2027-01-16").put("tipologia", "") }, oggi))
        // I soldi: la parola del server, e "Pagato il" quando si sa il giorno.
        assertEquals(Segnale("Da pagare", ColoreStato.BLU), Fiscalita.segnaleSoldi(voce()))
        assertEquals(Segnale("Proposta", ColoreStato.AMBRA), Fiscalita.segnaleSoldi(voce { put("proposta", true).put("statoVisto", "Proposta") }))
        assertEquals(Segnale("Scaduto", ColoreStato.ROSSO), Fiscalita.segnaleSoldi(voce { put("statoVisto", "Scaduto").put("scaduto", true) }))
        assertEquals(
            Segnale("Pagato il 30/11", ColoreStato.VERDE),
            Fiscalita.segnaleSoldi(voce { put("stato", "pagato").put("statoVisto", "Pagato").put("dataPagamento", "2026-11-30") }),
        )
        assertEquals(Segnale("Pagato", ColoreStato.VERDE), Fiscalita.segnaleSoldi(voce { put("stato", "pagato").put("statoVisto", "Pagato") }))
        // I documenti: solo se manca qualcosa.
        assertEquals(Segnale("Manca il documento", ColoreStato.ROSSO), Fiscalita.segnaleDocumenti(voce()))
        assertNull(Fiscalita.segnaleDocumenti(voce { put("documentiMancanti", JSONArray()).put("statoDocumentiVisto", "1 documento") }))
        assertEquals(
            Segnale("Manca la quietanza", ColoreStato.ROSSO),
            Fiscalita.segnaleDocumenti(voce { put("documentiMancanti", JSONArray().put("Quietanza")).put("statoDocumentiVisto", "") }),
        )
    }

    @Test
    fun `i filtri dell'elenco, il titolo col totale e la frase quando è vuoto`() {
        assertEquals(listOf("aperte", "tutte", "proposte"), Fiscalita.Filtro.entries.map { it.segmento })
        assertEquals(listOf("Da fare", "Tutte"), Fiscalita.pillole("spese", 0, Fiscalita.Filtro.DA_FARE).map { it.second })
        assertEquals(listOf("Da fare", "Tutte"), Fiscalita.pillole("spese", 3, Fiscalita.Filtro.DA_FARE).map { it.second })
        assertEquals(listOf("Da fare", "Tutte"), Fiscalita.pillole("tasse", 0, Fiscalita.Filtro.TUTTE).map { it.second })
        assertEquals(listOf("Da fare", "Tutte", "Proposte di Wisper · 2"), Fiscalita.pillole("tasse", 2, Fiscalita.Filtro.DA_FARE).map { it.second })
        assertEquals(listOf("Da fare", "Tutte", "Proposte di Wisper"), Fiscalita.pillole("tasse", 0, Fiscalita.Filtro.PROPOSTE).map { it.second })
        assertEquals("Da fare", Fiscalita.titoloGruppo(Fiscalita.Filtro.DA_FARE, "2026"))
        assertEquals("Anno di riferimento 2026", Fiscalita.titoloGruppo(Fiscalita.Filtro.TUTTE, "2026"))
        assertEquals("Tutti gli anni", Fiscalita.titoloGruppo(Fiscalita.Filtro.TUTTE, Fiscalita.TUTTI_GLI_ANNI))
        assertEquals("Anno 2026", Fiscalita.nomeAnno("2026"))
        assertEquals("Tutti gli anni", Fiscalita.nomeAnno("tutti"))
        val t = TotaliVoci(importo = 3000.0, pagato = 1000.0, daPagare = 2000.0)
        assertEquals(2000.0, Fiscalita.totaleGruppo(Fiscalita.Filtro.DA_FARE, t), 0.0)
        assertEquals(3000.0, Fiscalita.totaleGruppo(Fiscalita.Filtro.TUTTE, t), 0.0)
        assertEquals("Niente da fare.", Fiscalita.vuoto(Fiscalita.Filtro.DA_FARE, ""))
        assertEquals("Niente con «imu».", Fiscalita.vuoto(Fiscalita.Filtro.DA_FARE, "imu"))
        assertEquals("Nuova spesa", Fiscalita.nuova("spese"))
        assertEquals("Nuovo pagamento", Fiscalita.nuova("tasse"))
    }

    @Test
    fun `la scheda, la quietanza già spuntata solo per le tasse e quando si toglie`() {
        assertTrue(Fiscalita.ricordaQuietanzaDiBase("tasse"))
        assertFalse(Fiscalita.ricordaQuietanzaDiBase("spese"))
        assertEquals("Scadenza 16/11/2026 · anno di riferimento 2026", Fiscalita.rigaTestata(voce()))
        assertEquals("Entra nella dichiarazione dei redditi 2026", Fiscalita.entraNella(2026))
        assertTrue(Fiscalita.puoTogliere(voce()))
        assertFalse(Fiscalita.puoTogliere(voce { put("pagato", 1840) }))
        assertEquals(2025, Fiscalita.annoDiBase(LocalDate.of(2025, 12, 31), LocalDate.of(2026, 1, 2)))
        assertEquals(2026, Fiscalita.annoDiBase(null, LocalDate.of(2026, 1, 2)))
        assertEquals(2026, Fiscalita.leggiAnno(" 2026 "))
        assertNull(Fiscalita.leggiAnno("26"))
    }

    // -------------------------------------------------- l'elenco e la dichiarazione come li manda il server

    @Test
    fun `l'elenco di una parte, con gli anni, i totali e le categorie`() {
        val e = ElencoVoci.daJson(
            JSONObject().put("oggi", "2026-11-30").put("segmento", "aperte").put("sezione", "tasse").put("conteggi", JSONObject().put("aperte", 2).put("proposte", 1))
                .put("voci", JSONArray().put(JSONObject().put("id", 7).put("descrizione", "TARI · 2026").put("sezione", "tasse")))
                .put("anni", JSONArray().put(2026).put(2025)).put("totali", JSONObject().put("importo", 480).put("pagato", 0).put("daPagare", 480))
                .put("fiscale", JSONObject()
                    .put("spese", JSONArray().put(JSONObject().put("id", "sanitarie_ts").put("nome", "Spese sanitarie presenti in Tessera Sanitaria").put("tipologie", JSONArray().put("Farmacia")).put("tipologieFisse", false)))
                    .put("tasse", JSONArray().put(JSONObject().put("id", "iva").put("nome", "Liquidazione IVA").put("tipologie", JSONArray().put("I trimestre")).put("tipologieFisse", true)))),
        )
        assertEquals("tasse", e.sezione)
        assertEquals(listOf(2026, 2025), e.anni)
        assertEquals(480.0, e.totali.daPagare, 0.0)
        assertEquals(1, e.conteggi.proposte)
        assertEquals(listOf("Farmacia"), e.fiscale.categoria("spese", "sanitarie_ts")!!.tipologie)
        assertFalse(e.fiscale.categoria("spese", "sanitarie_ts")!!.tipologieFisse)
        assertTrue(e.fiscale.categoria("tasse", "iva")!!.tipologieFisse)
        // Senza gli elenchi nella risposta valgono quelli fissi.
        val senza = ElencoVoci.daJson(JSONObject().put("segmento", "tutte"))
        assertEquals(Fiscalita.CATEGORIE_SPESE, senza.fiscale.spese)
        assertEquals(Fiscalita.CATEGORIE_TASSE, senza.fiscale.tasse)
        assertTrue(senza.anni.isEmpty())
    }

    private fun breve(id: Int, sezione: String, descrizione: String, stato: String, mancano: List<String>, quietanza: String = "", pagataIl: String = "") = JSONObject()
        .put("id", id).put("sezione", sezione).put("descrizione", descrizione).put("categoria", "assicurazioni").put("categoriaNome", "Assicurazioni").put("tipologia", "")
        .put("dataDocumento", "2026-03-02").put("scadenza", "2026-03-31").put("importo", 600).put("pagato", if (stato == "pagato") 600 else 0)
        .put("daPagare", if (stato == "pagato") 0 else 600).put("dataPagamento", pagataIl).put("stato", stato).put("statoVisto", if (stato == "pagato") "Pagato" else "Da pagare")
        .put("proposta", false).put("quietanza", quietanza).put("quantiAllegati", 1).put("documentiMancanti", JSONArray(mancano)).put("statoDocumentiVisto", Fiscalita.fraseMancano(mancano)).put("note", "")

    @Test
    fun `la dichiarazione di un anno, le nove parti e i loro numeri`() {
        val libera = JSONObject().put("note", "").put("stato", "").put("allegati", JSONArray())
        val o = JSONObject().put("ok", true).put("anno", 2026).put("annoDiBase", 2026)
            .put("anni", JSONArray().put(JSONObject().put("anno", 2026).put("voci", 4).put("consegnata", false)).put(JSONObject().put("anno", 2025).put("voci", 0).put("consegnata", true)))
            .put("dichiarazione", JSONObject().put("id", JSONObject.NULL).put("annoImposta", 2026).put("nome", "Dichiarazione 2027 · redditi 2026").put("note", "").put("consegnata", false)
                .put("consegnataIl", "").put("prossimoPromemoria", "2027-05-15"))
            .put("parti", JSONArray(Fiscalita.PARTI.map { JSONObject().put("id", it.id).put("nome", it.nome).put("libera", it.libera).put("riga", if (it.id == "immobili") "Fatto" else "Da fare").put("stato", if (it.id == "immobili") "fatto" else "").put("quantiAllegati", 0) }))
            .put("sintesi", JSONObject().put("spese", JSONObject().put("quante", 2).put("importo", 1200).put("pagato", 600)).put("tasse", JSONObject().put("quante", 1).put("importo", 600).put("pagato", 0))
                .put("mancaDocumento", 1).put("mancaQuietanza", 2).put("daPagare", 1).put("fatturato", 41200).put("incassato", 38000))
            .put("generali", JSONObject(libera.toString()).put("studio", JSONArray().put(JSONObject().put("etichetta", "Nome").put("valore", "Studio di Esempio")).put(JSONObject().put("etichetta", "PEC").put("valore", ""))))
            .put("altriDati", libera)
            .put("altriRedditi", JSONObject(libera.toString()).put("note", "Affitto del box").put("voci", JSONArray()))
            .put("immobili", JSONObject().put("note", "Nessuna variazione").put("stato", "fatto").put("allegati", JSONArray().put(
                JSONObject().put("id", 4).put("parte", "immobili").put("idFile", "F-1").put("nome", "Visura.pdf").put("mime", "application/pdf").put("byte", 2048).put("nota", "").put("caricatoIl", "2026-11-30T10:00:00"),
            )))
            .put("crediti", libera)
            .put("entrate", JSONObject().put("fatture", 14).put("fatturato", 41200).put("totale", 50000).put("ritenute", 8000).put("incassato", 38000)
                .put("mesi", JSONArray().put(JSONObject().put("mese", "2026-01").put("nome", "gennaio").put("fatture", 2).put("fatturato", 3100).put("totale", 3900).put("incassato", 3100))))
            .put("spese", JSONObject().put("quante", 2).put("importo", 1200).put("pagato", 600).put("categorie", JSONArray().put(
                JSONObject().put("id", "assicurazioni").put("nome", "Assicurazioni").put("quante", 2).put("importo", 1200).put("pagato", 600).put("voci", JSONArray()
                    .put(breve(1, "spese", "Polizza RC professionale", "pagato", listOf("Quietanza"), "attesa", "2026-03-30"))
                    .put(breve(2, "spese", "Polizza infortuni", "aperto", listOf("Documento")))),
            )))
            .put("f24", JSONObject().put("quante", 1).put("importo", 600).put("pagato", 600).put("voci", JSONArray().put(breve(3, "tasse", "TARI · 2026", "pagato", emptyList(), "arrivata", "2026-06-16"))))
            .put("promemoria", JSONArray().put(JSONObject().put("id", 9).put("tipo", "dichiarazione").put("data", "2027-05-15").put("stato", "attivo").put("prossimo", "2027-05-15").put("frase", "Dichiarazione: il 15/05/2027")))
        val d = DichiarazioneAnno.daJson(o)
        assertEquals(2026, d.anno)
        assertEquals("", d.id)
        assertEquals("Dichiarazione 2027 · redditi 2026", d.nome)
        assertEquals(listOf(2026, 2025), d.anni.map { it.anno })
        assertEquals(Fiscalita.PARTI.map { it.nome }, d.parti.map { it.nome })
        assertEquals("Fatto", d.parte("immobili")!!.riga)
        assertEquals(Segnale("In raccolta", ColoreStato.BLU), Fiscalita.segnaleDichiarazione(d))
        assertEquals(Segnale("Consegnata il 02/07/2027", ColoreStato.VERDE), Fiscalita.segnaleDichiarazione(d.copy(consegnata = true, consegnataIl = "2027-07-02")))
        assertEquals("2027-05-15", d.promemoriaAttivo!!.prossimo)
        // Dati generali: solo le righe scritte; le parti libere per id.
        assertEquals(listOf("Nome" to "Studio di Esempio"), d.studio)
        assertEquals("fatto", d.libera("immobili").stato)
        assertEquals("Visura.pdf", d.libera("immobili").allegati.single().nome)
        assertEquals("Affitto del box", d.libera("altri_redditi").note)
        assertEquals(ParteLibera(), d.libera("crediti"))
        // La sintesi e cosa manca.
        assertEquals(2, d.sintesi.speseQuante)
        assertEquals(41200.0, d.fatturato, 0.0)
        assertEquals(listOf("1 voce ancora da pagare", "Manca 1 documento", "Mancano 2 quietanze"), Fiscalita.cosaManca(d.sintesi))
        assertTrue(Fiscalita.cosaManca(SintesiDichiarazione()).isEmpty())
        assertEquals("gennaio", d.mesi.single().nome)
        // Le spese per categoria e i pagamenti: ogni voce dice documento e quietanza.
        val (polizza, infortuni) = d.categorie.single().voci
        assertEquals("Documento: c'è · quietanza: manca", Fiscalita.documentiVoce(polizza))
        assertEquals("Documento: manca", Fiscalita.documentiVoce(infortuni))
        assertEquals("Documento: c'è · quietanza: c'è", Fiscalita.documentiVoce(d.pagamenti.single()))
        assertEquals("Documento: c'è · quietanza: non serve", Fiscalita.documentiVoce(d.pagamenti.single().copy(quietanza = "")))
        assertTrue(Fiscalita.mancaQualcosa(polizza))
        assertFalse(Fiscalita.mancaQualcosa(d.pagamenti.single()))
        assertEquals(Segnale("Pagato il 30/03", ColoreStato.VERDE), Fiscalita.segnaleSoldi(polizza))
        assertEquals(Segnale("Da pagare", ColoreStato.BLU), Fiscalita.segnaleSoldi(infortuni))
        assertEquals("02/03/2026", Fiscalita.sottoVoce(infortuni))
    }

    @Test
    fun `un dato dello studio non ripete lo stesso pezzo due volte di seguito`() {
        assertEquals("Via Esempio 1, 00000 Paese (XX)", Fiscalita.senzaDoppioni("Via Esempio 1, 00000 Paese (XX), 00000 Paese (XX)"))
        assertEquals("Via Esempio 1, 00000 Paese (XX)", Fiscalita.senzaDoppioni("Via Esempio 1, 00000 Paese (XX)"))
        assertEquals("Via Esempio 1", Fiscalita.senzaDoppioni("Via Esempio 1"))
        assertEquals("studio@esempio.it", Fiscalita.senzaDoppioni("studio@esempio.it"))
        assertEquals("", Fiscalita.senzaDoppioni(""))
    }
}
