package eu.stgm.wisper.rapportino

import eu.stgm.wisper.ui.GiornataStato
import eu.stgm.wisper.ui.ModuloStato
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
 * La prestazione del lavoro nel rapportino (08/12/2026, docs/gestionale/rapportino-lavori.md §10): gli stessi casi del
 * computer (pc/prove/casi-prestazioni.json, pc/prove/prestazioni-lavoro.test.js). Qui si confronta anche l'ordine. Poi
 * le prestazioni nate sul telefono e ancora in coda, e quello che il lavoro manda al server.
 */
class PrestazioniLavoroTest {
    private val casi = run {
        val file = listOf(File("../pc/prove/casi-prestazioni.json"), File("pc/prove/casi-prestazioni.json")).first { it.exists() }
        JSONObject(file.readText(Charsets.UTF_8))
    }

    /** Un valore del JSON come testo: numeri e testi uguali ("3" e 3), null o assente = "". */
    private fun JSONObject.t(k: String): String = if (!has(k) || isNull(k)) "" else get(k).toString()

    private fun oggetti(a: JSONArray?): List<JSONObject> = (0 until (a?.length() ?: 0)).map { a!!.getJSONObject(it) }

    private fun ids(a: JSONArray): List<String> = (0 until a.length()).map { a.get(it).toString() }

    /** Lo stato del caso diventa l'avanzamento del telefono (lo stato segue l'avanzamento). */
    private fun prestazione(o: JSONObject) = Prestazione(
        id = o.t("id"), idCommessa = o.t("idCommessa"), nome = o.t("nome"), descrizione = o.t("descrizione"), ordine = o.optInt("ordine", 0),
        avanzamento = when (o.t("stato")) { Prestazione.FATTA -> 100; Prestazione.IN_CORSO -> 50; else -> 0 },
    )

    private val prestazioni = oggetti(casi.getJSONArray("prestazioni")).map(::prestazione)

    @Test
    fun `gli stati dei casi tornano`() {
        oggetti(casi.getJSONArray("prestazioni")).zip(prestazioni).forEach { (o, p) -> assertEquals(o.t("nome"), o.t("stato"), p.stato) }
    }

    @Test
    fun prestazioniDellaCommessa() {
        val elenco = oggetti(casi.getJSONArray("prestazioniDellaCommessa"))
        assertTrue(elenco.size >= 4)
        elenco.forEach { c ->
            assertEquals(c.getString("nome"), ids(c.getJSONArray("attese")), RegoleProgetti.prestazioniDellaCommessa(prestazioni, c.t("idCommessa")).map { it.id })
        }
    }

    @Test
    fun prestazioniInVista() {
        val elenco = oggetti(casi.getJSONArray("prestazioniInVista"))
        assertTrue(elenco.size >= 12)
        elenco.forEach { c ->
            val visti = RegoleProgetti.prestazioniInVista(prestazioni, c.t("idCommessa"), c.t("idScelta").ifBlank { null }, c.t("testo"))
            assertEquals(c.getString("nome"), ids(c.getJSONArray("inVista")), visti.map { it.id })
        }
    }

    @Test
    fun nomeNuovaPrestazione() {
        val elenco = oggetti(casi.getJSONArray("nomeNuovaPrestazione"))
        assertTrue(elenco.size >= 5)
        elenco.forEach { c ->
            assertEquals(c.getString("nome"), c.t("nomeNuova"), RegoleProgetti.nomeNuovaPrestazione(prestazioni, c.t("idCommessa"), c.t("testo")))
        }
    }

    private val giorno = LocalDate.of(2026, 12, 8)
    private val ana = Anagrafiche(prestazioni = prestazioni)

    private fun lavoro(n: Int, commessa: String, nuova: PrestazioneNuova? = null, id: String = "") = Rapportino(
        idLocale = "W-$n", data = giorno, idCliente = "C1", cliente = "Rossi Impianti", idCommessa = commessa, commessa = "Quadro",
        idPrestazione = id, prestazioneNuova = nuova,
    )

