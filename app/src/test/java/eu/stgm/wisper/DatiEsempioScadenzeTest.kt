package eu.stgm.wisper

import eu.stgm.wisper.rapportino.ColoreStato
import eu.stgm.wisper.rapportino.EsecutoreFase4
import eu.stgm.wisper.rapportino.Fiscalita
import eu.stgm.wisper.rapportino.RegoleScadenze
import eu.stgm.wisper.rapportino.RegoleScadenze.Filtro
import eu.stgm.wisper.rapportino.RegoleScadenze.Giallo
import eu.stgm.wisper.rapportino.RichiestaQuietanza
import eu.stgm.wisper.rapportino.Segnale
import eu.stgm.wisper.rapportino.ServizioFase4
import eu.stgm.wisper.rapportino.dataBreve
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Fiscalità e le entrate attese di Banche nella visita guidata (EsempioFase4): le pagine hanno da mostrare (le due
 * parti di Fiscalità coi loro filtri, la scheda di ogni voce, la dichiarazione dei redditi con le nove parti, le
 * entrate attese, il calendario) e quello che si prova a salvare dice che è un esempio. In più giorni diversi: i
 * dati si spostano con oggi.
 */
class DatiEsempioScadenzeTest {
    private val esecutore = object : EsecutoreFase4 {
        override suspend fun <T> esegui(lavoro: suspend () -> T): Result<T> = runCatching { lavoro() }
    }

    private fun servizio(oggi: LocalDate) = ServizioFase4(EsempioFase4(oggi), null, esecutore).scadenze

    /** Il giorno dei prototipi, un lunedì, l'ultimo dell'anno e il 29 febbraio. */
    private val giorni = listOf(LocalDate.of(2026, 10, 22), LocalDate.of(2026, 11, 30), LocalDate.of(2026, 12, 31), LocalDate.of(2028, 2, 29))

    @Test
    fun `le entrate attese di Banche, ogni filtro ha le sue voci e i conteggi tornano`() = runBlocking {
        for (oggi in giorni) {
            val s = servizio(oggi)
            val aperte = s.entrate(Filtro.APERTE.segmento).getOrThrow()
            val c = aperte.conteggi
            assertEquals("$oggi", oggi.toString(), aperte.oggi)
            assertEquals("banche", aperte.sezione)
            for (f in RegoleScadenze.FILTRI_ENTRATE) {
                val e = s.entrate(f.segmento).getOrThrow()
                assertEquals("$oggi ${f.segmento}", f.segmento, e.segmento)
                assertTrue("$oggi ${f.segmento}: solo entrate, senza sezione", e.voci.all { it.entrata && !it.fiscale })
                if (f != Filtro.TUTTE) assertEquals("$oggi ${f.segmento}", RegoleScadenze.quante(f, c), e.voci.size)
                assertEquals("gli stessi conteggi in ogni filtro", c, e.conteggi)
            }
            // Una parcella scaduta, poi l'affitto del garage e l'altra parcella più avanti.
            val g = RegoleScadenze.gruppi(aperte.voci, oggi)
            assertEquals("$oggi", listOf("scadute", "avanti"), g.map { it.chiave })
            assertTrue(g[0].totale.startsWith("+ "))
            assertEquals("fattura", g[0].voci.single().soldiDi)
            assertEquals("Affitto del garage", g[1].voci.first().descrizione)
            assertEquals(3, s.entrate(Filtro.TUTTE.segmento).getOrThrow().voci.size)
            assertEquals(1, c.scadute)
            assertEquals(0, c.quietanze)
            assertEquals(0, c.proposte)
            assertEquals("il garage è richiamato per la dichiarazione", 1, c.dichiarazione)
            assertEquals(listOf("Aperte", "Scadute · 1", "Riscontri", "Dichiarazione · 1", "Tutte"), RegoleScadenze.pilloleEntrate(c).map { it.second })
            // Le categorie libere sono solo quelle delle entrate.
            assertEquals(listOf("affitto", "compenso"), aperte.categorie)
            // La ricerca.
            assertEquals(listOf("Affitto del garage"), s.entrate(Filtro.TUTTE.segmento, "garage").getOrThrow().voci.map { it.descrizione })
            assertTrue(s.entrate(Filtro.APERTE.segmento, "zzz").getOrThrow().voci.isEmpty())
        }
    }

