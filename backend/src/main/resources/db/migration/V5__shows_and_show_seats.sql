-- Phase 3C: Show Scheduling & Show-Specific Seat Inventory
-- Does NOT modify V1, V2, V3, or V4 migrations.
-- Relies on btree_gist extension installed in V1__init_extensions.sql.

-- 1. SHOWS
CREATE TABLE shows (
    id                UUID        PRIMARY KEY,
    movie_id          UUID        NOT NULL REFERENCES movies (id) ON DELETE RESTRICT,
    screen_id         UUID        NOT NULL REFERENCES screens (id) ON DELETE RESTRICT,
    start_time        TIMESTAMPTZ NOT NULL,
    end_time          TIMESTAMPTZ NOT NULL,
    booking_open_at   TIMESTAMPTZ NOT NULL,
    booking_close_at  TIMESTAMPTZ NOT NULL,
    currency          CHAR(3)     NOT NULL DEFAULT 'INR'
                      CHECK (currency ~ '^[A-Z]{3}$'),
    status            VARCHAR(20) NOT NULL DEFAULT 'SCHEDULED'
                      CHECK (status IN ('SCHEDULED', 'PUBLISHED', 'CANCELLED', 'COMPLETED')),
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_shows_time_order CHECK (end_time > start_time),
    CONSTRAINT chk_shows_booking_window CHECK (
        booking_close_at > booking_open_at AND booking_close_at <= start_time
    ),
    -- Concurrency-safe overlap guard: half-open range [start_time, end_time) allows
    -- exact back-to-back adjacent shows (where service layer validates movie duration
    -- + turnaround buffer inside end_time - start_time). CANCELLED shows do not block.
    CONSTRAINT excl_shows_no_overlap EXCLUDE USING gist (
        screen_id WITH =,
        tstzrange(start_time, end_time, '[)') WITH &&
    ) WHERE (status <> 'CANCELLED')
);

CREATE INDEX idx_shows_movie_published_start ON shows (movie_id, start_time) WHERE status = 'PUBLISHED';
CREATE INDEX idx_shows_screen_start ON shows (screen_id, start_time);
CREATE INDEX idx_shows_status_start ON shows (status, start_time);

-- 2. SHOW SEATS (per-show materialized inventory with category & price snapshots)
-- Phase 3C intentionally excludes HELD and BOOKED states (deferred to Phase 4/5).
CREATE TABLE show_seats (
    id                UUID           PRIMARY KEY,
    show_id           UUID           NOT NULL REFERENCES shows (id) ON DELETE RESTRICT,
    seat_id           UUID           NOT NULL REFERENCES seats (id) ON DELETE RESTRICT,
    category_snapshot VARCHAR(20)    NOT NULL
                      CHECK (category_snapshot IN ('REGULAR', 'PREMIUM', 'RECLINER')),
    price             NUMERIC(10, 2) NOT NULL CHECK (price >= 0),
    currency          CHAR(3)        NOT NULL DEFAULT 'INR'
                      CHECK (currency ~ '^[A-Z]{3}$'),
    status            VARCHAR(20)    NOT NULL
                      CHECK (status IN ('AVAILABLE', 'BLOCKED', 'MAINTENANCE')),
    created_at        TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_show_seats_show_seat UNIQUE (show_id, seat_id)
);

CREATE INDEX idx_show_seats_show_status ON show_seats (show_id, status);
CREATE INDEX idx_show_seats_seat ON show_seats (seat_id);
