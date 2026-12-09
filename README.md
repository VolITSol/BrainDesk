# BrainDesk – ELSTA Ticket & Knowledge Portal

Internes IT-Support-, Change-Request- und Wissensdatenbank-Portal für die ELSTA-Standorte
**Kaindorf · Tuzla · Dessau · Lünen · Trumau**.

- **Erst nachschlagen, dann fragen:** Wissensdatenbank mit PostgreSQL-Volltextsuche (live, HTMX)
  und *Smart Deflection* (Lösungsvorschläge, während man ein Ticket tippt).
- **Drei Wege zur IT:** Störung · Bestellung/Berechtigung (mit Freigabe-Workflow) · Idee/Change Request per KI.
- **KI-Agent für Change Requests:** versteht Freitext **und** Handskizzen/Screenshots (Vision-LLM),
  stellt bei Bedarf 1–3 einfache Rückfragen und erzeugt ein strukturiertes Lastenheft.
- **Freigaben mit einem Klick** für Führungskräfte ("Meine Freigaben").

## Schnellstart

### Variante A – ohne lokales Java (nur Docker)
```bash
docker compose --profile app up --build
# Port 8080 belegt?  BRAINDESK_PORT=8088 docker compose --profile app up --build
```
→ http://localhost:8080

### Variante B – Entwicklung mit Live-Reload
Voraussetzung: Java 21.
```bash
docker compose up -d          # nur PostgreSQL
./mvnw quarkus:dev            # Windows: mvnw.cmd quarkus:dev
```
→ http://localhost:8080 · Dev-UI: http://localhost:8080/q/dev-ui

Flyway legt Schema **und Demo-Daten** automatisch an (`V1__init_schema.sql`).

### Demo-Benutzer (Switcher oben rechts in der Navbar)
| Name | Rolle | Standort | Führungskraft |
|---|---|---|---|
| Anna Berger | USER | Kaindorf | Markus Hofer |
| Emir Hadžić | USER | Tuzla | Sabine Krüger |
| Markus Hofer | APPROVER | Trumau | – |
| Sabine Krüger | APPROVER | Dessau | – |
| Lukas Wagner | IT_AGENT | Lünen | – |

Tipp zum Ausprobieren: Als **Emir** das Ticket *ELSTA-2026-0004* öffnen und die KI-Rückfragen beantworten →
die Idee wandert automatisch zu **Sabine** in „Meine Freigaben“ → nach der Freigabe übernimmt **Lukas**.

## KI-Konfiguration

Ohne API-Key läuft BrainDesk im **Demo-Modus** (regelbasierter Agent) – sofort testbar.
Mit Key wird automatisch das Vision-LLM verwendet:

| Variable | Bedeutung | Default |
|---|---|---|
| `OPENAI_API_KEY` | OpenAI-Key (Default-Provider) | – |
| `ANTHROPIC_API_KEY` | Anthropic-Key | – |
| `BRAINDESK_AI_PROVIDER` | `openai` oder `anthropic` (zur Laufzeit) | `openai` |
| `OPENAI_MODEL` / `ANTHROPIC_MODEL` | Modellname | `gpt-4.1` / `claude-sonnet-5-5` |
| `BRAINDESK_AI_MODE` | `auto` · `live` · `mock` | `auto` |

Fällt der KI-Dienst aus (Timeout, falscher Key …), arbeitet der Agent mit der Regel-Analyse weiter und
hinterlässt eine **interne Notiz** für die IT – der Workflow bleibt nie hängen.

## Architektur

```
com.elsta.braindesk
├── entity       JPA/Panache-Entities + Enums (Ticket, TicketComment, TicketAttachment, KnowledgeArticle, AppUser)
├── repository   Panache-Repositories (u. a. PostgreSQL-Volltextsuche mit gewichtetem tsvector)
├── service      Business-Logik: TicketService, TicketWorkflow (State-Machine), AttachmentService, KnowledgeService
├── ai           ChangeRequestAiService (Pipeline), LlmChangeRequestAnalyzer (LangChain4j, Vision),
│                MockChangeRequestAnalyzer (Fallback), AiSettings
├── security     CurrentUser, UserResolver (Mock oder Entra ID), AuthSettings, AccessPolicy (Sichtbarkeit & Rechte)
├── resource     UI-Controller (Qute + HTMX), JSON-API /api/v1, Fehler-Mapper
└── web          Type-safe Templates (@CheckedTemplate), View-Models, Template-Extensions
```

