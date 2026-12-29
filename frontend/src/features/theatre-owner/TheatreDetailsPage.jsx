import { useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { SeatLayoutGrid } from '../../components/SeatLayoutGrid';
import { fetchTheatreShows } from '../shows/showsApi';
import { fetchScreenSeatLayout, fetchScreens, fetchTheatreById } from './theatresApi';

export function TheatreDetailsPage() {
  const { id } = useParams();
  const [theatre, setTheatre] = useState(null);
  const [screens, setScreens] = useState([]);
  const [shows, setShows] = useState([]);
  const [selectedScreenId, setSelectedScreenId] = useState(null);
  const [layout, setLayout] = useState(null);
  const [error, setError] = useState(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    let active = true;
    setLoading(true);
    setError(null);
    Promise.all([
      fetchTheatreById(id),
      fetchScreens(id),
      fetchTheatreShows(id, { page: 0, size: 20 }).catch(() => ({ items: [] })),
    ])
      .then(([t, s, showPage]) => {
        if (!active) return;
        setTheatre(t);
        setScreens(s);
        setShows(showPage.items || []);
        if (s.length > 0) setSelectedScreenId(s[0].id);
      })
      .catch((err) => {
        if (active) setError(err);
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [id]);

  useEffect(() => {
    if (!selectedScreenId) {
      setLayout(null);
      return;
    }
    fetchScreenSeatLayout(selectedScreenId)
      .then(setLayout)
      .catch(() => setLayout(null));
  }, [selectedScreenId]);

  return (
    <div className="min-h-screen bg-cinema-bg text-slate-100">
      <header className="border-b border-cinema-border/80 bg-cinema-surface/70 backdrop-blur">
        <div className="mx-auto flex max-w-6xl items-center justify-between px-6 py-4">
          <Link to="/" className="flex items-center gap-2.5">
            <span className="inline-flex h-8 w-8 items-center justify-center rounded-lg bg-cinema-accent font-bold text-white">
              C
            </span>
            <span className="text-lg font-semibold tracking-tight">CineBook</span>
          </Link>
          <Link
            to="/theatres"
            className="rounded-lg border border-cinema-border px-3 py-1.5 text-xs font-medium text-slate-200 hover:bg-cinema-surface"
          >
            Back to Theatres
          </Link>
        </div>
      </header>

      <main className="mx-auto max-w-6xl px-6 py-10">
        {loading && (
          <div className="h-64 animate-pulse rounded-2xl border border-cinema-border bg-cinema-surface" />
        )}

        {!loading && error && (
          <div className="rounded-2xl border border-red-500/40 bg-red-500/10 p-8 text-center">
            <h1 className="text-xl font-bold text-white">Theatre unavailable</h1>
            <p className="mt-2 text-sm text-red-200">{error.message}</p>
          </div>
        )}

        {!loading && theatre && (
          <>
            <section className="rounded-2xl border border-cinema-border bg-cinema-surface p-6">
              <p className="text-xs font-semibold uppercase tracking-widest text-cinema-accent">
                {theatre.city}, {theatre.state}
              </p>
              <h1 className="mt-1 text-3xl font-bold text-white">{theatre.name}</h1>
              {theatre.description && (
                <p className="mt-3 max-w-3xl text-sm text-slate-300">{theatre.description}</p>
              )}
              <p className="mt-3 text-sm text-slate-400">
                {theatre.address}, {theatre.city}, {theatre.state} {theatre.postalCode} ·{' '}
                {theatre.country}
              </p>
              {(theatre.contactPhone || theatre.contactEmail) && (
                <p className="mt-1 text-xs text-slate-500">
                  {theatre.contactPhone} {theatre.contactPhone && theatre.contactEmail ? '·' : ''}{' '}
                  {theatre.contactEmail}
                </p>
              )}
            </section>

            <section className="mt-8">
              <h2 className="text-lg font-semibold text-white">Upcoming Published Shows</h2>
              <p className="mt-1 text-xs text-slate-400">
                Schedule preview only — seat locking and booking will be added in a later phase.
              </p>
              {shows.length === 0 ? (
                <div className="mt-4 rounded-xl border border-cinema-border bg-cinema-surface p-6 text-center text-sm text-slate-400">
                  No published shows currently scheduled at this theatre.
                </div>
              ) : (
                <div className="mt-4 grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
                  {shows.map((s) => (
                    <Link
                      key={s.id}
                      to={`/movies/${s.movieId}`}
                      className="rounded-xl border border-cinema-border bg-cinema-surface p-4 transition hover:border-cinema-accent/60"
                    >
                      <p className="font-semibold text-white">{s.movieTitle}</p>
                      <p className="mt-0.5 text-xs text-slate-400">
                        {s.screenName} · {s.screenType}
                      </p>
                      <p className="mt-2 text-xs text-slate-200">
                        {new Date(s.startTime).toLocaleString('en-IN', {
                          day: '2-digit',
                          month: 'short',
                          hour: '2-digit',
                          minute: '2-digit',
                        })}
                      </p>
                      <p className="mt-1 text-xs text-slate-300">
                        From{' '}
                        <strong className="text-cinema-gold">
                          {s.startingPrice != null
                            ? new Intl.NumberFormat('en-IN', {
                                style: 'currency',
                                currency: s.currency || 'INR',
                              }).format(s.startingPrice)
                            : '—'}
                        </strong>{' '}
                        · <span className="text-emerald-400">{s.availableSeats} avail</span>
                      </p>
                    </Link>
                  ))}
                </div>
              )}
            </section>

            <section className="mt-8">
              <h2 className="text-lg font-semibold text-white">Screens & Physical Seat Layout</h2>
              <p className="mt-1 text-xs text-slate-400">
                Informational physical layout only — live showtime availability and booking are
                added in later phases.
              </p>

              {screens.length === 0 ? (
                <div className="mt-4 rounded-xl border border-cinema-border bg-cinema-surface p-8 text-center text-sm text-slate-400">
                  No active screens published for this theatre yet.
                </div>
              ) : (
                <>
                  <div className="mt-4 flex flex-wrap gap-2">
                    {screens.map((s) => (
                      <button
                        key={s.id}
                        onClick={() => setSelectedScreenId(s.id)}
                        className={`rounded-lg border px-4 py-2 text-xs font-semibold transition ${
                          selectedScreenId === s.id
                            ? 'border-cinema-accent bg-cinema-accent/15 text-white'
                            : 'border-cinema-border bg-cinema-surface text-slate-300 hover:border-slate-500'
                        }`}
                      >
                        {s.name} · {s.screenType} ({s.seatCount} seats)
                      </button>
                    ))}
                  </div>

                  {layout && (
                    <div className="mt-5 space-y-3">
                      <div className="flex flex-wrap gap-3 text-xs text-slate-300">
                        <span>Total seats: <strong>{layout.totalSeats}</strong></span>
                        <span>Regular: <strong>{layout.categoryCounts?.REGULAR ?? 0}</strong></span>
                        <span>Premium: <strong>{layout.categoryCounts?.PREMIUM ?? 0}</strong></span>
                        <span>Recliner: <strong>{layout.categoryCounts?.RECLINER ?? 0}</strong></span>
                      </div>
                      <SeatLayoutGrid layout={layout} />
                    </div>
                  )}
                </>
              )}
            </section>
          </>
        )}
      </main>
    </div>
  );
}
