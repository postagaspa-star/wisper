package eu.stgm.wisper.rapportino

import eu.stgm.wisper.ui.GiornataStato
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * La pagina unica del rapportino sul telefono (11/11/2026, "lo stesso editor a tre colonne anche sul telefono"): la
 * fila dei lavori, il lavoro scelto che si copia nella fila mentre si scrive, i lavori aggiunti e lasciati vuoti, il
 * controllo lavoro per lavoro a Salva rapportino.
 */
class PaginaRapportinoTest {
    private val giorno = LocalDate.of(2026, 10, 22)

    private fun scritto(g: GiornataStato, cliente: String, ore: Double): Rapportino =
        g.lavoroNuovo().copy(cliente = cliente, idCliente = "C1", oreLavoro = ore, descrizione = "Collaudo", tariffa = 42.0)

    @Test
    fun `un rapportino nuovo ha subito un lavoro scelto, con la scelta del cliente aperta`() {
        val g = GiornataStato(Giornata.nuova("Manuel", giorno), nuova = true)
        g.preparaPagina(scrive = true)
        assertNotNull(g.aperto)
        val m = g.aperto!!
        assertEquals(1, g.lavori.size)
        assertTrue(m.perChiAperto)
        // Un lavoro aggiunto e non toccato non e' una modifica: uscendo non si chiede niente.
        assertTrue(g.vuoto(g.lavori.first()))
        assertFalse(g.cambiata)
    }

    @Test
    fun `chi legge soltanto non trova lavori nuovi`() {
        val g = GiornataStato(Giornata.nuova("Manuel", giorno), nuova = true)
        g.preparaPagina(scrive = false)
        assertNull(g.aperto)
        assertTrue(g.lavori.isEmpty())
    }

    @Test
    fun `quello che si scrive va subito nel lavoro della fila`() {
        val g = GiornataStato(Giornata.nuova("Manuel", giorno), nuova = true)
        g.preparaPagina(scrive = true)
        val m = g.aperto!!
        m.cliente = "Rossi Impianti Srl"; m.idCliente = "C2"; m.oreLavoro = "6"; m.km = "48"
        g.sincronizza(m)
        val l = g.lavori.single()
        assertEquals("Rossi Impianti Srl", l.cliente)
        assertEquals(6.0, l.oreLavoro, 0.0)
        assertEquals(48.0, l.km, 0.0)
        assertEquals(g.idLocale, l.idLocaleGiornata)
        assertTrue(g.cambiata)
    }

    @Test
    fun `tornando a un lavoro si ritrova il suo modulo, anche la scelta a meta'`() {
        val g = GiornataStato(Giornata.nuova("Manuel", giorno), nuova = true)
        g.preparaPagina(scrive = true)
        val primo = g.aperto!!
        primo.cliente = "Rossi Impianti Srl"; primo.apriPerChi(commessa = true, progetto = false)
        g.sincronizza(primo)
        val secondo = g.aggiungiLavoro()
        assertEquals(2, g.lavori.size)
        assertSame(secondo, g.aperto)
        g.scegli(g.lavori.first())
        assertSame(primo, g.aperto)
        assertTrue(primo.perChiAperto && primo.sceltaCommessa)
        // "Lascia com'era" rimette il cliente di prima del Cambia.
        primo.cliente = "Altro"
        primo.annullaPerChi()
        assertEquals("Rossi Impianti Srl", primo.cliente)
        assertFalse(primo.perChiAperto)
    }

    @Test
    fun `a Salva rapportino i lavori lasciati vuoti escono, quelli scritti restano`() {
        val g = GiornataStato(Giornata.nuova("Manuel", giorno), nuova = true)
        g.preparaPagina(scrive = true)
        val m = g.aperto!!
        m.cliente = "Rossi Impianti Srl"; m.oreLavoro = "4"; m.descrizione = "Collaudo"
        g.sincronizza(m)
        g.aggiungiLavoro()
        assertEquals(2, g.lavori.size)
        g.togliVuoti()
        assertEquals(1, g.lavori.size)
        assertEquals("Rossi Impianti Srl", g.lavori.single().cliente)
        // Il lavoro scelto era quello vuoto: la pagina ne scegliera' un altro.
        assertNull(g.aperto)
    }

