package eu.stgm.wisper.rapportino

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

/**
 * Le righe del lavoro (1.8.0, invoice.md §1): gli stessi casi del server e del computer (server/prove/casi-righe.json,
 * server/src/righe.js, pc/ui/regole-righe.js), al centesimo. Più le regole del telefono: le righe proposte, i lavori di
 * prima, il conto, la forma che parte col rapportino e quella che arriva dal server.
 */
class RigheTest {
    private val casi: JSONObject = run {
        val file = listOf(File("../server/prove/casi-righe.json"), File("server/prove/casi-righe.json")).first { it.exists() }
        JSONObject(file.readText(Charsets.UTF_8))
    }

    private fun numeroONull(o: JSONObject, k: String): Double? = if (!o.has(k) || o.isNull(k)) null else o.getDouble(k)

    private fun regole(o: JSONObject) = Regole(
        tariffaFissa = numeroONull(o, "tariffaFissa"), pagaViaggio = o.getBoolean("pagaViaggio"), kmRimborsati = o.getBoolean("kmRimborsati"),
        euroKm = o.getDouble("euroKm"), maggExtra = o.getDouble("maggExtra"),
    )

    // -------------------------------------------------- i casi condivisi

    @Test
    fun `Tot IE e Tot IC al centesimo`() {
        val importi = casi.getJSONArray("importi")
        assertTrue(importi.length() >= 10)
        for (i in 0 until importi.length()) {
            val c = importi.getJSONObject(i)
            val r = c.getJSONObject("riga")
            val riga = RigaLavoro(
                nome = "Riga di prova", unita = "Nr", quantita = numeroONull(r, "quantita"), prezzo = numeroONull(r, "prezzo"),
                sconto = numeroONull(r, "sconto") ?: 0.0, aliquota = numeroONull(r, "aliquota") ?: 22.0,
            )
            assertEquals(c.getString("nome"), c.getDouble("importo"), riga.importo, 0.0)
            assertEquals(c.getString("nome"), c.getDouble("conIva"), riga.conIva, 0.0)
            // Anche con la funzione a numeri (aliquota null = 22).
            assertEquals(c.getString("nome"), c.getDouble("conIva"),
                Righe.conIva(numeroONull(r, "quantita"), numeroONull(r, "prezzo"), numeroONull(r, "sconto"), numeroONull(r, "aliquota")), 0.0)
        }
    }

    @Test
    fun `il genere di una riga`() {
        val generi = casi.getJSONArray("generi")
        assertTrue(generi.length() >= 15)
        for (i in 0 until generi.length()) {
            val c = generi.getJSONObject(i)
            assertEquals(c.getString("unita") + " · " + c.getString("nome"), c.getString("genere"), Righe.genere(c.getString("unita"), c.getString("nome")))
        }
    }

    @Test
    fun `le colonne del lavoro dalle righe`() {
        val colonne = casi.getJSONArray("colonne")
        assertTrue(colonne.length() >= 6)
        for (i in 0 until colonne.length()) {
            val c = colonne.getJSONObject(i)
            val nome = c.getString("nome")
            val righe = RigaLavoro.lista(c.getJSONArray("righe"))
            val k = Righe.colonne(righe, numeroONull(c, "tariffaPrima"))
            val a = c.getJSONObject("atteso")
            assertEquals(nome, a.getDouble("oreLavoro"), k.oreLavoro, 0.0)
            assertEquals(nome, a.getDouble("oreExtra"), k.oreExtra, 0.0)
            assertEquals(nome, a.getDouble("oreViaggio"), k.oreViaggio, 0.0)
            assertEquals(nome, a.getDouble("km"), k.km, 0.0)
            assertEquals(nome, a.getDouble("compensoOre"), k.compensoOre, 0.0)
            assertEquals(nome, a.getDouble("rimborsoKm"), k.rimborsoKm, 0.0)
            assertEquals(nome, a.getDouble("importoAltre"), k.importoAltre, 0.0)
            assertEquals(nome, a.getDouble("tariffa"), k.tariffa, 0.0)
            assertEquals(nome, numeroONull(a, "euroKm"), k.euroKm)
            assertEquals(nome, a.getDouble("oreTotali"), k.oreTotali, 0.0)
            assertEquals(nome, a.getDouble("totaleRighe"), k.totaleRighe, 0.0)
            assertEquals(nome, a.getDouble("totaleConIva"), k.totaleConIva, 0.0)
        }
    }

