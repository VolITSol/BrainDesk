-- =====================================================================
--  Wissen, das sich selbst pflegt
--   * semantische Suche (pgvector, multilingual-e5-small, 384 Dimensionen)
--   * KB-Vorschläge aus gelösten Tickets
--   * Signale für veraltete Artikel
-- =====================================================================

CREATE EXTENSION IF NOT EXISTS vector;

-- Artikel: Pflege-Status
ALTER TABLE knowledge_article ADD COLUMN needs_review  BOOLEAN   NOT NULL DEFAULT FALSE;
ALTER TABLE knowledge_article ADD COLUMN review_reason VARCHAR(400);
ALTER TABLE knowledge_article ADD COLUMN reviewed_at   TIMESTAMP;
ALTER TABLE knowledge_article ADD COLUMN not_helpful_count INTEGER NOT NULL DEFAULT 0;
-- Hash des Inhalts, zu dem die Abschnitte zuletzt indiziert wurden
ALTER TABLE knowledge_article ADD COLUMN indexed_hash  VARCHAR(64);

-- Abschnitte eines Artikels mit Embedding (Grundlage für Antworten mit Quellenangabe)
CREATE TABLE kb_chunk (
    id         BIGSERIAL PRIMARY KEY,
    article_id BIGINT       NOT NULL REFERENCES knowledge_article (id) ON DELETE CASCADE,
    position   INTEGER      NOT NULL,
    heading    VARCHAR(200),
    content    TEXT         NOT NULL,
    embedding  vector(384)  NOT NULL
);
CREATE INDEX idx_kb_chunk_article ON kb_chunk (article_id);
CREATE INDEX idx_kb_chunk_embedding ON kb_chunk USING hnsw (embedding vector_cosine_ops);

-- Embedding je Ticket (Titel + Beschreibung) – findet gleichartige Probleme
CREATE TABLE ticket_embedding (
    ticket_id  BIGINT      PRIMARY KEY REFERENCES ticket (id) ON DELETE CASCADE,
    embedding  vector(384) NOT NULL,
    updated_at TIMESTAMP   NOT NULL DEFAULT now()
);
CREATE INDEX idx_ticket_embedding ON ticket_embedding USING hnsw (embedding vector_cosine_ops);

-- Wer hat wann welchen Artikel gelesen (für "trotz Lesen kam ein Ticket")
CREATE TABLE kb_article_view (
    id         BIGSERIAL PRIMARY KEY,
    article_id BIGINT    NOT NULL REFERENCES knowledge_article (id) ON DELETE CASCADE,
    user_id    BIGINT    NOT NULL REFERENCES app_user (id),
    viewed_at  TIMESTAMP NOT NULL DEFAULT now()
);
CREATE INDEX idx_kb_view_user ON kb_article_view (user_id, viewed_at);

-- Signale, dass ein Artikel nicht (mehr) hilft
CREATE TABLE kb_article_signal (
    id         BIGSERIAL PRIMARY KEY,
    article_id BIGINT      NOT NULL REFERENCES knowledge_article (id) ON DELETE CASCADE,
    kind       VARCHAR(30) NOT NULL,
    user_id    BIGINT REFERENCES app_user (id),
    ticket_id  BIGINT REFERENCES ticket (id) ON DELETE SET NULL,
    created_at TIMESTAMP   NOT NULL DEFAULT now(),
    CONSTRAINT chk_kb_signal_kind CHECK (kind IN ('TICKET_AFTER_READ', 'NOT_HELPFUL'))
);
CREATE INDEX idx_kb_signal_article ON kb_article_signal (article_id, created_at);

-- Vorschläge für neue Artikel aus wiederholt gelösten Tickets
CREATE TABLE kb_suggestion (
    id               BIGSERIAL PRIMARY KEY,
    status           VARCHAR(20)  NOT NULL DEFAULT 'OPEN',
    title            VARCHAR(200) NOT NULL,
    category         VARCHAR(40)  NOT NULL,
    summary          VARCHAR(400),
    content_markdown TEXT         NOT NULL,
    tags             VARCHAR(400),
    ai_generated     BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at       TIMESTAMP    NOT NULL DEFAULT now(),
    decided_at       TIMESTAMP,
    decided_by       BIGINT REFERENCES app_user (id),
    article_id       BIGINT REFERENCES knowledge_article (id) ON DELETE SET NULL,
    CONSTRAINT chk_kb_suggestion_status CHECK (status IN ('OPEN', 'PUBLISHED', 'DISMISSED'))
);

CREATE TABLE kb_suggestion_ticket (
    suggestion_id BIGINT NOT NULL REFERENCES kb_suggestion (id) ON DELETE CASCADE,
    ticket_id     BIGINT NOT NULL REFERENCES ticket (id) ON DELETE CASCADE,
    PRIMARY KEY (suggestion_id, ticket_id)
);

