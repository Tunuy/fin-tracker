'use strict';
/* Мої фінанси (веб-версія для iPhone). Усе зберігається лише в цьому браузері. */

const SYM = { UAH: '₴', USD: '$', EUR: '€' };
const CODE = { 980: 'UAH', 840: 'USD', 978: 'EUR' };
const CURS = ['UAH', 'USD', 'EUR'];
const CORRECTION = 'Корекція готівки';
const TRANSFER = 'Переказ на картку';
const EMOJIS = ["🍔", "🍕", "🍟", "🌮", "🍣", "🍜", "🥗", "🍎", "🥖", "🍰", "🍫", "🍦", "☕", "🍺", "🍷", "🥤", "🛒", "🛍️", "👕", "👟", "👗", "💄", "💇", "💍", "🚌", "🚕", "🚗", "⛽", "🚇", "🚲", "🛵", "✈️", "🚆", "🚢", "🏨", "🏖️", "🗺️", "🏠", "🛋️", "💡", "🔌", "🚿", "🧹", "🔧", "🔨", "📱", "💻", "🎧", "📷", "🖥️", "🎮", "🎬", "🎵", "🎤", "🎲", "⚽", "🏀", "🎾", "🏋️", "🧘", "🎨", "📚", "🎓", "✏️", "🧸", "🎁", "🎂", "🎉", "💐", "💊", "🏥", "🦷", "👓", "🩺", "🧴", "🐶", "🐱", "🐟", "🌳", "🌱", "🚬", "🧾", "💳", "💰", "💵", "💶", "🏦", "📈", "💼", "📦", "📮", "🔒", "⭐", "❤️", "🛡️", "🧰", "⚙️", "🌐", "📞", "❓"];
const FAST = !!window.__FAST__; // для автотестів

const $ = (s, e) => (e || document).querySelector(s);
const esc = s => String(s).replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const sleep = ms => new Promise(r => setTimeout(r, FAST ? 5 : ms));

// ---------- стан ----------
function def() {
  return {
    token: '', proxy: '', tx: [], accounts: [], jars: [], budget: 0, lastTs: {}, synced: 0, status: '',
    cats: { 'їжа': '🍔', 'транспорт': '🚌', 'розваги': '🎮', 'покупки': '🛍️', "здоров'я": '💊', 'інше': '📦' },
    rules: {}
  };
}
function load() {
  try {
    const j = JSON.parse(localStorage.getItem('ft.v1'));
    if (j) return Object.assign(def(), j);
  } catch (e) { /* порожньо */ }
  return def();
}
let S = load();
let tab = 'home', period = 'month', toastTimer = 0;
function save() { try { localStorage.setItem('ft.v1', JSON.stringify(S)); } catch (e) { toast('Не вдалося зберегти дані'); } }

// ---------- форматування ----------
function money(m, cur) {
  cur = cur || 'UAH';
  const a = Math.abs(m);
  const whole = String(Math.floor(a / 100)).replace(/\B(?=(\d{3})+(?!\d))/g, ' ');
  const fr = a % 100;
  const n = (cur === 'UAH' || fr) ? whole + '.' + String(fr).padStart(2, '0') : whole;
  return (m < 0 ? '−' : '') + n + ' ' + SYM[cur];
}
const signed = (m, cur) => (m > 0 ? '+' : '') + money(m, cur);
const disp = s => s ? s[0].toUpperCase() + s.slice(1) : s;
const pad = n => String(n).padStart(2, '0');
const hhmm = ts => { const d = new Date(ts * 1000); return pad(d.getHours()) + ':' + pad(d.getMinutes()); };
const dayKey = ts => { const d = new Date(ts * 1000); return d.getFullYear() + '-' + d.getMonth() + '-' + d.getDate(); };
function dayLabel(ts) {
  const k = dayKey(ts), now = Date.now() / 1000;
  if (k === dayKey(now)) return 'Сьогодні';
  if (k === dayKey(now - 86400)) return 'Вчора';
  const d = new Date(ts * 1000);
  return pad(d.getDate()) + '.' + pad(d.getMonth() + 1);
}
function periodStart(p) {
  const d = new Date();
  d.setHours(0, 0, 0, 0);
  if (p === 'week') d.setDate(d.getDate() - ((d.getDay() + 6) % 7));
  if (p === 'month') d.setDate(1);
  return Math.floor(d.getTime() / 1000);
}
function toast(t) {
  const el = $('#toast'); el.textContent = t; el.hidden = false;
  clearTimeout(toastTimer); toastTimer = setTimeout(() => { el.hidden = true; }, 2600);
}

