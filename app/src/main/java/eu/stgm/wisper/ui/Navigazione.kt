package eu.stgm.wisper.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import eu.stgm.wisper.rapportino.Moduli
import eu.stgm.wisper.rapportino.Permessi
import eu.stgm.wisper.rapportino.Ruoli
import eu.stgm.wisper.rapportino.Utente
import java.time.LocalDate
import java.time.YearMonth

/**
 * Le voci del menu laterale (docs/gestionale/fase1-schermate.md §1), nell'ordine
 * delle specifiche e solo quelle che funzionano: ognuna con la sua pila di pagine.
 * La casa e' la prima voce accesa (di solito la Dashboard: dal 03/11/2026 si spegne
 * anche lei, progetti.md §5).
 *
 * 03/12/2026 (Andrea: "Invoice deve essere al terzo posto, mentre fiscalità al quarto, e le banche sopra le spese"; Casa
 * non conta): Casa, Commesse, Progetti, Invoice, Fiscalità, Calendario, Rapportini, Banche, Spese, Persone e il resto.
 *
 * 06/12/2026 (docs/gestionale/menu.md): il menu laterale non segue più l'ordine dell'enum ma l'albero della mappa
 * "Funzionalità" di Manuel ([MenuMappa]); le sezioni restano le pagine, ognuna con la sua pila, e l'enum dice il loro
 * permesso, il colore e l'icona. La casa è sempre la prima sezione accesa nell'ordine dell'enum (di solito la Dashboard).
 */
enum class Sezione(val nome: String, val fondo: Long, val tratto: Long, disegno: String, val modulo: String) {
    // 09/11/2026 (design Fai, fai.md §6): voci di una parola, ognuna col suo colore. I nomi lunghi restano nei Permessi.
    // 06/12/2026 (menu.md): nella mappa di Manuel la prima voce si chiama Dashboard (era Casa).
    DASHBOARD("Dashboard", 0xFF16171B, 0xFFFFC53D, "M4 11l8-7 8 7v8a1 1 0 0 1-1 1h-4v-6H9v6H5a1 1 0 0 1-1-1z", Moduli.DASHBOARD),
    // 03/11/2026 (progetti.md §4): i progetti hanno la loro voce subito sotto, e la voce di sopra torna "Commesse".
    COMMESSE("Commesse", 0xFFFFEBD1, 0xFFB54708, "M4 8h16v11H4zM9 8V5h6v3M4 13h16", Moduli.COMMESSE),
    PROGETTI("Progetti", 0xFFFFF0E6, 0xFFC4320A, "M4 4h16v16H4zM4 15h16M12 15v5", Moduli.PROGETTI),
    // 1.8.0 (invoice.md §2): la voce si chiamava Invoice (il modulo resta fatturazione); dal 06/12/2026 (menu.md) di nuovo
    // Fatturazione, come nella mappa: è il gruppo con Fatture, Vendite, Acquisti... ([MenuMappa]).
    FATTURAZIONE("Fatturazione", 0xFFD9F4FA, 0xFF0E7090, "M6 3h12v18H6zM9 8h6M9 12h6M9 16h4", Moduli.FATTURAZIONE),
    PREVENTIVI("Preventivi", 0xFFECE7FF, 0xFF5925DC, "M7 3h7l5 5v13H7zM14 3v5h5M10 13h6M10 17h4", Moduli.PREVENTIVI),
    CLIENTI("Clienti", 0xFFDDF5E8, 0xFF067647, "M16 19v-1a4 4 0 0 0-4-4H7a4 4 0 0 0-4 4v1M9.5 10a3 3 0 1 0 0-6 3 3 0 0 0 0 6M21 19v-1a4 4 0 0 0-3-3.9M15.5 4.1a3 3 0 0 1 0 5.8", Moduli.CLIENTI),
    // 1.4.0 (servizi.md §1): i Servizi subito dopo Preventivi; un'etichetta del prezzo, fucsia (un colore che il menu non aveva).
    // Non e' un modulo del server: si vede con Preventivi, Rapportini o Fatture ([accesa]).
    // 1.8.0 (invoice.md §2): "Prodotti e servizi", nel gruppo Invoice del menu.
    SERVIZI("Prodotti e servizi", 0xFFFBE8FF, 0xFF9F1AB1, "M4 4h7.2l9.3 9.3-7.2 7.2L4 11.2zM8.5 8.5h.01", Moduli.SERVIZI),
    // 30/11/2026 (fiscalita.md): spese personali, pagamenti e tasse, dichiarazione dei redditi; ocra, un cerchio col per
    // cento (dal 03/12/2026 subito dopo Invoice). Non e' un modulo del server: si vede (e si spegne) con Banche ([accesa]).
    FISCALITA("Fiscalità", 0xFFFBEFD5, 0xFF8A5A00, "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18M9 15l6-6M9.5 9.5h.01M14.5 14.5h.01", Moduli.FISCALITA),
    ATTIVITA("Calendario", 0xFFDCE8FF, 0xFF1849A9, "M4 6h16v14H4zM4 10h16M8 3v4M16 3v4", Moduli.ATTIVITA),
    // 07/11/2026 (richiesta del titolare): le Ore non ci sono più, la voce è solo "Rapportini".
    RAPPORTINI("Rapportini", 0xFFFFF0C2, 0xFF7A5600, "M9 3h6v3H9zM7 4.5H5V21h14V4.5h-2M9 14l2 2 4-4", Moduli.RAPPORTINI),
    BANCHE("Banche", 0xFFDDF3EF, 0xFF107569, "M3 10l9-6 9 6M5 10v8M9.5 10v8M14.5 10v8M19 10v8M3 20h18", Moduli.BANCHE),
    SPESE("Spese", 0xFFFFE4DE, 0xFFB93815, "M6 3h12v18l-3-2-3 2-3-2-3 2zM9 8h6M9 12h6M9 16h3", Moduli.SPESE),
    // Fase 6 (fase6.md §12): Persone dopo Spese (dal 03/12/2026 Banche sta sopra le Spese), Mezzi dopo Ticket, Collaboratori dopo Mezzi.
    PERSONE("Persone", 0xFFFCE7F6, 0xFFC11574, "M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8M5 20a7 7 0 0 1 14 0", Moduli.PERSONE),
    DOCUMENTI("Documenti", 0xFFEAECF0, 0xFF344054, "M3 6h6l2 2h10v11H3z", Moduli.DOCUMENTI),
    // 1.5.0 (modelli.md): i modelli dei documenti coi loro codici, subito dopo Documenti; un foglio col riquadro, viola.
    // Non e' un modulo del server: si vede con una delle parti che creano documenti ([accesa]).
    MODELLI("Modelli", 0xFFF5E8FB, 0xFF7E22A8, "M6 3h9l3 3v15H6zM9 8h6M9 12h6v5H9z", Moduli.MODELLI),
    TICKET("Ticket", 0xFFE0E7FF, 0xFF3538CD, "M14.7 6.3a4 4 0 0 0-5.4 5.4L4 17l3 3 5.3-5.3a4 4 0 0 0 5.4-5.4l-2.5 2.5-2.5-.5-.5-2.5z", Moduli.TICKET),
    MEZZI("Mezzi", 0xFFF4EBDD, 0xFF8A5A12, "M3 7h11v9H3zM14 10h4l3 3v3h-7M7 19a2 2 0 1 0 0-4 2 2 0 0 0 0 4M17 19a2 2 0 1 0 0-4 2 2 0 0 0 0 4", Moduli.MEZZI),
    // Fase 7 (fase7.md §12): dopo Mezzi, prima di Collaboratori.
    COMUNICAZIONI("WhatsApp", 0xFFDCF8E7, 0xFF087443, "M21 11.5a8.5 8.5 0 0 1-12.4 7.6L3 21l1.9-5.4A8.5 8.5 0 1 1 21 11.5z", Moduli.COMUNICAZIONI),
    PORTALE("Portale clienti", 0xFFE0F2FE, 0xFF026AA2, "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18M3 12h18M12 3a14 14 0 0 1 0 18M12 3a14 14 0 0 0 0 18", Moduli.PORTALE),
    COLLABORATORI("Collaboratori", 0xFFEAF8D7, 0xFF3B7C0F, "M10 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8M3 20a7 7 0 0 1 12-4.9M19 14v6M16 17h6", Moduli.COLLABORATORI),
    // Fase 8 (fase8.md §15): 17 Integrazioni (la spina) dopo Collaboratori.
    INTEGRAZIONI("Integrazioni", 0xFFF2F4F7, 0xFF475467, "M9 3v5M15 3v5M6 8h12v3a6 6 0 0 1-12 0zM12 17v4", Moduli.INTEGRAZIONI),
    AMMINISTRAZIONE("Impostazioni", 0xFFF2F4F7, 0xFF16171B, "M4 7h10M18 7h2M4 17h4M12 17h8M16 5v4M10 15v4", Moduli.AMMINISTRAZIONE),
    ;

