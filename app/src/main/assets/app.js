import { WORDS, LOCALES } from './words.js';
import { createBoard } from './board.js';

// Provided by the Android side.
const { Native } = window;
const $ = (id) => document.getElementById(id);

const KINDS = {
  safe: ['installers', 'leftovers', 'previews', 'temporary', 'inside', 'unfinished', 'empty', 'logs'],
  call: ['big', 'whatsapp', 'copies', 'oldFolders', 'downloads', 'screenshots', 'newInstallers', 'bins'],
  keep: ['personal', 'apps', 'chats', 'records', 'inUse', 'markers', 'unknown'],
};
const PAGE = 50; // files shown at a time

let lang = localStorage.lang ?? ['ar', 'fr'].find((l) => navigator.language.startsWith(l)) ?? 'en';
let kind = 'safe';
let found = null; // the report, with .groups[id] = { size, count, items }
let scanning = false, step = 'looking', seen = 0; // step: which sentence stands under the number while it looks
let opened = null; // the group that is open
let away = false; // gone to the settings to change something that is shown here
let busy = false; // files are moving: until the new list is here, nothing else can be asked for
const choices = new Map(); // what is ticked in each group, until the next look: { all, paths }
const words = () => WORDS[lang];

// ---------- Numbers ----------

const number = (value, digits = 0) => new Intl.NumberFormat(LOCALES[lang], { maximumFractionDigits: digits }).format(value);
function parts(bytes) {
  const [kb, mb, gb] = words().units;
  if (bytes >= 1e9) return [number(bytes / 1e9, bytes < 1e11 ? 1 : 0), gb];
  return bytes >= 5e5 ? [number(bytes / 1e6, bytes < 1e7 ? 1 : 0), mb] : [number(bytes / 1e3, bytes < 1e4 ? 1 : 0), kb];
}
const weigh = (bytes) => parts(bytes).join('\u00a0');
const sizeOf = (id) => found.groups[id].size;
const total = (which) => KINDS[which].reduce((sum, id) => sum + sizeOf(id), 0);
const ordered = (which) => KINDS[which].toSorted((a, b) => sizeOf(b) - sizeOf(a)); // the largest first

// ---------- The board ----------

const board = createBoard($('board'), $('ground'), (which, place) => {
  if (!found || scanning) return;
  let passed = 0; // which group does the tapped tile stand for?
  const id = ordered(which).find((one) => { passed += sizeOf(one) / found.total * 100; return place < Math.max(1, passed); });
  choose(which, id);
});

function showBoard(pace) {
  const share = (bytes) => bytes / found.total * 100;
  const counts = {}, small = {};
  for (const which of ['safe', 'call']) {
    const percent = share(total(which));
    counts[which] = Math.round(percent) || (percent > 0 ? 1 : 0);
    if (percent > 0 && percent < 0.5) small[which] = Math.max(0.4, Math.sqrt(percent));
  }
  const free = Math.max(0, Math.round(share(found.free)));
  counts.keep = Math.max(0, 100 - free - counts.safe - counts.call);
  board.show(counts, small, pace);
  const left = 100 - counts.keep - counts.safe - counts.call;
  $('legend').textContent = words().legend(left, number(left));
  $('board').ariaLabel = $('legend').textContent;
}

function point(id) {
  if (!id || !found) return board.pick();
  const order = ordered(kind), before = order.slice(0, order.indexOf(id)).reduce((sum, one) => sum + sizeOf(one), 0);
  const from = Math.round(before / found.total * 100), to = Math.round((before + sizeOf(id)) / found.total * 100);
  board.pick(kind, from, Math.max(to, sizeOf(id) ? from + 1 : from));
}

// ---------- The number at the top ----------

let counting;
function showTotal(length = 0) {
  const goal = total(kind), started = performance.now();
  $('say').textContent = KINDS[kind].some((id) => found.groups[id].count) ? words().say[kind] : words().none[kind];
  cancelAnimationFrame(counting);
  const step = (now) => {
    const t = length ? Math.min(1, (now - started) / length) : 1;
    [$('number').textContent, $('unit').textContent] = goal ? parts(goal * Math.max(0.02, 1 - (1 - t) ** 3)) : ['0', words().units[2]];
    if (t < 1) counting = requestAnimationFrame(step);
  };
  step(started);
}

function showCount(files, sentence) {
  cancelAnimationFrame(counting);
  $('number').textContent = number(files);
  $('unit').textContent = '';
  $('say').textContent = sentence;
}

// ---------- The groups ----------

