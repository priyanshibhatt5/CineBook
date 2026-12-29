import { httpClient } from '../../api/httpClient';

export async function fetchTheatres(params = {}) {
  const response = await httpClient.get('/theatres', { params });
  return response.data;
}

export async function fetchTheatreById(id) {
  const response = await httpClient.get(`/theatres/${id}`);
  return response.data;
}

export async function createTheatre(payload) {
  const response = await httpClient.post('/theatres', payload);
  return response.data;
}

export async function updateTheatre(id, payload) {
  const response = await httpClient.put(`/theatres/${id}`, payload);
  return response.data;
}

export async function updateTheatreStatus(id, status) {
  const response = await httpClient.patch(`/theatres/${id}/status`, { status });
  return response.data;
}

export async function fetchScreens(theatreId) {
  const response = await httpClient.get(`/theatres/${theatreId}/screens`);
  return response.data;
}

export async function createScreen(theatreId, payload) {
  const response = await httpClient.post(`/theatres/${theatreId}/screens`, payload);
  return response.data;
}

export async function updateScreen(screenId, payload) {
  const response = await httpClient.put(`/screens/${screenId}`, payload);
  return response.data;
}

export async function updateScreenStatus(screenId, status) {
  const response = await httpClient.patch(`/screens/${screenId}/status`, { status });
  return response.data;
}

export async function fetchScreenSeatLayout(screenId) {
  const response = await httpClient.get(`/screens/${screenId}/seats`);
  return response.data;
}

export async function createScreenSeats(screenId, seats) {
  const response = await httpClient.post(`/screens/${screenId}/seats`, { seats });
  return response.data;
}

export async function updateScreenSeatLayout(screenId, seats) {
  const response = await httpClient.put(`/screens/${screenId}/seats`, { seats });
  return response.data;
}

export async function updatePhysicalSeatStatus(seatId, status) {
  const response = await httpClient.patch(`/seats/${seatId}/status`, { status });
  return response.data;
}
