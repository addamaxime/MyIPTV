/*
 * myIPTV pour Mac — lecteur Xtream Codes dans Safari, servi en local (http://localhost).
 * Mêmes écrans que l'application TV (app/src/main/java/com/myiptv/tv/ui) : un écran à la fois, Retour revient au précédent.
 * Tout reste dans ce navigateur (localStorage) : identifiants, favoris, groupes, historique, positions.
 * Direct et replay : HLS (.m3u8) lu nativement par Safari (son Dolby compris). Films / séries : fichier direct.
 */
'use strict';

const PAGE = 200;            // éléments affichés par tranche (défilement infini)
const RECENTS_MAX = 30;
const COUNTDOWN_S = 10;
const STORE = {
  cfg: 'myiptv.cfg', favs: 'myiptv.favs', pos: 'myiptv.pos',
  recents: 'myiptv.recents', groups: 'myiptv.groups', sort: 'myiptv.sort', lang: 'myiptv.lang',
  rules: 'myiptv.rules', startFav: 'myiptv.startfav',
};

const $ = (sel) => document.querySelector(sel);

const state = {
  cfg: null,              // { server, username, password }
  catalog: {},            // type -> { categories, items, byCat, byKey }
  sort: 'RATING_DESC',    // tri des films et séries (clé de SORTS)
  lang: { audio: 'fr', subtitles: 'auto' },   // langue préférée ('' : défaut de la vidéo) ; sous-titres : 'auto', 'off' ou langue
  favs: new Map(),        // clé -> élément
  positions: {},          // clé -> { t, d, at, meta? }
  recents: [],            // chaînes regardées, la plus récente d'abord
  groups: {},             // 'type:catId' -> { fav, order, hidden, name }
  rules: [],              // mots-clés : masque les groupes dont le nom en contient un
  startOnFavorite: false, // ouvrir le premier groupe favori au démarrage
  // Lecteur
  playlist: [],
  index: 0,
  current: null,
  saveTimer: 0,
  next: null,             // épisode suivant : { series, episodes, episode, label }
  countdownTimer: 0,
};

// ---------------------------------------------------------------------------
// Stockage local (try/catch : navigation privée ou stockage refusé)
// ---------------------------------------------------------------------------

function load(key, fallback) {
  try { const v = localStorage.getItem(key); return v ? JSON.parse(v) : fallback; } catch { return fallback; }
}
function save(key, value) {
  try { localStorage.setItem(key, JSON.stringify(value)); } catch { /* stockage indisponible */ }
}

// ---------------------------------------------------------------------------
// Outils
// ---------------------------------------------------------------------------

