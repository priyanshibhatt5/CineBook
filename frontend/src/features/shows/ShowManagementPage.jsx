import { useCallback, useEffect, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { useAuth } from '../auth/AuthContext';
import { fetchPublicMovies } from '../movies/moviesApi';
import { fetchScreens, fetchTheatres } from '../theatre-owner/theatresApi';
import {
  createShow,
  fetchShowSeatMap,
  fetchShowSeatSummary,
  fetchTheatreShows,
  updateShow,
  updateShowPricing,
  updateShowStatus,
} from './showsApi';

const BUFFER_MINUTES = 15;

const STATUS_STYLE = {
  SCHEDULED: 'bg-sky-500/15 text-sky-300 ring-sky-500/30',
  PUBLISHED: 'bg-emerald-500/15 text-emerald-400 ring-emerald-500/30',
  CANCELLED: 'bg-red-500/15 text-red-300 ring-red-500/30',
  COMPLETED: 'bg-slate-600/30 text-slate-300 ring-slate-500/40',
};

const SEAT_STATUS_COLOR = {
  AVAILABLE: 'bg-emerald-600/25 border-emerald-500/50 text-emerald-200',
  BLOCKED: 'bg-red-600/20 border-red-500/40 text-red-300',
  MAINTENANCE: 'bg-amber-600/20 border-amber-500/40 text-amber-200',
};

function toLocalInputValue(date) {
  const pad = (n) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`;
}

function defaultStartLocal() {
  const d = new Date(Date.now() + 24 * 60 * 60 * 1000);
  d.setMinutes(0, 0, 0);
  d.setHours(Math.max(d.getHours(), 10));
  return toLocalInputValue(d);
}

function formatInr(amount, currency = 'INR') {
  if (amount == null) return '—';
  return new Intl.NumberFormat('en-IN', { style: 'currency', currency }).format(amount);
}

function formatDateTime(iso) {
  if (!iso) return '—';
  return new Date(iso).toLocaleString('en-IN', {
    day: '2-digit',
    month: 'short',
    year: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  });
}

export function ShowManagementPage() {
  const { hasRole } = useAuth();
  const isAdmin = hasRole('ADMIN');
  const [searchParams] = useSearchParams();

  const [theatres, setTheatres] = useState([]);
  const [selectedTheatreId, setSelectedTheatreId] = useState(searchParams.get('theatreId') || '');
  const [screens, setScreens] = useState([]);
  const [movies, setMovies] = useState([]);
  const [shows, setShows] = useState([]);
  const [statusFilter, setStatusFilter] = useState('');

  const [createOpen, setCreateOpen] = useState(false);
  const [form, setForm] = useState({
    movieId: '',
    screenId: '',
    startLocal: defaultStartLocal(),
    endLocal: '',
    bookingOpenLocal: '',
    bookingCloseLocal: '',
    regularPrice: '200.00',
    premiumPrice: '320.00',
    reclinerPrice: '500.00',
  });

  const [editingShow, setEditingShow] = useState(null);
  const [editTimes, setEditTimes] = useState({
    startLocal: '',
    endLocal: '',
    bookingOpenLocal: '',
    bookingCloseLocal: '',
  });

  const [pricingShow, setPricingShow] = useState(null);
  const [pricingForm, setPricingForm] = useState({
    REGULAR: '200.00',
    PREMIUM: '320.00',
    RECLINER: '500.00',
  });

  const [previewShow, setPreviewShow] = useState(null);
  const [previewSummary, setPreviewSummary] = useState(null);
  const [previewMap, setPreviewMap] = useState(null);

  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);
  const [feedback, setFeedback] = useState(null);

  const loadReferenceData = useCallback(async () => {
    setLoading(true);
    try {
      const [theatrePage, moviePage] = await Promise.all([
        fetchTheatres({ page: 0, size: 50 }),
        fetchPublicMovies({ page: 0, size: 50 }),
      ]);
      setTheatres(theatrePage.items);
      setMovies(moviePage.items);
      setSelectedTheatreId((prev) =>
        prev && theatrePage.items.some((t) => t.id === prev) ? prev : theatrePage.items[0]?.id || ''
      );
      if (moviePage.items.length > 0) {
        setForm((prev) => (prev.movieId ? prev : { ...prev, movieId: moviePage.items[0].id }));
      }
    } catch (err) {
      setError(err.message || 'Failed to load theatres or movies.');
    } finally {
      setLoading(false);
    }
  }, []);

  const loadTheatreData = useCallback(async (theatreId, status) => {
    if (!theatreId) {
      setScreens([]);
      setShows([]);
      return;
    }
    try {
      const [screenList, showPage] = await Promise.all([
        fetchScreens(theatreId),
        fetchTheatreShows(theatreId, { page: 0, size: 50, ...(status ? { status } : {}) }),
      ]);
      setScreens(screenList);
      setShows(showPage.items);
      const firstActive = screenList.find((s) => s.status === 'ACTIVE');
      setForm((prev) => ({
        ...prev,
        screenId: screenList.some((s) => s.id === prev.screenId)
          ? prev.screenId
          : firstActive?.id || screenList[0]?.id || '',
      }));
    } catch (err) {
      setError(err.message || 'Failed to load screens or shows.');
    }
  }, []);

  useEffect(() => {
    loadReferenceData();
  }, [loadReferenceData]);

  useEffect(() => {
    loadTheatreData(selectedTheatreId, statusFilter);
  }, [selectedTheatreId, statusFilter, loadTheatreData]);

  // Auto-calculate end time from movie duration + 15-min turnaround buffer
  useEffect(() => {
    const movie = movies.find((m) => m.id === form.movieId);
    if (!movie || !form.startLocal) return;
    const start = new Date(form.startLocal);
    if (Number.isNaN(start.getTime())) return;
    const end = new Date(start.getTime() + (movie.durationMinutes + BUFFER_MINUTES) * 60 * 1000);
    setForm((prev) => ({ ...prev, endLocal: toLocalInputValue(end) }));
  }, [form.movieId, form.startLocal, movies]);

  async function handleCreateShow(event) {
    event.preventDefault();
    if (!selectedTheatreId) return;
    setError(null);
    setFeedback(null);

    try {
      const payload = {
        movieId: form.movieId,
        screenId: form.screenId,
        startTime: new Date(form.startLocal).toISOString(),
        endTime: new Date(form.endLocal).toISOString(),
        currency: 'INR',
        categoryPrices: {
          REGULAR: Number(form.regularPrice),
          PREMIUM: Number(form.premiumPrice),
          RECLINER: Number(form.reclinerPrice),
        },
      };
      if (form.bookingOpenLocal) {
        payload.bookingOpenAt = new Date(form.bookingOpenLocal).toISOString();
      }
      if (form.bookingCloseLocal) {
        payload.bookingCloseAt = new Date(form.bookingCloseLocal).toISOString();
      }
      const created = await createShow(selectedTheatreId, payload);
      setCreateOpen(false);
      setFeedback(
        `Show scheduled (${created.totalSeats} show seats generated, ${created.availableSeats} AVAILABLE).`
      );
      await loadTheatreData(selectedTheatreId, statusFilter);
    } catch (err) {
      const fields = err.details?.fields?.map((f) => `${f.field}: ${f.message}`).join(' · ');
      setError(
        err.code === 'SHOW_OVERLAP'
          ? `Scheduling conflict: ${err.message}`
          : fields || err.message || 'Unable to schedule show.'
      );
    }
  }

  async function handleStatusTransition(showId, nextStatus) {
    setError(null);
    setFeedback(null);
    try {
      await updateShowStatus(showId, nextStatus);
      setFeedback(`Show status updated to ${nextStatus}.`);
      await loadTheatreData(selectedTheatreId, statusFilter);
    } catch (err) {
      setError(err.message || `Could not transition show to ${nextStatus}.`);
    }
  }

  function openEditModal(show) {
    setEditingShow(show);
    setEditTimes({
      startLocal: toLocalInputValue(new Date(show.startTime)),
      endLocal: toLocalInputValue(new Date(show.endTime)),
      bookingOpenLocal: toLocalInputValue(new Date(show.bookingOpenAt)),
      bookingCloseLocal: toLocalInputValue(new Date(show.bookingCloseAt)),
    });
  }

  async function handleSaveEdit(event) {
    event.preventDefault();
    if (!editingShow) return;
    setError(null);
    setFeedback(null);
    try {
      await updateShow(editingShow.id, {
        startTime: new Date(editTimes.startLocal).toISOString(),
        endTime: new Date(editTimes.endLocal).toISOString(),
        bookingOpenAt: new Date(editTimes.bookingOpenLocal).toISOString(),
        bookingCloseAt: new Date(editTimes.bookingCloseLocal).toISOString(),
      });
      setEditingShow(null);
      setFeedback('Show schedule updated.');
      await loadTheatreData(selectedTheatreId, statusFilter);
    } catch (err) {
      setError(
        err.code === 'SHOW_OVERLAP'
          ? `Scheduling conflict: ${err.message}`
          : err.message || 'Unable to update show schedule.'
      );
    }
  }

  async function openPricingModal(show) {
    setError(null);
    try {
      const summary = await fetchShowSeatSummary(show.id);
      const nextForm = { REGULAR: '200.00', PREMIUM: '320.00', RECLINER: '500.00' };
      summary.categories.forEach((c) => {
        if (c.minPrice != null) nextForm[c.category] = Number(c.minPrice).toFixed(2);
      });
      setPricingForm(nextForm);
      setPricingShow(show);
    } catch (err) {
      setError(err.message || 'Unable to load current pricing.');
    }
  }

  async function handleSavePricing(event) {
    event.preventDefault();
    if (!pricingShow) return;
    setError(null);
    setFeedback(null);
    try {
      const res = await updateShowPricing(pricingShow.id, {
        REGULAR: Number(pricingForm.REGULAR),
        PREMIUM: Number(pricingForm.PREMIUM),
        RECLINER: Number(pricingForm.RECLINER),
      });
      setPricingShow(null);
      setFeedback(`Updated prices on ${res.updatedSeatCount} AVAILABLE seats.`);
      await loadTheatreData(selectedTheatreId, statusFilter);
    } catch (err) {
      setError(err.message || 'Unable to update seat pricing.');
    }
  }

  async function openInventoryPreview(show) {
    setError(null);
    try {
      const [summary, map] = await Promise.all([
        fetchShowSeatSummary(show.id),
        fetchShowSeatMap(show.id),
      ]);
      setPreviewShow(show);
      setPreviewSummary(summary);
      setPreviewMap(map);
    } catch (err) {
      setError(err.message || 'Unable to load show seat inventory.');
    }
  }

  const selectedMovie = movies.find((m) => m.id === form.movieId);

  return (
    <div className="min-h-screen bg-cinema-bg text-slate-100">
      <header className="border-b border-cinema-border/80 bg-cinema-surface/70 backdrop-blur">
        <div className="mx-auto flex max-w-7xl items-center justify-between px-6 py-4">
          <div className="flex items-center gap-6">
            <Link to="/" className="flex items-center gap-2.5">
              <span className="inline-flex h-8 w-8 items-center justify-center rounded-lg bg-cinema-accent font-bold text-white">
                C
              </span>
              <span className="text-lg font-semibold tracking-tight">Show Scheduler</span>
            </Link>
            <nav className="flex items-center gap-4 text-sm">
              <Link to="/theatre-owner" className="text-slate-300 hover:text-white">
                Theatres & Layouts
              </Link>
              <Link to="/theatre-owner/shows" className="font-semibold text-white">
                Shows
              </Link>
              {isAdmin && (
                <Link to="/admin/theatres" className="text-slate-300 hover:text-white">
                  Admin Theatres
                </Link>
              )}
              <Link to="/movies" className="text-slate-300 hover:text-white">
                Public Movies
              </Link>
            </nav>
          </div>
          <Link
            to="/profile"
            className="rounded-lg border border-cinema-border px-3 py-1.5 text-xs font-medium text-slate-200 hover:bg-cinema-surface"
          >
            Profile
          </Link>
        </div>
      </header>

      <main className="mx-auto max-w-7xl px-6 py-8">
        <div className="flex flex-wrap items-center justify-between gap-4">
          <div>
            <h1 className="text-2xl font-bold text-white">Show Scheduling & Seat Inventory</h1>
            <p className="mt-1 text-sm text-slate-400">
              Schedule published movies on active screens with a {BUFFER_MINUTES}-minute turnaround
              buffer. Adjacent back-to-back slots are allowed; overlaps are blocked by PostgreSQL.
            </p>
          </div>
          <button
            onClick={() => setCreateOpen((v) => !v)}
            disabled={!selectedTheatreId || screens.length === 0 || movies.length === 0}
            className="rounded-lg bg-cinema-accent px-4 py-2 text-sm font-semibold text-white hover:bg-cinema-accentHover disabled:opacity-40"
          >
            {createOpen ? 'Close Form' : '+ Schedule Show'}
          </button>
        </div>

        <div className="mt-5 flex flex-wrap items-center gap-3">
          <label className="text-xs font-medium text-slate-400">Theatre:</label>
          <select
            value={selectedTheatreId}
            onChange={(e) => setSelectedTheatreId(e.target.value)}
            className="rounded-lg border border-cinema-border bg-cinema-surface px-3 py-2 text-sm text-white"
          >
            {theatres.map((t) => (
              <option key={t.id} value={t.id}>
                {t.name} ({t.city}) — {t.status}
              </option>
            ))}
          </select>

          <label className="ml-2 text-xs font-medium text-slate-400">Status:</label>
          <select
            value={statusFilter}
            onChange={(e) => setStatusFilter(e.target.value)}
            className="rounded-lg border border-cinema-border bg-cinema-surface px-3 py-2 text-sm text-white"
          >
            <option value="">All statuses</option>
            <option value="SCHEDULED">SCHEDULED</option>
            <option value="PUBLISHED">PUBLISHED</option>
            <option value="CANCELLED">CANCELLED</option>
            <option value="COMPLETED">COMPLETED</option>
          </select>
        </div>

        {error && (
          <div className="mt-4 rounded-lg border border-red-500/40 bg-red-500/10 px-4 py-3 text-sm text-red-300">
            {error}
          </div>
        )}
        {feedback && (
          <div className="mt-4 rounded-lg border border-emerald-500/40 bg-emerald-500/10 px-4 py-3 text-sm text-emerald-300">
            {feedback}
          </div>
        )}

        {createOpen && (
          <form
            onSubmit={handleCreateShow}
            className="mt-6 grid gap-4 rounded-2xl border border-cinema-accent/40 bg-cinema-surface p-6 md:grid-cols-3"
          >
            <h2 className="text-lg font-bold text-white md:col-span-3">Schedule New Show</h2>

            <div>
              <label className="mb-1 block text-xs text-slate-400">Published Movie *</label>
              <select
                required
                value={form.movieId}
                onChange={(e) => setForm({ ...form, movieId: e.target.value })}
                className="w-full rounded-lg border border-cinema-border bg-cinema-bg px-3 py-2 text-sm text-white"
              >
                {movies.map((m) => (
                  <option key={m.id} value={m.id}>
                    {m.title} ({m.durationMinutes}m · {m.language})
                  </option>
                ))}
              </select>
              {selectedMovie && (
                <p className="mt-1 text-[11px] text-slate-500">
                  Min slot: {selectedMovie.durationMinutes + BUFFER_MINUTES} min (
                  {selectedMovie.durationMinutes}m + {BUFFER_MINUTES}m buffer)
                </p>
              )}
            </div>

            <div>
              <label className="mb-1 block text-xs text-slate-400">Active Screen *</label>
              <select
                required
                value={form.screenId}
                onChange={(e) => setForm({ ...form, screenId: e.target.value })}
                className="w-full rounded-lg border border-cinema-border bg-cinema-bg px-3 py-2 text-sm text-white"
              >
                {screens.map((s) => (
                  <option key={s.id} value={s.id} disabled={s.status !== 'ACTIVE'}>
                    {s.name} ({s.screenType} · {s.seatCount} seats) — {s.status}
                  </option>
                ))}
              </select>
            </div>

            <div>
              <label className="mb-1 block text-xs text-slate-400">Start Time (local) *</label>
              <input
                type="datetime-local"
                required
                value={form.startLocal}
                onChange={(e) => setForm({ ...form, startLocal: e.target.value })}
                className="w-full rounded-lg border border-cinema-border bg-cinema-bg px-3 py-2 text-sm text-white"
              />
            </div>

            <div>
              <label className="mb-1 block text-xs text-slate-400">End Time (local) *</label>
              <input
                type="datetime-local"
                required
                value={form.endLocal}
                onChange={(e) => setForm({ ...form, endLocal: e.target.value })}
                className="w-full rounded-lg border border-cinema-border bg-cinema-bg px-3 py-2 text-sm text-white"
              />
            </div>

            <div>
              <label className="mb-1 block text-xs text-slate-400">Booking Open (optional)</label>
              <input
                type="datetime-local"
                value={form.bookingOpenLocal}
                onChange={(e) => setForm({ ...form, bookingOpenLocal: e.target.value })}
                className="w-full rounded-lg border border-cinema-border bg-cinema-bg px-3 py-2 text-sm text-white"
              />
            </div>

            <div>
              <label className="mb-1 block text-xs text-slate-400">Booking Close (optional)</label>
              <input
                type="datetime-local"
                value={form.bookingCloseLocal}
                onChange={(e) => setForm({ ...form, bookingCloseLocal: e.target.value })}
                className="w-full rounded-lg border border-cinema-border bg-cinema-bg px-3 py-2 text-sm text-white"
              />
            </div>

            <div>
              <label className="mb-1 block text-xs text-slate-400">REGULAR Price (INR) *</label>
              <input
                type="number"
                step="0.01"
                min="0"
                required
                value={form.regularPrice}
                onChange={(e) => setForm({ ...form, regularPrice: e.target.value })}
                className="w-full rounded-lg border border-cinema-border bg-cinema-bg px-3 py-2 text-sm text-white"
              />
            </div>

            <div>
              <label className="mb-1 block text-xs text-slate-400">PREMIUM Price (INR) *</label>
              <input
                type="number"
                step="0.01"
                min="0"
                required
                value={form.premiumPrice}
                onChange={(e) => setForm({ ...form, premiumPrice: e.target.value })}
                className="w-full rounded-lg border border-cinema-border bg-cinema-bg px-3 py-2 text-sm text-white"
              />
            </div>

            <div>
              <label className="mb-1 block text-xs text-slate-400">RECLINER Price (INR) *</label>
              <input
                type="number"
                step="0.01"
                min="0"
                required
                value={form.reclinerPrice}
                onChange={(e) => setForm({ ...form, reclinerPrice: e.target.value })}
                className="w-full rounded-lg border border-cinema-border bg-cinema-bg px-3 py-2 text-sm text-white"
              />
            </div>

            <div className="flex justify-end gap-2 md:col-span-3">
              <button
                type="button"
                onClick={() => setCreateOpen(false)}
                className="rounded-lg border border-cinema-border px-4 py-2 text-xs text-slate-300"
              >
                Cancel
              </button>
              <button
                type="submit"
                className="rounded-lg bg-cinema-accent px-5 py-2 text-xs font-semibold text-white hover:bg-cinema-accentHover"
              >
                Create Show & Generate Inventory
              </button>
            </div>
          </form>
        )}

        <div className="mt-6 overflow-x-auto rounded-2xl border border-cinema-border bg-cinema-surface">
          <table className="w-full text-left text-sm">
            <thead className="border-b border-cinema-border text-xs uppercase text-slate-400">
              <tr>
                <th className="px-5 py-3">Movie & Screen</th>
                <th className="px-5 py-3">Schedule</th>
                <th className="px-5 py-3">Inventory</th>
                <th className="px-5 py-3">From</th>
                <th className="px-5 py-3">Status</th>
                <th className="px-5 py-3 text-right">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-cinema-border/60">
              {loading && (
                <tr>
                  <td colSpan={6} className="px-5 py-8 text-center text-slate-400">
                    Loading shows...
                  </td>
                </tr>
              )}
              {!loading && shows.length === 0 && (
                <tr>
                  <td colSpan={6} className="px-5 py-8 text-center text-slate-400">
                    No shows scheduled for this theatre yet.
                  </td>
                </tr>
              )}
              {shows.map((s) => (
                <tr key={s.id}>
                  <td className="px-5 py-3">
                    <p className="font-semibold text-white">{s.movieTitle}</p>
                    <p className="text-xs text-slate-400">
                      {s.screenName} · {s.screenType} · {s.movieLanguage}
                    </p>
                  </td>
                  <td className="px-5 py-3 text-xs text-slate-300">
                    <p>{formatDateTime(s.startTime)}</p>
                    <p className="text-slate-500">to {formatDateTime(s.endTime)}</p>
                  </td>
                  <td className="px-5 py-3 text-xs text-slate-300">
                    <strong className="text-emerald-400">{s.availableSeats}</strong> / {s.totalSeats}{' '}
                    available
                  </td>
                  <td className="px-5 py-3 text-xs font-medium text-slate-200">
                    {formatInr(s.startingPrice, s.currency)}
                  </td>
                  <td className="px-5 py-3">
                    <span
                      className={`rounded-full px-2.5 py-0.5 text-[11px] font-semibold ring-1 ${STATUS_STYLE[s.status]}`}
                    >
                      {s.status}
                    </span>
                  </td>
                  <td className="px-5 py-3 text-right">
                    <div className="flex flex-wrap justify-end gap-1.5">
                      <button
                        onClick={() => openInventoryPreview(s)}
                        className="rounded border border-cinema-border px-2 py-1 text-[11px] text-slate-200 hover:bg-cinema-bg"
                      >
                        Inventory
                      </button>
                      {(s.status === 'SCHEDULED' || s.status === 'PUBLISHED') && (
                        <>
                          <button
                            onClick={() => openEditModal(s)}
                            className="rounded border border-cinema-border px-2 py-1 text-[11px] text-slate-200 hover:bg-cinema-bg"
                          >
                            Edit
                          </button>
                          <button
                            onClick={() => openPricingModal(s)}
                            className="rounded border border-cinema-border px-2 py-1 text-[11px] text-cinema-gold hover:bg-cinema-bg"
                          >
                            Pricing
                          </button>
                        </>
                      )}
                      {s.status === 'SCHEDULED' && (
                        <button
                          onClick={() => handleStatusTransition(s.id, 'PUBLISHED')}
                          className="rounded bg-emerald-600/20 px-2 py-1 text-[11px] font-medium text-emerald-300 ring-1 ring-emerald-500/30"
                        >
                          Publish
                        </button>
                      )}
                      {s.status === 'PUBLISHED' && (
                        <button
                          onClick={() => handleStatusTransition(s.id, 'COMPLETED')}
                          className="rounded bg-slate-700/60 px-2 py-1 text-[11px] text-slate-200"
                        >
                          Complete
                        </button>
                      )}
                      {(s.status === 'SCHEDULED' || s.status === 'PUBLISHED') && (
                        <button
                          onClick={() => handleStatusTransition(s.id, 'CANCELLED')}
                          className="rounded bg-red-600/20 px-2 py-1 text-[11px] text-red-300 ring-1 ring-red-500/30"
                        >
                          Cancel
                        </button>
                      )}
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>

        {/* Edit Schedule Panel */}
        {editingShow && (
          <div className="fixed inset-0 z-40 flex items-center justify-center bg-black/70 p-4">
            <form
              onSubmit={handleSaveEdit}
              className="w-full max-w-lg space-y-4 rounded-2xl border border-cinema-border bg-cinema-surface p-6"
            >
              <h3 className="text-lg font-bold text-white">Edit Schedule — {editingShow.movieTitle}</h3>
              <div className="grid gap-3 sm:grid-cols-2">
                <div>
                  <label className="mb-1 block text-xs text-slate-400">Start Time</label>
                  <input
                    type="datetime-local"
                    required
                    value={editTimes.startLocal}
                    onChange={(e) => setEditTimes({ ...editTimes, startLocal: e.target.value })}
                    className="w-full rounded-lg border border-cinema-border bg-cinema-bg px-3 py-2 text-xs text-white"
                  />
                </div>
                <div>
                  <label className="mb-1 block text-xs text-slate-400">End Time</label>
                  <input
                    type="datetime-local"
                    required
                    value={editTimes.endLocal}
                    onChange={(e) => setEditTimes({ ...editTimes, endLocal: e.target.value })}
                    className="w-full rounded-lg border border-cinema-border bg-cinema-bg px-3 py-2 text-xs text-white"
                  />
                </div>
                <div>
                  <label className="mb-1 block text-xs text-slate-400">Booking Open</label>
                  <input
                    type="datetime-local"
                    required
                    value={editTimes.bookingOpenLocal}
                    onChange={(e) => setEditTimes({ ...editTimes, bookingOpenLocal: e.target.value })}
                    className="w-full rounded-lg border border-cinema-border bg-cinema-bg px-3 py-2 text-xs text-white"
                  />
                </div>
                <div>
                  <label className="mb-1 block text-xs text-slate-400">Booking Close</label>
                  <input
                    type="datetime-local"
                    required
                    value={editTimes.bookingCloseLocal}
                    onChange={(e) => setEditTimes({ ...editTimes, bookingCloseLocal: e.target.value })}
                    className="w-full rounded-lg border border-cinema-border bg-cinema-bg px-3 py-2 text-xs text-white"
                  />
                </div>
              </div>
              <div className="flex justify-end gap-2">
                <button
                  type="button"
                  onClick={() => setEditingShow(null)}
                  className="rounded-lg border border-cinema-border px-4 py-2 text-xs text-slate-300"
                >
                  Close
                </button>
                <button
                  type="submit"
                  className="rounded-lg bg-cinema-accent px-4 py-2 text-xs font-semibold text-white"
                >
                  Save Schedule
                </button>
              </div>
            </form>
          </div>
        )}

        {/* Pricing Update Modal */}
        {pricingShow && (
          <div className="fixed inset-0 z-40 flex items-center justify-center bg-black/70 p-4">
            <form
              onSubmit={handleSavePricing}
              className="w-full max-w-md space-y-4 rounded-2xl border border-cinema-border bg-cinema-surface p-6"
            >
              <div>
                <h3 className="text-lg font-bold text-white">Update Seat Pricing</h3>
                <p className="mt-1 text-xs text-slate-400">
                  Updates apply only to <strong>AVAILABLE</strong> seats for {pricingShow.movieTitle}{' '}
                  ({pricingShow.screenName}).
                </p>
              </div>
              {['REGULAR', 'PREMIUM', 'RECLINER'].map((cat) => (
                <div key={cat}>
                  <label className="mb-1 block text-xs text-slate-400">{cat} (INR)</label>
                  <input
                    type="number"
                    step="0.01"
                    min="0"
                    required
                    value={pricingForm[cat]}
                    onChange={(e) => setPricingForm({ ...pricingForm, [cat]: e.target.value })}
                    className="w-full rounded-lg border border-cinema-border bg-cinema-bg px-3 py-2 text-sm text-white"
                  />
                </div>
              ))}
              <div className="flex justify-end gap-2">
                <button
                  type="button"
                  onClick={() => setPricingShow(null)}
                  className="rounded-lg border border-cinema-border px-4 py-2 text-xs text-slate-300"
                >
                  Close
                </button>
                <button
                  type="submit"
                  className="rounded-lg bg-cinema-accent px-4 py-2 text-xs font-semibold text-white"
                >
                  Update Available Prices
                </button>
              </div>
            </form>
          </div>
        )}

        {/* Inventory Preview Modal */}
        {previewShow && previewSummary && previewMap && (
          <div className="fixed inset-0 z-40 flex items-center justify-center bg-black/75 p-4">
            <div className="max-h-[90vh] w-full max-w-4xl overflow-y-auto rounded-2xl border border-cinema-border bg-cinema-surface p-6">
              <div className="flex items-start justify-between gap-4">
                <div>
                  <h3 className="text-lg font-bold text-white">
                    Show Seat Inventory — {previewShow.movieTitle}
                  </h3>
                  <p className="text-xs text-slate-400">
                    {previewShow.screenName} · {formatDateTime(previewShow.startTime)} · Read-only
                    snapshot (booking enabled in a later phase)
                  </p>
                </div>
                <button
                  onClick={() => {
                    setPreviewShow(null);
                    setPreviewSummary(null);
                    setPreviewMap(null);
                  }}
                  className="rounded-lg border border-cinema-border px-3 py-1.5 text-xs text-slate-200"
                >
                  Close
                </button>
              </div>

              <div className="mt-4 grid gap-3 sm:grid-cols-3">
                {previewSummary.categories.map((cat) => (
                  <div
                    key={cat.category}
                    className="rounded-xl border border-cinema-border bg-cinema-bg p-3 text-xs"
                  >
                    <p className="font-semibold text-white">{cat.category}</p>
                    <p className="mt-1 text-slate-400">
                      {formatInr(cat.minPrice, previewSummary.currency)}
                    </p>
                    <p className="mt-2 text-slate-300">
                      Avail: <strong className="text-emerald-400">{cat.available}</strong> · Blocked:{' '}
                      {cat.blocked} · Maint: {cat.maintenance}
                    </p>
                  </div>
                ))}
              </div>

              <div className="mt-5 overflow-x-auto rounded-xl border border-cinema-border bg-cinema-bg p-4">
                <div className="mx-auto mb-4 h-1.5 w-2/3 rounded-full bg-gradient-to-r from-transparent via-cinema-accent/60 to-transparent" />
                <div className="space-y-1.5">
                  {Array.from({ length: previewMap.totalRows }).map((_, r) => {
                    const rowSeats = previewMap.seats.filter((s) => s.gridRow === r);
                    const byCol = new Map(rowSeats.map((s) => [s.gridCol, s]));
                    return (
                      <div key={r} className="flex items-center justify-center gap-1">
                        {Array.from({ length: previewMap.totalCols }).map((__, c) => {
                          const seat = byCol.get(c);
                          if (!seat) return <div key={c} className="h-8 w-8" />;
                          return (
                            <div
                              key={seat.id}
                              title={`${seat.displayLabel} · ${seat.category} · ${formatInr(seat.price, seat.currency)} · ${seat.status}`}
                              className={`flex h-8 w-8 items-center justify-center rounded border text-[9px] font-semibold ${SEAT_STATUS_COLOR[seat.status]}`}
                            >
                              {seat.displayLabel}
                            </div>
                          );
                        })}
                      </div>
                    );
                  })}
                </div>
                <div className="mt-4 flex flex-wrap justify-center gap-4 text-[11px] text-slate-400">
                  <span>■ Available ({previewSummary.availableSeats})</span>
                  <span className="text-red-300">■ Blocked ({previewSummary.blockedSeats})</span>
                  <span className="text-amber-200">
                    ■ Maintenance ({previewSummary.maintenanceSeats})
                  </span>
                </div>
              </div>
            </div>
          </div>
        )}
      </main>
    </div>
  );
}
