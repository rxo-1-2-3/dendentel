// すごい電話帳 ブラウザ版。アプリの日報・電話帳・履歴をパソコンの画面で扱う。
// 発信・SMS・端末の電話帳の読み書きはブラウザからはできない（ここでは扱わない）。
// 保存はこのブラウザの中（localStorage）。やりとりは .sdbk / CSV / JSON で行う。

const WEB_VERSION = '1.0.0';
const STORE_KEY = 'sugoi-denwacho/web/v1';

// ---- 日報の組み立て（Android の report/DailyReport.kt と同じ） ----

const Report = (() => {
  const SECTIONS = [
    { key: 'appo', title: '【アポ📞】' },
    { key: 'contract', title: '【契約🤝】' },
    { key: 'current', title: '【現客】' },
  ];
  const SEP = '　';
  const HONORIFICS = ['様', 'さま', 'さん', '君', '殿', '御中'];
  const MIN_SLOTS = 1, MAX_SLOTS = 7;
  const STAFF_TAGS = ['立花', '成瀬', '水元', '小野田'];
  const DEFAULT_TAGS = {
    appo: ['エルメ未登録', 'エルメ登録済', ...STAFF_TAGS],
    contract: ['未入金', '入金', ...STAFF_TAGS],
    current: [
      '◯日午前中→営業〇〇が対応', '明日再度', '一週間がご多忙', '再度クロージング',
      '他者の損失を切る', '余力次第', '不在', '今週銘柄提供', '利益確約済み', ...STAFF_TAGS,
    ],
  };

  const honorific = (name) => {
    const n = (name || '').trim();
    if (!n) return '';
    return HONORIFICS.some((h) => n.endsWith(h)) ? n : n + '様';
  };
  const tagText = (t) => (t && t.label ? (t.sub && t.sub.trim() ? `${t.label}「${t.sub}」` : t.label) : '');
  const entryText = (e, slots) => [honorific(e.name), ...fitSlots(e.tags || [], slots).map(tagText)]
    .filter((s) => s && s.trim()).join(SEP);
  const fitSlots = (tags, slots) => (tags || []).slice(0, Math.min(MAX_SLOTS, Math.max(MIN_SLOTS, slots || MIN_SLOTS)));

  /** 1 日ぶんの文面。 */
  function render(header, bySection, includeEmptySections = true, slots = MAX_SLOTS) {
    let out = '';
    if (header && header.trim()) out += header.trim() + '\n';
    SECTIONS.forEach((s) => {
      const rows = (bySection[s.key] || []).filter((e) => (e.name || '').trim());
      if (!rows.length && !includeEmptySections) return;
      out += '\n' + s.title + '\n';
      rows.forEach((e) => { out += entryText(e, slots) + '\n'; });
    });
    return out.replace(/\n+$/, '') + '\n';
  }

  /** 何日かをつなげて 1 つの文面にする。 */
  function renderDays(days, includeEmptySections = true, skipEmptyDays = true, slots = MAX_SLOTS) {
    const blocks = [];
    days.forEach(([header, bySection]) => {
      const any = SECTIONS.some((s) => (bySection[s.key] || []).some((e) => (e.name || '').trim()));
      if (!any && skipEmptyDays) return;
      blocks.push(render(header, bySection, includeEmptySections, slots));
    });
    return blocks.join('\n');
  }

  return { SECTIONS, SEP, MIN_SLOTS, MAX_SLOTS, STAFF_TAGS, DEFAULT_TAGS, honorific, tagText, entryText, fitSlots, render, renderDays };
})();

// ---- 保存（このブラウザの中だけ） ----

const emptyState = () => ({
  report: {
    slots: 2,
    tags: Report.SECTIONS.flatMap((s) => Report.DEFAULT_TAGS[s.key].map((label, i) => ({ id: uid(), section: s.key, label, position: i }))),
    entries: [],
  },
  contacts: [],
  history: [],
  callbacks: [],
  imported: null,
  updatedAt: 0,
});

let state = emptyState();
let lastFile = null; // 読み込んだ .sdbk の中身（書き戻し用）

function uid() { return Date.now().toString(36) + Math.random().toString(36).slice(2, 8); }

function load() {
  try {
    const raw = localStorage.getItem(STORE_KEY);
    if (!raw) return;
    const got = JSON.parse(raw);
    state = Object.assign(emptyState(), got);
    state.report = Object.assign(emptyState().report, got.report || {});
  } catch (e) {
    console.warn('保存した内容を読めませんでした', e);
  }
}

let saveTimer = null;
function save() {
  state.updatedAt = Date.now();
  clearTimeout(saveTimer);
  saveTimer = setTimeout(() => {
    try {
      localStorage.setItem(STORE_KEY, JSON.stringify(state));
      $('#saved').textContent = '保存しました ' + hhmm(Date.now());
    } catch (e) {
      $('#saved').textContent = '保存できませんでした（容量超過かもしれません）';
    }
  }, 150);
}

// ---- 小道具 ----

const $ = (sel, root = document) => root.querySelector(sel);
const $$ = (sel, root = document) => Array.from(root.querySelectorAll(sel));
const el = (tag, props = {}, children = []) => {
  const n = document.createElement(tag);
  Object.entries(props).forEach(([k, v]) => {
    if (k === 'class') n.className = v;
    else if (k === 'text') n.textContent = v;
    else if (k === 'html') n.innerHTML = v;
    else if (k.startsWith('on')) n.addEventListener(k.slice(2), v);
    else if (k.startsWith('aria-')) n.setAttribute(k, v === true ? 'true' : v === false ? 'false' : v);
    else if (v !== null && v !== undefined && v !== false) n.setAttribute(k, v === true ? '' : v);
  });
  (Array.isArray(children) ? children : [children]).forEach((c) => { if (c) n.append(c); });
  return n;
};
const pad2 = (n) => String(n).padStart(2, '0');
const dayOf = (ms) => {
  const d = new Date(ms);
  return `${d.getFullYear()}-${pad2(d.getMonth() + 1)}-${pad2(d.getDate())}`;
};
const todayStr = () => dayOf(Date.now());
const shortDay = (day) => {
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec((day || '').trim());
  return m ? `${Number(m[2])}/${Number(m[3])}` : day || '';
};
const fullDay = (day) => {
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec((day || '').trim());
  return m ? `${m[1]}/${m[2]}/${m[3]}` : day || '';
};
const hhmm = (ms) => { const d = new Date(ms); return `${pad2(d.getHours())}:${pad2(d.getMinutes())}`; };
const stamp = (ms) => {
  if (!ms) return '';
  const d = new Date(ms);
  return `${d.getFullYear()}/${pad2(d.getMonth() + 1)}/${pad2(d.getDate())} ${pad2(d.getHours())}:${pad2(d.getMinutes())}`;
};
const esc = (s) => String(s == null ? '' : s);

function toast(message, kind = 'info') {
  const box = $('#toast');
  box.className = 'alert ' + kind;
  box.textContent = message;
  box.hidden = false;
  clearTimeout(toast.t);
  toast.t = setTimeout(() => { box.hidden = true; }, 6000);
}

// 確認・入力の画面はひとつの <dialog> を使い回すので、順番待ちにする。
// 続けて 2 回出すと、1 回目を閉じた知らせ（close）が 2 回目の答えとして届き、
// 2 回目が勝手に「やめる」になってしまうため（2026-12-19 に見つけた不具合）。
let dialogQueue = Promise.resolve();

