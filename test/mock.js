// Joins the page to LabServer, where the real scanning code works on a fake phone.
const ask = (name, ...args) => { const x = new XMLHttpRequest(); x.open('GET', `/native/${name}${args.length ? `/${args.map(encodeURIComponent).join('|')}` : ''}`, false); x.send(); return x.responseText; };
const note = (name) => (...args) => { ask(name, ...args); };
window.Native = {
  allowed: () => localStorage.mockAllowed === 'yes',
  allow: () => { localStorage.mockAllowed = 'yes'; setTimeout(() => phone.returned(), 100); },
  scan: () => setTimeout(() => { ask('scan'); let n = 0; const tick = () => { if ((n += 500) < 4000) { phone.progress(n); setTimeout(tick, 60); } else { phone.comparing(); setTimeout(() => phone.found(), window.slow ?? 100); } }; tick(); }, 10),
  hold: (group, which) => setTimeout(() => { const stuck = Number(ask('hold', group, which)); setTimeout(() => { phone.found(); if (stuck) phone.stuck(stuck); }, window.slowMove ?? 0); }, 50),
  bringBack: () => setTimeout(() => { const stayed = Number(ask('bringBack')); phone.found(); if (stayed) phone.stayed(stayed); }, 50),
  freeNow: () => setTimeout(() => { ask('freeNow'); phone.found(); }, 50),
  measure: () => setTimeout(() => { ask('measure'); phone.found(); }, 50),
  open: note('open'), openFolder: note('openFolder'), appSettings: note('appSettings'), seeSizes: note('seeSizes'), clearAll: note('clearAll'),
  canClearAll: () => localStorage.mockNew === 'yes',
  language: note('language'), reminds: () => localStorage.mockRemind !== 'no', remind: (yes) => { localStorage.mockRemind = yes ? 'yes' : 'no'; },
};
