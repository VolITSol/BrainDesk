-- =====================================================================
--  BrainDesk – Initiales Schema
-- =====================================================================

-- ---------------------------------------------------------------------
--  Benutzer
-- ---------------------------------------------------------------------
CREATE TABLE app_user (
    id          BIGSERIAL PRIMARY KEY,
    name        VARCHAR(120) NOT NULL,
    email       VARCHAR(200) NOT NULL UNIQUE,
    location    VARCHAR(20)  NOT NULL,
    role        VARCHAR(20)  NOT NULL,
    department  VARCHAR(120),
    job_title   VARCHAR(120),
    manager_id  BIGINT REFERENCES app_user (id),
    -- Für spätere OIDC/Entra-ID-Zuordnung (oid / sub Claim)
    external_id VARCHAR(200) UNIQUE,
    active      BOOLEAN      NOT NULL DEFAULT TRUE,
    CONSTRAINT chk_user_location CHECK (location IN ('KAINDORF', 'TUZLA', 'DESSAU', 'LUENEN', 'TRUMAU')),
    CONSTRAINT chk_user_role CHECK (role IN ('USER', 'APPROVER', 'IT_AGENT'))
);

-- ---------------------------------------------------------------------
--  Wissensdatenbank
-- ---------------------------------------------------------------------
CREATE TABLE knowledge_article (
    id               BIGSERIAL PRIMARY KEY,
    title            VARCHAR(200) NOT NULL,
    category         VARCHAR(40)  NOT NULL,
    summary          VARCHAR(400),
    content_markdown TEXT         NOT NULL,
    tags             VARCHAR(400),
    updated_at       TIMESTAMP    NOT NULL DEFAULT now(),
    view_count       INTEGER      NOT NULL DEFAULT 0,
    helpful_count    INTEGER      NOT NULL DEFAULT 0,
    search_vector    TSVECTOR GENERATED ALWAYS AS (
        setweight(to_tsvector('german', coalesce(title, '')), 'A') ||
        setweight(to_tsvector('german', coalesce(tags, '')), 'A') ||
        setweight(to_tsvector('german', coalesce(summary, '')), 'B') ||
        setweight(to_tsvector('german', coalesce(content_markdown, '')), 'C')
    ) STORED
);
CREATE INDEX idx_kb_search ON knowledge_article USING GIN (search_vector);
CREATE INDEX idx_kb_category ON knowledge_article (category);

-- ---------------------------------------------------------------------
--  Tickets
-- ---------------------------------------------------------------------
CREATE SEQUENCE ticket_number_seq START 1;

CREATE TABLE ticket (
    id                     BIGSERIAL PRIMARY KEY,
    ticket_number          VARCHAR(30)  NOT NULL UNIQUE,
    type                   VARCHAR(30)  NOT NULL,
    status                 VARCHAR(30)  NOT NULL,
    priority               VARCHAR(20)  NOT NULL DEFAULT 'NORMAL',
    title                  VARCHAR(200) NOT NULL,
    description            TEXT         NOT NULL,
    business_justification TEXT,
    location               VARCHAR(20)  NOT NULL,
    creator_id             BIGINT       NOT NULL REFERENCES app_user (id),
    approver_id            BIGINT REFERENCES app_user (id),
    assignee_id            BIGINT REFERENCES app_user (id),
    ai_structured_spec     TEXT,
    ai_clarification_round INTEGER      NOT NULL DEFAULT 0,
    rejection_reason       TEXT,
    created_at             TIMESTAMP    NOT NULL DEFAULT now(),
    updated_at             TIMESTAMP    NOT NULL DEFAULT now(),
    approved_at            TIMESTAMP,
    resolved_at            TIMESTAMP,
    version                INTEGER      NOT NULL DEFAULT 0,
    CONSTRAINT chk_ticket_type CHECK (type IN ('INCIDENT', 'SERVICE_REQUEST', 'CHANGE_REQUEST')),
    CONSTRAINT chk_ticket_status CHECK (status IN ('DRAFT_AI_REVIEW', 'PENDING_APPROVAL', 'APPROVED', 'REJECTED',
                                                   'OPEN', 'IN_PROGRESS', 'RESOLVED')),
    CONSTRAINT chk_ticket_priority CHECK (priority IN ('NORMAL', 'HIGH'))
);
CREATE INDEX idx_ticket_creator ON ticket (creator_id);
CREATE INDEX idx_ticket_approver_status ON ticket (approver_id, status);
CREATE INDEX idx_ticket_status ON ticket (status);