    @Test
    fun `si controllano solo i lavori nuovi o cambiati qui`() {
        val vecchia = Giornata.nuova("Manuel", giorno)
        val g0 = GiornataStato(vecchia, nuova = true)
        val a = scritto(g0, "Rossi Impianti Srl", 4.0).copy(stato = Stato.BOZZA)
        val b = scritto(g0, "Mario Bianchi", 2.0).copy(stato = Stato.BOZZA)
        val g = GiornataStato(vecchia.copy(lavori = listOf(a, b)), nuova = false)
        g.preparaPagina(scrive = true)
        assertFalse(g.daControllare(a))
        assertFalse(g.daControllare(b))
        assertFalse(g.cambiata)
        val m = g.moduloDi(b)
        m.oreLavoro = "3"
        g.sincronizza(m)
        assertTrue(g.daControllare(b))
        assertFalse(g.daControllare(a))
        assertTrue(g.cambiata)
        // Tornato com'era: niente da salvare.
        m.oreLavoro = "2"
        g.sincronizza(m)
        assertFalse(g.cambiata)
    }

    @Test
    fun `il controllo trova il campo che manca e il primo errore nell'ordine della pagina`() {
        val g = GiornataStato(Giornata.nuova("Manuel", giorno), nuova = true)
        g.preparaPagina(scrive = true)
        val m = g.aperto!!
        m.cliente = "Rossi Impianti Srl"; m.km = "abc"
        assertFalse(m.valida(Regole(), chiediTariffa = false))
        // 21/11/2026: le ore non sono obbligatorie; il primo che manca, nell'ordine della pagina, è il lavoro svolto.
        assertEquals("descrizione", m.primoErrore)
        assertFalse("oreLavoro" in m.errori)
        m.descrizione = "Sopralluogo"
        assertFalse(m.valida(Regole(), chiediTariffa = false))
        assertEquals("km", m.primoErrore)
        // Un numero scritto male nelle ore resta un errore, e viene prima dei chilometri.
        m.oreLavoro = "sei"
        assertFalse(m.valida(Regole(), chiediTariffa = false))
        assertEquals("oreLavoro", m.primoErrore)
        assertTrue(g.erroriDi(m.base.idLocale))
    }

    // ---- 04/12/2026 (rapportino-lavori.md §9): il cliente e' del rapportino

    /** Un rapportino nuovo col primo lavoro per Rossi (scelto dalla pagina) e [altri] lavori aggiunti. */
    private fun conCliente(altri: Int = 0): GiornataStato {
        val g = GiornataStato(Giornata.nuova("Manuel", giorno), nuova = true)
        g.preparaPagina(scrive = true)
        assertTrue(g.sceltaCliente)
        g.scegliCliente("Rossi Impianti Srl", "C1", commesse = true)
        repeat(altri) { g.aggiungiLavoro() }
        return g
    }

    @Test
    fun `il cliente si sceglie una volta e i lavori aggiunti nascono per lui, sulla commessa`() {
        val g = conCliente()
        assertEquals(Giornate.ClienteDelRapportino("C1", "Rossi Impianti Srl"), g.cliente)
        assertFalse(g.sceltaCliente)
        // Il primo lavoro e' passato alla commessa: il cliente sta in cima.
        val primo = g.aperto!!
        assertTrue(primo.perChiAperto && primo.sceltaCommessa)
        // Uscendo adesso si chiede, come quando il cliente era del lavoro.
        assertTrue(g.cambiata)
        val m = g.aggiungiLavoro()
        assertEquals("Rossi Impianti Srl", m.cliente)
        assertEquals("C1", m.idCliente)
        assertTrue(m.perChiAperto && m.sceltaCommessa)
        // Senza la funzione Commesse il lavoro aggiunto non ha niente da chiedere.
        assertFalse(g.aggiungiLavoro(commesse = false).perChiAperto)
        // Un lavoro aggiunto e non toccato resta vuoto (il cliente gliel'ha dato il rapportino).
        assertTrue(g.vuoto(g.lavori.last()))
        assertEquals(1, Giornate.clientiDelRapportino(g.lavori).size)
    }

