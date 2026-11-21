-- Anforderungsformulare (Onboarding, Offboarding, Neues Recht, Hardware, Software, Home-Office)
ALTER TABLE ticket ADD COLUMN request_category VARCHAR(30);
ALTER TABLE ticket ADD COLUMN request_data TEXT;

ALTER TABLE ticket ADD CONSTRAINT chk_ticket_request_category CHECK (request_category IS NULL OR request_category IN
    ('ONBOARDING', 'OFFBOARDING', 'PERMISSION', 'HARDWARE', 'SOFTWARE', 'HOME_OFFICE', 'OTHER'));
