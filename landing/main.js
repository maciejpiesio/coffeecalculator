// Dial product page: language and theme switches, screenshot variants, reveal fallback, count-up.
// The head script has already set <html lang> and data-theme; this file only reacts to changes.
const root = document.documentElement;
const dark = matchMedia('(prefers-color-scheme: dark)');
const still = matchMedia('(prefers-reduced-motion: reduce)');

const text = {
  pl: {
    title: 'Dial: kawa, odmierzona. Parzenie krok po kroku, dziennik, kliknięcia młynka, woda DIY',
    description: 'Dial to darmowa aplikacja open source do parzenia kawy na Androida, Wear OS i do przeglądarki: przepisy przeliczone na Twoją dawkę, timer kroków, dziennik, który podpowiada jedną zmianę na następną filiżankę, nastawy Twojego młynka i woda z soli. Bez konta, reklam i śledzenia.',
    theme: { system: 'Auto', light: 'Jasny', dark: 'Ciemny' },
    themeName: { system: 'Motyw: systemowy', light: 'Motyw: jasny', dark: 'Motyw: ciemny' },
    themeNext: { system: 'Zmień na jasny', light: 'Zmień na ciemny', dark: 'Zmień na systemowy' },
    numbers: 'Dial w liczbach', links: 'Linki',
  },
  en: {
    title: 'Dial: coffee, measured. Guided brewing, brew journal, grind clicks, DIY water',
    description: 'Dial is a free, open-source coffee brewing app for Android, Wear OS and the web: recipes scaled to your dose, a step-by-step brew timer, a journal that suggests one change for the next cup, grind settings for your grinder and DIY brewing water. No account, no ads, no tracking.',
    theme: { system: 'Auto', light: 'Light', dark: 'Dark' },
    themeName: { system: 'Theme: system', light: 'Theme: light', dark: 'Theme: dark' },
    themeNext: { system: 'Switch to light', light: 'Switch to dark', dark: 'Switch to system' },
    numbers: 'Dial in numbers', links: 'Links',
  },
};

const store = (key, value) => { try { value === null ? localStorage.removeItem(key) : localStorage.setItem(key, value); } catch { /* private mode: the choice lasts for this page */ } };
const lang = () => (root.lang === 'pl' ? 'pl' : 'en');
const themeSetting = () => root.getAttribute('data-theme') || 'system';
const shownTheme = () => themeSetting() === 'system' ? (dark.matches ? 'dark' : 'light') : themeSetting();

// One <img> per slot: the variant for the shown language and theme is the only one downloaded.
function shots() {
  const l = lang(), t = shownTheme();
  for (const img of document.querySelectorAll('img.shot')) {
    const src = `assets/shots/${img.dataset.shot}-${l}-${t}.webp`;
    if (img.getAttribute('src') !== src) img.setAttribute('src', src);
    if (!img.dataset.altEn) img.dataset.altEn = img.alt;
    img.alt = l === 'pl' ? img.dataset.altPl : img.dataset.altEn;
  }
}

function paint() {
  const l = lang(), t = text[l], s = themeSetting();
  document.title = t.title;
  document.querySelector('meta[name="description"]').content = t.description;
  for (const b of document.querySelectorAll('[data-set-lang]')) b.setAttribute('aria-pressed', String(b.dataset.setLang === l));
  const btn = document.getElementById('theme');
  document.getElementById('theme-label').textContent = t.theme[s];
  btn.setAttribute('aria-label', `${t.themeName[s]}. ${t.themeNext[s]}`);
  document.querySelector('.numbers').setAttribute('aria-label', t.numbers);
  document.querySelector('footer nav').setAttribute('aria-label', t.links);
  for (const m of document.querySelectorAll('meta[name="theme-color"]')) m.content = shownTheme() === 'dark' ? '#0a0a0a' : '#ffffff';
  shots();
}

for (const b of document.querySelectorAll('[data-set-lang]')) b.addEventListener('click', () => {
  root.lang = b.dataset.setLang; store('dial.site.lang', b.dataset.setLang); paint();
});
document.getElementById('theme').addEventListener('click', () => {
  const next = { system: 'light', light: 'dark', dark: 'system' }[themeSetting()];
  if (next === 'system') root.removeAttribute('data-theme'); else root.setAttribute('data-theme', next);
  store('dial.site.theme', next === 'system' ? null : next); paint();
});
dark.addEventListener('change', paint);
paint();

// Reveal fallback for browsers without scroll-driven animations; CSS handles the rest.
if (!CSS.supports('animation-timeline: view()') && !still.matches && 'IntersectionObserver' in window) {
  const io = new IntersectionObserver(entries => {
    for (const e of entries) if (e.isIntersecting) { e.target.classList.add('in'); io.unobserve(e.target); }
  }, { rootMargin: '0px 0px -10% 0px' });
  for (const el of document.querySelectorAll('.reveal, .figure .phone, .figure .ring')) io.observe(el);
} else {
  for (const el of document.querySelectorAll('.reveal, .figure .phone, .figure .ring')) el.classList.add('in');
}

// Count-up of the numbers band, once, when it comes into view. The final values are already in the markup.
if (!still.matches && 'IntersectionObserver' in window) {
  const io = new IntersectionObserver(entries => {
    for (const e of entries) {
      if (!e.isIntersecting) continue;
      io.unobserve(e.target);
      const el = e.target, end = Number(el.dataset.count), t0 = performance.now(), ms = 900;
      const step = now => {
        const k = Math.min(1, (now - t0) / ms);
        el.textContent = String(Math.round(end * (1 - (1 - k) ** 3)));
        if (k < 1) requestAnimationFrame(step);
      };
      requestAnimationFrame(step);
    }
  }, { threshold: 0.6 });
  for (const el of document.querySelectorAll('[data-count]')) { el.textContent = '0'; io.observe(el); }
}
