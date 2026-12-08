package eu.stgm.wisper.rapportino

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.json.JSONObject
import org.junit.Test
import java.io.File
import java.time.LocalDate

/**
 * 1.10.0 (docs/gestionale/vendite.md §4.2, §4.3): la pagina Nuova parcella pro-forma e l'Avviso di parcella dei
 * rapportini. Dati inventati.
 */
class VenditeTest {

    private fun lavoro(id: String, cliente: String, giornata: String, data: String = "2026-11-20", stato: Stato = Stato.INVIATO, progetto: String = "") = Rapportino(
        idLocale = "loc-$id", data = LocalDate.parse(data), idCliente = "c-$cliente", cliente = cliente, id = id, stato = stato,
        idGiornata = giornata, progetto = progetto, descrizione = "Lavoro $id",
    )

    private fun voce(id: String, cliente: String, data: String = "2026-11-20", importo: Double = 100.0, commessa: String = "", tipo: String = "rapportino",
                     idRapportino: String = "", gruppo: String = "") =
        VoceDaFatturare(tipo, id, idCommessa = commessa, data = data, titolo = "Voce $id", importo = importo, idCliente = "c-$cliente", cliente = cliente,
            idRapportino = idRapportino, gruppo = gruppo)

    private val lavori = listOf(
        lavoro("RAP-1", "Rossi", "G-1", progetto = "RS-001"),
        lavoro("RAP-2", "Rossi", "G-1", progetto = "RS-002"),
        lavoro("RAP-3", "Bianchi", "G-1"),
        lavoro("RAP-4", "Bianchi", "G-2", data = "2026-10-05"),
    ).associateBy { it.id }

    private val daFatturare = DaFatturare(
        gruppi = listOf(
            GruppoDaFatturare("c-Rossi", "Rossi", false, emptyList(), 0.0, listOf(
                voce("RAP-1", "Rossi", importo = 120.0, commessa = "26ST001"),
                voce("RAP-2", "Rossi", importo = 80.5, commessa = "26ST002"),
                voce("S-1", "Rossi", tipo = "spesa", importo = 15.0, idRapportino = "RAP-1"),
                voce("S-2", "Rossi", tipo = "spesa", importo = 22.0),
            )),
            GruppoDaFatturare("c-Bianchi", "Bianchi", false, emptyList(), 0.0, listOf(
                voce("RAP-3", "Bianchi", importo = 60.0),
                voce("RAP-4", "Bianchi", data = "2026-10-05", importo = 40.0),
                voce("S-3", "Bianchi", tipo = "spesa", importo = 9.0, gruppo = "ticket:T-1"),
            )),
        ),
        piuAvanti = listOf(voce("SC-1", "Bianchi", tipo = "scadenza", data = "2027-01-10", importo = 500.0)),
    )

    @Test
    fun `una riga per rapportino e per cliente, le spese dei rapportini e dei ticket non sono a parte`() {
        val e = RegoleProforma.elenco(daFatturare, lavori)
        assertEquals(listOf("G-1|c-Rossi", "G-1|c-Bianchi", "G-2|c-Bianchi"), e.rapportini.map { it.chiave })
        val rossi = e.rapportini[0]
        assertEquals("G-1", rossi.numero)
        assertEquals(200.5, rossi.importo, 0.001)
        assertEquals(setOf("26ST001", "26ST002"), rossi.commesse)
        assertEquals(setOf("RS-001", "RS-002"), rossi.progetti)
        assertEquals(listOf("spesa:S-2", "scadenza:SC-1"), e.altre.map { it.chiave })
    }

    @Test
    fun `i filtri e la ricerca`() {
        val e = RegoleProforma.elenco(daFatturare, lavori)
        assertEquals(listOf("G-2|c-Bianchi"), e.rapportini.filter { RegoleProforma.passa(it, FiltriProforma(mese = "2026-10")) }.map { it.chiave })
        assertEquals(listOf("G-1|c-Rossi"), e.rapportini.filter { RegoleProforma.passa(it, FiltriProforma(progetto = "RS-002")) }.map { it.chiave })
        assertEquals(listOf("G-1|c-Rossi"), e.rapportini.filter { RegoleProforma.passa(it, FiltriProforma(testo = "26st001")) }.map { it.chiave })
        assertEquals(2, e.rapportini.count { RegoleProforma.passa(it, FiltriProforma(cliente = "c-Bianchi")) })
        assertTrue(FiltriProforma().vuoti)
        assertEquals(listOf("2026-11" to "Novembre 2026", "2026-10" to "Ottobre 2026"), RegoleProforma.mesi(e.rapportini))
    }