CREATE TABLE ticket_attachment (
    id           BIGSERIAL PRIMARY KEY,
    ticket_id    BIGINT       NOT NULL REFERENCES ticket (id) ON DELETE CASCADE,
    comment_id   BIGINT,
    uploaded_by  BIGINT REFERENCES app_user (id),
    filename     VARCHAR(255) NOT NULL,
    content_type VARCHAR(120) NOT NULL,
    size_bytes   BIGINT       NOT NULL,
    source       VARCHAR(20)  NOT NULL DEFAULT 'UPLOAD',
    data         BYTEA        NOT NULL,
    sha256       VARCHAR(64),
    created_at   TIMESTAMP    NOT NULL DEFAULT now(),
    CONSTRAINT chk_attachment_source CHECK (source IN ('UPLOAD', 'SKETCH'))
);
CREATE INDEX idx_attachment_ticket ON ticket_attachment (ticket_id);

-- Timeline / Journal (inspiriert von Redmine journals + journal_details)
CREATE TABLE ticket_comment (
    id          BIGSERIAL PRIMARY KEY,
    ticket_id   BIGINT      NOT NULL REFERENCES ticket (id) ON DELETE CASCADE,
    author_id   BIGINT REFERENCES app_user (id),
    author_type VARCHAR(20) NOT NULL,
    kind        VARCHAR(20) NOT NULL DEFAULT 'COMMENT',
    body        TEXT        NOT NULL,
    internal    BOOLEAN     NOT NULL DEFAULT FALSE,
    old_status  VARCHAR(30),
    new_status  VARCHAR(30),
    created_at  TIMESTAMP   NOT NULL DEFAULT now(),
    CONSTRAINT chk_comment_author_type CHECK (author_type IN ('USER', 'AI_AGENT', 'APPROVER', 'IT_AGENT', 'SYSTEM')),
    CONSTRAINT chk_comment_kind CHECK (kind IN ('COMMENT', 'AI_QUESTION', 'AI_SPEC', 'STATUS_CHANGE', 'SYSTEM'))
);
CREATE INDEX idx_comment_ticket ON ticket_comment (ticket_id, created_at);

ALTER TABLE ticket_attachment
    ADD CONSTRAINT fk_attachment_comment FOREIGN KEY (comment_id) REFERENCES ticket_comment (id) ON DELETE SET NULL;

-- =====================================================================
--  Seed-Daten
-- =====================================================================

-- 5 Demo-User, einer pro Standort
INSERT INTO app_user (id, name, email, location, role, department, job_title, manager_id) VALUES
 (2, 'Markus Hofer',  'markus.hofer@elsta.local',   'TRUMAU',   'APPROVER', 'Operations',         'Leiter Operations',        NULL),
 (4, 'Sabine Krüger', 'sabine.krueger@elsta.local', 'DESSAU',   'APPROVER', 'Einkauf & Logistik', 'Bereichsleiterin Einkauf', NULL),
 (1, 'Anna Berger',   'anna.berger@elsta.local',    'KAINDORF', 'USER',     'Wareneingang',       'Sachbearbeiterin',         2),
 (3, 'Emir Hadžić',   'emir.hadzic@elsta.local',    'TUZLA',    'USER',     'Einkauf',            'Disponent',                4),
 (5, 'Lukas Wagner',  'lukas.wagner@elsta.local',   'LUENEN',   'IT_AGENT', 'IT',                 'IT-Support & Entwicklung', NULL);
SELECT setval('app_user_id_seq', 100);

