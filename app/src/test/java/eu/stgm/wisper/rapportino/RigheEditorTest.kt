package eu.stgm.wisper.rapportino

import eu.stgm.wisper.ui.GiornataStato
import eu.stgm.wisper.ui.ModuloStato
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Le righe nella pagina del rapportino sul telefono (1.8.0, invoice.md §1): le righe proposte col cliente, la proposta
 * dei km sulla riga dei km, le righe scritte a mano che Wisper non rifà più, i controlli riga per riga, le righe vuote
 * che non si salvano, ore, km e tariffa del lavoro rifatti dalle righe.
 */
class RigheEditorTest {
    private val giorno = LocalDate.of(2026, 12, 2)
    private val libera = Regole(euroKm = 0.5)
    private val fissa = Regole(tariffaFissa = 30.0, pagaViaggio = false, kmRimborsati = true, euroKm = 0.76, maggExtra = 25.0)

    private val rossi = Cliente(
        "C2", "Rossi Impianti Srl",
        righeSolite = listOf(
            RigaLavoro(idServizio = "8", codice = "CON", nome = "Ore di consulenza", unita = "Ore", prezzo = 40.0),
            RigaLavoro(idServizio = "11", codice = "KM", nome = "Rimborso chilometrico", unita = "Km", prezzo = 0.5),
        ),
    )

    /** Un lavoro nuovo, aperto nella pagina, con le righe (vuote) come le mette la pagina appena lo apre. */
    private fun nuovo(): Pair<GiornataStato, ModuloStato> {
        val g = GiornataStato(Giornata.nuova("Manuel", giorno), nuova = true)
        g.preparaPagina(scrive = true)
        val m = g.aperto!!
        g.conRighe(m, Righe.daCampi(m.rapportino(), libera, conPrezzi = true))
        return g to m
    }

    @Test
    fun `scelto il cliente arrivano le sue righe, e cambiando cliente si rifanno finche non le tocchi`() {
        val (g, m) = nuovo()
        assertTrue(m.righe!!.isEmpty())
        m.cliente = rossi.nome; m.idCliente = rossi.id
        m.proponiRighe(Righe.proposte(rossi, libera, tariffa = 42.0, attivitaBase = "71.12.10"))
        assertEquals(listOf("CON", "KM"), m.righe!!.map { it.codice })
        assertTrue(m.righeAuto)
        assertEquals(42.0, m.righe!![0].prezzo!!, 0.0)
        // Un lavoro con le sole righe proposte (senza quantità) è ancora vuoto.
        g.sincronizza(m)
        assertTrue(m.righe!!.none { it.conQuantita })

        // Cambiato il cliente: le righe si rifanno.
        m.cliente = "Elettrodinamica"; m.idCliente = "C1"
        m.proponiRighe(Righe.proposte(Cliente("C1", "Elettrodinamica", tariffaFissa = 30.0), fissa, 30.0, ""))
        assertEquals(listOf("Ore di lavoro", "Rimborso chilometrico"), m.righe!!.map { it.nome })
        assertEquals(30.0, m.righe!![0].prezzo!!, 0.0)

        // Toccata una riga (6 h), non si rifanno più.
        m.oreSullaRiga(m.rigaOre!!.id, 6.0)
        assertFalse(m.righeAuto)
        m.proponiRighe(Righe.proposte(rossi, libera, 42.0, ""))
        assertEquals("Ore di lavoro", m.righe!![0].nome)
        assertEquals(6.0, m.rapportino().oreLavoro, 0.0)
    }

    @Test
    fun `la proposta dei km va sulla riga dei km, finche non scegli tu`() {
        val (_, m) = nuovo()
        m.proponiRighe(Righe.proposte(rossi, libera, 42.0, ""))
        m.proponiKm(38.0)
        assertEquals(38.0, m.rigaKm!!.quantita!!, 0.0)
        // Una proposta nuova (un altro progetto) la riscrive.
        m.proponiKm(52.0)
        assertEquals(52.0, m.rigaKm!!.quantita!!, 0.0)
        // "Senza auto": da qui Wisper non la tocca più.
        m.scegliKm("0")
        m.proponiKm(38.0)
        assertEquals(0.0, m.rigaKm!!.quantita!!, 0.0)
        assertEquals(0.0, m.rapportino().km, 0.0)
    }

