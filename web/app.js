/* ==========================================================================
   FinTrack web client
   All financial values come from the authenticated user's MySQL records.
   ========================================================================== */
(() => {
  'use strict';

  // ------------------------------------------------------------------
  // State
  // ------------------------------------------------------------------
  const state = {
    me: null,          // { user, account }
    health: null,
    ready: false,
    renderToken: 0
  };

  const app = document.getElementById('app');

  // ------------------------------------------------------------------
  // Small utilities
  // ------------------------------------------------------------------
  const ESC_MAP = { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' };
  const esc = (v) => String(v == null ? '' : v).replace(/[&<>"']/g, (c) => ESC_MAP[c]);

  const INR = new Intl.NumberFormat('en-IN', {
    style: 'currency', currency: 'INR', minimumFractionDigits: 2, maximumFractionDigits: 2
  });
  const NUM = new Intl.NumberFormat('en-IN', { maximumFractionDigits: 2 });

  const money = (v) => INR.format(Number(v || 0));
  const num = (v) => NUM.format(Number(v || 0));

  function parseDate(value) {
    if (!value) return null;
    const d = new Date(value);
    return Number.isNaN(d.getTime()) ? null : d;
  }
  function dateTime(value) {
    const d = parseDate(value);
    if (!d) return '—';
    return d.toLocaleString('en-IN', { day: '2-digit', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit' });
  }
  function shortDateTime(value) {
    const d = parseDate(value);
    if (!d) return '—';
    return d.toLocaleString('en-IN', { day: '2-digit', month: 'short', hour: '2-digit', minute: '2-digit' });
  }
  function dateOnly(value) {
    const d = parseDate(value);
    if (!d) return '—';
    return d.toLocaleDateString('en-IN', { day: '2-digit', month: 'short', year: 'numeric' });
  }
  function timeAgo(value) {
    const d = parseDate(value);
    if (!d) return '';
    const diff = Date.now() - d.getTime();
    const mins = Math.round(diff / 60000);
    if (mins < 1) return 'Just now';
    if (mins < 60) return mins + 'm ago';
    const hrs = Math.round(mins / 60);
    if (hrs < 24) return hrs + 'h ago';
    const days = Math.round(hrs / 24);
    if (days < 30) return days + 'd ago';
    return dateOnly(value);
  }
  const initials = (name) => {
    const parts = String(name || '').trim().split(/\s+/).filter(Boolean);
    if (!parts.length) return 'FT';
    return (parts[0][0] + (parts.length > 1 ? parts[parts.length - 1][0] : '')).toUpperCase();
  };
  const first = (name) => String(name || '').trim().split(/\s+/)[0] || 'there';

  function greeting() {
    const h = new Date().getHours();
    if (h < 12) return 'Good morning';
    if (h < 17) return 'Good afternoon';
    return 'Good evening';
  }

  // ------------------------------------------------------------------
  // Icons
  // ------------------------------------------------------------------
  const ICONS = {
    grid: '<rect x="3" y="3" width="7" height="7" rx="1.5"/><rect x="14" y="3" width="7" height="7" rx="1.5"/><rect x="3" y="14" width="7" height="7" rx="1.5"/><rect x="14" y="14" width="7" height="7" rx="1.5"/>',
    wallet: '<path d="M3 7a2 2 0 0 1 2-2h13a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"/><path d="M16 12h4"/><circle cx="16.5" cy="12" r="1"/>',
    down: '<path d="M12 4v15"/><path d="M19 12l-7 7-7-7"/>',
    up: '<path d="M12 20V5"/><path d="M5 12l7-7 7 7"/>',
    send: '<path d="M22 2 11 13"/><path d="M22 2 15 22l-4-9-9-4z"/>',
    list: '<path d="M8 6h13M8 12h13M8 18h13"/><path d="M3 6h.01M3 12h.01M3 18h.01"/>',
    inbox: '<path d="M22 12h-6l-2 3h-4l-2-3H2"/><path d="M5.45 5.11 2 12v6a2 2 0 0 0 2 2h16a2 2 0 0 0 2-2v-6l-3.45-6.89A2 2 0 0 0 16.76 4H7.24a2 2 0 0 0-1.79 1.11z"/>',
    gauge: '<path d="M12 14l4-4"/><path d="M3.34 19a10 10 0 1 1 17.32 0"/>',
    chart: '<path d="M3 3v18h18"/><path d="M7 15l4-4 3 3 5-6"/>',
    shield: '<path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z"/><path d="m9 12 2 2 4-4"/>',
    user: '<circle cx="12" cy="8" r="4"/><path d="M4 21a8 8 0 0 1 16 0"/>',
    logout: '<path d="M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4"/><path d="m16 17 5-5-5-5"/><path d="M21 12H9"/>',
    search: '<circle cx="11" cy="11" r="7"/><path d="m20 20-3.5-3.5"/>',
    menu: '<path d="M4 7h16M4 12h16M4 17h16"/>',
    plus: '<path d="M12 5v14M5 12h14"/>',
    check: '<path d="m5 13 4 4L19 7"/>',
    copy: '<rect x="9" y="9" width="12" height="12" rx="2"/><path d="M5 15H4a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1h10a1 1 0 0 1 1 1v1"/>',
    lock: '<rect x="4" y="10" width="16" height="11" rx="2"/><path d="M8 10V7a4 4 0 0 1 8 0v3"/>',
    bank: '<path d="M3 21h18"/><path d="M4 10h16"/><path d="M5 10V21M19 10V21M9 10v11M15 10v11"/><path d="m12 3 8 5H4z"/>',
    arrowLeft: '<path d="M19 12H5"/><path d="m12 19-7-7 7-7"/>',
    clock: '<circle cx="12" cy="12" r="9"/><path d="M12 7v5l3 2"/>',
    users: '<path d="M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2"/><circle cx="9" cy="7" r="4"/><path d="M22 21v-2a4 4 0 0 0-3-3.87"/><path d="M16 3.13a4 4 0 0 1 0 7.75"/>',
    chat: '<path d="M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z"/>',
    tag: '<path d="M20.59 13.41l-7.17 7.17a2 2 0 0 1-2.83 0L2 12V2h10l8.59 8.59a2 2 0 0 1 0 2.82z"/><line x1="7" y1="7" x2="7.01" y2="7"/>',
    settings: '<circle cx="12" cy="12" r="3"/><path d="M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 0 1-2.83 2.83l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 0 1-4 0v-.09A1.65 1.65 0 0 0 9 19.4a1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 0 1-2.83-2.83l.06-.06a1.65 1.65 0 0 0 .33-1.82 1.65 1.65 0 0 0-1.51-1H3a2 2 0 0 1 0-4h.09A1.65 1.65 0 0 0 4.6 9a1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 0 1 2.83-2.83l.06.06a1.65 1.65 0 0 0 1.82.33H9a1.65 1.65 0 0 0 1-1.51V3a2 2 0 0 1 4 0v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 0 1 2.83 2.83l-.06.06a1.65 1.65 0 0 0-.33 1.82V9a1.65 1.65 0 0 0 1.51 1H21a2 2 0 0 1 0 4h-.09a1.65 1.65 0 0 0-1.51 1z"/>',
    x: '<path d="M18 6 6 18M6 6l12 12"/>'
  };

  function icon(name, size = 18) {
    const body = ICONS[name] || ICONS.grid;
    return `<svg width="${size}" height="${size}" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${body}</svg>`;
  }

  function brand(href) {
    return `<a class="brand" href="${href}" data-link><span class="brand-mark">F<span>T</span></span> FinTrack</a>`;
  }

  // ------------------------------------------------------------------
  // API
  // ------------------------------------------------------------------
  async function api(path, options = {}) {
    const method = (options.method || 'GET').toUpperCase();
    const headers = { Accept: 'application/json' };
    if (options.body !== undefined) headers['Content-Type'] = 'application/json';
    if (method !== 'GET' && method !== 'HEAD') headers['X-FinTrack-CSRF'] = '1';

    let response;
    try {
      response = await fetch(path, {
        method,
        headers,
        credentials: 'same-origin',
        body: options.body === undefined ? undefined : JSON.stringify(options.body)
      });
    } catch (e) {
      throw new Error('Cannot reach the FinTrack server. Check that it is running.');
    }

    const text = await response.text();
    let data = {};
    if (text) {
      try { data = JSON.parse(text); } catch { data = {}; }
    }
    if (!response.ok) {
      const err = new Error(data.error || 'Request failed (' + response.status + ').');
      err.status = response.status;
      if (response.status === 401 && state.me && !path.startsWith('/api/auth/')) {
        state.me = null;
        toast('error', 'Session expired', 'Please sign in again.');
        navigate('/login', { replace: true });
      }
      throw err;
    }
    return data;
  }

  // ------------------------------------------------------------------
  // Toasts
  // ------------------------------------------------------------------
  function toast(kind, title, message) {
    const wrap = document.getElementById('toasts');
    const el = document.createElement('div');
    el.className = 'toast ' + (kind === 'error' ? 'error' : kind === 'info' ? 'info' : '');
    el.innerHTML =
      `<span style="color:${kind === 'error' ? 'var(--danger)' : 'var(--emerald)'};flex:none;margin-top:1px">` +
      icon(kind === 'error' ? 'x' : 'check', 17) + '</span>' +
      '<div><b>' + esc(title) + '</b>' + (message ? '<span>' + esc(message) + '</span>' : '') + '</div>' +
      '<button class="x" type="button" aria-label="Dismiss">&times;</button>';
    el.querySelector('.x').addEventListener('click', () => el.remove());
    wrap.appendChild(el);
    setTimeout(() => { el.style.opacity = '0'; el.style.transition = 'opacity .3s'; setTimeout(() => el.remove(), 320); }, 5200);
  }

  // ------------------------------------------------------------------
  // Modal
  // ------------------------------------------------------------------
  let activeModalClose = null;
  function openModal({ title, body, submitLabel = 'Confirm', danger = false, onSubmit }) {
    closeModal();
    const root = document.getElementById('modal-root');
    root.innerHTML =
      '<div class="modal-backdrop" data-modal-backdrop>' +
      '<div class="modal" role="dialog" aria-modal="true" aria-labelledby="modal-title">' +
      '<div class="modal-head"><h2 id="modal-title">' + esc(title) + '</h2>' +
      '<button type="button" class="x" data-modal-close aria-label="Close">&times;</button></div>' +
      '<div class="modal-body">' + body + '</div>' +
      '</div></div>';

    const backdrop = root.querySelector('[data-modal-backdrop]');
    const close = () => closeModal();
    activeModalClose = close;

    root.querySelectorAll('[data-modal-close]').forEach((b) => b.addEventListener('click', close));
    backdrop.addEventListener('click', (e) => { if (e.target === backdrop) close(); });
    document.addEventListener('keydown', modalEsc);

    const form = root.querySelector('form');
    if (form && onSubmit) {
      form.addEventListener('submit', async (e) => {
        e.preventDefault();
        const btn = form.querySelector('button[type=submit]');
        const err = form.querySelector('.form-error');
        if (err) err.classList.remove('show');
        setBusy(btn, true);
        try {
          await onSubmit(new FormData(form), close);
        } catch (ex) {
          if (err) { err.textContent = ex.message; err.classList.add('show'); }
          else toast('error', 'Could not complete action', ex.message);
        } finally {
          if (document.body.contains(btn)) setBusy(btn, false);
        }
      });
    }
    const focusable = root.querySelector('input, select, textarea, button');
    if (focusable) focusable.focus();
  }
  function modalEsc(e) { if (e.key === 'Escape') closeModal(); }
  function closeModal() {
    document.getElementById('modal-root').innerHTML = '';
    document.removeEventListener('keydown', modalEsc);
    activeModalClose = null;
  }

  // ------------------------------------------------------------------
  // Form helpers
  // ------------------------------------------------------------------
  function setBusy(btn, busy, label) {
    if (!btn) return;
    if (busy) {
      if (!btn.dataset.original) btn.dataset.original = btn.innerHTML;
      btn.disabled = true;
      btn.innerHTML = '<span class="spinner"></span> ' + esc(label || 'Please wait…');
    } else {
      btn.disabled = false;
      if (btn.dataset.original) btn.innerHTML = btn.dataset.original;
    }
  }

  function bindForm(form, handler, onError) {
    if (!form) return;
    form.addEventListener('submit', async (e) => {
      e.preventDefault();
      const btn = form.querySelector('button[type=submit]');
      const err = form.querySelector('.form-error');
      if (err) err.classList.remove('show');
      setBusy(btn, true);
      try {
        await handler(new FormData(form), form);
      } catch (ex) {
        if (onError) onError(ex, form);
        if (err) { err.textContent = ex.message; err.classList.add('show'); err.scrollIntoView({ block: 'nearest', behavior: 'smooth' }); }
        else toast('error', 'Something went wrong', ex.message);
      } finally {
        setBusy(btn, false);
      }
    });
  }

  function bindPasswordToggles(root) {
    root.querySelectorAll('[data-toggle-password]').forEach((btn) => {
      btn.addEventListener('click', () => {
        const input = btn.parentElement.querySelector('input');
        if (!input) return;
        const show = input.type === 'password';
        input.type = show ? 'text' : 'password';
        btn.textContent = show ? 'Hide' : 'Show';
        btn.setAttribute('aria-label', show ? 'Hide password' : 'Show password');
      });
    });
  }

  function bindCopy(root) {
    root.querySelectorAll('[data-copy]').forEach((btn) => {
      btn.addEventListener('click', async () => {
        const value = btn.getAttribute('data-copy');
        try {
          await navigator.clipboard.writeText(value);
          toast('success', 'Copied', 'Copied to clipboard.');
        } catch {
          toast('info', 'Copy manually', value);
        }
      });
    });
  }

  function copyRow(value, label) {
    return '<div class="copy-row"><span class="mono">' + esc(value) + '</span>' +
      '<button type="button" class="copy-btn" data-copy="' + esc(value) + '" aria-label="Copy ' + esc(label) + '">Copy</button></div>';
  }

  // ------------------------------------------------------------------
  // Routing
  // ------------------------------------------------------------------
  const NAV = [
    { section: 'Main' },
    { key: 'dashboard', href: '/app/dashboard', icon: 'grid', label: 'Dashboard' },
    { key: 'account', href: '/app/account', icon: 'wallet', label: 'Account' },
    { key: 'transactions', href: '/app/transactions', icon: 'list', label: 'Transactions' },
    { section: 'Money' },
    { key: 'send', href: '/app/send', icon: 'send', label: 'Send money' },
    { key: 'deposit', href: '/app/deposit', icon: 'down', label: 'Add money' },
    { key: 'withdraw', href: '/app/withdraw', icon: 'up', label: 'Withdraw' },
    { key: 'requests', href: '/app/requests', icon: 'inbox', label: 'Payment requests' },
    { key: 'members', href: '/app/members', icon: 'users', label: 'Members' },
    { key: 'contacts', href: '/app/contacts', icon: 'users', label: 'Contacts' },
    { key: 'chat', href: '/app/chat', icon: 'chat', label: 'Chat' },
    { section: 'Insights' },
    { key: 'limits', href: '/app/limits', icon: 'gauge', label: 'Spending limits' },
    { key: 'budgets', href: '/app/budgets', icon: 'tag', label: 'Budgets' },
    { key: 'analytics', href: '/app/analytics', icon: 'chart', label: 'Analytics' },
    { section: 'Account' },
    { key: 'security', href: '/app/security', icon: 'shield', label: 'Security' },
    { key: 'profile', href: '/app/profile', icon: 'user', label: 'Profile' },
    { key: 'settings', href: '/app/settings', icon: 'settings', label: 'Settings' }
  ];

  function normalizePath() {
    let p = location.pathname.replace(/\/+$/, '');
    return p || '/';
  }

  function navigate(path, opts = {}) {
    if (opts.replace) history.replaceState({}, '', path);
    else history.pushState({}, '', path);
    render();
  }

  document.addEventListener('click', (e) => {
    const link = e.target.closest('a[data-link]');
    if (!link) return;
    if (e.metaKey || e.ctrlKey || e.shiftKey || e.button !== 0) return;
    const href = link.getAttribute('href');
    if (!href || href.startsWith('http') || href.startsWith('mailto:')) return;
    e.preventDefault();
    closeModal();
    if (href.includes('#')) {
      const [target, hash] = href.split('#');
      navigate(target || '/');
      requestAnimationFrame(() => requestAnimationFrame(() => {
        const el = document.getElementById(hash);
        if (el) el.scrollIntoView({ behavior: 'smooth', block: 'start' });
      }));
      return;
    }
    navigate(href);
  });

  window.addEventListener('popstate', () => { closeModal(); render(); });

  // ------------------------------------------------------------------
  // Layout
  // ------------------------------------------------------------------
  function shell(activeKey, title, bodyHtml) {
    const user = state.me ? state.me.user : null;
    const navHtml = NAV.map((item) => {
      if (item.section) return '<div class="nav-section">' + esc(item.section) + '</div>';
      return '<a href="' + item.href + '" data-link class="' + (item.key === activeKey ? 'active' : '') + '">' +
        '<span class="ico">' + icon(item.icon, 18) + '</span>' + esc(item.label) + '</a>';
    }).join('');

    return '<div class="shell" id="shell">' +
      '<aside class="sidebar" id="sidebar">' +
      '<div class="brand" style="padding:20px">' + brandHtml('/app/dashboard', '#fff') + '</div>' +
      '<nav class="nav" aria-label="Main navigation">' + navHtml + '</nav>' +
      '<div class="sidebar-foot">' +
      '<div class="user-chip">' +
      '<span class="avatar">' + esc(initials(user && user.fullName)) + '</span>' +
      '<div class="who"><b>' + esc(user ? user.fullName : 'FinTrack user') + '</b>' +
      '<small>' + esc(user ? user.email : '') + '</small></div></div>' +
      '<button type="button" class="btn btn-ghost btn-sm btn-block" id="logout-btn" style="color:#94a3b8">' +
      icon('logout', 16) + ' Sign out</button>' +
      '</div></aside>' +
      '<div class="main">' +
      '<header class="topbar">' +
      '<button class="icon-btn hamburger" id="menu-btn" type="button" aria-label="Open menu">' + icon('menu', 18) + '</button>' +
      '<div class="page-title">' + esc(title) + '</div>' +
      '<div class="spacer"></div>' +
      '<a class="btn btn-outline btn-sm" href="/app/send" data-link>' + icon('send', 15) + ' Send money</a>' +
      '<a class="btn btn-primary btn-sm" href="/app/deposit" data-link>' + icon('plus', 15) + ' Add money</a>' +
      '</header>' +
      '<main class="content" id="content">' + bodyHtml + '</main>' +
      '</div></div>';
  }

  function brandHtml(href, color) {
    return '<a class="brand" href="' + href + '" data-link style="color:' + (color || 'var(--navy)') + '">' +
      '<span class="brand-mark">F<span>T</span></span> FinTrack</a>';
  }

  function mountShell() {
    const menuBtn = document.getElementById('menu-btn');
    if (menuBtn) menuBtn.addEventListener('click', () => document.getElementById('shell').classList.toggle('nav-open'));
    document.querySelectorAll('#sidebar a').forEach((a) => a.addEventListener('click', () => {
      const s = document.getElementById('shell');
      if (s) s.classList.remove('nav-open');
    }));
    const logout = document.getElementById('logout-btn');
    if (logout) logout.addEventListener('click', signOut);
    const content = document.getElementById('content');
    bindPasswordToggles(content);
    bindCopy(content);
  }

  async function signOut() {
    try { await api('/api/auth/logout', { method: 'POST' }); } catch { /* ignore */ }
    state.me = null;
    toast('info', 'Signed out', 'Your session has ended.');
    navigate('/');
  }

  function skeletons() {
    let html = '<div class="stack">';
    for (let i = 0; i < 3; i++) {
      html += '<div class="card card-pad"><div class="skeleton" style="height:18px;width:35%;margin-bottom:14px"></div>' +
        '<div class="skeleton" style="height:12px;width:85%;margin-bottom:8px"></div>' +
        '<div class="skeleton" style="height:12px;width:65%"></div></div>';
    }
    return html + '</div>';
  }

  function pageHead(title, subtitle, actions) {
    return '<div class="page-head"><div style="display:flex;gap:14px;align-items:flex-start;flex-wrap:wrap">' +
      '<div style="flex:1;min-width:220px"><h1>' + esc(title) + '</h1>' +
      (subtitle ? '<p>' + esc(subtitle) + '</p>' : '') + '</div>' +
      (actions || '') + '</div></div>';
  }

  // ------------------------------------------------------------------
  // Shared components
  // ------------------------------------------------------------------
  function statusBadge(status) {
    const s = String(status || '').toUpperCase();
    let cls = 'badge-muted';
    if (s === 'SUCCESS' || s === 'PAID' || s === 'ACTIVE') cls = 'badge-success';
    else if (s === 'PENDING') cls = 'badge-warning';
    else if (s === 'FAILED' || s === 'REJECTED' || s === 'EXPIRED' || s === 'BLOCKED' || s === 'INACTIVE') cls = 'badge-danger';
    return '<span class="badge ' + cls + '">' + esc(s || 'UNKNOWN') + '</span>';
  }

  function txIcon(tx) {
    if (tx.direction === 'IN') return 'down';
    if (tx.type === 'WITHDRAWAL') return 'up';
    if (tx.type === 'TRANSFER') return 'send';
    if (tx.type === 'DEPOSIT') return 'down';
    return 'list';
  }

  function txRow(tx, link = true) {
    const dir = tx.direction === 'IN' ? 'in' : tx.direction === 'OUT' ? 'out' : 'info';
    const transferTitle = (tx.senderName && tx.receiverName && tx.type === 'TRANSFER')
      ? tx.senderName + ' → ' + tx.receiverName
      : null;
    const label = transferTitle || tx.counterparty || tx.description || tx.typeLabel || 'Transaction';
    const sign = tx.direction === 'IN' ? '+' : tx.direction === 'OUT' ? '−' : '';
    const subParts = [tx.categoryLabel || tx.typeLabel || tx.type || ''];
    if (tx.description && transferTitle) subParts.push(tx.description);
    subParts.push(timeAgo(tx.timestamp));
    const inner =
      '<span class="tx-ico ' + dir + '">' + icon(txIcon(tx), 17) + '</span>' +
      '<span class="tx-main"><b>' + esc(label) + '</b><small>' +
      esc(subParts.filter(Boolean).join(' · ')) + '</small></span>' +
      '<span class="tx-amt"><b class="' + (tx.direction === 'IN' ? 'in' : 'out') + '">' +
      esc(sign + money(tx.amount)) + '</b><small>' + esc(statusText(tx.status)) + '</small></span>';
    if (link) {
      return '<a class="tx" href="/app/transactions/' + encodeURIComponent(tx.transactionId) + '" data-link>' + inner + '</a>';
    }
    return '<div class="tx">' + inner + '</div>';
  }

  function statusText(status) {
    const s = String(status || '').toUpperCase();
    return s.charAt(0) + s.slice(1).toLowerCase();
  }

  function emptyState(iconName, title, message, actionHtml) {
    return '<div class="empty"><div class="ico">' + icon(iconName, 24) + '</div>' +
      '<h3>' + esc(title) + '</h3><p>' + esc(message) + '</p>' +
      (actionHtml ? '<div style="margin-top:16px">' + actionHtml + '</div>' : '') + '</div>';
  }

  function usageBar(percent) {
    const p = Math.max(0, Math.min(100, Number(percent) || 0));
    const cls = p >= 100 ? 'danger' : p >= 80 ? 'warn' : '';
    return '<div class="progress ' + cls + '"><i style="width:' + p + '%"></i></div>';
  }

  // ------------------------------------------------------------------
  // Public pages
  // ------------------------------------------------------------------
  function publicNav() {
    return '<header class="public-nav"><div class="inner">' + brandHtml('/') +
      '<div class="spacer"></div>' +
      '<nav class="nav-links" aria-label="Site">' +
      '<a href="/#features">Features</a><a href="/#security">Security</a></nav>' +
      '<a class="btn btn-ghost btn-sm" href="/login" data-link>Sign in</a>' +
      '<a class="btn btn-primary btn-sm" href="/register" data-link>Open an account</a>' +
      '</div></header>';
  }

  function landingPage() {
    const html =
      publicNav() +
      '<section class="hero">' +
      '<div>' +
      '<span class="eyebrow">' + icon('shield', 14) + ' Secure digital banking</span>' +
      '<h1>Banking that feels <em>effortless</em>.</h1>' +
      '<p class="lead">FinTrack brings your accounts, transfers, payment requests, spending limits and financial analytics into one clean, secure workspace.</p>' +
      '<div class="cta">' +
      '<a class="btn btn-primary" href="/register" data-link>Open an account ' + icon('send', 15) + '</a>' +
      '<a class="btn btn-outline" href="/login" data-link>Sign in</a></div>' +
      '<div class="trust">' +
      '<span>' + icon('lock', 15) + ' PBKDF2 password hashing</span>' +
      '<span>' + icon('shield', 15) + ' Server-side sessions</span>' +
      '<span>' + icon('bank', 15) + ' MySQL-backed ledger</span></div>' +
      '</div>' +
      '<div class="mock" aria-hidden="true">' +
      '<div class="mock-label">Total balance</div>' +
      '<div class="mock-title">Your money, clearly.</div>' +
      '<div class="mock-row"><span class="mock-pill">Account overview</span><span class="mock-pill">INR</span></div>' +
      '<div class="mock-actions">' +
      '<div class="mock-action"><b>+' + '</b>Add money</div>' +
      '<div class="mock-action"><b>↑</b>Withdraw</div>' +
      '<div class="mock-action"><b>→</b>Send</div></div>' +
      '<div class="mock-list">' +
      '<div class="mock-item"><span class="mock-avatar">FT</span><div class="lines"><div class="l1"></div><div class="l2"></div></div><span class="amt"></span></div>' +
      '<div class="mock-item"><span class="mock-avatar">FT</span><div class="lines"><div class="l1"></div><div class="l2"></div></div><span class="amt"></span></div>' +
      '<div class="mock-item"><span class="mock-avatar">FT</span><div class="lines"><div class="l1"></div><div class="l2"></div></div><span class="amt"></span></div>' +
      '</div></div>' +
      '</section>' +

      '<section class="section" id="features"><div class="section-head">' +
      '<h2>Everything you need to run your money</h2>' +
      '<p>One account, one ledger, one place to understand where your money goes.</p></div>' +
      '<div class="feature-grid">' +
      feature('send', 'Instant transfers', 'Send money by account number, email or phone with atomic balance updates.') +
      feature('inbox', 'Payment requests', 'Request money, accept or reject with expiry protection and duplicate-settlement prevention.') +
      feature('gauge', 'Spending limits', 'Set daily, weekly and monthly limits, then watch utilisation in real time.') +
      feature('chart', 'Financial analytics', 'Income, expenses, category breakdowns and a six-month spending trend.') +
      feature('shield', 'Account security', 'PBKDF2 hashing, lockout after failed attempts and HttpOnly session cookies.') +
      feature('wallet', 'Full history', 'Every deposit, withdrawal, transfer and settlement recorded in MySQL.') +
      '</div></section>' +

      '<section class="section" id="security"><div class="card card-pad" style="display:grid;grid-template-columns:1fr 1fr;gap:30px;align-items:center">' +
      '<div><span class="eyebrow">Security first</span>' +
      '<h2 style="font-size:26px;margin:14px 0 10px">Your credentials are never stored in plain text</h2>' +
      '<p style="color:var(--muted);font-size:14px">Passwords are hashed with PBKDF2-HMAC-SHA256 and a unique salt. Sessions live in HttpOnly cookies, and every money movement is validated and authorised on the server.</p></div>' +
      '<div class="points">' +
      '<div class="point" style="color:var(--text)"><span class="tick" style="background:var(--emerald-soft);color:var(--emerald)">' + icon('check', 12) + '</span>Prepared statements everywhere</div>' +
      '<div class="point" style="color:var(--text)"><span class="tick" style="background:var(--emerald-soft);color:var(--emerald)">' + icon('check', 12) + '</span>Ownership checks on every account read</div>' +
      '<div class="point" style="color:var(--text)"><span class="tick" style="background:var(--emerald-soft);color:var(--emerald)">' + icon('check', 12) + '</span>Atomic transactions with row locking</div>' +
      '<div class="point" style="color:var(--text)"><span class="tick" style="background:var(--emerald-soft);color:var(--emerald)">' + icon('check', 12) + '</span>No secrets exposed to the browser</div>' +
      '</div></div></section>' +

      '<section class="section"><div class="card card-pad" style="text-align:center;background:linear-gradient(155deg,#0f172a,#111827 55%,#064e3b);color:#fff;border:0">' +
      '<h2 style="font-size:28px">Ready to take control?</h2>' +
      '<p style="color:#9ca3af;margin:10px auto 22px;max-width:440px">Create your FinTrack account in under a minute. Your data is stored securely in MySQL.</p>' +
      '<a class="btn btn-primary" href="/register" data-link>Open an account</a></div></section>' +

      '<footer class="public-footer"><div class="inner">' +
      '<span>© ' + new Date().getFullYear() + ' FinTrack — Smart Banking &amp; Digital Payment Simulator</span>' +
      '<span>Local demo deployment · Not a licensed financial institution</span>' +
      '</div></footer>';

    return { html, mount() { } };
  }

  function feature(iconName, title, text) {
    return '<div class="feature"><div class="ico">' + icon(iconName, 20) + '</div>' +
      '<h3>' + esc(title) + '</h3><p>' + esc(text) + '</p></div>';
  }

  function authAside() {
    return '<aside class="auth-aside">' +
      '<div>' + brandHtml('/', '#fff') + '</div>' +
      '<div class="quote">' +
      '<h2>Banking built for clarity, not clutter.</h2>' +
      '<p>Track every rupee, move money safely and understand your spending — all in one place.</p>' +
      '<div class="points">' +
      '<div class="point"><span class="tick">' + icon('check', 12) + '</span>Real MySQL-backed balances</div>' +
      '<div class="point"><span class="tick">' + icon('check', 12) + '</span>Atomic transfers and settlements</div>' +
      '<div class="point"><span class="tick">' + icon('check', 12) + '</span>Spending limits and analytics</div>' +
      '</div></div>' +
      '<div style="color:#6b7280;font-size:12px">© ' + new Date().getFullYear() + ' FinTrack</div>' +
      '</aside>';
  }

  function authLayout(cardHtml) {
    return '<div class="auth-wrap">' + authAside() +
      '<main class="auth-main"><div class="auth-card">' + brandHtml('/') + cardHtml + '</div></main></div>';
  }

  function loginPage() {
    const params = new URLSearchParams(location.search);
    const email = params.get('email') || '';
    const registered = params.get('registered') === '1';

    const html = authLayout(
      '<h1>Welcome back</h1>' +
      '<p class="sub">Sign in to your FinTrack account.</p>' +
      (registered ? '<div class="banner banner-ok" style="margin-bottom:16px">' + icon('check', 16) + '<div>Account created. Sign in to continue.</div></div>' : '') +
      '<div class="card-panel">' +
      '<form id="login-form" novalidate>' +
      '<div class="form-error" role="alert"></div>' +
      '<div class="field"><label for="email">Email address</label>' +
      '<input class="input" id="email" name="email" type="email" autocomplete="username" required value="' + esc(email) + '" placeholder="you@example.com"></div>' +
      '<div class="field"><label for="password">Password</label>' +
      '<div class="input-group"><input class="input" id="password" name="password" type="password" autocomplete="current-password" required placeholder="Enter your password">' +
      '<button type="button" class="toggle-visibility" data-toggle-password aria-label="Show password">Show</button></div></div>' +
      '<button class="btn btn-primary btn-block" type="submit">' + icon('lock', 16) + ' Sign in</button>' +
      '</form></div>' +
      '<p class="auth-switch">New to FinTrack? <a href="/register" data-link>Open an account</a></p>'
    );

    return {
      html,
      mount(root) {
        bindPasswordToggles(root);
        bindForm(document.getElementById('login-form'), async (fd) => {
          const emailValue = String(fd.get('email') || '').trim();
          const password = String(fd.get('password') || '');
          if (!emailValue || !password) throw new Error('Email and password are required.');
          const result = await api('/api/auth/login', { method: 'POST', body: { email: emailValue, password } });
          state.me = { user: result.user, account: result.account };
          toast('success', 'Welcome back', 'Signed in as ' + result.user.fullName + '.');
          navigate('/app/dashboard');
        });
      }
    };
  }

  function registerPage() {
    const html = authLayout(
      '<h1>Open your account</h1>' +
      '<p class="sub">Create a FinTrack account in a few seconds.</p>' +
      '<div class="card-panel">' +
      '<form id="register-form" novalidate>' +
      '<div class="form-error" role="alert"></div>' +
      '<div class="field"><label for="fullName">Full name</label>' +
      '<input class="input" id="fullName" name="fullName" type="text" autocomplete="name" required maxlength="100" placeholder="e.g. Aarav Sharma"></div>' +
      '<div class="field"><label for="email">Email address</label>' +
      '<input class="input" id="email" name="email" type="email" autocomplete="email" required placeholder="you@example.com"></div>' +
      '<div class="field"><label for="phone">Phone number <span style="color:var(--muted-2);font-weight:400">(optional)</span></label>' +
      '<input class="input" id="phone" name="phone" type="tel" inputmode="numeric" autocomplete="tel" maxlength="15" placeholder="10-digit mobile number"></div>' +
      '<div class="field"><label for="password">Password</label>' +
      '<div class="input-group"><input class="input" id="password" name="password" type="password" autocomplete="new-password" required minlength="8" placeholder="At least 8 characters" data-strength>' +
      '<button type="button" class="toggle-visibility" data-toggle-password aria-label="Show password">Show</button></div>' +
      '<div class="password-meter" id="pw-meter" aria-hidden="true"><i></i><i></i><i></i><i></i></div>' +
      '<div class="hint">Use at least 8 characters with a mix of letters and numbers.</div></div>' +
      '<div class="field"><label for="confirm">Confirm password</label>' +
      '<input class="input" id="confirm" name="confirm" type="password" autocomplete="new-password" required placeholder="Re-enter your password"></div>' +
      '<div class="field"><label class="checkbox"><input type="checkbox" id="terms" name="terms" required>' +
      '<span>I understand this is a demonstration banking simulator and no real money is involved.</span></label></div>' +
      '<button class="btn btn-primary btn-block" type="submit">' + icon('user', 16) + ' Create account</button>' +
      '</form></div>' +
      '<p class="auth-switch">Already have an account? <a href="/login" data-link>Sign in</a></p>'
    );

    return {
      html,
      mount(root) {
        bindPasswordToggles(root);
        const pw = document.getElementById('password');
        const meter = document.getElementById('pw-meter');
        pw.addEventListener('input', () => {
          const v = pw.value;
          let score = 0;
          if (v.length >= 8) score++;
          if (/[A-Za-z]/.test(v) && /\d/.test(v)) score++;
          if (/[^A-Za-z0-9]/.test(v)) score++;
          if (v.length >= 12) score++;
          const cls = score <= 1 ? 'on-weak' : score === 2 ? 'on-fair' : 'on-good';
          [...meter.children].forEach((bar, i) => {
            bar.className = i < score ? cls : '';
          });
        });

        bindForm(document.getElementById('register-form'), async (fd) => {
          const fullName = String(fd.get('fullName') || '').trim();
          const email = String(fd.get('email') || '').trim();
          const phoneRaw = String(fd.get('phone') || '').trim();
          const password = String(fd.get('password') || '');
          const confirm = String(fd.get('confirm') || '');
          if (fullName.length < 2) throw new Error('Enter your full name.');
          if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) throw new Error('Enter a valid email address.');
          if (phoneRaw && !/^\d{7,15}$/.test(phoneRaw)) throw new Error('Phone number must contain 7 to 15 digits.');
          if (password.length < 8) throw new Error('Password must be at least 8 characters long.');
          if (password !== confirm) throw new Error('Passwords do not match.');
          if (!fd.get('terms')) throw new Error('Please confirm you understand this is a simulator.');

          await api('/api/auth/register', {
            method: 'POST',
            body: { fullName, email, phone: phoneRaw || null, password }
          });
          toast('success', 'Account created', 'Sign in with your new credentials.');
          navigate('/login?registered=1&email=' + encodeURIComponent(email));
        });
      }
    };
  }

  // ------------------------------------------------------------------
  // App pages
  // ------------------------------------------------------------------
  async function dashboardPage() {
    const [analyticsRes, limitsRes, requestsRes, budgetsRes, overviewRes] = await Promise.allSettled([
      api('/api/analytics'),
      api('/api/limits'),
      api('/api/payment-requests'),
      api('/api/budgets'),
      api('/api/overview')
    ]);
    const analytics = analyticsRes.status === 'fulfilled' ? analyticsRes.value : null;
    const limits = limitsRes.status === 'fulfilled' ? limitsRes.value : null;
    const requests = requestsRes.status === 'fulfilled' ? requestsRes.value.requests : [];
    const budgetsData = budgetsRes.status === 'fulfilled' ? budgetsRes.value : null;
    const budgets = budgetsData ? (budgetsData.budgets || []) : [];
    const overview = overviewRes.status === 'fulfilled' ? overviewRes.value : null;

    const user = state.me.user;
    const account = state.me.account;
    const balance = analytics ? analytics.balance : (account ? account.balance : 0);
    const pendingIncoming = requests.filter((r) => r.direction === 'INCOMING' && r.status === 'PENDING' && !r.expired);
    const recent = analytics ? analytics.recent : [];
    const memberChip = overview && overview.totalDemoMembers
      ? '<span class="chip">' + icon('users', 13) + ' ' + esc(overview.totalDemoMembers) + ' demo members</span>'
      : (analytics && analytics.totalMembers
        ? '<span class="chip">' + icon('users', 13) + ' ' + esc(analytics.totalMembers) + ' members</span>'
        : '');

    const limitRows = limits
      ? limits.limits.map((l) =>
        '<div class="limit-row"><div class="limit-top"><b>' + esc(l.label) + '</b>' +
        '<span>' + esc(l.configured ? money(l.spent) + ' of ' + money(l.limitAmount) : 'Not set') + '</span></div>' +
        (l.configured ? usageBar(l.percent) : '<div class="progress"><i style="width:0"></i></div>') +
        (l.warning ? '<div class="limit-meta"><span style="color:var(--warning)">' + esc(l.warning) + '</span><span>' + esc(l.percent) + '%</span></div>' : '') +
        '</div>').join('')
      : '<p style="color:var(--muted);font-size:13px">Limits are unavailable right now.</p>';

    const budgetRows = budgets.length
      ? budgets.slice(0, 4).map((b) =>
        '<div class="limit-row"><div class="limit-top"><b>' + esc(b.categoryLabel) + '</b>' +
        '<span>' + esc(money(b.spent)) + ' of ' + esc(money(b.allocatedAmount)) + '</span></div>' +
        usageBar(b.percent) +
        '<div class="limit-meta"><span>' + esc(b.percent) + '% used</span><span>' +
        (b.percent > 100 ? '<span style="color:var(--danger)">Over budget</span>' : 'Remaining ' + esc(money(b.remaining))) +
        '</span></div></div>').join('')
      : '<p style="color:var(--muted);font-size:13px">No category budgets configured for this month.</p>';

    const topFive = overview && overview.topFiveMembers ? overview.topFiveMembers : [];
    const allOverviewMembers = overview && overview.members ? overview.members : [];

    const overviewStatsHtml = overview
      ? '<div class="card"><div class="card-head"><h2>Banking overview (MySQL verified · SUCCESS only)</h2><div class="spacer"></div>' +
        '<span class="badge badge-info">' + esc(overview.totalDemoMembers) + ' Demo members</span></div>' +
        '<div class="card-body"><div class="stat-grid" style="grid-template-columns:repeat(auto-fit,minmax(180px,1fr))">' +
        stat('Total Deposits', money(overview.totalDeposits), 'pos', 'Demo member credits') +
        stat('Total Withdrawals', money(overview.totalWithdrawals), 'neg', 'Cash & branch debits') +
        stat('Total Available Balance', money(overview.totalAvailableBalance), 'pos', 'Across all ' + esc(overview.totalDemoMembers) + ' demo accounts') +
        stat('Total Successful Tx', num(overview.totalSuccessfulTransactions), '', 'No failed/pending/double-count') +
        stat('Total Demo Members', num(overview.totalDemoMembers), '', 'Active PBKDF2 accounts') +
        '</div></div></div>'
      : '';

    const topFiveHtml = topFive.length
      ? '<div class="card"><div class="card-head"><h2>Top 5 members by balance</h2><div class="spacer"></div>' +
        '<a href="/app/members" data-link style="font-size:13px;font-weight:600">All members</a></div>' +
        '<div class="card-body">' +
        topFive.map((m, idx) =>
          '<div class="limit-row" style="display:flex;align-items:center;gap:12px">' +
          '<span class="avatar">' + esc(String(idx + 1)) + '</span>' +
          '<div style="flex:1;min-width:0"><b style="font-size:13.5px;display:block">' + esc(m.fullName) + '</b>' +
          '<small style="color:var(--muted);font-size:12px" class="mono">' + esc(m.accountNumber) + ' · +' + esc(money(m.deposits)) + ' in / ' + esc(money(m.sent)) + ' sent</small></div>' +
          '<b style="font-size:14px">' + esc(money(m.currentBalance)) + '</b></div>'
        ).join('') + '</div></div>'
      : '';

    const memberSummaryTableHtml = allOverviewMembers.length
      ? '<div class="card"><div class="card-head" style="flex-wrap:wrap;gap:10px"><h2>Demo member financial ledger (' + allOverviewMembers.length + ')</h2><div class="spacer"></div>' +
        '<input class="input" id="ov-member-search" type="search" placeholder="Filter member or account..." style="width:240px;padding:7px 10px" aria-label="Filter member summary"></div>' +
        '<div class="card-body" style="overflow-x:auto"><table class="table" style="width:100%;border-collapse:collapse;font-size:13px">' +
        '<thead><tr style="text-align:left;border-bottom:1px solid var(--border);color:var(--muted)">' +
        '<th style="padding:8px 6px">Member</th><th style="padding:8px 6px">Account</th>' +
        '<th style="padding:8px 6px;text-align:right">Deposits</th><th style="padding:8px 6px;text-align:right">Withdrawals</th>' +
        '<th style="padding:8px 6px;text-align:right">Sent</th><th style="padding:8px 6px;text-align:right">Received</th>' +
        '<th style="padding:8px 6px;text-align:right">Balance</th></tr></thead>' +
        '<tbody id="ov-member-tbody">' + renderOverviewRows(allOverviewMembers) + '</tbody></table></div></div>'
      : '';

    function renderOverviewRows(rows) {
      return rows.map((m) =>
        '<tr style="border-bottom:1px solid var(--border)">' +
        '<td style="padding:8px 6px"><b>' + esc(m.fullName) + '</b><br><small style="color:var(--muted)">' + esc(m.email) + '</small></td>' +
        '<td style="padding:8px 6px" class="mono">' + esc(m.accountNumber) + '</td>' +
        '<td style="padding:8px 6px;text-align:right;color:var(--emerald)">' + esc(money(m.deposits)) + '</td>' +
        '<td style="padding:8px 6px;text-align:right;color:var(--danger)">' + esc(money(m.withdrawals)) + '</td>' +
        '<td style="padding:8px 6px;text-align:right">' + esc(money(m.sent)) + '</td>' +
        '<td style="padding:8px 6px;text-align:right">' + esc(money(m.received)) + '</td>' +
        '<td style="padding:8px 6px;text-align:right"><b>' + esc(money(m.currentBalance)) + '</b></td>' +
        '</tr>').join('');
    }

    const html =
      pageHead(greeting() + ', ' + first(user.fullName) + '.', 'Here is a snapshot of your FinTrack account and verified MySQL banking overview.') +
      '<div class="stack">' +

      overviewStatsHtml +

      '<div class="stat-grid">' +
      stat('Your deposits', money(analytics ? analytics.totalDeposits : 0), 'pos', 'Credited to your account') +
      stat('Your withdrawals', money(analytics ? analytics.totalWithdrawals : 0), 'neg', 'Cash / bank withdrawals') +
      stat('Your transfers', money(analytics ? analytics.totalTransfers : 0), '', 'Sent & received transfers') +
      stat('Your net movement', money(analytics ? analytics.net : 0), analytics && analytics.net >= 0 ? 'pos' : 'neg', (analytics ? analytics.transactionCount : 0) + ' total records') +
      '</div>' +

      '<div class="grid-2">' +
      '<div class="stack">' +

      '<div class="balance-card">' +
      '<div class="label">Available balance</div>' +
      '<div class="amount">' + esc(money(balance)) + '</div>' +
      '<div class="acct">Account ' + esc(account ? account.accountNumber : '—') + '</div>' +
      '<div class="balance-foot">' +
      '<span class="chip">' + icon('shield', 13) + ' ' + esc(account ? (account.status || user.accountStatus) : user.accountStatus) + '</span>' +
      '<span class="chip">' + esc(account ? account.currency : 'INR') + '</span>' +
      '<span class="chip">' + esc(analytics ? analytics.transactionCount : 0) + ' transactions</span>' +
      memberChip +
      '</div></div>' +

      '<div class="card card-pad">' +
      '<div style="display:flex;align-items:center;justify-content:space-between;margin-bottom:14px"><h2 style="font-size:15px">Quick actions</h2></div>' +
      '<div class="quick-grid">' +
      '<a class="quick" href="/app/deposit" data-link><span class="ico">' + icon('down', 19) + '</span>Add money</a>' +
      '<a class="quick" href="/app/withdraw" data-link><span class="ico">' + icon('up', 19) + '</span>Withdraw</a>' +
      '<a class="quick" href="/app/send" data-link><span class="ico">' + icon('send', 19) + '</span>Send money</a>' +
      '<a class="quick" href="/app/requests" data-link><span class="ico">' + icon('inbox', 19) + '</span>Request</a>' +
      '</div></div>' +

      '<div class="card">' +
      '<div class="card-head"><h2>Recent activity</h2><div class="spacer"></div>' +
      '<a href="/app/transactions" data-link style="font-size:13px;font-weight:600">View all</a></div>' +
      '<div class="card-body">' +
      (recent.length
        ? '<div class="tx-list">' + recent.map((t) => txRow(t)).join('') + '</div>'
        : emptyState('list', 'No transactions yet', 'Add money or send a transfer to see activity here.',
          '<a class="btn btn-primary btn-sm" href="/app/deposit" data-link>Add money</a>')) +
      '</div></div>' +

      '</div>' +

      '<div class="stack">' +

      '<div class="card">' +
      '<div class="card-head"><h2>Spending snapshot</h2><div class="spacer"></div>' +
      '<a href="/app/limits" data-link style="font-size:13px;font-weight:600">Manage</a></div>' +
      '<div class="card-body">' + limitRows + '</div></div>' +

      '<div class="card">' +
      '<div class="card-head"><h2>Monthly budgets</h2><div class="spacer"></div>' +
      '<a href="/app/budgets" data-link style="font-size:13px;font-weight:600">Manage</a></div>' +
      '<div class="card-body">' + budgetRows + '</div></div>' +

      '<div class="card">' +
      '<div class="card-head"><h2>Payment requests</h2><div class="spacer"></div>' +
      '<a href="/app/requests" data-link style="font-size:13px;font-weight:600">Open</a></div>' +
      '<div class="card-body">' +
      (pendingIncoming.length
        ? pendingIncoming.slice(0, 3).map((r) =>
          '<div class="limit-row" style="display:flex;align-items:center;gap:12px">' +
          '<span class="tx-ico in" style="width:36px;height:36px">' + icon('inbox', 16) + '</span>' +
          '<div style="flex:1;min-width:0"><b style="font-size:13px;display:block">' + esc(r.counterparty || 'Payment request') + '</b>' +
          '<small style="color:var(--muted);font-size:12px">Requests ' + esc(money(r.amount)) + '</small></div>' +
          '<a class="btn btn-outline btn-sm" href="/app/requests" data-link>Review</a></div>').join('')
        : '<p style="color:var(--muted);font-size:13px">No incoming requests waiting for you.</p>') +
      '</div></div>' +

      topFiveHtml +

      '<div class="card card-pad">' +
      '<div style="display:flex;gap:10px;align-items:flex-start">' +
      '<span class="tx-ico in" style="width:36px;height:36px;flex:none">' + icon('shield', 16) + '</span>' +
      '<div><b style="font-size:13px;display:block">Your session is protected</b>' +
      '<p style="color:var(--muted);font-size:12px;margin-top:3px">Signed in as ' + esc(user.email) + '. Sessions expire after 30 minutes of inactivity.</p></div>' +
      '</div></div>' +

      '</div></div>' + memberSummaryTableHtml + '</div>';

    return {
      html,
      mount(root) {
        bindCopy(root);
        const search = document.getElementById('ov-member-search');
        const tbody = document.getElementById('ov-member-tbody');
        if (search && tbody) {
          search.addEventListener('input', () => {
            const q = search.value.trim().toLowerCase();
            const filtered = allOverviewMembers.filter((m) =>
              !q || [m.fullName, m.email, m.accountNumber].some((v) => String(v || '').toLowerCase().includes(q)));
            tbody.innerHTML = renderOverviewRows(filtered);
          });
        }
      }
    };
  }

  async function accountPage() {
    const data = await api('/api/me');
    state.me = { user: data.user, account: data.account };
    const user = data.user;
    const account = data.account;

    if (!account) {
      return { html: pageHead('Account', 'Your FinTrack account details.') + emptyState('wallet', 'No account found', 'Contact support to provision your account.') };
    }

    const html =
      pageHead('Account', 'Your account details and current balance.', '') +
      '<div class="grid-2">' +
      '<div class="stack">' +
      '<div class="balance-card">' +
      '<div class="label">Available balance</div>' +
      '<div class="amount">' + esc(money(account.balance)) + '</div>' +
      '<div class="acct">Account ' + esc(account.accountNumber) + '</div>' +
      '<div class="balance-foot"><span class="chip">' + esc(account.currency) + '</span>' +
      '<span class="chip">' + icon('shield', 13) + ' ' + esc(account.status || user.accountStatus) + '</span></div>' +
      '</div>' +
      '<div class="card">' +
      '<div class="card-head"><h2>Account information</h2></div>' +
      '<div class="card-body"><dl class="kv">' +
      '<dt>Account holder</dt><dd>' + esc(user.fullName) + '</dd>' +
      '<dt>Account number</dt><dd>' + copyRow(account.accountNumber, 'account number') + '</dd>' +
      '<dt>Currency</dt><dd>' + esc(account.currency) + '</dd>' +
      '<dt>Status</dt><dd>' + statusBadge(account.status || user.accountStatus) + '</dd>' +
      '<dt>Opened</dt><dd>' + esc(dateOnly(account.createdAt)) + '</dd>' +
      '</dl></div></div>' +
      '</div>' +
      '<div class="stack">' +
      '<div class="card"><div class="card-head"><h2>Profile</h2></div><div class="card-body"><dl class="kv">' +
      '<dt>Full name</dt><dd>' + esc(user.fullName) + '</dd>' +
      '<dt>Email</dt><dd>' + esc(user.email) + '</dd>' +
      '<dt>Phone</dt><dd>' + esc(user.phone || 'Not set') + '</dd>' +
      '<dt>Member since</dt><dd>' + esc(dateOnly(user.createdAt)) + '</dd>' +
      '</dl><div style="margin-top:18px"><a class="btn btn-outline btn-sm" href="/app/profile" data-link>Edit profile</a></div></div></div>' +
      '<div class="card"><div class="card-head"><h2>Quick actions</h2></div><div class="card-body">' +
      '<div class="quick-grid" style="grid-template-columns:1fr 1fr">' +
      '<a class="quick" href="/app/send" data-link><span class="ico">' + icon('send', 18) + '</span>Send</a>' +
      '<a class="quick" href="/app/deposit" data-link><span class="ico">' + icon('down', 18) + '</span>Add</a>' +
      '<a class="quick" href="/app/withdraw" data-link><span class="ico">' + icon('up', 18) + '</span>Withdraw</a>' +
      '<a class="quick" href="/app/transactions" data-link><span class="ico">' + icon('list', 18) + '</span>History</a>' +
      '</div></div></div>' +
      '</div></div>';

    return { html, mount(root) { bindCopy(root); } };
  }

  async function depositPage() {
    const depKey = (crypto.randomUUID ? crypto.randomUUID() : 'dep-' + Date.now() + Math.random());
    const html =
      pageHead('Add money', 'Deposit funds into your FinTrack account.') +
      '<div class="grid-2-even">' +
      '<div class="card"><div class="card-head"><h2>Deposit details</h2></div><div class="card-body">' +
      '<form id="deposit-form" novalidate>' +
      '<div class="form-error" role="alert"></div>' +
      '<div class="field"><label for="amount">Amount (INR)</label>' +
      '<input class="input" id="amount" name="amount" type="number" min="1" step="0.01" inputmode="decimal" required placeholder="0.00"></div>' +
      '<div class="field"><label for="method">Deposit method</label>' +
      '<select class="select" id="method" name="method">' +
      '<option value="UPI">UPI</option><option value="DEBIT_CARD">Debit card</option>' +
      '<option value="NET_BANKING">Net banking</option><option value="BANK_BRANCH">Bank branch</option></select></div>' +
      '<button class="btn btn-primary btn-block" type="submit">' + icon('down', 16) + ' Add money</button>' +
      '</form></div></div>' +
      '<div class="card card-pad"><h2 style="font-size:15px;margin-bottom:8px">How deposits work</h2>' +
      '<p style="color:var(--muted);font-size:13px;line-height:1.65">This simulator records a DEPOSIT entry against your account and updates the balance atomically inside MySQL. No external payment provider is contacted and no real money moves.</p>' +
      '<div class="banner banner-info" style="margin-top:16px">' + icon('shield', 16) +
      '<div>Deposits are limited to ₹1,00,00,000 per transaction in this demo.</div></div></div>' +
      '</div>';

    return {
      html,
      mount(root) {
        bindForm(document.getElementById('deposit-form'), async (fd) => {
          const amount = Number(fd.get('amount'));
          if (!(amount > 0)) throw new Error('Enter an amount greater than zero.');
          const result = await api('/api/account/deposit', {
            method: 'POST', body: { amount, method: fd.get('method'), idempotencyKey: depKey }
          });
          if (state.me.account) state.me.account.balance = result.balance;
          toast('success', 'Money added', money(result.amount) + ' credited. New balance ' + money(result.balance) + '.');
          receiptModal(result, 'Deposit successful');
        });
      }
    };
  }

  async function withdrawPage() {
    const html =
      pageHead('Withdraw money', 'Move funds out of your FinTrack account.') +
      '<div class="grid-2-even">' +
      '<div class="card"><div class="card-head"><h2>Withdrawal details</h2></div><div class="card-body">' +
      '<form id="withdraw-form" novalidate>' +
      '<div class="form-error" role="alert"></div>' +
      '<div class="field"><label for="amount">Amount (INR)</label>' +
      '<input class="input" id="amount" name="amount" type="number" min="1" step="0.01" inputmode="decimal" required placeholder="0.00"></div>' +
      '<div class="field"><label for="method">Withdrawal method</label>' +
      '<select class="select" id="method" name="method"><option value="ATM">ATM</option><option value="BANK_BRANCH">Bank branch</option></select></div>' +
      '<div class="field"><label for="password">Confirm with your password</label>' +
      '<div class="input-group"><input class="input" id="password" name="password" type="password" autocomplete="current-password" required placeholder="Enter your password">' +
      '<button type="button" class="toggle-visibility" data-toggle-password aria-label="Show password">Show</button></div>' +
      '<div class="hint">Password confirmation protects against unauthorised withdrawals.</div></div>' +
      '<button class="btn btn-primary btn-block" type="submit">' + icon('up', 16) + ' Withdraw</button>' +
      '</form></div></div>' +
      '<div class="card card-pad"><h2 style="font-size:15px;margin-bottom:8px">Before you withdraw</h2>' +
      '<p style="color:var(--muted);font-size:13px;line-height:1.65">Withdrawals are rejected if the amount exceeds your available balance. The balance check and update happen in one database transaction, so your ledger can never go negative.</p>' +
      '<div class="banner banner-warn" style="margin-top:16px">' + icon('clock', 16) +
      '<div>Current balance: <b>' + esc(money(state.me.account ? state.me.account.balance : 0)) + '</b></div></div></div>' +
      '</div>';

    return {
      html,
      mount(root) {
        bindPasswordToggles(root);
        bindForm(document.getElementById('withdraw-form'), async (fd) => {
          const amount = Number(fd.get('amount'));
          if (!(amount > 0)) throw new Error('Enter an amount greater than zero.');
          const result = await api('/api/account/withdraw', {
            method: 'POST', body: { amount, method: fd.get('method'), password: fd.get('password') }
          });
          if (state.me.account) state.me.account.balance = result.balance;
          toast('success', 'Withdrawal complete', money(result.amount) + ' debited. New balance ' + money(result.balance) + '.');
          receiptModal(result, 'Withdrawal successful');
        });
      }
    };
  }

  async function sendPage() {
    const key = (crypto.randomUUID ? crypto.randomUUID() : String(Date.now()) + Math.random());
    const presetTo = new URLSearchParams(location.search).get('to') || '';
    let members = [];
    try {
      const mData = await api('/api/members');
      members = (mData.members || []).filter((m) => !m.self);
    } catch { /* optional helper */ }
    const pickerHtml = members.length
      ? '<div class="field"><label for="member-picker">Quick select FinTrack member <span style="color:var(--muted-2);font-weight:400">(' + members.length + ' available)</span></label>' +
        '<select class="select" id="member-picker">' +
        '<option value="">— Choose a member or type below —</option>' +
        members.map((m) => '<option value="' + esc(m.accountNumber) + '">' + esc(m.fullName + ' · ' + m.accountNumber + ' · ' + m.email) + '</option>').join('') +
        '</select></div>'
      : '';
    const html =
      pageHead('Send money', 'Transfer funds instantly to another FinTrack account.') +
      '<div class="grid-2-even">' +
      '<div class="card"><div class="card-head"><h2>Transfer details</h2></div><div class="card-body">' +
      '<form id="send-form" novalidate>' +
      '<div class="form-error" role="alert"></div>' +
      pickerHtml +
      '<div class="field" id="recipient-field"><label for="recipient">Recipient</label>' +
      '<input class="input" id="recipient" name="recipient" type="text" required autocomplete="off" spellcheck="false" value="' + esc(presetTo) + '" ' +
      'placeholder="e.g. FT-10001, name@example.com or 9876543210" aria-describedby="recipient-hint recipient-status">' +
      '<div class="hint" id="recipient-hint">Account number, email address or phone number. Display names such as “alex” are not supported.</div>' +
      '<div class="field-note" id="recipient-status" role="status" aria-live="polite"></div></div>' +
      '<div class="field"><label for="amount">Amount (INR)</label>' +
      '<input class="input" id="amount" name="amount" type="number" min="1" step="0.01" inputmode="decimal" required placeholder="0.00"></div>' +
      '<div class="field" id="note-field"><label for="note">Note <span style="color:var(--muted-2);font-weight:400">(optional)</span></label>' +
      '<input class="input" id="note" name="note" type="text" maxlength="120" placeholder="e.g. Rent for November" aria-describedby="note-hint">' +
      '<div class="hint" id="note-hint">Shown on the transaction — it is never used to find the recipient.</div>' +
      '<div class="field-note" id="note-warning" hidden></div></div>' +
      '<div class="field"><label for="password">Confirm with your password</label>' +
      '<div class="input-group"><input class="input" id="password" name="password" type="password" autocomplete="current-password" required placeholder="Enter your password">' +
      '<button type="button" class="toggle-visibility" data-toggle-password aria-label="Show password">Show</button></div></div>' +
      '<button class="btn btn-primary btn-block" type="submit">' + icon('send', 16) + ' Send money</button>' +
      '</form></div></div>' +
      '<div class="card card-pad"><h2 style="font-size:15px;margin-bottom:8px">Safe by design</h2>' +
      '<ul style="margin:0;padding-left:18px;color:var(--muted);font-size:13px;line-height:1.9">' +
      '<li>Both balances are locked and updated in one transaction.</li>' +
      '<li>You cannot send more than your available balance.</li>' +
      '<li>Each submission carries an idempotency key, so retries never double-charge.</li>' +
      '<li>You cannot transfer to your own account.</li></ul>' +
      '<div class="banner banner-info" style="margin-top:16px">' + icon('wallet', 16) +
      '<div>Available: <b>' + esc(money(state.me.account ? state.me.account.balance : 0)) + '</b></div></div></div>' +
      '</div>';

    return {
      html,
      mount(root) {
        bindPasswordToggles(root);

        const form = document.getElementById('send-form');
        const recipientField = document.getElementById('recipient-field');
        const recipientInput = document.getElementById('recipient');
        const recipientStatus = document.getElementById('recipient-status');
        const noteInput = document.getElementById('note');
        const noteWarning = document.getElementById('note-warning');
        const memberPicker = document.getElementById('member-picker');
        if (memberPicker) {
          memberPicker.addEventListener('change', () => {
            if (memberPicker.value) {
              recipientInput.value = memberPicker.value;
              refreshRecipient();
              refreshNoteWarning();
            }
          });
        }

        // Mirrors resolveRecipient() on the server: account number, email or phone.
        function recipientKind(value) {
          const v = String(value || '').trim();
          if (!v) return 'empty';
          if (/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(v)) return 'email';
          if (/^FT-?\d{4,}$/i.test(v) || /^\d{6,}$/.test(v)) return 'account';
          if (/^\+?[\d][\d\s\-()]{5,}$/.test(v)) return 'phone';
          return 'unsupported';
        }

        function showRecipientStatus(text, kind) {
          recipientStatus.textContent = text || '';
          recipientStatus.className = 'field-note' + (text ? ' show ' + kind : '');
        }

        function refreshRecipient() {
          const kind = recipientKind(recipientInput.value);
          recipientField.classList.remove('invalid');
          recipientInput.removeAttribute('aria-invalid');
          if (kind === 'email') showRecipientStatus('Will look up the account by email address.', 'ok');
          else if (kind === 'account') showRecipientStatus('Will look up the account by account number.', 'ok');
          else if (kind === 'phone') showRecipientStatus('Will look up the account by phone number.', 'ok');
          else if (kind === 'unsupported') {
            recipientField.classList.add('invalid');
            recipientInput.setAttribute('aria-invalid', 'true');
            showRecipientStatus('That looks like a display name. Enter the account number, email address or phone number instead.', 'error');
          } else showRecipientStatus('', '');
        }

        function looksLikeContact(value) {
          const v = String(value || '').trim();
          return /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(v) || /^\+?[\d][\d\s\-()]{6,}$/.test(v);
        }

        function refreshNoteWarning() {
          const kind = recipientKind(recipientInput.value);
          const useable = looksLikeContact(noteInput.value) && (kind === 'empty' || kind === 'unsupported');
          if (!useable) {
            noteWarning.hidden = true;
            noteWarning.className = 'field-note';
            noteWarning.textContent = '';
            return;
          }
          noteWarning.hidden = false;
          noteWarning.className = 'field-note show warn';
          noteWarning.textContent = 'The note is not used to find the recipient.';
          const button = document.createElement('button');
          button.type = 'button';
          button.className = 'link-btn';
          button.textContent = 'Use this as the recipient';
          button.addEventListener('click', () => {
            recipientInput.value = noteInput.value.trim();
            noteInput.value = '';
            refreshRecipient();
            refreshNoteWarning();
            recipientInput.focus();
          });
          noteWarning.appendChild(button);
        }

        recipientInput.addEventListener('input', () => {
          refreshRecipient();
          refreshNoteWarning();
        });
        noteInput.addEventListener('input', refreshNoteWarning);
        refreshRecipient();
        refreshNoteWarning();

        bindForm(form, async (fd) => {
          const amount = Number(fd.get('amount'));
          const recipient = String(fd.get('recipient') || '').trim();
          if (!recipient) throw new Error('Enter a recipient.');
          if (recipientKind(recipient) === 'unsupported') {
            throw new Error('Recipient must be an account number, email address or phone number — display names are not supported.');
          }
          if (!(amount > 0)) throw new Error('Enter an amount greater than zero.');
          const result = await api('/api/transfers', {
            method: 'POST',
            body: {
              recipient, amount,
              note: String(fd.get('note') || '').trim() || null,
              password: fd.get('password'),
              idempotencyKey: key
            }
          });
          if (state.me.account) state.me.account.balance = result.balance;
          toast('success', 'Transfer sent', money(result.amount) + ' sent to ' + result.recipientName + '.');
          receiptModal(result, 'Transfer successful');
        }, (ex) => {
          if (ex.status === 404) {
            recipientField.classList.add('invalid');
            recipientInput.setAttribute('aria-invalid', 'true');
            showRecipientStatus('No account matched. Check the account number, email address or phone number.', 'error');
            recipientInput.focus();
          }
        });
      }
    };
  }

  function receiptModal(r, title) {
    const body =
      '<div style="text-align:center;margin-bottom:18px">' +
      '<div style="width:52px;height:52px;border-radius:50%;background:var(--emerald-soft);color:var(--emerald);display:grid;place-items:center;margin:0 auto 12px">' + icon('check', 26) + '</div>' +
      '<div style="font-size:26px;font-weight:800;letter-spacing:-.02em">' + esc(money(r.amount)) + '</div>' +
      '<div style="color:var(--muted);font-size:13px;margin-top:4px">' + esc(r.description || r.type || '') + '</div></div>' +
      '<dl class="kv" style="grid-template-columns:130px 1fr">' +
      '<dt>Reference</dt><dd class="mono">' + esc(r.reference || ('FTX-' + r.transactionId)) + '</dd>' +
      '<dt>Status</dt><dd>' + statusBadge('SUCCESS') + '</dd>' +
      '<dt>New balance</dt><dd>' + esc(money(r.balance)) + '</dd>' +
      (r.recipientName ? '<dt>Recipient</dt><dd>' + esc(r.recipientName) + '</dd>' : '') +
      (r.recipientAccountNumber ? '<dt>Account</dt><dd class="mono">' + esc(r.recipientAccountNumber) + '</dd>' : '') +
      '<dt>Date</dt><dd>' + esc(dateTime(r.timestamp)) + '</dd></dl>' +
      '<div class="banner banner-ok" style="margin-top:16px">' + icon('shield', 15) +
      '<div>Recorded in MySQL. Your balance has been updated.</div></div>' +
      '<div style="display:flex;gap:10px;margin-top:18px">' +
      '<a class="btn btn-outline btn-block" href="/app/transactions" data-link>View history</a>' +
      '<button class="btn btn-primary btn-block" data-modal-close type="button">Done</button></div>';
    openModal({ title, body });
  }

  async function transactionsPage() {
    const data = await api('/api/transactions');
    const all = data.transactions;

    const cats = [...new Set(all.map((t) => t.categoryLabel || t.category).filter(Boolean))].sort();
    const html =
      pageHead('Transactions', 'Every deposit, withdrawal, transfer and settlement on your account.',
        '<div style="display:flex;gap:8px;flex-wrap:wrap">' +
        '<button class="btn btn-outline btn-sm" type="button" id="tx-export-btn">' + icon('down', 15) + ' Export CSV</button>' +
        '<a class="btn btn-primary btn-sm" href="/app/deposit" data-link>' + icon('plus', 15) + ' Add money</a></div>') +
      '<div class="card">' +
      '<div class="card-head" style="flex-wrap:wrap">' +
      '<div class="toolbar" style="margin:0;flex:1">' +
      '<input class="input" id="tx-search" type="search" placeholder="Search member, description, category or reference" aria-label="Search transactions">' +
      '<select class="select" id="tx-filter" aria-label="Filter direction">' +
      '<option value="all">All directions</option><option value="IN">Money in</option><option value="OUT">Money out</option>' +
      '</select>' +
      '<select class="select" id="tx-type" aria-label="Filter type">' +
      '<option value="all">All types</option><option value="DEPOSIT">Deposits</option>' +
      '<option value="EXPENSE">Expenses</option><option value="WITHDRAWAL">Withdrawals</option><option value="TRANSFER">Transfers</option>' +
      '</select>' +
      '<select class="select" id="tx-category" aria-label="Filter category">' +
      '<option value="all">All categories</option>' +
      cats.map((c) => '<option value="' + esc(c) + '">' + esc(c) + '</option>').join('') +
      '</select>' +
      '<select class="select" id="tx-sort" aria-label="Sort transactions">' +
      '<option value="newest">Newest first</option><option value="oldest">Oldest first</option>' +
      '<option value="high">Highest amount</option><option value="low">Lowest amount</option>' +
      '</select></div></div>' +
      '<div class="card-body" id="tx-container"></div></div>';

    return {
      html,
      mount(root) {
        const container = document.getElementById('tx-container');
        const search = document.getElementById('tx-search');
        const filter = document.getElementById('tx-filter');
        const typeSel = document.getElementById('tx-type');
        const catSel = document.getElementById('tx-category');
        const sortSel = document.getElementById('tx-sort');
        let currentRows = [];

        function csvCell(val) {
          let s = String(val == null ? '' : val);
          if (/^[=+\-@\t\r]/.test(s)) s = "'" + s;
          return '"' + s.replace(/"/g, '""') + '"';
        }

        function draw() {
          const q = search.value.trim().toLowerCase();
          const f = filter.value;
          const tp = typeSel.value;
          const cat = catSel.value;
          const sortBy = sortSel.value;
          const rows = all.filter((t) => {
            if (f !== 'all' && t.direction !== f) return false;
            if (tp !== 'all' && t.type !== tp) return false;
            if (cat !== 'all' && (t.categoryLabel || t.category) !== cat) return false;
            if (!q) return true;
            return [t.reference, t.description, t.typeLabel, t.type, t.categoryLabel, t.senderName, t.receiverName, t.counterparty, t.status, t.amount]
              .some((v) => String(v || '').toLowerCase().includes(q));
          });
          rows.sort((a, b) => {
            if (sortBy === 'oldest') return String(a.timestamp || '').localeCompare(String(b.timestamp || ''));
            if (sortBy === 'high') return Number(b.amount || 0) - Number(a.amount || 0);
            if (sortBy === 'low') return Number(a.amount || 0) - Number(b.amount || 0);
            return String(b.timestamp || '').localeCompare(String(a.timestamp || ''));
          });
          currentRows = rows;
          container.innerHTML = rows.length
            ? '<div class="tx-list">' + rows.map((t) => txRow(t)).join('') + '</div>'
            : emptyState('search', 'No matching transactions', 'Try a different search or filter.');
        }
        search.addEventListener('input', draw);
        filter.addEventListener('change', draw);
        typeSel.addEventListener('change', draw);
        catSel.addEventListener('change', draw);
        sortSel.addEventListener('change', draw);
        document.getElementById('tx-export-btn').addEventListener('click', () => {
          const header = ['Reference', 'Date', 'Type', 'Category', 'Direction', 'Sender', 'Receiver', 'Description', 'Status', 'Amount'];
          const lines = [header.map(csvCell).join(',')];
          currentRows.forEach((t) => {
            lines.push([t.reference, t.timestamp, t.type, t.categoryLabel || t.category, t.direction, t.senderName, t.receiverName, t.description, t.status, t.amount].map(csvCell).join(','));
          });
          const blob = new Blob([lines.join('\r\n')], { type: 'text/csv;charset=utf-8' });
          const url = URL.createObjectURL(blob);
          const a = document.createElement('a');
          a.href = url;
          a.download = 'fintrack-transactions.csv';
          document.body.appendChild(a);
          a.click();
          a.remove();
          URL.revokeObjectURL(url);
          toast('success', 'Exported', currentRows.length + ' transaction(s) exported.');
        });
        draw();
      }
    };
  }

  async function transactionDetailPage(id) {
    const data = await api('/api/transactions/' + encodeURIComponent(id));
    const tx = data.transaction;
    const sign = tx.direction === 'IN' ? '+' : tx.direction === 'OUT' ? '−' : '';

    const html =
      '<div style="margin-bottom:14px"><a href="/app/transactions" data-link style="display:inline-flex;align-items:center;gap:6px;font-size:13px;font-weight:600;color:var(--muted)">' +
      icon('arrowLeft', 15) + ' Back to transactions</a></div>' +
      pageHead('Transaction details', 'Reference ' + (tx.reference || tx.transactionId)) +
      '<div class="grid-2-even">' +
      '<div class="card card-pad" style="text-align:center">' +
      '<div class="tx-ico ' + (tx.direction === 'IN' ? 'in' : tx.direction === 'OUT' ? 'out' : 'info') + '" style="width:54px;height:54px;margin:0 auto 14px">' + icon(txIcon(tx), 24) + '</div>' +
      '<div style="font-size:30px;font-weight:800;letter-spacing:-.02em" class="' + (tx.direction === 'IN' ? '' : '') + '">' + esc(sign + money(tx.amount)) + '</div>' +
      '<div style="color:var(--muted);font-size:13px;margin-top:4px">' + esc(tx.typeLabel || tx.type) + '</div>' +
      '<div style="margin-top:12px">' + statusBadge(tx.status) + '</div>' +
      '<p style="color:var(--muted);font-size:13px;margin-top:14px">' + esc(tx.description || 'No description') + '</p></div>' +
      '<div class="card"><div class="card-head"><h2>Details</h2></div><div class="card-body"><dl class="kv">' +
      '<dt>Reference</dt><dd class="mono">' + esc(tx.reference || tx.transactionId) + '</dd>' +
      '<dt>Transaction ID</dt><dd class="mono">' + esc(tx.transactionId) + '</dd>' +
      '<dt>Direction</dt><dd>' + esc(tx.direction === 'IN' ? 'Money in' : tx.direction === 'OUT' ? 'Money out' : '—') + '</dd>' +
      '<dt>Category</dt><dd>' + esc(tx.categoryLabel || '—') + '</dd>' +
      '<dt>Sender</dt><dd>' + esc((tx.senderName || '—') + (tx.senderAccountNumber ? ' (' + tx.senderAccountNumber + ')' : '')) + '</dd>' +
      '<dt>Receiver</dt><dd>' + esc((tx.receiverName || '—') + (tx.receiverAccountNumber ? ' (' + tx.receiverAccountNumber + ')' : '')) + '</dd>' +
      '<dt>Date</dt><dd>' + esc(dateTime(tx.timestamp)) + '</dd>' +
      '</dl></div></div></div>';

    return { html, mount() { } };
  }

  async function requestsPage() {
    const data = await api('/api/payment-requests');
    const requests = data.requests;
    const presetPayer = new URLSearchParams(location.search).get('to') || '';

    const html =
      pageHead('Payment requests', 'Request money from another account, or settle requests sent to you.') +
      '<div class="grid-2">' +
      '<div class="card"><div class="card-head"><h2>Your requests</h2><div class="spacer"></div>' +
      '<span class="badge badge-muted">' + requests.length + ' total</span></div>' +
      '<div class="card-body">' +
      '<div class="tabs" role="tablist">' +
      '<button class="tab active" data-tab="INCOMING" role="tab">Received</button>' +
      '<button class="tab" data-tab="OUTGOING" role="tab">Sent</button>' +
      '<button class="tab" data-tab="ALL" role="tab">All</button></div>' +
      '<div id="req-list"></div></div></div>' +

      '<div class="stack">' +
      '<div class="card"><div class="card-head"><h2>New request</h2></div><div class="card-body">' +
      '<form id="request-form" novalidate><div class="form-error" role="alert"></div>' +
      '<div class="field"><label for="payer">Ask money from</label>' +
      '<input class="input" id="payer" name="payer" type="text" required autocomplete="off" spellcheck="false" value="' + esc(presetPayer) + '" placeholder="Account number, email or phone">' +
      '<div class="hint">Display names are not supported — use the payer’s account number, email address or phone number.</div></div>' +
      '<div class="field"><label for="amount">Amount (INR)</label>' +
      '<input class="input" id="amount" name="amount" type="number" min="1" step="0.01" required placeholder="0.00"></div>' +
      '<button class="btn btn-primary btn-block" type="submit">' + icon('plus', 16) + ' Create request</button>' +
      '<div class="hint" style="margin-top:10px">Requests expire automatically after 7 days.</div></form>' +
      '</div></div>' +
      '<div class="card card-pad"><div style="display:flex;gap:10px;align-items:flex-start">' +
      icon('shield', 18) + '<div><b style="font-size:13px">Protected settlement</b>' +
      '<p style="color:var(--muted);font-size:12px;margin-top:3px">Only the intended payer can accept, and a request can never be settled twice.</p></div></div></div>' +
      '</div></div>';

    return {
      html,
      mount(root) {
        const list = document.getElementById('req-list');
        let tab = 'INCOMING';

        function requestCard(r) {
          const status = (r.status || '').toUpperCase();
          const pending = status === 'PENDING' && !r.expired;
          let actions = '';
          if (pending && r.canAccept) {
            actions = '<button class="btn btn-primary btn-sm" data-accept="' + esc(r.requestId) + '">Accept &amp; pay</button>' +
              '<button class="btn btn-outline btn-sm" data-reject="' + esc(r.requestId) + '">Reject</button>';
          } else if (pending && r.canReject && r.direction === 'OUTGOING') {
            actions = '<button class="btn btn-outline btn-sm" data-reject="' + esc(r.requestId) + '">Cancel request</button>';
          }
          return '<div class="limit-row" style="padding:14px 0">' +
            '<div style="display:flex;align-items:center;gap:12px">' +
            '<span class="tx-ico ' + (r.direction === 'INCOMING' ? 'in' : 'out') + '">' + icon('inbox', 17) + '</span>' +
            '<div style="flex:1;min-width:0"><b style="display:block;font-size:14px">' + esc(r.counterparty || 'Account') + '</b>' +
            '<small style="color:var(--muted);font-size:12px">' + esc(r.counterpartyAccountNumber || '') + ' · ' +
            (r.direction === 'INCOMING' ? 'asks you' : 'you asked') + ' · ' + esc(money(r.amount)) + '</small></div>' +
            '<div style="text-align:right"><b style="display:block;font-size:14px">' + esc(money(r.amount)) + '</b>' +
            '<div style="margin-top:4px">' + (r.expired ? statusBadge('EXPIRED') : statusBadge(r.status)) + '</div></div></div>' +
            '<div style="display:flex;gap:8px;margin-top:10px;align-items:center">' +
            '<span style="font-size:12px;color:var(--muted);flex:1">' +
            (r.expiresAt ? (pending ? 'Expires ' + esc(dateTime(r.expiresAt)) : 'Created ' + esc(dateTime(r.createdAt))) : '') + '</span>' +
            actions + '</div></div>';
        }

        function draw() {
          const rows = requests.filter((r) => tab === 'ALL' || r.direction === tab);
          if (!rows.length) {
            list.innerHTML = emptyState('inbox', 'Nothing here yet',
              tab === 'OUTGOING' ? 'Create a request to ask someone for money.' : 'No requests have been sent to you.');
          } else {
            list.innerHTML = rows.map(requestCard).join('');
          }

          list.querySelectorAll('[data-accept]').forEach((btn) => {
            btn.addEventListener('click', () => {
              const r = requests.find((x) => String(x.requestId) === btn.getAttribute('data-accept'));
              if (!r) return;
              openModal({
                title: 'Accept payment request',
                body: '<div class="banner banner-info" style="margin-bottom:16px">' + icon('inbox', 16) +
                  '<div>You will pay <b>' + esc(money(r.amount)) + '</b> to <b>' + esc(r.counterparty || 'the requester') + '</b>.</div></div>' +
                  '<form novalidate><div class="form-error" role="alert"></div>' +
                  '<div class="field"><label for="confirm-pw">Confirm with your password</label>' +
                  '<div class="input-group"><input class="input" id="confirm-pw" name="password" type="password" autocomplete="current-password" required placeholder="Enter your password">' +
                  '<button type="button" class="toggle-visibility" data-toggle-password aria-label="Show password">Show</button></div></div>' +
                  '<button class="btn btn-primary btn-block" type="submit">Pay ' + esc(money(r.amount)) + '</button></form>',
                onSubmit: async (fd, close) => {
                  const result = await api('/api/payment-requests/' + encodeURIComponent(r.requestId) + '/accept', {
                    method: 'POST',
                    body: { password: fd.get('password'), idempotencyKey: 'req-' + r.requestId }
                  });
                  if (state.me.account) state.me.account.balance = result.balance;
                  close();
                  toast('success', 'Payment sent', money(result.amount) + ' paid to ' + (r.counterparty || 'requester') + '.');
                  render();
                }
              });
              bindPasswordToggles(document.getElementById('modal-root'));
            });
          });

          list.querySelectorAll('[data-reject]').forEach((btn) => {
            btn.addEventListener('click', async () => {
              const id = btn.getAttribute('data-reject');
              const r = requests.find((x) => String(x.requestId) === id);
              const verb = r && r.direction === 'OUTGOING' ? 'cancel' : 'reject';
              if (!confirm('Are you sure you want to ' + verb + ' this payment request?')) return;
              btn.disabled = true;
              try {
                const result = await api('/api/payment-requests/' + encodeURIComponent(id) + '/reject', { method: 'POST' });
                toast('success', 'Request updated', result.message || 'Request updated.');
                render();
              } catch (ex) {
                toast('error', 'Could not update request', ex.message);
                btn.disabled = false;
              }
            });
          });
        }

        root.querySelectorAll('[data-tab]').forEach((tabBtn) => {
          tabBtn.addEventListener('click', () => {
            tab = tabBtn.getAttribute('data-tab');
            root.querySelectorAll('[data-tab]').forEach((b) => b.classList.toggle('active', b === tabBtn));
            draw();
          });
        });

        bindForm(document.getElementById('request-form'), async (fd) => {
          const payer = String(fd.get('payer') || '').trim();
          const amount = Number(fd.get('amount'));
          if (!payer) throw new Error('Enter who you are requesting from.');
          if (!(amount > 0)) throw new Error('Enter an amount greater than zero.');
          const result = await api('/api/payment-requests', { method: 'POST', body: { payer, amount } });
          toast('success', 'Request created', 'Asked ' + result.payerName + ' for ' + money(result.amount) + '.');
          render();
        });

        draw();
      }
    };
  }

  async function limitsPage() {
    const data = await api('/api/limits');
    const byType = {};
    data.limits.forEach((l) => { byType[l.type] = l; });
    const alerts = data.alerts || [];

    const rows = data.limits.map((l) =>
      '<div class="limit-row"><div class="limit-top"><b>' + esc(l.label) + '</b>' +
      '<span>' + esc(l.configured ? money(l.spent) + ' of ' + money(l.limitAmount) : 'Not configured') + '</span></div>' +
      (l.configured ? usageBar(l.percent) : '<div class="progress"><i style="width:0"></i></div>') +
      '<div class="limit-meta"><span>' + (l.configured ? esc(l.percent) + '% used' : 'Set a limit to start tracking') + '</span>' +
      '<span style="display:flex;gap:8px;align-items:center">' +
      (l.warning ? '<span class="badge badge-warning">' + esc(l.warning) + '</span>' : (l.configured ? 'Remaining ' + esc(money(l.remaining)) : '')) +
      (l.configured ? '<button class="link-btn" type="button" data-delete-limit="' + esc(l.type) + '" style="color:var(--danger)">Remove</button>' : '') +
      '</span></div></div>'
    ).join('');

    const alertHtml = alerts.length
      ? alerts.slice(0, 6).map((a) =>
        '<div class="limit-row"><div class="limit-top"><b>' + esc(a.limitType) + ' · ' + esc(a.thresholdPercent) + '%</b>' +
        '<small style="color:var(--muted)">' + esc(timeAgo(a.timestamp)) + '</small></div>' +
        '<p style="font-size:13px;color:var(--muted);margin-top:4px">' + esc(a.message) + '</p></div>').join('')
      : '<p style="color:var(--muted);font-size:13px">No threshold alerts recorded yet.</p>';

    const html =
      pageHead('Spending limits', 'Set daily, weekly and monthly caps and track utilisation.') +
      '<div class="grid-2">' +
      '<div class="stack">' +
      '<div class="card"><div class="card-head"><h2>Current utilisation</h2><div class="spacer"></div>' +
      '<span class="badge badge-info">' + esc(data.currency) + '</span></div><div class="card-body">' + rows + '</div></div>' +
      '<div class="card"><div class="card-head"><h2>Alert history</h2><div class="spacer"></div>' +
      '<span class="badge badge-muted">' + alerts.length + '</span></div><div class="card-body">' + alertHtml + '</div></div>' +
      '</div>' +
      '<div class="card"><div class="card-head"><h2>Update limits</h2></div><div class="card-body">' +
      '<form id="limits-form" novalidate><div class="form-error" role="alert"></div>' +
      limitField('daily', 'Daily limit', byType.DAILY) +
      limitField('weekly', 'Weekly limit', byType.WEEKLY) +
      limitField('monthly', 'Monthly limit', byType.MONTHLY) +
      '<button class="btn btn-primary btn-block" type="submit">' + icon('check', 16) + ' Save limits</button>' +
      '<div class="hint" style="margin-top:10px">Spending is calculated from successful transfers, withdrawals and payments in the current period.</div>' +
      '</form></div></div></div>';

    return {
      html,
      mount(root) {
        root.querySelectorAll('[data-delete-limit]').forEach((btn) => {
          btn.addEventListener('click', async () => {
            const type = btn.getAttribute('data-delete-limit');
            if (!confirm('Remove your ' + type.toLowerCase() + ' spending limit?')) return;
            await api('/api/limits/' + encodeURIComponent(type), { method: 'DELETE' });
            toast('success', 'Limit removed', type + ' spending limit cleared.');
            render();
          });
        });
        bindForm(document.getElementById('limits-form'), async (fd) => {
          const body = {};
          ['daily', 'weekly', 'monthly'].forEach((k) => {
            const raw = String(fd.get(k) || '').trim();
            if (raw !== '') {
              const v = Number(raw);
              if (!(v > 0)) throw new Error('Limits must be greater than zero.');
              body[k] = v;
            }
          });
          if (!Object.keys(body).length) throw new Error('Enter at least one limit.');
          await api('/api/limits', { method: 'PUT', body });
          toast('success', 'Limits saved', 'Your spending limits have been updated.');
          render();
        });
      }
    };
  }

  function limitField(key, label, limit) {
    const value = limit && limit.configured ? Number(limit.limitAmount) : '';
    return '<div class="field"><label for="' + key + '">' + esc(label) + '</label>' +
      '<input class="input" id="' + key + '" name="' + key + '" type="number" min="1" step="0.01" placeholder="0.00" value="' + esc(value) + '"></div>';
  }

  async function analyticsPage() {
    const [insightsRes, overviewRes] = await Promise.allSettled([
      api('/api/insights'),
      api('/api/overview')
    ]);
    const data = insightsRes.status === 'fulfilled' ? insightsRes.value : await api('/api/analytics');
    const overview = overviewRes.status === 'fulfilled' ? overviewRes.value : null;
    const monthly = data.monthly || [];
    const daily = data.daily || [];
    const suggestions = data.suggestions || [];
    const max = Math.max(1, ...monthly.map((m) => Number(m.amount)));
    const maxDaily = Math.max(1, ...daily.map((d) => Number(d.amount)));
    const palette = ['#087f5b', '#3b82f6', '#8b5cf6', '#f59e0b', '#ef4444', '#14b8a6', '#ec4899', '#64748b'];

    const bars = monthly.map((m) => {
      const h = Math.round((Number(m.amount) / max) * 100);
      const d = new Date(m.month + '-01T00:00:00');
      const label = d.toLocaleDateString('en-IN', { month: 'short' });
      return '<div class="col" title="' + esc(m.month) + ': ' + esc(money(m.amount)) + '">' +
        '<div class="bar ' + (Number(m.amount) === 0 ? 'zero' : '') + '" style="height:' + Math.max(3, h) + '%"></div>' +
        '<span class="cap">' + esc(label) + '</span></div>';
    }).join('');

    const dailyBars = daily.map((d) => {
      const h = Math.round((Number(d.amount) / maxDaily) * 100);
      return '<div class="col" title="' + esc(d.day) + ': ' + esc(money(d.amount)) + '">' +
        '<div class="bar ' + (Number(d.amount) === 0 ? 'zero' : '') + '" style="height:' + Math.max(3, h) + '%"></div>' +
        '<span class="cap">' + esc(d.day) + '</span></div>';
    }).join('');

    const cats = (data.categories || []).map((c, i) =>
      '<div class="cat-row"><span class="cat-dot" style="background:' + palette[i % palette.length] + '"></span>' +
      '<span class="cat-name">' + esc(c.category) + '</span>' +
      '<span class="cat-amt">' + esc(money(c.amount)) + '</span></div>').join('');

    const suggestionsHtml = suggestions.length
      ? '<div class="card card-pad"><h2 style="font-size:15px;margin-bottom:8px">Smart insights &amp; spending awareness</h2>' +
        '<ul style="margin:0;padding-left:18px;color:var(--muted);font-size:13px;line-height:1.8">' +
        suggestions.map((s) => '<li>' + esc(s) + '</li>').join('') + '</ul></div>'
      : '';

    const systemOverviewHtml = overview && overview.daily
      ? '<div class="card"><div class="card-head"><h2>System-wide analytics (25 demo accounts · SUCCESS only)</h2><div class="spacer"></div>' +
        '<span class="badge badge-info">' + esc(num(overview.totalSuccessfulTransactions)) + ' tx</span></div>' +
        '<div class="card-body"><dl class="kv">' +
        '<dt>Total demo balance</dt><dd>' + esc(money(overview.totalAvailableBalance)) + '</dd>' +
        '<dt>Total deposits</dt><dd>' + esc(money(overview.totalDeposits)) + '</dd>' +
        '<dt>Total withdrawals</dt><dd>' + esc(money(overview.totalWithdrawals)) + '</dd>' +
        '<dt>Total P2P transfers</dt><dd>' + esc(money(overview.totalTransfers)) + '</dd>' +
        '</dl></div></div>'
      : '';

    const html =
      pageHead('Analytics & insights', 'Understand your income, expenses, budgets, and spending patterns.') +
      '<div class="stack">' +
      '<div class="stat-grid">' +
      stat('Available balance', money(data.balance)) +
      stat('Total income', money(data.income), 'pos', 'Deposits & incoming transfers') +
      stat('Total expenses', money(data.expenses), 'neg', 'Withdrawals & outgoing transfers') +
      stat('Net movement', money(data.net), data.net >= 0 ? 'pos' : 'neg', data.transactionCount + ' transactions') +
      '</div>' +
      suggestionsHtml +
      systemOverviewHtml +
      '<div class="grid-2">' +
      '<div class="card"><div class="card-head"><h2>Monthly spending</h2><div class="spacer"></div><span class="badge badge-muted">Last 6 months</span></div>' +
      '<div class="card-body"><div class="chart">' + bars + '</div></div></div>' +
      '<div class="card"><div class="card-head"><h2>By category</h2></div><div class="card-body">' +
      (cats || emptyState('chart', 'No expenses yet', 'Your category breakdown appears once you spend.')) +
      '</div></div></div>' +
      (daily.length
        ? '<div class="card"><div class="card-head"><h2>Daily spending</h2><div class="spacer"></div><span class="badge badge-muted">Past 7 days</span></div>' +
          '<div class="card-body"><div class="chart">' + dailyBars + '</div></div></div>'
        : '') +
      '<div class="card"><div class="card-head"><h2>Recent activity</h2><div class="spacer"></div>' +
      '<a href="/app/transactions" data-link style="font-size:13px;font-weight:600">View all</a></div><div class="card-body">' +
      (data.recent && data.recent.length
        ? '<div class="tx-list">' + data.recent.map((t) => txRow(t)).join('') + '</div>'
        : emptyState('list', 'No activity', 'Transactions will appear here.')) +
      '</div></div></div>';

    return { html, mount() { } };
  }

  async function budgetsPage() {
    const params = new URLSearchParams(location.search);
    const period = params.get('period') || new Date().toISOString().slice(0, 7);
    const data = await api('/api/budgets?period=' + encodeURIComponent(period));
    const budgets = data.budgets || [];
    const categories = [
      ['FOOD', 'Food & Dining'], ['TRANSPORT', 'Transport & Fuel'], ['SHOPPING', 'Shopping & Retail'],
      ['BILLS', 'Bills & Utilities'], ['EDUCATION', 'Education & Courses'], ['ENTERTAINMENT', 'Entertainment & Movies'],
      ['PERSONAL', 'Personal Care'], ['TRANSFER', 'Fund Transfer'], ['OTHER', 'Other Expenses']
    ];

    const listHtml = budgets.length
      ? budgets.map((b) =>
        '<div class="limit-row"><div class="limit-top"><b>' + esc(b.categoryLabel) + '</b>' +
        '<span>' + esc(money(b.spent)) + ' of ' + esc(money(b.allocatedAmount)) + '</span></div>' +
        usageBar(b.percent) +
        '<div class="limit-meta"><span>' + esc(b.percent) + '% used · Remaining ' + esc(money(b.remaining)) + '</span>' +
        '<button class="link-btn" type="button" data-delete-budget="' + esc(b.budgetId) + '" style="color:var(--danger)">Delete</button>' +
        '</div></div>').join('')
      : emptyState('tag', 'No budgets for ' + data.period, 'Allocate a monthly category budget to track spending.');

    const html =
      pageHead('Category budgets', 'Plan and monitor monthly spending by category (' + data.period + ').') +
      '<div class="grid-2">' +
      '<div class="card"><div class="card-head"><h2>Budgets (' + esc(data.period) + ')</h2><div class="spacer"></div>' +
      '<input class="input" id="budget-period-pick" type="month" value="' + esc(data.period) + '" style="width:auto;padding:6px 10px" aria-label="Budget month"></div>' +
      '<div class="card-body">' + listHtml + '</div></div>' +
      '<div class="card"><div class="card-head"><h2>Set category budget</h2></div><div class="card-body">' +
      '<form id="budget-form" novalidate><div class="form-error" role="alert"></div>' +
      '<div class="field"><label for="b-category">Category</label>' +
      '<select class="select" id="b-category" name="category">' +
      categories.map((c) => '<option value="' + c[0] + '">' + esc(c[1]) + '</option>').join('') +
      '</select></div>' +
      '<div class="field"><label for="b-amount">Monthly allocation (' + esc(data.currency) + ')</label>' +
      '<input class="input" id="b-amount" name="amount" type="number" min="1" step="0.01" required placeholder="0.00"></div>' +
      '<input type="hidden" name="period" value="' + esc(data.period) + '">' +
      '<button class="btn btn-primary btn-block" type="submit">' + icon('check', 16) + ' Save budget</button>' +
      '</form></div></div></div>';

    return {
      html,
      mount(root) {
        const picker = document.getElementById('budget-period-pick');
        if (picker) {
          picker.addEventListener('change', () => {
            if (picker.value) navigate('/app/budgets?period=' + encodeURIComponent(picker.value));
          });
        }
        root.querySelectorAll('[data-delete-budget]').forEach((btn) => {
          btn.addEventListener('click', async () => {
            if (!confirm('Delete this category budget?')) return;
            await api('/api/budgets/' + encodeURIComponent(btn.getAttribute('data-delete-budget')) + '?period=' + encodeURIComponent(data.period), { method: 'DELETE' });
            toast('success', 'Budget deleted', 'Category budget removed.');
            render();
          });
        });
        bindForm(document.getElementById('budget-form'), async (fd) => {
          const amount = Number(fd.get('amount'));
          if (!(amount > 0)) throw new Error('Enter a budget amount greater than zero.');
          await api('/api/budgets', {
            method: 'PUT',
            body: { category: fd.get('category'), amount, period: fd.get('period') }
          });
          toast('success', 'Budget saved', 'Category budget updated in MySQL.');
          render();
        });
      }
    };
  }

  async function membersPage() {
    const data = await api('/api/members');
    const allMembers = data.members || [];

    const html =
      pageHead('FinTrack members directory', 'Search registered members and accounts directly from MySQL.',
        '<div style="display:flex;gap:8px;align-items:center">' +
        '<span class="badge badge-info">' + esc(data.demoMembers) + ' Demo members</span>' +
        '<span class="badge badge-muted">' + esc(data.totalMembers) + ' Total active</span></div>') +
      '<div class="card">' +
      '<div class="card-head" style="flex-wrap:wrap">' +
      '<div class="toolbar" style="margin:0;flex:1">' +
      '<input class="input" id="member-search" type="search" placeholder="Search by member name, account number, email or phone" aria-label="Search members">' +
      '<select class="select" id="member-filter" aria-label="Filter member type">' +
      '<option value="all">All members</option><option value="demo">Demo members only</option><option value="regular">Standard accounts</option>' +
      '</select></div></div>' +
      '<div class="card-body" id="members-list"></div></div>';

    return {
      html,
      mount(root) {
        const list = document.getElementById('members-list');
        const search = document.getElementById('member-search');
        const filter = document.getElementById('member-filter');

        function draw() {
          const q = search.value.trim().toLowerCase();
          const f = filter.value;
          const rows = allMembers.filter((m) => {
            if (f === 'demo' && !m.demoMember) return false;
            if (f === 'regular' && m.demoMember) return false;
            if (!q) return true;
            return [m.fullName, m.accountNumber, m.email, m.phone]
              .some((v) => String(v || '').toLowerCase().includes(q));
          });
          if (!rows.length) {
            list.innerHTML = emptyState('users', 'No matching members', 'Try a different name, email, phone or account number.');
            return;
          }
          list.innerHTML = rows.map((m) =>
            '<div class="limit-row" style="display:flex;align-items:center;gap:12px;flex-wrap:wrap">' +
            '<span class="avatar">' + esc(initials(m.fullName)) + '</span>' +
            '<div style="flex:1;min-width:210px">' +
            '<div style="display:flex;align-items:center;gap:8px;flex-wrap:wrap">' +
            '<b style="font-size:14px">' + esc(m.fullName) + '</b>' +
            (m.demoMember ? '<span class="badge badge-info">DEMO</span>' : '') +
            (m.self ? '<span class="badge badge-success">YOU</span>' : '') +
            '</div>' +
            '<small style="color:var(--muted);font-size:12px;display:block;margin-top:2px">' +
            '<span class="mono">' + esc(m.accountNumber) + '</span> · ' + esc(m.email) +
            (m.phone ? ' · ' + esc(m.phone) : '') +
            '</small></div>' +
            '<div style="display:flex;gap:6px;flex-wrap:wrap">' +
            '<button class="copy-btn" type="button" data-copy="' + esc(m.accountNumber) + '">Copy ID</button>' +
            (!m.self
              ? '<a class="btn btn-primary btn-sm" href="/app/send?to=' + encodeURIComponent(m.accountNumber) + '" data-link>' + icon('send', 14) + ' Send</a>' +
                '<a class="btn btn-outline btn-sm" href="/app/requests?to=' + encodeURIComponent(m.accountNumber) + '" data-link>' + icon('inbox', 14) + ' Request</a>' +
                '<a class="btn btn-ghost btn-sm" href="/app/chat?peer=' + encodeURIComponent(m.userId) + '" data-link>' + icon('chat', 14) + ' Chat</a>'
              : '') +
            '</div></div>').join('');
          bindCopy(list);
        }

        search.addEventListener('input', draw);
        filter.addEventListener('change', draw);
        draw();
      }
    };
  }

  async function contactsPage() {
    const data = await api('/api/contacts');
    const contacts = data.contacts || [];

    const rowsHtml = contacts.length
      ? contacts.map((c) =>
        '<div class="limit-row" style="display:flex;align-items:center;gap:12px;flex-wrap:wrap">' +
        '<span class="avatar" style="background:' + esc(c.avatarColor || '#087F5B') + ';color:#fff">' + esc(initials(c.name)) + '</span>' +
        '<div style="flex:1;min-width:160px"><b style="display:block;font-size:14px">' + esc(c.name) + '</b>' +
        '<small style="color:var(--muted);font-size:12px">' + esc(c.paymentId) + (c.mobileNumber ? ' · ' + esc(c.mobileNumber) : '') + '</small></div>' +
        '<div style="display:flex;gap:8px;flex-wrap:wrap">' +
        '<a class="btn btn-primary btn-sm" href="/app/send?to=' + encodeURIComponent(c.paymentId) + '" data-link>' + icon('send', 14) + ' Send</a>' +
        '<a class="btn btn-outline btn-sm" href="/app/chat?peer=' + encodeURIComponent(c.contactUserId) + '" data-link>' + icon('chat', 14) + ' Chat</a>' +
        '<button class="btn btn-ghost btn-sm" type="button" data-delete-contact="' + esc(c.contactId) + '" style="color:var(--danger)">Remove</button>' +
        '</div></div>').join('')
      : emptyState('users', 'No contacts yet', 'Save trusted FinTrack recipients by account number, email or phone.');

    const html =
      pageHead('Contacts', 'Quickly pay or message saved FinTrack accounts.') +
      '<div class="grid-2">' +
      '<div class="card"><div class="card-head"><h2>Saved contacts</h2><div class="spacer"></div>' +
      '<span class="badge badge-muted">' + contacts.length + '</span></div><div class="card-body">' + rowsHtml + '</div></div>' +
      '<div class="card"><div class="card-head"><h2>Add contact</h2></div><div class="card-body">' +
      '<form id="contact-form" novalidate><div class="form-error" role="alert"></div>' +
      '<div class="field"><label for="c-identifier">Account number, email or phone</label>' +
      '<input class="input" id="c-identifier" name="identifier" required autocomplete="off" placeholder="e.g. FT-10001 or user@example.com"></div>' +
      '<div class="field"><label for="c-name">Nickname <span style="color:var(--muted-2);font-weight:400">(optional)</span></label>' +
      '<input class="input" id="c-name" name="name" maxlength="100" placeholder="Defaults to account holder name"></div>' +
      '<button class="btn btn-primary btn-block" type="submit">' + icon('plus', 16) + ' Save contact</button>' +
      '</form></div></div></div>';

    return {
      html,
      mount(root) {
        root.querySelectorAll('[data-delete-contact]').forEach((btn) => {
          btn.addEventListener('click', async () => {
            if (!confirm('Remove this contact?')) return;
            await api('/api/contacts/' + encodeURIComponent(btn.getAttribute('data-delete-contact')), { method: 'DELETE' });
            toast('success', 'Removed', 'Contact removed.');
            render();
          });
        });
        bindForm(document.getElementById('contact-form'), async (fd) => {
          const identifier = String(fd.get('identifier') || '').trim();
          const name = String(fd.get('name') || '').trim() || null;
          if (!identifier) throw new Error('Enter an account number, email or phone number.');
          await api('/api/contacts', { method: 'POST', body: { identifier, name } });
          toast('success', 'Contact saved', 'Added to your FinTrack contacts.');
          render();
        });
      }
    };
  }

  async function chatPage() {
    const peersData = await api('/api/chat');
    const peers = peersData.peers || [];
    const requestedPeer = new URLSearchParams(location.search).get('peer');
    const activePeerId = (requestedPeer && peers.some((p) => String(p.userId) === requestedPeer))
      ? requestedPeer
      : (peers.length ? String(peers[0].userId) : null);

    let convo = null;
    if (activePeerId) {
      convo = await api('/api/chat/' + encodeURIComponent(activePeerId));
    }

    const peerListHtml = peers.length
      ? '<div class="chat-peer-list">' + peers.map((p) =>
        '<a class="chat-peer ' + (String(p.userId) === activePeerId ? 'active' : '') + '" href="/app/chat?peer=' + encodeURIComponent(p.userId) + '" data-link>' +
        '<span class="avatar">' + esc(initials(p.fullName)) + '</span>' +
        '<div style="min-width:0"><b style="display:block;font-size:13.5px">' + esc(p.fullName) + '</b>' +
        '<small style="color:var(--muted);font-size:12px">' + esc(p.identifier) + '</small></div></a>').join('') + '</div>'
      : emptyState('users', 'No contacts yet', 'Add a contact first to start messaging.',
        '<a class="btn btn-primary btn-sm" href="/app/contacts" data-link>Add contact</a>');

    const messagesHtml = convo
      ? (convo.messages.length
        ? '<div class="chat-stream" id="chat-stream">' + convo.messages.map((m) =>
          '<div class="bubble ' + (m.fromMe ? 'me' : 'them') + '">' +
          '<div>' + esc(m.text) + '</div>' +
          (m.paymentRequest
            ? '<div style="margin-top:8px;padding-top:8px;border-top:1px solid rgba(148,163,184,.35)">' +
              '<b>Payment request: ' + esc(money(m.requestAmount)) + '</b> · ' + statusBadge(m.requestStatus) +
              (m.referenceNumber ? '<div class="mono" style="font-size:11px;margin-top:3px">Ref: ' + esc(m.referenceNumber) + '</div>' : '') +
              (m.canPay || m.canCancel
                ? '<div style="display:flex;gap:6px;margin-top:8px">' +
                  (m.canPay ? '<button class="btn btn-primary btn-sm" type="button" data-chat-pay="' + esc(m.messageId) + '" data-chat-amt="' + esc(m.requestAmount) + '">Pay ' + esc(money(m.requestAmount)) + '</button>' : '') +
                  (m.canCancel ? '<button class="btn btn-outline btn-sm" type="button" data-chat-cancel="' + esc(m.messageId) + '">Cancel</button>' : '') +
                  '</div>'
                : '') +
              '</div>'
            : '') +
          '<div class="bubble-meta">' + esc(shortDateTime(m.timestamp)) + '</div></div>').join('') + '</div>'
        : '<div class="chat-stream">' + emptyState('chat', 'No messages yet', 'Send a message or request payment below.') + '</div>')
      : '';

    const composerHtml = convo
      ? '<form id="chat-form" novalidate><div class="form-error" role="alert"></div>' +
        '<div class="form-row">' +
        '<div class="field" style="margin-bottom:0"><label for="chat-text">Message</label>' +
        '<input class="input" id="chat-text" name="text" required maxlength="500" placeholder="Write a message or payment note..."></div>' +
        '<div class="field" style="margin-bottom:0"><label for="chat-req-amt">Request INR (optional)</label>' +
        '<input class="input" id="chat-req-amt" name="requestAmount" type="number" min="1" step="0.01" placeholder="0.00"></div></div>' +
        '<button class="btn btn-primary" type="submit" style="margin-top:12px">' + icon('send', 15) + ' Send</button></form>'
      : '';

    const html =
      pageHead('Chat & requests', 'Message saved FinTrack contacts and settle in-chat requests in MySQL.') +
      '<div class="chat-shell">' +
      '<div class="card"><div class="card-head"><h2>Contacts</h2></div><div class="card-body">' + peerListHtml + '</div></div>' +
      '<div class="card"><div class="card-head"><h2>' + esc(convo ? convo.peer.fullName : 'Conversation') + '</h2>' +
      (convo ? '<div class="spacer"></div><span style="font-size:12px;color:var(--muted)">' + esc(convo.peer.email) + '</span>' : '') +
      '</div><div class="card-body">' +
      (convo ? messagesHtml + composerHtml : '<p style="color:var(--muted);font-size:13px">Select or add a contact to open a conversation.</p>') +
      '</div></div></div>';

    return {
      html,
      mount(root) {
        const stream = document.getElementById('chat-stream');
        if (stream) stream.scrollTop = stream.scrollHeight;
        if (activePeerId) {
          bindForm(document.getElementById('chat-form'), async (fd) => {
            const text = String(fd.get('text') || '').trim();
            const rawAmt = String(fd.get('requestAmount') || '').trim();
            const requestAmount = rawAmt ? Number(rawAmt) : null;
            if (!text) throw new Error('Enter a message.');
            if (requestAmount !== null && !(requestAmount > 0)) throw new Error('Request amount must be greater than zero.');
            await api('/api/chat/' + encodeURIComponent(activePeerId), {
              method: 'POST', body: { text, requestAmount }
            });
            render();
          });
        }
        root.querySelectorAll('[data-chat-pay]').forEach((btn) => {
          btn.addEventListener('click', () => {
            const id = btn.getAttribute('data-chat-pay');
            const amt = btn.getAttribute('data-chat-amt');
            openModal({
              title: 'Pay chat request',
              body: '<div class="banner banner-info" style="margin-bottom:16px">' + icon('chat', 16) +
                '<div>Confirm payment of <b>' + esc(money(amt)) + '</b>.</div></div>' +
                '<form novalidate><div class="form-error" role="alert"></div>' +
                '<div class="field"><label for="chat-pw">Password</label>' +
                '<div class="input-group"><input class="input" id="chat-pw" name="password" type="password" required placeholder="Enter your password">' +
                '<button type="button" class="toggle-visibility" data-toggle-password aria-label="Show password">Show</button></div></div>' +
                '<button class="btn btn-primary btn-block" type="submit">Pay ' + esc(money(amt)) + '</button></form>',
              onSubmit: async (fd, close) => {
                const res = await api('/api/chat/messages/' + encodeURIComponent(id) + '/pay', {
                  method: 'POST', body: { password: fd.get('password'), idempotencyKey: 'chat-' + id }
                });
                if (state.me.account) state.me.account.balance = res.balance;
                close();
                toast('success', 'Paid', money(res.amount) + ' sent.');
                render();
              }
            });
            bindPasswordToggles(document.getElementById('modal-root'));
          });
        });
        root.querySelectorAll('[data-chat-cancel]').forEach((btn) => {
          btn.addEventListener('click', async () => {
            if (!confirm('Cancel this chat payment request?')) return;
            await api('/api/chat/messages/' + encodeURIComponent(btn.getAttribute('data-chat-cancel')) + '/cancel', { method: 'POST' });
            toast('info', 'Cancelled', 'Chat payment request cancelled.');
            render();
          });
        });
      }
    };
  }

  async function settingsPage() {
    const user = state.me.user;
    const html =
      pageHead('Settings', 'Manage account preferences, security controls and budgets.') +
      '<div class="grid-2">' +
      '<div class="card"><div class="card-head"><h2>Preferences & security</h2></div><div class="card-body"><dl class="kv">' +
      '<dt>Signed in as</dt><dd>' + esc(user.fullName) + ' (' + esc(user.email) + ')</dd>' +
      '<dt>Account status</dt><dd>' + statusBadge(user.accountStatus) + '</dd>' +
      '<dt>Session persistence</dt><dd>MySQL auth_sessions (SHA-256 token hash, 30 min idle)</dd>' +
      '<dt>Password hashing</dt><dd>PBKDF2-HMAC-SHA256 (600,000 iterations)</dd>' +
      '<dt>Database backend</dt><dd>MySQL 8 · fintrack_new</dd>' +
      '</dl></div></div>' +
      '<div class="card"><div class="card-head"><h2>Quick links</h2></div><div class="card-body">' +
      '<div class="stack">' +
      '<a class="btn btn-outline btn-block" href="/app/profile" data-link>' + icon('user', 16) + ' Edit profile & phone</a>' +
      '<a class="btn btn-outline btn-block" href="/app/security" data-link>' + icon('shield', 16) + ' Change password & security</a>' +
      '<a class="btn btn-outline btn-block" href="/app/limits" data-link>' + icon('gauge', 16) + ' Manage spending limits</a>' +
      '<a class="btn btn-outline btn-block" href="/app/budgets" data-link>' + icon('tag', 16) + ' Manage category budgets</a>' +
      '</div></div></div></div>';
    return { html, mount() { } };
  }

  function stat(k, v, cls, d) {
    return '<div class="stat"><div class="k">' + esc(k) + '</div>' +
      '<div class="v ' + (cls || '') + '">' + esc(v) + '</div>' +
      (d ? '<div class="d">' + esc(d) + '</div>' : '') + '</div>';
  }

  async function securityPage() {
    const user = state.me.user;
    const html =
      pageHead('Security', 'Manage your password and review session security.') +
      '<div class="grid-2">' +
      '<div class="card"><div class="card-head"><h2>Change password</h2></div><div class="card-body">' +
      '<form id="password-form" novalidate><div class="form-error" role="alert"></div>' +
      '<div class="field"><label for="currentPassword">Current password</label>' +
      '<input class="input" id="currentPassword" name="currentPassword" type="password" autocomplete="current-password" required></div>' +
      '<div class="field"><label for="newPassword">New password</label>' +
      '<div class="input-group"><input class="input" id="newPassword" name="newPassword" type="password" autocomplete="new-password" minlength="8" required placeholder="At least 8 characters">' +
      '<button type="button" class="toggle-visibility" data-toggle-password aria-label="Show password">Show</button></div></div>' +
      '<div class="field"><label for="confirmPassword">Confirm new password</label>' +
      '<input class="input" id="confirmPassword" name="confirmPassword" type="password" autocomplete="new-password" required></div>' +
      '<button class="btn btn-primary btn-block" type="submit">' + icon('lock', 16) + ' Update password</button>' +
      '<div class="hint" style="margin-top:10px">You will be signed out of this session after changing your password.</div>' +
      '</form></div></div>' +
      '<div class="stack">' +
      '<div class="card"><div class="card-head"><h2>Account status</h2></div><div class="card-body"><dl class="kv">' +
      '<dt>Status</dt><dd>' + statusBadge(user.accountStatus) + '</dd>' +
      '<dt>Email</dt><dd>' + esc(user.email) + '</dd>' +
      '<dt>Password hashing</dt><dd>PBKDF2-HMAC-SHA256</dd>' +
      '<dt>Session</dt><dd>HttpOnly · SameSite=Strict</dd>' +
      '</dl></div></div>' +
      '<div class="card card-pad"><div style="display:flex;gap:10px;align-items:flex-start">' +
      icon('shield', 18) + '<div><b style="font-size:13px">Lockout protection</b>' +
      '<p style="color:var(--muted);font-size:12px;margin-top:3px">After 3 failed sign-in attempts, the account is locked for 5 minutes. Lockout state is stored in MySQL.</p></div></div>' +
      '<button class="btn btn-outline btn-block" type="button" id="signout-all" style="margin-top:16px">' + icon('logout', 16) + ' Sign out of this session</button></div>' +
      '</div></div>';

    return {
      html,
      mount(root) {
        bindPasswordToggles(root);
        bindForm(document.getElementById('password-form'), async (fd) => {
          const current = String(fd.get('currentPassword') || '');
          const next = String(fd.get('newPassword') || '');
          const confirmPw = String(fd.get('confirmPassword') || '');
          if (!current) throw new Error('Enter your current password.');
          if (next.length < 8) throw new Error('New password must be at least 8 characters long.');
          if (next !== confirmPw) throw new Error('New passwords do not match.');
          if (next === current) throw new Error('Choose a password different from your current one.');
          await api('/api/me/password', { method: 'POST', body: { currentPassword: current, newPassword: next } });
          state.me = null;
          toast('success', 'Password updated', 'Please sign in again with your new password.');
          navigate('/login');
        });
        document.getElementById('signout-all').addEventListener('click', signOut);
      }
    };
  }

  async function profilePage() {
    const data = await api('/api/me');
    state.me = { user: data.user, account: data.account };
    const user = data.user;
    const account = data.account;

    const html =
      pageHead('Profile', 'Update your personal details.') +
      '<div class="grid-2">' +
      '<div class="card"><div class="card-head"><h2>Personal information</h2></div><div class="card-body">' +
      '<form id="profile-form" novalidate><div class="form-error" role="alert"></div>' +
      '<div class="field"><label for="fullName">Full name</label>' +
      '<input class="input" id="fullName" name="fullName" required maxlength="100" value="' + esc(user.fullName) + '"></div>' +
      '<div class="field"><label for="email">Email address</label>' +
      '<input class="input" id="email" type="email" value="' + esc(user.email) + '" disabled>' +
      '<div class="hint">Email is the account identifier and cannot be changed here.</div></div>' +
      '<div class="field"><label for="phone">Phone number</label>' +
      '<input class="input" id="phone" name="phone" type="tel" inputmode="numeric" maxlength="15" value="' + esc(user.phone || '') + '" placeholder="10-digit mobile number"></div>' +
      '<button class="btn btn-primary" type="submit">' + icon('check', 16) + ' Save changes</button>' +
      '</form></div></div>' +
      '<div class="stack">' +
      '<div class="card card-pad"><div style="display:flex;align-items:center;gap:14px">' +
      '<span class="avatar" style="width:52px;height:52px;font-size:18px">' + esc(initials(user.fullName)) + '</span>' +
      '<div><b style="font-size:15px;display:block">' + esc(user.fullName) + '</b>' +
      '<span style="color:var(--muted);font-size:13px">' + esc(user.email) + '</span></div></div></div>' +
      '<div class="card"><div class="card-head"><h2>Account</h2></div><div class="card-body">' +
      (account
        ? '<dl class="kv"><dt>Account number</dt><dd class="mono">' + esc(account.accountNumber) + '</dd>' +
          '<dt>Balance</dt><dd>' + esc(money(account.balance)) + '</dd>' +
          '<dt>Status</dt><dd>' + statusBadge(account.status || user.accountStatus) + '</dd></dl>'
        : '<p style="color:var(--muted);font-size:13px">No account provisioned.</p>') +
      '</div></div></div></div>';

    return {
      html,
      mount(root) {
        bindForm(document.getElementById('profile-form'), async (fd) => {
          const fullName = String(fd.get('fullName') || '').trim();
          const phoneRaw = String(fd.get('phone') || '').trim();
          if (fullName.length < 2) throw new Error('Enter your full name.');
          if (phoneRaw && !/^\d{7,15}$/.test(phoneRaw)) throw new Error('Phone number must contain 7 to 15 digits.');
          const result = await api('/api/me', { method: 'PATCH', body: { fullName, phone: phoneRaw || null } });
          state.me = { user: result.user, account: result.account };
          toast('success', 'Profile updated', 'Your details have been saved.');
          render();
        });
      }
    };
  }

  // ------------------------------------------------------------------
  // Route resolution
  // ------------------------------------------------------------------
  const STATIC_ROUTES = {
    '/': () => landingPage(),
    '/login': () => loginPage(),
    '/register': () => registerPage(),
    '/app/dashboard': { title: 'Dashboard', nav: 'dashboard', load: dashboardPage },
    '/app/account': { title: 'Account', nav: 'account', load: accountPage },
    '/app/deposit': { title: 'Add money', nav: 'deposit', load: depositPage },
    '/app/withdraw': { title: 'Withdraw', nav: 'withdraw', load: withdrawPage },
    '/app/send': { title: 'Send money', nav: 'send', load: sendPage },
    '/app/transactions': { title: 'Transactions', nav: 'transactions', load: transactionsPage },
    '/app/requests': { title: 'Payment requests', nav: 'requests', load: requestsPage },
    '/app/members': { title: 'Members directory', nav: 'members', load: membersPage },
    '/app/contacts': { title: 'Contacts', nav: 'contacts', load: contactsPage },
    '/app/chat': { title: 'Chat', nav: 'chat', load: chatPage },
    '/app/limits': { title: 'Spending limits', nav: 'limits', load: limitsPage },
    '/app/budgets': { title: 'Budgets', nav: 'budgets', load: budgetsPage },
    '/app/analytics': { title: 'Analytics', nav: 'analytics', load: analyticsPage },
    '/app/security': { title: 'Security', nav: 'security', load: securityPage },
    '/app/profile': { title: 'Profile', nav: 'profile', load: profilePage },
    '/app/settings': { title: 'Settings', nav: 'settings', load: settingsPage }
  };

  const PUBLIC_PATHS = new Set(['/', '/login', '/register']);

  async function render() {
    const token = ++state.renderToken;
    const path = normalizePath();

    // Authenticated users should not sit on login/register.
    if (state.me && (path === '/login' || path === '/register')) {
      navigate('/app/dashboard', { replace: true });
      return;
    }

    if (!PUBLIC_PATHS.has(path) && !state.me) {
      navigate('/login', { replace: true });
      return;
    }

    if (PUBLIC_PATHS.has(path)) {
      const route = STATIC_ROUTES[path];
      const result = await route();
      if (token !== state.renderToken) return;
      app.innerHTML = result.html;
      window.scrollTo(0, 0);
      if (result.mount) result.mount(app);
      return;
    }

    let route = STATIC_ROUTES[path];
    let detailId = null;
    if (!route && path.startsWith('/app/transactions/')) {
      detailId = path.substring('/app/transactions/'.length);
      route = { title: 'Transaction', nav: 'transactions', load: () => transactionDetailPage(detailId) };
    }
    if (!route) {
      app.innerHTML = shell('', 'Not found',
        '<div class="card card-pad">' + emptyState('search', 'Page not found', 'The page you requested does not exist.',
          '<a class="btn btn-primary btn-sm" href="/app/dashboard" data-link>Go to dashboard</a>') + '</div>');
      mountShell();
      return;
    }

    app.innerHTML = shell(route.nav, route.title, skeletons());
    mountShell();
    window.scrollTo(0, 0);

    let result;
    try {
      result = await route.load();
    } catch (ex) {
      if (token !== state.renderToken) return;
      const content = document.getElementById('content');
      if (content) {
        content.innerHTML = '<div class="card card-pad">' +
          '<div class="banner banner-danger" style="margin-bottom:16px">' + icon('x', 16) +
          '<div>' + esc(ex.message) + '</div></div>' +
          '<button class="btn btn-outline btn-sm" type="button" id="retry-btn">Retry</button></div>';
        const retry = document.getElementById('retry-btn');
        if (retry) retry.addEventListener('click', render);
      }
      return;
    }
    if (token !== state.renderToken) return;
    const content = document.getElementById('content');
    if (content) content.innerHTML = result.html;
    if (result.mount) result.mount(content || app);
  }

  // ------------------------------------------------------------------
  // Boot
  // ------------------------------------------------------------------
  async function boot() {
    app.innerHTML =
      '<div style="min-height:100vh;display:grid;place-items:center;background:var(--bg)">' +
      '<div style="text-align:center">' +
      '<div class="brand-mark" style="width:46px;height:46px;font-size:17px;margin:0 auto 14px">F<span>T</span></div>' +
      '<div style="font-weight:700;color:var(--navy);margin-bottom:10px">FinTrack</div>' +
      '<span class="spinner dark" role="status" aria-label="Loading"></span></div></div>';

    await Promise.allSettled([
      api('/api/health').then((h) => { state.health = h; })
    ]);
    try {
      const session = await api('/api/session');
      state.me = session.authenticated ? { user: session.user, account: session.account } : null;
    } catch {
      state.me = null;
    }
    state.ready = true;
    render();
  }

  boot();
})();
