import { api } from '../api.js';
import { getCurrentUser } from '../state.js';
import {
  clearFormErrors,
  escapeHtml,
  formatDateTime,
  formatStatusLabel,
  scoreBadgeClass,
  showApiError,
  showToast,
  statusBadgeClass,
  syncRangeSliderCss,
} from '../ui.js';

export async function renderReviewWorkspaceView(container, { reviewId }, { isStale }) {
  const user = getCurrentUser();
  container.innerHTML = `<div class="loading-state">Loading visual QA workspace and authenticated images…</div>`;

  let review = null;
  let project = null;
  let blobUrls = { design: null, build: null, diff: null };

  // Workspace UI state
  let viewMode = 'side-by-side'; // 'side-by-side' | 'overlay' | 'swipe'
  let overlayEnabled = true;
  let overlayOpacity = 65;
  let swipePercent = 50;
  let activePinId = null;
  let draftPin = null; // { posX, posY }

  try {
    review = await api.getReviewDetail(reviewId);
    if (isStale()) return;

    const [proj, designUrl, buildUrl, diffUrl] = await Promise.all([
      api.getProject(review.projectId),
      api.fetchImageBlobUrl(review.imageUrls.design),
      api.fetchImageBlobUrl(review.imageUrls.build),
      review.imageUrls.diff ? api.fetchImageBlobUrl(review.imageUrls.diff) : Promise.resolve(null),
    ]);
    if (isStale()) return;

    project = proj;
    blobUrls = { design: designUrl, build: buildUrl, diff: diffUrl };
  } catch (err) {
    if (isStale()) return;
    container.innerHTML = `
      <div class="breadcrumb"><a href="#/projects">← Back to Projects</a></div>
      <div class="card"><div class="form-alert form-alert-error">${escapeHtml(err.message)}</div></div>
    `;
    showToast(err.message, 'error');
    return;
  }

  const canResolve = user?.role === 'MANAGER' || (user?.role === 'DEVELOPER' && project.ownerId === user.id);
  const canApprove = user?.role === 'MANAGER' || (user?.role === 'CLIENT' && project.clientId === user.id);

  async function refreshReview() {
    review = await api.getReviewDetail(reviewId);
    if (activePinId && !review.pins.some((p) => p.id === activePinId)) {
      activePinId = null;
    }
    render();
  }

  function render() {
    const isApproved = review.status === 'APPROVED';

    container.innerHTML = `
      <div class="breadcrumb">
        <a href="#/projects">Projects</a>
        <span aria-hidden="true">/</span>
        <a href="#/projects/${review.projectId}">${escapeHtml(project.name)}</a>
        <span aria-hidden="true">/</span>
        <span>${escapeHtml(review.screenName)}</span>
      </div>

      <div class="qa-toolbar">
        <div>
          <div style="display: flex; align-items: center; gap: 0.55rem; flex-wrap: wrap;">
            <h1 class="page-title">${escapeHtml(review.screenName)}</h1>
            <span class="badge badge-version">v${review.versionNumber}</span>
            <span class="badge ${scoreBadgeClass(review.matchScore)}">${Number(review.matchScore).toFixed(2)}% match</span>
            <span class="badge ${statusBadgeClass(review.status)}">${escapeHtml(formatStatusLabel(review.status))}</span>
          </div>
          <p class="page-subtitle">
            Uploaded ${escapeHtml(formatDateTime(review.createdAt))} · ${review.openPinCount} open pin${review.openPinCount === 1 ? '' : 's'}
          </p>
        </div>

        <div class="mode-switcher" role="group" aria-label="Comparison view mode">
          <button type="button" class="mode-btn ${viewMode === 'side-by-side' ? 'active' : ''}" data-mode="side-by-side">Side-by-Side</button>
          <button type="button" class="mode-btn ${viewMode === 'overlay' ? 'active' : ''}" data-mode="overlay">Diff Overlay</button>
          <button type="button" class="mode-btn ${viewMode === 'swipe' ? 'active' : ''}" data-mode="swipe">Before / After Swipe</button>
        </div>
      </div>

      <div class="qa-grid">
        <div class="qa-stage-card">
          <div class="qa-hint">
            <span>
              ${isApproved
                ? '🔒 This screen is approved and locked. Pins are read-only.'
                : '🎯 Click anywhere on the Build or Diff image to drop a percentage-locked feedback pin.'}
            </span>
            <span style="font-family: var(--font-mono); font-size: 0.78rem; color: var(--text-muted);">
              ${review.pins.length} total pin${review.pins.length === 1 ? '' : 's'}
            </span>
          </div>

          ${renderComparisonStage(isApproved)}
          ${draftPin && !isApproved ? renderPinComposer(draftPin) : ''}
        </div>

        <aside class="qa-sidebar" aria-label="Feedback pins and approval">
          ${renderApprovalPanel()}
          ${renderPinsSidebar()}
        </aside>
      </div>
    `;

    bindToolbar();
    bindStageInteractions(isApproved);
    bindPinComposer();
    bindSidebarInteractions();
    bindApprovalActions();
  }

  function renderComparisonStage(isApproved) {
    const pinnableClass = isApproved ? '' : 'pinnable';

    if (viewMode === 'side-by-side') {
      return `
        <div class="side-by-side-grid">
          <div class="canvas-panel">
            <div class="canvas-panel-label">
              <span>Design (Reference)</span>
              <span>Figma</span>
            </div>
            <div class="pin-surface">
              <img src="${blobUrls.design}" alt="Design reference for ${escapeHtml(review.screenName)}" draggable="false">
            </div>
          </div>

          <div class="canvas-panel">
            <div class="canvas-panel-label">
              <span>Build (Live)</span>
              <span>${isApproved ? 'Locked' : 'Click to pin'}</span>
            </div>
            <div class="pin-surface ${pinnableClass}" data-pin-surface="build">
              <img src="${blobUrls.build}" alt="Build screenshot for ${escapeHtml(review.screenName)}" draggable="false">
              ${renderPinMarkersLayer()}
            </div>
          </div>

          <div class="canvas-panel">
            <div class="canvas-panel-label">
              <span>Diff Heatmap</span>
              <span style="color: var(--pin-accent);">${Number(review.matchScore).toFixed(2)}%</span>
            </div>
            <div class="pin-surface ${pinnableClass}" data-pin-surface="diff">
              <img src="${blobUrls.diff || blobUrls.build}" alt="Pixel diff heatmap for ${escapeHtml(review.screenName)}" draggable="false">
              ${renderPinMarkersLayer()}
            </div>
          </div>
        </div>
      `;
    }

    if (viewMode === 'overlay') {
      return `
        <div class="overlay-controls">
          <label style="display: inline-flex; align-items: center; gap: 0.45rem; font-size: 0.88rem; font-weight: 600; cursor: pointer;">
            <input type="checkbox" id="overlay-toggle" ${overlayEnabled ? 'checked' : ''}>
            Show Diff Overlay
          </label>
          <div class="overlay-slider-wrap">
            <label for="overlay-opacity-slider" style="font-size: 0.82rem; font-weight: 600; white-space: nowrap;">Opacity</label>
            <input
              type="range"
              id="overlay-opacity-slider"
              class="qa-slider"
              min="0"
              max="100"
              value="${overlayOpacity}"
              aria-valuetext="${overlayOpacity}%"
            >
            <span id="overlay-opacity-val" style="font-family: var(--font-mono); font-size: 0.82rem; min-width: 3.2em; text-align: right;">${overlayOpacity}%</span>
          </div>
        </div>

        <div class="canvas-panel">
          <div class="canvas-panel-label">
            <span>Build + Diff Overlay</span>
            <span>${isApproved ? 'Locked' : 'Click image to pin'}</span>
          </div>
          <div class="pin-surface ${pinnableClass}" data-pin-surface="overlay">
            <img src="${blobUrls.build}" alt="Build screenshot" draggable="false">
            ${blobUrls.diff ? `
              <img
                id="overlay-diff-img"
                class="overlay-diff-img"
                src="${blobUrls.diff}"
                alt=""
                aria-hidden="true"
                draggable="false"
                style="opacity: ${overlayEnabled ? overlayOpacity / 100 : 0};"
              >
            ` : ''}
            ${renderPinMarkersLayer()}
          </div>
        </div>
      `;
    }

    // Before / After Swipe Slider
    return `
      <div class="canvas-panel">
        <div class="canvas-panel-label">
          <span>Before / After Swipe Comparison</span>
          <span id="swipe-percent-label" style="font-family: var(--font-mono);">${swipePercent}% Design</span>
        </div>
        <div
          id="swipe-container"
          class="swipe-container ${pinnableClass}"
          data-pin-surface="swipe"
          style="--swipe: ${swipePercent}%;"
        >
          <img src="${blobUrls.build}" alt="Build screenshot (After)" draggable="false">
          <img class="swipe-before-img" src="${blobUrls.design}" alt="Design reference (Before)" draggable="false">
          <span class="swipe-tag swipe-tag-left">Design (Before)</span>
          <span class="swipe-tag swipe-tag-right">Build (After)</span>
          <div id="swipe-divider" class="swipe-divider" aria-hidden="true">
            <div class="swipe-handle">⇄</div>
          </div>
          ${renderPinMarkersLayer()}
        </div>
      </div>

      <div class="overlay-controls" style="margin-top: 0.85rem; margin-bottom: 0;">
        <label for="swipe-range-slider" style="font-size: 0.82rem; font-weight: 600;">Swipe position</label>
        <div class="overlay-slider-wrap">
          <input
            type="range"
            id="swipe-range-slider"
            class="qa-slider"
            min="0"
            max="100"
            value="${swipePercent}"
            aria-valuetext="${swipePercent}% design visible"
          >
        </div>
      </div>
    `;
  }

  function renderPinMarkersLayer() {
    const markers = review.pins.map((pin, idx) => {
      const classes = ['pin-marker'];
      if (pin.status === 'RESOLVED') classes.push('resolved');
      if (pin.id === activePinId) classes.push('active');
      return `
        <button
          type="button"
          class="${classes.join(' ')}"
          style="left: ${pin.posX}%; top: ${pin.posY}%;"
          data-pin-marker="${pin.id}"
          aria-label="Pin #${idx + 1}: ${escapeHtml(pin.commentText)}"
          title="#${idx + 1} (${pin.posX}%, ${pin.posY}%) — ${escapeHtml(pin.commentText)}"
        >${idx + 1}</button>
      `;
    }).join('');

    const draftMarker = draftPin
      ? `<span class="pin-marker draft" style="left: ${draftPin.posX}%; top: ${draftPin.posY}%;" aria-hidden="true">+</span>`
      : '';

    return `<div class="pin-layer">${markers}${draftMarker}</div>`;
  }

  function renderPinComposer(coords) {
    return `
      <div class="pin-composer" id="pin-composer">
        <div class="pin-composer-header">
          <span>New Feedback Pin at X: ${coords.posX.toFixed(2)}%, Y: ${coords.posY.toFixed(2)}%</span>
          <button type="button" id="cancel-pin-btn" class="btn btn-secondary btn-sm">Cancel</button>
        </div>
        <form id="create-pin-form" class="form-stack" novalidate>
          <div class="form-alert form-alert-error" data-form-alert hidden></div>
          <div class="field">
            <label for="pin-comment-input" class="visually-hidden">Feedback comment</label>
            <textarea
              id="pin-comment-input"
              name="commentText"
              class="textarea"
              rows="2"
              maxlength="5000"
              placeholder="Describe the visual discrepancy (e.g., CTA button shifted 24px left)…"
              required
            ></textarea>
            <span class="field-error" data-field-error="commentText"></span>
          </div>
          <div class="form-actions">
            <button type="submit" class="btn btn-primary btn-sm" data-submit-btn>Drop Pin</button>
          </div>
        </form>
      </div>
    `;
  }

  function renderApprovalPanel() {
    if (review.approval) {
      return `
        <section class="approval-stamp" aria-label="Formal approval record">
          <div class="approval-stamp-title">✓ FORMALLY APPROVED</div>
          <div style="font-size: 0.85rem; color: var(--text-primary);">
            Signed off by <strong>${escapeHtml(review.approval.approvedByName)}</strong>
          </div>
          <div style="font-size: 0.78rem; color: var(--text-secondary); margin-top: 0.15rem;">
            ${escapeHtml(formatDateTime(review.approval.approvedAt))}
          </div>
          ${review.approval.notes ? `
            <p style="margin-top: 0.6rem; font-size: 0.85rem; background: #fff; padding: 0.55rem 0.7rem; border-radius: 6px; border: 1px solid #bbf7d0;">
              “${escapeHtml(review.approval.notes)}”
            </p>
          ` : ''}
        </section>
      `;
    }

    if (!canApprove) {
      return `
        <section class="card">
          <h2 style="font-size: 0.98rem; margin-bottom: 0.35rem;">Screen Approval</h2>
          <p style="font-size: 0.84rem; color: var(--text-secondary);">
            Formal sign-off requires the assigned <strong>Client</strong> or a <strong>Manager</strong> once all feedback pins are resolved.
          </p>
        </section>
      `;
    }

    const blockedByPins = review.openPinCount > 0;
    return `
      <section class="card">
        <h2 style="font-size: 0.98rem; margin-bottom: 0.5rem;">Formal Screen Approval</h2>
        ${blockedByPins ? `
          <div class="form-alert form-alert-info" style="margin-bottom: 0.75rem;">
            Resolve all <strong>${review.openPinCount}</strong> open feedback pin${review.openPinCount === 1 ? '' : 's'} before approving this screen.
          </div>
        ` : ''}
        <form id="approve-review-form" class="form-stack" novalidate>
          <div class="form-alert form-alert-error" data-form-alert hidden></div>
          <div class="field">
            <label for="approval-notes">Sign-off notes (optional)</label>
            <textarea
              id="approval-notes"
              name="notes"
              class="textarea"
              rows="2"
              placeholder="Looks pixel-accurate — approved for production."
              ${blockedByPins ? 'disabled' : ''}
            ></textarea>
          </div>
          <button type="submit" class="btn btn-success" data-submit-btn ${blockedByPins ? 'disabled' : ''}>
            ✓ Approve Screen
          </button>
        </form>
      </section>
    `;
  }

  function renderPinsSidebar() {
    return `
      <section class="card">
        <div style="display: flex; align-items: center; justify-content: space-between; margin-bottom: 0.75rem;">
          <h2 style="font-size: 0.98rem;">Feedback Pins (${review.pins.length})</h2>
          <span class="badge ${review.openPinCount > 0 ? 'badge-status-open' : 'badge-status-resolved'}">
            ${review.openPinCount} open
          </span>
        </div>

        ${review.pins.length === 0 ? `
          <p style="font-size: 0.85rem; color: var(--text-muted);">
            No feedback pins yet. Click anywhere on the Build or Diff image to create one.
          </p>
        ` : `
          <div class="pin-list" id="pin-list">
            ${review.pins.map((pin, idx) => `
              <article
                class="pin-card ${pin.id === activePinId ? 'active' : ''}"
                data-pin-card="${pin.id}"
                tabindex="0"
              >
                <div class="pin-card-head">
                  <div style="display: flex; align-items: center; gap: 0.45rem;">
                    <span class="pin-number-chip ${pin.status === 'RESOLVED' ? 'resolved' : ''}">${idx + 1}</span>
                    <span class="pin-coords">(${Number(pin.posX).toFixed(2)}%, ${Number(pin.posY).toFixed(2)}%)</span>
                  </div>
                  <span class="badge ${statusBadgeClass(pin.status)}">${escapeHtml(pin.status)}</span>
                </div>
                <p class="pin-comment">${escapeHtml(pin.commentText)}</p>
                <div class="pin-card-foot">
                  <span>${escapeHtml(pin.authorName)} · ${escapeHtml(formatDateTime(pin.createdAt))}</span>
                  ${canResolve && pin.status === 'OPEN' ? `
                    <button type="button" class="btn btn-secondary btn-sm" data-resolve-pin="${pin.id}">Resolve</button>
                  ` : ''}
                </div>
              </article>
            `).join('')}
          </div>
        `}
      </section>
    `;
  }

  function bindToolbar() {
    container.querySelectorAll('[data-mode]').forEach((btn) => {
      btn.addEventListener('click', () => {
        viewMode = btn.dataset.mode;
        render();
      });
    });
  }

  function bindStageInteractions(isApproved) {
    // Pin marker clicks highlight sidebar comment card
    container.querySelectorAll('[data-pin-marker]').forEach((marker) => {
      marker.addEventListener('click', (e) => {
        e.stopPropagation();
        const pinId = Number(marker.dataset.pinMarker);
        selectPin(pinId, true);
      });
    });

    // Diff Overlay controls
    if (viewMode === 'overlay') {
      const toggle = container.querySelector('#overlay-toggle');
      const slider = container.querySelector('#overlay-opacity-slider');
      const diffImg = container.querySelector('#overlay-diff-img');
      const valLabel = container.querySelector('#overlay-opacity-val');

      syncRangeSliderCss(slider);
      const updateOverlay = () => {
        overlayEnabled = Boolean(toggle?.checked);
        overlayOpacity = Number(slider?.value ?? 65);
        if (slider) slider.setAttribute('aria-valuetext', `${overlayOpacity}%`);
        if (valLabel) valLabel.textContent = `${overlayOpacity}%`;
        if (diffImg) diffImg.style.opacity = overlayEnabled ? String(overlayOpacity / 100) : '0';
      };
      toggle?.addEventListener('change', updateOverlay);
      slider?.addEventListener('input', updateOverlay);
    }

    // Before / After Swipe controls
    let didDragSwipe = false;
    if (viewMode === 'swipe') {
      const swipeEl = container.querySelector('#swipe-container');
      const divider = container.querySelector('#swipe-divider');
      const rangeSlider = container.querySelector('#swipe-range-slider');
      const pctLabel = container.querySelector('#swipe-percent-label');

      syncRangeSliderCss(rangeSlider);

      const applySwipe = (pct) => {
        swipePercent = Math.round(Math.min(100, Math.max(0, pct)));
        if (swipeEl) swipeEl.style.setProperty('--swipe', `${swipePercent}%`);
        if (pctLabel) pctLabel.textContent = `${swipePercent}% Design`;
        if (rangeSlider) {
          rangeSlider.value = String(swipePercent);
          rangeSlider.style.setProperty('--control-value', String(swipePercent));
          rangeSlider.setAttribute('aria-valuetext', `${swipePercent}% design visible`);
        }
      };

      rangeSlider?.addEventListener('input', () => applySwipe(Number(rangeSlider.value)));

      if (divider && swipeEl) {
        let dragging = false;
        divider.addEventListener('pointerdown', (e) => {
          e.stopPropagation();
          dragging = true;
          didDragSwipe = true;
          divider.setPointerCapture(e.pointerId);
        });
        divider.addEventListener('pointermove', (e) => {
          if (!dragging) return;
          const rect = swipeEl.getBoundingClientRect();
          if (rect.width <= 0) return;
          const pct = ((e.clientX - rect.left) / rect.width) * 100;
          applySwipe(pct);
        });
        const stopDrag = (e) => {
          if (!dragging) return;
          dragging = false;
          try {
            divider.releasePointerCapture(e.pointerId);
          } catch {
            // Ignore if already released
          }
          setTimeout(() => { didDragSwipe = false; }, 50);
        };
        divider.addEventListener('pointerup', stopDrag);
        divider.addEventListener('pointercancel', stopDrag);
      }
    }

    // Coordinate pinning click handler on Build/Diff surfaces
    container.querySelectorAll('[data-pin-surface]').forEach((surface) => {
      surface.addEventListener('click', (e) => {
        if (didDragSwipe) return;
        if (e.target.closest('.pin-marker') || e.target.closest('#swipe-divider')) return;

        if (isApproved) {
          showToast('This review is approved and locked — new pins cannot be added.', 'warning');
          return;
        }

        const baseImg = surface.querySelector('img');
        if (!baseImg) return;
        const rect = baseImg.getBoundingClientRect();
        if (rect.width <= 0 || rect.height <= 0) return;

        const rawX = ((e.clientX - rect.left) / rect.width) * 100;
        const rawY = ((e.clientY - rect.top) / rect.height) * 100;
        draftPin = {
          posX: Number(Math.min(100, Math.max(0, rawX)).toFixed(2)),
          posY: Number(Math.min(100, Math.max(0, rawY)).toFixed(2)),
        };
        render();
        const textarea = container.querySelector('#pin-comment-input');
        textarea?.focus();
      });
    });
  }

  function bindPinComposer() {
    const cancelBtn = container.querySelector('#cancel-pin-btn');
    cancelBtn?.addEventListener('click', () => {
      draftPin = null;
      render();
    });

    const form = container.querySelector('#create-pin-form');
    form?.addEventListener('submit', async (e) => {
      e.preventDefault();
      clearFormErrors(form);
      if (!form.reportValidity() || !draftPin) return;

      const submitBtn = form.querySelector('[data-submit-btn]');
      submitBtn.disabled = true;
      submitBtn.textContent = 'Saving…';

      try {
        const fd = new FormData(form);
        const created = await api.createPin(reviewId, {
          posX: draftPin.posX,
          posY: draftPin.posY,
          commentText: String(fd.get('commentText') || '').trim(),
        });
        draftPin = null;
        activePinId = created.id;
        showToast('Feedback pin added', 'success');
        await refreshReview();
      } catch (err) {
        showApiError(err, form);
        submitBtn.disabled = false;
        submitBtn.textContent = 'Drop Pin';
      }
    });
  }

  function bindSidebarInteractions() {
    container.querySelectorAll('[data-pin-card]').forEach((card) => {
      const handleSelect = () => {
        const pinId = Number(card.dataset.pinCard);
        selectPin(pinId, false);
      };
      card.addEventListener('click', (e) => {
        if (e.target.closest('[data-resolve-pin]')) return;
        handleSelect();
      });
      card.addEventListener('keydown', (e) => {
        if (e.key === 'Enter' || e.key === ' ') {
          e.preventDefault();
          handleSelect();
        }
      });
    });

    container.querySelectorAll('[data-resolve-pin]').forEach((btn) => {
      btn.addEventListener('click', async (e) => {
        e.stopPropagation();
        const pinId = Number(btn.dataset.resolvePin);
        btn.disabled = true;
        btn.textContent = 'Resolving…';
        try {
          await api.resolvePin(pinId);
          showToast('Feedback pin marked as RESOLVED', 'success');
          await refreshReview();
        } catch (err) {
          showApiError(err);
          btn.disabled = false;
          btn.textContent = 'Resolve';
        }
      });
    });
  }

  function bindApprovalActions() {
    const form = container.querySelector('#approve-review-form');
    form?.addEventListener('submit', async (e) => {
      e.preventDefault();
      clearFormErrors(form);

      const submitBtn = form.querySelector('[data-submit-btn]');
      submitBtn.disabled = true;
      submitBtn.textContent = 'Approving…';

      try {
        const fd = new FormData(form);
        const notes = String(fd.get('notes') || '').trim();
        await api.approveReview(reviewId, notes ? { notes } : {});
        draftPin = null;
        showToast('Screen formally approved and locked!', 'success');
        await refreshReview();
      } catch (err) {
        showApiError(err, form);
        submitBtn.disabled = false;
        submitBtn.textContent = '✓ Approve Screen';
      }
    });
  }

  function selectPin(pinId, scrollCardIntoView) {
    activePinId = pinId;
    container.querySelectorAll('[data-pin-marker]').forEach((el) => {
      el.classList.toggle('active', Number(el.dataset.pinMarker) === pinId);
    });
    container.querySelectorAll('[data-pin-card]').forEach((el) => {
      const isMatch = Number(el.dataset.pinCard) === pinId;
      el.classList.toggle('active', isMatch);
      if (isMatch && scrollCardIntoView) {
        el.scrollIntoView({ behavior: 'smooth', block: 'nearest' });
      }
    });
  }

  render();
}
