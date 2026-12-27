import { api } from '../api.js';
import { getApiBaseUrl, resetApiBaseUrl, setApiBaseUrl } from '../config.js';
import { setSession } from '../state.js';
import { clearFormErrors, escapeHtml, showApiError, showToast } from '../ui.js';

export function renderLoginView(container, _params, { navigate }) {
  let activeTab = 'login';

  function render() {
    container.innerHTML = `
      <section class="auth-layout">
        <div class="auth-card">
          <div class="auth-brand">
            <span class="brand-mark" aria-hidden="true">PV</span>
            <div>
              <h1>PixVouch</h1>
              <p>Design-to-build visual QA &amp; client sign-off</p>
            </div>
          </div>

          <div class="tab-bar" role="tablist" aria-label="Authentication mode">
            <button type="button" class="tab-btn" role="tab" data-auth-tab="login" aria-selected="${activeTab === 'login'}">
              Sign In
            </button>
            <button type="button" class="tab-btn" role="tab" data-auth-tab="register" aria-selected="${activeTab === 'register'}">
              Create Account
            </button>
          </div>

          ${activeTab === 'login' ? renderLoginForm() : renderRegisterForm()}

          <details style="margin-top: 1.25rem; font-size: 0.82rem; color: var(--text-muted);">
            <summary style="cursor: pointer; font-weight: 600;">Backend API settings</summary>
            <form id="api-url-form" class="form-stack" style="margin-top: 0.65rem;">
              <div class="field">
                <label for="api-base-url">API Base URL</label>
                <span class="field-hint">Leave blank for same-origin mode behind Nginx (auto-detected on port 80/443).</span>
                <input id="api-base-url" name="apiBaseUrl" type="text" class="input" value="${escapeHtml(getApiBaseUrl())}" placeholder="Same-origin (/api/v1/...)">
              </div>
              <div class="form-actions">
                <button type="button" id="reset-api-url-btn" class="btn btn-secondary btn-sm">Auto-Detect</button>
                <button type="submit" class="btn btn-secondary btn-sm">Save API URL</button>
              </div>
            </form>
          </details>
        </div>
      </section>
    `;

    container.querySelectorAll('[data-auth-tab]').forEach((btn) => {
      btn.addEventListener('click', () => {
        activeTab = btn.dataset.authTab;
        render();
      });
    });

    const apiForm = container.querySelector('#api-url-form');
    apiForm?.addEventListener('submit', (e) => {
      e.preventDefault();
      const input = apiForm.querySelector('#api-base-url');
      const saved = setApiBaseUrl(input.value);
      showToast(saved ? `API base URL set to ${saved}` : 'API set to same-origin (/api/v1/...)', 'success');
    });

    const resetBtn = container.querySelector('#reset-api-url-btn');
    resetBtn?.addEventListener('click', () => {
      const detected = resetApiBaseUrl();
      const input = apiForm?.querySelector('#api-base-url');
      if (input) input.value = detected;
      showToast(detected ? `Auto-detected API: ${detected}` : 'Auto-detected same-origin mode (/api/v1/...)', 'info');
    });

    if (activeTab === 'login') {
      bindLoginForm(container, navigate);
    } else {
      bindRegisterForm(container, navigate);
    }
  }

  render();
}

function renderLoginForm() {
  return `
    <form id="login-form" class="form-stack" novalidate>
      <div class="form-alert form-alert-error" data-form-alert hidden></div>

      <div class="field">
        <label for="login-email">Email address</label>
        <input id="login-email" name="email" type="email" class="input" autocomplete="email" placeholder="you@company.com" required>
        <span class="field-error" data-field-error="email"></span>
      </div>

      <div class="field">
        <label for="login-password">Password</label>
        <input id="login-password" name="password" type="password" class="input" autocomplete="current-password" placeholder="••••••••" required>
        <span class="field-error" data-field-error="password"></span>
      </div>

      <button type="submit" class="btn btn-primary" data-submit-btn>Sign In</button>
    </form>
  `;
}

function renderRegisterForm() {
  return `
    <form id="register-form" class="form-stack" novalidate>
      <div class="form-alert form-alert-error" data-form-alert hidden></div>

      <div class="field">
        <label for="reg-name">Full name</label>
        <input id="reg-name" name="fullName" type="text" class="input" autocomplete="name" maxlength="120" placeholder="Aarav Mehta" required>
        <span class="field-error" data-field-error="fullName"></span>
      </div>

      <div class="field">
        <label for="reg-email">Work email</label>
        <input id="reg-email" name="email" type="email" class="input" autocomplete="email" maxlength="190" placeholder="aarav@company.com" required>
        <span class="field-error" data-field-error="email"></span>
      </div>

      <div class="field">
        <label for="reg-password">Password</label>
        <span class="field-hint">At least 8 characters (max 72).</span>
        <input id="reg-password" name="password" type="password" class="input" autocomplete="new-password" minlength="8" maxlength="72" required>
        <span class="field-error" data-field-error="password"></span>
      </div>

      <div class="field">
        <label for="reg-role">Role</label>
        <select id="reg-role" name="role" class="select" required>
          <option value="DEVELOPER">DEVELOPER — Create projects, upload builds &amp; resolve pins</option>
          <option value="MANAGER">MANAGER — Full visibility, QA review &amp; final approvals</option>
          <option value="CLIENT">CLIENT — Review assigned projects, pin feedback &amp; approve screens</option>
        </select>
        <span class="field-error" data-field-error="role"></span>
      </div>

      <button type="submit" class="btn btn-primary" data-submit-btn>Create Account</button>
    </form>
  `;
}

function bindLoginForm(container, navigate) {
  const form = container.querySelector('#login-form');
  form.addEventListener('submit', async (e) => {
    e.preventDefault();
    clearFormErrors(form);
    if (!form.reportValidity()) return;

    const btn = form.querySelector('[data-submit-btn]');
    btn.disabled = true;
    btn.textContent = 'Signing in…';

    try {
      const fd = new FormData(form);
      const auth = await api.login({
        email: String(fd.get('email') || '').trim(),
        password: String(fd.get('password') || ''),
      });
      setSession(auth);
      showToast(`Welcome back, ${auth.fullName}!`, 'success');
      navigate('#/projects');
    } catch (err) {
      showApiError(err, form);
    } finally {
      btn.disabled = false;
      btn.textContent = 'Sign In';
    }
  });
}

function bindRegisterForm(container, navigate) {
  const form = container.querySelector('#register-form');
  form.addEventListener('submit', async (e) => {
    e.preventDefault();
    clearFormErrors(form);
    if (!form.reportValidity()) return;

    const btn = form.querySelector('[data-submit-btn]');
    btn.disabled = true;
    btn.textContent = 'Creating account…';

    try {
      const fd = new FormData(form);
      const auth = await api.register({
        fullName: String(fd.get('fullName') || '').trim(),
        email: String(fd.get('email') || '').trim(),
        password: String(fd.get('password') || ''),
        role: String(fd.get('role') || 'DEVELOPER'),
      });
      setSession(auth);
      showToast(`Account created for ${auth.fullName} (${auth.role})`, 'success');
      navigate('#/projects');
    } catch (err) {
      showApiError(err, form);
    } finally {
      btn.disabled = false;
      btn.textContent = 'Create Account';
    }
  });
}
