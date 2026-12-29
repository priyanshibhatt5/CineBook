import { useEffect, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { fetchMyProfile, updateMyProfile } from './authApi';
import { useAuth } from './AuthContext';

export function ProfilePage() {
  const { user, setUser, logout, hasRole } = useAuth();
  const navigate = useNavigate();

  const [fullName, setFullName] = useState(user?.fullName || '');
  const [phone, setPhone] = useState(user?.phone || '');
  const [saving, setSaving] = useState(false);
  const [message, setMessage] = useState(null);
  const [error, setError] = useState(null);

  useEffect(() => {
    fetchMyProfile()
      .then((profile) => {
        setUser(profile);
        setFullName(profile.fullName);
        setPhone(profile.phone || '');
      })
      .catch((err) => setError(err.message));
  }, [setUser]);

  async function handleSave(event) {
    event.preventDefault();
    setSaving(true);
    setMessage(null);
    setError(null);
    try {
      const updated = await updateMyProfile({ fullName, phone });
      setUser(updated);
      setMessage('Profile updated successfully.');
    } catch (err) {
      const fieldMsg = err.details?.fields?.map((f) => `${f.field}: ${f.message}`).join(' ');
      setError(fieldMsg || err.message || 'Unable to update profile.');
    } finally {
      setSaving(false);
    }
  }

  async function handleLogout() {
    await logout();
    navigate('/login', { replace: true });
  }

  return (
    <div className="min-h-screen bg-cinema-bg text-slate-100">
      <header className="border-b border-cinema-border/80 bg-cinema-surface/70 backdrop-blur">
        <div className="mx-auto flex max-w-4xl items-center justify-between px-6 py-4">
          <Link to="/" className="flex items-center gap-2.5">
            <span className="inline-flex h-8 w-8 items-center justify-center rounded-lg bg-cinema-accent font-bold text-white">
              C
            </span>
            <span className="text-lg font-semibold tracking-tight">CineBook</span>
          </Link>
          <div className="flex items-center gap-3">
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
              <Link
                to="/theatre-owner"
                className="rounded-lg border border-cinema-border px-3 py-1.5 text-xs font-medium text-slate-200 hover:bg-cinema-surface"
              >
                Owner Dashboard
              </Link>
            )}
            {hasRole('ADMIN') && (
              <>
                <Link
                  to="/admin/movies"
                  className="rounded-lg border border-cinema-border px-3 py-1.5 text-xs font-medium text-slate-200 hover:bg-cinema-surface"
                >
                  Admin Movies
                </Link>
                <Link
                  to="/admin/theatres"
                  className="rounded-lg border border-cinema-border px-3 py-1.5 text-xs font-medium text-slate-200 hover:bg-cinema-surface"
                >
                  Admin Theatres
                </Link>
                <Link
                  to="/admin/users"
                  className="rounded-lg border border-cinema-border px-3 py-1.5 text-xs font-medium text-slate-200 hover:bg-cinema-surface"
                >
                  Admin Users
                </Link>
              </>
            )}
            <button
              onClick={handleLogout}
              className="rounded-lg border border-cinema-border px-3 py-1.5 text-xs font-medium text-slate-200 hover:border-red-500/50 hover:text-red-300"
            >
              Sign out
            </button>
          </div>
        </div>
      </header>

      <main className="mx-auto max-w-4xl px-6 py-12">
        <div className="rounded-2xl border border-cinema-border bg-cinema-surface p-8 shadow-xl">
          <div className="flex flex-wrap items-center justify-between gap-4 border-b border-cinema-border pb-6">
            <div>
              <h1 className="text-2xl font-bold text-white">Your Profile</h1>
              <p className="mt-1 text-sm text-slate-400">{user?.email}</p>
            </div>
            <div className="flex flex-wrap gap-2">
              {user?.roles?.map((role) => (
                <span
                  key={role}
                  className="rounded-full bg-cinema-accent/15 px-3 py-1 text-xs font-semibold text-cinema-accent ring-1 ring-cinema-accent/30"
                >
                  {role}
                </span>
              ))}
            </div>
          </div>

          <form onSubmit={handleSave} className="mt-6 max-w-lg space-y-4">
            {error && (
              <div className="rounded-lg border border-red-500/40 bg-red-500/10 px-3 py-2 text-sm text-red-300">
                {error}
              </div>
            )}
            {message && (
              <div className="rounded-lg border border-emerald-500/40 bg-emerald-500/10 px-3 py-2 text-sm text-emerald-300">
                {message}
              </div>
            )}
            <div>
              <label htmlFor="fullName" className="block text-sm font-medium text-slate-300">
                Full name
              </label>
              <input
                id="fullName"
                type="text"
                required
                minLength={2}
                maxLength={150}
                value={fullName}
                onChange={(e) => setFullName(e.target.value)}
                className="mt-1.5 w-full rounded-lg border border-cinema-border bg-cinema-bg px-3.5 py-2.5 text-sm text-white outline-none focus:border-cinema-accent"
              />
            </div>
            <div>
              <label htmlFor="phone" className="block text-sm font-medium text-slate-300">
                Phone number
              </label>
              <input
                id="phone"
                type="tel"
                value={phone}
                onChange={(e) => setPhone(e.target.value)}
                className="mt-1.5 w-full rounded-lg border border-cinema-border bg-cinema-bg px-3.5 py-2.5 text-sm text-white outline-none focus:border-cinema-accent"
                placeholder="+91 98765 43210"
              />
            </div>
            <p className="text-xs text-slate-500">
              Email address and assigned roles cannot be modified from your profile.
            </p>
            <button
              type="submit"
              disabled={saving}
              className="rounded-lg bg-cinema-accent px-5 py-2.5 text-sm font-semibold text-white transition hover:bg-cinema-accentHover disabled:opacity-60"
            >
              {saving ? 'Saving...' : 'Save changes'}
            </button>
          </form>
        </div>
      </main>
    </div>
  );
}