    @Test
    fun `Fiscalità, le due parti coi filtri, l'anno, la categoria e i totali`() = runBlocking {
        for (oggi in giorni) {
            val s = servizio(oggi)
            val anno = oggi.year.toString()
            val daFare = Fiscalita.Filtro.DA_FARE.segmento
            val tutte = Fiscalita.Filtro.TUTTE.segmento

            // Spese personali: la polizza pagata che aspetta la quietanza resta fra le cose da fare, con le tre ancora da pagare.
            val spese = s.fiscali(Fiscalita.SPESE, daFare).getOrThrow()
            assertEquals("$oggi", Fiscalita.SPESE, spese.sezione)
            assertTrue(spese.voci.all { it.sezione == Fiscalita.SPESE && it.fiscale && !it.entrata })
            assertEquals(listOf("Polizza RC professionale", "Affitto ufficio", "Telefono e internet dell'ufficio", "Luce e gas dell'ufficio"), spese.voci.map { it.descrizione })
            assertEquals("quello che resta da pagare", 992.3, Fiscalita.totaleGruppo(Fiscalita.Filtro.DA_FARE, spese.totali), 0.001)
            assertEquals(0, spese.conteggi.proposte)
            assertEquals(listOf(Fiscalita.Filtro.DA_FARE, Fiscalita.Filtro.TUTTE), Fiscalita.pillole(Fiscalita.SPESE, spese.conteggi.proposte, Fiscalita.Filtro.DA_FARE).map { it.first })
            assertTrue(oggi.year in spese.anni)
            assertEquals(Fiscalita.CATEGORIE_SPESE.map { it.id }, spese.fiscale.spese.map { it.id })
            // Le tipologie già usate si propongono (dove non sono un elenco fisso).
            assertEquals(listOf("Telefono", "Luce e gas"), spese.fiscale.categoria(Fiscalita.SPESE, "attivita")!!.tipologie)
            assertFalse(spese.fiscale.categoria(Fiscalita.SPESE, "attivita")!!.tipologieFisse)
            assertTrue(spese.fiscale.categoria(Fiscalita.TASSE, "iva")!!.tipologieFisse)

            val polizza = spese.voci.first()
            assertEquals("pagato", polizza.stato)
            assertTrue(polizza.quietanzaAttesa)
            assertEquals(640.0, polizza.pagatoFuori, 0.0)
            assertFalse(polizza.pagatoConMovimento)
            assertEquals(oggi.minusDays(7).toString(), polizza.dataPagamento)
            assertEquals(Segnale("Pagato il " + dataBreve(polizza.dataPagamento), ColoreStato.VERDE), Fiscalita.segnaleSoldi(polizza))
            assertEquals(Segnale("Manca la quietanza", ColoreStato.ROSSO), Fiscalita.segnaleDocumenti(polizza))
            assertEquals(Fiscalita.Azione.QUIETANZA, Fiscalita.azionePrincipale(polizza))
            assertTrue(Fiscalita.sottoRiga(polizza, oggi).endsWith(" · Assicurazioni · RC professionale"))
            // L'affitto ha il suo documento: niente pillola dei documenti. Il telefono non ha né importo né documento.
            val affitto = spese.voci[1]
            assertNull(Fiscalita.segnaleDocumenti(affitto))
            assertEquals(Fiscalita.Azione.PAGA, Fiscalita.azionePrincipale(affitto))
            val telefono = spese.voci[2]
            assertNull(telefono.importo)
            assertEquals(Segnale("Manca il documento", ColoreStato.ROSSO), Fiscalita.segnaleDocumenti(telefono))
            assertEquals(Fiscalita.Azione.IMPORTO, Fiscalita.azionePrincipale(telefono))

            // Tutte, con l'anno di riferimento: le stesse quattro, col totale intero; un altro anno è vuoto, "tutti" no.
            val speseAnno = s.fiscali(Fiscalita.SPESE, tutte, anno).getOrThrow()
            assertEquals(4, speseAnno.voci.size)
            assertEquals(1632.3, Fiscalita.totaleGruppo(Fiscalita.Filtro.TUTTE, speseAnno.totali), 0.001)
            assertTrue(s.fiscali(Fiscalita.SPESE, tutte, (oggi.year - 1).toString()).getOrThrow().voci.isEmpty())
            assertEquals(4, s.fiscali(Fiscalita.SPESE, tutte, Fiscalita.TUTTI_GLI_ANNI).getOrThrow().voci.size)
            // La categoria (il codice) e la ricerca.
            assertEquals(listOf("Telefono e internet dell'ufficio", "Luce e gas dell'ufficio"), s.fiscali(Fiscalita.SPESE, tutte, anno, categoria = "attivita").getOrThrow().voci.map { it.descrizione })
            assertEquals(listOf("Luce e gas dell'ufficio"), s.fiscali(Fiscalita.SPESE, tutte, anno, testo = "luce e gas").getOrThrow().voci.map { it.descrizione })
            assertTrue(s.fiscali(Fiscalita.SPESE, daFare, testo = "zzz").getOrThrow().voci.isEmpty())

            // Pagamenti e tasse: tre da fare (una è la proposta di Wisper); il contributo pagato con la quietanza solo in Tutte.
            val tasse = s.fiscali(Fiscalita.TASSE, daFare).getOrThrow()
            assertEquals(listOf("IVA del 3° trimestre", "Ritenute sui compensi pagati a ottobre", "Secondo acconto IRPEF"), tasse.voci.map { it.descrizione })
            assertEquals(5880.0, Fiscalita.totaleGruppo(Fiscalita.Filtro.DA_FARE, tasse.totali), 0.001)
            assertEquals(1, tasse.conteggi.proposte)
            assertEquals("Proposte di Wisper · 1", Fiscalita.pillole(Fiscalita.TASSE, tasse.conteggi.proposte, Fiscalita.Filtro.DA_FARE).last().second)
            val proposta = s.fiscali(Fiscalita.TASSE, Fiscalita.Filtro.PROPOSTE.segmento).getOrThrow().voci.single()
            assertEquals("Ritenute sui compensi pagati a ottobre", proposta.descrizione)
            assertEquals(Fiscalita.Azione.CONFERMA, Fiscalita.azionePrincipale(proposta))
            val iva = tasse.voci.first()
            assertEquals("Liquidazione IVA", iva.categoriaNome)
            assertEquals("III trimestre", iva.tipologia)
            assertEquals(oggi.year, iva.annoRiferimento)
            val tasseAnno = s.fiscali(Fiscalita.TASSE, tutte, anno).getOrThrow()
            assertEquals(4, tasseAnno.voci.size)
            val contributo = tasseAnno.voci.last()
            assertEquals("Contributo all'ordine professionale", contributo.descrizione)
            assertEquals("Tassa Albo professionale", contributo.categoriaNome)
            assertEquals(Fiscalita.Azione.NIENTE, Fiscalita.azionePrincipale(contributo))
            assertNull(Fiscalita.segnaleDocumenti(contributo))
            // Una sezione che non c'è è rifiutata, come dal server.
            assertTrue(s.fiscali("altro", daFare).isFailure)
        }
    }