/** 画面を 1 つずつ出す。[setup] は答えが決まったら done(値) を呼ぶ。 */
function showDialog(setup) {
  const run = dialogQueue.then(() => new Promise((resolve) => {
    const dlg = $('#dlg-ask');
    let settled = false;
    const done = (v) => {
      if (settled) return;
      settled = true;
      dlg.onclose = null;
      if (dlg.open) dlg.close();
      resolve(v);
    };
    setup(dlg, done);
    dlg.onclose = () => done(undefined);
    dlg.showModal();
  }));
  // 閉じた知らせが流れきってから次の画面を出す
  dialogQueue = run.catch(() => {}).then(() => new Promise((r) => setTimeout(r, 0)));
  return run;
}

/** はい／やめる をたずねる。confirm の代わり（リンク版では confirm が効かない）。 */
function ask(message, okLabel = 'はい') {
  return showDialog((dlg, done) => {
    $('#dlg-ask-title').textContent = '確認';
    $('#dlg-ask-message').textContent = message;
    $('#dlg-ask-input-wrap').hidden = true;
    $('#dlg-ask-ok').textContent = okLabel;
    $('#dlg-ask-ok').onclick = () => done(true);
    $('#dlg-ask-cancel').onclick = () => done(false);
  }).then((v) => v === true);
}

/** 文字を入れてもらう。prompt の代わり。やめたら null。 */
function askText(message, value = '', { password = false, okLabel = 'OK' } = {}) {
  return showDialog((dlg, done) => {
    const input = $('#dlg-ask-input');
    $('#dlg-ask-title').textContent = '入力';
    $('#dlg-ask-message').textContent = message;
    $('#dlg-ask-input-wrap').hidden = false;
    input.type = password ? 'password' : 'text';
    input.value = value;
    $('#dlg-ask-ok').textContent = okLabel;
    $('#dlg-ask-ok').onclick = () => done(input.value);
    $('#dlg-ask-cancel').onclick = () => done(null);
    input.onkeydown = (e) => { if (e.key === 'Enter') { e.preventDefault(); done(input.value); } };
    setTimeout(() => input.focus(), 30);
  }).then((v) => (v === undefined ? null : v));
}

async function copyText(text) {
  try {
    await navigator.clipboard.writeText(text);
    toast('コピーしました', 'good');
  } catch (e) {
    const ta = el('textarea', { style: 'position:fixed;opacity:0' });
    ta.value = text;
    document.body.append(ta); ta.select();
    const ok = document.execCommand && document.execCommand('copy');
    ta.remove();
    toast(ok ? 'コピーしました' : 'コピーできませんでした。文面を選んで手でコピーしてください', ok ? 'good' : 'bad');
  }
}

let saver = null, saverAsked = false;
/** リンク版（claude.ai のページ）では、保存はこの仕組みを通す。ファイル版では使わない。 */
async function getSaver() {
  if (saverAsked) return saver;
  saverAsked = true;
  try {
    saver = (window.claude && window.claude.use) ? await window.claude.use('downloads') : null;
  } catch (e) { saver = null; }
  return saver;
}

async function download(name, data, type = 'application/octet-stream') {
  const blob = data instanceof Blob ? data : new Blob([data], { type });
  const s = await getSaver();
  if (s && s.save) {
    try {
      await s.save({ filename: name, data: blob });
      toast(`保存しました：${name}`, 'good');
    } catch (e) {
      const code = e && e.code;
      if (code === 'declined') toast('保存をやめました。', 'warn');
      else if (code === 'rejected_extension') {
        toast('リンク版ではこの形式のファイルを保存できません。ダウンロードした HTML ファイル版でお使いください。', 'warn');
      } else toast(`保存できませんでした（${code || '理由不明'}）。`, 'bad');
    }
    return;
  }
  const url = URL.createObjectURL(blob);
  const a = el('a', { href: url, download: name });
  document.body.append(a); a.click(); a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 2000);
}

