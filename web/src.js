import { reveal, carousel, paintZoom, dateWheel } from './motion.js';
import { poster, samples, pixels, icon, repeat } from './art.js';
import './style.css';
import { zipSync, unzipSync, strToU8, strFromU8 } from 'fflate';
import translations from './translations.json';

const $ = (s) => document.querySelector(s);
const esc = (s) =>
  String(s ?? '').replace(
    /[&<>"']/g,
    (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[c],
  );
const defaults = ['GAME', 'MOVIE', 'BOOK'].map((id, i) => ({
  id,
  label: ['Games', 'Movies', 'Books'][i],
  icon: ['GAMEPAD', 'FILM', 'BOOK'][i],
  createdAt: i,
}));
const stages = ['PLANNED', 'ACTIVE', 'DONE', 'PAUSED', 'DROPPED'];
const stageNames = {
  PLANNED: 'Planned',
  ACTIVE: 'In process',
  DONE: 'Completed',
  PAUSED: 'Paused',
  DROPPED: 'Dropped',
};
const themes = ['blocks', 'dots', 'glass', 'overcast'];
const themeNames = ['Blocks', 'Liquid dots', 'Liquid glass', 'Overcast'];
let db,
  state = { categories: structuredClone(defaults), entries: [] },
  prefs = {
    theme: 'blocks',
    appearance: 'System',
    category: 'GAME',
    filter: '',
    minRating: 0,
    sort: 'shelf',
    query: '',
    list: false,
    favorites: false,
    drawn: false,
  };
const languages = {
  en: 'English',
  ru: 'Русский',
  es: 'Español',
  de: 'Deutsch',
  fr: 'Français',
  pt: 'Português (Brasil)',
  ja: '日本語',
  zh: '简体中文',
};
prefs.language = (navigator.language || 'en').split('-')[0];
if (!languages[prefs.language]) prefs.language = 'en';
const aliases = {
  Profile: 'Profile and settings',
  Settings: 'Profile and settings',
  '+ Add': 'Add entry',
  'Title A–Z': 'Title A–Z',
  Date: 'By date',
  'Shelf order': 'Shelf order',
  'Search library': 'Search by title',
  'All statuses': 'All',
  '☆ Favorites': 'Favorites only',
  '★ Favorites': 'Favorites only',
  List: 'List',
  Grid: 'Grid',
  'Original covers': 'Original covers',
  'Drawn covers': 'Drawn covers',
};
const russian = {
  Library: 'Библиотека',
  '+ List': '+ Список',
  'Manage lists': 'Мои списки',
  'Any rating': 'Любая оценка',
  'Nothing here yet. Add your first entry.': 'Здесь пока пусто. Добавьте первую запись.',
  Next: 'Далее',
  'Switch between your lists here.': 'Здесь можно переключаться между списками.',
  'Filter by status or change the sort order.': 'Выберите статус или порядок сортировки.',
  'Add a title manually or search online.': 'Добавьте запись вручную или найдите её в интернете.',
  'Share the currently filtered list as an image.': 'Сохраните выбранные записи в виде картинки.',
  'Open settings to change themes or import and export a backup.':
    'В настройках можно сменить тему и перенести библиотеку через ZIP.',
  Category: 'Категория',
  'Find title online': 'Найти в интернете',
  'Cover URL': 'Ссылка на обложку',
  'Platform / author': 'Платформа или автор',
  'Minutes (movies)': 'Длительность фильма в минутах',
  'Genres / tags': 'Жанры и теги',
  'Completion date': 'Дата завершения',
  Notes: 'Заметки',
  Edit: 'Изменить',
  Move: 'Переместить',
  '☆ Save': '☆ В закладки',
  '★ Saved': '★ В закладках',
  Appearance: 'Оформление',
  Theme: 'Тема',
  Light: 'Светлая',
  Statistics: 'Статистика',
  'Add repeat entry': 'Добавить повторную запись',
  'New category': 'Новая категория',
  Create: 'Создать',
  Search: 'Поиск',
  'Find a title': 'Поиск по названию',
  'Search title': 'Название',
  'Flip cover': 'Перевернуть обложку',
  'First entry': 'Добавить первую запись',
  'Import ZIP file': 'Импортировать ZIP',
  'Reset filters': 'Сбросить фильтры',
  'Add list': 'Добавить список',
  Remove: 'Скрыть',
  'Move to list': 'Переместить в список',
  'Category name': 'Название категории',
};
for (const [key, ru] of Object.entries(russian)) translations[key] = { ...translations[key], ru };
function localize(root) {
  const lang = prefs.language;
  if (lang === 'en') return;
  const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
  const nodes = [];
  while (walker.nextNode()) nodes.push(walker.currentNode);
  for (const n of nodes) {
    if (n.parentElement?.closest('.card h3, .panel p, textarea, script, style')) continue;
    const key = n.textContent.trim(),
      value = translations[aliases[key] || key]?.[lang];
    if (value) n.textContent = n.textContent.replace(key, value);
  }
  root.querySelectorAll('[placeholder]').forEach((el) => {
    const key = el.placeholder,
      v = translations[aliases[key] || key]?.[lang];
    if (v) el.placeholder = v;
  });
}
let modal = null,
  draft = null,
  editing = false,
  rating = null,
  selected = null,
  zoom = 0,
  showDrawing = false;
let guideStep = -1;
const guideItems = [
  [
    '[data-act=category][aria-pressed=false]',
    'Tap a category to switch shelves. You can also swipe.',
    'category',
  ],
  ['[data-act=category]', 'Hold a tab, then drag it to change the order.', 'reordered'],
  ['[data-act=filters]', 'Open filters. Pick a status or tap outside to close.', 'filters'],
  ['[data-act=layout]', 'Tap here to switch between covers and a list with ratings.', 'layout'],
  ['.fab', 'Tap + to create an entry. Enter a title, choose a status and save.', 'add'],
  ['[data-act=drawn]', 'Tap here to switch between original and drawn covers.', 'drawn'],
  ['.logo', 'Hold INDEX_IT to preview and share the covers matching your filters.', 'share'],
];
function advance(action) {
  if (guideItems[guideStep]?.[2] !== action) return;
  if (++guideStep === guideItems.length) finishGuide();
}
const request = indexedDB.open('index-it', 1);
request.onupgradeneeded = () => request.result.createObjectStore('data');
request.onerror = () => alert('IndexedDB is unavailable.');
request.onsuccess = () => {
  db = request.result;
  const r = db.transaction('data').objectStore('data').get('library');
  r.onsuccess = () => {
    if (r.result) {
      state = r.result.state;
      prefs = { ...prefs, ...r.result.prefs };
      try {
        Object.assign(prefs, JSON.parse(localStorage.getItem('index-it-preferences') || '{}'));
      } catch {}
    } else {
      if (!localStorage.getItem('index-guide-seen')) guideStep = 0;
      state.entries = structuredClone(samples);
      state.categories.push({ id: 'user/custom', label: 'Custom', icon: 'WAVE', createdAt: 3 });
      persist();
    }
    render();
    intro();
  };
};
function rememberSettings() {
  const { avatar, ...settings } = prefs;
  try {
    localStorage.setItem('index-it-preferences', JSON.stringify(settings));
  } catch {}
}
function saveView() {
  rememberSettings();
  render();
}
function persist() {
  rememberSettings();
  return new Promise((resolve, reject) => {
    const tx = db.transaction('data', 'readwrite');
    tx.objectStore('data').put({ state, prefs }, 'library');
    tx.oncomplete = resolve;
    tx.onerror = () => reject(tx.error);
  }).catch((e) => {
    alert('Could not save library: ' + e.message);
    throw e;
  });
}
const save = () => {
  persist().catch(() => {});
  render();
};
function category() {
  return (
    state.categories.find((c) => c.id === prefs.category && !c.archived) ||
    state.categories.find((c) => !c.archived) ||
    state.categories[0]
  );
}
function entry(id) {
  return state.entries.find((e) => String(e.id) === String(id));
}
function visible() {
  let list = state.entries.filter(
    (e) =>
      e.categoryId === category().id &&
      (!prefs.filter || e.stage === prefs.filter) &&
      (!prefs.favorites || e.favorite) &&
      (!prefs.minRating || (e.rating || 0) >= prefs.minRating) &&
      e.title.toLocaleLowerCase().includes(prefs.query.toLocaleLowerCase()),
  );
  return list.sort((a, b) =>
    prefs.sort === 'title'
      ? a.title.localeCompare(b.title)
      : prefs.sort === 'rating'
        ? (b.rating ?? 0) - (a.rating ?? 0)
        : prefs.sort === 'date'
          ? (b.finishedOn || '').localeCompare(a.finishedOn || '')
          : (Number(a.shelfPosition) || 0) - (Number(b.shelfPosition) || 0),
  );
}
const today = () => {
  const d = new Date();
  return [
    d.getFullYear(),
    String(d.getMonth() + 1).padStart(2, '0'),
    String(d.getDate()).padStart(2, '0'),
  ].join('-');
};
const id = () => String(Date.now()) + String(Math.floor(Math.random() * 1000)).padStart(3, '0');
const kind = (c) => (['GAME', 'MOVIE', 'BOOK'].includes(c.id) ? c.id : 'CUSTOM');
function image(e, detail = false) {
  const drawn = detail && showDrawing ? !prefs.drawn : prefs.drawn;
  return drawn ? e.drawingData || '' : e.coverData || poster(e);
}
function cover(e, detail = false) {
  const src = image(e, detail);
  return src
    ? '<img draggable="false" loading="lazy" class="cover" alt="" src="' + esc(src) + '">'
    : '<div class="cover blank">' + icon('brush') + '</div>';
}
function monthLabel(date) {
  if (!date) return 'Undated';
  const d = new Date(date + 'T12:00:00');
  return Number.isNaN(d.valueOf())
    ? 'Undated'
    : d.toLocaleDateString(undefined, { month: 'long', year: 'numeric' });
}
function button(label, action, extra = '') {
  return '<button type="button" data-act="' + action + '" ' + extra + '>' + esc(label) + '</button>';
}
const activeCategories = () => state.categories.filter((c) => !c.archived && c.position !== Number.MAX_VALUE);
function symbol(icon) {
  const paths = {
    GAMEPAD: 'M5 9h14l2 9-3 2-4-4h-4l-4 4-3-2z M8 11v4m-2-2h4 M16 12h1m1 3h1',
    FILM: 'M3 9h18v12H3z M3 9l-1-4 17-3 1 4z M8 4l3 4m4-6 3 4 M10 12l5 3-5 3z',
    BOOK: 'M5 3h14v18H5z M5 17h14 M8 3v14',
    DISC: 'M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z M12 9a3 3 0 1 0 0 6 3 3 0 0 0 0-6z M5 9l4-4',
    PRISM: 'M12 3l9 6-4 11H7L3 9z M3 9h18 M12 3l-5 6 5 11 5-11z',
    ORBIT: 'M12 4a8 8 0 1 0 0 16 8 8 0 0 0 0-16z M3 16l18-8',
    STACK: 'M4 7l8-4 8 4-8 4z M4 12l8 4 8-4 M4 17l8 4 8-4',
    TILES: 'M3 3h7v7H3z M14 3h7v7h-7z M3 14h7v7H3z M14 14h7v7h-7z',
    WAVE: 'M2 12c4-12 6 12 10 0s6 12 10 0',
    STEPS: 'M3 20V15h6v-5h6V5h6v15z',
    CROSS: 'M5 5l14 14M19 5L5 19',
  };
  return (
    '<svg class="tab-icon" viewBox="0 0 24 24" aria-hidden="true"><path d="' +
    (paths[icon] || paths.PRISM) +
    '"/></svg>'
  );
}
const tr = (key) => translations[key]?.[prefs.language] || key;
const ru = (r, en) => (prefs.language === 'ru' ? r : en);
const attr = (s) => esc(tr(s));
const tick = () => {
  if (prefs.haptics !== false) navigator.vibrate?.(9);
};
const ico = (name, label, act, other = '') =>
  `<button type="button" class="tool" title="${attr(label)}" aria-label="${attr(label)}" data-act="${act}" ${other}>${icon(name)}</button>`;
const mark = (s) => `<i class="mark ${s || 'ALL'}" title="${attr(stageNames[s] || 'All')}"></i>`;
const titleOf = (c) =>
  esc(
    c.id === 'GAME'
      ? tr('My games')
      : c.id === 'BOOK'
        ? tr('My books')
        : c.id === 'MOVIE'
          ? tr('My movies')
          : c.label === 'Custom'
            ? tr('My new list')
            : c.label,
  );
const avatar = () =>
  prefs.avatar ? '<img class="avatar" alt="" src="' + esc(prefs.avatar) + '">' : icon('user');
const menuIcon = (c) => (['GAMEPAD', 'FILM', 'BOOK'].includes(c.icon) ? icon(c.icon) : symbol(c.icon));
const meta = (e) => e.platform || e.author || (e.minutes ? e.minutes + ' ' + tr('min') : '');
function ribbon(e, action = 'bookmark') {
  return ico(
    'mark',
    e.favorite ? '★ Saved' : '☆ Save',
    action,
    `data-id="${e.id}" aria-pressed="${!!e.favorite}"`,
  );
}
function cardsMarkup(list) {
  let last = null;
  if (!list.length) {
    const filtered = state.entries.some((e) => e.categoryId === category().id);
    return `<div class="empty">${menuIcon(category())}<p>${tr(filtered ? 'No matches' : 'Nothing here yet')}</p>${filtered ? button('Reset filters', 'reset-filter') : button('First entry', 'add', 'class="primary"') + button('Import ZIP file', 'import')}</div>`;
  }
  return list
    .map((e, i) => {
      const month = monthLabel(e.finishedOn),
        divider =
          prefs.sort === 'date' && zoom !== 1 && month !== last
            ? '<div class="month-divider">' +
              button(month, 'share-month', 'data-month="' + esc(month) + '"') +
              '</div>'
            : '';
      last = month;
      return `${divider}<article class="card" tabindex="0" data-act="detail" data-id="${e.id}" style="--delay:${Math.min(i, 14) * 38}ms" draggable="${prefs.sort === 'shelf'}">
  ${prefs.list ? '' : '<div class="poster">' + cover(e) + '</div>'}
  <div class="caption"><h3>${esc(e.title)}</h3><small>${esc(meta(e))}</small>
  ${prefs.list ? '<div class="score">' + repeat(10, (j) => '<i class="' + (j < e.rating ? 'on' : '') + '"></i>') + '</div>' : ''}</div>
  <div class="status">${mark(e.stage)}<span>${tr(stageNames[e.stage])}</span><b>${e.rating ? e.rating + '/10' : '—'}</b></div>
  ${ribbon(e)}<div class="edit-tools">${ico('move', 'Move', 'quick-move')}${ico('trash', 'Delete', 'quick-delete')}</div></article>`;
    })
    .join('');
}
function rail(current, form = false) {
  const tabs = activeCategories(),
    pos = Math.max(
      0,
      tabs.findIndex((c) => c.id === current),
    );
  return `<nav class="rail" style="--pos:${pos};--tabs:${tabs.length}"><i class="glider"></i>${tabs.map((c) => `<button type="button" data-act="${form ? 'choose-category' : 'category'}" data-id="${esc(c.id)}" aria-label="${attr(c.label)}" title="${attr(c.label)}" aria-pressed="${c.id === current}">${menuIcon(c)}</button>`).join('')}${tabs.length < 4 && !form ? ico('plus', 'Add category', 'category-add') : ''}</nav>`;
}
function render() {
  if (!db) return;
  const old = $('main'),
    scroll = old?.scrollTop || 0,
    left = $('.cinema')?.scrollLeft || 0,
    oldCat = old?.dataset.category;
  const oldDialog = $('.dialog'),
    dialogScroll = oldDialog?.scrollTop || 0;
  const oldPos = $('.rail')?.style.getPropertyValue('--pos');
  const dark =
    prefs.appearance === 'Dark' ||
    (prefs.appearance === 'System' && matchMedia('(prefers-color-scheme: dark)').matches);
  document.documentElement.className = (dark ? 'dark ' : '') + prefs.theme;
  document.documentElement.lang = prefs.language;
  if (!state.categories.length) state.categories = structuredClone(defaults);
  const list = visible(),
    c = category(),
    cinema = zoom === 1 && !prefs.list && list.length;
  const changed = oldCat !== c.id;
  const count = String(list.length).padStart(2, '0');
  const blocks = prefs.theme === 'blocks' || prefs.theme === 'dots';
  const columns = zoom || defaultColumns();
  $('#app').innerHTML = `<div class="shell">
 <header><div class="tools"><button data-act="filters" title="${attr('Search by title')}" aria-label="${attr('Search by title')}" class="counter ${prefs.query || prefs.minRating ? 'filtered' : ''}">${mark(prefs.filter)}${list.length}</button>${ico(prefs.list ? 'grid' : 'list', prefs.list ? 'Grid' : 'List', 'layout')}</div>
 <button class="logo" data-act="share" title="${attr('Share')}">INDEX<span>_</span>IT</button>
 <div class="tools">${prefs.drawn ? '<button class="tool" data-act="drawn" title="' + attr('Original covers') + '">' + symbol('DISC') + '</button>' : ico('brush', 'Drawn covers', 'drawn')}<button class="profile" data-act="profile" aria-label="${attr('Profile')}" title="${attr('Profile and settings')}">${avatar()}</button></div></header>
 <main data-category="${esc(c.id)}" class="${cinema ? 'theater' : ''}">
 <div class="hero"><div class="count">${blocks ? pixels(count) : count}</div><h2>${titleOf(c)}${kind(c) === 'CUSTOM' ? ico('edit', 'List name', 'rename') : ''}</h2></div>
 <section id="cards" class="${prefs.list ? 'list' : cinema ? 'cinema' : 'grid'}" style="--cols:${columns}">${cardsMarkup(list)}</section>
 ${cinema ? ico('move', 'Shuffle', 'shuffle') : ''}
 </main>
 <footer><button data-act="favorites" aria-pressed="${prefs.favorites}" aria-label="${attr('Favorites only')}" title="${attr('Favorites only')}">${icon('mark')}</button>
 ${rail(c.id)}
 <div class="desktop">${ico('minus', 'Smaller covers', 'zoom-out')}${ico('plus', 'Larger covers', 'zoom-in')}${ico('upload', 'Share', 'share')}</div>
 <button data-act="add" class="fab" aria-label="${attr('Add entry')}" title="${attr('Add entry')}">${icon('plus')}</button></footer>
 </div><div id="modal"></div>`;
  const main = $('main');
  main.scrollTop = changed ? 0 : scroll;
  if (cinema) {
    $('.cinema').scrollLeft = changed ? 0 : left;
    carousel($('.cinema'));
  }
  main.onscroll = () => {
    const t = Math.min(1, main.scrollTop / 98);
    $('.hero').style.opacity = 1 - t;
    $('.hero').style.setProperty('--scatter', t);
  };
  main.onscroll();
  if (changed && oldPos != null) {
    const slider = $('.glider'),
      delta = Number(oldPos) - Number($('.rail').style.getPropertyValue('--pos'));
    slider.animate([{ translate: delta * 100 + '% 0' }, { translate: '0 0' }], {
      duration: 460,
      easing: 'cubic-bezier(.2,.92,.28,1.1)',
    });
    $('#cards').animate(
      [
        { opacity: 0.25, translate: (delta > 0 ? '-' : '') + '35px 0' },
        { opacity: 1, translate: '0 0' },
      ],
      { duration: 260 },
    );
  }
  if (modal) {
    $('.shell').inert = true;
    drawModal();
    if (oldDialog?.dataset.modal === modal && $('.dialog')) {
      $('.dialog').scrollTop = dialogScroll;
      $('.dialog').style.animation = 'none';
    }
  }
  if (guideStep >= 0 && !modal) renderGuide();
  if (prefs.theme === 'dots') dotField(main);
}
function dotField(main) {
  const canvas = document.createElement('canvas');
  canvas.className = 'dot-field';
  main.before(canvas);
  const ctx = canvas.getContext('2d'),
    w = (canvas.width = main.clientWidth),
    h = (canvas.height = main.clientHeight);
  let x = -200,
    y = -200,
    r = 0,
    frame;
  const draw = () => {
    frame = null;
    ctx.clearRect(0, 0, w, h);
    ctx.fillStyle = getComputedStyle(main).color;
    for (let i = 6; i < w; i += 13)
      for (let j = 6; j < h; j += 13) {
        const dx = i - x,
          dy = j - y,
          f = Math.max(0, 1 - Math.hypot(dx, dy) / 108) * r;
        ctx.beginPath();
        ctx.arc(i + dx * f, j + dy * f, 1 + f, 0, Math.PI * 2);
        ctx.fill();
      }
    if (r > 0.01 && canvas.isConnected) {
      r *= 0.925;
      frame = requestAnimationFrame(draw);
    }
  };
  draw();
  main.addEventListener('pointermove', (e) => {
    const rect = main.getBoundingClientRect();
    x = e.clientX - rect.x;
    y = e.clientY - rect.y;
    r = 1.25;
    if (!frame) frame = requestAnimationFrame(draw);
  });
}
function renderGuide() {
  const [selector, description] = guideItems[guideStep],
    target = [...document.querySelectorAll(selector)].find((x) => x.getClientRects().length);
  target?.classList.add('guide-target');
  const box = document.createElement('aside');
  box.className = 'guide-box panel';
  box.innerHTML =
    '<small>' +
    (guideStep + 1) +
    ' / ' +
    guideItems.length +
    '</small><p>' +
    esc(tr(description)) +
    '</p><div class="row">' +
    button('Skip', 'guide-skip') +
    button(guideStep === guideItems.length - 1 ? 'Done' : 'Next', 'guide-next', 'class="primary"') +
    '</div>';
  $('#app').append(box);
  localize(box);
}
function finishGuide() {
  guideStep = -1;
  localStorage.setItem('index-guide-seen', '1');
  render();
}
function dialog(content) {
  $('.shell').inert = true;
  $('#modal').innerHTML =
    '<div class="overlay"><section role="dialog" aria-modal="true" class="panel dialog" data-modal="' +
    modal +
    '">' +
    content +
    '</section></div>';
  if (!['form', 'detail', 'filters', 'draw'].includes(modal)) localize($('#modal'));
}
function close() {
  clearTimeout(searchDelay);
  modal = null;
  draft = null;
  selected = null;
  render();
}
function ratingButtons(value) {
  return `<div class="rating-label"><strong>${tr('Your rating')}</strong><output>${value ? pixels(value, 1) : '—'}</output><small>/ 10</small></div><div class="rating">${repeat(10, (i) => button('', 'rate', `aria-label="${i + 1}" data-value="${i + 1}" class="${value > i ? 'on' : ''}"`))}</div>`;
}
function statusInput(e, form = false) {
  return `<label class="status-input">${mark(e.stage)}<select aria-label="${attr('Status')}" ${form ? 'name="stage"' : 'id="detail-status"'}>${stages.map((s) => `<option value="${s}" ${s === e.stage ? 'selected' : ''}>${tr(stageNames[s])}</option>`).join('')}</select>${icon('down')}</label>`;
}
function profile() {
  const options = (values, selected) =>
    Object.entries(values)
      .map(([key, v]) => `<option value="${key}" ${selected === key ? 'selected' : ''}>${tr(v)}</option>`)
      .join('');
  dialog(`<div class="row"><small class="eyebrow">${tr('PROFILE')}</small>${ico('close', 'Close', 'close')}</div>
 <div class="identity"><label class="profile">${avatar()}<input hidden id="avatar-file" type="file" accept="image/*" aria-label="${attr('Choose profile photo')}"></label>
 <div><input id="profile-name" maxlength="60" value="${esc(prefs.name || tr('My library'))}" aria-label="${attr('Profile name')}"><small>${state.entries.length} · ${tr('On device')}</small></div>${ico('edit', 'Edit profile name', 'edit-name')}</div>
 ${prefs.avatar ? button('Remove profile photo?', 'avatar-remove') : ''}
 <div class="settings">
 <div class="modes">${['Light', 'System', 'Dark'].map((v, i) => `<button data-act="mode" data-value="${v}" class="${prefs.appearance === v ? 'active' : ''}">${icon(['sun', 'system', 'moon'][i])}${tr(i ? v : 'Day')}</button>`).join('')}</div>
 <label>${icon('vibrate')}${tr('Haptic feedback')}<input id="haptic" type="checkbox" ${prefs.haptics === false ? '' : 'checked'}></label>
 <label>${icon('grid')}${tr('Themes')}<select id="theme">${options(Object.fromEntries(themes.map((v, i) => [v, themeNames[i]])), prefs.theme)}</select></label>
 <div class="backup"><button data-act="export" aria-label="${attr('Export library')}">${icon('upload')}${tr('Export')}</button><button data-act="import" aria-label="${attr('Import library')}">${icon('download')}${tr('Import ZIP')}</button></div>
 <label>${icon('globe')}${tr('Language')}<select id="language">${options(languages, prefs.language)}</select></label>
 <button data-act="categories">${icon('list')}${tr('Manage lists')}</button>
 <button data-act="stats">${icon('stats')}${tr('Statistics')}</button>
 <a href="https://github.com/marusikko/INDEX_IT/releases" target="_blank" rel="noopener">${icon('link')}${tr('GitHub releases')}</a>
 <button data-act="guide-start">${icon('back')}${tr('Replay tutorial')}</button></div>
 <div class="credit">${button('Support author', 'support')}<div>made by <b>marusikko</b></div><a href="./android.html">Android</a> · <a href="./privacy.html">Privacy</a> · <a href="./terms.html">Terms</a></div>`);
}
function filters() {
  const orders = { shelf: 'Shelf order', title: 'Title A–Z', rating: 'Rating', date: 'By date' };
  dialog(`<div class="filters"><div>${['', ...stages].map((s) => `<button data-act="stage" data-value="${s}" class="${prefs.filter === s ? 'selected' : ''}">${mark(s)}${tr(stageNames[s] || 'All')}</button>`).join('')}</div>
 <div>${Object.entries(orders)
   .map(
     ([k, v], i) =>
       `<button data-act="order" data-value="${k}" class="${prefs.sort === k ? 'selected' : ''}">${tr(v)}${[icon('move'), '<b>A ↓<br>Z</b>', '<b>10 ↓<br>1</b>', icon('calendar')][i]}</button>`,
   )
   .join('')}
 <select id="min-rating" aria-label="${attr('Rating')}"><option value="0">${tr('Any rating')}</option>${repeat(10, (i) => `<option value="${i + 1}" ${prefs.minRating === i + 1 ? 'selected' : ''}>${i + 1}+/10</option>`)}</select></div></div>
 <form class="search" id="search-form">${icon('search')}<input id="search" type="search" placeholder="${attr('Search by title')}" value="${esc(prefs.query)}">${ico('close', 'Close', 'close')}</form>`);
}
function editor(e) {
  const type = editing ? e.kind : kind({ id: e.categoryId });
  const input = (key, label, other = '', value = e[key]) =>
    `<input name="${key}" placeholder="${attr(label)}" aria-label="${attr(label)}" value="${esc(value)}" ${other}>`;
  const src = e.coverData || e.remoteCover;
  dialog(`<form id="entry-form"><div class="bar">${ico('close', 'Close', 'close')}<h2>${tr(editing ? 'Edit entry' : 'New entry')}</h2><button type="submit" class="primary">${tr('Save')}</button></div>
 ${rail(e.categoryId, true)}${input('categoryId', 'Category', 'type="hidden"')}
 <div class="editor-body"><section>
 <div class="title-input">${input('title', 'Title', 'required maxlength="1024" autocomplete="off"')}${ico('search', 'Find title online', 'discover')}</div>
 <div id="results"></div>
 <label class="artbox choose"><span id="cover-preview">${src ? '<img src="' + esc(src) + '">' : icon('plus')}</span>${tr(src ? 'Change cover' : 'Choose cover')}<input hidden type="file" id="cover-file" accept="image/*"></label>
 <details ${e.coverUrl ? 'open' : ''}><summary>${tr('Image link')}</summary>${input('coverUrl', 'Cover URL', 'type="url"')}</details>
 ${type === 'MOVIE' ? input('minutes', 'Duration in minutes', 'type="number" min="1" max="999999"', e.minutes || '') : type === 'CUSTOM' ? '' : input('extra', type === 'GAME' ? 'Platform' : 'Author', 'maxlength="1024"', e.platform || e.author)}
 ${input('year', 'Year', 'type="number" min="1" max="9999"', e.year || '')}${input('genres', 'Genres / tags', 'maxlength="1024"')}
 </section><section><div class="row"><small>${tr('Status')}</small>${statusInput(e, true)}</div>
 <label class="date"><small>${tr({ GAME: 'Finished playing', MOVIE: 'Watched on', BOOK: 'Finished reading' }[type] || 'Completion date')}</small>${input('finishedOn', 'Completion date', 'type="date"', e.finishedOn || today())}</label>
 ${ratingButtons(rating)}
 <textarea name="description" maxlength="20000" placeholder="${attr('Add description')}">${esc(e.description)}</textarea></section></div></form>`);
}
function details(e) {
  const extra = [e.year, meta(e), e.creator, e.genres].filter(Boolean).map(esc).join(' · ');
  dialog(`<div class="bar">${ico('back', 'Close', 'close')}<small>${attr(category().label)}</small>${ico('brush', 'Draw cover', 'draw')}${ico('edit', 'Edit', 'edit')}${ico('trash', 'Delete', 'delete')}</div>
 <div class="detail"><div class="artbox showcase"><button data-act="flip" aria-label="${attr('Flip cover')}">${cover(e, true)}</button></div>
 <section><div class="row"><h1>${esc(e.title)}</h1>${ribbon(e, 'favorite')}</div>
 <div class="specs">${statusInput(e)}<small>${extra}</small></div>
 ${ratingButtons(e.rating)}<div class="date">${icon('calendar')}<input id="main-date" type="date" value="${esc(e.finishedOn)}"></div>
 <textarea id="description" maxlength="20000" placeholder="${attr({ GAME: 'What stood out in this game?', BOOK: 'What stayed with you from this book?', MOVIE: 'Which scene stayed with you?' }[e.kind] || 'What stood out?')}">${esc(e.description)}</textarea>
 ${notes(e)}<div class="repeat"><button data-act="repeat">${icon('plus')}${tr({ GAME: 'Add playthrough', MOVIE: 'Add rewatch', BOOK: 'Add reread' }[e.kind] || 'Add repeat entry')}</button>${ico('move', 'Move', 'move')}</div></section></div>`);
}
function paintPanel() {
  dialog(`<div class="bar">${ico('close', 'Close', 'detail-back')}<h2>${tr('Draw cover')}</h2>${button(tr('Save'), 'draw-save', 'class="primary"')}</div>
 <div class="canvas-space"><canvas id="paint" width="500" height="704"></canvas></div><div class="paint-tools">
 <label title="${attr('Brush color')}"><input id="brush-color" type="color" value="${brushColor}"></label>
 ${ico('fill', 'Fill', 'fill')}${ico('undo', 'Undo', 'undo')}${ico('redo', 'Redo', 'redo')}
 <button data-act="size" title="${attr('Brush size')}"><i style="width:${brushSize / 2 + 6}px"></i></button>
 ${ico('erase', 'Eraser', 'erase')}${ico('trace', 'Onion skin', 'trace')}${ico('close', 'Clear canvas', 'draw-clear')}</div>`);
}
function drawModal() {
  if (modal === 'profile') profile();
  else if (modal === 'filters') filters();
  else if (modal === 'form') editor(draft);
  else if (modal === 'detail') details(entry(selected));
  else if (modal === 'support')
    dialog(
      `<div class="row"><h2>${tr('Support author')}</h2>${ico('close', 'Close', 'close')}</div><p>${tr('INDEX_IT is completely free, with no subscriptions or locked features. If you like the app, you can support me using the links below.')}</p><a href="https://pay.cloudtips.ru/p/c5367490">CloudTips</a> · <a href="https://boosty.to/marusikko">Boosty</a>`,
    );
  else if (modal === 'draw') drawCanvas();
  else if (modal === 'stats') {
    dialog(
      '<div class="row"><h2>Statistics</h2><span class="spacer"></span>' +
        button('Close', 'close') +
        '</div>' +
        state.categories
          .map(
            (c) =>
              '<p>' +
              esc(c.label) +
              ' · ' +
              state.entries.filter((e) => e.categoryId === c.id).length +
              '</p>',
          )
          .join('') +
        '<p>Total · ' +
        state.entries.length +
        '</p>',
    );
  } else if (modal === 'move') {
    dialog(
      '<h2>Move to list</h2>' +
        activeCategories()
          .map((c) => button(c.label, 'move-to', 'data-id="' + esc(c.id) + '"'))
          .join(' ') +
        button('Cancel', 'detail-back'),
    );
  } else if (modal === 'categories') {
    dialog(
      '<div class="row"><h2>Manage lists</h2><span class="spacer"></span>' +
        button('Close', 'close') +
        '</div>' +
        activeCategories()
          .map(
            (c, i) =>
              '<div class="row panel"><span class="spacer">' +
              esc(c.label) +
              '</span>' +
              button('↑', 'list-up', 'data-id="' + esc(c.id) + '" ' + (i === 0 ? 'disabled' : '')) +
              button(
                'Remove',
                'list-remove',
                'data-id="' + esc(c.id) + '" ' + (activeCategories().length === 1 ? 'disabled' : ''),
              ) +
              '</div>',
          )
          .join('') +
        (activeCategories().length < 4 ? button('Add list', 'category-add') : ''),
    );
    if (kind(category()) === 'CUSTOM')
      $('.dialog').insertAdjacentHTML(
        'beforeend',
        '<div class="choices">' +
          ['WAVE', 'DISC', 'STACK', 'ORBIT', 'PRISM', 'STEPS', 'TILES', 'CROSS']
            .map(
              (v) =>
                '<button data-act="set-icon" data-value="' +
                v +
                '" title="' +
                v +
                '">' +
                symbol(v) +
                '</button>',
            )
            .join('') +
          '</div>',
      );
  } else if (modal === 'category-add') {
    dialog(
      '<h2>New category</h2>' +
        state.categories
          .filter((c) => c.archived)
          .map(
            (c) =>
              button(c.label, 'restore-list', 'data-id="' + esc(c.id) + '"') +
              (kind(c) === 'CUSTOM'
                ? ico('trash', 'Delete permanently', 'purge', 'data-id="' + esc(c.id) + '"')
                : ''),
          )
          .join(' ') +
        '<form id="category-form" class="fields"><input name="label" required maxlength="48" placeholder="Category name"><select name="icon">' +
        ['PRISM', 'BOOK', 'FILM', 'GAMEPAD', 'DISC', 'STACK', 'TILES', 'WAVE', 'ORBIT', 'STEPS', 'CROSS']
          .map((i) => '<option>' + i + '</option>')
          .join('') +
        '</select><button class="primary">Create</button>' +
        button('Cancel', 'close', 'type="button"') +
        '</form>',
    );
  }
}
function notes(e) {
  let n = [];
  try {
    n = JSON.parse(e.history || '[]');
  } catch {}
  return n
    .map(
      (v) =>
        '<div class="panel"><small>' +
        esc(v.date) +
        '</small><p>' +
        esc(v.text) +
        '</p>' +
        button(tr('Edit'), 'note-edit', 'data-id="' + esc(v.id) + '"') +
        button(tr('Delete'), 'note-delete', 'data-id="' + esc(v.id) + '"') +
        '</div>',
    )
    .join('');
}
function openForm(e) {
  editing = !!e;
  draft = e
    ? structuredClone(e)
    : {
        id: id(),
        title: '',
        categoryId: category().id,
        stage: 'DONE',
        finishedOn: today(),
        description: '',
        favorite: false,
        year: 0,
      };
  rating = draft.rating || null;
  modal = 'form';
  render();
}
function fileData(file) {
  return new Promise((res, rej) => {
    const r = new FileReader();
    r.onload = () => res(r.result);
    r.onerror = rej;
    r.readAsDataURL(file);
  });
}
async function imageUrl(url) {
  const r = await fetch(url);
  if (!r.ok) throw Error('Image download failed');
  const blob = await r.blob();
  if (!blob.type.startsWith('image/') || blob.size > 20 * 1024 ** 2) throw Error('Invalid cover');
  return fileData(blob);
}
document.addEventListener('click', async (ev) => {
  if (ev.target.matches('input[type=date]')) {
    ev.preventDefault();
    dateWheel(ev.target, tick, tr);
    return;
  }
  const b = ev.target.closest('[data-act]');
  if (!b) {
    if (ev.target.classList.contains('overlay') && modal !== 'draw') close();
    return;
  }
  const a = b.dataset.act,
    e = entry(selected);
  advance(a);
  switch (a) {
    case 'close':
      return close();
    case 'category':
      tick();
      prefs.category = b.dataset.id;
      prefs.query = '';
      return saveView();
    case 'category-add':
      if (activeCategories().length >= 4) return;
      modal = a;
      break;
    case 'categories':
      modal = a;
      break;
    case 'list-up': {
      const list = activeCategories(),
        i = list.findIndex((c) => c.id === b.dataset.id);
      if (i > 0) {
        const a = state.categories.indexOf(list[i]),
          z = state.categories.indexOf(list[i - 1]);
        [state.categories[a], state.categories[z]] = [state.categories[z], state.categories[a]];
        await persist();
      }
      break;
    }
    case 'list-remove': {
      const c = state.categories.find((x) => x.id === b.dataset.id);
      if (activeCategories().length > 1 && confirm(tr('Add the category again to restore its entries.'))) {
        c.archived = true;
        delete c.position;
        prefs.category = activeCategories()[0].id;
        await persist();
      }
      break;
    }
    case 'restore-list': {
      const c = state.categories.find((x) => x.id === b.dataset.id);
      if (!c || activeCategories().length >= 4) return;
      c.archived = false;
      delete c.position;
      prefs.category = c.id;
      return closeAfterSave();
    }
    case 'filters':
    case 'support':
      modal = a;
      break;
    case 'stage':
      prefs.filter = b.dataset.value;
      return closeAfterSave();
    case 'order':
      prefs.sort = b.dataset.value;
      return closeAfterSave();
    case 'mode':
      prefs.appearance = b.dataset.value;
      return saveView();
    case 'edit-name':
      $('#profile-name').select();
      return;
    case 'size':
      brushSize = { 3: 8, 8: 18, 18: 36, 36: 3 }[brushSize];
      b.firstChild.style.width = brushSize / 2 + 6 + 'px';
      return;
    case 'bookmark': {
      const target = entry(b.dataset.id);
      target.favorite = !target.favorite;
      tick();
      await persist();
      if (prefs.favorites) return render();
      b.setAttribute('aria-pressed', target.favorite);
      b.animate(
        [{ translate: '0 0' }, { translate: '0 9px' }, { translate: '0 -2px' }, { translate: '0 0' }],
        270,
      );
      return;
    }
    case 'quick-delete':
    case 'quick-move':
      selected = b.closest('.card').dataset.id;
      $('#cards').classList.remove('arrange');
      if (a === 'quick-delete') {
        if (confirm(tr('Delete entry?'))) {
          state.entries = state.entries.filter((x) => x.id !== selected);
          return closeAfterSave();
        }
        return;
      }
      modal = 'move';
      break;
    case 'rename': {
      const c = category(),
        label = prompt(tr('List name'), c.label);
      if (label?.trim()) c.label = label.trim().slice(0, 48);
      return save();
    }
    case 'choose-category': {
      const f = Object.fromEntries(new FormData($('#entry-form')));
      Object.assign(draft, f, { categoryId: b.dataset.id });
      if (!editing) {
        draft.author = null;
        draft.platform = null;
        draft.minutes = null;
      } else if (draft.kind === 'GAME') draft.platform = f.extra;
      else if (draft.kind === 'BOOK') draft.author = f.extra;
      return render();
    }
    case 'set-icon':
      category().icon = b.dataset.value;
      return closeAfterSave();
    case 'purge': {
      const c = state.categories.find((x) => x.id === b.dataset.id && x.archived && kind(x) === 'CUSTOM');
      if (c && confirm(tr('Permanent list warning'))) {
        state.entries = state.entries.filter((e) => e.categoryId !== c.id);
        state.categories = state.categories.filter((t) => t !== c);
        return save();
      }
      return;
    }
    case 'catalog-select': {
      const hit = catalogResults[Number(b.dataset.id)];
      if (!hit) return;
      const f = $('#entry-form');
      f.elements.title.value = hit.title;
      if (hit.year) f.elements.year.value = hit.year;
      if (hit.author && f.elements.extra) f.elements.extra.value = hit.author;
      draft.remoteCover = hit.remoteCover;
      draft.catalogId = hit.catalogId;
      if (hit.remoteCover) $('#cover-preview').innerHTML = '<img src="' + esc(hit.remoteCover) + '">';
      $('#results').replaceChildren();
      return;
    }
    case 'discover': {
      const f = $('#entry-form');
      if (!f.elements.title.value.trim()) {
        f.elements.title.focus();
        return;
      }
      clearTimeout(searchDelay);
      catalogCategory = f.elements.categoryId.value;
      return searchCatalog(f.elements.title.value);
    }
    case 'rate': {
      const value = Number(b.dataset.value),
        previous = modal === 'form' ? rating : e.rating;
      rating = previous === value ? null : value;
      tick();
      $('.rating-label output').innerHTML = rating ? pixels(rating, 1) : '—';
      document.querySelectorAll('.rating button').forEach((el, i) => {
        const delay = Math.abs((previous || 0) - i) * 24;
        el.style.transitionDelay = delay + 'ms';
        if (i < previous !== i < rating) {
          const sequence = [
            'inset(0 100% 50% 0)',
            'inset(0 50% 50% 0)',
            'inset(0 50% 0 0)',
            'inset(0 0 0 0)',
          ];
          el.animate(
            (i < rating ? sequence : sequence.reverse()).map((clipPath) => ({
              clipPath,
              background: 'var(--accent)',
            })),
            { duration: 115, delay, easing: 'steps(3,end)' },
          );
        }
        el.classList.toggle('on', i < rating);
      });
      if (modal === 'detail') {
        e.rating = rating;
        await persist();
      }
      return;
    }
    case 'flip': {
      showDrawing = !showDrawing;
      b.innerHTML = cover(e, true);
      b.animate([{ transform: 'perspective(950px) rotateY(-85deg)' }, { transform: 'none' }], 310);
      return;
    }
    case 'repeat':
    case 'note-edit': {
      const notes = JSON.parse(e.history || '[]'),
        item = notes.find((n) => n.id === b.dataset.id);
      modal = 'note';
      dialog(
        `<form class="fields" id="note-form"><div class="row"><h2>${tr('Notes')}</h2>${ico('close', 'Close', 'detail-back')}</div><input name="id" type="hidden" value="${esc(item?.id || id())}"><input name="date" type="date" required value="${esc(item?.date || today())}"><textarea maxlength="20000" name="text">${esc(item?.text)}</textarea><button class="primary">${tr('Save')}</button></form>`,
      );
      return;
    }
    case 'note-delete':
      if (confirm(tr('Delete entry?'))) {
        e.history = JSON.stringify(JSON.parse(e.history).filter((n) => n.id !== b.dataset.id));
        await persist();
      }
      break;
    case 'erase':
      fillMode = false;
      eraser = !eraser;
      return updatePaintTool();
    case 'trace': {
      const canvas = $('#paint');
      const reference = e.coverData || poster(e);
      const on = b.classList.toggle('active');
      canvas.style.backgroundImage = on
        ? 'linear-gradient(#ffffffaa,#ffffffaa),url("' + reference + '")'
        : '';
      canvas.style.backgroundSize = '100% 100%';
      return;
    }
    case 'undo':
      return undoPaint();
    case 'redo':
      return redoPaint();
    case 'fill':
      fillMode = !fillMode;
      eraser = false;
      return updatePaintTool();
    case 'profile':
    case 'stats':
      modal = a;
      break;
    case 'guide-start':
      modal = null;
      guideStep = 0;
      break;
    case 'guide-skip':
      return finishGuide();
    case 'guide-next':
      if (++guideStep >= guideItems.length) return finishGuide();
      break;
    case 'avatar-remove':
      if (confirm('Remove profile photo?')) {
        delete prefs.avatar;
        await persist();
      }
      break;
    case 'reset-filter':
      Object.assign(prefs, { query: '', filter: '', favorites: false, minRating: 0 });
      return saveView();
    case 'add':
      return openForm();
    case 'detail': {
      const start = b.querySelector('.cover')?.getBoundingClientRect();
      selected = b.dataset.id;
      showDrawing = false;
      modal = 'detail';
      render();
      if (start) {
        $('.dialog').style.animation = 'none';
        reveal(start, $('.showcase .cover'));
      }
      return;
    }
    case 'edit':
      return openForm(e);
    case 'move':
      modal = 'move';
      break;
    case 'detail-back':
      if (modal === 'draw' && strokes.length && !confirm(tr('Discard changes?'))) return;
      modal = 'detail';
      break;
    case 'move-to': {
      const c = state.categories.find((x) => x.id === b.dataset.id);
      if (!c) return;
      e.categoryId = c.id;
      e.shelfPosition =
        Math.max(
          0,
          ...state.entries
            .filter((x) => x !== e && x.categoryId === c.id)
            .map((x) => Number(x.shelfPosition) || 0),
        ) + 1;
      prefs.category = c.id;
      await persist();
      modal = 'detail';
      break;
    }
    case 'favorite':
      tick();
      e.favorite = !e.favorite;
      await persist();
      break;
    case 'delete':
      if (confirm(tr('Delete entry?'))) {
        state.entries = state.entries.filter((v) => v !== e);
        return closeAfterSave();
      }
      return;
    case 'draw':
      eraser = false;
      fillMode = false;
      modal = 'draw';
      break;
    case 'favorites':
      tick();
      prefs.favorites = !prefs.favorites;
      return saveView();
    case 'layout':
      prefs.list = !prefs.list;
      return saveView();
    case 'zoom-in':
      zoom = Math.max(1, (zoom || defaultColumns()) - 1);
      prefs.list = false;
      return render();
    case 'zoom-out':
      zoom = Math.min(6, (zoom || defaultColumns()) + 1);
      prefs.list = false;
      return render();
    case 'shuffle': {
      const cards = [...document.querySelectorAll('.cinema .card')];
      if (cards.length)
        cards[Math.floor(Math.random() * cards.length)].scrollIntoView({
          behavior: 'smooth',
          block: 'nearest',
          inline: 'center',
        });
      return;
    }
    case 'drawn':
      prefs.drawn = !prefs.drawn;
      saveView();
      $('#cards').classList.add('flipping');
      return;
    case 'import':
      $('#import').click();
      return;
    case 'export':
      return exportZip();
    case 'share':
      return shareImage();
    case 'share-month':
      return shareImage(visible().filter((e) => monthLabel(e.finishedOn) === b.dataset.month));
    case 'draw-clear':
      return clearCanvas();
    case 'draw-save':
      return saveCanvas();
  }
  render();
});
async function closeAfterSave() {
  await persist();
  close();
}
document.addEventListener('change', async (ev) => {
  const t = ev.target;
  if (t.id === 'filter') prefs.filter = t.value;
  else if (t.id === 'min-rating') prefs.minRating = Number(t.value);
  else if (t.id === 'sort') prefs.sort = t.value;
  else if (t.id === 'appearance') prefs.appearance = t.value;
  else if (t.id === 'theme') prefs.theme = t.value;
  else if (t.id === 'language') prefs.language = t.value;
  else if (t.id === 'profile-name') {
    prefs.name = t.value;
    await persist();
    return;
  } else if (t.id === 'avatar-file' && t.files[0]) {
    prefs.avatar = await fileData(t.files[0]);
    return save();
  } else if (t.id === 'haptic') prefs.haptics = t.checked;
  else if (t.id === 'main-date') {
    entry(selected).finishedOn = t.value || null;
    await persist();
    return;
  } else if (t.name === 'stage') {
    t.previousElementSibling.className = 'mark ' + t.value;
    return;
  } else if (t.id === 'detail-status') {
    entry(selected).stage = t.value;
    t.previousElementSibling.className = 'mark ' + t.value;
    await persist();
    return;
  } else if (t.id === 'cover-file' && t.files[0]) {
    draft.remoteCover = null;
    $('#entry-form').elements.coverUrl.value = '';
    draft.coverData = await fileData(t.files[0]);
    $('#cover-preview').innerHTML = '<img width="80" src="' + esc(draft.coverData) + '">';
    return;
  } else return;
  saveView();
});

let searchDelay,
  searchGeneration = 0;
document.addEventListener('input', (ev) => {
  const el = ev.target;
  if (el.id === 'search') {
    prefs.query = el.value;
    const pos = el.selectionStart;
    rememberSettings();
    render();
    $('#search').focus();
    $('#search').setSelectionRange(pos, pos);
  }
  if (el.id === 'description') {
    entry(selected).description = el.value;
    persist();
  }
  if (el.name === 'title') {
    clearTimeout(searchDelay);
    searchGeneration++;
    $('#results').replaceChildren();
    const term = el.value.trim();
    if (term.length >= 2 && guideStep < 0)
      searchDelay = setTimeout(() => {
        if (!el.isConnected) return;
        catalogCategory = draft.categoryId;
        searchCatalog(term);
      }, 550);
  }
});
function reorder(from, to) {
  const list = visible(),
    ids = new Set(list.map((e) => e.id));
  const a = list.findIndex((e) => e.id === from),
    b = list.findIndex((e) => e.id === to);
  if (a < 0 || b < 0 || a === b || prefs.sort !== 'shelf') return;
  list.splice(b, 0, list.splice(a, 1)[0]);
  const all = state.entries
    .filter((e) => e.categoryId === category().id)
    .sort((a, b) => Number(a.shelfPosition) - Number(b.shelfPosition));
  let i = 0;
  all.forEach((e, index) => {
    (ids.has(e.id) ? list[i++] : e).shelfPosition = index;
  });
  save();
}
let dragId;
document.addEventListener('dragstart', (e) => {
  dragId = e.target.closest('.card')?.dataset.id;
  if (!dragId || prefs.sort !== 'shelf') return e.preventDefault();
  clearTimeout(hold);
  e.dataTransfer.setData('text/plain', dragId);
});
document.addEventListener('dragover', (e) => {
  if (e.target.closest('.card')) e.preventDefault();
});
document.addEventListener('drop', (e) => {
  e.preventDefault();
  reorder(dragId, e.target.closest('.card')?.dataset.id);
  dragId = null;
});
let hold,
  gesture,
  ignoreUntil = 0;
document.addEventListener('contextmenu', (e) => {
  if (e.target.closest('.card,.rail,.logo')) e.preventDefault();
});
document.addEventListener(
  'click',
  (e) => {
    if (Date.now() < ignoreUntil) {
      e.preventDefault();
      e.stopImmediatePropagation();
      return;
    }
    if ($('.arrange') && !e.target.closest('.edit-tools')) {
      e.stopImmediatePropagation();
      $('.arrange').classList.remove('arrange');
    }
  },
  true,
);
document.addEventListener('pointerdown', (e) => {
  clearTimeout(hold);
  if (!e.isPrimary) {
    gesture = null;
    return;
  }
  const el = e.target.closest(
    '[data-act=category],.card,.logo,.showcase button,main,.identity .profile,.rating-label output',
  );
  if (!el || e.target.closest('[data-act=bookmark],.edit-tools')) return;
  const g = (gesture = { el, x: e.clientX, y: e.clientY });
  if (el.matches('main,.showcase button')) return;
  hold = setTimeout(() => {
    if (gesture !== g) return;
    tick();
    g.held = true;
    if (el.matches('.card')) {
      $('#cards').classList.add('arrange');
      el.classList.add('held');
    }
    if (el.matches('[data-act=category]')) el.classList.add('moving');
    if (el.matches('.logo')) el.classList.add('vibrate');
  }, 430);
});
document.addEventListener('pointermove', (e) => {
  const g = gesture;
  if (!g) return;
  const dx = e.clientX - g.x,
    dy = e.clientY - g.y;
  if (Math.hypot(dx, dy) > 9 && !g.held) clearTimeout(hold);
  if (g.held && g.el.classList.contains('moving')) g.el.style.translate = dx + 'px 0';
  if (!modal && prefs.theme === 'overcast' && $('main').scrollTop === 0 && dy > 0 && e.buttons)
    $('.count').style.scale = '1 ' + (1 + Math.min(0.55, dy / 300));
});
document.addEventListener('pointercancel', () => {
  gesture = null;
  clearTimeout(hold);
  $('.moving')?.removeAttribute('style');
  $('.moving')?.classList.remove('moving');
});
document.addEventListener('pointerup', (e) => {
  clearTimeout(hold);
  const g = gesture;
  gesture = null;
  if (!g || !g.el.isConnected) return;
  const { el, held } = g,
    dx = e.clientX - g.x,
    dy = e.clientY - g.y;
  $('.count').style.scale = '';
  if (held) {
    ignoreUntil = Date.now() + 300;
    if (el.matches('.logo')) {
      el.classList.remove('vibrate');
      advance('share');
      shareImage();
      return;
    }
    if (el.matches('.identity .profile') && prefs.avatar && confirm(tr('Remove profile photo?'))) {
      delete prefs.avatar;
      save();
    }
    if (el.matches('.rating-label output')) {
      if (modal === 'form') {
        rating = null;
        el.textContent = '—';
        document.querySelectorAll('.rating button').forEach((x) => x.classList.remove('on'));
      } else {
        entry(selected).rating = null;
        save();
      }
      return;
    }
    if (el.matches('.card')) {
      el.classList.remove('held');
      reorder(el.dataset.id, document.elementFromPoint(e.clientX, e.clientY)?.closest('.card')?.dataset.id);
      return;
    }
    if (el.matches('.moving')) {
      const a = activeCategories(),
        i = a.findIndex((c) => c.id === el.dataset.id);
      const j = Math.max(0, Math.min(a.length - 1, i + Math.round(dx / el.offsetWidth)));
      if (i !== j) {
        advance('reordered');
        a.splice(j, 0, a.splice(i, 1)[0]);
        state.categories = [...a, ...state.categories.filter((c) => c.archived)];
        save();
      } else {
        prefs.category = el.dataset.id;
        modal = 'categories';
        save();
      }
    }
  } else if (Math.abs(dx) > 56 && Math.abs(dx) > Math.abs(dy) * 1.4) {
    if (el.closest('.showcase')) {
      el.click();
      ignoreUntil = Date.now() + 250;
      return;
    }
    if (!modal && zoom !== 1 && !el.closest('footer')) {
      const a = activeCategories(),
        next = a[a.indexOf(category()) + Math.sign(-dx)];
      if (next) {
        advance('category');
        tick();
        prefs.category = next.id;
        save();
      }
      ignoreUntil = Date.now() + 250;
    }
  }
});
document.addEventListener('submit', async (ev) => {
  ev.preventDefault();
  const form = ev.target,
    f = Object.fromEntries(new FormData(form));
  if (form.id === 'search-form') return closeAfterSave();
  if (form.id === 'note-form') {
    const e = entry(selected);
    if (
      e.finishedOn &&
      f.date < e.finishedOn &&
      !confirm(tr('This date is earlier than the original date. Keep it?'))
    )
      return;
    const history = JSON.parse(e.history || '[]').filter((n) => n.id !== f.id);
    history.push(f);
    e.history = JSON.stringify(history.sort((a, b) => a.date.localeCompare(b.date)));
    modal = 'detail';
    return save();
  }
  if (form.id === 'category-form') {
    if (!f.label.trim()) return;
    const c = {
      id: 'user/' + f.label.trim().toLowerCase(),
      label: f.label.trim(),
      icon: f.icon,
      createdAt: Date.now(),
    };
    if (state.categories.some((x) => x.id === c.id))
      return alert(ru('Категория уже существует', 'Category already exists'));
    state.categories.push(c);
    prefs.category = c.id;
    return closeAfterSave();
  }
  if (form.id !== 'entry-form') return;
  try {
    const c = state.categories.find((c) => c.id === f.categoryId);
    const e = {
      ...draft,
      title: f.title.trim(),
      categoryId: c.id,
      kind: editing ? draft.kind : kind(c),
      year: Number(f.year) || 0,
      stage: f.stage,
      rating,
      finishedOn: f.finishedOn || null,
      description: f.description,
      genres: f.genres,
      platform: null,
      author: null,
      minutes: null,
    };
    if (e.kind === 'GAME') e.platform = f.extra || null;
    if (e.kind === 'BOOK') e.author = f.extra || null;
    if (e.kind === 'MOVIE') e.minutes = Number(f.minutes) || null;
    if (f.coverUrl || draft.remoteCover) {
      try {
        e.coverData = await imageUrl(f.coverUrl || draft.remoteCover);
      } catch {
        if (f.coverUrl) throw Error('Cover could not be downloaded');
        alert('Cover unavailable; entry saved without it.');
      }
    }
    delete e.remoteCover;
    if (!e.title) return;
    if (!editing) e.shelfPosition = Date.now();
    delete e.coverUrl;
    delete e.extra;
    state.entries = state.entries.filter((x) => x.id !== e.id);
    state.entries.push(e);
    prefs.category = c.id;
    if (!editing) Object.assign(prefs, { query: '', filter: '', favorites: false, minRating: 0 });
    await closeAfterSave();
  } catch (e) {
    alert(e.message);
  }
});
document.addEventListener('keydown', (ev) => {
  if ($('dialog[open]')) return;
  if (ev.key === 'Escape' && modal) close();
  if (ev.key === 'Enter' && ev.target.matches('.card')) {
    selected = ev.target.dataset.id;
    modal = 'detail';
    render();
  }
});
let pinch = 0;
document.addEventListener(
  'touchstart',
  (e) => {
    if (e.touches.length === 2 && !modal)
      pinch = Math.hypot(
        e.touches[0].clientX - e.touches[1].clientX,
        e.touches[0].clientY - e.touches[1].clientY,
      );
  },
  { passive: true },
);
document.addEventListener(
  'touchend',
  (e) => {
    if (!pinch) return;
    if (e.touches.length === 1) {
      return;
    }
    pinch = 0;
  },
  { passive: true },
);
document.addEventListener(
  'touchmove',
  (e) => {
    if (!pinch || e.touches.length !== 2 || modal) return;
    if (e.cancelable) e.preventDefault();
    const d = Math.hypot(
      e.touches[0].clientX - e.touches[1].clientX,
      e.touches[0].clientY - e.touches[1].clientY,
    );
    if (d > pinch * 1.22 || d < pinch * 0.82) {
      zoom = Math.max(1, Math.min(6, (zoom || defaultColumns()) + (d > pinch ? -1 : 1)));
      pinch = d;
      render();
    }
  },
  { passive: false },
);

function download(blob, name) {
  const url = URL.createObjectURL(blob),
    a = document.createElement('a');
  a.href = url;
  a.download = name;
  a.click();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}
async function jpeg(src) {
  const img = new Image();
  img.src = src;
  await img.decode();
  const c = document.createElement('canvas'),
    scale = Math.min(1, 1600 / Math.max(img.width, img.height));
  c.width = Math.max(1, Math.round(img.width * scale));
  c.height = Math.max(1, Math.round(img.height * scale));
  c.getContext('2d').drawImage(img, 0, 0, c.width, c.height);
  const blob = await new Promise((r) => c.toBlob(r, 'image/jpeg', 0.9));
  return new Uint8Array(await blob.arrayBuffer());
}
async function exportZip() {
  try {
    const files = {},
      entries = [];
    for (const e of state.entries) {
      const { coverData, drawingData } = e;
      const record = {
        id: String(e.id),
        title: e.title,
        kind: e.kind,
        categoryId: e.categoryId,
        shelfPosition: String(e.shelfPosition || 0),
        year: Number(e.year) || 0,
        stage: e.stage,
        favorite: !!e.favorite,
        description: e.description || '',
        cover: !!coverData,
        drawing: !!drawingData,
      };
      for (const key of [
        'rating',
        'platform',
        'author',
        'minutes',
        'history',
        'finishedOn',
        'catalogId',
        'creator',
        'genres',
      ]) {
        if (e[key] !== null && e[key] !== undefined && e[key] !== '') record[key] = e[key];
      }
      entries.push(record);
      if (coverData) files['covers/' + e.id + '.jpg'] = await jpeg(coverData);
      if (drawingData) {
        const img = new Image();
        img.src = drawingData;
        await img.decode();
        const c = document.createElement('canvas');
        c.width = img.width;
        c.height = img.height;
        c.getContext('2d').drawImage(img, 0, 0);
        const blob = await new Promise((r) => c.toBlob(r, 'image/png'));
        files['drawings/' + e.id + '.png'] = new Uint8Array(await blob.arrayBuffer());
      }
    }
    const categories = state.categories.map((c) => ({
      id: c.id,
      label: c.label,
      icon: c.icon,
      createdAt: c.createdAt || 0,
      ...(c.archived ? { archived: true } : {}),
    }));
    files['library.json'] = strToU8(JSON.stringify({ format: 'dev.folio.library/6', categories, entries }));
    download(new Blob([zipSync(files)], { type: 'application/zip' }), 'INDEX_IT.zip');
  } catch (e) {
    alert('Export failed: ' + e.message);
  }
}
function dataUrl(bytes, type) {
  let s = '';
  for (let i = 0; i < bytes.length; i += 8192) s += String.fromCharCode(...bytes.subarray(i, i + 8192));
  return 'data:' + type + ';base64,' + btoa(s);
}
$('#import').addEventListener('change', async (ev) => {
  const file = ev.target.files[0];
  ev.target.value = '';
  if (!file) return;
  try {
    if (file.size > 1024 ** 3) throw Error('Archive too large');
    let total = 0;
    const files = unzipSync(new Uint8Array(await file.arrayBuffer()), {
      filter: (f) => {
        total += f.originalSize;
        if (total > 128 * 1024 ** 2) throw Error('Expanded archive too large');
        return /^(library\.json|covers\/\d+\.jpg|drawings\/\d+\.png)$/.test(f.name);
      },
    });
    const m = JSON.parse(strFromU8(files['library.json']));
    if (
      !/^dev\.folio\.library\/[1-6]$/.test(m.format) ||
      !Array.isArray(m.entries) ||
      !Array.isArray(m.categories) ||
      !m.categories.length
    )
      throw Error('Unsupported archive');
    const categories = m.categories.filter((c) => typeof c.id === 'string' && typeof c.label === 'string');
    if (!categories.length || m.entries.length > 50000) throw Error('Invalid library');
    const entries = m.entries.map((e) => {
      if (
        !/^[1-9]\d{0,18}$/.test(String(e.id)) ||
        (e.rating != null && (!Number.isInteger(e.rating) || e.rating < 1 || e.rating > 10)) ||
        typeof e.title !== 'string' ||
        !stages.includes(e.stage) ||
        !categories.some((c) => c.id === e.categoryId)
      )
        throw Error('Invalid entry');
      const jpg = files['covers/' + e.id + '.jpg'],
        png = files['drawings/' + e.id + '.png'];
      return {
        ...e,
        id: String(e.id),
        coverData: jpg ? dataUrl(jpg, 'image/jpeg') : '',
        drawingData: png ? dataUrl(png, 'image/png') : '',
      };
    });
    if (!confirm('Replace the current library with this backup? Export first if you need to keep it.'))
      return;
    if (new Set(entries.map((e) => e.id)).size !== entries.length) throw Error('Duplicate IDs');
    const previous = state;
    state = { categories, entries };
    Object.assign(prefs, { favorites: false, filter: '', minRating: 0, query: '', drawn: false });
    prefs.category = categories.find((c) => !c.archived)?.id || categories[0].id;
    try {
      await persist();
    } catch (e) {
      state = previous;
      throw e;
    }
    close();
  } catch (e) {
    alert('Import failed: ' + e.message);
  }
});

let strokes = [],
  future = [],
  painting = false,
  brushColor = '#29292b',
  brushSize = 8,
  eraser = false,
  fillMode = false;
function drawCanvas() {
  paintPanel();
  strokes = [];
  future = [];
  const canvas = $('#paint'),
    ctx = canvas.getContext('2d');
  paintZoom(canvas, () => {
    painting = false;
    undoPaint();
    future = [];
  });
  const existing = entry(selected)?.drawingData;
  if (existing) {
    const img = new Image();
    img.onload = () => {
      if (!strokes.length) ctx.drawImage(img, 0, 0, 500, 704);
    };
    img.src = existing;
  }
  updatePaintTool();
  const point = (e) => {
    const r = canvas.getBoundingClientRect();
    return [
      ((e.clientX - r.left) * canvas.width) / r.width,
      ((e.clientY - r.top) * canvas.height) / r.height,
    ];
  };
  canvas.onpointerdown = (e) => {
    canvas.setPointerCapture(e.pointerId);
    rememberPaint(ctx);
    const [x, y] = point(e);
    if (fillMode) {
      flood(ctx, Math.floor(x), Math.floor(y));
      return;
    }
    painting = true;
    ctx.globalCompositeOperation = eraser ? 'destination-out' : 'source-over';
    ctx.beginPath();
    ctx.moveTo(x, y);
    ctx.lineCap = 'round';
    ctx.lineJoin = 'round';
    ctx.strokeStyle = brushColor;
    ctx.lineWidth = brushSize;
    ctx.lineTo(x + 0.01, y);
    ctx.stroke();
  };
  canvas.onpointermove = (e) => {
    if (painting) {
      ctx.lineTo(...point(e));
      ctx.stroke();
    }
  };
  canvas.onpointerup = canvas.onpointercancel = () => {
    painting = false;
    ctx.globalCompositeOperation = 'source-over';
  };
}
function rememberPaint(ctx) {
  strokes.push(ctx.getImageData(0, 0, 500, 704));
  if (strokes.length > 20) strokes.shift();
  future = [];
}
function updatePaintTool() {
  document.querySelector('[data-act="erase"]')?.classList.toggle('active', eraser);
  document.querySelector('[data-act="fill"]')?.classList.toggle('active', fillMode);
}
function undoPaint() {
  const ctx = $('#paint').getContext('2d');
  if (strokes.length) {
    future.push(ctx.getImageData(0, 0, 500, 704));
    ctx.putImageData(strokes.pop(), 0, 0);
  }
}
function redoPaint() {
  const ctx = $('#paint').getContext('2d');
  if (future.length) {
    strokes.push(ctx.getImageData(0, 0, 500, 704));
    ctx.putImageData(future.pop(), 0, 0);
  }
}
function flood(ctx, x, y) {
  if (x < 0 || y < 0 || x >= 500 || y >= 704) return;
  const im = ctx.getImageData(0, 0, 500, 704),
    d = im.data,
    start = (y * 500 + x) * 4;
  const old = Array.from(d.slice(start, start + 4)),
    hex = brushColor.slice(1),
    color = [
      parseInt(hex.slice(0, 2), 16),
      parseInt(hex.slice(2, 4), 16),
      parseInt(hex.slice(4, 6), 16),
      255,
    ];
  if (old.every((v, i) => v === color[i])) return;
  const stack = [start / 4],
    seen = new Uint8Array(500 * 704);
  while (stack.length) {
    const n = stack.pop();
    if (n < 0 || n >= seen.length || seen[n]) continue;
    seen[n] = 1;
    const i = n * 4;
    if (!old.every((v, j) => Math.abs(d[i + j] - v) < 32)) continue;
    d.set(color, i);
    if (n % 500) stack.push(n - 1);
    if (n % 500 < 499) stack.push(n + 1);
    stack.push(n - 500, n + 500);
  }
  ctx.putImageData(im, 0, 0);
}
document.addEventListener('change', (e) => {
  if (e.target.id === 'brush-color') {
    brushColor = e.target.value;
    eraser = false;
    updatePaintTool();
  }
  if (e.target.id === 'brush-size') brushSize = Number(e.target.value);
});
function clearCanvas() {
  if (!confirm(tr('Clear canvas?'))) return;
  const ctx = $('#paint').getContext('2d');
  rememberPaint(ctx);
  ctx.clearRect(0, 0, 500, 704);
}
async function saveCanvas() {
  entry(selected).drawingData = $('#paint').toDataURL('image/png');
  await persist();
  modal = 'detail';
  render();
}
// Canvas export contains only the current category, search and status filters.
async function shareImage(list = visible()) {
  if (!list.length) return alert(tr('Nothing here yet'));
  const c = document.createElement('canvas'),
    w = 900,
    cols = prefs.list ? 1 : 3,
    row = prefs.list ? 88 : 452;
  c.width = w;
  c.height = 150 + Math.ceil(list.length / cols) * row;
  if (c.height > 16000) return alert('Too many entries for one image. Narrow the filter.');
  const ctx = c.getContext('2d'),
    style = getComputedStyle(document.documentElement);
  const color = (k) => style.getPropertyValue('--' + k).trim();
  ctx.fillStyle = color('panel');
  ctx.fillRect(0, 0, w, c.height);
  ctx.fillStyle = color('ink');
  ctx.font = 'bold 31px Mono';
  ctx.fillText('INDEX_IT', 24, 46);
  ctx.font = 'bold 36px Grotesk, sans-serif';
  ctx.fillText($('.hero h2').textContent, 24, 94, 480);
  ctx.font = '18px Mono, sans-serif';
  ctx.fillStyle = color('muted');
  ctx.fillText(
    [
      tr(stageNames[prefs.filter] || 'All'),
      prefs.favorites ? '★' : '',
      prefs.minRating ? prefs.minRating + '+/10' : '',
      prefs.query,
      { shelf: '', date: '▣', rating: '10 ↓ 1', title: 'A ↓ Z' }[prefs.sort],
    ]
      .filter(Boolean)
      .join(' · '),
    24,
    124,
    655,
  );
  const count = String(list.length).padStart(2, '0');
  ctx.fillStyle = color('accent');
  if (['blocks', 'dots'].includes(prefs.theme)) {
    const holder = document.createElement('div');
    holder.innerHTML = pixels(count);
    const size = Math.min(17, 190 / (count.length * 4));
    holder.querySelectorAll('.pixels span').forEach((glyph, i) =>
      glyph.querySelectorAll('i').forEach((cell, j) => {
        if (!cell.className) return;
        const x = w - 24 - size * ((count.length - i) * 4 - 1 - (j % 3)),
          y = 24 + size * Math.floor(j / 3);
        if (prefs.theme === 'dots') {
          ctx.beginPath();
          ctx.arc(x + size / 2, y + size / 2, size * 0.45, 0, Math.PI * 2);
          ctx.fill();
        } else ctx.fillRect(x, y, size - 1, size - 1);
      }),
    );
  } else {
    ctx.font = 'bold 86px Grotesk';
    ctx.textAlign = 'right';
    ctx.fillText(count, w - 24, 101);
    ctx.textAlign = 'left';
  }
  for (let i = 0; i < list.length; i++) {
    const e = list[i],
      x = 20 + (i % cols) * 290,
      y = 150 + Math.floor(i / cols) * row;
    if (!prefs.list) {
      const img = new Image();
      img.src = image(e) || poster(e);
      try {
        await img.decode();
        ctx.save();
        ctx.beginPath();
        ctx.roundRect(x, y, 276, 389, 16);
        ctx.clip();
        ctx.drawImage(img, x, y, 276, 389);
        ctx.restore();
      } catch {}
    }
    ctx.fillStyle = color('ink');
    ctx.font = 'bold 22px Grotesk, sans-serif';
    ctx.fillText(e.title, x, y + (prefs.list ? 27 : 414), prefs.list ? 800 : 275);
    ctx.font = '16px Mono, sans-serif';
    ctx.fillStyle = color('muted');
    ctx.fillText(tr(stageNames[e.stage]), x, y + (prefs.list ? 53 : 437), 180);
    ctx.textAlign = 'right';
    ctx.fillText(
      e.rating ? e.rating + '/10' : '—',
      x + (prefs.list ? 850 : 275),
      y + (prefs.list ? 53 : 437),
    );
    ctx.textAlign = 'left';
    if (prefs.list)
      for (let j = 0; j < 10; j++) {
        ctx.fillStyle = j < e.rating ? color('accent') : color('bg');
        ctx.fillRect(x + 450 + j * 24, y + 27, 20, 20);
      }
  }
  c.toBlob((blob) => {
    if (blob) download(blob, 'INDEX_IT-library.png');
  }, 'image/png');
}

let catalogResults = [],
  catalogCategory = 'GAME';
async function searchCatalog(term) {
  const generation = ++searchGeneration,
    out = $('#results');
  out.textContent = tr('Checking…');
  const c = state.categories.find((x) => x.id === catalogCategory),
    k = kind(c || category());
  const lang = prefs.language || 'en';
  try {
    let results = [];
    if (k === 'BOOK') {
      const r = await fetch(
        'https://openlibrary.org/search.json?limit=12&fields=title,author_name,first_publish_year,cover_i&q=' +
          encodeURIComponent(term),
      );
      if (!r.ok) throw Error('Open Library unavailable');
      results = (await r.json()).docs.map((x) => ({
        title: x.title,
        author: x.author_name?.[0] || '',
        year: x.first_publish_year || 0,
        remoteCover: x.cover_i ? 'https://covers.openlibrary.org/b/id/' + x.cover_i + '-L.jpg' : '',
      }));
    } else {
      const base =
        'https://www.wikidata.org/w/api.php?origin=*&format=json&action=wbsearchentities&language=' +
        encodeURIComponent(lang) +
        '&limit=20&search=';
      const r = await fetch(base + encodeURIComponent(term));
      if (!r.ok) throw Error('Wikidata unavailable');
      const ids = (await r.json()).search.map((x) => x.id);
      if (ids.length) {
        const q = await fetch(
          'https://www.wikidata.org/w/api.php?origin=*&format=json&action=wbgetentities&props=labels%7Cclaims&languages=' +
            encodeURIComponent(lang + '|en') +
            '&ids=' +
            ids.join('%7C'),
        );
        if (!q.ok) throw Error('Wikidata unavailable');
        const entities = (await q.json()).entities;
        for (const id of ids) {
          const x = entities[id],
            claims = x.claims || {},
            types = (claims.P31 || []).map((v) => v.mainsnak?.datavalue?.value?.id);
          if (k === 'GAME' && !types.some((t) => ['Q7889', 'Q1337071', 'Q7058673'].includes(t))) continue;
          if (k === 'MOVIE' && !types.some((t) => ['Q11424', 'Q5398426', 'Q15416', 'Q24856'].includes(t)))
            continue;
          const date = claims.P577?.[0]?.mainsnak?.datavalue?.value?.time || '';
          const pic = claims.P18?.[0]?.mainsnak?.datavalue?.value;
          results.push({
            title: x.labels?.[lang]?.value || x.labels?.en?.value || id,
            year: Number(date.slice(1, 5)) || 0,
            remoteCover: pic
              ? 'https://commons.wikimedia.org/wiki/Special:FilePath/' +
                encodeURIComponent(pic) +
                '?width=700'
              : '',
            catalogId: id,
          });
        }
      }
    }
    if (!out.isConnected || generation !== searchGeneration) return;
    catalogResults = results;
    out.innerHTML = results.length
      ? results
          .map(
            (x, i) =>
              '<div class="row panel"><span class="spacer">' +
              esc(x.title) +
              ' · ' +
              (x.year || '—') +
              '</span>' +
              button(tr('Use'), 'catalog-select', 'data-id="' + i + '"') +
              '</div>',
          )
          .join('')
      : '' + tr('No matches') + '';
  } catch (e) {
    if (generation === searchGeneration) out.textContent = tr('Catalog unavailable');
  }
}

function defaultColumns() {
  return Math.max(
    2,
    Math.min(6, Math.floor((Math.min(innerWidth, 1100) + 14) / (innerWidth > 760 ? 172 : 117))),
  );
}
window.addEventListener('resize', () => {
  if (!zoom) $('.grid')?.style.setProperty('--cols', defaultColumns());
});
matchMedia('(prefers-color-scheme: dark)').addEventListener('change', (ev) => {
  if (prefs.appearance === 'System') document.documentElement.classList.toggle('dark', ev.matches);
});

function intro() {
  if (matchMedia('(prefers-reduced-motion: reduce)').matches || sessionStorage.getItem('index-intro')) return;
  sessionStorage.setItem('index-intro', 'seen');
  const logo = $('.logo'),
    rect = logo.getBoundingClientRect();
  const offset = (innerHeight - rect.height) / 2 - rect.top;
  logo.animate(
    [
      {
        transform: 'translateY(' + offset + 'px) scale(1.6)',
        clipPath: 'inset(0 100% 0 0)',
        easing: 'steps(8,end)',
      },
      {
        offset: 0.52,
        transform: 'translateY(' + offset + 'px) scale(1.6)',
        clipPath: 'inset(0)',
        easing: 'cubic-bezier(.3,.7,.3,1)',
      },
      { transform: 'none', clipPath: 'inset(0)' },
    ],
    960,
  );
  for (const el of document.querySelectorAll('main,footer,.tools,.guide-box,.dot-field'))
    el.animate([{ opacity: 0 }, { offset: 0.56, opacity: 0 }, { opacity: 1 }], 960);
}