    @Test
    fun `la scheda di ogni voce si legge, coi dati per pagare e i periodi della serie`() = runBlocking {
        for (oggi in giorni) {
            val s = servizio(oggi)
            // Senza sezione arrivano tutte (è quello che chiede il calendario).
            val tutte = s.elenco(Filtro.TUTTE.segmento).getOrThrow().voci
            assertEquals(11, tutte.size)
            assertEquals(tutte.size, tutte.map { it.id }.toSet().size)
            for (v in tutte) {
                val scheda = s.scheda(v.id).getOrThrow()
                assertEquals(v, scheda.voce)
                assertEquals("${v.descrizione}: gli allegati sono quelli contati", v.quantiAllegati, scheda.allegati.size)
                assertEquals("una spesa ha sempre una sezione, un'entrata mai", !v.entrata, v.fiscale)
                assertEquals(Fiscalita.LISTE.tasse.map { it.id }, scheda.fiscale.tasse.map { it.id })
                if (v.fiscale) {
                    assertTrue(Fiscalita.sottoRiga(v, oggi).isNotBlank())
                    assertTrue(Fiscalita.rigaTestata(v).contains("anno di riferimento ${oggi.year}"))
                    assertTrue("${v.descrizione}: pagata senza la banca, niente movimenti", scheda.pagamenti.isEmpty())
                    assertEquals(v.pagato > 0, v.dataPagamento.isNotBlank())
                    assertEquals("${v.descrizione}: senza documento lo dice", v.quantiAllegati == 0, "Documento" in v.documentiMancanti)
                } else {
                    assertTrue(RegoleScadenze.sottoRiga(v, oggi).isNotBlank())
                    if (v.aperta) assertEquals(Giallo.PAGA, RegoleScadenze.giallo(v, true))
                }
                if (v.ripete == "ogni mese") assertEquals("${v.descrizione}: una serie ha i suoi periodi", 1, scheda.serie.count { it.questa })
                if (v.soldiDi.isNotBlank()) assertTrue(RegoleScadenze.fraseSoldiDi(v).startsWith("i soldi sono quelli della parcella "))
            }
            // La bolletta ha i dati per pagare (l'IBAN di prova è giusto).
            val bolletta = tutte.first { it.descrizione == "Luce e gas dell'ufficio" }
            assertEquals("IT60X0542811101000000123456", bolletta.iban)
            assertNull(RegoleScadenze.erroreIban(bolletta.iban))
            assertEquals("Luce e Gas Esempio Spa", bolletta.soggetto)
            // La polizza aspetta la quietanza: il promemoria c'è, e pagata non si toglie.
            val polizza = s.scheda(tutte.first { it.descrizione == "Polizza RC professionale" }.id).getOrThrow()
            assertEquals(listOf("iniziale"), polizza.allegati.map { it.ruolo })
            assertNotNull(polizza.promemoriaQuietanza)
            assertFalse("pagata: non si toglie", Fiscalita.puoTogliere(polizza.voce))
            assertTrue("in Fiscalità non ci si richiama a mano", polizza.dichiarazioni.isEmpty())
            // Una parcella emessa è una voce in entrata coi soldi della parcella; quella incassata in parte lo dice.
            val scaduta = tutte.first { it.entrata && it.scaduto }
            assertEquals("fattura", scaduta.soldiDi)
            assertEquals(500.0, scaduta.pagato, 0.0)
            assertEquals(500.0, s.scheda(scaduta.id).getOrThrow().pagamenti.single().importo!!, 0.0)
        }
    }

