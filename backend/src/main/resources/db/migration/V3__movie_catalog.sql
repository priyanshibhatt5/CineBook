-- Phase 3A: Movie Catalog & Genre Management
-- Does NOT modify V1__init_extensions.sql or V2__auth_and_rbac.sql.

-- 1. GENRES
CREATE TABLE genres (
    id                UUID         PRIMARY KEY,
    name              VARCHAR(80)  NOT NULL,
    normalized_name   VARCHAR(80)  NOT NULL,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_genres_normalized_name UNIQUE (normalized_name)
);

CREATE UNIQUE INDEX uq_genres_name_lower ON genres (LOWER(name));

INSERT INTO genres (id, name, normalized_name) VALUES
    ('22222222-2222-2222-2222-222222222201', 'Action',      'action'),
    ('22222222-2222-2222-2222-222222222202', 'Adventure',   'adventure'),
    ('22222222-2222-2222-2222-222222222203', 'Animation',   'animation'),
    ('22222222-2222-2222-2222-222222222204', 'Comedy',      'comedy'),
    ('22222222-2222-2222-2222-222222222205', 'Drama',       'drama'),
    ('22222222-2222-2222-2222-222222222206', 'Horror',      'horror'),
    ('22222222-2222-2222-2222-222222222207', 'Romance',     'romance'),
    ('22222222-2222-2222-2222-222222222208', 'Sci-Fi',      'sci-fi'),
    ('22222222-2222-2222-2222-222222222209', 'Thriller',    'thriller'),
    ('22222222-2222-2222-2222-222222222210', 'Documentary', 'documentary');

-- 2. MOVIES
CREATE TABLE movies (
    id                UUID         PRIMARY KEY,
    title             VARCHAR(250) NOT NULL,
    slug              VARCHAR(260) NOT NULL,
    description       TEXT         NOT NULL,
    poster_url        VARCHAR(500) NULL,
    trailer_url       VARCHAR(500) NULL,
    duration_minutes  SMALLINT     NOT NULL CHECK (duration_minutes BETWEEN 15 AND 480),
    release_date      DATE         NOT NULL,
    age_rating        VARCHAR(16)  NOT NULL,
    language          VARCHAR(60)  NOT NULL,
    status            VARCHAR(20)  NOT NULL DEFAULT 'DRAFT'
                      CHECK (status IN ('DRAFT', 'PUBLISHED', 'ARCHIVED')),
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE UNIQUE INDEX uq_movies_slug_lower ON movies (LOWER(slug));
CREATE INDEX idx_movies_status_release ON movies (status, release_date DESC);
CREATE INDEX idx_movies_language_lower ON movies (LOWER(language));
CREATE INDEX idx_movies_title_lower ON movies (LOWER(title));

-- 3. MOVIE_GENRES (many-to-many join table)
CREATE TABLE movie_genres (
    movie_id          UUID NOT NULL,
    genre_id          UUID NOT NULL,
    CONSTRAINT pk_movie_genres PRIMARY KEY (movie_id, genre_id),
    CONSTRAINT fk_movie_genres_movie FOREIGN KEY (movie_id) REFERENCES movies (id) ON DELETE CASCADE,
    CONSTRAINT fk_movie_genres_genre FOREIGN KEY (genre_id) REFERENCES genres (id) ON DELETE RESTRICT
);

CREATE INDEX idx_movie_genres_genre ON movie_genres (genre_id);
