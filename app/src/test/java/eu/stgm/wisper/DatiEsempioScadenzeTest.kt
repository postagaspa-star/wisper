package eu.stgm.wisper

import eu.stgm.wisper.rapportino.ColoreStato
import eu.stgm.wisper.rapportino.EsecutoreFase4
import eu.stgm.wisper.rapportino.RegoleScadenze
import eu.stgm.wisper.rapportino.RegoleScadenze.Filtro
import eu.stgm.wisper.rapportino.RegoleScadenze.Giallo
import eu.stgm.wisper.rapportino.RichiestaQuietanza
import eu.stgm.wisper.rapportino.Segnale
import eu.stgm.wisper.rapportino.ServizioFase4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Lo scadenziario di spese ed entrate nella visita guidata (EsempioFase4): le pagine nuove hanno da mostrare
 * (tutti i filtri, la scheda di ogni voce, la raccolta per la dichiarazione, il calendario) e quello che si
 * prova a salvare dice che è un esempio. In più giorni diversi: i dati si spostano con oggi.
 */
class DatiEsempioScadenzeTest {
    private val esecutore = object : EsecutoreFase4 {
        override suspend fun <T> esegui(lavoro: suspend () -> T): Result<T> = runCatching { lavoro() }
    }

    private fun servizio(oggi: LocalDate) = ServizioFase4(EsempioFase4(oggi), null, esecutore).scadenze

    /** Il giorno dei prototipi, un lunedì, l'ultimo dell'anno e il 29 febbraio. */
    private val giorni = listOf(LocalDate.of(2026, 10, 22), LocalDate.of(2026, 11, 30), LocalDate.of(2026, 12, 31), LocalDate.of(2028, 2, 29))

    @Test
    fun `ogni filtro ha le sue voci e i conteggi tornano`() = runBlocking {
        for (oggi in giorni) {
            val s = servizio(oggi)
            val aperte = s.elenco(Filtro.APERTE.segmento).getOrThrow()
            val c = aperte.conteggi
            assertEquals("$oggi", oggi.toString(), aperte.oggi)
            for (f in Filtro.entries) {
                val e = s.elenco(f.segmento).getOrThrow()
                assertEquals("$oggi ${f.segmento}", f.segmento, e.segmento)
                if (f != Filtro.TUTTE) assertEquals("$oggi ${f.segmento}", RegoleScadenze.quante(f, c), e.voci.size)
                assertEquals("gli stessi conteggi in ogni filtro", c, e.conteggi)
            }
            // L'elenco di tutti i giorni: una parcella scaduta, l'affitto in settimana, la polizza che aspetta la quietanza, il resto più avanti.
            val g = RegoleScadenze.gruppi(aperte.voci, oggi)
            assertEquals("$oggi", listOf("scadute", "settimana", "documenti", "avanti"), g.map { it.chiave })
            assertTrue(g[0].voci.single().entrata)
            assertTrue(g[0].totale.startsWith("+ "))
            assertEquals(listOf("Affitto ufficio"), g[1].voci.map { it.descrizione })
            assertEquals(listOf("Polizza RC professionale"), g[2].voci.map { it.descrizione })
            // Con Tutte anche le chiuse, in fondo.
            val tutte = s.elenco(Filtro.TUTTE.segmento).getOrThrow().voci
            assertEquals("chiuse", RegoleScadenze.gruppi(tutte, oggi).last().chiave)
            assertEquals(tutte.size, tutte.map { it.id }.toSet().size)
            assertEquals(1, c.proposte)
            assertEquals(1, c.quietanze)
            assertEquals(1, c.scadute)
            assertEquals(2, c.dichiarazione)
            assertTrue(RegoleScadenze.pillole(c).last().second.startsWith("Proposte di Wisper"))
            // La ricerca.
            assertEquals(listOf("Luce e gas dell'ufficio"), s.elenco(Filtro.TUTTE.segmento, "luce e gas").getOrThrow().voci.map { it.descrizione })
            assertTrue(s.elenco(Filtro.APERTE.segmento, "zzz").getOrThrow().voci.isEmpty())
        }
    }

    @Test
    fun `la polizza pagata aspetta la quietanza, soldi e documenti sono due cose`() = runBlocking {
        val oggi = giorni[0]
        val s = servizio(oggi)
        val polizza = s.elenco(Filtro.QUIETANZE.segmento).getOrThrow().voci.single()
        assertEquals("Polizza RC professionale", polizza.descrizione)
        assertFalse(polizza.aperta)
        assertTrue(polizza.quietanzaAttesa)
        assertEquals(listOf(Segnale("Pagato", ColoreStato.VERDE), Segnale("Manca quietanza", ColoreStato.ROSSO)), RegoleScadenze.segnaliRiga(polizza))
        assertEquals(Giallo.QUIETANZA, RegoleScadenze.giallo(polizza, true))
        val scheda = s.scheda(polizza.id).getOrThrow()
        assertEquals(640.0, scheda.pagamenti.single().importo!!, 0.0)
        assertEquals(listOf("iniziale"), scheda.allegati.map { it.ruolo })
        assertNotNull(scheda.promemoriaQuietanza)
        assertTrue(RegoleScadenze.fraseQuietanzaAttesa(scheda.voce, scheda.promemoriaQuietanza).startsWith("Manca la quietanza · promemoria il "))
        assertEquals("Mancano documenti", scheda.dichiarazioni.single().statoRaccolta)
        assertFalse("pagata: non si toglie", RegoleScadenze.puoTogliere(scheda.voce))
    }