    val icona: ImageVector = Icone.voce(name, disegno)

    /**
     * La voce c'e' nel menu: il ruolo vede il suo modulo e la funzione e' accesa. Servizi (1.4.0) non ha un modulo suo: c'e'
     * se il ruolo vede Preventivi, Rapportini o Fatture e almeno una di quelle funzioni e' accesa.
     */
    fun accesa(p: Permessi, spente: Collection<String>): Boolean =
        when (this) {
            SERVIZI -> Moduli.CHI_VEDE_SERVIZI.any { p.vede(it) && it !in spente }
            MODELLI -> Moduli.CHI_VEDE_MODELLI.any { p.vede(it) && it !in spente }
            // La Fiscalità non ha un permesso suo: c'è per chi vede Banche (e i soldi), finché la funzione Banche è accesa.
            FISCALITA -> p.vedeFiscalita && Moduli.BANCHE !in spente
            else -> p.vede(modulo) && modulo !in spente
        }

    /** Il ruolo puo' aprire le pagine della voce (senza guardare le funzioni spente). */
    fun vista(p: Permessi): Boolean = when (this) { SERVIZI -> p.vedeServizi; MODELLI -> p.vedeModelli; FISCALITA -> p.vedeFiscalita; else -> p.vede(modulo) }
}

/** Il colore e l'icona di una voce del menu o di un gruppo (design Fai, fai.md §6). */
class AspettoVoce(val fondo: Long, val tratto: Long, val icona: ImageVector) {
    companion object {
        fun di(s: Sezione) = AspettoVoce(s.fondo, s.tratto, s.icona)

        // 06/12/2026 (menu.md): le voci nuove della mappa, come sul computer (pc/ui/regole-casa.js, VOCI_FAI). Previdenza,
        // rossa, l'ombrello. (Altro, coi quattro quadrati, non c'è più dall'08/12/2026: vendite.md §3.)
        val PREVIDENZA by lazy { AspettoVoce(0xFFFEE4E2, 0xFFB42318, Icone.voce("PREVIDENZA", "M3 12a9 9 0 0 1 18 0zM12 12v6.5a2.5 2.5 0 0 1-5 0")) }
    }
}

/**
 * Una voce del menu laterale della mappa: una pagina ([sezione], con la sua [rotta]) o un gruppo a tendina ([sotto]).
 *
 * [chiave] è unica in tutto l'albero e uguale al computer (pc/ui/regole.js, MENU_MAPPA): "menu-<chiave>" è il bersaglio
 * della visita. [modulo] = il permesso che serve per vedere la voce, con le regole di [Sezione.accesa] (soldi, Servizi,
 * Modelli, Fiscalità, funzioni spente). [rotta] = la pagina messa da sola nella pila della sezione (null = la sua prima
 * pagina). [wip] = la pagina c'è solo come "Work in Progress" (rotta "wip/<chiave>"). [parteFiscalita] e [segmentoBanche]:
 * la parte della pagina di Fiscalità o di Banche su cui la voce la apre (le due Banche della mappa).
 */
data class VoceMappa(
    val chiave: String,
    val nome: String,
    val modulo: String = "",
    val sezione: Sezione? = null,
    val rotta: String? = null,
    val wip: Boolean = false,
    val aspetto: AspettoVoce? = null,
    val sotto: List<VoceMappa> = emptyList(),
    val parteFiscalita: ParteFiscalita? = null,
    val segmentoBanche: SegmentoBanche? = null,
    /** Dopo una riga, come sul computer (Altro sta un po' a parte). */
    val staccata: Boolean = false,
) {
    val gruppo: Boolean get() = sotto.isNotEmpty()

    /**
     * La rotta da aprire: i Preventivi di Fatturazione (riepilogo ed elenco, come in Invoice) vogliono anche i soldi, come
     * le fatture; senza, la pagina dei preventivi di sempre.
     */
    fun rottaPer(p: Permessi): String? = if (chiave == "preventivi" && !p.costi) null else rotta

    /**
     * Il numerino lo porta solo la voce che è la pagina del suo modulo, non le altre pagine dello stesso permesso (Vendite,
     * Acquisti, i Conti bancari): come sul computer (numeroVoce). Dall'08/12/2026 (vendite.md §3) quello della fatturazione
     * (i clienti con qualcosa da fatturare) sta su Parcelle pro-forma, dove si prepara la parcella (era su Fatture).
     */
    val conNumerino: Boolean get() = sezione != null && !wip && (chiave == modulo || (chiave == "proforma" && modulo == Moduli.FATTURAZIONE))
}

/**
 * 06/12/2026 (Andrea, con la mappa "Funzionalità" di Manuel: "Ora questa deve [essere] la disposizione del menù laterale,
 * e tutte le voci che per ora non esistono devono essere presenti, ma se cliccate devono mostrare solo Work in Progress;
 * per tutto quello che c'è ora nell'app ma che non c'è nella foto mettilo dentro ad una Tab [...] chiamata Altro").
 * docs/gestionale/menu.md. Il menu laterale è quest'albero, uguale al computer (pc/ui/regole.js, MENU_MAPPA): voci sole e
 * gruppi a tendina; un gruppo apre e chiude le sue voci e basta (1.8.3), le pagine si aprono dalle voci. Casi condivisi
 * col computer: pc/prove/casi-menu.json (MenuTest). Prende il posto del gruppo Invoice della 1.8.0-1.8.3 (VoceInvoice).
 */
object MenuMappa {
    private fun voce(chiave: String, nome: String, s: Sezione, rotta: String? = null, modulo: String = s.modulo, aspetto: AspettoVoce? = null,
        parte: ParteFiscalita? = null, banche: SegmentoBanche? = null) =
        VoceMappa(chiave, nome, modulo, s, rotta, aspetto = aspetto, parteFiscalita = parte, segmentoBanche = banche)

    /** Una voce che non c'è ancora: si vede col permesso [modulo] della sezione [s] e apre "wip/<chiave>". */
    private fun wip(chiave: String, nome: String, s: Sezione, aspetto: AspettoVoce? = null) =
        VoceMappa(chiave, nome, s.modulo, s, "wip/$chiave", wip = true, aspetto = aspetto)

