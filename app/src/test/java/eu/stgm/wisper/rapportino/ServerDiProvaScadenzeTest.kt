package eu.stgm.wisper.rapportino

import eu.stgm.wisper.rapportino.RegoleScadenze.Filtro
import eu.stgm.wisper.rapportino.RegoleScadenze.Giallo
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

/**
 * Fiscalità e le entrate attese di Banche contro il server di prova vero (fiscalita.md, scadenziario.md). Si lancia
 * come le altre:
 *
 *     node server/prove/telefono.js            (--giri 2: due giri di fila sullo stesso server)
 *
 * Senza WISPER_SERVER_PROVA si salta. Le stesse azioni che fanno le schermate: una spesa personale già pagata
 * registrata in una volta (col documento e la quietanza allegati dopo), un pagamento dall'inizio alla fine (Segna
 * pagata → Manca la quietanza → Non serve → Aspetto la quietanza → Non è pagata), la dichiarazione dei redditi con le
 * nove parti e una parte libera, un'entrata attesa che si incassa e si richiama per la dichiarazione. Ogni giro fa le
 * sue voci (nomi unici) e alla fine le toglie: gli altri conti del server restano com'erano.
 */
class ServerDiProvaScadenzeTest {
    private val indirizzo = ServerDiProva.indirizzo

    @Before
    fun soloColServer() = assumeTrue("Server di prova spento: prove saltate", indirizzo.isNotBlank())

    private fun ponte(token: String) = PonteServer({ indirizzo }, { token }, { mapOf("disp" to "prova-app-scad", "dispNome" to "prove unitarie", "app" to "telefono prove") })

    private fun ponteDi(email: String): PonteServer = runBlocking { ponte(ponte("").accedi(email, "prova").token) }

    private val oggi: LocalDate get() = ServerDiProva.oggi

    private val unico: String get() = System.nanoTime().toString(36)

    private val pdf = "%PDF-1.4\n% documento di prova di Fiscalità\n".toByteArray()

    /** Un'entrata attesa di Banche, come la manda il suo modulo (ui/VoceModulo.kt). */
    private fun nuovaEntrata(titolo: String, scadenza: LocalDate, importo: Double?, categoria: String) = JSONObject()
        .put("verso", "entrata").put("tipo", "altro").put("descrizione", titolo).put("categoria", categoria).put("scadenza", scadenza.toString())
        .put("importo", importo ?: JSONObject.NULL).put("beneficiario", "Assicurazioni Esempio Spa").put("iban", RegoleScadenze.ibanPulito("IT60 X054 2811 1010 0000 0123 456"))
        .put("causale", "Rimborso di esempio 123456").put("ricorrenza", JSONObject.NULL)
        .put("promemoria", JSONArray().apply { RegoleScadenze.PROMEMORIA_DI_BASE.forEach { put(it.perServer()) } })

    /** Una voce di Fiscalità, come la manda il suo modulo (ui/FiscalitaModulo.kt): i campi della mappa. */
    private fun nuovaFiscale(
        sezione: String, categoria: String, tipologia: String, descrizione: String, importo: Double?, dataDocumento: LocalDate, scadenza: LocalDate = dataDocumento,
        dataPagamento: LocalDate? = null,
    ) = JSONObject()
        .put("verso", "uscita").put("sezione", sezione).put("categoria", categoria).put("tipologia", tipologia).put("annoRiferimento", Fiscalita.annoDiBase(dataDocumento, oggi))
        .put("descrizione", descrizione).put("importo", importo ?: JSONObject.NULL).put("dataDocumento", dataDocumento.toString()).put("scadenza", scadenza.toString())
        .put("dataPagamento", dataPagamento?.toString().orEmpty()).put("ricorrenza", JSONObject.NULL).put("tipo", if (sezione == Fiscalita.TASSE) "tributo" else "altro")

    private suspend fun elencoFiscale(a: AzioniScadenze, sezione: String, filtro: Fiscalita.Filtro, anno: String = "", testo: String = "") =
        a.elenco(filtro.segmento, testo, sezione = sezione, anno = anno)

