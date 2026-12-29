-- Phase 1 foundation migration: required PostgreSQL extensions only.
-- Application tables (users, movies, theatres, shows, seat_locks, bookings, etc.)
-- will be introduced in subsequent phases.

CREATE EXTENSION IF NOT EXISTS "btree_gist";
