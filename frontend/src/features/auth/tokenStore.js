/**
 * Holds the short-lived JWT access token strictly in JS memory.
 * Refresh tokens are never accessible to JavaScript (HttpOnly, SameSite=Strict cookie).
 */
let accessToken = null;

export function getAccessToken() {
  return accessToken;
}

export function setAccessToken(token) {
  accessToken = token || null;
}

export function clearAccessToken() {
  accessToken = null;
}