// ---------- операції ----------
const isSys = t => t.descr === CORRECTION || t.descr.startsWith(TRANSFER);
// Чи враховується операція у витратах/доходах, звітах і «Безпечному дні».
// t.skip: true - «просто переказ», false - користувач сказав рахувати, нема - як за замовчуванням.
const counted = t => t.skip === undefined ? !isSys(t) : !t.skip;
// Схоже на переказ: службові записи, перекази між картками (MCC 4829), зняття готівки або слова в описі.
const TRANSFER_RE = /переказ|на картку|з картки|на рахунок|поповнення|з гривневого|з доларового|з єврового|transfer/i;
const looksTransfer = t => isSys(t) || t.mcc === 4829 || t.mcc === 6011 || TRANSFER_RE.test(t.descr || '');
function autoCat(descr) {
  const d = descr.toLowerCase();
  const kws = Object.keys(S.rules).sort((a, b) => b.length - a.length);
  for (const k of kws) if (d.includes(k)) return S.rules[k];
  return '';
}
function addTx(t) {
  if (S.tx.some(x => x.id === t.id)) return false;
  if (!t.cat) t.cat = autoCat(t.descr);
  if (t.cat && !(t.cat in S.cats)) S.cats[t.cat] = '';
  S.tx.push(t);
  return true;
}
const sorted = list => list.slice().sort((a, b) => b.ts - a.ts);
const recent = (src, n) => sorted(S.tx.filter(t => t.src === src)).slice(0, n);
const cashIn = cur => S.tx.filter(t => t.src === 'cash' && t.cur === cur).reduce((s, t) => s + t.amt, 0);
function cardIn(cur) {
  return S.accounts.filter(a => a.cur === cur).reduce((s, a) => s + a.bal - a.credit, 0);
}
function totals(since) { // по валютах: витрати/доходи, без службових записів
  const out = {};
  for (const t of S.tx) {
    if (t.ts < since || !counted(t)) continue;
    const o = out[t.cur] || (out[t.cur] = { exp: 0, inc: 0, cats: {} });
    if (t.amt < 0) { o.exp += -t.amt; o.cats[t.cat] = (o.cats[t.cat] || 0) + -t.amt; } else o.inc += t.amt;
  }
  return out;
}

// ---------- мережа ----------
const CUR_BY = c => CODE[c] || null;
async function api(path) {
  const base = S.proxy ? S.proxy.replace(/\/+$/, '') : 'https://api.monobank.ua';
  const r = await fetch(base + path, { headers: { 'X-Token': S.token } });
  if (r.status === 429) { const e = new Error('rate'); e.rate = true; throw e; }
  if (r.status === 403) throw new Error('Невірний токен');
  if (!r.ok) throw new Error('Помилка ' + r.status);
  return r.json();
}
let syncing = false;
function setStatus(t) { S.status = t; const el = $('#status'); if (el) el.textContent = t; }
async function sync() {
  if (!S.token || syncing) return;
  syncing = true;
  try {
    setStatus('Оновлюю…');
    const ci = await api('/personal/client-info');
    S.accounts = (ci.accounts || []).map(a => ({
      id: a.id, cur: CUR_BY(a.currencyCode), bal: a.balance, credit: a.creditLimit || 0,
      pan: (a.maskedPan || [])[0] || '', type: a.type || ''
    })).filter(a => a.cur);
    S.jars = (ci.jars || []).map(j => ({ id: j.id, title: j.title, cur: CUR_BY(j.currencyCode) || 'UAH', bal: j.balance, goal: j.goal || 0 }));
    save(); render();
    const now = Math.floor(Date.now() / 1000);
    let first = true, n = 0;
    for (const a of S.accounts) {
      const from = Math.max((S.lastTs[a.id] || 0) + 1, now - 30 * 86400);
      if (!first) { setStatus('Ліміт Monobank: 1 запит на хвилину…'); await sleep(61000); }
      first = false;
      setStatus('Завантажую ' + (a.pan || a.cur) + '…');
      let st = null;
      for (let k = 0; k < 3 && !st; k++) {
        try { st = await api('/personal/statement/' + a.id + '/' + from + '/' + now); }
        catch (e) { if (e.rate) await sleep(65000); else throw e; }
      }
      if (!st) continue;
      let maxTs = S.lastTs[a.id] || 0;
      for (const t of st) {
        if (addTx({ id: t.id, ts: t.time, src: 'card', acc: a.id, amt: t.amount, cur: a.cur, descr: t.description || '', cat: '', mcc: t.mcc || 0 })) n++;
        if (t.time > maxTs) maxTs = t.time;
      }
      S.lastTs[a.id] = maxTs || now;
      save(); render();
    }
    S.synced = now; save();
    setStatus('Оновлено о ' + hhmm(now) + (n ? ' · нових: ' + n : ''));
  } catch (e) {
    setStatus(e.rate ? 'Забагато запитів, спробуй за хвилину' :
      (e.message === 'Failed to fetch' || e.name === 'TypeError') ? 'Немає зв’язку з Monobank (інтернет або CORS, див. «Ще»)' : e.message);
  } finally { syncing = false; render(); }
}