**Stack:** Java 21 · Quarkus 3.40 (LTS) · Hibernate ORM Panache · PostgreSQL 17 · Flyway · Qute ·
HTMX 2 · Tailwind CSS 4 · Lucide Icons · LangChain4j (OpenAI + Anthropic) · SmallRye Health/OpenAPI.

### Workflow (State-Machine `WorkflowAction`)
```
INCIDENT:         OPEN → IN_PROGRESS → RESOLVED  (↺ REOPEN)
SERVICE_REQUEST:  PENDING_APPROVAL → APPROVED | REJECTED → IN_PROGRESS → RESOLVED
CHANGE_REQUEST:   DRAFT_AI_REVIEW ⟲ (KI-Rückfragen) → PENDING_APPROVAL → APPROVED | REJECTED → IN_PROGRESS → RESOLVED
```
Jede Aktion definiert erlaubte Ausgangsstatus, Zielstatus und *wer* sie auslösen darf
(Ersteller · Genehmiger · IT · System). Ohne hinterlegte Führungskraft wird automatisch freigegeben.
Optimistic Locking (`@Version`) verhindert, dass Freigabe und IT-Bearbeitung sich überschreiben.

### Was wir aus Redmine 7 übernommen haben
| Redmine | BrainDesk |
|---|---|
| `WorkflowRule` (Rolle × Tracker × alter/neuer Status) | typsichere Tabelle `WorkflowAction` mit Capacities |
| `Journal` / `JournalDetail` (Audit-Trail) | `TicketComment` mit `kind=STATUS_CHANGE`, `old_status`/`new_status` |
| Private Notes | interne Notizen (`internal=true`, nur IT sichtbar) |
| `Issue#visible?` | zentrale `AccessPolicy` |
| Attachments mit Digest | Upload mit SHA-256, Magic-Byte-Prüfung, Größenlimit |
| Tracker | `TicketType` mit eingebautem Freigabe-Verhalten |

Bewusst **nicht** übernommen: frei konfigurierbare Custom Fields, Projekte/Versionen, Zeiterfassung –
für Endanwender:innen wäre das Clutter. Erweiterbar, wenn nötig.

## Anmeldung mit Entra ID
Ohne Konfiguration läuft BrainDesk mit **Mock-Auth**: Benutzer-Umschalter in der Navbar, nur für Demo und Entwicklung.
Mit `BRAINDESK_ENTRA_ENABLED=true` meldet sich jede Person mit ihrem Microsoft-Konto an (OpenID Connect,
Authorization-Code-Flow). Der Umschalter verschwindet, `/switch-user` ist gesperrt.

**Zuordnung zum BrainDesk-Benutzer** (`EntraUserResolver`):
1. über die Entra-Objekt-ID (`oid` → `app_user.external_id`),
2. sonst über den Anmeldenamen (UPN) = E-Mail eines bestehenden, noch nicht verknüpften Benutzers → wird verknüpft,
3. sonst wird die Person als Mitarbeiter:in angelegt (Standort `BRAINDESK_DEFAULT_LOCATION`; abschaltbar mit
   `BRAINDESK_ENTRA_AUTO_PROVISION=false`, dann erscheint „Kein Zugang“).

Name und Rollen werden bei jeder Anmeldung aus Entra übernommen. Deaktivierte Benutzer (`active = false`) sehen „Kein Zugang“.

**Rollen = Entra-App-Rollen** (`BRAINDESK_ENTRA_ROLES=true`, Standard; mit `false` pflegt man Rollen nur in der Datenbank):

| Wert der App-Rolle | BrainDesk |
|---|---|
| `IT_AGENT` | IT-Team (Warteschlange, interne Notizen, Wissenspflege) |
| `APPROVER` | Abteilungsleitung (Freigabe Stufe 1) |
| `MANAGING_DIRECTOR` | Geschäftsführung (Freigabe Stufe 2, zugleich Freigeber:in) |
| `HR` | Personalabteilung (beobachtet On-/Offboarding) |
| keine | Mitarbeiter:in |

Vorgesetzte, Abteilung und Funktion kommen nicht aus dem Token. Sie bleiben in der Datenbank (später: Abgleich über Microsoft Graph).

### Einrichtung in Entra (einmalig, im Entra Admin Center)
1. **App-Registrierung** → *Neue Registrierung*: Name `BrainDesk`, *Nur Konten in diesem Organisationsverzeichnis*,
   Umleitungs-URI (Plattform **Web**): `https://<host>/auth/callback`.
