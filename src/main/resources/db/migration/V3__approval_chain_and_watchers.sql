-- =====================================================================
--  Mehrstufige Freigabe (On-/Offboarding: Abteilungsleitung -> GF)
--  und Beobachter:innen für alle Tickets
-- =====================================================================

-- Kennzeichen am Benutzer
ALTER TABLE app_user ADD COLUMN managing_director BOOLEAN NOT NULL DEFAULT FALSE; -- Geschäftsführung (Freigabe Stufe 2)
ALTER TABLE app_user ADD COLUMN hr BOOLEAN NOT NULL DEFAULT FALSE;                -- Personalabteilung (Beobachter bei On-/Offboarding)

-- Freigabekette eines Tickets (eine Zeile pro Stufe)
CREATE TABLE ticket_approval (
    id          BIGSERIAL PRIMARY KEY,
    ticket_id   BIGINT      NOT NULL REFERENCES ticket (id) ON DELETE CASCADE,
    stage       INTEGER     NOT NULL,
    label       VARCHAR(60) NOT NULL,
    approver_id BIGINT      NOT NULL REFERENCES app_user (id),
    decision    VARCHAR(20) NOT NULL,
    decided_at  TIMESTAMP,
    note        TEXT,
    CONSTRAINT uq_ticket_approval_stage UNIQUE (ticket_id, stage),
    CONSTRAINT chk_approval_decision CHECK (decision IN ('WAITING', 'PENDING', 'APPROVED', 'REJECTED', 'CANCELLED'))
);
CREATE INDEX idx_ticket_approval_approver ON ticket_approval (approver_id);

-- Beobachter:innen
CREATE TABLE ticket_watcher (
    id          BIGSERIAL PRIMARY KEY,
    ticket_id   BIGINT    NOT NULL REFERENCES ticket (id) ON DELETE CASCADE,
    user_id     BIGINT    NOT NULL REFERENCES app_user (id),
    added_by_id BIGINT REFERENCES app_user (id),
    created_at  TIMESTAMP NOT NULL DEFAULT now(),
    CONSTRAINT uq_ticket_watcher UNIQUE (ticket_id, user_id)
);
CREATE INDEX idx_ticket_watcher_user ON ticket_watcher (user_id);

-- Demo-Benutzer: Geschäftsführung und Personalabteilung
INSERT INTO app_user (id, name, email, location, role, department, job_title, manager_id, managing_director, hr) VALUES
 (6, 'Thomas Reiter', 'thomas.reiter@elsta.local', 'KAINDORF', 'APPROVER', 'Geschäftsführung', 'Geschäftsführer', NULL, TRUE, FALSE),
 (7, 'Petra Lang',    'petra.lang@elsta.local',    'KAINDORF', 'USER',     'Personal (HR)',    'HR-Referentin',   6,    FALSE, TRUE);
