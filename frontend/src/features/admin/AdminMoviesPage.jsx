import { useCallback, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import {
  createAdminGenre,
  createAdminMovie,
  fetchAdminGenres,
  fetchAdminMovieById,
  fetchAdminMovies,
  updateAdminMovie,
  updateAdminMovieStatus,
} from '../movies/moviesApi';

const EMPTY_FORM = {
  title: '',
  slug: '',
  description: '',
  posterUrl: '',
  trailerUrl: '',
  durationMinutes: 120,
  releaseDate: '2026-12-28',
  ageRating: 'UA-13+',
  language: 'English',
  status: 'DRAFT',
  genreIds: [],
};

const STATUS_BADGES = {
  PUBLISHED: 'bg-emerald-500/15 text-emerald-400 ring-emerald-500/30',
  DRAFT: 'bg-amber-500/15 text-amber-300 ring-amber-500/30',
  ARCHIVED: 'bg-slate-600/30 text-slate-300 ring-slate-500/40',
};

export function AdminMoviesPage() {
  const [genres, setGenres] = useState([]);
  const [moviesPage, setMoviesPage] = useState(null);
  const [page, setPage] = useState(0);
  const [statusFilter, setStatusFilter] = useState('');
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);
  const [feedback, setFeedback] = useState(null);

  const [newGenreName, setNewGenreName] = useState('');
  const [editingId, setEditingId] = useState(null);
  const [formOpen, setFormOpen] = useState(false);
  const [form, setForm] = useState(EMPTY_FORM);
  const [formError, setFormError] = useState(null);
  const [saving, setSaving] = useState(false);

  const loadData = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const [genreList, movieData] = await Promise.all([
        fetchAdminGenres(),
        fetchAdminMovies({ page, size: 10, ...(statusFilter ? { status: statusFilter } : {}) }),
      ]);
      setGenres(genreList);
      setMoviesPage(movieData);
    } catch (err) {
      setError(err.message || 'Unable to load movies.');
    } finally {
      setLoading(false);
    }
  }, [page, statusFilter]);

  useEffect(() => {
    loadData();
  }, [loadData]);

  function openCreateForm() {
    setEditingId(null);
    setForm(EMPTY_FORM);
    setFormError(null);
    setFormOpen(true);
  }

  async function openEditForm(movieId) {
    setFormError(null);
    try {
      const detail = await fetchAdminMovieById(movieId);
      setEditingId(movieId);
      setForm({
        title: detail.title,
        slug: detail.slug,
        description: detail.description,
        posterUrl: detail.posterUrl || '',
        trailerUrl: detail.trailerUrl || '',
        durationMinutes: detail.durationMinutes,
        releaseDate: detail.releaseDate,
        ageRating: detail.ageRating,
        language: detail.language,
        status: detail.status,
        genreIds: detail.genres.map((g) => g.id),
      });
      setFormOpen(true);
    } catch (err) {
      setError(err.message || 'Failed to load movie details.');
    }
  }

  function toggleGenre(genreId) {
    setForm((prev) => {
      const exists = prev.genreIds.includes(genreId);
      return {
        ...prev,
        genreIds: exists
          ? prev.genreIds.filter((id) => id !== genreId)
          : [...prev.genreIds, genreId],
      };
    });
  }

  async function handleAddGenre(event) {
    event.preventDefault();
    if (!newGenreName.trim()) return;
    setError(null);
    setFeedback(null);
    try {
      const created = await createAdminGenre(newGenreName.trim());
      setNewGenreName('');
      setGenres((prev) => [...prev, created].sort((a, b) => a.name.localeCompare(b.name)));
      setFeedback(`Added genre "${created.name}".`);
    } catch (err) {
      setError(err.message || 'Could not create genre.');
    }
  }

  async function handleSaveMovie(event) {
    event.preventDefault();
    setFormError(null);
    setSaving(true);
    try {
      const payload = {
        title: form.title,
        slug: form.slug || null,
        description: form.description,
        posterUrl: form.posterUrl || null,
        trailerUrl: form.trailerUrl || null,
        durationMinutes: Number(form.durationMinutes),
        releaseDate: form.releaseDate,
        ageRating: form.ageRating,
        language: form.language,
        genreIds: form.genreIds,
      };
      if (editingId) {
        await updateAdminMovie(editingId, payload);
        setFeedback('Movie updated successfully.');
      } else {
        await createAdminMovie({ ...payload, status: form.status });
        setFeedback('Movie created successfully.');
      }
      setFormOpen(false);
      await loadData();
    } catch (err) {
      const fieldMsg = err.details?.fields?.map((f) => `${f.field}: ${f.message}`).join(' · ');
      setFormError(fieldMsg || err.message || 'Unable to save movie.');
    } finally {
      setSaving(false);
    }
  }

  async function handleStatusChange(movieId, nextStatus) {
    setError(null);
    setFeedback(null);
    try {
      await updateAdminMovieStatus(movieId, nextStatus);
      setFeedback(`Movie status updated to ${nextStatus}.`);
      await loadData();
    } catch (err) {
      setError(err.message || 'Unable to update movie status.');
    }
  }

  const movies = moviesPage?.items || [];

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
              <Link to="/movies" className="text-slate-300 hover:text-white">
                Catalog
              </Link>
              <Link to="/admin/movies" className="font-semibold text-white">
                Movies
              </Link>
              <Link to="/admin/theatres" className="text-slate-300 hover:text-white">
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
            <h1 className="text-2xl font-bold text-white">Movie Management</h1>
            <p className="mt-1 text-sm text-slate-400">
              Create, edit, publish, unpublish, and archive movies (ADMIN only).
            </p>
          </div>
          <button
            onClick={openCreateForm}
            className="rounded-lg bg-cinema-accent px-4 py-2 text-sm font-semibold text-white hover:bg-cinema-accentHover"
          >
            + Add Movie
          </button>
        </div>

        <div className="mt-6 flex flex-wrap items-center justify-between gap-4 rounded-2xl border border-cinema-border bg-cinema-surface p-4">
          <div className="flex items-center gap-2">
            <label htmlFor="statusFilter" className="text-xs font-medium text-slate-400">
              Filter status:
            </label>
            <select
              id="statusFilter"
              value={statusFilter}
              onChange={(e) => {
                setStatusFilter(e.target.value);
                setPage(0);
              }}
              className="rounded-lg border border-cinema-border bg-cinema-bg px-3 py-1.5 text-xs text-white outline-none focus:border-cinema-accent"
            >
              <option value="">All statuses</option>
              <option value="DRAFT">DRAFT</option>
              <option value="PUBLISHED">PUBLISHED</option>
              <option value="ARCHIVED">ARCHIVED</option>
            </select>
          </div>

          <form onSubmit={handleAddGenre} className="flex items-center gap-2">
            <input
              type="text"
              value={newGenreName}
              onChange={(e) => setNewGenreName(e.target.value)}
              placeholder="New genre name..."
              className="rounded-lg border border-cinema-border bg-cinema-bg px-3 py-1.5 text-xs text-white outline-none focus:border-cinema-accent"
            />
            <button
              type="submit"
              className="rounded-lg border border-cinema-border px-3 py-1.5 text-xs font-medium text-slate-200 hover:bg-cinema-bg"
            >
              Add Genre
            </button>
          </form>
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
          <div className="mt-6 rounded-2xl border border-cinema-accent/40 bg-cinema-surface p-6 shadow-xl">
            <div className="flex items-center justify-between">
              <h2 className="text-lg font-bold text-white">
                {editingId ? 'Edit Movie' : 'Add New Movie'}
              </h2>
              <button
                onClick={() => setFormOpen(false)}
                className="text-xs text-slate-400 hover:text-white"
              >
                Cancel
              </button>
            </div>

            {formError && (
              <div className="mt-4 rounded-lg border border-red-500/40 bg-red-500/10 px-3 py-2 text-sm text-red-300">
                {formError}
              </div>
            )}

            <form onSubmit={handleSaveMovie} className="mt-4 grid gap-4 md:grid-cols-2">
              <div>
                <label className="block text-xs font-medium text-slate-300">Title *</label>
                <input
                  required
                  value={form.title}
                  onChange={(e) => setForm({ ...form, title: e.target.value })}
                  className="mt-1 w-full rounded-lg border border-cinema-border bg-cinema-bg px-3 py-2 text-sm text-white outline-none focus:border-cinema-accent"
                />
              </div>
              <div>
                <label className="block text-xs font-medium text-slate-300">
                  Slug {editingId ? '*' : '(optional, auto-generated)'}
                </label>
                <input
                  required={Boolean(editingId)}
                  value={form.slug}
                  onChange={(e) => setForm({ ...form, slug: e.target.value })}
                  placeholder="my-movie-slug"
                  className="mt-1 w-full rounded-lg border border-cinema-border bg-cinema-bg px-3 py-2 text-sm text-white outline-none focus:border-cinema-accent"
                />
              </div>
              <div className="md:col-span-2">
                <label className="block text-xs font-medium text-slate-300">Description *</label>
                <textarea
                  required
                  rows={3}
                  minLength={10}
                  value={form.description}
                  onChange={(e) => setForm({ ...form, description: e.target.value })}
                  className="mt-1 w-full rounded-lg border border-cinema-border bg-cinema-bg px-3 py-2 text-sm text-white outline-none focus:border-cinema-accent"
                />
              </div>
              <div>
                <label className="block text-xs font-medium text-slate-300">Poster URL</label>
                <input
                  type="url"
                  value={form.posterUrl}
                  onChange={(e) => setForm({ ...form, posterUrl: e.target.value })}
                  placeholder="https://..."
                  className="mt-1 w-full rounded-lg border border-cinema-border bg-cinema-bg px-3 py-2 text-sm text-white outline-none focus:border-cinema-accent"
                />
              </div>
              <div>
                <label className="block text-xs font-medium text-slate-300">Trailer URL</label>
                <input
                  type="url"
                  value={form.trailerUrl}
                  onChange={(e) => setForm({ ...form, trailerUrl: e.target.value })}
                  placeholder="https://..."
                  className="mt-1 w-full rounded-lg border border-cinema-border bg-cinema-bg px-3 py-2 text-sm text-white outline-none focus:border-cinema-accent"
                />
              </div>
              <div className="grid grid-cols-3 gap-3 md:col-span-2">
                <div>
                  <label className="block text-xs font-medium text-slate-300">Duration (min) *</label>
                  <input
                    required
                    type="number"
                    min={15}
                    max={480}
                    value={form.durationMinutes}
                    onChange={(e) => setForm({ ...form, durationMinutes: e.target.value })}
                    className="mt-1 w-full rounded-lg border border-cinema-border bg-cinema-bg px-3 py-2 text-sm text-white outline-none focus:border-cinema-accent"
                  />
                </div>
                <div>
                  <label className="block text-xs font-medium text-slate-300">Release Date *</label>
                  <input
                    required
                    type="date"
                    value={form.releaseDate}
                    onChange={(e) => setForm({ ...form, releaseDate: e.target.value })}
                    className="mt-1 w-full rounded-lg border border-cinema-border bg-cinema-bg px-3 py-2 text-sm text-white outline-none focus:border-cinema-accent"
                  />
                </div>
                <div>
                  <label className="block text-xs font-medium text-slate-300">Age Rating *</label>
                  <input
                    required
                    value={form.ageRating}
                    onChange={(e) => setForm({ ...form, ageRating: e.target.value })}
                    placeholder="UA-13+"
                    className="mt-1 w-full rounded-lg border border-cinema-border bg-cinema-bg px-3 py-2 text-sm text-white outline-none focus:border-cinema-accent"
                  />
                </div>
              </div>
              <div>
                <label className="block text-xs font-medium text-slate-300">Language *</label>
                <input
                  required
                  value={form.language}
                  onChange={(e) => setForm({ ...form, language: e.target.value })}
                  className="mt-1 w-full rounded-lg border border-cinema-border bg-cinema-bg px-3 py-2 text-sm text-white outline-none focus:border-cinema-accent"
                />
              </div>
              {!editingId && (
                <div>
                  <label className="block text-xs font-medium text-slate-300">Initial Status</label>
                  <select
                    value={form.status}
                    onChange={(e) => setForm({ ...form, status: e.target.value })}
                    className="mt-1 w-full rounded-lg border border-cinema-border bg-cinema-bg px-3 py-2 text-sm text-white outline-none focus:border-cinema-accent"
                  >
                    <option value="DRAFT">DRAFT</option>
                    <option value="PUBLISHED">PUBLISHED</option>
                    <option value="ARCHIVED">ARCHIVED</option>
                  </select>
                </div>
              )}
              <div className="md:col-span-2">
                <span className="block text-xs font-medium text-slate-300">Genres *</span>
                <div className="mt-2 flex flex-wrap gap-2">
                  {genres.map((g) => {
                    const selected = form.genreIds.includes(g.id);
                    return (
                      <button
                        key={g.id}
                        type="button"
                        onClick={() => toggleGenre(g.id)}
                        className={`rounded-full px-3 py-1 text-xs font-medium ring-1 transition ${
                          selected
                            ? 'bg-cinema-accent text-white ring-cinema-accent'
                            : 'bg-cinema-bg text-slate-300 ring-cinema-border hover:border-slate-500'
                        }`}
                      >
                        {g.name}
                      </button>
                    );
                  })}
                </div>
              </div>
              <div className="flex justify-end gap-3 md:col-span-2">
                <button
                  type="button"
                  onClick={() => setFormOpen(false)}
                  className="rounded-lg border border-cinema-border px-4 py-2 text-sm text-slate-300"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  disabled={saving}
                  className="rounded-lg bg-cinema-accent px-5 py-2 text-sm font-semibold text-white hover:bg-cinema-accentHover disabled:opacity-60"
                >
                  {saving ? 'Saving...' : editingId ? 'Save Changes' : 'Create Movie'}
                </button>
              </div>
            </form>
          </div>
        )}

        <div className="mt-6 overflow-x-auto rounded-2xl border border-cinema-border bg-cinema-surface">
          <table className="w-full text-left text-sm">
            <thead className="border-b border-cinema-border text-xs uppercase text-slate-400">
              <tr>
                <th className="px-5 py-3">Title</th>
                <th className="px-5 py-3">Language</th>
                <th className="px-5 py-3">Release</th>
                <th className="px-5 py-3">Status</th>
                <th className="px-5 py-3 text-right">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-cinema-border/60">
              {loading && (
                <tr>
                  <td colSpan={5} className="px-5 py-8 text-center text-slate-400">
                    Loading movies...
                  </td>
                </tr>
              )}
              {!loading && movies.length === 0 && (
                <tr>
                  <td colSpan={5} className="px-5 py-8 text-center text-slate-400">
                    No movies match the selected filter.
                  </td>
                </tr>
              )}
              {!loading &&
                movies.map((m) => (
                  <tr key={m.id}>
                    <td className="px-5 py-3">
                      <p className="font-medium text-white">{m.title}</p>
                      <p className="text-xs text-slate-500">
                        {m.durationMinutes} min · {m.genres.map((g) => g.name).join(', ')}
                      </p>
                    </td>
                    <td className="px-5 py-3 text-slate-300">{m.language}</td>
                    <td className="px-5 py-3 text-slate-300">{m.releaseDate}</td>
                    <td className="px-5 py-3">
                      <span
                        className={`rounded-full px-2.5 py-0.5 text-xs font-semibold ring-1 ${
                          STATUS_BADGES[m.status] || ''
                        }`}
                      >
                        {m.status}
                      </span>
                    </td>
                    <td className="px-5 py-3 text-right">
                      <div className="flex justify-end gap-2">
                        <button
                          onClick={() => openEditForm(m.id)}
                          className="rounded-lg border border-cinema-border px-2.5 py-1 text-xs text-slate-200 hover:bg-cinema-bg"
                        >
                          Edit
                        </button>
                        {m.status !== 'PUBLISHED' && (
                          <button
                            onClick={() => handleStatusChange(m.id, 'PUBLISHED')}
                            className="rounded-lg bg-emerald-600/20 px-2.5 py-1 text-xs font-medium text-emerald-300 ring-1 ring-emerald-500/30 hover:bg-emerald-600/30"
                          >
                            Publish
                          </button>
                        )}
                        {m.status === 'PUBLISHED' && (
                          <button
                            onClick={() => handleStatusChange(m.id, 'DRAFT')}
                            className="rounded-lg bg-amber-600/20 px-2.5 py-1 text-xs font-medium text-amber-200 ring-1 ring-amber-500/30 hover:bg-amber-600/30"
                          >
                            Unpublish
                          </button>
                        )}
                        {m.status !== 'ARCHIVED' && (
                          <button
                            onClick={() => handleStatusChange(m.id, 'ARCHIVED')}
                            className="rounded-lg bg-slate-700/50 px-2.5 py-1 text-xs text-slate-300 ring-1 ring-slate-600 hover:bg-slate-700"
                          >
                            Archive
                          </button>
                        )}
                      </div>
                    </td>
                  </tr>
                ))}
            </tbody>
          </table>
        </div>

        {moviesPage && moviesPage.totalPages > 1 && (
          <div className="mt-6 flex items-center justify-center gap-3">
            <button
              disabled={!moviesPage.hasPrevious}
              onClick={() => setPage((p) => Math.max(0, p - 1))}
              className="rounded-lg border border-cinema-border bg-cinema-surface px-4 py-1.5 text-xs text-slate-200 disabled:opacity-40"
            >
              Previous
            </button>
            <span className="text-xs text-slate-400">
              Page {moviesPage.page + 1} of {moviesPage.totalPages}
            </span>
            <button
              disabled={!moviesPage.hasNext}
              onClick={() => setPage((p) => p + 1)}
              className="rounded-lg border border-cinema-border bg-cinema-surface px-4 py-1.5 text-xs text-slate-200 disabled:opacity-40"
            >
              Next
            </button>
          </div>
        )}
      </main>
    </div>
  );
}