    @Test
    fun `una spesa personale già pagata si registra in una volta, poi il documento e la quietanza`() = runBlocking {
        val p = ponteDi("manuel@esempio.it")
        val a = AzioniScadenze(p)
        val f5 = Fase5(p)
        val titolo = "Occhiali da vista $unico"
        val giorno = oggi.minusDays(3)
        val prima = elencoFiscale(a, Fiscalita.SPESE, Fiscalita.Filtro.DA_FARE).conteggi

        // 1. La spesa nuova, già pagata: data del documento e data del pagamento nella stessa finestra.
        var v = a.salva(nuovaFiscale(Fiscalita.SPESE, "sanitarie_fuori_ts", "Occhiali", titolo, 180.0, giorno, dataPagamento = giorno)).voce
        assertTrue(v.fiscale)
        assertEquals(Fiscalita.SPESE, v.sezione)
        assertEquals("Spese personali", v.sezioneNome)
        assertEquals("sanitarie_fuori_ts", v.categoria)
        assertEquals(Fiscalita.nomeCategoria(Fiscalita.SPESE, "sanitarie_fuori_ts"), v.categoriaNome)
        assertEquals("Occhiali", v.tipologia)
        assertEquals(giorno.year, v.annoRiferimento)
        assertEquals(giorno.toString(), v.dataDocumento)
        assertEquals("pagato", v.stato)
        assertFalse(v.aperta)
        assertEquals(giorno.toString(), v.dataPagamento)
        assertEquals(180.0, v.pagato, 0.0)
        assertEquals(180.0, v.pagatoFuori, 0.0)
        assertFalse("pagata senza la banca", v.pagatoConMovimento)
        assertEquals(Segnale("Pagato il " + dataBreve(giorno.toString()), ColoreStato.VERDE), Fiscalita.segnaleSoldi(v))
        // Una spesa personale non aspetta la quietanza se non lo si chiede; il documento però manca, e si dice.
        assertFalse(v.quietanzaAttesa)
        assertEquals(listOf("Documento"), v.documentiMancanti)
        assertEquals(Segnale("Manca il documento", ColoreStato.ROSSO), Fiscalita.segnaleDocumenti(v))
        assertEquals(Fiscalita.Azione.NIENTE, Fiscalita.azionePrincipale(v))
        assertFalse(Fiscalita.puoTogliere(v))
        // Pagata e senza quietanza attesa non è fra le cose da fare; in Tutte sì, nel suo anno, e col filtro della categoria.
        assertEquals(prima.aperte, elencoFiscale(a, Fiscalita.SPESE, Fiscalita.Filtro.DA_FARE).conteggi.aperte)
        assertTrue(elencoFiscale(a, Fiscalita.SPESE, Fiscalita.Filtro.TUTTE, giorno.year.toString(), titolo).voci.any { it.id == v.id })
        assertFalse(elencoFiscale(a, Fiscalita.SPESE, Fiscalita.Filtro.TUTTE, (giorno.year - 1).toString(), titolo).voci.any { it.id == v.id })
        assertTrue(a.elenco("tutte", titolo, sezione = Fiscalita.SPESE, anno = Fiscalita.TUTTI_GLI_ANNI, categoria = "sanitarie_fuori_ts").voci.any { it.id == v.id })
        assertFalse(a.elenco("tutte", titolo, sezione = Fiscalita.SPESE, anno = Fiscalita.TUTTI_GLI_ANNI, categoria = "assicurazioni").voci.any { it.id == v.id })
        assertFalse("non è una tassa", elencoFiscale(a, Fiscalita.TASSE, Fiscalita.Filtro.TUTTE, Fiscalita.TUTTI_GLI_ANNI, titolo).voci.any { it.id == v.id })
        assertFalse("non è un'entrata di Banche", a.elenco("tutte", titolo, sezione = "banche").voci.any { it.id == v.id })
        var scheda = a.scheda(v.id)
        assertTrue("nessun movimento in banca", scheda.pagamenti.isEmpty())
        assertEquals(Fiscalita.CATEGORIE_SPESE.map { it.id }, scheda.fiscale.spese.map { it.id })
        // La tipologia scritta a mano si ripropone la volta dopo.
        assertTrue("Occhiali" in scheda.fiscale.categoria(Fiscalita.SPESE, "sanitarie_fuori_ts")!!.tipologie)

        // 2. Il documento e la quietanza si allegano dopo, col loro ruolo.
        val documento = f5.carica("Fattura dell'ottico $unico.pdf", "application/pdf", RegoleScadenze.idFileVoce(v.id, System.nanoTime()), "impegno", pdf)
        scheda = a.allega(v.id, documento.id, "iniziale")
        assertTrue(scheda.voce.documentiMancanti.isEmpty())
        assertNull(Fiscalita.segnaleDocumenti(scheda.voce))
        val quietanza = f5.carica("Scontrino $unico.pdf", "application/pdf", RegoleScadenze.idFileVoce(v.id, System.nanoTime()), "impegno", (String(pdf) + "quietanza\n").toByteArray())
        scheda = a.allega(v.id, quietanza.id, "quietanza")
        assertEquals("arrivata", scheda.voce.quietanza)
        assertEquals(listOf("iniziale", "quietanza"), scheda.allegati.map { it.ruolo })
        assertEquals(String(pdf), String(p.file(scheda.allegati.first().idFile).first))

        // 3. Entra da sola nella dichiarazione del suo anno, fra le Spese personali, con documento e quietanza.
        val d = a.dichiarazioneAnno(giorno.year)
        val nella = d.categorie.first { it.id == "sanitarie_fuori_ts" }.voci.first { it.id == v.id }
        assertEquals("Documento: c'è · quietanza: c'è", Fiscalita.documentiVoce(nella))
        assertFalse(Fiscalita.mancaQualcosa(nella))
        assertTrue(a.scheda(v.id).dichiarazioni.isEmpty())

        // 4. La data del pagamento si cambia dal modulo; vuota = non è pagata.
        v = a.salva(JSONObject().put("id", PonteServer.idJson(v.id)).put("dataPagamento", oggi.minusDays(1).toString())).voce
        assertEquals(oggi.minusDays(1).toString(), v.dataPagamento)
        v = a.salva(JSONObject().put("id", PonteServer.idJson(v.id)).put("dataPagamento", "")).voce
        assertTrue(v.aperta)
        assertEquals("", v.dataPagamento)
        assertEquals(0.0, v.pagato, 0.0)
        assertEquals(Fiscalita.Azione.PAGA, Fiscalita.azionePrincipale(v))

        // Si rimette com'era.
        assertTrue(Fiscalita.puoTogliere(v))
        assertEquals(1, a.togli(v.id))
        assertFalse(elencoFiscale(a, Fiscalita.SPESE, Fiscalita.Filtro.TUTTE, Fiscalita.TUTTI_GLI_ANNI, titolo).voci.any { it.id == v.id })
        p.esci()
    }

