/**
 * すごい電話帳 → Google スプレッドシート：架電結果の反映（D-025）
 *
 * 使い方（くわしくはアプリの「管理 → 設定 → スプレッドシートへの反映」）
 * 1. このファイルの中身を、マスターのスプレッドシートの「拡張機能 → Apps Script」に貼り付けて保存する。
 * 2. KEY がアプリの「合言葉」と同じか確かめる（アプリの「スクリプトをコピー」で貼ったなら入力済み）。
 * 3. SHEET_NAME に、リストのシート（下のタブ）の名前を入れる。空のままなら一番左のシート。
 * 4. 「デプロイ → 新しいデプロイ → 種類：ウェブアプリ」、実行ユーザー「自分」、アクセスできるユーザー「全員」でデプロイし、
 *    表示された URL（…/exec）をアプリに貼る。
 *
 * することは次だけ：電話番号で行を探し、架電チェック・ステータス・最終架電・架電回数を書き換え、
 * 架電メモ・LINE/SMS 連携状況はまだ書かれていない内容だけ追記する。行の追加・削除・ほかの列の変更はしない。
 * 合言葉が違う送信は何も変えずに断る。
 */
const KEY = '__KEY__';
const SHEET_NAME = '';

function doPost(e) {
  try {
    const req = JSON.parse(e.postData.contents);
    if (!KEY || KEY.indexOf('__') === 0 || req.key !== KEY) return out_({ ok: false, error: '合言葉が違います' });
    const lock = LockService.getScriptLock();
    lock.waitLock(30000);
    try {
      const sheet = SHEET_NAME ? SpreadsheetApp.getActiveSpreadsheet().getSheetByName(SHEET_NAME) : SpreadsheetApp.getActiveSpreadsheet().getSheets()[0];
      if (!sheet) return out_({ ok: false, error: 'シート（タブ）が見つかりません：' + SHEET_NAME });
      const t = header_(sheet, req.phoneHeader || '電話番号');
      if (!t) return out_({ ok: false, error: '見出しに「' + (req.phoneHeader || '電話番号') + '」の列が見つかりません', sheet: sheet.getName() });
      if (req.ping) return out_({ ok: true, sheet: sheet.getName(), rows: Math.max(0, sheet.getLastRow() - t.row) });
      return out_(apply_(sheet, t, req.rows || []));
    } finally {
      lock.releaseLock();
    }
  } catch (err) {
    return out_({ ok: false, error: String(err) });
  }
}

function doGet() {
  return out_({ ok: true, message: 'すごい電話帳の反映用です（アプリから送ります）' });
}

function norm_(s) {
  return String(s === null || s === undefined ? '' : s).normalize('NFKC').replace(/\s/g, '');
}

/** 上から 10 行の中で、電話番号の見出しがある行を探す。 */
function header_(sheet, phoneHeader) {
  const width = sheet.getLastColumn();
  const height = Math.min(10, sheet.getLastRow());
  if (width < 1 || height < 1) return null;
  const top = sheet.getRange(1, 1, height, width).getValues();
  const want = norm_(phoneHeader);
  for (let r = 0; r < top.length; r++) {
    const cols = {};
    top[r].forEach(function (h, c) { const k = norm_(h); if (k && cols[k] === undefined) cols[k] = c; });
    if (cols[want] !== undefined) return { row: r + 1, cols: cols, phoneCol: cols[want], width: width };
  }
  return null;
}

/** 電話番号のセルを比較用の番号にする（全角→半角・記号を除く・+81→0・消えた先頭の 0 を補う）。 */
function phones_(v) {
  if (v === '' || v === null || v === undefined) return [];
  return String(v).normalize('NFKC').split(/[\n\/、;|]/).map(function (p) {
    let d = p.replace(/[^\d+]/g, '');
    if (d.indexOf('+81') === 0) d = '0' + d.slice(3).replace(/^0/, '');
    d = d.replace(/\+/g, '');
    if (/^\d{9,10}$/.test(d) && d.charAt(0) !== '0') d = '0' + d;
    return d;
  }).filter(function (d) { return d.length >= 5; });
}

function apply_(sheet, t, rows) {
  const last = sheet.getLastRow();
  const n = last - t.row;
  const missing = {};
  if (n <= 0) return { ok: true, updated: 0, notFound: rows.length, sheet: sheet.getName(), missing: [] };
  const values = sheet.getRange(t.row + 1, 1, n, t.width).getValues();
  const index = {};
  values.forEach(function (r, i) {
    phones_(r[t.phoneCol]).forEach(function (p) { (index[p] = index[p] || []).push(i); });
  });
  let updated = 0;
  let notFound = 0;
  rows.forEach(function (x) {
    const hits = [];
    (x.phones || []).forEach(function (p) { (index[p] || []).forEach(function (i) { if (hits.indexOf(i) < 0) hits.push(i); }); });
    if (!hits.length) { notFound++; return; }
    hits.forEach(function (i) {
      Object.keys(x.set || {}).forEach(function (h) {
        const c = t.cols[norm_(h)];
        if (c === undefined) { missing[h] = true; return; }
        sheet.getRange(t.row + 1 + i, c + 1).setValue(x.set[h]);
      });
      Object.keys(x.append || {}).forEach(function (h) {
        const c = t.cols[norm_(h)];
        if (c === undefined) { missing[h] = true; return; }
        let cur = String(values[i][c] === null || values[i][c] === undefined ? '' : values[i][c]);
        const before = cur;
        (x.append[h] || []).forEach(function (line) {
          if (cur.indexOf(line) < 0) cur = cur ? cur + '\n' + line : line;
        });
        if (cur !== before) {
          values[i][c] = cur;
          sheet.getRange(t.row + 1 + i, c + 1).setValue(cur);
        }
      });
    });
    updated += hits.length;
  });
  return { ok: true, updated: updated, notFound: notFound, sheet: sheet.getName(), missing: Object.keys(missing) };
}

function out_(o) {
  return ContentService.createTextOutput(JSON.stringify(o)).setMimeType(ContentService.MimeType.JSON);
}
