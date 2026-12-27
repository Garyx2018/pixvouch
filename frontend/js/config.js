const STORAGE_KEY_API = 'pixvouch.apiBaseUrl';
const LOCAL_DEV_PORTS = new Set(['5500', '3000']);
const LOCAL_DEV_API_URL = 'http://localhost:8080';

/**
 * Automatically points to http://localhost:8080 when served from local dev ports
 * (5500 or 3000) and uses same-origin relative paths ("") behind Nginx (port 80/443
 * or any production/custom host).
 */
export function getDefaultApiBaseUrl() {
  if (typeof window !== 'undefined' && window.location) {
    const { port, protocol } = window.location;
    if (LOCAL_DEV_PORTS.has(port) || protocol === 'file:') {
      return LOCAL_DEV_API_URL;
    }
    return '';
  }
  return LOCAL_DEV_API_URL;
}

export function getApiBaseUrl() {
  const saved = localStorage.getItem(STORAGE_KEY_API);
  if (saved !== null) {
    return saved.trim().replace(/\/+$/, '');
  }
  return getDefaultApiBaseUrl();
}

export function setApiBaseUrl(url) {
  const cleaned = (url ?? '').trim().replace(/\/+$/, '');
  localStorage.setItem(STORAGE_KEY_API, cleaned);
  return cleaned;
}

export function resetApiBaseUrl() {
  localStorage.removeItem(STORAGE_KEY_API);
  return getDefaultApiBaseUrl();
}