const make = (tag, text, className) => Object.assign(document.createElement(tag), text === undefined ? {} : { textContent: text }, className ? { className } : {});
const nameOf = (path) => path.slice(path.lastIndexOf('/') + 1);
const placeOf = (path) => path.slice(0, Math.max(0, path.lastIndexOf('/')));
const FOLDER = '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true"><path d="M3 19V5h6l2 3h10v11z"/></svg>';

function showGroups() {
  const shown = ordered(kind).filter((id) => found.groups[id].count || (id === 'inside' && !found.inside.seen));
  $('groups').replaceChildren(...shown.map((id) => (kind === 'keep' ? keepsake(id) : folder(id))));
  point(opened);
}

function heading(into, id) {
  const [title, what] = words().groups[id], { size, count } = found.groups[id];
  const weight = id === 'inside' && !found.inside.seen ? '?' : size ? weigh(size) : words().count(count);
  into.append(make('b', title), make('span', weight, 'tiles'), make('p', what));
  return into;
}
function keepsake(id) {
  return heading(make('div', undefined, 'group'), id);
}

function folder(id) {
  const w = words(), group = found.groups[id], [, , by, then] = w.groups[id];
  const item = make('details', undefined, 'group');
  item.name = 'group';
  item.append(heading(make('summary'), id));
  item.open = opened === id;
  item.ontoggle = () => {
    if (item.open) opened = id;
    else if (opened === id) opened = null;
    else return;
    point(opened);
  };
  const facts = make('dl');
  const places = new Set(group.items.map(({ path }) => placeOf(path)));
  facts.append(make('dt', w.by), make('dd', by), make('dt', w.then), make('dd', then));
  if (id !== 'inside') {
    const where = make('dd');
    where.append(make('bdi', places.size === 1 ? `/${[...places][0]}` : w.places(places.size, number(places.size))));
    facts.append(make('dt', w.where), where);
  }
  item.append(facts, ...(id === 'inside' ? insideApps() : files(id)));
  return item;
}

// What only each app can clear: lead there, and say what to press.
function insideApps() {
  const w = words(), { seen, apps } = found.inside;
  const actions = make('div', undefined, 'do');
  if (!seen) {
    const show = make('button', w.sizes, 'go');
    show.onclick = () => { away = true; Native.seeSizes(); };
    actions.append(show);
    return [make('p', w.sizesWhy, 'steps'), actions];
  }
  if (Native.canClearAll()) {
    const clear = make('button', w.clearAll, 'go');
    clear.onclick = () => { away = true; Native.clearAll(); };
    actions.append(clear);
    return [actions];
  }
  const steps = make('ul', undefined, 'steps'), list = make('ul', undefined, 'files');
  steps.append(...w.steps.map((step) => make('li', step)));
  list.append(...apps.map((app) => {
    const row = make('li'), open = make('button', undefined, 'name');
    open.append(make('span', app.name));
    open.style.paddingInlineStart = '0.75rem';
    open.onclick = () => { away = true; Native.appSettings(app.id); };
    row.append(open, make('span', weigh(app.size), 'weight'));
    return row;
  }));
  return [steps, list];
}