    private fun gruppo(chiave: String, nome: String, aspetto: AspettoVoce, vararg sotto: VoceMappa, staccata: Boolean = false) =
        VoceMappa(chiave, nome, aspetto = aspetto, sotto = sotto.toList(), staccata = staccata)

    val ALBERO: List<VoceMappa> by lazy {
        listOf(
            voce("dashboard", "Dashboard", Sezione.DASHBOARD, aspetto = AspettoVoce.di(Sezione.DASHBOARD)),
            // 1.8.0-1.8.3: era Invoice (il modulo e i permessi restano "fatturazione"). Dall'08/12/2026 (vendite.md §3, i punti
            // di Manuel) la pagina Fatture non c'è più, né Fatturazione › Fiscalità; Clienti e fornitori viene da Altro.
            gruppo(
                "fatturazione", "Fatturazione", AspettoVoce.di(Sezione.FATTURAZIONE),
                voce("vendite", "Vendite", Sezione.FATTURAZIONE, "invoice/vendite"),
                voce("proforma", "Parcelle pro-forma", Sezione.FATTURAZIONE, "invoice/proforma"),
                voce("preventivi", "Preventivi", Sezione.PREVENTIVI, "invoice/preventivi"),
                voce("acquisti", "Acquisti", Sezione.FATTURAZIONE, "invoice/acquisti"),
                voce("spese", "Spese", Sezione.SPESE),
                voce("clienti", "Clienti e fornitori", Sezione.CLIENTI),
            ),
            // Era Project management (06/12); dall'08/12 Lavoro, anche coi Ticket. La chiave resta "gestione" (menu-gestione).
            gruppo(
                "gestione", "Lavoro", AspettoVoce.di(Sezione.COMMESSE),
                voce("commesse", "Commesse", Sezione.COMMESSE),
                voce("progetti", "Progetti", Sezione.PROGETTI),
                voce("servizi", "Prodotti e servizi", Sezione.SERVIZI),
                voce("rapportini", "Rapportini", Sezione.RAPPORTINI),
                voce("ticket", "Ticket", Sezione.TICKET),
            ),
            // Le parti della pagina di Fiscalità; Banche apre la pagina delle banche sullo Scadenziario (la gestione).
            gruppo(
                "fiscalita", "Fiscalità", AspettoVoce.di(Sezione.FISCALITA),
                voce("spese-personali", "Spese personali", Sezione.FISCALITA, parte = ParteFiscalita.SPESE),
                voce("tasse", "Pagamenti", Sezione.FISCALITA, parte = ParteFiscalita.TASSE),
                voce("banche", "Banche", Sezione.BANCHE, banche = SegmentoBanche.SCADENZIARIO),
                voce("dichiarazione", "Dichiarazioni dei redditi", Sezione.FISCALITA, parte = ParteFiscalita.DICHIARAZIONE),
            ),
            // Scadenze apre il calendario di sempre (la voce Calendario fino alla 1.8.3).
            gruppo("calendario", "Calendario", AspettoVoce.di(Sezione.ATTIVITA), voce("scadenze", "Scadenze", Sezione.ATTIVITA)),
            // Documenti partita IVA e Immobili sono cose del titolare: si vedono con Fiscalità (Banche e i soldi). L'archivio
            // dei documenti (il Documenti di Altro) col suo permesso.
            gruppo(
                "documentale", "Documenti", AspettoVoce.di(Sezione.DOCUMENTI),
                wip("partita-iva", "Documenti partita IVA", Sezione.FISCALITA),
                wip("immobili", "Immobili", Sezione.FISCALITA),
                voce("documenti", "Archivio documenti", Sezione.DOCUMENTI),
            ),
            wip("previdenza", "Previdenza", Sezione.FISCALITA, AspettoVoce.PREVIDENZA),
            // La pagina delle impostazioni dello studio è la prima voce ("Studio e utenti", dove dall'08/12 c'è anche Impostazioni
            // fatture). WhatsApp e Portale clienti (erano in Altro) dopo Integrazioni (Andrea, 08/12). Conti bancari = la
            // configurazione dei conti (era la seconda "Banche"): la gestione sta in Fiscalità › Banche.
            gruppo(
                "impostazioni", "Impostazioni", AspettoVoce.di(Sezione.AMMINISTRAZIONE),
                voce("studio", "Studio e utenti", Sezione.AMMINISTRAZIONE),
                voce("persone", "Persone", Sezione.PERSONE),
                voce("modelli", "Modelli", Sezione.MODELLI),
                voce("mezzi", "Mezzi", Sezione.MEZZI),
                voce("collaboratori", "Collaboratori", Sezione.COLLABORATORI),
                voce("integrazioni", "Integrazioni", Sezione.INTEGRAZIONI),
                voce("comunicazioni", "WhatsApp", Sezione.COMUNICAZIONI),
                voce("portale", "Portale clienti", Sezione.PORTALE),
                voce("conti", "Conti bancari", Sezione.BANCHE, banche = SegmentoBanche.CONTI),
            ),
        )
    }

    /** La voce dell'albero con questa chiave (anche un gruppo), o null. */
    fun voce(chiave: String): VoceMappa? = ALBERO.firstNotNullOfOrNull { v -> if (v.chiave == chiave) v else v.sotto.firstOrNull { it.chiave == chiave } }

    /** Il gruppo che contiene la voce ("" se è una voce sola o non c'è). */
    fun gruppoDi(chiave: String): String = ALBERO.firstOrNull { g -> g.sotto.any { it.chiave == chiave } }?.chiave.orEmpty()

    /**
     * Il menu dai moduli delle voci che si vedono ([moduli]: i [Sezione.modulo] delle sezioni accese, dopo permessi e
     * funzioni spente): l'albero senza le voci dei moduli che non si vedono e senza i gruppi rimasti vuoti. Per l'esterno
     * Collaboratori è "La tua scheda" e le voci Work in Progress non ci sono.
     */
    fun menu(moduli: Set<String>, esterno: Boolean): List<VoceMappa> {
        fun si(v: VoceMappa) = v.modulo in moduli && !(esterno && v.wip)
        fun nome(v: VoceMappa) = if (esterno && v.modulo == Moduli.COLLABORATORI) v.copy(nome = "La tua scheda") else v
        return ALBERO.mapNotNull { v ->
            if (!v.gruppo) v.takeIf(::si)?.let(::nome)
            else v.sotto.filter(::si).map(::nome).takeIf { it.isNotEmpty() }?.let { v.copy(sotto = it) }
        }
    }

    /** Il menu dalle sezioni accese (quelle di [vociMenu] in MainActivity). */
    fun menu(voci: Collection<Sezione>, esterno: Boolean): List<VoceMappa> = menu(voci.map { it.modulo }.toSet(), esterno)

    /** I gruppi aperti quando il menu si apre: solo quello della pagina aperta (nessuno se la pagina è una voce sola). */
    fun apertiDi(attiva: String): Set<String> = setOf(gruppoDi(attiva)).filter { it.isNotEmpty() }.toSet()

    /**
     * Un gruppo si accende quando è chiuso e la pagina aperta è sua (nascosta lì dentro, come Invoice nella 1.8.3); aperto
     * no: si accende la sua voce.
     */
    fun gruppoAcceso(g: VoceMappa, attiva: String, aperto: Boolean): Boolean = !aperto && g.sotto.any { it.chiave == attiva }

    /** Il numerino della testata di un gruppo: chiuso la somma di quelli delle sue voci, aperto niente (lo porta ognuna). */
    fun numeroGruppo(numeriVoci: List<Int>, aperto: Boolean): Int = if (aperto) 0 else numeriVoci.sum()

