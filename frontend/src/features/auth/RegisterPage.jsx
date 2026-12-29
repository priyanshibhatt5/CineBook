import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { useAuth } from './AuthContext';
import { AuthFormLayout } from './AuthFormLayout';

export function RegisterPage() {
  const { register } = useAuth();
  const navigate = useNavigate();

  const [fullName, setFullName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState(null);
  const [submitting, setSubmitting] = useState(false);

  async function handleSubmit(event) {
    event.preventDefault();
    setError(null);
    setSubmitting(true);
    try {
      await register({ fullName, email, password });
      navigate('/profile', { replace: true });
    } catch (err) {
      const fieldMsg = err.details?.fields?.map((f) => `${f.field}: ${f.message}`).join(' ');
      setError(fieldMsg || err.message || 'Unable to create account.');
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <AuthFormLayout
      title="Create your account"
      subtitle="Join CineBook as a customer to book seats in real time."
      footer={
        <>
          Already have an account?{' '}
          <Link to="/login" className="font-medium text-cinema-accent hover:text-cinema-accentHover">
            Sign in
          </Link>
        </>
      }
    >
      <form onSubmit={handleSubmit} className="space-y-4">
        {error && (
          <div className="rounded-lg border border-red-500/40 bg-red-500/10 px-3 py-2 text-sm text-red-300">
            {error}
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
            placeholder="Alex Rivera"
          />
        </div>
        <div>
          <label htmlFor="email" className="block text-sm font-medium text-slate-300">
            Email
          </label>
          <input
            id="email"
            type="email"
            required
            autoComplete="email"
            value={email}
            onChange={(e) => setEmail(e.target.value)}
            className="mt-1.5 w-full rounded-lg border border-cinema-border bg-cinema-bg px-3.5 py-2.5 text-sm text-white outline-none focus:border-cinema-accent"
            placeholder="you@example.com"
          />
        </div>
        <div>
          <label htmlFor="password" className="block text-sm font-medium text-slate-300">
            Password
          </label>
          <input
            id="password"
            type="password"
            required
            minLength={8}
            autoComplete="new-password"
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            className="mt-1.5 w-full rounded-lg border border-cinema-border bg-cinema-bg px-3.5 py-2.5 text-sm text-white outline-none focus:border-cinema-accent"
            placeholder="Min 8 chars, A-z, 0-9, symbol"
          />
          <p className="mt-1 text-xs text-slate-500">
            Use 8–72 characters with uppercase, lowercase, number, and special character.
          </p>
        </div>
        <button
          type="submit"
          disabled={submitting}
          className="w-full rounded-lg bg-cinema-accent px-4 py-2.5 text-sm font-semibold text-white transition hover:bg-cinema-accentHover disabled:opacity-60"
        >
          {submitting ? 'Creating account...' : 'Create account'}
        </button>
      </form>
    </AuthFormLayout>
  );
}
