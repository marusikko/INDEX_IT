// Geometry and colors follow Poster.kt, ShelfHeader.kt and Marks.kt.
export const samples = [
  ['Control', 2019, 'ACTIVE', 9, 'PC'],
  ['Journey', 2012, 'DONE', 10, 'PS4'],
  ['Inside', 2016, 'DONE', 8, 'Switch'],
  ['Firewatch', 2016, 'PLANNED', null, 'PC'],
  ['Gris', 2018, 'ACTIVE', 8, 'Switch'],
  ['Limbo', 2010, 'DONE', 9, 'PC'],
  ['Dune', 2021, 'DONE', 9, 155],
  ['Arrival', 2016, 'ACTIVE', null, 116],
  ['Moon', 2009, 'PLANNED', null, 97],
  ['Her', 2013, 'DONE', 8, 126],
  ['Solaris', 1961, 'ACTIVE', 9, 'Stanisław Lem'],
  ['1984', 1949, 'DONE', 10, 'George Orwell'],
  ['Foundation', 1951, 'PLANNED', null, 'Isaac Asimov'],
  ['The Waves', 1931, 'DONE', 8, 'Virginia Woolf'],
].map(([title, year, stage, rating, extra], i) => {
  const kind = i < 6 ? 'GAME' : i < 10 ? 'MOVIE' : 'BOOK';
  return {
    id: String(i + 1),
    title,
    year,
    stage,
    rating,
    kind,
    categoryId: kind,
    shelfPosition: i,
    description: '',
    favorite: [0, 6, 11].includes(i),
    [kind === 'GAME' ? 'platform' : kind === 'BOOK' ? 'author' : 'minutes']: extra,
  };
});
const tones =
  'e62b22 cf7738 404c50 f07a38 749ca1 76757a bd653a 657676 383d48 e6443a 234961 c33424 334189 49889c'.split(
    ' ',
  );