/** CSV に組む（Excel で開けるよう BOM を付ける）。 */
function toCsv(rows, bom = true) {
  const cell = (v) => {
    const s = v == null ? '' : String(v);
    return /[",\n\r]/.test(s) ? '"' + s.replace(/"/g, '""') + '"' : s;
  };
  return (bom ? '﻿' : '') + rows.map((r) => r.map(cell).join(',')).join('\r\n') + '\r\n';
}
const toTsv = (rows) => rows.map((r) => r.map((v) => String(v == null ? '' : v).replace(/[\t\n\r]/g, ' ')).join('\t')).join('\n');

/** CSV を読む（引用符つきに対応）。 */
function parseCsv(text) {
  const t = text.replace(/^﻿/, '');
  const rows = [];
  let row = [], cell = '', q = false;
  for (let i = 0; i < t.length; i++) {
    const c = t[i];
    if (q) {
      if (c === '"') { if (t[i + 1] === '"') { cell += '"'; i++; } else q = false; }
      else cell += c;
    } else if (c === '"') q = true;
    else if (c === ',') { row.push(cell); cell = ''; }
    else if (c === '\n' || c === '\r') {
      if (c === '\r' && t[i + 1] === '\n') i++;
      row.push(cell); rows.push(row); row = []; cell = '';
    } else cell += c;
  }
  if (cell !== '' || row.length) { row.push(cell); rows.push(row); }
  return rows.filter((r) => r.some((x) => String(x).trim() !== ''));
}

// ---- 画面の切り替え ----

const TABS = [
  ['report', '日報'],
  ['callbacks', '再コール'],
  ['contacts', '電話帳'],
  ['history', '履歴'],
  ['data', 'データ'],
  ['help', '使い方'],
];

function show(tab) {
  TABS.forEach(([id]) => {
    $('#tab-' + id).hidden = id !== tab;
    const b = $(`nav button[data-tab="${id}"]`);
    if (id === tab) b.setAttribute('aria-current', 'page'); else b.removeAttribute('aria-current');
  });
  location.hash = tab;
  const draw = { report: drawReport, callbacks: drawCallbacks, contacts: drawContacts, history: drawHistory, data: drawData, help: () => {} }[tab];
  draw();
}

// ================= 日報 =================

const reportUi = { mode: 'today', from: todayStr(), to: todayStr(), style: 'short', time: '', showEmpty: true };

function reportDays() {
  const days = Array.from(new Set(state.report.entries.map((e) => e.day))).sort();
  const t = todayStr();
  return days.filter((d) => {
    if (reportUi.mode === 'today') return d === t;
    if (reportUi.mode === 'range') return d >= reportUi.from.trim() && d <= reportUi.to.trim();
    return true;
  });
}

function reportHeader(day) {
  if (reportUi.style === 'short') return shortDay(day);
  if (reportUi.style === 'full') return fullDay(day);
  return fullDay(day) + (reportUi.time.trim() ? ' ' + reportUi.time.trim() : '');
}

function reportText() {
  const slots = state.report.slots;
  const days = reportDays().map((d) => [
    reportHeader(d),
    Object.fromEntries(Report.SECTIONS.map((s) => [
      s.key,
      state.report.entries.filter((e) => e.day === d && e.section === s.key).sort((a, b) => a.position - b.position),
    ])),
  ]);
  return Report.renderDays(days, reportUi.showEmpty, true, slots);
}

function drawReport() {
  const root = $('#report-body');
  root.textContent = '';
  const slots = Math.min(Report.MAX_SLOTS, Math.max(Report.MIN_SLOTS, state.report.slots));

  // 範囲
  const modes = [['today', '今日だけ'], ['range', '期間を決めて'], ['all', '全部']];
  root.append(el('div', { class: 'card' }, [
    el('label', { class: 'field', text: 'コピーする範囲' }),
    el('div', { class: 'row tight' }, modes.map(([k, label]) => el('button', {
      class: 'chip', 'aria-pressed': reportUi.mode === k, text: label,
      onclick: () => { reportUi.mode = k; drawReport(); },
    }))),
    reportUi.mode === 'range' ? el('div', { class: 'row', style: 'margin-top:8px' }, [
      el('div', { class: 'grow' }, [el('label', { class: 'field', text: 'はじめ' }), el('input', {
        type: 'date', value: reportUi.from, onchange: (e) => { reportUi.from = e.target.value; drawReport(); },
      })]),
      el('div', { class: 'grow' }, [el('label', { class: 'field', text: 'おわり' }), el('input', {
        type: 'date', value: reportUi.to, onchange: (e) => { reportUi.to = e.target.value; drawReport(); },
      })]),
    ]) : null,
    el('div', { class: 'row tight', style: 'margin-top:10px' }, [
      el('span', { class: 'muted', text: '日付の書き方' }),
      ...[['short', '12/15'], ['full', '2026/12/15'], ['datetime', '日時指定']].map(([k, label]) => el('button', {
        class: 'chip', 'aria-pressed': reportUi.style === k, text: label,
        onclick: () => { reportUi.style = k; drawReport(); },
      })),
    ]),
    reportUi.style === 'datetime' ? el('input', {
      style: 'margin-top:8px', placeholder: '日時の指定（例：14:00〜・午前中）', value: reportUi.time,
      oninput: (e) => { reportUi.time = e.target.value; drawPreview(); },
    }) : null,
    el('div', { class: 'row tight', style: 'margin-top:10px' }, [
      el('span', { class: 'muted', text: '1 行に出すタグ欄の数' }),
      ...Array.from({ length: Report.MAX_SLOTS }, (_, i) => i + 1).map((n) => el('button', {
        class: 'chip num', 'aria-pressed': slots === n, text: String(n),
        onclick: () => { state.report.slots = n; save(); drawReport(); },
      })),
    ]),
    el('div', { class: 'row', style: 'margin-top:10px' }, [
      el('label', { class: 'row tight', style: 'gap:6px;font-size:13px;color:var(--fg2)' }, [
        el('input', {
          type: 'checkbox', style: 'width:auto', checked: reportUi.showEmpty,
          onchange: (e) => { reportUi.showEmpty = e.target.checked; drawPreview(); },
        }),
        el('span', { text: '空の区分も出す' }),
      ]),
      el('button', { class: 'btn small', text: '履歴から入れる', onclick: importFromHistory }),
    ]),
  ]));

  // 区分ごとの行
  Report.SECTIONS.forEach((section) => {
    const rows = state.report.entries.filter((e) => e.section === section.key)
      .sort((a, b) => (a.day === b.day ? a.position - b.position : a.day < b.day ? -1 : 1));
    const box = el('div', { class: 'card' });
    box.append(el('h3', { text: `${section.title}（${rows.filter((r) => (r.name || '').trim()).length} 件）`, style: 'margin-top:0' }));
    if (!rows.length) box.append(el('p', { class: 'empty', text: 'まだ行がありません。' }));
    rows.forEach((row) => box.append(reportRow(row, section, slots)));
    box.append(el('button', {
      class: 'btn small', text: '＋ 行を足す',
      onclick: () => {
        state.report.entries.push({ id: uid(), day: todayStr(), section: section.key, name: '', tags: [], position: rows.length });
        save(); drawReport();
      },
    }));
    root.append(box);
  });

  // タグの管理
  const tagBox = el('div', { class: 'card' }, [el('h3', { text: 'タグを消す（行は消えません）', style: 'margin-top:0' })]);
  Report.SECTIONS.forEach((s) => {
    const list = state.report.tags.filter((t) => t.section === s.key);
    if (!list.length) return;
    tagBox.append(el('div', { class: 'muted', text: s.title }));
    tagBox.append(el('div', { class: 'row tight', style: 'margin-bottom:8px' }, list.map((t) => el('button', {
      class: 'btn small', text: '－' + t.label,
      onclick: () => { state.report.tags = state.report.tags.filter((x) => x.id !== t.id); save(); drawReport(); },
    }))));
  });
  tagBox.append(el('button', {
    class: 'btn small', text: '初期のタグに戻す',
    onclick: async () => {
      if (!await ask('タグの一覧を初期の状態に戻します。行はそのまま残ります。よろしいですか？')) return;
      state.report.tags = emptyState().report.tags; save(); drawReport();
    },
  }));
  root.append(tagBox);

  drawPreview();
}

function reportRow(row, section, slots) {
  const tags = row.tags || [];
  const box = el('div', { class: 'card', style: 'margin-bottom:8px' });
  box.append(el('div', { class: 'row' }, [
    el('span', { class: 'daytag' + (row.day === todayStr() ? ' today' : ''), text: row.day === todayStr() ? '今日' : shortDay(row.day) }),
    el('input', {
      class: 'grow', placeholder: 'お名前', value: row.name || '',
      oninput: (e) => { row.name = e.target.value; save(); updateLine(box, row, slots); drawPreview(); },
    }),
    el('button', {
      class: 'btn small danger', text: '削除',
      onclick: () => { state.report.entries = state.report.entries.filter((x) => x.id !== row.id); save(); drawReport(); },
    }),
  ]));
  box.append(el('div', { class: 'row tight', style: 'margin-top:8px' }, Array.from({ length: slots }, (_, i) => {
    const t = tags[i];
    return el('button', {
      class: 'slot ' + (t ? 'filled' : 'empty'), text: t ? Report.tagText(t) : '「　」',
      onclick: () => openTagPicker(row, section, i, slots, box),
    });
  })));
  const line = el('p', { class: 'line' });
  box.append(line);
  updateLine(box, row, slots);
  return box;
}

function updateLine(box, row, slots) {
  const line = $('.line', box);
  if (!line) return;
  line.textContent = (row.name || '').trim() ? Report.entryText(row, slots) : '';
}

function openTagPicker(row, section, index, slots, box) {
  const dlg = $('#dlg-tag');
  const tags = row.tags || (row.tags = []);
  const cur = tags[index] || { label: '', sub: '' };
  let label = cur.label || '';
  let sub = cur.sub || '';

  const body = $('#dlg-tag-body');
  body.textContent = '';
  $('#dlg-tag-title').textContent = `${index + 1} つ目のタグ`;

  const chips = el('div', { class: 'row tight' });
  const paint = () => {
    chips.textContent = '';
    state.report.tags.filter((t) => t.section === section.key).forEach((t) => {
      chips.append(el('button', {
        class: 'chip', 'aria-pressed': label === t.label, text: t.label,
        onclick: () => { label = t.label; paint(); },
      }));
    });
    chips.append(el('button', {
      class: 'btn small', text: '＋ タグを作る',
      onclick: async () => {
        const name = await askText('新しいタグの文字');
        if (!name || !name.trim()) return;
        state.report.tags.push({ id: uid(), section: section.key, label: name.trim(), position: state.report.tags.length });
        label = name.trim();
        save(); paint();
      },
    }));
  };
  paint();
  body.append(chips);
  body.append(el('label', { class: 'field', style: 'margin-top:10px', text: '中に入れる言葉（任意）→ タグ「ここ」' }));
  body.append(el('input', { value: sub, oninput: (e) => { sub = e.target.value; } }));

  const close = () => dlg.close();
  $('#dlg-tag-ok').onclick = () => {
    while (tags.length <= index) tags.push({ label: '', sub: '' });
    tags[index] = { label: label.trim(), sub: sub.trim() };
    row.tags = tags.filter((t) => t.label);
    save(); close(); drawReport();
  };
  $('#dlg-tag-clear').onclick = () => {
    if (index < tags.length) tags.splice(index, 1);
    row.tags = tags.filter((t) => t.label);
    save(); close(); drawReport();
  };
  $('#dlg-tag-cancel').onclick = close;
  dlg.showModal();
}

/** 履歴（結果）から日報の行を作る。消すまで残す方針に合わせ、同じ区分・同じ名前は足さない。 */
function importFromHistory() {
  const day = todayStr();
  const APPO = ['アポ成立', 'アポイント', 'APPOINTMENT'];
  const CONTRACT = ['契約者', 'CONTRACTED'];
  const ANSWERED = ['通話', '応答', 'ANSWERED', '興味なし', '再度TEL', 'CALLBACK', '株やめた', '資金無し', '番号違い', '途中切断', '要注意'];
  const have = new Set(state.report.entries.map((e) => e.section + '/' + (e.name || '').trim()));
  let added = 0;
  state.history
    .filter((h) => (h.day || (h.at ? dayOf(h.at) : '')) === day)
    .forEach((h) => {
      const name = (h.name || '').trim();
      if (!name) return;
      const r = String(h.result || '');
      let section = null;
      if (APPO.some((x) => r.includes(x))) section = 'appo';
      else if (CONTRACT.some((x) => r.includes(x))) section = 'contract';
      else if (ANSWERED.some((x) => r.includes(x))) section = 'current';
      if (!section) return;
      const key = section + '/' + name;
      if (have.has(key)) return;
      have.add(key);
      const pos = state.report.entries.filter((e) => e.section === section).length;
      state.report.entries.push({ id: uid(), day, section, name, tags: [], position: pos });
      added++;
    });
  save();
  drawReport();
  toast(added ? `${added} 件入れました。` : '足せる相手がいませんでした（今日の履歴に、相手と話せた結果がありません）。', added ? 'good' : 'warn');
}

function drawPreview() {
  const text = reportText();
  $('#report-preview').textContent = text.trim() ? text : '（この範囲に行がありません）';
  const n = reportDays().length;
  const label = { today: '今日だけ', range: '期間を決めて', all: '全部' }[reportUi.mode];
  $('#report-preview-title').textContent = `コピーする文面（${label}・${n} 日分）`;
  $('#report-copy').disabled = !text.trim();
}

// ================= 再コール予約（D-061） =================

const CB_OPEN = ['PENDING', 'NOTIFIED'];
const CB_LABEL = {
  PENDING: '予約中', NOTIFIED: 'お知らせ済み（未対応）', DONE: '対応済み', CANCELLED: '取り消し', STOPPED: '期限切れ',
};
/** 予定から 24 時間でお知らせを止める（アプリの CallbackPolicy.STALE_MS と同じ）。 */
const CB_STALE_MS = 24 * 60 * 60 * 1000;
const cbOpen = () => (state.callbacks || []).filter((c) => CB_OPEN.includes(c.status)).sort((a, b) => a.at - b.at);

function drawCallbacks() {
  const root = $('#callbacks-body');
  root.textContent = '';
  const now = Date.now();
  const open = cbOpen();
  const closed = (state.callbacks || []).filter((c) => !CB_OPEN.includes(c.status)).sort((a, b) => b.at - a.at).slice(0, 20);

  root.append(el('div', { class: 'card' }, [
    el('div', { class: 'row' }, [
      el('button', { class: 'btn', text: '＋ 予約を足す', onclick: () => editCallback(null) }),
      el('button', { class: 'btn small', text: 'CSV で書き出す', onclick: exportCallbacksCsv }),
    ]),
    el('p', {
      class: 'muted', style: 'margin:8px 0 0',
      text: `まだ片付いていない予約 ${open.length} 件。この画面はお知らせを出しません（お知らせは端末アプリの役目です）。`
        + '端末に反映するには「データ」タブで .sdbk に書き戻してください。',
    }),
  ]));

  if (!open.length) {
    root.append(el('p', { class: 'empty', text: 'まだ予約がありません。「＋ 予約を足す」か、「データ」タブでアプリのバックアップを読み込んでください。' }));
  }

  open.forEach((c) => {
    const late = c.at <= now;
    const stale = now - c.at >= CB_STALE_MS;
    root.append(el('div', { class: 'card' }, [
      el('div', { class: 'row' }, [
        el('span', {
          class: 'tag', style: late ? 'border-color:var(--accent);color:var(--accent)' : '',
          text: stale ? '期限切れになります' : late ? '時間です' : '予約中',
        }),
        el('strong', { text: callbackWhen(c.at) }),
        c.snoozeCount ? el('span', { class: 'muted', text: `あと回し ${c.snoozeCount} 回` }) : null,
      ]),
      el('div', { style: 'margin:4px 0' }, [
        el('div', { text: c.name || '（名前なし）' }),
        el('div', { class: 'muted', text: c.number || '（電話番号なし）' }),
        c.note ? el('div', { class: 'muted', text: '覚え書き：' + c.note }) : null,
      ]),
      el('div', { class: 'row tight' }, [
        c.number ? el('a', { class: 'btn small', href: 'tel:' + c.number.replace(/[^0-9+]/g, ''), text: '電話をかける' }) : null,
        el('button', { class: 'btn small', text: '15 分後', onclick: () => snoozeCallback(c, 15) }),
        el('button', { class: 'btn small', text: '1 時間後', onclick: () => snoozeCallback(c, 60) }),
        el('button', { class: 'btn small', text: '対応済み', onclick: () => closeCallback(c, 'DONE') }),
        el('button', { class: 'btn small', text: '直す', onclick: () => editCallback(c) }),
        el('button', { class: 'btn small danger', text: '取り消し', onclick: () => closeCallback(c, 'CANCELLED') }),
      ]),
    ]));
  });

  if (closed.length) {
    const t = el('table');
    t.append(el('thead', {}, el('tr', {}, ['予定', '相手', '状態', ''].map((h) => el('th', { text: h })))));
    t.append(el('tbody', {}, closed.map((c) => el('tr', {}, [
      el('td', { text: callbackWhen(c.at) }),
      el('td', { text: c.name || '' }),
      el('td', { text: CB_LABEL[c.status] || c.status }),
      el('td', {}, el('button', { class: 'btn small', text: '戻す', onclick: () => { c.status = 'PENDING'; save(); drawCallbacks(); } })),
    ]))));
    root.append(el('div', { class: 'card scroll' }, [el('h3', { text: '片付いた予約', style: 'margin-top:0' }), t]));
  }
}

const callbackWhen = (at) => {
  if (!at) return '';
  const d = new Date(at);
  const week = ['日', '月', '火', '水', '木', '金', '土'][d.getDay()];
  return `${d.getMonth() + 1}/${d.getDate()}（${week}） ${pad2(d.getHours())}:${pad2(d.getMinutes())}`;
};

/** input[type=datetime-local] に入れる形。 */
const toLocalInput = (at) => {
  const d = new Date(at);
  return `${d.getFullYear()}-${pad2(d.getMonth() + 1)}-${pad2(d.getDate())}T${pad2(d.getHours())}:${pad2(d.getMinutes())}`;
};

function editCallback(c) {
  const isNew = !c;
  const v = Object.assign(
    { id: uid(), name: '', number: '', at: Date.now() + 60 * 60 * 1000, note: '', status: 'PENDING', snoozeCount: 0 },
    c || {},
  );
  const dlg = $('#dlg-contact');
  $('#dlg-contact-title').textContent = isNew ? '再コール予約を足す' : '再コール予約を直す';
  const body = $('#dlg-contact-body');
  body.textContent = '';
  const field = (label, input) => body.append(el('div', { style: 'margin-bottom:8px' }, [el('label', { class: 'field', text: label }), input]));
  field('お名前', el('input', { value: v.name, oninput: (e) => { v.name = e.target.value; } }));
  field('電話番号', el('input', { type: 'tel', value: v.number, oninput: (e) => { v.number = e.target.value; } }));
  field('かけ直す日時', el('input', {
    type: 'datetime-local', value: toLocalInput(v.at),
    oninput: (e) => { const t = Date.parse(e.target.value); if (!Number.isNaN(t)) v.at = t; },
  }));
  body.append(el('div', { class: 'row tight', style: 'margin-bottom:8px' }, [60, 180, 1440, 4320].map((m) => el('button', {
    class: 'btn small', text: { 60: '1 時間後', 180: '3 時間後', 1440: '明日の同じ時刻', 4320: '3 日後' }[m],
    onclick: () => {
      v.at = Date.now() + m * 60000;
      $('#dlg-contact-body input[type=datetime-local]').value = toLocalInput(v.at);
    },
  }))));
  field('覚え書き（任意）', el('textarea', { oninput: (e) => { v.note = e.target.value; } }, v.note || ''));

  $('#dlg-contact-ok').onclick = () => {
    if (!v.name.trim() && !v.number.trim()) { toast('お名前か電話番号を入れてください。', 'warn'); return; }
    state.callbacks = state.callbacks || [];
    if (isNew) state.callbacks.push(v);
    else Object.assign(c, v);
    save(); dlg.close(); drawCallbacks();
  };
  $('#dlg-contact-del').hidden = isNew;
  $('#dlg-contact-del').onclick = async () => {
    if (!await ask('この予約を消します。よろしいですか？')) return;
    state.callbacks = state.callbacks.filter((x) => x.id !== v.id);
    save(); dlg.close(); drawCallbacks();
  };
  $('#dlg-contact-cancel').onclick = () => dlg.close();
  dlg.showModal();
}

function snoozeCallback(c, minutes) {
  c.at = Date.now() + minutes * 60000;
  c.status = 'PENDING';
  c.snoozeCount = (c.snoozeCount || 0) + 1;
  save();
  drawCallbacks();
}

function closeCallback(c, status) {
  c.status = status;
  c.doneAt = Date.now();
  save();
  drawCallbacks();
}

function exportCallbacksCsv() {
  const rows = [['予定', '相手', '電話番号', '状態', 'あと回し', '覚え書き']];
  (state.callbacks || []).forEach((c) => rows.push([callbackWhen(c.at), c.name, c.number, CB_LABEL[c.status] || c.status, c.snoozeCount || 0, c.note]));
  download(`sugoi-denwacho-callbacks-${todayStr()}.csv`, toCsv(rows), 'text/csv');
}

// ================= 電話帳 =================

const contactsUi = { q: '', consent: 'all' };
const CONSENT = [['ALLOWED', '連絡許可あり'], ['UNKNOWN', '未確認'], ['DENIED', '拒否・連絡停止']];
const consentLabel = (v) => (CONSENT.find(([k]) => k === v) || [, v || '未確認'])[1];

function filteredContacts() {
  const q = contactsUi.q.trim().toLowerCase();
  return state.contacts.filter((c) => {
    if (contactsUi.consent !== 'all' && (c.consent || 'UNKNOWN') !== contactsUi.consent) return false;
    if (!q) return true;
    return [c.name, c.furigana, c.phone, c.company, c.memo, (c.tags || []).join(' ')]
      .some((v) => String(v || '').toLowerCase().includes(q));
  });
}

function drawContacts() {
  const root = $('#contacts-body');
  root.textContent = '';
  const list = filteredContacts();

  root.append(el('div', { class: 'card' }, [
    el('div', { class: 'row' }, [
      el('input', { class: 'grow', placeholder: '名前・番号・会社・タグ・メモで探す', value: contactsUi.q, oninput: (e) => { contactsUi.q = e.target.value; drawContacts(); } }),
      el('select', {
        style: 'width:auto', onchange: (e) => { contactsUi.consent = e.target.value; drawContacts(); },
      }, [el('option', { value: 'all', text: 'すべて', selected: contactsUi.consent === 'all' }),
        ...CONSENT.map(([k, label]) => el('option', { value: k, text: label, selected: contactsUi.consent === k }))]),
      el('button', { class: 'btn', text: '＋ 追加', onclick: () => editContact(null) }),
    ]),
    el('p', { class: 'muted', style: 'margin:8px 0 0', text: `${list.length} 件 / 全 ${state.contacts.length} 件。自動発信の対象になるのは「連絡許可あり」だけです（アプリ側の決まり）。` }),
  ]));

  if (!list.length) {
    root.append(el('p', { class: 'empty', text: 'まだ連絡先がありません。「データ」タブでバックアップか CSV を読み込むか、「＋ 追加」で入れてください。' }));
    return;
  }

  const table = el('table');
  table.append(el('thead', {}, el('tr', {}, ['名前', '電話番号', '会社', '連絡許可', 'タグ・メモ', ''].map((h) => el('th', { text: h })))));
  const tb = el('tbody');
  list.slice(0, 500).forEach((c) => {
    tb.append(el('tr', {}, [
      el('td', {}, [el('div', { text: c.name || '（名前なし）' }), c.furigana ? el('div', { class: 'muted', text: c.furigana }) : null]),
      el('td', { text: c.phone || '' }),
      el('td', { text: c.company || '' }),
      el('td', { text: consentLabel(c.consent) }),
      el('td', {}, [
        ...(c.tags || []).map((t) => el('span', { class: 'tag', text: t })),
        c.memo ? el('div', { class: 'muted', text: c.memo }) : null,
      ]),
      el('td', {}, el('button', { class: 'btn small', text: '直す', onclick: () => editContact(c) })),
    ]));
  });
  table.append(tb);
  root.append(el('div', { class: 'card scroll' }, table));
  if (list.length > 500) root.append(el('p', { class: 'muted', text: `多いので先頭 500 件だけ出しています（全 ${list.length} 件）。絞り込んでください。` }));

  root.append(el('div', { class: 'row' }, [
    el('button', { class: 'btn small', text: 'CSV で書き出す', onclick: exportContactsCsv }),
    el('button', { class: 'btn small', text: 'CSV を読み込む', onclick: () => $('#file-csv').click() }),
  ]));
}

function editContact(c) {
  const isNew = !c;
  const v = Object.assign({ id: uid(), name: '', furigana: '', phone: '', company: '', consent: 'UNKNOWN', group: '', tags: [], memo: '' }, c || {});
  const dlg = $('#dlg-contact');
  $('#dlg-contact-title').textContent = isNew ? '連絡先を足す' : '連絡先を直す';
  const body = $('#dlg-contact-body');
  body.textContent = '';
  const f = (key, label, type = 'text') => {
    const input = el('input', { type, value: v[key] || '', oninput: (e) => { v[key] = e.target.value; } });
    body.append(el('div', { style: 'margin-bottom:8px' }, [el('label', { class: 'field', text: label }), input]));
  };
  f('name', 'お名前');
  f('furigana', 'フリガナ');
  f('phone', '電話番号', 'tel');
  f('company', '会社');
  body.append(el('div', { style: 'margin-bottom:8px' }, [
    el('label', { class: 'field', text: '連絡許可' }),
    el('select', { onchange: (e) => { v.consent = e.target.value; } },
      CONSENT.map(([k, label]) => el('option', { value: k, text: label, selected: (v.consent || 'UNKNOWN') === k }))),
  ]));
  body.append(el('div', { style: 'margin-bottom:8px' }, [
    el('label', { class: 'field', text: 'タグ（読点かカンマ区切り）' }),
    el('input', { value: (v.tags || []).join('、'), oninput: (e) => { v.tags = e.target.value.split(/[、,]/).map((s) => s.trim()).filter(Boolean); } }),
  ]));
  body.append(el('div', {}, [el('label', { class: 'field', text: 'メモ' }), el('textarea', { oninput: (e) => { v.memo = e.target.value; } }, v.memo || '')]));

  $('#dlg-contact-ok').onclick = () => {
    if (isNew) state.contacts.push(v);
    else Object.assign(c, v);
    save(); dlg.close(); drawContacts();
  };
  $('#dlg-contact-del').hidden = isNew;
  $('#dlg-contact-del').onclick = async () => {
    if (!await ask('この連絡先を消します。よろしいですか？')) return;
    state.contacts = state.contacts.filter((x) => x.id !== v.id);
    save(); dlg.close(); drawContacts();
  };
  $('#dlg-contact-cancel').onclick = () => dlg.close();
  dlg.showModal();
}

function exportContactsCsv() {
  const rows = [['名前', 'フリガナ', '電話番号', '会社', '連絡許可', 'グループ', 'タグ', 'メモ']];
  filteredContacts().forEach((c) => rows.push([c.name, c.furigana, c.phone, c.company, consentLabel(c.consent), c.group, (c.tags || []).join('、'), c.memo]));
  download(`sugoi-denwacho-contacts-${todayStr()}.csv`, toCsv(rows), 'text/csv');
  toast(`${rows.length - 1} 件を書き出しました。`, 'good');
}

async function importContactsCsv(file) {
  const rows = parseCsv(await file.text());
  if (!rows.length) { toast('読める行がありませんでした。', 'bad'); return; }
  const head = rows[0].map((h) => String(h).trim());
  const find = (...names) => head.findIndex((h) => names.some((n) => h.includes(n)));
  const iName = find('名前', '氏名', 'name');
  const iPhone = find('電話', 'TEL', 'tel', '携帯', '連絡先');
  const hasHeader = iName >= 0 || iPhone >= 0;
  const idx = {
    name: hasHeader && iName >= 0 ? iName : 0,
    phone: hasHeader && iPhone >= 0 ? iPhone : 1,
    company: hasHeader ? find('会社', '法人', 'company') : 2,
    furigana: hasHeader ? find('フリガナ', 'ふりがな', 'カナ') : -1,
    memo: hasHeader ? find('メモ', '備考') : -1,
    tags: hasHeader ? find('タグ') : -1,
  };
  const body = hasHeader ? rows.slice(1) : rows;
  const before = state.contacts.length;
  const seen = new Set(state.contacts.map((c) => (c.phone || '').replace(/\D/g, '')));
  let added = 0, skipped = 0;
  body.forEach((r) => {
    const name = String(r[idx.name] || '').trim();
    const phone = String(r[idx.phone] || '').trim();
    if (!name && !phone) return;
    const digits = phone.replace(/\D/g, '');
    if (digits && seen.has(digits)) { skipped++; return; }
    if (digits) seen.add(digits);
    state.contacts.push({
      id: uid(), name, phone, furigana: idx.furigana >= 0 ? String(r[idx.furigana] || '') : '',
      company: idx.company >= 0 ? String(r[idx.company] || '') : '',
      consent: 'UNKNOWN', group: '',
      tags: idx.tags >= 0 ? String(r[idx.tags] || '').split(/[、,]/).map((s) => s.trim()).filter(Boolean) : [],
      memo: idx.memo >= 0 ? String(r[idx.memo] || '') : '',
    });
    added++;
  });
  save(); drawContacts();
  toast(`${added} 件を入れました（同じ番号で飛ばしたのが ${skipped} 件、合計 ${before} → ${state.contacts.length} 件）。連絡許可は「未確認」です。`, 'good');
}

// ================= 履歴 =================

function drawHistory() {
  const root = $('#history-body');
  root.textContent = '';
  const list = state.history.slice().sort((a, b) => (b.at || 0) - (a.at || 0));

  // 日ごとの件数
  const byDay = {};
  list.forEach((h) => {
    const d = h.day || (h.at ? dayOf(h.at) : '');
    if (!d) return;
    byDay[d] = byDay[d] || { total: 0, answered: 0, appo: 0 };
    byDay[d].total++;
    const r = String(h.result || '');
    if (r.includes('アポ')) byDay[d].appo++;
    if (!/不在|話中|圏外|使われて|PENDING|未/.test(r)) byDay[d].answered++;
  });
  const days = Object.keys(byDay).sort().reverse().slice(0, 14);
  if (days.length) {
    const t = el('table');
    t.append(el('thead', {}, el('tr', {}, ['日', '件数', 'つながった', 'アポ'].map((h, i) => el('th', { class: i ? 'num' : '', text: h })))));
    t.append(el('tbody', {}, days.map((d) => el('tr', {}, [
      el('td', { text: shortDay(d) }),
      el('td', { class: 'num', text: String(byDay[d].total) }),
      el('td', { class: 'num', text: String(byDay[d].answered) }),
      el('td', { class: 'num', text: String(byDay[d].appo) }),
    ]))));
    root.append(el('div', { class: 'card scroll' }, [el('h3', { text: '日ごとの件数（直近 14 日）', style: 'margin-top:0' }), t]));
  }

  if (!list.length) {
    root.append(el('p', { class: 'empty', text: 'まだ記録がありません。「データ」タブでバックアップを読み込むと、アプリの架電履歴がここに出ます。' }));
    return;
  }

  const table = el('table');
  table.append(el('thead', {}, el('tr', {}, ['日時', '相手', '番号', '結果', 'メモ'].map((h) => el('th', { text: h })))));
  table.append(el('tbody', {}, list.slice(0, 500).map((h) => el('tr', {}, [
    el('td', { text: h.at ? stamp(h.at) : h.day || '' }),
    el('td', { text: h.name || '' }),
    el('td', { text: h.phone || '' }),
    el('td', { text: h.result || '' }),
    el('td', { text: h.memo || '' }),
  ]))));
  root.append(el('div', { class: 'card scroll' }, table));
  if (list.length > 500) root.append(el('p', { class: 'muted', text: `先頭 500 件だけ出しています（全 ${list.length} 件）。` }));
  root.append(el('div', { class: 'row' }, [
    el('button', {
      class: 'btn small', text: 'CSV で書き出す',
      onclick: () => {
        const rows = [['日時', '相手', '番号', '結果', 'メモ']];
        list.forEach((h) => rows.push([h.at ? stamp(h.at) : h.day || '', h.name, h.phone, h.result, h.memo]));
        download(`sugoi-denwacho-history-${todayStr()}.csv`, toCsv(rows), 'text/csv');
      },
    }),
    el('button', {
      class: 'btn small danger', text: '履歴を全部消す',
      onclick: async () => {
        if (!await ask('ブラウザに持っている履歴を全部消します。アプリ側は消えません。')) return;
        state.history = []; save(); drawHistory();
      },
    }),
  ]));
}

// ================= データ =================

function drawData() {
  const info = $('#sdbk-info');
  info.textContent = '';
  if (!lastFile) {
    info.append(el('p', { class: 'empty', text: 'まだバックアップを読み込んでいません。' }));
  } else {
    const m = lastFile.manifest;
    const t = el('table');
    t.append(el('thead', {}, el('tr', {}, ['表', '行数'].map((h, i) => el('th', { class: i ? 'num' : '', text: h })))));
    t.append(el('tbody', {}, m.tables.map((x) => el('tr', {}, [
      el('td', { text: x.name }),
      el('td', { class: 'num', text: x.rows.toLocaleString('ja-JP') }),
    ]))));
    info.append(el('p', { class: 'muted', text: `作成：${stamp(m.createdAt)}／アプリ ${m.appVersionName}（${m.appVersionCode}）／DB v${m.dbVersion}／設定 ${m.settingsCount} 件／端末の電話帳 ${m.deviceContacts} 人${lastFile.encrypted ? '／パスワード付き' : ''}` }));
    info.append(el('div', { class: 'scroll' }, t));
    info.append(el('div', { class: 'row', style: 'margin-top:10px' }, [
      el('button', { class: 'btn small', text: '日報・電話帳・履歴に取り込む', onclick: () => { adoptBackup(); } }),
      el('button', { class: 'btn small', text: '表を CSV で書き出す', onclick: exportTablesCsv }),
      el('button', { class: 'btn small', text: '.sdbk として書き戻す', onclick: () => writeBackup(false) }),
      el('button', { class: 'btn small', text: 'パスワードを付けて書き戻す', onclick: () => writeBackup(true) }),
    ]));
  }
  $('#web-stats').textContent =
    `日報 ${state.report.entries.length} 行・タグ ${state.report.tags.length} 個／連絡先 ${state.contacts.length} 件`
    + `／履歴 ${state.history.length} 件／再コール予約 ${(state.callbacks || []).length} 件`;
}

async function readBackupFile(file) {
  const bytes = new Uint8Array(await file.arrayBuffer());
  let peek;
  try { peek = SDBK.peek(bytes); } catch (e) { toast(e.message, 'bad'); return; }
  let password = null;
  if (peek.encrypted) {
    password = await askText('このファイルにはパスワードが付いています。保存したときのパスワードを入れてください。', '', { password: true });
    if (password === null) return;
  }
  toast('読み込んでいます…（大きいファイルは少しかかります）', 'info');
  try {
    lastFile = await SDBK.read(bytes, password);
    lastFile.password = password;
    lastFile.fileName = file.name;
    const rows = lastFile.manifest.tables.reduce((a, t) => a + t.rows, 0);
    toast(`読み込みました：${lastFile.manifest.tables.length} 表・${rows.toLocaleString('ja-JP')} 行。`, 'good');
  } catch (e) {
    lastFile = null;
    toast(e && e.message ? e.message : '読み込めませんでした。', 'bad');
  }
  drawData();
}

/** 読み込んだ表から、ブラウザ側の日報・電話帳・履歴を作り直す。 */
async function adoptBackup() {
  if (!lastFile) return;
  if (!await ask('いま画面に持っている日報・電話帳・履歴を、読み込んだバックアップの中身に置き換えます。よろしいですか？')) return;
  const T = lastFile.tables;
  const pick = (table) => {
    const t = T[table];
    if (!t) return [];
    return t.rows.map((row) => Object.fromEntries(t.columns.map((c, i) => [c, row[i]])));
  };

  // 日報
  const entries = pick('report_entries');
  const tags = pick('report_tags');
  if (entries.length || tags.length) {
    const TAG_SEP = '\u0001', SUB_SEP = '\u0002';
    state.report.entries = entries.map((r) => ({
      id: uid(), day: String(r.day || todayStr()), section: String(r.section || 'appo'),
      name: String(r.name || ''), position: Number(r.position || 0),
      tags: String(r.tags || '').split(TAG_SEP).filter(Boolean).map((part) => {
        const [label, sub] = part.split(SUB_SEP);
        return { label: label || '', sub: sub || '' };
      }),
    }));
    if (tags.length) {
      state.report.tags = tags.map((r) => ({ id: uid(), section: String(r.section || 'appo'), label: String(r.label || ''), position: Number(r.position || 0) }));
    }
  }
  if (lastFile.settings && typeof lastFile.settings.reportTagSlots === 'number') {
    state.report.slots = Math.min(7, Math.max(1, lastFile.settings.reportTagSlots));
  }

  // 電話帳（アプリ内の連絡先＋付加情報）
  const meta = {};
  pick('contact_meta').forEach((r) => { meta[String(r.contactId)] = r; });
  state.contacts = pick('app_contacts').map((r) => {
    const m = meta['-' + r.id] || meta[String(r.id)] || {};
    return {
      id: uid(), name: String(r.name || ''), furigana: String(r.furigana || m.furigana || ''),
      phone: String(r.phones || '').split('\n')[0] || '', company: String(r.company || ''),
      consent: String(m.consent || 'UNKNOWN'), group: '',
      tags: String(m.tags || '').split(/[,、\u0001]/).map((s) => s.trim()).filter(Boolean),
      memo: String(r.memo || m.memo || ''),
    };
  });

  // 再コール予約（D-061・v0.9.25 以降のバックアップにだけ入っている）
  state.callbacks = pick('callbacks').map((r) => ({
    id: uid(), name: String(r.name || ''), number: String(r.number || ''),
    at: Number(r.scheduledAt || 0), note: String(r.note || ''),
    status: String(r.status || 'PENDING'), snoozeCount: Number(r.snoozeCount || 0),
    doneAt: r.doneAt == null ? null : Number(r.doneAt),
  }));

  // 履歴
  state.history = pick('call_events').map((r) => ({
    id: uid(), at: Number(r.startedAt || 0), name: String(r.contactName || ''), phone: String(r.number || ''),
    result: String(r.result || ''), memo: String(r.memo || ''),
    day: r.startedAt ? dayOf(Number(r.startedAt)) : '',
  }));

  save();
  toast(
    `取り込みました：日報 ${state.report.entries.length} 行・連絡先 ${state.contacts.length} 件・履歴 ${state.history.length} 件`
      + `・再コール予約 ${state.callbacks.length} 件。`,
    'good',
  );
  drawData();
}

function exportTablesCsv() {
  if (!lastFile) return;
  const parts = [];
  Object.values(lastFile.tables).forEach((t) => {
    parts.push(`# ${t.name}（${t.rows.length} 行）`);
    parts.push(toCsv([t.columns, ...t.rows.map((r) => r.map((v) => (v instanceof Uint8Array ? `[${v.length} バイト]` : v)))], false));
  });
  download(`sugoi-denwacho-tables-${todayStr()}.csv`, '﻿' + parts.join('\r\n'), 'text/csv');
  toast('表を CSV にまとめて書き出しました。', 'good');
}

/** 読み込んだ表に、ブラウザ側で直した日報を反映して .sdbk に書き戻す。 */
async function writeBackup(withPassword) {
  if (!lastFile) return;
  let password = null;
  if (withPassword) {
    password = await askText('付けるパスワードを決めてください（戻すときに要ります）。', '', { password: true });
    if (!password) return;
  }
  const useReport = !!lastFile.tables.report_entries
    && await ask('この画面で直した日報を、書き戻すファイルに反映しますか？\n\n「はい」＝反映する／「やめる」＝読み込んだときのまま', 'はい');
  const useCallbacks = !!lastFile.tables.callbacks
    && await ask('この画面で直した再コール予約も反映しますか？\n\n「はい」＝反映する／「やめる」＝読み込んだときのまま', 'はい');
  const data = {
    manifest: Object.assign({}, lastFile.manifest, { createdAt: Date.now() }),
    device: lastFile.device,
    tables: lastFile.tables,
    settings: lastFile.settings,
    settingTypes: lastFile.settingTypes,
  };
  if (useReport) {
    const TAG_SEP = '\u0001', SUB_SEP = '\u0002';
    const t = lastFile.tables.report_entries;
    const col = (name) => t.columns.indexOf(name);
    data.tables = Object.assign({}, lastFile.tables, {
      report_entries: Object.assign({}, t, {
        rows: state.report.entries.map((e, i) => {
          const row = new Array(t.columns.length).fill(null);
          const set = (name, v) => { const c = col(name); if (c >= 0) row[c] = v; };
          set('id', i + 1);
          set('day', e.day);
          set('section', e.section);
          set('name', e.name || '');
          set('tags', (e.tags || []).filter((x) => x.label).map((x) => x.label + (x.sub ? SUB_SEP + x.sub : '')).join(TAG_SEP));
          set('position', Number(e.position || 0));
          set('updatedAt', Date.now());
          return row;
        }),
      }),
    });
  }
  if (useCallbacks) {
    const t = lastFile.tables.callbacks;
    const col = (name) => t.columns.indexOf(name);
    data.tables = Object.assign({}, data.tables, {
      callbacks: Object.assign({}, t, {
        rows: (state.callbacks || []).map((c, i) => {
          const row = new Array(t.columns.length).fill(null);
          const set = (name, v) => { const k = col(name); if (k >= 0) row[k] = v; };
          set('id', i + 1);
          set('contactId', null);
          set('callEventId', null);
          set('name', c.name || '');
          set('number', c.number || '');
          set('scheduledAt', Math.trunc(c.at || 0));
          set('note', c.note || '');
          set('status', c.status || 'PENDING');
          set('resultText', '');
          set('snoozeCount', Math.trunc(c.snoozeCount || 0));
          set('createdAt', Date.now());
          set('updatedAt', Date.now());
          set('doneAt', c.doneAt == null ? null : Math.trunc(c.doneAt));
          return row;
        }),
      }),
    });
  }
  try {
    toast('書き出しています…', 'info');
    const bytes = await SDBK.write(data, password);
    const d = new Date();
    download(`sugoi-denwacho-backup-${d.getFullYear()}${pad2(d.getMonth() + 1)}${pad2(d.getDate())}-${pad2(d.getHours())}${pad2(d.getMinutes())}.sdbk`, bytes);
    toast(`書き出しました（${(bytes.length / 1024).toFixed(0)} KB）。アプリの「バックアップのファイルを選ぶ」から戻せます。`, 'good');
  } catch (e) {
    toast(e && e.message ? e.message : '書き出せませんでした。', 'bad');
  }
}

function exportJson() {
  download(`sugoi-denwacho-web-${todayStr()}.json`, JSON.stringify(state, null, 1), 'application/json');
  toast('この画面の内容を JSON で書き出しました。', 'good');
}

async function importJson(file) {
  try {
    const got = JSON.parse(await file.text());
    if (!got || typeof got !== 'object') throw new Error('形が違います');
    if (!await ask('いまの内容を、このファイルの中身に置き換えます。よろしいですか？')) return;
    state = Object.assign(emptyState(), got);
    state.report = Object.assign(emptyState().report, got.report || {});
    save();
    toast('読み込みました。', 'good');
    drawData();
  } catch (e) {
    toast('読み込めませんでした（JSON の形ではないようです）。', 'bad');
  }
}

function sheetTsv() {
  const rows = [['日', '区分', '名前', 'タグ1', 'タグ2', 'タグ3', 'タグ4', 'タグ5', 'タグ6', 'タグ7', '1 行の文面']];
  state.report.entries
    .slice()
    .sort((a, b) => (a.day === b.day ? a.position - b.position : a.day < b.day ? -1 : 1))
    .forEach((e) => {
      const tags = (e.tags || []).map(Report.tagText);
      rows.push([e.day, (Report.SECTIONS.find((s) => s.key === e.section) || {}).title || e.section, e.name,
        ...Array.from({ length: 7 }, (_, i) => tags[i] || ''), Report.entryText(e, 7)]);
    });
  return toTsv(rows);
}

// ================= 起動 =================

function boot() {
  load();
  $('#web-version').textContent = 'ブラウザ版 ' + WEB_VERSION;
  if (state.updatedAt) $('#saved').textContent = '前回の保存 ' + stamp(state.updatedAt);

  TABS.forEach(([id, label]) => {
    $('nav').append(el('button', { 'data-tab': id, text: label, onclick: () => show(id) }));
  });

  $('#report-copy').onclick = () => copyText(reportText());
  $('#file-sdbk').onchange = (e) => { const f = e.target.files[0]; if (f) readBackupFile(f); e.target.value = ''; };
  $('#file-csv').onchange = (e) => { const f = e.target.files[0]; if (f) importContactsCsv(f); e.target.value = ''; };
  $('#file-json').onchange = (e) => { const f = e.target.files[0]; if (f) importJson(f); e.target.value = ''; };
  $('#pick-sdbk').onclick = () => $('#file-sdbk').click();
  $('#pick-json').onclick = () => $('#file-json').click();
  $('#do-export-json').onclick = exportJson;
  $('#do-copy-tsv').onclick = () => copyText(sheetTsv());
  $('#do-export-tsv').onclick = () => download(`sugoi-denwacho-report-${todayStr()}.txt`, sheetTsv(), 'text/plain');
  $('#do-reset').onclick = async () => {
    if (!await ask('このブラウザに保存した内容（日報・電話帳・履歴）を全部消します。アプリ側は消えません。よろしいですか？')) return;
    localStorage.removeItem(STORE_KEY);
    state = emptyState();
    lastFile = null;
    toast('消しました。', 'good');
    show('report');
  };
  $$('.copy-code').forEach((b) => { b.onclick = () => copyText($('#' + b.dataset.target).textContent); });

  const tab = (location.hash || '').replace('#', '');
  show(TABS.some(([id]) => id === tab) ? tab : 'report');
}

document.addEventListener('DOMContentLoaded', boot);
