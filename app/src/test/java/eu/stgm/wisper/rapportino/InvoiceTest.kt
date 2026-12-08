package eu.stgm.wisper.rapportino

import eu.stgm.wisper.ui.Sezione
import eu.stgm.wisper.ui.MenuMappa
import eu.stgm.wisper.ui.ParteFiscalita
import eu.stgm.wisper.ui.SegmentoBanche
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
    // 06/12/2026 (menu.md): il gruppo Invoice della 1.8.0-1.8.3 è il gruppo Fatturazione della mappa (MenuMappa); il resto
    // del menu e i casi condivisi col computer sono in MenuTest.

    private fun permessi(vararg l: Pair<String, Int>) = Permessi(l.toMap())

    /** Le voci di Fatturazione per questi permessi, dalle sezioni accese come le passa MainActivity. */
    private fun fatturazione(p: Permessi, esterno: Boolean = false): List<String> =
        MenuMappa.menu(Sezione.entries.filter { it.accesa(p, emptySet()) }, esterno).firstOrNull { it.chiave == "fatturazione" }?.sotto.orEmpty().map { it.chiave }

    @Test
    fun `il titolare vede tutte le voci di Fatturazione, nell'ordine della mappa`() {
        val g = MenuMappa.menu(Sezione.entries.toList(), esterno = false).first { it.chiave == "fatturazione" }
        // 08/12/2026 (vendite.md §3, i punti di Manuel): niente più Fatture né Fiscalità; Clienti e fornitori viene da Altro.
        assertEquals(
            listOf("Vendite", "Parcelle pro-forma", "Preventivi", "Acquisti", "Spese", "Clienti e fornitori"),
            g.sotto.map { it.nome },
        )
        assertEquals("Fatturazione", g.nome)
        assertNull(MenuMappa.voce("fatture"))
        assertEquals("invoice/preventivi", MenuMappa.voce("preventivi")!!.rottaPer(Permessi.TUTTO))
        assertEquals("invoice/vendite", MenuMappa.voce("vendite")!!.rottaPer(Permessi.TUTTO))
        assertEquals("invoice/proforma", MenuMappa.voce("proforma")!!.rottaPer(Permessi.TUTTO))
        assertEquals("Fatturazione", Sezione.FATTURAZIONE.nome)
        assertEquals("Dashboard", Sezione.DASHBOARD.nome)
        assertEquals("Prodotti e servizi", Sezione.SERVIZI.nome)
        // Clienti in Fatturazione, Prodotti e servizi in Lavoro; le Impostazioni fatture non sono più una voce del menu.
        assertEquals("fatturazione", MenuMappa.gruppoDi("clienti"))
        assertEquals("gestione", MenuMappa.gruppoDi("servizi"))
        assertNull(MenuMappa.voce("impostazioni-fatture"))
        // Il numerino della fatturazione sta su Parcelle pro-forma, dove si prepara la parcella.
        assertTrue(MenuMappa.voce("proforma")!!.conNumerino)
        assertFalse(MenuMappa.voce("vendite")!!.conNumerino)
    }

    @Test
    fun `Fatturazione e' una tendina - si accende quando la pagina e' sua e il gruppo e' chiuso`() {
        // 06/12/2026 (invoice.md §10, menu.md). Fuori da Fatturazione: mai.
        val g = MenuMappa.voce("fatturazione")!!
        assertFalse(MenuMappa.gruppoAcceso(g, MenuMappa.attiva(Sezione.COMMESSE, emptyList(), ParteFiscalita.SPESE, SegmentoBanche.SCADENZIARIO), aperto = false))
        assertFalse(MenuMappa.gruppoAcceso(g, "dashboard", aperto = false))
        // Su una parcella pro-forma aperta col gruppo aperto si accende Parcelle pro-forma; chiuso, Fatturazione.
        val proforma = MenuMappa.attiva(Sezione.FATTURAZIONE, listOf("invoice/proforma", "fattura/12"), ParteFiscalita.SPESE, SegmentoBanche.SCADENZIARIO)
        assertEquals("proforma", proforma)
        assertFalse(MenuMappa.gruppoAcceso(g, proforma, aperto = true))
        assertTrue(MenuMappa.gruppoAcceso(g, proforma, aperto = false))
        // I Preventivi, le Spese e i Clienti sono pagine di Fatturazione anche se sono sezioni a sé.
        assertTrue(MenuMappa.gruppoAcceso(g, MenuMappa.attiva(Sezione.PREVENTIVI, emptyList(), ParteFiscalita.SPESE, SegmentoBanche.SCADENZIARIO), aperto = false))
        assertTrue(MenuMappa.gruppoAcceso(g, MenuMappa.attiva(Sezione.SPESE, listOf("spesa/4"), ParteFiscalita.SPESE, SegmentoBanche.SCADENZIARIO), aperto = false))
        assertTrue(MenuMappa.gruppoAcceso(g, MenuMappa.attiva(Sezione.CLIENTI, emptyList(), ParteFiscalita.SPESE, SegmentoBanche.SCADENZIARIO), aperto = false))
        // Le Impostazioni fatture sono in Studio e utenti: Fatturazione non si accende.
        assertFalse(MenuMappa.gruppoAcceso(g, MenuMappa.attiva(Sezione.FATTURAZIONE, listOf("invoice/impostazioni"), ParteFiscalita.SPESE, SegmentoBanche.SCADENZIARIO), aperto = false))
    }

    @Test
    fun `senza fatturazione o senza soldi restano le voci che si vedono, l'esterno senza fatture`() {
        // Un collaboratore coi preventivi e i clienti ma senza fatture: Fatturazione c'è, coi Preventivi e i Clienti.
        val p = permessi(Moduli.PREVENTIVI to 2, Moduli.CLIENTI to 1)
        assertEquals(listOf("preventivi", "clienti"), fatturazione(p))
        // Senza i soldi i Preventivi di Fatturazione (riepilogo coi totali) diventano la pagina dei preventivi di sempre.
        assertNull(MenuMappa.voce("preventivi")!!.rottaPer(p))
        // Vendite, Pro-forma e Acquisti vogliono il permesso delle fatture e i soldi (come sul computer).
        val senzaSoldi = permessi(Moduli.FATTURAZIONE to 2, Moduli.CLIENTI to 1, Moduli.SPESE to 2)
        assertEquals(listOf("spese", "clienti"), fatturazione(senzaSoldi))
        assertEquals(listOf("vendite", "proforma", "acquisti"), fatturazione(permessi(Moduli.FATTURAZIONE to 2, Moduli.COSTI to 1)))
        // La funzione spenta toglie le voci (le sezioni accese le dice Sezione.accesa).
        assertFalse(Sezione.FATTURAZIONE.accesa(Permessi.TUTTO, setOf(Moduli.FATTURAZIONE)))
        // L'esterno: nel suo menu solo le Spese (fatture e Work in Progress mai).
        assertEquals(listOf("spese"), fatturazione(permessi(Moduli.SPESE to 2, Moduli.RAPPORTINI to 2), esterno = true))
    }

    @Test
    fun `la voce di Fatturazione della pagina aperta`() {
        fun a(s: Sezione, vararg pila: String) = MenuMappa.attiva(s, pila.toList(), ParteFiscalita.SPESE, SegmentoBanche.SCADENZIARIO)
        assertEquals("vendite", a(Sezione.FATTURAZIONE, "invoice/vendite"))
        assertEquals("vendite", a(Sezione.FATTURAZIONE, "invoice/vendite", "anteprima/fattura/12"))
        assertEquals("studio", a(Sezione.FATTURAZIONE, "invoice/impostazioni"))
        assertEquals("preventivi", a(Sezione.PREVENTIVI, "invoice/preventivi"))
        assertEquals("preventivi", a(Sezione.PREVENTIVI, "invoice/preventivi", "anteprima/preventivo/P-1"))
        assertEquals("preventivi", a(Sezione.PREVENTIVI))
        assertEquals("clienti", a(Sezione.CLIENTI, "cliente/C1"))
        // 08/12/2026: la sezione delle fatture senza una pagina (non c'è più la pagina Fatture) è Vendite.
        assertEquals("vendite", a(Sezione.FATTURAZIONE))
        assertEquals("vendite", a(Sezione.FATTURAZIONE, "fattura/12"))
        assertEquals("proforma", a(Sezione.FATTURAZIONE, "invoice/proforma", "proforma-nuova"))
        assertEquals("acquisti", a(Sezione.FATTURAZIONE, "invoice/acquisti"))
        assertEquals("gestione", MenuMappa.gruppoDi(a(Sezione.TICKET)))
        assertEquals("fatturazione", MenuMappa.gruppoDi(a(Sezione.SPESE)))
        assertEquals("fiscalita", MenuMappa.gruppoDi(a(Sezione.BANCHE)))
    }

    @Test
    fun `l'ordine del menu laterale, quello della mappa di Manuel`() {
        // 08/12/2026 (vendite.md §3): prende il posto dell'ordine del 06/12 (con Ticket da solo e Altro).
        assertEquals(
            listOf("Dashboard", "Fatturazione", "Lavoro", "Fiscalità", "Calendario", "Documenti", "Previdenza", "Impostazioni"),
            MenuMappa.menu(Sezione.entries.toList(), esterno = false).map { it.nome },
        )
        // Fatturazione c'è anche senza il permesso delle fatture, se si vede una sua voce (qui i Preventivi).
        assertEquals(
            listOf("Dashboard", "Fatturazione › Preventivi · Spese", "Lavoro › Commesse · Rapportini", "Fiscalità › Banche", "Impostazioni › Conti bancari"),
            MenuMappa.righe(MenuMappa.menu(listOf(Sezione.DASHBOARD, Sezione.COMMESSE, Sezione.PREVENTIVI, Sezione.RAPPORTINI, Sezione.BANCHE, Sezione.SPESE), esterno = false)),
        )
        // L'esterno: le sue voci nei loro gruppi, Collaboratori è la sua scheda.
        assertEquals(
            listOf("Fatturazione › Clienti e fornitori", "Lavoro › Rapportini", "Impostazioni › La tua scheda"),
            MenuMappa.righe(MenuMappa.menu(listOf(Sezione.COLLABORATORI, Sezione.RAPPORTINI, Sezione.CLIENTI), esterno = true)),
        )
    }

    // -------------------------------------------------- Vendite: le fatture in attesa dell'XML (vendite.md §4.5)

    @Test
    fun `una fattura fatturata in Wisper aspetta l'XML col riferimento come numero`() {
        val o = vendite()
        o.getJSONArray("righe").put(
            JSONObject().put("id", 52).put("tipo", "TD06").put("tipoNome", "Parcella").put("numero", "W-8").put("data", "2026-12-07")
                .put("idSoggetto", "C3").put("soggetto", "Comune di Prova").put("etichetta", "PA").put("imponibile", 500).put("iva", 110).put("totale", 610)
                .put("fatto", 0).put("daFare", 610).put("stato", "da_incassare").put("statoTesto", "Da incassare").put("scadenza", "2027-01-06")
                .put("annullata", false).put("email", JSONObject.NULL).put("sdi", JSONObject.NULL).put("inAttesaXml", true),
        )
        val p = PaginaInvoice.daJson(o, ParteInvoice.VENDITE)
        val r = p.righe.last()
        assertTrue(r.inAttesaXml)
        assertEquals("W-8", r.numero)
        assertEquals("numero da FlexTax", RegoleInvoice.numeroDaFlexTax(r))
        assertEquals("Parcella W-8", RegoleInvoice.titolo(r))
        // Quelle emesse hanno il loro numero: niente scritta.
        assertFalse(p.righe[0].inAttesaXml)
        assertNull(RegoleInvoice.numeroDaFlexTax(p.righe[0]))
        // Nelle Parcelle pro-forma il pulsante giallo è Nuova parcella pro-forma (era Da fatturare).
        assertEquals("Nuova parcella pro-forma", ParteInvoice.PROFORMA.azione)
    }
}
