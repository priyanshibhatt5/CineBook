import { httpClient } from '../../api/httpClient';

export async function fetchMovieShows(movieId, params = {}) {
  const response = await httpClient.get(`/movies/${movieId}/shows`, { params });
  return response.data;
}

export async function fetchTheatreShows(theatreId, params = {}) {
  const response = await httpClient.get(`/theatres/${theatreId}/shows`, { params });
  return response.data;
}

export async function fetchShowById(showId) {
  const response = await httpClient.get(`/shows/${showId}`);
  return response.data;
}

export async function createShow(theatreId, payload) {
  const response = await httpClient.post(`/theatres/${theatreId}/shows`, payload);
  return response.data;
}

export async function updateShow(showId, payload) {
  const response = await httpClient.put(`/shows/${showId}`, payload);
  return response.data;
}

export async function updateShowStatus(showId, status) {
  const response = await httpClient.patch(`/shows/${showId}/status`, { status });
  return response.data;
}

export async function fetchShowSeatMap(showId) {
  const response = await httpClient.get(`/shows/${showId}/seats`);
  return response.data;
}

export async function fetchShowSeatSummary(showId) {
  const response = await httpClient.get(`/shows/${showId}/seat-summary`);
  return response.data;
}

export async function updateShowPricing(showId, categoryPrices) {
  const response = await httpClient.patch(`/shows/${showId}/pricing`, { categoryPrices });
  return response.data;
}
