package eu.stgm.wisper.rapportino

import eu.stgm.wisper.ui.Sezione
import eu.stgm.wisper.ui.VoceInvoice
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Invoice sul telefono (1.8.0, docs/gestionale/invoice.md §2, §3, §4, §6): le pagine come le manda il server, le
 * parole dello stato della PEC, la legenda dei codici SdI, le voci del gruppo nel menu per ogni ruolo.
 */
class InvoiceTest {
    private val oggi = LocalDate.of(2026, 12, 2)

    // -------------------------------------------------- le pagine (§3)

    /** Una pagina come la manda invoice.js (invoiceVendite), con una fattura PA ancora in attesa dell'esito. */
    private fun vendite(): JSONObject = JSONObject().put("ok", true).put("parte", "vendite").put("anno", "2026").put("anni", JSONArray().put("2026").put("2025"))
        .put("oggi", "2026-12-02")
        .put("riepilogo", JSONObject().put("n", 2).put("totale", 2440.0).put("imponibile", 2000.0).put("iva", 440.0).put("fatto", 1220.0).put("daFare", 1220.0)
            .put("scadute", 1220.0).put("nScadute", 1).put("base", 2440.0).put("percentuale", 50.0).put("percentualeDaFare", 50.0).put("percentualeScadute", 50.0))
        .put("stati", JSONArray().put(JSONArray().put("tutte").put("Tutte")).put(JSONArray().put("da_incassare").put("Da incassare"))
            .put(JSONArray().put("incassate").put("Incassate")).put(JSONArray().put("scadute").put("Scadute")))
        .put("righe", JSONArray()
            .put(JSONObject().put("id", 45).put("tipo", "TD01").put("tipoNome", "Fattura").put("numero", "45/2026").put("data", "2026-11-10")
                .put("idSoggetto", "C9").put("soggetto", "Comune di Esempio").put("etichetta", "PA").put("ateco", "71.12.10").put("oggetto", "Progetto illuminazione")
                .put("imponibile", 1000).put("iva", 220).put("totale", 1220).put("fatto", 0).put("daFare", 1220).put("stato", "scaduta").put("statoTesto", "Scaduta")
                .put("scadenza", "2026-11-30").put("annullata", false).put("email", JSONObject().put("il", "2026-11-10T17:40:00"))
                .put("sdi", JSONObject().put("codice", "RC").put("esito", "").put("colore", "giallo").put("eventi", JSONArray()
                    .put(JSONObject().put("codice", "").put("esito", "").put("colore", "").put("quando", "2026-11-10T17:20:00").put("testo", "Emessa nel programma (XML importato in Wisper)"))
                    .put(JSONObject().put("codice", "RC").put("esito", "").put("colore", "giallo").put("quando", "2026-11-11T09:05:00").put("testo", "Consegnata all'ufficio: si aspetta l'esito")))))
            .put(JSONObject().put("id", 44).put("tipo", "TD01").put("tipoNome", "Fattura").put("numero", "44/2026").put("data", "2026-10-02")
                .put("idSoggetto", "C2").put("soggetto", "Rossi Impianti Srl").put("etichetta", "AZ").put("imponibile", 1000).put("iva", 220).put("totale", 1220)
                .put("fatto", 1220).put("daFare", 0).put("stato", "incassata").put("statoTesto", "Incassata").put("scadenza", "2026-11-01").put("annullata", false)
                .put("email", JSONObject.NULL).put("sdi", JSONObject.NULL)))

    @Test
    fun `la pagina delle vendite come la manda il server`() {
        val p = PaginaInvoice.daJson(vendite(), ParteInvoice.VENDITE)
        assertEquals("2026", p.anno)
        assertEquals(listOf("2026", "2025"), p.anni)
        assertEquals(listOf("tutte", "da_incassare", "incassate", "scadute"), p.stati.map { it.first })
        assertEquals("Da incassare", p.stati[1].second)
        assertEquals(2440.0, p.riepilogo.totale, 0.0)
        assertEquals(1, p.riepilogo.nScadute)
        assertEquals(50.0, p.riepilogo.percentuale, 0.0)
        val r = p.righe[0]
        assertEquals("45", r.id)
        assertEquals("PA", r.etichetta)
        assertEquals("2026-11-10T17:40:00", r.email)
        assertEquals("RC", r.sdi!!.sigla)
        assertEquals("giallo", r.sdi!!.colore)
        assertEquals(2, r.sdi!!.eventi.size)
        assertEquals("", r.sdi!!.eventi[0].sigla)
        assertEquals("Fattura 45/2026", RegoleInvoice.titolo(r))
        assertTrue(r.scaduta(oggi))
        // Senza notifiche e senza email.
        assertNull(p.righe[1].sdi)
        assertEquals("", p.righe[1].email)
        assertFalse(p.righe[1].scaduta(oggi))
    }

