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
 * Lo scadenziario di spese ed entrate contro il server di prova vero (scadenziario.md). Si lancia come le altre:
 *
 *     node server/prove/telefono.js            (--giri 2: due giri di fila sullo stesso server)
 *
 * Senza WISPER_SERVER_PROVA si salta. L'esempio dell'assicurazione dall'inizio alla fine, con le stesse azioni
 * che fanno le schermate: voce nuova senza importo → l'importo → la polizza allegata (non segna pagato) → il
 * pagamento con la quietanza attesa (resta fra le aperte con "Manca quietanza") → da richiamare per la
 * dichiarazione → la quietanza allegata → la raccolta pronta e il suo ZIP. Ogni giro fa le sue voci (nomi unici)
 * e alla fine le toglie: gli altri conti del server restano com'erano.
 */
class ServerDiProvaScadenzeTest {
    private val indirizzo = ServerDiProva.indirizzo

    @Before
    fun soloColServer() = assumeTrue("Server di prova spento: prove saltate", indirizzo.isNotBlank())

    private fun ponte(token: String) = PonteServer({ indirizzo }, { token }, { mapOf("disp" to "prova-app-scad", "dispNome" to "prove unitarie", "app" to "telefono prove") })

    private fun ponteDi(email: String): PonteServer = runBlocking { ponte(ponte("").accedi(email, "prova").token) }

    private val oggi: LocalDate get() = ServerDiProva.oggi

    private val unico: String get() = System.nanoTime().toString(36)

    private val pdf = "%PDF-1.4\n% documento di prova dello scadenziario\n".toByteArray()

    private fun nuovaVoce(titolo: String, scadenza: LocalDate, importo: Double?, categoria: String, entrata: Boolean = false, ricorrenza: RegoleScadenze.RegolaRipeti? = null) = JSONObject()
        .put("verso", if (entrata) "entrata" else "uscita").put("tipo", "altro").put("descrizione", titolo).put("categoria", categoria).put("scadenza", scadenza.toString())
        .put("importo", importo ?: JSONObject.NULL).put("beneficiario", "Assicurazioni Esempio Spa").put("iban", RegoleScadenze.ibanPulito("IT60 X054 2811 1010 0000 0123 456"))
        .put("causale", "Polizza di esempio 123456").put("ricorrenza", ricorrenza?.let { JSONObject().put("regola", it.regola).put("ogni", it.ogni) } ?: JSONObject.NULL)
        .put("promemoria", JSONArray().apply { RegoleScadenze.PROMEMORIA_DI_BASE.forEach { put(it.perServer()) } })

