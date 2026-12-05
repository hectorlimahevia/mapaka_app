-- Bloqueig per intents fallits de PIN. TIMESTAMPTZ (com la resta de l'esquema) perquè
-- l'entitat el llegeix com a Instant.
ALTER TABLE users ADD COLUMN failed_pin_attempts INT NOT NULL DEFAULT 0;
ALTER TABLE users ADD COLUMN locked_until TIMESTAMPTZ NULL;

-- Preferència de biometria de l'usuari (la verificació la fa el dispositiu) i permís que un
-- PARENT dona a un fill concret abans que aquest la pugui activar al seu propi dispositiu.
ALTER TABLE users ADD COLUMN biometric_enabled BOOLEAN NOT NULL DEFAULT false;
ALTER TABLE child_profiles ADD COLUMN biometric_allowed BOOLEAN NOT NULL DEFAULT false;