    /** Una riga per voce, come nei casi condivisi: "Nome", o "Nome › voce · voce" per un gruppo. */
    fun righe(menu: List<VoceMappa>): List<String> = menu.map { v -> v.nome + if (v.gruppo) " › " + v.sotto.joinToString(" · ") { it.nome } else "" }

    /**
     * La chiave della voce della pagina aperta, come voceAttiva del computer: dalla sezione, dalla sua pila (la prima
     * pagina dice la voce del menu da cui si è partiti: "invoice/vendite", "wip/previdenza"; altrimenti la pagina in cima
     * dice la sezione, con [sezioneDiRotta]) e, per Fiscalità e Banche, dalla parte che la pagina mostra ([parte],
     * [segmento]: le schede in cima alla pagina, che si cambiano anche lì). "" = nessuna voce.
     */
    fun attiva(sezione: Sezione, pila: List<String>, parte: ParteFiscalita, segmento: SegmentoBanche): String {
        val prima = pila.firstOrNull()
        if (prima != null && prima.startsWith("wip/")) return prima.removePrefix("wip/").takeIf { voce(it)?.wip == true }.orEmpty()
        if (prima != null && prima.startsWith("invoice/")) {
            ALBERO.flatMap { it.sotto }.firstOrNull { it.rotta != null && prima.startsWith(it.rotta) }?.let { return it.chiave }
        }
        return when (val s = sezioneDiRotta(pila.lastOrNull(), sezione)) {
            Sezione.FISCALITA -> voce("fiscalita")!!.sotto.first { it.parteFiscalita == parte }.chiave
            Sezione.BANCHE -> if (segmento == SegmentoBanche.CONTI) "conti" else "banche"
            // La prima voce della sezione, nell'ordine dell'albero: Vendite per la fatturazione, Studio e utenti, Scadenze...
            else -> ALBERO.flatMap { if (it.gruppo) it.sotto else listOf(it) }
                .firstOrNull { it.sezione == s && !it.wip && it.parteFiscalita == null && it.segmentoBanche == null }?.chiave.orEmpty()
        }
    }
}

/** I segmenti della sezione Rapportini, come sul computer. */
/** I segmenti dei rapportini (06/11/2026): Tutti | Da inviare | Da fatturare. */
enum class Quali { TUTTI, INVIARE, FATTURARE }

/** Il filtro della sezione Rapportini. Mese null = tutti i mesi. */
data class FiltroRapportini(
    val mese: YearMonth? = YearMonth.now(),
    val quali: Quali = Quali.TUTTI,
    val idCliente: String? = null,
    val idCommessa: String? = null,
    val testo: String = "",
    /** Solo i lavori di prima di questo giorno (dalla Dashboard: "da inviare da più di una settimana"). */
    val a: java.time.LocalDate? = null,
)

/**
 * Quello che le schermate sanno fare per spostarsi. Le rotte sono stringhe:
 * "commessa/26ST002", "cliente/C001", "amm/utenti", "invio/rapportino/W-…".
 */
class Navigatore(
    private val onVai: (String) -> Unit,
    private val onIndietro: () -> Unit,
    private val onSezione: (Sezione, FiltroRapportini?) -> Unit,
    private val onApriRapportino: (String, Boolean) -> Unit,
    private val onNuovoRapportino: (LocalDate, String?, String?) -> Unit,
    private val onFirmaPreventivo: (String) -> Unit = {},
    private val onRapportinoDaTicket: (eu.stgm.wisper.rapportino.Rapportino) -> Unit = {},
    private val onNuovoRapportinoProgetto: (String) -> Unit = {},
    /**
     * 1.8.0: una sezione aperta direttamente su una sua pagina (le voci del menu con una rotta, i collegamenti "invoice").
     * Dall'08/12/2026 anche con più pagine nella pila (Vendite e sopra l'anteprima di una fattura, Parcelle pro-forma e
     * sopra la parcella appena preparata), così Indietro torna alla pagina di sotto.
     */
    private val onApriPila: (Sezione, List<String>) -> Unit = { _, _ -> },
    /** 08/12/2026 (vendite.md §4.1): Modifica (la matita) di un rapportino aperto: l'editor, coi suoi lavori. */
    private val onModificaRapportino: (String, Boolean) -> Unit = { _, _ -> },
) {
    fun vai(rotta: String) = onVai(rotta)
    fun indietro() = onIndietro()

    /** Va alla sezione [s] con la sola pagina [rotta] nella pila (una voce del menu: Vendite, una Work in Progress...). */
    fun apriIn(s: Sezione, rotta: String) = onApriPila(s, listOf(rotta))

    /** Va alla sezione [s] con queste pagine nella pila, l'ultima in vista ("invoice/vendite", "anteprima/fattura/12"). */
    fun apriPila(s: Sezione, rotte: List<String>) = onApriPila(s, rotte)

    /** L'editor del rapportino del lavoro [idLocale] (Modifica, la matita); con [lavoro] anche quel lavoro scelto. */
    fun modificaRapportino(idLocale: String, lavoro: Boolean = false) = onModificaRapportino(idLocale, lavoro)

    /** Va a una sezione dalla sua prima pagina; per Rapportini si può dare il filtro. */
    fun sezione(s: Sezione, filtro: FiltroRapportini? = null) = onSezione(s, filtro)

    /**
     * Il rapportino del lavoro [idLocale] (06/11/2026). Dall'08/12/2026 (vendite.md §4.1) si apre la sua pagina con le
     * azioni (Invia, Modifica, PDF, Segna da inviare, Avviso di parcella); l'editor si apre da Modifica. Con [lavoro]
     * (l'elenco dei Rapportini) la pagina mostra anche quel lavoro, se il rapportino ne ha piu' d'uno.
     */
    fun apriRapportino(idLocale: String, lavoro: Boolean = false) = onApriRapportino(idLocale, lavoro)

    /** Un rapportino nuovo, già col cliente e la commessa quando si parte da una commessa. */
    fun nuovoRapportino(giorno: LocalDate = LocalDate.now(), idCliente: String? = null, idCommessa: String? = null) =
        onNuovoRapportino(giorno, idCliente, idCommessa)

    /** Un rapportino nuovo dalla scheda di un progetto: cliente, commessa e progetto già messi (progetti.md §4.4). */
    fun nuovoRapportinoProgetto(idProgetto: String) = onNuovoRapportinoProgetto(idProgetto)

    /** La firma del cliente per accettare un preventivo, a tutto schermo come quella del rapportino. */
    fun firmaPreventivo(id: String) = onFirmaPreventivo(id)

    /** Fase 5: il rapportino di sempre già compilato dal ticket, aperto al passo 2 (fase5.md §3.3). */
    fun rapportinoDaTicket(r: eu.stgm.wisper.rapportino.Rapportino) = onRapportinoDaTicket(r)
}