-- Wissensdatenbank
INSERT INTO knowledge_article (id, title, category, summary, tags, view_count, helpful_count, updated_at, content_markdown) VALUES
(1, 'VPN im Homeoffice verbinden – Schritt für Schritt', 'VPN_HOMEOFFICE',
 'So verbindest du deinen Laptop von zuhause aus sicher mit dem ELSTA-Netzwerk.',
 'vpn, homeoffice, remote, forticlient, verbindung, zuhause', 412, 57, now() - interval '3 days',
$md$## Bevor du startest
- Dein Laptop ist mit dem **Internet** verbunden (WLAN zuhause oder Handy-Hotspot).
- Du hast dein **Smartphone mit der Authenticator-App** griffbereit.

## So geht's
1. Klicke unten rechts in der Taskleiste auf das **Schild-Symbol** (VPN-Client).
2. Wähle die Verbindung **„ELSTA-Remote“**.
3. Melde dich mit deiner **normalen Windows-Anmeldung** an (`vorname.nachname`).
4. Bestätige die Anfrage in der **Authenticator-App** auf deinem Handy.
5. Das Symbol wird **grün** – fertig! Laufwerke und Business Central funktionieren jetzt wie im Büro.

> **Tipp:** Die Verbindung trennt sich nach 10 Stunden automatisch. Einfach neu verbinden.

## Funktioniert nicht?
Schau in den Artikel **„VPN trennt sich ständig oder verbindet nicht“**.$md$),

(2, 'VPN trennt sich ständig oder verbindet nicht', 'VPN_HOMEOFFICE',
 'Die häufigsten Ursachen und schnelle Lösungen, wenn das VPN streikt.',
 'vpn, fehler, trennt, verbindung, langsam, timeout, homeoffice', 268, 31, now() - interval '9 days',
$md$## Schnell-Check (löst 80 % der Fälle)
1. **Neustart** – Laptop komplett neu starten (nicht nur zuklappen).
2. **Anderes Netz testen** – z. B. Handy-Hotspot. Klappt es dort, liegt es am Heim-Router.
3. **Uhrzeit prüfen** – stimmt die Uhrzeit am Laptop nicht, schlägt die Anmeldung fehl.

## Typische Meldungen
| Meldung | Lösung |
|---|---|
| *Credential or SSL VPN configuration is wrong* | Passwort prüfen – evtl. abgelaufen? Im Büro oder per Self-Service ändern. |
| *Timeout* | Router neu starten, anderes Netz testen. |
| Verbindung bricht alle paar Minuten ab | WLAN-Energiesparmodus deaktivieren oder LAN-Kabel nutzen. |

## Immer noch Probleme?
Melde eine **Störung** und gib an, **welche Meldung** erscheint (am besten Screenshot anhängen).$md$),

(3, 'Netzwerkdrucker hinzufügen', 'HARDWARE',
 'Einen Drucker am Standort in wenigen Klicks einrichten.',
 'drucker, drucken, netzwerkdrucker, hinzufügen, installieren, follow-me', 355, 44, now() - interval '20 days',
$md$## Drucker hinzufügen
1. **Start** → **Einstellungen** → **Bluetooth & Geräte** → **Drucker & Scanner**.
2. Klicke auf **„Gerät hinzufügen“**.
3. Wähle den Drucker mit deinem Standort-Kürzel, z. B. `KAI-HALLE2-MFP` oder `TUZ-OFFICE-01`.
4. Fertig – der Treiber wird automatisch installiert.

## Follow-Me-Druck
An allen Standorten gibt es den Drucker **„ELSTA-FollowMe“**. Du druckst dorthin und holst den Ausdruck an **jedem beliebigen Gerät** mit deiner **Mitarbeiterkarte** ab.

> Drucker nicht in der Liste? Dann ist er evtl. nur für bestimmte Abteilungen freigegeben – stelle eine **Bestellung / Berechtigung**.$md$),

(4, 'Drucker druckt nicht / ist offline', 'HARDWARE',
 'Was du tun kannst, bevor du eine Störung meldest.',
 'drucker, offline, papierstau, toner, druckt nicht, warteschlange', 298, 39, now() - interval '12 days',
$md$## 1. Am Gerät prüfen
- Display zeigt **Papierstau** oder **Toner leer**? Den Anweisungen am Display folgen.
- Gerät **aus- und wieder einschalten** (30 Sekunden warten).

## 2. Am PC prüfen
1. **Drucker & Scanner** öffnen → Drucker anklicken → **Druckwarteschlange öffnen**.
2. Hängende Aufträge **abbrechen**.
3. Erneut drucken.

## 3. Immer noch nichts?
Melde eine **Störung** mit dem **Druckernamen** (steht als Aufkleber am Gerät) und deinem Standort. Betrifft es die Produktion, setze die Dringlichkeit auf **„Hoch“**.$md$),

