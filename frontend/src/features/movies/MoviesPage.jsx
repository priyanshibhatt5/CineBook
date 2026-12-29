import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { useAuth } from '../auth/AuthContext';
import { fetchPublicGenres, fetchPublicMovies } from './moviesApi';

const LANGUAGES = ['English', 'Hindi', 'Tamil', 'Telugu', 'Malayalam', 'Kannada'];

function formatDuration(minutes) {
  const hrs = Math.floor(minutes / 60);
  const mins = minutes % 60;
  return hrs > 0 ? `${hrs}h ${mins}m` : `${mins}m`;
}

function PosterCardImage({ posterUrl, title }) {
  const [failed, setFailed] = useState(false);

  if (!posterUrl || failed) {
    return (
      <div className="flex aspect-[2/3] w-full flex-col items-center justify-center bg-gradient-to-br from-cinema-border via-cinema-surface to-cinema-bg p-4 text-center">
        <span className="text-4xl font-bold text-cinema-accent/60">
          {title?.slice(0, 1)?.toUpperCase() || 'C'}
        </span>
        <span className="mt-2 line-clamp-2 text-xs text-slate-400">{title}</span>
      </div>
    );
  }

  return (
    <img
      src={posterUrl}
      alt={title}
      onError={() => setFailed(true)}
      className="aspect-[2/3] w-full object-cover transition duration-300 group-hover:scale-[1.03]"
      loading="lazy"
    />
  );
}

