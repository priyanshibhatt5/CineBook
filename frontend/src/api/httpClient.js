import axios from 'axios';
import { clearAccessToken, getAccessToken, setAccessToken } from '../features/auth/tokenStore';

const API_BASE_URL =
  import.meta.env.VITE_API_BASE_URL?.replace(/\/+$/, '') || 'http://localhost:18080/api/v1';

const MUTATING_METHODS = new Set(['post', 'put', 'patch', 'delete']);
const CSRF_EXEMPT_SUFFIXES = [
  '/auth/register',
  '/auth/login',
  '/auth/forgot-password',
  '/auth/reset-password',
];
const PUBLIC_AUTH_REQUESTS = [
  { method: 'post', suffix: '/auth/register' },
  { method: 'post', suffix: '/auth/login' },
  { method: 'post', suffix: '/auth/forgot-password' },
  { method: 'post', suffix: '/auth/reset-password' },
  { method: 'get', suffix: '/auth/csrf' },
];

function isPublicAuthRequest(method, url) {
  const path = url.split('?')[0];
  return PUBLIC_AUTH_REQUESTS.some(
    (entry) => entry.method === method && path.endsWith(entry.suffix)
  );
}

function readCookie(name) {
  const escaped = name.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
  const match = document.cookie.match(new RegExp(`(?:^|; )${escaped}=([^;]*)`));
  return match ? decodeURIComponent(match[1]) : null;
}

export function normalizeApiError(error) {
  const problem = error.response?.data;
  return {
    status: error.response?.status ?? 0,
    code: problem?.code ?? 'NETWORK_ERROR',
    message:
      problem?.detail || problem?.title || error.message || 'Unable to reach CineBook server.',
    traceId: problem?.traceId || error.response?.headers?.['x-trace-id'] || null,
    details: problem?.details || null,
  };
}

/**
 * Reusable Axios client:
 * - Access token injected from in-memory store (never localStorage/sessionStorage).
 * - HttpOnly, SameSite=Strict refresh cookie sent via withCredentials: true.
 * - X-XSRF-TOKEN double-submit header sent on mutating requests.
 * - Single-flight 401 refresh queue prevents concurrent refresh races.
 */
export const httpClient = axios.create({
  baseURL: API_BASE_URL,
  withCredentials: true,
  timeout: 10000,
  headers: {
    'Content-Type': 'application/json',
  },
});

const bareClient = axios.create({
  baseURL: API_BASE_URL,
  withCredentials: true,
  timeout: 10000,
  headers: {
    'Content-Type': 'application/json',
  },
});

let csrfPromise = null;

export async function ensureCsrfToken() {
  const existing = readCookie('XSRF-TOKEN');
  if (existing) return existing;
  if (!csrfPromise) {
    csrfPromise = bareClient
      .get('/auth/csrf')
      .then((res) => res.data?.token || readCookie('XSRF-TOKEN'))
      .finally(() => {
        csrfPromise = null;
      });
  }
  return csrfPromise;
}

let refreshPromise = null;
let onAuthExpired = null;

export function registerAuthExpiredHandler(handler) {
  onAuthExpired = handler;
}

export async function refreshAccessTokenSingleFlight() {
  if (!refreshPromise) {
    refreshPromise = (async () => {
      const csrfToken = await ensureCsrfToken();
      const response = await bareClient.post(
        '/auth/refresh',
        {},
        {
          headers: csrfToken ? { 'X-XSRF-TOKEN': csrfToken } : {},
        }
      );
      setAccessToken(response.data.accessToken);
      return response.data;
    })().finally(() => {
      refreshPromise = null;
    });
  }
  return refreshPromise;
}

httpClient.interceptors.request.use(async (config) => {
  const method = (config.method || 'get').toLowerCase();
  const url = config.url || '';
  const isPublicAuth = isPublicAuthRequest(method, url);

  const token = getAccessToken();
  if (token && !isPublicAuth) {
    config.headers.Authorization = `Bearer ${token}`;
  }

  const isCsrfExempt = CSRF_EXEMPT_SUFFIXES.some((suffix) => url.endsWith(suffix));

  if (MUTATING_METHODS.has(method) && !isCsrfExempt) {
    const csrfToken = await ensureCsrfToken();
    if (csrfToken) {
      config.headers['X-XSRF-TOKEN'] = csrfToken;
    }
  }
  return config;
});

httpClient.interceptors.response.use(
  (response) => response,
  async (error) => {
    const originalRequest = error.config;
    const status = error.response?.status;
    const url = originalRequest?.url || '';
    const isAuthEntrypoint =
      url.endsWith('/auth/login') ||
      url.endsWith('/auth/register') ||
      url.endsWith('/auth/refresh') ||
      url.endsWith('/auth/logout');

    if (status === 401 && originalRequest && !originalRequest._retried && !isAuthEntrypoint) {
      originalRequest._retried = true;
      try {
        const refreshed = await refreshAccessTokenSingleFlight();
        originalRequest.headers.Authorization = `Bearer ${refreshed.accessToken}`;
        return httpClient(originalRequest);
      } catch (refreshError) {
        clearAccessToken();
        if (onAuthExpired) onAuthExpired();
        return Promise.reject(normalizeApiError(refreshError));
      }
    }

    return Promise.reject(normalizeApiError(error));
  }
);