    @Test
    fun `i km scritti da Wisper in un lavoro aggiunto non lo rendono scritto`() {
        val g = conCliente()
        g.aperto!!.descrizione = "Collaudo"
        g.sincronizza(g.aperto!!)
        val m = g.aggiungiLavoro()
        m.proponiRighe(listOf(RigaLavoro(id = "r1", nome = "Ore di lavoro", unita = "Ore"), RigaLavoro(id = "r2", nome = "Rimborso chilometrico", unita = "Km")))
        m.proponiKm(36.0)
        g.sincronizza(m)
        assertEquals(36.0, g.lavori.last().km, 0.0)
        assertTrue(g.vuoto(g.lavori.last()))
        // Toccata una riga, il lavoro e' scritto.
        m.oreSullaRiga("r1", 4.0)
        g.sincronizza(m)
        assertFalse(g.vuoto(g.lavori.last()))
    }

    @Test
    fun `cambiare il cliente con piu' lavori si chiede, e vale per tutti`() {
        val g = conCliente(altri = 2)
        val lavori = g.lavori.map { g.moduloDi(it) }
        lavori.forEach { m -> m.commessa = "Quadro"; m.idCommessa = "26ST001"; m.idProgetto = "7"; m.progetto = "ED-001"; m.descrizione = "Collaudo"; g.sincronizza(m) }
        lavori[1].righe = listOf(RigaLavoro(id = "r1", nome = "Ore di lavoro", unita = "Ore", quantita = 4.0, prezzo = 40.0))
        g.sincronizza(lavori[1])
        assertTrue(g.clienteCambiabile)
        // Senza Cambia non si chiede niente.
        assertEquals(0, g.daConfermare("Bianchi Srl", "C2"))
        g.cambiaCliente()
        assertTrue(g.sceltaCliente)
        assertEquals(3, g.daConfermare("Bianchi Srl", "C2"))
        // Lo stesso cliente di prima: niente da chiedere, niente cambia.
        assertEquals(0, g.daConfermare("Rossi Impianti Srl", "C1"))
        g.scegliCliente("Bianchi Srl", "C2", commesse = true)
        assertFalse(g.sceltaCliente)
        assertEquals(Giornate.ClienteDelRapportino("C2", "Bianchi Srl"), g.cliente)
        g.lavori.forEach { l ->
            assertEquals("Bianchi Srl", l.cliente)
            assertEquals("", l.idCommessa)
            assertEquals("", l.idProgetto)
            assertEquals("Collaudo", l.descrizione)
        }
        // Le righe scritte restano.
        assertEquals(4.0, g.lavori[1].righe!!.single().quantita!!, 0.0)
        assertTrue(lavori.all { it.perChiAperto && it.sceltaCommessa })
    }

    @Test
    fun `Lascia com'era e lo stesso cliente non cambiano niente`() {
        val g = conCliente(altri = 1)
        g.moduloDi(g.lavori[1]).let { it.commessa = "Quadro"; it.idCommessa = "26ST001"; g.sincronizza(it) }
        g.cambiaCliente()
        g.lasciaCliente()
        assertFalse(g.sceltaCliente)
        g.cambiaCliente()
        g.scegliCliente("Rossi Impianti Srl", "C1", commesse = true)
        assertFalse(g.sceltaCliente)
        assertEquals("26ST001", g.lavori[1].idCommessa)
    }

    @Test
    fun `con un lavoro fatturato il cliente non si cambia`() {
        val g0 = GiornataStato(Giornata.nuova("Manuel", giorno), nuova = true)
        val a = scritto(g0, "Rossi Impianti Srl", 4.0).copy(stato = Stato.FATTURATO)
        val b = scritto(g0, "Rossi Impianti Srl", 2.0).copy(stato = Stato.BOZZA)
        val g = GiornataStato(Giornata.nuova("Manuel", giorno).copy(lavori = listOf(a, b)), nuova = false)
        assertTrue(g.unCliente)
        assertEquals("Rossi Impianti Srl", g.cliente?.cliente)
        assertFalse(g.clienteCambiabile)
        g.cambiaCliente()
        assertFalse(g.sceltaCliente)
    }