    @Test
    fun `i prezzi imposti dalla tariffa fissa`() {
        val imposti = casi.getJSONArray("imposti")
        assertTrue(imposti.length() >= 15)
        for (i in 0 until imposti.length()) {
            val c = imposti.getJSONObject(i)
            assertEquals(c.getString("nome") + " · " + c.getString("genere"), numeroONull(c, "prezzo"), Righe.prezzoImposto(c.getString("genere"), regole(c.getJSONObject("regole"))))
        }
    }

    // -------------------------------------------------- le regole del telefono

    private val fissa = Regole(tariffaFissa = 30.0, pagaViaggio = false, kmRimborsati = true, euroKm = 0.76, maggExtra = 25.0)
    private val libera = Regole(euroKm = 0.5)

    @Test
    fun `le righe proposte vengono dalle righe solite del cliente, senza quantita, col prezzo delle ore ritoccato`() {
        val cliente = Cliente(
            "C2", "Rossi Impianti Srl",
            righeSolite = listOf(
                RigaLavoro(idServizio = "8", codice = "CON", nome = "Ore di consulenza", quantita = null, unita = "Ore", prezzo = 40.0),
                RigaLavoro(idServizio = "11", codice = "KM", nome = "Rimborso chilometrico", quantita = null, unita = "Km", prezzo = 0.5),
            ),
        )
        val r = Righe.proposte(cliente, libera, tariffa = 42.0, attivitaBase = "71.12.10")
        assertEquals(listOf("r1", "r2"), r.map { it.id })
        assertTrue(r.all { it.quantita == null && it.attivita == "71.12.10" })
        assertEquals(42.0, r[0].prezzo!!, 0.0)
        assertEquals(0.5, r[1].prezzo!!, 0.0)
        assertEquals("CON", r[0].codice)
        // Senza la tariffa proposta resta il prezzo della riga solita.
        assertEquals(40.0, Righe.proposte(cliente, libera, null, "")[0].prezzo!!, 0.0)
    }

    @Test
    fun `Elettrodinamica ha i prezzi imposti, e senza righe solite una riga di ore e una di km`() {
        val r = Righe.proposte(Cliente("C1", "Elettrodinamica", tariffaFissa = 30.0), fissa, tariffa = 50.0, attivitaBase = "")
        assertEquals(listOf(Righe.ORE, Righe.KM), r.map { it.genere })
        assertEquals(30.0, r[0].prezzo!!, 0.0)
        assertEquals(0.76, r[1].prezzo!!, 0.0)
        // Un cliente che non rimborsa i km: solo le ore.
        assertEquals(1, Righe.proposte(null, libera.copy(kmRimborsati = false), 40.0, "").size)
        // Le ore extra di Elettrodinamica con la maggiorazione, il viaggio a zero.
        val conto = Righe.conto(
            listOf(
                RigaLavoro(id = "r1", nome = "Ore di lavoro", unita = "Ore", quantita = 6.0, prezzo = 99.0),
                RigaLavoro(id = "r2", nome = "Ore extra", unita = "Ore", quantita = 2.0, prezzo = 99.0),
                RigaLavoro(id = "r3", nome = "Ore di viaggio", unita = "Ore", quantita = 1.0, prezzo = 99.0),
                RigaLavoro(id = "r4", nome = "Rimborso chilometrico", unita = "Km", quantita = 100.0, prezzo = 9.0),
            ),
            spese = 12.0, regole = fissa, tariffaPrima = null,
        )
        assertEquals(30.0 * 6 + 37.5 * 2, conto.compensoOre, 0.0)
        assertEquals(76.0, conto.rimborsoKm, 0.0)
        assertEquals(255.0 + 76.0 + 12.0, conto.totale, 0.0)
        assertEquals(9.0, conto.oreTotali, 0.0)
    }

