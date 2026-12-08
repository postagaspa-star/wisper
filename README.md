# Wisper

Work reports for a technician who works alone: filled in on the phone at
the client's, managed on the computer at the office. Since version 1.0.0
(3 November 2026) Wisper is the studio's whole management system and the data
lives on a small server at home; up to 0.4.0 it was kept in a Google Sheet.

It is built for one person, my father, a self-employed surveyor who does monthly
reports for a few clients. Everything in it comes from a recorded conversation
between us (14/10/2026) and from a demo of [Pleya](https://pleya.it), a management
suite my father liked, of which two parts were taken and cut down to one person:
projects (here *commesse*, the word my father uses) and the team's reports.

Every version, with its date, the reason behind it and screenshots, is in the
diary: [DIARIO.md](DIARIO.md) (in Italian).

## Becoming the studio's management system

My father wrote the specification of a complete management system for the studio
(`docs/specifiche-stgm.md`, in Italian: 18 modules, from clients and jobs to quotes,
invoices, people and a client portal). Wisper is growing into it phase by phase, on the
`gestionale` branch, without losing anything it does today. The plan and the decisions
are in `docs/gestionale/`; every phase has its entry in the diary. All nine phases were
released together as version 1.0.0 on 3 November 2026, the evening the studio's data moved
from the sheet to the server.

Version 1.1.0 (same night, after my father's first evening with it) added what he asked for
(`docs/gestionale/progetti.md`): the data started again from zero (`server/strumenti/svuota.js`
keeps accounts, paired devices and settings, after a full copy of the data folder); every module
can be switched off, none is compulsory (switching off Clients also switches off what needs it,
like Jobs and Projects); and a new level under each job, **projects** (*progetti*): client → jobs
→ projects → reports. A project has a code, an optional "made out to" name (for the clients he
works for under another company's name) and a description. Codes are typed by hand the first
times; after two or three Wisper finds the pattern by itself (fixed parts, the job's code, the
year, one counter) and proposes the next one (`server/src/codici-progetto.js`, the same cases
ported to the phone so it proposes the same code offline).

Version 1.1.1 of the office program (4 November) keeps the side menu where it was when you click an item
(scroll position and keyboard focus are kept across redraws). It also drops the grey scrollbar: the menu edge fades
where more items are hidden (`pc/prove/prova-menu-laterale.js`).

Version 1.2.0 with server 0.13.0 (7 November) comes from a meeting with my father
(`docs/gestionale/rapportino-lavori.md`). A work report is now **the day**: one number (RAP/2026/0018) with
several jobs inside, even for different clients, each with its own job code, project, description, hours,
kilometres, rate and expenses (new table `giornate`, the old rows become the jobs). The client's signature is gone:
a job is *to send*, *sent* or *invoiced*. Sending is split per recipient, and the subject adapts to the period
(same day, same Monday-to-Sunday week, same month, several months; shared cases in
`server/prove/casi-invio.json`). Documents print the project code, with the job code in the sender block. Also:
job codes can be changed by hand later, a project is required only for Elettrodinamica, settings save themselves and
can be searched, notices fade after 3 seconds, the studio has an SDI code, and the logo can stand without the
studio's name. The separate hours page and the timer were removed ("only work reports"): old hours stay in the
database and older apps can still send them, but nothing shows them.

Version 1.2.1 with server 0.13.1 (7 November) fixes what I found right after. Migration 012 merges the reports
written before 1.2 into one report per day and per person: the number of the first one, the jobs in the order they
were written. Only `id_giornata` and `posizione` change, and reports made with 1.2 are left alone (two reports on the
same day stay two). In the Rapportini list every report is now its own card, with a darker header that holds the only
checkbox: you select whole reports, never a single job, and the bar counts reports. Server 0.13.2 (same day) lets a
draft invoice created before any bank account existed use today's default account, so writing the IBAN in Banche
afterwards is enough to pass it to the invoicing program; the account is fixed in the invoice when it is passed.

Version 1.3.1 (11 November) brings three changes I asked for. The period summary PDF (the one sent to a client
to invoice a month) has a new column, **Intestato a**, between the project and the work description: the client the
project is for, taken from the project. Dates are shortened to 05/11/26 to make room. The total row is printed only
at the end: Chromium repeats a table's `<tfoot>` at the bottom of every printed page, so all PDF templates now render
it as a normal row group. The report editor on the computer has three columns: the jobs on the left, every field of
the chosen job in the middle, only the summary on the right (the job's bill and the day's total, unchanged). The field
order comes from counting the real reports on the NAS: client, hours and description always, job code and project
almost always, kilometres in about half, travel, extra hours, expenses, place, ticket, note and tools almost never, so
those sit at the bottom or behind a tap. **Aggiungi un lavoro** moved to the bottom left, next to the buttons that
close the window, outlined and bold; yellow stays only on Save. Version 1.3.2 (same day) puts **Aggiungi un lavoro**
right between Cancel and Save on the computer, and in the phone's bottom bar right next to the yellow button. Later that
evening the same 1.3.2 (phone code 16, computer 1.3.2.1, still shown as 1.3.2) brought the computer's three columns to
the phone as one page: the jobs as a strip of cards at the top (scrolls sideways), every field of the chosen job in the
middle in the same groups as the computer (Per chi, Il lavoro, Strada e tariffa, Altro, Il conto), and at the bottom
the job's bill, the day's total, Add a job and Save. The three-step wizard is gone: what you type goes straight into
the strip and the totals (`GiornataStato.sincronizza`), and Save checks the jobs one by one like the computer, picking
the first one with a missing field and scrolling to it. The same update adds **Scegli tutti** to the report list on
both devices (a checkbox in the table header on the computer, a row above the list on the phone): it selects every
report currently shown, so with filters on only the ones that pass them.

Version 1.3.3 (12 November, server 0.14.0, schema 13) has two changes. The report PDF, even a single day with one job,
now uses the same sheet as the period summary (`foglioLavori` in `pc/ui/documenti.js`): "Rapportino di lavoro", the
report number and "client · day · N jobs" at the top right, then sender and recipient, the jobs table (date, number,
project, Intestato a, description, hours, km, expenses, amount), the total and the bill. And the **kilometres are
suggested by themselves** (`docs/gestionale/km.md`). Each project has a **Dove** (where the work is: usually the site
of the company it is "Intestato a"; a name already used fills it in), and the server asks the sheet script for the
driving route from the studio (`postinoDistanza`, Apps Script's free `Maps` service, no key), once per address, kept
in the new `distanze` table and sent to the apps as `kmStudio` (round trip, whole km) on projects, jobs and clients.
A new job gets last time's km on the same project, or else the km from the studio; the same rule falls back to the
job and then the client (`pc/ui/regole-km.js` = `rapportino/Km.kt`, shared cases in `pc/prove/casi-km.json`). Under
the field, pills offer **Ultima volta · N km**, **Dallo studio · N km** and **Senza auto**; a number typed by hand or
picked from a pill is never replaced. One trip is counted once: if an earlier job in the same report already has km,
nothing is filled in by itself (on the real NAS data, days with several jobs never have km on every job). Phone location tracking was considered and left out: it needs every client's
coordinates anyway, the "allow all the time" permission, and it raises workplace-monitoring rules for collaborators.

Version 1.4.0 (12 November, server 0.15.0, schema 14, `docs/gestionale/servizi.md`) adds **Servizi**, a side-menu
entry right after Preventivi on both devices. It is the phase-2 quote price list grown into the product/service card of
Flextaxa, the program the studio issues invoices with: description, sale price and VAT rate, then code, purchase price
and its VAT rate, type (service or product), unit (Nr, Ore, Pz, Km, Giorni, A corpo), supplier, search tags, an image
(JPG or PNG up to 1 MB) and private notes. It is visible to anyone with quotes, reports or invoicing (prices only with
the money permission) and editable by whoever can edit quotes. The studio's 35 Flextaxa services were imported on the
NAS with `server/strumenti/importa-servizi.js` (reads the Flextaxa CSV from stdin, prints counts only; the CSV and the
real prices never enter the repository). A report job can now carry **indennità** (allowances): **+ Indennità**, the
last of the pills under Altro, opens a window with the same fields plus a quantity, prefilled from a chosen service
(allowances first). They add up into the job total, show on the report PDF and become invoice lines with their code.
Quotes, **pre-parcelle** (the old "avviso di parcella": the draft, not a tax document) and **parcelle** (the issued
invoice with the number Flextaxa gave it) now share the layout of the studio's model: logo, type, number and date on
top; sender and recipient in two columns; a Code / Description / Qty / Unit / Price / Discount / VAT / Total table;
payment details on the left and the summary (taxable, 5% EPPI surcharge, expenses, VAT, total, withholding, amount due)
on the right; notes; and a footer with the studio and "Parcella n. 24 · Pagina 1 / 1". New data for it: the studio's
qualification, BIC and beneficiary on the bank account, a per-client label for the job code ("JOB" for EPPI), and code
and discount on invoice lines (also read from the returned XML). VAT is now rounded line by line like Flextaxa: on one of
the model invoices Wisper used to give one cent less VAT than Flextaxa; both model invoices now match to the cent
(shared cases with made-up amounts in `server/prove/casi-fattura.json`).

Version 1.4.1 (13 November, server unchanged) makes "Riporta da inviare" findable. A sent job could already be taken
back to "Da inviare" since 1.2.0, but only from the report's ⋯ menu, and the owner concluded it could not be done. The
button now sits where one tries to correct: inside the locked job in the report editor (computer and phone; the job
becomes editable in place, the window stays open), in the report panel under "Invia ai clienti", and in the bar of the
selected reports ("Cosa faccio" on the phone). On the computer a job marked invoiced by hand gets "Non ancora
fatturato" and one sitting in a draft invoice gets "Apri la bozza".

Version 1.4.2 (13 November, server 0.15.1) goes one step further on the owner's request: **a sent job is simply
editable**. Its fields are open like a draft's, with one line on top ("Inviato · se lo cambi torna da inviare"); on
save the server compares job by job, puts back to "Da inviare" only the ones that changed and leaves the others sent.
Only invoiced jobs stay locked. A job with at least one allowance no longer needs hours; sending it to the client
first asks to confirm ("Indennità senza ore"). **Updates are now visible**: a "Versione" card on top of Settings on
both devices with "Controlla aggiornamenti"; the office program says plainly when a version is downloaded but the old
one is still running, and restarts by itself after three idle minutes with nothing open, returning to the same page;
the phone checks in the background every six hours, notifies when a version is ready and installs it when the app has
been in the background for a minute (Android asks once for the "install unknown apps" permission). The price list is
now called **Servizi e prodotti** and is one list: the allowance window no longer separates "allowances" from "other
services". The **invoice draft** gets a code and a discount on every line, "Da Servizi e prodotti" to add a line from
the price list, and a visible **Parcella pro-forma** button (the old "pre-parcella", renamed everywhere); an issued
invoice has its PDF one click away. Quote, pro-forma, parcella and invoice all come out of the same model layout.
Withholding tax: a draft used to freeze the choice when it was created; marking the client as a withholding agent
afterwards now reaches that client's drafts, which are recalculated.

Version 1.4.3 (13 November evening, server 0.15.2) fixes what the owner found on a real draft. **Draft lines created
from reports are now services**: the hours line and the mileage line take code, name ("service name | detail") and
unit from the matching entry of "Servizi e prodotti", chosen by the server (the code last used for that client first,
then the client's own service, then matching price, then a fitting name); amounts do not change, a code corrected by
hand is remembered, and existing drafts get their codes when the server starts. **Withholding tax at zero**: a draft
stored the percentage at creation, and with the setting left blank the server stored 0 while the apps displayed 20,
so the draft said "yes" and computed nothing; the percentage is now never zero (setting, or 20) and broken drafts are
recalculated at start-up. **The connection status in the menu is rechecked every minute** on the computer and, with
the app in the foreground, on the phone: one tiny request (`novita`, an imprint that changes when somebody writes,
not logged in the access register); data are re-read silently only when it changes, the dot turns red by itself when
the server is unreachable and green again at the first good minute.

Version 1.4.4 (14 November, server 0.15.3) makes invoice drafts follow the owner's invoice template to the letter:
**every line created from reports is a service, and nothing about the reports appears in the document**. For each
month there is one line per service: code and name from "Servizi e prodotti", then the month ("Consulenza tecnica a ore
| luglio"), the quantity is the month's total (hours, kilometres, or how many times an allowance was added to a job),
the unit is the one in the price list (kilometres counted as "Nr" are recognised as mileage), and the price is the
list price with the discount that leads to the client's rate when that discount is a round one (40.00 with 25% for a
client paying 30); otherwise the rate itself. Amounts never change. Report numbers, dates, job descriptions and project
codes are gone from the lines (projects stay in the invoice notes); the "one line per report / one line per month"
choice is removed from both apps, and drafts made the old way are rebuilt once when the server starts, unless
somebody changed their amounts by hand. Following the template's instructions for long documents, quotes, pro-forma
invoices and invoices now **repeat the header on every printed page**, together with the column headings and the page
number.

Version 1.4.5 (15 November) adjusts the same three documents after the first real pro-forma was read: the document
type is the large dark title and the reference number the small grey line under it; the two parties are called
**Fornitore** and **Cliente**; what used to be the notes at the bottom is now the **Causale**, placed between the
parties and the table, and it carries the currency line that used to sit next to the date. In the quote, which has a
subject instead of a causale, the currency goes on the grey line under the subject.

Version 1.5.0 (17 November, `docs/gestionale/modelli.md`) takes a census of the **document templates** Wisper can
produce and gives each a permanent code: `RAP-01` daily report on one job order, `RAP-02` daily report on several job
orders, `RAP-03` monthly summary, `RAP-04` single-job card (client portal), `PRE-01` quote, `PRE-02` engagement
letter, `FAT-01` pro-forma invoice, `FAT-02` invoice, `FAT-03` data sheet for the invoicing program, `LET-01` letter,
`LET-02` collaborator engagement letter, `ASS-01` service contract. The code is printed in the footer of every page
("Mod. RAP-01 · Pagina 1 / 2") and shown in the apps wherever a document is prepared (send dialogs, PDF buttons, menus,
the template texts page). A new read-only **Modelli** page, on the computer and on the phone, lists the twelve
templates by family, each with a live example rendered by the real template from invented data under the studio's own
header; templates cannot be created there. The catalogue and the rule that picks the report template live in
`pc/ui/documenti.js` and are mirrored in Kotlin with shared cases (`pc/prove/casi-modelli.json`). The same release
changes the **daily report on a single job order**: the table drops the date and report number (they stay in the
header) and shows the project description after the project's addressee; reports spanning several job orders and the
monthly summary are unchanged.

Version 1.5.1 with server 0.15.4 (21 November, `docs/gestionale/rapportino-lavori.md` §8) relaxes three rules of the
work report. **Hours are no longer mandatory**: a job without hours can be saved and sent, but a "Mancano le ore"
confirmation comes first, on save only for new jobs or jobs whose hours were removed, and again before sending to the
client. **The hourly rate may be zero**: it must still be written, but zero is accepted by both apps and by the server,
is not remembered as the client's last rate, and produces no 0 € line on the invoice. **The project is picked like the
job order**: the order's projects first, "Senza progetto" last (where "Senza commessa" sits, and only where a project
is optional), then a search bar over code, description and addressee, and "Nuovo progetto" below it; text typed in the
bar with no match becomes the description of the new project.

Version 1.6.0 with server 0.16.0 (30 November, `docs/gestionale/scadenziario.md`) adds the **schedule of expenses
and income with their documents**, asked for by Manuel. It is not a second schedule: the entries are the commitments
of Banche with more fields (category, counterpart, amount that may still be unknown, monthly/yearly/custom repetition
where every period is its own entry, payment details, links to a job order, a fee note or a received invoice). Each
entry keeps **two separate states**, money and documents: attaching a file never marks it paid, and a paid expense can
still wait for its receipt ("quietanza"), with its own reminder that can be postponed. Reminders are per entry (days
before, on the day, repeated after the due date; bell and email) and never duplicate. Documents carry a role (initial
document, payment order, receipt, other). An entry or a single document can be flagged **for the tax return**: a
collection per return shows what is complete and what is missing and downloads a ZIP with the files and a summary for
the accountant; Wisper only organises, it decides no tax treatment. An entry linked to a fee note or a received
invoice has no money of its own: the cash forecast counts the document once and the payment is recorded once. The
page opens on what is still to do; "Banche › Spese ed entrate" and "Dichiarazioni" exist on the computer and on the
phone, where the list is grouped by urgency and the single yellow button of an entry changes with what is needed now.

Version 1.7.0 with server 0.17.0 (1 December, `docs/gestionale/fiscalita.md`) takes that work out of Banche, as
Manuel asked ("receipts in a system apart from the banks"), and follows the mind map he drew from the tool he uses
with his accountant. A new menu entry, **Fiscalità**, has three parts: **Spese personali**, **Pagamenti e tasse** and
**Dichiarazione dei redditi**. An entry has the fields of the map, in its order: category (fixed lists), reference
year, type, description (proposed when left empty), amount, document date with the document, due date with its
repetition, payment date with the receipt. **Paying here needs no bank account**: a date and an amount, undone with
"Non è pagata"; no bank movement is written, so the balances in Banche change only when a movement is recorded there.
A paid tax waits for its receipt on its own until the file is attached or "Non serve" is chosen; a personal expense
waits only when asked. **The tax return is a page per year** with nine parts (summary, general data, other data, other
income, properties, income summary, personal expenses, F24 summary, tax credits): entries enter by their reference
year, five parts are free (state, notes for the accountant, documents), and the ZIP for the accountant has a folder per
part. Banche keeps the cash schedule, the movements, the accounts and the expected income ("Entrate attese"). Entries
created with 1.6.0 are moved by migration 016, which reads section, category and type from their words; the 1.6.0
apps keep working against the new server. Rules shared by server, computer and phone: `server/prove/casi-fiscalita.json`.

Version 1.8.0 with server 0.18.0 (2 December, `docs/gestionale/invoice.md`) takes ideas from the invoicing tool the
studio already uses. **A work report is now made of priced lines** ("everything that has a price"): after client, job
and project comes the description of the work, then lines taken from **Prodotti e servizi** (code, product or service,
quantity, unit, unit price, discount, VAT, ATECO activity, total before and after VAT), added one by one or picked from
the list, proposed from the client's usual lines. Hours and kilometres are lines too: the server works out the usual
columns (hours, km, fee, refund) from them, so reports, PDFs and older apps keep reading what they always read; a
1.7.0 app that sends no lines gets them built from its fields. Fixed-rate clients keep their imposed prices, and a
collaborator still never sees a price. The draft invoice is built from the lines, one per service and month. Reports
written before keep their amounts to the cent (migration 017 builds their lines from the stored totals and never
recomputes them). A new menu entry, **Invoice**, replaces Fatturazione and opens a submenu: Vendite, Acquisti,
Preventivi, Parcelle pro-forma, Clienti e fornitori, Prodotti e servizi, Impostazioni. Each list page starts with a
summary of the year (totals, VAT, collected, still due, overdue, with percentage bars) above a filterable table; the
**SdI** column opens the notifications of the tax exchange for that invoice (delivered, not delivered, rejected, the
public administration's acceptance or refusal, deadline passed) with a legend of the codes, read from the notification
files when they are imported. **Purchases arrive by themselves from the studio's certified email (PEC)**: every five
minutes the server opens the mailbox over IMAP/TLS in read-only mode (`EXAMINE`, `BODY.PEEK`, nothing is marked or
moved), takes only the messages that the exchange system sends from `@pec.fatturapa.it`, and passes the invoice and its
metadata to the FatturaPA reader that already existed; duplicates never pass. The IMAP client and the MIME parser are
written by hand (`server/src/pec/`, no dependencies), tested against a fake IMAP server. The mailbox password lives only
in a file of the NAS data folder with 600 permissions, never in the database, the nightly copy, the logs or a response.
A direct connection to the exchange system (SDICoop) is free but needs accreditation and a public web service: it is
left for later. Rules shared by server, computer and phone: `server/prove/casi-righe.json`.

Version 1.8.1 (3 December) corrects 1.8.0 after Andrea tried it. The section is called **Righe dettaglio**, as in the
invoicing tool, and always shows at least three lines ready to fill (empty lines are never saved). The "Inserisci
articolo" button is gone: a line takes its service from the magnifier on the line itself, or by typing the service's
code. The separate expenses field under "Altro" is gone too, since expenses are lines (reports that already have
expenses keep them unchanged). On the computer the report's account is back in its own column on the right at every
width, as in 1.3.1; the lines table narrows instead. In the side menu **Invoice** now comes right after Commesse and
Progetti, followed by Fiscalità, and Banche sits above Spese; the first entry under Invoice is **Fatture**, the invoicing
page that a click on Invoice opens.

Version 1.8.2 (5 December) brings two requests from Manuel. **A report is for one client**: the client is chosen once,
at the start, and then sits at the top of the report (at the top of the jobs column on the computer, under the date on
the phone) with **Cambia**; every job added afterwards is for that client and only asks for the job code and the
project. Changing the client applies to every job that can still be changed (with a confirmation when there is more
than one job, since their job codes and projects belonged to the other client). A day with work for two clients makes
two reports: on the phone "Nuovo rapportino" now always starts a new report, as on the computer, while "Aggiungi un
lavoro" under today's report adds to it. Reports written before 1.8.2 with jobs for different clients stay exactly as they were, numbers included,
and open the old way. **The project choice shows only the latest project**: with the search bar empty you see the
project used or opened most recently for that job code (plus the one already chosen), so the list no longer fills the
screen; typing in the bar shows every project that matches. Also fixed on the phone: after saving a report with
suggested lines left without a quantity, the phone kept a draft copy and reopened the report on the next start. Server
unchanged. Rules shared by computer and phone: `pc/prove/casi-cliente-progetto.json`.

Version 1.8.3 (6 December) turns **Invoice in the side menu into a drop-down**, as Andrea asked. An entry with entries
under it now has an arrow on the right (down when closed, up when open); clicking it only opens or closes the group and
never opens a page, which opens only from the entries under it (Fatture, Vendite, Preventivi, Impostazioni...). The
group opens by itself on any Invoice page and closes when you go to a page outside it; closed on one of its pages,
Invoice itself is highlighted. On the computer, with the side menu folded to icons (Ctrl+B), a click on Invoice opens
its entries next to the icon as a small menu. The guided tour on the computer now asks for Invoice, then for Fatture.
Server unchanged. Details in `docs/gestionale/invoice.md` §10.

Version 1.9.0 (6 December) lays out the **side menu as Manuel's map "Funzionalità"**: Dashboard, Fatturazione (Fatture,
Vendite, Acquisti, Preventivi, Parcelle pro-forma, Spese, Fiscalità), Project management (Commesse, Progetti, Prodotti e
servizi, Rapportini), Ticket, Fiscalità (Spese personali, Pagamenti / tasse | F24, Banche, Dichiarazione dei redditi),
Calendario (Scadenze), Documenti (Partita IVA, Immobili), Previdenza, Impostazioni (Studio e utenti, Persone, Modelli,
Mezzi, Collaboratori, Integrazioni, Banche) and **Altro** for what the app has but the map does not (Clienti e fornitori,
Impostazioni fatture, the document archive, WhatsApp, Portale clienti). Entries that do not exist yet (Fatturazione ›
Fiscalità, Partita IVA, Immobili, Previdenza) are in the menu and open a page that only says "Work in Progress". Every
group works like the 1.8.3 drop-down; several can be open at once, and a page change leaves only its own group open. A
closed group shows the sum of its entries' badges. The rules are written once (`MENU_MAPPA` in `pc/ui/regole.js`, the
same tree in `ui/Navigazione.kt`) with shared cases in `pc/prove/casi-menu.json`. Server unchanged. Details in
`docs/gestionale/menu.md`.

Version 1.10.0 with server 0.19.0 (8 December) **reshapes the sales flow**. The old invoicing page (to bill, invoices,
received invoices, payment deadlines, summary) is gone, and every link that led there now goes to the right place. An
open report has only Send, Edit (with a pencil), PDF, Mark as to send and **Avviso di parcella**, which turns the
billable work into one pro-forma per client and opens the e-mail window with the document on the left. **Parcelle
pro-forma** lists only the drafts; its yellow button opens a large window with the reports to bill, the search bar and
the report filters (client, month, job, project), plus the other billable items (client expenses, fixed-price job
milestones, closed tickets). In a pro-forma **Fattura** (it was "pass to the program") opens the data sheet for
FlexTax and moves the document to **Vendite** as "to collect", with "number from FlexTax" until the issued XML is
imported and attached to it. Quotes, pro-formas and invoices have an **eye button**: a large pop-up with the printed
document on the left and the grouped actions on the right, like FlexTax, with only the buttons that already work. The
menu follows Manuel's eight points: Fatturazione (Vendite, Parcelle pro-forma, Preventivi, Acquisti, Spese, Clienti e
fornitori), **Lavoro** (Commesse, Progetti, Prodotti e servizi, Rapportini, Ticket), Fiscalità, Calendario, Documenti
(Documenti partita IVA, Immobili, Archivio documenti), Previdenza and Impostazioni, where WhatsApp, Portale clienti and
**Conti bancari** (the bank accounts set-up; their day-to-day use is Fiscalità › Banche) now live; invoice settings are a
row of Studio e utenti, and "Altro" is gone. The server only widens two lists: sales include invoices billed in Wisper
that wait for the XML, pro-formas only drafts. Details in `docs/gestionale/vendite.md`.

Version 1.10.1 with server 0.19.1 (8 December, evening) fixes **reports of fixed-price jobs**. A job set to "A corpo"
is billed through its contract milestones, so its reports were never billable, and the phone said they were "already
in a pro-forma, or the job is fixed-price" even when no pro-forma existed. Now, when the reports are picked on purpose
(Avviso di parcella, or the Nuova parcella pro-forma window, where they carry an "A corpo" tag), Wisper asks once
("The job 26ST003 is fixed-price: … put these 3 reports in the pro-forma anyway?") and then bills them. The server also
says why each skipped report cannot be billed (already in pro-forma W-12, already invoiced, waiting for its ticket…)
instead of the apps guessing. Dashboard and job totals are unchanged. Details in `docs/gestionale/vendite.md` §9.

Version 1.11.0 with server 0.20.0 (schema 18, 8 December, night) adds the **service phase of each work entry**. Under the
project, a report now asks which of the job's phases (Commesse › Prestazioni: survey, design, works supervision…) the
work belongs to, with the same pattern as jobs and projects: the job's phases as chips, "Senza prestazione" last, a
search bar, and "Nuova prestazione" to create one on the spot (only for people who can edit jobs; on the phone it is
created by the server when the report is saved, so it works offline). It is never picked automatically, and changing
client or job clears it. The server stores the phase id and its name on the work entry, checks that it belongs to the
entry's job, never duplicates a phase created twice by the phone's queue, and leaves the phase alone when an older app
saves without the field. Details in `docs/gestionale/rapportino-lavori.md` §10.

Phase 1 (October 2026) replaces the Google Sheet with a small server on
the home NAS (`server/`: Node.js 24 with its built-in SQLite, no npm dependencies, in
Docker). It speaks the same protocol as the sheet script, so the phone and the office
program changed little, but now everyone signs in with their own name and password, and
the server decides what each role may see: a collaborator never receives rates, totals or
margins. Both apps got a side menu, a Dashboard as the home page ("what needs doing now"),
clients and suppliers with contacts and sites, jobs split into professional services with
their value and progress, and an administration area with users, roles, numbering, an
activity log and backups. The sheet stays: after the switch it receives a nightly copy of
the data, and its script keeps forwarding old app versions to the server and sending email
from the studio's Gmail (`apps-script/Ponte.gs`).

Phase 2 adds quotes, tasks and the calendar. A quote is built from sections and items
taken from the studio's price list; the client can tick optional items and pick one of
several alternatives, and the server alone does the maths (fee, the engineers' pension
contribution, VAT), checked against shared cases that the phone and the office program
must match to the cent. The quote also lists what Italian law requires a professional's
quote to state and flags what is missing before it is sent. Once sent, prices are frozen
(a change means a new revision). An accepted quote becomes a job in one step, with its
services, values and payment schedule. Tasks can be personal, for the team or
unassigned, with checklists, attachments, reminders and safe recurrence; the calendar
has day, week and month views, and the office program adds a weekly plan per person.

Phase 3 adds hours, a timer, expenses and trips. The work report keeps its three steps;
hours without a report have their own short form, and a one-tap timer lives on the server,
so it survives closing the app. Collaborators' hours, reports, expenses and trips go to
whoever approves them, with oddities flagged (13 hours in a day, an expense over 200 euro,
no receipt) and a mandatory reason when something is rejected. An expense starts from the
photo of the receipt and says plainly who it is for: the client, the studio, or the person.
Trips compute the mileage refund from the vehicle and the year's ACI table. Offline, hours
and expenses wait in the same on-disk queue as reports, and the server ignores a repeated
send. The migration turned the expenses already written in reports into expense rows
without touching the reports: a test reads a database from before with the phase 2 code
and checks every report field, the CSV export and the Dashboard money to the cent.

Phase 4 adds invoicing, banks and due dates. Wisper prepares the invoice (fee, the
engineers' pension contribution inside the VAT base, VAT, withholding tax only for clients
who must apply it, re-charged expenses outside VAT, the 2 euro stamp) and the program my
father already uses issues it: Wisper hands over a field-by-field summary and an XML to
complete, numbered BOZZA and named so nobody sends it; it never invents an invoice number,
and sending to the tax exchange is marked "not connected". The issued XML (plain, signed
.p7m or zipped) comes back into Wisper and is matched to its draft only after an explicit
confirmation. A unique index in the database guarantees that a report, an instalment or an
expense can never be invoiced twice. Until the accountant confirms the tax rules, every
invoicing page says so. Banking is a hand-kept schedule: expected, recorded and verified
amounts stay separate, and the projected balance turns red on the days it drops below a
threshold.

Phase 5 adds documents, tickets and maintenance. A document is either a file on the NAS or
a link to where it already lives (OneDrive, SharePoint, Google Drive, a studio folder):
nothing is copied. Documents have revisions, approvals, categories and due dates (for
example the periodic earthing checks). A ticket is a service request on a client's
installation; it reuses what exists instead of duplicating it: the visit is a calendar
task, hours and expenses are the phase 3 ones, and it is closed with the usual signed work
report, offline too. Closing it means choosing how it is invoiced, and it enters the
invoicing list under the same unique index, so neither the ticket nor its reports can be
invoiced twice. Maintenance contracts carry their fee and generate the scheduled visits.

Phase 6 adds people, vehicles and equipment, and external collaborators: leave requests
(offline too), the hourly cost with its history, measuring instruments whose calibration
is always visible in the work report, and assignments to outside firms with their invoices
counted in the job's cost.

Phase 7 adds messages and a client portal. Wisper prepares WhatsApp messages from templates
(appointment reminders, reports to sign, payment reminders) and opens the chat with the text
ready; a person always presses send, and Wisper asks afterwards whether it went. Phone
numbers written in any form become the right WhatsApp number with the same rules on server,
phone and PC. The portal lets a client's contact sign in with an email code and see only what
the studio published for their company: accept a quote choosing the optional items, sign a
work report with a finger, download invoices and documents, open and follow service requests.
It costs nothing to run: the page is a static file on Netlify, the data goes through a
separate Google Apps Script (so the main sheet's script address never appears in a page
clients see), and the NAS fetches the requests itself, so nothing is opened on the home
router. Behind Google the client's IP address doesn't arrive, so neither the access log nor
the signature evidence records it; there are no cookies either.

Phase 8 closes the plan with integrations, settings and the final checks before the switch.
An Integrations page lists every connection (Google gateway, portal, VAT number check, app
updates, calendar feed, backups) with its state, last check, what leaves the NAS and its cost
(all 0 €); a broken one shows in red with "Try now". The calendar can be added to Google or
Outlook through a private address that phones read at home; reading it from outside goes
through the portal script and is off by default. Search now looks inside files (PDF, Word,
Excel, DXF). Clients and suppliers can be imported from a CSV or Excel file, everything can be
exported as one ZIP (only at home), each person picks their dashboard tiles, and modules can
be switched off. Backups can be encrypted, are checked automatically every 30 days (integrity,
row counts, file hashes, the off-site copy's fingerprint) and a manual restore test is logged
every 90 days. A checklist of 77 rows tracks the tests before the switch evening. Ten years of
realistic fake data stay within the agreed times on the NAS (dashboard about 0.4 s, export of
everything about 10 s).

The office computer can sign in with the phone, the way WhatsApp links devices: the sign-in page
shows a QR code, the phone (Menu › Connect a computer) scans it, asks for confirmation with the
computer's name, and the computer is in. The code holds only a random id and the computer's
public key; the server hands the access key and the Google address to the computer encrypted for
that key (ECDH P-256, HKDF, AES-GCM), and only on the office network. The QR encoder is written
by hand and checked with ZXing (`docs/gestionale/collega-qr.md`).

## What changed

The first Wisper, built for NGN Hacks 2026, was voice only: a wake word, a
conversation, a row in the sheet. When my father tried it, the answer was "lascia
stare la voce, facciamola a mano", leave the voice, let's do it by hand. So the
voice is gone, all of it: wake word, recogniser, Gemini, the listening service,
the location. What was worth keeping stayed: the on-disk queue that never loses
a report, and the sheet as the single place where data lives.

## Three pieces

**The phone** (`app/`, Kotlin, Compose). Opens on *Oggi*: is today's report
written, which days of the week are missing, what still needs a signature. A
report is three short steps (who, hours and road, the work) and a summary, with
the total counting up at the bottom while you fill it in. In Pleya you create a
report and then reopen it to add hours and photos; the first thing my father
said was "this is one step too many".

- The system remembers so you only confirm: the last clients and jobs as big
  cards, "Come ieri" to copy the last report, last time's kilometres, the last
  rate used for that client. Steppers in half hours, no drop-downs.
- Today is the default date. A client or job typed in that does not exist yet is
  created by the sheet, with its code.
- Hours: work, extra, travel. Kilometres. Expenses with photos of the receipts,
  taken there and then or added later by reopening the report.
- The client signs with a finger on the phone. No QR code: in Pleya the client
  frames a code with their own phone, and my father's verdict was "even more
  complicated". A signed report is locked until it is put back to draft, which
  removes the signature.
- Everything goes to a file first and WorkManager sends it when there is signal,
  even with the app closed. Without signal a calm grey pill says so: "1
  rapportino parte appena c'è rete". Red only if the sheet refuses something.
- **The office on the phone too** (0.4.0, `docs/telefono-ufficio.md`): a bottom
  bar *Oggi · Rapportini · Ufficio*. *Ufficio* opens on the month end like the
  computer (ready to invoice per client, **Prepara riepilogo** with the real PDF
  as preview, send by email or share, **Segna fatturati** with Annulla), then
  jobs (budget, margin, the five tabs, Drive documents), clients and every
  setting. *Rapportini* has search, months, filters and multi-select; an opened
  report has one yellow button per state and the computer's ⋯ menu. The PDFs are
  made on the phone from the same templates as the computer (`pc/ui/documenti.js`
  copied into the app at build time), printed by a hidden WebView. State changes
  queue offline like reports; emails, clients, jobs and settings need signal, and
  an email is never retried by itself.

**Wisper Ufficio** (`pc/`, C# .NET 8, WebView2, built like Pactum). The main
program, because invoicing is done at a desk. One file, `WisperUfficio.exe`, with
the .NET runtime and the interface inside. The first time it is opened it installs
itself for the current user, no administrator: it copies itself to
`%LOCALAPPDATA%\Programs\WisperUfficio` (outside OneDrive, which locks files and
would break updates), adds *Wisper Ufficio* to Start and the Desktop and to
*Settings › Apps*, from where it can be removed.

- *Fine mese*, the home: what is ready to invoice, one card per client
  (Elettrodinamica is one client, whoever the work was for) with **Prepara riepilogo**: the PDF
  previewed on the left, sent by email on the right. Then **Segna fatturati**.
- *Rapportini*: grouped by who pays, with totals; search, month and *Tutti | Da
  fatturare | Da firmare*. A side panel shows one report and one yellow button,
  the thing to do now: Modifica, Invia al cliente or Segna fatturato.
- *Commesse*: open, suspended and closed, with the hidden ones counted instead of
  silently filtered. Hours against the budget (warning at 85%, over at 100%),
  expected value, cost, margin, what is ready to invoice, documents in Drive.
- *Clienti* and *Impostazioni*: groups and rates, ACI cost per km, your hourly
  cost, letterhead, your signature.
- Two PDFs printed by WebView2: the single report (laid out like Pleya's, no
  prices unless asked) and the month's summary with totals. Sent by email from
  the sheet owner's Gmail, or "segna come inviato senza email".

**The sheet** (`apps-script/Code.gs`). Sheets *Rapportini*, *Clienti*,
*Commesse*, *Impostazioni* (plus *Accessi* and *Dispositivi*), and a *Wisper* folder in Drive for receipts,
signatures and job documents. It is the only place where money is computed, so
phone and computer can never show two different totals. Nothing answers without
the code.

## Look

Since 1.3.0 the look is the design called Fai (`docs/gestionale/fai.md`, prototypes
in `docs/prototipo/Fai-*.dc.html`): the home screen shows the most important thing on
a yellow card, then six coloured actions under "What do you want to do?", then what
needs fixing. White background, grey borderless cards, large radii, Plus Jakarta Sans
(SIL OFL, bundled, also used offline; PDFs keep Figtree), light and dark themes.
`docs/aspetto.md` is the older general guide (research, principles, every screen),
still valid for texts and behaviour. No permanent help text: the first time, both apps open a guided
tour on the real screens with example data, and it can be replayed from the
settings.

## Money

- **Elettrodinamica** is a client with a fixed rate (`TARIFFA_FISSA` 30 €/h),
  travel time not paid, kilometres paid. Work done for Elettrodinamica at other
  companies is billed to Elettrodinamica: the end customer does not matter.
- **Free rates.** Every other client has none: the rate is typed in the report,
  and the sheet remembers it: next time the phone proposes it already written
  ("L'ultima usata per Rossi Impianti"). Any client can be given a fixed rate.
- **Job budget**, as the studio writes it: planned hours × hourly price = budget;
  hours × hourly cost = planned cost; the difference is the margin (30 − 22 = 8 €/h).
  Any two of hours, price and budget give the third. A job's price is proposed
  as the rate in its reports (still editable); a job without one takes the rate
  of its first report, from phone or computer. The hourly cost comes from the
  client's optional fixed cost (`COSTO_FISSO`, typed by hand for Elettrodinamica),
  then the job's, then the setting. Travel hours are not costed separately: the
  hourly cost already includes them. Elettrodinamica's jobs always use its fixed
  rate and cost.
- **Kilometres** at the ACI rate for the Volvo XC40 (0,76 €/km to start with; to
  be checked every January against the ACI table, it is a setting). A job can
  have its own €/km (`EURO_KM` on the job), which wins over the setting.
- **Job codes**: two-digit year, `ST` (Studio Tecnico GM) and a number that
  keeps counting across years: 26ST001, …, 26ST046, 27ST047. The code is shown as
  soon as a job is created, also on the phone offline (it proposes the next
  number; if the computer took it meanwhile, the sheet gives the next free one).
  The *COMMESSA* column of *Rapportini* holds the code, and summaries and PDFs
  show the code, not the description.
- **Up to 0.3.4** there were groups (*Elettrodinamica*, *Privato*) with end
  customers inside Elettrodinamica, and codes like P2601. The first request after
  pasting the 0.3.5 script fixes the sheet once (`aggiornaStruttura`): it creates
  the Elettrodinamica client, moves the end customers' reports and jobs to it
  (their rows stay, hidden, with `ACCORPATO_IN`, and their names become
  aliases), gives old jobs a 26ST code (the old one stays in
  `CODICE_PRECEDENTE`) and writes the code in the *COMMESSA* column.
- Rates are **frozen in the row**: changing the ACI cost in January does not
  rewrite July.
- Work hours at the rate, extra hours at the rate plus the group's surcharge,
  travel only if paid, km if refunded, expenses as they are. Each piece is
  rounded to the cent before adding up, so the total on the PDF is the exact sum
  of the lines above it. The same formula lives in the script, the app and the
  office program, and all three are tested on the same cases
  (`apps-script/prove/casi-calcolo.json`).

## Setting it up

1. **The sheet.** In the spreadsheet: Extensions → Apps Script, paste
   `apps-script/Code.gs`, run `preparaFoglio()` once. It adds the missing sheets
   and columns without touching existing ones, and writes the CODE in the log.
   Deploy → New deployment → Web app, execute as *me*, access *Anyone*. The sheet
   should belong to whoever sends the emails: they leave from its owner's Gmail.
2. **The phone.** The first screen asks for the sheet address and the code; both
   can be changed later from the settings, so a new code does not need a new app.
   The address lives in `C:\Users\andre\wisper-keys\wisper.properties`
   (`sheetUrl=https://script.google.com/macros/s/.../exec`), outside the repo, and
   goes into debug builds only. A release APK carries it only if asked for, to
   install by hand at home: `gradlew :app:assembleRelease -PconIndirizzo`. The
   phone saves it on first start, so later updates without it keep working.
3. **The computer.** `powershell -ExecutionPolicy Bypass -File pc\prove\crea-pacchetto.ps1`
   makes `pc/dist/WisperUfficio.exe`, a single file. Put it anywhere you can
   write (Desktop, Documents: it replaces itself when it updates), start it,
   paste address and code in *Impostazioni*. The code is stored encrypted with
   the Windows user's DPAPI. `-ConIndirizzo` puts the address inside, for a home
   copy only. `WisperUfficio.exe --stampa-prova file.html file.pdf` tells you
   whether PDFs print on that computer.

**Connecting the computer from the phone.** *Impostazioni › Collega il computer* on the
phone asks the script (`collegaComputer`) to email the sheet owner a small file,
`Collega Wisper Ufficio.wisper`, with the address and the code. Opening it on the office
computer (double click: the installer associates `.wisper` with the program, per user)
connects Wisper Ufficio and deletes the file; *Impostazioni › Usa il file dell'email* does
the same by hand. The email only ever goes to the owner. A program already open notices
the new connection on its next call to the sheet. The same email carries the link to the
latest `WisperUfficio.exe`, so a computer without Wisper Ufficio installs it first (it
installs itself when opened, and that also registers `.wisper`) and then opens the file.

**The address never goes into what is published.** GitHub releases are public
and anything inside an APK or an exe can be read. `strumenti\rilascio.ps1`
refuses to publish if it finds the address in the APK's code or if the exe says
it carries one (`WisperUfficio.exe --indirizzo-incluso` exits with 3).

**Access log.** Every request to the script leaves a row in the *Accessi* sheet:
when, outcome, action, device name, app version, device id. Phone and computer
create their id on first start and send it with every call; *Dispositivi* lists
them with first and last access, and a NOTE column for who owns each. Google
does not give the script the caller's IP address, so there is none. The owner of
the sheet (and anyone in the `EMAIL_AVVISI` setting) gets an email when an
unknown device gets in with the right code, when a request with the right code
does not say who it is (once a day, once the apps have been updated for two
days), and after 5 wrong codes in an hour (once every 6 hours). The code itself
is never written down. Wrong codes beyond 50 an hour are only counted, so
nobody can fill the sheet. Rows beyond 60,000 (about a year) are trimmed.

**Text stays text.** Sheets reads what it receives as if someone typed it:
`01234567890` becomes a number and loses its zero, `=...` becomes a formula. The
script writes VAT numbers and phones, values starting with `= + - @` and
digit-only codes starting with 0 with the apostrophe that marks text
(`perLaCella`). VAT numbers and phones that had already turned into numbers are
read back right and fixed in the sheet on the first request.

After every change to `Code.gs`: Deploy → Manage deployments → edit → New
version, or the address keeps serving the old code.

**Permissions.** The script needs to know the sheet owner's email (connect-computer
email, access-log notices, "send it to me"). `Session.getEffectiveUser()` needs the
`https://www.googleapis.com/auth/userinfo.email` scope; a project whose
`appsscript.json` lists `oauthScopes` by hand without it fails with "Le autorizzazioni
specificate non sono sufficienti". The script then asks Drive who owns the sheet.
A hand-written `oauthScopes` list is best removed altogether: on the real sheet it also lacked
`script.send_mail`, and every email failed. Without the list Google derives the scopes from the code; after
changing `appsscript.json`, run `autorizza()` (tick "Select all") and deploy a new version.
Run `autorizza()` from the editor after pasting a new version: Google asks for any
missing permission, and the execution log says whether the owner's email can be read
and how many emails are left for the day. It changes nothing in the sheet.

## Updates

Both apps update themselves, and since 1.1.0 (3 November 2026) **the NAS tells
them when**: they no longer check on their own every hour. The server reads
`aggiornamento.json` from the latest GitHub release every 10 minutes
(`server/src/versioni.js`), verifies its signature with the same public key the
apps carry, and announces the versions in two silent ways: every `/exec` answer
carries a small `versioni` field (also through the Google door and in error
answers), and while an app is open at home it keeps a long request open on
`/campanello`, which the server answers the moment the list changes. An app
that sees it is behind downloads the new version from GitHub exactly as before.
The list (`aggiornamento.json` in the latest GitHub release) gives the
versions, where to download them, their size and SHA-256, **signed** with an
ECDSA key whose private half lives only in `wisper-keys`
(`aggiornamenti-privata.pem`). The apps carry the public half and ignore any
list that does not verify, so a stolen GitHub account is not enough to push a
program onto my father's phone or computer.

- **Computer.** If there is a newer version it downloads the exe, checks the
  hash, renames the running exe to `.vecchio` (Windows allows it) and puts the
  new one in its place. The sidebar says "Versione X pronta" with *Riavvia*;
  otherwise it starts with the new version next time.
- **Phone.** It downloads the APK, checks the hash and installs it through
  Android's PackageInstaller, which also refuses anything not signed with the
  app's own key. It installs only when the app is closed or in the background
  and no report is half written. The very first update asks for two taps
  (allow installs from Wisper, then *Update*); from then on, on Android 12 and
  later, updates install with no question at all.

**Publishing a version.** Raise `versionCode`/`versionName` in
`app/build.gradle.kts` and `Version` in the `.csproj`, then
`powershell -ExecutionPolicy Bypass -File strumenti\rilascio.ps1` builds the signed APK, the exe and the signed list in `dist/rilascio/vX.Y.Z/`; add
`-Pubblica` to create the GitHub release. Within ten minutes the NAS notices and
tells both apps.

**Keys.** `wisper-keys\wisper-release.jks` signs the APK: if it is lost, the
next version cannot be installed over the old one (uninstall and reinstall,
data on the sheet is safe). Keep a copy of the whole `wisper-keys` folder
somewhere that is not this computer.

## Trying it without the real sheet

```
node apps-script/prove/finto-google.js
node pc/prove/finto-ponte.js
```

The first runs `Code.gs` unchanged over in-memory sheets, Drive and Gmail, on
port 8765 with code `prova`, seeded with a few clients, jobs and reports; emails
land in `apps-script/prove/posta-finta/`. The second imitates the office
program's bridge on port 8790, so the interface opens in any browser; PDFs are
printed by headless Edge into `pc/prove/stampe/`. A debug build of the app talks
to `http://10.0.2.2:8765/exec` from the emulator.

Tests: `node --test "apps-script/prove/*.test.js"`, `node --test "pc/prove/*.test.js"`,
`gradlew :app:testDebugUnitTest`.

Updates can be tried locally: build a higher version
(`crea-pacchetto.ps1 -Versione 0.3.1 -Uscita DIR`, or
`gradlew assembleDebug -PcodiceVersione=4 -PnomeVersione=0.4.0`), sign the list
with `node strumenti/firma-aggiornamento.js --cartella DIR --indirizzo http://...`,
serve the folder over HTTP and point the apps at it
(`WisperUfficio.exe --aggiornamenti http://localhost:PORT/aggiornamento.json`,
`gradlew assembleDebug -PaggiornamentiUrl=http://10.0.2.2:PORT/aggiornamento.json`).
Plain http is accepted only from the computer itself.

## Things worth knowing

**One user.** One sheet, its owner's. A second phone gets its own name in the
settings, nothing more.

**The code is a shared secret, not an account.** Anyone with the address and the
code can read and write. `cambiaCodice()` in the script makes a new one.

**Not done yet.** The monthly summary does not yet copy the layout of the Excel
sheet my father uses today. Ticket, calendar, credentials and the whole sales,
purchases and accounting side of Pleya are deliberately left out for now.

**How this was built.** The product calls are mine and my father's, the code is
Claude's. My job was deciding what it should do, what it should leave out, and
what it must never get wrong.