    @Test
    fun `le parti, i colori degli stati e la scadenza`() {
        assertEquals(ParteInvoice.PROFORMA, ParteInvoice.da("proforma"))
        assertNull(ParteInvoice.da("bozze"))
        assertTrue(ParteInvoice.VENDITE.conSdi && ParteInvoice.ACQUISTI.conSdi)
        assertFalse(ParteInvoice.PREVENTIVI.conSdi || ParteInvoice.PROFORMA.conSdi)
        assertEquals("Da pagare", ParteInvoice.ACQUISTI.daFare)
        assertEquals("verde", RegoleInvoice.colore("incassata"))
        assertEquals("verde", RegoleInvoice.colore("accettato"))
        assertEquals("giallo", RegoleInvoice.colore("da_pagare"))
        assertEquals("giallo", RegoleInvoice.colore("da_mandare"))
        assertEquals("blu", RegoleInvoice.colore("mandata"))
        assertEquals("blu", RegoleInvoice.colore("in_attesa"))
        assertEquals("rosso", RegoleInvoice.colore("scaduta"))
        assertEquals("rosso", RegoleInvoice.colore("rifiutato"))
        assertEquals("grigio", RegoleInvoice.colore("stornata"))
        assertEquals("grigio", RegoleInvoice.colore("bozza"))

        val p = PaginaInvoice.daJson(vendite(), ParteInvoice.VENDITE)
        assertEquals("Scadenza 30/11/2026", RegoleInvoice.scadenza(p.righe[0], ParteInvoice.VENDITE))
        assertEquals("Scadenza 01/11/2026", RegoleInvoice.scadenza(p.righe[1], ParteInvoice.VENDITE))
        assertNull(RegoleInvoice.scadenza(p.righe[1].copy(annullata = true), ParteInvoice.VENDITE))
        assertNull(RegoleInvoice.scadenza(p.righe[1].copy(scadenza = ""), ParteInvoice.VENDITE))
        // Un preventivo ha la sua validità.
        val prev = p.righe[1].copy(stato = "in_attesa", scadenza = "2026-12-20", daFare = 1220.0)
        assertEquals("Valido fino al 20/12/2026", RegoleInvoice.scadenza(prev, ParteInvoice.PREVENTIVI))
        assertEquals("02/12/2026", RegoleInvoice.data("2026-12-02"))
        assertEquals("50% del totale", RegoleInvoice.percento(50.0))
        assertEquals("38,5% del totale", RegoleInvoice.percento(38.46))
    }

    // -------------------------------------------------- le notifiche SdI (§4)

    @Test
    fun `la legenda dei codici SdI coi tre gruppi`() {
        val gruppi = RegoleInvoice.LEGENDA
        assertEquals(listOf("Privati (B2B e B2C)", "Pubblica amministrazione", "Acquisti"), gruppi.map { it.first })
        val pa = gruppi[1].second
        assertEquals("giallo", pa.first { it.sigla == "RC" }.colore)
        assertEquals("verde", gruppi[0].second.first { it.sigla == "RC" }.colore)
        assertEquals("rosso", pa.first { it.sigla == "NE EC02" }.colore)
        assertEquals("giallo", pa.first { it.sigla == "DT" }.colore)
        assertEquals(listOf("RIC"), gruppi[2].second.map { it.sigla })
        assertTrue(gruppi.flatMap { it.second }.all { it.frase.isNotBlank() && !it.frase.contains("!") })
        val e = EventoSdi.daJson(JSONObject().put("codice", "NE").put("esito", "EC01").put("colore", "verde").put("quando", "2026-12-02T10:42:00").put("testo", "Accettata"))
        assertEquals("NE EC01", e.sigla)
        assertEquals("oggi 10:42", RegoleInvoice.quando(e.quando, oggi))
        assertEquals("ieri 9:05", RegoleInvoice.quando("2026-12-01T09:05:00", oggi))
        assertEquals("28/11 18:00", RegoleInvoice.quando("2026-11-28T18:00:00", oggi))
        assertEquals("15/12/2025 8:00", RegoleInvoice.quando("2025-12-15T08:00:00", oggi))
        assertEquals("", RegoleInvoice.quando("", oggi))
        // Gli esiti di prima della 1.8.0 hanno solo il giorno: niente "0:00".
        assertEquals("19/10", RegoleInvoice.quando("2026-10-19", oggi))
        assertEquals("oggi", RegoleInvoice.quando("2026-12-02", oggi))
    }