    @Test
    fun `la dichiarazione dei redditi dell'anno con le nove parti`() = runBlocking {
        for (oggi in giorni) {
            val s = servizio(oggi)
            // Senza anno si apre quella che si sta preparando: quest'anno.
            val d = s.dichiarazioneAnno().getOrThrow()
            assertEquals("$oggi", oggi.year, d.anno)
            assertEquals(Fiscalita.nomeDichiarazione(oggi.year), d.nome)
            assertFalse(d.consegnata)
            assertEquals(Segnale("In raccolta", ColoreStato.BLU), Fiscalita.segnaleDichiarazione(d))
            assertEquals(listOf(oggi.year, oggi.year - 1), d.anni.map { it.anno })
            assertEquals(8, d.anni.first().voci)
            assertEquals(Fiscalita.PARTI.map { it.id }, d.parti.map { it.id })
            assertEquals(Fiscalita.PARTI.map { it.nome }, d.parti.map { it.nome })
            assertTrue("ogni parte ha la sua riga di stato", d.parti.all { it.riga.isNotBlank() })
            assertEquals("Mancano 3 documenti e 1 quietanza", d.parte("sintesi")!!.riga)
            assertEquals("Dalle Impostazioni dello studio", d.parte("generali")!!.riga)
            assertEquals("Da fare", d.parte("altri_dati")!!.riga)
            assertEquals("Con note", d.parte("altri_redditi")!!.riga)
            assertEquals("Fatto", d.parte("immobili")!!.riga)
            assertEquals("Non mi riguarda", d.parte("crediti")!!.riga)
            assertTrue(d.parte("spese")!!.riga.startsWith("4 spese · "))
            assertTrue(d.parte("f24")!!.riga.startsWith("4 pagamenti · "))
            // La sintesi: i numeri delle due parti e cosa manca.
            assertEquals(4, d.sintesi.speseQuante)
            assertEquals(1632.3, d.sintesi.speseImporto, 0.001)
            assertEquals(640.0, d.sintesi.spesePagato, 0.001)
            assertEquals(4, d.sintesi.tasseQuante)
            assertEquals(6060.0, d.sintesi.tasseImporto, 0.001)
            assertEquals(listOf("6 voci ancora da pagare", "Mancano 3 documenti", "Manca 1 quietanza"), Fiscalita.cosaManca(d.sintesi))
            assertNotNull(d.promemoriaAttivo)
            // Dati generali: lo studio, da leggere.
            assertEquals("Nome", d.studio.first().first)
            // Le parti libere: gli immobili fatti con le note e un documento, i crediti che non riguardano.
            assertEquals("fatto", d.libera("immobili").stato)
            assertTrue(d.libera("immobili").note.isNotBlank())
            assertEquals("Visura catastale di esempio.pdf", d.libera("immobili").allegati.single().nome)
            assertEquals("non_serve", d.libera("crediti").stato)
            assertEquals("", d.libera("altri_dati").stato)
            // Altri redditi: l'affitto del garage richiamato a mano da Banche, che apre la sua scheda.
            val garage = d.altriRedditi.single()
            assertEquals("Affitto del garage", garage.descrizione)
            assertEquals("entrata", garage.verso)
            assertEquals(garage.descrizione, s.scheda(garage.idImpegno).getOrThrow().voce.descrizione)
            assertEquals(garage.id, s.scheda(garage.idImpegno).getOrThrow().dichiarazioni.single().id)
            // Sintesi entrate: il fatturato dell'anno, mese per mese.
            assertTrue(d.fatturato > 0)
            assertEquals(d.fatture, d.mesi.sumOf { it.fatture })
            // Spese personali per categoria, coi totali; ogni voce dice documento e quietanza e apre la sua scheda.
            assertEquals(listOf("assicurazioni", "attivita", "immobili"), d.categorie.map { it.id })
            assertEquals(d.sintesi.speseImporto, d.categorie.sumOf { it.importo }, 0.001)
            val polizza = d.categorie.first().voci.single()
            assertEquals("Documento: c'è · quietanza: manca", Fiscalita.documentiVoce(polizza))
            assertTrue(Fiscalita.mancaQualcosa(polizza))
            assertEquals("Documento: manca", Fiscalita.documentiVoce(d.categorie[1].voci.first { it.importo == null }))
            // Sintesi F24: i pagamenti dell'anno.
            assertEquals(4, d.pagamenti.size)
            assertEquals("Documento: c'è · quietanza: c'è", Fiscalita.documentiVoce(d.pagamenti.first { it.descrizione.startsWith("Contributo") }))
            (d.categorie.flatMap { it.voci } + d.pagamenti).forEach { assertEquals(it.descrizione, s.scheda(it.id).getOrThrow().voce.descrizione) }

            // Con l'anno, con l'id di un collegamento di prima, e l'anno scorso: consegnata e vuota.
            assertEquals(d, s.dichiarazioneAnno(oggi.year).getOrThrow())
            assertEquals(d, s.dichiarazioneAnno(idDichiarazione = d.id).getOrThrow())
            assertTrue(s.dichiarazioneAnno(idDichiarazione = "99").isFailure)
            val scorso = s.dichiarazioneAnno(oggi.year - 1).getOrThrow()
            assertTrue(scorso.consegnata)
            assertTrue(Fiscalita.segnaleDichiarazione(scorso).testo.startsWith("Consegnata il "))
            assertTrue(scorso.parte("sintesi")!!.riga.startsWith("Consegnata il "))
            assertTrue(scorso.categorie.isEmpty() && scorso.pagamenti.isEmpty() && scorso.altriRedditi.isEmpty())
            assertEquals("Nessuna spesa", scorso.parte("spese")!!.riga)
        }
    }

