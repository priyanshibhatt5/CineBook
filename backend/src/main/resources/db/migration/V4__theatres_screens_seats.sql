-- Phase 3B: Theatres, Screens & Physical Seat Layouts
-- Does NOT modify V1, V2, or V3 migrations.

-- 1. THEATRES
CREATE TABLE theatres (
    id                UUID          PRIMARY KEY,
    name              VARCHAR(200)  NOT NULL,
    description       TEXT          NULL,
    address           VARCHAR(300)  NOT NULL,
    city              VARCHAR(100)  NOT NULL,
    state             VARCHAR(100)  NOT NULL,
    country           VARCHAR(100)  NOT NULL DEFAULT 'India',
    postal_code       VARCHAR(20)   NOT NULL,
    latitude          NUMERIC(9, 6) NULL CHECK (latitude IS NULL OR latitude BETWEEN -90 AND 90),
    longitude         NUMERIC(9, 6) NULL CHECK (longitude IS NULL OR longitude BETWEEN -180 AND 180),
    contact_email     VARCHAR(255)  NULL,
    contact_phone     VARCHAR(25)   NULL,
    status            VARCHAR(20)   NOT NULL DEFAULT 'ACTIVE'
                      CHECK (status IN ('ACTIVE', 'INACTIVE', 'SUSPENDED')),
    owner_user_id     UUID          NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    created_at        TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ   NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_theatres_status_city ON theatres (status, LOWER(city));
CREATE INDEX idx_theatres_owner ON theatres (owner_user_id);

-- 2. SCREENS
CREATE TABLE screens (
    id                UUID         PRIMARY KEY,
    theatre_id        UUID         NOT NULL REFERENCES theatres (id) ON DELETE RESTRICT,
    name              VARCHAR(100) NOT NULL,
    screen_type       VARCHAR(40)  NOT NULL DEFAULT '2D',
    total_rows        SMALLINT     NOT NULL CHECK (total_rows BETWEEN 1 AND 50),
    total_cols        SMALLINT     NOT NULL CHECK (total_cols BETWEEN 1 AND 60),
    status            VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE'
                      CHECK (status IN ('ACTIVE', 'INACTIVE', 'MAINTENANCE')),
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE UNIQUE INDEX uq_screens_theatre_name_lower ON screens (theatre_id, LOWER(name));
CREATE INDEX idx_screens_theatre ON screens (theatre_id);

-- 3. PHYSICAL SEATS (normalized relational layout; ON DELETE RESTRICT preserves future booking integrity)
CREATE TABLE seats (
    id                UUID        PRIMARY KEY,
    screen_id         UUID        NOT NULL REFERENCES screens (id) ON DELETE RESTRICT,
    row_label         VARCHAR(8)  NOT NULL CHECK (row_label ~ '^[A-Z0-9]+$'),
    seat_number       SMALLINT    NOT NULL CHECK (seat_number > 0),
    display_label     VARCHAR(16) NOT NULL,
    category          VARCHAR(20) NOT NULL CHECK (category IN ('REGULAR', 'PREMIUM', 'RECLINER')),
    status            VARCHAR(20) NOT NULL DEFAULT 'ACTIVE'
                      CHECK (status IN ('ACTIVE', 'BLOCKED', 'MAINTENANCE')),
    grid_row          SMALLINT    NOT NULL CHECK (grid_row >= 0),
    grid_col          SMALLINT    NOT NULL CHECK (grid_col >= 0),
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_seats_screen_row_number UNIQUE (screen_id, row_label, seat_number),
    CONSTRAINT uq_seats_screen_display_label UNIQUE (screen_id, display_label),
    CONSTRAINT uq_seats_screen_position UNIQUE (screen_id, grid_row, grid_col)
);

CREATE INDEX idx_seats_screen_grid ON seats (screen_id, grid_row, grid_col);
