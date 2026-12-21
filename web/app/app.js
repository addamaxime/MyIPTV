/*
 * myIPTV pour Mac — lecteur Xtream Codes dans Safari, servi en local (http://localhost).
 * Tout reste dans ce navigateur (localStorage) : identifiants, favoris, groupes, historique, positions.
 * Direct et replay : HLS (.m3u8) lu nativement par Safari (son Dolby compris). Films / séries : fichier direct.
 */
'use strict';

const PAGE = 200;            // éléments affichés par tranche (défilement infini)
const RECENTS_MAX = 30;
const COUNTDOWN_S = 10;
const STORE = {
  cfg: 'myiptv.cfg', favs: 'myiptv.favs', pos: 'myiptv.pos', tab: 'myiptv.tab',
  recents: 'myiptv.recents', groups: 'myiptv.groups', sort: 'myiptv.sort', lang: 'myiptv.lang',
};

const $ = (sel) => document.querySelector(sel);

const state = {
  cfg: null,              // { server, username, password }
  tab: 'live',            // 'live', 'vod', 'series' ou 'favorites' ('vod' et 'series' forment la section Films & Séries)
  catalog: {},            // type -> { categories, items, byCat, byKey }
  category: null,         // id de catégorie, '*' (tout) ou 'recent'
  showHidden: false,
  query: '',
  sort: 'RATING_DESC',    // tri des films et séries (clé de SORTS)
  lang: { audio: 'fr', subtitles: 'auto' },   // langue préférée ('' : défaut de la vidéo) ; sous-titres : 'auto', 'off' ou langue
  shown: [],
  rendered: 0,
  favs: new Map(),        // clé -> élément
  positions: {},          // clé -> { t, d, at, meta? }
  recents: [],            // chaînes regardées, la plus récente d'abord
  groups: {},             // 'type:catId' -> { fav, order, hidden }
  // Lecteur
  playlist: [],
  index: 0,
  current: null,
  saveTimer: 0,
  next: null,             // épisode suivant : { episode, label }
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

async function api(action, params = {}, cfg = state.cfg) {
  const q = new URLSearchParams({ username: cfg.username, password: cfg.password, ...params });
  if (action) q.set('action', action);
  const res = await fetch(`${cfg.server}/player_api.php?${q}`, { cache: 'no-store' });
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
    .map((c) => ({ id: String(c.category_id), name: c.category_name, count: byCat.get(String(c.category_id))?.length || 0 }))
    .filter((c) => c.count > 0);
  // Comme l'application TV : un titre sans groupe connu reste accessible dans un groupe de secours.
  const known = new Set(categories.map((c) => c.id));
  for (const [id, list] of byCat) {
    if (!known.has(id)) categories.push({ id, name: ['', 'null', 'undefined'].includes(id) ? 'Sans catégorie' : `Autres (${id})`, count: list.length });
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
// Groupes : favoris, masqués
// ---------------------------------------------------------------------------

const groupKey = (catId, type = state.tab) => `${type}:${catId}`;
const groupPref = (catId, type = state.tab) => state.groups[groupKey(catId, type)] || {};
/** Identifiants des groupes masqués d'un type déjà chargé. */
const hiddenCategories = (type) => new Set((state.catalog[type]?.categories || []).filter((c) => groupPref(c.id, type).hidden).map((c) => c.id));
const isVodTab = (tab = state.tab) => tab === 'vod' || tab === 'series';

function setGroup(catId, patch) {
  const key = groupKey(catId);
  const next = { ...(state.groups[key] || {}), ...patch };
  if (!next.fav && !next.hidden) delete state.groups[key]; else state.groups[key] = next;
  save(STORE.groups, state.groups);
}

/** Catégories : favoris d'abord (ordre d'ajout), puis les autres dans l'ordre du serveur, puis les masquées. */
function orderedCategories(categories) {
  const favs = categories.filter((c) => groupPref(c.id).fav && !groupPref(c.id).hidden)
    .sort((a, b) => (groupPref(a.id).order || 0) - (groupPref(b.id).order || 0));
  const others = categories.filter((c) => !groupPref(c.id).fav && !groupPref(c.id).hidden);
  const hidden = categories.filter((c) => groupPref(c.id).hidden);
  return { favs, others, hidden };
}

// ---------------------------------------------------------------------------
// Écrans
// ---------------------------------------------------------------------------

function showLogin(message) {
  $('#main').hidden = true;
  $('#home').hidden = true;
  $('#login').hidden = false;
  const form = $('#login-form');
  if (state.cfg) { form.server.value = state.cfg.server; form.username.value = state.cfg.username; }
  const err = $('#login-error');
  err.textContent = message || ''; err.hidden = !message;
  (state.cfg ? form.password : form.server).focus();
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
  const button = form.querySelector('button');
  button.disabled = true; button.textContent = 'Connexion…';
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
    button.disabled = false; button.textContent = 'Se connecter';
  }
}

function startApp() {
  $('#login').hidden = true;
  showHome();
}

/** Accueil : les deux blocs « Chaînes » et « Films & Séries » (plus Favoris et Réglages). */
function showHome() {
  $('#main').hidden = true;
  $('#home').hidden = false;
  document.querySelector('#home .block').focus();
}

/** Ouvre une section en plein écran : 'live', 'vod' (Films & Séries) ou 'favorites'. */
function openSection(section) {
  $('#home').hidden = true;
  $('#main').hidden = false;
  // Films & Séries : on rouvre le dernier des deux onglets utilisé.
  const lastTab = load(STORE.tab, 'vod');
  selectTab(section === 'vod' ? (isVodTab(lastTab) ? lastTab : 'vod') : section);
}

async function selectTab(tab) {
  state.tab = tab; state.category = null; state.query = ''; state.showHidden = false;
  if (isVodTab(tab)) save(STORE.tab, tab);
  failedVodCatalogs.clear();
  $('#search').value = '';
  $('#tabs').hidden = !isVodTab(tab);
  $('#section-title').textContent = isVodTab(tab) ? 'Films & Séries' : tab === 'live' ? 'Chaînes' : 'Favoris';
  document.querySelectorAll('.tab').forEach((b) => b.classList.toggle('active', b.dataset.tab === tab));
  // Recherche propre à la section : chaînes seulement, ou films et séries ensemble.
  $('#search').placeholder = isVodTab(tab) ? 'Rechercher un film ou une série…' : tab === 'live' ? 'Rechercher une chaîne…' : 'Rechercher dans les favoris…';
  if (tab === 'favorites') { renderCategories(); renderView(); return; }
  $('#categories').innerHTML = '<p class="muted">Chargement…</p>';
  $('#items-list').innerHTML = '';
  $('#items-header').innerHTML = '';
  // Réponse arrivée après un changement de section ou de compte : elle ne concerne plus l'écran affiché.
  const cfg = state.cfg;
  const stale = () => state.tab !== tab || state.cfg !== cfg;
  try {
    const data = await catalog(tab);
    if (stale()) return;
    const { favs, others } = orderedCategories(data.categories);
    state.category = tab === 'live' && state.recents.length ? 'recent' : (favs[0] || others[0])?.id ?? '*';
    renderCategories();
    renderView();
  } catch (e) {
    if (stale()) return;
    $('#categories').innerHTML = `<p class="error">${esc(e.message || 'Chargement impossible.')}</p>`;
  }
}

function categoryHtml(c, kind) {
  const pref = groupPref(c.id);
  const actions = kind === 'hidden'
    ? `<button class="mini" data-unhide="${esc(c.id)}" title="Réafficher ce groupe">Réafficher</button>`
    : `<button class="mini${pref.fav ? ' on' : ''}" data-groupfav="${esc(c.id)}" title="${pref.fav ? 'Retirer des groupes favoris' : 'Groupe favori'}">${pref.fav ? '★' : '☆'}</button>` +
      `<button class="mini" data-hide="${esc(c.id)}" title="Masquer ce groupe">✕</button>`;
  return `<div class="cat${kind === 'hidden' ? ' hidden-cat' : ''}" tabindex="0" data-cat="${esc(c.id)}">` +
    `<span class="cat-name">${pref.fav ? '★ ' : ''}${esc(c.name)}</span>` +
    `<span class="cat-actions">${actions}</span><span class="count">${c.count}</span></div>`;
}

function renderCategories() {
  const box = $('#categories');
  if (state.tab === 'favorites') { box.innerHTML = '<p class="muted">Chaînes, films et séries marqués d\'une étoile ☆.</p>'; return; }
  const data = state.catalog[state.tab];
  if (!data) return;
  const { favs, others, hidden } = orderedCategories(data.categories);
  const parts = [];
  if (state.tab === 'live') parts.push(`<div class="cat special" tabindex="0" data-cat="recent"><span class="cat-name">Récents</span><span class="count">${state.recents.length}</span></div>`);
  parts.push(`<div class="cat special" tabindex="0" data-cat="*"><span class="cat-name">Tout</span><span class="count">${data.items.length}</span></div>`);
  if (favs.length) parts.push('<div class="cat-sep"></div>', ...favs.map((c) => categoryHtml(c, 'fav')));
  parts.push('<div class="cat-sep"></div>', ...others.map((c) => categoryHtml(c, 'other')));
  if (hidden.length) {
    parts.push(`<button class="ghost toggle-hidden" data-togglehidden>${state.showHidden ? 'Cacher' : 'Afficher'} les groupes masqués (${hidden.length})</button>`);
    if (state.showHidden) parts.push(...hidden.map((c) => categoryHtml(c, 'hidden')));
  }
  box.innerHTML = parts.join('');
  markActiveCategory();
}

function markActiveCategory() {
  document.querySelectorAll('.cat').forEach((b) => b.classList.toggle('active', b.dataset.cat === state.category));
}

/** Tris des films et séries, comme sur la TV : les titres sans note passent en dernier. */
const byName = (a, b) => (a.norm < b.norm ? -1 : a.norm > b.norm ? 1 : 0);
const SORTS = {
  RATING_DESC: { label: 'Mieux notés', compare: (a, b) => b.score - a.score },
  RATING_ASC: { label: 'Moins bien notés', compare: (a, b) => (a.score || Infinity) - (b.score || Infinity) || 0 },
  NAME_ASC: { label: 'A → Z', compare: byName },
  NAME_DESC: { label: 'Z → A', compare: (a, b) => byName(b, a) },
};

/** Calcule la liste affichée (catégorie, recherche, récents ou favoris) puis l'affiche par tranches. */
function renderView() {
  const q = norm(state.query);
  let list, title;
  if (state.tab === 'favorites') {
    list = [...state.favs.values()];
    if (q) list = list.filter((it) => matches(it, q));
    title = 'Favoris';
  } else {
    const data = state.catalog[state.tab];
    if (!data) return;
    const hidden = hiddenCategories(state.tab);
    if (q && isVodTab()) {
      // Films & Séries : la recherche porte sur les deux catalogues, quel que soit l'onglet affiché.
      list = ['vod', 'series'].flatMap((type) => {
        const hiddenOfType = hiddenCategories(type);
        return (state.catalog[type]?.items || []).filter((it) => !hiddenOfType.has(it.cat) && matches(it, q));
      });
      title = `Films et séries pour « ${state.query.trim()} »`;
      loadOtherVodCatalog();
    } else if (q) {
      list = data.items.filter((it) => !hidden.has(it.cat) && matches(it, q));
      title = `Résultats pour « ${state.query.trim()} »`;
    } else if (state.category === 'recent') {
      list = state.recents.map((r) => data.byKey.get(r.key) || r);
      title = 'Récents';
    } else if (state.category === '*' || state.category === null) {
      list = data.items.filter((it) => !hidden.has(it.cat));
      title = 'Tout';
    } else {
      list = data.byCat.get(state.category) || [];
      title = data.categories.find((c) => c.id === state.category)?.name || '';
    }
  }

  if (isVodTab()) list = [...list].sort(SORTS[state.sort].compare);
  state.shown = list;
  state.rendered = 0;
  $('#items').scrollTop = 0;
  const extra = state.tab === 'live' && state.category === 'recent' && !q && list.length
    ? '<button class="ghost" data-clearrecents>Vider l\'historique</button>' : '';
  $('#items-header').innerHTML = `<h2>${esc(title)}</h2><span class="muted">${list.length} élément${list.length > 1 ? 's' : ''}</span>${extra}` +
    (isVodTab() ? `<div class="sorts">${Object.entries(SORTS).map(([id, s]) =>
      `<button class="tab${id === state.sort ? ' active' : ''}" data-sort="${id}">${s.label}</button>`).join('')}</div>` : '');

  if (state.tab === 'favorites') {
    // Favoris (liste courte) : chaînes en lignes, films et séries en affiches.
    const lives = list.filter((it) => it.type === 'live');
    const others = list.filter((it) => it.type !== 'live');
    $('#items-list').innerHTML =
      (lives.length ? `<h3 class="section-title">Chaînes</h3><div>${lives.map(itemHtml).join('')}</div>` : '') +
      (others.length ? `<h3 class="section-title">Films et séries</h3><div class="grid">${others.map(itemHtml).join('')}</div>` : '') +
      (list.length ? '' : '<p class="empty">Aucun favori : cliquez sur ☆ à côté d\'une chaîne, d\'un film ou d\'une série.</p>');
    state.rendered = list.length;
    return;
  }
  const isGrid = state.tab === 'vod' || state.tab === 'series';
  const continueRow = isGrid && !q ? continueWatchingHtml() : '';
  $('#items-list').innerHTML = continueRow + `<div id="items-grid" class="${isGrid ? 'grid' : ''}"></div>` +
    (list.length ? '' : `<p class="empty">${state.category === 'recent' ? 'Aucune chaîne regardée pour le moment.' : 'Rien à afficher.'}</p>`);
  renderMore();
}

const failedVodCatalogs = new Set();   // catalogues dont le chargement pour la recherche a échoué

/** Recherche Films & Séries : charge le catalogue de l'autre onglet (une fois), puis complète les résultats. */
function loadOtherVodCatalog() {
  const other = state.tab === 'vod' ? 'series' : 'vod';
  if (state.catalog[other] || failedVodCatalogs.has(other)) return;
  const tab = state.tab;
  catalog(other).then(() => {
    if (state.tab === tab && state.query && !$('#main').hidden) renderView();
  }).catch(() => {
    // Un seul essai par ouverture de section : sinon chaque lettre tapée relancerait le téléchargement.
    failedVodCatalogs.add(other);
    toast(other === 'vod' ? 'Films indisponibles : recherche limitée aux séries.' : 'Séries indisponibles : recherche limitée aux films.');
  });
}

function renderMore() {
  const box = $('#items-grid');
  if (!box || state.rendered >= state.shown.length) return;
  const slice = state.shown.slice(state.rendered, state.rendered + PAGE);
  box.insertAdjacentHTML('beforeend', slice.map(itemHtml).join(''));
  state.rendered += slice.length;
}

function imgHtml(src) {
  return src
    ? `<img src="${esc(src)}" alt="" loading="lazy" onerror="this.replaceWith(Object.assign(document.createElement('div'),{className:'noimg'}))">`
    : '<div class="noimg"></div>';
}

function starHtml(key) {
  const fav = state.favs.has(key);
  return `<button class="star${fav ? ' on' : ''}" data-fav="${esc(key)}" title="${fav ? 'Retirer des favoris' : 'Ajouter aux favoris'}">${fav ? '★' : '☆'}</button>`;
}

function itemHtml(it) {
  if (it.type === 'live') {
    const replay = it.archive ? `<button class="pill replay" data-replay="${esc(it.key)}" title="Revoir un programme passé">Revoir</button>` : '';
    const forgetBtn = state.tab === 'live' && state.category === 'recent' && !state.query
      ? `<button class="pill" data-unrecent="${esc(it.key)}" title="Retirer des récents">Retirer</button>` : '';
    return `<div class="row" tabindex="0" data-key="${esc(it.key)}"><span class="num">${esc(it.num ?? '')}</span>${imgHtml(it.icon)}` +
      `<span class="name">${esc(it.name)}</span><span class="actions">${replay}${forgetBtn}</span>${starHtml(it.key)}</div>`;
  }
  const pos = state.positions[it.key];
  const progress = pos && pos.d ? `<div class="progress"><i style="width:${Math.min(100, pct(pos) * 100)}%"></i></div>` : '';
  const sub = it.type === 'series' ? 'Série' : 'Film';
  return `<div class="poster" tabindex="0" data-key="${esc(it.key)}">${imgHtml(it.icon)}${starHtml(it.key)}` +
    `<div class="title">${esc(it.name)}</div><div class="sub">${[sub, esc(ratingLabel(it.rating))].filter(Boolean).join(' · ')}</div>${progress}</div>`;
}

// ---------------------------------------------------------------------------
// « Continuer à regarder » (films et épisodes en cours)
// ---------------------------------------------------------------------------

/** Entrées en cours pour l'onglet courant ; une série n'apparaît qu'une fois (dernier épisode). */
function continueEntries() {
  const data = state.catalog[state.tab];
  if (!data) return [];
  const out = [];
  const seenSeries = new Set();
  Object.entries(state.positions)
    .filter(([, p]) => canResume(p))
    .sort((a, b) => b[1].at - a[1].at)
    .forEach(([key, p]) => {
      if (state.tab === 'vod' && key.startsWith('vod:') && data.byKey.has(key)) {
        out.push({ key, item: data.byKey.get(key), p });
      } else if (state.tab === 'series' && key.startsWith('ep:') && p.meta && !seenSeries.has(p.meta.seriesKey)) {
        seenSeries.add(p.meta.seriesKey);
        out.push({ key, item: p.meta, p });
      }
    });
  return out.slice(0, 12);
}

function continueWatchingHtml() {
  const entries = continueEntries();
  if (!entries.length) return '';
  const cards = entries.map(({ key, item, p }) => {
    const isEp = key.startsWith('ep:');
    const label = `${isEp ? item.label : 'Film'} · ${Math.round(pct(p) * 100)} %`;
    return `<div class="poster" tabindex="0" data-resume="${esc(key)}">${imgHtml(isEp ? item.seriesIcon : item.icon)}` +
      `<button class="forget" data-forget="${esc(key)}" title="Retirer de l'historique">✕</button>` +
      `<div class="title">${esc(isEp ? item.seriesName : item.name)}</div><div class="sub">${esc(label)}</div>` +
      `<div class="progress"><i style="width:${Math.min(100, pct(p) * 100)}%"></i></div></div>`;
  }).join('');
  return `<h3 class="section-title">Continuer à regarder</h3><div class="grid" style="margin-bottom:24px">${cards}</div><h3 class="section-title">Catalogue</h3>`;
}

function resumeEntry(key) {
  const p = state.positions[key];
  if (!p) return;
  if (key.startsWith('ep:')) {
    const m = p.meta;
    openSeries({ key: m.seriesKey, id: m.seriesId, name: m.seriesName, icon: m.seriesIcon, type: 'series' }, key.slice(3));
  } else {
    const it = state.catalog.vod?.byKey.get(key);
    if (it) play(it, [it]);
  }
}

/** Efface la progression ; pour une série, celle de tous ses épisodes. */
function forget(key) {
  const seriesKey = state.positions[key]?.meta?.seriesKey;
  for (const [k, v] of Object.entries(state.positions)) {
    if (k === key || (seriesKey && v.meta?.seriesKey === seriesKey)) delete state.positions[k];
  }
  save(STORE.pos, state.positions);
  renderView();
}

// ---------------------------------------------------------------------------
// Favoris, récents
// ---------------------------------------------------------------------------

function findItem(key) {
  if (state.favs.has(key)) return state.favs.get(key);
  const type = key.split(':')[0];
  return state.catalog[type]?.byKey.get(key) || state.recents.find((r) => r.key === key);
}

function toggleFav(key, known) {
  if (state.favs.has(key)) {
    state.favs.delete(key);
  } else {
    const it = known || findItem(key);
    if (!it) return;
    state.favs.set(key, it);
  }
  save(STORE.favs, [...state.favs.values()]);
  document.querySelectorAll(`[data-fav="${CSS.escape(key)}"]`).forEach((b) => {
    const on = state.favs.has(key);
    b.classList.toggle('on', on); b.textContent = on ? '★' : '☆';
  });
  if (state.tab === 'favorites') renderView();
}

function addRecent(item) {
  state.recents = [item, ...state.recents.filter((r) => r.key !== item.key)].slice(0, RECENTS_MAX);
  save(STORE.recents, state.recents);
}

function removeRecent(key) {
  state.recents = state.recents.filter((r) => r.key !== key);
  save(STORE.recents, state.recents);
  renderCategories(); renderView();
}

function openItem(key) {
  const it = findItem(key);
  if (!it) return;
  if (it.type === 'series') openSeries(it);
  else if (it.type === 'vod') openMovie(it);
  else {
    const lives = state.shown.filter((x) => x.type === 'live');
    play(it, lives.length ? lives : [it]);
  }
}

// ---------------------------------------------------------------------------
// Fenêtre générique (fiche film, série, replay, réglages)
// ---------------------------------------------------------------------------

let modalHandlers = {};
let modalToken = 0;          // ignore les réponses d'une fenêtre déjà refermée ou remplacée

function openModal(title, html) {
  modalHandlers = {};
  if (document.activeElement && document.activeElement !== document.body) document.activeElement.blur();
  $('#modal-title').textContent = title;
  $('#modal-body').innerHTML = html;
  $('#modal').hidden = false;
  return ++modalToken;
}
function closeModal() { $('#modal').hidden = true; modalToken++; }
const modalStale = (token) => token !== modalToken || $('#modal').hidden;

// ---------------------------------------------------------------------------
// Fiche film
// ---------------------------------------------------------------------------

async function openMovie(movie) {
  const token = openModal(movie.name, '<p class="muted">Chargement…</p>');
  let info = {};
  try { info = (await api('get_vod_info', { vod_id: movie.id }))?.info || {}; } catch { /* fiche facultative */ }
  if (modalStale(token)) return;
  const pos = state.positions[movie.key];
  const meta = [String(info.releasedate || '').slice(0, 4), info.duration, info.genre, ratingLabel(info.rating) || ratingLabel(movie.rating)]
    .filter(Boolean).map(esc).join('  ·  ');
  const buttons = canResume(pos)
    ? `<button class="primary" data-act="resume">Reprendre (${duration(pos.t)})</button><button data-act="start">Depuis le début</button>`
    : '<button class="primary" data-act="start">Lecture</button>';
  const poster = info.movie_image || movie.icon;
  $('#modal-body').innerHTML = `<div class="detail">${poster ? `<img src="${esc(poster)}" alt="">` : ''}<div>` +
    (meta ? `<p class="muted">${meta}</p>` : '') +
    (info.plot ? `<p>${esc(info.plot)}</p>` : '') +
    (info.director ? `<p class="muted">Réalisation : ${esc(info.director)}</p>` : '') +
    (info.cast ? `<p class="muted">Avec : ${esc(info.cast)}</p>` : '') +
    `<div class="row-buttons">${buttons}<button data-act="fav">${state.favs.has(movie.key) ? 'Retirer des favoris' : 'Ajouter aux favoris'}</button>` +
    (pos ? '<button data-act="forget">Retirer de l\'historique</button>' : '') + '</div></div></div>';
  modalHandlers = {
    resume: () => { closeModal(); play(movie, [movie]); },
    start: () => { closeModal(); delete state.positions[movie.key]; save(STORE.pos, state.positions); play(movie, [movie]); },
    fav: () => { toggleFav(movie.key, movie); openMovie(movie); },
    forget: () => { forget(movie.key); openMovie(movie); },
  };
}

// ---------------------------------------------------------------------------
// Séries
// ---------------------------------------------------------------------------

let seriesData = null;

/** Ouvre la fiche ; si [resumeEpisodeId], relance directement cet épisode à sa position. */
async function openSeries(series, resumeEpisodeId) {
  const token = openModal(series.name, '<p class="muted">Chargement…</p>');
  try {
    const info = await api('get_series_info', { series_id: series.id });
    if (modalStale(token)) return;
    const seasons = Object.keys(info.episodes || {}).sort((a, b) => Number(a) - Number(b));
    const episodes = seasons.flatMap((s) => (info.episodes[s] || [])
      .map((e) => ({ ...e, season: s }))   // clé du serveur telle quelle (« 1 » ou « 01 »)
      .sort((a, b) => Number(a.episode_num) - Number(b.episode_num)));
    seriesData = { series, seasons, episodes };
    if (resumeEpisodeId) {
      const e = episodes.find((x) => String(x.id) === String(resumeEpisodeId));
      if (e) { playEpisode(e); return; }
    }
    if (!seasons.length) { $('#modal-body').innerHTML = '<p class="empty">Aucun épisode.</p>'; return; }
    const hasProgress = episodes.some((e) => state.positions[`ep:${e.id}`]);
    $('#modal-body').innerHTML =
      `<div class="row-buttons"><button data-act="fav">${state.favs.has(series.key) ? 'Retirer des favoris' : 'Ajouter aux favoris'}</button>` +
      (hasProgress ? '<button data-act="forget">Retirer de l\'historique</button>' : '') + '</div>' +
      `<div class="chips">${seasons.map((s) => `<button data-season="${esc(s)}">Saison ${esc(s)}</button>`).join('')}</div><div id="episodes"></div>`;
    modalHandlers = {
      fav: () => { toggleFav(series.key, series); openSeries(series); },
      forget: () => {
        episodes.forEach((e) => delete state.positions[`ep:${e.id}`]);
        save(STORE.pos, state.positions); renderView(); openSeries(series);
      },
    };
    const lastSeen = Object.values(state.positions).filter((p) => p.meta?.seriesKey === series.key).sort((a, b) => b.at - a.at)[0];
    showSeason(lastSeen && seasons.includes(String(lastSeen.meta.season)) ? String(lastSeen.meta.season) : seasons[0]);
  } catch (e) {
    if (!modalStale(token)) $('#modal-body').innerHTML = `<p class="error">${esc(e.message || 'Fiche indisponible.')}</p>`;
  }
}

function showSeason(season) {
  document.querySelectorAll('[data-season]').forEach((b) => b.classList.toggle('active', b.dataset.season === String(season)));
  const eps = seriesData.episodes.filter((e) => String(e.season) === String(season));
  $('#episodes').innerHTML = eps.map((e) => {
    const p = state.positions[`ep:${e.id}`];
    const done = p && pct(p) > 0.01 ? `<span class="ep-progress">${Math.round(pct(p) * 100)} %</span>` : '';
    return `<div class="episode" tabindex="0" data-episode="${esc(e.id)}"><span class="ep-num">É${esc(e.episode_num)}</span><span>${esc(e.title || '')}</span>${done}</div>`;
  }).join('');
}

function episodeItem(e) {
  const s = seriesData.series;
  const label = `S${Number(e.season)} É${e.episode_num}`;
  return {
    key: `ep:${e.id}`, type: 'episode', id: String(e.id), ext: e.container_extension,
    name: `${s.name} — ${label}${e.title ? ' : ' + e.title : ''}`,
    meta: { seriesKey: s.key, seriesId: s.id, seriesName: s.name, seriesIcon: s.icon, season: e.season, label },
  };
}

function playEpisode(e) {
  closeModal();
  const index = seriesData.episodes.indexOf(e);
  const next = seriesData.episodes[index + 1];
  state.next = next ? { episode: next, label: `S${Number(next.season)} É${next.episode_num}${next.title ? ' : ' + next.title : ''}` } : null;
  play(episodeItem(e), []);
}

// ---------------------------------------------------------------------------
// Replay (catch-up)
// ---------------------------------------------------------------------------

/** « 2026-11-27 20:00:00 » (heure du serveur) → « 2026-11-27:20-00 » (format timeshift). */
function timeshiftStart(text) {
  const m = /^(\d{4}-\d{2}-\d{2})[ T](\d{2}):(\d{2})/.exec(String(text || '').trim());
  return m ? `${m[1]}:${m[2]}-${m[3]}` : null;
}

async function openReplay(channel) {
  const token = openModal(`Revoir — ${channel.name}`, '<p class="muted">Chargement du guide…</p>');
  try {
    const data = await api('get_simple_data_table', { stream_id: channel.id });
    if (modalStale(token)) return;
    const now = Date.now();
    const all = (data.epg_listings || []).map((e) => ({
      title: b64(e.title || ''),
      start: Number(e.start_timestamp) * 1000,
      end: Number(e.stop_timestamp) * 1000,
      server: timeshiftStart(e.start),
      flag: e.has_archive === undefined ? null : String(e.has_archive) === '1',
    })).filter((e) => e.server && e.start <= now);
    // Si le serveur indique has_archive, on ne garde que les programmes archivés.
    const withFlag = all.some((e) => e.flag !== null);
    const seen = new Set();
    const programs = (withFlag ? all.filter((e) => e.flag) : all)
      .filter((e) => !seen.has(e.start) && seen.add(e.start))
      .sort((a, b) => b.start - a.start);
    if (!programs.length) { $('#modal-body').innerHTML = '<p class="empty">Aucun programme disponible en replay.</p>'; return; }
    const days = [...new Set(programs.map((p) => dayLabel(p.start)))];
    $('#modal-body').innerHTML = `<div class="chips">${days.map((d) => `<button data-day="${esc(d)}">${esc(d)}</button>`).join('')}</div><div id="programs"></div>`;
    const showDay = (day) => {
      document.querySelectorAll('[data-day]').forEach((b) => b.classList.toggle('active', b.dataset.day === day));
      $('#programs').innerHTML = programs.filter((p) => dayLabel(p.start) === day).map((p) =>
        `<div class="episode" tabindex="0" data-program="${p.start}"><span class="ep-num">${hhmm(p.start)}</span><span>${esc(p.title)}</span>` +
        `<span class="ep-progress muted">${Math.max(1, Math.round((p.end - p.start) / 60000))} min</span></div>`).join('');
    };
    modalHandlers = {
      day: showDay,
      program: (start) => {
        const p = programs.find((x) => String(x.start) === String(start));
        if (!p) return;
        closeModal();
        // Programme en cours : on ne demande que la partie déjà diffusée.
        const end = Math.min(p.end, Date.now());
        play({
          key: `catchup:${channel.id}:${p.start}`, type: 'catchup', channelId: channel.id, start: p.server,
          minutes: Math.max(1, Math.round((end - p.start) / 60000)), name: `${channel.name} · ${p.title} (${hhmm(p.start)})`,
        }, []);
      },
    };
    showDay(days[0]);
  } catch (e) {
    if (!modalStale(token)) $('#modal-body').innerHTML = `<p class="error">${esc(e.message || 'Guide du replay indisponible.')}</p>`;
  }
}

// ---------------------------------------------------------------------------
// Réglages
// ---------------------------------------------------------------------------

async function openSettings() {
  const token = openModal('Réglages', '<p class="muted">Chargement…</p>');
  let account;
  try {
    const u = (await api(null)).user_info || {};
    const exp = Number(u.exp_date) ? new Date(Number(u.exp_date) * 1000).toLocaleDateString('fr-FR') : 'illimité';
    account = `<div class="line"><span>Statut</span><span>${esc(u.status || '?')}</span></div>` +
      `<div class="line"><span>Expiration</span><span>${esc(exp)}</span></div>` +
      `<div class="line"><span>Connexions</span><span>${esc(u.active_cons ?? '?')} / ${esc(u.max_connections ?? '?')}</span></div>`;
  } catch { account = '<p class="error">Informations du compte indisponibles.</p>'; }
  if (modalStale(token)) return;
  const hiddenCount = Object.values(state.groups).filter((g) => g.hidden).length;
  const select = (id, label, options, current) => `<label class="line"><span>${label}</span><select id="${id}">` +
    options.map(([code, name]) => `<option value="${code}"${code === current ? ' selected' : ''}>${name}</option>`).join('') + '</select></label>';
  const languages = Object.entries(LANGUAGES);
  $('#modal-body').innerHTML = '<div class="settings-list">' +
    `<div class="line"><span>Serveur</span><span>${esc(state.cfg.server)}</span></div>${account}</div>` +
    '<h3 class="section-title" style="margin-top:20px">Lecture</h3><div class="settings-list">' +
    select('lang-audio', 'Langue préférée', [...languages, ['', 'Par défaut de la vidéo']], state.lang.audio) +
    select('lang-subtitles', 'Sous-titres des films et séries', [['auto', "Auto (si l'audio est dans une autre langue)"], ['off', 'Désactivés'], ...languages], state.lang.subtitles) +
    '</div>' +
    '<h3 class="section-title" style="margin-top:20px">Données</h3><div class="row-buttons">' +
    '<button data-act="clearFavs">Supprimer tous les favoris</button>' +
    '<button data-act="clearRecents">Supprimer l\'historique des chaînes</button>' +
    '<button data-act="clearPositions">Vider « Continuer à regarder »</button>' +
    (hiddenCount ? `<button data-act="unhideAll">Réafficher les ${hiddenCount} groupes masqués</button>` : '') + '</div>' +
    '<h3 class="section-title" style="margin-top:20px">Compte</h3><div class="row-buttons">' +
    '<button data-act="reload">Recharger la playlist</button><button data-act="logout">Changer de compte</button></div>';
  $('#lang-audio').addEventListener('change', (e) => { state.lang.audio = e.target.value; save(STORE.lang, state.lang); });
  $('#lang-subtitles').addEventListener('change', (e) => { state.lang.subtitles = e.target.value; save(STORE.lang, state.lang); });
  // Les réglages s'ouvrent depuis l'accueil : rien à réafficher derrière, la section se recharge à son ouverture.
  const confirmThen = (text, fn) => () => { if (confirm(text)) { fn(); closeModal(); toast("C'est fait."); } };
  const dropFlag = (flag) => {
    for (const k of Object.keys(state.groups)) {
      delete state.groups[k][flag];
      if (!state.groups[k].fav && !state.groups[k].hidden) delete state.groups[k];
    }
    save(STORE.groups, state.groups);
  };
  modalHandlers = {
    clearFavs: confirmThen('Supprimer tous les favoris (chaînes, films, séries et groupes) ?', () => {
      state.favs.clear(); save(STORE.favs, []); dropFlag('fav');
    }),
    clearRecents: confirmThen("Supprimer l'historique des chaînes regardées ?", () => { state.recents = []; save(STORE.recents, []); }),
    clearPositions: confirmThen('Effacer la progression de tous les films et épisodes ?', () => { state.positions = {}; save(STORE.pos, {}); }),
    unhideAll: confirmThen('Réafficher tous les groupes masqués ?', () => dropFlag('hidden')),
    reload: () => { state.catalog = {}; closeModal(); toast('La playlist sera rechargée à la prochaine ouverture d\'une section.'); },
    logout: () => {
      // Oublie le mot de passe ; garde l'adresse et l'identifiant pour préremplir le formulaire.
      const { server, username } = state.cfg;
      state.cfg = null; resetCatalog();
      try { localStorage.removeItem(STORE.cfg); } catch { /* stockage indisponible */ }
      closeModal(); showLogin();
      const form = $('#login-form'); form.server.value = server; form.username.value = username; form.password.value = ''; form.password.focus();
    },
  };
}

// ---------------------------------------------------------------------------
// Lecteur
// ---------------------------------------------------------------------------

const video = () => $('#video');

const LANGUAGES = { fr: 'Français', en: 'Anglais', ar: 'Arabe', es: 'Espagnol', it: 'Italien', de: 'Allemand', pt: 'Portugais', tr: 'Turc' };
const ISO3 = { fre: 'fr', fra: 'fr', eng: 'en', ara: 'ar', spa: 'es', ita: 'it', ger: 'de', deu: 'de', por: 'pt', tur: 'tr' };
const trackLang = (t) => { const l = String(t.language || '').toLowerCase().split('-')[0]; return ISO3[l] || l; };

/** Pistes dans la langue préférée, quand le navigateur les expose (Safari ; Chrome ne gère pas les pistes audio). */
function applyLanguages(withSubtitles) {
  const v = video();
  const { audio, subtitles } = state.lang;
  const audioTracks = [...(v.audioTracks || [])];
  const preferred = audio && audioTracks.find((t) => trackLang(t) === audio);
  if (preferred && !preferred.enabled) audioTracks.forEach((t) => { t.enabled = t === preferred; });
  if (!withSubtitles) return;
  // « auto » : sous-titres dans la langue préférée si l'audio est dans une autre langue (connue).
  const spoken = trackLang(audioTracks.find((t) => t.enabled) || {});
  const known = spoken && spoken !== 'und';
  const wanted = subtitles === 'auto' ? (audio && known && spoken !== audio ? audio : '') : subtitles;
  const texts = [...v.textTracks].filter((t) => t.kind === 'subtitles' || t.kind === 'captions');
  const chosen = texts.find((t) => trackLang(t) === wanted);
  texts.forEach((t) => { t.mode = t === chosen ? 'showing' : 'disabled'; });
}

/** Ouverte depuis le Dock (« Ajouter au Dock ») : Safari n'y propose pas AirPlay. */
const isDockApp = () => window.matchMedia('(display-mode: standalone)').matches || navigator.standalone === true;

function play(item, playlist) {
  if (item.type !== 'episode') state.next = null;
  state.playlist = playlist;
  state.index = Math.max(0, playlist.findIndex((x) => x.key === item.key));
  startPlayback(item);
}

function startPlayback(item) {
  stopCountdown();
  state.current = item;
  const v = video();
  const live = item.type === 'live';
  const file = item.type === 'vod' || item.type === 'episode';
  $('#player').hidden = false;
  $('#player-message').hidden = true;
  $('#player-title').textContent = item.name;
  $('#player-epg').textContent = '';
  $('#player-prev').hidden = $('#player-next').hidden = !live || state.playlist.length < 2;
  $('#player-replay').hidden = !(live && item.archive);
  $('#player-next-episode').hidden = !(item.type === 'episode' && state.next);
  $('#player-restart').hidden = true;
  $('#player-safari').hidden = !isDockApp();

  const ext = String(item.ext || '').toLowerCase();
  if (file && ext && !['mp4', 'm4v', 'mov', 'm3u8'].includes(ext)) {
    showPlayerMessage(`Ce fichier est au format « ${ext} », que Safari ne sait pas lire. Copiez le lien et ouvrez-le dans VLC (Fichier › Ouvrir un flux réseau).`);
  }

  // Retire le focus de la ligne cliquée : sinon Entrée relancerait l'élément derrière le lecteur.
  if (document.activeElement && document.activeElement !== document.body) document.activeElement.blur();
  v.src = streamUrl(item);
  v.addEventListener('loadedmetadata', () => { if (state.current === item) applyLanguages(!live); }, { once: true });
  const pos = state.positions[item.key];
  if (file && canResume(pos)) {
    // Garde-fou : ne s'applique que si c'est toujours ce contenu qui se charge.
    v.addEventListener('loadedmetadata', () => { if (state.current === item) v.currentTime = pos.t; }, { once: true });
    $('#player-restart').hidden = false;
    toast(`Reprise à ${duration(pos.t)}`);
  }
  v.play().catch(() => { /* lecture auto refusée : l'utilisateur appuie sur lecture */ });
  if (live) {
    addRecent(item);
    loadEpg(item);
  }
}

async function loadEpg(item) {
  try {
    const data = await api('get_short_epg', { stream_id: item.id, limit: 2 });
    if (state.current !== item) return;
    const now = Date.now();
    const list = (data.epg_listings || []).map((e) => ({ title: b64(e.title), start: e.start_timestamp * 1000, end: e.stop_timestamp * 1000 }));
    const current = list.find((e) => e.start <= now && now < e.end);
    const next = list.find((e) => e.start >= (current ? current.end : now));
    const parts = [];
    if (current) parts.push(`${hhmm(current.start)}–${hhmm(current.end)} ${current.title}`);
    if (next) parts.push(`Ensuite ${hhmm(next.start)} : ${next.title}`);
    $('#player-epg').textContent = parts.join('   ·   ');
  } catch { /* guide indisponible : pas bloquant */ }
}

function showPlayerMessage(text) {
  const box = $('#player-message');
  box.textContent = text; box.hidden = false;
}

function zap(delta) {
  if (!state.current || state.current.type !== 'live' || state.playlist.length < 2) return;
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
  playEpisode(next.episode);
}

function startCountdown() {
  if (!state.next) return;
  let left = COUNTDOWN_S;
  $('#countdown-title').textContent = state.next.label;
  $('#countdown-time').textContent = `Lecture dans ${left} s`;
  $('#countdown').hidden = false;
  $('#countdown-play').focus();
  clearInterval(state.countdownTimer);
  state.countdownTimer = setInterval(() => {
    left -= 1;
    if (left <= 0) playNextEpisode();
    else $('#countdown-time').textContent = `Lecture dans ${left} s`;
  }, 1000);
}

function stopCountdown() {
  clearInterval(state.countdownTimer);
  state.countdownTimer = 0;
  $('#countdown').hidden = true;
}

function closePlayer() {
  stopCountdown();
  savePosition();
  const v = video();
  v.pause(); v.removeAttribute('src'); v.load();
  state.current = null;
  $('#player').hidden = true;
  renderCategories(); renderView(); // récents et « Continuer à regarder » à jour
}

// ---------------------------------------------------------------------------
// Événements
// ---------------------------------------------------------------------------

function bind() {
  $('#login-form').addEventListener('submit', onLogin);
  $('#settings').addEventListener('click', openSettings);
  $('#home').addEventListener('click', (e) => { const b = e.target.closest('[data-section]'); if (b) openSection(b.dataset.section); });
  $('#back-home').addEventListener('click', showHome);
  $('#tabs').addEventListener('click', (e) => { const b = e.target.closest('.tab'); if (b) selectTab(b.dataset.tab); });

  $('#categories').addEventListener('click', (e) => {
    const t = e.target;
    let el;
    if ((el = t.closest('[data-groupfav]'))) {
      const id = el.dataset.groupfav, on = !groupPref(id).fav;
      setGroup(id, { fav: on, order: on ? Date.now() : 0 });
      renderCategories(); return;
    }
    if ((el = t.closest('[data-hide]'))) {
      setGroup(el.dataset.hide, { hidden: true });
      if (state.category === el.dataset.hide) state.category = '*';
      renderCategories(); renderView(); toast('Groupe masqué : réaffichez-le en bas de la liste ou dans les réglages.'); return;
    }
    if ((el = t.closest('[data-unhide]'))) { setGroup(el.dataset.unhide, { hidden: false }); renderCategories(); return; }
    if (t.closest('[data-togglehidden]')) { state.showHidden = !state.showHidden; renderCategories(); return; }
    const c = t.closest('.cat'); if (!c) return;
    state.category = c.dataset.cat; state.query = ''; $('#search').value = '';
    markActiveCategory(); renderView();
  });
  $('#categories').addEventListener('keydown', (e) => { if (e.key === 'Enter' && e.target.classList.contains('cat')) e.target.click(); });

  let searchTimer = 0;
  $('#search').addEventListener('input', (e) => {
    clearTimeout(searchTimer);
    searchTimer = setTimeout(() => { state.query = e.target.value; renderView(); }, 200);
  });

  const onItems = (e) => {
    const t = e.target;
    let el;
    if ((el = t.closest('[data-sort]'))) { state.sort = el.dataset.sort; save(STORE.sort, state.sort); renderView(); return; }
    if ((el = t.closest('[data-fav]'))) { toggleFav(el.dataset.fav); return; }
    if ((el = t.closest('[data-forget]'))) { forget(el.dataset.forget); return; }
    if ((el = t.closest('[data-replay]'))) { const it = findItem(el.dataset.replay); if (it) openReplay(it); return; }
    if ((el = t.closest('[data-unrecent]'))) { removeRecent(el.dataset.unrecent); return; }
    if (t.closest('[data-clearrecents]')) {
      if (confirm("Vider l'historique des chaînes ?")) { state.recents = []; save(STORE.recents, []); renderCategories(); renderView(); }
      return;
    }
    if ((el = t.closest('[data-resume]'))) { resumeEntry(el.dataset.resume); return; }
    if ((el = t.closest('[data-key]'))) openItem(el.dataset.key);
  };
  $('#items').addEventListener('click', onItems);
  $('#items').addEventListener('keydown', (e) => {
    if (!$('#player').hidden || !$('#modal').hidden) return;
    if (e.key === 'Enter' && e.target.matches('[data-key],[data-resume]')) onItems(e);
  });

  new IntersectionObserver((entries) => { if (entries.some((x) => x.isIntersecting)) renderMore(); }, { root: $('#items'), rootMargin: '600px' })
    .observe($('#sentinel'));

  $('#modal').addEventListener('click', (e) => {
    const t = e.target;
    if (t.matches('[data-close]') || t === e.currentTarget) { closeModal(); return; }
    let el;
    if ((el = t.closest('[data-act]'))) { modalHandlers[el.dataset.act]?.(); return; }
    if ((el = t.closest('[data-season]'))) { showSeason(el.dataset.season); return; }
    if ((el = t.closest('[data-episode]'))) {
      const ep = seriesData?.episodes.find((x) => String(x.id) === el.dataset.episode);
      if (ep) playEpisode(ep);
      return;
    }
    if ((el = t.closest('[data-day]'))) { modalHandlers.day?.(el.dataset.day); return; }
    if ((el = t.closest('[data-program]'))) modalHandlers.program?.(el.dataset.program);
  });
  $('#modal').addEventListener('keydown', (e) => { if (e.key === 'Enter' && e.target.matches('[data-episode],[data-program]')) e.target.click(); });

  const v = video();
  v.addEventListener('timeupdate', () => {
    const now = Date.now();
    if (now - state.saveTimer > 5000) { state.saveTimer = now; savePosition(); }
  });
  v.addEventListener('ended', () => {
    savePosition();
    if (state.current?.type === 'episode' && state.next) startCountdown();
  });
  v.addEventListener('error', () => {
    if (!state.current) return;
    showPlayerMessage({
      live: 'Lecture impossible pour cette chaîne (flux indisponible ou format non pris en charge par Safari).',
      catchup: 'Replay indisponible pour ce programme (archive expirée ou format non pris en charge). Essayez « Copier le lien » dans VLC.',
    }[state.current.type] || 'Lecture impossible dans Safari. Copiez le lien et ouvrez-le dans VLC.');
  });

  // AirPlay (Safari) : le bouton n'apparaît que si un récepteur est disponible sur le réseau.
  // Le récepteur (Apple TV, TV compatible AirPlay) lit lui-même l'adresse du flux.
  if (window.WebKitPlaybackTargetAvailabilityEvent) {
    v.addEventListener('webkitplaybacktargetavailabilitychanged', (e) => {
      $('#player-airplay').hidden = e.availability !== 'available';
    });
    v.addEventListener('webkitcurrentplaybacktargetiswirelesschanged', () => {
      toast(v.webkitCurrentPlaybackTargetIsWireless ? 'Lecture en AirPlay' : 'Lecture sur ce Mac');
    });
    $('#player-airplay').addEventListener('click', () => v.webkitShowPlaybackTargetPicker());
  }

  // Appli du Dock : le serveur local ouvre le flux dans Safari (même si le navigateur par défaut
  // est un autre), dont le lecteur propose AirPlay.
  $('#player-safari').addEventListener('click', async () => {
    const item = state.current; if (!item) return;
    const url = streamUrl(item);
    video().pause();
    try {
      const res = await fetch('/api/open-safari', {
        method: 'POST', headers: { 'Content-Type': 'application/json', 'X-MyIPTV': '1' }, body: JSON.stringify({ url }),
      });
      if (!res.ok) throw new Error(String(res.status));
      toast('Ouvert dans Safari : cliquez sur l\'icône AirPlay du lecteur.');
    } catch {
      // Ancien serveur (sans l'API) : lien externe, ouvert par le navigateur par défaut.
      window.open(url, '_blank');
      toast('Relancez install-mac.command pour ouvrir directement dans Safari.');
    }
  });

  $('#player-close').addEventListener('click', closePlayer);
  $('#player-prev').addEventListener('click', () => zap(-1));
  $('#player-next').addEventListener('click', () => zap(1));
  $('#player-replay').addEventListener('click', () => { const ch = state.current; closePlayer(); if (ch) openReplay(ch); });
  $('#player-next-episode').addEventListener('click', playNextEpisode);
  $('#player-restart').addEventListener('click', () => { video().currentTime = 0; $('#player-restart').hidden = true; });
  $('#countdown-play').addEventListener('click', playNextEpisode);
  $('#countdown-cancel').addEventListener('click', stopCountdown);
  $('#player-copy').addEventListener('click', async () => {
    const item = state.current; if (!item) return;
    // VLC lit le direct et le replay en MPEG-TS (.ts).
    const url = item.type === 'live' || item.type === 'catchup' ? streamUrl(item).replace(/\.m3u8$/, '.ts') : streamUrl(item);
    try { await navigator.clipboard.writeText(url); toast('Lien copié : collez-le dans VLC.'); } catch { prompt('Lien du flux :', url); }
  });

  document.addEventListener('keydown', (e) => {
    if (!$('#player').hidden) {
      if (e.key === 'Escape') { e.preventDefault(); if (!$('#countdown').hidden) stopCountdown(); else closePlayer(); }
      else if (e.key === 'ArrowUp' && state.current?.type === 'live') { e.preventDefault(); zap(-1); }
      else if (e.key === 'ArrowDown' && state.current?.type === 'live') { e.preventDefault(); zap(1); }
      else if (e.key === ' ' && !e.target.closest('input, button, video')) { e.preventDefault(); const v2 = video(); v2.paused ? v2.play() : v2.pause(); }
      return;
    }
    if (e.key !== 'Escape') return;
    if (!$('#modal').hidden) closeModal();
    // Échap dans une section : retour à l'accueil (sauf pour vider le champ de recherche).
    else if (!$('#main').hidden && !(e.target === $('#search') && e.target.value)) showHome();
  });
}

// ---------------------------------------------------------------------------
// Démarrage
// ---------------------------------------------------------------------------

function init() {
  state.cfg = load(STORE.cfg, null);
  state.favs = new Map(load(STORE.favs, []).map((it) => [it.key, it]));
  state.positions = load(STORE.pos, {});
  state.recents = load(STORE.recents, []);
  state.groups = load(STORE.groups, {});
  const sort = load(STORE.sort, null);
  if (Object.hasOwn(SORTS, sort)) state.sort = sort;
  state.lang = { ...state.lang, ...load(STORE.lang, {}) };
  bind();
  if (state.cfg) startApp(); else showLogin();
}

init();