/** Le rotte "compito" (moduli, invio): a tutto schermo, niente menu, si esce con la ×. */
fun rottaCompito(rotta: String?): Boolean =
    rotta != null && (rotta.startsWith("invio/") || rotta.startsWith("commessa-modifica/") || rotta.startsWith("commessa-nuova") ||
        rotta.startsWith("progetto-nuovo") || rotta.startsWith("progetto-modifica/") ||
        rotta.startsWith("cliente-modifica/") || rotta.startsWith("cliente-nuovo") || rotta.startsWith("fornitore-nuovo") ||
        rotta.startsWith("preventivo-modifica/") || rotta.startsWith("preventivo-nuovo") ||
        // 1.4.0: la scheda di un servizio (nuovo o da cambiare).
        rotta.startsWith("servizio-nuovo") || rotta.startsWith("servizio/") ||
        rotta.startsWith("attivita-modifica/") || rotta.startsWith("attivita-nuova") ||
        rotta.startsWith("spesa-nuova") || rotta.startsWith("spesa/") || rotta.startsWith("spesa-veloce") ||
        rotta.startsWith("trasferta-nuova") || rotta.startsWith("trasferta/") || rotta.startsWith("amm/veicolo") ||
        // Fase 5: i moduli di ticket, contratti, documenti, scadenze e lettere.
        rotta.startsWith("ticket-nuovo") || rotta.startsWith("ticket-modifica/") || rotta.startsWith("contratto-ca-nuovo") ||
        rotta.startsWith("contratto-ca-modifica/") || rotta.startsWith("documento-nuovo") || rotta.startsWith("scadenza-nuova") ||
        rotta.startsWith("lettera-nuova") ||
        // Fase 6: i moduli di persone, assenze, DPI, guasti, mezzi, strumenti, collaboratori e incarichi.
        rotta.startsWith("persona-nuova") || rotta.startsWith("persona-modifica/") || rotta.startsWith("assenza-nuova") ||
        rotta.startsWith("dpi-consegna/") || rotta.startsWith("guasto-nuovo/") || rotta.startsWith("mezzo-nuovo") ||
        rotta.startsWith("strumento-nuovo") || rotta.startsWith("incarico-nuovo/") || rotta.startsWith("incarico-lettera/") ||
        rotta.startsWith("collaboratore-nuovo") ||
        // Fase 8: l'importazione di clienti e fornitori, a passi come il rapportino.
        rotta.startsWith("amm/importa-clienti") ||
        // 30/11/2026 (scadenziario.md): il modulo di una voce di Spese ed entrate (nuova o da cambiare).
        rotta.startsWith("banche-voce-nuova") || rotta.startsWith("banche-voce-modifica/") ||
        // 30/11/2026 (fiscalita.md): il modulo di una spesa personale o di un pagamento (nuovo o da cambiare).
        rotta.startsWith("fiscalita-voce-nuova") || rotta.startsWith("fiscalita-voce-modifica/") ||
        // 08/12/2026 (vendite.md §4.3): Nuova parcella pro-forma, la scelta dei rapportini a tutto schermo.
        rotta.startsWith("proforma-nuova"))

/** La sezione di una pagina interna: dice il nome piccolo accanto a "indietro" e il permesso che serve. */
fun sezioneDiRotta(rotta: String?, base: Sezione): Sezione = when {
    rotta == null -> base
    rotta == "amm/app" -> base
    // Fase 8: le pagine di Tu (notifiche, aspetto) sono di tutti, dalla voce in cui si è.
    rotta.startsWith("tu/") -> base
    rotta == "tutto" -> Sezione.DASHBOARD
    rotta.startsWith("integrazion") -> Sezione.INTEGRAZIONI
    // 06/12/2026 (menu.md): una pagina Work in Progress si vede col permesso della sua voce.
    rotta.startsWith("wip/") -> MenuMappa.voce(rotta.removePrefix("wip/"))?.takeIf { it.wip }?.sezione ?: base
    // 1.8.0 (invoice.md §2): le pagine di Invoice; i Preventivi col permesso dei preventivi. Dall'08/12/2026 (vendite.md §3)
    // le Impostazioni fatture sono una riga di Studio e utenti.
    rotta == "invoice/preventivi" -> Sezione.PREVENTIVI
    rotta == "invoice/impostazioni" -> Sezione.AMMINISTRAZIONE
    rotta.startsWith("invoice/") -> Sezione.FATTURAZIONE
    // 08/12/2026 (vendite.md §4, §6): l'anteprima di un documento, Nuova parcella pro-forma, l'invio della pro-forma, la
    // pagina di un rapportino.
    rotta.startsWith("anteprima/preventivo") -> Sezione.PREVENTIVI
    rotta.startsWith("anteprima/") || rotta.startsWith("proforma-nuova") || rotta.startsWith("invio/proforma/") -> Sezione.FATTURAZIONE
    rotta.startsWith("rapportino-aperto/") -> Sezione.RAPPORTINI
    rotta.startsWith("client") || rotta.startsWith("fornitor") || rotta.startsWith("soggett") -> Sezione.CLIENTI
    rotta.startsWith("commess") -> Sezione.COMMESSE
    rotta.startsWith("progett") -> Sezione.PROGETTI
    rotta.startsWith("preventiv") || rotta == "contratti" || rotta.startsWith("invio/preventivo") -> Sezione.PREVENTIVI
    // 1.5.0: la pagina di un modello ("modelli/RAP-01"); i testi dei modelli ("modello-testi") restano dei Documenti.
    rotta.startsWith("modelli/") -> Sezione.MODELLI
    // 1.4.0: il listino sono i Servizi (anche la rotta "listino" rimasta in una pila di prima).
    rotta.startsWith("servizi") || rotta == "listino" -> Sezione.SERVIZI
    rotta.startsWith("attivita") || rotta.startsWith("calendario") -> Sezione.ATTIVITA
    rotta.startsWith("ore-") -> Sezione.RAPPORTINI
    rotta.startsWith("spes") || rotta.startsWith("trasfert") -> Sezione.SPESE
    // Fase 4: fatture, ricevute, importazione; banche e situazione.
    rotta.startsWith("fattur") || rotta.startsWith("ricevut") -> Sezione.FATTURAZIONE
    rotta.startsWith("banche") -> Sezione.BANCHE
    // 30/11/2026 (fiscalita.md): le schede e i moduli di spese personali, pagamenti e tasse, e la dichiarazione dei redditi.
    rotta.startsWith("fiscalita") -> Sezione.FISCALITA
    // Fase 5: ticket, impianti e contratti di assistenza; documenti, scadenze, lettere e testi dei modelli.
    rotta.startsWith("ticket") || rotta.startsWith("impianto/") || rotta.startsWith("contratto-ca") -> Sezione.TICKET
    rotta.startsWith("document") || rotta.startsWith("scadenz") || rotta.startsWith("lettera") || rotta.startsWith("modello-testi") -> Sezione.DOCUMENTI
    // Fase 6: persone e assenze; mezzi, strumenti e guasti; collaboratori e incarichi.
    rotta.startsWith("persona") || rotta.startsWith("assenza") || rotta.startsWith("accessi-riservati") || rotta.startsWith("dpi-") -> Sezione.PERSONE
    rotta.startsWith("mezz") || rotta.startsWith("strumento") || rotta.startsWith("guasto") -> Sezione.MEZZI
    rotta.startsWith("collaborator") || rotta.startsWith("incaric") -> Sezione.COLLABORATORI
    // Fase 7: comunicazioni e modelli; il portale, i suoi clienti e i file arrivati.
    rotta.startsWith("comunicazion") || rotta.startsWith("modello-messaggio") -> Sezione.COMUNICAZIONI
    rotta.startsWith("portale") || rotta.startsWith("caricamento") -> Sezione.PORTALE
    rotta == "amm/categorie" || rotta == "amm/spazio" -> Sezione.AMMINISTRAZIONE
    rotta.startsWith("amm/") -> Sezione.AMMINISTRAZIONE
    else -> base
}

// ---------------------------------------------------------------------------------- guscio

/**
 * Quello che la testata di una pagina deve sapere: se è di primo livello (Menu)
 * o interna (indietro + nome della sezione), e cosa aprono Menu e il cerchio.
 */