    @Test
    fun `ore, km, tariffa e indennita del lavoro vengono dalle righe`() {
        val (_, m) = nuovo()
        m.proponiRighe(Righe.proposte(rossi, libera, 42.0, ""))
        m.oreSullaRiga(m.rigaOre!!.id, 4.0)
        m.scegliKm("38")
        m.inserisci(RigaLavoro(id = Righe.idNuovo(m.righe!!), idServizio = "9", codice = "IND1", nome = "Indennità di trasferta giornaliera", quantita = 1.0, unita = "Giorni", prezzo = 46.48))
        val r = m.rapportino()
        assertEquals(4.0, r.oreLavoro, 0.0)
        assertEquals(38.0, r.km, 0.0)
        assertEquals(42.0, r.tariffa!!, 0.0)
        assertEquals(1, r.indennita!!.size)
        assertEquals(3, r.righe!!.size)
        val k = Calcolo.calcola(r, libera)
        assertEquals(168.0 + 19.0 + 46.48, k.totale, 0.0)
    }

    @Test
    fun `una riga nuova si apre nella sua schermata e va in fondo, una tolta sparisce`() {
        val (_, m) = nuovo()
        m.proponiRighe(Righe.proposte(rossi, libera, 42.0, "71.12.10"))
        m.nuovaRiga("71.12.10")
        val aperta = m.rigaAperta!!
        assertTrue(aperta.nuova)
        assertEquals("r3", aperta.riga.id)
        assertEquals(1.0, aperta.riga.quantita!!, 0.0)
        assertEquals("Nr", aperta.riga.unita)
        assertEquals("71.12.10", aperta.riga.attivita)
        m.mettiRiga(aperta.riga.copy(nome = "Materiale di consumo", prezzo = 12.5))
        assertNull(m.rigaAperta)
        assertEquals("Materiale di consumo", m.righe!!.last().nome)
        m.apriRiga("r3")
        assertFalse(m.rigaAperta!!.nuova)
        m.togliRiga("r3")
        assertEquals(listOf("r1", "r2"), m.righe!!.map { it.id })
    }

    @Test
    fun `i controlli sono riga per riga, e le righe senza quantita non contano`() {
        val (_, m) = nuovo()
        m.cliente = rossi.nome; m.idCliente = rossi.id; m.descrizione = "Collaudo quadro"
        m.proponiRighe(Righe.proposte(rossi, libera, 42.0, ""))
        // Righe proposte e lasciate vuote: il lavoro si salva (le ore mancano: lo dice l'avviso, non un errore).
        assertTrue(m.valida(libera))
        // Una riga con la quantità ma senza prezzo, per chi vede i soldi.
        m.inserisci(RigaLavoro(id = "r3", nome = "Sopralluogo", quantita = 1.0, unita = "A corpo"))
        assertFalse(m.valida(libera))
        assertEquals("Riga 3: scrivi il prezzo", m.errori["righe"])
        assertEquals("righe", m.primoErrore)
        // Chi non vede i soldi non scrive il prezzo: lo mette il server.
        assertTrue(m.valida(libera, chiediTariffa = false))
        // Quantità negativa e riga senza nome.
        m.mettiRiga(RigaLavoro(id = "r3", nome = "Sopralluogo", quantita = -1.0, unita = "A corpo", prezzo = 10.0))
        assertFalse(m.valida(libera))
        assertEquals("Riga 3: la quantità non può essere negativa", m.errori["righe"])
        m.mettiRiga(RigaLavoro(id = "r3", nome = "", quantita = 1.0, unita = "A corpo", prezzo = 10.0))
        assertFalse(m.valida(libera))
        assertEquals("Riga 3: scrivi il prodotto o servizio", m.errori["righe"])
        // Con la tariffa fissa le ore non vogliono il prezzo: è imposto (le regole le mette la pagina, qui valida).
        m.valida(fissa)
        m.mettiRiga(RigaLavoro(id = "r3", nome = "Ore di lavoro", quantita = 2.0, unita = "Ore"))
        assertTrue(m.valida(fissa))
        assertEquals(30.0, m.righe!!.first { it.id == "r3" }.prezzo!!, 0.0)
    }

    @Test
    fun `al salvataggio le righe vuote si tolgono, e un lavoro con righe vere non e vuoto`() {
        val (g, m) = nuovo()
        m.cliente = rossi.nome; m.idCliente = rossi.id; m.descrizione = "Collaudo quadro"
        m.proponiRighe(Righe.proposte(rossi, libera, 42.0, ""))
        m.oreSullaRiga(m.rigaOre!!.id, 6.0)
        g.sincronizza(m)
        assertFalse(g.vuoto(g.lavori.single()))
        g.togliRigheVuote()
        val salvato = g.lavori.single()
        assertEquals(listOf("CON"), salvato.righe!!.map { it.codice })
        assertTrue(salvato.perIlFoglio().getJSONArray("righe").length() == 1)
    }