    @Test
    fun `un lavoro di prima senza righe le ritrova dai campi, con gli stessi numeri`() {
        val r = Rapportino(
            "W-1", LocalDate.of(2026, 11, 20), idCliente = "C2", cliente = "Rossi", oreLavoro = 4.0, oreViaggio = 1.0, oreExtra = 0.5, km = 38.0,
            tariffa = 42.0, spese = 10.0,
            indennita = listOf(Indennita(idServizio = "9", codice = "IND1", descrizione = "Indennità di trasferta", quantita = 1.0, unita = "Giorni", prezzo = 46.48)),
        )
        val righe = Righe.daCampi(r, libera.copy(pagaViaggio = true, maggExtra = 10.0), conPrezzi = true)
        assertEquals(listOf("r1", "r2", "r3", "r4", "r5"), righe.map { it.id })
        assertEquals(listOf(Righe.ORE, Righe.VIAGGIO, Righe.EXTRA, Righe.KM, Righe.ALTRO), righe.map { it.genere })
        val vecchio = Calcolo.calcola(r, libera.copy(pagaViaggio = true, maggExtra = 10.0))
        val nuovo = Calcolo.calcola(r.copy(righe = righe), libera.copy(pagaViaggio = true, maggExtra = 10.0))
        assertEquals(vecchio.totale, nuovo.totale, 0.0)
        assertEquals(vecchio.compensoOre, nuovo.compensoOre, 0.0)
        assertEquals(vecchio.rimborsoKm, nuovo.rimborsoKm, 0.0)
        assertEquals(46.48, nuovo.indennita, 0.0)
        // Senza i soldi i prezzi non si sanno (li tiene il server, riga per riga).
        assertTrue(Righe.daCampi(r, libera, conPrezzi = false).all { it.prezzo == null })
    }

    @Test
    fun `le righe partono col rapportino e tornano dal server coi conti`() {
        val righe = listOf(
            RigaLavoro(id = "r1", idServizio = "8", codice = "CON", nome = "Ore di consulenza", quantita = 2.5, unita = "Ore", prezzo = 45.0),
            RigaLavoro(id = "r2", nome = "Materiale", quantita = 3.0, unita = "Pz", prezzo = 9.99, aliquota = 10.0, attivita = "71.12.10"),
            RigaLavoro(id = "r3", nome = "Da scrivere", quantita = null, unita = "Nr"),
        )
        val r = Rapportino("W-2", LocalDate.of(2026, 12, 2), cliente = "Rossi", righe = righe, indennita = emptyList())
        val o = r.perIlFoglio()
        val a = o.getJSONArray("righe")
        assertEquals(3, a.length())
        assertEquals(8L, a.getJSONObject(0).get("idServizio"))
        assertTrue(a.getJSONObject(0).isNull("attivita") || !a.getJSONObject(0).has("attivita"))
        assertEquals("71.12.10", a.getJSONObject(1).getString("attivita"))
        // Con le righe non partono le indennità (vince l'elenco delle righe).
        assertFalse(o.has("indennita"))
        // La copia sul telefono le tiene, e torna uguale.
        val copia = Rapportino.daJson(r.aJson())
        assertEquals(righe.map { it.senzaServer() }, copia.righe!!.map { it.senzaServer() })
        assertEquals(r.soloCompilato(), copia.soloCompilato())
        // Un rapportino in coda della versione di prima non ha le righe: non si mandano (il server le fa da sé).
        val vecchio = Rapportino.daJson(JSONObject().put("idLocale", "W-3").put("data", "2026-11-30").put("oreLavoro", 4).put("tariffa", 40))
        assertNull(vecchio.righe)
        assertFalse(vecchio.perIlFoglio().has("righe"))
        // Dal server: Tot. IE e Tot. IC come li ha fatti lui, il genere lo rifà il telefono.
        val dalServer = RigaLavoro.daJson(JSONObject().put("id", "r1").put("idServizio", 4).put("codice", "IND-TR").put("nome", "Indennità di trasferta")
            .put("quantita", 2).put("unita", "Giorni").put("prezzo", 30).put("sconto", 0).put("aliquota", 22).put("attivita", "").put("genere", "altro")
            .put("importo", 60).put("conIva", 73.2))
        assertEquals("4", dalServer.idServizio)
        assertEquals(Righe.ALTRO, dalServer.genere)
        assertEquals(73.2, dalServer.conIvaServer!!, 0.0)
        // Chi non vede i soldi: il server non manda prezzo, sconto, Tot. IE e Tot. IC.
        val senzaSoldi = RigaLavoro.daJson(JSONObject().put("id", "r1").put("nome", "Ore di lavoro").put("quantita", 3).put("unita", "Ore"))
        assertNull(senzaSoldi.prezzo)
        assertEquals("3 Ore", senzaSoldi.dettaglio(false))
    }