(5, 'Business Central: Anmeldung & Mandant wechseln', 'BUSINESS_CENTRAL',
 'Anmeldeprobleme lösen und zwischen den ELSTA-Mandanten wechseln.',
 'business central, bc, dynamics, anmeldung, login, mandant, firma wechseln', 389, 62, now() - interval '5 days',
$md$## Anmelden
Business Central öffnest du über den **Browser-Favoriten „BC ELSTA“** oder über **office.com → Business Central**. Die Anmeldung erfolgt automatisch mit deinem Microsoft-Konto.

## Mandant (Firma) wechseln
1. Klicke oben rechts auf das **Zahnrad** → **Meine Einstellungen**.
2. Bei **Unternehmen** den gewünschten Standort wählen (z. B. *ELSTA Kaindorf*, *ELSTA Tuzla*).
3. **OK** – die Seite lädt neu.

## Häufige Probleme
- **„Sie haben keine Berechtigung“** → Dir fehlt eine Rolle. Stelle eine **Bestellung / Berechtigung** (siehe Artikel *Berechtigung anfordern*).
- **Weiße Seite / lädt ewig** → Browser-Cache leeren (`Strg + Shift + Entf`) oder Inkognito-Fenster testen.$md$),

(6, 'Business Central: Berechtigung anfordern', 'BUSINESS_CENTRAL',
 'So bekommst du Zugriff auf weitere Bereiche wie Einkauf, Lager oder Finanzen.',
 'business central, bc, berechtigung, rolle, zugriff, einkauf, lager, freigabe', 176, 18, now() - interval '30 days',
$md$## So läuft's
1. Auf der Startseite **„Bestellung / Berechtigung“** wählen.
2. Beschreiben, **welchen Bereich** du brauchst (z. B. *Einkaufsbestellungen anlegen*) und **warum**.
3. Deine **Führungskraft** bekommt die Anfrage automatisch zur **Freigabe**.
4. Nach der Freigabe richtet die IT die Rolle ein – meist **innerhalb von 1 Arbeitstag**.

> **Wichtig:** Bitte gib bei neuen Kolleg:innen den **vollständigen Namen** und das **Eintrittsdatum** an.$md$),

(7, 'MS Teams: Kamera oder Mikrofon funktioniert nicht', 'MS_TEAMS',
 'Bild oder Ton fehlen im Meeting? So behebst du es in 2 Minuten.',
 'teams, kamera, mikrofon, headset, ton, meeting, audio', 241, 35, now() - interval '7 days',
$md$## Im Meeting
1. Klicke auf **„Mehr“ (…)** → **Einstellungen** → **Geräteeinstellungen**.
2. Wähle das richtige **Mikrofon / Lautsprecher** (z. B. dein Headset) und die richtige **Kamera**.

## Windows-Datenschutz prüfen
**Start** → **Einstellungen** → **Datenschutz & Sicherheit** → **Kamera** bzw. **Mikrofon** → Zugriff für Apps **aktivieren**.

## Immer noch nichts?
- Headset aus- und wieder einstecken (anderer USB-Port).
- Teams komplett **beenden** (Rechtsklick auf Symbol in der Taskleiste → *Beenden*) und neu starten.$md$),

(8, 'ELO DMS: Dokumente ablegen und wiederfinden', 'ELO_DMS',
 'Lieferscheine, Rechnungen und Verträge richtig in ELO ablegen.',
 'elo, dms, dokument, ablage, archiv, lieferschein, rechnung, suche', 133, 14, now() - interval '15 days',
$md$## Ablegen
1. Dokument per **Drag & Drop** in den ELO-Client ziehen oder über **„Scannen“** einlesen.
2. **Dokumenttyp** wählen (z. B. *Lieferschein*) – ELO schlägt die Ablage automatisch vor.
3. Pflichtfelder (z. B. **Bestellnummer**) ausfüllen → **Speichern**.

## Wiederfinden
- Oben in die **Suchleiste** Bestellnummer, Lieferant oder Datum eingeben.
- Mit **Filtern** links auf Dokumenttyp oder Zeitraum einschränken.$md$);
SELECT setval('knowledge_article_id_seq', 100);

-- Beispiel-Tickets
INSERT INTO ticket (id, ticket_number, type, status, priority, title, description, business_justification, location,
                    creator_id, approver_id, assignee_id, ai_structured_spec, ai_clarification_round,
                    created_at, updated_at) VALUES