    // -------------------------------------------------- le impostazioni (§6)

    @Test
    fun `lo stato della PEC in una frase, senza la password`() {
        val letta = StatoPec.daJson(JSONObject().put("acceso", true).put("indirizzo", "studio.esempio@pec.example").put("server", "imaps.pec.aruba.it")
            .put("porta", 993).put("fornitore", "Aruba").put("passwordSalvata", true).put("ultimoGiro", "2026-12-02T10:42:00").put("esito", "ok")
            .put("nuove", 2).put("serverNoti", JSONArray().put(JSONObject().put("nome", "Aruba").put("server", "imaps.pec.aruba.it").put("porta", 993))))
        assertTrue(letta.passwordSalvata)
        assertEquals(993, letta.porta)
        assertEquals(listOf("Aruba"), letta.serverNoti.map { it.nome })
        assertEquals("Ultimo controllo oggi 10:42 · 2 fatture nuove", RegoleInvoice.statoPec(letta, oggi))
        assertEquals("Ultimo controllo oggi 10:42 · 1 fattura nuova", RegoleInvoice.statoPec(letta.copy(nuove = 1), oggi))
        assertEquals("Ultimo controllo oggi 10:42 · niente di nuovo", RegoleInvoice.statoPec(letta.copy(nuove = 0), oggi))
        assertEquals("Accesa · il primo controllo fra poco", RegoleInvoice.statoPec(letta.copy(ultimoGiro = ""), oggi))
        assertEquals("Spenta", RegoleInvoice.statoPec(letta.copy(acceso = false), oggi))
        assertEquals(
            "La PEC non accetta la password · riprova da sola oggi 11:00",
            RegoleInvoice.statoPec(letta.copy(esito = "errore", errore = "La PEC non accetta la password", fermoFinoA = "2026-12-02T11:00:00"), oggi),
        )
        assertEquals("Non ancora collegata", RegoleInvoice.statoPec(StatoPec(), oggi))
        assertEquals("Aruba", RegoleInvoice.fornitore(StatoPec()))
        assertEquals("Legalmail", RegoleInvoice.fornitore(letta.copy(fornitore = "Legalmail")))
        // Nemmeno nel modello c'è un posto per la password.
        assertFalse(StatoPec::class.java.declaredFields.any { it.name.contains("password", ignoreCase = true) && it.name != "passwordSalvata" })
    }

    @Test
    fun `i codici ATECO come li vuole il server`() {
        assertTrue(RegoleInvoice.atecoValido("71.12.10"))
        assertTrue(RegoleInvoice.atecoValido("71.12"))
        assertTrue(RegoleInvoice.atecoValido("71"))
        assertTrue(RegoleInvoice.atecoValido(" 74.90.9 "))
        assertFalse(RegoleInvoice.atecoValido("7112.10"))
        assertFalse(RegoleInvoice.atecoValido("71.123"))
        assertFalse(RegoleInvoice.atecoValido(""))
        val l = RegoleInvoice.attivitaDaSalvare(listOf(AttivitaAteco(" 71.12.10 ", " Studi d'ingegneria "), AttivitaAteco("", "Senza codice")))
        assertEquals(listOf(AttivitaAteco("71.12.10", "Studi d'ingegneria")), l)
    }

    // -------------------------------------------------- il gruppo nel menu (§2)

    private fun permessi(vararg l: Pair<String, Int>) = Permessi(l.toMap())

