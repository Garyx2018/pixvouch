import { api } from '../api.js';
import { getCurrentUser } from '../state.js';
import {
  clearFormErrors,
  enableDialogLightDismiss,
  escapeHtml,
  formatShortDate,
  formatStatusLabel,
  showApiError,
  showToast,
  statusBadgeClass,
} from '../ui.js';

export async function renderProjectsView(container, _params, { isStale }) {
  const user = getCurrentUser();
  const canCreate = user?.role === 'DEVELOPER' || user?.role === 'MANAGER';

  container.innerHTML = `<div class="loading-state">Loading your projects…</div>`;

  let projects = [];
  let clients = [];

  try {
    const [projectList, clientList] = await Promise.all([
      api.listProjects(),
      canCreate ? api.listClients().catch(() => []) : Promise.resolve([]),
    ]);
    if (isStale()) return;
    projects = projectList || [];
    clients = clientList || [];
  } catch (err) {
    if (isStale()) return;
    container.innerHTML = `<div class="card"><div class="form-alert form-alert-error">${escapeHtml(err.message)}</div></div>`;
    showToast(err.message, 'error');
    return;
  }

  function renderDashboard() {
    const total = projects.length;
    const active = projects.filter((p) => p.status === 'ACTIVE').length;
    const completed = projects.filter((p) => p.status === 'COMPLETED').length;
    const archived = projects.filter((p) => p.status === 'ARCHIVED').length;

    const scopeSubtitle = {
      MANAGER: 'Showing all workspace projects across the organization.',
      DEVELOPER: 'Showing projects you own. Upload design/build pairs and track QA sign-offs.',
      CLIENT: 'Showing projects assigned to your client account for visual review and sign-off.',
    }[user.role] || '';

    container.innerHTML = `
      <div class="page-header">
        <div>
          <h1 class="page-title">Projects</h1>
          <p class="page-subtitle">${escapeHtml(scopeSubtitle)}</p>
        </div>
        ${canCreate ? `<button type="button" id="open-create-project-btn" class="btn btn-primary">+ New Project</button>` : ''}
      </div>

      <section class="stats-grid" aria-label="Project statistics">
        <div class="stat-card">
          <div class="stat-label">Total Projects</div>
          <div class="stat-value">${total}</div>
        </div>
        <div class="stat-card">
          <div class="stat-label">Active</div>
          <div class="stat-value" style="color: var(--success);">${active}</div>
        </div>
        <div class="stat-card">
          <div class="stat-label">Completed</div>
          <div class="stat-value" style="color: var(--brand);">${completed}</div>
        </div>
        <div class="stat-card">
          <div class="stat-label">Archived</div>
          <div class="stat-value" style="color: var(--text-muted);">${archived}</div>
        </div>
      </section>

      ${projects.length === 0 ? renderEmptyProjects(canCreate) : renderProjectGrid(projects)}

      ${canCreate ? renderCreateProjectDialog(clients) : ''}
    `;

    if (canCreate) {
      const dialog = container.querySelector('#create-project-dialog');
      enableDialogLightDismiss(dialog);

      container.querySelectorAll('#open-create-project-btn, #empty-create-project-btn').forEach((btn) => {
        btn.addEventListener('click', () => {
          const form = dialog.querySelector('#create-project-form');
          form.reset();
          clearFormErrors(form);
          dialog.showModal();
        });
      });

      dialog.querySelector('#close-create-project-btn')?.addEventListener('click', () => dialog.close());
      dialog.querySelector('#cancel-create-project-btn')?.addEventListener('click', () => dialog.close());

      const form = dialog.querySelector('#create-project-form');
      form.addEventListener('submit', async (e) => {
        e.preventDefault();
        clearFormErrors(form);
        if (!form.reportValidity()) return;

        const submitBtn = form.querySelector('[data-submit-btn]');
        submitBtn.disabled = true;
        submitBtn.textContent = 'Creating…';

        try {
          const fd = new FormData(form);
          const rawClientId = String(fd.get('clientId') || '').trim();
          const payload = {
            name: String(fd.get('name') || '').trim(),
            clientName: String(fd.get('clientName') || '').trim(),
            clientId: rawClientId ? Number(rawClientId) : null,
          };
          const created = await api.createProject(payload);
          projects = [created, ...projects];
          dialog.close();
          showToast(`Project "${created.name}" created`, 'success');
          renderDashboard();
        } catch (err) {
          showApiError(err, form);
        } finally {
          submitBtn.disabled = false;
          submitBtn.textContent = 'Create Project';
        }
      });
    }
  }

  renderDashboard();
}