    @Test
    fun `l'assicurazione dall'inizio alla fine, pagata ma aperta finché manca la quietanza`() = runBlocking {
        val p = ponteDi("manuel@esempio.it")
        val a = AzioniScadenze(p)
        val f5 = Fase5(p)
        val titolo = "Polizza RC professionale $unico"
        val prima = a.elenco(Filtro.APERTE.segmento).conteggi

        // 1. La voce nuova, senza importo, che si ripete ogni anno, coi promemoria di base.
        val nata = a.salva(nuovaVoce(titolo, oggi.plusDays(10), null, "assicurazione", ricorrenza = RegoleScadenze.regolaDi(RegoleScadenze.Ripeti.ANNO)))
        var v = nata.voce
        assertNull(v.importo)
        assertTrue(v.importoDaScrivere)
        assertEquals("da scrivere", RegoleScadenze.importoRiga(v))
        assertEquals("Da pagare", v.statoVisto)
        assertEquals("ogni anno", v.ripete)
        assertEquals(RegoleScadenze.Ripeti.ANNO, RegoleScadenze.ripetiDi(v.ricorrenza))
        assertEquals("IT60X0542811101000000123456", v.iban)
        assertEquals(2, v.promemoriaAttivi)
        assertEquals(Giallo.PAGA, RegoleScadenze.giallo(v, v.puoScrivere))
        assertEquals(listOf(Segnale("Da pagare", ColoreStato.BLU)), RegoleScadenze.segnaliRiga(v))
        var scheda = a.scheda(v.id)
        assertEquals(RegoleScadenze.PROMEMORIA_DI_BASE, RegoleScadenze.righeDa(scheda.promemoria))
        val aperte = a.elenco(Filtro.APERTE.segmento)
        // Una in più (due se il server ha già fatto nascere anche il periodo dell'anno dopo).
        assertTrue(aperte.conteggi.aperte > prima.aperte)
        val gruppo = RegoleScadenze.gruppi(aperte.voci, oggi).first { g -> g.voci.any { it.id == v.id } }
        assertEquals("fra dieci giorni: più avanti", "avanti", gruppo.chiave)
        assertTrue(a.elenco(Filtro.DA_PAGARE.segmento, titolo).voci.any { it.id == v.id })
        // Il calendario la trova nel suo giorno.
        assertTrue(a.elenco("tutte", da = oggi.plusDays(10).toString(), a = oggi.plusDays(10).toString()).voci.any { it.id == v.id })

        // 2. L'importo, solo di questo periodo.
        v = a.scriviImporto(v.id, 640.0, v.inSerie)
        assertEquals(640.0, v.importo!!, 0.0)
        assertEquals(640.0, v.daPagare!!, 0.0)
        assertFalse(v.importoDaScrivere)

        // 3. La polizza allegata: allegare non segna pagato.
        val polizza = f5.carica("Polizza $unico.pdf", "application/pdf", RegoleScadenze.idFileVoce(v.id, System.nanoTime()), "impegno", pdf)
        scheda = a.allega(v.id, polizza.id, RegoleScadenze.ruoloProposto(v))
        assertEquals("iniziale", scheda.allegati.single().ruolo)
        assertTrue("allegare non segna pagato", scheda.voce.aperta)
        assertEquals("completi", scheda.voce.statoDocumenti)
        assertEquals(listOf(Segnale("Da pagare", ColoreStato.BLU)), RegoleScadenze.segnaliRiga(scheda.voce))
        assertEquals("altro", RegoleScadenze.ruoloProposto(scheda.voce))
        // Il file si riscarica uguale.
        assertEquals(String(pdf), String(p.file(scheda.allegati.single().idFile).first))

        // 4. Il pagamento con la quietanza attesa: i soldi sono a posto, i documenti no.
        assertTrue(RegoleScadenze.quietanzaDiBase(scheda.voce))
        assertNull(RegoleScadenze.erroreImportoPagamento(640.0, scheda.voce.daPagare))
        val fatto = a.paga(v.id, 640.0, oggi, "", RegoleScadenze.modalitaDiBase(scheda.voce), false, RichiestaQuietanza(fraGiorni = 5, ripetiGiorni = 7))
        assertTrue(fatto.idMovimento.isNotBlank())
        v = fatto.voce!!
        assertEquals("pagato", v.stato)
        assertFalse(v.aperta)
        assertTrue(v.quietanzaAttesa)
        assertEquals("mancano", v.statoDocumenti)
        assertEquals(listOf(Segnale("Pagato", ColoreStato.VERDE), Segnale("Manca quietanza", ColoreStato.ROSSO)), RegoleScadenze.segnaliRiga(v))
        assertEquals(Giallo.QUIETANZA, RegoleScadenze.giallo(v, v.puoScrivere))
        assertEquals("Allega la quietanza", RegoleScadenze.testoGiallo(v, Giallo.QUIETANZA))
        assertEquals("quietanza", RegoleScadenze.ruoloProposto(v))
        // Resta fra le aperte, nel gruppo dei documenti da caricare, e fra le quietanze.
        val dopoPagata = a.elenco(Filtro.APERTE.segmento)
        assertEquals("documenti", RegoleScadenze.gruppi(dopoPagata.voci, oggi).first { g -> g.voci.any { it.id == v.id } }.chiave)
        assertEquals(prima.quietanze + 1, dopoPagata.conteggi.quietanze)
        assertTrue(a.elenco(Filtro.QUIETANZE.segmento).voci.any { it.id == v.id })
        assertFalse(a.elenco(Filtro.DA_PAGARE.segmento, titolo).voci.any { it.id == v.id })
        scheda = a.scheda(v.id)
        assertEquals(640.0, scheda.pagamenti.single().importo!!, 0.0)
        assertEquals("bonifico", scheda.pagamenti.single().modalita)
        val promemoria = scheda.promemoriaQuietanza
        assertNotNull(promemoria)
        assertEquals(oggi.plusDays(5).toString(), promemoria!!.prossimo)
        assertEquals(7, promemoria.ripetiGiorni)
        assertEquals("Manca la quietanza · promemoria il ${dataBreve(oggi.plusDays(5).toString())}, poi ogni 7 giorni", RegoleScadenze.fraseQuietanzaAttesa(v, promemoria))
        // Rimandarlo lo sposta e basta.
        a.rimandaPromemoria(promemoria.id, oggi.plusDays(9))
        assertEquals(oggi.plusDays(9).toString(), a.scheda(v.id).promemoriaQuietanza!!.prossimo)
        // Già pagata: un secondo pagamento è rifiutato.
        try {
            a.paga(v.id, 10.0, oggi, "", "bonifico", false, null)
            fail("una voce pagata non si paga due volte")
        } catch (e: PonteServer.Rifiutato) {
            assertTrue(e.message.orEmpty().contains("già pagat"))
        }

        // 5. Da richiamare per la dichiarazione dei redditi: la raccolta dell'anno nasce da sola.
        val anno = RegoleScadenze.annoImpostaVoce(v.scadenza, oggi)
        val (richiamata, raccolta) = a.richiama(v.id, "", anno, "Detraibile", true)
        assertEquals(anno, raccolta.annoImposta)
        assertFalse(richiamata.completa)
        assertTrue(richiamata.mancano.any { it.equals("Quietanza", ignoreCase = true) })
        assertEquals("Mancano documenti", richiamata.statoRaccolta)
        assertTrue(a.elenco(Filtro.DICHIARAZIONE.segmento).voci.any { it.id == v.id })
        assertTrue(a.raccolte().any { it.id == raccolta.id })
        var laRaccolta = a.raccolta(raccolta.id)
        val nellaRaccolta = laRaccolta.voci.first { it.idImpegno == v.id }
        assertEquals("Mancano documenti", RegoleScadenze.gruppiRaccolta(laRaccolta.voci).first { g -> g.second.any { it.id == nellaRaccolta.id } }.first)
        assertTrue(nellaRaccolta.daVerificare)
        assertEquals(raccolta.id, a.scheda(v.id).voce.dichiarazioni.single().idDichiarazione)

        // 6. La quietanza allegata chiude la richiesta: adesso la voce è chiusa davvero.
        val quietanza = f5.carica("Quietanza $unico.pdf", "application/pdf", RegoleScadenze.idFileVoce(v.id, System.nanoTime()), "impegno", (String(pdf) + "quietanza\n").toByteArray())
        scheda = a.allega(v.id, quietanza.id, "quietanza")
        v = scheda.voce
        assertEquals("arrivata", v.quietanza)
        assertFalse(v.quietanzaAttesa)
        assertEquals("completi", v.statoDocumenti)
        assertEquals(Giallo.NIENTE, RegoleScadenze.giallo(v, v.puoScrivere))
        assertEquals(1, RegoleScadenze.segnaliRiga(v).size)
        assertNull(scheda.promemoriaQuietanza)
        assertEquals(listOf("iniziale", "quietanza"), scheda.allegati.map { it.ruolo })
        assertFalse(a.elenco(Filtro.APERTE.segmento).voci.any { it.id == v.id })
        assertEquals("chiuse", RegoleScadenze.gruppi(a.elenco(Filtro.TUTTE.segmento, titolo).voci, oggi).first { g -> g.voci.any { it.id == v.id } }.chiave)
        laRaccolta = a.raccolta(raccolta.id)
        assertTrue(laRaccolta.voci.first { it.idImpegno == v.id }.completa)
        assertEquals("Pronta", laRaccolta.voci.first { it.idImpegno == v.id }.statoRaccolta)

        // 7. Lo ZIP coi documenti e il riepilogo.
        val (nome, zip) = a.pacchetto(raccolta.id)
        assertTrue(nome.endsWith(".zip"))
        assertEquals("PK", String(zip.copyOfRange(0, 2)))

        // 8. Note e verifica, consegnata e riaperta.
        a.noteVoceRaccolta(nellaRaccolta.id, "Portata al commercialista", false)
        assertEquals("Portata al commercialista", a.raccolta(raccolta.id).voci.first { it.id == nellaRaccolta.id }.note)
        a.consegnaVoceRaccolta(nellaRaccolta.id, true)
        assertEquals("Consegnate", RegoleScadenze.gruppiRaccolta(a.raccolta(raccolta.id).voci).first { g -> g.second.any { it.id == nellaRaccolta.id } }.first)
        a.consegnaVoceRaccolta(nellaRaccolta.id, false)

        // 9. Si rimette com'era: non si richiama più, il pagamento si annulla (come "Annulla" dell'avviso) e la serie si toglie.
        a.togliVoceRaccolta(nellaRaccolta.id)
        assertFalse(a.raccolta(raccolta.id).voci.any { it.id == nellaRaccolta.id })
        try {
            a.togli(v.id, "tutte")
            fail("coi soldi registrati prima si annulla il pagamento")
        } catch (e: PonteServer.Rifiutato) {
            assertTrue(e.message.orEmpty().contains("pagamenti"))
        }
        a.annullaPagamento(fatto.idMovimento)
        v = a.scheda(v.id).voce
        assertTrue("annullato il pagamento torna da pagare", v.aperta)
        assertEquals(0.0, v.pagato, 0.0)
        assertTrue(RegoleScadenze.puoTogliere(v))
        assertTrue(a.togli(v.id, "tutte") >= 1)
        assertFalse(a.elenco(Filtro.TUTTE.segmento, titolo).voci.any { it.id == v.id })
        assertEquals(prima.aperte, a.elenco(Filtro.APERTE.segmento).conteggi.aperte)
        p.esci()
    }

