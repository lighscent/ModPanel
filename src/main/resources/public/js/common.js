/* Shared helpers for every panel page: API fetch, live socket, UI class strings. */

export const PAGE_TITLES = {
  dashboard: 'Dashboard',
  players: 'Players',
  users: 'Users',
  whitelist: 'IP Whitelist'
};

export const ui = {
  statsGrid: 'grid grid-cols-1 gap-3 sm:grid-cols-2 xl:grid-cols-3',
  statCard: 'rounded-lg border p-4',
  statLabel: 'flex items-center justify-between gap-2 text-xs font-medium text-muted',
  statValue: 'stat-value mt-3 text-2xl font-semibold tracking-tight tabular-nums text-ink',
  statText: 'stat-value mt-3 text-2xl font-semibold leading-tight tracking-tight text-ink [overflow-wrap:anywhere]',
  statSub: 'mt-1 text-xs text-dim',
  teal: 'border-sky-500/30 bg-sky-500/10',
  green: 'border-emerald-500/30 bg-emerald-500/10',
  amber: 'border-amber-500/30 bg-amber-500/10',
  red: 'border-red-500/30 bg-red-500/10',
  blue: 'border-violet-500/30 bg-violet-500/10',
  tableWrap: 'overflow-hidden rounded-lg border border-line bg-panel max-[1024px]:overflow-x-auto',
  table: 'w-full border-collapse max-[1024px]:min-w-[520px]',
  th: 'h-10 border-b border-line px-3 text-left align-middle text-xs font-medium text-dim',
  td: 'border-b border-line px-3 py-2.5 align-middle text-[13.5px]',
  row: 'hover:bg-white/[0.03]',
  rowLink: 'cursor-pointer hover:bg-white/[0.04]',
  ping: 'inline-flex items-center rounded-md border border-line px-1.5 py-0.5 text-[11px] font-medium tabular-nums',
  pingGood: 'border-emerald-500/25 bg-emerald-500/10 text-emerald-300',
  pingWarn: 'border-amber-500/25 bg-amber-500/10 text-amber-300',
  pingBad: 'border-red-500/25 bg-red-500/10 text-red-300',
  empty: 'rounded-lg border border-dashed border-line bg-white/[0.02] p-6 text-center text-sm text-dim',
  back: 'mb-4 inline-flex h-8 items-center gap-2 rounded-md border border-line px-3 text-xs font-medium text-dim transition-colors hover:bg-white/5 hover:text-ink',
  userCard: 'flex items-center justify-between gap-4 rounded-lg border border-line bg-panel px-4 py-3 transition-colors hover:border-[#3f3f46]',
  badge: 'inline-flex items-center rounded-md border border-line px-1.5 py-0.5 text-[11px] font-medium',
  badgeAdmin: 'border-red-500/25 bg-red-500/10 text-red-300',
  badgeMod: 'border-emerald-500/25 bg-emerald-500/10 text-emerald-300',
  badgeOff: 'border-line bg-white/5 text-dim',
  card: 'rounded-lg border border-line bg-panel',
  detailGrid: 'grid grid-cols-1 gap-x-8 sm:grid-cols-2',
  detailRow: 'flex items-center justify-between gap-4 border-b border-line py-2 text-[13.5px] last:border-b-0',
  detailLabel: 'text-dim',
  detailValue: 'text-right font-medium text-ink',
  invRow: 'flex gap-1',
  invSlot: 'relative flex size-[45px] shrink-0 items-center justify-center rounded-sm border border-line bg-raised transition-colors hover:border-white/40',
  invImg: 'h-[62%] w-[62%] object-contain [image-rendering:pixelated]',
  itemCount: 'absolute bottom-0 right-0.5 text-[10px] font-bold text-white [text-shadow:1px_1px_1px_rgba(0,0,0,.85)]',
  effect: 'mr-1 mt-1 inline-flex items-center rounded-md border border-line bg-white/5 px-1.5 py-0.5 text-[11px] text-dim'
};

let itemIconsBase = '/items';

/** Optional CDN base for item icons, from web-server.item-icons-url. */
export async function loadItemIconsUrl() {
  try {
    const res = await fetch('/api/config');
    if (!res.ok) return;
    const config = await res.json();
    const configured = String(config.itemIconsUrl || '').trim().replace(/\/+$/, '');
    if (configured) itemIconsBase = configured;
  } catch (e) {
    // Keep the local /items fallback.
  }
}

export function itemIconUrl(type) {
  return `${itemIconsBase}/${String(type).toLowerCase()}.png`;
}

export function escapeHtml(str) {
  if (!str) return '';
  return String(str).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
}

export function setTitle(page, detail) {
  const label = PAGE_TITLES[page] || 'Dashboard';
  document.title = detail ? `ModPanel - ${detail} | ${label}` : `ModPanel - ${label}`;
}

export async function apiFetch(url, options = {}) {
  const res = await fetch(url, { ...options, headers: { 'Content-Type': 'application/json', ...options.headers } });
  if (res.status === 401) { window.location.href = '/login'; }
  if (!res.ok && res.headers.get('content-type')?.includes('json')) {
    const err = await res.json();
    throw new Error(err.error || 'Request failed');
  }
  if (!res.ok) throw new Error('Request failed');
  return res;
}

export async function logout() {
  try { await fetch('/api/auth/logout', { method: 'POST' }); } catch (e) {}
  window.location.href = '/login';
}

export function playerUrl(name) {
  return '/players/' + encodeURIComponent(name);
}

