import { httpClient } from './httpClient';

export async function fetchSystemStatus() {
  const response = await httpClient.get('/system/status');
  return response.data;
}
