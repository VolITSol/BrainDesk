-- =====================================================================
--  Persönliche Zugangsschlüssel für die MCP-Schnittstelle und die API
--   Andere KI-Assistenten (Copilot, Claude …) handeln damit im Namen einer Person
--   und sehen genau das, was diese Person in BrainDesk sieht.
--   Gespeichert wird nur der SHA-256-Hash; der Schlüssel selbst wird einmal angezeigt.
-- =====================================================================

CREATE TABLE api_token (
    id           BIGSERIAL PRIMARY KEY,
    user_id      BIGINT       NOT NULL REFERENCES app_user (id),
    name         VARCHAR(80)  NOT NULL,
    token_hash   VARCHAR(64)  NOT NULL UNIQUE,
    token_prefix VARCHAR(12)  NOT NULL,
    can_write    BOOLEAN      NOT NULL DEFAULT FALSE,
    lang         VARCHAR(5)   NOT NULL DEFAULT 'de',
    created_at   TIMESTAMP    NOT NULL DEFAULT now(),
    expires_at   TIMESTAMP    NOT NULL,
    last_used_at TIMESTAMP,
    revoked_at   TIMESTAMP
);

CREATE INDEX idx_api_token_user ON api_token (user_id);