    @Test
    fun `le altre cose solo per i clienti scelti, una parcella pro-forma per cliente`() {
        val e = RegoleProforma.elenco(daFatturare, lavori)
        val scelti = setOf("G-1|c-Rossi", "G-2|c-Bianchi")
        assertEquals(e.altre, RegoleProforma.altreInVista(e.altre, emptySet()))
        val clienti = RegoleProforma.clientiScelti(e.rapportini, setOf("G-1|c-Rossi"), FiltriProforma())
        assertEquals(listOf("spesa:S-2"), RegoleProforma.altreInVista(e.altre, clienti).map { it.chiave })
        val per = RegoleProforma.perCliente(e.rapportini, scelti, e.altre, setOf("scadenza:SC-1"))
        assertEquals(listOf("c-Rossi", "c-Bianchi"), per.keys.toList())
        assertEquals(listOf("rapportino:RAP-4", "scadenza:SC-1"), per["c-Bianchi"]!!.map { it.chiave })
        assertEquals(740.5, RegoleProforma.totale(e.rapportini, scelti, e.altre, setOf("scadenza:SC-1")), 0.001)
        assertEquals("Prepara la parcella pro-forma", RegoleProforma.pulsante(1))
        assertEquals("Prepara 2 parcelle pro-forma", RegoleProforma.pulsante(2))
    }

    @Test
    fun `l'avviso di parcella salta quello che non si fattura e dice perché`() {
        val fatturato = lavoro("RAP-9", "Verdi", "G-9", stato = Stato.FATTURATO)
        val inCoda = lavoro("", "Verdi", "G-9").copy(idLocale = "loc-nuovo")
        val esito = AvvisoParcella.dividi(listOf(lavori.getValue("RAP-1"), lavori.getValue("RAP-3"), fatturato, inCoda), daFatturare.tutte)
        assertEquals(listOf("c-Rossi", "c-Bianchi"), esito.perCliente.keys.toList())
        assertEquals(listOf("Verdi (è già fatturato)", "Verdi (è ancora sul telefono)"), esito.saltati.map { it.testo })
        assertFalse(AvvisoParcella.fatturabile(fatturato))
        assertTrue(AvvisoParcella.fatturabile(lavori.getValue("RAP-1")))
        assertEquals("Parcella pro-forma W-12 pronta: controlla i conti", AvvisoParcella.fraseFatte(listOf("W-12"), emptyList()))
        assertEquals("Preparate 2 parcelle pro-forma, una per cliente · saltato Verdi (è già fatturato)",
            AvvisoParcella.fraseFatte(listOf("W-12", "W-13"), esito.saltati.take(1)))
        assertEquals("Questo lavoro non si può mettere in una parcella pro-forma: Verdi (è già fatturato)", AvvisoParcella.fraseNessuna(esito.saltati.take(1)))
    }

