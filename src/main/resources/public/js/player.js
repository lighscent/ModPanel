import { ui, escapeHtml, apiFetch, setTitle, initLive, loadItemIconsUrl, itemIconUrl } from './common.js';

const ARMOR_ORDER = ['helmet', 'chestplate', 'leggings', 'boots'];
const ARMOR_LABELS = { helmet: 'Helmet', chestplate: 'Chestplate', leggings: 'Leggings', boots: 'Boots' };

let watchedName = null;
let refreshTimer = null;
let renderedUuid = null;

function detailPlayerName() {
  const match = location.pathname.match(/^\/players\/([^/]+)$/);
  return match ? decodeURIComponent(match[1]) : null;
}

function stripColors(text) {
  return String(text || '').replace(/[§&][0-9a-fk-or]/gi, '');
}

function prettyName(type) {
  return String(type || '').toLowerCase().replace(/_/g, ' ');
}

function slotMarkup(item, key, label) {
  return `<div data-slot="${key}" data-label="${escapeHtml(label)}" class="${ui.invSlot}" title="${escapeHtml(label)}"></div>`;
}

function slotInner(item) {
  const name = item.displayName ? stripColors(item.displayName) : prettyName(item.type);
  const count = item.amount > 1 ? `<span class="${ui.itemCount}">${item.amount}</span>` : '';
  const local = `/items/${item.type.toLowerCase()}.png`;
  return `<img class="${ui.invImg}" src="${escapeHtml(itemIconUrl(item.type))}" data-fallback="${escapeHtml(local)}" alt="${escapeHtml(name)}"
      onerror="if(this.dataset.fallback){this.src=this.dataset.fallback;this.dataset.fallback=''}else{this.style.display='none';this.nextElementSibling.style.display='flex'}" />
    <i class="fas fa-cube text-[15px] text-muted" style="display:none"></i>${count}`;
}

function slotSignature(item) {
  return item && item.type ? [item.type, item.amount, item.displayName || ''].join('|') : '';
}

/** Updates slots without rebuilding the DOM: no flicker. */
function updateSlots(p) {
  const items = new Map();
  (p.inventory || []).forEach((s) => items.set(String(s.slot), s));
  (p.armor || []).forEach((piece) => items.set('armor-' + piece.slot, piece));
  items.set('offhand', p.offhand);

  document.querySelectorAll('#player-detail [data-slot]').forEach((el) => {
    const item = items.get(el.dataset.slot);
    const signature = slotSignature(item);
    if (el.dataset.sig === signature) return;
    el.dataset.sig = signature;
    el.innerHTML = signature ? slotInner(item) : '';
    el.title = signature
      ? (item.displayName ? stripColors(item.displayName) : prettyName(item.type))
      : el.dataset.label;
  });
}

function slotRow(start) {
  return `<div class="${ui.invRow}">${Array.from({ length: 9 }, (_, col) => {
    const slot = start + col;
    return slotMarkup(null, String(slot), 'Slot ' + slot);
  }).join('')}</div>`;
}

function inventoryMarkup() {
  const armor = ARMOR_ORDER.map((slot) =>
    slotMarkup(null, 'armor-' + slot, ARMOR_LABELS[slot])
  ).join('');

  return `
    <div class="${ui.card} w-full overflow-hidden" data-inventory>
      <div class="border-b border-line px-4 py-3">
        <h2 class="text-sm font-semibold tracking-tight">Inventory</h2>
      </div>
      <div class="max-w-full overflow-x-auto p-4">
        <div class="flex items-start gap-4">
          <div class="flex shrink-0 flex-col gap-1">
            <div class="mb-1 text-[9.5px] font-semibold uppercase tracking-wider text-muted">Armor</div>
            ${armor}
            <div class="mb-1 mt-3 text-[9.5px] font-semibold uppercase tracking-wider text-muted">Offhand</div>
            ${slotMarkup(null, 'offhand', 'Offhand')}
          </div>
          <div class="shrink-0">
            <div class="mb-1 text-[9.5px] font-semibold uppercase tracking-wider text-muted">Inventory</div>
            <div class="flex flex-col gap-2">${slotRow(9)}${slotRow(18)}${slotRow(27)}</div>
            <div class="mb-1 mt-3 text-[9.5px] font-semibold uppercase tracking-wider text-muted">Hotbar</div>
            ${slotRow(0)}
          </div>
        </div>
      </div>
    </div>`;
}