    @Test
    fun `un pagamento, Segna pagata, manca la quietanza, Non serve, Non è pagata`() = runBlocking {
        val p = ponteDi("manuel@esempio.it")
        val a = AzioniScadenze(p)
        val prima = elencoFiscale(a, Fiscalita.TASSE, Fiscalita.Filtro.DA_FARE).conteggi

        // 1. Il pagamento nuovo senza descrizione: la propone Wisper ("categoria · tipologia · anno"). La scadenza è fra dodici giorni.
        var v = a.salva(nuovaFiscale(Fiscalita.TASSE, "iva", "II trimestre", "", 410.0, oggi, oggi.plusDays(12))).voce
        assertEquals(Fiscalita.TASSE, v.sezione)
        assertEquals(Fiscalita.descrizioneProposta(Fiscalita.TASSE, "iva", "II trimestre", oggi.year), v.descrizione)
        assertEquals("Liquidazione IVA", v.categoriaNome)
        assertEquals(oggi.plusDays(12).toString(), v.scadenza)
        assertTrue(v.aperta)
        assertEquals("", v.dataPagamento)
        assertEquals(Fiscalita.Azione.PAGA, Fiscalita.azionePrincipale(v))
        assertEquals("Scadenza " + dataIt(v.scadenza) + " · anno di riferimento ${oggi.year}", Fiscalita.rigaTestata(v))
        val daFare = elencoFiscale(a, Fiscalita.TASSE, Fiscalita.Filtro.DA_FARE)
        assertEquals(prima.aperte + 1, daFare.conteggi.aperte)
        assertTrue(daFare.voci.any { it.id == v.id })
        assertTrue(oggi.year in daFare.anni)
        assertTrue(daFare.fiscale.categoria(Fiscalita.TASSE, "iva")!!.tipologieFisse)
        // Nello scadenziario di cassa c'è (sono soldi che usciranno), e dice che la scheda è in Fiscalità.
        val cassa = Scadenziario.daJson(p.leggiAzione("scadenziario", listOf("da" to oggi.toString(), "a" to oggi.plusDays(90).toString())))
        assertEquals(Fiscalita.TASSE, cassa.giorni.flatMap { it.righe }.first { it.tipo == "impegno" && it.id == v.id }.sezione)
        // Il calendario la trova nel suo giorno.
        assertTrue(a.elenco("tutte", da = oggi.plusDays(12).toString(), a = oggi.plusDays(12).toString()).voci.any { it.id == v.id })

        // 2. Segna pagata: la data, l'importo e "Ricordami la quietanza fra 5 giorni". Niente conto, niente movimento.
        v = a.pagaFuori(v.id, oggi, 410.0, ricordaQuietanza = true)
        assertEquals("pagato", v.stato)
        assertEquals(oggi.toString(), v.dataPagamento)
        assertEquals(410.0, v.pagatoFuori, 0.0)
        assertFalse(v.pagatoConMovimento)
        assertTrue(v.quietanzaAttesa)
        assertTrue("Quietanza" in v.documentiMancanti)
        assertEquals(Fiscalita.fraseMancano(v.documentiMancanti), v.statoDocumentiVisto)
        assertEquals(Fiscalita.Azione.QUIETANZA, Fiscalita.azionePrincipale(v))
        // Pagata ma con la quietanza che manca resta fra le cose da fare.
        assertTrue(elencoFiscale(a, Fiscalita.TASSE, Fiscalita.Filtro.DA_FARE).voci.any { it.id == v.id })
        var scheda = a.scheda(v.id)
        assertTrue("nessun movimento in banca", scheda.pagamenti.isEmpty())
        val promemoria = scheda.promemoriaQuietanza
        assertNotNull(promemoria)
        assertEquals(oggi.plusDays(Fiscalita.QUIETANZA_FRA_GIORNI.toLong()).toString(), promemoria!!.prossimo)
        // "Rimanda" sposta il promemoria e basta.
        a.rimandaPromemoria(promemoria.id, oggi.plusDays(9))
        assertEquals(oggi.plusDays(9).toString(), a.scheda(v.id).promemoriaQuietanza!!.prossimo)
        // Già pagata: non si paga due volte.
        try {
            a.pagaFuori(v.id, oggi, 10.0, ricordaQuietanza = false)
            fail("una voce pagata non si paga due volte")
        } catch (e: PonteServer.Rifiutato) {
            assertTrue(e.message.orEmpty().contains("già pagat"))
        }

        // 3. "Non serve": la quietanza non si aspetta più, la voce è chiusa davvero.
        scheda = a.quietanza(v.id, null)
        assertFalse(scheda.voce.quietanzaAttesa)
        assertTrue(scheda.voce.quietanzaNonServe)
        assertFalse("Quietanza" in scheda.voce.documentiMancanti)
        assertNull(scheda.promemoriaQuietanza)
        assertEquals(Fiscalita.Azione.NIENTE, Fiscalita.azionePrincipale(scheda.voce))
        assertFalse(elencoFiscale(a, Fiscalita.TASSE, Fiscalita.Filtro.DA_FARE).voci.any { it.id == v.id })
        // "Aspetto la quietanza": si torna indietro, col promemoria fra cinque giorni.
        scheda = a.aspettaQuietanza(v.id)
        assertTrue(scheda.voce.quietanzaAttesa)
        assertFalse(scheda.voce.quietanzaNonServe)
        assertEquals(oggi.plusDays(5).toString(), scheda.promemoriaQuietanza!!.prossimo)

        // 4. "Non è pagata": il pagamento si toglie, e la quietanza non si aspetta più.
        scheda = a.togliPagamento(v.id)
        v = scheda.voce
        assertTrue(v.aperta)
        assertEquals(0.0, v.pagato, 0.0)
        assertEquals("", v.dataPagamento)
        assertFalse(v.quietanzaAttesa)
        assertEquals(Fiscalita.Azione.PAGA, Fiscalita.azionePrincipale(v))
        try {
            a.togliPagamento(v.id)
            fail("una voce non pagata non ha un pagamento da togliere")
        } catch (e: PonteServer.Rifiutato) {
            assertTrue(e.message.orEmpty().contains("non è segnata pagata"))
        }

        // 5. Una tassa pagata aspetta la quietanza da sola, anche senza chiedere il promemoria; una spesa personale no.
        v = a.pagaFuori(v.id, oggi, 410.0, ricordaQuietanza = false)
        assertTrue(v.quietanzaAttesa)
        assertNull("senza la spunta non c'è il promemoria", a.scheda(v.id).promemoriaQuietanza)
        val spesa = a.salva(nuovaFiscale(Fiscalita.SPESE, "trasporto", "Abbonamento", "Abbonamento del treno $unico", 62.0, oggi)).voce
        assertFalse(a.pagaFuori(spesa.id, oggi, 62.0, ricordaQuietanza = false).quietanzaAttesa)
        a.togliPagamento(spesa.id)
        assertTrue(a.pagaFuori(spesa.id, oggi, 62.0, ricordaQuietanza = true).quietanzaAttesa)

        // Si rimette com'era: pagate non si tolgono, prima "Non è pagata".
        a.togliPagamento(spesa.id)
        assertEquals(1, a.togli(spesa.id))
        a.togliPagamento(v.id)
        assertEquals(1, a.togli(v.id))
        assertEquals(prima.aperte, elencoFiscale(a, Fiscalita.TASSE, Fiscalita.Filtro.DA_FARE).conteggi.aperte)
        p.esci()
    }

