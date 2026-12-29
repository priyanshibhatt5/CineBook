import { useEffect, useMemo, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { fetchMovieShows } from '../shows/showsApi';
import { fetchPublicMovieById } from './moviesApi';

function formatDuration(minutes) {
  const hrs = Math.floor(minutes / 60);
  const mins = minutes % 60;
  return hrs > 0 ? `${hrs}h ${mins}m` : `${mins}m`;
}

function formatInr(amount, currency = 'INR') {
  if (amount == null) return '—';
  return new Intl.NumberFormat('en-IN', { style: 'currency', currency }).format(amount);
}

function formatTime(iso) {
  return new Date(iso).toLocaleTimeString('en-IN', { hour: '2-digit', minute: '2-digit' });
}

function localDateKey(iso) {
  const d = new Date(iso);
  return d.toLocaleDateString('en-CA'); // YYYY-MM-DD in user's local timezone
}

function formatDateHeading(dateKey) {
  const d = new Date(`${dateKey}T00:00:00`);
  return d.toLocaleDateString('en-IN', {
    weekday: 'short',
    day: 'numeric',
    month: 'short',
    year: 'numeric',
  });
}

export function MovieDetailsPage() {
  const { id } = useParams();
  const [state, setState] = useState({ loading: true, movie: null, error: null });
  const [posterFailed, setPosterFailed] = useState(false);

  const [shows, setShows] = useState([]);
  const [showsLoading, setShowsLoading] = useState(true);
  const [showsError, setShowsError] = useState(null);
  const [dateFilter, setDateFilter] = useState('');
  const [cityFilter, setCityFilter] = useState('');

  useEffect(() => {
    let active = true;
    setState({ loading: true, movie: null, error: null });
    fetchPublicMovieById(id)
      .then((movie) => {
        if (active) setState({ loading: false, movie, error: null });
      })
      .catch((error) => {
        if (active) setState({ loading: false, movie: null, error });
      });
    return () => {
      active = false;
    };
  }, [id]);

  useEffect(() => {
    let active = true;
    setShowsLoading(true);
    setShowsError(null);
    const params = { page: 0, size: 50 };
    if (dateFilter) {
      params.date = dateFilter;
      params.zone = Intl.DateTimeFormat().resolvedOptions().timeZone;
    }
    if (cityFilter.trim()) {
      params.city = cityFilter.trim();
    }
    fetchMovieShows(id, params)
      .then((data) => {
        if (active) setShows(data.items || []);
      })
      .catch((err) => {
        if (active) setShowsError(err.message || 'Unable to load showtimes.');
      })
      .finally(() => {
        if (active) setShowsLoading(false);
      });
    return () => {
      active = false;
    };
  }, [id, dateFilter, cityFilter]);

  const groupedByDate = useMemo(() => {
    const byDate = new Map();
    for (const s of shows) {
      const dateKey = localDateKey(s.startTime);
      if (!byDate.has(dateKey)) byDate.set(dateKey, new Map());
      const byTheatre = byDate.get(dateKey);
      if (!byTheatre.has(s.theatreId)) {
        byTheatre.set(s.theatreId, {
          theatreId: s.theatreId,
          theatreName: s.theatreName,
          theatreCity: s.theatreCity,
          shows: [],
        });
      }
      byTheatre.get(s.theatreId).shows.push(s);
    }
    return Array.from(byDate.entries()).map(([dateKey, theatresMap]) => ({
      dateKey,
      theatres: Array.from(theatresMap.values()),
    }));
  }, [shows]);

  return (
    <div className="min-h-screen bg-cinema-bg text-slate-100">
      <header className="border-b border-cinema-border/80 bg-cinema-surface/70 backdrop-blur">
        <div className="mx-auto flex max-w-5xl items-center justify-between px-6 py-4">
          <Link to="/" className="flex items-center gap-2.5">
            <span className="inline-flex h-8 w-8 items-center justify-center rounded-lg bg-cinema-accent font-bold text-white">
              C
            </span>
            <span className="text-lg font-semibold tracking-tight">CineBook</span>
          </Link>
          <Link
            to="/movies"
            className="rounded-lg border border-cinema-border px-3 py-1.5 text-xs font-medium text-slate-200 hover:bg-cinema-surface"
          >
            Back to Movies
          </Link>
        </div>
      </header>

      <main className="mx-auto max-w-5xl px-6 py-12">
        {state.loading && (
          <div className="h-96 animate-pulse rounded-2xl border border-cinema-border bg-cinema-surface" />
        )}

        {!state.loading && state.error && (
          <div className="rounded-2xl border border-red-500/40 bg-red-500/10 p-8 text-center">
            <h1 className="text-xl font-bold text-white">
              {state.error.status === 404 ? 'Movie not found' : 'Unable to load movie'}
            </h1>
            <p className="mt-2 text-sm text-red-200">{state.error.message}</p>
            <Link
              to="/movies"
              className="mt-6 inline-block rounded-lg bg-cinema-accent px-4 py-2 text-sm font-semibold text-white hover:bg-cinema-accentHover"
            >
              Browse Movies
            </Link>
          </div>
        )}

        {!state.loading && state.movie && (
          <div className="grid gap-8 rounded-2xl border border-cinema-border bg-cinema-surface p-6 shadow-2xl md:grid-cols-12 md:p-8">
            <div className="md:col-span-4">
              {state.movie.posterUrl && !posterFailed ? (
                <img
                  src={state.movie.posterUrl}
                  alt={state.movie.title}
                  onError={() => setPosterFailed(true)}
                  className="aspect-[2/3] w-full rounded-xl object-cover shadow-lg"
                />
              ) : (
                <div className="flex aspect-[2/3] w-full items-center justify-center rounded-xl bg-gradient-to-br from-cinema-border to-cinema-bg text-5xl font-bold text-cinema-accent/60">
                  {state.movie.title.slice(0, 1).toUpperCase()}
                </div>
              )}
            </div>

            <div className="flex flex-col justify-between md:col-span-8">
              <div>
                <div className="flex flex-wrap items-center gap-2 text-xs">
                  <span className="rounded bg-cinema-bg px-2 py-0.5 font-semibold text-cinema-gold ring-1 ring-cinema-border">
                    {state.movie.ageRating}
                  </span>
                  <span className="rounded bg-cinema-bg px-2 py-0.5 text-slate-300 ring-1 ring-cinema-border">
                    {state.movie.language}
                  </span>
                  <span className="text-slate-400">
                    {formatDuration(state.movie.durationMinutes)}
                  </span>
                  <span className="text-slate-400">· Release: {state.movie.releaseDate}</span>
                </div>

                <h1 className="mt-4 text-3xl font-bold tracking-tight text-white sm:text-4xl">
                  {state.movie.title}
                </h1>

                <div className="mt-4 flex flex-wrap gap-2">
                  {state.movie.genres.map((g) => (
                    <span
                      key={g.id}
                      className="rounded-full bg-cinema-accent/15 px-3 py-1 text-xs font-medium text-cinema-accent ring-1 ring-cinema-accent/30"
                    >
                      {g.name}
                    </span>
                  ))}
                </div>

                <h2 className="mt-8 text-xs font-semibold uppercase tracking-widest text-slate-400">
                  Synopsis
                </h2>
                <p className="mt-2 leading-relaxed text-slate-300">{state.movie.description}</p>
              </div>

              <div className="mt-8 flex flex-wrap items-center gap-3 border-t border-cinema-border pt-6">
                {state.movie.trailerUrl && (
                  <a
                    href={state.movie.trailerUrl}
                    target="_blank"
                    rel="noreferrer"
                    className="rounded-lg bg-cinema-accent px-5 py-2.5 text-sm font-semibold text-white transition hover:bg-cinema-accentHover"
                  >
                    Watch Trailer
                  </a>
                )}
                <span className="rounded-lg border border-cinema-border bg-cinema-bg px-4 py-2.5 text-xs text-slate-400">
                  Booking &amp; live seat locking will be added in a later phase
                </span>
              </div>
            </div>
          </div>
        )}

        {!state.loading && state.movie && (
          <section className="mt-10 rounded-2xl border border-cinema-border bg-cinema-surface p-6 md:p-8">
            <div className="flex flex-wrap items-center justify-between gap-4">
              <div>
                <h2 className="text-xl font-bold text-white">Published Showtimes</h2>
                <p className="mt-1 text-xs text-slate-400">
                  Informational schedule only — online seat locking and booking will be enabled in
                  a future phase.
                </p>
              </div>
              <div className="flex flex-wrap items-center gap-2">
                <input
                  type="date"
                  value={dateFilter}
                  onChange={(e) => setDateFilter(e.target.value)}
                  className="rounded-lg border border-cinema-border bg-cinema-bg px-3 py-1.5 text-xs text-white"
                />
                <input
                  type="text"
                  placeholder="Filter by city..."
                  value={cityFilter}
                  onChange={(e) => setCityFilter(e.target.value)}
                  className="rounded-lg border border-cinema-border bg-cinema-bg px-3 py-1.5 text-xs text-white"
                />
                {(dateFilter || cityFilter) && (
                  <button
                    onClick={() => {
                      setDateFilter('');
                      setCityFilter('');
                    }}
                    className="rounded-lg border border-cinema-border px-2.5 py-1.5 text-xs text-slate-300 hover:bg-cinema-bg"
                  >
                    Clear
                  </button>
                )}
              </div>
            </div>

            {showsLoading && (
              <div className="mt-6 h-24 animate-pulse rounded-xl bg-cinema-bg" />
            )}
            {!showsLoading && showsError && (
              <div className="mt-6 rounded-xl border border-red-500/40 bg-red-500/10 p-4 text-sm text-red-300">
                {showsError}
              </div>
            )}
            {!showsLoading && !showsError && groupedByDate.length === 0 && (
              <div className="mt-6 rounded-xl border border-cinema-border bg-cinema-bg p-8 text-center text-sm text-slate-400">
                No published showtimes match your current filters.
              </div>
            )}

            {!showsLoading && !showsError && groupedByDate.length > 0 && (
              <div className="mt-6 space-y-6">
                {groupedByDate.map((dateGroup) => (
                  <div key={dateGroup.dateKey}>
                    <h3 className="text-xs font-semibold uppercase tracking-widest text-cinema-accent">
                      {formatDateHeading(dateGroup.dateKey)}
                    </h3>
                    <div className="mt-3 space-y-3">
                      {dateGroup.theatres.map((theatre) => (
                        <div
                          key={theatre.theatreId}
                          className="rounded-xl border border-cinema-border bg-cinema-bg p-4"
                        >
                          <div className="flex flex-wrap items-center justify-between gap-2">
                            <Link
                              to={`/theatres/${theatre.theatreId}`}
                              className="text-sm font-semibold text-white hover:text-cinema-accent"
                            >
                              {theatre.theatreName}
                            </Link>
                            <span className="text-xs text-slate-400">{theatre.theatreCity}</span>
                          </div>
                          <div className="mt-3 flex flex-wrap gap-3">
                            {theatre.shows.map((show) => (
                              <div
                                key={show.id}
                                className="rounded-lg border border-cinema-border bg-cinema-surface px-3.5 py-2.5 text-xs"
                              >
                                <p className="font-semibold text-white">
                                  {formatTime(show.startTime)} – {formatTime(show.endTime)}
                                </p>
                                <p className="mt-0.5 text-[11px] text-slate-400">
                                  {show.screenName} · {show.screenType}
                                </p>
                                <p className="mt-1.5 text-[11px] text-slate-300">
                                  From{' '}
                                  <strong className="text-cinema-gold">
                                    {formatInr(show.startingPrice, show.currency)}
                                  </strong>{' '}
                                  ·{' '}
                                  <span className="text-emerald-400">
                                    {show.availableSeats} avail
                                  </span>
                                </p>
                              </div>
                            ))}
                          </div>
                        </div>
                      ))}
                    </div>
                  </div>
                ))}
              </div>
            )}
          </section>
        )}
      </main>
    </div>
  );
}