    /** Una prestazione nata in un lavoro e ancora in coda si sceglie anche negli altri: stessa idLocale, una sola, in fondo. */
    @Test
    fun `le prestazioni in coda si vedono negli altri lavori, una per idLocale`() {
        val nuova = PrestazioneNuova("PR-abc", "Collaudo finale", "Prove e verbale")
        val lavori = listOf(lavoro(1, "26ST001", nuova), lavoro(2, "26ST001", nuova), lavoro(3, "26ST001", id = "2"))
        val inAttesa = RegoleProgetti.prestazioniInAttesa(ana, lavori)
        assertEquals(listOf("PR-abc"), inAttesa.map { it.idLocale })
        assertTrue(inAttesa.single().inAttesa)
        val tutte = RegoleProgetti.tuttePrestazioni(ana, lavori)
        assertEquals(listOf("1", "2", "7", "3", ""), RegoleProgetti.prestazioniDellaCommessa(tutte, "26ST001").map { it.id })
        // Si trova con la barra, e scelta (per idLocale) resta in vista.
        assertEquals(listOf("PR-abc"), RegoleProgetti.prestazioniInVista(tutte, "26ST001", null, "finale").map { it.idLocale })
        assertEquals(listOf("PR-abc"), RegoleProgetti.prestazioniInVista(tutte, "26ST001", "PR-abc", "zzz").map { it.idLocale })
        // In un'altra commessa no.
        assertTrue(RegoleProgetti.prestazioniDellaCommessa(tutte, "26ST002").none { it.inAttesa })
    }

    @Test
    fun `una prestazione in coda sparisce quando la commessa ne ha una con lo stesso nome o il lavoro ha l'id`() {
        // Il server l'ha gia' creata (o ne ha riusata una con lo stesso nome): conta quella delle anagrafiche.
        val stessoNome = lavoro(1, "26ST001", PrestazioneNuova("PR-x", "sopralluogo"))
        val arrivata = lavoro(2, "26ST001", PrestazioneNuova("PR-y", "Altro"), id = "9")
        val senzaCommessa = lavoro(3, "", PrestazioneNuova("PR-z", "Altro"))
        assertTrue(RegoleProgetti.prestazioniInAttesa(ana, listOf(stessoNome, arrivata, senzaCommessa)).isEmpty())
        // Con l'idLocale nelle anagrafiche (un server che lo manda) non si ripete.
        val conLocale = ana.copy(prestazioni = prestazioni + Prestazione("10", "26ST001", "Nuova", idLocale = "PR-n"))
        assertTrue(RegoleProgetti.prestazioniInAttesa(conLocale, listOf(lavoro(4, "26ST001", PrestazioneNuova("PR-n", "Nuova")))).isEmpty())
        // Una commessa nuova (col codice proposto) tiene la sua prestazione nuova.
        val commessaNuova = lavoro(5, "", PrestazioneNuova("PR-c", "Rilievo")).copy(commessa = "Capannone", codiceProposto = "26ST050")
        assertEquals("26ST050", RegoleProgetti.prestazioniInAttesa(ana, listOf(commessaNuova)).single().idCommessa)
    }

    /** Quello che parte con salvaRapportino: la chiave idPrestazione c'e' sempre (anche null); la nuova con la sua idLocale. */
    @Test
    fun `il lavoro manda sempre idPrestazione, e la prestazione nuova`() {
        val senza = Rapportino.nuovo("Manuel", giorno).perIlFoglio()
        assertTrue(senza.has("idPrestazione"))
        assertTrue(senza.isNull("idPrestazione"))
        assertFalse(senza.has("prestazioneNuova"))

        val scelta = lavoro(1, "26ST001", id = "3").copy(prestazione = "Direzione lavori").perIlFoglio()
        assertEquals(3L, scelta.get("idPrestazione"))

        val nuova = lavoro(2, "26ST001", PrestazioneNuova("PR-abc", "Collaudo finale", "Prove")).perIlFoglio()
        assertTrue(nuova.isNull("idPrestazione"))
        val pn = nuova.getJSONObject("prestazioneNuova")
        assertEquals("PR-abc", pn.getString("idLocale"))
        assertEquals("Collaudo finale", pn.getString("nome"))
        assertEquals("Prove", pn.getString("descrizione"))
    }

