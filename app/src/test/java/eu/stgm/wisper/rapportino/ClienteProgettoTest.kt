package eu.stgm.wisper.rapportino

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

/**
 * Il cliente del rapportino e l'ultimo progetto (04/12/2026, docs/gestionale/rapportino-lavori.md §9): gli stessi casi
 * del computer (pc/prove/casi-cliente-progetto.json, pc/prove/cliente-progetto.test.js). Si confrontano gli id, non
 * l'ordine: ogni app tiene il suo.
 */
class ClienteProgettoTest {
    private val casi = run {
        val file = listOf(File("../pc/prove/casi-cliente-progetto.json"), File("pc/prove/casi-cliente-progetto.json")).first { it.exists() }
        JSONObject(file.readText(Charsets.UTF_8))
    }

    /** Un valore del JSON come testo: numeri e testi uguali ("3" e 3), null o assente = "". */
    private fun JSONObject.t(k: String): String = if (!has(k) || isNull(k)) "" else get(k).toString()

    private fun oggetti(a: JSONArray?): List<JSONObject> = (0 until (a?.length() ?: 0)).map { a!!.getJSONObject(it) }

    private fun progetto(o: JSONObject) = Progetto(
        id = o.t("id"), idCommessa = o.t("idCommessa"), codice = o.t("codice"), descrizione = o.t("descrizione"),
        intestatoA = o.t("intestatoA"), stato = o.t("stato"), creato = o.t("creato"), ultimoRapportino = o.t("ultimoRapportino"),
    )

    private fun lavoro(o: JSONObject, i: Int) = Rapportino(
        idLocale = "W-$i", data = LocalDate.parse(o.t("data").ifBlank { "2026-12-04" }),
        idCliente = o.t("idCliente"), cliente = o.t("cliente"), idProgetto = o.t("idProgetto"),
        stato = o.t("stato").takeIf { it.isNotBlank() }?.let { Stato.valueOf(it) } ?: Stato.BOZZA,
    )

    private fun lavori(a: JSONArray?) = oggetti(a).mapIndexed { i, o -> lavoro(o, i) }

    private val progetti = oggetti(casi.getJSONArray("progetti")).map(::progetto)

    @Test
    fun clientiDelRapportino() {
        val elenco = oggetti(casi.getJSONArray("clientiDelRapportino"))
        assertTrue(elenco.size >= 6)
        elenco.forEach { c ->
            val attesi = oggetti(c.getJSONArray("clienti")).map { Giornate.ClienteDelRapportino(it.t("idCliente"), it.t("cliente")) }
            assertEquals(c.getString("nome"), attesi, Giornate.clientiDelRapportino(lavori(c.getJSONArray("lavori"))))
        }
    }

    @Test
    fun ultimoProgetto() {
        val elenco = oggetti(casi.getJSONArray("ultimoProgetto"))
        assertTrue(elenco.size >= 6)
        elenco.forEach { c ->
            val tutti = progetti + oggetti(c.optJSONArray("progettiInPiu")).map(::progetto)
            val u = RegoleProgetti.ultimo(tutti, c.t("idCommessa"), lavori(c.getJSONArray("lavori")))
            assertEquals(c.getString("nome"), c.t("ultimo").ifBlank { null }, u?.id)
        }
    }

    @Test
    fun progettiInVista() {
        val elenco = oggetti(casi.getJSONArray("progettiInVista"))
        assertTrue(elenco.size >= 9)
        elenco.forEach { c ->
            val visti = RegoleProgetti.inVista(progetti, c.t("idCommessa"), c.t("idScelto").ifBlank { null }, c.t("testo"), lavori(c.getJSONArray("lavori")))
            val attesi = c.getJSONArray("inVista").let { a -> (0 until a.length()).map { a.get(it).toString() } }
            assertEquals(c.getString("nome"), attesi.sortedBy { it.toLong() }, visti.map { it.id }.sortedBy { it.toLong() })
        }
    }

    /** I progetti nati sul telefono e ancora in coda hanno l'id vuoto: si riconoscono dall'idLocale, nei lavori e nella scelta. */
    @Test
    fun progettiInAttesaSulTelefono() {
        val giorno = LocalDate.of(2026, 12, 4)
        val vecchio = Progetto(id = "1", idCommessa = "26ST010", codice = "ED-001", creato = "2026-10-01T09:00:00")
        val inCoda = Progetto(id = "", idLocale = "P-abc", idCommessa = "26ST010", codice = "ED-002", descrizione = "Quadro nuovo", creato = "2026-12-03T23:59:59")
        val altro = Progetto(id = "", idLocale = "P-def", idCommessa = "26ST010", codice = "ED-003", creato = "2026-11-01T23:59:59")
        val tutti = listOf(vecchio, inCoda, altro)
        // Il piu' recente e' quello in coda, nato ieri.
        assertEquals("P-abc", RegoleProgetti.ultimo(tutti, "26ST010", emptyList())?.idLocale)
        // Un lavoro di oggi sul progetto P-def (ancora in coda) lo rende l'ultimo.
        val conNuovo = Rapportino("W-1", giorno, progettoNuovo = ProgettoNuovo("P-def", "ED-003", true))
        assertEquals("P-def", RegoleProgetti.ultimo(tutti, "26ST010", listOf(conNuovo))?.idLocale)
        // Barra vuota: l'ultimo e quello scelto (per idLocale); nessuno degli altri due in coda salta fuori per sbaglio.
        assertEquals(listOf("1", "P-abc"), RegoleProgetti.inVista(tutti, "26ST010", "1", "", emptyList()).map(RegoleProgetti::chiave))
        assertEquals(listOf("P-abc"), RegoleProgetti.inVista(tutti, "26ST010", "P-abc", "", emptyList()).map(RegoleProgetti::chiave))
        // Con un testo si trovano anche quelli in coda.
        assertEquals(listOf("P-abc"), RegoleProgetti.inVista(tutti, "26ST010", null, "quadro nuovo", emptyList()).map(RegoleProgetti::chiave))
    }
}
