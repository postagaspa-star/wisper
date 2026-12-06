package eu.stgm.wisper.rapportino

import eu.stgm.wisper.ui.MenuMappa
import eu.stgm.wisper.ui.ParteFiscalita
import eu.stgm.wisper.ui.Sezione
import eu.stgm.wisper.ui.SegmentoBanche
import eu.stgm.wisper.ui.sezioneDiRotta
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 06/12/2026 (docs/gestionale/menu.md): il menu laterale della mappa "Funzionalità" di Manuel. Gli stessi casi del computer
 * (pc/prove/casi-menu.json, pc/prove/regole.test.js), più la voce accesa per ogni pagina e le pagine Work in Progress.
 */
class MenuTest {
    private val casi: JSONObject = run {
        val file = listOf(File("../pc/prove/casi-menu.json"), File("pc/prove/casi-menu.json")).first { it.exists() }
        JSONObject(file.readText(Charsets.UTF_8))
    }

    @Test
    fun `i casi condivisi col computer`() {
        val elenco = casi.getJSONArray("casi")
        assertTrue(elenco.length() >= 8)
        for (i in 0 until elenco.length()) {
            val k = elenco.getJSONObject(i)
            val moduli = k.getJSONArray("moduli").let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }
            val atteso = k.getJSONArray("atteso").let { a -> (0 until a.length()).map { a.getString(it) } }
            assertEquals(k.getString("nota"), atteso, MenuMappa.righe(MenuMappa.menu(moduli, k.getBoolean("esterno"))))
        }
    }

    @Test
    fun `dalle sezioni accese, come le passa MainActivity`() {
        // Il titolare con tutto acceso: ogni sezione ha il suo posto nell'albero, niente resta fuori dal menu.
        val tutte = Sezione.entries.filter { it.accesa(Permessi.TUTTO, emptySet()) }
        assertEquals(Sezione.entries.toSet(), tutte.toSet())
        val m = MenuMappa.menu(tutte, esterno = false)
        assertEquals(listOf("dashboard", "fatturazione", "gestione", "ticket", "fiscalita", "calendario", "documentale", "previdenza", "impostazioni", "altro"), m.map { it.chiave })
        val foglie = m.flatMap { if (it.gruppo) it.sotto else listOf(it) }
        assertEquals(Sezione.entries.toSet(), foglie.mapNotNull { it.sezione }.toSet())
        // Fatturazione e Banche vogliono i soldi: senza, niente Fatture né Fiscalità (né Partita IVA, Immobili, Previdenza).
        val senzaSoldi = Permessi(Permessi.TUTTO.livelli + (Moduli.COSTI to 0))
        val righe = MenuMappa.righe(MenuMappa.menu(Sezione.entries.filter { it.accesa(senzaSoldi, emptySet()) }, esterno = false))
        assertEquals("Fatturazione › Preventivi · Spese", righe[1])
        assertTrue(righe.none { it.startsWith("Fiscalità") || it.startsWith("Previdenza") || it.startsWith("Documenti") })
        assertEquals("Altro › Clienti e fornitori · Documenti · WhatsApp · Portale clienti", righe.last())
    }

    @Test
    fun `chiavi uniche, le pagine Work in Progress e le due Banche`() {
        val tutte = MenuMappa.ALBERO.flatMap { listOf(it) + it.sotto }.map { it.chiave }
        assertEquals("chiavi uniche (bersagli menu-<chiave>)", tutte.size, tutte.toSet().size)
        // Ogni voce sola e ogni gruppo ha il suo colore e la sua icona; le voci dei gruppi una pagina.
        MenuMappa.ALBERO.forEach { v -> assertTrue(v.chiave, v.aspetto != null) }
        MenuMappa.ALBERO.flatMap { if (it.gruppo) it.sotto else listOf(it) }.forEach { assertTrue(it.chiave, it.sezione != null) }
        val wip = MenuMappa.ALBERO.flatMap { if (it.gruppo) it.sotto else listOf(it) }.filter { it.wip }
        assertEquals(listOf("Fiscalità", "Partita IVA", "Immobili", "Previdenza"), wip.map { it.nome })
        wip.forEach { assertEquals("wip/" + it.chiave, it.rotta) }
        // Una Work in Progress si vede col permesso della sua voce: Fatturazione › Fiscalità con le fatture, le altre con Fiscalità.
        assertEquals(Sezione.FATTURAZIONE, sezioneDiRotta("wip/fiscalita-fatture", Sezione.DASHBOARD))
        assertEquals(Sezione.FISCALITA, sezioneDiRotta("wip/previdenza", Sezione.DASHBOARD))
        assertEquals(Sezione.FISCALITA, sezioneDiRotta("wip/immobili", Sezione.FISCALITA))
        assertEquals(Sezione.DASHBOARD, sezioneDiRotta("wip/inventata", Sezione.DASHBOARD))
        // Le due Banche: in Fiscalità lo Scadenziario, in Impostazioni i conti.
        assertEquals(SegmentoBanche.SCADENZIARIO, MenuMappa.voce("banche")?.segmentoBanche)
        assertEquals(SegmentoBanche.CONTI, MenuMappa.voce("conti")?.segmentoBanche)
        assertEquals("fiscalita", MenuMappa.gruppoDi("banche"))
        assertEquals("impostazioni", MenuMappa.gruppoDi("conti"))
        // Le parti di Fiscalità.
        assertEquals(ParteFiscalita.TASSE, MenuMappa.voce("tasse")?.parteFiscalita)
        assertEquals(ParteFiscalita.DICHIARAZIONE, MenuMappa.voce("dichiarazione")?.parteFiscalita)
        assertNull(MenuMappa.voce("inventata"))
    }

    @Test
    fun `la voce accesa per ogni pagina, e il suo gruppo`() {
        val sp = ParteFiscalita.SPESE
        val sc = SegmentoBanche.SCADENZIARIO
        fun a(s: Sezione, vararg pila: String, parte: ParteFiscalita = sp, seg: SegmentoBanche = sc) = MenuMappa.attiva(s, pila.toList(), parte, seg)
        val casi = listOf(
            a(Sezione.DASHBOARD) to ("dashboard" to ""),
            a(Sezione.DASHBOARD, "tutto") to ("dashboard" to ""),
            a(Sezione.FATTURAZIONE) to ("fatture" to "fatturazione"),
            a(Sezione.FATTURAZIONE, "fattura/12") to ("fatture" to "fatturazione"),
            a(Sezione.FATTURAZIONE, "invoice/vendite") to ("vendite" to "fatturazione"),
            a(Sezione.FATTURAZIONE, "invoice/vendite", "fattura/12") to ("vendite" to "fatturazione"),
            a(Sezione.FATTURAZIONE, "invoice/acquisti") to ("acquisti" to "fatturazione"),
            a(Sezione.PREVENTIVI, "invoice/preventivi") to ("preventivi" to "fatturazione"),
            a(Sezione.PREVENTIVI) to ("preventivi" to "fatturazione"),
            a(Sezione.FATTURAZIONE, "invoice/proforma") to ("proforma" to "fatturazione"),
            a(Sezione.FATTURAZIONE, "invoice/impostazioni") to ("impostazioni-fatture" to "altro"),
            a(Sezione.SPESE, "trasferta/3") to ("spese" to "fatturazione"),
            a(Sezione.FATTURAZIONE, "wip/fiscalita-fatture") to ("fiscalita-fatture" to "fatturazione"),
            a(Sezione.COMMESSE, "commessa/26ST044") to ("commesse" to "gestione"),
            // Dalla commessa al suo cliente: la pagina in cima è di Clienti e fornitori.
            a(Sezione.COMMESSE, "commessa/26ST044", "cliente/C1") to ("clienti" to "altro"),
            a(Sezione.PROGETTI) to ("progetti" to "gestione"),
            a(Sezione.SERVIZI) to ("servizi" to "gestione"),
            a(Sezione.RAPPORTINI) to ("rapportini" to "gestione"),
            a(Sezione.TICKET, "ticket/4") to ("ticket" to ""),
            a(Sezione.FISCALITA) to ("spese-personali" to "fiscalita"),
            a(Sezione.FISCALITA, parte = ParteFiscalita.TASSE) to ("tasse" to "fiscalita"),
            a(Sezione.FISCALITA, "fiscalita-voce/3", parte = ParteFiscalita.DICHIARAZIONE) to ("dichiarazione" to "fiscalita"),
            a(Sezione.BANCHE) to ("banche" to "fiscalita"),
            a(Sezione.BANCHE, seg = SegmentoBanche.MOVIMENTI) to ("banche" to "fiscalita"),
            a(Sezione.BANCHE, "banche-voce/2", seg = SegmentoBanche.CONTI) to ("conti" to "impostazioni"),
            a(Sezione.ATTIVITA) to ("scadenze" to "calendario"),
            a(Sezione.ATTIVITA, "calendario") to ("scadenze" to "calendario"),
            a(Sezione.FISCALITA, "wip/partita-iva") to ("partita-iva" to "documentale"),
            a(Sezione.FISCALITA, "wip/previdenza") to ("previdenza" to ""),
            a(Sezione.AMMINISTRAZIONE, "amm/utenti") to ("studio" to "impostazioni"),
            a(Sezione.PERSONE, "persona/1") to ("persone" to "impostazioni"),
            a(Sezione.MODELLI) to ("modelli" to "impostazioni"),
            a(Sezione.CLIENTI, "cliente/C001") to ("clienti" to "altro"),
            a(Sezione.DOCUMENTI) to ("documenti" to "altro"),
            a(Sezione.COMUNICAZIONI) to ("comunicazioni" to "altro"),
            a(Sezione.PORTALE) to ("portale" to "altro"),
            a(Sezione.FISCALITA, "wip/inventata") to ("" to ""),
        )
        casi.forEachIndexed { i, (voce, atteso) ->
            assertEquals("caso $i", atteso.first, voce)
            assertEquals("caso $i", atteso.second, MenuMappa.gruppoDi(voce))
        }
    }

    @Test
    fun `i gruppi - aperto quello della pagina, acceso da chiuso, il numerino sommato`() {
        // Il menu si apre col solo gruppo della pagina aperta; una voce sola (Ticket, Dashboard) non ne apre nessuno.
        assertEquals(setOf("fiscalita"), MenuMappa.apertiDi("banche"))
        assertEquals(setOf("impostazioni"), MenuMappa.apertiDi("conti"))
        assertEquals(emptySet<String>(), MenuMappa.apertiDi("ticket"))
        assertEquals(emptySet<String>(), MenuMappa.apertiDi(""))
        // Chiuso, il gruppo della pagina aperta si accende (la pagina è nascosta lì dentro); aperto si accende la sua voce.
        val fatt = MenuMappa.voce("fatturazione")!!
        assertTrue(MenuMappa.gruppoAcceso(fatt, "vendite", aperto = false))
        assertFalse(MenuMappa.gruppoAcceso(fatt, "vendite", aperto = true))
        assertFalse(MenuMappa.gruppoAcceso(fatt, "commesse", aperto = false))
        // Il numerino: chiuso la somma delle voci, aperto nessuno sulla testata.
        assertEquals(5, MenuMappa.numeroGruppo(listOf(2, 0, 3), aperto = false))
        assertEquals(0, MenuMappa.numeroGruppo(listOf(2, 0, 3), aperto = true))
        // Lo porta solo la voce che è la pagina del suo modulo: Fatture sì, Vendite e Impostazioni fatture no; Banche dello
        // scadenziario sì, quella dei conti no; Studio e utenti, Scadenze e le Work in Progress no.
        fun con(k: String) = MenuMappa.voce(k)!!.conNumerino
        assertTrue(con("fatture") && con("rapportini") && con("ticket") && con("documenti") && con("persone") && con("mezzi"))
        assertTrue(con("collaboratori") && con("comunicazioni") && con("portale") && con("integrazioni") && con("banche"))
        assertFalse(con("vendite") || con("impostazioni-fatture") || con("conti") || con("studio") || con("scadenze"))
        assertFalse(con("previdenza") || con("fiscalita-fatture") || con("spese-personali"))
    }

    @Test
    fun `esterno - La tua scheda, niente Work in Progress anche coi permessi`() {
        val tutte = Sezione.entries.map { it.modulo }.toSet()
        val m = MenuMappa.menu(tutte, esterno = true)
        assertEquals("La tua scheda", m.first { it.chiave == "impostazioni" }.sotto.first { it.chiave == "collaboratori" }.nome)
        assertTrue(m.flatMap { if (it.gruppo) it.sotto else listOf(it) }.none { it.wip })
        assertTrue(m.none { it.chiave == "previdenza" || it.chiave == "documentale" })
        assertEquals(emptyList<String>(), MenuMappa.righe(MenuMappa.menu(emptySet<String>(), esterno = false)))
    }
}