// ---------- вікна ----------
function openSheet(html) {
  $('#sheet').innerHTML = html; $('#sheet').hidden = false; $('#sheet-bg').hidden = false;
}
function closeSheet() { $('#sheet').hidden = true; $('#sheet-bg').hidden = true; $('#sheet').innerHTML = ''; }
$('#sheet-bg').addEventListener('click', closeSheet);
const catOptions = (sel) => '<option value="">Без категорії</option>' +
  Object.keys(S.cats).sort().map(c => '<option value="' + esc(c) + '"' + (c === sel ? ' selected' : '') + '>' + esc((S.cats[c] || '') + ' ' + disp(c)) + '</option>').join('');
const curChips = (id, cur) => '<div class="chips" id="' + id + '">' + CURS.map(c => '<button type="button" data-v="' + c + '" class="' + (c === cur ? 'on' : '') + '">' + SYM[c] + ' ' + c + '</button>').join('') + '</div>';
function wireChips(id, cb) {
  const box = $('#' + id);
  box.addEventListener('click', e => {
    const b = e.target.closest('button'); if (!b) return;
    box.querySelectorAll('button').forEach(x => x.classList.toggle('on', x === b));
    if (cb) cb(b.dataset.v);
  });
}
const chipVal = id => { const b = $('#' + id + ' button.on'); return b ? b.dataset.v : ''; };
const parseAmt = s => { const v = parseFloat(String(s).replace(',', '.').replace(/\s/g, '')); return isFinite(v) ? Math.round(v * 100) : null; };
const uid = () => 'cash-' + Date.now() + '-' + Math.floor(Math.random() * 1e6);

