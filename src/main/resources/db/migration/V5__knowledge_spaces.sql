-- =====================================================================
--  Wissensbereiche für die ELSTA Gruppe (Phase 1)
--   * Wissensbereiche (IT, Qualität, …) mit eigenen Kategorien
--   * Rollen je Bereich, vergeben an Personen oder Entra-Gruppen
--   * Sichtbarkeit je Artikel: ELSTA intern, Standort, Bereich, vertraulich
--   * Verantwortliche:r und Prüfdatum je Artikel
--   Bestehende Artikel und Kategorien wandern in den Bereich "IT".
-- =====================================================================

CREATE TABLE knowledge_space (
    id                 BIGSERIAL PRIMARY KEY,
    slug               VARCHAR(40)  NOT NULL UNIQUE,
    name_de            VARCHAR(120) NOT NULL,
    name_en            VARCHAR(120),
    name_sl            VARCHAR(120),
    name_bs            VARCHAR(120),
    description_de     VARCHAR(400),
    description_en     VARCHAR(400),
    description_sl     VARCHAR(400),
    description_bs     VARCHAR(400),
    icon               VARCHAR(40)  NOT NULL DEFAULT 'book-open',
    default_visibility VARCHAR(20)  NOT NULL DEFAULT 'INTERNAL',
    sort_order         INTEGER      NOT NULL DEFAULT 100,
    active             BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at         TIMESTAMP    NOT NULL DEFAULT now(),
    CONSTRAINT chk_space_slug CHECK (slug ~ '^[a-z0-9][a-z0-9-]*$'),
    CONSTRAINT chk_space_visibility CHECK (default_visibility IN ('INTERNAL', 'LOCATION', 'SPACE', 'CONFIDENTIAL'))
);

-- Kategorien je Bereich (Baum über parent_id); code = alter Enum-Name der IT-Kategorien
CREATE TABLE kb_category (
    id         BIGSERIAL PRIMARY KEY,
    space_id   BIGINT       NOT NULL REFERENCES knowledge_space (id),
    parent_id  BIGINT REFERENCES kb_category (id),
    code       VARCHAR(40),
    name_de    VARCHAR(120) NOT NULL,
    name_en    VARCHAR(120),
    name_sl    VARCHAR(120),
    name_bs    VARCHAR(120),
    icon       VARCHAR(40)  NOT NULL DEFAULT 'folder',
    sort_order INTEGER      NOT NULL DEFAULT 100,
    active     BOOLEAN      NOT NULL DEFAULT TRUE
);
CREATE INDEX idx_kb_category_space ON kb_category (space_id);

-- Entra-Gruppen, die in BrainDesk verwendet werden (Objekt-ID + Anzeigename für die Auswahl)
CREATE TABLE entra_group (
    group_id     VARCHAR(64)  PRIMARY KEY,
    display_name VARCHAR(200) NOT NULL
);

-- Gruppenmitgliedschaften aus dem Login-Token (Claim "groups"), bei jeder Anmeldung abgeglichen
CREATE TABLE app_user_group (
    user_id   BIGINT      NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    group_id  VARCHAR(64) NOT NULL,
    synced_at TIMESTAMP   NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, group_id)
);
CREATE INDEX idx_app_user_group_group ON app_user_group (group_id);

-- Rollen je Bereich: an eine Person ODER eine Entra-Gruppe
CREATE TABLE space_role (
    id         BIGSERIAL PRIMARY KEY,
    space_id   BIGINT      NOT NULL REFERENCES knowledge_space (id) ON DELETE CASCADE,
    role       VARCHAR(20) NOT NULL,
    user_id    BIGINT REFERENCES app_user (id) ON DELETE CASCADE,
    group_id   VARCHAR(64) REFERENCES entra_group (group_id) ON DELETE CASCADE,
    created_at TIMESTAMP   NOT NULL DEFAULT now(),
    created_by BIGINT REFERENCES app_user (id),
    CONSTRAINT chk_space_role CHECK (role IN ('MEMBER', 'EDITOR', 'HANDLER', 'OWNER')),
    CONSTRAINT chk_space_role_principal CHECK ((user_id IS NULL) <> (group_id IS NULL))
);
CREATE UNIQUE INDEX uq_space_role_user ON space_role (space_id, role, user_id) WHERE user_id IS NOT NULL;
CREATE UNIQUE INDEX uq_space_role_group ON space_role (space_id, role, group_id) WHERE group_id IS NOT NULL;