function detailValue(label, field, copyTitle) {
  const copy = copyTitle
    ? `<button type="button" data-copy-for="${field}" title="${copyTitle}"
         class="grid size-6 shrink-0 place-items-center rounded text-muted transition-colors hover:bg-white/5 hover:text-ink">
         <i class="far fa-copy text-[11px]"></i></button>`
    : '';
  return `<div class="${ui.detailRow}">
    <span class="${ui.detailLabel}">${label}</span>
    <span class="flex min-w-0 items-center justify-end gap-1">
      <span class="${ui.detailValue}" data-field="${field}"></span>${copy}
    </span>
  </div>`;
}

async function copyText(text) {
  if (navigator.clipboard && window.isSecureContext) {
    await navigator.clipboard.writeText(text);
    return;
  }
  const area = document.createElement('textarea');
  area.value = text;
  area.style.position = 'fixed';
  area.style.opacity = '0';
  document.body.appendChild(area);
  area.select();
  document.execCommand('copy');
  area.remove();
}

function flashCopied(button) {
  const icon = button.querySelector('i');
  if (!icon) return;
  const original = icon.className;
  icon.className = 'fas fa-check text-[11px] text-emerald-300';
  setTimeout(() => { icon.className = original; }, 1200);
}

document.addEventListener('click', async (event) => {
  const button = event.target.closest('[data-copy-for]');
  if (!button) return;
  const field = button.getAttribute('data-copy-for');
  const el = document.querySelector(`#player-detail [data-field="${field}"]`);
  if (!el) return;
  let text = el.textContent.trim();
  if (field === 'coords') {
    // Command that teleports the sender to the player's coordinates.
    const parts = text.split(',').map((part) => part.trim()).filter(Boolean);
    if (parts.length !== 3) return;
    text = '/tp ' + parts.join(' ');
  }
  if (!text) return;
  try {
    await copyText(text);
    flashCopied(button);
  } catch (e) { /* clipboard denied: nothing to do */ }
});

function renderShell() {
  const container = document.getElementById('player-detail');
  container.innerHTML = `
    <a class="${ui.back}" href="/players"><i class="fas fa-arrow-left text-xs"></i> Back to players</a>
    <div class="mb-6">
      <h1 class="text-[28px] font-semibold tracking-tight" data-field="displayName"></h1>
      <p class="mt-1 text-sm text-dim">Profile, status and live inventory.</p>
    </div>
    <div class="grid gap-4 xl:grid-cols-[540px_minmax(0,1fr)] xl:items-start">
      <div class="order-2 xl:order-1">${inventoryMarkup()}</div>
      <div class="order-1 flex min-w-0 flex-col gap-4 xl:order-2">
        <div class="${ui.card} overflow-hidden">
          <div class="border-b border-line px-4 py-3">
            <h2 class="text-sm font-semibold tracking-tight">Profile</h2>
          </div>
          <div class="flex flex-col gap-5 p-4 sm:flex-row sm:items-start">
            <div class="flex shrink-0 flex-col items-center">
              <div class="flex h-[180px] w-[96px] items-end justify-center overflow-hidden rounded-md border border-line bg-raised">
                <img data-skin src="" alt="Player skin" class="h-full w-full object-contain"
                     referrerpolicy="no-referrer" onerror="this.style.display='none'" />
              </div>
              <div class="mt-1 text-[11px] uppercase tracking-wider text-muted">Skin</div>
            </div>
            <div class="min-w-0 flex-1">
              <div class="${ui.detailGrid}">
                ${detailValue('UUID', 'uuid', 'Copy UUID')}
                ${detailValue('IP', 'ip', 'Copy IP')}
                ${detailValue('World', 'world')}
                ${detailValue('Coords', 'coords', 'Copy /tp command')}
                ${detailValue('Health', 'health')}
                ${detailValue('Food', 'food')}
                ${detailValue('Ping', 'ping')}
                ${detailValue('Game Mode', 'gamemode')}
                ${detailValue('Level', 'level')}
                ${detailValue('Locale', 'locale')}
              </div>
            </div>
          </div>
        </div>
        <div class="${ui.card} overflow-hidden">
          <div class="border-b border-line px-4 py-3">
            <h2 class="text-sm font-semibold tracking-tight">Status</h2>
          </div>
          <div class="p-4" data-field="effects"></div>
        </div>
      </div>
    </div>`;
}

