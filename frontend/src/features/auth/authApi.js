import { httpClient, refreshAccessTokenSingleFlight } from '../../api/httpClient';

export async function registerUser(payload) {
  const response = await httpClient.post('/auth/register', payload);
  return response.data;
}

export async function loginUser(payload) {
  const response = await httpClient.post('/auth/login', payload);
  return response.data;
}

export async function refreshSession() {
  return refreshAccessTokenSingleFlight();
}

export async function logoutUser() {
  await httpClient.post('/auth/logout');
}

export async function requestPasswordReset(email) {
  const response = await httpClient.post('/auth/forgot-password', { email });
  return response.data;
}

export async function confirmPasswordReset(payload) {
  const response = await httpClient.post('/auth/reset-password', payload);
  return response.data;
}

export async function fetchMyProfile() {
  const response = await httpClient.get('/users/me');
  return response.data;
}

export async function updateMyProfile(payload) {
  const response = await httpClient.patch('/users/me', payload);
  return response.data;
}

export async function fetchAdminUsers() {
  const response = await httpClient.get('/admin/users');
  return response.data;
}