    @Test
    fun `un'entrata si incassa e il suo documento è il riscontro, una proposta si conferma, i promemoria si cambiano`() = runBlocking {
        val p = ponteDi("manuel@esempio.it")
        val a = AzioniScadenze(p)
        val titolo = "Rimborso di prova $unico"
        var v = a.salva(nuovaVoce(titolo, oggi.minusDays(2), 120.0, "rimborso", entrata = true)).voce
        assertTrue(v.entrata)
        assertTrue(v.scaduto)
        assertEquals(Segnale("Scaduto", ColoreStato.ROSSO), RegoleScadenze.segnaleSoldi(v))
        assertEquals("+ 120,00 €", RegoleScadenze.importoRiga(v))
        assertEquals("Registra l'incasso", RegoleScadenze.testoGiallo(v, RegoleScadenze.giallo(v, v.puoScrivere)))
        val scadute = RegoleScadenze.gruppi(a.elenco(Filtro.SCADUTE.segmento, titolo).voci, oggi).single()
        assertEquals("scadute", scadute.chiave)
        assertEquals("+ 120,00 €", scadute.totale)
        assertTrue(a.elenco(Filtro.DA_INCASSARE.segmento, titolo).voci.any { it.id == v.id })

        // I promemoria: le scorciatoie e il salvataggio.
        val lista = RegoleScadenze.aggiungiPromemoria(RegoleScadenze.aggiungiPromemoria(RegoleScadenze.righeDa(a.scheda(v.id).promemoria), 7), -3)
        assertNull(RegoleScadenze.errorePromemoria(lista))
        val conPromemoria = a.salvaPromemoria(v.id, lista)
        assertEquals(lista, RegoleScadenze.righeDa(conPromemoria.promemoria))
        // Le frasi del server cominciano come quelle del telefono (il server aggiunge "finché resta aperta").
        lista.zip(conPromemoria.promemoriaScadenza.sortedWith(compareByDescending<PromemoriaVoce> { it.giorni }.thenBy { it.ripetiGiorni ?: 0 })).forEach { (mia, sua) ->
            assertTrue(sua.frase + " / " + RegoleScadenze.frasePromemoria(mia), sua.frase.startsWith(RegoleScadenze.frasePromemoria(mia)))
        }

        // Incassata in parte, poi tutta, col riscontro atteso.
        val parte = a.paga(v.id, 20.0, oggi, "", "contanti", false, null)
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

        // Si rimette com'era.
        a.annullaPagamento(resto.idMovimento)
        a.annullaPagamento(parte.idMovimento)
        assertEquals(1, a.togli(v.id))
        p.esci()
    }

    @Test
    fun `chi non vede Banche non legge le voci, chi legge non scrive`() = runBlocking {
        val marco = ponteDi("marco@esempio.it")
        try {
            AzioniScadenze(marco).elenco(Filtro.APERTE.segmento)
            fail("il collaboratore non vede spese ed entrate")
        } catch (_: PonteServer.Rifiutato) {
        }
        marco.esci()
        val lettura = ponteDi("lettura@esempio.it")
        val a = AzioniScadenze(lettura)
        val puoLeggere = runCatching { a.elenco(Filtro.TUTTE.segmento) }
        // Chi ha solo la lettura, se vede Banche, non ha voci su cui scrivere e il server rifiuta le scritture.
        puoLeggere.onSuccess { e -> assertTrue(e.voci.none { it.puoScrivere }) }
        try {
            a.salva(nuovaVoce("Non deve nascere $unico", oggi.plusDays(3), 10.0, "prova"))
            fail("chi legge non scrive")
        } catch (_: PonteServer.Rifiutato) {
        }
        lettura.esci()
    }
}