    @Test
    fun `un rapportino di prima con due clienti resta com'era`() {
        val g0 = GiornataStato(Giornata.nuova("Manuel", giorno), nuova = true)
        val a = scritto(g0, "Rossi Impianti Srl", 4.0).copy(stato = Stato.BOZZA)
        val b = scritto(g0, "Mario Bianchi", 2.0).copy(idCliente = "C9", stato = Stato.BOZZA)
        val g = GiornataStato(Giornata.nuova("Manuel", giorno).copy(lavori = listOf(a, b)), nuova = false)
        assertFalse(g.unCliente)
        assertNull(g.cliente)
        assertFalse(g.sceltaCliente)
        // Un lavoro aggiunto li' sceglie il cliente da se'.
        val m = g.aggiungiLavoro()
        assertEquals("", m.cliente)
        assertTrue(m.perChiAperto)
        assertFalse(m.sceltaCommessa)
        // Anche se restasse un cliente solo, il rapportino aperto resta com'era fino alla chiusura.
        g.togli(b.idLocale)
        assertFalse(g.unCliente)
    }

    @Test
    fun `la copia su disco ricorda se il cliente sta in cima`() {
        val g = conCliente(altri = 1)
        val di = GiornataStato.daJson(g.aJson())
        assertTrue(di.unCliente)
        assertEquals(g.cliente, di.cliente)
        val g0 = GiornataStato(Giornata.nuova("Manuel", giorno), nuova = true)
        val prima = GiornataStato(Giornata.nuova("Manuel", giorno).copy(lavori = listOf(
            scritto(g0, "Rossi Impianti Srl", 4.0), scritto(g0, "Mario Bianchi", 2.0).copy(idCliente = "C9"),
        )), nuova = false)
        assertFalse(GiornataStato.daJson(prima.aJson()).unCliente)
        // Una copia scritta prima della 1.8.2 (senza unCliente) lo capisce dai lavori com'erano.
        val vecchia = prima.aJson().apply { remove("unCliente") }
        assertFalse(GiornataStato.daJson(vecchia).unCliente)
    }

    @Test
    fun `il riassunto di un rapportino con un lavoro senza cliente non dice per 0 clienti`() {
        val g = GiornataStato(Giornata.nuova("Manuel", giorno), nuova = true)
        g.preparaPagina(scrive = true)
        assertEquals("1 lavoro", g.riassunto)
    }

    @Test
    fun `dopo il salvataggio le righe proposte senza quantita non tornano nel lavoro e il rapportino non sembra cambiato`() {
        // 05/12/2026: c'era dalla 1.8.0. Il salvataggio toglieva le righe vuote dal lavoro ma non dal modulo, che poi le
        // rimetteva: il rapportino restava "cambiato", la copia su disco restava e alla riapertura tornava aperto.
        val g = GiornataStato(Giornata.nuova("Manuel", giorno), nuova = true)
        g.preparaPagina(scrive = true)
        val m = g.aperto!!
        m.cliente = "Rossi Impianti Srl"; m.idCliente = "C2"; m.descrizione = "Collaudo"
        m.righe = listOf(
            RigaLavoro(id = "r1", nome = "Ore di consulenza", unita = "Ore", prezzo = 45.0),
            RigaLavoro(id = "r2", nome = "Rimborso chilometrico", unita = "Km", quantita = 24.0, prezzo = 0.76),
        )
        g.sincronizza(m)
        g.togliRigheVuote()
        g.salvataAdesso()
        assertEquals(listOf("r2"), g.lavori.single().righe!!.map { it.id })
        assertEquals(listOf("r2"), m.righe!!.map { it.id })
        g.sincronizza(m)
        assertEquals(listOf("r2"), g.lavori.single().righe!!.map { it.id })
        assertFalse(g.cambiata)
    }
}
