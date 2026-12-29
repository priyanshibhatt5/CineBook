import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { useAuth } from '../auth/AuthContext';
import { fetchTheatres } from './theatresApi';

export function TheatresPage() {
  const { user, isAuthenticated, logout, hasRole } = useAuth();
  const [city, setCity] = useState('');
  const [queryInput, setQueryInput] = useState('');
  const [query, setQuery] = useState('');
  const [page, setPage] = useState(0);
  const [state, setState] = useState({ loading: true, data: null, error: null });

  useEffect(() => {
    let active = true;
    setState((prev) => ({ ...prev, loading: true, error: null }));
    fetchTheatres({
      page,
      size: 9,
      ...(city ? { city } : {}),
      ...(query ? { q: query } : {}),
    })
      .then((data) => {
        if (active) setState({ loading: false, data, error: null });
      })
      .catch((error) => {
        if (active) setState({ loading: false, data: null, error });
      });
    return () => {
      active = false;
    };
  }, [city, query, page]);

  function handleSearch(event) {
    event.preventDefault();
    setPage(0);
    setQuery(queryInput.trim());
  }

  const items = state.data?.items || [];

  return (
    <div className="min-h-screen bg-cinema-bg text-slate-100">
      <header className="border-b border-cinema-border/80 bg-cinema-surface/70 backdrop-blur">
        <div className="mx-auto flex max-w-6xl items-center justify-between gap-4 px-6 py-4">
          <div className="flex items-center gap-6">
            <Link to="/" className="flex items-center gap-2.5">
              <span className="inline-flex h-8 w-8 items-center justify-center rounded-lg bg-cinema-accent font-bold text-white">
                C
              </span>
              <span className="text-lg font-semibold tracking-tight">CineBook</span>
            </Link>
            <nav className="flex items-center gap-4 text-sm">
              <Link to="/movies" className="text-slate-300 hover:text-white">
                Movies
              </Link>
              <Link to="/theatres" className="font-semibold text-white">
                Theatres
              </Link>
              {(hasRole('THEATRE_OWNER') || hasRole('ADMIN')) && (
                <Link to="/theatre-owner" className="text-slate-300 hover:text-white">
                  Owner Dashboard
                </Link>
              )}
            </nav>
          </div>
          <div className="flex items-center gap-3">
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
              <Link
                to="/login"
                className="rounded-lg bg-cinema-accent px-3 py-1.5 text-xs font-semibold text-white hover:bg-cinema-accentHover"
              >
                Sign in
              </Link>
            )}
          </div>
        </div>
      </header>

      <main className="mx-auto max-w-6xl px-6 py-10">
        <p className="text-xs font-semibold uppercase tracking-widest text-cinema-accent">
          Partner Cinemas
        </p>
        <h1 className="mt-1 text-3xl font-bold text-white">Theatres</h1>

        <form
          onSubmit={handleSearch}
          className="mt-6 flex flex-wrap gap-3 rounded-2xl border border-cinema-border bg-cinema-surface p-4"
        >
          <input
            type="search"
            value={queryInput}
            onChange={(e) => setQueryInput(e.target.value)}
            placeholder="Search theatre name..."
            className="min-w-[220px] flex-1 rounded-lg border border-cinema-border bg-cinema-bg px-3.5 py-2 text-sm text-white outline-none focus:border-cinema-accent"
          />
          <input
            type="text"
            value={city}
            onChange={(e) => {
              setCity(e.target.value);
              setPage(0);
            }}
            placeholder="Filter by city (e.g. Bengaluru)"
            className="min-w-[180px] rounded-lg border border-cinema-border bg-cinema-bg px-3.5 py-2 text-sm text-white outline-none focus:border-cinema-accent"
          />
          <button
            type="submit"
            className="rounded-lg bg-cinema-accent px-4 py-2 text-sm font-semibold text-white hover:bg-cinema-accentHover"
          >
            Search
          </button>
        </form>

        {state.error && (
          <div className="mt-6 rounded-xl border border-red-500/40 bg-red-500/10 p-4 text-sm text-red-300">
            {state.error.message}
          </div>
        )}

        {state.loading && (
          <div className="mt-8 grid gap-6 sm:grid-cols-2 lg:grid-cols-3">
            {Array.from({ length: 3 }).map((_, idx) => (
              <div
                key={idx}
                className="h-44 animate-pulse rounded-2xl border border-cinema-border bg-cinema-surface"
              />
            ))}
          </div>
        )}

        {!state.loading && !state.error && items.length === 0 && (
          <div className="mt-10 rounded-2xl border border-cinema-border bg-cinema-surface p-12 text-center text-sm text-slate-400">
            No active theatres found matching your search.
          </div>
        )}

        {!state.loading && !state.error && items.length > 0 && (
          <div className="mt-8 grid gap-6 sm:grid-cols-2 lg:grid-cols-3">
            {items.map((t) => (
              <Link
                key={t.id}
                to={`/theatres/${t.id}`}
                className="group rounded-2xl border border-cinema-border bg-cinema-surface p-6 transition hover:border-cinema-accent/60"
              >
                <div className="flex items-center justify-between gap-2 text-xs">
                  <span className="font-medium text-cinema-accent">{t.city}</span>
                  <span className="rounded-full bg-cinema-bg px-2.5 py-0.5 text-slate-300 ring-1 ring-cinema-border">
                    {t.screenCount} {t.screenCount === 1 ? 'screen' : 'screens'}
                  </span>
                </div>
                <h2 className="mt-3 text-lg font-semibold text-white group-hover:text-cinema-accent">
                  {t.name}
                </h2>
                <p className="mt-2 text-sm text-slate-400">
                  {t.address}, {t.state} {t.postalCode}
                </p>
              </Link>
            ))}
          </div>
        )}
      </main>
    </div>
  );
}