    @Test
    fun `il conto del lavoro con le righe, le ore per l'avviso e le righe per il PDF`() {
        val righe = listOf(
            RigaLavoro(id = "r1", nome = "Ore di lavoro", quantita = 4.0, unita = "Ore", prezzo = 45.0),
            RigaLavoro(id = "r2", nome = "Rimborso chilometrico", quantita = 38.0, unita = "Km", prezzo = 0.45),
            RigaLavoro(id = "r3", codice = "IND-TR", nome = "Indennità di trasferta", quantita = 1.0, unita = "Nr", prezzo = 30.0),
        )
        val r = Rapportino("W-4", LocalDate.of(2026, 12, 2), cliente = "Rossi", righe = righe, spese = 5.5)
        val k = Calcolo.calcola(r, libera)
        assertEquals(180.0, k.compensoOre, 0.0)
        assertEquals(17.1, k.rimborsoKm, 0.0)
        assertEquals(30.0, k.indennita, 0.0)
        assertEquals(232.6, k.totale, 0.0)
        assertEquals(45.0, k.tariffa, 0.0)
        assertEquals(0.45, k.euroKm, 0.0)
        // Per i PDF di sempre le righe "altro" sono le indennità di prima.
        val pdf = r.comeDalFoglio(k)
        assertEquals(1, pdf.getJSONArray("indennita").length())
        assertEquals("Indennità di trasferta", pdf.getJSONArray("indennita").getJSONObject(0).getString("descrizione"))
        assertEquals(3, pdf.getJSONArray("righe").length())
        assertTrue(Righe.soloIndennita(righe))
        assertFalse(Righe.soloIndennita(righe + RigaLavoro(id = "r4", nome = "Collaudo", quantita = 1.0, unita = "A corpo", prezzo = 100.0)))
        // Una riga senza quantità non conta e non va nel PDF.
        assertEquals("Quantità da scrivere", RigaLavoro(nome = "Ore", unita = "Ore").dettaglio(true))
        assertEquals("2,5 Ore × 45,00 € − 10%", RigaLavoro(nome = "Ore", unita = "Ore", quantita = 2.5, prezzo = 45.0, sconto = 10.0).dettaglio(true))
        assertEquals("0,4321 €", Righe.euroUnitario(0.4321))
        assertEquals("r3", Righe.idNuovo(listOf(RigaLavoro(id = "r1"), RigaLavoro(id = "r2"), RigaLavoro(id = "r4"))))
    }

    @Test
    fun `le attivita ATECO dalle impostazioni`() {
        val l = Righe.attivitaDa(mapOf("ATTIVITA_ATECO" to """[{"codice":"71.12.10","descrizione":"Attività degli studi d'ingegneria"},{"codice":"74.90.99"}]"""))
        assertEquals(listOf("71.12.10", "74.90.99"), l.map { it.codice })
        assertTrue(Righe.attivitaDa(emptyMap()).isEmpty())
        assertTrue(Righe.attivitaDa(mapOf("ATTIVITA_ATECO" to "rotto")).isEmpty())
    }

    // -------------------------------------------------- 03/12/2026: tre righe pronte, il servizio dal codice

    @Test
    fun `tre righe pronte, le righe del lavoro riempiono le prime`() {
        assertEquals(3, Righe.RIGHE_PRONTE)
        assertEquals(3, Righe.vuoteDaMostrare(null))
        assertEquals(3, Righe.vuoteDaMostrare(emptyList()))
        // Le righe proposte (senza quantità) contano: ore e km del cliente, poi una vuota.
        assertEquals(1, Righe.vuoteDaMostrare(listOf(RigaLavoro(id = "r1", nome = "Ore di lavoro", unita = "Ore"), RigaLavoro(id = "r2", nome = "Rimborso chilometrico", unita = "Km"))))
        assertEquals(2, Righe.vuoteDaMostrare(listOf(RigaLavoro(id = "r1", nome = "Ore di lavoro", unita = "Ore", quantita = 3.0))))
        assertEquals(0, Righe.vuoteDaMostrare(List(4) { RigaLavoro(id = "r$it", nome = "Riga $it", quantita = 1.0) }))
        // Una riga vuota: niente codice, nome e quantità (l'unità e l'attività di base non contano).
        assertTrue(Righe.vuota(RigaLavoro(id = "r3", unita = "Nr", attivita = "71.12.10")))
        assertFalse(Righe.vuota(RigaLavoro(id = "r3", codice = "ASS-H")))
        assertFalse(Righe.vuota(RigaLavoro(id = "r3", nome = "Pedaggio")))
        assertFalse(Righe.vuota(RigaLavoro(id = "r3", quantita = 1.0)))
    }

