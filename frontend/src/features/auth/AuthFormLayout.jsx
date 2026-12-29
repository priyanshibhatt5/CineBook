import { Link } from 'react-router-dom';

export function AuthFormLayout({ title, subtitle, children, footer }) {
  return (
    <div className="flex min-h-screen flex-col items-center justify-center bg-cinema-bg px-4 py-12 text-slate-100">
      <Link to="/" className="mb-8 flex items-center gap-2.5">
        <span className="inline-flex h-9 w-9 items-center justify-center rounded-lg bg-cinema-accent text-lg font-bold text-white">
          C
        </span>
        <span className="text-xl font-semibold tracking-tight text-white">CineBook</span>
      </Link>

      <div className="w-full max-w-md rounded-2xl border border-cinema-border bg-cinema-surface p-8 shadow-2xl">
        <h1 className="text-2xl font-bold tracking-tight text-white">{title}</h1>
        {subtitle && <p className="mt-2 text-sm text-slate-400">{subtitle}</p>}
        <div className="mt-6">{children}</div>
        {footer && <div className="mt-6 border-t border-cinema-border pt-5 text-center text-sm text-slate-400">{footer}</div>}
      </div>
    </div>
  );
}