export function MoviesPage() {
  const { user, isAuthenticated, logout, hasRole } = useAuth();
  const [genres, setGenres] = useState([]);
  const [searchInput, setSearchInput] = useState('');
  const [query, setQuery] = useState('');
  const [genre, setGenre] = useState('');
  const [language, setLanguage] = useState('');
  const [sort, setSort] = useState('releaseDate');
  const [direction, setDirection] = useState('desc');
  const [page, setPage] = useState(0);
  const [state, setState] = useState({ loading: true, data: null, error: null });

  useEffect(() => {
    fetchPublicGenres()
      .then(setGenres)
      .catch(() => setGenres([]));
  }, []);

  useEffect(() => {
    let active = true;
    setState((prev) => ({ ...prev, loading: true, error: null }));

    const params = {
      page,
      size: 8,
      sort,
      direction,
      ...(query ? { q: query } : {}),
      ...(genre ? { genre } : {}),
      ...(language ? { language } : {}),
    };

    fetchPublicMovies(params)
      .then((data) => {
        if (active) setState({ loading: false, data, error: null });
      })
      .catch((error) => {
        if (active) setState({ loading: false, data: null, error });
      });

    return () => {
      active = false;
    };
  }, [query, genre, language, sort, direction, page]);

  function handleSearchSubmit(event) {
    event.preventDefault();
    setPage(0);
    setQuery(searchInput.trim());
  }

  function handleClearFilters() {
    setSearchInput('');
    setQuery('');
    setGenre('');
    setLanguage('');
    setSort('releaseDate');
    setDirection('desc');
    setPage(0);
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
              <Link to="/movies" className="font-semibold text-white">
                Movies
              </Link>
              <Link to="/theatres" className="text-slate-300 hover:text-white">
                Theatres
              </Link>
              {hasRole('ADMIN') && (
                <Link to="/admin/movies" className="text-slate-300 hover:text-white">
                  Manage Movies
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
          </div>
        </div>
      </header>

      <main className="mx-auto max-w-6xl px-6 py-10">
        <div className="flex flex-wrap items-end justify-between gap-4">
          <div>
            <p className="text-xs font-semibold uppercase tracking-widest text-cinema-accent">
              Now Showing & Upcoming
            </p>
            <h1 className="mt-1 text-3xl font-bold tracking-tight text-white">Movie Catalog</h1>
          </div>
          {state.data && (
            <p className="text-xs text-slate-400">
              {state.data.totalItems} {state.data.totalItems === 1 ? 'movie' : 'movies'} available
            </p>
          )}
        </div>

        <section className="mt-6 rounded-2xl border border-cinema-border bg-cinema-surface p-4">
          <form onSubmit={handleSearchSubmit} className="grid gap-3 md:grid-cols-12">
            <input
              type="search"
              value={searchInput}
              onChange={(e) => setSearchInput(e.target.value)}
              placeholder="Search movies by title..."
              className="rounded-lg border border-cinema-border bg-cinema-bg px-3.5 py-2 text-sm text-white outline-none focus:border-cinema-accent md:col-span-4"
            />
            <select
              value={genre}
              onChange={(e) => {
                setGenre(e.target.value);
                setPage(0);
              }}
              className="rounded-lg border border-cinema-border bg-cinema-bg px-3 py-2 text-sm text-white outline-none focus:border-cinema-accent md:col-span-2"
            >
              <option value="">All genres</option>
              {genres.map((g) => (
                <option key={g.id} value={g.normalizedName}>
                  {g.name}
                </option>
              ))}
            </select>
            <select
              value={language}
              onChange={(e) => {
                setLanguage(e.target.value);
                setPage(0);
              }}
              className="rounded-lg border border-cinema-border bg-cinema-bg px-3 py-2 text-sm text-white outline-none focus:border-cinema-accent md:col-span-2"
            >
              <option value="">All languages</option>
              {LANGUAGES.map((lang) => (
                <option key={lang} value={lang}>
                  {lang}
                </option>
              ))}
            </select>
            <select
              value={`${sort}:${direction}`}
              onChange={(e) => {
                const [nextSort, nextDir] = e.target.value.split(':');
                setSort(nextSort);
                setDirection(nextDir);
                setPage(0);
              }}
              className="rounded-lg border border-cinema-border bg-cinema-bg px-3 py-2 text-sm text-white outline-none focus:border-cinema-accent md:col-span-2"
            >
              <option value="releaseDate:desc">Newest first</option>
              <option value="releaseDate:asc">Oldest first</option>
              <option value="title:asc">Title (A–Z)</option>
              <option value="durationMinutes:asc">Shortest first</option>
              <option value="durationMinutes:desc">Longest first</option>
            </select>
            <div className="flex gap-2 md:col-span-2">
              <button
                type="submit"
                className="flex-1 rounded-lg bg-cinema-accent px-3 py-2 text-sm font-semibold text-white hover:bg-cinema-accentHover"
              >
                Search
              </button>
              <button
                type="button"
                onClick={handleClearFilters}
                className="rounded-lg border border-cinema-border px-3 py-2 text-xs text-slate-300 hover:bg-cinema-bg"
              >
                Reset
              </button>
            </div>
          </form>
        </section>

        {state.error && (
          <div className="mt-8 rounded-xl border border-red-500/40 bg-red-500/10 p-5 text-sm text-red-300">
            Could not load movies: {state.error.message}
          </div>
        )}

        {state.loading && (
          <div className="mt-8 grid gap-6 sm:grid-cols-2 lg:grid-cols-4">
            {Array.from({ length: 4 }).map((_, idx) => (
              <div
                key={idx}
                className="h-96 animate-pulse rounded-2xl border border-cinema-border bg-cinema-surface"
              />
            ))}
          </div>
        )}

        {!state.loading && !state.error && items.length === 0 && (
          <div className="mt-10 rounded-2xl border border-cinema-border bg-cinema-surface px-6 py-16 text-center">
            <h2 className="text-lg font-semibold text-white">No movies found</h2>
            <p className="mt-2 text-sm text-slate-400">
              Try adjusting your search term or clearing active filters.
            </p>
            <button
              onClick={handleClearFilters}
              className="mt-5 rounded-lg bg-cinema-accent px-4 py-2 text-sm font-semibold text-white hover:bg-cinema-accentHover"
            >
              Clear filters
            </button>
          </div>
        )}

        {!state.loading && !state.error && items.length > 0 && (
          <>
            <div className="mt-8 grid gap-6 sm:grid-cols-2 lg:grid-cols-4">
              {items.map((movie) => (
                <Link
                  key={movie.id}
                  to={`/movies/${movie.id}`}
                  className="group overflow-hidden rounded-2xl border border-cinema-border bg-cinema-surface shadow-lg transition hover:border-cinema-accent/60"
                >
                  <div className="overflow-hidden">
                    <PosterCardImage posterUrl={movie.posterUrl} title={movie.title} />
                  </div>
                  <div className="p-4">
                    <div className="flex items-center justify-between gap-2 text-[11px] text-slate-400">
                      <span>{movie.language}</span>
                      <span className="rounded bg-cinema-bg px-1.5 py-0.5 font-semibold text-cinema-gold ring-1 ring-cinema-border">
                        {movie.ageRating}
                      </span>
                    </div>
                    <h2 className="mt-2 line-clamp-1 text-base font-semibold text-white group-hover:text-cinema-accent">
                      {movie.title}
                    </h2>
                    <p className="mt-1 text-xs text-slate-400">
                      {formatDuration(movie.durationMinutes)} · {movie.releaseDate}
                    </p>
                    <div className="mt-3 flex flex-wrap gap-1.5">
                      {movie.genres.map((g) => (
                        <span
                          key={g.id}
                          className="rounded-full bg-cinema-bg px-2 py-0.5 text-[11px] text-slate-300 ring-1 ring-cinema-border"
                        >
                          {g.name}
                        </span>
                      ))}
                    </div>
                  </div>
                </Link>
              ))}
            </div>

            {state.data.totalPages > 1 && (
              <div className="mt-10 flex items-center justify-center gap-3">
                <button
                  disabled={!state.data.hasPrevious}
                  onClick={() => setPage((p) => Math.max(0, p - 1))}
                  className="rounded-lg border border-cinema-border bg-cinema-surface px-4 py-2 text-sm text-slate-200 disabled:opacity-40"
                >
                  Previous
                </button>
                <span className="text-sm text-slate-400">
                  Page {state.data.page + 1} of {state.data.totalPages}
                </span>
                <button
                  disabled={!state.data.hasNext}
                  onClick={() => setPage((p) => p + 1)}
                  className="rounded-lg border border-cinema-border bg-cinema-surface px-4 py-2 text-sm text-slate-200 disabled:opacity-40"
                >
                  Next
                </button>
              </div>
            )}
          </>
        )}
      </main>
    </div>
  );
}