function files(id) {
  const w = words(), group = found.groups[id];
  const kept = choices.get(id) ?? { all: kind === 'safe', paths: new Set() };
  let { all } = kept; // everything, also what is too much to list
  const chosen = new Set(all ? group.items : group.items.filter(({ path }) => kept.paths.has(path)));
  const list = make('ul', undefined, 'files'), more = make('button', w.more, 'more');
  const actions = make('div', undefined, 'do'), show = make('button'), go = make('button', undefined, 'go');
  list.hidden = more.hidden = true;
  actions.append(show, go);

  const every = make('li', undefined, 'every');
  every.innerHTML = '<label class="tick"><input type="checkbox"></label><label></label>';
  const everyBox = every.querySelector('input');
  everyBox.id = `all-${id}`;
  every.lastChild.htmlFor = everyBox.id;
  every.lastChild.textContent = `${w.all} (${number(group.count)})`;
  everyBox.onchange = () => {
    all = everyBox.checked;
    chosen.clear();
    if (all) for (const file of group.items) chosen.add(file);
    for (const row of list.querySelectorAll('li:not(.every) input')) row.checked = all;
    refresh();
  };
  list.append(every);

  function refresh() {
    choices.set(id, { all, paths: new Set([...chosen].map(({ path }) => path)) });
    const size = all ? group.size : [...chosen].reduce((sum, file) => sum + file.size, 0);
    everyBox.checked = all;
    show.textContent = !list.hidden ? w.hide : kind === 'call' ? w.choose : w.show;
    show.ariaExpanded = !list.hidden;
    go.disabled = busy || !chosen.size;
    go.textContent = !chosen.size ? w.delNone : w.del(size ? weigh(size) : w.count(all ? group.count : chosen.size));
  }
  function row(file) {
    const line = make('li');
    line.innerHTML = '<label class="tick"><input type="checkbox"></label><button class="name"><span><bdi></bdi></span><small><bdi></bdi></small></button><span class="weight"></span><button class="folder"></button>';
    const [tick, open, weight, place] = line.children, box = tick.firstChild;
    const [name, detail] = open.querySelectorAll('bdi');
    name.textContent = file.folder && file.note ? file.note : nameOf(file.path);
    name.parentNode.dir = /^\P{L}*[\u0590-\u08ff]/u.test(name.textContent) ? 'rtl' : 'ltr'; // a long name is cut at its end, in either direction of writing
    detail.textContent = id === 'copies' ? `${w.stays} ${file.note}` : `/${file.folder && file.note ? file.path : placeOf(file.path)}`;
    box.checked = chosen.has(file);
    box.ariaLabel = name.textContent;
    box.onchange = () => {
      all = false;
      chosen[box.checked ? 'add' : 'delete'](file);
      if (chosen.size === group.count) all = true;
      refresh();
    };
    weight.textContent = weigh(file.size);
    place.innerHTML = FOLDER;
    place.ariaLabel = place.title = w.folder;
    place.onclick = () => Native.openFolder(file.folder ? file.path : placeOf(file.path));
    open.onclick = () => (file.folder ? Native.openFolder(file.path) : Native.open(file.path));
    if (/\.(jpe?g|png|webp|heic|gif|bmp|mp4|mkv|3gp|mov|webm|avi)$/i.test(file.path)) {
      const picture = Object.assign(make('img'), { loading: 'lazy', alt: '', src: `/picture/${file.path.split('/').map(encodeURIComponent).join('/')}` });
      picture.onerror = () => picture.remove();
      open.before(picture);
    }
    return line;
  }
  let listed = 0;
  more.onclick = () => {
    list.append(...group.items.slice(listed, listed += PAGE).map(row));
    more.hidden = listed >= group.items.length;
    if (more.hidden && group.count > group.items.length) list.append(make('li', w.rest(group.count - group.items.length, number(group.count - group.items.length)), 'rest'));
  };
  show.onclick = () => {
    list.hidden = !list.hidden;
    if (!listed) more.onclick();
    more.hidden = list.hidden || listed >= group.items.length;
    refresh();
  };
  go.onclick = () => {
    if (busy) return;
    busy = true;
    for (const button of document.querySelectorAll('.go, #shelf button')) button.disabled = true;
    go.textContent = w.moving;
    $('stuck').hidden = true;
    opened = null;
    choices.set(id, { all: false, paths: new Set() }); // what stays was left out on purpose
    Native.hold(id, all ? '//' : [...chosen].map(({ path }) => path).join('//')); // no path holds two slashes in a row
  };
  refresh();
  return [list, more, actions];
}

function choose(which, id = null) {
  kind = which;
  opened = id;
  document.querySelector(`[name="kind"][value="${kind}"]`).checked = true;
  showTotal(300);
  showGroups();
}

// ---------- Held files ----------

function showShelf() {
  $('shelf').hidden = !found.held;
  if (!found.held) return;
  const day = new Date(`${found.until}T12:00`).toLocaleDateString(LOCALES[lang], { day: 'numeric', month: 'long' }).replace(/^1 (?=\p{Ll})/u, lang === 'fr' ? '1er ' : '1 ');
  $('shelf').firstChild.textContent = words()[found.several ? 'shelves' : 'shelf'](weigh(found.held), day);
  $('bring').disabled = $('free').disabled = false;
  $('bring').textContent = words().bring;
  $('free').textContent = words().free;
  $('free').className = '';
}
$('bring').onclick = () => { if (busy) return; look(); Native.bringBack(); };
let askedAt = 0;
$('free').onclick = () => { // the only step that cannot be undone asks twice
  if (busy) return;
  if ($('free').className) {
    if (performance.now() - askedAt < 900) return; // a double tap is one question, not an answer
    busy = true;
    Native.freeNow();
    return;
  }
  askedAt = performance.now();
  $('free').className = 'sure';
  $('free').textContent = words().sure;
  $('free').onblur = showShelf;
};

// ---------- The screen ----------