-- Artikel: Bereich, Kategorie, Sichtbarkeit, Verantwortung
ALTER TABLE knowledge_article ADD COLUMN space_id          BIGINT REFERENCES knowledge_space (id);
ALTER TABLE knowledge_article ADD COLUMN category_id       BIGINT REFERENCES kb_category (id);
ALTER TABLE knowledge_article ADD COLUMN visibility        VARCHAR(20) NOT NULL DEFAULT 'INTERNAL';
-- Standorte (Location-Namen, komma-getrennt) bei Sichtbarkeit LOCATION
ALTER TABLE knowledge_article ADD COLUMN visible_locations VARCHAR(200);
ALTER TABLE knowledge_article ADD COLUMN owner_id          BIGINT REFERENCES app_user (id);
ALTER TABLE knowledge_article ADD COLUMN review_due        DATE;
ALTER TABLE knowledge_article ADD CONSTRAINT chk_article_visibility
    CHECK (visibility IN ('INTERNAL', 'LOCATION', 'SPACE', 'CONFIDENTIAL'));

-- Wer vertrauliche Artikel lesen darf (Person ODER Entra-Gruppe)
CREATE TABLE kb_article_access (
    id         BIGSERIAL PRIMARY KEY,
    article_id BIGINT      NOT NULL REFERENCES knowledge_article (id) ON DELETE CASCADE,
    user_id    BIGINT REFERENCES app_user (id) ON DELETE CASCADE,
    group_id   VARCHAR(64) REFERENCES entra_group (group_id) ON DELETE CASCADE,
    CONSTRAINT chk_article_access_principal CHECK ((user_id IS NULL) <> (group_id IS NULL))
);
CREATE INDEX idx_kb_article_access_article ON kb_article_access (article_id);

-- ------------------------------------------------------------------ Übernahme: Bereich IT
INSERT INTO knowledge_space (slug, name_de, name_en, name_sl, name_bs,
                             description_de, description_en, description_sl, description_bs, icon, sort_order)
VALUES ('it', 'IT', 'IT', 'IT', 'IT',
        'Anleitungen und Lösungen rund um Computer, Programme, Telefon und Netzwerk.',
        'Guides and solutions for computers, software, phones and the network.',
        'Navodila in rešitve za računalnike, programe, telefone in omrežje.',
        'Uputstva i rješenja za računare, programe, telefone i mrežu.',
        'monitor', 10);

INSERT INTO kb_category (space_id, code, name_de, name_en, name_sl, name_bs, icon, sort_order)
SELECT s.id, c.code, c.de, c.en, c.sl, c.bs, c.icon, c.ord
FROM knowledge_space s,
     (VALUES ('VPN_HOMEOFFICE', 'VPN & Homeoffice', 'VPN & home office', 'VPN in delo od doma', 'VPN i rad od kuće', 'laptop', 10),
             ('HARDWARE', 'Hardware & Drucker', 'Hardware & printers', 'Strojna oprema in tiskalniki', 'Hardver i štampači', 'printer', 20),
             ('BUSINESS_CENTRAL', 'Business Central', 'Business Central', 'Business Central', 'Business Central', 'chart-column', 30),
             ('ELO_DMS', 'ELO DMS', 'ELO DMS', 'ELO DMS', 'ELO DMS', 'folder-archive', 40),
             ('MS_TEAMS', 'MS Teams', 'MS Teams', 'MS Teams', 'MS Teams', 'video', 50)
     ) AS c(code, de, en, sl, bs, icon, ord)
WHERE s.slug = 'it';

UPDATE knowledge_article a
SET space_id    = c.space_id,
    category_id = c.id
FROM kb_category c
WHERE c.code = a.category;

-- Fällt eine Kategorie nicht zu: in die erste IT-Kategorie (sollte nicht vorkommen)
UPDATE knowledge_article
SET space_id    = (SELECT id FROM knowledge_space WHERE slug = 'it'),
    category_id = (SELECT min(c.id) FROM kb_category c JOIN knowledge_space s ON s.id = c.space_id WHERE s.slug = 'it')
WHERE category_id IS NULL;

ALTER TABLE knowledge_article ALTER COLUMN space_id SET NOT NULL;
ALTER TABLE knowledge_article ALTER COLUMN category_id SET NOT NULL;
ALTER TABLE knowledge_article DROP COLUMN category;
CREATE INDEX idx_kb_article_space ON knowledge_article (space_id, category_id);
DROP INDEX IF EXISTS idx_kb_category;

-- Artikelvorschläge aus Tickets: Kategorie ebenfalls als Verweis
ALTER TABLE kb_suggestion ADD COLUMN category_id BIGINT REFERENCES kb_category (id);
UPDATE kb_suggestion s SET category_id = c.id FROM kb_category c WHERE c.code = s.category;
UPDATE kb_suggestion
SET category_id = (SELECT min(c.id) FROM kb_category c JOIN knowledge_space sp ON sp.id = c.space_id WHERE sp.slug = 'it')
WHERE category_id IS NULL;
ALTER TABLE kb_suggestion ALTER COLUMN category_id SET NOT NULL;
ALTER TABLE kb_suggestion DROP COLUMN category;

-- Mit Sichtbarkeits-Filter vor der Ähnlichkeitssuche: pgvector sucht weiter, bis genug passende Treffer da sind
DO $$
BEGIN
    EXECUTE format('ALTER DATABASE %I SET hnsw.iterative_scan = %L', current_database(), 'relaxed_order');
END
$$;