    @Test
    fun `la dichiarazione dei redditi, le nove parti, una parte libera, la consegna e il pacchetto`() = runBlocking {
        val p = ponteDi("manuel@esempio.it")
        val a = AzioniScadenze(p)
        val f5 = Fase5(p)

        // Senza anno il server apre quella che si sta preparando; le parti sono nove, nell'ordine di sempre, ognuna con la sua riga.
        val diBase = a.dichiarazioneAnno()
        assertEquals(Fiscalita.annoDichiarazioneDiBase(oggi, diBase.anni), diBase.anno)
        assertEquals(diBase.annoDiBase, diBase.anno)
        assertEquals(Fiscalita.PARTI.map { it.id }, diBase.parti.map { it.id })
        assertEquals(Fiscalita.PARTI.map { it.nome }, diBase.parti.map { it.nome })
        assertEquals(Fiscalita.PARTI.map { it.libera }, diBase.parti.map { it.libera })
        assertTrue(diBase.parti.all { it.riga.isNotBlank() })
        assertEquals(Fiscalita.nomeDichiarazione(diBase.anno), diBase.nome)
        assertTrue(diBase.anni.any { it.anno == oggi.year })
        assertTrue("i dati dello studio dalle Impostazioni", diBase.studio.isNotEmpty())

        // Un anno lontano, tutto per questa prova: la riga della dichiarazione nasce alla prima cosa che si scrive.
        val anno = 2090
        var d = a.salvaParte(anno, "immobili", stato = "fatto")
        assertEquals(anno, d.anno)
        assertTrue(d.id.isNotBlank())
        assertEquals("Dichiarazione 2091 · redditi 2090", d.nome)
        assertEquals("fatto", d.libera("immobili").stato)
        assertEquals("Fatto", d.parte("immobili")!!.riga)
        assertTrue(a.dichiarazioneAnno().anni.any { it.anno == anno })
        // Le note, senza toccare lo stato.
        d = a.salvaParte(anno, "immobili", note = "Nessuna variazione $unico")
        assertTrue(d.libera("immobili").note.startsWith("Nessuna variazione "))
        assertEquals("fatto", d.libera("immobili").stato)
        // "Non mi riguarda" e di nuovo "Da fare" su un'altra parte.
        d = a.salvaParte(anno, "crediti", stato = "non_serve")
        assertEquals("Non mi riguarda", d.parte("crediti")!!.riga)
        d = a.salvaParte(anno, "crediti", stato = "")
        assertEquals("", d.libera("crediti").stato)
        // Un documento allegato alla parte.
        val file = f5.carica("Visura $unico.pdf", "application/pdf", Fiscalita.idFileParte(anno, "immobili", System.nanoTime()), "impegno", pdf)
        d = a.allegaParte(anno, "immobili", file.id)
        val allegato = d.libera("immobili").allegati.single { it.idFile == file.id }
        assertTrue(allegato.nome.startsWith("Visura "))
        assertTrue(d.parte("immobili")!!.quantiAllegati >= 1)
        assertEquals(String(pdf), String(p.file(allegato.idFile).first))
        // La stessa dichiarazione si apre anche con l'id (i collegamenti di prima).
        assertEquals(d.anno, a.dichiarazioneAnno(idDichiarazione = d.id).anno)

        // Il promemoria per prepararla.
        val quando = LocalDate.of(anno + 1, 5, 15)
        a.promemoriaAnno(anno, "", quando)
        d = a.dichiarazioneAnno(anno)
        val promemoria = d.promemoriaAttivo
        assertNotNull(promemoria)
        assertEquals(quando.toString(), promemoria!!.prossimo.ifBlank { promemoria.data })
        a.promemoriaAnno(anno, promemoria.id, quando.plusDays(10))
        assertEquals(quando.plusDays(10).toString(), a.dichiarazioneAnno(anno).promemoriaAttivo!!.let { it.prossimo.ifBlank { it.data } })
        a.chiudiPromemoria(promemoria.id)
        assertNull(a.dichiarazioneAnno(anno).promemoriaAttivo)

        // "Segna consegnata" e "Riapri".
        a.consegnaAnno(anno, true)
        d = a.dichiarazioneAnno(anno)
        assertTrue(d.consegnata)
        assertTrue(Fiscalita.segnaleDichiarazione(d).testo.startsWith("Consegnata il "))
        assertTrue(d.parte("sintesi")!!.riga.startsWith("Consegnata il "))
        assertTrue(a.dichiarazioneAnno().anni.first { it.anno == anno }.consegnata)
        a.consegnaAnno(anno, false)
        assertFalse(a.dichiarazioneAnno(anno).consegnata)

        // Lo ZIP coi documenti e il riepilogo.
        val (nome, zip) = a.pacchettoAnno(anno)
        assertTrue(nome.endsWith(".zip"))
        assertEquals("PK", String(zip.copyOfRange(0, 2)))

        // Si rimette com'era: il documento tolto, le note e lo stato vuoti.
        d = a.togliAllegatoParte(allegato.id)
        assertFalse(d.libera("immobili").allegati.any { it.id == allegato.id })
        d = a.salvaParte(anno, "immobili", note = "", stato = "")
        assertEquals("", d.libera("immobili").stato)
        assertEquals("", d.libera("immobili").note)
        p.esci()
    }

