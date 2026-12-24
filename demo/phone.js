// Stands in for an Android phone, so that the real app can be tried in a browser. The phone and its files are made up;
// nothing here can see the files of the device you are using.
{
  const MB = 1e6, GB = 1e9;
  const date = new Date(); date.setDate(date.getDate() + 30);
  const until = [date.getFullYear(), date.getMonth() + 1, date.getDate()].map((n) => String(n).padStart(2, '0')).join('-');
  const file = (path, size, note = '', folder = false) => ({ path, size, note, folder, time: 0 });
  const numbered = (n, path, size, note = '') => Array.from({ length: n }, (_, i) => file(path.replace('#', String(i + 1).padStart(3, '0')), Math.round(size * (1.4 - (i / n) * 0.8)), note));
  const LISTS = {
    installers: [file('Download/base-maps-11.apk', 148 * MB), file('Download/video-player.apk', 96 * MB), file('Download/keyboard_2.4.apk', 61 * MB)],
    leftovers: [file('Android/obb/com.old.racing', 1.9 * GB, 'com.old.racing', true), file('Android/data/com.old.racing', 212 * MB, 'com.old.racing', true), file('Android/data/com.photo.effects', 88 * MB, 'com.photo.effects', true)],
    previews: numbered(40, 'DCIM/.thumbnails/#.jpg', 9.1 * MB),
    temporary: [file('Android/data/com.radio.player/cache/stream.tmp', 240 * MB), file('Android/data/com.news.reader/cache/pages', 118 * MB)],
    unfinished: [file('Download/holiday-film.mp4.crdownload', 684 * MB), file('Download/atlas.pdf.part', 37 * MB)],
    empty: numbered(6, 'Music/song-#.mp3', 0),
    logs: numbered(12, 'Android/data/com.radio.player/files/logs/report-#.txt', 0.7 * MB),
    big: [file('DCIM/Camera/VID_20251014_family_dinner.mp4', 3.6 * GB), file('Movies/screen-recording.mp4', 1.8 * GB)],
    whatsapp: numbered(64, 'Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Video/VID-2025#.mp4', 38 * MB),
    copies: numbered(18, 'Download/IMG_2041 (#).jpg', 6.2 * MB, 'DCIM/Camera/IMG_2041.jpg'),
    oldFolders: [file('Android/media/com.sketch.pad', 96 * MB, 'com.sketch.pad', true)],
    downloads: [file('Download/course-notes-2025.pdf', 84 * MB), file('Download/invoice-march.pdf', 2.1 * MB), file('Download/wallpapers.zip', 310 * MB)],
    screenshots: numbered(90, 'Pictures/Screenshots/Screenshot_2025#.png', 1.6 * MB),
    newInstallers: [file('Download/unknown-app.apk', 44 * MB)],
    bins: numbered(7, 'DCIM/.trash/old-photo-#.jpg', 12 * MB),
    personal: [31 * GB, 4120], chats: [1.4 * GB, 6], records: [0.4 * GB, 210], inUse: [9.2 * GB, 540], markers: [0, 34], unknown: [0.9 * GB, 58],
  };
  const TOTAL = 128 * GB, APPS = 46 * GB;
  const groups = {}, held = {};
  for (const [id, list] of Object.entries(LISTS)) groups[id] = typeof list[0] === 'number' ? { size: list[0], count: list[1], items: [] } : { size: list.reduce((sum, one) => sum + one.size, 0), count: list.length, items: list };
  const inside = { seen: true, size: 1.3 * GB, apps: [['Maps', 540], ['Video', 420], ['Music', 220], ['Browser', 120]].map(([name, size]) => ({ id: name, name, size: size * MB })) };
  let waiting = 0;
  const used = () => Object.values(groups).reduce((sum, one) => sum + one.size, 0) + inside.size + APPS + waiting;
  const report = () => ({ total: TOTAL, free: TOTAL - used(), seen: 0, files: 5200, held: waiting, until, several: false, inside, groups });
  const later = (ms, work) => setTimeout(work, ms);
  const weigh = (id) => { groups[id].count = groups[id].items.length; groups[id].size = groups[id].items.reduce((sum, one) => sum + one.size, 0); };

  // The app asks for its report and its pictures; here they come from this page.
  const ask = window.fetch.bind(window);
  window.fetch = (what, ...rest) => (what === '/found' ? Promise.resolve(new Response(JSON.stringify(report()))) : ask(what, ...rest));
  const source = Object.getOwnPropertyDescriptor(HTMLImageElement.prototype, 'src');
  Object.defineProperty(HTMLImageElement.prototype, 'src', { ...source, set(value) {
    if (!String(value).startsWith('/picture/')) return source.set.call(this, value);
    const n = [...value].reduce((sum, letter) => (sum * 31 + letter.charCodeAt(0)) % 997, 7), sky = ['8fb8ff', 'ffd9a3', 'a9efe6', 'cfdcf1'][n % 4], hill = ['1f5fe3', '0f2549', '129c92'][n % 3];
    source.set.call(this, `data:image/svg+xml,${encodeURIComponent(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 40 40"><path fill="#${sky}" d="M0 0h40v40H0z"/><circle cx="${8 + n % 24}" cy="11" r="4" fill="#fff"/><path fill="#${hill}" d="M0 ${24 + n % 8}L${12 + n % 9} ${15 + n % 6}L40 32V40H0z"/></svg>`)}`);
  } });

  try { localStorage.lang ??= 'en'; } catch {}
  window.Native = {
    allowed: () => true, allow() {}, canClearAll: () => false, reminds: () => true, remind() {}, language() {}, seeSizes() {}, clearAll() {}, open() {}, openFolder() {}, appSettings() {},
    scan() { let n = 0; const tick = () => { if ((n += 173) < 5200) { phone.progress(n); later(55, tick); } else { phone.comparing(); later(700, () => phone.found()); } }; later(60, tick); },
    hold(id, which) { later(260, () => { const names = new Set(which.split('//')), gone = which === '//' ? groups[id].items : groups[id].items.filter(({ path }) => names.has(path)); (held[id] ??= []).push(...gone); waiting += gone.reduce((sum, one) => sum + one.size, 0); groups[id].items = groups[id].items.filter((one) => !gone.includes(one)); weigh(id); phone.found(); }); },
    bringBack() { later(260, () => { for (const id in held) { groups[id].items.push(...held[id]); weigh(id); delete held[id]; } waiting = 0; phone.found(); }); },
    freeNow() { later(260, () => { for (const id in held) delete held[id]; waiting = 0; phone.found(); }); },
    measure() { later(200, () => phone.found()); },
  };
}