-- ---------------------------------------------------------------------
--  Demo: dasselbe Outlook-Problem wurde schon zweimal gelöst, ein drittes
--  Ticket liegt bei Lukas. Löst er es, schlägt BrainDesk einen Artikel vor.
-- ---------------------------------------------------------------------
DO $$
DECLARE
    t5 BIGINT; t6 BIGINT; t7 BIGINT;
    yr TEXT := to_char(now(), 'YYYY');
BEGIN
    INSERT INTO ticket (ticket_number, type, status, priority, title, description, location,
                        creator_id, assignee_id, created_at, updated_at, resolved_at)
    VALUES ('ELSTA-' || yr || '-' || lpad(nextval('ticket_number_seq')::text, 4, '0'), 'INCIDENT', 'RESOLVED', 'NORMAL',
            'Outlook bleibt beim Start bei „Profil wird geladen“ hängen',
            'Seit heute früh startet Outlook nicht mehr, es bleibt beim Ladebildschirm „Profil wird geladen“ stehen. Teams und Browser gehen normal.',
            'KAINDORF', 1, 5, now() - interval '20 days', now() - interval '20 days', now() - interval '20 days')
    RETURNING id INTO t5;

    INSERT INTO ticket (ticket_number, type, status, priority, title, description, location,
                        creator_id, assignee_id, created_at, updated_at, resolved_at)
    VALUES ('ELSTA-' || yr || '-' || lpad(nextval('ticket_number_seq')::text, 4, '0'), 'INCIDENT', 'RESOLVED', 'NORMAL',
            'Outlook startet nicht – hängt beim Laden',
            'Outlook öffnet sich nicht mehr richtig. Das Fenster bleibt beim Laden des Profils stehen, auch nach Neustart des Laptops.',
            'TUZLA', 3, 5, now() - interval '9 days', now() - interval '9 days', now() - interval '9 days')
    RETURNING id INTO t6;

    INSERT INTO ticket (ticket_number, type, status, priority, title, description, location,
                        creator_id, assignee_id, created_at, updated_at)
    VALUES ('ELSTA-' || yr || '-' || lpad(nextval('ticket_number_seq')::text, 4, '0'), 'INCIDENT', 'IN_PROGRESS', 'NORMAL',
            'Outlook lädt nicht mehr',
            'Wenn ich Outlook öffne, kommt nur „Profil wird geladen …“ und dann passiert nichts mehr. Ich komme nicht an meine Mails.',
            'KAINDORF', 7, 5, now() - interval '3 hours', now() - interval '1 hour')
    RETURNING id INTO t7;

    INSERT INTO ticket_comment (ticket_id, author_id, author_type, kind, body, internal, old_status, new_status, created_at) VALUES
    (t5, NULL, 'SYSTEM', 'STATUS_CHANGE', '⟦i18n⟧tl.incident.created', FALSE, NULL, 'OPEN', now() - interval '20 days'),
    (t5, 5, 'IT_AGENT', 'COMMENT',
     'Ursache war ein hängendes Add-in nach dem Office-Update. Lösung: Outlook mit „outlook.exe /safe“ starten, unter Datei → Optionen → Add-ins das Add-in „Teams Meeting“ deaktivieren und Outlook neu starten. Danach Add-in wieder aktivieren – läuft.',
     FALSE, NULL, NULL, now() - interval '20 days'),
    (t5, 5, 'IT_AGENT', 'STATUS_CHANGE', '⟦i18n⟧tl.resolve' || chr(31) || 'Lukas Wagner', FALSE, 'IN_PROGRESS', 'RESOLVED', now() - interval '20 days'),
    (t6, NULL, 'SYSTEM', 'STATUS_CHANGE', '⟦i18n⟧tl.incident.created', FALSE, NULL, 'OPEN', now() - interval '9 days'),
    (t6, 5, 'IT_AGENT', 'COMMENT',
     'Gleiches Bild wie letztens: Outlook im abgesicherten Modus gestartet (Windows+R → outlook.exe /safe), COM-Add-ins deaktiviert, normal gestartet. Falls das nicht hilft: Systemsteuerung → Mail → Profile → neues Profil anlegen.',
     FALSE, NULL, NULL, now() - interval '9 days'),
    (t6, 5, 'IT_AGENT', 'STATUS_CHANGE', '⟦i18n⟧tl.resolve' || chr(31) || 'Lukas Wagner', FALSE, 'IN_PROGRESS', 'RESOLVED', now() - interval '9 days'),
    (t7, NULL, 'SYSTEM', 'STATUS_CHANGE', '⟦i18n⟧tl.incident.created', FALSE, NULL, 'OPEN', now() - interval '3 hours'),
    (t7, 5, 'IT_AGENT', 'STATUS_CHANGE', '⟦i18n⟧tl.startWork' || chr(31) || 'Lukas Wagner', FALSE, 'OPEN', 'IN_PROGRESS', now() - interval '1 hour');
END $$;