    /** La copia sul telefono (coda, ultimo elenco letto) e il server: andata e ritorno. Una copia di prima non la manda. */
    @Test
    fun `copie, lettura dal server e copie di prima`() {
        val l = lavoro(1, "26ST001", PrestazioneNuova("PR-abc", "Collaudo finale"))
        val riletto = Rapportino.daJson(l.aJson())
        assertEquals(l.prestazioneNuova, riletto.prestazioneNuova)
        assertTrue(riletto.prestazioneNota)
        assertEquals("Collaudo finale", riletto.nomePrestazione)
        assertEquals(l.soloCompilato(), riletto.soloCompilato())

        // Dal server: l'id (numero) e il nome.
        val dalServer = Rapportino.daJson(JSONObject().put("idLocale", "W-9").put("data", "2026-12-08").put("idCommessa", "26ST001")
            .put("idPrestazione", 2).put("prestazione", "Progetto esecutivo"), dalFoglio = true)
        assertEquals("2", dalServer.idPrestazione)
        assertEquals("Progetto esecutivo", dalServer.nomePrestazione)
        assertTrue(dalServer.conPrestazione)
        val senza = Rapportino.daJson(JSONObject().put("idLocale", "W-8").put("data", "2026-12-08").put("idPrestazione", JSONObject.NULL), dalFoglio = true)
        assertFalse(senza.conPrestazione)
        assertTrue(senza.prestazioneNota)
        assertTrue(senza.perIlFoglio().isNull("idPrestazione"))

        // Una voce di coda (o una copia) di prima non conosce la prestazione: non si manda, e il server tiene la sua.
        val vecchio = JSONObject(Rapportino.nuovo("Manuel", giorno).aJson().toString()).apply { remove("idPrestazione"); remove("prestazione") }
        val diPrima = Rapportino.daJson(vecchio)
        assertFalse(diPrima.prestazioneNota)
        assertFalse(diPrima.perIlFoglio().has("idPrestazione"))
        assertFalse(Rapportino.daJson(diPrima.aJson()).prestazioneNota)
        assertNull(diPrima.prestazioneNuova)
    }

    @Test
    fun `cambiare la prestazione di un lavoro inviato lo riporta da inviare`() {
        val inviato = lavoro(1, "26ST001", id = "1").copy(prestazione = "Sopralluogo", stato = Stato.INVIATO, inviatoIl = "2026-12-08T18:00:00")
        val cambiato = inviato.copy(idPrestazione = "2", prestazione = "Progetto esecutivo")
        val dopo = Giornate.dopoLaModifica(listOf(cambiato), listOf(inviato), false)
        assertEquals(Stato.BOZZA, dopo.single().stato)
        assertEquals(Stato.INVIATO, Giornate.dopoLaModifica(listOf(inviato), listOf(inviato), false).single().stato)
    }

    // ---- il modulo del lavoro e il rapportino (ui/ModuloStato.kt, ui/GiornataStato.kt)

    private fun conCommessa(m: ModuloStato, codice: String) {
        m.cliente = "Rossi Impianti"; m.idCliente = "C1"; m.commessa = "Quadro"; m.idCommessa = codice; m.codiceProposto = ""
    }

    @Test
    fun `scelta, cambio della commessa che la toglie, la stessa commessa che la tiene`() {
        val g = GiornataStato(Giornata.nuova("Manuel", giorno), nuova = true)
        g.preparaPagina(scrive = true)
        val m = g.aperto!!
        conCommessa(m, "26ST001")
        m.scegliPrestazione(prestazioni.first { it.id == "2" })
        g.sincronizza(m)
        assertEquals("2", g.lavori.single().idPrestazione)
        assertEquals("Progetto esecutivo", g.lavori.single().nomePrestazione)
        assertFalse(g.vuoto(g.lavori.single()))

        // "Lascia com'era" dopo Cambia rimette la prestazione.
        m.apriPerChi(commessa = true, progetto = false, prestazione = true)
        assertTrue(m.sceltaPrestazione && m.sceltaCommessa)
        m.togliPrestazione()
        m.annullaPerChi()
        assertEquals("2", m.rapportino().idPrestazione)

        // La stessa commessa scelta di nuovo la tiene; un'altra la toglie (anche senza chiamare niente: il lavoro non la manda).
        m.togliPrestazioneSeAltra()
        assertEquals("2", m.rapportino().idPrestazione)
        m.idCommessa = "26ST002"
        assertEquals("", m.rapportino().idPrestazione)
        assertEquals("", m.rapportino().nomePrestazione)
        assertTrue(m.rapportino().perIlFoglio().isNull("idPrestazione"))
        m.togliPrestazioneSeAltra()
        assertFalse(m.conPrestazione)
        m.idCommessa = "26ST001"
        assertFalse(m.conPrestazione)

        // Senza commessa niente prestazione.
        m.scegliPrestazione(prestazioni.first { it.id == "3" })
        m.commessa = ""; m.idCommessa = ""
        assertFalse(m.rapportino().conPrestazione)
    }