    @Test
    fun `Da richiamare per la dichiarazione resta per le entrate, la dichiarazione dell'anno c'è già`() = runBlocking {
        val oggi = giorni[1]
        val s = servizio(oggi)
        val r = s.raccolte().getOrThrow().single()
        assertEquals("Dichiarazione 2027 · redditi 2026", r.nome)
        assertEquals(1, r.voci)
        val scheda = s.raccolta(r.id).getOrThrow()
        assertEquals(r, scheda.raccolta)
        assertEquals(listOf("Affitto del garage"), scheda.voci.map { it.descrizione })
        assertTrue(s.raccolta("99").isFailure)
    }

    @Test
    fun `il calendario legge le voci del periodo e sa dove si apre ognuna`() = runBlocking {
        val oggi = giorni[0]
        val s = servizio(oggi)
        val mese = s.periodo(oggi.minusDays(7), oggi.plusDays(30)).getOrThrow()
        assertTrue(mese.all { it.scadenza >= oggi.minusDays(7).toString() && it.scadenza <= oggi.plusDays(30).toString() })
        assertTrue(mese.any { it.descrizione == "Affitto ufficio" })
        assertFalse(mese.any { it.descrizione == "Secondo acconto IRPEF" })
        val pallini = RegoleScadenze.palliniCalendario(mese)
        assertEquals(1, pallini[oggi.plusDays(4).toString()])
        assertNull("la polizza è pagata: niente pallino", pallini[oggi.minusDays(6).toString()])
        assertEquals("Da pagare: Affitto ufficio", RegoleScadenze.titoloCalendario(mese.first { it.descrizione == "Affitto ufficio" }))
        assertEquals("Pagato: Polizza RC professionale", RegoleScadenze.titoloCalendario(mese.first { it.descrizione == "Polizza RC professionale" }))
        // Una spesa si apre in Fiscalità (ha la sezione), un'entrata attesa in Banche.
        assertEquals(Fiscalita.SPESE, mese.first { it.descrizione == "Affitto ufficio" }.sezione)
        assertEquals("", mese.first { it.descrizione == "Affitto del garage" }.sezione)
    }