    @Test
    fun `la scheda di ogni voce si legge, coi dati per pagare e i periodi della serie`() = runBlocking {
        for (oggi in giorni) {
            val s = servizio(oggi)
            val tutte = s.elenco(Filtro.TUTTE.segmento).getOrThrow().voci
            assertTrue(tutte.size >= 9)
            for (v in tutte) {
                val scheda = s.scheda(v.id).getOrThrow()
                assertEquals(v, scheda.voce)
                assertEquals("${v.descrizione}: gli allegati sono quelli contati", v.quantiAllegati, scheda.allegati.size)
                assertEquals(2, RegoleScadenze.segnaliScheda(v).size)
                assertTrue(RegoleScadenze.sottoRiga(v, oggi).isNotBlank())
                if (v.aperta) assertEquals(Giallo.PAGA, RegoleScadenze.giallo(v, true))
                if (v.ripete == "ogni mese") assertEquals("${v.descrizione}: una serie ha i suoi periodi", 1, scheda.serie.count { it.questa })
                if (v.soldiDi.isNotBlank()) assertTrue(RegoleScadenze.fraseSoldiDi(v).startsWith("i soldi sono quelli della parcella "))
            }
            // La bolletta ha i dati per pagare (l'IBAN di prova è giusto) e il telefono non ha ancora l'importo.
            val bolletta = tutte.first { it.descrizione == "Luce e gas dell'ufficio" }
            assertEquals("IT60X0542811101000000123456", bolletta.iban)
            assertNull(RegoleScadenze.erroreIban(bolletta.iban))
            assertEquals("Luce e Gas Esempio Spa", bolletta.soggetto)
            val telefono = tutte.first { it.descrizione.startsWith("Telefono") }
            assertNull(telefono.importo)
            assertEquals("da scrivere", RegoleScadenze.importoRiga(telefono))
            // Una parcella emessa è una voce in entrata coi soldi della parcella; quella incassata in parte lo dice.
            val scaduta = tutte.first { it.entrata && it.scaduto }
            assertEquals("fattura", scaduta.soldiDi)
            assertEquals(500.0, scaduta.pagato, 0.0)
            assertEquals(500.0, s.scheda(scaduta.id).getOrThrow().pagamenti.single().importo!!, 0.0)
        }
    }

    @Test
    fun `la raccolta per la dichiarazione, una voce pronta e una che aspetta la quietanza`() = runBlocking {
        val oggi = giorni[1]
        val s = servizio(oggi)
        val r = s.raccolte().getOrThrow().single()
        assertEquals("Redditi PF 2027 – anno d'imposta 2026", r.nome)
        assertEquals("2 voci · 1 completa · 1 con documenti mancanti", RegoleScadenze.rigaRaccolta(r))
        assertEquals(Segnale("Mancano documenti", ColoreStato.ROSSO), RegoleScadenze.segnaleRaccolta(r))
        assertEquals(50, RegoleScadenze.percentoRaccolta(r))
        val scheda = s.raccolta(r.id).getOrThrow()
        assertEquals(r, scheda.raccolta)
        val g = RegoleScadenze.gruppiRaccolta(scheda.voci)
        assertEquals(listOf("Mancano documenti", "Pronte"), g.map { it.first })
        assertEquals("Manca: quietanza", RegoleScadenze.documentiVoceRaccolta(g[0].second.single()))
        assertEquals("Documento iniziale, Quietanza", RegoleScadenze.documentiVoceRaccolta(g[1].second.single()))
        assertNotNull(scheda.promemoriaAttivo)
        // Ogni voce della raccolta apre la sua scheda.
        scheda.voci.forEach { assertEquals(it.descrizione, s.scheda(it.idImpegno).getOrThrow().voce.descrizione) }
        assertTrue(s.raccolta("99").isFailure)
    }

    @Test
    fun `il calendario legge le voci del periodo`() = runBlocking {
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
    }

    @Test
    fun `nella visita non si salva niente e lo dice`() = runBlocking {
        val oggi = giorni[0]
        val s = servizio(oggi)
        val affitto = s.elenco(Filtro.APERTE.segmento).getOrThrow().voci.first { it.descrizione == "Affitto ufficio" }
        fun esempio(r: Result<*>) = assertTrue(r.exceptionOrNull()?.message.orEmpty().contains("esempio"))
        esempio(s.paga(affitto.id, 850.0, oggi, "1", "bonifico", false, RichiestaQuietanza()))
        esempio(s.scriviImporto(affitto.id, 900.0, true))
        esempio(s.conferma(affitto.id))
        esempio(s.togli(affitto.id, "questa"))
        esempio(s.allega(affitto.id, "es-1", "iniziale"))
        esempio(s.quietanza(affitto.id, null))
        esempio(s.salvaPromemoria(affitto.id, RegoleScadenze.PROMEMORIA_DI_BASE, null))
        esempio(s.nuovaRaccolta(2026, "", ""))
        esempio(s.richiama(affitto.id, "1", null, "", false))
        esempio(s.consegna("1", true))
        esempio(s.pacchetto("1"))
        // Dopo i tentativi tutto è com'era.
        assertEquals(affitto, s.scheda(affitto.id).getOrThrow().voce)
    }
}