class Guscio(
    val primoLivello: Boolean,
    val sezione: Sezione,
    val utente: Utente,
    val apriMenu: () -> Unit,
    val apriTu: () -> Unit,
    /** Fase 7 (§3.16): le notifiche nuove e la campanella che le apre (null: chi non vede le comunicazioni). */
    val notifiche: Int = 0,
    val apriNotifiche: (() -> Unit)? = null,
)

val LocalGuscio = staticCompositionLocalOf<Guscio?> { null }

/** I permessi di chi è entrato: voci, pulsanti e importi si mostrano secondo questi. */
val LocalPermessi = staticCompositionLocalOf { Permessi.TUTTO }

/** Il nome del titolare, per "Chiedi a Manuel". */
val LocalTitolare = staticCompositionLocalOf { "" }

/** Il pulsante Menu con la parola: il menu nascosto si scopre di meno, la parola aiuta. */
@Composable
fun PulsanteMenu(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = W.colori
    Row(
        modifier.height(48.dp).clip(RoundedCornerShape(24.dp)).background(c.scheda)
            .clickable(onClick = onClick)
            .semantics { contentDescription = "Apri il menu"; role = Role.Button }
            .padding(start = 14.dp, end = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icone.menu, null, tint = c.testo, modifier = Modifier.size(22.dp))
        Text("Menu", style = Testi.pulsanteSecondario, color = c.testo)
    }
}

/** Il cerchio con le iniziali di una persona: nero nel chiaro, chiaro nello scuro (fai.md §8). */
@Composable
fun CerchioPersona(iniziali: String, dimensione: Dp = 40.dp, modifier: Modifier = Modifier) {
    val c = W.colori
    Box(modifier.size(dimensione).clip(CircleShape).background(c.testo), contentAlignment = Alignment.Center) {
        Text(
            iniziali, style = Testi.forte.copy(fontSize = (dimensione.value * 0.35f).coerceIn(11f, 18f).sp),
            color = c.foglio, maxLines = 1,
        )
    }
}

/** Fase 7 (§12): la campanella accanto al cerchio, col numero delle notifiche nuove. */
@Composable
internal fun Campanella(g: Guscio) {
    val apri = g.apriNotifiche ?: return
    val c = W.colori
    Box(
        Modifier.size(48.dp)
            .semantics(mergeDescendants = true) { contentDescription = if (g.notifiche > 0) "Notifiche: ${g.notifiche} nuove" else "Notifiche"; role = Role.Button }
            .bersaglio("campanella"),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(c.scheda).clickable(onClick = apri), contentAlignment = Alignment.Center) {
            Icon(Icone.campanella, null, tint = c.testo, modifier = Modifier.size(20.dp))
        }
        if (g.notifiche > 0) {
            Box(
                Modifier.align(Alignment.TopEnd).widthIn(min = 20.dp).height(20.dp).clip(RoundedCornerShape(10.dp)).background(c.testo).padding(horizontal = 5.dp),
                contentAlignment = Alignment.Center,
            ) { Text(if (g.notifiche > 99) "99" else "${g.notifiche}", style = Testi.pillola.copy(fontWeight = FontWeight.ExtraBold), color = c.foglio, maxLines = 1) }
        }
    }
}

/** Il cerchio in alto a destra: apre il foglio "Tu". */
@Composable
internal fun CerchioTu(g: Guscio) {
    Box(
        Modifier.size(48.dp).clip(CircleShape).clickable(onClick = g.apriTu)
            .semantics { contentDescription = "${g.utente.nome.ifBlank { "Tu" }}: password ed esci"; role = Role.Button },
        contentAlignment = Alignment.Center,
    ) { CerchioPersona(g.utente.iniziali, 48.dp) }
}

/**
 * La testata delle pagine di primo livello: Menu a sinistra, le azioni e il
 * cerchio con le iniziali a destra.
 */
@Composable
fun TestataMenu(azioni: @Composable RowScope.() -> Unit = {}) {
    val g = LocalGuscio.current
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (g != null) PulsanteMenu(g.apriMenu, Modifier.bersaglio("menu"))
        Spacer(Modifier.weight(1f))
        azioni()
        if (g != null) { Campanella(g); CerchioTu(g) }
    }
}

/**
 * La testata delle pagine interne: indietro, il nome della sezione in piccolo,
 * le azioni e il cerchio. Una pagina interna aperta come prima pagina della sua
 * sezione (le Commesse dal menu) mette Menu al posto di indietro.
 */
@Composable
fun TestataInterna(onIndietro: () -> Unit, azioni: @Composable RowScope.() -> Unit = {}) {
    val g = LocalGuscio.current
    if (g?.primoLivello == true) {
        TestataMenu(azioni)
        return
    }
    val c = W.colori
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PulsanteTondo(Icone.indietro, "Indietro", onIndietro)
        // 06/11/2026: il nome prende tutto lo spazio libero fino alle azioni; i puntini solo se davvero non ci sta
        // (prima due pesi a meta' tagliavano "Amministrazione" con lo spazio vuoto accanto).
        if (g != null) {
            Text(
                g.sezione.nome, style = Testi.piccolo.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.26.sp), color = c.tenue,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
        } else Spacer(Modifier.weight(1f))
        azioni()
        if (g != null) { Campanella(g); CerchioTu(g) }
    }
}

/**
 * Il bordo sinistro da cui, scorrendo verso destra, si apre il menu. Con la
 * navigazione a gesti il bordo è dell'indietro di Android: il pulsante Menu resta
 * la strada principale.
 */
@Composable
fun BordoMenu(onApri: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier.fillMaxHeight().width(16.dp).pointerInput(Unit) {
            var tratto = 0f
            detectHorizontalDragGestures(
                onDragStart = { tratto = 0f },
                onHorizontalDrag = { cambio, dx -> tratto += dx; if (tratto > 0) cambio.consume() },
                onDragEnd = { if (tratto > 50.dp.toPx()) onApri() },
            )
        },
    )
}

// ---------------------------------------------------------------------------------- il menu laterale