    @Test
    fun `un'entrata attesa di Banche si incassa col conto, il suo documento è il riscontro, si richiama per la dichiarazione`() = runBlocking {
        val p = ponteDi("manuel@esempio.it")
        val a = AzioniScadenze(p)
        val titolo = "Rimborso di prova $unico"
        var v = a.salva(nuovaEntrata(titolo, oggi.minusDays(2), 120.0, "rimborso")).voce
        assertTrue(v.entrata)
        assertFalse("un'entrata non ha mai una sezione", v.fiscale)
        assertTrue(v.scaduto)
        assertEquals(Segnale("Scaduto", ColoreStato.ROSSO), RegoleScadenze.segnaleSoldi(v))
        assertEquals("+ 120,00 €", RegoleScadenze.importoRiga(v))
        assertEquals("Registra l'incasso", RegoleScadenze.testoGiallo(v, RegoleScadenze.giallo(v, v.puoScrivere)))
        // Sta in Banche › Entrate attese, non in Fiscalità.
        val entrate = a.elenco(Filtro.SCADUTE.segmento, titolo, sezione = "banche")
        assertEquals("banche", entrate.sezione)
        val scadute = RegoleScadenze.gruppi(entrate.voci, oggi).single()
        assertEquals("scadute", scadute.chiave)
        assertEquals("+ 120,00 €", scadute.totale)
        assertTrue(a.elenco(Filtro.APERTE.segmento, titolo, sezione = "banche").voci.any { it.id == v.id })
        assertTrue(a.elenco(Filtro.APERTE.segmento, sezione = "banche").voci.all { it.entrata })
        for (sezione in Fiscalita.SEZIONI) assertFalse(a.elenco("tutte", titolo, sezione = sezione, anno = Fiscalita.TUTTI_GLI_ANNI).voci.any { it.id == v.id })
        assertTrue("rimborso" in entrate.categorie)

        // I promemoria: le scorciatoie e il salvataggio.
        val lista = RegoleScadenze.aggiungiPromemoria(RegoleScadenze.aggiungiPromemoria(RegoleScadenze.righeDa(a.scheda(v.id).promemoria), 7), -3)
        assertNull(RegoleScadenze.errorePromemoria(lista))
        val conPromemoria = a.salvaPromemoria(v.id, lista)
        assertEquals(lista, RegoleScadenze.righeDa(conPromemoria.promemoria))
        // Le frasi del server cominciano come quelle del telefono (il server aggiunge "finché resta aperta").
        lista.zip(conPromemoria.promemoriaScadenza.sortedWith(compareByDescending<PromemoriaVoce> { it.giorni }.thenBy { it.ripetiGiorni ?: 0 })).forEach { (mia, sua) ->
            assertTrue(sua.frase + " / " + RegoleScadenze.frasePromemoria(mia), sua.frase.startsWith(RegoleScadenze.frasePromemoria(mia)))
        }

        // Incassata in parte, poi tutta, col riscontro atteso: qui il conto e il movimento ci sono.
        val parte = a.paga(v.id, 20.0, oggi, "", "contanti", false, null)
        assertTrue(parte.idMovimento.isNotBlank())
        // Scaduta e incassata solo in parte: per il server resta "Scaduto" (conta di più), lo stato dice in parte.
        assertEquals("in_parte", parte.voce!!.stato)
        assertEquals("Scaduto", parte.voce!!.statoVisto)
        assertEquals(100.0, parte.voce!!.daPagare!!, 0.0)
        assertEquals(Giallo.PAGA, RegoleScadenze.giallo(parte.voce!!, true))
        val resto = a.paga(v.id, 100.0, oggi, "", "bonifico", true, RichiestaQuietanza())
        v = resto.voce!!
        assertEquals("Incassato", v.statoVisto)
        assertTrue(v.quietanzaAttesa)
        assertEquals(listOf(Segnale("Incassato", ColoreStato.VERDE), Segnale("Manca riscontro dell'incasso", ColoreStato.ROSSO)), RegoleScadenze.segnaliRiga(v))
        assertEquals("Allega il riscontro", RegoleScadenze.testoGiallo(v, RegoleScadenze.giallo(v, v.puoScrivere)))
        assertEquals(2, a.scheda(v.id).pagamenti.size)
        // "Non serve": la richiesta si chiude senza documento.
        val senza = a.quietanza(v.id, null)
        assertFalse(senza.voce.quietanzaAttesa)
        assertEquals(Giallo.NIENTE, RegoleScadenze.giallo(senza.voce, true))
        // E si può chiedere di nuovo.
        assertTrue(a.quietanza(v.id, RichiestaQuietanza(3, null)).voce.quietanzaAttesa)
        a.quietanza(v.id, null)

        // "Da richiamare per la dichiarazione" resta per le entrate: finisce fra gli Altri redditi di quell'anno.
        val anno = RegoleScadenze.annoImpostaVoce(v.scadenza, oggi)
        val (richiamata, raccolta) = a.richiama(v.id, "", anno, "Da dichiarare", true)
        assertEquals(anno, raccolta.annoImposta)
        assertEquals(Fiscalita.nomeDichiarazione(anno), raccolta.nome)
        assertTrue(a.raccolte().any { it.id == raccolta.id })
        assertEquals(raccolta.id, a.scheda(v.id).voce.dichiarazioni.single().idDichiarazione)
        var d = a.dichiarazioneAnno(anno)
        val fraGliAltri = d.altriRedditi.first { it.idImpegno == v.id }
        assertEquals(richiamata.id, fraGliAltri.id)
        assertEquals(titolo, fraGliAltri.descrizione)
        assertTrue(fraGliAltri.daVerificare)
        assertEquals("Da dichiarare", fraGliAltri.note)
        assertFalse("non è una spesa personale né un pagamento", (d.categorie.flatMap { it.voci } + d.pagamenti).any { it.id == v.id })
        a.noteVoceRaccolta(fraGliAltri.id, "Portata al commercialista", false)
        assertEquals("Portata al commercialista", a.dichiarazioneAnno(anno).altriRedditi.first { it.id == fraGliAltri.id }.note)
        // "Non richiamarla più": esce dalla dichiarazione, l'entrata resta.
        a.togliVoceRaccolta(fraGliAltri.id)
        d = a.dichiarazioneAnno(anno)
        assertFalse(d.altriRedditi.any { it.idImpegno == v.id })
        assertTrue(a.scheda(v.id).voce.dichiarazioni.isEmpty())

        // Un'entrata non si paga "fuori dalla banca": "Non è pagata" non è per lei, il movimento si annulla da Banche.
        try {
            a.togliPagamento(v.id)
            fail("un'entrata incassata con un movimento si annulla da Banche")
        } catch (e: PonteServer.Rifiutato) {
            assertTrue(e.message.orEmpty().contains("movimento"))
        }

        // Si rimette com'era.
        a.annullaPagamento(resto.idMovimento)
        a.annullaPagamento(parte.idMovimento)
        assertEquals(1, a.togli(v.id))
        p.esci()
    }

