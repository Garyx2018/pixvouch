const STORAGE_KEY_API = 'pixvouch.apiBaseUrl';
const DEFAULT_API_BASE_URL = 'http://localhost:8080';

export function getApiBaseUrl() {
  const saved = localStorage.getItem(STORAGE_KEY_API);
  return (saved || DEFAULT_API_BASE_URL).replace(/\/+$/, '');
}

export function setApiBaseUrl(url) {
  const cleaned = (url || DEFAULT_API_BASE_URL).trim().replace(/\/+$/, '');
  localStorage.setItem(STORAGE_KEY_API, cleaned);
  return cleaned;
}