function applyValues(p) {
  const set = (field, value) => {
    const el = document.querySelector(`#player-detail [data-field="${field}"]`);
    if (el) el.textContent = value;
  };
  set('displayName', p.displayName || p.name);
  set('uuid', p.uuid);
  set('ip', p.ip);
  set('world', p.world);
  set('coords', `${Math.round(p.x)}, ${Math.round(p.y)}, ${Math.round(p.z)}`);
  set('health', `${p.health} / ${p.maxHealth}`);
  set('food', `${p.food} / 20`);
  set('gamemode', p.gamemode);
  set('level', p.level);
  set('locale', p.locale);

  const pingClass = p.ping > 150 ? ui.pingBad : p.ping > 80 ? ui.pingWarn : ui.pingGood;
  const ping = document.querySelector('#player-detail [data-field="ping"]');
  if (ping) {
    const html = `<span class="${ui.ping} ${pingClass}">${p.ping}ms</span>`;
    if (ping.innerHTML !== html) ping.innerHTML = html;
  }

  const effects = (p.potionEffects || [])
    .map((e) => `<span class="${ui.effect}">${escapeHtml(e.type)} ${e.amplifier + 1} (${e.duration}s)</span>`)
    .join('');
  const effectsEl = document.querySelector('#player-detail [data-field="effects"]');
  if (effectsEl) {
    const html = effects || '<div class="mt-2 text-[12px] text-dim">No active effects</div>';
    if (effectsEl.innerHTML !== html) effectsEl.innerHTML = html;
  }

  const skin = document.querySelector('#player-detail [data-skin]');
  if (skin) {
    const url = 'https://mc-heads.net/body/' + encodeURIComponent(p.uuid) + '/180';
    if (skin.getAttribute('src') !== url) skin.setAttribute('src', url);
  }
}

function renderPlayerDetail(p) {
  if (renderedUuid !== p.uuid || !document.querySelector('#player-detail [data-inventory]')) {
    renderedUuid = p.uuid;
    renderShell();
  }
  applyValues(p);
  updateSlots(p);
}

function renderPlayerError(name, message) {
  renderedUuid = null;
  document.getElementById('player-detail').innerHTML = `
    <a class="${ui.back}" href="/players"><i class="fas fa-arrow-left"></i> Back to Players</a>
    <div class="text-[22px] font-semibold tracking-tight"><i class="fas fa-triangle-exclamation"></i>${name ? 'Player not found' : 'Error'}</div>
    <div class="${ui.empty}">${message}</div>`;
}

async function loadPlayer() {
  const name = detailPlayerName();
  if (!name) {
    renderPlayerError(null, 'No player name in the URL.');
    return;
  }
  setTitle('players', name);
  try {
    const listRes = await apiFetch('/api/players');
    const players = await listRes.json();
    const player = Array.isArray(players)
      ? players.find((p) => p.name.toLowerCase() === name.toLowerCase())
      : null;
    if (!player) {
      renderPlayerError(name, `No online player named ${escapeHtml(name)}.`);
      return;
    }
    const res = await apiFetch('/api/players/detail?uuid=' + encodeURIComponent(player.uuid));
    const detail = await res.json();
    if (!detail || !detail.name) throw new Error('Invalid response');
    setTitle('players', detail.displayName || detail.name);
    renderPlayerDetail(detail);
  } catch (e) {
    renderPlayerError(name, 'Failed to load player: ' + escapeHtml(e.message));
  }
}

export async function init() {
  await loadItemIconsUrl();
  watchedName = detailPlayerName();
  initLive({
    onInventory: (changed) => {
      if (!watchedName || !changed) return;
      if (changed.toLowerCase() !== watchedName.toLowerCase()) return;
      if (refreshTimer) clearTimeout(refreshTimer);
      refreshTimer = setTimeout(loadPlayer, 250);
    }
  });
  await loadPlayer();
  return () => {
    if (refreshTimer) clearTimeout(refreshTimer);
    renderedUuid = null;
  };
}
