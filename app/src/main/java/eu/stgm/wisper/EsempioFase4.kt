package eu.stgm.wisper

import eu.stgm.wisper.rapportino.ContiFattura
import eu.stgm.wisper.rapportino.Fiscalita
import eu.stgm.wisper.rapportino.ParametriFattura
import eu.stgm.wisper.rapportino.PonteServer
import eu.stgm.wisper.rapportino.RegoleFattura
import eu.stgm.wisper.rapportino.RigaPerConti
import eu.stgm.wisper.rapportino.TrasportoFase4
import eu.stgm.wisper.rapportino.dataIt
import eu.stgm.wisper.rapportino.giornoParole
import eu.stgm.wisper.rapportino.numero
import eu.stgm.wisper.rapportino.oggetti
import eu.stgm.wisper.rapportino.testo
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/**
 * Fatture, banche e scadenze della visita guidata: un server finto in memoria che
 * risponde come quello vero (architettura.md §15), coi nomi di esempio di sempre.
 * I conti delle fatture li fa [RegoleFattura], come l'anteprima del telefono.
 * Si può preparare una bozza, passarla al programma e segnare un incasso; il resto
 * dice che è un esempio. Niente esce dal telefono.
 */
class EsempioFase4(
    private val oggi: LocalDate = LocalDate.now(),
    /** I preventivi della visita come li elenca Invoice (righe dell'azione `invoice`, parte preventivi, coi `filtri`). */
    private val preventivi: () -> List<JSONObject> = { emptyList() },
) : TrasportoFase4 {

    private fun d(giorni: Long): String = oggi.plusDays(giorni).toString()
    private val esempio = "Nella visita guidata è un esempio: qui non si salva niente"

    /** L'unica raccolta della visita, per la dichiarazione dei redditi dell'anno. */
    private val RACCOLTA = "1"

    private val fatture = linkedMapOf<String, JSONObject>()
    private val movimenti = ArrayList<JSONObject>()
    private var prossimo = 16

    init {
        fattura("15", "C002", "Rossi Impianti Srl", "bozza", "", d(0), true, "26ST003", "40% a fine progetto, commessa 26ST003",
            listOf(riga("40% a fine progetto: Adeguamento impianto elettrico capannone (commessa 26ST003, contratto PR/2026/012 rev. 1)", 1520.0, gruppo = "scadenza:8"),
                riga("Spesa anticipata per conto del cliente: Pratica di connessione al distributore del ${dataIt(d(-8))}", 120.0, "anticipazione", "spesa:13")))
        fattura("14", "C003", "Mario Bianchi", "pronta", "", d(-7), false, "", "Sopralluogo e rilievo, impianto fotovoltaico",
            listOf(riga("Sopralluogo e rilievo: Impianto fotovoltaico", 250.0, gruppo = "scadenza:5")))
        fattura("13", "C002", "Rossi Impianti Srl", "emessa", "45/${oggi.year}", d(-3), true, "26ST003", "Acconto 30% alla firma, commessa 26ST003",
            listOf(riga("30% alla firma: Adeguamento impianto elettrico capannone (commessa 26ST003)", 1140.0, gruppo = "scadenza:7")))
        fattura("12", "C002", "Rossi Impianti Srl", "emessa", "39/${oggi.year}", d(-42), true, "26ST002", "Progetto del quadro, commessa 26ST002",
            listOf(riga("Progetto del quadro elettrico (commessa 26ST002)", 750.0, gruppo = "scadenza:2")))
        fattura("11", "C001", "Elettrodinamica", "emessa", "38/${oggi.year}", d(-52), true, "", "Prestazioni del mese",
            listOf(riga("Prestazioni professionali (32 ore)", 960.0, gruppo = "rapportini:C001")))
        incassa("12", 500.0, d(-10), false)
        incassa("11", 1037.76, d(-23), true)
    }

    private fun riga(descrizione: String, prezzo: Double, tipo: String = "compenso", gruppo: String = "") = JSONObject()
        .put("tipo", tipo).put("descrizione", descrizione).put("quantita", 1).put("unita", "").put("prezzo", prezzo).put("importo", prezzo)
        .put("gruppo", gruppo).put("origine", "bozza").put("aliquotaIva", if (tipo == "anticipazione") 0 else 22).put("natura", if (tipo == "anticipazione") "N1" else "")
        .put("importoSorgenti", prezzo)

    private fun fattura(id: String, idCliente: String, cliente: String, stato: String, numero: String, data: String, sostituto: Boolean, idCommessa: String, causale: String, righe: List<JSONObject>) {
        val o = JSONObject().put("id", id).put("riferimento", "W-$id").put("tipo", "fattura").put("tipoDocumento", "TD01")
            .put("idCliente", idCliente).put("cliente", cliente).put("idCommessa", idCommessa).put("stato", stato).put("numero", numero)
            .put("numeroDa", if (numero.isBlank()) "" else "xml").put("data", data).put("causale", causale).put("regime", "ordinario")
            .put("ivaPercentuale", 22).put("eppiPercentuale", 5).put("ritenutaPercentuale", 20).put("ritenuta", sostituto).put("bolloRivalsa", true)
            .put("idConto", 1).put("conto", "Conto studio …3456").put("regoleConfermate", false).put("puoScrivere", true)
            .put("prontaIl", if (stato == "pronta") d(-6) + "T10:00:00" else "")
        val r = JSONArray()
        righe.forEachIndexed { i, x -> r.put(x.put("id", "${id}0$i").put("ordine", i + 1).put("ritenuta", sostituto && x.testo("tipo") == "compenso")) }
        o.put("righe", r).put("incassi", JSONArray()).put("sorgenti", JSONArray()).put("note", JSONArray()).put("avvisi", JSONArray()).put("mancano", JSONArray())
        fatture[id] = rifai(o)
    }

    /** Rifà conti, scadenza, pagamento e parole dalla fattura com'è, come farebbe il server. */
    private fun rifai(o: JSONObject): JSONObject {
        val righe = o.optJSONArray("righe").oggetti().filter { it.testo("tipo") != "bollo" }
        val p = ParametriFattura(ritenuta = o.optBoolean("ritenuta"))
        val k = RegoleFattura.calcola(p, righe.map { RigaPerConti(it.testo("tipo"), it.numero("quantita"), it.numero("prezzo"), null, false) })
        val tutte = JSONArray()
        righe.forEach { tutte.put(it.put("importo", RegoleFattura.importoRiga(RigaPerConti(it.testo("tipo"), it.numero("quantita"), it.numero("prezzo"))))) }
        if (k.bolloAddebitato > 0) tutte.put(JSONObject().put("id", o.testo("id") + "99").put("tipo", "bollo").put("descrizione", "Imposta di bollo").put("quantita", 1).put("prezzo", k.bolloAddebitato).put("importo", k.bolloAddebitato).put("natura", "N1").put("gruppo", ""))
        o.put("righe", tutte).put("conti", conti(k))
        val scadenza = LocalDate.parse(o.testo("data")).plusDays(30).toString()
        val incassato = RegoleFattura.centesimi(o.optJSONArray("incassi").oggetti().sumOf { it.numero("importo") ?: 0.0 })
        val residuo = RegoleFattura.centesimi((k.netto - incassato).coerceAtLeast(0.0))
        val stato = o.testo("stato")
        val pagamento = when {
            residuo <= 0 -> "pagata"
            incassato > 0 -> "in_parte"
            else -> "da_incassare"
        }
        val scaduta = stato == "emessa" && residuo > 0 && LocalDate.parse(scadenza).isBefore(oggi)
        val giorni = if (scaduta) java.time.temporal.ChronoUnit.DAYS.between(LocalDate.parse(scadenza), oggi).toInt() else 0
        val visto = when (stato) {
            "bozza" -> "Bozza"
            "pronta" -> if (pagamento == "pagata") "Pronta · già pagata" else "Pronta"
            else -> when {
                scaduta -> "Scaduta"
                pagamento == "pagata" -> "Pagata"
                pagamento == "in_parte" -> "Pagata in parte"
                else -> "Emessa"
            }
        }
        o.put("scadenze", JSONArray().put(JSONObject().put("id", o.testo("id")).put("data", scadenza).put("importo", k.netto).put("modalita", "MP05").put("coperta", minOf(incassato, k.netto))))
            .put("incassato", incassato).put("residuo", residuo).put("pagamento", pagamento).put("scaduta", scaduta).put("giorniScaduta", giorni)
            .put("statoVisto", visto).put("modificabile", stato == "bozza")
            .put("etichetta", when (stato) { "bozza" -> "Bozza W-" + o.testo("id"); "pronta" -> "Pronta W-" + o.testo("id"); else -> o.testo("numero") })
        return o
    }

    private fun conti(k: ContiFattura) = JSONObject().put("righe", JSONArray(k.righe)).put("compenso", k.compenso).put("contributo", k.contributo)
        .put("baseIva", k.baseIva).put("iva", k.iva).put("anticipazioni", k.anticipazioni).put("parteSenzaIva", k.parteSenzaIva).put("bollo", k.bollo)
        .put("bolloAddebitato", k.bolloAddebitato).put("totale", k.totale).put("ritenuta", k.ritenuta).put("netto", k.netto)

    private fun incassa(id: String, importo: Double, data: String, verificato: Boolean): JSONObject {
        val f = fatture[id] ?: throw PonteServer.Rifiutato("Fattura non trovata")
        val idMov = (movimenti.size + 1).toString()
        f.getJSONArray("incassi").put(JSONObject().put("idMovimento", idMov).put("data", data).put("importo", importo).put("conto", "Conto studio …3456").put("verificato", verificato))
        rifai(f)
        val m = JSONObject().put("id", idMov).put("idConto", 1).put("conto", "Conto studio …3456").put("data", data).put("verso", "entrata").put("importo", importo)
            .put("descrizione", "Incasso ${f.testo("cliente")}, fattura ${f.testo("etichetta")}" + if (f.testo("pagamento") == "in_parte") " (in parte)" else "")
            .put("soggetto", f.testo("cliente")).put("categoria", "incasso").put("verificato", verificato).put("livello", if (verificato) "verificato" else "registrato")
            .put("abbinamenti", JSONArray().put(JSONObject().put("tipo", "fattura").put("id", id).put("etichetta", f.testo("etichetta")).put("importo", importo)))
            .put("annullato", false).put("puoScrivere", true)
        movimenti.add(0, m)
        return m
    }

    private val saldoScritto = 8743.55
    private fun saldo(): Double = RegoleFattura.centesimi(saldoScritto + movimenti.filter { it.testo("data") > d(-21) }.sumOf { it.numero("importo") ?: 0.0 } - 0.0)

    // ------------------------------------------------------------------ le letture

    override suspend fun leggiAzione(azione: String, parametri: List<Pair<String, String>>): JSONObject {
        val p = parametri.toMap()
        return ok().apply {
            when (azione) {
                "daFatturare" -> daFatturare(this)
                "fatture" -> put("fatture", JSONArray(fatture.values.filter { f -> filtra(f, p) }.map { JSONObject(it.toString()).apply { remove("righe") } }))
                "fattura" -> put("fattura", fatture[p["id"]?.removePrefix("W-")] ?: throw PonteServer.Rifiutato("Fattura non trovata"))
                "pacchetto" -> pacchetto(this, fatture[p["id"]] ?: throw PonteServer.Rifiutato("Fattura non trovata"))
                "ricevute" -> put("ricevute", JSONArray(ricevute()))
                "ricevuta" -> put("ricevuta", ricevute().firstOrNull { it.testo("id") == p["id"] } ?: throw PonteServer.Rifiutato("Non trovata"))
                "riepilogoFatturato" -> riepilogo(this)
                "scadenzePagamento" -> put("scadenze", JSONArray())
                "fatturazioneCommessa" -> put("idCommessa", p["id"]).put("modoFatturazione", "corpo").put("contratto", 3800).put("fatturato", 1140).put("incassato", 0)
                    .put("daFatturare", 0).put("inBozza", 1520).put("previsto", 1140).put("scadenze", JSONArray()).put("fatture", JSONArray(fatture.values.filter { it.testo("idCommessa") == p["id"] }))
                "conti" -> put("conti", JSONArray().put(JSONObject().put("id", 1).put("nome", "Conto studio").put("banca", "Banca di esempio").put("ultimeCifre", "3456")
                    .put("predefinito", true).put("attivo", true).put("saldo", saldo()).put("saldoAl", d(-21)).put("saldoScritto", saldoScritto).put("movimentiDopo", movimenti.count { it.testo("data") > d(-21) }).put("verificatiDopo", 1)))
                    .put("collegamento", "non_collegato")
                "movimenti" -> put("movimenti", JSONArray(movimenti)).put("quante", movimenti.size).put("pagina", 1).put("pagine", 1)
                    .put("daVerificare", movimenti.count { !it.optBoolean("verificato") }).put("importaEstrattoConto", "non_collegato")
                "scadenziario" -> scadenziario(this)
                "impegni" -> put("impegni", JSONArray(impegni()))
                "scadenzeSoldi" -> scadenzeSoldi(this, p)
                "voce" -> schedaVoce(this, p["id"].orEmpty())
                "dichiarazioneAnno" -> dichiarazioneAnno(this, p)
                "dichiarazioni" -> put("dichiarazioni", JSONArray().put(raccolta()))
                "dichiarazione" -> {
                    if (p["id"] != RACCOLTA) throw PonteServer.Rifiutato("Raccolta non trovata")
                    put("dichiarazione", raccolta()).put("voci", JSONArray(vociRaccolta())).put("promemoria", JSONArray().put(
                        promemoria("90", "dichiarazione", 0, d(160), "Dichiarazione: il ${dataIt(d(160))}"),
                    ))
                }
                "situazione" -> situazione(this)
                "invoice" -> invoice(this, p)
                "pec" -> put("pec", JSONObject().put("acceso", true).put("indirizzo", "studio.esempio@pec.example").put("server", "imaps.pec.aruba.it").put("porta", 993)
                    .put("fornitore", "Aruba").put("passwordSalvata", true).put("ultimoGiro", oggi.toString() + "T10:42:00").put("esito", "ok").put("errore", "")
                    .put("nuove", 1).put("nuoveTotale", 1).put("fermoFinoA", "")
                    .put("serverNoti", JSONArray().put(JSONObject().put("nome", "Aruba").put("server", "imaps.pec.aruba.it").put("porta", 993))
                        .put(JSONObject().put("nome", "Legalmail").put("server", "mbox.cert.legalmail.it").put("porta", 993))))
                "esporta" -> throw PonteServer.Rifiutato("Nella visita il file non si prepara")
                else -> throw PonteServer.Rifiutato(esempio)
            }
        }
    }

    private fun ok() = JSONObject().put("ok", true).put("oggi", oggi.toString())

    // ------------------------------------------------------------------ Invoice (invoice.md §3, §4)

    /** PA, AZ o PF dei soggetti della visita (come etichettaSoggetto del server). */
    private fun etichetta(idSoggetto: String): String = if (idSoggetto == "C003") "PF" else "AZ"

    private fun quandoIl(data: String, ora: String) = data.take(10) + "T" + ora

    private fun evento(codice: String, colore: String, quando: String, testo: String) =
        JSONObject().put("codice", codice).put("esito", "").put("colore", colore).put("quando", quando).put("testo", testo)

    private fun sdi(eventi: List<JSONObject>): JSONObject {
        val ultimo = eventi.lastOrNull { it.testo("codice").isNotBlank() }
        return JSONObject().put("codice", ultimo?.testo("codice").orEmpty()).put("esito", "").put("colore", ultimo?.testo("colore").orEmpty()).put("eventi", JSONArray(eventi))
    }

    private fun filtri(vararg l: String?) = JSONArray(l.filterNotNull())

    /** Le fatture emesse della visita come le elenca Invoice › Vendite. */
    private fun invoiceVendite(): List<JSONObject> = fatture.values.filter { it.testo("stato") == "emessa" || it.testo("stato") == "pronta" }.sortedByDescending { it.testo("data") }.map { f ->
        val k = f.getJSONObject("conti")
        val incassato = f.numero("incassato") ?: 0.0
        val residuo = f.numero("residuo") ?: 0.0
        val (stato, testo) = when {
            residuo <= 0 -> "incassata" to "Incassata"
            f.optBoolean("scaduta") -> "scaduta" to "Scaduta"
            incassato > 0 -> "in_parte" to "In parte"
            else -> "da_incassare" to "Da incassare"
        }
        val pronta = f.testo("stato") == "pronta"
        val data = f.testo("data").ifBlank { oggi.toString() }
        val eventi = if (pronta) emptyList() else listOf(
            evento("", "", quandoIl(data, "17:20:00"), "Emessa nel programma (XML importato in Wisper)"),
            evento("RC", "verde", quandoIl(LocalDate.parse(data.take(10)).plusDays(1).toString(), "09:05:00"), "Consegnata al cliente"),
        )
        // 1.10.0: una fatturata in Wisper aspetta l'XML: il numero è il riferimento (W-n), come sul server.
        JSONObject().put("id", f.testo("id")).put("tipo", "TD01").put("tipoNome", "Fattura").put("numero", f.testo("numero").ifBlank { f.testo("riferimento") }).put("data", data)
            .put("idSoggetto", f.testo("idCliente")).put("soggetto", f.testo("cliente")).put("etichetta", etichetta(f.testo("idCliente"))).put("ateco", "71.12.10")
            .put("oggetto", f.testo("causale")).put("imponibile", k.numero("baseIva") ?: 0.0).put("iva", k.numero("iva") ?: 0.0).put("totale", k.numero("totale") ?: 0.0)
            .put("fatto", incassato).put("daFare", residuo).put("stato", stato).put("statoTesto", testo)
            .put("scadenza", f.optJSONArray("scadenze").oggetti().firstOrNull()?.testo("data").orEmpty()).put("annullata", false)
            .put("email", if (pronta) JSONObject.NULL else JSONObject().put("il", quandoIl(data, "17:40:00"))).put("sdi", if (pronta) JSONObject.NULL else sdi(eventi))
            .put("inAttesaXml", pronta)
            .put("filtri", filtri(if (stato != "incassata") "da_incassare" else "incassate", if (stato == "scaduta") "scadute" else null))
    }

    /** Le fatture ricevute della visita come le elenca Invoice › Acquisti: la prima arrivata dalla PEC. */
    private fun invoiceAcquisti(): List<JSONObject> = ricevute().mapIndexed { i, r ->
        val totale = r.numero("totale") ?: 0.0
        val imponibile = RegoleFattura.centesimi(totale / 1.22)
        val data = r.testo("data")
        val eventi = listOf(
            evento("RIC", "verde", quandoIl(data, "08:12:00"), "Ricevuta dallo SDI"),
            evento("", "", quandoIl(data, if (i == 0) "08:15:00" else "11:30:00"), if (i == 0) "Arrivata in Wisper dalla PEC" else "XML importato in Wisper"),
        )
        JSONObject().put("id", r.testo("id")).put("tipo", "TD01").put("tipoNome", "Fattura").put("numero", r.testo("numero")).put("data", data)
            .put("idSoggetto", "F00${i + 1}").put("soggetto", r.testo("fornitore")).put("etichetta", "AZ").put("ateco", "").put("oggetto", r.testo("categoria"))
            .put("imponibile", imponibile).put("iva", RegoleFattura.centesimi(totale - imponibile)).put("totale", totale)
            .put("fatto", r.numero("pagato") ?: 0.0).put("daFare", r.numero("daPagare") ?: 0.0).put("stato", "da_pagare").put("statoTesto", "Da pagare")
            .put("scadenza", r.optJSONArray("scadenze").oggetti().firstOrNull()?.testo("data").orEmpty()).put("annullata", false)
            .put("arrivata", if (i == 0) "PEC" else "XML").put("email", JSONObject.NULL).put("sdi", sdi(eventi)).put("filtri", filtri("da_pagare"))
    }

    /** Le bozze della visita come le elenca Invoice › Parcelle pro-forma (1.10.0: le fatturate sono in Vendite). */
    private fun invoiceProforma(): List<JSONObject> = fatture.values.filter { it.testo("stato") == "bozza" }.sortedByDescending { it.testo("id").toIntOrNull() ?: 0 }.map { f ->
        val k = f.getJSONObject("conti")
        val mandata = f.testo("avvisoInviatoIl").isNotBlank()
        val scaduta = f.optBoolean("scaduta")
        val (stato, testo) = when {
            scaduta -> "scaduta" to "Scaduta"
            mandata -> "mandata" to "Mandata"
            else -> "da_mandare" to "Da mandare"
        }
        JSONObject().put("id", f.testo("id")).put("tipo", "proforma").put("tipoNome", "Parcella pro-forma").put("numero", f.testo("riferimento")).put("data", f.testo("data"))
            .put("idSoggetto", f.testo("idCliente")).put("soggetto", f.testo("cliente")).put("etichetta", etichetta(f.testo("idCliente"))).put("ateco", "71.12.10")
            .put("oggetto", f.testo("causale")).put("imponibile", k.numero("baseIva") ?: 0.0).put("iva", k.numero("iva") ?: 0.0).put("totale", k.numero("totale") ?: 0.0)
            .put("fatto", f.numero("incassato") ?: 0.0).put("daFare", f.numero("residuo") ?: 0.0).put("stato", stato).put("statoTesto", testo)
            .put("scadenza", f.optJSONArray("scadenze").oggetti().firstOrNull()?.testo("data").orEmpty()).put("annullata", false)
            .put("email", if (mandata) JSONObject().put("il", f.testo("avvisoInviatoIl")) else JSONObject.NULL).put("sdi", JSONObject.NULL)
            .put("filtri", filtri(if (mandata) "mandate" else "da_mandare"))
    }

    private fun riepilogoInvoice(righe: List<JSONObject>): JSONObject {
        val vive = righe.filter { !it.optBoolean("annullata") }
        fun somma(l: List<JSONObject>, campo: String) = RegoleFattura.centesimi(l.sumOf { it.numero(campo) ?: 0.0 })
        val fatto = somma(vive, "fatto")
        val daFare = somma(vive, "daFare")
        val scadute = vive.filter { it.testo("stato") == "scaduta" || it.testo("stato") == "scaduto" }
        val base = RegoleFattura.centesimi(fatto + daFare)
        fun percento(a: Double) = if (base > 0) Math.round(a / base * 10000) / 100.0 else 0.0
        return JSONObject().put("n", righe.size).put("totale", somma(vive, "totale")).put("imponibile", somma(vive, "imponibile")).put("iva", somma(vive, "iva"))
            .put("fatto", fatto).put("daFare", daFare).put("scadute", somma(scadute, "daFare")).put("nScadute", scadute.size).put("base", base)
            .put("percentuale", percento(fatto)).put("percentualeDaFare", percento(daFare)).put("percentualeScadute", percento(somma(scadute, "daFare")))
    }

    /**
     * invoice {parte, anno?, stato?}: le quattro pagine di Invoice coi dati della visita. I preventivi li dà la visita
     * ([preventivi], gli stessi della pagina Preventivi); il riepilogo è dell'anno intero, lo stato filtra solo l'elenco.
     */
    private fun invoice(o: JSONObject, p: Map<String, String>) {
        val parte = p["parte"].orEmpty().ifBlank { "vendite" }
        val anno = p["anno"]?.takeIf { Regex("""\d{4}""").matches(it) } ?: oggi.year.toString()
        val (tutte, stati) = when (parte) {
            "acquisti" -> invoiceAcquisti() to listOf("tutte" to "Tutte", "da_pagare" to "Da pagare", "pagate" to "Pagate", "scadute" to "Scadute")
            "preventivi" -> preventivi().map { JSONObject(it.toString()) } to listOf("tutti" to "Tutti", "bozze" to "Bozze", "in_attesa" to "In attesa", "accettati" to "Accettati", "rifiutati" to "Rifiutati")
            "proforma" -> invoiceProforma() to listOf("tutte" to "Tutte", "da_mandare" to "Da mandare", "mandate" to "Mandate")
            else -> invoiceVendite() to listOf("tutte" to "Tutte", "da_incassare" to "Da incassare", "incassate" to "Incassate", "scadute" to "Scadute")
        }
        val anni = (tutte.map { it.testo("data").take(4) } + oggi.year.toString() + anno).filter { it.length == 4 }.distinct().sortedDescending()
        val dellAnno = tutte.filter { it.testo("data").take(4) == anno }
        val stato = p["stato"].orEmpty()
        val righe = dellAnno.filter { r ->
            stato.isBlank() || stato == "tutte" || stato == "tutti" || r.testo("stato") == stato ||
                r.optJSONArray("filtri")?.let { a -> (0 until a.length()).any { a.optString(it) == stato } } == true
        }
        o.put("parte", parte).put("anno", anno).put("anni", JSONArray(anni)).put("riepilogo", riepilogoInvoice(dellAnno))
            .put("stati", JSONArray(stati.map { JSONArray().put(it.first).put(it.second) }))
            .put("righe", JSONArray(righe.map { JSONObject(it.toString()).apply { remove("filtri") } }))
    }

    private fun filtra(f: JSONObject, p: Map<String, String>): Boolean = when {
        p["stato"] == "da_emettere" -> f.testo("stato") in setOf("bozza", "pronta")
        p["pagamento"] == "aperta" -> f.testo("stato") == "emessa" && (f.numero("residuo") ?: 0.0) > 0
        p["scadute"] == "true" -> f.optBoolean("scaduta")
        else -> true
    }

    private fun voce(tipo: String, id: String, titolo: String, dettaglio: String, importo: Double, gruppo: String, data: String, idCommessa: String = "", anticipazione: Boolean = false, idRapportino: String = "", spese: List<String> = emptyList(), conSpese: Double? = null) =
        JSONObject().put("tipo", tipo).put("id", id).put("titolo", titolo).put("dettaglio", dettaglio).put("importo", importo).put("gruppo", gruppo).put("data", data)
            .put("idCommessa", idCommessa).put("anticipazione", anticipazione).put("pronta", true).put("idRapportino", idRapportino).put("spese", JSONArray(spese))
            .apply { if (conSpese != null) put("totaleConSpese", conSpese) }

    private val giaPreparate = HashSet<String>()

    private fun daFatturare(o: JSONObject) {
        val mese = oggi.minusMonths(1).withDayOfMonth(3)
        val m = "rapportini:C001:" + mese.toString().take(7)
        val elettro = listOf(
            voce("rapportino", "RAP/2026/0007", "Rilievo quadri del magazzino", "6 ore · 52 km", 219.52, m, mese.toString(), spese = listOf("14"), conSpese = 227.92),
            voce("spesa", "14", "Pedaggio", "altro", 8.4, m, mese.toString(), idRapportino = "RAP/2026/0007"),
            voce("rapportino", "RAP/2026/0008", "Cablaggio quadro di linea 1", "7 ore · 52 km", 249.52, m, mese.plusDays(5).toString(), conSpese = 249.52),
            voce("rapportino", "RAP/2026/0010", "Messa in servizio nastri", "8 ore · 52 km", 279.52, m, mese.plusDays(13).toString(), conSpese = 279.52),
        )
        val rossi = listOf(
            voce("spesa", "6", "Diritti di segreteria del Comune", "26ST002 · ricevuta intestata al cliente", 52.0, "commessa:26ST002", d(-2), "26ST002", anticipazione = true),
            voce("rapportino", "RAP/2026/0013", "Collaudo quadro", "26ST002 · 6,5 ore · 48 km", 316.2, "rapportini:C002:" + oggi.toString().take(7), d(-1), "26ST002", spese = listOf("16"), conSpese = 324.6),
            voce("spesa", "16", "Pedaggio", "26ST002 · altro", 8.4, "rapportini:C002:" + oggi.toString().take(7), d(-1), "26ST002", idRapportino = "RAP/2026/0013"),
            voce("ore", "10", "Verifica impianto di terra", "26ST002 · 3 ore × 42,00 €", 126.0, "ore:26ST002:" + oggi.toString().take(7), d(-3), "26ST002"),
        )
        val gruppi = JSONArray()
        listOf(Triple("C001", "Elettrodinamica", elettro), Triple("C002", "Rossi Impianti Srl", rossi)).forEach { (id, nome, voci) ->
            val libere = voci.filter { (it.testo("tipo") + ":" + it.testo("id")) !in giaPreparate }
            if (libere.isNotEmpty()) gruppi.put(JSONObject().put("idCliente", id).put("cliente", nome).put("sostituto", true).put("mancano", JSONArray())
                .put("totale", RegoleFattura.centesimi(libere.sumOf { it.numero("importo") ?: 0.0 })).put("voci", JSONArray(libere)))
        }
        o.put("gruppi", gruppi).put("totale", RegoleFattura.centesimi(gruppi.oggetti().sumOf { it.numero("totale") ?: 0.0 })).put("clienti", gruppi.length())
            .put("piuAvanti", JSONArray().put(voce("scadenza", "9", "Saldo a fine lavori", "26ST003 · Adeguamento impianto elettrico capannone · PR/2026/012 rev. 1", 1140.0, "commessa:26ST003", "", "26ST003")
                .put("quando", "fine").put("pronta", false).put("idCliente", "C002").put("cliente", "Rossi Impianti Srl")))
            .put("inBozza", JSONArray(fatture.values.filter { it.testo("stato") in setOf("bozza", "pronta") }.map {
                JSONObject().put("idFattura", it.testo("id")).put("riferimento", it.testo("riferimento")).put("idCliente", it.testo("idCliente")).put("cliente", it.testo("cliente"))
                    .put("stato", it.testo("stato")).put("voci", 1).put("totale", it.optJSONObject("conti")?.numero("totale"))
            }))
            .put("riepiloghi", JSONArray().put(JSONObject().put("idCliente", "C001").put("mese", mese.toString().take(7)).put("rapportini", 3).put("inviatoIl", mese.withDayOfMonth(mese.lengthOfMonth()).toString() + "T18:05:00")))
            .put("raggruppa", JSONObject().put("C001", "mese").put("C002", "rapportino")).put("daFirmare", JSONArray())
    }

    private fun pacchetto(o: JSONObject, f: JSONObject) {
        val k = f.getJSONObject("conti")
        fun c(e: String, v: String) = JSONObject().put("etichetta", e).put("valore", v)
        fun e(n: Double?) = eu.stgm.wisper.rapportino.Numeri.euro(n ?: 0.0).removeSuffix(" €")
        val sezioni = JSONArray()
            .put(JSONObject().put("titolo", "Cliente").put("campi", JSONArray().put(c("Denominazione", f.testo("cliente"))).put(c("Partita IVA", "04455667784")).put(c("Codice destinatario", "0000000"))))
            .put(JSONObject().put("titolo", "Documento").put("campi", JSONArray().put(c("Tipo", "Fattura (TD01)")).put(c("Data proposta", dataIt(f.testo("data")))).put(c("Numero", "lo dà il programma")).put(c("Causale", f.testo("causale") + ". Rif. Wisper " + f.testo("riferimento")))))
            .put(JSONObject().put("titolo", "Totali").put("campi", JSONArray().put(c("Totale della fattura", e(k.numero("totale")))).put(c("Netto da incassare", e(k.numero("netto"))))))
        o.put("uscite", JSONArray().put("prospetto")).put("modello", JSONObject().put("riferimento", f.testo("riferimento"))).put("mancano", JSONArray())
            .put("prospetto", JSONObject().put("titolo", "Prospetto per il programma delle fatture").put("avviso", "Conti da verificare: regole non confermate dal commercialista").put("sezioni", sezioni)
                .put("testo", sezioni.oggetti().joinToString("\n\n") { s -> s.testo("titolo").uppercase() + "\n" + s.optJSONArray("campi").oggetti().joinToString("\n") { it.testo("etichetta") + ": " + it.testo("valore") } }))
    }

    private fun ricevute(): List<JSONObject> = listOf(
        JSONObject().put("id", "1").put("fornitore", "Materiale Elettrico Esempio Srl").put("numero", "A/233").put("data", d(-6)).put("categoria", "materiale").put("idCommessa", "26ST002")
            .put("totale", 486).put("ritenuta", 0).put("netto", 486).put("pagato", 0).put("daPagare", 486).put("statoVisto", "Da pagare").put("puoScrivere", true)
            .put("scadenze", JSONArray().put(JSONObject().put("id", 1).put("data", d(25)).put("importo", 486).put("coperta", 0))).put("pagamenti", JSONArray()),
        JSONObject().put("id", "2").put("fornitore", "Noleggi Piattaforme Prova Snc").put("numero", "77").put("data", d(-24)).put("categoria", "servizi")
            .put("totale", 732).put("ritenuta", 0).put("netto", 732).put("pagato", 0).put("daPagare", 732).put("statoVisto", "Da pagare").put("puoScrivere", true)
            .put("scadenze", JSONArray().put(JSONObject().put("id", 2).put("data", d(6)).put("importo", 732).put("coperta", 0))).put("pagamenti", JSONArray()),
    )

    private fun impegno(id: String, tipo: String, descrizione: String, codice: String, giorni: Long, importo: Double?, ripete: String = "", proposta: Boolean = false) =
        JSONObject().put("id", id).put("tipo", tipo).put("verso", "uscita").put("descrizione", descrizione).put("codice", codice).put("scadenza", d(giorni))
            .put("importo", importo ?: JSONObject.NULL).put("importoDaScrivere", importo == null).put("ripete", ripete).put("confermato", !proposta).put("proposta", proposta)
            .put("pagato", 0).put("daPagare", importo ?: JSONObject.NULL).put("stato", "aperto").put("statoVisto", if (proposta) "Proposta" else "Da pagare").put("puoScrivere", true)
            .apply { if (ripete.isNotBlank()) put("ricorrenza", JSONObject().put("regola", "mesi").put("ogni", 1).put("fine", "")) }

    private fun impegni(): List<JSONObject> = listOf(
        impegno("2", "rata", "Affitto ufficio", "", 4, 850.0, "ogni mese"),
        impegno("14", "altro", "Luce e gas dell'ufficio", "", 14, 142.3, "ogni mese"),
        impegno("26", "f24", "IVA del 3° trimestre", "6033", 25, 2380.0),
        impegno("40", "f24", "Ritenute sui compensi pagati a ottobre", "1040", 25, 100.0, proposta = true),
        impegno("27", "f24", "Secondo acconto IRPEF", "4034", 39, 3400.0),
    )

    // ------------------------------------------------------------------ spese ed entrate coi documenti (scadenziario.md)

    /**
     * Una voce dello scadenziario come la manda il server (`impegnoDaRiga` + `extraImpegno`): lo stato dei soldi
     * e quello dei documenti sono due cose separate.
     */
    private fun voceSoldi(
        id: String, descrizione: String, giorni: Long, importo: Double?, categoria: String, soggetto: String = "", tipo: String = "altro", entrata: Boolean = false,
        ripete: String = "", proposta: Boolean = false, pagato: Double = 0.0, quietanza: String = "", allegati: Int = 0, codice: String = "", inRaccolta: Boolean = false,
        // Fiscalità (fiscalita.md): la parte (spese | tasse; vuota = un'entrata attesa di Banche), la tipologia e, se c'è, da quanti giorni è arrivato il documento.
        sezione: String = "", tipologia: String = "", documentoDa: Long? = null,
    ): JSONObject {
        val resta = importo?.let { RegoleFattura.centesimi((it - pagato).coerceAtLeast(0.0)) }
        val stato = when {
            importo != null && importo > 0 && resta == 0.0 -> "pagato"
            pagato > 0 -> "in_parte"
            else -> "aperto"
        }
        val scaduto = stato != "pagato" && giorni < 0
        val fiscale = sezione.isNotBlank()
        val visto = when {
            stato == "pagato" -> if (entrata) "Incassato" else "Pagato"
            proposta -> "Proposta"
            scaduto -> "Scaduto"
            stato == "in_parte" -> if (entrata) "Incassato in parte" else "Pagato in parte"
            else -> if (entrata) "Da incassare" else "Da pagare"
        }
        // In Fiscalità ogni voce ha il suo documento e, pagata, la quietanza che si aspetta: quello che manca si dice.
        val mancano = (if (fiscale && allegati == 0) listOf("Documento") else emptyList()) +
            (if (quietanza == "attesa") listOf(if (entrata) "Riscontro dell'incasso" else "Quietanza") else emptyList())
        val promemoria = if (stato == "pagato") (if (quietanza == "attesa") 1 else 0) else 2
        return JSONObject().put("id", id).put("tipo", tipo).put("verso", if (entrata) "entrata" else "uscita").put("descrizione", descrizione).put("codice", codice)
            .put("scadenza", d(giorni)).put("importo", importo ?: JSONObject.NULL).put("importoDaScrivere", importo == null)
            .put("idConto", 1).put("conto", "Conto studio …3456").put("soggetto", soggetto).put("ripete", ripete)
            .put("confermato", !proposta).put("proposta", proposta).put("pagato", pagato).put("daPagare", resta ?: JSONObject.NULL)
            .put("stato", stato).put("statoVisto", visto).put("scaduto", scaduto).put("giorniScaduto", if (scaduto) -giorni else 0).put("annullato", false)
            .put("note", "").put("puoScrivere", true).put("categoria", categoria)
            .put("categoriaNome", if (fiscale) Fiscalita.nomeCategoria(sezione, categoria) else categoria.replaceFirstChar { it.uppercase() })
            .put("sezione", sezione).put("sezioneNome", Fiscalita.nomeSezione(sezione)).put("annoRiferimento", if (fiscale) oggi.year else JSONObject.NULL).put("tipologia", tipologia)
            .put("dataDocumento", documentoDa?.let { d(-it) }.orEmpty())
            // Una voce di Fiscalità si paga senza la banca: il giorno prima della scadenza, nell'esempio.
            .put("dataPagamento", if (fiscale && pagato > 0) d(giorni - 1) else "").put("pagatoFuori", if (fiscale) pagato else 0.0)
            .put("pagatoConMovimento", false).put("quietanzaNonServe", false)
            .put("quietanza", quietanza).put("quantiAllegati", allegati).put("documentiMancanti", JSONArray(mancano))
            .put("statoDocumenti", if (mancano.isNotEmpty()) "mancano" else if (allegati > 0) "completi" else "nessuno")
            .put("statoDocumentiVisto", when {
                mancano.isNotEmpty() -> if (fiscale) Fiscalita.fraseMancano(mancano) else "Manca " + mancano.joinToString(", ").lowercase()
                allegati == 1 -> "1 documento"
                allegati > 1 -> "$allegati documenti"
                else -> "Nessun documento"
            })
            .put("promemoriaAttivi", promemoria).put("prossimoPromemoria", if (promemoria == 0) "" else if (quietanza == "attesa") d(2) else d((giorni - 7).coerceAtLeast(1)))
            .put("dichiarazioni", JSONArray().apply {
                if (inRaccolta) put(JSONObject().put("idVoce", "7$id").put("idDichiarazione", RACCOLTA).put("nome", nomeRaccolta()).put("idAllegato", "").put("consegnata", false))
            })
            .put("soldiDi", "")
            .apply { if (ripete.isNotBlank()) put("idRicorrenza", "9$id").put("ricorrenza", JSONObject().put("regola", if (ripete == "ogni anno") "anni" else "mesi").put("ogni", 1).put("fine", "")) }
    }

    /** I soldi di una parcella emessa, visti come una voce in entrata: sono quelli della parcella, la voce non li cambia. */
    private fun voceDiParcella(id: String, idFattura: String): JSONObject? {
        val f = fatture[idFattura]?.takeIf { it.testo("stato") == "emessa" } ?: return null
        val totale = f.optJSONObject("conti")?.numero("netto") ?: return null
        val scadenza = f.getJSONArray("scadenze").getJSONObject(0).testo("data")
        val giorni = java.time.temporal.ChronoUnit.DAYS.between(oggi, LocalDate.parse(scadenza))
        return voceSoldi(id, "Parcella ${f.testo("numero")} · ${f.testo("cliente")}", giorni, totale, "compenso", f.testo("cliente"), entrata = true, pagato = f.numero("incassato") ?: 0.0)
            .put("idFattura", idFattura).put("fattura", f.testo("numero")).put("soldiDi", "fattura").put("promemoriaAttivi", 0).put("prossimoPromemoria", "")
    }

    /**
     * Le voci della visita. In Fiscalità (fiscalita.md) le spese personali (una polizza pagata che aspetta la quietanza,
     * l'affitto, una bolletta senza importo e una coi dati per pagare) e i pagamenti e tasse (il contributo all'ordine
     * pagato con la sua quietanza, l'IVA, l'acconto, una proposta di Wisper); in Banche le entrate attese: due
     * parcelle e l'affitto di un garage, richiamato a mano per la dichiarazione. Tutto inventato.
     */
    private fun voci(): List<JSONObject> = listOfNotNull(
        voceSoldi("50", "Contributo all'ordine professionale", -20, 180.0, "albo", "Ordine dei Periti di Esempio", pagato = 180.0, quietanza = "arrivata", allegati = 2,
            sezione = Fiscalita.TASSE, documentoDa = 40),
        voceSoldi("51", "Polizza RC professionale", -6, 640.0, "assicurazioni", "Assicurazioni Esempio Spa", ripete = "ogni anno", pagato = 640.0, quietanza = "attesa", allegati = 1,
            sezione = Fiscalita.SPESE, tipologia = "RC professionale", documentoDa = 25),
        voceDiParcella("54", "12"),
        voceSoldi("2", "Affitto ufficio", 4, 850.0, "immobili", "Immobiliare Esempio Srl", tipo = "rata", ripete = "ogni mese", allegati = 1,
            sezione = Fiscalita.SPESE, tipologia = "Affitto", documentoDa = 12),
        voceSoldi("53", "Telefono e internet dell'ufficio", 9, null, "attivita", "Telefonia Esempio Spa", ripete = "ogni mese", sezione = Fiscalita.SPESE, tipologia = "Telefono"),
        voceSoldi("55", "Affitto del garage", 12, 120.0, "affitto", "Mario Bianchi", entrata = true, inRaccolta = true),
        voceSoldi("14", "Luce e gas dell'ufficio", 14, 142.3, "attivita", "Luce e Gas Esempio Spa", ripete = "ogni mese", allegati = 1,
            sezione = Fiscalita.SPESE, tipologia = "Luce e gas", documentoDa = 5)
            .put("beneficiario", "Luce e Gas Esempio Spa").put("iban", "IT60X0542811101000000123456").put("causale", "Bolletta di esempio n. 2026/1187"),
        voceSoldi("26", "IVA del 3° trimestre", 25, 2380.0, "iva", tipo = "f24", codice = "6033", allegati = 1, sezione = Fiscalita.TASSE, tipologia = "III trimestre", documentoDa = 3),
        voceSoldi("40", "Ritenute sui compensi pagati a ottobre", 25, 100.0, "altri_pagamenti", tipo = "f24", codice = "1040", proposta = true, sezione = Fiscalita.TASSE),
        voceDiParcella("52", "13"),
        voceSoldi("27", "Secondo acconto IRPEF", 39, 3400.0, "redditi", tipo = "f24", codice = "4034", sezione = Fiscalita.TASSE, tipologia = "Versamento unico novembre"),
    )

    /** Gli elenchi di categorie e tipologie come li manda il server (`fiscale`). */
    private fun listeFiscali(): JSONObject {
        fun lista(sezione: String) = JSONArray(Fiscalita.categorie(sezione).map { k ->
            JSONObject().put("id", k.id).put("nome", k.nome).put("tipologieFisse", k.tipologieFisse)
                .put("tipologie", JSONArray(if (k.tipologieFisse) k.tipologie else voci().filter { it.testo("sezione") == sezione && it.testo("categoria") == k.id }.map { it.testo("tipologia") }.filter { it.isNotBlank() }.distinct()))
        })
        return JSONObject().put(Fiscalita.SPESE, lista(Fiscalita.SPESE)).put(Fiscalita.TASSE, lista(Fiscalita.TASSE))
    }

    private fun apertaSoldi(v: JSONObject) = v.testo("stato") != "pagato"

    /**
     * `scadenzeSoldi`: le voci di un filtro e i conteggi di tutti, come il server. Con `sezione` (spese, tasse, o
     * banche = le entrate attese) solo quella parte, coi suoi conteggi; in "tutte" l'`anno` di riferimento.
     */
    private fun scadenzeSoldi(o: JSONObject, p: Map<String, String>) {
        val sezione = p["sezione"]?.takeIf { it.isNotBlank() }?.let { s ->
            if (s == "banche") "" else s.also { if (it !in Fiscalita.SEZIONI) throw PonteServer.Rifiutato("Sezione: spese, tasse o banche") }
        }
        val tutte = voci().filter { sezione == null || it.testo("sezione") == sezione }.sortedBy { it.testo("scadenza") }
        val t = oggi.toString()
        val prove: Map<String, (JSONObject) -> Boolean> = linkedMapOf(
            "tutte" to { _: JSONObject -> true },
            "aperte" to { x: JSONObject -> apertaSoldi(x) || x.testo("quietanza") == "attesa" },
            "inArrivo" to { x: JSONObject -> apertaSoldi(x) && x.testo("scadenza") >= t && x.testo("scadenza") <= d(30) },
            "daPagare" to { x: JSONObject -> apertaSoldi(x) && x.testo("verso") == "uscita" && x.testo("scadenza") <= d(92) },
            "daIncassare" to { x: JSONObject -> apertaSoldi(x) && x.testo("verso") == "entrata" && x.testo("scadenza") <= d(92) },
            "scadute" to { x: JSONObject -> apertaSoldi(x) && x.testo("scadenza") < t },
            "quietanze" to { x: JSONObject -> x.testo("quietanza") == "attesa" },
            "dichiarazione" to { x: JSONObject -> x.optJSONArray("dichiarazioni").oggetti().isNotEmpty() },
            "proposte" to { x: JSONObject -> apertaSoldi(x) && x.optBoolean("proposta") },
        )
        val segmento = p["segmento"].orEmpty().ifBlank { "tutte" }
        val prova = prove[segmento] ?: throw PonteServer.Rifiutato("Quali: " + prove.keys.joinToString(", "))
        var scelte = tutte.filter(prova)
        if (segmento == "tutte") {
            val aperte = prove.getValue("aperte")
            scelte = scelte.filter(aperte) + scelte.filterNot(aperte).reversed()
            p["da"]?.takeIf { it.isNotBlank() }?.let { da -> scelte = scelte.filter { it.testo("scadenza") >= da } }
            p["a"]?.takeIf { it.isNotBlank() }?.let { a -> scelte = scelte.filter { it.testo("scadenza") <= a } }
            p["anno"]?.takeIf { it.isNotBlank() && it != Fiscalita.TUTTI_GLI_ANNI }?.let { anno -> scelte = scelte.filter { it.testo("annoRiferimento") == anno } }
        }
        p["categoria"]?.takeIf { it.isNotBlank() }?.let { k -> scelte = scelte.filter { it.testo("categoria") == k.lowercase() } }
        val cerca = p["testo"].orEmpty().trim().lowercase()
        if (cerca.isNotBlank()) scelte = scelte.filter { x -> listOf("descrizione", "soggetto", "categoria", "categoriaNome", "tipologia", "causale").any { x.testo(it).lowercase().contains(cerca) } }
        fun totale(campo: String) = RegoleFattura.centesimi(scelte.sumOf { it.numero(campo) ?: 0.0 })
        o.put("segmento", segmento).put("voci", JSONArray(scelte))
            .put("conteggi", JSONObject().apply { prove.filterKeys { it != "tutte" }.forEach { (k, f) -> put(k, tutte.count(f)) } })
            // Le categorie libere sono quelle delle entrate di Banche; in Fiscalità sono elenchi fissi (`fiscale`).
            .put("categorie", JSONArray(voci().filter { it.testo("sezione").isBlank() }.map { it.testo("categoria") }.filter { it.isNotBlank() }.distinct().sorted()))
            .put("sezione", if (sezione == null) JSONObject.NULL else sezione.ifBlank { "banche" })
            .put("anni", JSONArray((tutte.mapNotNull { it.numero("annoRiferimento")?.toInt() } + (if (sezione.isNullOrBlank()) emptyList() else listOf(oggi.year))).distinct().sortedDescending()))
            .put("totali", JSONObject().put("importo", totale("importo")).put("pagato", totale("pagato")).put("daPagare", totale("daPagare")))
            .put("fiscale", listeFiscali())
    }

    private fun allegato(id: String, ruolo: String, nome: String, giorni: Long, entrata: Boolean = false) = JSONObject().put("id", id).put("idFile", "es-$id").put("ruolo", ruolo)
        .put("ruoloNome", when (ruolo) {
            "iniziale" -> "Documento iniziale"
            "disposizione" -> "Disposizione di pagamento"
            "quietanza" -> if (entrata) "Riscontro dell'incasso" else "Quietanza"
            else -> "Altro"
        })
        .put("nome", nome).put("mime", "application/pdf").put("byte", 184_320).put("nota", "").put("caricatoIl", d(giorni) + "T09:30:00")

    private fun promemoria(id: String, tipo: String, giorni: Int, prossimo: String, frase: String, ripeti: Int? = null) = JSONObject().put("id", id).put("tipo", tipo)
        .put("giorni", giorni).put("data", if (tipo == "scadenza") "" else prossimo).put("ripetiGiorni", ripeti ?: JSONObject.NULL).put("interno", true).put("email", false)
        .put("stato", "attivo").put("prossimo", prossimo).put("nota", "").put("frase", frase)

    private fun allegatiDi(v: JSONObject): List<JSONObject> = when (v.testo("id")) {
        "50" -> listOf(allegato("501", "iniziale", "Avviso di pagamento dell'ordine.pdf", -40), allegato("502", "quietanza", "Quietanza del contributo.pdf", -19))
        "51" -> listOf(allegato("511", "iniziale", "Avviso di scadenza della polizza.pdf", -25))
        "2" -> listOf(allegato("21", "iniziale", "Avviso dell'affitto.pdf", -12))
        "14" -> listOf(allegato("141", "iniziale", "Bolletta di esempio 2026-1187.pdf", -5))
        "26" -> listOf(allegato("261", "iniziale", "Liquidazione IVA del trimestre.pdf", -3))
        else -> emptyList()
    }

    /** `voce {id}`: tutto della voce in un posto. */
    private fun schedaVoce(o: JSONObject, id: String) {
        val v = voci().firstOrNull { it.testo("id") == id } ?: throw PonteServer.Rifiutato("Voce $id non trovata")
        val aperta = apertaSoldi(v)
        val scadenza = LocalDate.parse(v.testo("scadenza"))
        val pagamenti = JSONArray()
        if (v.testo("soldiDi") == "fattura") {
            fatture[v.testo("idFattura")]?.optJSONArray("incassi").oggetti().forEach { i ->
                pagamenti.put(JSONObject().put("id", i.testo("idMovimento")).put("data", i.testo("data")).put("importo", i.numero("importo")).put("conto", i.testo("conto"))
                    .put("modalita", "bonifico").put("verificato", i.optBoolean("verificato")).put("descrizione", "Incasso " + v.testo("soggetto")))
            }
        } else if ((v.numero("pagato") ?: 0.0) > 0 && v.testo("sezione").isBlank()) {
            // Solo per le voci di Banche: una voce di Fiscalità è pagata senza la banca, non ha un movimento.
            pagamenti.put(JSONObject().put("id", "8$id").put("data", scadenza.minusDays(1).toString()).put("importo", v.numero("pagato")).put("conto", "Conto studio …3456")
                .put("modalita", "bonifico").put("verificato", true).put("descrizione", v.testo("descrizione")))
        }
        val promemoria = JSONArray()
        if (aperta && v.testo("soldiDi").isBlank()) {
            promemoria.put(promemoria("${id}1", "scadenza", 7, scadenza.minusDays(7).toString(), "7 giorni prima"))
            promemoria.put(promemoria("${id}2", "scadenza", 0, scadenza.toString(), "Il giorno della scadenza"))
        }
        if (v.testo("quietanza") == "attesa") promemoria.put(promemoria("${id}3", "quietanza", 0, d(2), "Quietanza: il ${dataIt(d(2))}, poi ogni 7 giorni", 7))
        val serie = JSONArray()
        if (v.testo("ripete") == "ogni mese") (-2L..1L).forEach { m ->
            val quando = scadenza.plusMonths(m)
            val passata = m < 0
            serie.put(JSONObject().put("id", if (m == 0L) id else "$id-$m").put("scadenza", quando.toString()).put("importo", v.numero("importo") ?: if (passata) 61.9 else JSONObject.NULL)
                .put("statoVisto", if (passata) "Pagato" else "Da pagare").put("stato", if (passata) "pagato" else "aperto").put("quantiAllegati", if (passata) 2 else 0).put("questa", m == 0L))
        }
        o.put("impegno", v).put("pagamenti", pagamenti).put("allegati", JSONArray(allegatiDi(v))).put("promemoria", promemoria)
            .put("dichiarazioni", JSONArray(vociRaccolta().filter { it.testo("idImpegno") == id })).put("serie", serie)
            .put("proposte", JSONObject().put("categorie", JSONArray(voci().filter { it.testo("sezione").isBlank() }.map { it.testo("categoria") }.filter { it.isNotBlank() }.distinct().sorted()))
                .put("fiscale", listeFiscali()))
    }

    private fun nomeRaccolta() = Fiscalita.nomeDichiarazione(oggi.year)

    /**
     * Le entrate richiamate a mano per la dichiarazione ("Da richiamare"): l'affitto del garage, senza documenti. Le
     * spese e le tasse non passano di qui: entrano da sole nella dichiarazione del loro anno di riferimento.
     */
    private fun vociRaccolta(): List<JSONObject> = voci().filter { it.optJSONArray("dichiarazioni").oggetti().isNotEmpty() }.map { v ->
        val allegati = allegatiDi(v)
        val mancano = if (v.testo("quietanza") == "attesa") listOf("Quietanza") else if (allegati.isEmpty()) listOf("Nessun documento allegato") else emptyList()
        JSONObject().put("id", "7" + v.testo("id")).put("idDichiarazione", RACCOLTA).put("idImpegno", v.testo("id")).put("idAllegato", "")
            .put("voce", JSONObject().put("id", v.testo("id")).put("descrizione", v.testo("descrizione")).put("categoria", v.testo("categoria")).put("categoriaNome", v.testo("categoriaNome"))
                .put("soggetto", v.testo("soggetto")).put("verso", v.testo("verso")).put("scadenza", v.testo("scadenza")).put("importo", v.numero("importo") ?: JSONObject.NULL)
                .put("pagato", v.numero("pagato")).put("statoVisto", v.testo("statoVisto")).put("stato", v.testo("stato")))
            .put("allegati", JSONArray(allegati)).put("note", if (mancano.isEmpty()) "" else "Contratto registrato: portare le ricevute dell'anno").put("daVerificare", mancano.isNotEmpty())
            .put("consegnata", false).put("consegnataIl", "").put("completa", mancano.isEmpty()).put("mancano", JSONArray(mancano))
            .put("statoRaccolta", if (mancano.isEmpty()) "Pronta" else "Mancano documenti")
    }.sortedBy { it.optBoolean("completa") }

    private fun raccolta(): JSONObject {
        val voci = vociRaccolta()
        return JSONObject().put("id", RACCOLTA).put("annoImposta", oggi.year).put("modello", "Redditi PF").put("nome", nomeRaccolta()).put("nomeScritto", "").put("note", "")
            .put("consegnata", false).put("consegnataIl", "").put("voci", voci.size).put("complete", voci.count { it.optBoolean("completa") })
            .put("mancano", voci.count { !it.optBoolean("completa") }).put("daVerificare", voci.count { it.optBoolean("daVerificare") }).put("prossimoPromemoria", d(160))
    }

    /**
     * `dichiarazioneAnno {anno? | id?}`: la dichiarazione dei redditi di un anno con le nove parti (fiscalita.md §8),
     * come la manda il server. Quella di quest'anno è in raccolta, con le voci di Fiscalità, gli Immobili fatti, i
     * Crediti che non riguardano e l'affitto del garage fra gli Altri redditi; quella dell'anno scorso è consegnata e vuota.
     */
    private fun dichiarazioneAnno(o: JSONObject, p: Map<String, String>) {
        val anno = p["anno"]?.toIntOrNull() ?: oggi.year
        if (p["anno"] == null && !p["id"].isNullOrBlank() && p["id"] != RACCOLTA) throw PonteServer.Rifiutato("Dichiarazione non trovata")
        val questo = anno == oggi.year
        val scorso = anno == oggi.year - 1
        val fiscali = if (questo) voci().filter { it.testo("sezione").isNotBlank() }.sortedBy { it.testo("dataDocumento").ifBlank { it.testo("scadenza") } } else emptyList()
        val spese = fiscali.filter { it.testo("sezione") == Fiscalita.SPESE }
        val tasse = fiscali.filter { it.testo("sezione") == Fiscalita.TASSE }
        fun somma(l: List<JSONObject>, campo: String) = RegoleFattura.centesimi(l.sumOf { it.numero(campo) ?: 0.0 })
        fun manca(cosa: String) = fiscali.count { v -> v.optJSONArray("documentiMancanti")?.let { a -> (0 until a.length()).any { a.optString(it) == cosa } } == true }
        fun euro(n: Double) = eu.stgm.wisper.rapportino.Numeri.euro(n)
        fun quanti(n: Int, uno: String, tanti: String) = "$n " + if (n == 1) uno else tanti
        fun breve(v: JSONObject) = JSONObject().apply {
            listOf("id", "sezione", "descrizione", "categoria", "categoriaNome", "tipologia", "soggetto", "dataDocumento", "scadenza", "importo", "pagato", "daPagare", "dataPagamento",
                "stato", "statoVisto", "proposta", "quietanza", "quantiAllegati", "documentiMancanti", "statoDocumentiVisto", "note").forEach { k -> put(k, v.opt(k) ?: JSONObject.NULL) }
        }
        fun libera(note: String = "", stato: String = "", allegati: List<JSONObject> = emptyList()) = JSONObject().put("note", note).put("stato", stato).put("allegati", JSONArray(allegati))
        val libere = linkedMapOf(
            "generali" to libera(),
            "altri_dati" to libera(),
            "altri_redditi" to if (questo) libera("L'affitto del garage è da dichiarare.") else libera(),
            "immobili" to if (questo) libera("Abitazione e garage: nessuna variazione dall'anno scorso.", "fatto", listOf(
                JSONObject().put("id", "901").put("parte", "immobili").put("idFile", "es-901").put("nome", "Visura catastale di esempio.pdf").put("mime", "application/pdf")
                    .put("byte", 96_240).put("nota", "").put("caricatoIl", d(-9) + "T10:15:00"),
            )) else libera(),
            "crediti" to if (questo) libera(stato = "non_serve") else libera(),
        )
        fun rigaLibera(l: JSONObject): String = when {
            l.testo("stato") == "fatto" -> "Fatto"
            l.testo("stato") == "non_serve" -> "Non mi riguarda"
            l.getJSONArray("allegati").length() > 0 -> quanti(l.getJSONArray("allegati").length(), "documento", "documenti")
            l.testo("note").isNotBlank() -> "Con note"
            else -> "Da fare"
        }
        val entrate = JSONObject()
        riepilogo(entrate)
        val mesi = if (questo) entrate.optJSONArray("righe").oggetti() else emptyList()
        val fatturato = if (questo) entrate.numero("fatturato") ?: 0.0 else 0.0
        val incassato = if (questo) entrate.numero("incassato") ?: 0.0 else 0.0
        val fatture = mesi.sumOf { it.optInt("fatture") }
        val mancaDocumento = manca("Documento")
        val mancaQuietanza = manca("Quietanza")
        val cosaManca = listOfNotNull(
            if (mancaDocumento > 0) quanti(mancaDocumento, "documento", "documenti") else null, if (mancaQuietanza > 0) quanti(mancaQuietanza, "quietanza", "quietanze") else null,
        )
        // Quella dell'anno scorso è già dal commercialista: a giugno, o da qualche giorno se giugno deve ancora venire.
        val consegnataIl = if (scorso) LocalDate.of(oggi.year, 6, 20).let { g -> if (g.isAfter(oggi)) oggi.minusDays(10) else g }.toString() else ""
        val righe = mapOf(
            "sintesi" to when {
                consegnataIl.isNotBlank() -> "Consegnata il " + dataIt(consegnataIl)
                cosaManca.isNotEmpty() -> (if (mancaDocumento + mancaQuietanza == 1) "Manca " else "Mancano ") + cosaManca.joinToString(" e ")
                fiscali.isNotEmpty() -> "In raccolta"
                else -> "Ancora vuota"
            },
            "generali" to rigaLibera(libere.getValue("generali")).let { if (it == "Da fare") "Dalle Impostazioni dello studio" else it },
            "entrate" to if (fatture > 0) "Fatturato " + euro(fatturato) + " · incassato " + euro(incassato) else "Nessuna parcella emessa",
            "spese" to if (spese.isNotEmpty()) quanti(spese.size, "spesa", "spese") + " · " + euro(somma(spese, "importo")) else "Nessuna spesa",
            "f24" to if (tasse.isNotEmpty()) quanti(tasse.size, "pagamento", "pagamenti") + " · " + euro(somma(tasse, "importo")) else "Nessun pagamento",
        )
        val promemoriaIl = LocalDate.of(anno + 1, 5, 15).toString()
        o.put("anno", anno).put("annoDiBase", oggi.year)
            .put("anni", JSONArray().put(JSONObject().put("anno", oggi.year).put("voci", voci().count { it.testo("sezione").isNotBlank() }).put("consegnata", false))
                .put(JSONObject().put("anno", oggi.year - 1).put("voci", 0).put("consegnata", true)))
            .put("dichiarazione", JSONObject().put("id", if (questo) RACCOLTA else if (scorso) "2" else JSONObject.NULL).put("annoImposta", anno).put("nome", Fiscalita.nomeDichiarazione(anno))
                .put("note", "").put("consegnata", consegnataIl.isNotBlank()).put("consegnataIl", consegnataIl).put("prossimoPromemoria", if (questo) promemoriaIl else ""))
            .put("parti", JSONArray(Fiscalita.PARTI.map { parte ->
                val l = libere[parte.id]
                JSONObject().put("id", parte.id).put("nome", parte.nome).put("libera", parte.libera).put("riga", righe[parte.id] ?: l?.let(::rigaLibera).orEmpty())
                    .put("stato", l?.testo("stato").orEmpty()).put("quantiAllegati", l?.getJSONArray("allegati")?.length() ?: 0)
            }))
            .put("sintesi", JSONObject()
                .put("spese", JSONObject().put("quante", spese.size).put("importo", somma(spese, "importo")).put("pagato", somma(spese, "pagato")))
                .put("tasse", JSONObject().put("quante", tasse.size).put("importo", somma(tasse, "importo")).put("pagato", somma(tasse, "pagato")))
                .put("mancaDocumento", mancaDocumento).put("mancaQuietanza", mancaQuietanza).put("daPagare", fiscali.count(::apertaSoldi)).put("fatturato", fatturato).put("incassato", incassato))
            .put("generali", JSONObject(libere.getValue("generali").toString()).put("studio", JSONArray(listOf(
                "Nome" to "Studio Tecnico GM", "Qualifica" to "Perito industriale", "Partita IVA" to "00000000000", "Indirizzo" to "Via Esempio 1, Marostica (VI)", "Email" to "studio@esempio.it",
            ).map { (etichetta, valore) -> JSONObject().put("etichetta", etichetta).put("valore", valore) })))
            .put("altriDati", libere.getValue("altri_dati"))
            .put("altriRedditi", JSONObject(libere.getValue("altri_redditi").toString()).put("voci", JSONArray(if (questo) vociRaccolta() else emptyList())))
            .put("immobili", libere.getValue("immobili")).put("crediti", libere.getValue("crediti"))
            .put("entrate", JSONObject().put("fatture", fatture).put("fatturato", fatturato).put("totale", RegoleFattura.centesimi(mesi.sumOf { it.numero("totale") ?: 0.0 })).put("ritenute", 0)
                .put("incassato", incassato).put("mesi", JSONArray(mesi.map { m ->
                    JSONObject().put("mese", m.testo("chiave")).put("nome", m.testo("nome")).put("fatture", m.optInt("fatture")).put("fatturato", m.numero("compenso") ?: 0.0)
                        .put("totale", m.numero("totale") ?: 0.0).put("incassato", m.numero("incassato") ?: 0.0)
                })))
            .put("spese", JSONObject().put("quante", spese.size).put("importo", somma(spese, "importo")).put("pagato", somma(spese, "pagato"))
                .put("categorie", JSONArray(Fiscalita.CATEGORIE_SPESE.mapNotNull { k ->
                    val l = spese.filter { it.testo("categoria") == k.id }
                    if (l.isEmpty()) null else JSONObject().put("id", k.id).put("nome", k.nome).put("quante", l.size).put("importo", somma(l, "importo")).put("pagato", somma(l, "pagato")).put("voci", JSONArray(l.map(::breve)))
                })))
            .put("f24", JSONObject().put("quante", tasse.size).put("importo", somma(tasse, "importo")).put("pagato", somma(tasse, "pagato")).put("voci", JSONArray(tasse.map(::breve))))
            .put("promemoria", JSONArray().apply { if (questo) put(promemoria("90", "dichiarazione", 0, promemoriaIl, "Dichiarazione: il ${dataIt(promemoriaIl)}")) })
    }

    private fun scadenziario(o: JSONObject) {
        data class R(val giorni: Long, val j: JSONObject)
        val righe = ArrayList<R>()
        // La parte di Fiscalità di ogni impegno: il tocco sulla riga apre la scheda là (una riga senza sezione è di Banche).
        val sezioni = voci().associate { it.testo("id") to it.testo("sezione") }
        impegni().forEach { i ->
            righe.add(R(java.time.temporal.ChronoUnit.DAYS.between(oggi, LocalDate.parse(i.testo("scadenza"))), JSONObject().put("tipo", "impegno").put("id", i.testo("id")).put("verso", "uscita")
                .put("titolo", i.testo("descrizione")).put("dettaglio", i.testo("ripete").ifBlank { "codice " + i.testo("codice") }).put("importo", i.numero("importo"))
                .put("stato", if (i.optBoolean("proposta")) "proposto" else "previsto").put("proposta", i.optBoolean("proposta")).put("contaNelSaldo", true)
                .put("sezione", sezioni[i.testo("id")].orEmpty())))
        }
        ricevute().forEach { r ->
            righe.add(R(java.time.temporal.ChronoUnit.DAYS.between(oggi, LocalDate.parse(r.getJSONArray("scadenze").getJSONObject(0).testo("data"))), JSONObject().put("tipo", "ricevuta").put("id", r.testo("id")).put("verso", "uscita")
                .put("titolo", r.testo("fornitore") + " · fattura " + r.testo("numero")).put("dettaglio", r.testo("categoria")).put("importo", r.numero("daPagare")).put("stato", "previsto").put("contaNelSaldo", true)))
        }
        val scaduti = JSONArray()
        fatture.values.filter { it.testo("stato") == "emessa" && (it.numero("residuo") ?: 0.0) > 0 }.forEach { f ->
            val data = f.getJSONArray("scadenze").getJSONObject(0).testo("data")
            val giorni = java.time.temporal.ChronoUnit.DAYS.between(oggi, LocalDate.parse(data))
            val riga = JSONObject().put("tipo", "fattura").put("id", f.testo("id")).put("data", data).put("verso", "entrata").put("titolo", f.testo("numero") + " · " + f.testo("cliente"))
                .put("importo", f.numero("residuo")).put("proposta", false)
            if (giorni < 0) scaduti.put(riga.put("dettaglio", "scaduto da ${-giorni} giorni" + if (f.testo("pagamento") == "in_parte") " · pagata in parte" else "").put("stato", "scaduto").put("contaNelSaldo", false))
            else righe.add(R(giorni, riga.put("dettaglio", "fattura emessa").put("stato", if (f.testo("pagamento") == "in_parte") "in_parte" else "previsto").put("contaNelSaldo", true)))
        }
        var s = saldo()
        val soglia = 3000.0
        var primo = ""
        val giorni = JSONArray()
        righe.sortedBy { it.giorni }.groupBy { it.giorni }.forEach { (g, rr) ->
            rr.forEach { r -> s = RegoleFattura.centesimi(s + (if (r.j.testo("verso") == "entrata") 1 else -1) * (r.j.numero("importo") ?: 0.0)) }
            val data = d(g)
            if (s < soglia && primo.isBlank()) primo = data
            giorni.put(JSONObject().put("data", data).put("titolo", giornoParole(data).replaceFirstChar { it.uppercase() }).put("saldo", s).put("sottoSoglia", s < soglia)
                .put("righe", JSONArray(rr.map { it.j.put("data", data) })))
        }
        o.put("saldoOggi", saldo()).put("saldoPartenza", saldo()).put("soglia", soglia).put("scaduti", scaduti).put("giorni", giorni)
            .put("senzaData", JSONObject().put("entrate", 1140).put("voci", 1)).put("primoSottoSoglia", primo).put("nota", "Gli incassi scaduti non entrano nel saldo previsto")
    }

    private fun situazione(o: JSONObject) {
        val sc = JSONObject()
        scadenziario(sc)
        val giorni = sc.getJSONArray("giorni").oggetti()
        fun previsto(n: Long) = giorni.lastOrNull { it.testo("data") <= d(n) }?.numero("saldo") ?: saldo()
        val aperte = fatture.values.filter { it.testo("stato") == "emessa" }
        o.put("saldi", JSONArray().put(JSONObject().put("idConto", 1).put("nome", "Conto studio …3456").put("saldo", saldo()))).put("saldoOggi", saldo()).put("soglia", 3000)
            .put("daIncassare", RegoleFattura.centesimi(aperte.sumOf { it.numero("residuo") ?: 0.0 }))
            .put("scadutoDaIncassare", RegoleFattura.centesimi(aperte.filter { it.optBoolean("scaduta") }.sumOf { it.numero("residuo") ?: 0.0 }))
            .put("daPagare30", RegoleFattura.centesimi(giorni.filter { it.testo("data") <= d(30) }.flatMap { it.optJSONArray("righe").oggetti() }.filter { it.testo("verso") == "uscita" }.sumOf { it.numero("importo") ?: 0.0 }))
            .put("scadutoDaPagare", 0).put("previsto", JSONObject().put("30", previsto(30)).put("60", previsto(60)).put("90", previsto(90)))
            .put("primoSottoSoglia", sc.testo("primoSottoSoglia"))
            .put("settimane", JSONArray((0 until 13).map { w ->
                val da = oggi.with(java.time.DayOfWeek.MONDAY).plusWeeks(w.toLong())
                val dentro = giorni.filter { it.testo("data") >= da.toString() && it.testo("data") <= da.plusDays(6).toString() }.flatMap { it.optJSONArray("righe").oggetti() }
                val saldoW = giorni.lastOrNull { it.testo("data") <= da.plusDays(6).toString() }?.numero("saldo") ?: saldo()
                JSONObject().put("da", da.toString()).put("a", da.plusDays(6).toString())
                    .put("entrate", dentro.filter { it.testo("verso") == "entrata" }.sumOf { it.numero("importo") ?: 0.0 })
                    .put("uscite", dentro.filter { it.testo("verso") == "uscita" }.sumOf { it.numero("importo") ?: 0.0 })
                    .put("saldo", saldoW).put("sottoSoglia", saldoW < 3000)
            }))
            .put("fatturatoAnno", RegoleFattura.centesimi(aperte.sumOf { it.getJSONObject("conti").numero("compenso") ?: 0.0 }))
            .put("incassatoAnno", RegoleFattura.centesimi(movimenti.filter { it.testo("verso") == "entrata" }.sumOf { it.numero("importo") ?: 0.0 }))
            .put("collegamento", "non_collegato")
    }

    private fun riepilogo(o: JSONObject) {
        val emesse = fatture.values.filter { it.testo("stato") == "emessa" }
        val righe = (1..oggi.monthValue).reversed().map { m ->
            val del = emesse.filter { LocalDate.parse(it.testo("data")).monthValue == m && LocalDate.parse(it.testo("data")).year == oggi.year }
            JSONObject().put("chiave", "%d-%02d".format(oggi.year, m)).put("nome", eu.stgm.wisper.rapportino.Conti.nomeMese(java.time.YearMonth.of(oggi.year, m)).lowercase())
                .put("fatture", del.size).put("compenso", del.sumOf { it.getJSONObject("conti").numero("compenso") ?: 0.0 })
                .put("totale", del.sumOf { it.getJSONObject("conti").numero("totale") ?: 0.0 })
                .put("incassato", movimenti.filter { LocalDate.parse(it.testo("data")).monthValue == m }.sumOf { it.numero("importo") ?: 0.0 })
        }.reversed()
        o.put("anno", oggi.year).put("per", "mese").put("righe", JSONArray(righe))
            .put("fatturato", RegoleFattura.centesimi(emesse.sumOf { it.getJSONObject("conti").numero("compenso") ?: 0.0 }))
            .put("incassato", RegoleFattura.centesimi(movimenti.filter { it.testo("verso") == "entrata" }.sumOf { it.numero("importo") ?: 0.0 }))
    }

    // ------------------------------------------------------------------ le scritture della visita

    override suspend fun scriviAzione(corpo: JSONObject): JSONObject {
        val id = corpo.testo("id").ifBlank { corpo.testo("idFattura") }
        return when (corpo.testo("azione")) {
            "segnaIncasso" -> {
                val f = fatture[id] ?: throw PonteServer.Rifiutato("Fattura non trovata")
                val residuo = f.numero("residuo") ?: 0.0
                if (residuo <= 0) throw PonteServer.Rifiutato("La fattura ${f.testo("etichetta")} è già pagata")
                val importo = corpo.numero("importo") ?: residuo
                if (importo > residuo + 0.005) throw PonteServer.Rifiutato("La fattura ${f.testo("etichetta")} ha ancora da incassare ${eu.stgm.wisper.rapportino.Numeri.euro(residuo).removeSuffix(" €")}: non puoi abbinarne ${eu.stgm.wisper.rapportino.Numeri.euro(importo).removeSuffix(" €")}")
                val m = incassa(id, RegoleFattura.centesimi(importo), corpo.testo("data").ifBlank { oggi.toString() }, corpo.optBoolean("verificato"))
                ok().put("movimento", m).put("fattura", f)
            }
            "passaAlProgramma" -> {
                val f = fatture[id] ?: throw PonteServer.Rifiutato("Fattura non trovata")
                if (f.testo("stato") == "bozza" && !corpo.optBoolean("conferma")) {
                    throw PonteServer.DaConfermare("Le regole delle fatture non sono ancora confermate dal commercialista: la fatturi lo stesso?", JSONObject().put("serveConferma", true))
                }
                f.put("stato", "pronta").put("prontaIl", oggi.toString() + "T09:00:00")
                rifai(f)
                ok().put("fattura", f).put("pacchetto", JSONObject().also { pacchetto(it, f) })
            }
            "preparaFattura" -> {
                val voci = corpo.optJSONArray("voci").oggetti()
                if (voci.isEmpty()) throw PonteServer.Rifiutato("Scegli almeno una cosa da fatturare")
                val tutte = JSONObject().also { daFatturare(it) }.optJSONArray("gruppi").oggetti().flatMap { it.optJSONArray("voci").oggetti() }
                val scelte = voci.mapNotNull { v -> tutte.firstOrNull { it.testo("tipo") == v.testo("tipo") && it.testo("id") == v.opt("id").toString() } }
                val nuovo = (prossimo++).toString()
                val idCliente = corpo.testo("idCliente")
                fattura(nuovo, idCliente, if (idCliente == "C001") "Elettrodinamica" else "Rossi Impianti Srl", "bozza", "", oggi.toString(), true, "", "Prestazioni professionali",
                    scelte.filter { it.testo("tipo") != "spesa" || it.optBoolean("anticipazione") || it.testo("idRapportino").isBlank() }.map {
                        val tipo = if (it.optBoolean("anticipazione")) "anticipazione" else "compenso"
                        riga((if (it.testo("tipo") == "rapportino") "Rapportino ${it.testo("id")}: " else "") + it.testo("titolo"), it.numero("totaleConSpese") ?: it.numero("importo") ?: 0.0, tipo, it.testo("gruppo"))
                    })
                scelte.forEach { giaPreparate.add(it.testo("tipo") + ":" + it.testo("id")) }
                ok().put("fattura", fatture[nuovo])
            }
            else -> throw PonteServer.Rifiutato(esempio)
        }
    }

    override suspend fun file(id: String): Pair<ByteArray, String> = throw PonteServer.Rifiutato("Nella visita il file non c'è")
}
