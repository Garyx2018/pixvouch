import { api } from '../api.js';
import { getCurrentUser } from '../state.js';
import {
  clearFormErrors,
  daysAgoIsoDate,
  enableDialogLightDismiss,
  escapeHtml,
  formatDateTime,
  formatStatusLabel,
  scoreBadgeClass,
  showApiError,
  showToast,
  statusBadgeClass,
  todayIsoDate,
} from '../ui.js';

export async function renderProjectDetailView(container, { projectId }, { isStale }) {
  const user = getCurrentUser();
  container.innerHTML = `<div class="loading-state">Loading project workspace…</div>`;

  let project = null;
  let reviews = [];
  let reports = [];
  let activeTab = 'reviews';
  let selectedReport = null;

  try {
    const [proj, revList, repList] = await Promise.all([
      api.getProject(projectId),
      api.listProjectReviews(projectId),
      api.listWeeklyReports(projectId),
    ]);
    if (isStale()) return;
    project = proj;
    reviews = revList || [];
    reports = repList || [];
    selectedReport = reports[0] || null;
  } catch (err) {
    if (isStale()) return;
    container.innerHTML = `
      <div class="breadcrumb"><a href="#/projects">← Back to Projects</a></div>
      <div class="card"><div class="form-alert form-alert-error">${escapeHtml(err.message)}</div></div>
    `;
    showToast(err.message, 'error');
    return;
  }

  const canManage = user?.role === 'MANAGER' || (user?.role === 'DEVELOPER' && project.ownerId === user.id);

  function render() {
    container.innerHTML = `
      <div class="breadcrumb">
        <a href="#/projects">Projects</a>
        <span aria-hidden="true">/</span>
        <span>${escapeHtml(project.name)}</span>
      </div>

      <div class="page-header">
        <div>
          <div style="display: flex; align-items: center; gap: 0.65rem; flex-wrap: wrap;">
            <h1 class="page-title">${escapeHtml(project.name)}</h1>
            <span class="badge ${statusBadgeClass(project.status)}">${escapeHtml(formatStatusLabel(project.status))}</span>
          </div>
          <p class="page-subtitle">
            Client: <strong>${escapeHtml(project.clientName)}</strong>
            ${project.clientUserName ? ` · Reviewer: <strong>${escapeHtml(project.clientUserName)}</strong>` : ''}
            · Owner: <strong>${escapeHtml(project.ownerName)}</strong>
          </p>
        </div>

        ${canManage ? `
          <div style="display: flex; gap: 0.6rem; flex-wrap: wrap;">
            <button type="button" id="open-upload-review-btn" class="btn btn-primary">+ Upload Review</button>
          </div>
        ` : ''}
      </div>

      <div class="section-tabs" role="tablist" aria-label="Project sections">
        <button type="button" class="section-tab-btn ${activeTab === 'reviews' ? 'active' : ''}" data-section-tab="reviews" role="tab" aria-selected="${activeTab === 'reviews'}">
          Screen Reviews (${reviews.length})
        </button>
        <button type="button" class="section-tab-btn ${activeTab === 'reports' ? 'active' : ''}" data-section-tab="reports" role="tab" aria-selected="${activeTab === 'reports'}">
          Weekly Reports (${reports.length})
        </button>
      </div>

      ${activeTab === 'reviews' ? renderReviewsTab() : renderReportsTab()}

      ${canManage ? renderUploadReviewDialog() : ''}
    `;

    container.querySelectorAll('[data-section-tab]').forEach((btn) => {
      btn.addEventListener('click', () => {
        activeTab = btn.dataset.sectionTab;
        render();
      });
    });

    if (canManage) {
      bindUploadDialog();
    }

    if (activeTab === 'reports') {
      bindReportsTab();
    }
  }

  function renderReviewsTab() {
    if (reviews.length === 0) {
      return `
        <div class="card empty-state">
          <h3>No screen reviews uploaded yet</h3>
          <p style="margin-bottom: 1rem;">
            ${canManage
              ? 'Upload a Figma design screenshot and a live build screenshot of matching dimensions to generate an automatic pixel-diff heatmap.'
              : 'No design reviews have been uploaded for this project yet.'}
          </p>
          ${canManage ? `<button type="button" class="btn btn-primary" data-trigger-upload>+ Upload First Screen Review</button>` : ''}
        </div>
      `;
    }

    return `
      <section class="reviews-list" aria-label="Screen reviews">
        ${reviews.map((r) => `
          <article class="review-row">
            <div class="review-row-main">
              <div class="review-row-title">
                <h3><a href="#/reviews/${r.id}">${escapeHtml(r.screenName)}</a></h3>
                <span class="badge badge-version">v${r.versionNumber}</span>
                <span class="badge ${scoreBadgeClass(r.matchScore)}">${Number(r.matchScore).toFixed(2)}% match</span>
                <span class="badge ${statusBadgeClass(r.status)}">${escapeHtml(formatStatusLabel(r.status))}</span>
              </div>
              <div class="review-row-sub">
                <span>Uploaded ${escapeHtml(formatDateTime(r.createdAt))}</span>
                <span>Open Pins: <strong>${r.openPinCount}</strong></span>
                ${r.approval ? `<span style="color: var(--success); font-weight: 600;">✓ Approved by ${escapeHtml(r.approval.approvedByName)}</span>` : ''}
              </div>
            </div>
            <div class="review-row-actions">
              ${canManage ? `<button type="button" class="btn btn-secondary btn-sm" data-new-version-screen="${escapeHtml(r.screenName)}">+ New Version</button>` : ''}
              <a href="#/reviews/${r.id}" class="btn btn-primary btn-sm">Open Visual QA →</a>
            </div>
          </article>
        `).join('')}
      </section>
    `;
  }

  function renderReportsTab() {
    const defaultStart = daysAgoIsoDate(6);
    const defaultEnd = todayIsoDate();

    return `
      <section class="reports-layout">
        <div style="display: flex; flex-direction: column; gap: 1rem;">
          ${canManage ? `
            <div class="card">
              <h2 style="font-size: 1.08rem; margin-bottom: 0.35rem;">Generate Weekly Work Report</h2>
              <p style="font-size: 0.85rem; color: var(--text-secondary); margin-bottom: 1rem;">
                Aggregates uploaded reviews, version score deltas (v1 → v2), pin resolution progress, and formal approvals into a client-ready PDF.
              </p>
              <form id="generate-report-form" class="form-stack" novalidate>
                <div class="form-alert form-alert-error" data-form-alert hidden></div>
                <div class="form-row">
                  <div class="field">
                    <label for="report-week-start">Week start</label>
                    <input id="report-week-start" name="weekStart" type="date" class="input" value="${defaultStart}" required>
                  </div>
                  <div class="field">
                    <label for="report-week-end">Week end</label>
                    <input id="report-week-end" name="weekEnd" type="date" class="input" value="${defaultEnd}" required>
                  </div>
                </div>
                <div class="form-actions">
                  <button type="submit" class="btn btn-primary" data-submit-btn>Generate Weekly Report</button>
                </div>
              </form>
            </div>
          ` : ''}

          <div class="card">
            <h2 style="font-size: 1.05rem; margin-bottom: 0.75rem;">Archived Reports</h2>
            ${reports.length === 0 ? `
              <div class="empty-state" style="padding: 1.25rem 0.5rem;">
                <p>No weekly reports archived yet.</p>
              </div>
            ` : `
              <div style="display: flex; flex-direction: column; gap: 0.6rem;">
                ${reports.map((rep) => `
                  <div class="report-list-item ${selectedReport?.id === rep.id ? 'active' : ''}" data-select-report="${rep.id}" role="button" tabindex="0">
                    <div>
                      <div style="font-weight: 700; font-size: 0.92rem;">${escapeHtml(rep.weekStart)} → ${escapeHtml(rep.weekEnd)}</div>
                      <div style="font-size: 0.78rem; color: var(--text-muted);">Generated ${escapeHtml(formatDateTime(rep.createdAt))}</div>
                    </div>
                    ${rep.pdfDownloadUrl ? `
                      <button type="button" class="btn btn-secondary btn-sm" data-download-pdf="${escapeHtml(rep.pdfDownloadUrl)}" data-pdf-name="pixvouch-weekly-${rep.weekStart}-to-${rep.weekEnd}.pdf">
                        Download PDF
                      </button>
                    ` : ''}
                  </div>
                `).join('')}
              </div>
            `}
          </div>
        </div>

        <div class="card">
          ${selectedReport ? renderReportPreview(selectedReport) : `
            <div class="empty-state">
              <h3>Report Web Preview</h3>
              <p>Generate a new weekly report or select an archived report on the left to preview its summary and download the PDF.</p>
            </div>
          `}
        </div>
      </section>
    `;
  }

  function renderReportPreview(rep) {
    const metrics = rep.metrics;
    return `
      <div style="display: flex; align-items: flex-start; justify-content: space-between; gap: 1rem; flex-wrap: wrap; margin-bottom: 1rem;">
        <div>
          <h2 style="font-size: 1.15rem;">Weekly Summary: ${escapeHtml(rep.weekStart)} to ${escapeHtml(rep.weekEnd)}</h2>
          <p style="font-size: 0.82rem; color: var(--text-muted);">Report #${rep.id} · Generated ${escapeHtml(formatDateTime(rep.createdAt))}</p>
        </div>
        ${rep.pdfDownloadUrl ? `
          <button type="button" class="btn btn-primary btn-sm" data-download-pdf="${escapeHtml(rep.pdfDownloadUrl)}" data-pdf-name="pixvouch-weekly-${rep.weekStart}-to-${rep.weekEnd}.pdf">
            ↓ Download PDF
          </button>
        ` : ''}
      </div>

      ${metrics ? `
        <div class="stats-grid" style="margin-bottom: 1rem;">
          <div class="stat-card">
            <div class="stat-label">Reviews</div>
            <div class="stat-value" style="font-size: 1.35rem;">${metrics.totalReviews}</div>
          </div>
          <div class="stat-card">
            <div class="stat-label">Avg Match</div>
            <div class="stat-value" style="font-size: 1.35rem; color: var(--brand);">${Number(metrics.averageMatchScore).toFixed(2)}%</div>
          </div>
          <div class="stat-card">
            <div class="stat-label">Pins (Open / Resolved)</div>
            <div class="stat-value" style="font-size: 1.35rem;">${metrics.openPins} / ${metrics.resolvedPins}</div>
          </div>
          <div class="stat-card">
            <div class="stat-label">Approvals</div>
            <div class="stat-value" style="font-size: 1.35rem; color: var(--success);">${metrics.approvalsCount}</div>
          </div>
        </div>
      ` : ''}

      ${metrics?.screenProgress?.length ? `
        <div style="overflow-x: auto; margin-bottom: 1rem;">
          <table class="data-table">
            <thead>
              <tr>
                <th>Screen</th>
                <th>Versions</th>
                <th>Score</th>
                <th>Delta</th>
                <th>Status</th>
              </tr>
            </thead>
            <tbody>
              ${metrics.screenProgress.map((item) => {
                const deltaNum = Number(item.scoreDelta);
                const deltaClass = deltaNum > 0 ? 'delta-positive' : (deltaNum < 0 ? 'delta-negative' : '');
                const deltaStr = deltaNum > 0 ? `+${deltaNum.toFixed(2)}%` : `${deltaNum.toFixed(2)}%`;
                const verLabel = item.earliestVersion === item.latestVersion
                  ? `v${item.latestVersion}`
                  : `v${item.earliestVersion} → v${item.latestVersion}`;
                const scoreLabel = item.earliestVersion === item.latestVersion
                  ? `${Number(item.latestMatchScore).toFixed(2)}%`
                  : `${Number(item.firstMatchScore).toFixed(2)}% → ${Number(item.latestMatchScore).toFixed(2)}%`;
                return `
                  <tr>
                    <td><strong>${escapeHtml(item.screenName)}</strong></td>
                    <td>${verLabel}</td>
                    <td>${scoreLabel}</td>
                    <td class="${deltaClass}">${deltaStr}</td>
                    <td><span class="badge ${statusBadgeClass(item.latestStatus)}">${escapeHtml(formatStatusLabel(item.latestStatus))}</span></td>
                  </tr>
                `;
              }).join('')}
            </tbody>
          </table>
        </div>
      ` : ''}

      <h3 style="font-size: 0.85rem; text-transform: uppercase; letter-spacing: 0.04em; color: var(--text-muted); margin-bottom: 0.45rem;">
        Structured Executive Summary
      </h3>
      <pre class="report-summary-pre">${escapeHtml(rep.summaryText)}</pre>
    `;
  }

  function renderUploadReviewDialog() {
    return `
      <dialog id="upload-review-dialog" class="modal" closedby="any" aria-labelledby="upload-review-title">
        <div class="modal-header">
          <h1 id="upload-review-title">Upload Screen Review</h1>
          <button type="button" id="close-upload-modal-btn" class="modal-close" aria-label="Close modal">×</button>
        </div>
        <div class="modal-body">
          <form id="upload-review-form" class="form-stack" novalidate>
            <div class="form-alert form-alert-error" data-form-alert hidden></div>

            <div class="field">
              <label for="rev-screen-name">Screen name</label>
              <span class="field-hint">Re-using an existing screen name automatically increments the version (v1 → v2).</span>
              <input id="rev-screen-name" name="screenName" type="text" class="input" maxlength="150" placeholder="Landing Hero" autofocus required>
            </div>

            <div class="field">
              <label for="rev-design-img">Design reference image (PNG or JPEG, max 10 MB)</label>
              <input id="rev-design-img" name="designImage" type="file" class="input" accept="image/png,image/jpeg" required>
            </div>

            <div class="field">
              <label id="build-source-label">Build source</label>
              <div class="tab-bar" role="tablist" aria-labelledby="build-source-label" style="margin-bottom: 0.25rem;">
                <button type="button" class="tab-btn" role="tab" data-build-source="upload" aria-selected="true">
                  Upload Image
                </button>
                <button type="button" class="tab-btn" role="tab" data-build-source="url" aria-selected="false">
                  Capture Live URL
                </button>
              </div>
            </div>

            <div id="build-source-upload-panel" class="field">
              <label for="rev-build-img">Implemented build screenshot (same dimensions)</label>
              <input id="rev-build-img" name="buildImage" type="file" class="input" accept="image/png,image/jpeg" required>
            </div>

            <div id="build-source-url-panel" class="form-stack" hidden>
              <div class="field">
                <label for="rev-target-url">Target Website URL</label>
                <span class="field-hint">Public http/https URL. Viewport automatically matches your uploaded Design PNG dimensions for 1:1 pixel diffing.</span>
                <input
                  id="rev-target-url"
                  name="targetUrl"
                  type="url"
                  class="input"
                  placeholder="https://staging.example.com/landing"
                  disabled
                >
              </div>

              <div class="field">
                <label for="rev-viewport-preset">Viewport size preset (optional)</label>
                <select id="rev-viewport-preset" name="viewportPreset" class="select" disabled>
                  <option value="">Auto-match Design Size (Recommended)</option>
                  <option value="1280x720">1280×720 (Desktop HD)</option>
                  <option value="1440x900">1440×900 (Laptop)</option>
                  <option value="390x844">390×844 (Mobile)</option>
                </select>
              </div>
            </div>

            <div class="field">
              <label for="rev-threshold">RGB color delta threshold (0–255)</label>
              <span class="field-hint">Default is 10 per RGB channel to ignore sub-pixel anti-aliasing.</span>
              <input id="rev-threshold" name="colorThreshold" type="number" class="input" min="0" max="255" value="10">
            </div>

            <div id="capture-loading-banner" class="capture-status-banner" role="status" hidden>
              <span class="spinner" aria-hidden="true"></span>
              <span>Capturing live website &amp; computing pixel diff…</span>
            </div>

            <div class="form-actions">
              <button type="button" id="cancel-upload-modal-btn" class="btn btn-secondary">Cancel</button>
              <button type="submit" class="btn btn-primary" data-submit-btn>Run Pixel-Diff &amp; Upload</button>
            </div>
          </form>
        </div>
      </dialog>
    `;
  }

  function bindUploadDialog() {
    const dialog = container.querySelector('#upload-review-dialog');
    if (!dialog) return;
    enableDialogLightDismiss(dialog);

    const form = dialog.querySelector('#upload-review-form');
    const screenInput = form.querySelector('#rev-screen-name');
    const uploadPanel = form.querySelector('#build-source-upload-panel');
    const urlPanel = form.querySelector('#build-source-url-panel');
    const buildFileInput = form.querySelector('#rev-build-img');
    const targetUrlInput = form.querySelector('#rev-target-url');
    const viewportPresetSelect = form.querySelector('#rev-viewport-preset');
    const loadingBanner = form.querySelector('#capture-loading-banner');
    const submitBtn = form.querySelector('[data-submit-btn]');
    const sourceTabs = Array.from(form.querySelectorAll('[data-build-source]'));

    let buildSource = 'upload';

    function setBuildSource(mode) {
      buildSource = mode;
      const isUrl = mode === 'url';

      sourceTabs.forEach((tab) => {
        tab.setAttribute('aria-selected', String(tab.dataset.buildSource === mode));
      });

      uploadPanel.hidden = isUrl;
      buildFileInput.disabled = isUrl;
      buildFileInput.required = !isUrl;

      urlPanel.hidden = !isUrl;
      targetUrlInput.disabled = !isUrl;
      targetUrlInput.required = isUrl;
      viewportPresetSelect.disabled = !isUrl;

      submitBtn.textContent = isUrl ? 'Capture URL & Run Pixel-Diff' : 'Run Pixel-Diff & Upload';
      clearFormErrors(form);
    }

    sourceTabs.forEach((tab) => {
      tab.addEventListener('click', () => {
        if (!submitBtn.disabled) {
          setBuildSource(tab.dataset.buildSource);
        }
      });
    });

    function openModal(prefillScreen = '') {
      form.reset();
      setBuildSource('upload');
      loadingBanner.hidden = true;
      clearFormErrors(form);
      if (prefillScreen) {
        screenInput.value = prefillScreen;
      }
      dialog.showModal();
    }

    container.querySelector('#open-upload-review-btn')?.addEventListener('click', () => openModal());
    container.querySelectorAll('[data-trigger-upload]').forEach((btn) => {
      btn.addEventListener('click', () => openModal());
    });
    container.querySelectorAll('[data-new-version-screen]').forEach((btn) => {
      btn.addEventListener('click', () => openModal(btn.dataset.newVersionScreen));
    });

    dialog.querySelector('#close-upload-modal-btn')?.addEventListener('click', () => dialog.close());
    dialog.querySelector('#cancel-upload-modal-btn')?.addEventListener('click', () => dialog.close());

    form.addEventListener('submit', async (e) => {
      e.preventDefault();
      clearFormErrors(form);
      if (!form.reportValidity()) return;

      const isUrlMode = buildSource === 'url';
      submitBtn.disabled = true;
      sourceTabs.forEach((tab) => { tab.disabled = true; });
      if (isUrlMode) {
        submitBtn.textContent = 'Capturing live website & computing pixel diff…';
        loadingBanner.hidden = false;
      } else {
        submitBtn.textContent = 'Running Pixel-Diff…';
      }

      try {
        let created;
        if (isUrlMode) {
          const payload = new FormData();
          payload.append('screenName', screenInput.value.trim());
          payload.append('designImage', form.querySelector('#rev-design-img').files[0]);
          payload.append('targetUrl', targetUrlInput.value.trim());

          const preset = viewportPresetSelect.value;
          if (preset && preset.includes('x')) {
            const [w, h] = preset.split('x');
            payload.append('viewportWidth', w);
            payload.append('viewportHeight', h);
          }

          const thresholdVal = form.querySelector('#rev-threshold').value.trim();
          if (thresholdVal !== '') {
            payload.append('colorThreshold', thresholdVal);
          }

          created = await api.createReviewFromUrl(projectId, payload);
        } else {
          const fd = new FormData(form);
          created = await api.createReview(projectId, fd);
        }

        reviews = [created, ...reviews];
        dialog.close();
        showToast(
          `${isUrlMode ? 'Captured' : 'Uploaded'} ${created.screenName} v${created.versionNumber} — ${Number(created.matchScore).toFixed(2)}% match`,
          'success'
        );
        render();
      } catch (err) {
        showApiError(err, form);
      } finally {
        submitBtn.disabled = false;
        sourceTabs.forEach((tab) => { tab.disabled = false; });
        loadingBanner.hidden = true;
        submitBtn.textContent = buildSource === 'url'
          ? 'Capture URL & Run Pixel-Diff'
          : 'Run Pixel-Diff & Upload';
      }
    });
  }

  function bindReportsTab() {
    const genForm = container.querySelector('#generate-report-form');
    genForm?.addEventListener('submit', async (e) => {
      e.preventDefault();
      clearFormErrors(genForm);
      if (!genForm.reportValidity()) return;

      const submitBtn = genForm.querySelector('[data-submit-btn]');
      submitBtn.disabled = true;
      submitBtn.textContent = 'Generating PDF…';

      try {
        const fd = new FormData(genForm);
        const created = await api.generateWeeklyReport(projectId, {
          weekStart: String(fd.get('weekStart') || '') || null,
          weekEnd: String(fd.get('weekEnd') || '') || null,
        });
        reports = [created, ...reports];
        selectedReport = created;
        showToast('Weekly QA report and PDF generated!', 'success');
        render();
      } catch (err) {
        showApiError(err, genForm);
      } finally {
        submitBtn.disabled = false;
        submitBtn.textContent = 'Generate Weekly Report';
      }
    });

    container.querySelectorAll('[data-select-report]').forEach((item) => {
      const select = () => {
        const id = Number(item.dataset.selectReport);
        const found = reports.find((r) => r.id === id);
        if (found) {
          selectedReport = found;
          render();
        }
      };
      item.addEventListener('click', (e) => {
        if (e.target.closest('[data-download-pdf]')) return;
        select();
      });
      item.addEventListener('keydown', (e) => {
        if (e.key === 'Enter' || e.key === ' ') {
          e.preventDefault();
          select();
        }
      });
    });

    container.querySelectorAll('[data-download-pdf]').forEach((btn) => {
      btn.addEventListener('click', async (e) => {
        e.stopPropagation();
        const url = btn.dataset.downloadPdf;
        const filename = btn.dataset.pdfName || 'weekly-report.pdf';
        btn.disabled = true;
        try {
          await api.downloadPdf(url, filename);
          showToast('PDF download started', 'success');
        } catch (err) {
          showApiError(err);
        } finally {
          btn.disabled = false;
        }
      });
    });
  }

  render();
}