    private val listino = listOf(
        VoceListino("8", "Assistenza tecnica oraria", codice = "ASS-H", unita = "Ore", prezzo = 45.0, aliquotaIva = 22.0),
        VoceListino("9", "Indennità di trasferta giornaliera", codice = "IND 1", unita = "Giorni", prezzo = 46.48, aliquotaIva = 0.0),
        VoceListino("10", "Servizio archiviato", codice = "OLD", prezzo = 10.0, attivo = false),
        VoceListino("11", "Materiale di consumo", codice = "MAT", unita = "Pz", prezzo = null, aliquotaIva = 10.0),
    )

    @Test
    fun `il codice scritto trova il servizio attivo, senza badare a maiuscole e spazi`() {
        assertEquals("ASS-H", Righe.chiaveCodice(" ass-h "))
        assertEquals("IND1", Righe.chiaveCodice("ind 1"))
        assertEquals("8", Righe.servizioDelCodice("ass-h", listino)?.id)
        assertEquals("8", Righe.servizioDelCodice("  ASS-H", listino)?.id)
        assertEquals("9", Righe.servizioDelCodice("IND1", listino)?.id)
        assertEquals("9", Righe.servizioDelCodice("in d 1", listino)?.id)
        // Un servizio archiviato no; un codice a metà no; vuoto no.
        assertNull(Righe.servizioDelCodice("OLD", listino))
        assertNull(Righe.servizioDelCodice("ASS", listino))
        assertNull(Righe.servizioDelCodice("  ", listino))
        assertNull(Righe.servizioDelCodice("ASS-H", emptyList()))
    }

    @Test
    fun `col codice di un servizio la riga prende il servizio e tiene la quantita`() {
        val libera = Regole(euroKm = 0.5)
        val r = RigaLavoro(id = "r3", quantita = 2.0, unita = "Nr", sconto = 5.0, attivita = "71.12.10")
        val n = Righe.conCodice(r, "ass-h", listino, libera)
        assertEquals("8", n.idServizio)
        assertEquals("ASS-H", n.codice)
        assertEquals("Assistenza tecnica oraria", n.nome)
        assertEquals("Ore", n.unita)
        assertEquals(45.0, n.prezzo!!, 0.0)
        assertEquals(22.0, n.aliquota, 0.0)
        assertEquals(2.0, n.quantita!!, 0.0)
        assertEquals("r3", n.id)
        assertEquals("71.12.10", n.attivita)
        // Un servizio senza prezzo lascia il prezzo che la riga aveva.
        val m = Righe.conCodice(r.copy(prezzo = 3.5), "mat", listino, libera)
        assertEquals("Materiale di consumo", m.nome)
        assertEquals(3.5, m.prezzo!!, 0.0)
        assertEquals("Pz", m.unita)
        assertEquals(10.0, m.aliquota, 0.0)
        // Un codice che non è di un servizio cambia solo il codice, come scritto.
        val a = Righe.conCodice(r.copy(nome = "Pedaggio", prezzo = 4.2), "PED", listino, libera)
        assertEquals("PED", a.codice)
        assertEquals("Pedaggio", a.nome)
        assertEquals("", a.idServizio)
        // Lo stesso servizio che la riga ha già: niente si riscrive (un prezzo cambiato a mano resta).
        val gia = n.copy(prezzo = 40.0)
        val b = Righe.conCodice(gia, "Ass-H", listino, libera)
        assertEquals(40.0, b.prezzo!!, 0.0)
        assertEquals("Ass-H", b.codice)
        // Con la tariffa fissa (Elettrodinamica) il prezzo delle ore resta imposto.
        val fissa = Regole(tariffaFissa = 30.0, pagaViaggio = false, kmRimborsati = true, euroKm = 0.76, maggExtra = 25.0)
        assertEquals(30.0, Righe.conCodice(r, "ASS-H", listino, fissa).prezzo!!, 0.0)
    }
}