    @Test
    fun `un lavoro di prima prende le righe dai suoi campi e non sembra cambiato`() {
        val vecchio = Rapportino("W-9", giorno, idCliente = "C2", cliente = "Rossi Impianti Srl", oreLavoro = 3.0, km = 20.0, tariffa = 42.0, descrizione = "Verifica")
        val g = GiornataStato(Giornata("G-9", "", giorno, "Manuel", listOf(vecchio)), nuova = false)
        g.preparaPagina(scrive = true)
        val m = g.aperto!!
        assertNull(m.righe)
        g.conRighe(m, Righe.daCampi(m.rapportino(), libera, conPrezzi = true))
        assertEquals(listOf(Righe.ORE, Righe.KM), m.righe!!.map { it.genere })
        assertFalse(m.cambiato)
        assertFalse(g.cambiata)
        // Le righe non si propongono su un lavoro già salvato.
        m.proponiRighe(Righe.proposte(rossi, libera, 50.0, ""))
        assertEquals(3.0, m.rigaOre!!.quantita!!, 0.0)
    }

    // -------------------------------------------------- 03/12/2026: tre righe pronte, niente Inserisci articolo né Spese

    @Test
    fun `una riga vuota pronta si apre coi campi vuoti, e lasciata vuota non entra nel lavoro`() {
        val (g, m) = nuovo()
        // Un lavoro nuovo senza cliente: tre righe vuote.
        assertEquals(3, Righe.vuoteDaMostrare(m.righe))
        m.cliente = rossi.nome; m.idCliente = rossi.id
        m.proponiRighe(Righe.proposte(rossi, libera, 42.0, "71.12.10"))
        // Le due righe solite del cliente, poi una vuota.
        assertEquals(1, Righe.vuoteDaMostrare(m.righe))
        m.apriRigaVuota("71.12.10")
        val a = m.rigaAperta!!
        assertTrue(a.nuova)
        assertEquals("r3", a.riga.id)
        assertNull(a.riga.quantita)
        assertEquals("", a.riga.nome)
        assertEquals("71.12.10", a.riga.attivita)
        // Chiusa senza scriverci niente: il lavoro resta com'era, e le righe proposte restano di Wisper.
        m.mettiRiga(a.riga)
        assertNull(m.rigaAperta)
        assertEquals(listOf("r1", "r2"), m.righe!!.map { it.id })
        assertTrue(m.righeAuto)
        // Scritto il codice di un servizio e la quantità: la riga entra, e le righe sono tre.
        val indennita = VoceListino("9", "Indennità di trasferta giornaliera", codice = "IND1", unita = "Giorni", prezzo = 46.48, aliquotaIva = 0.0)
        m.apriRigaVuota("71.12.10")
        m.mettiRiga(Righe.conCodice(m.rigaAperta!!.riga, "ind1", listOf(indennita), libera).copy(quantita = 1.0))
        assertEquals("Indennità di trasferta giornaliera", m.righe!!.last().nome)
        assertEquals(0, Righe.vuoteDaMostrare(m.righe))
        // Le righe proposte lasciate senza quantità non danno errori e non si salvano.
        m.descrizione = "Collaudo quadro"
        assertTrue(m.valida(libera))
        g.sincronizza(m)
        g.togliRigheVuote()
        assertEquals(listOf("IND1"), g.lavori.single().righe!!.map { it.codice })
    }

    @Test
    fun `le spese di un lavoro di prima restano com'erano, senza il campo e senza errori`() {
        val vecchio = Rapportino(
            "W-9", giorno, idCliente = "C2", cliente = "Rossi Impianti Srl", oreLavoro = 3.0, tariffa = 42.0, descrizione = "Verifica",
            spese = 24.5, noteSpese = "Raccordi",
        )
        val g = GiornataStato(Giornata("G-9", "", giorno, "Manuel", listOf(vecchio)), nuova = false)
        g.preparaPagina(scrive = true)
        val m = g.aperto!!
        g.conRighe(m, Righe.daCampi(m.rapportino(), libera, conPrezzi = true))
        assertTrue(m.valida(libera))
        // Cambiata una riga, le spese ripartono uguali e restano nel conto.
        m.oreSullaRiga(m.rigaOre!!.id, 4.0)
        val r = m.rapportino()
        assertEquals(24.5, r.spese, 0.0)
        assertEquals("Raccordi", r.noteSpese)
        assertEquals(24.5, r.perIlFoglio().getDouble("spese"), 0.0)
        assertEquals(168.0 + 24.5, Calcolo.calcola(r, libera).totale, 0.0)
        // Un lavoro nuovo non ha spese: si scrivono come righe.
        val (_, n) = nuovo()
        assertEquals(0.0, n.rapportino().spese, 0.0)
    }
}