    @Test
    fun `cambiare il cliente del rapportino toglie la prestazione ai lavori`() {
        val g = GiornataStato(Giornata.nuova("Manuel", giorno), nuova = true)
        g.preparaPagina(scrive = true)
        val m = g.aperto!!
        g.scegliCliente("Rossi Impianti", "C1", commesse = true)
        conCommessa(m, "26ST001")
        m.scegliPrestazione(prestazioni.first { it.id == "1" })
        g.sincronizza(m)
        g.cambiaCliente()
        g.scegliCliente("Bianchi Srl", "C2", commesse = true)
        assertFalse(m.conPrestazione)
        assertFalse(g.lavori.single().conPrestazione)
        assertTrue(g.lavori.single().perIlFoglio().isNull("idPrestazione"))
    }

    @Test
    fun `una prestazione nuova parte col rapportino, e il secondo lavoro sceglie la stessa`() {
        val g = GiornataStato(Giornata.nuova("Manuel", giorno), nuova = true)
        g.preparaPagina(scrive = true)
        val primo = g.aperto!!
        conCommessa(primo, "26ST001")
        primo.descrizione = "Collaudo"
        primo.nuovaPrestazione(PrestazioneNuova(PrestazioneNuova.nuovoIdLocale(), "Collaudo finale", "Prove"))
        g.sincronizza(primo)
        val idLocale = g.lavori.single().prestazioneNuova!!.idLocale
        assertTrue(idLocale.startsWith("PR-"))

        // Il secondo lavoro la trova fra quelle della commessa (in coda) e la sceglie: resta "nuova", con la stessa idLocale.
        val secondo = g.aggiungiLavoro()
        conCommessa(secondo, "26ST001")
        val tutte = RegoleProgetti.tuttePrestazioni(ana, g.lavori.filter { it.idLocale != secondo.base.idLocale })
        val inCoda = RegoleProgetti.prestazioniDellaCommessa(tutte, "26ST001").last()
        assertTrue(inCoda.inAttesa)
        secondo.scegliPrestazione(inCoda)
        g.sincronizza(secondo)

        // Quello che parte: due lavori con la stessa prestazione nuova e idPrestazione null.
        val lavori = g.giornata().perIlServer().getJSONArray("lavori")
        (0 until lavori.length()).map { lavori.getJSONObject(it) }.forEach { o ->
            assertTrue(o.has("idPrestazione") && o.isNull("idPrestazione"))
            assertEquals(idLocale, o.getJSONObject("prestazioneNuova").getString("idLocale"))
            assertEquals("Collaudo finale", o.getJSONObject("prestazioneNuova").getString("nome"))
        }

        // Il modulo copiato su disco (Android chiude l'app) torna con la prestazione nuova.
        val ripreso = GiornataStato.daJson(g.aJson())
        assertEquals(idLocale, ripreso.lavori.first().prestazioneNuova?.idLocale)
        assertEquals("Collaudo finale", ripreso.aperto?.rapportino()?.nomePrestazione)
    }

    @Test
    fun `un lavoro senza prestazione la manda null, e cambiarla lo rende cambiato`() {
        val base = lavoro(1, "26ST001", id = "1").copy(prestazione = "Sopralluogo", descrizione = "Rilievo", tariffa = 40.0, stato = Stato.INVIATO)
        val m = ModuloStato(base, nuovo = false)
        assertFalse(m.cambiato)
        m.togliPrestazione()
        assertTrue(m.cambiato)
        val o = m.rapportino().perIlFoglio()
        assertTrue(o.has("idPrestazione") && o.isNull("idPrestazione"))
        assertFalse(o.has("prestazioneNuova"))
        // "Come il lavoro prima": la prestazione si copia solo con la stessa commessa.
        val copia = ModuloStato(Rapportino.nuovo("Manuel", giorno), nuovo = true)
        conCommessa(copia, "26ST001")
        copia.prestazioneDa(base)
        assertEquals("1", copia.rapportino().idPrestazione)
        conCommessa(copia, "26ST002")
        copia.prestazioneDa(base)
        assertFalse(copia.rapportino().conPrestazione)
    }
}