(1, 'ELSTA-2026-0001', 'INCIDENT', 'IN_PROGRESS', 'HIGH',
 'Drucker in Halle 2 druckt keine Lieferscheine',
 'Der Drucker KAI-HALLE2-MFP zeigt „Offline“. Neustart hat nicht geholfen. Wir können im Wareneingang keine Lieferscheine drucken.',
 NULL, 'KAINDORF', 1, NULL, 5, NULL, 0, now() - interval '2 hours', now() - interval '1 hour'),
(2, 'ELSTA-2026-0002', 'SERVICE_REQUEST', 'PENDING_APPROVAL', 'NORMAL',
 'Business Central Einkauf-Rolle für neue Kollegin',
 'Unsere neue Kollegin Lejla Mehić (Eintritt 01.12.) benötigt Zugriff auf Business Central – Einkaufsbestellungen anlegen und Lieferanten ansehen.',
 'Ohne Zugriff kann sie ab dem ersten Arbeitstag keine Bestellungen für Tuzla disponieren.',
 'TUZLA', 3, 4, NULL, NULL, 0, now() - interval '1 day', now() - interval '1 day'),
(3, 'ELSTA-2026-0003', 'CHANGE_REQUEST', 'PENDING_APPROVAL', 'NORMAL',
 'Lieferschein-Scan automatisch der Bestellung in ELO zuordnen',
 'Jeden Tag scanne ich ca. 40 Lieferscheine und muss in ELO die Bestellnummer händisch eintippen. Das dauert ewig und es passieren Tippfehler. Wäre super, wenn das System die Nummer selbst erkennt. Skizze hängt an.',
 'ca. 1,5 Stunden Zeitersparnis pro Tag im Wareneingang Kaindorf, weniger Fehlablagen.',
 'KAINDORF', 1, 2, NULL,
$md$### Ziel
Gescannte Lieferscheine sollen automatisch der passenden Bestellung zugeordnet und in ELO abgelegt werden.

### Ist-Zustand
Im Wareneingang Kaindorf werden täglich ca. 40 Lieferscheine gescannt. Die Bestellnummer wird in ELO manuell eingetippt – zeitaufwendig und fehleranfällig.

### Soll-Zustand
- Beim Scannen liest das System die Bestellnummer (beginnt mit „BE-“, oben rechts) per Texterkennung aus.
- ELO verschlagwortet den Lieferschein automatisch mit Bestellnummer und Lieferant aus Business Central.
- Nur bei unsicherer Erkennung wird die Mitarbeiterin zur Bestätigung aufgefordert.

### Betroffenes System
ELO DMS, Business Central (Einkauf), Kopierer/Scanner Halle 2

### Geschätzter Nutzen
ca. 1,5 Std. pro Tag Zeitersparnis, deutlich weniger Fehlablagen, schnellere Rechnungsprüfung.$md$,
 1, now() - interval '3 days', now() - interval '2 days'),
(4, 'ELSTA-2026-0004', 'CHANGE_REQUEST', 'DRAFT_AI_REVIEW', 'NORMAL',
 'Liste soll schneller gehen',
 'Die Liste ist immer so langsam und unübersichtlich, das nervt.',
 NULL, 'TUZLA', 3, NULL, NULL, NULL, 1, now() - interval '20 minutes', now() - interval '19 minutes');
SELECT setval('ticket_id_seq', 100);
SELECT setval('ticket_number_seq', 4);

INSERT INTO ticket_comment (ticket_id, author_id, author_type, kind, body, internal, old_status, new_status, created_at) VALUES
(1, NULL, 'SYSTEM', 'STATUS_CHANGE', 'Ticket erstellt', FALSE, NULL, 'OPEN', now() - interval '2 hours'),
(1, 5, 'IT_AGENT', 'STATUS_CHANGE', 'Lukas Wagner hat das Ticket übernommen', FALSE, 'OPEN', 'IN_PROGRESS', now() - interval '1 hour'),
(1, 5, 'IT_AGENT', 'COMMENT', 'Hallo Anna, ich schaue mir den Drucker gleich per Fernwartung an. Bitte das Gerät eingeschaltet lassen.', FALSE, NULL, NULL, now() - interval '58 minutes'),
(1, 5, 'IT_AGENT', 'COMMENT', 'Switch-Port 14 in Halle 2 flappt – evtl. Patchkabel tauschen.', TRUE, NULL, NULL, now() - interval '50 minutes'),

