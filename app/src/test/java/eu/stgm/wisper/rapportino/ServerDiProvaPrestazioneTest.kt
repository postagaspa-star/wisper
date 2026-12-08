package eu.stgm.wisper.rapportino

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/**
 * La prestazione del lavoro dal telefono contro il server di prova vero (08/12/2026, rapportino-lavori.md §10): una scelta
 * dall'elenco della commessa, una nuova nata in due lavori dello stesso rapportino (con la risposta persa: il rapportino
 * riparte uguale) che il server crea una volta sola, e "Senza prestazione" che la toglie. Si lanciano con
 * `node server/prove/telefono.js` (ServerDiProva.kt); ogni giro usa idLocale e nomi suoi.
 */
class ServerDiProvaPrestazioneTest {
    private val indirizzo = ServerDiProva.indirizzo

    @Before
    fun soloColServer() = assumeTrue("Server di prova spento: prove saltate", indirizzo.isNotBlank())

    private fun ponte(token: String) = PonteServer({ indirizzo }, { token }, { mapOf("disp" to "prova-prestazione", "dispNome" to "prove unitarie", "app" to "telefono prove") })
    private fun entra(email: String): PonteServer = runBlocking { ponte(ponte("").accedi(email, "prova").token) }
    private val unico = System.nanoTime().toString().takeLast(7)

    @Test
    fun `scelta, nuova una volta sola, e senza prestazione`() = runBlocking<Unit> {
        val p = entra("manuel@esempio.it")
        val ana = p.anagrafiche()
        // Una commessa aperta con le sue prestazioni, di un cliente che non vuole il progetto.
        val m = ana.commesse.firstOrNull { c ->
            c.aperta && !c.modello && ana.prestazioniDi(c.id).isNotEmpty() &&
                ana.cliente(c.idCliente)?.let { !RegoleProgetti.progettoObbligatorio(it.nome) } == true
        }
        assumeTrue("Serve una commessa con prestazioni", m != null)
        m!!
        val scelta = RegoleProgetti.prestazioniDellaCommessa(ana.prestazioni, m.id).first { !it.fatta }
        val nuova = PrestazioneNuova("PR-$unico", "Collaudo $unico", "Prove e verbale")
        fun lavoro(n: Int) = Rapportino.nuovo("Manuel Gasparotto", ServerDiProva.oggi).copy(
            idLocale = "PL-$unico-$n", idCliente = m.idCliente, cliente = ana.cliente(m.idCliente)!!.nome,
            idCommessa = m.id, commessa = m.descrizione, descrizione = "Lavoro $n $unico", oreLavoro = 1.0, tariffa = 40.0,
        )
        val g = Giornata("GP-$unico", data = ServerDiProva.oggi, tecnico = "Manuel Gasparotto", lavori = listOf(
            lavoro(1).copy(idPrestazione = scelta.id, prestazione = scelta.nome),
            lavoro(2).copy(prestazioneNuova = nuova),
            lavoro(3).copy(prestazioneNuova = nuova),
        ))

        // Parte due volte (la risposta si e' persa): un rapportino, una prestazione nuova.
        p.salvaGiornata(g)
        val tornata = p.salvaGiornata(g)
        assertEquals(scelta.id, tornata.lavori[0].idPrestazione)
        assertEquals(scelta.nome, tornata.lavori[0].nomePrestazione)
        val idNuova = tornata.lavori[1].idPrestazione
        assertTrue(idNuova.isNotBlank())
        assertEquals(idNuova, tornata.lavori[2].idPrestazione)
        assertEquals("Collaudo $unico", tornata.lavori[2].nomePrestazione)
        val dopo = p.anagrafiche()
        val create = dopo.prestazioniDi(m.id).filter { it.nome == "Collaudo $unico" }
        assertEquals(1, create.size)
        assertEquals(idNuova, create.single().id)
        // Ricevuto il lavoro, la prestazione non e' piu' "in attesa" sul telefono.
        assertTrue(RegoleProgetti.prestazioniInAttesa(dopo, tornata.lavori).isEmpty())

        // Letta come la legge il telefono (azione rapportini): id e nome.
        val letti = p.rapportini(ServerDiProva.oggi, ServerDiProva.oggi).filter { it.idGiornata == tornata.id }.sortedBy { it.posizione }
        assertEquals(listOf(scelta.id, idNuova, idNuova), letti.map { it.idPrestazione })
        assertEquals(listOf(scelta.nome, "Collaudo $unico", "Collaudo $unico"), letti.map { it.nomePrestazione })

        // "Senza prestazione": la chiave parte null e il server la toglie.
        val senza = p.salvaGiornata(tornata.copy(lavori = tornata.lavori.mapIndexed { i, l -> if (i == 0) l.copy(idPrestazione = "", prestazione = "") else l }))
        assertEquals(listOf("", idNuova, idNuova), senza.lavori.map { it.idPrestazione })
    }
}