/* Inline handlers in the pages (logout button) need a global. */
window.logout = logout;

/* ========== QUICK SEARCH (sidebar) ========== */
document.addEventListener('keydown', (event) => {
  if (!(event.ctrlKey || event.metaKey) || event.key.toLowerCase() !== 'k') return;
  const input = document.querySelector('[data-quick-search]');
  if (input && input.offsetParent !== null) {
    event.preventDefault();
    input.focus();
    input.select();
  }
});

document.addEventListener('input', (event) => {
  const input = event.target.closest('[data-quick-search]');
  if (!input) return;
  const query = input.value.trim().toLowerCase();
  document.querySelectorAll('aside a[data-nav]').forEach((link) => {
    link.classList.toggle('hidden', query.length > 0 && !link.textContent.toLowerCase().includes(query));
  });
});

/* ========== SESSION ========== */
let sessionUsername = null;

function avatarInitial(name) {
  return (name || '?').trim().charAt(0).toUpperCase() || '?';
}

export async function loadSessionUser() {
  try {
    const r = await fetch('/api/auth/session');
    if (!r.ok) { window.location.href = '/login'; return; }
    const me = await r.json();
    sessionUsername = me.username || 'Unknown';
    applySessionUser();
  } catch (e) {
    window.location.href = '/login';
  }
}

/** Re-applies the cached username/avatar after an AJAX body swap. */
export function applySessionUser() {
  const el = document.getElementById('usernameDisplay');
  if (el && sessionUsername) el.textContent = sessionUsername;
  const avatar = document.querySelector('[data-avatar]');
  if (avatar) avatar.textContent = avatarInitial(sessionUsername);
}

/* ========== SHELL FOOTER ========== */
const FOOTER_LINKS = [
  { label: 'GitHub', icon: 'fa-brands fa-github', href: 'https://github.com/lighscent/ModPanel' },
  { label: 'Modrinth', icon: 'fa-solid fa-cube', href: 'https://modrinth.com/plugin/modpanel' },
  { label: 'Discord', icon: 'fa-brands fa-discord', href: 'https://discord.gg/YmA88jc7GF' }
];

/** Fills the [data-footer] placeholder of the current page (once per body swap). */
export function mountFooter() {
  const placeholder = document.querySelector('[data-footer]');
  if (!placeholder) return;
  const links = FOOTER_LINKS.map((l) =>
    `<a class="inline-flex items-center gap-1.5 transition-colors hover:text-ink" href="${l.href}" target="_blank" rel="noopener noreferrer"><i class="${l.icon} text-[12px]"></i> ${l.label}</a>`
  ).join('');
  placeholder.outerHTML = `<footer class="flex h-10 shrink-0 items-center justify-between border-t border-line px-4 text-xs text-muted sm:px-6">
      <span>ModPanel</span>
      <div class="flex items-center gap-4">${links}</div>
    </footer>`;
}

/* ========== LIVE (WebSocket) ========== */
let liveSocket = null;
let liveConnected = false;
let liveRetryMs = 1000;
let liveHandlers = {};

export function liveBadgeHtml() {
  const cls = liveConnected ? 'border-emerald-500/25 bg-emerald-500/10 text-emerald-300' : 'border-line bg-white/5 text-dim';
  const label = liveConnected ? 'Live' : 'Reconnecting…';
  return `<span id="liveBadge" class="${ui.badge} ${cls}"><span class="mr-1 size-1.5 rounded-full bg-current"></span>${label}</span>`;
}

export function refreshLiveBadge() {
  const el = document.getElementById('liveBadge');
  if (el) el.outerHTML = liveBadgeHtml();
}

/**
 * handlers: { onPlayers(players, maxPlayers), onInventory(playerName) }
 * (a plain function is still accepted for onPlayers). null stops the callbacks.
 */
export function initLive(handlers) {
  liveHandlers = typeof handlers === 'function' ? { onPlayers: handlers } : (handlers || {});
  if (liveHandlers.onPlayers || liveHandlers.onInventory) connectLive();
}

function connectLive() {
  if (liveSocket && (liveSocket.readyState === WebSocket.OPEN || liveSocket.readyState === WebSocket.CONNECTING)) return;
  let ws;
  try {
    const proto = location.protocol === 'https:' ? 'wss://' : 'ws://';
    ws = new WebSocket(proto + location.host + '/api/live');
  } catch (e) {
    scheduleLiveReconnect();
    return;
  }
  liveSocket = ws;
  ws.onopen = () => { liveConnected = true; liveRetryMs = 1000; refreshLiveBadge(); };
  ws.onmessage = (event) => {
    let msg;
    try { msg = JSON.parse(event.data); } catch (e) { return; }
    if (!msg) return;
    if (msg.type === 'players' && Array.isArray(msg.players)) {
      if (liveHandlers.onPlayers) liveHandlers.onPlayers(msg.players, msg.maxPlayers);
    } else if (msg.type === 'inventory') {
      if (liveHandlers.onInventory) liveHandlers.onInventory(msg.player);
    }
  };
  ws.onclose = () => {
    if (liveSocket !== ws) return;
    liveSocket = null;
    liveConnected = false;
    refreshLiveBadge();
    scheduleLiveReconnect();
  };
  ws.onerror = () => { try { ws.close(); } catch (ignored) {} };
}

function scheduleLiveReconnect() {
  const delay = liveRetryMs;
  liveRetryMs = Math.min(liveRetryMs * 2, 15000);
  setTimeout(() => { liveSocket = null; connectLive(); }, delay);
}