function cashSheet() {
  openSheet('<h3>Готівка</h3><div class="chips" id="kind"><button type="button" data-v="-1" class="on">Витрата</button><button type="button" data-v="1">Дохід</button></div>' +
    curChips('cur', 'UAH') +
    '<input id="amt" inputmode="decimal" placeholder="Сума" autocomplete="off"><input id="note" placeholder="Коментар (кава, таксі…)" autocomplete="off">' +
    '<select id="cat">' + catOptions('') + '</select><button class="btn" id="ok">Додати</button><button class="btn alt" id="cancel">Скасувати</button>');
  wireChips('kind'); wireChips('cur');
  $('#cancel').onclick = closeSheet;
  $('#ok').onclick = () => {
    const m = parseAmt($('#amt').value);
    if (!m || m <= 0) return toast('Введи суму');
    const sign = parseInt(chipVal('kind'), 10);
    addTx({ id: uid(), ts: Math.floor(Date.now() / 1000), src: 'cash', acc: '', amt: sign * m, cur: chipVal('cur'), descr: $('#note').value.trim() || 'Готівка', cat: $('#cat').value });
    save(); closeSheet(); render();
  };
  setTimeout(() => $('#amt').focus(), 50);
}
function setCashSheet() {
  openSheet('<h3>Скільки готівки зараз</h3>' + curChips('cur', 'UAH') + '<input id="amt" inputmode="decimal" placeholder="Сума" autocomplete="off">' +
    '<div class="sub" id="curnow" style="margin-top:6px"></div><button class="btn" id="ok">Зберегти</button><button class="btn alt" id="cancel">Скасувати</button>');
  const upd = c => { $('#curnow').textContent = 'Зараз записано: ' + money(cashIn(c), c); };
  upd('UAH'); wireChips('cur', upd);
  $('#cancel').onclick = closeSheet;
  $('#ok').onclick = () => {
    const m = parseAmt($('#amt').value);
    if (m === null || m < 0) return toast('Введи суму');
    const c = chipVal('cur'), diff = m - cashIn(c);
    if (diff !== 0) addTx({ id: uid(), ts: Math.floor(Date.now() / 1000), src: 'cash', acc: '', amt: diff, cur: c, descr: CORRECTION, cat: '' });
    save(); closeSheet(); render();
  };
}
function transferSheet() {
  openSheet('<h3>Переказ готівки на картку</h3>' + curChips('cur', 'UAH') + '<input id="amt" inputmode="decimal" placeholder="Сума" autocomplete="off">' +
    '<div class="sub" style="margin-top:6px">Готівка зменшиться. Баланс картки підтягне Monobank, а запис не вважається витратою.</div>' +
    '<button class="btn" id="ok">Переказати</button><button class="btn alt" id="cancel">Скасувати</button>');
  wireChips('cur'); $('#cancel').onclick = closeSheet;
  $('#ok').onclick = () => {
    const m = parseAmt($('#amt').value), c = chipVal('cur');
    if (!m || m <= 0) return toast('Введи суму');
    if (m > cashIn(c)) return toast('Недостатньо готівки: є ' + money(cashIn(c), c));
    addTx({ id: uid(), ts: Math.floor(Date.now() / 1000), src: 'cash', acc: '', amt: -m, cur: c, descr: TRANSFER, cat: '' });
    save(); closeSheet(); render();
  };
}
function cashMenu() {
  openSheet('<h3>💵 Готівка</h3><div class="list"><button class="item" id="m1">✏️ Вказати суму</button><button class="item" id="m2">🔁 Переказ на картку</button></div><button class="btn alt" id="cancel">Закрити</button>');
  $('#m1').onclick = setCashSheet; $('#m2').onclick = transferSheet; $('#cancel').onclick = closeSheet;
}
function iconSheet(title, current, cb) {
  openSheet('<h3>' + esc(title) + '</h3><div class="grid" id="ico">' + EMOJIS.map(e => '<button type="button" data-e="' + e + '" class="' + (e === current ? 'on' : '') + '">' + e + '</button>').join('') + '</div><button class="btn alt" id="cancel">Скасувати</button>');
  $('#cancel').onclick = closeSheet;
  $('#ico').onclick = ev => { const b = ev.target.closest('button'); if (!b) return; closeSheet(); cb(b.dataset.e); };
}
// Тап по доходу чи переказу: спершу питаємо, рахувати його чи це просто переказ.
function kindSheet(id) {
  const t = S.tx.find(x => x.id === id); if (!t) return;
  const out = t.amt < 0, now = counted(t);
  openSheet('<h3>' + esc(signed(t.amt, t.cur)) + ' · ' + esc(t.descr || '—') + '</h3><div class="list" id="kindlist">' +
    '<button class="item" data-k="count">' + (out ? '💸 Витрата' : '💰 Дохід') + (now ? ' ✓' : '') + '<div class="sub">' + (out ? 'Рахується у витратах, звітах і «Безпечному дні»' : 'Рахується в доходах і звітах') + '</div></button>' +
    '<button class="item" data-k="skip">🔁 Просто переказ' + (now ? '' : ' ✓') + '<div class="sub">Ніде не враховується, зокрема в «Безпечному дні»</div></button></div>' +
    (t.src === 'cash' ? '<button class="btn danger" id="del">🗑 Видалити операцію</button>' : '') +
    '<button class="btn alt" id="cancel">Закрити</button>');
  $('#cancel').onclick = closeSheet;
  if (t.src === 'cash') $('#del').onclick = () => { S.tx = S.tx.filter(x => x.id !== id); save(); closeSheet(); render(); };
  $('#kindlist').onclick = e => {
    const b = e.target.closest('button'); if (!b) return;
    if (b.dataset.k === 'skip') { t.skip = true; save(); closeSheet(); render(); toast('Не враховується'); return; }
    t.skip = false; save(); render(); catSheet(id);
  };
}
function txTap(id) {
  const t = S.tx.find(x => x.id === id); if (!t) return;
  if (t.amt > 0 || looksTransfer(t) || !counted(t)) kindSheet(id); else catSheet(id);
}
function catSheet(id) {
  const t = S.tx.find(x => x.id === id); if (!t) return;
  const word = (t.descr.toLowerCase().match(/[a-zа-яіїєґ0-9']{3,}/i) || [''])[0];
  openSheet('<h3>' + esc(signed(t.amt, t.cur)) + ' · ' + esc(t.descr || '—') + '</h3><div class="list" id="catlist">' +
    '<button class="item" data-c="">— без категорії</button>' +
    Object.keys(S.cats).sort().map(c => '<button class="item" data-c="' + esc(c) + '">' + esc((S.cats[c] || '🏷') + ' ' + disp(c)) + '</button>').join('') +
    '<button class="item" data-new="1">＋ Нова категорія</button>' +
    '<button class="item" data-skip="1">🔁 Це просто переказ (не враховувати)</button></div>' +
    '<label class="chk"><input type="checkbox" id="rule" checked> Запам’ятати слово для схожих операцій:</label><input id="kw" value="' + esc(word) + '">' +
    (t.src === 'cash' ? '<button class="btn danger" id="del">🗑 Видалити операцію</button>' : '') +
    '<button class="btn alt" id="cancel">Закрити</button>');
  $('#cancel').onclick = closeSheet;
  if (t.src === 'cash') $('#del').onclick = () => { S.tx = S.tx.filter(x => x.id !== id); save(); closeSheet(); render(); };
  $('#catlist').onclick = e => {
    const b = e.target.closest('button'); if (!b) return;
    if (b.dataset.skip) { t.skip = true; save(); closeSheet(); render(); toast('Не враховується'); return; }
    let cat = b.dataset.c;
    if (b.dataset.new) {
      cat = (prompt('Назва категорії') || '').trim().toLowerCase();
      if (!cat) return;
      if (!(cat in S.cats)) S.cats[cat] = '';
    }
    t.cat = cat; t.skip = false;
    const kw = $('#kw') && $('#rule') && $('#rule').checked ? $('#kw').value.trim().toLowerCase() : '';
    if (cat && kw) {
      S.rules[kw] = cat;
      for (const x of S.tx) if (!x.cat && counted(x) && x.descr.toLowerCase().includes(kw)) x.cat = cat;
    }
    save(); closeSheet(); render();
  };
}

// ---------- екрани ----------
const balLines = (src, big) => CURS.map(c => {
  const v = src === 'card' ? cardIn(c) : cashIn(c);
  return (c === 'UAH' || v !== 0) ? '<div class="amt" style="' + (big ? 'font-size:17px' : '') + '">' + esc(money(v, c)) + '</div>' : '';
}).join('');

function txCell(t) {
  const sys = !counted(t);
  const emoji = sys ? '🔁 ' : (t.cat ? (S.cats[t.cat] || '🏷') + ' ' : '');
  const lab = sys ? 'переказ, не враховується' : (t.cat ? disp(t.cat) : 'Без категорії');
  return '<div class="tx" data-tx="' + esc(t.id) + '"><div class="t">' + emoji + esc(t.descr || '—') + '</div>' +
    '<div class="a ' + (t.amt > 0 ? 'pos' : 'neg') + '">' + esc(signed(t.amt, t.cur)) + '</div>' +
    '<div class="s ' + (!t.cat && !sys ? 'warn' : '') + '">' + hhmm(t.ts) + ' · ' + esc(lab) + '</div></div>';
}
function column(src) {
  const list = recent(src, 30);
  let h = '<div><div class="card colhead" data-col="' + src + '"><div class="row"><b class="grow">' + (src === 'card' ? '💳 Картка' : '💵 Готівка') + '</b><span class="sub">' + (src === 'cash' ? '⋯' : '') + '</span></div>' + balLines(src) + '</div>';
  if (src === 'card' && S.jars.length) {
    h += '<div class="card" style="padding:10px 12px"><div class="sub" style="margin-bottom:4px">🏺 Накопичення</div>' +
      S.jars.map(j => '<div style="padding:5px 0"><div class="sub" style="color:var(--ink);font-size:13px">' + esc(j.title) + '</div><div class="amt" style="font-size:15px">' + esc(money(j.bal, j.cur)) + '</div>' +
        (j.goal ? '<div class="bar"><i style="width:' + Math.min(100, Math.round(j.bal * 100 / j.goal)) + '%"></i></div>' : '') + '</div>').join('') + '</div>';
  }
  if (!list.length) return h + '<div class="sub" style="padding:0 4px">Поки порожньо</div></div>';
  let i = 0;
  while (i < list.length) {
    const k = dayKey(list[i].ts); let j = i;
    while (j < list.length && dayKey(list[j].ts) === k) j++;
    h += '<div class="day">' + dayLabel(list[i].ts) + '</div><div class="card" style="padding:4px 12px">' + list.slice(i, j).map(txCell).join('') + '</div>';
    i = j;
  }
  return h + '</div>';
}
function safeDay() {
  if (S.budget <= 0) return '<div class="card"><b>🛡 Безпечний день</b><div class="sub" style="margin:4px 0">Задай бюджет на місяць (₴), і я щодня показуватиму, скільки можна витратити.</div><button class="btn alt" data-act="budget">Задати бюджет</button></div>';
  const m = (totals(periodStart('month')).UAH || { exp: 0 }).exp;
  const t = (totals(periodStart('today')).UAH || { exp: 0 }).exp;
  const d = new Date(), left = new Date(d.getFullYear(), d.getMonth() + 1, 0).getDate() - d.getDate() + 1;
  const monthLeft = S.budget - (m - t), allow = monthLeft > 0 ? Math.floor(monthLeft / left) : 0, rest = allow - t;
  const bad = monthLeft <= 0 || rest < 0;
  const head = monthLeft <= 0 ? 'Бюджет вичерпано' : rest < 0 ? 'Перевитрата ' + money(-rest) : 'Ще можна ' + money(rest);
  const pct = Math.min(100, Math.round(m * 100 / S.budget));
  return '<div class="card" data-act="budget"><div class="sub">🛡 Безпечний день</div><div style="font-size:21px;font-weight:700;color:var(--' + (bad ? 'red' : 'green') + ')">' + esc(head) + '</div>' +
    '<div class="sub">Денна норма: ' + esc(money(allow)) + '</div><div class="bar"><i style="width:' + pct + '%;' + (m > S.budget ? 'background:var(--red)' : '') + '"></i></div>' +
    '<div class="sub">Витрачено ' + esc(money(m)) + ' з ' + esc(money(S.budget)) + ' · днів: ' + left + '</div></div>';
}
function renderHome() {
  const tm = totals(periodStart('month'));
  const d = new Date();
  let hero = '<div class="hero"><div>Загальний баланс</div><div class="big">' + esc(money(cardIn('UAH') + cashIn('UAH'), 'UAH')) + '</div>';
  for (const c of ['USD', 'EUR']) {
    const v = cardIn(c) + cashIn(c);
    if (v !== 0) hero += '<div style="font-size:18px;font-weight:600;opacity:1">' + esc(money(v, c)) + '</div>';
  }
  const jarLine = CURS.filter(c => S.jars.some(j => j.cur === c)).map(c => money(S.jars.filter(j => j.cur === c).reduce((a, j) => a + j.bal, 0), c)).join(' · ');
  if (jarLine) hero += '<div style="margin-top:6px">🏺 Накопичення в банках: ' + esc(jarLine) + '</div>';
  const u = tm.UAH || { exp: 0, inc: 0 };
  hero += '<div style="margin-top:6px">Витрати за місяць: ' + esc(money(u.exp)) + '</div><div>Доходи за місяць: ' + esc(money(u.inc)) + '</div>';
  for (const c of ['USD', 'EUR']) if (tm[c]) hero += '<div>У ' + (c === 'USD' ? 'доларах' : 'євро') + ': −' + esc(money(tm[c].exp, c)) + ' / +' + esc(money(tm[c].inc, c)) + '</div>';
  hero += '</div>';
  const mon = d.toLocaleString('uk-UA', { month: 'long', year: 'numeric' });
  return '<div class="row" style="margin-bottom:12px"><div class="grow"><div class="sub">' + esc(mon) + '</div><h1>Мої фінанси</h1></div><button class="round" data-act="sync">⟳</button></div>' +
    hero + safeDay() + '<div class="sub" id="status" style="margin:0 4px 10px">' + esc(S.status) + '</div>' +
    '<div class="cols">' + column('card') + column('cash') + '</div>' +
    '<div class="sub" style="padding:8px 4px">Натисни на операцію, щоб обрати категорію або позначити її як просто переказ. Натисни на «Готівка», щоб вказати суму чи зробити переказ на картку.</div>';
}
function renderReports() {
  const t = totals(periodStart(period));
  let h = '<h1>Звіти</h1><div class="seg" id="per">' + [['today', 'Сьогодні'], ['week', 'Тиждень'], ['month', 'Місяць']].map(p => '<button data-p="' + p[0] + '" class="' + (p[0] === period ? 'on' : '') + '">' + p[1] + '</button>').join('') + '</div>';
  const curs = CURS.filter(c => t[c]);
  if (!curs.length) return h + '<div class="sub">У цьому періоді операцій ще немає.</div>';
  for (const c of curs) {
    const o = t[c];
    h += '<div class="card"><b>' + (c === 'UAH' ? '₴ Гривня' : c === 'USD' ? '$ Долари' : '€ Євро') + '</b><div style="font-size:24px;font-weight:700">' + esc(money(o.exp, c)) + '</div>' +
      '<div class="sub pos">Доходи: ' + esc(money(o.inc, c)) + '</div>';
    const rows = Object.entries(o.cats).sort((a, b) => b[1] - a[1]), max = rows.length ? rows[0][1] : 1;
    for (const [cat, sum] of rows) {
      h += '<div class="row" style="margin-top:8px"><span class="grow ' + (cat ? '' : 'warn') + '">' + esc(cat ? (S.cats[cat] || '🏷') + ' ' + disp(cat) : 'Без категорії') + '</span><b>' + esc(money(sum, c)) + '  ' + Math.round(sum * 100 / (o.exp || 1)) + '%</b></div><div class="bar"><i style="width:' + Math.max(3, Math.round(sum * 100 / max)) + '%"></i></div>';
    }
    h += '</div>';
  }
  return h;
}
function renderCats() {
  const mt = (totals(periodStart('month')).UAH || { cats: {} }).cats;
  let h = '<h1>Категорії</h1><div class="sub" style="margin-bottom:8px">Це як папки: обираєш категорію для операції одним тапом.</div><div class="card list">';
  for (const c of Object.keys(S.cats).sort()) {
    h += '<div class="row" style="padding:10px 0;border-top:1px solid var(--line)"><button class="round" data-icon="' + esc(c) + '" style="font-size:22px">' + esc(S.cats[c] || '🏷') + '</button><div class="grow"><b>' + esc(disp(c)) + '</b><div class="sub">Цього місяця: ' + esc(money(mt[c] || 0)) + '</div></div><button class="round" data-delcat="' + esc(c) + '" style="font-size:16px">🗑</button></div>';
  }
  h += '</div><button class="btn" data-act="addcat">＋ Нова категорія</button><h2>Правила</h2><div class="card">';
  const rs = Object.entries(S.rules);
  h += rs.length ? rs.map(([k, v]) => '<div class="row" style="padding:6px 0"><div class="grow">«' + esc(k) + '» → ' + esc(disp(v)) + '</div><button class="round" data-delrule="' + esc(k) + '" style="font-size:16px">✕</button></div>').join('') : '<div class="sub">Правил ще немає. Вони створюються, коли обираєш категорію для операції.</div>';
  return h + '</div>';
}
function renderMore() {
  let h = '<h1>Ще</h1><div class="card"><b>Monobank</b><div class="sub" style="margin:4px 0">' + (S.token ? 'Підключено. Рахунків: ' + S.accounts.length : 'Не підключено') + '</div>' +
    '<button class="btn" data-act="sync">⟳ Оновити зараз</button><button class="btn alt" data-act="token">Змінити токен</button><button class="btn danger" data-act="disconnect">Відключити й стерти дані</button></div>';
  if (S.accounts.length) {
    h += '<h2>Картки</h2><div class="card">' + S.accounts.map(a => '<div class="row" style="padding:6px 0"><span class="grow">💳 ' + esc(a.pan || a.type) + '</span><b>' + esc(money(a.bal - a.credit, a.cur)) + '</b></div>' + (a.credit ? '<div class="sub">Кредитний ліміт: ' + esc(money(a.credit, a.cur)) + ' · використано ' + esc(money(Math.max(0, a.credit - a.bal), a.cur)) + '</div>' : '')).join('') + '</div>';
  }
  if (S.jars.length) {
    h += '<h2>Накопичення (банки)</h2><div class="card">' + S.jars.map(j => '<div class="row" style="padding:6px 0"><span class="grow">🏺 ' + esc(j.title) + '</span><b>' + esc(money(j.bal, j.cur)) + '</b></div>' + (j.goal ? '<div class="sub">Ціль: ' + esc(money(j.goal, j.cur)) + '</div>' : '')).join('') + '<div class="sub" style="margin-top:6px">Разом у банках: ' + esc(CURS.filter(c => S.jars.some(j => j.cur === c)).map(c => money(S.jars.filter(j => j.cur === c).reduce((s, j) => s + j.bal, 0), c)).join(' · ')) + '</div></div>';
  }
  h += '<h2>Налаштування</h2><div class="card"><button class="btn alt" data-act="budget">Бюджет на місяць</button><button class="btn alt" data-act="proxy">Адреса проксі (якщо Monobank не відповідає)</button>' +
    '<button class="btn alt" data-act="export">Зберегти резервну копію</button><button class="btn alt" data-act="import">Відновити з копії</button></div>' +
    '<div class="sub" style="padding:8px 4px">Дані й токен зберігаються лише на цьому телефоні, у браузері. Оновлення суми приходять, поки застосунок відкритий.</div>';
  return h;
}
function renderConnect() {
  return '<h1>Мої фінанси</h1><div class="sub" style="margin:6px 0 12px">Підключи свій Monobank: токен бачиш тільки ти, він лишається на цьому телефоні.</div>' +
    '<div class="card"><ol style="padding-left:18px;margin:0 0 6px"><li>Відкрий <b>api.monobank.ua</b></li><li>Натисни «Отримати токен» і підтверди в застосунку Monobank</li><li>Встав токен нижче</li></ol>' +
    '<input id="tok" placeholder="Токен Monobank" autocomplete="off" autocapitalize="off" spellcheck="false"><button class="btn" data-act="connect">Підключити</button>' +
    '<button class="btn alt" data-act="offline">Без банку: лише готівка</button></div><div class="sub" id="status">' + esc(S.status) + '</div>';
}
function render() {
  const app = $('#app');
  const connected = !!S.token || S.offline;
  if (!connected) { app.innerHTML = renderConnect(); return; }
  const body = tab === 'home' ? renderHome() : tab === 'reports' ? renderReports() : tab === 'cats' ? renderCats() : renderMore();
  const nav = '<nav>' + [['home', '🏠', 'Головна'], ['reports', '📊', 'Звіти'], ['cats', '🗂', 'Категорії'], ['more', '⚙️', 'Ще']].map(n => '<button data-tab="' + n[0] + '" class="' + (tab === n[0] ? 'on' : '') + '"><span>' + n[1] + '</span>' + n[2] + '</button>').join('') + '</nav>';
  app.innerHTML = body + nav + '<button class="fab" data-act="add">+</button>';
}

// ---------- дії ----------
function askBudget() {
  const v = prompt('Бюджет на місяць, ₴ (порожньо - прибрати)', S.budget ? String(S.budget / 100) : '');
  if (v === null) return;
  const m = parseAmt(v);
  S.budget = m && m > 0 ? m : 0; save(); render();
}
function download(name, text) {
  const a = document.createElement('a');
  a.href = URL.createObjectURL(new Blob([text], { type: 'application/json' }));
  a.download = name; document.body.appendChild(a); a.click(); a.remove();
}
const actions = {
  sync: () => { if (!S.token) return toast('Спершу підключи Monobank'); sync(); },
  add: cashSheet,
  budget: askBudget,
  connect: () => {
    const v = ($('#tok').value || '').trim();
    if (v.length < 20) return toast('Схоже, токен занадто короткий');
    S.token = v; S.offline = false; save(); render(); sync();
  },
  offline: () => { S.offline = true; save(); render(); },
  token: () => { const v = prompt('Новий токен Monobank'); if (v && v.trim().length >= 20) { S.token = v.trim(); save(); sync(); } },
  disconnect: () => { if (confirm('Стерти токен і всі дані з цього телефона?')) { localStorage.removeItem('ft.v1'); S = def(); tab = 'home'; render(); } },
  proxy: () => { const v = prompt('Адреса проксі (порожньо - напряму)', S.proxy || ''); if (v !== null) { S.proxy = v.trim(); save(); toast('Збережено'); } },
  addcat: () => {
    const n = (prompt('Назва категорії') || '').trim().toLowerCase(); if (!n) return;
    iconSheet('Іконка для «' + disp(n) + '»', S.cats[n] || EMOJIS[0], e => { S.cats[n] = e; save(); render(); });
  },
  export: () => download('fin-backup.json', JSON.stringify(Object.assign({}, S, { token: '' }))),
  import: () => {
    const inp = document.createElement('input'); inp.type = 'file'; inp.accept = 'application/json';
    inp.onchange = () => inp.files[0].text().then(t => { const j = JSON.parse(t); const tok = S.token; S = Object.assign(def(), j, { token: tok }); save(); render(); toast('Відновлено'); }).catch(() => toast('Не вдалося прочитати файл'));
    inp.click();
  }
};
document.addEventListener('click', e => {
  const el = e.target.closest('[data-act],[data-tab],[data-tx],[data-col],[data-p],[data-delcat],[data-delrule],[data-icon]');
  if (!el || e.target.closest('#sheet')) return;
  const d = el.dataset;
  if (d.act) actions[d.act]();
  else if (d.tab) { tab = d.tab; render(); window.scrollTo(0, 0); }
  else if (d.tx) txTap(d.tx);
  else if (d.col) { if (d.col === 'cash') cashMenu(); else toast('Баланс картки підтягується з Monobank'); }
  else if (d.p) { period = d.p; render(); }
  else if (d.delcat) { if (confirm('Видалити категорію «' + d.delcat + '»? Операції стануть без категорії.')) { delete S.cats[d.delcat]; S.tx.forEach(t => { if (t.cat === d.delcat) t.cat = ''; }); for (const k of Object.keys(S.rules)) if (S.rules[k] === d.delcat) delete S.rules[k]; save(); render(); } }
  else if (d.icon) iconSheet('Іконка для «' + disp(d.icon) + '»', S.cats[d.icon], e => { S.cats[d.icon] = e; save(); render(); });
  else if (d.delrule) { delete S.rules[d.delrule]; save(); render(); }
});
document.addEventListener('visibilitychange', () => {
  if (document.visibilityState === 'visible' && S.token && Date.now() / 1000 - S.synced > 300) sync();
});
window.addEventListener('error', e => { toast('Помилка: ' + e.message); });
if ('serviceWorker' in navigator && location.protocol.startsWith('http') && !FAST) navigator.serviceWorker.register('sw.js', { updateViaCache: 'none' }).then(r => r.update()).catch(() => {});
if ('serviceWorker' in navigator && !FAST) navigator.serviceWorker.addEventListener('controllerchange', () => { if (!window.__reloaded) { window.__reloaded = true; location.reload(); } });
render();
if (S.token) sync();
window.__app = { S: () => S, sync, render, cashIn, cardIn, totals, counted };
