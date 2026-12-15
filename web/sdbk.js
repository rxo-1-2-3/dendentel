// すごい電話帳のバックアップ（.sdbk）を読み書きする。
// Android 側の BackupFormat.kt / BackupCrypto.kt と同じ形。
// ファイル＝ヘッダー（平文）＋ gzip（必要ならその上に AES-256-GCM）。

const SDBK = (() => {
  const MAGIC = [0x53, 0x44, 0x42, 0x4b]; // "SDBK"
  const FORMAT_VERSION = 1;
  const MODE_PLAIN = 0;
  const MODE_PASSWORD = 1;
  const PAYLOAD_MAGIC = 0x53444244; // "SDBD"
  const PAYLOAD_VERSION = 1;
  const MARK_DEVICE = 0x44, MARK_TABLE = 0x54, MARK_SETTINGS = 0x53, MARK_END = 0x45;
  const V_NULL = 0, V_LONG = 1, V_DOUBLE = 2, V_STRING = 3, V_BLOB = 4;
  const S_BOOL = 1, S_INT = 2, S_LONG = 3, S_FLOAT = 4, S_STRING = 5, S_SET = 6;
  const SEGMENT = 64 * 1024, TAG_BYTES = 16, SALT_BYTES = 16, PREFIX_BYTES = 7;
  const MIN_ITER = 1000, MAX_ITER = 10000000, DEFAULT_ITER = 600000;
  const MAX_BYTES = 64 * 1024 * 1024;

  class SdbkError extends Error {
    constructor(kind, message) { super(message); this.kind = kind; }
  }
  const err = (kind, msg) => { throw new SdbkError(kind, msg); };

  // ---- バイト列の読み書き（Java の DataInput/DataOutput と同じ並び：ビッグエンディアン） ----

  class Reader {
    constructor(bytes) { this.b = bytes; this.v = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength); this.p = 0; }
    need(n) { if (this.p + n > this.b.length) err('corrupt', 'ファイルが途中で切れています'); }
    u8() { this.need(1); return this.b[this.p++]; }
    i32() { this.need(4); const x = this.v.getInt32(this.p); this.p += 4; return x; }
    i64() { this.need(8); const x = this.v.getBigInt64(this.p); this.p += 8; return Number(x); }
    f32() { this.need(4); const x = this.v.getFloat32(this.p); this.p += 4; return x; }
    f64() { this.need(8); const x = this.v.getFloat64(this.p); this.p += 8; return x; }
    bytes(n) { this.need(n); const x = this.b.subarray(this.p, this.p + n); this.p += n; return x; }
    str() {
      const n = this.i32();
      if (n === 0) return '';
      if (n < 0 || n > MAX_BYTES) err('corrupt', 'ファイルが壊れています');
      return new TextDecoder().decode(this.bytes(n));
    }
    value(onDouble) {
      switch (this.u8()) {
        case V_NULL: return null;
        case V_LONG: return this.i64();
        case V_DOUBLE: { if (onDouble) onDouble(); return this.f64(); }
        case V_STRING: return this.str();
        case V_BLOB: {
          const n = this.i32();
          if (n < 0 || n > MAX_BYTES) err('corrupt', 'ファイルが壊れています');
          return this.bytes(n).slice();
        }
        default: err('corrupt', 'ファイルが壊れています');
      }
    }
    setting() {
      // tag も返す。JS では Int と Long、整数の Double などを見分けられないため、
      // 書き戻すときに元の型の札をそのまま使う（アプリ側は型が違うと読めない）。
      const tag = this.u8();
      switch (tag) {
        case S_BOOL: return { tag, value: this.u8() !== 0 };
        case S_INT: return { tag, value: this.i32() };
        case S_LONG: return { tag, value: this.i64() };
        case S_FLOAT: return { tag, value: this.f32() };
        case S_STRING: return { tag, value: this.str() };
        case S_SET: {
          const n = this.i32();
          if (n < 0 || n > 100000) err('corrupt', 'ファイルが壊れています');
          const out = [];
          for (let i = 0; i < n; i++) out.push(this.str());
          return { tag, value: { set: out } };
        }
        default: err('corrupt', 'ファイルが壊れています');
      }
    }
  }

  class Writer {
    constructor() { this.parts = []; this.buf = new Uint8Array(1 << 16); this.p = 0; }
    room(n) { if (this.p + n > this.buf.length) { this.parts.push(this.buf.subarray(0, this.p).slice()); this.p = 0; if (n > this.buf.length) this.buf = new Uint8Array(n); } }
    u8(x) { this.room(1); this.buf[this.p++] = x & 0xff; }
    i32(x) { this.room(4); new DataView(this.buf.buffer).setInt32(this.p, x | 0); this.p += 4; }
    i64(x) { this.room(8); new DataView(this.buf.buffer).setBigInt64(this.p, BigInt(Math.trunc(x))); this.p += 8; }
    f32(x) { this.room(4); new DataView(this.buf.buffer).setFloat32(this.p, x); this.p += 4; }
    f64(x) { this.room(8); new DataView(this.buf.buffer).setFloat64(this.p, x); this.p += 8; }
    raw(a) { this.room(a.length); this.buf.set(a, this.p); this.p += a.length; }
    str(s) { const b = new TextEncoder().encode(s == null ? '' : String(s)); this.i32(b.length); this.raw(b); }
    value(v, forceDouble) {
      if (v === null || v === undefined) { this.u8(V_NULL); return; }
      if (forceDouble && typeof v === 'number') { this.u8(V_DOUBLE); this.f64(v); return; }
      if (typeof v === 'string') { this.u8(V_STRING); this.str(v); return; }
      if (v instanceof Uint8Array) { this.u8(V_BLOB); this.i32(v.length); this.raw(v); return; }
      if (typeof v === 'number') {
        if (Number.isInteger(v)) { this.u8(V_LONG); this.i64(v); } else { this.u8(V_DOUBLE); this.f64(v); }
        return;
      }
      if (typeof v === 'bigint') { this.u8(V_LONG); this.i64(Number(v)); return; }
      err('bad', '保存できない値の種類です');
    }
    setting(v, tag) {
      if (tag) {
        switch (tag) {
          case S_BOOL: this.u8(S_BOOL); this.u8(v ? 1 : 0); return;
          case S_INT: this.u8(S_INT); this.i32(Number(v)); return;
          case S_LONG: this.u8(S_LONG); this.i64(Number(v)); return;
          case S_FLOAT: this.u8(S_FLOAT); this.f32(Number(v)); return;
          case S_STRING: this.u8(S_STRING); this.str(String(v)); return;
          case S_SET: {
            const list = v && Array.isArray(v.set) ? v.set : Array.isArray(v) ? v : [];
            this.u8(S_SET); this.i32(list.length); list.forEach((x) => this.str(x)); return;
          }
          default: err('bad', '保存できない設定の値です');
        }
      }
      if (typeof v === 'boolean') { this.u8(S_BOOL); this.u8(v ? 1 : 0); return; }
      if (typeof v === 'string') { this.u8(S_STRING); this.str(v); return; }
      if (v && typeof v === 'object' && Array.isArray(v.set)) {
        this.u8(S_SET); this.i32(v.set.length); v.set.forEach((s) => this.str(s)); return;
      }
      if (typeof v === 'number') {
        if (!Number.isInteger(v)) { this.u8(S_FLOAT); this.f32(v); }
        else if (v >= -2147483648 && v <= 2147483647) { this.u8(S_INT); this.i32(v); }
        else { this.u8(S_LONG); this.i64(v); }
        return;
      }
      err('bad', '保存できない設定の値です');
    }
    done() { this.parts.push(this.buf.subarray(0, this.p).slice()); const n = this.parts.reduce((a, x) => a + x.length, 0); const out = new Uint8Array(n); let o = 0; this.parts.forEach((x) => { out.set(x, o); o += x.length; }); return out; }
  }

  // ---- gzip（ブラウザ標準の CompressionStream を使う） ----

  async function gunzip(bytes) {
    if (typeof DecompressionStream === 'undefined') err('nogzip', 'このブラウザは gzip の展開に対応していません');
    const s = new Blob([bytes]).stream().pipeThrough(new DecompressionStream('gzip'));
    return new Uint8Array(await new Response(s).arrayBuffer());
  }
  async function gzip(bytes) {
    if (typeof CompressionStream === 'undefined') err('nogzip', 'このブラウザは gzip の圧縮に対応していません');
    const s = new Blob([bytes]).stream().pipeThrough(new CompressionStream('gzip'));
    return new Uint8Array(await new Response(s).arrayBuffer());
  }

  // ---- 暗号（PBKDF2-HMAC-SHA256 → AES-256-GCM・64KiB ごと） ----

  const nonce = (prefix, index, last) => {
    const n = new Uint8Array(12);
    n.set(prefix.subarray(0, PREFIX_BYTES), 0);
    n[7] = (index >>> 24) & 0xff; n[8] = (index >>> 16) & 0xff; n[9] = (index >>> 8) & 0xff; n[10] = index & 0xff;
    n[11] = last ? 1 : 0;
    return n;
  };

  async function deriveKey(password, salt, iterations) {
    const base = await crypto.subtle.importKey('raw', new TextEncoder().encode(password), 'PBKDF2', false, ['deriveKey']);
    return crypto.subtle.deriveKey(
      { name: 'PBKDF2', salt, iterations, hash: 'SHA-256' },
      base, { name: 'AES-GCM', length: 256 }, false, ['encrypt', 'decrypt'],
    );
  }

  async function decryptBody(bytes, key, prefix, aad) {
    const r = new Reader(bytes);
    const out = [];
    let index = 0;
    for (;;) {
      const flag = r.u8();
      if (flag !== 0 && flag !== 1) err('corrupt', 'ファイルが壊れています');
      const n = r.i32();
      if (n < TAG_BYTES || n > SEGMENT + TAG_BYTES) err('corrupt', 'ファイルが壊れています');
      const ct = r.bytes(n);
      let plain;
      try {
        plain = new Uint8Array(await crypto.subtle.decrypt(
          { name: 'AES-GCM', iv: nonce(prefix, index, flag === 1), additionalData: aad, tagLength: TAG_BYTES * 8 },
          key, ct,
        ));
      } catch (e) {
        err(index === 0 ? 'password' : 'corrupt', index === 0 ? 'パスワードが違います' : 'ファイルが壊れているか、書き換えられています');
      }
      out.push(plain);
      index++;
      if (flag === 1) {
        if (r.p < bytes.length) err('corrupt', 'ファイルの終わりに余計なデータがあります');
        break;
      }
      if (r.p >= bytes.length) err('corrupt', 'ファイルが途中で切れています');
    }
    const total = out.reduce((a, x) => a + x.length, 0);
    const all = new Uint8Array(total);
    let o = 0; out.forEach((x) => { all.set(x, o); o += x.length; });
    return all;
  }

  async function encryptBody(bytes, key, prefix, aad) {
    const w = new Writer();
    const count = Math.max(1, Math.ceil(bytes.length / SEGMENT));
    for (let i = 0; i < count; i++) {
      const part = bytes.subarray(i * SEGMENT, Math.min(bytes.length, (i + 1) * SEGMENT));
      const last = i === count - 1;
      const ct = new Uint8Array(await crypto.subtle.encrypt(
        { name: 'AES-GCM', iv: nonce(prefix, i, last), additionalData: aad, tagLength: TAG_BYTES * 8 },
        key, part,
      ));
      w.u8(last ? 1 : 0);
      w.i32(ct.length);
      w.raw(ct);
    }
    return w.done();
  }

  // ---- ヘッダー ----

  function readHeader(bytes) {
    if (bytes.length < 6) err('notbackup', 'すごい電話帳のバックアップではありません');
    for (let i = 0; i < 4; i++) if (bytes[i] !== MAGIC[i]) err('notbackup', 'すごい電話帳のバックアップではありません');
    const version = bytes[4];
    if (version !== FORMAT_VERSION) err('toonew', `新しい版のアプリで作られたファイルです（形式 ${version}）`);
    const mode = bytes[5];
    if (mode === MODE_PLAIN) return { mode, iterations: 0, salt: new Uint8Array(0), prefix: new Uint8Array(0), size: 6 };
    if (mode !== MODE_PASSWORD) err('corrupt', `ファイルが壊れています（方式 ${mode}）`);
    const r = new Reader(bytes); r.p = 6;
    const iterations = r.i32();
    if (iterations < MIN_ITER || iterations > MAX_ITER) err('corrupt', 'ファイルが壊れています');
    const salt = r.bytes(SALT_BYTES).slice();
    const prefix = r.bytes(PREFIX_BYTES).slice();
    return { mode, iterations, salt, prefix, size: r.p };
  }

  const headerBytes = (h) => {
    const w = new Writer();
    MAGIC.forEach((b) => w.u8(b));
    w.u8(FORMAT_VERSION);
    w.u8(h.mode);
    if (h.mode === MODE_PASSWORD) { w.i32(h.iterations); w.raw(h.salt); w.raw(h.prefix); }
    return w.done();
  };

  // ---- 中身 ----

  function readPayload(plain) {
    const r = new Reader(plain);
    if (r.i32() !== PAYLOAD_MAGIC) err('corrupt', 'ファイルが壊れています');
    if (r.i32() !== PAYLOAD_VERSION) err('toonew', '新しい版のアプリで作られたファイルです');
    const manifest = {
      createdAt: r.i64(),
      appVersionName: r.str(),
      appVersionCode: r.i32(),
      dbVersion: r.i32(),
      tables: [],
      settingsCount: 0,
      deviceContacts: 0,
    };
    const nTables = r.i32();
    if (nTables < 0 || nTables > 1000) err('corrupt', 'ファイルが壊れています');
    for (let i = 0; i < nTables; i++) manifest.tables.push({ name: r.str(), rows: r.i64() });
    manifest.settingsCount = r.i32();
    manifest.deviceContacts = r.i32();

    if (r.u8() !== MARK_DEVICE) err('corrupt', 'ファイルが壊れています');
    const nDevice = r.i32();
    if (nDevice !== manifest.deviceContacts || nDevice < 0) err('corrupt', 'ファイルが壊れています');
    const device = [];
    for (let i = 0; i < nDevice; i++) {
      const id = r.i64();
      const n = r.i32();
      if (n < 0 || n > 10000) err('corrupt', 'ファイルが壊れています');
      const keys = [];
      for (let k = 0; k < n; k++) keys.push(r.str());
      device.push({ id, keys });
    }

    const tables = {};
    manifest.tables.forEach((t) => {
      if (r.u8() !== MARK_TABLE) err('corrupt', 'ファイルが壊れています');
      const name = r.str();
      if (name !== t.name) err('corrupt', 'ファイルが壊れています（表の順番）');
      const nCols = r.i32();
      if (nCols <= 0 || nCols > 1000) err('corrupt', 'ファイルが壊れています');
      const columns = [];
      for (let i = 0; i < nCols; i++) columns.push(r.str());
      const rows = [];
      const doubleColumns = [];
      for (;;) {
        const flag = r.u8();
        if (flag === 0) break;
        if (flag !== 1) err('corrupt', 'ファイルが壊れています');
        const row = new Array(nCols);
        for (let i = 0; i < nCols; i++) {
          const col = i;
          row[i] = r.value(() => { if (!doubleColumns.includes(col)) doubleColumns.push(col); });
        }
        rows.push(row);
      }
      if (rows.length !== t.rows) err('corrupt', `行数が目録と合いません（${name}）`);
      tables[name] = { name, columns, rows, doubleColumns };
    });

    if (r.u8() !== MARK_SETTINGS) err('corrupt', 'ファイルが壊れています');
    const nSettings = r.i32();
    if (nSettings !== manifest.settingsCount || nSettings < 0) err('corrupt', 'ファイルが壊れています');
    const settings = {};
    const settingTypes = {};
    for (let i = 0; i < nSettings; i++) {
      const k = r.str();
      const got = r.setting();
      settings[k] = got.value;
      settingTypes[k] = got.tag;
    }
    if (r.u8() !== MARK_END) err('corrupt', 'ファイルが壊れています');

    return { manifest, device, tables, settings, settingTypes };
  }

  function writePayload(data) {
    const w = new Writer();
    const names = data.manifest.tables.map((t) => t.name);
    w.i32(PAYLOAD_MAGIC);
    w.i32(PAYLOAD_VERSION);
    w.i64(data.manifest.createdAt);
    w.str(data.manifest.appVersionName);
    w.i32(data.manifest.appVersionCode);
    w.i32(data.manifest.dbVersion);
    w.i32(names.length);
    names.forEach((n) => { w.str(n); w.i64(data.tables[n].rows.length); });
    const settingKeys = Object.keys(data.settings);
    w.i32(settingKeys.length);
    w.i32(data.device.length);

    w.u8(MARK_DEVICE);
    w.i32(data.device.length);
    data.device.forEach((d) => { w.i64(d.id); w.i32(d.keys.length); d.keys.forEach((k) => w.str(k)); });

    names.forEach((n) => {
      const t = data.tables[n];
      w.u8(MARK_TABLE);
      w.str(n);
      w.i32(t.columns.length);
      t.columns.forEach((c) => w.str(c));
      const dbl = t.doubleColumns || [];
      t.rows.forEach((row) => {
        if (row.length !== t.columns.length) err('bad', `列の数が合いません（${n}）`);
        w.u8(1);
        row.forEach((v, i) => w.value(v, dbl.includes(i)));
      });
      w.u8(0);
    });

    w.u8(MARK_SETTINGS);
    w.i32(settingKeys.length);
    settingKeys.forEach((k) => { w.str(k); w.setting(data.settings[k], (data.settingTypes || {})[k]); });
    w.u8(MARK_END);
    return w.done();
  }

  // ---- 入口 ----

  /** ファイル全体を読む。password は暗号化されているときだけ要る。 */
  async function read(bytes, password) {
    const h = readHeader(bytes);
    let body = bytes.subarray(h.size);
    if (h.mode === MODE_PASSWORD) {
      if (!password) err('password', 'パスワードが要ります');
      const key = await deriveKey(password, h.salt, h.iterations);
      body = await decryptBody(body, key, h.prefix, headerBytes(h));
    }
    let plain;
    try {
      plain = await gunzip(body);
    } catch (e) {
      if (e instanceof SdbkError) throw e;
      err('corrupt', 'ファイルが壊れています（gzip を展開できません）');
    }
    const out = readPayload(plain);
    out.encrypted = h.mode === MODE_PASSWORD;
    return out;
  }

  /** 読んだ中身（表・設定）を同じ形で書き戻す。password を渡すと暗号化する。 */
  async function write(data, password) {
    const plain = writePayload(data);
    const gz = await gzip(plain);
    if (!password) {
      const h = { mode: MODE_PLAIN, iterations: 0, salt: new Uint8Array(0), prefix: new Uint8Array(0) };
      const head = headerBytes(h);
      const out = new Uint8Array(head.length + gz.length);
      out.set(head, 0); out.set(gz, head.length);
      return out;
    }
    const h = {
      mode: MODE_PASSWORD,
      iterations: DEFAULT_ITER,
      salt: crypto.getRandomValues(new Uint8Array(SALT_BYTES)),
      prefix: crypto.getRandomValues(new Uint8Array(PREFIX_BYTES)),
    };
    const head = headerBytes(h);
    const key = await deriveKey(password, h.salt, h.iterations);
    const body = await encryptBody(gz, key, h.prefix, head);
    const out = new Uint8Array(head.length + body.length);
    out.set(head, 0); out.set(body, head.length);
    return out;
  }

  /** ヘッダーだけ見て、暗号化されているかを returns。 */
  function peek(bytes) {
    const h = readHeader(bytes);
    return { encrypted: h.mode === MODE_PASSWORD, iterations: h.iterations };
  }

  return { read, write, peek, SdbkError, DEFAULT_ITER };
})();

if (typeof module !== 'undefined') module.exports = SDBK;
