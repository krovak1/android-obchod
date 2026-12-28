'use strict';
const A = window.Android, $ = s => document.querySelector(s);
let S = { apps: [], jobs: {}, set: {}, sources: [], fd: [] }, raw = '', tab = 0, query = null, cat = '', from = '', sort = 'new', stack = [], sheet = null, logs = {}, scroll = [0, 0, 0, 0];
const NONE = 0, OK = 1, UPDATE = 2, NEWER = 3;

// barvy jako AudioForge
const TH = {
  dark: ['Tmavý', 1, '#0D1014', '#11151A', '#161B21', '#1C222A', '#232A33', '#262D36', '#E8EBF0', '#8A94A3', '#14B8A6', '#0EA5E9', '#22C55E', '#EF4444', '#123A3A'],
  light: ['Světlý', 0, '#F3F5F8', '#FFFFFF', '#FFFFFF', '#E9EEF2', '#E1E7EC', '#D6DDE4', '#141A22', '#5F6B7A', '#0D9488', '#0284C7', '#16A34A', '#DC2626', '#D5F0EC'],
  mussel: ['Mušle', 0, '#F4F2F8', '#ECE9F4', '#FFFFFF', '#EBE6F4', '#E1DBEE', '#DDD7E8', '#1C1E35', '#6A6782', '#3D4A8F', '#7B5AA6', '#17876A', '#C0334F', '#E1DDF3'],
  retro: ['Retro', 1, '#1D1D2B', '#232334', '#29293D', '#323249', '#3B3B56', '#45455F', '#E6E6EF', '#9C9CB6', '#2EE62E', '#C9A63A', '#2EE62E', '#EF4444', '#1F4A2B', '#10141c'],
  amber: ['Jantar', 1, '#12100C', '#17140F', '#1F1B14', '#28231A', '#332C20', '#3A3224', '#F3EAD9', '#A89A80', '#F59E0B', '#EA580C', '#84CC16', '#EF4444', '#46320E', '#1c1206'],
  neon: ['Neon', 1, '#0E0A18', '#130D21', '#1A122C', '#221839', '#2D2049', '#33254F', '#F1EBFF', '#9D8FC0', '#EC4899', '#8B5CF6', '#22D3EE', '#F43F5E', '#471E49'],
};
const KEYS = ['bg', 'side', 'sf', 'sf2', 'hov', 'bd', 'tx', 'mu', 'ac', 'ac2', 'ok', 'bad', 'sel', 'on'];
const CATS = { media: 'Multimédia', cloud: 'Cloud', system: 'Systém', work: 'Práce', games: 'Hry' };

