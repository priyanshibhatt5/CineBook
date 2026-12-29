import { Link } from 'react-router-dom';
import { useAuth } from './AuthContext';
import { ProtectedRoute } from './ProtectedRoute';

/**
 * Role-aware route guard accepting canonical CineBook roles:
 * CUSTOMER, ADMIN, THEATRE_OWNER, STAFF.
 */
export function RoleRoute({ allowedRoles, children }) {
  return (
    <ProtectedRoute>
      <RoleCheck allowedRoles={allowedRoles}>{children}</RoleCheck>
    </ProtectedRoute>
  );
}

function RoleCheck({ allowedRoles, children }) {
  const { user } = useAuth();
  const permitted = user?.roles?.some((role) => allowedRoles.includes(role));

  if (!permitted) {
    return (
      <div className="flex min-h-screen flex-col items-center justify-center bg-cinema-bg px-6 text-center text-slate-100">
        <p className="text-sm font-semibold uppercase tracking-widest text-cinema-accent">403 Forbidden</p>
        <h1 className="mt-2 text-2xl font-bold text-white">Access Denied</h1>
        <p className="mt-3 max-w-md text-sm text-slate-400">
          Your account does not have the required role ({allowedRoles.join(', ')}) to view this page.
        </p>
        <Link
          to="/"
          className="mt-6 rounded-lg bg-cinema-accent px-4 py-2 text-sm font-semibold text-white hover:bg-cinema-accentHover"
        >
          Back to Home
        </Link>
      </div>
    );
  }

  return children;
}
