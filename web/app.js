// Mouara: bahasa, demo lirik dan maklumat versi (dari version.json).
const $ = (q, el = document) => el.querySelector(q);
const $$ = (q, el = document) => [...el.querySelectorAll(q)];
const store = {
  get: k => { try { return localStorage.getItem(k); } catch { return null; } },
  set: (k, v) => { try { localStorage.setItem(k, v); } catch { /* storan disekat */ } }
};
const T = {
  ms: { play: 'Main', pause: 'Jeda', get: 'Muat turun', version: 'Versi', news: 'Apa yang baharu dalam', needs: 'Android 8.0 ke atas' },
  en: { play: 'Play', pause: 'Pause', get: 'Download', version: 'Version', news: "What's new in", needs: 'Android 8.0 or later' }
};
const asked = new URLSearchParams(location.search).get('lang');
let lang = (asked || store.get('mouara-lang')) === 'en' ? 'en' : 'ms';
let data = null;

/* ---------- lirik ---------- */
const LINES = [
  'Di bawah lampu jalan yang malap',
  'Kita kejar pagi yang belum tiba',
  'Radio perlahan, tingkap terbuka',
  'Biar lagu ini bawa kita pulang'
];
const box = $('#lines');
const WORD = 520, GAP = 700;
let start = 0;
const song = LINES.map(text => {
  const b = document.createElement('button');
  b.type = 'button';
  const words = text.split(' ').map((w, i) => {
    const s = document.createElement('span');
    s.textContent = w;
    if (i) b.append(' ');
    b.append(s);
    return s;
  });
  const line = { b, words, at: start };
  start += words.length * WORD + GAP;
  b.addEventListener('click', () => { clock = line.at; draw(); });
  box.append(b);
  return line;
});
const total = start;
let clock = 0, playing = !matchMedia('(prefers-reduced-motion: reduce)').matches, last = 0, visible = false, raf = 0;

function draw() {
  for (const { b, words, at } of song) {
    const t = clock - at;
    b.classList.toggle('on', t >= 0 && t < words.length * WORD + GAP);
    words.forEach((s, i) => {
      const p = Math.min(1, Math.max(0, (t - i * WORD) / WORD));
      s.style.setProperty('--p', (p * 116 - 8) + '%');
    });
  }
}
function tick(now) {
  clock = (clock + Math.min(now - last, 100)) % total;
  last = now;
  draw();
  raf = requestAnimationFrame(tick);
}
function run() {
  cancelAnimationFrame(raf);
  if (playing && visible) { last = performance.now(); raf = requestAnimationFrame(tick); }
}
const playBtn = $('#playLyrics');
function label() {
  playBtn.textContent = playing ? T[lang].pause : T[lang].play;
  playBtn.setAttribute('aria-pressed', playing);
}
playBtn.addEventListener('click', () => { playing = !playing; label(); run(); });
new IntersectionObserver(([e]) => { visible = e.isIntersecting; run(); }).observe(box);

/* ---------- bahasa ---------- */
function setLang(next) {
  lang = next;
  document.documentElement.lang = lang;
  for (const el of $$('[data-en]')) {
    el.dataset.ms ??= el.textContent;
    el.textContent = el.dataset[lang];
  }
  for (const el of $$('[data-en-alt]')) {
    el.dataset.msAlt ??= el.alt;
    el.alt = lang === 'en' ? el.dataset.enAlt : el.dataset.msAlt;
  }
  const b = $('#lang');
  b.textContent = lang === 'en' ? 'Melayu' : 'English';
  b.setAttribute('aria-label', lang === 'en' ? 'Tukar ke Bahasa Melayu' : 'Switch to English');
  label();
  showVersions();
}
$('#lang').addEventListener('click', () => {
  setLang(lang === 'en' ? 'ms' : 'en');
  store.set('mouara-lang', lang);
});

/* ---------- versi ---------- */
const web = u => /^https:\/\//.test(u || '');
function showVersions() {
  if (!data) return;
  const t = T[lang];
  for (const card of $$('[data-app]')) {
    const a = data[card.dataset.app];
    if (!a) { card.hidden = true; continue; }
    const [y, m, d] = a.date.split('-').map(Number);
    const date = new Date(y, m - 1, d).toLocaleDateString(lang === 'en' ? 'en-GB' : 'ms-MY', { day: 'numeric', month: 'short', year: 'numeric' });
    $('.meta', card).textContent = `${t.version} ${a.version} · ${Math.round(a.size / 1e6)} MB · ${date}`;
    const ready = web(a.url), link = $('.btn', card);
    link.hidden = !ready;
    $('.soon', card).hidden = ready;
    if (ready) { link.href = a.url; link.textContent = `${t.get} ${a.version}`; }
    $('details', card).hidden = !a.sha256;
    $('code', card).textContent = a.sha256 || '';
  }
  const a = data.android;
  $('#heroVersion').textContent = `${t.version} ${a.version} · ${t.needs}`;
  const notes = a.notes?.[lang] || a.notes?.ms || [];
  $('.news').hidden = !notes.length;
  $('#newsTitle').textContent = `${t.news} ${a.version}`;
  $('#news').replaceChildren(...notes.map(n => {
    const li = document.createElement('li');
    li.textContent = n;
    return li;
  }));
  if (web(data.source)) { $('#source').href = data.source; $('#source').hidden = false; }
}

draw();
setLang(lang);
fetch('version.json', { cache: 'no-cache' })
  .then(r => { if (!r.ok) throw new Error(r.status); return r.json(); })
  .then(j => { data = j; showVersions(); })
  .catch(() => { $('#loadError').hidden = false; });