    @Test
    fun `il titolare vede tutte le voci di Invoice, nell'ordine dell'accordo`() {
        val tutte = Sezione.entries.toSet()
        val v = VoceInvoice.visibili(tutte, Permessi.TUTTO, esterno = false)
        // 03/12/2026 (Andrea): Fatture è la prima voce (dal 06/12 Invoice apre solo il gruppo).
        assertEquals(
            listOf("Fatture", "Vendite", "Acquisti", "Preventivi", "Parcelle pro-forma", "Clienti e fornitori", "Prodotti e servizi", "Impostazioni"),
            v.map { it.nome },
        )
        // Fatture apre la prima pagina di Invoice (nessuna rotta: la pila vuota della sezione).
        assertNull(VoceInvoice.FATTURE.rottaPer(Permessi.TUTTO))
        assertEquals(Sezione.FATTURAZIONE, VoceInvoice.FATTURE.sezione)
        assertEquals("invoice/preventivi", VoceInvoice.PREVENTIVI.rottaPer(Permessi.TUTTO))
        assertEquals("Invoice", Sezione.FATTURAZIONE.nome)
        assertEquals("Prodotti e servizi", Sezione.SERVIZI.nome)
        // Preventivi, Clienti e Servizi escono dal menu principale.
        assertEquals(setOf(Sezione.PREVENTIVI, Sezione.CLIENTI, Sezione.SERVIZI), VoceInvoice.NEL_GRUPPO)
    }

    @Test
    fun `Invoice e' una tendina - si accende quando la pagina e' sua e la voce che la accende non si vede`() {
        // 06/12/2026 (invoice.md §10). Fuori da Invoice: mai.
        assertFalse(VoceInvoice.invoiceAccesa(Sezione.COMMESSE, null, aperto = true))
        assertFalse(VoceInvoice.invoiceAccesa(Sezione.DASHBOARD, null, aperto = false))
        // Sulla pagina delle fatture col gruppo aperto si accende Fatture; chiuso, Invoice.
        assertFalse(VoceInvoice.invoiceAccesa(Sezione.FATTURAZIONE, VoceInvoice.FATTURE, aperto = true))
        assertTrue(VoceInvoice.invoiceAccesa(Sezione.FATTURAZIONE, VoceInvoice.FATTURE, aperto = false))
        // Clienti, Preventivi e Servizi sono pagine di Invoice anche se sono sezioni a sé.
        assertFalse(VoceInvoice.invoiceAccesa(Sezione.CLIENTI, VoceInvoice.CLIENTI, aperto = true))
        assertTrue(VoceInvoice.invoiceAccesa(Sezione.CLIENTI, VoceInvoice.CLIENTI, aperto = false))
        // Senza una voce sua nel gruppo (Fatture vuole i soldi) resta accesa Invoice anche col gruppo aperto.
        assertTrue(VoceInvoice.invoiceAccesa(Sezione.FATTURAZIONE, null, aperto = true))
    }

    @Test
    fun `senza fatturazione o senza soldi restano le voci che si vedono, l'esterno non vede Invoice`() {
        // Un collaboratore coi preventivi e i clienti ma senza fatture: Invoice c'è, con Preventivi e Clienti e fornitori.
        val p = permessi(Moduli.PREVENTIVI to 2, Moduli.CLIENTI to 1)
        val voci = setOf(Sezione.PREVENTIVI, Sezione.CLIENTI, Sezione.RAPPORTINI)
        assertEquals(listOf(VoceInvoice.PREVENTIVI, VoceInvoice.CLIENTI), VoceInvoice.visibili(voci, p, esterno = false))
        // Senza i soldi i Preventivi di Invoice (riepilogo coi totali) diventano la pagina dei preventivi di sempre.
        assertNull(VoceInvoice.PREVENTIVI.rottaPer(p))
        // Con fatturazione ma senza la voce accesa (funzione spenta) niente Fatture né Vendite.
        assertTrue(VoceInvoice.visibili(voci - Sezione.PREVENTIVI, Permessi.TUTTO, esterno = false).none { it == VoceInvoice.FATTURE || it == VoceInvoice.VENDITE || it == VoceInvoice.PREVENTIVI })
        // Fatture vuole il permesso di Vendite: le fatture e i soldi. Senza i soldi niente Fatture (come sul computer, dove
        // senza i soldi le fatture non sono nel menu; dal 06/12 il tocco su Invoice non apre più la pagina).
        val senzaSoldi = permessi(Moduli.FATTURAZIONE to 2, Moduli.CLIENTI to 1)
        val conFatture = setOf(Sezione.FATTURAZIONE, Sezione.CLIENTI)
        assertEquals(listOf(VoceInvoice.CLIENTI), VoceInvoice.visibili(conFatture, senzaSoldi, esterno = false))
        assertEquals(VoceInvoice.FATTURE, VoceInvoice.visibili(conFatture, Permessi.TUTTO, esterno = false).first())
        // L'esterno non vede Invoice.
        assertTrue(VoceInvoice.visibili(Sezione.entries.toSet(), Permessi.TUTTO, esterno = true).isEmpty())
    }

