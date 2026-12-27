import { isAuthenticated, revokeAllObjectUrls } from './state.js';

export class HashRouter {
  constructor(routes, container) {
    this.routes = routes;
    this.container = container;
    this.activeCleanup = null;
    this.navigationToken = 0;
  }

  start() {
    window.addEventListener('hashchange', () => this.resolve());
    this.resolve();
  }

  navigate(hashPath) {
    if (window.location.hash === hashPath) {
      this.resolve();
    } else {
      window.location.hash = hashPath;
    }
  }

  async resolve() {
    const token = ++this.navigationToken;
    const rawHash = window.location.hash || '';
    const path = rawHash.startsWith('#') ? rawHash.slice(1) : rawHash;
    const normalized = path || (isAuthenticated() ? '/projects' : '/login');

    if (normalized !== '/login' && !isAuthenticated()) {
      window.location.hash = '#/login';
      return;
    }

    if (normalized === '/login' && isAuthenticated()) {
      window.location.hash = '#/projects';
      return;
    }

    if (typeof this.activeCleanup === 'function') {
      try {
        this.activeCleanup();
      } catch {
        // Ignore view cleanup errors during navigation
      }
      this.activeCleanup = null;
    }
    revokeAllObjectUrls();

    for (const route of this.routes) {
      const match = route.pattern.exec(normalized);
      if (match) {
        const params = route.extractParams ? route.extractParams(match) : {};
        this.updateActiveNav(route.navKey);
        const cleanup = await route.render(this.container, params, {
          navigate: (target) => this.navigate(target),
          isStale: () => token !== this.navigationToken,
        });
        if (token === this.navigationToken && typeof cleanup === 'function') {
          this.activeCleanup = cleanup;
        }
        return;
      }
    }

    window.location.hash = isAuthenticated() ? '#/projects' : '#/login';
  }

  updateActiveNav(navKey) {
    document.querySelectorAll('[data-nav]').forEach((el) => {
      el.classList.toggle('active', el.dataset.nav === navKey);
    });
  }
}