    @Test
    fun `chi non vede Banche non legge né Fiscalità né le entrate, chi legge non scrive`() = runBlocking {
        val marco = ponteDi("marco@esempio.it")
        for (sezione in listOf("", Fiscalita.SPESE, Fiscalita.TASSE, "banche")) {
            try {
                AzioniScadenze(marco).elenco(Filtro.APERTE.segmento, sezione = sezione)
                fail("il collaboratore non vede le voci ($sezione)")
            } catch (_: PonteServer.Rifiutato) {
            }
        }
        try {
            AzioniScadenze(marco).dichiarazioneAnno()
            fail("il collaboratore non vede la dichiarazione")
        } catch (_: PonteServer.Rifiutato) {
        }
        marco.esci()
        val lettura = ponteDi("lettura@esempio.it")
        val a = AzioniScadenze(lettura)
        val puoLeggere = runCatching { a.elenco(Filtro.TUTTE.segmento) }
        // Chi ha solo la lettura, se vede Banche, non ha voci su cui scrivere e il server rifiuta le scritture.
        puoLeggere.onSuccess { e -> assertTrue(e.voci.none { it.puoScrivere }) }
        try {
            a.salva(nuovaFiscale(Fiscalita.SPESE, "altre_spese", "", "Non deve nascere $unico", 10.0, oggi))
            fail("chi legge non scrive")
        } catch (_: PonteServer.Rifiutato) {
        }
        try {
            a.salvaParte(2090, "immobili", stato = "fatto")
            fail("chi legge non scrive nella dichiarazione")
        } catch (_: PonteServer.Rifiutato) {
        }
        lettura.esci()
    }
}