    @Test
    fun `la voce del gruppo della pagina aperta`() {
        assertEquals(VoceInvoice.VENDITE, VoceInvoice.attiva(Sezione.FATTURAZIONE, "invoice/vendite"))
        assertEquals(VoceInvoice.IMPOSTAZIONI, VoceInvoice.attiva(Sezione.FATTURAZIONE, "invoice/impostazioni"))
        assertEquals(VoceInvoice.PREVENTIVI, VoceInvoice.attiva(Sezione.PREVENTIVI, "invoice/preventivi"))
        assertEquals(VoceInvoice.PREVENTIVI, VoceInvoice.attiva(Sezione.PREVENTIVI, null))
        assertEquals(VoceInvoice.CLIENTI, VoceInvoice.attiva(Sezione.CLIENTI, "cliente/C1"))
        // 03/12/2026: la pagina delle fatture (aperta toccando Invoice o Fatture), e una fattura aperta da lì, è Fatture.
        assertEquals(VoceInvoice.FATTURE, VoceInvoice.attiva(Sezione.FATTURAZIONE, null))
        assertEquals(VoceInvoice.FATTURE, VoceInvoice.attiva(Sezione.FATTURAZIONE, "fattura/12"))
        assertEquals(VoceInvoice.ACQUISTI, VoceInvoice.attiva(Sezione.FATTURAZIONE, "invoice/acquisti"))
        assertNull(VoceInvoice.attiva(Sezione.BANCHE, null))
        assertTrue(VoceInvoice.dentro(Sezione.SERVIZI))
        assertFalse(VoceInvoice.dentro(Sezione.BANCHE))
    }

    @Test
    fun `l'ordine del menu laterale, con Invoice terza e Fiscalita quarta`() {
        // 03/12/2026 (Andrea: "Invoice deve essere al terzo posto, mentre fiscalità al quarto, e le banche sopra le spese";
        // Casa non conta).
        val tutte = Sezione.entries.toList()
        assertEquals(
            listOf(
                "Casa", "Commesse", "Progetti", "Invoice", "Fiscalità", "Calendario", "Rapportini", "Banche", "Spese", "Persone",
                "Documenti", "Modelli", "Ticket", "Mezzi", "WhatsApp", "Portale clienti", "Collaboratori", "Integrazioni", "Impostazioni",
            ),
            VoceInvoice.vociPrincipali(tutte, conGruppo = true).map { it.nome },
        )
        // Invoice c'è anche senza il permesso delle fatture, se si vede una voce del gruppo (qui i Preventivi).
        assertEquals(
            listOf(Sezione.COMMESSE, Sezione.FATTURAZIONE, Sezione.RAPPORTINI, Sezione.BANCHE, Sezione.SPESE),
            VoceInvoice.vociPrincipali(listOf(Sezione.COMMESSE, Sezione.PREVENTIVI, Sezione.RAPPORTINI, Sezione.BANCHE, Sezione.SPESE), conGruppo = true),
        )
        // Senza gruppo (l'esterno) le voci restano quelle che vede, nello stesso ordine.
        assertEquals(
            listOf(Sezione.CLIENTI, Sezione.RAPPORTINI, Sezione.COLLABORATORI),
            VoceInvoice.vociPrincipali(listOf(Sezione.COLLABORATORI, Sezione.RAPPORTINI, Sezione.CLIENTI), conGruppo = false),
        )
    }
}
