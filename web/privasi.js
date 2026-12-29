// Bahasa sahaja; pilihan dikongsi dengan laman utama.
const get = () => { try { return localStorage.getItem('mouara-lang'); } catch { return null; } };
const asked = new URLSearchParams(location.search).get('lang');
let lang = (asked || get()) === 'en' ? 'en' : 'ms';
const button = document.querySelector('#lang');
function show() {
  document.documentElement.lang = lang;
  for (const el of document.querySelectorAll('[data-en]')) { el.dataset.ms ??= el.textContent; el.textContent = el.dataset[lang]; }
  button.textContent = lang === 'en' ? 'Melayu' : 'English';
  button.setAttribute('aria-label', lang === 'en' ? 'Tukar ke Bahasa Melayu' : 'Switch to English');
}
button.addEventListener('click', () => { lang = lang === 'en' ? 'ms' : 'en'; show(); try { localStorage.setItem('mouara-lang', lang); } catch { /* storan disekat */ } });
show();
