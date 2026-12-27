-- Prompt 17: sistema de punts per a les tasques (substitueix els diners/pantalla directes) i
-- catàleg de bescanvis per família. Els diners i el temps de pantalla com a monedes reals de
-- la paga no canvien — només canvia d'on surt la recompensa d'una tasca.
--
-- IRREVERSIBLE sobre dades reals: `DROP TABLE task_rewards` i els `DROP COLUMN` de `tasks`
-- perden la recompensa/penalització antiga de cada tasca. Cal exportar-les abans de
-- desplegar a producció.

CREATE TYPE points_source_type AS ENUM ('TASK', 'TASK_PENALTY', 'REDEMPTION');
CREATE TYPE redemption_item_type AS ENUM ('MONEY', 'SCREEN_TIME', 'ACTIVITY');
CREATE TYPE redemption_item_status AS ENUM ('PENDING', 'DONE');

-- Postgres (12+) admet ADD VALUE dins d'una transacció sempre que el valor nou no s'hi faci
-- servir: cap sentència d'aquesta migració escriu 'REDEMPTION' en aquests dos tipus.
ALTER TYPE money_source_type ADD VALUE 'REDEMPTION';
ALTER TYPE screen_source_type ADD VALUE 'REDEMPTION';

-- Fins ara una Extra sense assignació era visible per a tots els fills. Ara només es veuen
-- les tasques assignades, així que les Extra obertes s'assignen a tots els fills actius de la
-- família: si no, desapareixerien de la pantalla dels fills en desplegar.
INSERT INTO task_assignments (task_id, child_id, active)
SELECT t.id, c.id, TRUE
FROM tasks t
JOIN users u ON u.family_id = t.family_id
JOIN child_profiles c ON c.user_id = u.id
WHERE t.task_type = 'EXTRA' AND t.active AND c.active
  AND NOT EXISTS (SELECT 1 FROM task_assignments a WHERE a.task_id = t.id AND a.active)
ON CONFLICT (task_id, child_id) DO UPDATE SET active = TRUE;

-- points = 10 a les files ja existents: no hi ha cap conversió objectiva entre els euros/minuts
-- antics i els punts nous (la decideix cada família amb el seu catàleg). És només un punt de
-- partida perquè el PARENT el revisi un cop per tasca.
ALTER TABLE tasks
    ADD COLUMN points INTEGER NOT NULL DEFAULT 10 CHECK (points > 0),
    ADD COLUMN penalty_points INTEGER NOT NULL DEFAULT 0 CHECK (penalty_points >= 0),
    DROP COLUMN task_type,
    DROP COLUMN penalty_money_amount,
    DROP COLUMN penalty_screen_minutes;

DROP TYPE task_type;

DROP TABLE task_rewards;

-- task_completions conserva reward_money/reward_screen_minutes: l'històric ja aprovat no es
-- reescriu mai. reward_points és l'snapshot per a les finalitzacions noves.
ALTER TABLE task_completions
    ADD COLUMN reward_points INTEGER NOT NULL DEFAULT 0;

-- Les que encara estan pendents d'aprovar s'aprovaran ja amb el model nou: reben els mateixos
-- 10 punts de partida que la seva tasca, perquè aprovar-les no doni zero.
UPDATE task_completions SET reward_points = 10 WHERE status = 'PENDING';

CREATE TABLE points_transactions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    child_id UUID NOT NULL REFERENCES child_profiles(id),
    transaction_type transaction_type NOT NULL,
    points INTEGER NOT NULL CHECK (points > 0),
    description VARCHAR(255),
    source_type points_source_type NOT NULL,
    source_id UUID,
    created_by UUID REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX points_transactions_child_id_idx ON points_transactions (child_id);

CREATE TABLE redemption_catalog_items (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    family_id UUID NOT NULL REFERENCES families(id),
    name VARCHAR(150) NOT NULL,
    icon VARCHAR(50),
    item_type redemption_item_type NOT NULL,
    points_cost INTEGER NOT NULL CHECK (points_cost > 0),
    money_amount NUMERIC(10,2),
    screen_minutes INTEGER,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_by UUID NOT NULL REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX redemption_catalog_items_family_id_idx ON redemption_catalog_items (family_id);

CREATE TABLE redemptions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    child_id UUID NOT NULL REFERENCES child_profiles(id),
    total_points INTEGER NOT NULL CHECK (total_points > 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX redemptions_child_id_idx ON redemptions (child_id);

-- Snapshot de cada ítem bescanviat (nom/icona/cost/tipus), mai una referència viva: si el
-- pare edita o desactiva el catàleg després, l'historial del fill no canvia.
CREATE TABLE redemption_items (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    redemption_id UUID NOT NULL REFERENCES redemptions(id),
    catalog_item_id UUID REFERENCES redemption_catalog_items(id),
    name VARCHAR(150) NOT NULL,
    icon VARCHAR(50),
    item_type redemption_item_type NOT NULL,
    points_cost INTEGER NOT NULL,
    money_amount NUMERIC(10,2),
    screen_minutes INTEGER,
    status redemption_item_status NOT NULL DEFAULT 'PENDING',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    resolved_at TIMESTAMPTZ
);
CREATE INDEX redemption_items_redemption_id_idx ON redemption_items (redemption_id);