const P = {
  home: 'M12 3 3 10.6V20a1 1 0 0 0 1 1h5.5v-6h5v6H20a1 1 0 0 0 1-1v-9.400z',
  apps: 'M4 4h6.500v6.500H4zM13.500 4H20v6.500h-6.500zM4 13.500h6.500V20H4zM13.500 13.500H20V20h-6.500z',
  game: 'M7.500 7h9a5.500 5.500 0 0 1 5.400 6.500l-.6 3.200a2.600 2.600 0 0 1-4.600 1.100L15 15.500H9l-1.700 2.300a2.600 2.600 0 0 1-4.600-1.100l-.6-3.200A5.500 5.500 0 0 1 7.500 7zM7 9.200v1.600H5.400v1.600H7V14h1.600v-1.600h1.600v-1.600H8.600V9.200zM15 12.800a1.100 1.100 0 1 0 0 .01zM17.500 10.400a1.100 1.100 0 1 0 0 .01z',
  mine: 'M12 3a9 9 0 0 1 8.300 5.500V5.200h2V12h-6.800v-2h3.100A7 7 0 0 0 5.300 10H3.200A9 9 0 0 1 12 3zM1.700 12h6.800v2H5.400a7 7 0 0 0 13.300 0h2.100a9 9 0 0 1-17.100 1.500v3.300h-2z',
  find: 'M10.500 3a7.500 7.500 0 0 1 5.900 12.100l4.700 4.700-1.400 1.400-4.700-4.700A7.500 7.500 0 1 1 10.500 3zm0 2a5.500 5.500 0 1 0 0 11 5.500 5.500 0 0 0 0-11z',
  plus: 'M11 4h2v7h7v2h-7v7h-2v-7H4v-2h7z',
  gear: 'M10.300 2h3.400l.5 2.600 1.700.7 2.200-1.500 2.400 2.400-1.500 2.200.7 1.700 2.600.5v3.400l-2.600.5-.7 1.700 1.500 2.200-2.400 2.400-2.200-1.500-1.700.7-.5 2.600h-3.400l-.5-2.600-1.700-.7-2.200 1.500-2.400-2.400L5 16.200l-.7-1.700-2.600-.5v-3.400l2.600-.5L5 8.400 3.500 6.200l2.400-2.400 2.200 1.500 1.700-.7zM12 8.700a3.300 3.300 0 1 0 0 6.600 3.300 3.300 0 0 0 0-6.600z',
  sync: 'M12 4a8 8 0 0 1 6.900 4H16v2h6V4h-2v2.300A10 10 0 0 0 2 12h2a8 8 0 0 1 8-8zm8 8a8 8 0 0 1-14.900 4H8v-2H2v6h2v-2.300A10 10 0 0 0 22 12z',
  back: 'M11.700 4.300 13.100 5.700 7.800 11H21v2H7.800l5.300 5.300-1.400 1.400L4 12z',
  x: 'M5.600 4.200 12 10.600l6.400-6.400 1.400 1.400-6.400 6.400 6.400 6.400-1.400 1.400-6.400-6.400-6.400 6.400-1.400-1.400 6.400-6.400-6.400-6.400z',
  star: 'M12 2.500l2.900 6.100 6.700.9-4.900 4.600 1.200 6.600L12 17.500l-5.900 3.200 1.200-6.600L2.400 9.500l6.700-.9z',
  down: 'M11 3h2v9.200l3.600-3.600L18 10l-6 6-6-6 1.400-1.400 3.600 3.600zM4 18h16v2.500H4z',
  share: 'M18 2a3.500 3.500 0 1 1-2.800 5.600L9 11a3.500 3.500 0 0 1 0 2l6.200 3.400a3.500 3.500 0 1 1-1 1.800L8 14.800a3.500 3.500 0 1 1 0-5.600l6.200-3.400A3.500 3.500 0 0 1 18 2z',
  ok: 'M9.500 18.500 3.300 12.300l1.800-1.800 4.400 4.400L18.900 5.500l1.800 1.800z',
  bag: 'M6 7.500h12a1.500 1.500 0 0 1 1.500 1.400l.8 9.400a2.500 2.500 0 0 1-2.500 2.700H6.200a2.500 2.500 0 0 1-2.500-2.700l.8-9.400A1.500 1.500 0 0 1 6 7.500zm5 2.500v4H8.700l3.300 3.400 3.300-3.400H13v-4zM8 7V5.800a4 4 0 0 1 8 0V7h-1.800V5.800a2.200 2.200 0 0 0-4.400 0V7z',
};
const ico = k => `<svg viewBox="0 0 24 24" aria-hidden="true"><path fill-rule="evenodd" d="${P[k]}"/></svg>`;
const esc = s => String(s == null ? '' : s).replace(/[&<>"']/g, c => '&#' + c.charCodeAt(0) + ';');
const key = s => String(s).normalize('NFD').replace(/\p{M}/gu, '').toLowerCase();
const hue = s => [...String(s)].reduce((h, c) => (h * 31 + c.charCodeAt(0)) % 360, 7);
const tint = a => /^#[0-9a-f]{6}$/i.test(a.color) ? a.color : `hsl(${hue(a.name)} 55% 45%)`;
function grad(a) {      // barva aplikace přecházející do tmavší
  const t = tint(a), m = t.match(/^#(..)(..)(..)$/);
  return `background:linear-gradient(135deg,${t},${m ? 'rgb(' + [m[1], m[2], m[3]].map((x, i) => Math.round(parseInt(x, 16) * .45 + [11, 18, 32][i] * .55)) + ')' : `hsl(${hue(a.name)} 45% 24%)`})`;
}
const plural = (n, a, b, c) => n + ' ' + (n === 1 ? a : n > 1 && n < 5 ? b : c);
const size = b => !b ? '' : b < 1e6 ? Math.max(1, Math.round(b / 1e3)) + ' kB' : b < 1e9 ? (b / 1e6).toFixed(b < 1e7 ? 1 : 0).replace('.', ',') + ' MB' : (b / 1e9).toFixed(1).replace('.', ',') + ' GB';
const num = x => x.toFixed(1).replace('.', ',');
const day = d => { const t = new Date(d); return isNaN(t) ? '' : `${t.getDate()}. ${t.getMonth() + 1}. ${t.getFullYear()}`; };
function ago(d) {
  const t = +new Date(d); if (!t) return '';
  const n = Math.round((new Date().setHours(0, 0, 0, 0) - new Date(t).setHours(0, 0, 0, 0)) / 864e5);
  return n <= 0 ? 'dnes' : n === 1 ? 'včera' : n < 7 ? `před ${n} dny` : n < 14 ? 'před týdnem' : day(d);
}
const when = t => { if (!t) return 'ještě neproběhla'; const m = Math.round((Date.now() - t) / 6e4); return m < 1 ? 'právě teď' : m < 60 ? `před ${m} min` : m < 1440 ? `před ${Math.round(m / 60)} h` : ago(t); };

const shown = () => S.apps.filter(a => !a.self && !a.fd);
const byDate = l => [...l].sort((a, b) => b.latest.date.localeCompare(a.latest.date));
const byDl = l => [...l].sort((a, b) => b.dl - a.dl);
const avg = a => a.rating ? a.rating.avg : 0;
const ups = () => S.apps.filter(a => a.status === UPDATE);
// F-Droid má tisíce aplikací, zůstávají v databázi a obrazovka si říká jen o ty, které ukazuje
let FD = {}, FL = { k: '', l: [], end: true }, fdCat = '';
const fdOn = () => S.fd.filter(f => f.on && f.n), isFd = o => S.fd.some(f => f.name === o);
const get = id => String(id).startsWith('fd:') ? id in FD ? FD[id] : (FD[id] = JSON.parse(A.fdApp(id))) : S.apps.find(a => a.id === id);
function fdItems(w, n = 40) {
  const k = JSON.stringify(w);
  if (FL.k !== k) { FL = { k, l: JSON.parse(A.fdList(JSON.stringify({ ...w, from: 0, n }))), end: false }; FL.end = FL.l.length < n; }
  return FL.l;
}
function fdMore() {
  if (FL.end || !$('#fdl')) return;
  const m = $('#main'), l = JSON.parse(A.fdList(JSON.stringify({ ...JSON.parse(FL.k), from: FL.l.length, n: 40 })));
  FL.l = FL.l.concat(l); FL.end = l.length < 40;
  $('#fdl').insertAdjacentHTML('beforeend', l.map(a => li(a)).join(''));
  m._h = body();        // obsah už odpovídá, příště se nic nepřekreslí
}
const busyJob = id => S.jobs[id] && S.jobs[id].state !== 'error';

const initials = n => n.split(/\s+/).slice(0, 2).map(w => w[0]).join('').toUpperCase();
function icon(a) {
  const alt = a.status !== NONE && a.pkg ? '/icon/' + a.pkg : '';
  const src = a.self ? '' : a.icon || alt;
  return a.self ? `<span class="ic grad">${ico('bag').replace('<svg', '<svg style="width:62%"')}</span>`
    : `<span class="ic" style="${grad(a)}">${esc(initials(a.name))}${src ? `<img src="${esc(src)}" data-alt="${esc(alt)}" alt="" loading="lazy">` : ''}</span>`;
}
// obrázek se nenačetl: zkusit ikonu z telefonu, jinak zůstanou iniciály
document.addEventListener('error', e => {
  const i = e.target; if (i.tagName !== 'IMG') return;
  if (i.dataset.alt && !i.src.endsWith(i.dataset.alt)) i.src = i.dataset.alt;
  else (i.closest('.shots button, .lb figure') || i).remove();
}, true);

const stars = n => `<span class="stars" aria-label="${num(n)} z 5">${ico('star').repeat(5)}<i style="width:${n * 20}%">${ico('star').repeat(5)}</i></span>`;
const MAIN = 'krovak1', mainOn = () => S.set.main !== '0';
const kind = a => a.kids ? 'Pro děti' : a.fd ? a.catName || 'Aplikace' : CATS[a.cat] || 'Aplikace';
function meta(a) {
  const m = [];
  if (a.isNew && a.status === NONE) m.push('<span class="new">Nové</span>');
  if (a.rating) m.push(`<span>${num(a.rating.avg)}</span>${ico('star')}`);
  m.push(`<span>${esc(kind(a))}</span>`);
  if (a.owner !== MAIN) m.push(`<span>${esc(a.owner)}</span>`);
  if (a.latest.size) m.push(`<span>${size(a.latest.size)}</span>`);
  return `<span class="meta">${m.join('')}</span>`;
}
const pct = j => j.total ? Math.min(100, j.got / j.total * 100) : 0;
function button(a) {
  const j = S.jobs[a.id];
  if (j && j.state !== 'error') {
    const w = j.state !== 'download' || !j.total;
    return `<button class="pg ${w ? 'wait' : ''}" data-do="cancel" data-id="${esc(a.id)}" data-prog="${esc(a.id)}" aria-label="Zrušit"><svg viewBox="0 0 38 38"><circle cx="19" cy="19" r="15.9"/><circle cx="19" cy="19" r="15.9" style="stroke-dashoffset:${w ? 75 : 100 - pct(j)}"/></svg><i></i></button>`;
  }
  if (a.status === UPDATE) return `<button class="btn grad" data-do="install" data-id="${esc(a.id)}">Aktualizovat</button>`;
  if (a.status === NONE) return `<button class="btn sec" data-do="install" data-id="${esc(a.id)}">Instalovat</button>`;
  return a.self ? '' : `<button class="btn sec" data-do="open" data-id="${esc(a.id)}">Otevřít</button>`;
}
const li = (a, sub, no) => `<div class="li" data-do="app" data-id="${esc(a.id)}">${no ? `<span class="no">${no}</span>` : ''}${icon(a)}<span class="t"><b role="button">${esc(a.name)}</b><span class="sub" style="display:block">${esc(sub == null ? a.tagline : sub)}</span>${meta(a)}</span>${button(a)}</div>`;
const tile = (a, sub) => `<button class="tile press" data-do="app" data-id="${esc(a.id)}">${icon(a)}<b>${esc(a.name)}</b><span class="sub" style="display:block">${sub}</span></button>`;
const shelf = (t, l, f, all) => l.length ? `<h2>${t}${all ? `<button data-do="all" data-id="${all}">Vše</button>` : ''}</h2><div class="row" data-keep="${esc(t)}">${l.map(a => tile(a, f ? f(a) : esc(a.rating ? num(a.rating.avg) + ' ★' : size(a.latest.size)))).join('')}</div>` : '';
const empty = (i, t, s, b = '') => `<div class="empty">${ico(i)}<b>${t}</b>${s}${b}</div>`;

function heroes() {
  const out = [], add = (a, t) => { if (a && !out.some(x => x[0].id === a.id)) out.push([a, t]); };
  const all = shown(), news = all.filter(a => a.isNew).sort((a, b) => b.first - a.first);
  news.slice(0, 2).forEach(a => add(a, 'Nová aplikace'));
  byDate(all.filter(a => a.shots.length)).slice(0, 2).forEach(a => add(a, 'Čerstvá verze ' + a.latest.ver));
  add(byDl(all.filter(a => a.shots.length))[0], 'Nejstahovanější');
  const rest = all.filter(a => a.shots.length && !out.some(x => x[0].id === a.id));
  for (let i = 0, d = Math.floor(Date.now() / 864e5); i < 2 && rest.length; i++) add(rest.splice((d + i) % rest.length, 1)[0], 'Tip na dnešek');
  return out;
}
const hero = ([a, t]) => `<button class="hc press" data-do="app" data-id="${esc(a.id)}" style="${grad(a)}">${a.shots.length ? `<img src="${esc(a.shots[0].src)}" alt="">` : `<span class="emb">${icon(a)}</span>`}<span class="tag grad">${esc(t)}</span><span class="in">${a.shots.length ? icon(a) : ''}<span><b>${esc(a.name)}</b><p>${esc(a.tagline)}</p></span></span></button>`;

let HF = null;
const homeFd = () => HF || (HF = JSON.parse(A.fdList(JSON.stringify({ sort: 'new', from: 0, n: 12 }))));
function home() {
  const all = shown(), u = ups();
  const others = owners().filter(o => o !== MAIN);
  if (!all.length && !(fdOn().length && !S.busy)) return S.busy ? `<div class="row" style="padding-top:4px"><div class="hc sk"></div></div><h2>Hledám aplikace na GitHubu…</h2><div class="row">${'<div class="tile"><div class="ic sk"></div></div>'.repeat(4)}</div>`
    : empty('sync', 'Zatím tu nic není', esc(S.error || (mainOn() || S.sources.length ? 'Ve zdrojích jsem nenašel žádné APK.' : 'Přidejte GitHub, ze kterého chcete aplikace.')), `<br><br><button class="btn grad" data-do="${S.error || mainOn() ? 'refresh' : 'add'}">${S.error || mainOn() ? 'Zkusit znovu' : 'Přidat GitHub'}</button>`);
  return (u.length ? `<div class="up"><button class="stack" data-do="tab" data-id="3" aria-label="Moje aplikace">${u.slice(0, 3).map(icon).join('')}</button><button class="t" data-do="tab" data-id="3" style="flex:1;min-width:0"><b>${plural(u.length, 'aktualizace', 'aktualizace', 'aktualizací')}</b><span class="sub" style="display:block">${esc(u.map(a => a.name).join(', '))}</span></button><button class="btn grad" data-do="allup" ${u.every(a => busyJob(a.id)) ? 'disabled' : ''}>${u.length > 1 ? 'Všechny' : 'Aktualizovat'}</button></div>` : '')
    + `<div class="row hero" data-keep="hero">${heroes().map(hero).join('')}</div>`
    + shelf('Nové v obchodě', all.filter(a => a.isNew).sort((a, b) => b.first - a.first), a => ago(a.first))
    + (all.length ? `<h2>Nejstahovanější <small>podle GitHubu</small></h2><div class="chart" data-keep="chart">${byDl(all).slice(0, 9).map((a, i) => li(a, plural(a.dl, 'stažení', 'stažení', 'stažení'), i + 1)).join('')}</div>` : '')
    + shelf('Naposledy vylepšené', byDate(all).slice(0, 8), a => esc(a.latest.ver) + ' · ' + ago(a.latest.date), 'new')
    + shelf('Pro děti', all.filter(a => a.kids))
    + shelf('Hry', all.filter(a => a.cat === 'games' && !a.kids), null, 'games')
    + shelf('Multimédia', all.filter(a => a.cat === 'media'), null, 'media')
    + shelf('Práce a nástroje', all.filter(a => a.owner === MAIN && a.cat !== 'games' && a.cat !== 'media'))
    + others.map(o => shelf('GitHub ' + esc(o), byDate(all.filter(a => a.owner === o)).slice(0, 12), null, 'src:' + esc(o))).join('')
    + (fdOn().length ? shelf('Z F-Droidu', homeFd(), null, 'src:' + esc(fdOn()[0].name)) : '');
}
const SORTS = { new: ['Nejnovější', byDate], dl: ['Nejstahovanější', byDl], best: ['Nejlépe hodnocené', l => [...l].sort((a, b) => avg(b) - avg(a) || b.dl - a.dl)], az: ['A–Z', l => [...l].sort((a, b) => a.name.localeCompare(b.name, 'cs'))] };
const chips = (o, on, k) => `<div class="chips" data-keep="${k}">${Object.entries(o).map(([id, t]) => `<button class="chip ${id === on ? 'on' : ''}" data-do="${k}" data-id="${id}">${t}</button>`).join('')}</div>`;
const owners = () => [...new Set(shown().map(a => a.owner))].sort((a, b) => (b === MAIN) - (a === MAIN) || a.localeCompare(b));
/** Výběr zdroje, jen když je jich víc. */
function srcs() {
  const o = [...owners(), ...fdOn().map(f => f.name)];
  if (!o.includes(from)) from = '';
  return o.length > 1 ? chips({ '': 'Všechny zdroje', ...Object.fromEntries(o.map(x => [x + ' ', esc(x)])) }, from && from + ' ', 'from') : '';
}
/** Aplikace z F-Droidu pod těmi z GitHubu, nebo samotné, když je vybraný zdroj. */
function fdBlock(w) {
  if (!fdOn().length || from && !isFd(from)) return '';
  const l = fdItems({ sort, repo: from, ...w });
  return l.length ? `${from ? '' : '<h2>Z F-Droidu</h2>'}<div class="lst" id="fdl">${l.map(a => li(a)).join('')}</div>` : '';
}
const mineSrc = a => !from || a.owner === from;
const sorts = () => chips(Object.fromEntries(Object.entries(SORTS).map(([k, v]) => [k, v[0]])), sort, 'sort');
function listing(l) { return `<div class="lst">${SORTS[sort][1](l).map(a => li(a)).join('')}</div>`; }
const fdSorts = () => chips({ new: 'Nejnovější', az: 'A–Z' }, sort === 'az' ? 'az' : 'new', 'sort');
function appsTab() {
  const src = srcs(), l = shown().filter(a => a.cat !== 'games' && mineSrc(a)), c = { '': 'Všechny' };
  if (isFd(from)) {
    const fc = Object.fromEntries([['', 'Všechny'], ...JSON.parse(A.fdCats(from))]);
    if (!(fdCat in fc)) fdCat = '';
    return src + chips(fc, fdCat, 'fdcat') + fdSorts() + (fdBlock({ game: 0, cat: fdCat }) || empty('apps', 'Žádné aplikace', ''));
  }
  l.forEach(a => { c[a.cat || 'x'] = CATS[a.cat] || 'Ostatní'; });
  if (!(cat in c)) cat = '';
  return src + (Object.keys(c).length > 2 ? chips(c, cat, 'cat') : '') + sorts() + ((l.length ? listing(l.filter(a => !cat || (a.cat || 'x') === cat)) : '') + (cat ? '' : fdBlock({ game: 0 })) || empty('apps', 'Žádné aplikace', ''));
}
function gamesTab() {
  const src = srcs(), l = shown().filter(a => a.cat === 'games' && mineSrc(a));
  if (isFd(from)) return src + fdSorts() + (fdBlock({ game: 1 }) || empty('game', 'Žádné hry', ''));
  return src + sorts() + ((l.length ? shelf('Pro děti', l.filter(a => a.kids)) + '<h2>Všechny hry</h2>' + listing(l) : '') + fdBlock({ game: 1 }) || empty('game', 'Žádné hry', ''));
}
function errBox(a) {
  const j = S.jobs[a.id]; if (!j || j.state !== 'error') return '';
  return `<div class="err">${esc(j.msg)}${j.code === 'sign' ? `<button data-do="uninstall" data-id="${esc(a.id)}">Odinstalovat starou verzi</button>` : ''}</div>`;
}
function mineTab() {
  const u = ups(), inst = S.apps.filter(a => a.status === OK || a.status === NEWER), have = inst.filter(a => !a.fd), fh = inst.filter(a => a.fd);
  return `<h2 style="padding-top:8px">Aktualizace <small>kontrola ${when(S.last)}</small>${u.length > 1 ? '<button data-do="allup">Aktualizovat vše</button>' : ''}</h2>`
    + (u.length ? u.map(a => li(a, `${a.have} → ${a.latest.ver}`) + errBox(a) + `<div class="news" data-do="app" data-id="${esc(a.id)}" data-log="${esc(a.id)}">${logs[a.id] || ''}</div>`).join('')
      : `<div class="box" style="display:flex;gap:12px;align-items:center;margin:4px 14px"><span style="color:var(--ok);width:26px">${ico('ok')}</span><span>${inst.length ? 'Všechno je aktuální.' : 'Zatím nemáte nic z obchodu.'}</span></div>`)
    + (have.length ? `<h2>V telefonu <small>${have.length}</small></h2><div class="lst">${have.map(a => li(a, `Verze ${a.have}${a.status === NEWER ? ', novější než na GitHubu' : ''}`) + errBox(a)).join('')}</div>` : '')
    + (fh.length ? `<h2>Z F-Droidu <small>${fh.length}</small></h2><div class="lst">${fh.map(a => li(a, `Verze ${a.have}`) + errBox(a)).join('')}</div>` : '');
}
function results() {
  const q = key(query).trim().split(/\s+/).filter(Boolean);
  const src = srcs();
  if (!q.length) return src + (isFd(from) ? '' : shelf('Zkuste třeba', byDate(shown().filter(mineSrc)).slice(0, 8)));
  const l = shown().filter(mineSrc).map(a => {
    const n = key(a.name), all = key([a.name, a.tagline, a.features.join(' '), CATS[a.cat], a.kids ? 'děti pro deti' : '', a.repo, a.owner].join(' '));
    return [a, q.every(w => all.includes(w)) ? (n.startsWith(q[0]) ? 2 : n.includes(q[0]) ? 1 : 0) : -1];
  }).filter(x => x[1] >= 0).sort((a, b) => b[1] - a[1]).map(x => x[0]);
  return src + ((l.length ? `<div class="lst">${l.map(a => li(a)).join('')}</div>` : '') + fdBlock({ q: key(query).trim() }) || empty('find', 'Nic jsem nenašel', from ? 'Zkuste jiné slovo nebo všechny zdroje.' : 'Zkuste jiné slovo.'));
}

// ---------- detail ----------
function md(t) {
  const inl = s => esc(s).replace(/!\[[^\]]*\]\([^)]*\)/g, '').replace(/\[([^\]]+)\]\([^)]*\)/g, '$1').replace(/\*\*(.+?)\*\*/g, '<b>$1</b>').replace(/`([^`]+)`/g, '<code>$1</code>').replace(/(^|\W)[*_]([^*_]+)[*_](?=\W|$)/g, '$1$2');
  let out = '', ul = false;
  const items = [];
  for (const l of String(t).replace(/<!--[\s\S]*?-->/g, '').split(/\r?\n/)) {
    const s = l.trim(), m = s.match(/^(?:[-*•]|\d+\.)\s+(.*)/), p = items[items.length - 1];
    if (!s) items.push(null); else if (m) items.push([1, m[1]]); else if (/^#+\s/.test(s)) items.push([2, s.replace(/^#+\s+/, '')]);
    else if (p && p[0] !== 2) p[1] += ' ' + s; else items.push([0, s]);
  }
  for (const x of items) {
    if (!x) continue;
    if (x[0] === 1 && !ul) { out += '<ul>'; ul = true; }
    if (x[0] !== 1 && ul) { out += '</ul>'; ul = false; }
    out += x[0] === 1 ? `<li>${inl(x[1])}</li>` : `<p>${x[0] === 2 ? '<b>' + inl(x[1]) + '</b>' : inl(x[1])}</p>`;
  }
  return out + (ul ? '</ul>' : '');
}
/** Popisy z F-Droidu mívají HTML; převede se na jednoduchý text, který umí md(). */
const unhtml = t => /<\/?[a-z]/i.test(t) ? t.replace(/<li[^>]*>/gi, '\n- ').replace(/<\/(p|ul|ol|li|h\d|div)>|<br\s*\/?>/gi, '\n\n').replace(/<\/?(b|strong)>/gi, '**').replace(/<[^>]+>/g, '').replace(/&nbsp;/g, ' ').replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&quot;/g, '"').replace(/&#0?39;/g, "'").replace(/&amp;/g, '&') : t.replace(/\n(?![\n*-])/g, '\n\n');
const ANTI = { Ads: 'reklamy', Tracking: 'sledování', NonFreeNet: 'závislost na nesvobodné síťové službě', NonFreeAdd: 'nabízí nesvobodné doplňky', NonFreeDep: 'potřebuje nesvobodnou aplikaci', NonFreeAssets: 'nesvobodné soubory', UpstreamNonFree: 'původní verze není zcela svobodná', NSFW: 'obsah pro dospělé', KnownVuln: 'známá bezpečnostní chyba', DisabledAlgorithm: 'zastaralý podpis', NoSourceSince: 'zdrojový kód už není dostupný', TetheredNet: 'pevně daná síťová služba' };
/** Novinky z CHANGELOG.md, jinak text vydání na GitHubu. */
async function news(a) {
  if (a.id in logs) return;
  logs[a.id] = '';
  let t = '';
  if (a.log) try {
    const r = await fetch(a.log);
    if (r.ok) {
      const parts = (await r.text()).split(/^##\s+/m).slice(1), v = a.latest.ver.replace(/[.+]/g, '\\$&');
      const p = parts.find(x => new RegExp('(^|[^\\d.])' + v + '(?![\\d.]*\\d)').test(x.split('\n')[0]));
      if (p) t = p.slice(p.indexOf('\n') + 1);
    }
  } catch (e) { delete logs[a.id]; }
  const h = md((t.trim() || unhtml((a.fd ? get(a.id) || a : a).latest.body || '')).slice(0, 5000)) || '<p>Autor k této verzi nic nenapsal.</p>';
  if (a.id in logs) logs[a.id] = h;
  document.querySelectorAll('[data-log]').forEach(e => { if (e.dataset.log === a.id) e.innerHTML = h; });
}
function actions(a) {
  const j = S.jobs[a.id], id = `data-id="${esc(a.id)}"`;
  if (j && j.state !== 'error') return `<div class="pb" data-pb="${esc(a.id)}"><div class="t"><span>${label(j)}</span><div class="l ${j.state === 'download' && j.total ? '' : 'wait'}"><i class="grad" style="width:${pct(j)}%"></i></div></div><button class="btn sec" data-do="cancel" ${id}>Zrušit</button></div>`;
  const b = [];
  if (a.status !== NONE && !a.self) b.push(`<button class="btn big ${a.status === UPDATE ? 'sec' : 'grad'}" data-do="open" ${id}>Otevřít</button>`);
  if (a.status === UPDATE) b.push(`<button class="btn big grad" data-do="install" ${id}>Aktualizovat</button>`);
  if (a.status === NONE) b.push(`<button class="btn big grad" data-do="install" ${id}>${ico('down').replace('<svg', '<svg width="19"')}Nainstalovat${a.latest.size ? ' · ' + size(a.latest.size) : ''}</button>`);
  if ((a.status === OK || a.status === NEWER) && !a.self) b.push(`<button class="btn big red" data-do="uninstall" ${id}>Odinstalovat</button>`);
  const e = j ? `<div class="box bad"><b>Instalace se nepovedla</b><p style="margin-top:4px">${esc(j.msg)}</p>${j.code === 'sign' ? `<button class="btn red" style="margin-top:12px" data-do="uninstall" ${id}>Odinstalovat starou verzi</button>` : ''}</div>` : '';
  return (b.length ? `<div class="act">${b.join('')}</div>` : '') + e;
}
const label = j => ({ queued: 'Čeká ve frontě', verify: 'Kontroluji soubor', install: 'Instaluji', confirm: 'Potvrďte instalaci' })[j.state] || `Stahuji ${size(j.got) || '0 MB'}${j.total ? ' z ' + size(j.total) : ''}`;

function detail(a) {
  const id = `data-id="${esc(a.id)}"`, r = a.rating, L = a.latest;
  return `<div class="bar"><button class="ib" data-do="back" aria-label="Zpět">${ico('back')}</button><b></b><button class="ib" data-do="share" ${id} aria-label="Sdílet">${ico('share')}</button></div>
  <div class="hd">${icon(a)}<div><h1>${esc(a.name)}</h1><button class="lk" data-do="url" data-id="${esc(a.fd ? a.page : 'https://github.com/' + a.owner)}">${a.owner === MAIN ? 'Marek Chromý' : esc(a.author || a.owner)}</button><div class="sub">${esc(kind(a))}${a.fd ? ' · ' + esc(a.owner) : ''}${a.isNew ? ' · <span class="new">Nové</span>' : ''}</div></div></div>
  <div class="stats"><div><b>${r ? num(r.avg) + ico('star') : '–'}</b>${r ? plural(r.count, 'hodnocení', 'hodnocení', 'hodnocení') : 'Bez hodnocení'}</div>${a.fd ? '' : `<div><b>${a.dl}</b>stažení</div>`}<div><b>${esc(L.ver)}</b>${ago(L.date)}</div><div><b>${size(L.size) || '–'}</b>velikost</div></div>
  <div data-act="${esc(a.id)}">${actions(a)}</div>
  <div class="row shots" data-keep="shots">${a.shots.length ? a.shots.map((s, i) => `<button data-do="shot" ${id} data-i="${i}" aria-label="${esc(s.caption || 'Obrázek')}"><img src="${esc(s.src)}" alt="${esc(s.caption)}" loading="lazy"></button>`).join('')
    : a.features.slice(0, 6).map(f => `<div class="pc" style="${grad(a)}">${ico('star')}<span>${esc(f)}</span></div>`).join('')}</div>
  <h2>O aplikaci</h2><div class="tx"><p style="color:var(--tx)">${esc(a.tagline || 'Autor zatím popis nenapsal.')}</p>${a.desc ? '<div style="margin-top:7px">' + md(unhtml(a.desc)) + '</div>' : ''}${a.features.length ? `<ul>${a.features.map(f => `<li>${esc(f)}</li>`).join('')}</ul>` : ''}</div>
  ${a.anti && a.anti.length ? `<div class="box"><b>F-Droid upozorňuje</b><p class="sub" style="white-space:normal">${esc(a.anti.map(x => ANTI[x] || x).join(', '))}</p></div>` : ''}
  <h2>Co je nového <small>${esc(L.ver)}${L.pre ? ', zkušební verze' : ''}</small></h2><div class="tx" data-log="${esc(a.id)}">${logs[a.id] || ''}</div>
  <h2>Hodnocení</h2>${r ? `<div class="rt"><div><div class="n">${num(r.avg)}</div>${stars(r.avg)}</div><div class="hist">${[5, 4, 3, 2, 1].map(n => `<div>${n}<s><i class="grad" style="width:${r.hist[n - 1] / r.count * 100}%"></i></s></div>`).join('')}</div></div>` : '<div class="tx">Zatím nikdo veřejně nehodnotil. Buďte první.</div>'}
  <div class="box"><b>${a.mine ? 'Vaše hodnocení' : 'Jak se vám líbí?'}</b><div class="pick">${[1, 2, 3, 4, 5].map(n => `<button class="${a.mine && n <= a.mine.stars ? 'on' : ''}" data-do="rate" ${id} data-i="${n}" aria-label="${plural(n, 'hvězdička', 'hvězdičky', 'hvězdiček')}">${ico('star')}</button>`).join('')}</div>${a.mine && a.mine.text ? `<p class="sub" style="white-space:normal">${esc(a.mine.text)}</p>` : ''}</div>
  ${r ? r.reviews.map(v => `<div class="rev"><div class="w"><span class="av" style="background:hsl(${hue(v.who)} 45% 42%)">${esc(v.who[0].toUpperCase())}</span><div><b>${esc(v.who)}</b><div class="meta">${stars(v.stars)} ${day(v.date)}</div></div></div>${v.text ? `<div class="tx" style="padding:6px 0 0">${esc(v.text)}</div>` : ''}</div>`).join('') : ''}
  <h2>Podrobnosti</h2><div class="tb"><span>Verze</span><span>${esc(L.ver)}</span>${a.have ? `<span>V telefonu</span><span>${esc(a.have)}</span>` : ''}<span>Vydáno</span><span>${day(L.date)}</span>${L.file ? `<span>Soubor</span><span>${esc(L.file)}</span>` : ''}${a.license ? `<span>Licence</span><span>${esc(a.license)}</span>` : ''}${a.pkg ? `<span>Balíček</span><span>${esc(a.pkg)}</span>` : ''}</div>
  <div class="act" style="padding-top:16px">${a.manual ? `<button class="btn sec big" data-do="url" data-id="${esc(a.manual)}">Návod</button>` : ''}<button class="btn sec big" data-do="url" data-id="${esc(a.fd ? a.page : `https://github.com/${a.owner}/${a.repo}`)}">${a.fd ? esc(a.owner) : 'GitHub'}</button>${a.src ? `<button class="btn sec big" data-do="url" data-id="${esc(a.src)}">Zdrojový kód</button>` : ''}</div>
  ${a.history.length > 1 ? `<h2>Starší verze</h2>${a.history.slice(1, 9).map(h => `<button class="ver" data-do="url" data-id="${esc(h.page)}"><span>${esc(h.ver)}${h.pre ? ' <span class="sub">zkušební</span>' : ''}</span><span class="sub">${day(h.date)}</span></button>`).join('')}` : ''}`;
}
/** GitHub účty, ze kterých obchod bere aplikace. */
function sources() {
  const n = (o, r) => S.apps.filter(a => !a.self && a.owner === o && (!r || a.repo === r)).length;
  const row = (o, name, sub, end, bad) => `<div class="opt"><span class="ic av2" style="background:hsl(${hue(o)} 45% 42%)">${esc(o[0].toUpperCase())}<img src="https://github.com/${esc(o)}.png?size=96" alt=""></span><span class="t"><b>${esc(name)}</b><span class="sub" style="white-space:normal${bad ? ';color:var(--bad)' : ''}">${esc(sub)}</span></span>${end}</div>`;
  const on = mainOn(), cnt = k => plural(k, 'aplikace', 'aplikace', 'aplikací');
  return row(MAIN, MAIN, on ? 'Marek Chromý, ' + cnt(n(MAIN)) : 'Vypnuto, hlídá se jen AppForge', `<button class="sw ${on ? 'on' : ''}" role="switch" aria-checked="${on}" aria-label="Aplikace od ${MAIN}" data-do="toggle" data-id="main" data-i="${on ? 0 : 1}"></button>`)
    + S.sources.map(s => { const k = s.owner + (s.repo ? '/' + s.repo : ''), c = n(s.owner, s.repo); return row(s.owner, k, s.err || (c ? cnt(c) : S.busy || !s.checked ? 'Hledám aplikace…' : 'Zatím žádné vydání s APK'), `<button class="ib" data-do="unsource" data-id="${esc(k)}" aria-label="Odebrat ${esc(k)}">${ico('x')}</button>`, s.err); }).join('')
    + `<div class="act" style="padding-top:8px"><button class="btn sec big" data-do="add">${ico('plus').replace('<svg', '<svg width="19"')}Přidat GitHub</button></div>`
    + S.fd.map(f => `<button class="opt" role="switch" aria-checked="${f.on}" data-do="toggle" data-id="fd_${f.id}" data-i="${f.on ? 0 : 1}"><span class="t"><b>${f.id === 'fdroid' ? 'Povolit F-Droid' : 'Povolit ' + esc(f.name)}</b><span class="sub" style="white-space:normal${f.err ? ';color:var(--bad)' : ''}">${esc(f.on && f.err ? f.err : f.on && f.status ? f.status : f.on && f.n ? cnt(f.n) + ', seznam z ' + day(f.ts) : f.id === 'fdroid' ? 'Tisíce svobodných aplikací. Ty z GitHubu zůstanou první.' : 'Další svobodné aplikace přímo od vývojářů.')}</span></span><span class="sw ${f.on ? 'on' : ''}"></span></button>`).join('');
}
function settings() {
  const on = (k, d) => (k in S.set ? S.set[k] : d ? '1' : '0') === '1', me = S.apps.find(a => a.self), th = S.set.theme || 'dark', h = S.set.hours || '6';
  const sw = (k, d, t, s) => `<button class="opt" role="switch" aria-checked="${on(k, d)}" data-do="toggle" data-id="${k}" data-i="${on(k, d) ? 0 : 1}"><span class="t"><b>${t}</b><span class="sub" style="white-space:normal">${s}</span></span><span class="sw ${on(k, d) ? 'on' : ''}"></span></button>`;
  return `<div class="bar"><button class="ib" data-do="back" aria-label="Zpět">${ico('back')}</button><b>Nastavení</b></div>
  <h2>Zdroje</h2>${sources()}
  <h2>Vzhled</h2><div class="ths" data-keep="ths">${[['system', ['Podle telefonu', 1, '#0D1014', , , , , , , , '#14B8A6', '#0EA5E9']], ...Object.entries(TH)].map(([k, t]) => `<button class="th ${k === th ? 'on' : ''}" data-do="theme" data-id="${k}"><i style="background:${k === 'system' ? 'linear-gradient(110deg,#0D1014 50%,#F3F5F8 50%)' : t[2]};--g:linear-gradient(90deg,${t[10]},${t[11]})"></i>${t[0]}</button>`).join('')}</div>
  <h2>Kontrola na pozadí</h2>${chips({ 1: 'Každou hodinu', 6: 'Po 6 hodinách', 24: 'Jednou denně', 0: 'Vypnuto' }, h, 'hours')}
  ${sw('notifyUpdates', 1, 'Oznámit aktualizace', 'Když vyjde nová verze aplikace, kterou máte.')}
  ${sw('notifyNew', 1, 'Oznámit nové aplikace', 'Když se ve zdrojích objeví úplně nová aplikace s APK.')}
  ${S.sdk >= 31 ? sw('auto', 0, 'Aktualizovat samo přes Wi-Fi', 'Bez ptaní, jen aplikace nainstalované z tohoto obchodu.') : ''}
  ${sw('beta', 0, 'Zkušební verze', 'Nabízet i vydání označená jako beta nebo RC.')}
  <h2>Obchod</h2>${me ? li(me, `Verze ${S.ver}${me.status === UPDATE ? ' → ' + me.latest.ver : ''}`) + errBox(me) : `<div class="tx">AppForge ${esc(S.ver)}</div>`}
  <div class="tx" style="padding-top:8px;font-size:13px">${plural(S.apps.filter(a => !a.self).length, 'aplikace', 'aplikace', 'aplikací')} ve zdrojích, poslední kontrola ${when(S.last)}.</div>`;
}

// ---------- kreslení ----------
const TABS = [['home', 'Domů', home], ['apps', 'Aplikace', appsTab], ['game', 'Hry', gamesTab], ['mine', 'Moje', mineTab]];
/** Přepíše obsah a nechá posunuté řady tam, kde byly. */
function fill(el, html) {
  if (el._h === html) return;
  const keep = {}, y = el.scrollTop;
  el.querySelectorAll('[data-keep]').forEach(e => { keep[e.dataset.keep] = e.scrollLeft; });
  el.innerHTML = html; el._h = html;
  el.querySelectorAll('[data-keep]').forEach(e => { if (keep[e.dataset.keep]) e.scrollLeft = keep[e.dataset.keep]; });
  el.scrollTop = y;
}
function head() {
  const h = $('#top'), find = query !== null, k = find ? 'f' : 't' + !!S.busy;
  if (h._k === k) return;
  h._k = k;
  h.innerHTML = find ? `<button class="ib" data-do="back" aria-label="Zavřít hledání">${ico('back')}</button><label class="find"><input id="q" type="search" placeholder="Hledat aplikace a hry" enterkeyhint="search" autocomplete="off"></label>`
    : `<span class="logo grad">${ico('bag')}</span><b>AppForge</b><button class="ib" data-do="find" aria-label="Hledat">${ico('find')}</button><button class="ib ${S.busy ? 'spin' : ''}" data-do="refresh" aria-label="Zkontrolovat GitHub">${ico('sync')}</button><button class="ib" data-do="settings" aria-label="Nastavení">${ico('gear')}</button>`;
  if (find) { const q = $('#q'); q.value = query; q.oninput = () => { query = q.value; draw(); }; q.focus(); }
}
const body = () => (S.error && S.apps.length ? `<div class="note">${esc(S.error)}</div>` : '') + (query !== null ? results() : TABS[tab][2]());
function draw() {
  head();
  const n = ups().length;
  fill($('#nav'), TABS.map(([i, t], k) => `<button class="${k === tab && query === null ? 'on' : ''}" data-do="tab" data-id="${k}"><i>${ico(i)}</i>${t}${k === 3 && n ? `<u>${n}</u>` : ''}</button>`).join(''));
  fill($('#main'), body());
  if (tab === 3 && query === null) ups().forEach(news);
  const box = $('#pages');
  while (box.children.length > stack.length) box.lastChild.remove();
  stack.forEach((p, i) => {
    let el = box.children[i];
    if (!el || el._p !== p) { const f = document.createElement('div'); f._p = p; f.className = 'page'; if (el) el.replaceWith(f); else box.append(f); el = f; }
    if (p === 'settings') return fill(el, settings());
    if (p.shots) { if (!el._h) { el.className = 'lb'; fill(el, p.shots.map(s => `<figure><img src="${esc(s.src)}" alt=""><figcaption>${esc(s.caption)}</figcaption></figure>`).join('') + `<button class="ib lx" data-do="back" aria-label="Zavřít">${ico('x')}</button>`); el.scrollLeft = el.clientWidth * p.i; } return; }
    const a = get(p.app);
    if (a) { fill(el, detail(a)); news(a); } else if (!S.busy) fill(el, `<div class="bar"><button class="ib" data-do="back" aria-label="Zpět">${ico('back')}</button></div>` + empty('find', 'Aplikace už tu není', 'Na GitHubu zmizela, nebo ji autor schoval.'));
  });
}
let shownTheme = '', fdSig = '';
function theme() {
  let k = S.set.theme || 'dark';
  if (k === 'system') k = matchMedia('(prefers-color-scheme:light)').matches ? 'light' : 'dark';
  if (k === shownTheme) return;
  shownTheme = k;
  const t = TH[k] || TH.dark;
  KEYS.forEach((v, i) => document.documentElement.style.setProperty('--' + v, t[i + 2] || '#fff'));
  A.bars(!!t[1], t[2]);
}
matchMedia('(prefers-color-scheme:light)').onchange = theme;
function refresh() {
  const r = A.state(); if (r === raw) return;
  const was = S.apps; raw = r; S = JSON.parse(r);
  was.forEach(o => { const a = get(o.id); if (a && a.latest.tag !== o.latest.tag) delete logs[a.id]; });
  // změnilo se něco kolem F-Droidu: nahraný seznam načíst znovu ve stejné délce
  const f = JSON.stringify([S.fd.map(x => [x.on, x.n, x.ts]), S.apps.filter(a => a.fd).map(a => [a.id, a.status, a.have]), S.apps.map(a => a.mine)]);
  if (f !== fdSig) { fdSig = f; FD = {}; HF = null; const n = FL.l.length; if (FL.k) { const w = JSON.parse(FL.k); FL.k = ''; fdItems(w, Math.max(40, n)); } }
  theme(); draw();
}
/** Průběh stahování: mění se jen čísla, nic se nepřekresluje. */
function onJobs(j) {
  const o = S.jobs; S.jobs = JSON.parse(j);
  const k = x => Object.entries(x).map(([i, v]) => i + v.state + !!v.total).join();
  if (k(o) !== k(S.jobs)) return draw();
  for (const [id, v] of Object.entries(S.jobs)) if (v.state === 'download') {
    document.querySelectorAll('[data-prog],[data-pb]').forEach(e => {
      if (e.dataset.prog === id) e.querySelectorAll('circle')[1].style.strokeDashoffset = 100 - pct(v);
      if (e.dataset.pb === id) { e.querySelector('span').textContent = label(v); e.querySelector('.l i').style.width = pct(v) + '%'; }
    });
  }
}
function insets(t, r, b, l) { [['--it', t], ['--ir', r], ['--ib', b], ['--il', l]].forEach(([k, v]) => document.documentElement.style.setProperty(k, v + 'px')); }
function toast(t) { const e = $('#toast'); e.textContent = t; e.className = 'on'; clearTimeout(toast.t); toast.t = setTimeout(() => { e.className = ''; }, 2600); }
function openSheet(h) { sheet = 1; const e = $('#sheet'); e.innerHTML = `<div class="bk" data-do="close"></div><div class="sh" role="dialog">${h}</div>`; e.className = 'on'; }
function closeSheet() { sheet = null; $('#sheet').className = ''; $('#sheet').innerHTML = ''; }
function back() {
  if (sheet) { closeSheet(); return true; }
  if (stack.length) { stack.pop(); draw(); return true; }
  if (query !== null) { query = null; draw(); return true; }
  if (tab) { pick(0); return true; }
  return false;
}
function pick(i) { const m = $('#main'); if (query === null) scroll[tab] = m.scrollTop; const same = i === tab && query === null; query = null; tab = i; draw(); m.scrollTop = same ? 0 : scroll[i]; }
function go(p) {
  closeSheet(); stack = [];
  if (p.startsWith('app/')) stack = [{ app: p.slice(4) }]; else pick(p === 'moje' ? 3 : 0);
  draw();
}
let waiting = null;
function install(ids) {
  ids = ids.filter(i => !busyJob(i)); if (!ids.length) return;
  if (A.install(JSON.stringify(ids)) === 'perm') {
    waiting = ids;
    openSheet('<h3>Povolte instalace</h3><p>Android se ptá jen jednou. Na další obrazovce zapněte u AppForge „Povolit z tohoto zdroje“ a vraťte se zpět.</p><div class="act"><button class="btn big sec" data-do="close">Teď ne</button><button class="btn big grad" data-do="perm">Otevřít nastavení</button></div>');
  }
}
document.addEventListener('visibilitychange', () => { if (!document.hidden && waiting && !sheet) { const w = waiting; waiting = null; if (A.install(JSON.stringify(w)) === 'perm') toast('Instalace zatím nejsou povolené.'); } });
function addSheet() {
  openSheet('<h3>Přidat GitHub</h3><p>Obchod najde všechny aplikace, které mají ve vydání (Release) soubor APK.</p><input id="src" type="url" placeholder="jméno účtu nebo odkaz" autocapitalize="off" autocorrect="off" autocomplete="off" spellcheck="false" enterkeyhint="done"><div id="srcerr"></div><p style="font-size:12.5px">Cizí aplikace nikdo nekontroluje. Přidávejte jen autory, kterým věříte.</p><div class="act"><button class="btn big sec" data-do="close">Zrušit</button><button class="btn big grad" data-do="addsrc">Přidat</button></div>');
  $('#src').focus();
}
let draft = 0;
function rateSheet(a, n) {
  draft = n;
  const old = $('#sheet textarea'), t = old ? old.value : a.mine && a.mine.text || '';
  openSheet(`<h3>${esc(a.name)}</h3><div class="pick">${[1, 2, 3, 4, 5].map(i => `<button class="${i <= n ? 'on' : ''}" data-do="rate" data-id="${esc(a.id)}" data-i="${i}" aria-label="${i}">${ico('star')}</button>`).join('')}</div><textarea maxlength="1200" placeholder="Co se vám líbí, co zlepšit? (nepovinné)">${esc(t)}</textarea><p style="font-size:12.5px">Veřejné hodnocení se odešle jako příspěvek na GitHub a uvidí ho každý. Potřebujete účet GitHub.</p><div class="act"><button class="btn big sec" data-do="save" data-id="${esc(a.id)}">Jen u mě</button><button class="btn big grad" data-do="publish" data-id="${esc(a.id)}">Zveřejnit</button></div>`);
}
const DO = {
  tab: i => pick(+i), app: i => { stack.push({ app: i }); draw(); }, settings: () => { stack.push('settings'); draw(); }, back, close: () => { waiting = null; closeSheet(); },
  find: () => { scroll[tab] = $('#main').scrollTop; query = ''; draw(); $('#main').scrollTop = 0; },
  refresh: () => { if (!S.busy) { A.refresh(); toast('Procházím GitHub…'); } },
  install: i => install([i]), allup: () => install(ups().sort((a, b) => a.self - b.self || !!a.fd - !!b.fd).map(a => a.id)),
  cancel: i => A.cancel(i), open: i => A.open(get(i).pkg), uninstall: i => A.uninstall(get(i).pkg),
  perm: () => { closeSheet(); A.permission(); }, url: u => A.url(u), share: i => { const a = get(i); A.share(`${a.name}: ${a.tagline}\n${a.fd ? a.page : `https://github.com/${a.owner}/${a.repo}/releases`}`); },
  shot: (i, n) => { stack.push({ shots: get(i).shots, i: n }); draw(); },
  add: addSheet, unsource: i => { A.removeSource(i); toast('Zdroj je pryč, nainstalované aplikace zůstaly.'); },
  addsrc: () => { const e = A.addSource($('#src').value); if (e) { $('#srcerr').textContent = e; $('#src').focus(); $('#src').select(); } else { closeSheet(); toast('Hledám aplikace…'); } },
  from: i => { from = (i || '').trim(); draw(); },
  all: i => { if (i.startsWith('src:')) { from = i.slice(4); cat = fdCat = ''; pick(isFd(from) || shown().some(a => a.owner === from && a.cat !== 'games') ? 1 : 2); } else if (i === 'games') pick(2); else { cat = i === 'media' ? 'media' : ''; sort = 'new'; pick(1); } },
  fdcat: i => { fdCat = i; draw(); }, cat: i => { cat = i; draw(); }, sort: i => { sort = i; draw(); }, hours: i => A.set('hours', i), theme: i => A.set('theme', i), toggle: (i, n) => A.set(i, String(n)),
  rate: (i, n) => rateSheet(get(i), n),
  save: i => { A.rate(i, draft, $('#sheet textarea').value.trim()); closeSheet(); toast('Uloženo'); },
  publish: i => {
    const a = get(i), t = $('#sheet textarea').value.trim();
    A.rate(i, draft, t); closeSheet();
    A.url('https://github.com/krovak1/android-obchod/issues/new?title=' + encodeURIComponent(`${'★'.repeat(draft)}${'☆'.repeat(5 - draft)} ${a.name}`) + '&body=' + encodeURIComponent(`${t}\n\n<!-- Řádek níže nechte, obchod podle něj hodnocení pozná. -->\nappforge:${a.id}:${draft}`));
  },
};
document.addEventListener('click', e => {
  const b = e.target.closest('[data-do]'); if (!b || b.disabled) return;
  if (b.tagName === 'BUTTON') A.tick();
  DO[b.dataset.do](b.dataset.id, +b.dataset.i);
});
$('#main').addEventListener('scroll', e => { const m = e.target; if (m.scrollTop + m.clientHeight * 2 > m.scrollHeight) fdMore(); }, { passive: true });
document.addEventListener('keydown', e => { if (e.key !== 'Enter') return; if (e.target.id === 'q') e.target.blur(); if (e.target.id === 'src') DO.addsrc(); });

refresh();
A.ready();