/**
 * Il contenuto del menu (prototipo, .cassetto): chi è entrato, le voci che il ruolo vede, i numerini gialli, lo stato del
 * collegamento ed Esci.
 *
 * 06/12/2026 (docs/gestionale/menu.md): le voci sono l'albero della mappa di Manuel ([MenuMappa]), voci sole e gruppi a
 * tendina. Un gruppo è un pulsante con la freccia a destra (giù chiuso, su aperto; 1.8.3, Andrea: "quando clicchi questa
 * voce non si deve aprire subito una pagina, ma si deve aprire solamente il menù"): un tocco apre e chiude le sue voci e
 * basta, il cassetto resta aperto e gli altri gruppi restano come sono. Il menu si apre con aperto solo il gruppo della
 * pagina aperta.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun CassettoMenu(
    utente: Utente,
    voci: List<Sezione>,
    /** La chiave della voce della pagina aperta ([MenuMappa.attiva]; "" = nessuna). */
    attiva: String,
    /** I numerini gialli per sezione: Fatturazione (clienti da fatturare), Ticket (da prendere), Documenti (da approvare)... */
    numeri: Map<Sezione, Int>,
    collegato: Boolean,
    statoCollegamento: String,
    onVoce: (VoceMappa) -> Unit,
    onRiprova: () -> Unit,
    onEsci: () -> Unit,
    onChiudi: () -> Unit,
    /** Fase 6: per l'esterno il nome del suo collaboratore (la pillola "Esterno · …" e la voce "La tua scheda"). */
    esterno: String = "",
    /** Collega un computer col QR (collega-qr.md §7); null = la voce non c'è (la visita guidata). */
    onCollega: (() -> Unit)? = null,
    /** Cresce ogni volta che il menu si è richiuso del tutto: alla prossima apertura i gruppi tornano come dice la pagina. */
    giro: Int = 0,
) {
    val c = W.colori
    val menu = MenuMappa.menu(voci, esterno.isNotBlank())
    // I gruppi aperti coi tocchi ("fiscalita,altro"); null = come dice la pagina: aperto solo il gruppo della pagina aperta.
    // Torna null ogni volta che il menu si richiude del tutto ([giro]), come sul computer a ogni cambio di pagina.
    var scelti by androidx.compose.runtime.saveable.rememberSaveable(giro) { androidx.compose.runtime.mutableStateOf<String?>(null) }
    // La visita guidata indica una voce che sta in un gruppo chiuso: il gruppo si apre (come sul computer, mostraNelMenu).
    val visita = LocalVisita.current
    val perVisita = visita?.takeIf { it.attiva }?.corrente?.bersaglio?.takeIf { it.startsWith("menu-") }
        ?.let { MenuMappa.gruppoDi(it.removePrefix("menu-")) }.orEmpty()
    val aperti: Set<String> = (scelti?.split(',')?.filter { it.isNotEmpty() }?.toSet() ?: MenuMappa.apertiDi(attiva))
        .plus(perVisita).filter { it.isNotEmpty() }.toSet()
    // Un gruppo appena aperto col tocco si porta in vista (come sul computer): in fondo al menu le sue voci finivano sotto.
    var daMostrare by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
    fun tocca(g: String) {
        if (g !in aperti) daMostrare = g
        scelti = (if (g in aperti) aperti - g else aperti + g).joinToString(",")
    }
    // Toccata una voce, i gruppi restano come sono mentre il menu si richiude (la pagina nuova non li rimescola).
    fun apri(v: VoceMappa) { if (scelti == null) scelti = aperti.joinToString(","); onVoce(v) }
    // Il numerino lo porta solo la voce che è la pagina del suo modulo ([VoceMappa.conNumerino]).
    fun numeroDi(v: VoceMappa): Int = if (v.conNumerino) v.sezione?.let { numeri[it] } ?: 0 else 0
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(start = 20.dp, end = 16.dp, top = 20.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CerchioPersona(utente.iniziali, 48.dp)
            Column(Modifier.weight(1f)) {
                Text(utente.nome.ifBlank { "Wisper" }, style = Testi.forteGrande, color = c.testo, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (esterno.isNotBlank()) Pillolina("Esterno · $esterno", c.fatturatoTesto, c.fatturatoFondo)
                else Text(Ruoli.nome(utente.ruolo), style = Testi.secondario, color = c.tenue, maxLines = 1)
            }
            Box(
                Modifier.size(48.dp).clip(CircleShape).background(c.scheda).clickable(onClick = onChiudi)
                    .semantics { contentDescription = "Chiudi il menu"; role = Role.Button },
                contentAlignment = Alignment.Center,
            ) { Icon(Icone.chiudi, null, tint = c.testo, modifier = Modifier.size(20.dp)) }
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            menu.forEach { v ->
                // Altro sta un po' a parte, dopo una riga (come Impostazioni fino alla 1.8.3).
                if (v.staccata) Box(Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 6.dp, bottom = 6.dp).height(1.dp).background(c.riga))
                val aspetto = v.aspetto ?: AspettoVoce.di(v.sezione ?: Sezione.DASHBOARD)
                val aperto = v.chiave in aperti
                val numeriSotto = v.sotto.map(::numeroDi)
                val acceso = MenuMappa.gruppoAcceso(v, attiva, aperto)
                val n = if (v.gruppo) MenuMappa.numeroGruppo(numeriSotto, aperto) else numeroDi(v)
                val suaPagina = v.chiave == attiva || v.sotto.any { it.chiave == attiva }
                androidx.compose.runtime.key(v.chiave) {
                    val richiesta = androidx.compose.runtime.remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
                    androidx.compose.runtime.LaunchedEffect(daMostrare) {
                        if (daMostrare == v.chiave) {
                            kotlinx.coroutines.delay(280)
                            richiesta.bringIntoView()
                            daMostrare = ""
                        }
                    }
                    // Richiuso il menu, la voce della pagina aperta (o il suo gruppo) si porta in vista per la prossima apertura:
                    // come sul computer (mostraVoceAttiva), dalle Impostazioni non si riapre in cima con la voce accesa sotto.
                    androidx.compose.runtime.LaunchedEffect(giro, attiva) {
                        if (suaPagina) { kotlinx.coroutines.delay(320); richiesta.bringIntoView() }
                    }
                    if (!v.gruppo) {
                        VoceCassetto(aspetto, v.chiave == attiva, n, fraseNumerino(v.sezione, n), v.nome, Modifier.bringIntoViewRequester(richiesta).bersaglio("menu-" + v.chiave)) { apri(v) }
                    } else Column(Modifier.bringIntoViewRequester(richiesta), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        VoceCassetto(aspetto, acceso, n, fraseNumerino(null, n), v.nome, Modifier.bersaglio("menu-" + v.chiave), aperto = aperto) { tocca(v.chiave) }
                        androidx.compose.animation.AnimatedVisibility(
                            aperto,
                            enter = androidx.compose.animation.expandVertically() + androidx.compose.animation.fadeIn(),
                            exit = androidx.compose.animation.shrinkVertically() + androidx.compose.animation.fadeOut(),
                        ) {
                            Column(Modifier.padding(start = 48.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                v.sotto.forEachIndexed { i, s ->
                                    VoceGruppo(s.nome, s.chiave == attiva, numeriSotto[i], fraseNumerino(s.sezione, numeriSotto[i]), Modifier.bersaglio("menu-" + s.chiave)) { apri(s) }
                                }
                            }
                        }
                    }
                }
            }
            // Collega un computer col QR (prototipo Collega-QR.html): dopo le voci.
            if (onCollega != null) {
                Row(
                    Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(16.dp)).clickable(onClick = onCollega)
                        .semantics { role = Role.Button }.padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(c.scheda), contentAlignment = Alignment.Center) {
                        Icon(Icone.pc, null, tint = c.testo, modifier = Modifier.size(20.dp))
                    }
                    Text("Collega un computer", style = Testi.pulsanteSecondario, color = c.testo, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(bottomEnd = 28.dp)).background(c.lato).navigationBarsPadding()
                .padding(start = 20.dp, end = 16.dp, top = 12.dp, bottom = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.weight(1f).heightIn(min = 48.dp).let { if (!collegato) it.clip(RoundedCornerShape(8.dp)).clickable(onClick = onRiprova) else it },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(if (collegato) androidx.compose.ui.graphics.Color(0xFF12B76A) else c.moltoTenue))
                Text(
                    if (collegato) statoCollegamento.substringBefore(" · ") else statoCollegamento,
                    style = Testi.secondario.copy(fontWeight = FontWeight.Bold), color = if (collegato) c.firmatoTesto else c.tenue,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                )
                if (!collegato) Text("· Riprova", style = Testi.secondario.copy(fontWeight = FontWeight.Bold), color = c.collegamento)
            }
            Box(
                Modifier.height(48.dp).clip(RoundedCornerShape(24.dp)).background(c.foglio).clickable(onClick = onEsci)
                    .semantics { role = Role.Button }.padding(horizontal = 18.dp),
                contentAlignment = Alignment.Center,
            ) { Text("Esci", style = Testi.secondarioGrande.copy(fontWeight = FontWeight.Bold), color = c.testo) }
        }
    }
}