function show() {
  const w = words(), allowed = Native.allowed(), ready = Boolean(allowed && found && !scanning);
  document.documentElement.lang = lang;
  document.documentElement.dir = lang === 'ar' ? 'rtl' : 'ltr';
  document.querySelectorAll('.tabs b').forEach((label, i) => { label.textContent = w.tabs[Object.keys(KINDS)[i]]; });
  $('language').ariaLabel = $('languages').querySelector('h2').textContent = w.language;
  $('tabs-name').textContent = w.tabsName;
  $('open').textContent = w.open;
  $('scan').ariaLabel = w.scan;
  $('scan').hidden = !ready;
  $('ask').hidden = allowed;
  const [title, why, allow] = $('ask').children;
  title.textContent = w.ask; why.textContent = w.askWhy; allow.textContent = w.allow;
  $('remind-row').hidden = !ready;
  const [remind, how] = $('remind-row').firstChild.children;
  remind.textContent = w.remind; how.textContent = w.remindHow;
  $('remind').checked = Native.reminds();
  $('tabs').hidden = !ready;
  $('groups').hidden = !ready;
  if (!ready) {
    $('legend').textContent = '';
    $('shelf').hidden = true;
    if (scanning) showCount(seen, words()[step]);
    else showCount(0, '');
    if (!allowed) $('number').textContent = '';
    return;
  }
  showTotal();
  showGroups();
  showShelf();
}

function look() { // everything is in the air until it has been seen
  scanning = true;
  step = 'looking';
  seen = 0;
  choices.clear();
  opened = null;
  $('stuck').hidden = true;
  board.pick();
  board.scatter();
  show();
  showCount(0, words().looking);
  scrollTo({ top: 0 });
}
const scan = () => { look(); Native.scan(); };

$('scan').onclick = scan;
$('ask').lastChild.onclick = () => Native.allow();
$('remind').onchange = () => Native.remind($('remind').checked);
for (const radio of document.querySelectorAll('[name="kind"]')) radio.onchange = () => choose(radio.value);
$('language').onclick = () => {
  for (const one of $('languages').querySelectorAll('button')) one.ariaCurrent = one.value === lang ? 'true' : null;
  $('languages').returnValue = '';
  $('languages').showModal();
};
$('languages').onclick = (event) => { if (event.target === $('languages')) $('languages').close(); }; // a tap beside it
$('languages').onclose = () => {
  const chosen = $('languages').returnValue;
  if (!chosen || chosen === lang) return;
  localStorage.lang = lang = chosen;
  Native.language(lang);
  show();
  if (found && !scanning) showBoard(0);
};

// ---------- News from the phone ----------

window.phone = {
  progress(files) {
    seen = files;
    if (!scanning) return;
    showCount(files, words().looking);
    board.stir();
  },
  comparing() { step = 'comparing'; if (scanning) showCount(seen, words()[step]); },
  async found() {
    const report = await (await fetch('/found')).json();
    const { groups, inside } = report;
    groups.inside = { size: inside.size, count: inside.apps.length, items: [] };
    // What is neither free nor a file that can be seen belongs to the apps and to Android.
    const files = Object.values(groups).reduce((sum, group) => sum + group.size, 0) + report.held;
    groups.apps = { size: Math.max(0, report.total - report.free - files), count: 1, items: [] };
    const first = scanning;
    const held = busy;
    found = report;
    scanning = busy = false;
    show();
    showTotal(first ? 1200 : 500);
    showBoard(first ? 11 : 4);
    point(opened);
    if (!first && !opened) scrollTo({ top: 0, behavior: 'smooth' });
    if (held && document.activeElement === document.body) document.querySelector('#groups summary')?.focus({ preventScroll: true });
  },
  stuck(count) {
    $('stuck').textContent = words().stuck(count, number(count));
    $('stuck').hidden = false;
  },
  stayed(count) {
    $('stuck').textContent = words().stayed(count, number(count));
    $('stuck').hidden = false;
  },
  returned() { // from the settings, or from another app
    $('remind').checked = Native.reminds();
    if (scanning) return;
    if (!Native.allowed()) { found = null; show(); }
    else if (!found) scan();
    else if (away) Native.measure(); // otherwise the list stays as it was, with every tick in it
    away = false;
  },
};

// The phone's back button: closes what is open. Returns false when there is nothing to close.
window.goBack = () => {
  if ($('languages').open) { $('languages').close(''); return true; }
  const open = document.querySelector('details[open]');
  if (!open) return false;
  open.open = false;
  return true;
};

Native.language(lang);
if (Native.allowed()) scan();
else { board.scatter(); show(); }