2. **Authentifizierung** → zweite Umleitungs-URI `https://<host>/logged-out` (Ziel nach dem Abmelden).
3. **Zertifikate & Geheimnisse** → *Neuer geheimer Clientschlüssel*. Wert sofort kopieren, **Ablaufdatum notieren**
   (danach ist keine Anmeldung mehr möglich, bis ein neuer Schlüssel in `deploy/.env` steht).
4. **App-Rollen** → die vier Rollen aus der Tabelle anlegen (Zulässige Mitgliedstypen: Benutzer/Gruppen, Wert exakt wie oben).
5. **API-Berechtigungen**: Microsoft Graph, delegiert `openid`, `profile`, `email`, `offline_access`, Administratorzustimmung erteilen.
6. **Unternehmensanwendungen** → BrainDesk → *Benutzer und Gruppen*: Rollen zuweisen. Optional unter *Eigenschaften*
   „Zuweisung erforderlich“ = Ja, dann kommen nur zugewiesene Personen (bzw. Gruppen) überhaupt bis zu BrainDesk.
7. **Token-Konfiguration** → *Gruppenanspruch hinzufügen* → **Der Anwendung zugewiesene Gruppen**, im ID-Token
   *Gruppen-ID*. Diese Gruppen BrainDesk unter *Unternehmensanwendungen → Benutzer und Gruppen* zuweisen.
   Nur so bleibt der Anspruch klein (bei über 200 Gruppen schickt Entra sonst keine Gruppen mehr mit, BrainDesk
   warnt dann im Log). Die Mitgliedschaften werden bei jeder Anmeldung übernommen.

### Einschalten auf dem Server
In `deploy/.env` (siehe `deploy/.env.example`) eintragen: `ENTRA_TENANT_ID` (Verzeichnis-ID), `ENTRA_CLIENT_ID`
(Anwendungs-ID), `ENTRA_CLIENT_SECRET`, dann `BRAINDESK_ENTRA_ENABLED=true` und neu starten
(`docker compose … up -d`). Fehlt ein Wert, bricht der Start mit einer klaren Meldung ab.

Die Basic-Auth-Sperre von Caddy bleibt zunächst davor. Erst wenn die Anmeldung funktioniert, `CADDYFILE=Caddyfile.entra`
in `deploy/.env` setzen und `docker compose … up -d caddy` ausführen. Dann ist BrainDesk ohne zweites Passwort erreichbar.

Technik: `quarkus-oidc` (`application-type=web-app`), Sitzung als verschlüsseltes Cookie mit ID- und Refresh-Token
(läuft bei Aktivität weiter), öffentlich nur `/q/health`, `/static/*`, `/logged-out`. HTMX-Anfragen mit abgelaufener
Sitzung bekommen 499, `app.js` lädt dann die Seite neu und leitet so zur Anmeldung.

## Wissensräume, Rollen und Sichtbarkeit
Wissen ist in **Wissensräume** gegliedert (z. B. *IT*, *Qualität*), jeder mit eigenen, verschachtelbaren Kategorien.
Räume, Kategorien und Rollen pflegt man unter **Verwaltung** (`/admin`), nicht im Code.

| Rolle im Raum | darf |
|---|---|
| Mitglied | liest Inhalte mit Sichtbarkeit „Wissensraum“ |
| Redaktion | schreibt und pflegt Artikel, sieht alles im Raum |
| Bearbeitung | bearbeitet Anfragen an den Bereich (ab Phase 2) |
| Verantwortung | wie Redaktion, dazu Rollen, Kategorien und Texte des Raums |

Rollen bekommen Personen oder **Entra-Gruppen**. Gruppen registriert ein Admin mit Objekt-ID unter `/admin`;
wer drin ist, kommt bei der Anmeldung aus dem Gruppenanspruch (siehe Entra, Schritt 7). IT-Agenten sind
Plattform-Admins (Räume anlegen, Gruppen registrieren, jeden Raum verwalten) und automatisch Verantwortliche
und Bearbeiter des Raums *IT*. Eingeschränkte Inhalte anderer Räume lesen sie damit **nicht**.

| Sichtbarkeit | lesen dürfen |
|---|---|
| Intern | alle Mitarbeitenden der ELSTA Gruppe |
| Standort | Mitarbeitende der gewählten Standorte |
| Wissensraum | Mitglieder (und alle anderen Rollen) des Raums |
| Vertraulich | nur benannte Personen und Gruppen; **wird nie an die KI geschickt** (Antwort dann als Zitat) |

