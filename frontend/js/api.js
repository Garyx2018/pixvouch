import { getApiBaseUrl } from './config.js';
import { clearSession, getToken, trackObjectUrl } from './state.js';

export class ApiError extends Error {
  constructor(status, message, fieldErrors = {}, errorTitle = 'Error') {
    super(message || 'Request failed');
    this.name = 'ApiError';
    this.status = status;
    this.errorTitle = errorTitle;
    this.fieldErrors = fieldErrors || {};
  }
}

async function parseErrorResponse(response) {
  let payload = null;
  try {
    payload = await response.json();
  } catch {
    payload = null;
  }

  const message = payload?.message || `Request failed with status ${response.status}`;
  const fieldErrors = payload?.fieldErrors && typeof payload.fieldErrors === 'object' ? payload.fieldErrors : {};
  const errorTitle = payload?.error || response.statusText || 'Error';
  return new ApiError(response.status, message, fieldErrors, errorTitle);
}

async function request(path, options = {}) {
  const { auth = true, headers = {}, body, method = 'GET' } = options;
  const url = path.startsWith('http') ? path : `${getApiBaseUrl()}${path}`;
  const finalHeaders = new Headers(headers);

  if (auth) {
    const token = getToken();
    if (token) {
      finalHeaders.set('Authorization', `Bearer ${token}`);
    }
  }

  let finalBody = body;
  if (body !== undefined && body !== null && !(body instanceof FormData)) {
    finalHeaders.set('Content-Type', 'application/json');
    finalBody = JSON.stringify(body);
  }

  let response;
  try {
    response = await fetch(url, { method, headers: finalHeaders, body: finalBody });
  } catch {
    const target = getApiBaseUrl() || (typeof window !== 'undefined' ? window.location.origin : 'API server');
    throw new ApiError(
      0,
      `Cannot reach PixVouch API at ${target}. Make sure the Spring Boot backend is running.`,
      {},
      'Network Error'
    );
  }

  if (response.status === 401 && auth) {
    clearSession();
    window.location.hash = '#/login';
    throw await parseErrorResponse(response);
  }

  if (!response.ok) {
    throw await parseErrorResponse(response);
  }

  if (response.status === 204) {
    return null;
  }

  const contentType = response.headers.get('Content-Type') || '';
  if (contentType.includes('application/json')) {
    return response.json();
  }
  return response;
}

export async function fetchAuthenticatedBlobUrl(path) {
  const response = await request(path, { method: 'GET', auth: true });
  const blob = await response.blob();
  const objectUrl = URL.createObjectURL(blob);
  return trackObjectUrl(objectUrl);
}

export async function downloadAuthenticatedPdf(path, fallbackFilename = 'weekly-report.pdf') {
  const response = await request(path, { method: 'GET', auth: true });
  const blob = await response.blob();
  const disposition = response.headers.get('Content-Disposition') || '';
  const match = /filename\*?=(?:UTF-8'')?"?([^";\n]+)"?/i.exec(disposition);
  const filename = match ? decodeURIComponent(match[1]) : fallbackFilename;

  const objectUrl = URL.createObjectURL(blob);
  try {
    const anchor = document.createElement('a');
    anchor.href = objectUrl;
    anchor.download = filename;
    document.body.append(anchor);
    anchor.click();
    anchor.remove();
  } finally {
    setTimeout(() => URL.revokeObjectURL(objectUrl), 1000);
  }
}

export const api = {
  // Auth
  register: (payload) => request('/api/v1/auth/register', { method: 'POST', body: payload, auth: false }),
  login: (payload) => request('/api/v1/auth/login', { method: 'POST', body: payload, auth: false }),

  // Users
  listClients: () => request('/api/v1/users/clients'),

  // Projects
  listProjects: () => request('/api/v1/projects'),
  getProject: (projectId) => request(`/api/v1/projects/${projectId}`),
  createProject: (payload) => request('/api/v1/projects', { method: 'POST', body: payload }),
  updateProject: (projectId, payload) => request(`/api/v1/projects/${projectId}`, { method: 'PATCH', body: payload }),

  // Design Reviews
  listProjectReviews: (projectId) => request(`/api/v1/projects/${projectId}/reviews`),
  getReviewDetail: (reviewId) => request(`/api/v1/reviews/${reviewId}`),
  createReview: (projectId, formData) =>
    request(`/api/v1/projects/${projectId}/reviews`, { method: 'POST', body: formData }),
  createReviewFromUrl: (projectId, formData) =>
    request(`/api/v1/projects/${projectId}/reviews/from-url`, { method: 'POST', body: formData }),

  // Feedback Pins & Approvals
  createPin: (reviewId, payload) => request(`/api/v1/reviews/${reviewId}/pins`, { method: 'POST', body: payload }),
  resolvePin: (pinId) => request(`/api/v1/pins/${pinId}/resolve`, { method: 'PATCH' }),
  approveReview: (reviewId, payload) =>
    request(`/api/v1/reviews/${reviewId}/approve`, { method: 'POST', body: payload }),

  // Weekly Reports
  listWeeklyReports: (projectId) => request(`/api/v1/projects/${projectId}/reports/weekly`),
  generateWeeklyReport: (projectId, payload) =>
    request(`/api/v1/projects/${projectId}/reports/weekly`, { method: 'POST', body: payload }),

  // Authenticated Binary Media
  fetchImageBlobUrl: fetchAuthenticatedBlobUrl,
  downloadPdf: downloadAuthenticatedPdf,
};