export const repeat = (n, f) => Array.from({ length: n }, (_, i) => f(i)).join('');
export function poster(e) {
  const n = Number((BigInt(e.id) - 1n) % 14n);
  const shapes = [
    () =>
      repeat(
        14,
        (i) => `<rect x="${i * 3.5}" y="${39.48 + i * 4.935}" width="${100 - i * 7}" height="4.23"/>`,
      ) + '<circle cx="50" cy="113" r="3.5" fill="#ffebc7"/>',
    () =>
      '<circle cx="62" cy="72" r="29" fill="#ffebc7"/>' +
      repeat(
        6,
        (i) =>
          `<path opacity="${0.23 + 0.11 * i}" d="M0 ${74.73 + i * 8.6}q50 ${i % 2 ? -32 : 32} 100 0V141H0Z"/>`,
      ),
    () =>
      repeat(
        18,
        (i) =>
          `<circle fill="none" stroke="#ffebc7" stroke-opacity=".8" stroke-width=".6" cx="50" cy="91.65" r="${9 + i * 3.2}"/>`,
      ) + '<circle cx="50" cy="91.65" r="6.3" fill="#dc3026"/>',
    () =>
      '<circle cx="36" cy="65" r="23" fill="#ffebc7"/>' +
      repeat(
        12,
        (i) => `<rect x="${(i * 100) / 11 - 3}" y="${50.76 + ((i * 7) % 11) * 5.5}" width="6" height="100"/>`,
      ),
  ];
  const title = e.title
    .toUpperCase()
    .replace(/[&<>]/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;' })[c]);
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" width="500" height="705" viewBox="0 0 100 141"><linearGradient id="g" x2="0" y2="1"><stop stop-color="white" stop-opacity=".18"/><stop offset=".5" stop-opacity="0"/><stop offset="1" stop-color="#16161c" stop-opacity=".6"/></linearGradient><rect width="100" height="141" fill="#${tones[n]}"/><rect width="100" height="141" fill="url(#g)"/><g fill="#16161c">${shapes[n % 4]()}</g><text x="7" y="16" fill="white" font-family="Arial,sans-serif" font-weight="bold" letter-spacing="-.4" font-size="${Math.min(11.5, 144 / title.length)}">${title}</text></svg>`;
  return 'data:image/svg+xml;charset=utf-8,' + encodeURIComponent(svg);
}
const glyphs = ['75557', '26227', '71747', '71717', '55711', '74717', '74757', '71111', '75757', '75717'];
export function pixels(count, pad = 2) {
  const s = String(count).padStart(pad, '0');
  return `<span class="pixels" aria-label="${s}">${[...s].map((d) => '<span>' + repeat(15, (i) => `<i style="--j:${i}" class="${glyphs[d][Math.floor(i / 3)] & (4 >> i % 3) ? 'lit' : ''}"></i>`) + '</span>').join('')}</span>`;
}
const icons = {
  GAMEPAD:
    '<path fill="currentColor" d="M1 8 5 4h14l4 4v11h-5l-3-3H9l-3 3H1Z"/><path stroke="var(--cut)" d="M5 10h6M8 7v6"/><circle cx="17.5" cy="9" r="2.4" class="red"/><circle cx="14" cy="12" r="1.4" fill="var(--cut)"/>',
  FILM: '<g fill="currentColor"><g class="clap"><path d="M2 5 21 1l1 4L3 9Z"/><path stroke="var(--cut)" d="m6 4 3 4m3-5 3 4m2-5 3 4"/></g><path d="M3 10h19v11H3Z"/></g><path fill="var(--cut)" d="m10 12 6 3.5-6 3.5Z"/>',
  BOOK: '<path fill="currentColor" d="M3 2h18v16H6v2h15v2H3Z"/><path stroke="var(--cut)" d="M7 2v15"/><path class="red page" d="M9 2h9v11l-4.5-3L9 13Z"/>',
  user: '<rect x="8" y="2" width="8" height="10" rx="2" fill="currentColor"/><rect x="3" y="14" width="18" height="8" rx="2" fill="currentColor"/>',
  list: '<path stroke="currentColor" d="M7 5h15M7 12h15M7 19h15"/><circle cx="2" cy="5" r="1.8" class="red"/><circle cx="2" cy="12" r="1.8" fill="currentColor"/><circle cx="2" cy="19" r="1.8" fill="currentColor"/>',
  grid: '<path class="red" d="M2 2h9v9H2Z"/><path fill="currentColor" d="M13 2h9v9h-9ZM2 13h9v9H2ZM13 13h9v9h-9Z"/>',
  brush:
    '<path d="M8 13 20 1q4-1 2 3L11 16Z" fill="currentColor"/><path class="red" d="M11 16Q11 23 1 22c4-3 1-8 7-9Z"/>',
  edit: '<path fill="currentColor" d="m2 22 1-5L17 3l4 4L7 21Z"/><path class="red" d="m18 2 2-2 4 4-2 2Z"/>',
  trash: '<path stroke="currentColor" d="M3 6h18M6 10h12v11H6Z"/><path class="red" d="M9 2h6v2H9Z"/>',
  mark: '<path d="M4 1h16v22l-8-5-8 5Z" stroke-linejoin="round" stroke-width="1.7" fill="var(--flag,white)" stroke="var(--edge,#29292b)"/>',
  search:
    '<rect x="3" y="3" width="13" height="13" rx="4" stroke="currentColor"/><path d="m15 15 7 7" stroke="currentColor"/>',
  globe:
    '<circle cx="12" cy="12" r="10" stroke="currentColor"/><ellipse cx="12" cy="12" rx="4" ry="10" stroke="currentColor"/><path stroke="currentColor" d="M2 12h20"/>',
  sun: '<circle cx="12" cy="12" r="5" fill="currentColor"/><path stroke="currentColor" d="M12 1v4m0 14v4M1 12h4m14 0h4M4 4l3 3m10 10 3 3M4 20l3-3M17 7l3-3"/>',
  system:
    '<circle cx="12" cy="12" r="9" stroke="currentColor"/><path fill="currentColor" d="M12 3a9 9 0 0 1 0 18Z"/>',
  moon: '<path fill="currentColor" d="M13 2a10 10 0 1 0 9 12A9 9 0 0 1 13 2"/>',
  trace: '<path stroke="currentColor" d="M12 2Q-6 21 12 22Q30 21 12 2ZM12 6Q5 20 12 22Q19 20 12 6Z"/>',
};
const lines = {
  plus: 'M2 12h20M12 2v20',
  minus: 'M2 12h20',
  close: 'M3 3l18 18M3 21 21 3',
  back: 'M2 12h20M11 3l-9 9 9 9',
  down: 'M6 9l6 6 6-6',
  move: 'M2 6h5l10 12h5m-5-5 5 5-5 5M2 18h5l3-4m4-4 3-4h5m-5-5 5 5-5 5',
  undo: 'M9 5l-6 6 6 6M3 11h11q7 0 7 9',
  redo: 'M15 5l6 6-6 6m6-6H10q-7 0-7 9',
  upload: 'M2 15v6h20v-6M12 16V2L5 9m7-7 7 7',
  download: 'M2 15v6h20v-6M12 2v14l-6-6m6 6 6-6',
  vibrate: 'M2 9v6M7 5v14M12 2v20M17 6v12M22 9v6',
  calendar: 'M3 5h18v16H3ZM3 10h18M7 2v6m10-6v6',
  erase: 'M3 14 14 3l7 7-11 11H9ZM8 9l7 7M8 21h13',
  fill: 'm3 12 9-9 9 9-9 9ZM4 2l9 9m8 5v5',
  link: 'M5 19 19 5M5 5h14v14',
  stats: 'M4 20V9m8 11V3m8 17V6',
};
export function icon(name) {
  return `<svg viewBox="0 0 24 24" class="icon" aria-hidden="true" fill="none" stroke-width="2">${icons[name] || '<path stroke="currentColor" d="' + lines[name] + '"/>'}</svg>`;
}
