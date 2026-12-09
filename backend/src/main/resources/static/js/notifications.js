/* =============================================================================
 * GivingHands — MR-18: in-platform notifications UI (bell, unread badge, list, login toast)
 * One shared script, loaded after js/main.js on every page that has the navbar / admin header.
 * Backend: MR-17 endpoints. The user identity comes from the JWT only (Authorization header);
 * X-User-Email is intentionally NOT sent (C-01).
 * Every server-provided string is escaped before it reaches innerHTML (C-22).
 * ========================================================================== */
(function () {
  'use strict';

  var POLL_MS = 60000;
  var state = { items: [], unread: 0, open: false, loaded: false, timer: null, root: null };

  // ---------- helpers ----------
  function esc(s) {
    if (typeof escapeHtml === 'function') return escapeHtml(s);
    return String(s == null ? '' : s).replace(/[&<>"']/g, function (c) {
      return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#039;' }[c];
    });
  }
  function apiBase() {
    return (typeof API_BASE !== 'undefined' && API_BASE) ? API_BASE : (location.origin + '/api');
  }
  function token() { return localStorage.getItem('accessToken'); }

  function api(path, method) {
    var t = token();
    if (!t) return Promise.reject({ status: 401 });
    return fetch(apiBase() + path, {
      method: method || 'GET',
      headers: { Authorization: 'Bearer ' + t }
    }).then(function (res) {
      if (!res.ok) return Promise.reject({ status: res.status });
      return res.json();
    });
  }

  function timeAgo(iso) {
    if (!iso) return '';
    var then = new Date(iso).getTime();
    if (isNaN(then)) return '';
    var s = Math.max(0, Math.floor((Date.now() - then) / 1000));
    if (s < 45) return 'Just now';
    var m = Math.floor(s / 60);
    if (m < 60) return m + (m === 1 ? ' minute ago' : ' minutes ago');
    var h = Math.floor(m / 60);
    if (h < 24) return h + (h === 1 ? ' hour ago' : ' hours ago');
    var d = Math.floor(h / 24);
    if (d < 7) return d + (d === 1 ? ' day ago' : ' days ago');
    return new Date(then).toLocaleDateString();
  }

  // type -> icon + colour class
  function visual(type) {
    type = String(type || '');
    if (/REJECTED/.test(type)) return { icon: 'fa-times-circle', cls: 'danger' };
    if (/GOAL_REACHED/.test(type)) return { icon: 'fa-trophy', cls: 'gold' };
    if (/DONATION/.test(type)) return { icon: 'fa-heart', cls: 'orange' };
    if (/VOLUNTEER/.test(type)) return { icon: 'fa-hands-helping', cls: 'blue' };
    if (/NEW_ORG|WELCOME/.test(type)) return { icon: 'fa-building', cls: 'blue' };
    if (/CAMPAIGN/.test(type)) return { icon: 'fa-bullhorn', cls: 'green' };
    return { icon: 'fa-bell', cls: 'green' };
  }

  // Where a click should go. Returns a function or null.
  function target(n) {
    var type = String(n.type || '');
    if (/^ADMIN_/.test(type)) return function () { location.href = 'admin-dashboard.html'; };
    if (/^ORG_/.test(type)) return function () { location.href = 'organization.html'; };
    var id = Number(n.campaignId);
    if (id > 0) {
      return function () {
        localStorage.setItem('selectedCampaignId', String(id));
        location.href = 'campaign-details.html';
      };
    }
    return null;
  }

  // ---------- styles ----------
  function injectStyles() {
    if (document.getElementById('ghNotifStyles')) return;
    var css = [
      '.gh-notif{position:relative;display:inline-flex;align-items:center;margin-right:.75rem}',
      '.gh-notif-btn{position:relative;width:40px;height:40px;border-radius:50%;border:1px solid var(--gray-200,#E5E7EB);background:#fff;color:var(--gray-700,#374151);display:inline-flex;align-items:center;justify-content:center;cursor:pointer;transition:background .15s,border-color .15s}',
      '.gh-notif-btn:hover{background:var(--primary-bg,#E8F5E9);border-color:var(--primary-light,#81C784)}',
      '.gh-notif-btn:focus-visible{outline:3px solid var(--secondary-light,#3B5DB0);outline-offset:2px}',
      '.gh-notif-btn svg{width:20px;height:20px}',
      '.gh-notif-badge{position:absolute;top:-4px;right:-4px;min-width:20px;height:20px;padding:0 5px;border-radius:10px;background:var(--danger,#EF4444);color:#fff;font-size:.72rem;font-weight:700;line-height:20px;text-align:center;border:2px solid #fff;box-sizing:content-box}',
      '.gh-notif-badge[hidden]{display:none}',
      '.gh-notif-badge.pop{animation:ghPop .45s ease}',
      '@keyframes ghPop{0%{transform:scale(1)}40%{transform:scale(1.45)}100%{transform:scale(1)}}',
      '.gh-notif-panel{position:absolute;top:calc(100% + 12px);right:0;width:380px;max-width:calc(100vw - 24px);background:#fff;border:1px solid var(--gray-200,#E5E7EB);border-radius:14px;box-shadow:0 18px 40px -8px rgba(17,24,39,.25);z-index:1200;overflow:hidden;text-align:left}',
      '.gh-notif-panel[hidden]{display:none}',
      '.gh-notif-head{display:flex;align-items:center;justify-content:space-between;padding:14px 16px;border-bottom:1px solid var(--gray-200,#E5E7EB)}',
      '.gh-notif-head h3{margin:0;font-size:1rem;font-weight:700;color:var(--gray-900,#111827)}',
      '.gh-notif-markall{background:none;border:0;color:var(--secondary,#1E3A8A);font-size:.85rem;font-weight:600;cursor:pointer;padding:4px 6px;border-radius:6px}',
      '.gh-notif-markall:hover{background:var(--secondary-bg,#E8EDF5)}',
      '.gh-notif-markall:disabled{color:var(--gray-400,#9CA3AF);cursor:default;background:none}',
      '.gh-notif-list{max-height:420px;overflow-y:auto;margin:0;padding:0;list-style:none}',
      '.gh-notif-item{display:flex;gap:12px;padding:12px 16px;border-bottom:1px solid var(--gray-100,#F3F4F6);cursor:default;background:#fff;width:100%;border-left:0;border-right:0;border-top:0;text-align:left;font:inherit}',
      '.gh-notif-item.link{cursor:pointer}',
      '.gh-notif-item.link:hover{background:var(--gray-50,#F9FAFB)}',
      '.gh-notif-item.unread{background:var(--primary-bg,#E8F5E9)}',
      '.gh-notif-item.unread.link:hover{background:#DCEFDD}',
      '.gh-notif-item:focus-visible{outline:3px solid var(--secondary-light,#3B5DB0);outline-offset:-3px}',
      '.gh-notif-ico{flex:0 0 36px;height:36px;border-radius:50%;display:flex;align-items:center;justify-content:center;font-size:.95rem}',
      '.gh-notif-ico.green{background:#DCFCE7;color:#15803D}',
      '.gh-notif-ico.blue{background:#DBEAFE;color:#1D4ED8}',
      '.gh-notif-ico.orange{background:#FFEDD5;color:#C2410C}',
      '.gh-notif-ico.gold{background:#FEF3C7;color:#B45309}',
      '.gh-notif-ico.danger{background:#FEE2E2;color:#B91C1C}',
      '.gh-notif-body{min-width:0;flex:1}',
      '.gh-notif-title{margin:0 0 2px;font-size:.92rem;font-weight:600;color:var(--gray-900,#111827)}',
      '.gh-notif-msg{margin:0;font-size:.85rem;color:var(--gray-600,#4B5563);line-height:1.4;overflow-wrap:anywhere}',
      '.gh-notif-time{margin:4px 0 0;font-size:.75rem;color:var(--gray-500,#6B7280)}',
      '.gh-notif-dot{flex:0 0 8px;width:8px;height:8px;border-radius:50%;background:var(--primary,#4CAF50);margin-top:6px}',
      '.gh-notif-state{padding:36px 20px;text-align:center;color:var(--gray-500,#6B7280);font-size:.9rem}',
      '.gh-notif-state i{display:block;font-size:2rem;margin-bottom:10px;color:var(--gray-300,#D1D5DB)}',
      '.gh-notif-state strong{display:block;color:var(--gray-800,#1F2937);margin-bottom:4px;font-size:.95rem}',
      '.gh-notif-retry{margin-top:12px;border:1px solid var(--gray-300,#D1D5DB);background:#fff;border-radius:8px;padding:6px 14px;font-weight:600;cursor:pointer}',
      '.gh-notif-skel{display:flex;gap:12px;padding:14px 16px;border-bottom:1px solid var(--gray-100,#F3F4F6)}',
      '.gh-notif-skel .c{width:36px;height:36px;border-radius:50%}',
      '.gh-notif-skel .l{height:10px;border-radius:5px;margin:6px 0}',
      '.gh-notif-skel .c,.gh-notif-skel .l{background:linear-gradient(90deg,#eceff3 25%,#f7f8fa 50%,#eceff3 75%);background-size:200% 100%;animation:ghShimmer 1.2s infinite}',
      '@keyframes ghShimmer{from{background-position:200% 0}to{background-position:-200% 0}}',
      '@media (max-width:640px){',
      '  .gh-notif{position:static;margin-right:.5rem}',
      '  .gh-notif-panel{position:fixed;top:64px;left:12px;right:12px;width:auto;max-width:none}',
      '  .gh-notif-list{max-height:calc(100vh - 190px)}',
      '}',
      '@media (prefers-reduced-motion:reduce){.gh-notif-badge.pop,.gh-notif-skel .c,.gh-notif-skel .l{animation:none}}'
    ].join('\n');
    var st = document.createElement('style');
    st.id = 'ghNotifStyles';
    st.textContent = css;
    document.head.appendChild(st);
  }

  // ---------- mount ----------
  var BELL_SVG = '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M18 8a6 6 0 0 0-12 0c0 7-3 9-3 9h18s-3-2-3-9"/><path d="M13.73 21a2 2 0 0 1-3.46 0"/></svg>';

  function mount() {
    if (state.root || !token()) return false;
    var host = document.querySelector('.nav-actions') || document.querySelector('.dashboard-header .header-right');
    if (!host) return false;
    // main.js replaces .nav-actions content with the user menu; wait until the user is shown.
    var anchor = host.querySelector('.user-menu-dropdown, .user-profile');
    if (!anchor && !host.classList.contains('header-right')) return false;

    var root = document.createElement('div');
    root.className = 'gh-notif';
    root.innerHTML =
      '<button type="button" class="gh-notif-btn" id="ghNotifBtn" aria-haspopup="true" aria-expanded="false" aria-label="Notifications">' +
        BELL_SVG + '<span class="gh-notif-badge" id="ghNotifBadge" hidden>0</span></button>' +
      '<div class="gh-notif-panel" id="ghNotifPanel" role="region" aria-label="Notifications" hidden>' +
        '<div class="gh-notif-head"><h3>Notifications</h3>' +
        '<button type="button" class="gh-notif-markall" id="ghNotifMarkAll" disabled>Mark all as read</button></div>' +
        '<ul class="gh-notif-list" id="ghNotifList"></ul></div>';
    if (anchor) host.insertBefore(root, anchor); else host.appendChild(root);
    state.root = root;
    state.host = host;
    watchHost();

    document.getElementById('ghNotifBtn').addEventListener('click', function (e) {
      e.stopPropagation();
      togglePanel();
    });
    document.getElementById('ghNotifPanel').addEventListener('click', function (e) { e.stopPropagation(); });
    document.getElementById('ghNotifMarkAll').addEventListener('click', markAll);
    document.addEventListener('click', function () { if (state.open) togglePanel(false); });
    document.addEventListener('keydown', function (e) {
      if (e.key === 'Escape' && state.open) { togglePanel(false); document.getElementById('ghNotifBtn').focus(); }
    });
    return true;
  }

  // main.js rebuilds .nav-actions (innerHTML) again after the profile/organization data loads and
  // after an avatar upload, which would remove the bell. Put it back whenever that happens.
  function watchHost() {
    if (state.observer || !state.host) return;
    state.observer = new MutationObserver(function () {
      if (!state.root || state.host.contains(state.root)) return;
      var anchor = state.host.querySelector('.user-menu-dropdown, .user-profile');
      if (anchor) state.host.insertBefore(state.root, anchor);
    });
    state.observer.observe(state.host, { childList: true });
  }

  // ---------- rendering ----------
  function setBadge(count, animate) {
    var b = document.getElementById('ghNotifBadge');
    var btn = document.getElementById('ghNotifBtn');
    if (!b) return;
    var increased = count > state.unread;
    state.unread = count;
    b.textContent = count > 99 ? '99+' : String(count);
    b.hidden = count <= 0;
    if (btn) btn.setAttribute('aria-label', count > 0 ? 'Notifications, ' + count + ' unread' : 'Notifications');
    if (animate && increased) { b.classList.remove('pop'); void b.offsetWidth; b.classList.add('pop'); }
    var mark = document.getElementById('ghNotifMarkAll');
    if (mark) mark.disabled = count <= 0;
  }

  function renderSkeleton() {
    var el = document.getElementById('ghNotifList');
    var row = '<li class="gh-notif-skel"><div class="c"></div><div style="flex:1"><div class="l" style="width:55%"></div><div class="l" style="width:90%"></div></div></li>';
    el.innerHTML = row + row + row;
  }

  function renderError() {
    var el = document.getElementById('ghNotifList');
    el.innerHTML = '<li class="gh-notif-state"><i class="fas fa-exclamation-circle"></i><strong>Couldn\u2019t load notifications</strong>Check your connection and try again.<br><button type="button" class="gh-notif-retry" id="ghNotifRetry">Try again</button></li>';
    document.getElementById('ghNotifRetry').addEventListener('click', loadList);
  }

  function renderList() {
    var el = document.getElementById('ghNotifList');
    if (!state.items.length) {
      el.innerHTML = '<li class="gh-notif-state"><i class="far fa-bell"></i><strong>No notifications yet</strong>Updates about your donations, volunteering and campaigns will show up here.</li>';
      return;
    }
    el.innerHTML = state.items.map(function (n, i) {
      var v = visual(n.type);
      var go = target(n);
      return '<li><button type="button" class="gh-notif-item' + (n.read ? '' : ' unread') + (go ? ' link' : '') + '" data-i="' + i + '">' +
        '<span class="gh-notif-ico ' + v.cls + '"><i class="fas ' + v.icon + '"></i></span>' +
        '<span class="gh-notif-body"><p class="gh-notif-title">' + esc(n.title) + '</p>' +
        '<p class="gh-notif-msg">' + esc(n.message) + '</p>' +
        '<p class="gh-notif-time">' + esc(timeAgo(n.createdAt)) + '</p></span>' +
        (n.read ? '' : '<span class="gh-notif-dot" aria-label="Unread"></span>') +
        '</button></li>';
    }).join('');
    Array.prototype.forEach.call(el.querySelectorAll('.gh-notif-item'), function (btn) {
      btn.addEventListener('click', function () { onItemClick(Number(btn.getAttribute('data-i'))); });
    });
  }

  // ---------- actions ----------
  function loadList() {
    renderSkeleton();
    return api('/notifications').then(function (items) {
      state.items = Array.isArray(items) ? items : [];
      state.loaded = true;
      renderList();
    }).catch(function (err) {
      if (err && err.status === 401) { destroy(); return; }
      renderError();
    });
  }

  function refreshCount(animate) {
    return api('/notifications/unread-count').then(function (d) {
      setBadge(Number(d && d.count) || 0, animate);
      return state.unread;
    }).catch(function (err) {
      if (err && err.status === 401) destroy();
      return null;
    });
  }

  function togglePanel(force) {
    var panel = document.getElementById('ghNotifPanel');
    var btn = document.getElementById('ghNotifBtn');
    if (!panel) return;
    state.open = typeof force === 'boolean' ? force : !state.open;
    panel.hidden = !state.open;
    btn.setAttribute('aria-expanded', String(state.open));
    if (state.open) { loadList(); refreshCount(false); }
  }

  function onItemClick(i) {
    var n = state.items[i];
    if (!n) return;
    var go = target(n);
    var done = function () { if (go) go(); };
    if (n.read) { done(); return; }
    api('/notifications/' + encodeURIComponent(n.id) + '/read', 'PUT').then(function () {
      n.read = true;
      setBadge(Math.max(0, state.unread - 1), false);
      renderList();
      done();
    }).catch(function () { done(); });
  }

  function markAll() {
    var mark = document.getElementById('ghNotifMarkAll');
    mark.disabled = true;
    api('/notifications/read-all', 'PUT').then(function () {
      state.items.forEach(function (n) { n.read = true; });
      setBadge(0, false);
      renderList();
    }).catch(function () {
      mark.disabled = false;
      if (typeof showToast === 'function') showToast('Couldn\u2019t mark notifications as read. Try again.', 'error');
    });
  }

  // One toast per browser session (per account) when the user has unread notifications.
  function loginToast(count) {
    if (count <= 0) return;
    var key = 'ghNotifToast:' + (token() || '').slice(-16);
    try { if (sessionStorage.getItem(key)) return; sessionStorage.setItem(key, '1'); } catch (e) { /* ignore */ }
    if (typeof showToast === 'function') {
      showToast('You have ' + count + (count === 1 ? ' new notification' : ' new notifications'));
    }
  }

  function destroy() {
    if (state.timer) clearInterval(state.timer);
    state.timer = null;
    if (state.observer) state.observer.disconnect();
    state.observer = null;
    if (state.root) state.root.remove();
    state.root = null;
  }

  function init() {
    if (!token()) return;
    injectStyles();
    // main.js builds the user menu on its own DOMContentLoaded handler; retry briefly if not ready.
    var tries = 0;
    (function tryMount() {
      if (mount()) {
        refreshCount(false).then(loginToast);
        state.timer = setInterval(function () {
          if (document.hidden || state.open) return;
          refreshCount(true);
        }, POLL_MS);
        return;
      }
      if (++tries < 20) setTimeout(tryMount, 100);
    })();
  }

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', init);
  else init();
})();
