import { useCallback, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { fetchAdminUsers } from '../auth/authApi';
import { createTheatre, fetchTheatres, updateTheatreStatus } from '../theatre-owner/theatresApi';

const EMPTY_FORM = {
  name: '',
  address: '',
  city: '',
  state: '',
  postalCode: '',
  ownerUserId: '',
};

const STATUS_STYLE = {
  ACTIVE: 'bg-emerald-500/15 text-emerald-400 ring-emerald-500/30',
  INACTIVE: 'bg-slate-600/30 text-slate-300 ring-slate-500/40',
  SUSPENDED: 'bg-red-500/15 text-red-300 ring-red-500/30',
};

export function AdminTheatresPage() {
  const [theatres, setTheatres] = useState([]);
  const [eligibleOwners, setEligibleOwners] = useState([]);
  const [form, setForm] = useState(EMPTY_FORM);
  const [formOpen, setFormOpen] = useState(false);
  const [error, setError] = useState(null);
  const [feedback, setFeedback] = useState(null);
  const [loading, setLoading] = useState(true);

  const loadData = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const [theatrePage, users] = await Promise.all([
        fetchTheatres({ page: 0, size: 50 }),
        fetchAdminUsers(),
      ]);
      setTheatres(theatrePage.items);
      setEligibleOwners(
        users.filter((u) => u.roles.includes('THEATRE_OWNER') || u.roles.includes('ADMIN'))
      );
    } catch (err) {
      setError(err.message || 'Unable to load theatres.');
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    loadData();
  }, [loadData]);

  async function handleCreate(event) {
    event.preventDefault();
    setError(null);
    setFeedback(null);
    try {
      await createTheatre({
        name: form.name,
        address: form.address,
        city: form.city,
        state: form.state,
        postalCode: form.postalCode,
        ...(form.ownerUserId ? { ownerUserId: form.ownerUserId } : {}),
      });
      setForm(EMPTY_FORM);
      setFormOpen(false);
      setFeedback('Theatre created and assigned.');
      await loadData();
    } catch (err) {
      setError(err.message || 'Could not create theatre.');
    }
  }

  async function handleStatus(id, status) {
    setError(null);
    setFeedback(null);
    try {
      await updateTheatreStatus(id, status);
      setFeedback(`Theatre status updated to ${status}.`);
      await loadData();
    } catch (err) {
      setError(err.message || 'Could not update theatre status.');
    }
  }

  return (
    <div className="min-h-screen bg-cinema-bg text-slate-100">
      <header className="border-b border-cinema-border/80 bg-cinema-surface/70 backdrop-blur">
        <div className="mx-auto flex max-w-6xl items-center justify-between px-6 py-4">
          <div className="flex items-center gap-6">
            <Link to="/" className="flex items-center gap-2.5">
              <span className="inline-flex h-8 w-8 items-center justify-center rounded-lg bg-cinema-accent font-bold text-white">
                C
              </span>
              <span className="text-lg font-semibold tracking-tight">CineBook Admin</span>
            </Link>
            <nav className="flex items-center gap-4 text-sm">
              <Link to="/admin/movies" className="text-slate-300 hover:text-white">
                Movies
              </Link>
              <Link to="/admin/theatres" className="font-semibold text-white">
                Theatres
              </Link>
              <Link to="/admin/users" className="text-slate-300 hover:text-white">
                Users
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

      <main className="mx-auto max-w-6xl px-6 py-10">
        <div className="flex flex-wrap items-center justify-between gap-4">
          <div>
            <h1 className="text-2xl font-bold text-white">All Theatres</h1>
            <p className="mt-1 text-sm text-slate-400">
              Oversee all theatres, assign owners, and activate, deactivate, or suspend locations.
            </p>
          </div>
          <button
            onClick={() => setFormOpen((v) => !v)}
            className="rounded-lg bg-cinema-accent px-4 py-2 text-sm font-semibold text-white hover:bg-cinema-accentHover"
          >
            {formOpen ? 'Close' : '+ Create & Assign Theatre'}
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

        {formOpen && (
          <form
            onSubmit={handleCreate}
            className="mt-6 grid gap-3 rounded-2xl border border-cinema-accent/40 bg-cinema-surface p-6 md:grid-cols-3"
          >
            <input
              required
              placeholder="Theatre name *"
              value={form.name}
              onChange={(e) => setForm({ ...form, name: e.target.value })}
              className="rounded-lg border border-cinema-border bg-cinema-bg px-3 py-2 text-sm text-white"
            />
            <input
              required
              placeholder="Address *"
              value={form.address}
              onChange={(e) => setForm({ ...form, address: e.target.value })}
              className="rounded-lg border border-cinema-border bg-cinema-bg px-3 py-2 text-sm text-white md:col-span-2"
            />
            <input
              required
              placeholder="City *"
              value={form.city}
              onChange={(e) => setForm({ ...form, city: e.target.value })}
              className="rounded-lg border border-cinema-border bg-cinema-bg px-3 py-2 text-sm text-white"
            />
            <input
              required
              placeholder="State *"
              value={form.state}
              onChange={(e) => setForm({ ...form, state: e.target.value })}
              className="rounded-lg border border-cinema-border bg-cinema-bg px-3 py-2 text-sm text-white"
            />
            <input
              required
              placeholder="Postal code *"
              value={form.postalCode}
              onChange={(e) => setForm({ ...form, postalCode: e.target.value })}
              className="rounded-lg border border-cinema-border bg-cinema-bg px-3 py-2 text-sm text-white"
            />
            <select
              value={form.ownerUserId}
              onChange={(e) => setForm({ ...form, ownerUserId: e.target.value })}
              className="rounded-lg border border-cinema-border bg-cinema-bg px-3 py-2 text-sm text-white md:col-span-2"
            >
              <option value="">Assign to myself (ADMIN)</option>
              {eligibleOwners.map((u) => (
                <option key={u.id} value={u.id}>
                  {u.fullName} ({u.email}) — {u.roles.join(', ')}
                </option>
              ))}
            </select>
            <button
              type="submit"
              className="rounded-lg bg-cinema-accent px-4 py-2 text-sm font-semibold text-white hover:bg-cinema-accentHover"
            >
              Create Theatre
            </button>
          </form>
        )}

        <div className="mt-6 overflow-x-auto rounded-2xl border border-cinema-border bg-cinema-surface">
          <table className="w-full text-left text-sm">
            <thead className="border-b border-cinema-border text-xs uppercase text-slate-400">
              <tr>
                <th className="px-5 py-3">Theatre</th>
                <th className="px-5 py-3">Owner</th>
                <th className="px-5 py-3">Screens</th>
                <th className="px-5 py-3">Status</th>
                <th className="px-5 py-3 text-right">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-cinema-border/60">
              {loading && (
                <tr>
                  <td colSpan={5} className="px-5 py-8 text-center text-slate-400">
                    Loading theatres...
                  </td>
                </tr>
              )}
              {!loading &&
                theatres.map((t) => (
                  <tr key={t.id}>
                    <td className="px-5 py-3">
                      <p className="font-medium text-white">{t.name}</p>
                      <p className="text-xs text-slate-500">{t.city}, {t.state}</p>
                    </td>
                    <td className="px-5 py-3 text-slate-300">{t.ownerName}</td>
                    <td className="px-5 py-3 text-slate-300">{t.screenCount}</td>
                    <td className="px-5 py-3">
                      <span className={`rounded-full px-2.5 py-0.5 text-xs font-semibold ring-1 ${STATUS_STYLE[t.status]}`}>
                        {t.status}
                      </span>
                    </td>
                    <td className="px-5 py-3 text-right">
                      <div className="flex justify-end gap-2">
                        <Link
                          to={`/theatre-owner/shows?theatreId=${t.id}`}
                          className="rounded-lg border border-cinema-border px-2.5 py-1 text-xs text-cinema-gold hover:bg-cinema-bg"
                        >
                          Shows
                        </Link>
                        <Link
                          to={`/theatre-owner?theatreId=${t.id}`}
                          className="rounded-lg border border-cinema-border px-2.5 py-1 text-xs text-slate-200 hover:bg-cinema-bg"
                        >
                          Manage Layout
                        </Link>
                        {t.status !== 'ACTIVE' && (
                          <button
                            onClick={() => handleStatus(t.id, 'ACTIVE')}
                            className="rounded-lg bg-emerald-600/20 px-2.5 py-1 text-xs text-emerald-300 ring-1 ring-emerald-500/30"
                          >
                            Activate
                          </button>
                        )}
                        {t.status !== 'INACTIVE' && (
                          <button
                            onClick={() => handleStatus(t.id, 'INACTIVE')}
                            className="rounded-lg bg-slate-700/50 px-2.5 py-1 text-xs text-slate-300 ring-1 ring-slate-600"
                          >
                            Deactivate
                          </button>
                        )}
                        {t.status !== 'SUSPENDED' && (
                          <button
                            onClick={() => handleStatus(t.id, 'SUSPENDED')}
                            className="rounded-lg bg-red-600/20 px-2.5 py-1 text-xs text-red-300 ring-1 ring-red-500/30"
                          >
                            Suspend
                          </button>
                        )}
                      </div>
                    </td>
                  </tr>
                ))}
            </tbody>
          </table>
        </div>
      </main>
    </div>
  );
}
