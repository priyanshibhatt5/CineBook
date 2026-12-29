import { useCallback, useEffect, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { SeatLayoutGrid } from '../../components/SeatLayoutGrid';
import { useAuth } from '../auth/AuthContext';
import {
  createScreen,
  createScreenSeats,
  createTheatre,
  fetchScreenSeatLayout,
  fetchScreens,
  fetchTheatres,
  updatePhysicalSeatStatus,
  updateScreenStatus,
  updateTheatre,
  updateTheatreStatus,
} from './theatresApi';

const EMPTY_THEATRE_FORM = {
  name: '',
  description: '',
  address: '',
  city: '',
  state: '',
  country: 'India',
  postalCode: '',
  contactEmail: '',
  contactPhone: '',
};

const EMPTY_SCREEN_FORM = {
  name: '',
  screenType: '2D',
  totalRows: 5,
  totalCols: 8,
};

const STATUS_STYLE = {
  ACTIVE: 'bg-emerald-500/15 text-emerald-400 ring-emerald-500/30',
  INACTIVE: 'bg-slate-600/30 text-slate-300 ring-slate-500/40',
  SUSPENDED: 'bg-red-500/15 text-red-300 ring-red-500/30',
  MAINTENANCE: 'bg-amber-500/15 text-amber-200 ring-amber-500/30',
};

export function TheatreOwnerDashboardPage() {
  const { hasRole } = useAuth();
  const isAdmin = hasRole('ADMIN');
  const [searchParams] = useSearchParams();

  const [theatres, setTheatres] = useState([]);
  const [selectedTheatreId, setSelectedTheatreId] = useState(searchParams.get('theatreId') || null);
  const [screens, setScreens] = useState([]);
  const [selectedScreenId, setSelectedScreenId] = useState(null);
  const [layout, setLayout] = useState(null);
  const [selectedSeat, setSelectedSeat] = useState(null);
  const [newSeatCategory, setNewSeatCategory] = useState('REGULAR');

  const [theatreFormOpen, setTheatreFormOpen] = useState(false);
  const [editingTheatreId, setEditingTheatreId] = useState(null);
  const [theatreForm, setTheatreForm] = useState(EMPTY_THEATRE_FORM);

  const [screenFormOpen, setScreenFormOpen] = useState(false);
  const [screenForm, setScreenForm] = useState(EMPTY_SCREEN_FORM);

  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);
  const [feedback, setFeedback] = useState(null);

  const loadTheatres = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const data = await fetchTheatres({ page: 0, size: 50 });
      setTheatres(data.items);
      if (!selectedTheatreId && data.items.length > 0) {
        setSelectedTheatreId(data.items[0].id);
      }
    } catch (err) {
      setError(err.message || 'Failed to load theatres.');
    } finally {
      setLoading(false);
    }
  }, [selectedTheatreId]);

  const loadScreens = useCallback(async (theatreId) => {
    if (!theatreId) {
      setScreens([]);
      setSelectedScreenId(null);
      return;
    }
    try {
      const list = await fetchScreens(theatreId);
      setScreens(list);
      setSelectedScreenId((prev) => (list.some((s) => s.id === prev) ? prev : list[0]?.id || null));
    } catch (err) {
      setError(err.message || 'Failed to load screens.');
    }
  }, []);

  const loadLayout = useCallback(async (screenId) => {
    if (!screenId) {
      setLayout(null);
      return;
    }
    try {
      const data = await fetchScreenSeatLayout(screenId);
      setLayout(data);
      setSelectedSeat((prev) =>
        prev ? data.seats.find((s) => s.id === prev.id) || null : null
      );
    } catch (err) {
      setError(err.message || 'Failed to load seat layout.');
    }
  }, []);

  useEffect(() => {
    loadTheatres();
  }, [loadTheatres]);

  useEffect(() => {
    loadScreens(selectedTheatreId);
  }, [selectedTheatreId, loadScreens]);

  useEffect(() => {
    loadLayout(selectedScreenId);
  }, [selectedScreenId, loadLayout]);

  const selectedTheatre = theatres.find((t) => t.id === selectedTheatreId) || null;

  async function handleSaveTheatre(event) {
    event.preventDefault();
    setError(null);
    setFeedback(null);
    try {
      if (editingTheatreId) {
        await updateTheatre(editingTheatreId, theatreForm);
        setFeedback('Theatre updated.');
      } else {
        const created = await createTheatre(theatreForm);
        setSelectedTheatreId(created.id);
        setFeedback('Theatre created.');
      }
      setTheatreFormOpen(false);
      await loadTheatres();
    } catch (err) {
      const fields = err.details?.fields?.map((f) => `${f.field}: ${f.message}`).join(' · ');
      setError(fields || err.message || 'Unable to save theatre.');
    }
  }

  async function handleTheatreStatus(theatreId, nextStatus) {
    setError(null);
    setFeedback(null);
    try {
      await updateTheatreStatus(theatreId, nextStatus);
      setFeedback(`Theatre status set to ${nextStatus}.`);
      await loadTheatres();
    } catch (err) {
      setError(err.message || 'Unable to update theatre status.');
    }
  }

  async function handleCreateScreen(event) {
    event.preventDefault();
    if (!selectedTheatreId) return;
    setError(null);
    setFeedback(null);
    try {
      const created = await createScreen(selectedTheatreId, {
        name: screenForm.name,
        screenType: screenForm.screenType,
        totalRows: Number(screenForm.totalRows),
        totalCols: Number(screenForm.totalCols),
      });
      setScreenForm(EMPTY_SCREEN_FORM);
      setScreenFormOpen(false);
      setSelectedScreenId(created.id);
      setFeedback(`Screen "${created.name}" created.`);
      await loadScreens(selectedTheatreId);
      await loadTheatres();
    } catch (err) {
      setError(err.message || 'Unable to create screen.');
    }
  }

  async function handleScreenStatus(screenId, nextStatus) {
    setError(null);
    setFeedback(null);
    try {
      await updateScreenStatus(screenId, nextStatus);
      setFeedback(`Screen status updated to ${nextStatus}.`);
      await loadScreens(selectedTheatreId);
      await loadLayout(screenId);
    } catch (err) {
      setError(err.message || 'Unable to update screen status.');
    }
  }

  async function handleQuickFillRowGrid() {
    if (!layout || layout.totalSeats > 0) return;
    setError(null);
    setFeedback(null);
    const seats = [];
    for (let r = 0; r < layout.totalRows; r++) {
      const rowLabel = String.fromCharCode(65 + (r % 26));
      const category = r === layout.totalRows - 1 ? 'RECLINER' : r >= Math.floor(layout.totalRows / 2) ? 'PREMIUM' : 'REGULAR';
      let num = 1;
      for (let c = 0; c < layout.totalCols; c++) {
        // Insert a center aisle when grid has 6+ columns
        if (layout.totalCols >= 6 && c === Math.floor(layout.totalCols / 2)) {
          continue;
        }
        seats.push({
          rowLabel,
          seatNumber: num,
          displayLabel: `${rowLabel}${num}`,
          category,
          status: 'ACTIVE',
          gridRow: r,
          gridCol: c,
        });
        num++;
      }
    }
    try {
      const updated = await createScreenSeats(layout.screenId, seats);
      setLayout(updated);
      setFeedback(`Generated ${updated.totalSeats} physical seats with center aisle.`);
      await loadScreens(selectedTheatreId);
    } catch (err) {
      setError(err.message || 'Could not generate seat layout.');
    }
  }

  async function handleAddSeatAtCell(gridRow, gridCol) {
    if (!layout) return;
    setError(null);
    setFeedback(null);
    const rowLabel = String.fromCharCode(65 + (gridRow % 26));
    const existingNums = (layout.seats || [])
      .filter((s) => s.rowLabel === rowLabel)
      .map((s) => s.seatNumber);
    const nextNum = existingNums.length > 0 ? Math.max(...existingNums) + 1 : 1;

    try {
      const updated = await createScreenSeats(layout.screenId, [
        {
          rowLabel,
          seatNumber: nextNum,
          displayLabel: `${rowLabel}${nextNum}`,
          category: newSeatCategory,
          status: 'ACTIVE',
          gridRow,
          gridCol,
        },
      ]);
      setLayout(updated);
      setFeedback(`Added seat ${rowLabel}${nextNum} (${newSeatCategory}).`);
      await loadScreens(selectedTheatreId);
    } catch (err) {
      setError(err.message || 'Could not add seat.');
    }
  }

  async function handleSeatStatusChange(seatId, status) {
    setError(null);
    setFeedback(null);
    try {
      await updatePhysicalSeatStatus(seatId, status);
      setFeedback(`Seat status updated to ${status}.`);
      await loadLayout(selectedScreenId);
    } catch (err) {
      setError(err.message || 'Could not update seat status.');
    }
  }

  function startEditTheatre(t) {
    setEditingTheatreId(t.id);
    setTheatreForm({
      name: t.name,
      description: '',
      address: t.address,
      city: t.city,
      state: t.state,
      country: t.country,
      postalCode: t.postalCode,
      contactEmail: '',
      contactPhone: '',
    });
    setTheatreFormOpen(true);
  }

  return (
    <div className="min-h-screen bg-cinema-bg text-slate-100">
      <header className="border-b border-cinema-border/80 bg-cinema-surface/70 backdrop-blur">
        <div className="mx-auto flex max-w-7xl items-center justify-between px-6 py-4">
          <div className="flex items-center gap-6">
            <Link to="/" className="flex items-center gap-2.5">
              <span className="inline-flex h-8 w-8 items-center justify-center rounded-lg bg-cinema-accent font-bold text-white">
                C
              </span>
              <span className="text-lg font-semibold tracking-tight">
                {isAdmin ? 'CineBook Theatre Console' : 'Theatre Owner Dashboard'}
              </span>
            </Link>
            <nav className="flex items-center gap-4 text-sm">
              <Link to="/theatre-owner/shows" className="text-slate-300 hover:text-white">
                Manage Shows
              </Link>
              <Link to="/theatres" className="text-slate-300 hover:text-white">
                Public Theatres
              </Link>
              {isAdmin && (
                <Link to="/admin/theatres" className="text-slate-300 hover:text-white">
                  Admin Theatres
                </Link>
              )}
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
            <h1 className="text-2xl font-bold text-white">Theatres, Screens & Seat Layouts</h1>
            <p className="mt-1 text-sm text-slate-400">
              Manage physical theatre infrastructure and seat categories. Click any seat to block or
              mark for maintenance; click dashed `+` cells to add seats.
            </p>
          </div>
          <button
            onClick={() => {
              setEditingTheatreId(null);
              setTheatreForm(EMPTY_THEATRE_FORM);
              setTheatreFormOpen(true);
            }}
            className="rounded-lg bg-cinema-accent px-4 py-2 text-sm font-semibold text-white hover:bg-cinema-accentHover"
          >
            + New Theatre
          </button>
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

        {theatreFormOpen && (
          <form
            onSubmit={handleSaveTheatre}
            className="mt-6 grid gap-3 rounded-2xl border border-cinema-accent/40 bg-cinema-surface p-6 md:grid-cols-3"
          >
            <h2 className="text-lg font-bold text-white md:col-span-3">
              {editingTheatreId ? 'Edit Theatre' : 'Create Theatre'}
            </h2>
            <input
              required
              placeholder="Theatre name *"
              value={theatreForm.name}
              onChange={(e) => setTheatreForm({ ...theatreForm, name: e.target.value })}
              className="rounded-lg border border-cinema-border bg-cinema-bg px-3 py-2 text-sm text-white outline-none focus:border-cinema-accent"
            />
            <input
              required
              placeholder="Address *"
              value={theatreForm.address}
              onChange={(e) => setTheatreForm({ ...theatreForm, address: e.target.value })}
              className="rounded-lg border border-cinema-border bg-cinema-bg px-3 py-2 text-sm text-white outline-none focus:border-cinema-accent md:col-span-2"
            />
            <input
              required
              placeholder="City *"
              value={theatreForm.city}
              onChange={(e) => setTheatreForm({ ...theatreForm, city: e.target.value })}
              className="rounded-lg border border-cinema-border bg-cinema-bg px-3 py-2 text-sm text-white outline-none focus:border-cinema-accent"
            />
            <input
              required
              placeholder="State *"
              value={theatreForm.state}
              onChange={(e) => setTheatreForm({ ...theatreForm, state: e.target.value })}
              className="rounded-lg border border-cinema-border bg-cinema-bg px-3 py-2 text-sm text-white outline-none focus:border-cinema-accent"
            />
            <input
              required
              placeholder="Postal code *"
              value={theatreForm.postalCode}
              onChange={(e) => setTheatreForm({ ...theatreForm, postalCode: e.target.value })}
              className="rounded-lg border border-cinema-border bg-cinema-bg px-3 py-2 text-sm text-white outline-none focus:border-cinema-accent"
            />
            <input
              type="email"
              placeholder="Contact email"
              value={theatreForm.contactEmail}
              onChange={(e) => setTheatreForm({ ...theatreForm, contactEmail: e.target.value })}
              className="rounded-lg border border-cinema-border bg-cinema-bg px-3 py-2 text-sm text-white outline-none focus:border-cinema-accent"
            />
            <input
              placeholder="Contact phone"
              value={theatreForm.contactPhone}
              onChange={(e) => setTheatreForm({ ...theatreForm, contactPhone: e.target.value })}
              className="rounded-lg border border-cinema-border bg-cinema-bg px-3 py-2 text-sm text-white outline-none focus:border-cinema-accent"
            />
            <input
              placeholder="Description"
              value={theatreForm.description}
              onChange={(e) => setTheatreForm({ ...theatreForm, description: e.target.value })}
              className="rounded-lg border border-cinema-border bg-cinema-bg px-3 py-2 text-sm text-white outline-none focus:border-cinema-accent"
            />
            <div className="flex justify-end gap-2 md:col-span-3">
              <button
                type="button"
                onClick={() => setTheatreFormOpen(false)}
                className="rounded-lg border border-cinema-border px-4 py-2 text-xs text-slate-300"
              >
                Cancel
              </button>
              <button
                type="submit"
                className="rounded-lg bg-cinema-accent px-4 py-2 text-xs font-semibold text-white hover:bg-cinema-accentHover"
              >
                Save Theatre
              </button>
            </div>
          </form>
        )}

        <div className="mt-6 grid gap-6 lg:grid-cols-12">
          {/* Left: Theatre list */}
          <aside className="space-y-3 lg:col-span-3">
            <h2 className="text-xs font-semibold uppercase tracking-widest text-slate-400">
              Your Theatres ({theatres.length})
            </h2>
            {loading && <div className="h-24 animate-pulse rounded-xl bg-cinema-surface" />}
            {!loading && theatres.length === 0 && (
              <div className="rounded-xl border border-cinema-border bg-cinema-surface p-4 text-xs text-slate-400">
                No theatres yet. Click &ldquo;+ New Theatre&rdquo; to begin.
              </div>
            )}
            {theatres.map((t) => (
              <div
                key={t.id}
                onClick={() => setSelectedTheatreId(t.id)}
                className={`cursor-pointer rounded-xl border p-4 transition ${
                  selectedTheatreId === t.id
                    ? 'border-cinema-accent bg-cinema-surface'
                    : 'border-cinema-border bg-cinema-surface/60 hover:border-slate-500'
                }`}
              >
                <div className="flex items-start justify-between gap-2">
                  <h3 className="text-sm font-semibold text-white">{t.name}</h3>
                  <span className={`rounded-full px-2 py-0.5 text-[10px] font-semibold ring-1 ${STATUS_STYLE[t.status]}`}>
                    {t.status}
                  </span>
                </div>
                <p className="mt-1 text-xs text-slate-400">
                  {t.city} · {t.screenCount} screens
                </p>
                <div className="mt-3 flex flex-wrap gap-1.5">
                  <button
                    type="button"
                    onClick={(e) => {
                      e.stopPropagation();
                      startEditTheatre(t);
                    }}
                    className="rounded border border-cinema-border px-2 py-0.5 text-[11px] text-slate-200 hover:bg-cinema-bg"
                  >
                    Edit
                  </button>
                  {t.status === 'ACTIVE' && (
                    <button
                      type="button"
                      onClick={(e) => {
                        e.stopPropagation();
                        handleTheatreStatus(t.id, 'INACTIVE');
                      }}
                      className="rounded border border-cinema-border px-2 py-0.5 text-[11px] text-slate-300 hover:bg-cinema-bg"
                    >
                      Deactivate
                    </button>
                  )}
                  {t.status === 'INACTIVE' && (
                    <button
                      type="button"
                      onClick={(e) => {
                        e.stopPropagation();
                        handleTheatreStatus(t.id, 'ACTIVE');
                      }}
                      className="rounded bg-emerald-600/20 px-2 py-0.5 text-[11px] text-emerald-300"
                    >
                      Activate
                    </button>
                  )}
                </div>
              </div>
            ))}
          </aside>

          {/* Right: Screens & Seat Layout Editor */}
          <section className="space-y-5 lg:col-span-9">
            {!selectedTheatre ? (
              <div className="rounded-2xl border border-cinema-border bg-cinema-surface p-10 text-center text-sm text-slate-400">
                Select a theatre to manage its screens and seat layouts.
              </div>
            ) : (
              <>
                <div className="rounded-2xl border border-cinema-border bg-cinema-surface p-5">
                  <div className="flex flex-wrap items-center justify-between gap-3">
                    <div>
                      <h2 className="text-lg font-bold text-white">{selectedTheatre.name} — Screens</h2>
                      <p className="text-xs text-slate-400">{selectedTheatre.address}, {selectedTheatre.city}</p>
                    </div>
                    <button
                      onClick={() => setScreenFormOpen((v) => !v)}
                      className="rounded-lg border border-cinema-accent/60 px-3 py-1.5 text-xs font-semibold text-cinema-accent hover:bg-cinema-accent/10"
                    >
                      {screenFormOpen ? 'Close' : '+ Add Screen'}
                    </button>
                  </div>

                  {screenFormOpen && (
                    <form onSubmit={handleCreateScreen} className="mt-4 grid gap-3 border-t border-cinema-border pt-4 sm:grid-cols-5">
                      <input
                        required
                        placeholder="Name (e.g. Audi 3)"
                        value={screenForm.name}
                        onChange={(e) => setScreenForm({ ...screenForm, name: e.target.value })}
                        className="rounded-lg border border-cinema-border bg-cinema-bg px-3 py-2 text-xs text-white outline-none focus:border-cinema-accent"
                      />
                      <input
                        required
                        placeholder="Type (IMAX, 2D)"
                        value={screenForm.screenType}
                        onChange={(e) => setScreenForm({ ...screenForm, screenType: e.target.value })}
                        className="rounded-lg border border-cinema-border bg-cinema-bg px-3 py-2 text-xs text-white outline-none focus:border-cinema-accent"
                      />
                      <input
                        required
                        type="number"
                        min={1}
                        max={50}
                        placeholder="Rows"
                        value={screenForm.totalRows}
                        onChange={(e) => setScreenForm({ ...screenForm, totalRows: e.target.value })}
                        className="rounded-lg border border-cinema-border bg-cinema-bg px-3 py-2 text-xs text-white outline-none focus:border-cinema-accent"
                      />
                      <input
                        required
                        type="number"
                        min={1}
                        max={60}
                        placeholder="Cols"
                        value={screenForm.totalCols}
                        onChange={(e) => setScreenForm({ ...screenForm, totalCols: e.target.value })}
                        className="rounded-lg border border-cinema-border bg-cinema-bg px-3 py-2 text-xs text-white outline-none focus:border-cinema-accent"
                      />
                      <button
                        type="submit"
                        className="rounded-lg bg-cinema-accent px-3 py-2 text-xs font-semibold text-white hover:bg-cinema-accentHover"
                      >
                        Create Screen
                      </button>
                    </form>
                  )}

                  <div className="mt-4 flex flex-wrap gap-2">
                    {screens.map((s) => (
                      <div
                        key={s.id}
                        className={`flex items-center gap-2 rounded-lg border px-3 py-2 text-xs ${
                          selectedScreenId === s.id
                            ? 'border-cinema-accent bg-cinema-accent/15 text-white'
                            : 'border-cinema-border bg-cinema-bg text-slate-300'
                        }`}
                      >
                        <button
                          type="button"
                          onClick={() => setSelectedScreenId(s.id)}
                          className="font-semibold"
                        >
                          {s.name} ({s.screenType} · {s.seatCount} seats)
                        </button>
                        <select
                          value={s.status}
                          onChange={(e) => handleScreenStatus(s.id, e.target.value)}
                          className="rounded border border-cinema-border bg-cinema-surface px-1.5 py-0.5 text-[10px] text-slate-200"
                        >
                          <option value="ACTIVE">ACTIVE</option>
                          <option value="MAINTENANCE">MAINTENANCE</option>
                          <option value="INACTIVE">INACTIVE</option>
                        </select>
                      </div>
                    ))}
                  </div>
                </div>

                {layout && (
                  <div className="rounded-2xl border border-cinema-border bg-cinema-surface p-5">
                    <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
                      <div>
                        <h3 className="text-base font-bold text-white">
                          Seat Layout Editor — {layout.screenName} ({layout.totalRows} × {layout.totalCols})
                        </h3>
                        <p className="text-xs text-slate-400">
                          Total: {layout.totalSeats} · Active: {layout.statusCounts?.ACTIVE ?? 0} · Blocked:{' '}
                          {layout.statusCounts?.BLOCKED ?? 0} · Maintenance: {layout.statusCounts?.MAINTENANCE ?? 0}
                        </p>
                      </div>
                      <div className="flex flex-wrap items-center gap-2">
                        <label className="text-xs text-slate-400">New seat category:</label>
                        <select
                          value={newSeatCategory}
                          onChange={(e) => setNewSeatCategory(e.target.value)}
                          className="rounded-lg border border-cinema-border bg-cinema-bg px-2.5 py-1 text-xs text-white"
                        >
                          <option value="REGULAR">REGULAR</option>
                          <option value="PREMIUM">PREMIUM</option>
                          <option value="RECLINER">RECLINER</option>
                        </select>
                        {layout.totalSeats === 0 && (
                          <button
                            onClick={handleQuickFillRowGrid}
                            className="rounded-lg bg-cinema-accent px-3 py-1.5 text-xs font-semibold text-white hover:bg-cinema-accentHover"
                          >
                            Auto-generate Layout
                          </button>
                        )}
                      </div>
                    </div>

                    <SeatLayoutGrid
                      layout={layout}
                      selectedSeatId={selectedSeat?.id}
                      onSeatClick={setSelectedSeat}
                      onEmptyCellClick={handleAddSeatAtCell}
                    />

                    {selectedSeat && (
                      <div className="mt-4 flex flex-wrap items-center justify-between gap-3 rounded-xl border border-cinema-border bg-cinema-bg p-4 text-xs">
                        <div>
                          <span className="font-semibold text-white">Seat {selectedSeat.displayLabel}</span>
                          <span className="ml-2 text-slate-400">
                            Category: {selectedSeat.category} · Current: {selectedSeat.status} · Pos ({selectedSeat.gridRow},{' '}
                            {selectedSeat.gridCol})
                          </span>
                        </div>
                        <div className="flex gap-2">
                          <button
                            onClick={() => handleSeatStatusChange(selectedSeat.id, 'ACTIVE')}
                            className="rounded bg-emerald-600/20 px-3 py-1 font-medium text-emerald-300 ring-1 ring-emerald-500/30"
                          >
                            Mark ACTIVE
                          </button>
                          <button
                            onClick={() => handleSeatStatusChange(selectedSeat.id, 'BLOCKED')}
                            className="rounded bg-red-600/20 px-3 py-1 font-medium text-red-300 ring-1 ring-red-500/30"
                          >
                            Block
                          </button>
                          <button
                            onClick={() => handleSeatStatusChange(selectedSeat.id, 'MAINTENANCE')}
                            className="rounded bg-amber-600/20 px-3 py-1 font-medium text-amber-200 ring-1 ring-amber-500/30"
                          >
                            Maintenance
                          </button>
                        </div>
                      </div>
                    )}
                  </div>
                )}
              </>
            )}
          </section>
        </div>
      </main>
    </div>
  );
}