const esc = (s) => String(s ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const norm = (s) => String(s ?? '').normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase().replace(/\s+/g, ' ').trim();
const matches = (it, q) => q.split(' ').every((w) => it.norm.includes(w));

function b64(text) {
  // Titres EPG Xtream encodés en base64 (UTF-8).
  try { return decodeURIComponent(escape(atob(text))); } catch { return text; }
}
const hhmm = (ms) => new Date(ms).toLocaleTimeString('fr-FR', { hour: '2-digit', minute: '2-digit' });
function duration(s) {
  s = Math.floor(s); const h = Math.floor(s / 3600), m = Math.floor((s % 3600) / 60), r = s % 60;
  return h ? `${h}:${String(m).padStart(2, '0')}:${String(r).padStart(2, '0')}` : `${m}:${String(r).padStart(2, '0')}`;
}
function dayLabel(ms) {
  const d = new Date(ms), today = new Date(), yesterday = new Date(Date.now() - 86400000);
  const same = (a, b) => a.toDateString() === b.toDateString();
  if (same(d, today)) return "Aujourd'hui";
  if (same(d, yesterday)) return 'Hier';
  const s = d.toLocaleDateString('fr-FR', { weekday: 'long', day: 'numeric', month: 'long' });
  return s.charAt(0).toUpperCase() + s.slice(1);
}
/** Note avec une décimale (« 6.652 » → « ★ 6,7 ») ; vide si absente ou à zéro. */
function ratingLabel(rating) {
  const n = Number(String(rating ?? '').replace(',', '.'));
  if (Number.isNaN(n)) return `★ ${rating}`;
  return n > 0 ? `★ ${n.toLocaleString('fr-FR', { maximumFractionDigits: 1 })}` : '';
}
const pct = (p) => (p && p.d ? p.t / p.d : 0);
const inProgress = (p) => pct(p) > 0.01 && pct(p) < 0.95;
/** Position assez avancée pour proposer « Reprendre » (et effectivement y revenir). */
const canResume = (p) => !!p && p.t > 30 && inProgress(p);

let toastTimer = 0;
function toast(message) {
  const el = $('#toast');
  el.textContent = message; el.hidden = false;
  clearTimeout(toastTimer); toastTimer = setTimeout(() => { el.hidden = true; }, 3500);
}

// ---------------------------------------------------------------------------
// API Xtream
// ---------------------------------------------------------------------------

function normalizeServer(raw) {
  let v = String(raw).trim().replace(/\s/g, '');
  if (!/^https?:\/\//i.test(v)) v = 'http://' + v;
  const url = new URL(v);
  const path = url.pathname.replace(/\/[^/]*\.php$/i, '').replace(/\/+$/, '');
  return url.origin + path;
}

async function api(action, params = {}, cfg = state.cfg, signal = undefined) {
  const q = new URLSearchParams({ username: cfg.username, password: cfg.password, ...params });
  if (action) q.set('action', action);
  const res = await fetch(`${cfg.server}/player_api.php?${q}`, { cache: 'no-store', signal });
  if (!res.ok) throw new Error(res.status === 401 || res.status === 403 ? 'Identifiants refusés.' : `Erreur du serveur (HTTP ${res.status}).`);
  return res.json();
}

function creds() {
  return { u: encodeURIComponent(state.cfg.username), p: encodeURIComponent(state.cfg.password), s: state.cfg.server };
}

function streamUrl(item) {
  const { u, p, s } = creds();
  switch (item.type) {
    case 'live': return `${s}/live/${u}/${p}/${item.id}.m3u8`;
    case 'vod': return `${s}/movie/${u}/${p}/${item.id}.${item.ext || 'mp4'}`;
    case 'episode': return `${s}/series/${u}/${p}/${item.id}.${item.ext || 'mp4'}`;
    case 'catchup': return `${s}/timeshift/${u}/${p}/${item.minutes}/${item.start}/${item.channelId}.m3u8`;
    default: return '';
  }
}

const ACTIONS = {
  live: ['get_live_categories', 'get_live_streams'],
  vod: ['get_vod_categories', 'get_vod_streams'],
  series: ['get_series_categories', 'get_series'],
};

/** Charge (une fois) catégories + contenus d'un type et les indexe. */
const catalogLoads = {};    // type -> requête en cours (évite de télécharger deux fois la playlist)

function catalog(type) {
  if (state.catalog[type]) return Promise.resolve(state.catalog[type]);
  if (!catalogLoads[type]) {
    const loading = fetchCatalog(type).finally(() => { if (catalogLoads[type] === loading) delete catalogLoads[type]; });
    catalogLoads[type] = loading;
  }
  return catalogLoads[type];
}

/** Changement de compte : oublie les playlists chargées et celles encore en cours de chargement. */
function resetCatalog() {
  state.catalog = {};
  epgCache.clear();
  for (const type of Object.keys(catalogLoads)) delete catalogLoads[type];
}

async function fetchCatalog(type) {
  const cfg = state.cfg;      // compte au lancement : s'il change entre-temps, la réponse n'est pas gardée
  const [catAction, itemsAction] = ACTIONS[type];
  const [cats, raw] = await Promise.all([api(catAction, {}, cfg), api(itemsAction, {}, cfg)]);
  const items = (Array.isArray(raw) ? raw : []).map((it) => toItem(type, it));
  const byCat = new Map();
  for (const it of items) {
    if (!byCat.has(it.cat)) byCat.set(it.cat, []);
    byCat.get(it.cat).push(it);
  }
  const categories = (Array.isArray(cats) ? cats : [])
    .map((c) => ({ type, id: String(c.category_id), name: c.category_name, count: byCat.get(String(c.category_id))?.length || 0 }))
    .filter((c) => c.count > 0);
  // Comme l'application TV : un titre sans groupe connu reste accessible dans un groupe de secours.
  const known = new Set(categories.map((c) => c.id));
  for (const [id, list] of byCat) {
    if (!known.has(id)) categories.push({ type, id, name: ['', 'null', 'undefined'].includes(id) ? 'Sans catégorie' : `Autres (${id})`, count: list.length });
  }
  const data = { categories, items, byCat, byKey: new Map(items.map((it) => [it.key, it])) };
  if (state.cfg === cfg) state.catalog[type] = data;
  return data;
}

function toItem(type, it) {
  const id = String(type === 'series' ? it.series_id : it.stream_id);
  return {
    key: `${type}:${id}`,
    type,
    id,
    name: it.name || '',
    norm: norm(it.name),
    icon: type === 'series' ? it.cover : it.stream_icon,
    cat: String(it.category_id),
    num: it.num,
    ext: it.container_extension,
    archive: type === 'live' && String(it.tv_archive) === '1',
    rating: it.rating,
    score: Number(String(it.rating ?? '').replace(',', '.')) || 0,
  };
}

// ---------------------------------------------------------------------------
// Groupes : favoris, masqués, renommés, règles de masquage
// ---------------------------------------------------------------------------

const TYPE_LABEL = { live: 'TV en direct', vod: 'Films', series: 'Séries' };
const UNIT = { live: 'chaînes', vod: 'films', series: 'séries' };
const groupKey = (c) => `${c.type}:${c.id}`;
const groupPref = (c) => state.groups[groupKey(c)] || {};
const groupName = (c) => groupPref(c).name || c.name || '';
const hidingRule = (c) => state.rules.find((k) => norm(c.name).includes(norm(k)));
const isHidden = (c) => !!groupPref(c).hidden || !!hidingRule(c);

function setGroup(c, patch) {
  const key = groupKey(c);
  const next = { ...(state.groups[key] || {}), ...patch };
  if (!next.fav && !next.hidden && !next.name) delete state.groups[key]; else state.groups[key] = next;
  save(STORE.groups, state.groups);
}

/** Retire un réglage ('fav', 'hidden') de tous les groupes. */
function dropGroupFlag(flag) {
  for (const [key, g] of Object.entries(state.groups)) {
    delete g[flag];
    if (!g.fav && !g.hidden && !g.name) delete state.groups[key];
  }
  save(STORE.groups, state.groups);
}

const visibleGroups = (type) => (state.catalog[type]?.categories || []).filter((c) => !isHidden(c));
const favoriteGroups = (type) => visibleGroups(type).filter((c) => groupPref(c).fav)
  .sort((a, b) => (groupPref(a).order || 0) - (groupPref(b).order || 0));
const toggleGroupFav = (c) => { const on = !groupPref(c).fav; setGroup(c, { fav: on, order: on ? Date.now() : 0 }); };

function moveGroup(c, delta) {
  const list = favoriteGroups(c.type);
  const from = list.findIndex((x) => x.id === c.id), to = from + delta;
  if (from < 0 || to < 0 || to >= list.length) return;
  [list[from], list[to]] = [list[to], list[from]];
  list.forEach((x, i) => setGroup(x, { order: i + 1 }));
}

/** Menu d'un groupe : bouton « ⋮ » ou clic droit. */
function groupMenu(c) {
  const pref = groupPref(c);
  const then = (fn) => () => { fn(); refresh(); };
  openOptions(groupName(c), [
    [pref.fav ? 'Retirer des favoris' : 'Ajouter aux favoris', then(() => toggleGroupFav(c))],
    pref.fav && ['Monter dans les favoris', then(() => moveGroup(c, -1))],
    pref.fav && ['Descendre dans les favoris', then(() => moveGroup(c, 1))],
    ['Renommer', () => openTextInput({
      title: `Renommer « ${c.name} »`, value: groupName(c), placeholder: c.name, confirm: 'Renommer',
      onConfirm: then2((name) => setGroup(c, { name: name.trim() && name.trim() !== c.name ? name.trim() : undefined })),
    })],
    pref.name && ["Rétablir le nom d'origine", then(() => setGroup(c, { name: undefined }))],
    ['Masquer ce groupe', then(() => { setGroup(c, { hidden: true }); toast('Groupe masqué : Réglages → Groupes masqués pour le réafficher.'); })],
  ], { subtitle: `${c.count} éléments` });
}
const then2 = (fn) => (value) => { fn(value); refresh(); };

// ---------------------------------------------------------------------------
// Favoris, récents, progression
// ---------------------------------------------------------------------------

function toggleFav(item) {
  if (state.favs.has(item.key)) state.favs.delete(item.key); else state.favs.set(item.key, item);
  save(STORE.favs, [...state.favs.values()]);
}

function addRecent(item) {
  state.recents = [item, ...state.recents.filter((r) => r.key !== item.key)].slice(0, RECENTS_MAX);
  save(STORE.recents, state.recents);
}

function removeRecent(item) {
  state.recents = state.recents.filter((r) => r.key !== item.key);
  save(STORE.recents, state.recents);
}

/** Films et épisodes en cours ; une série n'apparaît qu'une fois (dernier épisode regardé). */
function continueEntries(types) {
  const seen = new Set();
  return Object.entries(state.positions).filter(([, p]) => canResume(p)).sort((a, b) => b[1].at - a[1].at).flatMap(([key, p]) => {
    if (key.startsWith('vod:')) {
      const item = state.catalog.vod?.byKey.get(key);
      return types.includes('vod') && item ? [{ key, item, p }] : [];
    }
    const m = p.meta;
    if (!m || !types.includes('series') || seen.has(m.seriesKey)) return [];
    seen.add(m.seriesKey);
    const item = state.catalog.series?.byKey.get(m.seriesKey) || { key: m.seriesKey, id: m.seriesId, name: m.seriesName, icon: m.seriesIcon, type: 'series' };
    return [{ key, item, p, episodeId: key.slice(3) }];
  }).slice(0, 20);
}

/** Efface la progression ; pour une série, celle de tous ses épisodes. */
function forget(key) {
  const seriesKey = state.positions[key]?.meta?.seriesKey;
  for (const [k, v] of Object.entries(state.positions)) {
    if (k === key || (seriesKey && v.meta?.seriesKey === seriesKey)) delete state.positions[k];
  }
  save(STORE.pos, state.positions);
}

// ---------------------------------------------------------------------------
// Éléments d'interface (équivalents de ui/components)
// ---------------------------------------------------------------------------

// Actions des éléments affichés, par couche ; une couche est vidée quand elle est redessinée.
const layers = { screen: new Map(), player: new Map(), overlay: new Map(), dialog: new Map() };
let uid = 0;
/** Attributs d'un élément sélectionnable. menu : clic droit ; k : clé pour y revenir ; first : sélection initiale. */
function on(layer, click, { menu, k, first } = {}) {
  const id = `${layer}:${++uid}`;
  layers[layer].set(id, { click, menu });
  return `role="button" tabindex="0" data-h="${id}"${k ? ` data-k="${esc(k)}"` : ''}${first ? ' data-first' : ''}`;
}
const actionsOf = (el) => layers[el.dataset.h.split(':')[0]].get(el.dataset.h);

const PATHS = {
  back: 'M20 11H7.83l5.59-5.59L12 4l-8 8 8 8 1.41-1.41L7.83 13H20v-2z',
  list: 'M3 13h2v-2H3v2zm0 4h2v-2H3v2zm0-8h2V7H3v2zm4 4h14v-2H7v2zm0 4h14v-2H7v2zM7 7v2h14V7H7z',
  play: 'M8 5v14l11-7z',
  pause: 'M6 19h4V5H6v14zm8-14v14h4V5h-4z',
  search: 'M15.5 14h-.79l-.28-.27C15.41 12.59 16 11.11 16 9.5 16 5.91 13.09 3 9.5 3S3 5.91 3 9.5 5.91 16 9.5 16c1.61 0 3.09-.59 4.23-1.57l.27.28v.79l5 4.99L20.49 19l-4.99-5zm-6 0C7.01 14 5 11.99 5 9.5S7.01 5 9.5 5 14 7.01 14 9.5 11.99 14 9.5 14z',
  star: 'M12 17.27L18.18 21l-1.64-7.03L22 9.24l-7.19-.61L12 2 9.19 8.63 2 9.24l5.46 4.73L5.82 21z',
  settings: 'M19.14 12.94c.04-.3.06-.61.06-.94 0-.32-.02-.64-.07-.94l2.03-1.58c.18-.14.23-.41.12-.61l-1.92-3.32c-.12-.22-.37-.29-.59-.22l-2.39.96c-.5-.38-1.03-.7-1.62-.94l-.36-2.54c-.04-.24-.24-.41-.48-.41h-3.84c-.24 0-.43.17-.47.41l-.36 2.54c-.59.24-1.13.57-1.62.94l-2.39-.96c-.22-.08-.47 0-.59.22L2.74 8.87c-.12.21-.08.47.12.61l2.03 1.58c-.05.3-.09.63-.09.94s.02.64.07.94l-2.03 1.58c-.18.14-.23.41-.12.61l1.92 3.32c.12.22.37.29.59.22l2.39-.96c.5.38 1.03.7 1.62.94l.36 2.54c.05.24.24.41.48.41h3.84c.24 0 .44-.17.47-.41l.36-2.54c.59-.24 1.13-.56 1.62-.94l2.39.96c.22.08.47 0 .59-.22l1.92-3.32c.12-.22.07-.47-.12-.61l-2.01-1.58zM12 15.6c-1.98 0-3.6-1.62-3.6-3.6s1.62-3.6 3.6-3.6 3.6 1.62 3.6 3.6-1.62 3.6-3.6 3.6z',
  more: 'M12 8c1.1 0 2-.9 2-2s-.9-2-2-2-2 .9-2 2 .9 2 2 2zm0 2c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zm0 6c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2z',
  restart: 'M17.65 6.35C16.2 4.9 14.21 4 12 4c-4.42 0-7.99 3.58-7.99 8s3.57 8 7.99 8c3.73 0 6.84-2.55 7.73-6h-2.08c-.82 2.33-3.04 4-5.65 4-3.31 0-6-2.69-6-6s2.69-6 6-6c1.66 0 3.14.69 4.22 1.78L13 11h7V4l-2.35 2.35z',
  trash: 'M6 19c0 1.1.9 2 2 2h8c1.1 0 2-.9 2-2V7H6v12zM19 4h-3.5l-1-1h-5l-1 1H5v2h14V4z',
  add: 'M19 13h-6v6h-2v-6H5v-2h6V5h2v6h6v2z',
  up: 'M7.41 15.41L12 10.83l4.59 4.58L18 14l-6-6-6 6z',
  down: 'M7.41 8.59L12 13.17l4.59-4.58L18 10l-6 6-6-6z',
  full: 'M7 14H5v5h5v-2H7v-3zm-2-4h2V7h3V5H5v5zm12 7h-3v2h5v-5h-2v3zM14 5v2h3v3h2V5h-5z',
};
const icon = (name, cls = '') => `<svg class="icon ${cls}" viewBox="0 0 24 24" aria-hidden="true"><path d="${PATHS[name]}"/></svg>`;
const favIcon = (yes) => (yes ? icon('star', 'fav') : '');
const spinner = '<div class="center"><div class="spinner"></div></div>';
const bar = (fraction, width) => `<div class="bar" style="width:${width}"><i style="width:${Math.min(100, Math.max(0, fraction * 100))}%"></i></div>`;
const img = (src, text, w, h, cover) => `<div class="img${cover ? ' cover' : ''}"${w ? ` style="width:${w}rem;height:${h}rem"` : ''}><span>${esc(String(text || '').trim().slice(0, 2).toUpperCase())}</span>` +
  (src ? `<img src="${esc(src)}" alt="" loading="lazy">` : '') + '</div>';

const button = (text, click, { ico, primary, layer = 'screen', ...opt } = {}) =>
  `<div class="f btn${primary ? ' primary' : ''}" ${on(layer, click, opt)}>${ico ? icon(ico) : ''}${esc(text)}</div>`;
const backButton = (text = 'Retour', opt = {}) => button(text, back, { ico: 'back', k: 'back', ...opt });
const chip = (text, selected, click) => `<div class="f chip${selected ? ' on' : ''}" ${on('screen', click, { k: `chip-${text}` })}>${esc(text)}</div>`;
const sectionTitle = (text) => `<h2 class="t-section section">${esc(text)}</h2>`;
const empty = (text) => `<p class="empty">${esc(text)}</p>`;
const header = (title) => `<div class="head">${backButton()}<h1 class="t-display l1">${esc(title)}</h1></div>`;
const settingRow = (title, value, click, opt = {}) =>
  `<div class="line"><div class="f wide row" ${on('screen', click, { k: title, ...opt })}><span class="grow t-strong">${esc(title)}</span>${value ? `<span class="primary-text">${esc(value)}</span>` : ''}</div></div>`;

/** Ligne suivie de son bouton « ⋮ ». */
const withOptions = (k, click, menu, cls, html) =>
  `<div class="line"><div class="f wide row ${cls}" ${on('screen', click, { menu, k })}>${html}</div>` +
  `<div class="f options" title="Options" ${on('screen', menu, { k: `${k}-options` })}>${icon('more')}</div></div>`;

const openGroup = (c) => navigate('group', { type: c.type, id: c.id });
/** Les favoris d'abord, puis tous les groupes à leur position normale (favoris compris). */
const groupRows = (favs, all) => favs.map((c) => groupRow(c, 'fg-')).join('') + all.map((c) => groupRow(c)).join('');
const groupRow = (c, prefix = 'g-') => withOptions(prefix + groupKey(c), () => openGroup(c), () => groupMenu(c), '',
  `<span class="grow t-strong l2">${esc(groupName(c))}</span>${favIcon(groupPref(c).fav)}<span class="t-caption">${c.count} ${UNIT[c.type]}</span>`);

function channelMenu(item, list, fromRecents) {
  openOptions(item.name, [
    ['Regarder', () => play(item, list)],
    item.archive && ['Revoir un programme (replay)', () => navigate('catchup', { channel: item })],
    [state.favs.has(item.key) ? 'Retirer des favoris' : 'Ajouter aux favoris', () => { toggleFav(item); refresh(); }],
    fromRecents && ['Retirer des récents', () => { removeRecent(item); refresh(); }],
  ]);
}
const channelRow = (item, list) => withOptions(item.key, () => play(item, list), () => channelMenu(item, list), 'channel',
  `<span class="num t-caption">${esc(item.num ?? '')}</span>${img(item.icon, item.name, 9.6, 5.4)}` +
  `<div class="grow"><div class="t-strong l1">${esc(item.name)}</div>${nowCell(item.id)}</div>` +
  `${item.archive ? '<span class="t-caption primary-text">Replay</span>' : ''}${favIcon(state.favs.has(item.key))}`);
const channelCard = (item, list, prefix) => `<div class="f ccard" ${on('screen', () => play(item, list), { menu: () => channelMenu(item, list, prefix === 'rc'), k: `${prefix}-${item.key}` })}>` +
  `${img(item.icon, item.name, 12, 6.8)}<div class="l1">${esc(item.name)}</div>${nowCell(item.id)}</div>`;

const posterCard = ({ item, k, subtitle, click, menu, fav }) => `<div class="f poster" ${on('screen', click, { menu, k })}>${img(item.icon, item.name, 0, 0, true)}` +
  `<div class="txt"><div class="l2">${esc(item.name)}</div><div class="info"><span class="grow l1">${esc(subtitle)}</span>${favIcon(fav)}</div></div></div>`;
const openTitle = (item) => navigate(item.type === 'series' ? 'series' : 'movie', { item });
const titlePoster = (item, prefix = '') => posterCard({
  item, k: prefix + item.key, subtitle: ratingLabel(item.rating) || 'Pas de note', fav: state.favs.has(item.key), click: () => openTitle(item),
  menu: () => openOptions(item.name, [
    ['Ouvrir', () => openTitle(item)],
    [state.favs.has(item.key) ? 'Retirer des favoris' : 'Ajouter aux favoris', () => { toggleFav(item); refresh(); }],
  ]),
});

// ---------------------------------------------------------------------------
// Dialogues
// ---------------------------------------------------------------------------

let focusBeforeDialog = null;

function showDialog(html) {
  if ($('#dialog').hidden) focusBeforeDialog = document.activeElement;
  $('#dialog').innerHTML = `<div class="dialog">${html}</div>`;
  $('#dialog').hidden = false;
  $('#dialog').querySelector('input, [data-first]')?.focus();
}
function closeDialog() {
  $('#dialog').hidden = true;
  $('#dialog').innerHTML = '';
  if (focusBeforeDialog?.isConnected) focusBeforeDialog.focus({ preventScroll: true });
}

/** options : [libellé, action] ; les entrées fausses sont ignorées. */
function openOptions(title, options, { subtitle, focused = 0, showBack = true } = {}) {
  layers.dialog.clear();
  const entry = (label, fn, first) => `<div class="f" ${on('dialog', () => { closeDialog(); fn?.(); }, { first })}>${esc(label)}</div>`;
  showDialog(`<h2 class="t-section l2">${esc(title)}</h2>${subtitle ? `<p class="t-caption">${esc(subtitle)}</p>` : ''}` +
    `<div class="list">${options.filter(Boolean).map(([label, fn], i) => entry(label, fn, i === focused)).join('')}</div>${showBack ? entry('← Retour') : ''}`);
}

function openTextInput({ title, value = '', placeholder = '', confirm, onConfirm }) {
  layers.dialog.clear();
  const submit = () => { const text = $('#dialog input').value; closeDialog(); onConfirm(text); };
  showDialog(`<h2 class="t-section">${esc(title)}</h2><input type="text" value="${esc(value)}" placeholder="${esc(placeholder)}" autocomplete="off">` +
    `<div class="buttons">${button(confirm, submit, { primary: true, layer: 'dialog' })}${button('Annuler', closeDialog, { layer: 'dialog' })}</div>`);
  $('#dialog input').addEventListener('keydown', (e) => { if (e.key === 'Enter') { e.preventDefault(); e.stopPropagation(); submit(); } });
  $('#dialog input').select();
}

const confirmDelete = (title, detail, fn) =>
  openOptions(title, [['Annuler'], ['Supprimer', () => { fn(); refresh(); toast("C'est fait."); }]], { subtitle: detail, showBack: false });

// ---------------------------------------------------------------------------
// Navigation : une pile d'écrans ; chacun retrouve sa position et sa sélection au retour
// ---------------------------------------------------------------------------

let stack = [{ name: 'start' }];
let renderToken = 0;
const route = () => stack[stack.length - 1];

function rememberScroll() { const box = $('#screen .scroll'); if (box) route().scroll = box.scrollTop; }
function navigate(name, params = {}) { rememberScroll(); stack.push({ name, ...params }); render(); }
function back() { if (stack.length > 1) { stack.pop(); render(); } }
/** Redessine l'écran courant (favori changé, groupe masqué…) sans perdre sa place. */
function refresh() { rememberScroll(); render(); }

function render() {
  const r = route(), token = ++renderToken;
  layers.screen.clear();
  pager = null;
  SCREENS[r.name](r, () => token !== renderToken);
}

/** Affiche l'écran, puis restaure le défilement et la sélection (sinon le premier élément). */
function paint(r, html, { focus = true, prefer } = {}) {
  const favoriteKeys = () => [...document.querySelectorAll('#screen [data-k^="fg-"]')].map((el) => el.dataset.k).filter((k) => !k.endsWith('-options'));
  const lost = favoriteKeys().indexOf(r.focus?.replace(/-options$/, ''));
  $('#screen').innerHTML = html;
  const box = $('#screen .scroll');
  if (pager) { while (pager.rendered < (r.rendered || 0) && pager.more()); pager.watch(box); }
  if (box && r.scroll) box.scrollTop = r.scroll;
  watchEpg();
  if (!focus || !$('#player').hidden || !$('#dialog').hidden) return;
  const known = r.focus && $(`#screen [data-k="${CSS.escape(r.focus)}"]`);
  // Favori retiré alors qu'il était sélectionné : la sélection passe à son voisin, ou au premier groupe.
  const favorites = r.focus?.startsWith('fg-') && !known && favoriteKeys();
  const neighbour = favorites && $(`#screen [data-k="${CSS.escape(favorites[Math.min(Math.max(lost, 0), favorites.length - 1)] || '')}"]`);
  const target = known || neighbour || (favorites && $('#screen [data-k^="g-"]')) || (prefer && $(prefer)) || $('#screen [data-first]') || $('#screen .scroll [data-h]') || $('#screen [data-h]');
  target?.focus({ preventScroll: !!r.scroll || !known });
  if (known || favorites) target?.scrollIntoView({ block: 'nearest' });
}

/** Longues listes : ajoute les éléments par tranches pendant le défilement. */
let pager = null;
function paged(r, list, toHtml, cls = '') {
  const p = {
    rendered: 0,
    more() {
      const slice = list.slice(p.rendered, p.rendered + PAGE);
      $('#paged').insertAdjacentHTML('beforeend', slice.map(toHtml).join(''));
      p.rendered += slice.length;
      watchEpg();
      return p.rendered < list.length;
    },
    watch(root) {
      if (!p.rendered) p.more();
      r.rendered = p.rendered;
      new IntersectionObserver((entries, observer) => {
        if (pager !== p) { observer.disconnect(); return; }
        if (entries.some((e) => e.isIntersecting) && p.rendered < list.length) {
          p.more(); r.rendered = p.rendered;
          observer.unobserve($('#sentinel')); observer.observe($('#sentinel'));   // relance si la tranche ne remplit pas l'écran
        }
      }, { root, rootMargin: '800px' }).observe($('#sentinel'));
    },
  };
  pager = p;
  return `<div id="paged" class="${cls}"></div><div id="sentinel"></div>`;
}

/** Charge les playlists nécessaires ; affiche l'attente ou l'erreur. Rend false si l'écran ne doit pas être dessiné. */
async function need(types, r, stale, backLabel) {
  if (types.every((t) => state.catalog[t])) return true;
  const saved = r.focus;
  paint(r, `<div class="page"><div class="head">${backButton(backLabel)}</div>${spinner}</div>`);
  r.focus = saved;
  const results = await Promise.allSettled(types.map(catalog));
  if (stale()) return false;
  const failed = results.find((x) => x.status === 'rejected');
  if (results.every((x) => x.status === 'rejected')) {
    paint(r, `<div class="page"><div class="head">${backButton(backLabel)}</div><p class="error section">${esc(failed.reason?.message || 'Chargement impossible.')}</p>` +
      `<div>${button('Réessayer', render, { primary: true, first: true })}</div></div>`);
    return false;
  }
  if (failed) toast('Une partie du catalogue est indisponible.');
  return true;
}

// ---------------------------------------------------------------------------
// Écrans
// ---------------------------------------------------------------------------

/** Tris des films et séries, comme sur la TV : les titres sans note passent en dernier. */
const byName = (a, b) => (a.norm < b.norm ? -1 : a.norm > b.norm ? 1 : 0);
const SORTS = {
  RATING_DESC: { label: 'Mieux notés', compare: (a, b) => b.score - a.score },
  RATING_ASC: { label: 'Moins bien notés', compare: (a, b) => (a.score || Infinity) - (b.score || Infinity) || 0 },
  NAME_ASC: { label: 'A → Z', compare: byName },
  NAME_DESC: { label: 'Z → A', compare: (a, b) => byName(b, a) },
};
const MODES = { Tout: ['vod', 'series'], Films: ['vod'], Séries: ['series'] };
const accountName = () => { try { return new URL(state.cfg.server).hostname; } catch { return state.cfg.server; } };

const SCREENS = {
  /** Accueil : deux grands blocs, et les réglages. */
  start(r) {
    const block = (k, ico, title, sub, click, first) => `<div class="f block" ${on('screen', click, { k, first })}>${icon(ico)}<div class="t-display">${title}</div><div class="dim">${sub}</div></div>`;
    paint(r, `<div class="start"><img src="logo.png" alt="myIPTV" class="logo"><div class="blocks">` +
      block('live', 'list', 'Chaînes', 'TV en direct, favoris, replay', () => navigate('live'), true) +
      block('vod', 'play', 'Films &amp; Séries', 'Catalogue, reprise de lecture', () => navigate('vod')) +
      `</div>${button('Réglages', () => navigate('settings'), { ico: 'settings', k: 'settings' })}</div>`);
  },

  /** Chaînes : favoris et récents en rangées, puis tous les groupes. */
  async live(r, stale) {
    if (!await need(['live'], r, stale, 'Accueil')) return;
    const { byKey } = state.catalog.live;
    const groups = visibleGroups('live'), favGroups = favoriteGroups('live');
    const favs = [...state.favs.values()].filter((it) => it.type === 'live').map((it) => byKey.get(it.key) || it);
    const recents = state.recents.map((it) => byKey.get(it.key) || it);
    const hrow = (title, cards) => (cards.length ? `${sectionTitle(title)}<div class="hrow">${cards.join('')}</div>` : '');
    paint(r, `<div class="page whole"><div class="scroll"><div class="head">${backButton('Accueil')}` +
      `<div class="grow"><h1 class="t-display">Chaînes</h1><span class="status">${esc(accountName())}</span></div>` +
      `${button('Rechercher une chaîne', () => navigate('search', { scope: 'live' }), { ico: 'search', k: 'search' })}</div>` +
      hrow('Chaînes favorites', favs.map((it) => channelCard(it, favs, 'fc'))) +
      hrow('Récents', recents.map((it) => channelCard(it, recents, 'rc'))) +
      sectionTitle(`Tous les groupes (${groups.length})`) +
      (groups.length ? groupRows(favGroups, groups) : empty('Aucun groupe. Forcez un rafraîchissement depuis les réglages.')) + '</div></div>',
      { prefer: '#screen .hrow [data-h], #screen .line [data-h]' });
  },

  /** Films & Séries : pastilles Tout / Films / Séries, reprise, puis les groupes. */
  async vod(r, stale) {
    r.mode ||= 'Tout';
    if (!await need(['vod', 'series'], r, stale, 'Accueil')) return;
    const types = MODES[r.mode];
    const groups = types.flatMap(visibleGroups), favGroups = types.flatMap(favoriteGroups);
    const entries = continueEntries(types);
    const favs = [...state.favs.values()].filter((it) => types.includes(it.type));
    const cards = entries.map((e) => posterCard({
      item: e.item, k: `cw-${e.key}`, subtitle: `${e.episodeId ? 'Épisode' : 'Film'} · ${Math.round(pct(e.p) * 100)} %`, click: () => resumeEntry(e),
      menu: () => openOptions(e.item.name, [
        ['Reprendre', () => resumeEntry(e)],
        [e.episodeId ? 'Ouvrir la série' : 'Ouvrir la fiche', () => openTitle(e.item)],
        ["Retirer de l'historique", () => { forget(e.key); refresh(); }],
      ]),
    }));
    const none = { Tout: 'Aucun film ni série dans cette playlist.', Films: 'Aucun film dans cette playlist.', Séries: 'Aucune série dans cette playlist.' };
    paint(r, `<div class="page"><div class="head">${backButton('Accueil')}<h1 class="t-display grow">Films &amp; Séries</h1>` +
      `${button('Rechercher un film ou une série', () => navigate('search', { scope: 'vod', filter: 'Tout' }), { ico: 'search', k: 'search' })}</div>` +
      `<div class="chips" style="padding:1.2rem 0 .8rem">${Object.keys(MODES).map((m) => chip(m, m === r.mode, () => { r.mode = m; r.scroll = 0; $('#screen .scroll').scrollTop = 0; refresh(); })).join('')}</div>` +
      '<div class="scroll">' +
      (cards.length ? `${sectionTitle('Continuer à regarder')}<div class="hrow">${cards.join('')}</div>` : '') +
      (favs.length ? `${sectionTitle('Favoris')}<div class="hrow">${favs.map((it) => titlePoster(it, 'fv-')).join('')}</div>` : '') +
      (groups.length ? sectionTitle(`Tous les groupes (${groups.length})`) + groupRows(favGroups, groups) : empty(none[r.mode])) + '</div></div>');
  },

  /** Contenu d'un groupe : lignes pour les chaînes, grille d'affiches pour les films et séries. */
  async group(r, stale) {
    if (!await need([r.type], r, stale)) return;
    const data = state.catalog[r.type];
    const c = data.categories.find((x) => x.id === r.id);
    if (!c) { back(); return; }
    const live = r.type === 'live';
    const items = data.byCat.get(r.id) || [];
    const list = live ? items : [...items].sort(SORTS[state.sort].compare);
    const fav = groupPref(c).fav;
    const body = !list.length ? empty('Ce groupe est vide.') : live ? paged(r, list, (it) => channelRow(it, list)) : paged(r, list, (it) => titlePoster(it), 'grid');
    paint(r, `<div class="page"><div class="head">${backButton()}<div class="grow"><h1 class="t-title l2">${esc(groupName(c))}</h1><div class="t-caption">${c.count} ${UNIT[r.type]}</div></div>` +
      (live ? '' : button('Rechercher', () => navigate('search', { scope: 'vod', group: { type: r.type, id: r.id } }), { ico: 'search', k: 'search' })) +
      `${button(fav ? 'Retirer le groupe des favoris' : 'Ajouter le groupe aux favoris', () => { toggleGroupFav(c); refresh(); }, { ico: 'star', k: 'groupfav' })}</div>` +
      (live ? '<p class="t-caption" style="padding:.8rem 0">Clic ou Entrée : regarder · ⋮ ou clic droit : favoris et options</p>'
        : `<div class="chips" style="padding:1rem 0 .8rem"><span class="t-caption">Trier :</span>${Object.entries(SORTS).map(([id, s]) =>
          chip(s.label, id === state.sort, () => { state.sort = id; save(STORE.sort, id); r.rendered = 0; $('#screen .scroll').scrollTop = 0; refresh(); })).join('')}</div>`) +
      `<div class="scroll">${body}</div></div>`, { prefer: '#paged [data-h]' });
  },

  /** Recherche propre aux chaînes, ou aux films et séries ; r.group ({ type, id }) la limite à un groupe. */
  async search(r, stale) {
    const vod = r.scope === 'vod';
    if (!await need(r.group ? [r.group.type] : vod ? ['vod', 'series'] : ['live'], r, stale)) return;
    const group = r.group && state.catalog[r.group.type].categories.find((c) => c.id === r.group.id);
    const first = r.query === undefined;
    r.query ??= '';
    paint(r, `<div class="page">${header(group ? `Rechercher dans ${groupName(group)}` : vod ? 'Rechercher un film ou une série' : 'Rechercher une chaîne')}` +
      `<div style="padding:1.2rem .3rem"><input id="query" type="text" autocomplete="off" autocorrect="off" spellcheck="false" placeholder="${vod ? 'Titre du film ou de la série' : 'Nom de la chaîne'}" value="${esc(r.query)}"></div>` +
      (vod && !r.group ? `<div class="chips" style="padding-bottom:.8rem">${Object.keys(MODES).map((m) => chip(m, m === r.filter, () => { r.filter = m; r.rendered = 0; r.scroll = 0; $('#screen .scroll').scrollTop = 0; refresh(); })).join('')}</div>` : '') +
      `<div class="scroll">${searchResults(r)}</div></div>`, { focus: !first && r.focus });
    const field = $('#query');
    if ((first || !r.focus) && $('#player').hidden) field.focus();
    let timer = 0;
    field.addEventListener('input', () => {
      clearTimeout(timer);
      timer = setTimeout(() => {
        if (stale()) return;
        r.query = field.value; r.rendered = 0; r.scroll = 0; r.focus = null; pager = null;
        const box = $('#screen .scroll');
        box.innerHTML = searchResults(r); box.scrollTop = 0;
        pager?.watch(box);
      }, 150);
    });
  },

  async movie(r, stale) {
    const { item } = r;
    if (!r.info) {
      drawMovie(r, true);
      try { r.info = (await api('get_vod_info', { vod_id: item.id }))?.info || {}; } catch { r.info = {}; }
      if (stale()) return;
      layers.screen.clear();
    }
    drawMovie(r, false);
  },

  async series(r, stale) {
    if (!r.data) {
      drawSeries(r);
      try { r.data = await loadSeries(r.item); r.error = null; } catch (e) { r.error = e.message || 'Fiche indisponible.'; }
      if (stale()) return;
      r.focus = null;
      layers.screen.clear();
    }
    drawSeries(r);
  },

  /** Replay : programmes passés d'une chaîne, regroupés par jour. */
  async catchup(r, stale) {
    const top = () => `${header('Revoir')}<div class="t-title primary-text l1">${esc(r.channel.name)}</div>`;
    if (!r.programs) {
      paint(r, `<div class="page">${top()}${spinner}</div>`);
      try { r.programs = await loadPrograms(r.channel); } catch (e) {
        if (stale()) return;
        paint(r, `<div class="page">${top()}<p class="error section">${esc(e.message || 'Guide du replay indisponible.')}</p><div>${button('Réessayer', render, { primary: true, first: true })}</div></div>`);
        $('#screen [data-first]').focus();
        return;
      }
      if (stale()) return;
      r.focus = null;
      layers.screen.clear();
    }
    let day = '';
    const rows = r.programs.map((p) => {
      const label = dayLabel(p.start), title = label !== day ? sectionTitle(label) : '';
      day = label;
      return `${title}<div class="line" style="margin-bottom:.6rem"><div class="f wide row" ${on('screen', () => playProgram(r.channel, p), { k: `p-${p.start}` })}>` +
        `<span class="time t-caption">${hhmm(p.start)} – ${hhmm(p.end)}</span><div class="grow"><div class="t-strong l1">${esc(p.title)}</div>${p.description ? `<div class="t-caption l1">${esc(p.description)}</div>` : ''}</div>` +
        `<span class="t-caption">${Math.max(1, Math.round((p.end - p.start) / 60000))} min</span></div></div>`;
    });
    paint(r, `<div class="page">${top()}<div class="scroll">${rows.join('') || empty('Aucun programme disponible en replay pour cette chaîne.')}</div></div>`);
  },

  settings(r) {
    const choose = (title, field, choices) => () => openOptions(title,
      choices.map(([code, label]) => [(code === state.lang[field] ? '● ' : '○ ') + label, () => { state.lang[field] = code; save(STORE.lang, state.lang); refresh(); }]),
      { subtitle: 'Utilisé quand la vidéo le propose.', focused: Math.max(0, choices.findIndex(([code]) => code === state.lang[field])) });
    const label = (choices, code) => choices.find(([c]) => c === code)?.[1] || '';
    const languages = Object.entries(LANGUAGES);
    const audio = [...languages, ['', 'Par défaut de la vidéo']];
    const subtitles = [['auto', "Auto (si l'audio est dans une autre langue)"], ['off', 'Désactivés'], ...languages];
    paint(r, `<div class="page">${header('Réglages')}<div class="scroll">` + sectionTitle('Compte') +
      settingRow('Compte', accountName(), () => openOptions('Changer de compte ?', [['Annuler'], ['Changer de compte', logout]],
        { subtitle: 'Le mot de passe sera oublié ; les favoris et la progression restent sur ce Mac.', showBack: false }), { first: true }) +
      settingRow('Infos du compte', null, () => navigate('account')) +
      settingRow('Forcer le rafraîchissement', state.refreshing ? 'en cours…' : null, forceRefresh) +
      sectionTitle('Groupes') +
      settingRow('Groupes masqués', null, () => navigate('hidden')) +
      settingRow('Règles de masquage par mot-clé', state.rules.length ? String(state.rules.length) : null, () => navigate('rules')) +
      settingRow('Ordre des groupes favoris', null, () => navigate('order')) +
      settingRow('Démarrer sur le premier groupe favori', state.startOnFavorite ? 'Oui' : 'Non', () => { state.startOnFavorite = !state.startOnFavorite; save(STORE.startFav, state.startOnFavorite); refresh(); }) +
      sectionTitle('Lecture') +
      settingRow('Langue préférée', label(audio, state.lang.audio), choose('Langue préférée', 'audio', audio)) +
      settingRow('Sous-titres des films et séries', label(subtitles, state.lang.subtitles), choose('Sous-titres des films et séries', 'subtitles', subtitles)) +
      sectionTitle('Données') +
      settingRow('Supprimer tous les favoris', null, () => confirmDelete('Supprimer tous les favoris ?', 'Groupes, chaînes, films et séries favoris.', () => { state.favs.clear(); save(STORE.favs, []); dropGroupFlag('fav'); })) +
      settingRow("Supprimer l'historique des chaînes regardées", null, () => confirmDelete("Supprimer l'historique des chaînes ?", 'La ligne « Récents » sera vidée.', () => { state.recents = []; save(STORE.recents, []); })) +
      settingRow('Vider « Continuer à regarder »', null, () => confirmDelete('Vider « Continuer à regarder » ?', 'La progression de tous les films et épisodes sera effacée.', () => { state.positions = {}; save(STORE.pos, {}); })) +
      '</div></div>');
  },

  async account(r, stale) {
    paint(r, `<div class="page">${header('Infos du compte')}${spinner}</div>`);
    let rows;
    try {
      const u = (await api(null)).user_info || {};
      const exp = Number(u.exp_date) ? new Date(Number(u.exp_date) * 1000).toLocaleDateString('fr-FR') : 'illimité';
      rows = [['Serveur', state.cfg.server], ['Statut', u.status || '?'], ['Expiration', exp], ['Connexions', `${u.active_cons ?? '?'} / ${u.max_connections ?? '?'}`]];
    } catch { /* message ci-dessous */ }
    if (stale()) return;
    paint(r, `<div class="page">${header('Infos du compte')}<div class="scroll">` + (rows
      ? rows.map(([k, v]) => `<div class="line"><div class="row" style="background:var(--surface);border-radius:1.2rem"><span class="grow t-strong">${k}</span><span class="primary-text">${esc(v)}</span></div></div>`).join('')
      : '<p class="error">Informations du compte indisponibles.</p>') + '</div></div>');
  },

  /** Groupes masqués, à la main ou par une règle. */
  async hidden(r, stale) {
    if (!await need(['live', 'vod', 'series'], r, stale)) return;
    const list = Object.keys(TYPE_LABEL).flatMap((t) => (state.catalog[t]?.categories || []).filter(isHidden));
    paint(r, `<div class="page">${header('Groupes masqués')}<p class="t-caption" style="padding:.8rem 0">Clic ou Entrée : réafficher le groupe</p><div class="scroll">` + (list.map((c) => {
      const rule = hidingRule(c);
      const click = rule
        ? () => openOptions(groupName(c), [['Gérer les règles', () => navigate('rules')]], { subtitle: `Ce groupe est masqué par la règle « ${rule} ».` })
        : () => { setGroup(c, { hidden: false }); refresh(); };
      return `<div class="line"><div class="f wide row" ${on('screen', click, { k: `h-${groupKey(c)}` })}><div class="grow"><div class="t-strong">${esc(groupName(c))}</div>` +
        `<div class="t-caption">${TYPE_LABEL[c.type]} · masqué ${rule ? `par la règle « ${esc(rule)} »` : 'manuellement'}</div></div><span class="t-caption primary-text">${rule ? 'Règle' : 'Réafficher'}</span></div></div>`;
    }).join('') || empty('Aucun groupe masqué.') + button('Règles de masquage par mot-clé', () => navigate('rules'))) + '</div></div>');
  },

  rules(r) {
    const add = (word) => { const k = word.trim(); if (k && !state.rules.some((x) => norm(x) === norm(k))) { state.rules.push(k); save(STORE.rules, state.rules); } refresh(); };
    const known = (s) => state.rules.some((x) => norm(x) === norm(s));
    paint(r, `<div class="page">${header('Règles de masquage')}<p class="t-caption" style="padding:.8rem 0 1.2rem">Masque tous les groupes dont le nom contient le mot-clé (sans tenir compte des majuscules ni des accents).</p>` +
      `<div class="chips">${button('Ajouter une règle', () => openTextInput({ title: 'Masquer les groupes dont le nom contient…', placeholder: 'ex. XXX', confirm: 'Ajouter', onConfirm: add }), { ico: 'add', primary: true, first: true, k: 'add' })}` +
      ['XXX', 'ADULT', '|AR|', 'VOD', '4K'].filter((s) => !known(s)).map((s) => button(`+ ${s}`, () => add(s))).join('') + `</div>${sectionTitle('Règles actives')}<div class="scroll">` +
      (state.rules.map((k) => `<div class="line"><div class="f wide row" ${on('screen', () => { state.rules = state.rules.filter((x) => x !== k); save(STORE.rules, state.rules); refresh(); })}>` +
        `<span class="grow t-strong">Le nom contient « ${esc(k)} »</span><span class="error" style="display:flex;gap:.8rem;font-size:1.5rem;align-items:center">${icon('trash')}Supprimer</span></div></div>`).join('') || empty('Aucune règle.')) + '</div></div>');
  },

  async order(r, stale) {
    if (!await need(['live', 'vod', 'series'], r, stale)) return;
    const small = (html, k, click) => `<div class="f" style="padding:1rem 1.2rem;font-size:1.5rem" ${on('screen', click, { k })}>${html}</div>`;
    const html = Object.keys(TYPE_LABEL).map((t) => {
      const list = favoriteGroups(t);
      return list.length ? sectionTitle(TYPE_LABEL[t]) + list.map((c, i) => `<div class="line"><span class="t-caption">${i + 1}.</span><span class="grow t-strong">${esc(groupName(c))}</span>` +
        small(icon('up'), `up-${groupKey(c)}`, () => { moveGroup(c, -1); refresh(); }) + small(icon('down'), `down-${groupKey(c)}`, () => { moveGroup(c, 1); refresh(); }) +
        small('Retirer', `rm-${groupKey(c)}`, () => { toggleGroupFav(c); refresh(); }) + '</div>').join('') : '';
    }).join('');
    paint(r, `<div class="page">${header('Ordre des groupes favoris')}<p class="t-caption" style="padding:.8rem 0">Les favoris apparaissent en haut de la liste des groupes, dans cet ordre.</p>` +
      `<div class="scroll">${html || empty('Aucun groupe favori. Sur un groupe : ⋮ → « Ajouter aux favoris ».')}</div></div>`);
  },
};

function searchResults(r) {
  const q = norm(r.query);
  if (!q) return empty('Tapez quelques lettres : « tele » trouve « Télé ».');
  const types = r.group ? [r.group.type] : r.scope === 'vod' ? MODES[r.filter] : ['live'];
  const found = types.flatMap((type) => {
    const groups = new Map(visibleGroups(type).map((c) => [c.id, c]));
    return (state.catalog[type]?.items || []).filter((it) => groups.has(it.cat) && (!r.group || it.cat === r.group.id) && matches(it, q)).map((it) => ({ it, group: groupName(groups.get(it.cat)) }));
  });
  if (!found.length) return empty(`Aucun résultat pour « ${r.query.trim()} ».`);
  return paged(r, found, ({ it, group }) => {
    const live = it.type === 'live';
    const sub = live ? `Chaîne n° ${it.num ?? ''}` : [it.type === 'series' ? 'Série' : 'Film', ratingLabel(it.rating)].filter(Boolean).join(' · ');
    const click = live ? () => play(it, state.catalog.live.byCat.get(it.cat) || [it]) : () => openTitle(it);
    return `<div class="line"><div class="f wide row channel" ${on('screen', click, { k: it.key })}>${live ? img(it.icon, it.name, 9.6, 5.4) : img(it.icon, it.name, 4.8, 7.2)}` +
      `<div class="grow"><div class="t-strong l1">${esc(it.name)} — ${esc(group)}</div>${live ? `<div class="sub-now"><span class="t-caption">${esc(sub)}</span>${nowCell(it.id)}</div>` : `<div class="t-caption">${esc(sub)}</div>`}</div></div></div>`;
  });
}

// ---------------------------------------------------------------------------
// Fiches film et série
// ---------------------------------------------------------------------------

const backdropOf = (info) => (Array.isArray(info?.backdrop_path) ? info.backdrop_path[0] : info?.backdrop_path) || '';
/** Image de fond : l'adresse vient du serveur, elle est neutralisée avant d'entrer dans le style. */
const backdropHtml = (src) => (src ? `<div class="backdrop" style="background-image:url(&quot;${esc(encodeURI(decodeSafe(src)).replace(/["\\()]/g, encodeURIComponent))}&quot;)"></div>` : '');
function decodeSafe(src) { try { return decodeURI(src); } catch { return src; } }
const minutes = (s) => { const m = Math.floor(s / 60); return m >= 60 ? `${Math.floor(m / 60)} h ${String(m % 60).padStart(2, '0')}` : `${m} min`; };
const favButton = (item, opt) => button(state.favs.has(item.key) ? 'Retirer des favoris' : 'Ajouter aux favoris', () => { toggleFav(item); refresh(); }, { ico: 'star', k: 'fav', ...opt });
const metaLine = (parts) => { const text = parts.filter(Boolean).join('  ·  '); return text ? `<div class="dim">${esc(text)}</div>` : ''; };

function drawMovie(r, loading) {
  const { item } = r, info = r.info || {};
  const pos = state.positions[item.key], resume = canResume(pos);
  const start = () => { delete state.positions[item.key]; save(STORE.pos, state.positions); play(item, [item]); };
  const poster = info.movie_image || info.cover_big || item.icon;
  paint(r, `<div class="page">${backdropHtml(backdropOf(info) || poster)}<div class="detail scroll">` +
    `<div class="side">${backButton()}${img(poster, item.name, 24, 36, true)}</div><div class="body"><h1 class="t-display l2">${esc(info.name || item.name)}</h1>` +
    metaLine([String(info.releasedate || info.release_date || '').slice(0, 4), info.duration, info.genre, ratingLabel(info.rating) || ratingLabel(item.rating)]) +
    (loading ? '<div class="spinner"></div>' : '') +
    (info.plot ? `<p class="l6">${esc(info.plot)}</p>` : '') +
    (info.director ? `<p class="t-caption">Réalisation : ${esc(info.director)}</p>` : '') +
    (info.cast ? `<p class="t-caption l2">Avec : ${esc(info.cast)}</p>` : '') +
    (resume ? bar(pct(pos), '36rem') : '') + '<div class="buttons">' +
    (resume
      ? button(`Reprendre (${minutes(pos.t)})`, () => play(item, [item]), { ico: 'play', primary: true, first: true, k: 'play' }) + button('Depuis le début', start, { ico: 'restart', k: 'restart' })
      : button('Lecture', start, { ico: 'play', primary: true, first: true, k: 'play' })) +
    favButton(item) + (resume ? button("Retirer de l'historique", () => { forget(item.key); refresh(); }, { ico: 'trash' }) : '') + '</div></div></div></div>');
}

async function loadSeries(series) {
  const data = await api('get_series_info', { series_id: series.id });
  const seasons = Object.keys(data.episodes || {}).sort((a, b) => Number(a) - Number(b));
  const episodes = seasons.flatMap((s) => (data.episodes[s] || [])
    .map((e) => ({ ...e, season: s }))   // clé du serveur telle quelle (« 1 » ou « 01 »)
    .sort((a, b) => Number(a.episode_num) - Number(b.episode_num)));
  return { info: data.info || {}, seasons, episodes };
}

function drawSeries(r) {
  const { item, data } = r, info = data?.info || {};
  const cover = info.cover || item.icon;
  let list = '';
  if (data) {
    const lastSeen = Object.values(state.positions).filter((p) => p.meta?.seriesKey === item.key).sort((a, b) => b.at - a.at)[0];
    r.season ??= data.seasons.includes(String(lastSeen?.meta.season)) ? String(lastSeen.meta.season) : data.seasons[0];
    const rows = data.episodes.filter((e) => e.season === r.season).map((e, i) => {
      const p = state.positions[`ep:${e.id}`], secs = Number(e.info?.duration_secs);
      return `<div class="line"><div class="f wide row" style="padding:1.2rem 1.6rem" ${on('screen', () => playEpisode(item, data.episodes, e), { k: `e-${e.id}`, first: i === 0 })}><span class="ep">É${esc(e.episode_num)}</span>` +
        `<div class="grow"><div class="t-strong l1">${esc(e.title || `Épisode ${e.episode_num}`)}</div>${e.info?.plot ? `<div class="t-caption l1">${esc(e.info.plot)}</div>` : ''}${p ? bar(pct(p), '24rem') : ''}</div>` +
        `${secs ? `<span class="t-caption">${Math.floor(secs / 60)} min</span>` : ''}${canResume(p) ? '<span class="t-caption primary-text">Reprendre</span>' : ''}</div></div>`;
    }).join('');
    list = `<div class="chips" style="padding:.6rem 0">${data.seasons.map((s) => chip(`Saison ${Number(s) || s}`, s === r.season, () => { r.season = s; refresh(); })).join('')}</div>${rows || empty('Aucun épisode.')}`;
  } else {
    list = r.error ? `<p class="error section">${esc(r.error)}</p>${button('Réessayer', () => { r.error = null; render(); }, { primary: true })}` : spinner;
  }
  const progressed = Object.entries(state.positions).find(([, p]) => p.meta?.seriesKey === item.key);
  paint(r, `<div class="page">${backdropHtml(backdropOf(info) || cover)}<div class="scroll"><div class="detail" style="gap:2.8rem;padding-bottom:1.2rem">` +
    `<div class="side">${backButton()}${img(cover, item.name, 12, 18, true)}</div><div class="body" style="gap:.8rem"><h1 class="t-display l1">${esc(info.name || item.name)}</h1>` +
    metaLine([String(info.releaseDate || info.release_date || '').slice(0, 4), info.genre, ratingLabel(info.rating) || ratingLabel(item.rating)]) +
    (info.plot ? `<p class="l3">${esc(info.plot)}</p>` : '') + `<div class="buttons">${favButton(item)}` +
    (progressed ? button("Retirer de l'historique", () => { forget(progressed[0]); refresh(); }, { ico: 'trash' }) : '') + `</div></div></div>${list}</div></div>`);
}

function episodeLabel(e) { return `S${Number(e.season)} É${e.episode_num}`; }

function playEpisode(series, episodes, e) {
  const next = episodes[episodes.indexOf(e) + 1];
  const label = episodeLabel(e);
  state.next = next ? { series, episodes, episode: next, label: `${episodeLabel(next)}${next.title ? ' : ' + next.title : ''}` } : null;
  play({
    key: `ep:${e.id}`, type: 'episode', id: String(e.id), ext: e.container_extension, series,
    name: `${series.name} — ${label}${e.title ? ' : ' + e.title : ''}`,
    meta: { seriesKey: series.key, seriesId: series.id, seriesName: series.name, seriesIcon: series.icon, season: e.season, label },
  }, []);
}

let resuming = false;
/** « Continuer à regarder » : relance directement le film ou l'épisode ; à défaut, ouvre la série. */
async function resumeEntry(entry) {
  if (!entry.episodeId) { play(entry.item, [entry.item]); return; }
  if (resuming) return;
  resuming = true;
  const token = renderToken;
  let data = null;
  try { data = await loadSeries(entry.item); } catch { /* fiche inaccessible */ }
  resuming = false;
  if (token !== renderToken || !$('#player').hidden) return;
  const e = data?.episodes.find((x) => String(x.id) === entry.episodeId);
  if (e) playEpisode(entry.item, data.episodes, e); else openTitle(entry.item);
}

// ---------------------------------------------------------------------------
// Guide des programmes et replay
// ---------------------------------------------------------------------------

const epgCache = new Map();   // id de chaîne -> { until, list }

/** retryEmpty : le lecteur redemande un guide vide ; les listes le gardent en mémoire. */
async function nowNext(item, retryEmpty = false) {
  const now = Date.now(), cfg = state.cfg;
  let entry = epgCache.get(item.id);
  if (!entry || now > entry.until || (retryEmpty && !entry.list.length)) {
    const known = (entry?.list || []).filter((e) => e.end > now);
    entry = { until: now + 600000, list: [] };
    try {
      const data = await api('get_short_epg', { stream_id: item.id, limit: 4 }, cfg, AbortSignal.timeout(15000));
      entry.list = (data.epg_listings || []).map((e) => ({ title: b64(e.title), start: e.start_timestamp * 1000, end: e.stop_timestamp * 1000 })).sort((a, b) => a.start - b.start);
    } catch {
      // Guide indisponible : on garde ce qu'on savait, nouvel essai dans une minute.
      entry = { until: now + 60000, list: known };
    }
    if (state.cfg === cfg) epgCache.set(item.id, entry);   // compte changé entre-temps : réponse ignorée
  }
  return onAir(entry.list);
}
function onAir(list) {
  const now = Date.now();
  const current = list.find((e) => e.start <= now && now < e.end);
  return { current, next: list.find((e) => e.start >= (current ? current.end : now)) };
}
/** Programme en cours d'une chaîne, heure de fin et avancement ; vide sans guide. */
function nowHtml(id) {
  const { current, next } = onAir(epgCache.get(id)?.list || []);
  if (current) {
    return `<div class="now-line"><span class="l1">${esc(current.title)}</span><span class="until">· jusqu'à ${hhmm(current.end)}</span></div>` +
      bar((Date.now() - current.start) / (current.end - current.start), '100%');
  }
  return next ? `<div class="now-line"><span class="l1">Ensuite ${hhmm(next.start)} : ${esc(next.title)}</span></div>` : '';
}
const nowCell = (id) => `<div class="now t-caption" data-now="${esc(id)}">${nowHtml(id)}</div>`;

// Seules les chaînes visibles sont demandées, EPG_PARALLEL à la fois et jamais pendant la lecture.
const EPG_PARALLEL = 3;
const epgVisible = new Set();   // cellules à l'écran
const epgQueue = new Set();     // identifiants à charger
let epgRunning = 0, epgTimer = 0;

const epgObserver = new IntersectionObserver((entries) => {
  for (const e of entries) {
    if (e.isIntersecting) { epgVisible.add(e.target); epgQueue.add(e.target.dataset.now); } else epgVisible.delete(e.target);
  }
  // Court délai : les chaînes qui ne font que passer pendant le défilement ne sont pas demandées.
  clearTimeout(epgTimer);
  epgTimer = setTimeout(pumpEpg, 250);
});

/** Suit les cellules ajoutées à l'écran et oublie celles qui l'ont quitté. */
function watchEpg() {
  for (const cell of epgVisible) if (!cell.isConnected) { epgObserver.unobserve(cell); epgVisible.delete(cell); }
  document.querySelectorAll('#screen [data-now]:not([data-seen])').forEach((cell) => { cell.dataset.seen = ''; epgObserver.observe(cell); });
}

function pumpEpg() {
  while (state.cfg && $('#player').hidden && epgRunning < EPG_PARALLEL && epgQueue.size) {
    const [id] = epgQueue;
    epgQueue.delete(id);
    const cells = () => [...epgVisible].filter((c) => c.isConnected && c.dataset.now === id);
    if (!cells().length) continue;
    epgRunning++;
    nowNext({ id }).finally(() => {
      epgRunning--;
      cells().forEach((c) => { c.innerHTML = nowHtml(id); });
      pumpEpg();
    });
  }
}
/** Chaque minute : avancement et changements de programme (le guide n'est redemandé qu'après 10 minutes). */
setInterval(() => { if (!document.hidden) { epgVisible.forEach((c) => epgQueue.add(c.dataset.now)); pumpEpg(); } }, 60000);

/** « 2026-11-27 20:00:00 » (heure du serveur) → « 2026-11-27:20-00 » (format timeshift). */
function timeshiftStart(text) {
  const m = /^(\d{4}-\d{2}-\d{2})[ T](\d{2}):(\d{2})/.exec(String(text || '').trim());
  return m ? `${m[1]}:${m[2]}-${m[3]}` : null;
}

async function loadPrograms(channel) {
  const data = await api('get_simple_data_table', { stream_id: channel.id });
  const all = (data.epg_listings || []).map((e) => ({
    title: b64(e.title || ''), description: b64(e.description || ''),
    start: Number(e.start_timestamp) * 1000, end: Number(e.stop_timestamp) * 1000, server: timeshiftStart(e.start),
    flag: e.has_archive === undefined ? null : String(e.has_archive) === '1',
  })).filter((e) => e.server && e.start <= Date.now());
  // Si le serveur indique has_archive, on ne garde que les programmes archivés.
  const withFlag = all.some((e) => e.flag !== null);
  const seen = new Set();
  return all.filter((e) => (!withFlag || e.flag) && !seen.has(e.start) && seen.add(e.start)).sort((a, b) => b.start - a.start);
}

function playProgram(channel, p) {
  // Programme en cours : on ne demande que la partie déjà diffusée.
  const end = Math.min(p.end, Date.now());
  play({
    key: `catchup:${channel.id}:${p.start}`, type: 'catchup', channelId: channel.id, start: p.server, channel,
    minutes: Math.max(1, Math.round((end - p.start) / 60000)), name: `${channel.name} · ${p.title} (${hhmm(p.start)})`,
  }, []);
}

// ---------------------------------------------------------------------------
// Compte
// ---------------------------------------------------------------------------

function showLogin() {
  $('#screen').hidden = true;
  $('#login').hidden = false;
  const form = $('#login-form');
  if (state.cfg) { form.server.value = state.cfg.server; form.username.value = state.cfg.username; }
  (form.server.value ? form.password : form.server).focus();
}

async function onLogin(event) {
  event.preventDefault();
  const form = event.target;
  const err = $('#login-error');
  err.hidden = true;
  let cfg;
  try {
    cfg = { server: normalizeServer(form.server.value), username: form.username.value.trim(), password: form.password.value };
  } catch {
    err.textContent = 'Adresse du serveur invalide.'; err.hidden = false; return;
  }
  const submit = form.querySelector('button');
  submit.disabled = true; submit.textContent = 'Connexion…';
  try {
    const info = await api(null, {}, cfg);
    if (!info?.user_info || String(info.user_info.auth) !== '1') throw new Error('Identifiants refusés.');
    state.cfg = cfg; resetCatalog();
    save(STORE.cfg, cfg);
    startApp();
  } catch (e) {
    err.textContent = e instanceof TypeError
      ? 'Serveur injoignable depuis ce navigateur (adresse, connexion ou serveur qui refuse les pages web).'
      : e.message;
    err.hidden = false;
  } finally {
    submit.disabled = false; submit.textContent = 'Se connecter';
  }
}

function startApp() {
  $('#login').hidden = true;
  $('#screen').hidden = false;
  stack = [{ name: 'start' }];
  render();
}

/** Oublie le mot de passe ; garde l'adresse et l'identifiant pour préremplir le formulaire. */
function logout() {
  const form = $('#login-form');
  form.server.value = state.cfg.server; form.username.value = state.cfg.username; form.password.value = '';
  state.cfg = null; resetCatalog(); renderToken++;
  try { localStorage.removeItem(STORE.cfg); } catch { /* stockage indisponible */ }
  showLogin();
}

async function forceRefresh() {
  if (state.refreshing) return;
  state.refreshing = true;
  resetCatalog();
  refresh();
  const results = await Promise.allSettled(['live', 'vod', 'series'].map(catalog));
  state.refreshing = false;
  toast(results.some((x) => x.status === 'rejected') ? 'Mise à jour incomplète : le serveur ne répond pas pour une partie du catalogue.' : 'Playlist à jour.');
  if (state.cfg && route().name === 'settings') refresh();
}

// ---------------------------------------------------------------------------
// Lecteur
// ---------------------------------------------------------------------------

const video = () => $('#video');

const LANGUAGES = { fr: 'Français', en: 'Anglais', ar: 'Arabe', es: 'Espagnol', it: 'Italien', de: 'Allemand', pt: 'Portugais', tr: 'Turc' };
const ISO3 = { fre: 'fr', fra: 'fr', eng: 'en', ara: 'ar', spa: 'es', ita: 'it', ger: 'de', deu: 'de', por: 'pt', tur: 'tr' };
const trackLang = (t) => { const l = String(t.language || '').toLowerCase().split('-')[0]; return ISO3[l] || l; };
const audioTracks = () => [...(video().audioTracks || [])];
const textTracks = () => [...video().textTracks].filter((t) => t.kind === 'subtitles' || t.kind === 'captions');
const setAudio = (track) => audioTracks().forEach((t) => { t.enabled = t === track; });
const setSubtitles = (track) => textTracks().forEach((t) => { t.mode = t === track ? 'showing' : 'disabled'; });

/** Pistes dans la langue préférée, quand le navigateur les expose (Safari ; Chrome ne gère pas les pistes audio). */
function applyLanguages(withSubtitles) {
  const { audio, subtitles } = state.lang;
  const preferred = audio && audioTracks().find((t) => trackLang(t) === audio);
  if (preferred && !preferred.enabled) setAudio(preferred);
  if (!withSubtitles) return;
  // « auto » : sous-titres dans la langue préférée si l'audio est dans une autre langue (connue).
  const spoken = trackLang(audioTracks().find((t) => t.enabled) || {});
  const known = spoken && spoken !== 'und';
  const wanted = subtitles === 'auto' ? (audio && known && spoken !== audio ? audio : '') : subtitles;
  setSubtitles(textTracks().find((t) => trackLang(t) === wanted));
}

/** Ouverte depuis le Dock (« Ajouter au Dock ») : Safari n'y propose pas AirPlay. */
const isDockApp = () => window.matchMedia('(display-mode: standalone)').matches || navigator.standalone === true;
const isLive = () => state.current?.type === 'live';
const OVERLAYS = ['#pl-next', '#pl-error', '#pl-menu', '#pl-list'];
const openOverlay = () => OVERLAYS.find((sel) => !$(sel).hidden);
/** Élément mis en favori depuis le lecteur : la série pour un épisode, la chaîne pour un replay. */
const favTarget = (item) => item.series || item.channel || item;

function play(item, playlist) {
  if (item.type !== 'episode') state.next = null;
  state.playlist = playlist;
  state.index = Math.max(0, playlist.findIndex((x) => x.key === item.key));
  startPlayback(item);
}

function startPlayback(item) {
  stopCountdown();
  closeOverlays();
  $('#pl-error').hidden = true;
  state.current = item;
  state.epg = null;
  const v = video();
  const live = item.type === 'live';
  const file = item.type === 'vod' || item.type === 'episode';
  $('#player').hidden = false;
  document.activeElement?.blur();   // sinon Entrée relancerait l'élément derrière le lecteur
  drawTools();
  drawBanner();
  showBanner();
  $('#pl-spinner').hidden = false;

  v.src = streamUrl(item);
  v.addEventListener('loadedmetadata', () => { if (state.current === item) applyLanguages(!live); }, { once: true });
  const pos = state.positions[item.key];
  if (file && canResume(pos)) {
    // Garde-fou : ne s'applique que si c'est toujours ce contenu qui se charge.
    v.addEventListener('loadedmetadata', () => { if (state.current === item) v.currentTime = pos.t; }, { once: true });
    toast(`Reprise à ${duration(pos.t)}`);
  }
  v.play().catch(() => { if (state.current === item) $('#pl-spinner').hidden = true; /* lecture auto refusée : Espace ou le bouton lecture */ });
  const ext = String(item.ext || '').toLowerCase();
  if (file && ext && !['mp4', 'm4v', 'mov', 'm3u8'].includes(ext)) {
    showError(`Ce fichier est au format « ${ext} », que Safari ne sait pas lire. Copiez le lien et ouvrez-le dans VLC (Fichier › Ouvrir un flux réseau).`);
  }
  if (live) {
    addRecent(item);
    nowNext(item, true).then((epg) => { if (state.current === item) { state.epg = epg; drawBanner(); } });
  }
}

/** Boutons pour la souris, en haut ; la TV utilise la télécommande. */
function drawTools() {
  const live = isLive();
  const tool = (ico, title, click) => `<div class="f btn" title="${title}" style="padding:1.1rem 1.4rem" ${on('player', click)}>${icon(ico)}</div>`;
  layers.player.clear();
  $('#pl-back').innerHTML = button('Retour', closePlayer, { ico: 'back', layer: 'player' });
  $('#pl-buttons').innerHTML = `${tool(video().paused ? 'play' : 'pause', 'Pause / lecture (Espace)', togglePause)}` +
    (live && state.playlist.length > 1 ? tool('list', 'Liste des chaînes (← →)', openChannelList) : '') +
    (state.airplay ? button('AirPlay', () => video().webkitShowPlaybackTargetPicker(), { layer: 'player' }) : '') +
    `${tool('more', 'Options (Entrée)', openMenu)}${tool('full', 'Plein écran (F)', toggleFullscreen)}`;
}

function drawBanner() {
  const item = state.current, v = video();
  if (!item) return;
  if (item.type !== 'live') {
    const total = isFinite(v.duration) ? v.duration : 0;
    $('#pl-banner').innerHTML = `<div class="vod-banner"><div class="t-title l1">${esc(item.name)}</div><div class="seek"><div class="bar"><i style="width:${total ? (v.currentTime / total) * 100 : 0}%"></i></div></div>` +
      `<div style="display:flex"><span class="grow">${duration(v.currentTime || 0)} / ${duration(total)}</span><span class="t-caption">${v.ended ? 'Terminé' : v.paused ? 'Espace : lecture' : 'Espace : pause'} · ◀ −10 s · ▶ +30 s · ▲▼ : options</span></div></div>`;
    return;
  }
  const { current, next } = state.epg || {};
  $('#pl-banner').innerHTML = `<div class="live-banner"><span class="t-display primary-text">${esc(item.num ?? '')}</span>${img(item.icon, item.name, 14, 8)}<div class="grow">` +
    `<div style="display:flex;align-items:center;gap:1.2rem"><span class="t-title l1">${esc(item.name)}</span>${favIcon(state.favs.has(item.key))}</div>` +
    (current ? `<div class="t-strong l1">${hhmm(current.start)} – ${hhmm(current.end)}&nbsp; ${esc(current.title)}</div>${bar((Date.now() - current.start) / (current.end - current.start), '42rem')}`
      : `<div class="t-caption">${state.epg ? 'Pas de guide des programmes' : '&nbsp;'}</div>`) +
    (next ? `<div class="t-caption l1">Ensuite ${hhmm(next.start)} : ${esc(next.title)}</div>` : '') + '</div><div class="right t-caption">' +
    (state.playlist.length > 1 ? `<div>${state.index + 1} / ${state.playlist.length}</div>` : '') +
    (item.archive ? '<div class="primary-text">Replay disponible (Entrée)</div>' : '') + '<div>▲▼ zapper · ◀▶ liste · Entrée : options</div></div></div>';
}

let bannerTimer = 0;
function showBanner(withTools = false) {
  const p = $('#player');
  p.classList.add('banner'); p.classList.remove('idle');
  if (withTools) p.classList.add('tools');
  clearTimeout(bannerTimer);
  bannerTimer = setTimeout(hideBanner, 5000);
}
function hideBanner() {
  // En pause, le bandeau d'un film reste affiché.
  if (state.current && !isLive() && video().paused) return;
  $('#player').classList.remove('banner', 'tools');
  $('#player').classList.add('idle');
}

function togglePause() { const v = video(); if (v.paused) v.play().catch(() => {}); else v.pause(); }
function seekBy(s) {
  const v = video();
  if (isFinite(v.duration) && v.duration > 0) v.currentTime = Math.min(v.duration - 1, Math.max(0, v.currentTime + s));
  drawBanner(); showBanner();
}
function toggleFullscreen() {
  const d = document, root = d.documentElement;
  if (d.fullscreenElement || d.webkitFullscreenElement) (d.exitFullscreen || d.webkitExitFullscreen).call(d);
  else (root.requestFullscreen || root.webkitRequestFullscreen)?.call(root);
}

// Surimpressions : liste des chaînes à gauche, options à droite, erreur, épisode suivant.

function showOverlay(sel, html) {
  $(sel).innerHTML = html;
  $(sel).hidden = false;
  $('#player').classList.remove('banner', 'tools', 'idle');
  ($(sel).querySelector('[data-first]') || $(sel).querySelector('[data-h]'))?.focus({ preventScroll: true });
}
function closeOverlays() {
  $('#pl-menu').hidden = $('#pl-list').hidden = true;
  if (!openOverlay()) { layers.overlay.clear(); document.activeElement?.blur(); }
}
const entry = (label, click, first) => `<div class="f l1" ${on('overlay', click, { first })}>${esc(label)}</div>`;

function openChannelList() {
  if (!isLive() || state.playlist.length < 2) return;
  closeOverlays();
  // Groupes énormes : on affiche les chaînes autour de la chaîne en cours.
  const from = Math.max(0, state.index - 200);
  showOverlay('#pl-list', `<div class="list">${state.playlist.slice(from, state.index + 300).map((it, i) => {
    const index = from + i, current = index === state.index;
    return `<div class="f${current ? ' on' : ''}" ${on('overlay', () => { state.index = index; startPlayback(it); }, { first: current })}>` +
      `<span class="t-caption" style="width:4.4rem;flex:none">${esc(it.num ?? '')}</span>${img(it.icon, it.name, 6.4, 3.6)}<span class="l1">${esc(it.name)}</span></div>`;
  }).join('')}</div>${button('Retour', closeOverlays, { ico: 'back', layer: 'overlay' })}`);
  $('#pl-list .on')?.scrollIntoView({ block: 'center' });
}

function openMenu() {
  const item = state.current;
  if (!item) return;
  closeOverlays();
  const v = video(), live = isLive(), target = favTarget(item);
  const channel = live ? item : item.channel;
  const close = (fn) => () => { closeOverlays(); fn(); };
  showOverlay('#pl-menu', '<div class="t-title">Options</div>' +
    entry(state.favs.has(target.key) ? 'Retirer des favoris' : 'Ajouter aux favoris', close(() => { toggleFav(target); drawBanner(); showBanner(); }), true) +
    (channel?.archive ? entry('Revoir un programme (replay)', () => { closePlayer(); if (route().name !== 'catchup') navigate('catchup', { channel }); }) : '') +
    (state.next ? entry(`Épisode suivant : ${state.next.label}`, close(playNextEpisode)) : '') +
    (live ? '' : entry('Depuis le début', close(() => { v.currentTime = 0; }))) +
    entry(`Piste audio (${audioTracks().length})`, audioMenu) +
    entry(`Sous-titres (${textTracks().some((t) => t.mode === 'showing') ? 'activés' : 'désactivés'})`, subtitleMenu) +
    (live && state.playlist.length > 1 ? entry('Liste des chaînes', openChannelList) : '') +
    (state.airplay ? entry('AirPlay', close(() => v.webkitShowPlaybackTargetPicker())) : '') +
    (isDockApp() ? entry('AirPlay (ouvrir dans Safari)', close(openInSafari)) : '') +
    (document.pictureInPictureEnabled ? entry("Image dans l'image", close(() => { v.requestPictureInPicture().catch(() => toast("Image dans l'image indisponible.")); })) : '') +
    entry('Copier le lien (pour VLC)', close(copyLink)) +
    entry('← Retour à la vidéo', closeOverlays) + entry('Quitter la lecture', closePlayer));
}

const trackName = (t, i) => t.label || LANGUAGES[trackLang(t)] || t.language || `Piste ${i + 1}`;
function audioMenu() {
  const tracks = audioTracks();
  layers.overlay.clear();
  showOverlay('#pl-menu', `<div class="t-title">Piste audio</div>${tracks.length ? '' : '<p style="padding-top:1rem">Aucune piste alternative.</p>'}` +
    tracks.map((t, i) => entry((t.enabled ? '● ' : '○ ') + trackName(t, i), () => { setAudio(t); audioMenu(); })).join('') + entry('← Retour', openMenu));
}
function subtitleMenu() {
  const tracks = textTracks();
  layers.overlay.clear();
  showOverlay('#pl-menu', `<div class="t-title">Sous-titres</div>${entry((tracks.some((t) => t.mode === 'showing') ? '○ ' : '● ') + 'Désactivés', () => { setSubtitles(null); subtitleMenu(); })}` +
    tracks.map((t, i) => entry((t.mode === 'showing' ? '● ' : '○ ') + trackName(t, i), () => { setSubtitles(t); subtitleMenu(); })).join('') + entry('← Retour', openMenu));
}

function showError(message) {
  $('#pl-spinner').hidden = true;
  $('#pl-menu').hidden = $('#pl-list').hidden = true;
  layers.overlay.clear();
  const b = (text, click, opt) => button(text, click, { layer: 'overlay', ...opt });
  showOverlay('#pl-error', `<div class="t-title error">Lecture impossible</div><p>${esc(message)}</p><div class="chips">` +
    b('Réessayer', () => startPlayback(state.current), { primary: true, first: true }) +
    (isLive() && state.playlist.length > 1 ? b('Chaîne suivante', () => zap(1)) : '') + b('Copier le lien', copyLink) + b('Retour', closePlayer) + '</div>');
}

async function copyLink() {
  const item = state.current; if (!item) return;
  // VLC lit le direct et le replay en MPEG-TS (.ts).
  const url = item.type === 'live' || item.type === 'catchup' ? streamUrl(item).replace(/\.m3u8$/, '.ts') : streamUrl(item);
  try { await navigator.clipboard.writeText(url); toast('Lien copié : collez-le dans VLC.'); } catch { prompt('Lien du flux :', url); }
}

/** Appli du Dock : le serveur local ouvre le flux dans Safari, dont le lecteur propose AirPlay. */
async function openInSafari() {
  const url = streamUrl(state.current);
  video().pause();
  try {
    const res = await fetch('/api/open-safari', {
      method: 'POST', headers: { 'Content-Type': 'application/json', 'X-MyIPTV': '1' }, body: JSON.stringify({ url }),
    });
    if (!res.ok) throw new Error(String(res.status));
    toast("Ouvert dans Safari : cliquez sur l'icône AirPlay du lecteur.");
  } catch {
    // Ancien serveur (sans l'API) : lien externe, ouvert par le navigateur par défaut.
    window.open(url, '_blank');
    toast('Relancez install-mac.command pour ouvrir directement dans Safari.');
  }
}

function zap(delta) {
  if (!isLive() || state.playlist.length < 2) return;
  state.index = (state.index + delta + state.playlist.length) % state.playlist.length;
  startPlayback(state.playlist[state.index]);
}

function savePosition() {
  const item = state.current, v = video();
  if (!item || (item.type !== 'vod' && item.type !== 'episode') || !isFinite(v.duration) || v.duration <= 0) return;
  if (v.currentTime / v.duration > 0.95) delete state.positions[item.key];
  else if (v.currentTime > 15) state.positions[item.key] = { t: v.currentTime, d: v.duration, at: Date.now(), ...(item.meta ? { meta: item.meta } : {}) };
  save(STORE.pos, state.positions);
}

function playNextEpisode() {
  const next = state.next;
  stopCountdown();
  if (!next) return;
  savePosition();
  playEpisode(next.series, next.episodes, next.episode);
}

function startCountdown() {
  if (!state.next) return;
  let left = COUNTDOWN_S;
  closeOverlays();
  const b = (text, click, opt) => button(text, click, { layer: 'overlay', ...opt });
  showOverlay('#pl-next', `<div class="t-caption primary-text">Épisode suivant</div><div class="t-title l2">${esc(state.next.label)}</div><div id="pl-left">Lecture dans ${left} s</div>` +
    `<div class="chips">${b('Lire maintenant', playNextEpisode, { primary: true, first: true })}${b('Annuler', stopCountdown)}</div>`);
  clearInterval(state.countdownTimer);
  state.countdownTimer = setInterval(() => {
    left -= 1;
    if (left <= 0) playNextEpisode(); else $('#pl-left').textContent = `Lecture dans ${left} s`;
  }, 1000);
}

function stopCountdown() {
  clearInterval(state.countdownTimer);
  state.countdownTimer = 0;
  $('#pl-next').hidden = true;
}

function closePlayer() {
  stopCountdown();
  savePosition();
  closeOverlays();
  $('#pl-error').hidden = true;
  clearTimeout(bannerTimer);
  const v = video();
  state.current = null;
  v.pause(); v.removeAttribute('src'); v.load();
  $('#player').hidden = true;
  refresh();   // récents et « Continuer à regarder » à jour
}

function bindPlayer() {
  const v = video(), player = $('#player');
  v.addEventListener('timeupdate', () => {
    const now = Date.now();
    if (now - state.saveTimer > 5000) { state.saveTimer = now; savePosition(); }
    if (state.current && !isLive() && player.classList.contains('banner')) drawBanner();
  });
  v.addEventListener('waiting', () => { if (state.current && $('#pl-error').hidden) $('#pl-spinner').hidden = false; });
  v.addEventListener('playing', () => { $('#pl-spinner').hidden = true; if (!$('#pl-error').hidden) { $('#pl-error').hidden = true; closeOverlays(); } });
  for (const name of ['play', 'pause']) {
    v.addEventListener(name, () => { if (state.current) { drawTools(); drawBanner(); showBanner(player.classList.contains('tools')); } });
  }
  v.addEventListener('ended', () => {
    savePosition();
    if (state.current?.type === 'episode' && state.next) startCountdown();
  });
  v.addEventListener('error', () => {
    if (!state.current || !$('#pl-error').hidden) return;
    showError({
      live: 'Lecture impossible pour cette chaîne (flux indisponible ou format non pris en charge par Safari).',
      catchup: 'Replay indisponible pour ce programme (archive expirée ou format non pris en charge). Essayez « Copier le lien » dans VLC.',
    }[state.current.type] || 'Lecture impossible dans Safari. Copiez le lien et ouvrez-le dans VLC.');
  });

  // AirPlay (Safari) : proposé seulement si un récepteur est disponible sur le réseau ; il lit lui-même l'adresse du flux.
  if (window.WebKitPlaybackTargetAvailabilityEvent) {
    v.addEventListener('webkitplaybacktargetavailabilitychanged', (e) => { state.airplay = e.availability === 'available'; if (state.current) drawTools(); });
    v.addEventListener('webkitcurrentplaybacktargetiswirelesschanged', () => {
      toast(v.webkitCurrentPlaybackTargetIsWireless ? 'Lecture en AirPlay' : 'Lecture sur ce Mac');
    });
  }

  player.addEventListener('mousemove', () => { if (!openOverlay()) showBanner(true); });
  v.addEventListener('click', () => { if (openOverlay()) { if (!$('#pl-menu').hidden || !$('#pl-list').hidden) closeOverlays(); } else if (!isLive()) togglePause(); });
  v.addEventListener('dblclick', toggleFullscreen);
  $('#pl-volume').addEventListener('input', (e) => { v.volume = Number(e.target.value); v.muted = false; });
  $('#pl-volume').addEventListener('change', (e) => e.target.blur());
  $('#pl-banner').addEventListener('click', (e) => {
    const track = e.target.closest('.seek');
    if (!track || !isFinite(v.duration)) return;
    const box = track.getBoundingClientRect();
    v.currentTime = ((e.clientX - box.left) / box.width) * v.duration;
    drawBanner();
  });
}

/** Touches du lecteur, comme la télécommande : ▲▼ zapper, ◀▶ liste ou avance, Entrée options ou pause. */
function playerKey(e) {
  const live = isLive();
  const keys = {
    ArrowUp: () => (live ? zap(-1) : openMenu()),
    ArrowDown: () => (live ? zap(1) : openMenu()),
    ArrowLeft: () => (live ? openChannelList() : seekBy(-10)),
    ArrowRight: () => (live ? openChannelList() : seekBy(30)),
    Enter: () => { if (live) openMenu(); else { togglePause(); showBanner(); } },
    ' ': togglePause,
    f: toggleFullscreen,
    m: () => { video().muted = !video().muted; toast(video().muted ? 'Son coupé' : 'Son activé'); },
    Escape: closePlayer,
  };
  const run = keys[e.key];
  if (!run) return;
  e.preventDefault();
  if (!e.repeat || (!live && /^Arrow(Left|Right)$/.test(e.key))) run();
}

// ---------------------------------------------------------------------------
// Souris et clavier
// ---------------------------------------------------------------------------

/** Couche active : dialogue, surimpression du lecteur, ou écran. */
const activeLayer = () => (!$('#dialog').hidden ? $('#dialog') : !$('#player').hidden ? $(openOverlay() || '#pl-tools') : $('#screen'));

/** Déplace la sélection avec les flèches, comme avec la télécommande. */
function moveFocus(key) {
  const root = activeLayer();
  const all = [...root.querySelectorAll('[data-h], input')];
  const current = root.contains(document.activeElement) ? document.activeElement : null;
  if (!current?.matches('[data-h], input')) {
    // Rien de sélectionné (clic dans le vide) : on reprend au dernier élément utilisé.
    const last = root.id === 'screen' && route().focus && root.querySelector(`[data-k="${CSS.escape(route().focus)}"]`);
    (last || all[0])?.focus();
    return;
  }
  const a = current.getBoundingClientRect();
  const vertical = key === 'ArrowUp' || key === 'ArrowDown';
  let best = null, bestScore = Infinity;
  for (const el of all) {
    if (el === current) continue;
    const b = el.getBoundingClientRect();
    const ahead = { ArrowUp: a.top - b.bottom, ArrowDown: b.top - a.bottom, ArrowLeft: a.left - b.right, ArrowRight: b.left - a.right }[key];
    if (ahead < -8) continue;
    const gap = vertical ? Math.max(0, b.left - a.right, a.left - b.right) : Math.max(0, b.top - a.bottom, a.top - b.bottom);
    const center = vertical ? Math.abs((a.left + a.right - b.left - b.right) / 2) : Math.abs((a.top + a.bottom - b.top - b.bottom) / 2);
    const score = Math.max(0, ahead) + gap * (vertical ? 1 : 4) + center * 0.1;
    if (score < bestScore) { best = el; bestScore = score; }
  }
  if (!best) { if (key === 'ArrowUp') $('#screen .scroll')?.scrollTo({ top: 0 }); return; }
  best.focus({ preventScroll: true });
  best.scrollIntoView({ block: 'nearest', inline: 'nearest' });
}

function bind() {
  $('#login-form').addEventListener('submit', onLogin);
  bindPlayer();

  document.addEventListener('click', (e) => {
    const el = e.target.closest('[data-h]');
    if (el) actionsOf(el)?.click();
    else if (e.target === $('#dialog')) closeDialog();
  });
  // Clic droit : le menu d'options.
  document.addEventListener('contextmenu', (e) => {
    const menu = e.target.closest('[data-h]') && actionsOf(e.target.closest('[data-h]'))?.menu;
    if (menu) { e.preventDefault(); menu(); }
  });

  // La souris déplace la même sélection que les flèches (sauf pendant une saisie, ou si la page défile sous le pointeur).
  let x = -1, y = -1;
  document.addEventListener('mousemove', (e) => {
    if (e.screenX === x && e.screenY === y) return;
    x = e.screenX; y = e.screenY;
    const el = e.target.closest?.('[data-h]');
    if (el && el !== document.activeElement && document.activeElement?.tagName !== 'INPUT' && activeLayer().contains(el)) el.focus({ preventScroll: true });
  });
  document.addEventListener('focusin', (e) => {
    const el = e.target.closest('#screen [data-h]');
    if (!el) return;
    if (el.dataset.k) route().focus = el.dataset.k;
  });

  // Images : les initiales restent tant que l'image n'est pas chargée.
  document.addEventListener('load', (e) => { if (e.target.tagName === 'IMG') e.target.closest('.img')?.classList.add('loaded'); }, true);
  document.addEventListener('error', (e) => { if (e.target.tagName === 'IMG' && e.target.closest('.img')) e.target.remove(); }, true);

  document.addEventListener('keydown', (e) => {
    if (e.metaKey || e.ctrlKey || e.altKey || $('#screen').hidden) return;
    const dialog = !$('#dialog').hidden, player = !$('#player').hidden, overlay = player && openOverlay();
    if (player && !dialog && !overlay) { playerKey(e); return; }
    if (e.key === 'Escape') {
      e.preventDefault();
      if (dialog) closeDialog();
      else if (overlay === '#pl-next') stopCountdown();
      else if (overlay === '#pl-error') closePlayer();
      else if (overlay) closeOverlays();
      else back();
      return;
    }
    const input = e.target.tagName === 'INPUT';
    if (/^Arrow/.test(e.key)) {
      if (input && /Left|Right/.test(e.key) && e.target.value) return;
      e.preventDefault(); moveFocus(e.key);
    } else if ((e.key === 'Enter' || e.key === ' ') && !input) {
      const el = document.activeElement?.closest('[data-h]');
      if (el) { e.preventDefault(); if (!e.repeat) actionsOf(el)?.click(); }
    }
  });
}

// ---------------------------------------------------------------------------
// Démarrage
// ---------------------------------------------------------------------------

async function init() {
  state.cfg = load(STORE.cfg, null);
  state.favs = new Map(load(STORE.favs, []).map((it) => [it.key, it]));
  state.positions = load(STORE.pos, {});
  state.recents = load(STORE.recents, []);
  state.groups = load(STORE.groups, {});
  state.rules = load(STORE.rules, []);
  state.startOnFavorite = load(STORE.startFav, false);
  const sort = load(STORE.sort, null);
  if (Object.hasOwn(SORTS, sort)) state.sort = sort;
  state.lang = { ...state.lang, ...load(STORE.lang, {}) };
  bind();
  if (!state.cfg) { showLogin(); return; }
  startApp();
  if (state.startOnFavorite) {
    const token = renderToken;
    try { await catalog('live'); } catch { return; }
    const first = favoriteGroups('live')[0];
    if (first && token === renderToken) { stack.push({ name: 'live' }); openGroup(first); }
  }
}

init();