Die Redaktion eines Raums sieht immer alles darin. Die Regel steht zweimal im Code und muss gleich bleiben:
`Viewer.canRead` (Java, mit `ViewerTest`) und `VisibilityFilter` (SQL für Listen, Volltext- und Vektorsuche).
Sie gilt in Liste, Suche, Antwort, Ticket-Vorschlägen und API. Nicht lesbare Artikel liefern 404.
Jeder Artikel hat eine verantwortliche Person und ein Prüfdatum (Standard: 12 Monate). Ist es erreicht,
steht er in der Wissenspflege der Redaktion.

## Sprachen (DE · EN · SL · BS)
Die Oberfläche gibt es auf Deutsch, Englisch, Slowenisch und Bosnisch. Gewählt wird über den Umschalter in der
Navbar (Cookie `bd_lang`, 1 Jahr), sonst über die Browsersprache (`Accept-Language`, `hr`/`sr` → Bosnisch), sonst Deutsch.

- Texte: `src/main/resources/i18n/messages.properties` (Deutsch = Quelle und Fallback) und `messages_en|sl|bs.properties`.
  In Templates `{i18n:t('key', arg…)}`, in Java `I18n.t("key", arg…)`, in `app.js` `i18n('key')` (Keys `js.*`).
- Formular-Katalog (`RequestCatalog`): Labels/Optionen bleiben deutsch im Code und in den gespeicherten Daten;
  angezeigt wird die Übersetzung über `f.<slug>` (`I18n.text(...)`).
- Timeline-Einträge des Systems werden als Key + Argumente gespeichert (`I18n.stored`) und für jede:n Leser:in
  in deren Sprache angezeigt. Ältere Einträge, Kommentare, Ticket-Titel und Wissensartikel bleiben, wie sie geschrieben wurden.
- Der KI-Assistent antwortet in der Sprache der anfragenden Person.

## Wissen, das sich selbst pflegt
PostgreSQL mit **pgvector** (eigenes Image `deploy/postgres`) und ein lokales Embedding-Modell
(**multilingual-e5-small**, ONNX, läuft im Java-Prozess – keine Daten verlassen den Server). Das Modell wird beim
Docker-Build heruntergeladen (`Dockerfile`, Stage `model`, SHA-256 geprüft). Für `quarkus:dev` ohne Docker:
`model.onnx` (= `onnx/model_quantized.onnx`) und `tokenizer.json` von `Xenova/multilingual-e5-small` nach
`models/multilingual-e5-small/` legen – ohne Modell läuft BrainDesk normal weiter, nur ohne die Funktionen unten.

- **Antworten statt Trefferlisten:** Über den Suchtreffern steht eine Antwort mit nummerierten Quellen. Mit KI-Key
  (OpenAI/Anthropic) formuliert die KI sie nur aus den gefundenen Abschnitten (gekennzeichnet „KI-generiert“),
  ohne Key wird der passendste Abschnitt zitiert. Suche = Volltext + semantisch (sprachübergreifend), per RRF gemischt.
- **Artikel aus gelösten Tickets:** Wird dieselbe Störung zum 3. Mal gelöst (Ticket-Ähnlichkeit ≥ 0,90) und gibt es
  keinen passenden Artikel, entsteht ein Entwurf aus Problembeschreibungen + IT-Lösungskommentaren (mit KI-Key als
  fertige Anleitung). IT prüft ihn unter **Wissenspflege** (`/kb/maintenance`) und veröffentlicht oder verwirft ihn.
- **Veraltetes Wissen erkennen:** Ein Artikel wird zur Prüfung markiert bei ≥ 3 Signalen seit der letzten Prüfung –
  „Hat nicht geholfen“ oder eine Störung, die jemand innerhalb von 24 h nach dem Lesen zum selben Thema meldet –
  sowie bei Screenshots in Artikeln, die seit über einem Jahr nicht angefasst wurden. „Ist aktuell“ oder Bearbeiten
  setzt die Markierung zurück.
- Schwellen in `application.properties` (`braindesk.semantic.*`, `braindesk.kb.*`).