(2, NULL, 'SYSTEM', 'STATUS_CHANGE', 'Ticket erstellt – Freigabe bei Sabine Krüger angefragt', FALSE, NULL, 'PENDING_APPROVAL', now() - interval '1 day'),

(3, NULL, 'SYSTEM', 'STATUS_CHANGE', 'Idee eingereicht – KI-Assistent prüft die Anfrage', FALSE, NULL, 'DRAFT_AI_REVIEW', now() - interval '3 days'),
(3, NULL, 'AI_AGENT', 'AI_QUESTION', E'Danke für deine Idee, Anna! Damit die IT genau weiß, was du brauchst, habe ich noch zwei kurze Fragen:\n\n1. Mit welchem Gerät scannst du die Lieferscheine – mit dem großen Kopierer oder einem eigenen Scanner?\n2. Steht die Bestellnummer immer an derselben Stelle auf dem Lieferschein?', FALSE, NULL, NULL, now() - interval '3 days' + interval '1 minute'),
(3, 1, 'USER', 'COMMENT', 'Mit dem Kopierer in Halle 2. Die Nummer steht meistens oben rechts und beginnt immer mit „BE-“.', FALSE, NULL, NULL, now() - interval '2 days' - interval '2 hours'),
(3, NULL, 'AI_AGENT', 'AI_SPEC', 'Super, jetzt ist alles klar! Ich habe daraus ein strukturiertes Lastenheft erstellt (rechts zu sehen) und die Anfrage an Markus Hofer zur Freigabe weitergeleitet.', FALSE, NULL, NULL, now() - interval '2 days'),
(3, NULL, 'SYSTEM', 'STATUS_CHANGE', 'Freigabe bei Markus Hofer angefragt', FALSE, 'DRAFT_AI_REVIEW', 'PENDING_APPROVAL', now() - interval '2 days'),

(4, NULL, 'SYSTEM', 'STATUS_CHANGE', 'Idee eingereicht – KI-Assistent prüft die Anfrage', FALSE, NULL, 'DRAFT_AI_REVIEW', now() - interval '20 minutes'),
(4, NULL, 'AI_AGENT', 'AI_QUESTION', E'Hallo Emir, danke für deine Nachricht! Damit wir dir wirklich helfen können, brauche ich noch ein paar Infos:\n\n1. Welche Liste meinst du genau – in welchem Programm (z. B. Business Central, ELO, Excel)?\n2. Was machst du mit der Liste, und was dauert dabei am längsten?\n3. Wie würde für dich die perfekte Lösung aussehen?', FALSE, NULL, NULL, now() - interval '19 minutes');

-- Handskizze zum Change Request ELSTA-2026-0003
INSERT INTO ticket_attachment (ticket_id, uploaded_by, filename, content_type, size_bytes, source, data, created_at)
SELECT 3, 1, 'skizze-lieferschein.svg', 'image/svg+xml', octet_length(convert_to(s.svg, 'UTF8')), 'SKETCH',
       convert_to(s.svg, 'UTF8'), now() - interval '3 days'
FROM (SELECT $svg$<svg xmlns="http://www.w3.org/2000/svg" width="640" height="380" viewBox="0 0 640 380"><rect width="640" height="380" fill="#fffef7"/><g fill="none" stroke="#1e293b" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"><path d="M40 60 L200 58 L202 300 L42 302 Z"/><path d="M60 110 L180 110 M60 140 L160 140 M60 170 L175 170 M60 200 L140 200"/><path d="M128 70 L192 70 L192 96 L128 96 Z" stroke="#dc2626"/><path d="M230 180 C 280 170, 300 170, 350 180"/><path d="M335 165 L352 180 L333 192"/><path d="M380 110 C 380 90, 470 90, 470 110 L470 250 C 470 270, 380 270, 380 250 Z"/><path d="M380 110 C 380 130, 470 130, 470 110"/><path d="M500 180 C 530 175, 545 175, 570 180"/><path d="M558 168 L572 180 L557 191"/></g><g font-family="Comic Sans MS, Segoe Print, cursive" font-size="20" fill="#1e293b"><text x="60" y="335">Lieferschein</text><text x="132" y="50" fill="#dc2626">BE-Nr.</text><text x="230" y="160">Scan + OCR</text><text x="402" y="190">ELO</text><text x="372" y="300">automatisch</text><text x="390" y="324">ablegen!</text><text x="580" y="186">BC</text></g></svg>$svg$ AS svg) s;
