package com.github.tvbox.osc.mobile.ext.music.lx

/**
 * 注入到 QuickJS 的 LX 运行时前导脚本。
 *
 * 设计要点：
 * - 网络请求由宿主 `__host_request(url, optsJson)` 同步完成，回调在 JS 侧立即触发；
 * - 定时器保存在 JS 数组中，由宿主轮询 `__jlx.tick()` 驱动执行；
 * - 取链结果通过 `__jlx.callMusicUrl` 写入内部 state，宿主轮询 `__jlx.tick()` 读取快照。
 */
internal object LxPrelude {
    val JS: String = """
(function () {
  if (globalThis.__jlx) return;
  var handlers = {};
  var timers = [];
  var timerSeq = 1;
  var state = { done: false, ok: false, url: '', error: '' };
  var scriptInfo = { name: '', description: '', version: '', author: '', homepage: '', rawScript: '' };

  function hostLog(level, msg) { try { globalThis.__host_log(String(level), String(msg)); } catch (e) {} }
  function fmtArg(v) { if (typeof v === 'string') return v; try { return JSON.stringify(v); } catch (e) { return String(v); } }

  if (!globalThis.navigator) {
    globalThis.navigator = { userAgent: 'Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36' };
  }
  if (!globalThis.console) {
    globalThis.console = {
      log: function () { hostLog('info', Array.prototype.slice.call(arguments).map(fmtArg).join(' ')); },
      info: function () { hostLog('info', Array.prototype.slice.call(arguments).map(fmtArg).join(' ')); },
      warn: function () { hostLog('warn', Array.prototype.slice.call(arguments).map(fmtArg).join(' ')); },
      error: function () { hostLog('error', Array.prototype.slice.call(arguments).map(fmtArg).join(' ')); }
    };
  }

  var B64 = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/';
  function bytesToB64(bytes) {
    var out = '', i;
    for (i = 0; i < bytes.length; i += 3) {
      var b0 = bytes[i] & 255;
      var b1 = i + 1 < bytes.length ? bytes[i + 1] & 255 : 0;
      var b2 = i + 2 < bytes.length ? bytes[i + 2] & 255 : 0;
      out += B64.charAt(b0 >> 2) + B64.charAt(((b0 & 3) << 4) | (b1 >> 4));
      out += i + 1 < bytes.length ? B64.charAt(((b1 & 15) << 2) | (b2 >> 6)) : '=';
      out += i + 2 < bytes.length ? B64.charAt(b2 & 63) : '=';
    }
    return out;
  }
  function b64ToBytes(s) {
    s = String(s || '').replace(/[^A-Za-z0-9+/=]/g, '');
    var bytes = [];
    for (var i = 0; i < s.length; i += 4) {
      var c0 = B64.indexOf(s.charAt(i));
      var c1 = B64.indexOf(s.charAt(i + 1));
      var c2 = B64.indexOf(s.charAt(i + 2));
      var c3 = B64.indexOf(s.charAt(i + 3));
      if (c0 < 0 || c1 < 0) break;
      bytes.push(((c0 << 2) | (c1 >> 4)) & 255);
      if (c2 >= 0) bytes.push((((c1 & 15) << 4) | (c2 >> 2)) & 255);
      if (c3 >= 0) bytes.push((((c2 & 3) << 6) | c3) & 255);
    }
    return bytes;
  }
  function hexToBytes(s) {
    s = String(s || '');
    var out = [];
    for (var i = 0; i + 1 < s.length; i += 2) out.push(parseInt(s.substr(i, 2), 16) & 255);
    return out;
  }
  function bytesToHex(bytes) {
    var out = '';
    for (var i = 0; i < bytes.length; i++) {
      var h = (bytes[i] & 255).toString(16);
      out += h.length < 2 ? '0' + h : h;
    }
    return out;
  }
  function utf8Encode(str) {
    var out = [], i, c;
    str = String(str);
    for (i = 0; i < str.length; i++) {
      c = str.charCodeAt(i);
      if (c >= 0xD800 && c <= 0xDBFF && i + 1 < str.length) {
        var c2 = str.charCodeAt(i + 1);
        if (c2 >= 0xDC00 && c2 <= 0xDFFF) { c = ((c - 0xD800) << 10) + (c2 - 0xDC00) + 0x10000; i++; }
      }
      if (c < 0x80) out.push(c);
      else if (c < 0x800) { out.push(0xC0 | (c >> 6), 0x80 | (c & 63)); }
      else if (c < 0x10000) { out.push(0xE0 | (c >> 12), 0x80 | ((c >> 6) & 63), 0x80 | (c & 63)); }
      else { out.push(0xF0 | (c >> 18), 0x80 | ((c >> 12) & 63), 0x80 | ((c >> 6) & 63), 0x80 | (c & 63)); }
    }
    return out;
  }
  function utf8Decode(bytes) {
    var out = '', i = 0;
    while (i < bytes.length) {
      var c = bytes[i++];
      if (c < 0x80) out += String.fromCharCode(c);
      else if (c >= 0xC0 && c < 0xE0) out += String.fromCharCode(((c & 31) << 6) | (bytes[i++] & 63));
      else if (c >= 0xE0 && c < 0xF0) out += String.fromCharCode(((c & 15) << 12) | ((bytes[i++] & 63) << 6) | (bytes[i++] & 63));
      else {
        var cp = ((c & 7) << 18) | ((bytes[i++] & 63) << 12) | ((bytes[i++] & 63) << 6) | (bytes[i++] & 63);
        cp -= 0x10000;
        out += String.fromCharCode(0xD800 + (cp >> 10), 0xDC00 + (cp & 1023));
      }
    }
    return out;
  }
  function toBytes(data) {
    if (typeof data === 'string') return utf8Encode(data);
    if (data && typeof data.length === 'number') {
      var out = [];
      for (var i = 0; i < data.length; i++) out.push(data[i] & 255);
      return out;
    }
    return [];
  }
  globalThis.btoa = function (s) { return bytesToB64(utf8Encode(String(s))); };
  globalThis.atob = function (s) { return utf8Decode(b64ToBytes(String(s))); };

  function parseBody(res) {
    var text = res.body;
    if (typeof text !== 'string') return text;
    var trimmed = text.replace(/^\uFEFF/, '').trim();
    if (trimmed.charAt(0) === '{' || trimmed.charAt(0) === '[') {
      try { return JSON.parse(trimmed); } catch (e) {}
    }
    return text;
  }

  function doRequest(url, options, callback) {
    var opts = options || {};
    var method = String(opts.method || 'GET').toUpperCase();
    var headers = opts.headers || {};
    var body = opts.body;
    if (body !== undefined && body !== null && typeof body !== 'string') {
      try { body = JSON.stringify(body); } catch (e) { body = String(body); }
    }
    var timeout = parseInt(opts.timeout, 10);
    if (!(timeout > 0)) timeout = 5000;
    var payload = JSON.stringify({ method: method, headers: headers, body: body === undefined || body === null ? null : String(body), timeout: timeout });
    var raw = globalThis.__host_request(String(url), payload);
    var res;
    try { res = JSON.parse(String(raw)); } catch (e) { res = { ok: false, error: 'invalid host response' }; }
    if (!res || !res.ok) {
      try { callback(new Error((res && res.error) || 'request failed')); } catch (e) {}
      return;
    }
    var resp = { body: parseBody(res), headers: res.headers || {}, statusCode: res.statusCode || 0 };
    try { callback(null, resp); } catch (e) { hostLog('error', 'request callback error: ' + (e && e.stack || e)); }
  }

  var lx = globalThis.lx || {};
  lx.version = lx.version || '2.0.0';
  lx.EVENT_NAMES = { request: 'request', inited: 'inited', updateAlert: 'updateAlert' };
  lx.env = 'mobile';
  lx.currentScriptInfo = scriptInfo;
  lx.quality = { 128: '128k', 320: '320k', flac: 'flac', flac24bit: 'flac24bit', hires: 'hires', atmos: 'atmos', master: 'master', flac32bit: 'flac32bit' };
  lx.on = function (event, handler) { handlers[String(event)] = handler; return Promise.resolve(); };
  lx.send = function (event, data) {
    try { globalThis.__host_send(String(event), JSON.stringify(data === undefined ? null : data)); } catch (e) {}
    return Promise.resolve();
  };
  lx.request = function (url, options, callback) {
    if (typeof options === 'function') { callback = options; options = {}; }
    doRequest(url, options, callback || function () {});
    return function () {};
  };
  lx.utils = lx.utils || {};
  lx.utils.crypto = lx.utils.crypto || {};
  lx.utils.crypto.md5 = function (str) { return globalThis.__host_md5(String(str)); };
  lx.utils.crypto.randomBytes = function (size) {
    var bytes = b64ToBytes(globalThis.__host_random_bytes(size | 0));
    return typeof Uint8Array !== 'undefined' ? new Uint8Array(bytes) : bytes;
  };
  lx.utils.crypto.aesEncrypt = function () { throw new Error('LX 运行时暂不支持 aesEncrypt'); };
  lx.utils.crypto.rsaEncrypt = function () { throw new Error('LX 运行时暂不支持 rsaEncrypt'); };
  lx.utils.buffer = {
    from: function (data, format) {
      data = data === undefined || data === null ? '' : data;
      format = String(format || 'utf8').toLowerCase();
      if (typeof data === 'string') {
        if (format === 'base64') return b64ToBytes(data);
        if (format === 'hex') return hexToBytes(data);
        return utf8Encode(data);
      }
      return toBytes(data);
    },
    bufToString: function (buf, format) {
      format = String(format || 'utf8').toLowerCase();
      var bytes = toBytes(buf);
      if (format === 'base64') return bytesToB64(bytes);
      if (format === 'hex') return bytesToHex(bytes);
      return utf8Decode(bytes);
    }
  };
  globalThis.lx = lx;

  globalThis.setTimeout = function (fn, delay) {
    var id = timerSeq++;
    timers.push({ id: id, at: Date.now() + (parseInt(delay, 10) || 0), fn: fn });
    return id;
  };
  globalThis.clearTimeout = function (id) {
    for (var i = 0; i < timers.length; i++) {
      if (timers[i].id === id) { timers.splice(i, 1); return; }
    }
  };

  function snapshot() {
    if (!state.done) return JSON.stringify({ done: false, ok: false, url: '', error: '' });
    if (!state.ok) return JSON.stringify({ done: true, ok: false, url: '', error: String(state.error || '脚本执行失败') });
    return JSON.stringify({ done: true, ok: true, url: state.url || '', error: '' });
  }

  globalThis.__jlx = {
    setInfo: function (infoJson) {
      try {
        var o = JSON.parse(infoJson);
        for (var k in o) { if (o.hasOwnProperty(k)) scriptInfo[k] = o[k]; }
      } catch (e) {}
    },
    callMusicUrl: function (source, infoJson, quality) {
      state = { done: false, ok: false, url: '', error: '' };
      try {
        var handler = handlers.request;
        if (typeof handler !== 'function') {
          state = { done: true, ok: false, url: '', error: '脚本未注册 request 处理器' };
          return snapshot();
        }
        var musicInfo = JSON.parse(infoJson);
        var ret = handler({ source: source, action: 'musicUrl', info: { type: quality, musicInfo: musicInfo } });
        Promise.resolve(ret).then(function (value) {
          var url = '';
          if (typeof value === 'string') url = value;
          else if (value && typeof value.url === 'string') url = value.url;
          state = { done: true, ok: url !== '', url: url, error: url === '' ? '脚本未返回有效地址' : '' };
        }, function (err) {
          state = { done: true, ok: false, url: '', error: String(err && err.message || err) };
        });
      } catch (e) {
        state = { done: true, ok: false, url: '', error: String(e && e.message || e) };
      }
      return snapshot();
    },
    tick: function () {
      var now = Date.now();
      if (timers.length) {
        var due = [], rest = [];
        for (var i = 0; i < timers.length; i++) {
          if (timers[i].at <= now) due.push(timers[i]); else rest.push(timers[i]);
        }
        if (due.length) {
          timers = rest;
          for (var j = 0; j < due.length; j++) {
            try {
              var fn = due[j].fn;
              if (typeof fn === 'function') fn();
              else if (typeof fn === 'string') (0, eval)(fn);
            } catch (e) { hostLog('error', 'timer error: ' + (e && e.stack || e)); }
          }
        }
      }
      return snapshot();
    }
  };
})();
""".trimIndent()
}