## MCP-Schnittstelle für andere KI-Assistenten
Copilot, Claude, Claude Code und andere KI-Assistenten im Unternehmen können BrainDesk über das
[Model Context Protocol](https://modelcontextprotocol.io) direkt nutzen – immer **im Namen einer Person und mit
genau deren Rechten**.

- **Endpunkt:** `https://<host>/mcp` (Streamable HTTP).
- **Anmeldung:** persönlicher Zugangsschlüssel im Header `Authorization: Bearer bd_…`. Jede Person erstellt und
  widerruft ihre Schlüssel selbst unter **Zugang für KI-Assistenten** (`/account/tokens`, Stecker-Symbol in der
  Navbar): Bezeichnung, *nur lesen* oder *lesen und schreiben*, Laufzeit 30/90/365 Tage, höchstens 10 aktive.
  Gespeichert wird nur der SHA-256-Hash; der Schlüssel wird einmal angezeigt. Ein Schlüssel kann keine weiteren
  Schlüssel erstellen. Derselbe Schlüssel gilt auch für die JSON-API (`/api/v1/...`).
- **Werkzeuge:**

  | Werkzeug | Zweck | Recht |
  |---|---|---|
  | `search_knowledge` | passende Abschnitte und Artikel (Volltext + semantisch, sprachübergreifend) | lesen |
  | `get_article` | ganzer Artikel als Markdown | lesen |
  | `list_my_tickets`, `get_ticket` | eigene / beobachtete Tickets mit öffentlichem Verlauf | lesen |
  | `create_ticket` | Störung oder Service-Anfrage („Sonstiges“, mit Begründung → Freigabe) | schreiben |
  | `add_comment` | Kommentar, z. B. Antwort auf Rückfragen des KI-Agenten | schreiben |
  | `submit_idea` | Idee / Change Request – der BrainDesk-KI-Agent bewertet sie wie im Portal | schreiben |
- **Datenschutz und EU AI Act:** Vertrauliche Artikel und interne IT-Notizen gehen nie an einen Assistenten (auch
  nicht über die API mit Schlüssel). Alles, was ein Assistent anlegt oder kommentiert, steht im Verlauf als
  „Angelegt über den KI-Assistenten „…“ im Auftrag von …“.
- **Sprache** der Antworten: die Sprache, in der die Person den Schlüssel erstellt hat.
- **Einrichten**, z. B. in Claude Code:
  `claude mcp add --transport http braindesk https://<host>/mcp --header "Authorization: Bearer bd_…"`
- **Server:** Caddy lässt `/mcp` ohne Basic-Auth durch (der Authorization-Header gehört dort dem Schlüssel).
  `BRAINDESK_PUBLIC_URL` (in `docker-compose.prod.yml` aus `BRAINDESK_HOST` gesetzt) macht die Links in den
  Antworten absolut.

## Endpunkte
| Pfad | Zweck |
|---|---|
| `/` | Portal-Hub |
| `/kb`, `/kb/{id}`, `/kb/answer?q=` | Wissensdatenbank, Antwort mit Quellen |
| `/kb?space=<slug>` | Wissensraum |
| `/kb/maintenance`, `/kb/new`, `/kb/{id}/edit`, `/kb/suggestions/{id}` | Wissenspflege (Redaktion; Vorschläge aus Tickets: IT) |
| `/admin`, `/admin/spaces/{slug}` | Wissensräume, Rollen, Kategorien, Entra-Gruppen |
| `/tickets/new?type=INCIDENT\|SERVICE_REQUEST`, `/ideas/new` | Neue Anfragen |
| `/tickets`, `/tickets/{id}` | Liste / IT-Warteschlange, Detail (Timeline + Stepper + Lastenheft) |
| `/approvals` | Meine Freigaben |
| `/account/tokens` | Zugang für KI-Assistenten (persönliche Zugangsschlüssel) |
| `/mcp` | MCP-Schnittstelle (nur mit Zugangsschlüssel) |
| `/api/v1/...` | JSON-API (Swagger: `/q/swagger-ui`) |
| `/q/health` | Health-Checks |

## Tests
```bash
./mvnw test
```
Unit-Tests für die Workflow-State-Machine, den Fallback-KI-Agenten, die Entra-Rollen, die Sichtbarkeitsregeln (`ViewerTest`) und die Zugangsschlüssel (`ApiTokensTest`).

## Deployment
```bash
./mvnw package
docker build -f src/main/docker/Dockerfile.jvm -t elsta/braindesk-jvm .
docker run -p 8080:8080 -e DB_URL=jdbc:postgresql://<host>:5432/braindesk -e DB_USER=… -e DB_PASSWORD=… \
           -e OPENAI_API_KEY=… elsta/braindesk-jvm
```
