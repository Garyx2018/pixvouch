import { HashRouter } from './router.js';
import { clearSession, getCurrentUser, isAuthenticated, onAuthChange } from './state.js';
import { showToast } from './ui.js';
import { renderLoginView } from './views/loginView.js';
import { renderProjectsView } from './views/projectsView.js';
import { renderProjectDetailView } from './views/projectDetailView.js';
import { renderReviewWorkspaceView } from './views/reviewWorkspaceView.js';

const headerEl = document.getElementById('app-header');
const mainEl = document.getElementById('app-main');
const userNameEl = document.getElementById('header-user-name');
const userRoleEl = document.getElementById('header-user-role');
const logoutBtn = document.getElementById('logout-btn');

function syncHeader() {
  const user = getCurrentUser();
  if (!isAuthenticated() || !user) {
    headerEl.hidden = true;
    return;
  }

  headerEl.hidden = false;
  userNameEl.textContent = user.fullName;
  userRoleEl.textContent = user.role;
  userRoleEl.className = `badge badge-role-${user.role.toLowerCase()}`;
}

const router = new HashRouter(
  [
    {
      pattern: /^\/login$/,
      navKey: null,
      render: renderLoginView,
    },
    {
      pattern: /^\/projects$/,
      navKey: 'projects',
      render: renderProjectsView,
    },
    {
      pattern: /^\/projects\/(\d+)$/,
      navKey: 'projects',
      extractParams: (match) => ({ projectId: Number(match[1]) }),
      render: renderProjectDetailView,
    },
    {
      pattern: /^\/reviews\/(\d+)$/,
      navKey: 'projects',
      extractParams: (match) => ({ reviewId: Number(match[1]) }),
      render: renderReviewWorkspaceView,
    },
  ],
  mainEl
);

logoutBtn.addEventListener('click', () => {
  clearSession();
  showToast('Signed out', 'info');
  router.navigate('#/login');
});

onAuthChange(syncHeader);
syncHeader();
router.start();
