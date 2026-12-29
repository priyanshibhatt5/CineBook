import { useState } from 'react';
import { Link } from 'react-router-dom';
import { requestPasswordReset } from './authApi';
import { AuthFormLayout } from './AuthFormLayout';

export function ForgotPasswordPage() {
  const [email, setEmail] = useState('');
  const [submittedMsg, setSubmittedMsg] = useState(null);
  const [error, setError] = useState(null);
  const [submitting, setSubmitting] = useState(false);

  async function handleSubmit(event) {
    event.preventDefault();
    setError(null);
    setSubmittedMsg(null);
    setSubmitting(true);
    try {
      const data = await requestPasswordReset(email);
      setSubmittedMsg(data.message);
    } catch (err) {
      setError(err.message || 'Unable to process request.');
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <AuthFormLayout
      title="Forgot your password?"
      subtitle="Enter your email and we'll send a single-use reset link if an account exists."
      footer={
        <Link to="/login" className="font-medium text-cinema-accent hover:text-cinema-accentHover">
          Back to sign in
        </Link>
      }
    >
      <form onSubmit={handleSubmit} className="space-y-4">
        {error && (
          <div className="rounded-lg border border-red-500/40 bg-red-500/10 px-3 py-2 text-sm text-red-300">
            {error}
          </div>
        )}
        {submittedMsg && (
          <div className="rounded-lg border border-emerald-500/40 bg-emerald-500/10 px-3 py-2 text-sm text-emerald-300">
            {submittedMsg}
          </div>
        )}
        <div>
          <label htmlFor="email" className="block text-sm font-medium text-slate-300">
            Email
          </label>
          <input
            id="email"
            type="email"
            required
            value={email}
            onChange={(e) => setEmail(e.target.value)}
            className="mt-1.5 w-full rounded-lg border border-cinema-border bg-cinema-bg px-3.5 py-2.5 text-sm text-white outline-none focus:border-cinema-accent"
            placeholder="you@example.com"
          />
        </div>
        <button
          type="submit"
          disabled={submitting}
          className="w-full rounded-lg bg-cinema-accent px-4 py-2.5 text-sm font-semibold text-white transition hover:bg-cinema-accentHover disabled:opacity-60"
        >
          {submitting ? 'Sending link...' : 'Send reset link'}
        </button>
      </form>
    </AuthFormLayout>
  );
}
