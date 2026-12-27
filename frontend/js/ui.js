export function escapeHtml(value) {
  if (value === null || value === undefined) return '';
  return String(value)
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;')
    .replaceAll("'", '&#39;');
}

export function formatDateTime(isoString) {
  if (!isoString) return '—';
  const date = new Date(isoString);
  if (Number.isNaN(date.getTime())) return String(isoString);
  return new Intl.DateTimeFormat(undefined, {
    year: 'numeric',
    month: 'short',
    day: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  }).format(date);
}

export function formatShortDate(isoString) {
  if (!isoString) return '—';
  const date = new Date(isoString);
  if (Number.isNaN(date.getTime())) return String(isoString);
  return new Intl.DateTimeFormat(undefined, {
    year: 'numeric',
    month: 'short',
    day: 'numeric',
  }).format(date);
}

export function todayIsoDate() {
  return new Date().toISOString().slice(0, 10);
}

export function daysAgoIsoDate(days) {
  const d = new Date();
  d.setUTCDate(d.getUTCDate() - days);
  return d.toISOString().slice(0, 10);
}

export function scoreBadgeClass(score) {
  const num = Number(score);
  if (num >= 98) return 'badge-score-high';
  if (num >= 90) return 'badge-score-mid';
  return 'badge-score-low';
}

export function statusBadgeClass(status) {
  return `badge-status-${String(status || '').toLowerCase()}`;
}

export function formatStatusLabel(status) {
  return String(status || '').replaceAll('_', ' ');
}

export function showToast(message, type = 'info', fieldErrors = null) {
  const region = document.getElementById('toast-region');
  if (!region) return;

  const toast = document.createElement('div');
  toast.className = `toast toast-${type}`;

  const msgEl = document.createElement('div');
  msgEl.textContent = message;
  toast.append(msgEl);

  if (fieldErrors && Object.keys(fieldErrors).length > 0) {
    const list = document.createElement('ul');
    list.className = 'toast-fields';
    for (const [field, err] of Object.entries(fieldErrors)) {
      const li = document.createElement('li');
      li.textContent = `${field}: ${err}`;
      list.append(li);
    }
    toast.append(list);
  }

  region.append(toast);
  setTimeout(() => {
    toast.remove();
  }, type === 'error' ? 5500 : 3500);
}

export function showApiError(error, formEl = null) {
  const message = error?.message || 'Something went wrong';
  const fieldErrors = error?.fieldErrors || {};

  if (formEl) {
    clearFormErrors(formEl);
    const alertBox = formEl.querySelector('[data-form-alert]');
    if (alertBox) {
      alertBox.textContent = message;
      alertBox.hidden = false;
    }

    for (const [field, errText] of Object.entries(fieldErrors)) {
      const errorEl = formEl.querySelector(`[data-field-error="${CSS.escape(field)}"]`);
      const inputEl = formEl.querySelector(`[name="${CSS.escape(field)}"]`);
      if (errorEl) errorEl.textContent = errText;
      if (inputEl) inputEl.setAttribute('aria-invalid', 'true');
    }
  }

  showToast(message, 'error', fieldErrors);
}

export function clearFormErrors(formEl) {
  if (!formEl) return;
  const alertBox = formEl.querySelector('[data-form-alert]');
  if (alertBox) {
    alertBox.textContent = '';
    alertBox.hidden = true;
  }
  formEl.querySelectorAll('[data-field-error]').forEach((el) => {
    el.textContent = '';
  });
  formEl.querySelectorAll('[aria-invalid="true"]').forEach((el) => {
    el.removeAttribute('aria-invalid');
  });
}

/**
 * Progressive-enhancement light-dismiss fallback for browsers without native <dialog closedby="any">.
 */
export function enableDialogLightDismiss(dialog) {
  if (!dialog || 'closedBy' in HTMLDialogElement.prototype) return;

  const isOutside = (event) => {
    const rect = dialog.getBoundingClientRect();
    return (
      event.clientX < rect.left ||
      event.clientX > rect.right ||
      event.clientY < rect.top ||
      event.clientY > rect.bottom
    );
  };

  let pressedOutside = false;
  dialog.addEventListener('pointerdown', (event) => {
    pressedOutside = isOutside(event);
  });
  dialog.addEventListener('pointerup', (event) => {
    if (pressedOutside && isOutside(event)) {
      dialog.close();
    }
  });
}

export function syncRangeSliderCss(slider) {
  if (!slider) return;
  const sync = () => {
    slider.style.setProperty('--attr-min', slider.min || '0');
    slider.style.setProperty('--attr-max', slider.max || '100');
    slider.style.setProperty('--control-value', slider.value);
  };
  sync();
  slider.addEventListener('input', sync);
}
