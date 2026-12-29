import { Link } from 'react-router-dom';

export function NotFoundPage() {
  return (
    <div className="flex min-h-screen flex-col items-center justify-center bg-cinema-bg px-6 text-center text-slate-100">
      <p className="text-sm font-semibold uppercase tracking-widest text-cinema-accent">404</p>
      <h1 className="mt-2 text-3xl font-bold text-white">Page not found</h1>
      <p className="mt-3 text-sm text-slate-400">
        The route you requested does not exist in this Phase 1 build.
      </p>
      <Link
        to="/"
        className="mt-6 rounded-lg bg-cinema-accent px-4 py-2 text-sm font-semibold text-white transition hover:bg-cinema-accentHover"
      >
        Back to CineBook
      </Link>
    </div>
  );
}