    @Test
    fun `1_10_1 il perché lo dice il server, e i lavori a corpo entrano dopo la domanda`() {
        // La foto di Andrea dell'08/12/2026: tre lavori Da inviare di una commessa a corpo, "è già in una parcella pro-forma,
        // o la sua commessa si fattura a corpo" anche senza nessuna parcella.
        val a = lavoro("RAP-5", "Neri", "G-5", stato = Stato.BOZZA)
        val b = lavoro("RAP-6", "Neri", "G-6", stato = Stato.BOZZA)
        val fuori = lavoro("RAP-7", "Neri", "G-7", stato = Stato.BOZZA)
        val tutte = listOf(voce("RAP-5", "Neri", commessa = "26ST003").copy(commessaACorpo = true), voce("RAP-6", "Neri", commessa = "26ST003").copy(commessaACorpo = true))
        val esito = AvvisoParcella.dividi(listOf(a, b, fuori), tutte, mapOf("RAP-7" to "è già nella parcella pro-forma W-12"))
        assertEquals(listOf("26ST003", "26ST003"), esito.aCorpo)
        assertEquals(listOf("rapportino:RAP-5", "rapportino:RAP-6"), esito.perCliente["c-Neri"]!!.map { it.chiave })
        assertEquals(listOf("Neri (è già nella parcella pro-forma W-12)"), esito.saltati.map { it.testo })
        // Senza la frase del server non si inventa più "a corpo".
        assertEquals("non è fra le cose da fatturare", AvvisoParcella.perche(fuori, false))
        val q = RegoleProforma.confermaACorpo(esito.aCorpo, esito.aCorpo.size)
        assertEquals("Mettili lo stesso", q.si)
        // Nella pagina Nuova parcella pro-forma: la riga sa quali lavori sono a corpo.
        val e = RegoleProforma.elenco(DaFatturare(gruppi = listOf(GruppoDaFatturare("c-Neri", "Neri", false, emptyList(), 200.0, tutte))), mapOf("RAP-5" to a, "RAP-6" to b))
        assertEquals(listOf(listOf("26ST003"), listOf("26ST003")), e.rapportini.sortedBy { it.numero }.map { it.aCorpo })
        assertEquals(listOf("26ST003"), RegoleProforma.aCorpoScelti(e.rapportini, setOf("G-5|c-Neri")))
        assertEquals(emptyList<String>(), RegoleProforma.aCorpoScelti(e.rapportini, emptySet()))
    }

    @Test
    fun `1_10_1 la domanda per le commesse a corpo, gli stessi casi del computer`() {
        val file = listOf(File("../pc/prove/casi-a-corpo.json"), File("pc/prove/casi-a-corpo.json")).first { it.exists() }
        val casi = JSONObject(file.readText(Charsets.UTF_8)).getJSONArray("casi")
        for (i in 0 until casi.length()) {
            val c = casi.getJSONObject(i)
            val commesse = c.getJSONArray("commesse").let { a -> (0 until a.length()).map { a.getString(it) } }
            assertEquals(c.getString("nome"), RegoleProforma.Conferma(c.getString("titolo"), c.getString("testo"), c.getString("si")),
                RegoleProforma.confermaACorpo(commesse, c.getInt("lavori")))
        }
    }

    @Test
    fun `1_10_1 i saltati uguali in una riga sola, gli stessi casi del computer`() {
        val file = listOf(File("../pc/prove/casi-a-corpo.json"), File("pc/prove/casi-a-corpo.json")).first { it.exists() }
        val casi = JSONObject(file.readText(Charsets.UTF_8)).getJSONArray("saltati")
        for (i in 0 until casi.length()) {
            val c = casi.getJSONObject(i)
            val testi = c.getJSONArray("testi").let { a -> (0 until a.length()).map { a.getString(it) } }
            assertEquals(c.getString("nome"), c.getString("frase"), AvvisoParcella.elencoSaltati(testi))
        }
    }

    @Test
    fun `1_10_1 la risposta del server col perché e commessaACorpo`() {
        val o = JSONObject().put("gruppi", org.json.JSONArray().put(JSONObject().put("idCliente", "c-Neri").put("cliente", "Neri")
            .put("voci", org.json.JSONArray().put(JSONObject().put("tipo", "rapportino").put("id", "RAP-5").put("commessaACorpo", true)).put(JSONObject().put("tipo", "rapportino").put("id", "RAP-8")))))
            .put("fuori", JSONObject().put("RAP-7", "la commessa 26ST003 è a corpo"))
        val d = DaFatturare.daJson(o)
        assertEquals(listOf(true, false), d.tutte.map { it.commessaACorpo })
        assertEquals(mapOf("RAP-7" to "la commessa 26ST003 è a corpo"), d.fuori)
        assertEquals(emptyMap<String, String>(), DaFatturare.daJson(JSONObject()).fuori)
    }
}
