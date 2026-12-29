import { useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { confirmPasswordReset } from './authApi';
import { AuthFormLayout } from './AuthFormLayout';

export function ResetPasswordPage() {
  const [searchParams] = useSearchParams();
  const [token, setToken] = useState(searchParams.get('token') || '');
  const [newPassword, setNewPassword] = useState('');
  const [successMsg, setSuccessMsg] = useState(null);
  const [error, setError] = useState(null);
  const [submitting, setSubmitting] = useState(false);

  async function handleSubmit(event) {
    event.preventDefault();
    setError(null);
    setSuccessMsg(null);
    setSubmitting(true);
    try {
      const data = await confirmPasswordReset({ token, newPassword });
      setSuccessMsg(data.message);
      setNewPassword('');
    } catch (err) {
      const fieldMsg = err.details?.fields?.map((f) => `${f.field}: ${f.message}`).join(' ');
      setError(fieldMsg || err.message || 'Unable to reset password.');
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <AuthFormLayout
      title="Set a new password"
      subtitle="Reset links expire after 15 minutes and can only be used once."
      footer={
        <Link to="/login" className="font-medium text-cinema-accent hover:text-cinema-accentHover">
          Return to sign in
        </Link>
      }
    >
      <form onSubmit={handleSubmit} className="space-y-4">
        {error && (
          <div className="rounded-lg border border-red-500/40 bg-red-500/10 px-3 py-2 text-sm text-red-300">
            {error}
          </div>
        )}
        {successMsg && (
          <div className="rounded-lg border border-emerald-500/40 bg-emerald-500/10 px-3 py-2 text-sm text-emerald-300">
            {successMsg}
          </div>
        )}
        <div>
          <label htmlFor="token" className="block text-sm font-medium text-slate-300">
            Reset token
          </label>
          <input
            id="token"
            type="text"
            required
            value={token}
            onChange={(e) => setToken(e.target.value)}
            className="mt-1.5 w-full rounded-lg border border-cinema-border bg-cinema-bg px-3.5 py-2.5 text-sm text-white outline-none focus:border-cinema-accent"
            placeholder="Paste reset token"
          />
        </div>
        <div>
          <label htmlFor="newPassword" className="block text-sm font-medium text-slate-300">
            New password
          </label>
          <input
            id="newPassword"
            type="password"
            required
            minLength={8}
            autoComplete="new-password"
            value={newPassword}
            onChange={(e) => setNewPassword(e.target.value)}
            className="mt-1.5 w-full rounded-lg border border-cinema-border bg-cinema-bg px-3.5 py-2.5 text-sm text-white outline-none focus:border-cinema-accent"
            placeholder="Min 8 chars, A-z, 0-9, symbol"
          />
        </div>
        <button
          type="submit"
          disabled={submitting}
          className="w-full rounded-lg bg-cinema-accent px-4 py-2.5 text-sm font-semibold text-white transition hover:bg-cinema-accentHover disabled:opacity-60"
        >
          {submitting ? 'Updating password...' : 'Reset password'}
        </button>
      </form>
    </AuthFormLayout>
  );
}
