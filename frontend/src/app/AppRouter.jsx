import { BrowserRouter, Route, Routes } from 'react-router-dom';
import { LandingPlaceholder } from '../components/LandingPlaceholder';
import { NotFoundPage } from '../components/NotFoundPage';
import { AdminMoviesPage } from '../features/admin/AdminMoviesPage';
import { AdminTheatresPage } from '../features/admin/AdminTheatresPage';
import { AdminUsersPage } from '../features/admin/AdminUsersPage';
import { AuthProvider } from '../features/auth/AuthContext';
import { ForgotPasswordPage } from '../features/auth/ForgotPasswordPage';
import { LoginPage } from '../features/auth/LoginPage';
import { ProfilePage } from '../features/auth/ProfilePage';
import { ProtectedRoute } from '../features/auth/ProtectedRoute';
import { RegisterPage } from '../features/auth/RegisterPage';
import { ResetPasswordPage } from '../features/auth/ResetPasswordPage';
import { RoleRoute } from '../features/auth/RoleRoute';
import { MovieDetailsPage } from '../features/movies/MovieDetailsPage';
import { MoviesPage } from '../features/movies/MoviesPage';
import { ShowManagementPage } from '../features/shows/ShowManagementPage';
import { TheatreDetailsPage } from '../features/theatre-owner/TheatreDetailsPage';
import { TheatreOwnerDashboardPage } from '../features/theatre-owner/TheatreOwnerDashboardPage';
import { TheatresPage } from '../features/theatre-owner/TheatresPage';

export function AppRouter() {
  return (
    <AuthProvider>
      <BrowserRouter>
        <Routes>
          <Route path="/" element={<LandingPlaceholder />} />
          <Route path="/movies" element={<MoviesPage />} />
          <Route path="/movies/:id" element={<MovieDetailsPage />} />
          <Route path="/theatres" element={<TheatresPage />} />
          <Route path="/theatres/:id" element={<TheatreDetailsPage />} />
          <Route
            path="/theatre-owner"
            element={
              <RoleRoute allowedRoles={['THEATRE_OWNER', 'ADMIN']}>
                <TheatreOwnerDashboardPage />
              </RoleRoute>
            }
          />
          <Route
            path="/theatre-owner/shows"
            element={
              <RoleRoute allowedRoles={['THEATRE_OWNER', 'ADMIN']}>
                <ShowManagementPage />
              </RoleRoute>
            }
          />
          <Route path="/login" element={<LoginPage />} />
          <Route path="/register" element={<RegisterPage />} />
          <Route path="/forgot-password" element={<ForgotPasswordPage />} />
          <Route path="/reset-password" element={<ResetPasswordPage />} />
          <Route
            path="/profile"
            element={
              <ProtectedRoute>
                <ProfilePage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/admin/users"
            element={
              <RoleRoute allowedRoles={['ADMIN']}>
                <AdminUsersPage />
              </RoleRoute>
            }
          />
          <Route
            path="/admin/movies"
            element={
              <RoleRoute allowedRoles={['ADMIN']}>
                <AdminMoviesPage />
              </RoleRoute>
            }
          />
          <Route
            path="/admin/theatres"
            element={
              <RoleRoute allowedRoles={['ADMIN']}>
                <AdminTheatresPage />
              </RoleRoute>
            }
          />
          <Route path="*" element={<NotFoundPage />} />
        </Routes>
      </BrowserRouter>
    </AuthProvider>
  );
}
