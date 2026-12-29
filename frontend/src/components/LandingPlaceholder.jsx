import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { fetchSystemStatus } from '../api/systemApi';
import { useAuth } from '../features/auth/AuthContext';
import { formatUtcTimestamp } from '../utils/formatters';

export function LandingPlaceholder() {
  const { user, isAuthenticated, logout, hasRole } = useAuth();
  const [statusState, setStatusState] = useState({ loading: true, data: null, error: null });

  useEffect(() => {
    let active = true;
    fetchSystemStatus()
      .then((data) => {
        if (active) setStatusState({ loading: false, data, error: null });
      })
      .catch((error) => {
        if (active) setStatusState({ loading: false, data: null, error });
      });
    return () => {
      active = false;
    };
  }, []);

  return (
    <div className="min-h-screen bg-cinema-bg text-slate-100">
      <header className="border-b border-cinema-border/80 bg-cinema-surface/70 backdrop-blur">
        <div className="mx-auto flex max-w-5xl items-center justify-between px-6 py-4">
          <div className="flex items-center gap-2.5">
            <span className="inline-flex h-8 w-8 items-center justify-center rounded-lg bg-cinema-accent font-bold text-white">
              C
            </span>
            <span className="text-lg font-semibold tracking-tight">CineBook</span>
          </div>
          <nav className="flex items-center gap-3">
            <Link
              to="/movies"
              className="rounded-lg border border-cinema-border px-3 py-1.5 text-xs font-medium text-slate-200 hover:bg-cinema-surface"
            >
              Movies
            </Link>
            <Link
              to="/theatres"
              className="rounded-lg border border-cinema-border px-3 py-1.5 text-xs font-medium text-slate-200 hover:bg-cinema-surface"
            >
              Theatres
            </Link>
            {(hasRole('THEATRE_OWNER') || hasRole('ADMIN')) && (
              <>
                <Link
                  to="/theatre-owner"
                  className="rounded-lg border border-cinema-border px-3 py-1.5 text-xs font-medium text-slate-200 hover:bg-cinema-surface"
                >
                  Owner Dashboard
                </Link>
                <Link
                  to="/theatre-owner/shows"
                  className="rounded-lg border border-cinema-border px-3 py-1.5 text-xs font-medium text-slate-200 hover:bg-cinema-surface"
                >
                  Shows
                </Link>
              </>
            )}
            {hasRole('ADMIN') && (
              <Link
                to="/admin/theatres"
                className="rounded-lg border border-cinema-border px-3 py-1.5 text-xs font-medium text-slate-200 hover:bg-cinema-surface"
              >
                Admin Theatres
              </Link>
            )}
            {isAuthenticated ? (
              <>
                <Link
                  to="/profile"
                  className="rounded-lg border border-cinema-border px-3 py-1.5 text-xs font-medium text-slate-200 hover:bg-cinema-surface"
                >
                  {user?.fullName}
                </Link>
                <button
                  onClick={logout}
                  className="rounded-lg bg-cinema-accent px-3 py-1.5 text-xs font-semibold text-white hover:bg-cinema-accentHover"
                >
                  Sign out
                </button>
              </>
            ) : (
              <>
                <Link
                  to="/login"
                  className="rounded-lg border border-cinema-border px-3 py-1.5 text-xs font-medium text-slate-200 hover:bg-cinema-surface"
                >
                  Sign in
                </Link>
                <Link
                  to="/register"
                  className="rounded-lg bg-cinema-accent px-3 py-1.5 text-xs font-semibold text-white hover:bg-cinema-accentHover"
                >
                  Register
                </Link>
              </>
            )}
          </nav>
        </div>
      </header>

      <main className="mx-auto max-w-5xl px-6 py-20">
        <div className="max-w-2xl">
          <p className="mb-3 text-sm font-semibold uppercase tracking-widest text-cinema-accent">
            Phase 3C — Show Scheduling & Seat Inventory Live
          </p>
          <h1 className="text-4xl font-bold leading-tight tracking-tight text-white sm:text-5xl">
            Zero double-bookings. Built for real cinema scale.
          </h1>
          <p className="mt-5 text-base leading-relaxed text-slate-400">
            Discover movies by genre and language, explore details, and manage the catalog with
            role-based access control.
          </p>
          <div className="mt-7 flex flex-wrap gap-3">
            <Link
              to="/movies"
              className="rounded-lg bg-cinema-accent px-5 py-2.5 text-sm font-semibold text-white transition hover:bg-cinema-accentHover"
            >
              Browse Movies
            </Link>
            <Link
              to="/theatres"
              className="rounded-lg border border-cinema-border bg-cinema-surface px-5 py-2.5 text-sm font-semibold text-slate-200 hover:border-slate-500"
            >
              Browse Theatres
            </Link>
            {hasRole('ADMIN') && (
              <Link
                to="/admin/movies"
                className="rounded-lg border border-cinema-border bg-cinema-surface px-5 py-2.5 text-sm font-semibold text-slate-200 hover:border-slate-500"
              >
                Manage Movies
              </Link>
            )}
          </div>
        </div>

        <section className="mt-12 rounded-2xl border border-cinema-border bg-cinema-surface p-6 shadow-xl">
          <div className="flex flex-wrap items-center justify-between gap-4">
            <div>
              <h2 className="text-sm font-semibold uppercase tracking-wider text-slate-400">
                Backend API Connectivity
              </h2>
              <p className="mt-1 text-xs text-slate-500">
                Probing <code className="text-slate-300">GET /api/v1/system/status</code>
              </p>
            </div>

            {statusState.loading && (
              <span className="rounded-full bg-slate-700/60 px-3 py-1 text-xs font-medium text-slate-200">
                Checking...
              </span>
            )}
            {!statusState.loading && statusState.data && (
              <span className="rounded-full bg-emerald-500/15 px-3 py-1 text-xs font-semibold text-emerald-400 ring-1 ring-emerald-500/30">
                Connected ({statusState.data.status})
              </span>
            )}
            {!statusState.loading && statusState.error && (
              <span className="rounded-full bg-amber-500/15 px-3 py-1 text-xs font-semibold text-amber-300 ring-1 ring-amber-500/30">
                Offline ({statusState.error.code})
              </span>
            )}
          </div>

          {statusState.data && (
            <dl className="mt-5 grid gap-4 border-t border-cinema-border pt-5 text-sm sm:grid-cols-3">
              <div>
                <dt className="text-slate-500">Service</dt>
                <dd className="mt-1 font-medium text-slate-200">{statusState.data.service}</dd>
              </div>
              <div>
                <dt className="text-slate-500">Version</dt>
                <dd className="mt-1 font-medium text-slate-200">{statusState.data.version}</dd>
              </div>
              <div>
                <dt className="text-slate-500">Server Time</dt>
                <dd className="mt-1 font-medium text-slate-200">
                  {formatUtcTimestamp(statusState.data.serverTime)}
                </dd>
              </div>
            </dl>
          )}
        </section>
      </main>
    </div>
  );
}
