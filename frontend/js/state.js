const AUTH_STORAGE_KEY = 'pixvouch.auth';

const activeObjectUrls = new Set();
const authListeners = new Set();

function readStoredAuth() {
  try {
    const raw = localStorage.getItem(AUTH_STORAGE_KEY);
    if (!raw) return null;
    const parsed = JSON.parse(raw);
    if (!parsed?.token || !parsed?.user?.role) return null;
    return parsed;
  } catch {
    return null;
  }
}

let session = readStoredAuth();

export function getSession() {
  return session;
}

export function getToken() {
  return session?.token || null;
}

export function getCurrentUser() {
  return session?.user || null;
}

export function isAuthenticated() {
  return Boolean(session?.token);
}

export function setSession(authResponse) {
  session = {
    token: authResponse.token,
    tokenType: authResponse.tokenType || 'Bearer',
    expiresInMs: authResponse.expiresInMs,
    user: {
      id: authResponse.userId,
      fullName: authResponse.fullName,
      email: authResponse.email,
      role: authResponse.role,
    },
  };
  localStorage.setItem(AUTH_STORAGE_KEY, JSON.stringify(session));
  notifyAuthChange();
}

export function clearSession() {
  session = null;
  localStorage.removeItem(AUTH_STORAGE_KEY);
  revokeAllObjectUrls();
  notifyAuthChange();
}

export function onAuthChange(listener) {
  authListeners.add(listener);
  return () => authListeners.delete(listener);
}

function notifyAuthChange() {
  for (const listener of authListeners) {
    listener(session);
  }
}

export function trackObjectUrl(url) {
  if (url) activeObjectUrls.add(url);
  return url;
}

export function revokeAllObjectUrls() {
  for (const url of activeObjectUrls) {
    URL.revokeObjectURL(url);
  }
  activeObjectUrls.clear();
}