/** Cosa dice il numerino a chi non lo vede; un gruppo chiuso porta la somma delle sue voci. */
private fun fraseNumerino(s: Sezione?, numero: Int): String = when (s) {
    Sezione.FATTURAZIONE -> "$numero da fatturare"
    Sezione.TICKET -> "$numero da prendere"
    Sezione.DOCUMENTI -> "$numero da approvare"
    Sezione.PERSONE -> if (numero == 1) "1 richiesta da approvare" else "$numero richieste da approvare"
    Sezione.COLLABORATORI -> "$numero con documenti scaduti"
    Sezione.COMUNICAZIONI -> if (numero == 1) "1 messaggio da mandare" else "$numero messaggi da mandare"
    Sezione.INTEGRAZIONI -> "$numero in Errore"
    Sezione.RAPPORTINI -> "$numero da approvare"
    else -> "$numero da guardare"
}

/** Il numerino giallo di una voce (oltre 99: "99+"). */
@Composable
private fun Numerino(numero: Int, frase: String) {
    val c = W.colori
    Box(
        Modifier.widthIn(min = 26.dp).height(26.dp).clip(RoundedCornerShape(13.dp)).background(c.testo).padding(horizontal = 8.dp)
            .semantics { contentDescription = frase },
        contentAlignment = Alignment.Center,
    ) { Text(if (numero > 99) "99+" else "$numero", style = Testi.piccolo.copy(fontWeight = FontWeight.ExtraBold), color = c.foglio) }
}

/**
 * Una voce di un gruppo: rientrata sotto il gruppo, senza icona né colore proprio (invoice.md §2), alta almeno 48. Dal
 * 06/12/2026 i nomi lunghi della mappa ("Pagamenti / tasse | F24") vanno a capo invece di tagliarsi, e la voce porta il
 * suo numerino.
 */
@Composable
private fun VoceGruppo(nome: String, attiva: Boolean, numero: Int, frase: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = W.colori
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp))
            .background(if (attiva) c.gialloTenue else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(onClick = onClick)
            .semantics { role = Role.Tab; selected = attiva }
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            nome, style = Testi.secondarioGrande.copy(fontWeight = if (attiva) FontWeight.ExtraBold else FontWeight.SemiBold),
            color = if (attiva) c.testo else c.testo2, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
        if (numero > 0) Numerino(numero, frase)
    }
}

/**
 * Una voce del menu, sola o testata di un gruppo. [aperto] non null = un gruppo: la freccia a destra, giù chiuso e su
 * aperto, come una tendina (06/12/2026).
 */
@Composable
private fun VoceCassetto(
    aspetto: AspettoVoce, attiva: Boolean, numero: Int, frase: String, nome: String, modifier: Modifier = Modifier, aperto: Boolean? = null,
    onClick: () -> Unit,
) {
    val c = W.colori
    // Nel tema scuro il fondo è il tratto al 30% sulla scheda e il tratto si schiarisce (fai.md §3).
    val tratto = androidx.compose.ui.graphics.Color(aspetto.tratto)
    val fondoIcona = if (c.scuro) lerp(c.scheda, tratto, 0.30f) else androidx.compose.ui.graphics.Color(aspetto.fondo)
    val trattoIcona = if (c.scuro) lerp(tratto, androidx.compose.ui.graphics.Color.White, 0.60f) else tratto
    Row(
        modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(16.dp))
            .background(if (attiva) c.gialloTenue else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(onClick = onClick)
            .semantics {
                if (aperto == null) { role = Role.Tab; selected = attiva }
                else { role = Role.Button; stateDescription = if (aperto) "Aperto" else "Chiuso"; selected = attiva }
            }
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(fondoIcona), contentAlignment = Alignment.Center) {
            Icon(aspetto.icona, null, tint = trattoIcona, modifier = Modifier.size(20.dp))
        }
        // 06/12/2026: "Project management" col numerino e la freccia non ci stava ("Project manage…"): un nome lungo si
        // stringe un poco (fino all'82%) prima dei puntini.
        val base = Testi.pulsanteSecondario.copy(fontWeight = if (attiva) FontWeight.ExtraBold else FontWeight.Bold)
        var scala by androidx.compose.runtime.remember(nome, numero > 0, aperto != null) { androidx.compose.runtime.mutableFloatStateOf(1f) }
        Text(
            nome, style = if (scala == 1f) base else base.copy(fontSize = base.fontSize * scala),
            color = c.testo, modifier = Modifier.weight(1f), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (it.hasVisualOverflow && scala > 0.83f) scala -= 0.06f },
        )
        if (numero > 0) Numerino(numero, frase)
        if (aperto != null) {
            val giro by androidx.compose.animation.core.animateFloatAsState(if (aperto) 180f else 0f, tween(200), label = "freccia")
            Icon(
                Icone.giu, null, tint = if (aperto) c.testo else c.tenue,
                modifier = Modifier.size(22.dp).graphicsLayer { rotationZ = giro },
            )
        }
    }
}

/**
 * 06/12/2026 (Andrea: "tutte le voci che per ora non esistono devono essere presenti, ma se cliccate devono mostrare solo
 * Work in Progress"): la pagina di una voce della mappa che non c'è ancora. Solo la scritta, grande e tenue, in mezzo
 * (come sul computer: 30, ExtraBold, il colore tenue); sopra la testata col Menu, per andare altrove.
 */
@Composable
fun PaginaWip() {
    val c = W.colori
    Column(Modifier.fillMaxSize().background(c.fondo).padding(horizontal = 20.dp).padding(top = 10.dp)) {
        TestataMenu()
        Box(Modifier.fillMaxWidth().weight(1f).padding(bottom = 52.dp), contentAlignment = Alignment.Center) {
            Text(
                "Work in Progress", style = Testi.titoloPagina.copy(fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.3).sp),
                color = c.tenue, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}

// ---------------------------------------------------------------------------------- stati comuni

/** Una pagina che il ruolo non vede: una scheda calma, e a chi chiedere. */
@Composable
fun NonPermesso(onIndietro: (() -> Unit)?) {
    val c = W.colori
    val titolare = LocalTitolare.current
    Column(
        Modifier.fillMaxSize().background(c.fondo).padding(MarginePagina),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (onIndietro != null) TestataInterna(onIndietro) else TestataMenu()
        Scheda(orizzontale = 20.dp, verticale = 18.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(c.superficie2), contentAlignment = Alignment.Center) {
                    Icon(Icone.lucchetto, null, tint = c.testo2, modifier = Modifier.size(20.dp))
                }
                Text(
                    "Non hai il permesso per vedere questa pagina." + if (titolare.isNotBlank()) " Chiedi a $titolare." else " Chiedi al titolare.",
                    style = Testi.testo, color = c.testo2, modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** I segnaposto che pulsano piano mentre si legge (niente rotelle infinite). */
@Composable
fun Segnaposto(altezza: Dp = 72.dp, modifier: Modifier = Modifier) {
    val c = W.colori
    val pulsa = rememberInfiniteTransition(label = "segnaposto")
    val alfa = pulsa.animateFloat(0.45f, 0.9f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "alfa")
    Box(
        modifier.fillMaxWidth().height(altezza).clip(RoundedCornerShape(20.dp))
            .background(c.superficie2.copy(alpha = alfa.value)),
    )
}

/** Un'etichetta "URGENTI · 3" sopra una scheda a righe. */
@Composable
fun ColumnScope.EtichettaConto(testo: String, numero: Int? = null) {
    Etichetta(if (numero != null) "$testo · $numero" else testo)
}