function renderEmptyProjects(canCreate) {
  return `
    <div class="card empty-state">
      <h3>No projects yet</h3>
      <p style="margin-bottom: 1rem;">
        ${canCreate
          ? 'Create your first project to start uploading design vs. build comparisons.'
          : 'No projects have been assigned to your client account yet.'}
      </p>
      ${canCreate ? `<button type="button" id="empty-create-project-btn" class="btn btn-primary">+ Create First Project</button>` : ''}
    </div>
  `;
}

function renderProjectGrid(projects) {
  return `
    <section class="projects-grid" aria-label="Projects list">
      ${projects.map((p) => `
        <article class="project-card">
          <div class="project-card-top">
            <h3><a href="#/projects/${p.id}">${escapeHtml(p.name)}</a></h3>
            <span class="badge ${statusBadgeClass(p.status)}">${escapeHtml(formatStatusLabel(p.status))}</span>
          </div>
          <div class="project-meta">
            <div><strong>Client Org:</strong> ${escapeHtml(p.clientName)}</div>
            <div><strong>Owner:</strong> ${escapeHtml(p.ownerName)}</div>
            <div><strong>Assigned Client:</strong> ${p.clientUserName ? escapeHtml(p.clientUserName) : '<span style="color: var(--text-muted);">Unassigned</span>'}</div>
          </div>
          <div class="project-card-footer">
            <span>Created ${escapeHtml(formatShortDate(p.createdAt))}</span>
            <a href="#/projects/${p.id}" class="btn btn-secondary btn-sm">Open Workspace →</a>
          </div>
        </article>
      `).join('')}
    </section>
  `;
}

function renderCreateProjectDialog(clients) {
  const clientOptions = clients.length
    ? clients.map((c) => `<option value="${c.id}">${escapeHtml(c.fullName)} (${escapeHtml(c.email)})</option>`).join('')
    : '';

  return `
    <dialog id="create-project-dialog" class="modal" closedby="any" aria-labelledby="create-project-title">
      <div class="modal-header">
        <h1 id="create-project-title">Create New Project</h1>
        <button type="button" id="close-create-project-btn" class="modal-close" aria-label="Close modal">×</button>
      </div>
      <div class="modal-body">
        <form id="create-project-form" class="form-stack" novalidate>
          <div class="form-alert form-alert-error" data-form-alert hidden></div>

          <div class="field">
            <label for="proj-name">Project name</label>
            <input id="proj-name" name="name" type="text" class="input" maxlength="150" placeholder="Landing Page Redesign" autofocus required>
            <span class="field-error" data-field-error="name"></span>
          </div>

          <div class="field">
            <label for="proj-client-name">Client organization name</label>
            <input id="proj-client-name" name="clientName" type="text" class="input" maxlength="150" placeholder="Acme Corp" required>
            <span class="field-error" data-field-error="clientName"></span>
          </div>

          <div class="field">
            <label for="proj-client-id">Assign client reviewer (optional)</label>
            <span class="field-hint">${clients.length ? 'Assigned CLIENT users can view reviews, pin comments, and formally approve screens.' : 'No CLIENT accounts registered yet. You can assign one later.'}</span>
            <select id="proj-client-id" name="clientId" class="select">
              <option value="">— Unassigned —</option>
              ${clientOptions}
            </select>
            <span class="field-error" data-field-error="clientId"></span>
          </div>

          <div class="form-actions">
            <button type="button" id="cancel-create-project-btn" class="btn btn-secondary">Cancel</button>
            <button type="submit" class="btn btn-primary" data-submit-btn>Create Project</button>
          </div>
        </form>
      </div>
    </dialog>
  `;
}
