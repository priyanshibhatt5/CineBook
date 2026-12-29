import { httpClient } from '../../api/httpClient';

export async function fetchPublicMovies(params = {}) {
  const response = await httpClient.get('/movies', { params });
  return response.data;
}

export async function fetchPublicMovieById(id) {
  const response = await httpClient.get(`/movies/${id}`);
  return response.data;
}

export async function fetchPublicGenres() {
  const response = await httpClient.get('/genres');
  return response.data;
}

export async function fetchAdminMovies(params = {}) {
  const response = await httpClient.get('/admin/movies', { params });
  return response.data;
}

export async function fetchAdminMovieById(id) {
  const response = await httpClient.get(`/admin/movies/${id}`);
  return response.data;
}

export async function createAdminMovie(payload) {
  const response = await httpClient.post('/admin/movies', payload);
  return response.data;
}

export async function updateAdminMovie(id, payload) {
  const response = await httpClient.put(`/admin/movies/${id}`, payload);
  return response.data;
}

export async function updateAdminMovieStatus(id, status) {
  const response = await httpClient.patch(`/admin/movies/${id}/status`, { status });
  return response.data;
}

export async function fetchAdminGenres() {
  const response = await httpClient.get('/admin/genres');
  return response.data;
}

export async function createAdminGenre(name) {
  const response = await httpClient.post('/admin/genres', { name });
  return response.data;
}