    @Test
    fun `nello scadenziario di cassa ogni impegno dice la sua parte di Fiscalità`() = runBlocking {
        val oggi = giorni[0]
        val fase4 = ServizioFase4(EsempioFase4(oggi), null, esecutore)
        val sc = fase4.scadenziario(90).getOrThrow()
        val impegni = (sc.scaduti + sc.giorni.flatMap { it.righe }).filter { it.tipo == "impegno" }
        assertEquals(5, impegni.size)
        assertEquals(Fiscalita.SPESE, impegni.first { it.titolo == "Affitto ufficio" }.sezione)
        assertEquals(Fiscalita.TASSE, impegni.first { it.titolo == "IVA del 3° trimestre" }.sezione)
        assertTrue(impegni.all { it.sezione in Fiscalita.SEZIONI })
        // Le altre righe (parcelle, fatture ricevute) non hanno sezione.
        assertTrue((sc.scaduti + sc.giorni.flatMap { it.righe }).filter { it.tipo != "impegno" }.all { it.sezione.isBlank() })
    }

    @Test
    fun `nella visita non si salva niente e lo dice`() = runBlocking {
        val oggi = giorni[0]
        val s = servizio(oggi)
        val affitto = s.fiscali(Fiscalita.SPESE, Fiscalita.Filtro.DA_FARE.segmento).getOrThrow().voci.first { it.descrizione == "Affitto ufficio" }
        val polizza = s.fiscali(Fiscalita.SPESE, Fiscalita.Filtro.DA_FARE.segmento).getOrThrow().voci.first { it.descrizione == "Polizza RC professionale" }
        fun esempio(r: Result<*>) = assertTrue(r.exceptionOrNull()?.message.orEmpty().contains("esempio"))
        esempio(s.pagaFuori(affitto.id, oggi, 850.0, true))
        esempio(s.togliPagamento(polizza.id))
        esempio(s.aspettaQuietanza(polizza.id))
        esempio(s.paga(affitto.id, 850.0, oggi, "1", "bonifico", false, RichiestaQuietanza()))
        esempio(s.scriviImporto(affitto.id, 900.0, true))
        esempio(s.conferma(affitto.id))
        esempio(s.togli(affitto.id, "questa"))
        esempio(s.allega(affitto.id, "es-1", "iniziale"))
        esempio(s.quietanza(polizza.id, null))
        esempio(s.salvaPromemoria(affitto.id, RegoleScadenze.PROMEMORIA_DI_BASE, null))
        esempio(s.richiama(affitto.id, "1", null, "", false))
        esempio(s.salvaParte(oggi.year, "immobili", stato = "fatto"))
        esempio(s.salvaParte(oggi.year, "altri_dati", note = "una nota"))
        esempio(s.allegaParte(oggi.year, "immobili", "es-2"))
        esempio(s.togliAllegatoParte("901"))
        esempio(s.consegnaAnno(oggi.year, true))
        esempio(s.promemoriaAnno(oggi.year, "", oggi.plusDays(30)))
        esempio(s.pacchettoAnno(oggi.year))
        // Dopo i tentativi tutto è com'era.
        assertEquals(affitto, s.scheda(affitto.id).getOrThrow().voce)
        assertEquals("fatto", s.dichiarazioneAnno(oggi.year).getOrThrow().libera("immobili").stato)
    }
}
